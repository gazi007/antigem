package ai.antigem.data.security

import org.bouncycastle.util.encoders.Base64
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec

internal data class ValidatedOwnerKey(val fingerprint: String)

internal object OwnerKeyTrustRules {
    private const val ALGORITHM = "SHA256withECDSA"
    private val KEY_ID = Regex("antigem-owner-p256-[a-f0-9]{24}")
    private val PEM = Regex("-----BEGIN PUBLIC KEY-----\\s*([A-Za-z0-9+/=\\r\\n]+)\\s*-----END PUBLIC KEY-----")

    fun validate(keyId: String, publicKeyPem: String, algorithm: String, securityLevel: String): ValidatedOwnerKey {
        require(KEY_ID.matches(keyId)) { "owner_key_id_invalid" }
        require(algorithm == ALGORITHM) { "owner_key_algorithm_unsupported" }
        require(securityLevel == "tee" || securityLevel == "strongbox") { "owner_key_not_hardware_backed" }
        require(publicKeyPem.length in 1..4096) { "owner_public_key_pem_size_invalid" }
        val match = PEM.matchEntire(publicKeyPem.trim()) ?: throw IllegalArgumentException("owner_public_key_pem_invalid")
        val der = Base64.decode(match.groupValues[1].replace(Regex("\\s"), ""))
        val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der)) as ECPublicKey
        val parameters = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(java.security.spec.ECParameterSpec::class.java)
        require(publicKey.params.curve == parameters.curve &&
            publicKey.params.generator == parameters.generator &&
            publicKey.params.order == parameters.order &&
            publicKey.params.cofactor == parameters.cofactor) { "owner_public_key_not_p256" }
        val expectedId = "antigem-owner-p256-" +
            MessageDigest.getInstance("SHA-256").digest(publicKey.encoded).take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        require(expectedId == keyId) { "owner_key_id_mismatch" }
        // Fingerprint the canonical SubjectPublicKeyInfo DER, not PEM formatting.
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest(publicKey.encoded).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return ValidatedOwnerKey(fingerprint)
    }

    fun validateRevocationState(fingerprint: String, revoked: Boolean, history: List<String>) {
        require(fingerprint.matches(Regex("[a-f0-9]{64}"))) { "owner_trust_fingerprint_invalid" }
        if (revoked) {
            require(fingerprint in history) { "owner_trust_revocation_state_mismatch" }
        } else {
            require(fingerprint !in history) { "owner_trust_active_key_is_revoked" }
        }
    }
}
