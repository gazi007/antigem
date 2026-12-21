# AntiGem chronological master roadmap

Status: Phase 1 source baseline and source-map checkpoint complete; Phase 2 contract design is next. This document is a planning/checkpoint artifact; it does not claim that later phases are implemented or verified.

## Authoritative baseline

- Installed application: `ai.antigem`, version `3.0.0-beta.1`, version code `172`.
- APK-reported source revision: `7b661caea5bf42e32dd05c5e47424c1061bc81ba` in `gazi007/antigem`.
- Working branch: `antigem-v172-chronological-roadmap-20261221`, created directly from that source revision.
- Preserve package identity, signing continuity, updater, private data, original UI, settings, agents, providers, permissions, integrations, and existing Linux environments.
- Do not treat a repository branch as the installed build unless its source ancestry and artifact provenance are demonstrated.

## Execution protocol

For each phase: inspect -> plan -> explain the proposed change batch -> implement additively -> run the phase's specifically authorized checks -> verify results -> record a checkpoint -> proceed.

- Phases 1-12 do not produce or install a release APK. Phase 13 is the sole final build/release phase and requires explicit approval before production build, signing, installation, or publication.
- Do not merge existing draft PRs automatically. Do not rewrite history or force-push.
- No destructive cleanup, automatic adoption, package downgrade, silent permission broadening, data migration, symlink rewrite, rootfs rewrite, or deletion.
- Keep secrets, owner keys, trust anchors, and signing material in protected Android/app storage, never shared ext4.
- Shared ext4 is for source, non-secret configuration, runtime data, caches, models and backups; inspect before using it.
- Preserve side-by-side dependency versions. Prefer isolation or alternate compatible versions over downgrading a working newer dependency.
- Read-only discovery must not become an arbitrary shell execution API. A discovered tool is not automatically trusted or authorized.
- Existing Ubuntu remains separate and untouched unless a separately approved operation is designed and verified.

## Chronological phases

### Phase 1 — Baseline freeze, provenance and preservation

1. Record installed APK identity, source revision, package ID, version code/name, signer continuity and ABI/build variants.
2. Map the exact v172 source tree and all existing execution, permission, storage, Linux, agent, browser, MCP, extension, mini-app, IDE, Netcap and updater paths.
3. Inventory existing branches, PRs, workflows, local modifications and prior architecture work; identify divergence and failed/unverified checks.
4. Define preservation boundaries, backups, rollback prerequisites and explicit non-goals before touching runtime data.
5. Produce a source-to-requirement matrix with reuse/extend/new/leave-untouched decisions.
Exit gate: baseline and provenance are documented; no unresolved ambiguity about which source revision is being extended.

### Phase 2 — Canonical contracts and compatibility

1. Define canonical ExecutionRequest, ExecutionContext, verified Principal, Target/Environment identity, CapabilityGrant, PolicyDecision, ApprovalTicket, AdapterDescriptor, ExecutionReceipt, AuditEvent and ExecutionJob.
2. Resolve INV-17 contract issues: request ID versus originating context ID, capability consistency, target identity, expiry enforcement, approval_required mapping, verified privilege derivation, and no executable commands/secrets in declarative metadata.
3. Specify structured adapter interfaces and compatibility/version negotiation. Keep inventory/read-only interfaces separate from execution interfaces.
4. Preserve the existing v2 canonical signing bytes/format. Any RFC 8785/JCS migration must be separately versioned with fixtures and migration rules.
Exit gate: versioned contracts, schemas and compatibility fixtures are reviewed.

### Phase 3 — Cloud build and CI/CD foundation

1. Reconcile existing workflows, pinned actions, toolchains, ABI variants, native Go/NDK components, signing and artifact provenance.
2. Separate validation workflows from release workflows; ensure failures cannot silently skip required checks.
3. Add artifact identity, source SHA, dependency provenance and signing-continuity checks.
4. Keep production APK build/sign/publish gated for Phase 13. Do not trigger a build merely to test this roadmap.
Exit gate: workflow design and release gates are documented and internally consistent.

### Phase 3.5 — Universal Termux environment and storage discovery

1. Read-only discover Termux app variants, HOME/PREFIX, ext4 mount, existing rootfs, archives, projects, caches, models and backups across known locations.
2. Treat `/mnt/termux300/termux` as the intended shared workspace, not as proof that every path is already correctly mounted there.
3. Distinguish app-private HOME/PREFIX, shared Termux HOME/PREFIX, AntiGem bundled Linux, PRoot distributions, rooted chroots and independent NetHunter trees.
4. Measure storage only with bounded, non-destructive methods; report unknown/inaccessible separately from empty.
5. Produce a path ownership map, migration plan, backup/restore plan and rollback plan. No relocation or cleanup in this phase.
Exit gate: verified storage map and a separately approved migration design.

