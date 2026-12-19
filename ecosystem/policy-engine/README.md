# Shared Policy Engine — Prototype

Run the complete Node.js built-in test suite from this directory:

```sh
node --test tests.mjs registry-validator.tests.mjs adapter-contract.tests.mjs policy-broker.tests.mjs owner-key-management.tests.mjs android-keystore-provider.tests.mjs
```

## Implemented
- Deterministic canonical JSON and explicit Ed25519 / P-256 ECDSA signature verification.
- Strict component-registry metadata validation.
- Fail-closed policy evaluation and in-process broker prototype.
- Explicit handler registration and capability binding.
- Owner approval before signing, with a SHA-256 digest of the exact immutable policy snapshot shown to the approver.
- Version 2 signed policy envelopes containing an explicit signature algorithm.
- Public-key fingerprints, trusted-key matching and revocation checks.
- Android P-256 adapter contract with strict DER signature validation and an in-memory test bridge.
- Tests for policy mutation during approval, tampering, expiry, untrusted/revoked keys, algorithm confusion, and P-256 bridge integration.
- No third-party Node dependencies.

## Critical trust boundary
The JavaScript owner-key module accepts an injected key provider and approval callback. It does not create or persist private keys. The Android companion prototype is a separate native host and stores its signing key in Android Keystore only after explicit owner action. Production trust and revocation records still need protected host storage. Never store a production private key on shared ext4.

## Broker limitations
- Library prototype, not a daemon or OS-level security boundary.
- Owner approval, protected trust store, rotation/revocation persistence, and offline recovery are not fully connected.
- Registered functions are trusted host code, not sandboxed.
- No shell strings are accepted and no processes are spawned.
- No AntiGem, Termux shell, root, Linux runtime, provider, agent, or Hacking adapter is connected.

## Android bridge
See `../android-companion/README.md` and `../phase1-android-keystore-bridge-contract.md`. The native app has been compiled and APK-signature-verified, but not installed or runtime-tested. Its Activity Result interface still needs to be connected inside AntiGem.
