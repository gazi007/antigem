import { createHash } from "node:crypto";
import { canonicalizeJson, verifyPolicySnapshot, POLICY_SIGNATURE_ALGORITHMS } from "./signature-verifier.mjs";
export function assertOwnerKeyProvider(provider) {
  for (const method of ["getKeyId", "getPublicKeyPem", "sign"]) if (typeof provider?.[method] !== "function") throw new TypeError("owner_key_provider_missing_" + method);
  return provider;
}
export function publicKeyFingerprint(publicKeyPem) {
  if (typeof publicKeyPem !== "string" || !publicKeyPem.trim()) throw new TypeError("invalid_public_key");
  return createHash("sha256").update(publicKeyPem, "utf8").digest("hex");
}
function freezeDeep(value) {
  if (value && typeof value === "object" && !Object.isFrozen(value)) { for (const child of Object.values(value)) freezeDeep(child); Object.freeze(value); }
  return value;
}
function validSignatureLength(signature, algorithm) {
  if (!Buffer.isBuffer(signature)) return false;
  if (algorithm === POLICY_SIGNATURE_ALGORITHMS.ED25519) return signature.length === 64;
  if (algorithm === POLICY_SIGNATURE_ALGORITHMS.ECDSA_P256) return signature.length >= 8 && signature.length <= 80;
  return false;
}
export async function approveAndSignPolicy({ policy, ownerApproval, keyProvider }) {
  assertOwnerKeyProvider(keyProvider);
  if (typeof ownerApproval !== "function") return { ok: false, reason: "owner_approval_required" };
  const signatureAlgorithm = keyProvider.signatureAlgorithm ?? POLICY_SIGNATURE_ALGORITHMS.ED25519;
  if (!Object.values(POLICY_SIGNATURE_ALGORITHMS).includes(signatureAlgorithm)) return { ok: false, reason: "unsupported_signature_algorithm" };
  let snapshot, payload, policyDigest, publicKeyPem, keyId;
  try {
    snapshot = freezeDeep(structuredClone(policy));
    if (!snapshot || typeof snapshot !== "object" || Array.isArray(snapshot) || typeof snapshot.version !== "string" || !snapshot.version.trim() || !Number.isFinite(Date.parse(snapshot.expiresAt)) || Date.parse(snapshot.expiresAt) <= Date.now()) return { ok: false, reason: "invalid_or_expired_policy" };
    payload = canonicalizeJson(snapshot);
    policyDigest = createHash("sha256").update(payload, "utf8").digest("hex");
    publicKeyPem = await keyProvider.getPublicKeyPem();
    keyId = await keyProvider.getKeyId();
    if (typeof keyId !== "string" || !keyId.trim()) return { ok: false, reason: "invalid_key_id" };
  } catch { return { ok: false, reason: "invalid_policy_or_key_provider" }; }
  let approved = false;
  try {
    approved = await ownerApproval(Object.freeze({ version: snapshot.version, expiresAt: snapshot.expiresAt, policyDigest, fingerprint: publicKeyFingerprint(publicKeyPem), keyId, signatureAlgorithm })) === true;
  } catch { return { ok: false, reason: "owner_approval_failed" }; }
  if (!approved) return { ok: false, reason: "owner_denied" };
  try {
    const signature = await keyProvider.sign(Buffer.from(payload, "utf8"));
    if (!validSignatureLength(signature, signatureAlgorithm)) return { ok: false, reason: "invalid_signature_from_key_provider" };
    const signatureBase64 = signature.toString("base64");
    const verification = verifyPolicySnapshot({ policy: snapshot, signatureBase64, publicKeyPem, signatureAlgorithm });
    if (!verification.signatureValid) return { ok: false, reason: "provider_signature_verification_failed" };
    return { ok: true, envelope: Object.freeze({ schemaVersion: 2, signatureAlgorithm, keyId, keyFingerprint: publicKeyFingerprint(publicKeyPem), policyDigest, policy: structuredClone(snapshot), signatureBase64 }) };
  } catch { return { ok: false, reason: "signing_failed" }; }
}
export function verifyOwnerEnvelope({ envelope, trustedKeys, now = Date.now() }) {
  if (!envelope || envelope.schemaVersion !== 2 || !Object.values(POLICY_SIGNATURE_ALGORITHMS).includes(envelope.signatureAlgorithm) || typeof envelope.keyId !== "string" || typeof envelope.keyFingerprint !== "string" || typeof envelope.policyDigest !== "string" || !envelope.policy || typeof envelope.signatureBase64 !== "string" || !Array.isArray(trustedKeys)) return { valid: false, reason: "invalid_envelope" };
  const trusted = trustedKeys.find(key => key?.keyId === envelope.keyId);
  if (!trusted) return { valid: false, reason: "untrusted_key" };
  if (trusted.revoked === true) return { valid: false, reason: "key_revoked" };
  if (trusted.fingerprint !== envelope.keyFingerprint) return { valid: false, reason: "key_fingerprint_mismatch" };
  let digest;
  try { digest = createHash("sha256").update(canonicalizeJson(envelope.policy), "utf8").digest("hex"); } catch { return { valid: false, reason: "invalid_policy_payload" }; }
  if (digest !== envelope.policyDigest) return { valid: false, reason: "policy_digest_mismatch" };
  const result = verifyPolicySnapshot({ policy: envelope.policy, signatureBase64: envelope.signatureBase64, publicKeyPem: trusted.publicKeyPem, signatureAlgorithm: envelope.signatureAlgorithm, now });
  return result.signatureValid ? { valid: true, reason: "verified", policyVersion: result.policyVersion } : { valid: false, reason: result.reason };
}
