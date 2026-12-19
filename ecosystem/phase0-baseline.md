# Phase 0 Baseline — 2026-12-18

## Verified on device
- Device: Samsung SM-A346E, Android 17, SDK 37, ARM64.
- Termux process UID 10551.
- Shared ext4: /mnt/termux300; approximately 295.2 GiB total, 259.6 GiB used, 35.6 GiB available at inspection.
- Termux HOME: /mnt/termux300/termux/home.
- Termux PREFIX: /mnt/termux300/termux/usr.
- Debian 13 (Trixie), Kali Rolling 2026.4, Alpine 3.25, Ubuntu 24.04.5 PRoot-Distro rootfs manifests and os-release files exist.
- Separate Kali/NetHunter-style tree exists at the previously identified path, but was not inspected in this phase.
- Projects include FreeLLMAPI, Billion Context, Robin, DarkGPT recovery snapshot, REA CLI, DarkFly, ALHacking, and additional projects.
- Existing project modifications and backup files were observed; none were reset or removed.
- A Debian backup archive is present; integrity and restore have not been tested.

## AntiGem source inspection
- Pinned source revision: a2d1a86a16fb4201ea2f9ec8af6758fac4419de0.
- Local environment paths are derived from app filesDir: files/usr, files/home, files/home/projects.
- TermuxRelocation rewrites package paths and symlinks in relocated environment trees; do not move or rewrite these paths casually.
- REA has a native ReaManager integration and can target the AntiGem Ubuntu chroot.
- AndroidDevManager also integrates with the Ubuntu container/chroot.
- ChrootManager uses root-mediated scripts and reports status to the app; app process does not directly read root-owned /data/local rootfs files.
- MainActivity hosts persistent Chat, IDE and Terminal screens. SettingsDialog has existing settings sections for agents, providers, REA, memory, backups and terminal.
- AntiGem source tree is not yet mapped exhaustively.

## Explicitly not verified
- Exact AntiGem installed version and private data size.
- Current KernelSU authorization.
- Exact internal app-private storage consumption.
- Full size breakdown of HOME, PREFIX, projects and rootfs. A broad du traversal was stopped because it was taking too long; no sizes inferred.
- Debian/Kali package health and boot/login tests.
- Backup archive integrity and restore.
- Full recursive ALHacking/DarkFly inventory and tool-by-tool classification.
- Provider/context API compatibility and secret-safe configuration.
- Rooted chroot status and mount list, because the approved terminal scope did not include AntiGem's private/root-owned paths.

## Actions performed
Read-only inspection plus creation of this isolated documentation/registry scaffold.
No package installs, upgrades, deletions, migrations, symlinks, root commands, or AntiGem modifications.
