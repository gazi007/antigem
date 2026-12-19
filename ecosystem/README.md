# AntiGem Ecosystem Foundation

This directory contains the additive control-plane and integration prototypes for the AntiGem Unified Architecture. It is kept separate from the existing Android application modules so the architecture can be validated without changing current app behavior.

Start with **[UNIFIED_ARCHITECTURE.md](UNIFIED_ARCHITECTURE.md)** for the complete architecture, preservation rules, existing-source mapping, security boundaries, and delivery gates.

## Included subsystems

- `policy-engine/` — registry validation, signed policy verification, policy evaluation, broker and adapter contracts.
- `control-plane/` — safe operating modes and consolidated status.
- `orchestration/` — agent/provider/context inventory and non-executing route planning.
- `integrations/` — read-only project, runtime, Termux package, executable and model discovery.
- `security-catalog/` — repository/tool cataloguing, compatibility assessment and non-executing install planning.
- `runtimes/` — Debian/Kali/Ubuntu/Alpine inventory and launch planning only.
- `storage/` — read-only filesystem and backup inventory.
- `android-companion/` — Android Keystore owner-approval companion source.

## Safety invariants

- Preserve the original `ai.antigem` package identity, release signer, private data, updater, and existing functionality.
- The original AntiGem core remains external and immutable by default.
- No dependency downgrade; incompatible versions stay isolated side by side.
- No secrets, API keys, tokens, private signing keys, or production trust anchors belong on shared ext4.
- Discovery and compatibility classification never authorize execution.
- High-risk or unreviewed security tools remain non-executable.
- Components remain non-operational until their adapters, policy enforcement, tests, health checks and recovery paths are verified.
- The default policy gateway is unconfigured and fail-closed. The broker is an in-process prototype, not process isolation.

## Test suite

Run from this directory:

```sh
node --test policy-engine/tests.mjs policy-engine/registry-validator.tests.mjs policy-engine/adapter-contract.tests.mjs policy-engine/policy-broker.tests.mjs policy-engine/owner-key-management.tests.mjs policy-engine/android-keystore-provider.tests.mjs policy-engine/runtime-gateway.tests.mjs control-plane/index.tests.mjs orchestration/index.tests.mjs integrations/discovery.tests.mjs integrations/termux-capabilities.tests.mjs security-catalog/catalog.tests.mjs security-catalog/compatibility.tests.mjs security-catalog/install-planner.tests.mjs runtimes/manager.tests.mjs storage/health.tests.mjs
```

The existing foundation test checkpoint was 86 passing tests before copying. Re-run from this repository path to validate the integrated copy. No Android compile, device pairing, production signing, or live agent execution is implied by the Node test result.
