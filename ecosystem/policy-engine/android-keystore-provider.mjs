import { POLICY_SIGNATURE_ALGORITHMS } from "./signature-verifier.mjs";
const DEFAULT_ALIAS = "antigem.ecosystem.owner-policy.p256.v1";
const SIGNATURE_ALGORITHM = POLICY_SIGNATURE_ALGORITHMS.ECDSA_P256;
function requireMethod(target, name) {
  if (typeof target?.[name] !== "function") throw new TypeError("android_keystore_bridge_missing_" + name);
}
function validPem(value) {
  return typeof value === "string" && value.includes("-----BEGIN PUBLIC KEY-----") && value.includes("-----END PUBLIC KEY-----");
}
function isCanonicalP256DerSignature(bytes) {
  if (bytes.length < 8 || bytes.length > 72 || bytes[0] !== 0x30 || bytes[1] !== bytes.length - 2) return false;
  let offset = 2;
  if (bytes[offset++] !== 0x02) return false;
  const rLength = bytes[offset++];
  if (rLength < 1 || rLength > 33 || offset + rLength + 2 > bytes.length) return false;
  const rStart = offset;
  offset += rLength;
  if (bytes[offset++] !== 0x02) return false;
  const sLength = bytes[offset++];
  if (sLength < 1 || sLength > 33 || offset + sLength !== bytes.length) return false;
  const sStart = offset;
  for (const [start, length] of [[rStart, rLength], [sStart, sLength]]) {
    if (bytes[start] === 0 && (length === 1 || (bytes[start + 1] & 0x80) === 0)) return false;
    if ((bytes[start] & 0x80) !== 0) return false;
    if (bytes.subarray(start, start + length).every(byte => byte === 0)) return false;
  }
  return true;
}
function decodeSignature(value) {
  if (typeof value !== "string" || !/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(value)) throw new TypeError("android_keystore_invalid_signature_encoding");
  const bytes = Buffer.from(value, "base64");
  if (bytes.toString("base64") !== value || !isCanonicalP256DerSignature(bytes)) throw new TypeError("android_keystore_invalid_ecdsa_der_signature");
  return bytes;
}
/**
 * Native bridge:
 * ensureP256SigningKey({alias, curve:"secp256r1", userAuthenticationRequired:true,
 * authenticationValiditySeconds:0, invalidatedByBiometricEnrollment:true}) -> {keyId,securityLevel}
 * getP256PublicKeyPem({alias}) -> PEM SubjectPublicKeyInfo
 * signP256({alias,payloadBase64,algorithm:"SHA256withECDSA"}) -> base64 DER signature
 * Native host must use AndroidKeyStore, require per-operation owner authentication,
 * report strongbox/TEE/software security level, and fail closed.
 */
export function createAndroidKeystoreOwnerKeyProvider({ bridge, alias = DEFAULT_ALIAS } = {}) {
  for (const name of ["ensureP256SigningKey", "getP256PublicKeyPem", "signP256"]) requireMethod(bridge, name);
  if (typeof alias !== "string" || !alias.startsWith("antigem.ecosystem.") || !/^[a-z0-9._-]{1,100}$/.test(alias.slice("antigem.ecosystem.".length))) throw new TypeError("invalid_android_keystore_alias");
  let keyId = null, initialized = false, securityLevel = "unknown";
  return Object.freeze({
    signatureAlgorithm: SIGNATURE_ALGORITHM,
    async initialize() {
      const result = await bridge.ensureP256SigningKey({ alias, curve: "secp256r1", userAuthenticationRequired: true, authenticationValiditySeconds: 0, invalidatedByBiometricEnrollment: true });
      if (!result || typeof result.keyId !== "string" || !result.keyId.trim() || !["strongbox", "tee", "software", "unknown"].includes(result.securityLevel)) throw new TypeError("android_keystore_invalid_key_metadata");
      keyId = result.keyId; securityLevel = result.securityLevel; initialized = true;
      return Object.freeze({ keyId, alias, securityLevel, signatureAlgorithm: SIGNATURE_ALGORITHM });
    },
    getKeyId() { if (!initialized) throw new Error("android_keystore_provider_not_initialized"); return keyId; },
    async getPublicKeyPem() {
      if (!initialized) throw new Error("android_keystore_provider_not_initialized");
      const pem = await bridge.getP256PublicKeyPem({ alias });
      if (!validPem(pem)) throw new TypeError("android_keystore_invalid_public_key");
      return pem;
    },
    async sign(bytes) {
      if (!initialized) throw new Error("android_keystore_provider_not_initialized");
      if (!Buffer.isBuffer(bytes)) throw new TypeError("android_keystore_payload_must_be_buffer");
      const signatureBase64 = await bridge.signP256({ alias, payloadBase64: bytes.toString("base64"), algorithm: SIGNATURE_ALGORITHM, userAuthenticationRequired: true });
      return decodeSignature(signatureBase64);
    },
  });
}
export { DEFAULT_ALIAS as ANDROID_KEYSTORE_DEFAULT_ALIAS };
