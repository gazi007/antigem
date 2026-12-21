# Phase 3.5 — Termux storage discovery (read-only checkpoint)

Date: 2026-12-22

## Method and safety

Discovery was performed through the connected Android ARM64 Termux companion using directory listings and bounded read-only `stat`, `stat -f`, `readlink`, `ls` and selected `du` commands.

No files were moved, copied, deleted, modified or installed. No partition was formatted, no mount or symlink was changed, and no Linux rootfs was started or altered. Large recursive `du` scans were stopped when they began traversing mounted/pseudo-filesystem trees or exceeded the useful bounded scope.

## Verified storage identity

The following paths report the same device and inode, establishing that they are aliases of the same directory object rather than separate copies:

- Termux HOME: `/data/data/com.termux/files/home`
- Shared HOME: `/mnt/termux300/termux/home`
- Termux PREFIX: `/data/data/com.termux/files/usr`
- Shared PREFIX: `/mnt/termux300/termux/usr`

The Termux `files` parent itself is on internal F2FS, while HOME and PREFIX are on the shared external filesystem. The parent contains `home`, `usr` and a small `usr_empty_recovery` directory. Therefore, HOME and PREFIX have already been routed to the shared workspace; attempting to move them again would be incorrect.

A second alias was verified:

- `/data/data/com.termux/files/home/kali-arm64`
- `/data/local/nhsystem/kali-shared`

Both report the same device/inode. Treat them as one Kali root tree exposed through two paths, not two independent Kali installations.

## Capacity snapshot

Filesystem statistics from `stat -f`:

| Area | Filesystem report | Total | Used | Available |
|---|---|---:|---:|---:|
| Internal app-data filesystem (`/data/data/com.termux`) | F2FS | 224.84 GiB | 142.64 GiB | 82.20 GiB |
| Shared workspace filesystem (`/mnt/termux300/termux`) | ext2/ext3 family report | 295.17 GiB | 286.17 GiB | 9.00 GiB |

The shared filesystem has only about 3% free capacity. Do not assume it can safely accept another full Linux rootfs. The filesystem type string is the value reported by `stat -f`; mount options and kernel mount-table details were not independently inspected in this pass.

The measured non-mounted Termux app-private subdirectories (app textures, WebView, cache, code cache, no-backup, shared preferences and the empty-PREFIX recovery directory) total roughly 303 KB. This is not a measurement of Android's entire package footprint, but it shows there is no substantial private HOME/PREFIX payload waiting to be moved from internal storage.

## Existing environment inventory

- Kali: a populated ARM64 root tree exists at `home/kali-arm64`; its alias is `/data/local/nhsystem/kali-shared`. Package metadata and the normal Linux root hierarchy are present.
- Arch Linux: `LinuxShared/ProotDistroExt4/runtime/containers/archlinux/rootfs` exists, with associated runtime/session and OCI cache directories.
- Debian: `home/distros` was empty. A Debian 13 proot-distro backup archive exists at `LinuxShared/proot-distro/backups/`; a Robin project Debian virtual environment also exists. Neither proves that a complete active Debian rootfs is currently installed. Archive integrity and restore readiness have not yet been checked.
- Projects: the Termux HOME contains existing ALHacking, Robin, REA CLI, DarkFly and other project trees. Because HOME is already on the shared filesystem, these are not internal-storage migration candidates.
- Android SDK/NDK: `/mnt/termux300/termux/sdk` and its cache contain SDK/NDK installations, staged directories and archives. They are on the shared filesystem and are possible future ext4 space-audit candidates, not internal-storage reclamation candidates.
- Ollama model storage exists under HOME; its contents and credentials were not inspected.

## Decision and next gates

1. Do not relocate HOME or PREFIX: they already alias the shared workspace.
2. Do not install Debian or expand Kali yet: the shared filesystem has only about 9 GiB free.
3. Do not delete SDK archives, caches, project environments, backups or rootfs data. They need a separate ownership/duplication and restore audit.
4. Next read-only work should verify the Debian backup archive metadata/integrity, identify whether any other active distro rootfs exists, and produce a bounded size report for selected top-level ext4 consumers without traversing `/proc`, `/sys`, `/dev` or active mounts.
5. Only after a verified storage map, backup/restore plan and rollback plan should a separate migration/install proposal be presented for approval.

