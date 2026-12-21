# Phase 2 — canonical execution contracts and compatibility design

Status: design specification only. No runtime gateway or privileged adapter is implemented by this document.

Baseline: AntiGem v3.0.0-beta.1 (172), source commit `7b661caea5bf42e32dd05c5e47424c1061bc81ba`.

## 1. Authority and compatibility

- Kotlin/native Android enforcement is the production authority for Android-hosted execution. JavaScript EcosystemFoundation remains a reference/control-plane implementation and must conform to the same versioned fixtures.
- Existing AntiGem permission systems remain active and additive: Android/ADB/Shizuku/root access, Teams approvals, mini-app manifest permissions, browser session controls, extension permissions and network controls are not removed or weakened.
- The current Teams `Policy`/`Broker` is scoped to Teams member requests; it is not the universal execution policy.
- The existing JavaScript policy broker is an in-process prototype. Registered handlers are trusted host functions; this is not process isolation or a hardened sandbox.
- Policy signing and one-operation approval are separate cryptographic and authorization concepts.

## 2. Canonical objects

### ExecutionRequest

Required fields:

- `schema_version`: explicit request-contract version.
- `execution_request_id`: globally unique immutable ID for this execution attempt.
- `originating_request_context_id`: separate correlation ID; never substitute it for the execution ID.
- `created_at` and `expires_at`: bounded validity window enforced at execution time.
- `principal`: verified subject kind/ID, issuer, authentication evidence and agent/delegation chain.
- `component_id`, `adapter_id`, `adapter_version`, `operation_id`.
- `target`: stable target identity, package/app/device/session/tab/remote host as appropriate.
- `environment`: stable environment identity and verified descriptor version (Termux prefix, distro rootfs, IDE workspace, browser session, etc.).
- `requested_capabilities`: normalized, unique capability identifiers with resource scopes.
- `input_digest`: digest of canonical operation inputs; raw secrets are excluded from audit and declarative registry metadata.
- `idempotency_key`: stable key for safe reconciliation of retries.
- `payload`: typed operation-specific data. A shell command, where an existing compatibility route requires one, is request input bound by digest and policy—not registry metadata or an unbound free-form handler argument.

The request is immutable after creation. Any change to operation, payload, principal, target, environment or capability set creates a new execution request and digest.

### ExecutionContext

Created only by the trusted host after validating the request. It contains the verified principal, target/environment descriptors, effective capability grants, policy snapshot identity, approval-ticket state, cancellation/deadline and trace IDs. Adapters receive this context as an immutable argument; they do not reconstruct identity or privilege from caller-supplied JSON.

### CapabilityGrant

Each grant identifies subject, component, operation, resource scope, target/environment, issuer, policy version, issue/expiry, constraints and revocation state. Capabilities are granular and non-transferable by default. Discovery and registration never grant capabilities.

### PolicyDecision

Allowed values: `allow`, `deny`, `defer` (including approval-required). The decision records policy version/digest, evaluator version, evaluation timestamp, expiry, verified principal/target/environment identities, required and satisfied capabilities, matched global/component/operation rules, reasons and approval state. Allow is invalid if required identity, capability, validity or approval evidence is absent.

### ApprovalTicket

An approval ticket is bound to exactly one execution request and its immutable digest/input digest, principal, component, operation, target, environment, policy version, approver, issue/expiry and unique nonce. It is single-use and consumed atomically with the job transition and audit event. Approval cannot be cached by tool name, command prefix, metadata or session alone.

### AdapterDescriptor

Declares stable adapter ID/version, source/provenance, supported operation IDs, capability requirements, target/environment constraints, trust level, lifecycle support, cancellation and recovery behavior. It contains no executable shell command, secret or untrusted dynamic entrypoint.

### ExecutionJob, ExecutionReceipt and AuditEvent

- Job states include `created`, `waiting_approval`, `queued`, `running`, `succeeded`, `failed`, `cancelled`, `interrupted` and `outcome_unknown`.
- A receipt records the request ID/digest, adapter/version, start/end, exit/outcome classification, output digest/reference and recovery status; never put credentials or sensitive output into ordinary audit fields.
- Audit is durable and append-only with actor, request, decision, approval consumption, adapter, state transition, receipt and timestamps. Redaction and retention are explicit.
- Process death or transport loss after an external side effect may have occurred produces `outcome_unknown`; reconcile target state before retrying.

