# AntiGem Security Bridge — companion prototype

Status: **source implemented and debug APK built; device/runtime testing and AntiGem integration are pending.**

## Purpose

A small Android companion owns a hardware-backed P-256 signing key and asks the device owner to approve every policy signature. It is separate from AntiGem so AntiGem's existing installation, private files, settings, and Ubuntu chroot remain untouched.

## Android security design

- Android Keystore EC key on `secp256r1`.
- `SHA256withECDSA` signatures in standard ASN.1 DER encoding.
- Per-operation strong-biometric authentication using `BiometricPrompt.CryptoObject(Signature)`.
- Biometric enrollment invalidates the key.
- Security level is read from `KeyInfo`; signing is denied unless the key is in TEE or StrongBox. Software-backed keys are not accepted.
- Private key material is never exported.
- No network permission; no INTERNET permission.
- Key generation is owner-initiated from the companion UI, not triggered silently by AntiGem.

Google's Android Keystore documentation demonstrates EC signing with the AndroidKeyStore provider and KeyGenParameterSpec:
https://developer.android.com/privacy-and-security/keystore

## Pairing

1. Install and open the companion.
2. Tap **Pair / verify AntiGem**.
3. Review the installed `ai.antidev` package's current signing-certificate SHA-256 fingerprint.
4. Explicitly trust that installation.
5. Tap **Create / inspect owner key** and review the reported security level.

Pairing is stored in the companion's private SharedPreferences. The signing activity checks both the calling package and its current signing-certificate fingerprint on every request.

## Activity bridge contract

Package: `com.antigem.ecosystem.bridge`

Activity: `com.antigem.ecosystem.bridge.PolicySigningActivity`

The caller must use **startActivityForResult / Activity Result API**. The activity rejects calls without a caller identity and rejects packages other than the paired `ai.antidev` installation.

### Read key metadata

Action: `com.antigem.ecosystem.bridge.GET_KEY_INFO`

Successful result extras:
- `key_id`
- `public_key_pem`
- `security_level` (`strongbox` or `tee` for signing-capable keys)
- `signature_algorithm` = `SHA256withECDSA`

This action does not create a key. The owner must create it from the companion UI first.

### Sign a policy

Action: `com.antigem.ecosystem.bridge.SIGN_POLICY`

Request extras:
- `policy_payload_base64`: standard Base64 of the exact canonical JSON UTF-8 bytes.
- `policy_digest`: lowercase SHA-256 hex of those exact bytes.
- `policy_version`: must equal the JSON `version`.

The companion checks payload size, digest, version, and expiry; displays the version, expiry, digest, key identity and security level; then requires explicit approval and strong-biometric authentication.

Successful result extras:
- `key_id`
- `public_key_pem`
- `security_level`
- `signature_algorithm` = `SHA256withECDSA`
- `signature_base64`: DER-encoded ECDSA signature
- `policy_digest`

A cancelled or rejected request returns `RESULT_CANCELED` with an `error` extra. The caller must not treat missing or malformed results as approval.

## Build and verification

Build from Termux:

```sh
cd /mnt/termux300/termux/home/Projects/EcosystemFoundation/android-companion
sh build.sh
```

The script uses the already-present Android 37 platform stub JAR and Termux's existing `javac`, `d8`, `aapt2`, `zipalign`, and `apksigner`. It does not install packages or download an SDK.

Latest build output:
`build/antigem-security-bridge-debug.apk`

The APK is signed with the local Android **debug** keystore for development only. It is not a production/release APK.

## Not yet completed

- APK has not been installed or run on the Samsung device.
- Actual biometric prompt, Android Keystore key creation, TEE/StrongBox level and signing have not been device-tested.
- AntiGem debug source now contains a limited Activity Result smoke-test screen; it only reads key metadata and signs a harmless short-lived test payload.
- The Android Activity Result launcher is present in the debug settings screen; full device-side pairing and biometric signing tests remain pending.
- Protected trust/revocation storage, key rotation and recovery UX require further design.
- No production key has been created.
