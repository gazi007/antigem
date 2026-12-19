import test from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, sign } from "node:crypto";
import { createPolicyBroker } from "./policy-broker.mjs";
import { canonicalizeJson } from "./signature-verifier.mjs";
import { createPolicyGateway } from "./runtime-gateway.mjs";

function signedBroker() {
  const pair = generateKeyPairSync("ed25519");
  const policy = {
    schemaVersion: 1, version: "gateway-test-1",
    expiresAt: new Date(Date.now() + 60_000).toISOString(),
    global: { defaultEffect: "deny", rules: [{ capability: "demo.read", effect: "allow" }] },
    componentRules: [], operationRules: [],
  };
  const signatureBase64 = sign(null, Buffer.from(canonicalizeJson(policy)), pair.privateKey).toString("base64");
  const registry = {
    schema_version: 1, registry_status: "validated_metadata", created_for: "gateway-tests",
    components: [
      { id: "core.antigem", kind: "core", state: "existing_external", preservation: "immutable_by_default" },
      { id: "demo.gateway", kind: "provider", state: "operational" },
    ],
    state_definitions: { existing_external: "External core", operational: "Validated test component" },
  };
  return createPolicyBroker({
    policy, signatureBase64, trustedPublicKeyPem: pair.publicKey.export({ type: "spki", format: "pem" }), registry,
  });
}

test("unconfigured gateway fails closed for registration, authorization, and execution", () => {
  const gateway = createPolicyGateway();
  assert.deepEqual(gateway.status(), {
    configured: false, ready: false, enforcement: "fail_closed", reason: "trusted_policy_broker_not_configured",
  });
  assert.equal(gateway.authorize({ component: "x", operation: "y" }).decision, "deny");
  assert.equal(gateway.execute({ component: "x", operation: "y" }).executed, false);
  assert.equal(gateway.register({}).ok, false);
});

test("gateway rejects a broker whose signed policy did not initialize", () => {
  const gateway = createPolicyGateway({ broker: { ...signedBroker(), status: () => ({ initialized: false }) } });
  assert.equal(gateway.status().ready, false);
  assert.equal(gateway.execute({}).decision, "deny");
});

test("gateway forwards only through a verified broker", () => {
  const broker = signedBroker();
  const gateway = createPolicyGateway({ broker });
  assert.equal(gateway.status().ready, true);
  assert.equal(gateway.register({
    component: "demo.gateway", operation: "read", capability: "demo.read", handler: () => "approved",
  }).ok, true);
  assert.deepEqual(gateway.execute({ component: "demo.gateway", operation: "read" }), {
    executed: true, decision: "allow", value: "approved",
  });
  assert.equal(gateway.execute({ component: "core.antigem", operation: "read" }).decision, "deny");
});
