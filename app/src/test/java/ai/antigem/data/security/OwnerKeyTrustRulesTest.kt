package ai.antigem.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class OwnerKeyTrustRulesTest {
    private fun ownerKey(curve: String = "secp256r1"): Triple<String, String, String> {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(curve))
        val publicKey = generator.generateKeyPair().public
        val pem = "-----BEGIN PUBLIC KEY-----\n" +
            Base64.getMimeEncoder(64, byteArrayOf('\n'.code.toByte())).encodeToString(publicKey.encoded) +
            "\n-----END PUBLIC KEY-----"
        val id = "antigem-owner-p256-" +
            MessageDigest.getInstance("SHA-256").digest(publicKey.encoded).take(12)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest(publicKey.encoded).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return Triple(id, pem, fingerprint)
    }


    @Test fun fingerprintIsStableAcrossPemWhitespaceFormatting() {
        val (id, pem, fingerprint) = ownerKey()
        val compact = pem.replace("\n", "")
        assertEquals(fingerprint, OwnerKeyTrustRules.validate(id, compact, "SHA256withECDSA", "tee").fingerprint)
    }

    @Test fun revocationHistoryAndActiveStateMustAgree() {
        val fingerprint = "a".repeat(64)
        OwnerKeyTrustRules.validateRevocationState(fingerprint, false, emptyList())
        OwnerKeyTrustRules.validateRevocationState(fingerprint, true, listOf(fingerprint))
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validateRevocationState(fingerprint, false, listOf(fingerprint))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validateRevocationState(fingerprint, true, emptyList())
        }
    }

    @Test fun acceptsHardwareBackedP256AndMatchesCompanionKeyIdFormat() {
        val (id, pem, fingerprint) = ownerKey()
        assertEquals(fingerprint, OwnerKeyTrustRules.validate(id, pem, "SHA256withECDSA", "tee").fingerprint)
    }

    @Test fun rejectsSoftwareBackedKeys() {
        val (id, pem) = ownerKey()
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validate(id, pem, "SHA256withECDSA", "software")
        }
    }

    @Test fun rejectsWrongAlgorithmAndKeyId() {
        val (id, pem) = ownerKey()
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validate(id, pem, "Ed25519", "tee")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validate("antigem-owner-p256-000000000000000000000000", pem, "SHA256withECDSA", "tee")
        }
    }

    @Test fun rejectsPemTamperingAndMalformedKeys() {
        val (id, pem) = ownerKey()
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validate(id, pem.replace("BEGIN PUBLIC KEY", "BEGIN PRIVATE KEY"), "SHA256withECDSA", "tee")
        }
    }

    @Test fun rejectsNonP256Curves() {
        val (id, pem) = ownerKey("secp384r1")
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validate(id, pem, "SHA256withECDSA", "tee")
        }
    }

    @Test fun rejectsKeyIdThatDoesNotMatchPublicKey() {
        val (_, pem) = ownerKey()
        assertThrows(IllegalArgumentException::class.java) {
            OwnerKeyTrustRules.validate("antigem-owner-p256-000000000000000000000000", pem, "SHA256withECDSA", "tee")
        }
    }
}