### Phase 4 — Internal evolution framework and trust foundations

1. Integrate INV-17 through INV-21 and GW-0A as versioned contract foundations.
2. Implement or reconcile Kotlin-native policy models, canonicalization fixtures, snapshot signature verification and policy conformance against JavaScript reference fixtures.
3. Reuse Android Keystore owner trust where compatible; preserve explicit enrollment, revocation, fingerprint and fail-closed behavior.
4. Keep owner policy signing distinct from one-operation approval. A valid policy signature is not an execution approval ticket.
5. Add safe schema evolution, feature flags, compatibility adapters and migration metadata.
Exit gate: policy/trust contract and conformance evidence; no live privileged route enabled yet.

### Phase 5 — Universal execution manager and gateway

1. Build a single request lifecycle: immutable request -> identity validation -> adapter/environment resolution -> capability and policy evaluation -> deny/defer/approval -> request-bound single-use ticket -> revalidation -> adapter invocation -> receipt -> durable audit/job update.
2. Bind approval tickets to request/input digests, principal, tool/operation, target/environment, policy version, approver, issue/expiry and atomic single-use consumption.
3. Persist jobs, tickets, receipts, idempotency and audit transactionally; represent uncertain side effects as `outcome_unknown`, never blind-retry.
4. Await asynchronous adapter completion correctly; pass immutable verified context; fail closed if enforcement or persistence is unavailable.
5. Add adapter registry and route coverage for Android, root, Shizuku, Termux, Linux, IDE, remote, browser, extensions, mini-apps, Netcap, MCP and agents.
Exit gate: positive/negative contract tests and route-level evidence before any privileged adapter is connected.

### Phase 6 — Environment management

1. Add non-destructive discovery, identity verification, health checks and explicit lifecycle states for each environment.
2. Support independent HOME/PREFIX selection and path mapping without assuming AntiGem's private filesDir is the shared Termux environment.
3. Preserve Ubuntu. Plan Debian and Kali as separate rootfs instances; PRoot fallback and rooted chroot are distinct launch modes.
4. Use lifecycle: discover -> inspect -> validate -> stage -> install -> configure -> test -> activate -> monitor -> recover.
5. Add quotas/resource limits, mount validation, backups and crash-safe recovery.
Exit gate: each environment has verified identity, ownership, launch mode, health and recovery behavior.

### Phase 7 — GUI and desktop management

1. Preserve original AntiGem screens and settings; add Hacking workspace and Ecosystem overview as additive surfaces.
2. Expose component discovery, trust/provenance, permissions, runtime health, job state and audit status without implying discovery equals authorization.
3. Keep accessibility, settings search tags, theme rules and existing navigation behavior.
Exit gate: UI routes map to real verified services and never bypass gateway policy.

### Phase 8 — NetHunter/Kali and security-tool ecosystem

1. Integrate Kali/NetHunter as a separate environment, preserving existing installations and data.
2. Reconcile ALHacking, DarkFly and related catalogs by exact upstream provenance, dependencies, ARM64/Android compatibility and risk.
3. Separate cataloguing, compatibility checks, installation planning, installation and activation.
4. Keep destructive, credential theft, phishing, persistence, evasion and disruption functions unavailable; permit only legitimate, authorized defensive workflows.
Exit gate: provenance and compatibility evidence, explicit per-tool permissions and safe operational tests.

### Phase 9 — Development ecosystem

1. Integrate IDE, Git, build tools, SDKs, language runtimes, databases and project environments through registered adapters.
2. Inventory REA, Robin, Crush, Codex and existing projects before any repair or installation.
3. Apply side-by-side dependency isolation and preserve existing project-local configuration.
Exit gate: representative development workflows pass without regressions to existing projects.

### Phase 10 — AI ecosystem

1. Register providers, models, local inference runtimes and agents with provenance, compatibility, health and secret-safe metadata.
2. Integrate FreeLLMAPI, Ollama, Billion Context and existing agent systems without replacing native memory or provider settings.
3. Scope shared context by project/session/principal; prevent one agent from authorizing another.
Exit gate: routing, context boundaries, failure fallback and credential isolation are verified.

### Phase 11 — Automation and intelligence

1. Add multi-agent orchestration, persistent jobs, schedules, event triggers, observability and recovery.
2. Require each delegated operation to retain its own principal, capabilities, policy and approval context.
3. Add offline/network recovery, cancellation and idempotency.
Exit gate: end-to-end job lifecycle and recovery evidence.

### Phase 12 — DarkGPT integration

1. Inspect and preserve existing DarkGPT projects and recovery snapshots.
2. Integrate only legitimate model/provider, chat, coding and defensive research workflows through registered adapters.
3. Keep unsafe malware, credential theft, phishing, persistence, evasion and destructive payload execution disabled.
Exit gate: integration does not bypass shared policy, logging, context isolation or existing project state.