## Phase status

Phase 3.5 discovery is in progress. The key finding is that Termux HOME/PREFIX are already on the shared filesystem; the immediate constraint is shared-filesystem capacity, not unrelocated Termux HOME/PREFIX data.


## Debian backup integrity follow-up

Read-only inspection of the existing backup found:

- File size: 144,245,391 bytes.
- SHA-256: `610223546c6f73314779f9659be7fb03991bd8bca87993c1b74ccad72d6ad647`.
- `file` identifies a gzip-like stream, but `gzip -t` exits with status 1 and reports `unexpected end of file`.

This archive is therefore not a verified restore source. It was not extracted, repaired, replaced or deleted. Preserve it as-is while searching for another authoritative Debian source or a complete backup. Do not attempt restore from this file until a complete, independently validated archive is available.


## Distribution identity confirmation

Read-only `/etc/os-release` inspection confirms:

- Existing Kali tree: Kali GNU/Linux Rolling, version 2026.4.
- Existing PRoot container: Arch Linux ARM, rolling build.
- No active Debian rootfs has been positively identified in the inspected locations. The Debian 13 archive described above fails gzip integrity validation; the Robin Debian virtual environment is not a Debian OS rootfs.


## Bounded size sampling

Successful targeted `du -x -sh` measurements on the shared filesystem:

| Consumer | Approximate size |
|---|---:|
| Android SDK/NDK workspace | 13 GiB |
| Ollama model directory | 4.6 GiB |
| PRoot OCI cache | 313 MiB |

A recursive size scan of the Kali root tree was stopped after permission-denied entries appeared in runtime/system directories. No complete Kali rootfs size is claimed. A broader scan of the entire Termux `files` tree was also stopped because it traversed the large mounted HOME/PREFIX trees; the small internal-only directories were measured separately above.

These size samples identify review candidates, not safe deletion targets. SDK/NDK archives must be compared against installed/staged versions and active build references before any cleanup; model blobs, OCI layers and rootfs data must be preserved unless their ownership and restore paths are verified.


### Android SDK/NDK workspace breakdown

A bounded size pass measured these sibling directories under `/mnt/termux300/termux/sdk`:

| Directory | Approximate size |
|---|---:|
| `cache` | 6.1 GiB |
| `android-sdk-arm64-usable-r28c-20261220` | 4.1 GiB |
| `android-sdk-arm64` | 1.3 GiB |
| `android-sdk-arm64-release-20261220` | 715 MiB |
| `android-sdk-arm64-final-20261220` | 331 MiB |
| `android-sdk` | 305 MiB |
| `.build-tools-37-install-tmp` | 152 MiB |
| `source-review` | 2.2 MiB |

The parent SDK tree measured about 13 GiB. These similarly named trees are candidates for a version/reference comparison, not confirmed duplicates. No archive or SDK directory was removed or changed.


### SDK alias and metadata checks

- `android-sdk-arm64-release-20261220` and `android-sdk-arm64-final-20261220` contain symlinks for major components back to `android-sdk-arm64-usable-r28c-20261220`. They are not wholly independent SDK copies; those alias paths may be required by build scripts.
- The usable-r28c tree contains NDK 27.1 and 28.2, Build Tools 36.0.0 and 37.0.0, and Android platform 37.1.
- The separate `android-sdk-arm64` tree contains NDK 28.2 and Build Tools 36.0.0/37.0.0, but the expected `source.properties` files at the sampled NDK/build-tools paths were absent. It needs provenance and file-level comparison before any decision.
- `android-sdk` has a separate Build Tools 37.0.0 tree.
- Hashing the sampled `source.properties` files in the usable-r28c tree succeeded; corresponding paths in `android-sdk-arm64` were absent. This is not enough evidence to classify either tree as disposable.

