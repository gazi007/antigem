# AntiGem Unified Architecture

Status: architecture foundation integrated on the non-production branch; runtime adapters and app integration remain gated.

## 1. Preservation boundary

- The original Android application remains `ai.antigem`; its package ID, release signing identity, updater, private data, and existing settings are protected.
- This branch is based on production `standalone`. Development and companion artifacts are sources for selective integration, not replacements for the production application.
- The original AntiGem core is represented as `core.antigem` with `existing_external` and `immutable_by_default`. The ecosystem does not own or silently govern it.
- No automatic migration, package removal, dependency downgrade, symlink rewrite, rootfs rewrite, or data cleanup is permitted.
- Shared ext4 is suitable for source, runtime data, caches, and non-secret configuration. Production signing keys, Android Keystore private keys, owner trust anchors, and revocation authority remain in protected host storage.

## 2. Operating model

The ecosystem supports three coexistence modes:

- **Independent** — each existing agent, provider, runtime, and tool continues to work through its native interface.
- **Connected** — components can exchange explicitly scoped context and requests through registered adapters.
- **Combined** — orchestration can coordinate multiple registered components under the same policy snapshot.

Mode changes must not reinstall components, migrate data, overwrite configuration, or force a component to use a shared provider.

The architecture separates the Android user experience, the control plane, and execution/data planes. The Android app remains the user-facing host. The Termux/ext4 control plane inventories and coordinates local capabilities. Individual adapters communicate with their target systems through fixed, authenticated interfaces.

## 3. Shared architecture services

| Service | Responsibility | Existing foundation / AntiGem source |
|---|---|---|
| Component and Agent Registry | Stable IDs, metadata, capabilities, versions, health, lifecycle and discovery | `component-registry.json`, `policy-engine/registry-validator.mjs`; existing `data/agent`, `ui/agents` |
| Provider and Runtime Manager | Provider/model discovery, availability, version pinning, route planning and runtime health | `orchestration/`, `runtimes/`; existing `data/localllm`, `data/agent`, provider settings |
| Shared Policy Engine | Global → component → operation restrictions; owner approval; signed policy snapshots; fail-closed decisions | `policy-engine/` |
| Tool and MCP Registry | Tool metadata, source provenance, transports, capabilities and compatibility; discovery never grants execution | `integrations/`, `security-catalog/`; existing `data/skills`, agent adapters |
| Shared Context Manager | Scoped project, session, memory and workspace context with explicit ownership and retention | Existing `data/context`, `data/memory`, `data/agent/ChatSessionStore.kt` |
| Integration Bridge | Authenticated IPC, request/result contracts, identity checks, version negotiation and failure isolation | `android-companion/src`; development Security Bridge and Shared Termux source (selective port only) |
| Storage and Runtime Health | Read-only capacity/health, path mapping, backup inventory, distro identity and launch planning | `storage/`, `runtimes/`; existing Termux service and local environment managers |

These are logical services, not a claim that each is already a running daemon or a production enforcement boundary. The current policy broker is an in-process prototype. It must not be treated as process isolation.

## 4. Component families and scope

### AI and agent ecosystem
Register REA, Robin, Codex, Crush, Claude Code, OpenCode, Antigravity, Cursor, DeepSeek Harness, DarkGPT, and other discovered agents independently. Each entry records source, version, transport, runtime requirements, health, and policy capabilities. Agents may run independently or be selected by orchestration; one agent cannot authorize another.

### Providers and context
Discover FreeLLMAPI, remote OpenAI-compatible providers, local inference runtimes, Ollama manifests, and model files. A discovered model is not assumed loadable, compatible, or selected. Credentials are never exported into inventory or logs. Billion Context is a context provider, not an execution authority.

### Termux, ext4, and Linux
Treat Termux HOME/PREFIX, the shared ext4 environment, Debian, Kali, Ubuntu, and Alpine as distinct managed environments. Inventory and path mapping precede relocation. Debian/Kali rootfs presence is not proof of package health or a working login. No migration or relocation may rewrite Termux-managed paths without a dedicated backup, verification, and rollback plan.

