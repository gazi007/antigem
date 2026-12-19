package com.antigem.ecosystem.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Bundle;
import android.security.keystore.KeyProperties;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SignatureException;
import java.time.Instant;
import java.util.concurrent.Executor;

public final class PolicySigningActivity extends Activity {
    public static final String ACTION_SIGN_POLICY = "com.antigem.ecosystem.bridge.SIGN_POLICY";
    public static final String ACTION_GET_KEY_INFO = "com.antigem.ecosystem.bridge.GET_KEY_INFO";
    public static final String EXTRA_PAYLOAD_BASE64 = "policy_payload_base64";
    public static final String EXTRA_POLICY_DIGEST = "policy_digest";
    public static final String EXTRA_POLICY_VERSION = "policy_version";
    private byte[] payload;
    private String digest;
    private String version;
    private String expiresAt;
    private String callerPackage;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            validateCaller();
            if (ACTION_GET_KEY_INFO.equals(getIntent().getAction())) {
                returnKeyInfo();
            } else if (ACTION_SIGN_POLICY.equals(getIntent().getAction())) {
                validateRequest();
                showApproval();
            } else {
                throw new SecurityException("unsupported_bridge_action");
            }
        } catch (Exception e) {
            finishError("request_rejected:" + e.getClass().getSimpleName());
        }
    }

    private void validateCaller() throws Exception {
        callerPackage = getCallingPackage();
        if (!"ai.antidev".equals(callerPackage)) throw new SecurityException("caller_not_antidev_or_not_started_for_result");
        String trustedPackage = getSharedPreferences("owner_trust", MODE_PRIVATE).getString("caller_package", "");
        String trustedFingerprint = getSharedPreferences("owner_trust", MODE_PRIVATE).getString("caller_fingerprint", "");
        if (!callerPackage.equals(trustedPackage) || trustedFingerprint.isEmpty()) throw new SecurityException("antidev_not_paired");
        if (!trustedFingerprint.equals(signingFingerprint(callerPackage))) throw new SecurityException("caller_certificate_changed");
    }

    private String signingFingerprint(String packageName) throws Exception {
        PackageInfo info = getPackageManager().getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
        if (info.signingInfo == null || info.signingInfo.getApkContentsSigners() == null ||
            info.signingInfo.getApkContentsSigners().length != 1) throw new SecurityException("ambiguous_caller_signing_identity");
        Signature signer = info.signingInfo.getApkContentsSigners()[0];
        return KeystoreSupport.hex(MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()));
    }


    private void returnKeyInfo() throws Exception {
        KeystoreSupport.KeyStatus key = KeystoreSupport.inspectOwnerKey();
        if (key == null) throw new IllegalStateException("owner_key_not_created");
        android.content.Intent data = new android.content.Intent();
        data.putExtra("key_id", key.keyId);
        data.putExtra("public_key_pem", key.publicKeyPem());
        data.putExtra("security_level", key.securityLevel);
        data.putExtra("signature_algorithm", "SHA256withECDSA");
        setResult(RESULT_OK, data);
        finish();
    }

    private void validateRequest() throws Exception {
        String encoded = getIntent().getStringExtra(EXTRA_PAYLOAD_BASE64);
        digest = getIntent().getStringExtra(EXTRA_POLICY_DIGEST);
        version = getIntent().getStringExtra(EXTRA_POLICY_VERSION);
        if (encoded == null || encoded.length() > 180000 || digest == null || !digest.matches("[a-f0-9]{64}") ||
            version == null || version.trim().isEmpty()) throw new IllegalArgumentException("missing_or_oversized_policy");
        payload = Base64.decode(encoded, Base64.DEFAULT);
        if (payload.length == 0 || payload.length > 131072) throw new IllegalArgumentException("policy_size_out_of_range");
        String actual = KeystoreSupport.hex(MessageDigest.getInstance("SHA-256").digest(payload));
        if (!actual.equals(digest)) throw new SecurityException("policy_digest_mismatch");
        JSONObject policy = new JSONObject(new String(payload, StandardCharsets.UTF_8));
        if (!version.equals(policy.getString("version"))) throw new SecurityException("policy_version_mismatch");
        expiresAt = policy.getString("expiresAt");
        if (!Instant.parse(expiresAt).isAfter(Instant.now())) throw new SecurityException("policy_expired");
    }

    private void showApproval() throws Exception {
        KeystoreSupport.KeyStatus key = KeystoreSupport.inspectOwnerKey();
        if (key == null) throw new IllegalStateException("owner_key_not_created");
        if (!"tee".equals(key.securityLevel) && !"strongbox".equals(key.securityLevel)) {
            throw new SecurityException("hardware_backed_keystore_required_security_level_" + key.securityLevel);
        }
        new AlertDialog.Builder(this)
            .setTitle("Approve AntiGem policy?")
            .setMessage("Caller: " + callerPackage + "\nPolicy: " + version + "\nExpires: " + expiresAt +
                "\nSHA-256: " + digest + "\nKey: " + key.keyId + "\nSecurity: " + key.securityLevel +
                "\n\nThis signs the exact policy bytes shown by their digest. Continue only if you initiated this change.")
            .setNegativeButton("Deny", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dialog, int which) { finishError("owner_denied"); }
            })
            .setPositiveButton("Authenticate & sign", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dialog, int which) { authenticateAndSign(); }
            })
            .setOnCancelListener(new DialogInterface.OnCancelListener() {
                @Override public void onCancel(DialogInterface dialog) { finishError("owner_cancelled"); }
            })
            .show();
    }

    private void authenticateAndSign() {
        try {
            KeystoreSupport.KeyStatus key = KeystoreSupport.inspectOwnerKey();
            java.security.Signature signature = java.security.Signature.getInstance("SHA256withECDSA");
            signature.initSign(key.privateKey);
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                .setTitle("Authorize AntiGem policy signing")
                .setSubtitle("Confirm with a strong biometric")
                .setAllowedAuthenticators(KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setConfirmationRequired(true)
                .setNegativeButton("Cancel", getMainExecutor(), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { finishError("biometric_cancelled"); }
                })
                .build();
            prompt.authenticate(new BiometricPrompt.CryptoObject(signature), null, getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        try {
                            java.security.Signature authorized = result.getCryptoObject().getSignature();
                            authorized.update(payload);
                            byte[] signed = authorized.sign();
                            KeystoreSupport.KeyStatus current = KeystoreSupport.inspectOwnerKey();
                            android.content.Intent data = new android.content.Intent();
                            data.putExtra("key_id", current.keyId);
                            data.putExtra("public_key_pem", current.publicKeyPem());
                            data.putExtra("security_level", current.securityLevel);
                            data.putExtra("signature_algorithm", "SHA256withECDSA");
                            data.putExtra("signature_base64", Base64.encodeToString(signed, Base64.NO_WRAP));
                            data.putExtra("policy_digest", digest);
                            setResult(RESULT_OK, data);
                            finish();
                        } catch (Exception e) { finishError("signing_failed:" + e.getClass().getSimpleName()); }
                    }
                    @Override public void onAuthenticationError(int code, CharSequence message) {
                        finishError("biometric_error_" + code);
                    }
                    @Override public void onAuthenticationFailed() {
                        // Keep the prompt open; the platform permits another attempt.
                    }
                });
        } catch (Exception e) {
            finishError("authentication_setup_failed:" + e.getClass().getSimpleName());
        }
    }

    private void finishError(String reason) {
        android.content.Intent data = new android.content.Intent();
        data.putExtra("error", reason);
        setResult(RESULT_CANCELED, data);
        finish();
    }
}