Do not remove the release/final alias directories or the separate SDK tree. First identify every `ANDROID_HOME`/Gradle SDK consumer, compare manifests and checksums, and verify that the selected ARM64 SDK still resolves all build tools and NDK versions.


## Verified device follow-up — 2026-12-22

This section supersedes earlier statements in this report that no active Debian rootfs had been identified and that the damaged Debian archive remained preserved.

### PRoot-Distro runtime verification

The active Termux PRoot-Distro container store is:

`/mnt/termux300/termux/usr/var/lib/proot-distro/containers`

The installed-container listing recognizes `alpine`, `debian13`, `kali` and `ubuntu`. Read-only one-shot probes using `proot-distro login --isolated <alias> -- /bin/cat /etc/os-release` all exited 0 and returned:

- Debian GNU/Linux 13 (trixie), full version 13.8.
- Kali GNU/Linux Rolling 2026.4.
- Ubuntu 24.04.5 LTS (Noble Numbat).
- Alpine Linux 3.25.0.

The Debian rootfs is already present at `/mnt/termux300/termux/usr/var/lib/proot-distro/containers/debian13/rootfs`; its `manifest.json` identifies image `debian:13`, architecture `aarch64`. No Debian reinstall or archive restore is needed. The separate Arch Linux ARM rootfs remains at `LinuxShared/ProotDistroExt4/runtime/containers/archlinux/rootfs`; it is not listed among the four standard PRoot-Distro aliases.

### HOME/PREFIX, package database and mount confirmation

A second identity check confirms exact device/inode matches for:

- `/data/data/com.termux/files/home` and `/mnt/termux300/termux/home`.
- `/data/data/com.termux/files/usr` and `/mnt/termux300/termux/usr`.
- The dpkg status database through both PREFIX paths.

The HOME and PREFIX trees and dpkg database are owned by Termux UID/GID 10551. The dpkg status file is 1,269,962 bytes; the package database contains 4,330 installed package records. The shared mount table identifies `/dev/block/mmcblk0p2` as ext4, mounted read-write with `nosuid,nodev,noatime`. `stat -f` reports the generic ext2/ext3 family label; the kernel mount table reports ext4. A current `df` sample shows about 295 GiB total, 286 GiB used and 9.1 GiB available on the shared filesystem. The internal F2FS filesystem has about 82 GiB available.

### Shared Termux capability inventory

The existing read-only CLI at `ecosystem/integrations/termux-capabilities-cli.mjs` completed successfully against the shared Termux environment. Its summary reported:

- 4,330 installed package records.
- 9,679 executable commands, including four recognized agent commands, three model-runtime commands, one provider and one Linux-runtime command.
- One Ollama model manifest, with a declared layer size of approximately 4.92 GB; model weights were not loaded and credentials were not read.
- All advertised safeguards remained read-only: no command execution, package changes, model loading, credential reads or file modifications.

### Android integrations and AntiGem terminal boundary

The Android package inventory includes separate Termux (`com.termux`), Termux:API (`com.termux.api`), Termux:Boot (`com.termux.boot`), Termux:X11 (`com.termux.x11`), NetHunter and AntiGem (`ai.antigem`, `ai.antigem.api`) packages. Termux runs under UID 10551; AntiGem and its API companion run under UID 10623. The shared HOME/PREFIX directories are mode 0700, so direct cross-UID filesystem access must not be assumed.

The existing `SharedTermuxRunCommandClient` is a bounded, read-only inventory bridge using Termux's `RunCommandService`; it does not expose a generic shell API. The Termux properties file has `allow-external-apps=true`. The Android runtime grant for `com.termux.permission.RUN_COMMAND` was not independently verified from the Termux shell and must be checked through AntiGem's own connection-status UI/API before relying on that bridge.

The built-in AntiGem terminal still resolves its own environment to `context.filesDir/home` and `context.filesDir/usr` through `LocalEnvironmentManager.getHomeDir/getPrefixDir`. Therefore, the separate shared-Termux card currently supports inventory, not the full interactive terminal/session backend. A future shared terminal adapter must preserve AntiGem's terminal UI while respecting the UID boundary, explicit Termux permission, least-privilege execution and the policy gateway. No root bypass or generic command surface is approved by this discovery result.