## 3. Authorization and dispatch lifecycle

1. Construct immutable request and canonical digest.
2. Validate schema, expiry, principal and delegation chain.
3. Resolve registered adapter and verify exact target/environment identity and current health.
4. Resolve capability grants and verify each scope against requested operation/resource.
5. Verify one authoritative signed policy snapshot and evaluate global, component and operation restrictions; the most restrictive result wins.
6. Deny by default on missing/invalid policy, identity, adapter, capability, expiry or trust.
7. If approval is required, show the owner the exact operation, target, environment, risk and input summary; obtain an owner-approved request-bound ticket.
8. Revalidate request digest, policy version, ticket expiry, target/environment and capabilities immediately before dispatch.
9. Atomically consume the single-use ticket and transition the durable job to `running` with an audit event.
10. Invoke the adapter with immutable verified context; await asynchronous completion and cancellation.
11. Persist receipt, final state and audit. On uncertain side effects, record `outcome_unknown` and reconcile instead of blindly retrying.

## 4. Policy and signing compatibility

- Preserve schemaVersion-1 JavaScript canonicalization/signing bytes exactly. The current JS canonicalizer sorts object keys, preserves array order and uses JavaScript JSON number/string serialization.
- The GW-0A Kotlin `PolicyCanonicalJsonV1` explicitly does not claim RFC 8785/JCS compliance. Do not silently replace its wire format. A future JCS migration requires a new schema/signature version and dual-version migration plan.
- Golden vectors must cover recursive key ordering, UTF-16 key ordering, Unicode/surrogate handling, control-character escaping, arrays, negative zero, exponent thresholds, subnormal values, maximum finite values, and ECMAScript number formatting boundaries.
- Strict parsing must reject unknown fields, unsupported enum values, malformed timestamps, invalid expiry, duplicate IDs/rules where forbidden, non-finite numbers and ambiguous duplicate JSON object keys before canonicalization.
- Typed Kotlin models are not validation by themselves. Add an explicit schema/version/semantic validator before accepting a snapshot.
- The policy snapshot verifier must bind the signature to the exact canonical bytes, expected trusted key ID/fingerprint, supported algorithm, validity window and policy version.
- Keep one authoritative verified policy snapshot for a dispatch; do not mix verification results from different versions.

## 5. Owner trust

- Reuse the existing Android Keystore-backed trust-store design where compatible: AES-256-GCM encrypted trust records, explicit owner enrollment/revocation, P-256 public-key validation, canonical SubjectPublicKeyInfo DER fingerprint and hardware-backed TEE/StrongBox acceptance.
- Preserve revocation history and fail closed if trust records are malformed, unavailable, tampered or inconsistent. Review the existing bounded revocation-history migration before changing its format.
- Never store private signing keys, trust anchors or revocation authority on shared ext4.
- A policy signature proves policy origin/integrity; it does not prove owner approval for a specific operation.

## 6. Asynchronous execution and crash safety

- The existing JS broker's handler contract must not report success before a returned Promise/thenable settles. Reject or explicitly await asynchronous handlers; never treat a Promise object as a successful side effect.
- Handlers receive immutable verified context. No zero-argument handler may infer its own authority from mutable global state.
- Approval and execute must be joined by the request digest and ticket ID; a standalone authorize call is not sufficient to authorize a later, modified execute call.
- Persist ticket consumption, job state transition and audit event transactionally. Enforce unique ticket nonce and idempotency key constraints.
- On crash, distinguish `not_started`, `running`, `outcome_unknown` and terminal states. Never replay a non-idempotent command merely because the caller did not receive a response.

## 7. Route-specific policy binding

- Android/ADB/Shizuku/root: distinguish shell-user from root privilege; bind device identity and selected access mode; retain explicit owner approval for root/security/credential/destructive operations.
- Termux/Linux: bind exact Termux package, HOME/PREFIX root, mount identity, distro/rootfs identity, user, privilege mode and working directory. A read-only inventory bridge is not a shell execution adapter.
- Browser: separate read, interact and submit; bind approval to tab/session/domain and revalidate content integrity and navigation state before side effects.
- Extensions and mini-apps: preserve their own manifest/signature/permission checks, add gateway checks outside them, and do not claim their current runtimes are hardened process sandboxes.
- IDE/remote SSH: bind workspace, host key/remote identity, account and session; redact credentials; reconcile uncertain remote side effects.
- Netcap: use operation-specific network capabilities, destination/scope constraints, engine version and integrity pin.
- Agents/Teams: delegated agents retain their own principal and cannot authorize another agent; existing Teams-specific broker remains an inner control.

