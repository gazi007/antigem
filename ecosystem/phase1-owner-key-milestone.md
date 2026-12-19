# Phase 1 — Owner key and approval contract

## Delivered
- Added an injected owner-key-provider contract.
- Added explicit owner approval before policy signing.
- Added deterministic public-key fingerprints.
- Added signed policy envelopes.
- Added trust-list verification with key ID, fingerprint, and revocation checks.
- Added fail-closed behavior for missing/negative/throwing approval, expired policies, malformed signatures, untrusted keys, revoked keys, and tampering.
- Added tests using ephemeral in-memory Ed25519 keys only.

## Not delivered / production blockers
- No private key was generated or persisted.
- No production Android Keystore bridge exists in this Termux-only workspace.
- No protected trust store or approval UI exists.
- No key rotation ceremony or persistent revocation service exists.
- No live adapter or enforcement connection exists.

Production key material must not be stored on the shared ext4/SD workspace. The next implementation needs an Android app/Keystore host integration or another protected OS keystore, followed by a reviewed trust-store design.
