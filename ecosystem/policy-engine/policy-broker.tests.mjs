import test from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, sign } from "node:crypto";
import { canonicalizeJson } from "./signature-verifier.mjs";
import { createPolicyBroker } from "./policy-broker.mjs";

const now = Date.now();
const registry = {
  schema_version: 1,
  registry_status: "validated_metadata",
  created_for: "broker-tests",
  components: [
    { id: "core.antigem", kind: "core", state: "existing_external", preservation: "immutable_by_default" },
    { id: "demo.component", kind: "provider", state: "operational" },
    { id: "demo.unvalidated", kind: "provider", state: "source_present_unvalidated" }
  ],
  state_definitions: {
    existing_external: "Existing external application",
    operational: "Test-only operational component",
    source_present_unvalidated: "Source not validated"
  }
};
const policy = {
  schemaVersion: 1,
  version: "broker-test-1",
  expiresAt: new Date(now + 60 * 60 * 1000).toISOString(),
  global: {
    defaultEffect: "deny",
    rules: [
      { capability: "demo.read", effect: "allow" },
      { capability: "demo.sensitive", effect: "approval_required" },
      { capability: "demo.danger", effect: "deny" }
    ]
  },
  componentRules: [],
  operationRules: []
};
const keys = generateKeyPairSync("ed25519");
const signatureBase64 = sign(null, Buffer.from(canonicalizeJson(policy)), keys.privateKey).toString("base64");
const publicKeyPem = keys.publicKey.export({ type: "spki", format: "pem" });
function makeBroker(overrides = {}) {
  return createPolicyBroker({
    policy,
    signatureBase64,
    trustedPublicKeyPem: publicKeyPem,
    registry,
    ...overrides
  });
}

test("valid signed policy and registry initialize the broker", () => {
  const broker = makeBroker();
  assert.equal(broker.status().initialized, true);
  assert.equal(broker.status().signatureVerified, true);
  assert.equal(broker.status().registryValid, true);
});
test("registration accepts only operational non-core components", () => {
  const broker = makeBroker();
  const handler = () => "safe-result";
  assert.equal(broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler }).ok, true);
  assert.deepEqual(broker.register({ component: "demo.unvalidated", operation: "read", capability: "demo.read", handler }), { ok: false, reason: "component_not_operational" });
  assert.deepEqual(broker.register({ component: "core.antigem", operation: "read", capability: "demo.read", handler }), { ok: false, reason: "protected_external_core" });
});
test("execution runs a registered handler only when policy allows", () => {
  const broker = makeBroker();
  let calls = 0;
  broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler: () => ++calls });
  assert.deepEqual(broker.execute({ component: "demo.component", operation: "read" }), { executed: true, decision: "allow", value: 1 });
  assert.equal(calls, 1);
});
test("deny and approval-required decisions never invoke the handler", () => {
  const broker = makeBroker();
  let calls = 0;
  broker.register({ component: "demo.component", operation: "sensitive", capability: "demo.sensitive", handler: () => ++calls });
  broker.register({ component: "demo.component", operation: "danger", capability: "demo.danger", handler: () => ++calls });
  assert.equal(broker.execute({ component: "demo.component", operation: "sensitive" }).decision, "approval_required");
  assert.equal(broker.execute({ component: "demo.component", operation: "danger" }).decision, "deny");
  assert.equal(calls, 0);
});
test("request cannot substitute a weaker capability", () => {
  const broker = makeBroker();
  let calls = 0;
  broker.register({ component: "demo.component", operation: "danger", capability: "demo.danger", handler: () => ++calls });
  const result = broker.execute({ component: "demo.component", operation: "danger", capability: "demo.read" });
  assert.equal(result.decision, "deny");
  assert.equal(calls, 0);
});
test("unregistered operations fail closed", () => {
  const broker = makeBroker();
  assert.equal(broker.execute({ component: "demo.component", operation: "missing" }).decision, "deny");
});
test("invalid signature prevents handler registration and execution", () => {
  const broker = makeBroker({ signatureBase64: "A".repeat(88) });
  assert.equal(broker.status().initialized, false);
  assert.equal(broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler: () => "x" }).ok, false);
});
test("invalid registry prevents broker initialization", () => {
  const badRegistry = structuredClone(registry);
  badRegistry.components[0].state = "operational";
  const broker = makeBroker({ registry: badRegistry });
  assert.equal(broker.status().initialized, false);
});
test("broker snapshots policy and registry against caller mutation", () => {
  const mutablePolicy = structuredClone(policy);
  const mutableRegistry = structuredClone(registry);
  const broker = makeBroker({ policy: mutablePolicy, registry: mutableRegistry });
  mutablePolicy.global.rules[0].effect = "deny";
  mutableRegistry.components[1].state = "disabled";
  broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler: () => "snapshot" });
  assert.equal(broker.execute({ component: "demo.component", operation: "read" }).decision, "allow");
});
test("disable and recover gate component handlers", () => {
  const broker = makeBroker();
  let calls = 0;
  broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler: () => ++calls });
  assert.deepEqual(broker.disable("demo.component"), { ok: true });
  assert.equal(broker.execute({ component: "demo.component", operation: "read" }).decision, "deny");
  assert.deepEqual(broker.recover("demo.component"), { ok: true });
  assert.equal(broker.execute({ component: "demo.component", operation: "read" }).decision, "allow");
  assert.equal(calls, 1);
});
test("audit contains decisions but no handler or target data", () => {
  const broker = makeBroker();
  broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler: () => "secret-result" });
  broker.execute({ component: "demo.component", operation: "read", target: "private-path" });
  const log = broker.audit();
  assert.equal(log.length, 1);
  assert.equal(log[0].decision, "allow");
  assert.equal("target" in log[0], false);
  assert.equal(JSON.stringify(log).includes("secret-result"), false);
});
test("expired policy fails closed at execution time", async () => {
  const expiredPolicy = { ...policy, expiresAt: new Date(Date.now() + 50).toISOString() };
  const expiredSignature = sign(null, Buffer.from(canonicalizeJson(expiredPolicy)), keys.privateKey).toString("base64");
  const broker = makeBroker({ policy: expiredPolicy, signatureBase64: expiredSignature });
  broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler: () => "should-not-run" });
  await new Promise(resolve => setTimeout(resolve, 80));
  const result = broker.execute({ component: "demo.component", operation: "read" });
  assert.equal(result.decision, "deny");
  assert.ok(result.reasons.includes("policy_snapshot_expired"));
});

test("native async handlers are rejected before registration", async () => {
  const broker = makeBroker();
  let started = false;
  const asyncHandler = async () => { started = true; return "not-run"; };
  const result = broker.register({ component: "demo.component", operation: "read", capability: "demo.read", handler: asyncHandler });
  assert.equal(result.ok, false);
  assert.equal(started, false);
  assert.equal(broker.describe("demo.component", "read").found, false);
});

test("broker verifies an explicitly selected Android P-256 policy signature", () => {
  const ec = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const ecSignature = sign("sha256", Buffer.from(canonicalizeJson(policy)), ec.privateKey).toString("base64");
  const broker = makeBroker({
    signatureBase64: ecSignature,
    trustedPublicKeyPem: ec.publicKey.export({ type: "spki", format: "pem" }),
    signatureAlgorithm: "SHA256withECDSA",
  });
  assert.equal(broker.status().initialized, true);
  assert.equal(broker.status().signatureVerified, true);
});