## 8. Persistence and storage boundary

- Durable jobs, tickets, receipts, audit and policy metadata are app-owned security state. They must remain available when Termux/ext4 is detached or unavailable.
- Room is only a candidate pending dependency/toolchain compatibility review; do not add or downgrade dependencies as part of the contract design.
- If Room/SQLite is adopted, ticket consumption + job transition + audit must be transactional; migrations must be versioned and non-destructive.
- Shared ext4 may hold large non-secret runtime data and caches, but must not be a prerequisite for Android authorization or owner trust.

## 9. Current evidence and open gaps

- v172 has subsystem-specific permissions and execution paths but no demonstrated universal immutable ExecutionRequest or common gateway.
- PR #1's JS policy engine has useful evaluator, signature verifier, registry validator, adapter contract and runtime-gateway prototypes. Its broker is explicitly in-process and invokes registered handlers with no immutable verified context; audit is in-memory; approval is not a request-bound single-use ticket.
- The JS broker currently rejects `AsyncFunction` registrations but its synchronous `execute` path calls `entry.handler()` and immediately returns its value. Promise/thenable completion semantics therefore need explicit treatment.
- Private PR #2 GW-0A adds `PolicySnapshotV1`, `PolicyCanonicalJsonV1` and golden-vector tests. Its test-only CI run succeeded, but this is not integration into v172 and does not supply the complete execution request/gateway contracts.
- Private `OwnerKeyTrustStore`/`OwnerKeyTrustRules` are candidate reusable implementations; they are not present in the v172 source tree and require reviewed, compatible integration.
- Existing Teams `Policy`/`Broker` is separate and must not be mistaken for a universal authorization service.

## 10. Phase 2 exit criteria

1. Versioned schemas and Kotlin/JavaScript shared fixtures cover every canonical object.
2. Request IDs, principal, target/environment, capabilities, policy version, expiry and approval bindings are unambiguous.
3. Canonicalization compatibility is demonstrated for schema v1 without changing signed bytes.
4. Trust, revocation, owner approval and one-operation approval are explicitly separated.
5. Durable state, transaction boundaries, idempotency and `outcome_unknown` semantics are specified.
6. Route-specific binding requirements and backward-compatibility adapters are mapped.
7. Only after design review should Phase 2 implementation be proposed as a separate, explained change batch.
## Initial Kotlin contract implementation checkpoint

Added on the v172 roadmap branch:

- `app/src/main/java/ai/antigem/data/execution/contract/ExecutionContractsV1.kt` — versioned request, principal claim/delegation, target/environment, capability request/grant, policy decision, approval ticket, adapter descriptor, job, receipt, audit and host-created verified-context models.
- Structural validators for request expiry/identity/digests, policy-decision validity, required/satisfied capability consistency, exact capability grant scope, request-bound approval ticket fields and signature encoding/length.
- `app/src/test/java/ai/antigem/data/execution/contract/ExecutionContractsV1Test.kt` — unit-test source for valid/invalid requests, duplicate capabilities, exact ticket binding, ticket expiry, policy decision identity/capability requirements, scoped grants and malformed signature encoding.

Important limits:

- This is contract/model work only. No policy signature verifier, ticket signer, durable nonce-consumption store, gateway dispatch, adapter connection, process isolation or Android UI is implemented.
- Structural signature checks do not prove cryptographic validity. A trusted verifier must validate the signature against the enrolled owner key and canonical ticket bytes.
- The ticket validator does not itself consume a ticket. Single-use enforcement requires a durable atomic transaction with the job transition and audit record.
- No Gradle compile or test run was performed. The tests are source only and remain unverified until an explicitly authorized check is run.
- No APK build, signing, installation, release, privileged execution or data migration occurred.
### Policy snapshot compatibility implementation

- Ported the private GW-0A schema-v1 typed policy snapshot and Kotlin canonical JSON serializer into the v172 source lineage.
- Reused the existing `PolicyEffectV1` enum in `ExecutionContractsV1.kt` to avoid duplicate wire types; its serialized values remain `allow`, `deny` and `approval_required`.
- Added strict `PolicySnapshotJsonV1` decoding and `PolicySnapshotValidatorV1` checks for schema version, policy version, expiry and global/component/operation rule scope.
- Added the GW-0A golden-vector test source plus policy expiry and rule-scope validation tests. They have not been run.
- The canonicalizer explicitly preserves the existing JavaScript schema-v1 format and is not claimed to implement RFC 8785/JCS. Duplicate JSON object-key rejection and full cross-runtime parity still require explicit acceptance evidence.
### Immutable request digest implementation

