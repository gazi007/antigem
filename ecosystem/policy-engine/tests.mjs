import test from "node:test";
import assert from "node:assert/strict";
import { evaluatePolicy, createAuditRecord } from "./evaluator.mjs";

const now = Date.parse("2026-12-18T00:00:00.000Z");
const registry = {
  components: [
    { id: "provider.freellmapi", state: "operational" },
    { id: "workspace.hacking", state: "operational" },
    { id: "provider.unvalidated", state: "source_present_unvalidated" },
  ],
};
const policy = {
  schemaVersion: 1,
  version: "0.1.0-test",
  expiresAt: "2026-12-19T00:00:00.000Z",
  global: {
    defaultEffect: "deny",
    rules: [
      { capability: "provider.request", effect: "allow" },
      { capability: "secrets.export", effect: "deny" },
      { capability: "security.inventory", effect: "allow" },
      { capability: "security.execute.credential_theft", effect: "deny" },
    ],
  },
  componentRules: [
    { component: "provider.freellmapi", capability: "provider.request", effect: "approval_required" },
  ],
  operationRules: [
    { component: "provider.freellmapi", operation: "send_sensitive_context", capability: "provider.request", effect: "deny" },
    { component: "workspace.hacking", operation: "run_tool", capability: "security.inventory", effect: "approval_required" },
  ],
};
const verification = {
  signatureValid: true,
  policyVersion: policy.version,
  verifiedAt: "2026-12-18T00:00:00.000Z",
};
const evaluate = (request, overrides = {}) => evaluatePolicy({
  policy,
  registry,
  request,
  verification,
  now,
  ...overrides,
});

test("allows only capabilities explicitly allowed by global policy", () => {
  assert.equal(evaluate({
    component: "provider.freellmapi",
    operation: "health_check",
    capability: "provider.request",
  }).decision, "approval_required");
});

test("component restrictions cannot be loosened by global allow", () => {
  const out = evaluate({
    component: "provider.freellmapi",
    operation: "ordinary_request",
    capability: "provider.request",
  });
  assert.equal(out.decision, "approval_required");
  assert.ok(out.reasons.includes("component_restriction:approval_required"));
});

test("operation deny is stronger than component approval", () => {
  assert.equal(evaluate({
    component: "provider.freellmapi",
    operation: "send_sensitive_context",
    capability: "provider.request",
  }).decision, "deny");
});

test("global deny cannot be overridden by lower levels", () => {
  assert.equal(evaluate({
    component: "workspace.hacking",
    operation: "run_tool",
    capability: "security.execute.credential_theft",
  }).decision, "deny");
});

test("inventory can require approval without authorizing execution", () => {
  assert.equal(evaluate({
    component: "workspace.hacking",
    operation: "run_tool",
    capability: "security.inventory",
  }).decision, "approval_required");
});

test("unknown or not-yet-operational components fail closed", () => {
  assert.equal(evaluate({
    component: "provider.unvalidated",
    operation: "request",
    capability: "provider.request",
  }).decision, "deny");
});

test("missing signature verification fails closed", () => {
  assert.equal(evaluate({
    component: "provider.freellmapi",
    operation: "request",
    capability: "provider.request",
  }, { verification: null }).decision, "deny");
});

test("expired snapshots fail closed", () => {
  assert.equal(evaluate({
    component: "provider.freellmapi",
    operation: "request",
    capability: "provider.request",
  }, { now: Date.parse("2026-12-20T00:00:00.000Z") }).decision, "deny");
});

test("audit record omits sensitive target values", () => {
  const request = {
    component: "provider.freellmapi",
    operation: "request",
    capability: "provider.request",
    target: "https://private.example/key=secret",
  };
  const evaluation = evaluate(request);
  const record = createAuditRecord({ request, evaluation });
  assert.equal("target" in record, false);
  assert.equal(record.decision, "approval_required");
});

test("malformed policy fails closed", () => {
  assert.equal(evaluate({
    component: "provider.freellmapi",
    operation: "request",
    capability: "provider.request",
  }, { policy: { schemaVersion: 1 } }).decision, "deny");
});

import { generateKeyPairSync, sign as signPayload } from "node:crypto";
import { canonicalizeJson, verifyPolicySnapshot } from "./signature-verifier.mjs";

