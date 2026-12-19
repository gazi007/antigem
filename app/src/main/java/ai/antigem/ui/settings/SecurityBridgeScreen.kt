package ai.antigem.ui.settings

import ai.antigem.data.security.OwnerKeyTrustRules
import ai.antigem.data.security.OwnerKeyTrustStore
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.Instant

private const val BRIDGE_PACKAGE = "com.antigem.ecosystem.bridge"
private const val BRIDGE_ACTIVITY = "$BRIDGE_PACKAGE.PolicySigningActivity"
private const val ACTION_GET_KEY_INFO = "$BRIDGE_PACKAGE.GET_KEY_INFO"
private const val ACTION_SIGN_POLICY = "$BRIDGE_PACKAGE.SIGN_POLICY"
private const val EXTRA_PAYLOAD_BASE64 = "policy_payload_base64"
private const val EXTRA_POLICY_DIGEST = "policy_digest"
private const val EXTRA_POLICY_VERSION = "policy_version"

// SHA-256 certificate digest verified from the locally built companion APK (debug identity).
private const val BRIDGE_CERT_SHA256 = "fcb0f7152826a3c8def70fd532554a9bc25aed26a5bd61c2f08272d42444c6b3"

/**
 * AntiGem → Security Bridge. The companion certificate and owner key must both be trusted before
 * the smoke-test signing operation is enabled. No live policy is submitted or activated here.
 */