- Added `ExecutionRequestJsonV1` for strict serialization/deserialization, schema-v1 canonical request encoding, request SHA-256 and payload SHA-256.
- `ExecutionRequestV1.schemaVersion` is now explicit rather than silently defaulted, so the wire version is present in canonical request bytes.
- `validateRequest` recomputes the canonical payload digest and rejects a mismatch before the request can be considered structurally valid.
- Added test source for payload mutation detection and stable request digest generation. Not executed.
- Duplicate JSON object-key detection remains an open parser-hardening item; strict unknown-field handling alone does not prove duplicate-key rejection.
### Machine-readable schemas

- Added `ecosystem/schemas/execution-contracts-v1.schema.json` for the versioned execution request, principal/delegation, target/environment, capabilities, policy decision, approval ticket, adapter descriptor, job, receipt and audit event contracts.
- Added `ecosystem/schemas/policy-snapshot-v1.schema.json` for the existing policy snapshot schemaVersion 1 and its distinct global/component/operation rule scopes.
- The schemas use the Kotlin wire enum values and omit fields that Kotlin serialization omits when their nullable/default values are absent.
- Schema files are source artifacts only. No JSON Schema validator was run; format-assertion support and cross-checking against actual serialized Kotlin fixtures remain open.
### Duplicate-key parser hardening

- Added `JsonDuplicateKeyGuard`, a bounded-depth JSON pre-scan that decodes object-key escapes and rejects duplicate keys before kotlinx.serialization constructs a JSON object.
- Both policy snapshot and execution request decoders invoke the guard before strict deserialization.
- Added test source for same-object duplicates, escaped-equivalent keys, valid repeated names in separate objects, malformed JSON, nesting limits and decoder integration. Not executed.
- The scanner is a preflight guard; kotlinx.serialization remains responsible for the authoritative typed parse. Its parser behavior and the guard must be tested together before production use.
### Kotlin/JavaScript canonicalization conformance foundation

- Added the JavaScript reference `ecosystem/policy-engine/signature-verifier.mjs` from the donor architecture branch.
- Added one shared fixture file at `app/src/test/resources/execution/policy-canonical-json-v1.json`; both Kotlin and Node test sources consume the same input/expected vectors.
- Vectors cover nested key ordering, array order, escaping, Unicode/UTF-16 key ordering, negative zero, exponent thresholds, subnormal and maximum finite numbers.
- Added `ecosystem/policy-engine/signature-verifier.tests.mjs` and a Kotlin fixture-consuming test. Neither has been run on this branch.
- This establishes a common parity harness, not a verified parity result. The existing private GW-0A CI pass remains evidence only for its own commit.
### Deny-by-default invariant

- The Kotlin policy snapshot validator now rejects a global default effect other than `deny`; the policy snapshot JSON Schema encodes the same invariant.
- Added a test source for rejection of a globally permissive default. Not executed.
- Component/operation `allow` rules remain possible only as explicit signed exceptions; the evaluator must continue applying the most restrictive matching effect.
### Shared execution-request digest vector

- Added `app/src/test/resources/execution/execution-request-v1.json` with a canonical request JSON string, expected canonical bytes, payload digest and full request SHA-256.
- Kotlin unit-test source decodes the fixture through the strict request decoder and checks canonical bytes, request digest and payload binding.
- The Node reference test checks the same request canonical bytes, request digest and payload digest using the JavaScript canonicalizer.
- This is a shared cross-runtime fixture, but both test suites remain unexecuted on the v172 branch.
### Contract serialization coverage

- Added test source for strict round-trips of principal/delegation, target, environment, capability request/grant, policy decision, approval ticket, adapter descriptor, execution job, receipt and audit event.
- Optional nullable/default fields were aligned between Kotlin serialization and JSON Schema; audit metadata fields that may be absent now have explicit null defaults.
- This increases contract coverage but does not close Phase 2: no tests or schema validator have been run, and production signature verification, durable ticket consumption and gateway enforcement remain later-phase work.