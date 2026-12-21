import { createPublicKey, verify as verifySignature } from "node:crypto";
export function canonicalizeJson(value) {
  if (value === null || typeof value === "string" || typeof value === "boolean") return JSON.stringify(value);
  if (typeof value === "number") { if (!Number.isFinite(value)) throw new TypeError("non_finite_number"); return JSON.stringify(value); }
  if (Array.isArray(value)) return "[" + value.map(canonicalizeJson).join(",") + "]";
  if (typeof value === "object") {
    const proto = Object.getPrototypeOf(value);
    if (proto !== Object.prototype && proto !== null) throw new TypeError("non_plain_object");
    return "{" + Object.keys(value).sort().map(key => JSON.stringify(key) + ":" + canonicalizeJson(value[key])).join(",") + "}";
  }
  throw new TypeError("unsupported_json_value");
}
export const POLICY_SIGNATURE_ALGORITHMS = Object.freeze({ ED25519: "Ed25519", ECDSA_P256: "SHA256withECDSA" });
export function verifyPolicySnapshot({ policy, signatureBase64, publicKeyPem, signatureAlgorithm = "Ed25519", now = Date.now() }) {
  const policyVersion = typeof policy?.version === "string" ? policy.version : null;
  const verifiedAt = new Date(now).toISOString();
  const fail = reason => ({ signatureValid: false, policyVersion, verifiedAt, reason });
  if (!policy || typeof policy !== "object" || !policyVersion) return fail("invalid_policy");
  if (!Number.isFinite(Date.parse(policy.expiresAt)) || Date.parse(policy.expiresAt) <= now) return fail("policy_expired_or_missing_expiry");
  if (typeof signatureBase64 !== "string" || !/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(signatureBase64)) return fail("invalid_signature_encoding");
  try {
    const signature = Buffer.from(signatureBase64, "base64");
    if (signature.toString("base64") !== signatureBase64) return fail("invalid_signature_encoding");
    const publicKey = createPublicKey(publicKeyPem);
    const payload = Buffer.from(canonicalizeJson(policy), "utf8");
    let valid = false;
    if (signatureAlgorithm === POLICY_SIGNATURE_ALGORITHMS.ED25519) {
      if (signature.length !== 64) return fail("invalid_ed25519_signature_length");
      if (publicKey.asymmetricKeyType !== "ed25519") return fail("unsupported_public_key_type");
      valid = verifySignature(null, payload, publicKey, signature);
    } else if (signatureAlgorithm === POLICY_SIGNATURE_ALGORITHMS.ECDSA_P256) {
      if (signature.length < 8 || signature.length > 80) return fail("invalid_ecdsa_der_signature_length");
      if (publicKey.asymmetricKeyType !== "ec" || publicKey.asymmetricKeyDetails?.namedCurve !== "prime256v1") return fail("unsupported_public_key_type");
      valid = verifySignature("sha256", payload, publicKey, signature);
    } else return fail("unsupported_signature_algorithm");
    return valid ? { signatureValid: true, policyVersion, verifiedAt, reason: "verified" } : fail("signature_mismatch");
  } catch { return fail("verification_error"); }
}
