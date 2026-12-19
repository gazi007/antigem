import test from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, sign } from "node:crypto";
import { createAndroidKeystoreOwnerKeyProvider, ANDROID_KEYSTORE_DEFAULT_ALIAS } from "./android-keystore-provider.mjs";
import { approveAndSignPolicy, publicKeyFingerprint, verifyOwnerEnvelope } from "./owner-key-management.mjs";
import { POLICY_SIGNATURE_ALGORITHMS } from "./signature-verifier.mjs";
const pair = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
const publicKeyPem = pair.publicKey.export({ type: "spki", format: "pem" });
const calls = [];
const bridge = {
  async ensureP256SigningKey(options) { calls.push(["ensure", options]); return { keyId: "antigem-owner-p256-1", securityLevel: "tee" }; },
  async getP256PublicKeyPem(options) { calls.push(["public", options]); return publicKeyPem; },
  async signP256(options) { calls.push(["sign", options]); return sign("sha256", Buffer.from(options.payloadBase64, "base64"), pair.privateKey).toString("base64"); },
};
test("requires the complete native bridge contract", () => assert.throws(() => createAndroidKeystoreOwnerKeyProvider({ bridge: {} }), /missing/));
test("uses a namespaced P-256 alias and rejects arbitrary aliases", () => {
  assert.equal(ANDROID_KEYSTORE_DEFAULT_ALIAS, "antigem.ecosystem.owner-policy.p256.v1");
  assert.throws(() => createAndroidKeystoreOwnerKeyProvider({ bridge, alias: "../private" }), /invalid_android_keystore_alias/);
});
test("cannot expose key identity before native initialization", async () => {
  const provider = createAndroidKeystoreOwnerKeyProvider({ bridge });
  assert.throws(() => provider.getKeyId(), /not_initialized/);
  await assert.rejects(() => provider.getPublicKeyPem(), /not_initialized/);
});
test("initializes native key with P-256 and per-operation authentication", async () => {
  calls.length = 0;
  const provider = createAndroidKeystoreOwnerKeyProvider({ bridge });
  const metadata = await provider.initialize();
  assert.equal(metadata.keyId, "antigem-owner-p256-1");
  assert.equal(metadata.securityLevel, "tee");
  assert.equal(metadata.signatureAlgorithm, POLICY_SIGNATURE_ALGORITHMS.ECDSA_P256);
  assert.deepEqual(calls[0], ["ensure", { alias: ANDROID_KEYSTORE_DEFAULT_ALIAS, curve: "secp256r1", userAuthenticationRequired: true, authenticationValiditySeconds: 0, invalidatedByBiometricEnrollment: true }]);
});
test("returns public key and ECDSA DER signature without exporting private key", async () => {
  calls.length = 0;
  const provider = createAndroidKeystoreOwnerKeyProvider({ bridge });
  await provider.initialize();
  assert.equal(await provider.getPublicKeyPem(), publicKeyPem);
  const payload = Buffer.from("approved policy payload");
  const signature = await provider.sign(payload);
  assert.ok(signature.length >= 8 && signature.length <= 80);
  assert.deepEqual(calls.find(x => x[0] === "sign")[1], { alias: ANDROID_KEYSTORE_DEFAULT_ALIAS, payloadBase64: payload.toString("base64"), algorithm: POLICY_SIGNATURE_ALGORITHMS.ECDSA_P256, userAuthenticationRequired: true });
  assert.equal(Object.keys(provider).includes("privateKey"), false);
});
test("rejects malformed native metadata, public keys, and signatures", async () => {
  const badMetadata = createAndroidKeystoreOwnerKeyProvider({ bridge: { ...bridge, ensureP256SigningKey: async () => ({ keyId: "x", securityLevel: "unsupported" }) } });
  await assert.rejects(() => badMetadata.initialize(), /invalid_key_metadata/);
  const badPublic = createAndroidKeystoreOwnerKeyProvider({ bridge: { ...bridge, getP256PublicKeyPem: async () => "not a key" } });
  await badPublic.initialize();
  await assert.rejects(() => badPublic.getPublicKeyPem(), /invalid_public_key/);
  const badSignature = createAndroidKeystoreOwnerKeyProvider({ bridge: { ...bridge, signP256: async () => "bm90LWEta2V5" } });
  await badSignature.initialize();
  await assert.rejects(() => badSignature.sign(Buffer.from("x")), /invalid_ecdsa_der_signature/);
});
test("native signing failure propagates instead of silently falling back", async () => {
  const failing = createAndroidKeystoreOwnerKeyProvider({ bridge: { ...bridge, signP256: async () => { throw new Error("owner_auth_cancelled"); } } });
  await failing.initialize();
  await assert.rejects(() => failing.sign(Buffer.from("x")), /owner_auth_cancelled/);
});
test("P-256 Android bridge plugs into owner approval and signed-envelope verification", async () => {
  const provider = createAndroidKeystoreOwnerKeyProvider({ bridge });
  await provider.initialize();
  const policy = { schemaVersion: 1, version: "android-bridge-p256-1", expiresAt: new Date(Date.now() + 60000).toISOString(), global: { defaultEffect: "deny", rules: [] }, componentRules: [], operationRules: [] };
  const signed = await approveAndSignPolicy({ policy, keyProvider: provider, ownerApproval: async approval => approval.policyDigest.length === 64 && approval.signatureAlgorithm === POLICY_SIGNATURE_ALGORITHMS.ECDSA_P256 });
  assert.equal(signed.ok, true);
  const trustedKeys = [{ keyId: provider.getKeyId(), fingerprint: publicKeyFingerprint(publicKeyPem), publicKeyPem }];
  assert.equal(signed.envelope.signatureAlgorithm, POLICY_SIGNATURE_ALGORITHMS.ECDSA_P256);
  assert.equal(verifyOwnerEnvelope({ envelope: signed.envelope, trustedKeys }).valid, true);
});
