# Phase 1 — Termux broker prototype milestone

Date: 2026-12-18

## Added
- policy-broker.mjs: local in-process broker prototype.
- policy-broker.tests.mjs: signature, registry, fixed-capability, execution-gate, expiry, audit, disable/recover, and fail-closed tests.

## Broker behavior
- Clones and freezes the supplied policy and registry at initialization.
- Validates the registry and verifies the Ed25519 policy signature using a separately supplied trusted public key.
- Registers only explicitly supplied in-process handlers for components marked operational.
- Binds each handler to its component, operation, and capability at registration. Callers cannot override the capability in an execution request.
- Runs a handler only when the evaluator returns Allow.
- Deny and Approval Required never invoke the handler.
- Expired policy snapshots fail closed at execution time.
- Does not accept shell strings, spawn processes, invoke root, or connect to AntiGem.

## Verification
- Node built-in test runner: 48 passed, 0 failed.
- policy-broker.mjs syntax check passed.
- No external packages installed.

## Security boundary and limitations
This is a library prototype, not a running service or production enforcement boundary. Registered handlers are trusted in-process code and are not sandboxed; code in the same process can bypass the broker. Trusted public-key provisioning, owner-controlled policy approval, key rotation/revocation, protected persistence, and process isolation are not yet implemented.

The current registry has no real operational project components, so this broker has not been connected to any existing Termux, AntiGem, Linux, provider, agent, or Hacking component. No project status was promoted to operational.
