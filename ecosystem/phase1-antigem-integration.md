# Phase 1 — AntiGem Security Bridge integration

Status: **source integration scaffold added; compile and device-to-app verification pending.**

## Scope

The upstream AntiGem checkout is at:

`upstream/antigem`

The checkout was clean before this integration. Two source changes were made:

- Added `app/src/main/java/ai/antigem/ui/settings/SecurityBridgeScreen.kt`.
- Added a Settings section, route, and menu row in `app/src/main/java/ai/antigem/ui/settings/SettingsDialog.kt`.

The new Settings page provides two explicit operations:

1. **Inspect owner key** — asks the installed companion for key ID, public key, signature algorithm, and hardware security level.
2. **Run owner-approved signing test** — sends a fixed, short-lived smoke-test payload, requests explicit companion approval and strong biometric authentication, then verifies the returned ECDSA signature locally against the returned public key.

The smoke-test payload is not a live policy. It is not written to the Policy Engine, activated, published, or persisted. The returned signature is not persisted.

## Package identity safeguard

The companion is paired to the installed release package `ai.antigem`. The upstream debug build changes its package ID to `ai.antidev`; therefore the new page disables bridge requests in debug builds. This prevents a debug build from impersonating the paired release package or silently changing the companion's trust relationship.

No release build was run. No signing key, release configuration, updater, private app data, Ubuntu chroot, provider, agent, or existing AntiGem setting was modified.

## Verification

- The upstream checkout was clean before the two intended source edits.
- `git diff --check` passed after the edits.
- Debug Kotlin compile was attempted. The offline attempt stopped because the Foojay toolchain resolver plugin was not cached.
- A normal dependency-resolution compile was then attempted; Gradle's task-graph configuration exceeded the terminal execution deadline. No Kotlin compile result was produced.
- No emulator or ADB device test was run.
- The companion's TEE level is user-reported; the new AntiGem page must independently query it before the bridge can be considered verified.

## Remaining gates

1. Complete a successful debug Kotlin compile without changing shared dependencies.
2. Review the source diff and ensure no unrelated upstream files changed.
3. Build/install only through a separately approved, release-identity-preserving process; never replace the installed AntiGem with `ai.antidev`.
4. On the installed `ai.antigem` app, inspect key metadata and run the owner-approved smoke test.
5. Independently verify the returned signature in the Policy Engine.
6. Only after these checks should the adapter be considered operational. Real policy signing and activation remain disabled.
