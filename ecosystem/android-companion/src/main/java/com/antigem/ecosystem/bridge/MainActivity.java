package com.antigem.ecosystem.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.DialogInterface;
import android.view.View;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.security.MessageDigest;

public final class MainActivity extends Activity {
    private static final String ANTIGEM_PACKAGE = "ai.antidev";
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(36, 48, 36, 36);
        TextView title = new TextView(this);
        title.setText("AntiGem Security Bridge");
        title.setTextSize(24);
        layout.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView intro = new TextView(this);
        intro.setText("Owner-controlled policy signing. The private key remains inside Android Keystore. This companion does not read or modify AntiGem's private app data.");
        intro.setTextSize(16);
        layout.addView(intro, spaced());
        status = new TextView(this);
        status.setTextSize(14);
        layout.addView(status, spaced());
        Button pair = new Button(this);
        pair.setText("Pair / verify AntiGem debug build");
        pair.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pairAntiGem(); } });
        layout.addView(pair, spaced());
        Button unpair = new Button(this);
        unpair.setText("Forget AntiGem pairing");
        unpair.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Forget AntiGem pairing?")
                    .setMessage("This removes the trusted caller identity from this companion. It does not delete the owner signing key.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Forget pairing", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) {
                            getSharedPreferences("owner_trust", MODE_PRIVATE).edit().clear().apply();
                            refreshStatus();
                        }
                    }).show();
            }
        });
        layout.addView(unpair, spaced());
        Button key = new Button(this);
        key.setText("Create / inspect owner key");
        key.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { createOrInspectKey(); } });
        layout.addView(key, spaced());
        Button refresh = new Button(this);
        refresh.setText("Refresh status");
        refresh.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { refreshStatus(); } });
        layout.addView(refresh, spaced());
        setContentView(layout);
        refreshStatus();
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = 24;
        return p;
    }

    private void pairAntiGem() {
        try {
            String fingerprint = signingFingerprint(ANTIGEM_PACKAGE);
            new AlertDialog.Builder(this)
                .setTitle("Trust AntiGem debug build?")
                .setMessage("Package: " + ANTIGEM_PACKAGE + "\nSigning certificate SHA-256:\n" + fingerprint +
                    "\n\nOnly this installed ai.antidev signing identity will be allowed to request owner signatures. You can revoke pairing by clearing this companion's app data.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Trust this installation", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        getSharedPreferences("owner_trust", MODE_PRIVATE).edit()
                            .putString("caller_package", ANTIGEM_PACKAGE)
                            .putString("caller_fingerprint", fingerprint).apply();
                        refreshStatus();
                    }
                }).show();
        } catch (Exception e) {
            showError("AntiGem is not available or its signing identity could not be read: " + e.getClass().getSimpleName());
        }
    }

    private String signingFingerprint(String packageName) throws Exception {
        PackageInfo info = getPackageManager().getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
        if (info.signingInfo == null || info.signingInfo.getApkContentsSigners() == null ||
            info.signingInfo.getApkContentsSigners().length != 1) throw new IllegalStateException("Expected one current app signing certificate");
        Signature signer = info.signingInfo.getApkContentsSigners()[0];
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray());
        return KeystoreSupport.hex(digest);
    }

    private void createOrInspectKey() {
        try {
            KeystoreSupport.KeyStatus result = KeystoreSupport.ensureOwnerKey();
            new AlertDialog.Builder(this)
                .setTitle("Owner key status")
                .setMessage("Key ID: " + result.keyId + "\nSecurity level: " + result.securityLevel +
                    "\nAlgorithm: SHA256withECDSA / secp256r1\nAuthentication: strong biometric required for every signature.\n\nNo private-key export or backup is available.")
                .setPositiveButton("OK", null).show();
            refreshStatus();
        } catch (Exception e) {
            showError("Key creation/inspection failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void refreshStatus() {
        String packageName = getSharedPreferences("owner_trust", MODE_PRIVATE).getString("caller_package", "");
        String fingerprint = getSharedPreferences("owner_trust", MODE_PRIVATE).getString("caller_fingerprint", "");
        String keyState;
        try {
            KeystoreSupport.KeyStatus key = KeystoreSupport.inspectOwnerKey();
            keyState = key == null ? "Not created" : key.keyId + " (" + key.securityLevel + ")";
        } catch (Exception e) { keyState = "Unavailable (" + e.getClass().getSimpleName() + ")"; }
        status.setText("Paired caller: " + (packageName.isEmpty() ? "None" : packageName) +
            "\nCertificate: " + (fingerprint.isEmpty() ? "Not paired" : fingerprint.substring(0, Math.min(24, fingerprint.length())) + "…") +
            "\nOwner key: " + keyState +
            "\n\nSigning remains unavailable until AntiGem is paired and a hardware-backed key is present.");
    }

    private void showError(String message) {
        new AlertDialog.Builder(this).setTitle("Not completed").setMessage(message).setPositiveButton("OK", null).show();
    }
}