### Phase 13 — Final integration, acceptance and release

1. Reconcile every phase's checkpoint and close all blocking findings.
2. Run the complete authorized test matrix across Android, ARM64, Termux, ext4, Ubuntu, Debian, Kali, root, Shizuku, browser, IDE, MCP, Netcap and agents.
3. Verify app identity, signer continuity, updater compatibility, backup/restore, migration rollback, audit durability and security boundaries.
4. Obtain explicit approval before production APK build, signing, installation or publication.
Exit gate: signed release candidate with traceable source, reproducible evidence, documented limitations and rollback plan.

## Existing work and branch policy

- Installed v172 source commit is the authoritative starting point for this roadmap.
- Existing PR #1 (`antigem-unified-architecture`) contains useful ecosystem prototypes and a read-only Shared Termux integration, but it is based on `standalone`, not the v172 source lineage. It is a donor/reference branch only until every file is reconciled.
- PR #1's recorded parallel Dev workflow run 50444954674 failed at the build-and-unit-test step; no successful APK artifact is established by that run.
- GW-0A work in `gazi007/antigem-private` is a separate repository/branch and must be reconciled by exact source and contract comparison, not assumed to be present in this repository.
- No PR is merged and no source code is copied from divergent branches by this checkpoint.

## Phase 1 initial findings

- v172 contains existing Android automation, root/Shizuku, Termux, Ubuntu chroot, IDE, browser/MCP, mini-app, Netcap and agent/team systems.
- v172's Termux HOME/PREFIX defaults are app-private (`filesDir/home` and `filesDir/usr`); its relocation helper is not proof of shared ext4 HOME/PREFIX ownership.
- The built-in chroot installer is Ubuntu-oriented; Debian/Kali require independent provisioning and lifecycle support.
- Existing per-subsystem permissions and Teams broker must be preserved; neither is a universal execution gateway.
- No universal request-bound approval ticket, capability registry, durable universal job/audit path or complete adapter enforcement is established at v172.
- The existing architecture PR's Termux integration is read-only inventory via Termux RUN_COMMAND and is not a generic shell API; its Android callback/permission flow was explicitly not device-verified in the PR description.
- The PR's policy broker is explicitly an in-process prototype and not process isolation.

## Current checkpoint

- Phase 1: source baseline and source-to-architecture map complete. See `ecosystem/PHASE1_V172_SOURCE_MAP.md`.
- Phase 1 preservation boundary: no application code, private data, settings, permissions, rootfs, mounts, symlinks or installed packages changed.
- PR #1 donor workflow 50444954674 failed at its build/unit-test step; no successful APK artifact is established.
- Private PR #2 GW-0A test-only workflow 50708958648 succeeded across Android unit tests, Go, Netcap, build-policy/provenance and browser workflow tests. This is donor-branch evidence only, not v172 integration evidence.
- Private PR #20 environment-discovery/storage work remains donor-only; its description says tests were added but not run and no runtime migration/activation occurred.
- No APK was built, signed, installed or published. No local build/test was run in this checkpoint.
- Next: Phase 2 contract design and compatibility reconciliation before any gateway implementation.
## Additional donor-branch findings (2026-12-21)

### Private GW-0A work

- `gazi007/antigem-private` PR #2 contains the typed Kotlin Policy Snapshot v1 contract and a Kotlin canonical JSON serializer plus golden-vector tests.
- Its recorded test-only CI run 50708958648 completed successfully: Android unit tests, Go IDE bridge tests, Netcap tests, build-policy/provenance tests and browser workflow tests all completed successfully. This is evidence for that private PR commit only; it does not establish that the code is integrated into the v172 baseline or that the complete execution gateway is operational.
- The serializer explicitly preserves the existing JavaScript schema-v1 canonicalization format and does not claim RFC 8785/JCS compliance. Keep that compatibility behavior; do not silently change signed bytes.
- GW-0A remains declarative policy-contract work. It does not implement request-bound single-use approvals, durable execution jobs/audit, or connect privileged adapters.

### Private environment-discovery and storage work

