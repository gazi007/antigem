# Phase 1 — Android owner-key bridge milestone

Status: **P-256 JavaScript contract tested; native companion source built into a debug APK; device/runtime validation pending.**

## Cryptographic correction

The Android Keystore path now uses EC `secp256r1` with `SHA256withECDSA`, rather than assuming Ed25519 is supported by Android Keystore. Existing Ed25519 providers remain supported through an explicit algorithm allowlist. Policy envelope schema is version 2 and records the signature algorithm to prevent algorithm confusion.

## Policy engine changes

- `signature-verifier.mjs`: supports Ed25519 and P-256 ECDSA; enforces key type/curve and signature encoding.
- `owner-key-management.mjs`: includes signature algorithm in approval details and signed envelope; verifies provider signatures before returning an envelope.
- `android-keystore-provider.mjs`: P-256 native bridge contract; validates DER signature structure and security-level metadata.
- Broker accepts an explicit signature algorithm.
- Latest combined test suite: **71 passed, 0 failed, 0 skipped**.

## Native companion

Project: `android-companion/`

- Java Android app with owner-controlled AntiGem package/certificate pairing.
- Creates a per-use strong-biometric P-256 signing key only after the owner taps the creation button.
- Reports Keystore security level and refuses signing when the key is software-backed.
- Exported Activity Result contract supports key metadata and policy signing.
- Policy signing verifies payload size, SHA-256 digest, version and expiry, then displays the policy digest and requires explicit approval plus strong-biometric authentication.
- Private key is never exported. No network permission is declared.

## Build result

Built:
`android-companion/build/antigem-security-bridge-debug.apk`

- Android package: `com.antigem.ecosystem.bridge`
- Compile SDK: Android 37
- Min SDK: 30
- Target SDK: 35
- Debug APK signature verification: passed (APK Signature Scheme v3).
- APK size: 20,907 bytes.
- SHA-256: `aaea45010794e7c88daeb8c58bc9028e3b8da4e892d65182aae0af9b6ef317a7`.
- ADB reported no attached devices, so the APK was not installed.
- Build uses existing Termux Java/D8/AAPT2/zipalign/apksigner and an existing Android 37 platform JAR; no SDK installation was performed.

## Not yet done

- APK not installed or launched.
- No real Keystore key created.
- Biometric prompt and TEE/StrongBox level not device-tested.
- AntiGem source or app data not modified.
- AntiGem Activity Result launcher/JavaScript bridge is not yet integrated.
- Protected trust/revocation store, rotation and recovery are not complete.
- No policy execution or external component is yet governed by this engine.

The debug APK uses the local Android debug certificate and is for development testing only, not release distribution.
