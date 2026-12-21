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
