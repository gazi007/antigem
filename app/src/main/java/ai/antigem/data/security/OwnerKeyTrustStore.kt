package ai.antigem.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persistent trust for the companion's owner signing key.
 *
 * The record is encrypted with an AES-256 key held only by Android Keystore. The ciphertext is kept in
 * this app's private SharedPreferences, never in the shared Termux/ext4 workspace. Calling [trust]
 * is an explicit enrollment operation and must only be exposed behind an owner-confirmation UI.
 */
class OwnerKeyTrustStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun current(): TrustedOwnerKey? {
        val encoded = prefs.getString(RECORD, null) ?: return null
        return try {
            val all = Base64.decode(encoded, Base64.NO_WRAP)
            require(all.size > IV_BYTES + TAG_BYTES) { "owner_trust_record_too_short" }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, all.copyOfRange(0, IV_BYTES)))
            cipher.updateAAD(AAD)
            decodeRecord(cipher.doFinal(all, IV_BYTES, all.size - IV_BYTES)).record
        } catch (error: Exception) {
            throw SecurityException("owner_trust_record_unavailable_or_tampered", error)
        }
    }

    /** Enrolls a key only after the caller has obtained explicit owner confirmation. */
    @Synchronized
    fun trust(keyId: String, publicKeyPem: String, algorithm: String, securityLevel: String): TrustedOwnerKey {
        val validated = OwnerKeyTrustRules.validate(keyId, publicKeyPem, algorithm, securityLevel)
        val existing = current()
        val revoked = readRevoked()
        if (validated.fingerprint in revoked) throw SecurityException("owner_key_was_previously_revoked")
        if (existing != null) {
            if (existing.fingerprint == validated.fingerprint && existing.keyId == keyId && !existing.revoked) return existing
            if (!existing.revoked) throw SecurityException("revoke_current_owner_key_before_rotation")
        }
        val history = appendRevoked(revoked, existing?.fingerprint)
        val record = TrustedOwnerKey(
            keyId = keyId,
            fingerprint = validated.fingerprint,
            publicKeyPem = publicKeyPem,
            algorithm = algorithm,
            securityLevel = securityLevel,
            trustedAtMillis = System.currentTimeMillis(),
            revoked = false
        )
        persist(record, history)
        return record
    }

    @Synchronized
    fun revokeCurrent(): Boolean {
        val existing = current() ?: return false
        if (existing.revoked) return false
        val revoked = existing.copy(revoked = true)
        persist(revoked, appendRevoked(readRevoked(), existing.fingerprint))
        return true
    }

    /** True only when every signer field matches the enrolled, non-revoked owner key. */
    @Synchronized
    fun matches(keyId: String, publicKeyPem: String, algorithm: String, securityLevel: String): Boolean {
        val candidate = OwnerKeyTrustRules.validate(keyId, publicKeyPem, algorithm, securityLevel)
        val trusted = current() ?: return false
        return !trusted.revoked &&
            trusted.keyId == keyId &&
            trusted.fingerprint == candidate.fingerprint &&
            trusted.algorithm == algorithm &&
            trusted.securityLevel == securityLevel
    }

    private fun persist(record: TrustedOwnerKey, revoked: List<String>) {
        val plain = encodeRecord(record, revoked)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        cipher.updateAAD(AAD)
        val encrypted = cipher.iv + cipher.doFinal(plain)
        check(prefs.edit().putString(RECORD, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) {
            "owner_trust_persistence_failed"
        }
    }

    private fun appendRevoked(existing: List<String>, fingerprint: String?): List<String> {
        val updated = (existing + listOfNotNull(fingerprint)).distinct()
        check(updated.size <= MAX_REVOKED) { "owner_revocation_history_full" }
        return updated
    }

    private fun readRevoked(): List<String> {
        val encoded = prefs.getString(RECORD, null) ?: return emptyList()
        val all = Base64.decode(encoded, Base64.NO_WRAP)
        require(all.size > IV_BYTES + TAG_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, all.copyOfRange(0, IV_BYTES)))
        cipher.updateAAD(AAD)
        return decodeRecord(cipher.doFinal(all, IV_BYTES, all.size - IV_BYTES)).revokedFingerprints
    }

    private fun encodeRecord(record: TrustedOwnerKey, revoked: List<String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(FORMAT)
            out.writeUTF(record.keyId)
            out.writeUTF(record.fingerprint)
            out.writeUTF(record.publicKeyPem)
            out.writeUTF(record.algorithm)
            out.writeUTF(record.securityLevel)
            out.writeLong(record.trustedAtMillis)
            out.writeBoolean(record.revoked)
            out.writeInt(revoked.size)
            revoked.forEach(out::writeUTF)
        }
        return bytes.toByteArray()
    }

    private data class DecodedTrustRecord(
        val record: TrustedOwnerKey,
        val revokedFingerprints: List<String>
    )

    private fun decodeRecord(bytes: ByteArray): DecodedTrustRecord {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == MAGIC && input.readInt() == FORMAT) { "owner_trust_record_format_invalid" }
            val record = TrustedOwnerKey(
                keyId = input.readUTF(),
                fingerprint = input.readUTF(),
                publicKeyPem = input.readUTF(),
                algorithm = input.readUTF(),
                securityLevel = input.readUTF(),
                trustedAtMillis = input.readLong(),
                revoked = input.readBoolean()
            )
            val count = input.readInt()
            require(count in 0..MAX_REVOKED) { "owner_trust_revocation_list_invalid" }
            val revokedFingerprints = List(count) { input.readUTF() }
            require(revokedFingerprints.all { it.matches(Regex("[a-f0-9]{64}")) }) {
                "owner_trust_revocation_list_invalid"
            }
            if (record.revoked) require(record.fingerprint in revokedFingerprints) {
                "owner_trust_revocation_state_mismatch"
            }
            require(input.available() == 0) { "owner_trust_record_trailing_data" }
            val validated = OwnerKeyTrustRules.validate(record.keyId, record.publicKeyPem, record.algorithm, record.securityLevel)
            require(validated.fingerprint == record.fingerprint) { "owner_trust_fingerprint_mismatch" }
            return DecodedTrustRecord(record, revokedFingerprints)
        }
    }

    private fun encryptionKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS = "owner_key_trust_v1"
        private const val RECORD = "encrypted_record"
        private const val KEY_ALIAS = "antigem.owner-trust.aes256.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val MAGIC = 0x41474F54
        private const val FORMAT = 1
        private const val MAX_REVOKED = 32
        private val AAD = "ai.antigem.owner-key-trust.v1".toByteArray(Charsets.UTF_8)
    }
}

data class TrustedOwnerKey(
    val keyId: String,
    val fingerprint: String,
    val publicKeyPem: String,
    val algorithm: String,
    val securityLevel: String,
    val trustedAtMillis: Long,
    val revoked: Boolean
)
