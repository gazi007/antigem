# Phase 1 — v172 source-to-architecture map

Baseline: `gazi007/antigem` commit `7b661caea5bf42e32dd05c5e47424c1061bc81ba`, installed as `ai.antigem` 3.0.0-beta.1 (172).

This is a source inspection map, not a runtime acceptance report. Presence in source does not prove the route works on-device or is centrally authorized.

| v172 source | Existing responsibility | Decision for the unified architecture |
|---|---|---|
| `data/adb/DeviceAccess.kt` | Selects ADB, Shizuku or root; runs shell commands and streams device execution. | Preserve as low-level transport; add gateway adapter above it. Never treat selected access mode as operation-level approval. |
| `data/adb/RootShell.kt`, `ShizukuShell.kt` | Low-level root/Shizuku execution. | Leave low-level implementations intact; no duplicate root shell. |
| `data/automation/AndroidAutomation.kt` | Exposes phone-control MCP tools, including shell, install, uninstall and force-stop. Its instructions tell agents to ask before destructive actions. | Preserve tool contracts; route each operation through capabilities and request-bound approval before dispatch. |
| `data/remote/AndroidLocalBridgeServer.kt` | Local HTTP/MCP server; validates a local server key and routes Android, browser, terminal, network and direct device-exec endpoints. | Preserve transport and authentication; add per-request principal, target, capability, policy, approval and audit enforcement after authentication and before dispatch. |
| `data/local/LocalTerminalBridge.kt` | Manages in-app PTY sessions, sends commands/keys, reads transcripts and keeps execution records in process memory. | Preserve PTY/session behavior; add gateway-created jobs, durable receipts/audit and recovery semantics without replacing interactive terminal UX. |
| `ui/ide/IdeExecutionRunner.kt` | Runs IDE commands in local PTY or configured remote SSH/tmux session. | Preserve runner and session lifecycle; add structured execution request and adapter dispatch, avoid a second shell implementation. |
| `ui/browser/mcp/BrowserMcp.kt`, `BrowserAgentLock.kt`, `CdpBrowserMux.kt` | Browser MCP tools, browser session/tab coordination and CDP/WebView access. | Preserve browser tool and session behavior; authorize read/interact/submit separately and bind approval to tab/session/domain and content state. |
| `ui/browser/BrowserExtensionManager.kt`, `ExtensionSkills.kt`, `WebViewExtensionDeveloper.kt` | Extension lifecycle, skills and developer tooling. | Preserve extension permissions and signing; add provenance and scoped gateway integration; do not assume extension metadata is a sandbox. |
| `data/miniapps/MiniAppPermissions.kt` | Manifest-declared per-app permissions; grants are invalidated when a declaration widens. | Preserve as a local permission layer; gateway policy is an additional outer layer, not a replacement. |
| `data/miniapps/MiniAppMcpAccess.kt` | Per-server/per-tool MCP permissions, sensitive server classification and ask-before-call defaults. | Preserve per-tool decisions; add request-bound gateway authorization and audit. |
| `data/netcap/NetcapManager.kt` and `netcap/internal/mcp/` | Network interceptor engine, proxy and MCP endpoints. | Preserve engine, version pin and SHA-256 download verification; add granular network capabilities and job/audit coverage. |
| `data/teams/safety/Policy.kt`, `Broker.kt` | Teams member policy and approval broker for agent/member chat requests. | Preserve Teams-specific semantics; do not reuse as universal policy or execution gateway. |
| `data/local/TermuxRelocation.kt` | Rewrites Termux package paths from `com.termux` to AntiGem's same-length package ID; handles trees and package installation hooks. | Preserve existing relocation behavior. Any shared HOME/PREFIX support must audit all package hooks and hard-coded paths before activation. |
| `data/local/LocalEnvironmentManager.kt`, `TermuxBootstrap.kt`, `TermuxPackages.kt`, `TermuxStorageSetupManager.kt` | AntiGem's bundled Termux-derived environment, bootstrap, package and storage management. Default HOME/PREFIX derive from app-private files storage. | Keep this distinct from the user's separate Termux app. Add independent storage-root discovery and safe HOME/PREFIX routing; do not assume the existing helper moves the complete environment to ext4. |
| `data/local/chroot/ChrootManager.kt`, `ChrootScripts.kt` | Root-mediated management of installed chroots, status, mounts, binds and activation. Legacy Ubuntu path is `/data/local/ubuntu`; app reads status through root script output. | Preserve existing Ubuntu installs and root-mediated access model. Generalize distribution identity only after separate adapter and rootfs validation. |
| `data/local/chroot/ChrootInstaller.kt`, `ChrootSetup.kt`, `ChrootModels.kt` | Ubuntu release/prebuilt/custom source installer with root/space checks, download, checksum verification, extraction, configuration and packages. | Reuse lifecycle/checksum/staging patterns; implement Debian and Kali as separate distribution-specific installers, not as Ubuntu aliases. |
| `data/agent/`, `data/teams/`, `data/jarvis/`, provider modules | Existing agent/provider/team/Jarvis integrations and their native settings/context. | Preserve native providers, credentials and memory; register adapters and route plans without letting agents authorize one another. |

## Important distinction: two Termux environments

1. **AntiGem's bundled Termux-derived runtime:** package files are adapted to the `ai.antigem` application ID. Its default HOME/PREFIX are under AntiGem's app-private `files` directory and it has its own relocation and package hooks.
2. **The user's separate Termux application:** PR #1 adds a read-only RUN_COMMAND inventory bridge using a fixed script, explicit permission and bounded result callbacks. This is a separate Android package and separate storage/runtime owner.

Do not conflate these. Shared ext4 planning must discover both independently, record ownership and mounts, and let the user choose HOME and PREFIX independently. An external Termux inventory permission is not permission for AntiGem to run arbitrary commands.

## Cross-cutting gaps observed in v172

- No single immutable execution request is shown across all routes.
- Local server-key authentication is not equivalent to per-operation authorization.
- Root/ADB/Shizuku, PTY, IDE/SSH, browser, Netcap, MCP and mini-app routes do not share one demonstrated request-bound approval ticket.
- Teams policy and mini-app permissions are useful local layers but are not universal capability enforcement.
- LocalTerminalBridge execution history is in-memory; a crash-safe universal job/receipt/audit store is not established.
- Adapter invocation needs immutable verified context and must await asynchronous completion before reporting success.
- A process crash or transport loss after a side effect needs `outcome_unknown` and reconciliation, not blind retry.
- Browser approvals must bind to the current tab/session/domain and revalidate page state; read, interact and submit are different risk classes.
- Storage routing must account for package hooks, mini-app SQLite WAL/SHM, active workers, cache janitors, staging, exports, model assets and rootfs archives.
- Rooted Ubuntu chroot uses a separate root-owned path and scripts; it must not be silently moved into the shared Termux ext4 tree.

## Verification boundary

- Source paths and responsibilities above were inspected at the pinned v172 commit.
- This map does not claim live root, Shizuku, browser, Netcap, mini-app, external Termux RUN_COMMAND or Linux route acceptance on the phone.
- No app source code, settings, private data, rootfs, Termux package, mount, symlink or permission was changed.
- No APK was built, signed, installed or published.