import test from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, sign } from "node:crypto";
import {
  approveAndSignPolicy, assertOwnerKeyProvider, publicKeyFingerprint, verifyOwnerEnvelope
} from "./owner-key-management.mjs";

const keys = generateKeyPairSync("ed25519");
const publicKeyPem = keys.publicKey.export({ type: "spki", format: "pem" });
const policy = {
  schemaVersion: 1, version: "owner-test-1",
  expiresAt: new Date(Date.now() + 3600000).toISOString(),
  global: { defaultEffect: "deny", rules: [] },
  componentRules: [], operationRules: []
};
const provider = {
  getKeyId: () => "test-owner-key-1",
  getPublicKeyPem: () => publicKeyPem,
  sign: async bytes => sign(null, bytes, keys.privateKey)
};
const trust = [{ keyId: "test-owner-key-1", fingerprint: publicKeyFingerprint(publicKeyPem), publicKeyPem }];

test("provider contract requires key identity, public key, and sign", () => {
  assert.equal(assertOwnerKeyProvider(provider), provider);
  assert.throws(() => assertOwnerKeyProvider({}), /owner_key_provider_missing/);
});
test("fingerprint is deterministic and non-secret", () => {
  assert.equal(publicKeyFingerprint(publicKeyPem), publicKeyFingerprint(publicKeyPem));
  assert.match(publicKeyFingerprint(publicKeyPem), /^[a-f0-9]{64}$/);
});
test("missing approval callback fails closed", async () => {
  assert.deepEqual(await approveAndSignPolicy({ policy, keyProvider: provider }), { ok: false, reason: "owner_approval_required" });
});
test("owner denial does not call signer", async () => {
  let calls = 0;
  const p = { ...provider, sign: async bytes => { calls++; return provider.sign(bytes); } };
  const result = await approveAndSignPolicy({ policy, keyProvider: p, ownerApproval: async () => false });
  assert.equal(result.reason, "owner_denied");
  assert.equal(calls, 0);
});
test("approval exceptions fail closed", async () => {
  const result = await approveAndSignPolicy({ policy, keyProvider: provider, ownerApproval: async () => { throw Error("no"); } });
  assert.equal(result.reason, "owner_approval_failed");
});
test("approved owner receives policy digest and produces verifiable envelope", async () => {
  let details;
  const result = await approveAndSignPolicy({ policy, keyProvider: provider, ownerApproval: async request => { details = request; return true; } });
  assert.equal(result.ok, true);
  assert.equal(details.version, policy.version);
  assert.equal(details.policyDigest, result.envelope.policyDigest);
  assert.equal(result.envelope.keyId, "test-owner-key-1");
  assert.equal(verifyOwnerEnvelope({ envelope: result.envelope, trustedKeys: trust }).valid, true);
});
test("untrusted and revoked keys are rejected", async () => {
  const signed = await approveAndSignPolicy({ policy, keyProvider: provider, ownerApproval: async () => true });
  assert.equal(verifyOwnerEnvelope({ envelope: signed.envelope, trustedKeys: [] }).reason, "untrusted_key");
  assert.equal(verifyOwnerEnvelope({ envelope: signed.envelope, trustedKeys: [{ ...trust[0], revoked: true }] }).reason, "key_revoked");
});
test("key fingerprint mismatch is rejected", async () => {
  const signed = await approveAndSignPolicy({ policy, keyProvider: provider, ownerApproval: async () => true });
  assert.equal(verifyOwnerEnvelope({ envelope: signed.envelope, trustedKeys: [{ ...trust[0], fingerprint: "0".repeat(64) }] }).reason, "key_fingerprint_mismatch");
});
test("tampered policy payload and digest are rejected", async () => {
  const signed = await approveAndSignPolicy({ policy, keyProvider: provider, ownerApproval: async () => true });
  const tampered = { ...signed.envelope, policy: { ...policy, version: "tampered" } };
  assert.equal(verifyOwnerEnvelope({ envelope: tampered, trustedKeys: trust }).reason, "policy_digest_mismatch");
});
test("invalid signature output from provider is rejected", async () => {
  const badProvider = { ...provider, sign: async () => Buffer.from("bad") };
  const result = await approveAndSignPolicy({ policy, keyProvider: badProvider, ownerApproval: async () => true });
  assert.equal(result.reason, "invalid_signature_from_key_provider");
});
test("expired policy cannot be signed", async () => {
  const expired = { ...policy, expiresAt: new Date(Date.now() - 1000).toISOString() };
  const result = await approveAndSignPolicy({ policy: expired, keyProvider: provider, ownerApproval: async () => true });
  assert.equal(result.reason, "invalid_or_expired_policy");
});
test("policy mutation during approval cannot change signed snapshot", async () => {
  const mutable = structuredClone(policy);
  const resultPromise = approveAndSignPolicy({
    policy: mutable, keyProvider: provider,
    ownerApproval: async () => {
      mutable.global.defaultEffect = "allow";
      return true;
    }
  });
  const result = await resultPromise;
  assert.equal(result.ok, true);
  assert.equal(result.envelope.policy.global.defaultEffect, "deny");
  assert.equal(verifyOwnerEnvelope({ envelope: result.envelope, trustedKeys: trust }).valid, true);
});