- Private PR #20 adds typed read-only discovery for Termux packages/companions, HOME/PREFIX descriptors, ext4/disk images, rootfs directories/archives and distribution candidates. It preserves scope coverage and reports blocked/incomplete scans instead of claiming unvisited locations are empty.
- It adds bounded Storage Access Framework traversal and artifact-header recognition. A candidate image or directory is not considered launch-ready merely because its name or header matches.
- Its storage-routing work adds canonical path containment, symlink/traversal rejection, mount identity checks using mount information, fail-closed behavior when a selected mount disappears, and independent HOME/PREFIX selection.
- Migration preflight is read-only: it checks capacity, overlap, existing destinations, symlinks and scan limits; it does not copy, create, delete or redirect data. The documented default reserve is 200 MiB.
- The storage audit identifies additional consumers beyond Termux HOME/PREFIX: mini-app package staging and signed payloads, mini-app per-app data/SQLite, downloads, bridge attachments, image/media caches, cache janitor eviction, rootfs archives and model assets. Relocation must update accounting and recovery, not merely change a base directory.
- SQLite WAL/SHM consistency, active mini-app pages/workers, cache eviction, mount lifecycle, free-space calculations and restore behavior are explicit preconditions before any storage routing activation.
- PR #20's own description says several providers/resolvers are not yet wired to all runtime consumers; tests were added but not run; no migration, APK build, install or merge is claimed.

### Repository ownership and integration rule

- The private workspace does not contain the verified v172 source commit as a comparable Git ancestor (the cross-repository commit comparison returned not found). Treat its branches/PRs as donor implementations and evidence, not as the source baseline.
- The active roadmap branch is therefore kept in `gazi007/antigem`, rooted at the exact v172 source commit. Port only reviewed, compatible changes into this lineage, preserving its package identity and source history.
- Do not merge PR #1, PR #2 or PR #20 wholesale. Compare file-by-file, reconcile contracts and dependencies, and preserve unmodified v172 behavior.

## Phase 1 decisions added

1. Storage routing must be per-area and mount-aware, with app-private secrets/trust metadata and user-visible exports kept distinct from managed internal downloads.
2. External HOME and PREFIX selection must be independent; neither becomes active until its exact root is verified, backup/restore is proven, and all hard-coded Termux paths and package hooks are accounted for.
3. A storage migration must account for SQLite WAL/SHM, active workers, caches and janitor eviction, package staging, bootstrap downloads, rootfs archives and model assets.
4. Discovery coverage is a first-class result: accessible, blocked, unscanned, truncated, verified candidate and runtime-ready must remain distinct states.
5. CI evidence must identify repository, branch, commit, workflow and exact tasks. A passing test-only run on a donor branch is not a v172 integration pass.
6. Existing Termux RUN_COMMAND inventory remains a fixed, bounded read-only bridge; it must not be generalized into arbitrary shell execution.
## Phase 2 implementation checkpoint

- Added `ecosystem/PHASE2_EXECUTION_CONTRACTS.md` with the full versioned contract, lifecycle, signing, trust, crash-safety and route-binding design.
- Added `data/execution/contract/ExecutionContractsV1.kt` with initial typed Kotlin contract models and structural validators.
- Added `app/src/test/java/ai/antigem/data/execution/contract/ExecutionContractsV1Test.kt` test source; it has not been executed.
- No cryptographic ticket verifier/signer, persistent single-use consumption, universal gateway, adapters, or route changes are implemented yet.
- No compile, test, APK build, install, release, privileged execution or storage migration was performed.
- Phase 2 remains in progress; contract wire compatibility and source-level review must be completed before gateway implementation.
- Ported the GW-0A schema-v1 policy snapshot model, canonical JSON serializer and golden-vector test source into the v172 branch, reusing the shared `PolicyEffectV1` wire enum rather than duplicating it.
- Added policy snapshot semantic validation for version, expiry and global/component/operation rule scope. No cryptographic verification or execution enforcement is enabled by this work.
- All newly added test sources remain unexecuted; no Gradle task or CI workflow was triggered.
- Added `ExecutionRequestJsonV1` for canonical request/payload SHA-256 digests and strict serialization; request validation now checks that the supplied input digest matches the canonical payload.
- Request schema version is explicit in serialized requests. Duplicate JSON object-key rejection remains an open Phase 2 parser-hardening item.
- No tests were executed.
- Added machine-readable JSON Schemas for execution contracts v1 and policy snapshot v1 under `ecosystem/schemas/`. They are not yet validator-checked or cross-checked against generated Kotlin fixtures.
- Added duplicate-key preflight parsing for signed policy and execution-request JSON, including escaped-equivalent key detection and a nesting limit. Test source is present but unexecuted.
- Added a shared canonicalization fixture consumed by both Kotlin and JavaScript test sources, plus the JavaScript schema-v1 reference canonicalizer/verifier. Cross-runtime parity tests have not been run on the v172 branch.
- Enforced deny-by-default at the policy snapshot validator and schema level; explicit component/operation allow rules remain subject to the most-restrictive policy evaluation.
- Added a shared execution-request fixture checked by both Kotlin and Node test sources for canonical bytes, payload digest and full request SHA-256. Cross-runtime tests remain unexecuted.
- Added round-trip test source for all serializable execution-contract objects and aligned optional audit fields with the schema. Tests remain unexecuted.