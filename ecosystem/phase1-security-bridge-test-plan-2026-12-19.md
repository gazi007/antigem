# Security Bridge — Verification Plan

Date: 2026-12-19
Scope: development integration (`ai.antidev`) and companion package `com.antigem.ecosystem.bridge` only. This plan does not authorize installation, signing of live policy, or activation of the policy gateway.

## A. Pure validation tests (host/JVM unit tests)

- Accept valid P-256 SubjectPublicKeyInfo PEM with matching owner key ID.
- Reject malformed PEM, oversized PEM, wrong algorithm, wrong curve, invalid key ID and mismatched key ID.
- Reject unsupported security-level values.
- Verify fingerprint calculation is deterministic and uses the exact canonical public-key representation used by the companion.

## B. Trust-store persistence tests (Android Keystore instrumentation)

- First read with no record returns no trusted key.
- Explicit enrollment persists the exact validated key and metadata.
- Reopening the store reads the same record.
- Re-enrolling the same active key is idempotent.
- A different key cannot replace an active key without explicit revocation.
- Revocation makes `matches` false and remains recorded after reopening.
- A revoked fingerprint cannot be re-enrolled.
- A new key can be enrolled only after the previous key is revoked.
- Tampered ciphertext, malformed record, missing Keystore key and invalid revocation history fail closed.
- Persistence failure does not report enrollment/revocation success.

## C. Companion identity and caller authorization

- Accept only the explicitly paired `ai.antidev` caller.
- Reject other package names, missing Activity Result caller identity, changed caller certificate and ambiguous signer sets.
- AntiGem accepts only the pinned companion signing-certificate digest.
- Verify the pinned digest against the exact companion APK artifact before any device test.
- Confirm the release package `ai.antigem` remains outside this debug-only pairing.

## D. Companion key and biometric tests (physical Android device required)

- Owner must explicitly initiate key creation.
- Confirm key algorithm/curve is P-256 and signing algorithm is SHA256withECDSA.
- Confirm reported security level is TEE or StrongBox; software-backed keys are rejected.
- Confirm signing requires strong biometric authentication for each operation.
- Denial, cancellation, lockout, unavailable biometric and biometric-enrollment invalidation all fail closed.
- Private key material is never returned to AntiGem.

## E. Request/response protocol tests

- Accept only the supported action and required extras.
- Reject missing, oversized, malformed or empty payloads.
- Reject digest mismatch, version mismatch, malformed JSON and expired payloads.
- Require explicit owner approval before signing.
- AntiGem rejects missing result data, wrong key metadata, wrong digest, malformed signature and invalid ECDSA signature.
- AntiGem accepts a signature only when the returned owner key matches the locally enrolled, non-revoked key.
- The smoke-test payload remains non-live: it must never be activated, published or persisted as policy.

## F. Build and release gates

- Compile and run Android unit tests through the approved GitHub Actions workflow.
- Keep the package identity `ai.antidev`; never replace `ai.antigem`.
- Do not install either APK until explicitly authorized.
- After authorization, install the companion and debug app side-by-side and perform the physical-device tests above.
- Do not configure the trusted policy broker or enable agent/model execution until all applicable checks pass and enforcement coverage is reviewed.

## Current evidence and gaps

- Companion debug APK signature was verified locally; its SHA-256 certificate digest matches the AntiGem source pin.
- Owner-key validation rules have a unit-test file.
- Trust-store persistence/revocation/rotation tests do not yet exist.
- No successful Kotlin compile of the latest uncommitted AntiGem source has been captured.
- No companion install, real biometric, TEE/StrongBox or end-to-end Activity Result test has been performed.