### User-directed backup cleanup

At the user's explicit request, the enumerated ordinary `.bak` rollback files in Termux HOME and the damaged Debian 13 archive were deleted. The Debian archive had previously failed `gzip -t` with unexpected end-of-file; the verified live Debian rootfs described above remains intact. Sample paths were checked after deletion and confirmed absent. No live rootfs, package database, SDK directory or project working tree was deleted.

Other backup-bearing locations were found but not removed pending explicit confirmation because they include high-impact recovery material: `.local/backups/NetHunter`, `.local/backups/Termux-Recovery`, `.local/backups/tenv-infrastructure`, `Projects/WormGPT-Android/backups`, `secure-backups/antigem-dev3` (encrypted release keystore), and Phase 1/3 preservation snapshots containing worktree patches and untracked files. These are not safe to classify as disposable duplicates without the user's confirmation.

### Updated decisions and remaining Phase 3.5 gates

1. Reuse the existing shared Termux HOME/PREFIX; do not relocate or duplicate them.
2. Reuse the already-installed Debian/Kali/Ubuntu/Alpine containers and the separate Arch rootfs; do not reinstall them.
3. Do not add another rootfs while shared storage has only about 9.1 GiB available.
4. Keep the AntiGem interactive-terminal integration open: inventory works, but the current terminal manager still targets AntiGem's private HOME/PREFIX. Design a permissioned backend adapter before changing execution routing.
5. Finish SDK consumer-path and staged-SDK provenance checks before classifying any SDK tree/cache as redundant.
6. Resolve the remaining backup-deletion scope with the user before removing signing or worktree-recovery material.
7. Record the final Phase 3.5 acceptance evidence before Phase 4 begins. No format, repartition, mount change, rootfs migration, package install or terminal backend mutation was performed in this follow-up.

Phase 3.5 remains in progress; these findings are discovery evidence, not approval to change storage or enable privileged execution.


### SDK consumer-path and partial-duplication follow-up

The only `local.properties` found in the inspected AntiGem worktrees is:

`/mnt/termux300/termux/home/Projects/EcosystemFoundation/upstream/antigem/local.properties`

Its `sdk.dir` points to:

`/data/data/com.termux/files/usr/var/lib/proot-distro/containers/debian13/rootfs/opt/android-sdk`

That Debian-rootfs SDK exists and measures approximately 3.5 GiB. The inspected project declares compile SDK 37.1 and NDK `27.1.12297006`. The separate `android-sdk-arm64-usable-r28c-20261220` tree measures approximately 4.1 GiB and contains the same NDK 27.1, Build Tools 36.0.0/37.0.0 and Android platform 37.1. SHA-256 hashes of the sampled `source.properties` files for those four shared components match between the two SDK trees, but the directory inodes differ: they are independent copies, not symlink aliases.

They are not complete duplicates. The Debian-rootfs SDK also contains Android platforms 37.0 and 37.2, `cmdline-tools/latest`, and its own platform-tools metadata. The usable-r28c tree additionally contains NDK 28.2 but has only platform 37.1 in the inspected platform directory and no `cmdline-tools/latest/source.properties`. The active local `sdk.dir` reference currently targets the Debian-rootfs SDK. Do not delete either SDK or change `local.properties` until every consumer and the platform-tools/cmdline-tools requirements are reconciled. A future consolidation could reuse matching component versions, but it must preserve the side-by-side version rule and be verified before reclaiming space.

### Optional integration package check

- Termux `proot-distro` package is installed at version 5.11.0.
- Termux `termux-api` package is installed at version 0.60.1; `termux-battery-status`, `termux-location` and `termux-toast` command wrappers are present.
- Termux:X11 Android app is installed, but the `termux-x11` Termux package and `termux-x11` command were not found in the inspected dpkg database/PATH. This is a later GUI-phase integration, not a reason to install it during Phase 3.5.
- Termux:Boot Android app is installed; no `termux-boot` dpkg package record was found in the inspected status database.
- Termux app version and AntiGem's runtime grant for `com.termux.permission.RUN_COMMAND` remain unverified. Do not grant permissions or enable a new execution route automatically.