test("canonical JSON sorts object keys recursively", () => {
  assert.equal(
    canonicalizeJson({ z: 1, a: { y: 2, b: 3 } }),
    '{"a":{"b":3,"y":2},"z":1}',
  );
});

test("Ed25519 verifier accepts a valid policy signature", () => {
  const { publicKey, privateKey } = generateKeyPairSync("ed25519");
  const signatureBase64 = signPayload(null, Buffer.from(canonicalizeJson(policy)), privateKey).toString("base64");
  const verification = verifyPolicySnapshot({
    policy,
    signatureBase64,
    publicKeyPem: publicKey.export({ type: "spki", format: "pem" }),
    now,
  });
  assert.equal(verification.signatureValid, true);
  assert.equal(verification.policyVersion, policy.version);
  assert.equal(verification.reason, "verified");
});

test("Ed25519 verifier rejects a tampered policy", () => {
  const { publicKey, privateKey } = generateKeyPairSync("ed25519");
  const signatureBase64 = signPayload(null, Buffer.from(canonicalizeJson(policy)), privateKey).toString("base64");
  const tampered = { ...policy, version: "0.1.1-tampered" };
  assert.equal(verifyPolicySnapshot({
    policy: tampered,
    signatureBase64,
    publicKeyPem: publicKey.export({ type: "spki", format: "pem" }),
    now,
  }).signatureValid, false);
});

test("Ed25519 verifier rejects a different signing key", () => {
  const signer = generateKeyPairSync("ed25519");
  const other = generateKeyPairSync("ed25519");
  const signatureBase64 = signPayload(null, Buffer.from(canonicalizeJson(policy)), signer.privateKey).toString("base64");
  assert.equal(verifyPolicySnapshot({
    policy,
    signatureBase64,
    publicKeyPem: other.publicKey.export({ type: "spki", format: "pem" }),
    now,
  }).signatureValid, false);
});

test("Ed25519 verifier rejects expired snapshots", () => {
  const { publicKey, privateKey } = generateKeyPairSync("ed25519");
  const signatureBase64 = signPayload(null, Buffer.from(canonicalizeJson(policy)), privateKey).toString("base64");
  assert.equal(verifyPolicySnapshot({
    policy,
    signatureBase64,
    publicKeyPem: publicKey.export({ type: "spki", format: "pem" }),
    now: Date.parse("2026-12-20T00:00:00.000Z"),
  }).reason, "policy_expired_or_missing_expiry");
});

test("Ed25519 verifier rejects malformed signature data", () => {
  const { publicKey } = generateKeyPairSync("ed25519");
  assert.equal(verifyPolicySnapshot({
    policy,
    signatureBase64: "not-base64!",
    publicKeyPem: publicKey.export({ type: "spki", format: "pem" }),
    now,
  }).reason, "invalid_signature_encoding");
});

test("Android-compatible P-256 verifier accepts a valid SHA256withECDSA signature", () => {
  const { publicKey, privateKey } = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const signatureBase64 = signPayload("sha256", Buffer.from(canonicalizeJson(policy)), privateKey).toString("base64");
  const verification = verifyPolicySnapshot({
    policy, signatureBase64,
    publicKeyPem: publicKey.export({ type: "spki", format: "pem" }),
    signatureAlgorithm: "SHA256withECDSA", now,
  });
  assert.equal(verification.signatureValid, true);
  assert.equal(verification.reason, "verified");
});

test("P-256 verifier rejects algorithm/key confusion and unsupported curves", () => {
  const p256 = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const p384 = generateKeyPairSync("ec", { namedCurve: "secp384r1" });
  const signatureBase64 = signPayload("sha256", Buffer.from(canonicalizeJson(policy)), p256.privateKey).toString("base64");
  assert.equal(verifyPolicySnapshot({
    policy, signatureBase64,
    publicKeyPem: p256.publicKey.export({ type: "spki", format: "pem" }),
    signatureAlgorithm: "Ed25519", now,
  }).signatureValid, false);
  assert.equal(verifyPolicySnapshot({
    policy, signatureBase64,
    publicKeyPem: p384.publicKey.export({ type: "spki", format: "pem" }),
    signatureAlgorithm: "SHA256withECDSA", now,
  }).reason, "unsupported_public_key_type");
});