@Composable
internal fun SecurityBridgeScreen() {
    val context = LocalContext.current
    val isIntegrationTarget = context.packageName in setOf("ai.antidev", "ai.antide2")
    val trustStore = remember(context) { OwnerKeyTrustStore(context) }
    var pendingAction by remember { mutableStateOf("none") }
    var status by remember { mutableStateOf("Not checked yet.") }
    var keyDetails by remember { mutableStateOf<String?>(null) }
    var pendingPayload by remember { mutableStateOf<ByteArray?>(null) }
    var pendingDigest by remember { mutableStateOf<String?>(null) }
    var ownerKeyId by remember { mutableStateOf<String?>(null) }
    var ownerPublicPem by remember { mutableStateOf<String?>(null) }
    var ownerAlgorithm by remember { mutableStateOf<String?>(null) }
    var ownerSecurityLevel by remember { mutableStateOf<String?>(null) }
    var keyTrusted by remember { mutableStateOf(false) }
    var keyRevoked by remember { mutableStateOf(false) }
    var rotationBlocked by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (!hasTrustedBridgeCertificate(context)) {
            status = "Rejected: the installed companion signing certificate does not match the pinned development companion."
            pendingPayload = null
            pendingDigest = null
            pendingAction = "none"
            return@rememberLauncherForActivityResult
        }
        if (result.resultCode != Activity.RESULT_OK) {
            val reason = result.data?.getStringExtra("error") ?: "Request cancelled or rejected."
            status = "Not approved: $reason"
            pendingPayload = null
            pendingDigest = null
            pendingAction = "none"
            return@rememberLauncherForActivityResult
        }

        val data = result.data
        if (data == null) {
            status = "Rejected: missing result data."
            pendingPayload = null
            pendingDigest = null
            pendingAction = "none"
            return@rememberLauncherForActivityResult
        }

        val keyId = data.getStringExtra("key_id")
        val publicPem = data.getStringExtra("public_key_pem")
        val securityLevel = data.getStringExtra("security_level")
        val algorithm = data.getStringExtra("signature_algorithm")
        if (keyId.isNullOrBlank() || publicPem.isNullOrBlank() ||
            algorithm != "SHA256withECDSA" ||
            (securityLevel != "tee" && securityLevel != "strongbox")) {
            status = "Rejected: incomplete key metadata or unsupported security level."
            pendingPayload = null
            pendingDigest = null
            pendingAction = "none"
            return@rememberLauncherForActivityResult
        }

        ownerKeyId = keyId
        ownerPublicPem = publicPem
        ownerAlgorithm = algorithm
        ownerSecurityLevel = securityLevel
        keyTrusted = runCatching {
            trustStore.matches(keyId, publicPem, algorithm, securityLevel)
        }.getOrDefault(false)
        val fingerprint = runCatching {
            OwnerKeyTrustRules.validate(keyId, publicPem, algorithm, securityLevel).fingerprint
        }.getOrElse {
            status = "Rejected: owner public key validation failed."
            pendingPayload = null
            pendingDigest = null
            pendingAction = "none"
            return@rememberLauncherForActivityResult
        }
        val storedKey = runCatching { trustStore.current() }.getOrNull()
        keyRevoked = storedKey?.let { it.fingerprint == fingerprint && it.revoked } == true
        rotationBlocked = storedKey != null && !storedKey.revoked && storedKey.fingerprint != fingerprint
        keyDetails = "Key: $keyId\nFingerprint: $fingerprint\nSecurity: $securityLevel\nAlgorithm: $algorithm"

        if (pendingAction == "inspect") {
            status = when {
                keyTrusted -> "Owner key matches the locally pinned, non-revoked key."
                keyRevoked -> "This owner key has been revoked on this device. It cannot be trusted again."
                rotationBlocked -> "A different owner key is already trusted. Revoke it explicitly before enrolling this replacement key."
                else -> "Key metadata received, but this owner key is not trusted yet. Review the fingerprint and explicitly trust it below."
            }
        } else if (pendingAction == "sign") {
            try {
                if (!keyTrusted) throw SecurityException("The returned owner key is not the locally trusted key.")
                val expectedDigest = pendingDigest
                val returnedDigest = data.getStringExtra("policy_digest")
                val signatureText = data.getStringExtra("signature_base64")
                val payload = pendingPayload
                if (expectedDigest == null || payload == null || returnedDigest != expectedDigest ||
                    signatureText.isNullOrBlank()) {
                    throw SecurityException("Signature response did not match the test request.")
                }
                val encodedKey = publicPem
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replace("\\s".toRegex(), "")
                val keyBytes = Base64.decode(encodedKey, Base64.DEFAULT)
                val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
                val verifier = Signature.getInstance("SHA256withECDSA")
                verifier.initVerify(publicKey)
                verifier.update(payload)
                val signatureBytes = Base64.decode(signatureText, Base64.DEFAULT)
                if (!verifier.verify(signatureBytes)) {
                    throw SecurityException("ECDSA signature verification failed.")
                }
                status = "PASS — owner-approved test signature verified against the pinned owner key. No live policy was changed."
            } catch (error: Exception) {
                status = "FAIL — ${error.message ?: error.javaClass.simpleName}"
            } finally {
                pendingPayload = null
                pendingDigest = null
            }
        }
        pendingAction = "none"
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AntiGem Security Bridge", style = MaterialTheme.typography.titleLarge)
        Text(
            "The companion app certificate and hardware-backed owner key must both be trusted before a signing test. " +
                "This page cannot activate or publish a real policy.",
            style = MaterialTheme.typography.bodyMedium
        )
        if (!isIntegrationTarget) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "This build uses package ${context.packageName}. The development companion supports explicitly paired ai.antidev and ai.antide2 builds only. " +
                        "Production ai.antigem remains disabled until a separately release-signed companion and production certificate pin are provisioned.",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        keyDetails?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text(status, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = {
                if (!hasTrustedBridgeCertificate(context)) {
                    status = "Blocked: companion is missing or its signing certificate is not the pinned development identity."
                    return@OutlinedButton
                }
                pendingAction = "inspect"
                status = "Waiting for the companion key inspection result…"
                runCatching {
                    launcher.launch(Intent().setClassName(BRIDGE_PACKAGE, BRIDGE_ACTIVITY).setAction(ACTION_GET_KEY_INFO))
                }.onFailure {
                    pendingAction = "none"
                    status = "Could not open the pinned companion: ${it.javaClass.simpleName}"
                }
            },
            enabled = isIntegrationTarget && pendingAction == "none",
            modifier = Modifier.fillMaxWidth()
        ) { Text("Inspect owner key") }

        if (rotationBlocked) {
            OutlinedButton(
                onClick = {
                    try {
                        if (trustStore.revokeCurrent()) {
                            rotationBlocked = false
                            keyTrusted = false
                            keyRevoked = false
                            status = "Previous owner key revoked. Inspect again, then explicitly trust the replacement key."
                        } else {
                            status = "The previous owner key could not be revoked."
                        }
                    } catch (error: Exception) {
                        status = "Key rotation blocked safely: " + (error.message ?: error.javaClass.simpleName)
                    }
                },
                enabled = pendingAction == "none",
                modifier = Modifier.fillMaxWidth()
            ) { Text("Revoke previous owner key before rotation") }
        }

        if (ownerKeyId != null && ownerPublicPem != null && !keyTrusted && !keyRevoked && !rotationBlocked) {
            OutlinedButton(
                onClick = {
                    try {
                        trustStore.trust(
                            ownerKeyId!!,
                            ownerPublicPem!!,
                            ownerAlgorithm ?: "",
                            ownerSecurityLevel ?: ""
                        )
                        keyTrusted = true
                        status = "Owner key pinned in this AntiGem installation's Android Keystore-protected trust store."
                    } catch (error: Exception) {
                        status = "Trust enrollment rejected: ${error.message ?: error.javaClass.simpleName}"
                    }
                },
                enabled = isIntegrationTarget && pendingAction == "none",
                modifier = Modifier.fillMaxWidth()
            ) { Text("Trust this owner key on this device") }
        }

        if (keyTrusted) {
            OutlinedButton(
                onClick = {
                    try {
                        if (trustStore.revokeCurrent()) {
                            keyTrusted = false
                            keyRevoked = true
                            status = "Owner key revoked. Signing is now blocked."
                        } else {
                            status = "No active owner key was available to revoke."
                        }
                    } catch (error: Exception) {
                        status = "Revocation failed closed: " + (error.message ?: error.javaClass.simpleName)
                    }
                },
                enabled = pendingAction == "none",
                modifier = Modifier.fillMaxWidth()
            ) { Text("Revoke trusted owner key") }
        }

        Button(
            onClick = {
                if (!hasTrustedBridgeCertificate(context)) {
                    status = "Blocked: companion signing certificate is not trusted."
                    return@Button
                }
                val keyId = ownerKeyId
                val publicPem = ownerPublicPem
                val algorithm = ownerAlgorithm
                val securityLevel = ownerSecurityLevel
                val trusted = runCatching {
                    keyId != null && publicPem != null && algorithm != null && securityLevel != null &&
                        trustStore.matches(keyId, publicPem, algorithm, securityLevel)
                }.getOrDefault(false)
                if (!trusted) {
                    keyTrusted = false
                    status = "Blocked: inspect and explicitly trust the owner key before requesting a signature."
                    return@Button
                }
                val version = "bridge-smoke-test-v1"
                val expiresAt = Instant.ofEpochMilli(System.currentTimeMillis() + 5 * 60_000L).toString()
                val payload = """{"expiresAt":"$expiresAt","version":"$version"}""".toByteArray(Charsets.UTF_8)
                val digest = MessageDigest.getInstance("SHA-256").digest(payload).toHex()
                pendingPayload = payload
                pendingDigest = digest
                pendingAction = "sign"
                status = "Waiting for owner approval and strong biometric authentication…"
                val intent = Intent().setClassName(BRIDGE_PACKAGE, BRIDGE_ACTIVITY)
                    .setAction(ACTION_SIGN_POLICY)
                    .putExtra(EXTRA_PAYLOAD_BASE64, Base64.encodeToString(payload, Base64.NO_WRAP))
                    .putExtra(EXTRA_POLICY_DIGEST, digest)
                    .putExtra(EXTRA_POLICY_VERSION, version)
                runCatching { launcher.launch(intent) }.onFailure {
                    pendingPayload = null
                    pendingDigest = null
                    pendingAction = "none"
                    status = "Could not start signing request: ${it.javaClass.simpleName}"
                }
            },
            enabled = isIntegrationTarget && pendingAction == "none",
            modifier = Modifier.fillMaxWidth()
        ) { Text("Run owner-approved signing test") }
    }
}

@Suppress("DEPRECATION")
private fun hasTrustedBridgeCertificate(context: Context): Boolean = runCatching {
    val packageManager = context.packageManager
    @Suppress("DEPRECATION")
    val info = if (Build.VERSION.SDK_INT >= 33) {
        packageManager.getPackageInfo(
            BRIDGE_PACKAGE,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        )
    } else {
        packageManager.getPackageInfo(BRIDGE_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
    }
    val signatures = if (Build.VERSION.SDK_INT >= 28) {
        info.signingInfo?.apkContentsSigners
    } else {
        info.signatures
    } ?: return@runCatching false
    if (signatures.size != 1) return@runCatching false
    MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()).toHex() == BRIDGE_CERT_SHA256
}.getOrDefault(false)

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
