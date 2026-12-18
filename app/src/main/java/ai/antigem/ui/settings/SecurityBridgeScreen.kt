package ai.antigem.ui.settings

import android.app.Activity
import android.content.Intent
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

/**
 * AntiGem → Security Bridge. This screen only requests key metadata or signs a short-lived, fixed smoke-test
 * payload. It never submits a live policy or changes the Policy Engine's active policy.
 */
@Composable
internal fun SecurityBridgeScreen() {
    val context = LocalContext.current
    val isIntegrationTarget = context.packageName == "ai.antidev"
    var pendingAction by remember { mutableStateOf("none") }
    var status by remember { mutableStateOf("Not checked yet.") }
    var keyDetails by remember { mutableStateOf<String?>(null) }
    var pendingPayload by remember { mutableStateOf<ByteArray?>(null) }
    var pendingDigest by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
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

        keyDetails = "Key: $keyId\nSecurity: $securityLevel\nAlgorithm: $algorithm"
        if (pendingAction == "inspect") {
            status = "Key metadata received and hardware security level confirmed."
        } else if (pendingAction == "sign") {
            try {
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
                status = "PASS — owner-approved test signature verified locally. No live policy was changed."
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
            "Inspect the paired owner's hardware-backed key and run a harmless signing test. " +
                "This page cannot activate or publish a real policy.",
            style = MaterialTheme.typography.bodyMedium
        )
        if (!isIntegrationTarget) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "This build uses package ${context.packageName}. The companion must be paired to ai.antidev, " +
                        "so bridge requests are disabled in this debug build.",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        keyDetails?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text(status, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = {
                pendingAction = "inspect"
                status = "Waiting for the companion key inspection result…"
                launcher.launch(Intent().setClassName(BRIDGE_PACKAGE, BRIDGE_ACTIVITY).setAction(ACTION_GET_KEY_INFO))
            },
            enabled = isIntegrationTarget && pendingAction == "none",
            modifier = Modifier.fillMaxWidth()
        ) { Text("Inspect owner key") }
        Button(
            onClick = {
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
                launcher.launch(intent)
            },
            enabled = isIntegrationTarget && pendingAction == "none",
            modifier = Modifier.fillMaxWidth()
        ) { Text("Run owner-approved signing test") }
    }
}


private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
