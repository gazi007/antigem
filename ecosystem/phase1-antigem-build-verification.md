# AntiGem bridge integration — build verification checkpoint

Date: 2026-12-18

## Source changes

The isolated integration scaffold remains limited to these two files in `upstream/antigem`:

- `app/src/main/java/ai/antigem/ui/settings/SettingsDialog.kt`
- `app/src/main/java/ai/antigem/ui/settings/SecurityBridgeScreen.kt`

The companion contract was checked against its implementation:

- Explicit activity: `com.antigem.ecosystem.bridge.PolicySigningActivity`
- Actions: `com.antigem.ecosystem.bridge.GET_KEY_INFO` and `com.antigem.ecosystem.bridge.SIGN_POLICY`
- Extras and result fields match the companion implementation.
- Security-level values are lowercase `tee` and `strongbox`.
- The activity is exported and checks the caller's package/certificate pairing.
- The test payload is short-lived and is not a live policy.

## Build attempt

The Gradle debug Kotlin compile was advanced through project configuration, resource generation, and the terminal-emulator Java compile. It reached `:app:compileDebugKotlin`, but the terminal execution deadline expired while the Kotlin compiler daemon was still consuming CPU. No successful Kotlin compile result was returned, and no APK was produced.

Build-environment limitations found:

- The checkout's Foojay toolchain resolver plugin is not cached; local Java 21 is already installed.
- The available SDK overlay has platform 37.2-ext24 and Build Tools 37.0.0, while upstream asks for compile SDK 37.1 and Build Tools 36.0.0.
- The Android NDK is not installed.
- Maven dependencies required for the complete app build were not all cached offline.
- The local Termux AAPT2 binary was used as a compile-only override during the final offline attempt.

Temporary build-only overrides were applied for compile checks and then restored. Verification confirmed:

- Original `settings.gradle.kts`, `app/build.gradle.kts`, and `termux-terminal-emulator-build/build.gradle.kts` are restored.
- Temporary SDK alias and recovery directory are absent.
- `git diff --check` passes.
- Only the two intended AntiGem source files are modified/untracked.
- No release APK was built or installed.

## Current status

**Source scaffold: present. Kotlin compile: unverified. Device integration: not tested. Production policy signing: disabled.**

The next build gate is a supported Android SDK/NDK environment matching the upstream toolchain, or a longer-running build session that can complete Kotlin compilation. The installed `ai.antigem` app, its signing identity, private data, and Ubuntu chroot remain untouched.

## Toolchain inventory update (2026-12-18)

- Termux host is Android ARM64 with Java 21.0.13.1, Gradle 9.6.1, AAPT2, D8, apksigner, and adb available from Termux.
- No ANDROID_HOME / ANDROID_SDK_ROOT is configured.
- Existing SDK overlay: `/mnt/termux300/termux/home/LinuxShared/GradleAndroidBuildSmokeTest-20261216/sdk-overlay`.
  - Platform present: `android-37.2-ext24`.
  - Build Tools 37.0.0 is a symlink into the Debian 13 PRoot SDK.
  - Platform-tools is absent from this overlay (AGP warning); Termux adb exists separately.
- Debian PRoot SDK at `/opt/android-sdk` has platform 37.2, Build Tools 37.0.0, command-line tools, and platform-tools, but no NDK directory.
- Required pinned NDK: 27.1.12297006. No matching NDK found in SDK or Gradle caches.
- `:termux-terminal-emulator` is a real native module: it uses ndk-build with `termux-terminal-emulator/terminal-emulator/src/main/jni/Android.mk`. No prebuilt `libtermux` / terminal emulator .so was found in the upstream tree.
- First isolated Kotlin-only compile attempt failed during task dependency resolution because the emulator module requested platform `android-37.0`; the available overlay has `android-37.2-ext24`.
- Second isolated attempt temporarily aligned both Android modules to platform 37.2 / Build Tools 37.0.0 and excluded native NDK configuration solely for Kotlin compilation. The process became untrackable by the terminal task service while still in Gradle configuration; no Kotlin compile success or failure was captured.
- Both attempts used automatic backup/restore traps. Follow-up checks confirmed original Gradle files restored, no temporary `local.properties`, no leftover temporary backup directories, `git diff --check` clean, and no active Gradle/Kotlin compiler processes.
- No SDK/NDK packages were downloaded or installed. No APK was produced or installed. No device-side key/biometric test was run.
- Remaining blocker: complete Kotlin compilation in a durable build session, then solve the native ndk-build toolchain for the full APK. Do not mark AntiGem integration operational.
- A detached background Kotlin-only attempt was also terminated by the terminal process supervisor (exit 143) after about 30 seconds; the runner's EXIT trap restored every temporary build file. Final verification again found no active Gradle/Kotlin process, no temporary local.properties, the original build configuration restored, and `git diff --check` clean. The temporary runner and logs were removed.

## CI build workflow prepared (2026-12-18)

- Added local-only workflow: `upstream/antigem/.github/workflows/antigem-integration-build.yml`.
- Triggers: manual `workflow_dispatch` and relevant pull requests.
- Uses the repository's existing pinned action SHAs for checkout, Java 21, Go, Gradle setup, and artifact upload.
- Fetches the two pinned Termux submodules at shallow depth.
- Installs Android platform 37, Build Tools 37.0.0, platform-tools, and the exact NDK 27.1.12297006 on Ubuntu x86_64.
- Runs `:app:testDebugUnitTest` and `:app:assembleDebug` with `-Pnetcap=bundle` to avoid requiring the release workflow's netcap published SHA pin.
- Verifies the resulting APK package identity and APK signature, then uploads the debug APK as a short-retention artifact.
- Workflow content checks and both Python/Ruby YAML parsers pass; `git diff --check` passes.
- This workflow is not committed or pushed. The local clone's origin is the upstream `https://github.com/antigem/antigem.git`; no push or upstream change was attempted. It must be placed on a user-controlled fork/branch and pushed before GitHub Actions can execute it.
- No CI run has occurred yet; Kotlin compilation, full APK creation, device installation, and Android Keystore/biometric validation remain unverified.