### Security and Hacking workspace
ALHacking, DarkFly, and related repositories may be catalogued, provenance-checked, and classified by risk, platform, dependencies, and compatibility. Discovery, compatibility assessment, and installation planning are separate from authorization. High-risk or unreviewed entries remain non-executable; no automatic activation of phishing, credential theft, destructive, persistence, evasion, or disruption functions.

### Mini Apps, MCP, and workspace
Mini Apps and MCP tools register as components with declared inputs, outputs, permissions, version, source, and lifecycle. Workspace/project context is shared only through explicit scopes. An extension cannot silently gain shell, filesystem, root, network, or credential access.

## 5. Common component contract

The control-plane contract is:

`register → describe → authorize → execute → status → audit → disable → recover`

- `register` validates metadata only; it does not trust or execute source code.
- `describe` returns bounded metadata and declared capabilities.
- `authorize` evaluates the signed policy snapshot and component/operation constraints.
- `execute` is available only through a fixed adapter after an explicit Allow decision.
- `status` reports observed health and enforcement coverage.
- `audit` records decisions and outcomes without secrets or sensitive target contents.
- `disable` blocks new work and isolates a component.
- `recover` restores a component only after its health and trust requirements pass.

An adapter must implement all eight methods. It must not accept arbitrary shell command strings as an execution interface. Requests use structured arguments and fixed operation identifiers.

## 6. Policy and trust

Policy hierarchy is global, component, then operation. A lower layer may make a rule more restrictive but may never weaken a higher-level deny or approval requirement. Unknown components, expired policy, invalid signatures, untrusted/revoked owner keys, missing adapters, and unavailable policy services fail closed.

Owner approval signs an immutable, versioned policy snapshot. Ed25519 and Android P-256/ECDSA verification are supported by the prototype. Android private keys belong in Android Keystore; production trust and revocation records require protected host persistence. No owner secret or production key belongs on shared ext4.

The current development Security Bridge is paired to the development package identity. It must not be enabled in the production package until the production caller identity and companion signer are independently verified and the full device test plan passes.

## 7. Integration map and constraints

- Existing AntiGem modules are reused before any parallel implementation is added.
- Agent UI and backends remain in their existing packages; the registry describes them rather than replacing them.
- Existing context and memory stores remain authoritative until an explicit, reversible adapter is implemented.
- Termux inventory is read-only. Model discovery does not launch inference.
- Linux runtime discovery does not start a shell or mutate a rootfs.
- Security catalogues do not install or execute tools.
- Security Bridge and Shared Termux changes from the development branch are not merged wholesale: their package identity, certificate pin, manifest and test implications must be reviewed individually.
- Side-by-side dependency versions are preferred over downgrades. Incompatible components remain isolated.

## 8. Delivery gates

1. Preserve production branch and signing; work only on the integration branch.
2. Bring the tested ecosystem prototypes into this repository without changing app behavior.
3. Validate the registry, policy engine, adapter contract, and read-only discovery in CI.
4. Port Security Bridge and Shared Termux selectively, first in the development package.
5. Add provider/runtime and agent adapters one at a time, with explicit enforcement coverage.
6. Add storage and Debian/Kali health/launch adapters without destructive relocation.
7. Add Mini Apps, MCP, workspace, and shared context through scoped contracts.
8. Run Android unit tests, compile, integration tests, regression tests, and release-signing checks.
9. Promote a component to operational only after its adapter, policy, health, audit, rollback, and runtime evidence pass.

## 9. Current evidence

- Architecture source and prototype tests were copied from the device's EcosystemFoundation workspace into this repository.
- The pre-integration prototype suite completed: 86 passed, 0 failed.
- The copied source has not yet been re-run from its new repository location.
- No Kotlin compile, Android install, biometric/Keystore runtime test, production build, or end-to-end agent execution is claimed by this document.
- The default policy gateway remains unconfigured and fail-closed.
