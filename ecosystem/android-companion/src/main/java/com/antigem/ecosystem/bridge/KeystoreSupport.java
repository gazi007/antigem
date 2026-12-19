package com.antigem.ecosystem.bridge;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

public final class KeystoreSupport {
    public static final String ALIAS = "antigem.ecosystem.owner-policy.p256.v1";
    private KeystoreSupport() {}

    public static final class KeyStatus {
        public final String keyId;
        public final String securityLevel;
        public final PublicKey publicKey;
        public final PrivateKey privateKey;
        KeyStatus(String id, String level, PublicKey pub, PrivateKey priv) {
            keyId = id; securityLevel = level; publicKey = pub; privateKey = priv;
        }
        public String publicKeyPem() {
            return "-----BEGIN PUBLIC KEY-----\n" +
                Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(publicKey.getEncoded()) +
                "\n-----END PUBLIC KEY-----";
        }
    }

    public static KeyStatus ensureOwnerKey() throws Exception {
        KeyStore store = loadStore();
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .build();
            generator.initialize(spec);
            generator.generateKeyPair();
        }
        return inspectOwnerKey();
    }

    public static KeyStatus inspectOwnerKey() throws Exception {
        KeyStore store = loadStore();
        if (!store.containsAlias(ALIAS)) return null;
        PrivateKey privateKey = (PrivateKey) store.getKey(ALIAS, null);
        java.security.cert.Certificate cert = store.getCertificate(ALIAS);
        if (privateKey == null || cert == null) throw new IllegalStateException("Keystore entry incomplete");
        PublicKey publicKey = cert.getPublicKey();
        KeyInfo info = KeyFactory.getInstance(privateKey.getAlgorithm(), "AndroidKeyStore")
            .getKeySpec(privateKey, KeyInfo.class);
        String level;
        if (Build.VERSION.SDK_INT >= 31) {
            int securityLevel = info.getSecurityLevel();
            if (securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX) level = "strongbox";
            else if (securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT) level = "tee";
            else if (securityLevel == KeyProperties.SECURITY_LEVEL_SOFTWARE) level = "software";
            else level = "unknown";
        } else {
            level = info.isInsideSecureHardware() ? "tee" : "software";
        }
        String keyId = "antigem-owner-p256-" + hex(MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded())).substring(0, 24);
        return new KeyStatus(keyId, level, publicKey, privateKey);
    }

    public static KeyStore loadStore() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }

    public static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return out.toString();
    }
}