### Existing SSH-based terminal adapter candidate

The shared Termux prefix already has OpenSSH 10.6p2 and `openssh-sftp-server` installed. AntiGem's existing terminal implementation already supports SSH PTY sessions through JSch; `SshSessionFactory` supports private-key authentication and pins host keys. This provides a possible non-root path for the AntiGem terminal UI to use the Termux-owned HOME/PREFIX without direct cross-UID filesystem access.

The Termux `sshd` runit service is currently down (its service directory contains the `down` marker); no Termux `sshd` process was found. A read-only `sshd -T` configuration query reports port 8022, wildcard listen addresses, password authentication enabled and TCP forwarding enabled. Do not start this configuration unchanged. Any future adapter should use a dedicated key, loopback-only binding, key-only authentication, disabled password/keyboard-interactive authentication, and only the forwarding/session features actually required; the SSH host key must be pinned by AntiGem. No service was started, no SSH config or authorized_keys file was changed, and no credentials were read.


### Complete runtime launcher inventory and registry gap

The following executable launchers exist in shared Termux HOME: `bin/kali`, `bin/debian`, `bin/ubuntu`, `bin/alpine` and `bin/archlinux`. The first four call the standard PRoot-Distro aliases. The Arch launcher selects the custom runtime/cache under `LinuxShared/ProotDistroExt4` and calls the `archlinux` alias. A read-only invocation of `bin/archlinux /bin/cat /etc/os-release` exited 0 and confirmed Arch Linux ARM.

There are two distinct Kali root trees, not one alias pair: the PRoot-Distro `containers/kali/rootfs` and the separate NetHunter `home/kali-arm64` tree (whose alternate path is `/data/local/nhsystem/kali-shared`). Both identify as Kali Rolling 2026.4, but their paths are separate and they must not be collapsed or deleted as duplicates without a runtime-use comparison. The current discovery module's `DISTROS` and runtime manager's `RUNTIME_IDS` enumerate only the four standard PRoot-Distro aliases; they omit the custom Arch runtime and the separate NetHunter Kali root. The environment registry therefore needs installation-instance identities, not just one entry per distro name, before Phase 3.5 can pass its universal-discovery gate.


### NetHunter Kali shared-Termux bridge verification

The existing `home/bin/kali-full` launcher delegates to `home/bin/nh-shared`. That script binds the shared Termux PREFIX and HOME into the separate NetHunter Kali rootfs, and starts the Kali user with UID/GID 10551 so it can access the Termux-owned ext4 trees. A read-only invocation of `kali-full` successfully returned Kali 2026.4, reported UID/GID 10551, confirmed both shared paths accessible, and executed the shared Termux Bash binary (GNU Bash 5.3.20, aarch64 Android). Exit code was 0; a linker-configuration warning appeared but did not prevent execution. No files were changed.

This proves an existing NetHunter Kali-to-shared-Termux integration is operational. It is distinct from the standard PRoot-Distro Kali container, which remains a separate rootfs. Reuse this working bridge where appropriate; do not reinstall Kali or create another Termux prefix. AntiGem's built-in terminal still needs an explicit backend integration to select this launcher or another approved shared-Termux transport.


### AntiGem root-managed Ubuntu boundary

The inspected AntiGem source has a separate rooted-chroot manager with `BASE_DIR=/data/local/antigem` and legacy `/data/local/ubuntu` paths. It delegates rootfs inspection and mount/process operations to `chrootctl.sh` via `su -c`; it does not read root-owned rootfs files directly from the app process. The user's previously identified root-managed Ubuntu at `/data/local/antigem` remains untouched and was not re-probed in this pass. The code's `ChrootConfig.termuxHome` helper currently binds `LocalEnvironmentManager.getHomeDir(context)` (AntiGem's private HOME), not the separate Termux shared HOME. This is another distinct runtime and another integration boundary; do not auto-adopt, migrate or change its binds during discovery.
