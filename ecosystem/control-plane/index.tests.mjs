import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, rm, readFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { loadState, setMode, getStatus, MODES } from "./index.mjs";

test("default state is safe and does not require writes", async () => {
  const dir = await mkdtemp(join(tmpdir(), "ecosystem-control-"));
  try {
    const state = await loadState(join(dir, "missing.json"));
    assert.equal(state.active_mode, "standard");
    assert.equal(state.settings.auto_execute, false);
    assert.equal(state.settings.preserve_existing_environments, true);
  } finally { await rm(dir, { recursive: true, force: true }); }
});

test("mode switching persists only a declared mode", async () => {
  const dir = await mkdtemp(join(tmpdir(), "ecosystem-control-"));
  const path = join(dir, "state.json");
  try {
    const changed = await setMode("development", { statePath: path, now: "2026-12-18T00:00:00.000Z" });
    assert.equal(changed.ok, true);
    assert.equal((await loadState(path)).active_mode, "development");
    const invalid = await setMode("root_everything", { statePath: path });
    assert.equal(invalid.ok, false);
    assert.equal((await loadState(path)).active_mode, "development");
  } finally { await rm(dir, { recursive: true, force: true }); }
});

test("status exposes honest integration boundaries and preservation safeguards", async () => {
  const status = await getStatus({ root: resolve(".") });
  assert.equal(status.control_plane, "operational_prototype");
  assert.match(status.policy_engine, /fail_closed/);
  assert.equal(status.policy_gateway.ready, false);
  assert.equal(status.safety.auto_execute, false);
  assert.equal(status.discovery.mode, "read_only_discovery");
  assert.equal(status.termux_capabilities.mode, "read_only_termux_capability_discovery");
  assert.equal(status.termux_capabilities.safeguards.executes_commands, false);
  assert.equal(status.termux_capabilities.safeguards.modifies_existing_files, false);
  assert.ok(status.components.some(item => item.id === "termux.capability-discovery"));
  assert.ok(status.components.some(item => item.id === "termux.android-bridge"));
  assert.equal(status.runtimes.mode, "runtime_inventory_and_plan_only");
  assert.equal(status.runtimes.runtimes.length, 4);
  assert.equal(status.runtimes.safeguards.executes_no_user_commands, true);
  assert.equal(status.security_catalog.tool_count, 78);
  assert.equal(status.security_catalog.safeguards.catalogue_does_not_execute, true);
  assert.equal(status.security_compatibility.total_tools, 78);
  assert.equal(status.security_compatibility.safeguards.no_packages_installed, true);
  assert.equal(status.security_install_plan.total_tools, 78);
  assert.equal(status.security_install_plan.safeguards.no_install_or_upgrade, true);
  assert.equal(status.orchestration.execution.enabled, false);
  assert.equal(status.orchestration.safeguards.reads_credential_values, false);
  assert.equal(status.storage.mode, "read_only_storage_health");
  assert.equal(status.storage.safeguards.creates_or_deletes_backups, false);
  assert.equal(status.safety.core_antigem_mutation, "prohibited_by_foundation");
  assert.ok(status.components.some(item => item.id === "core.antigem"));
  assert.equal(Object.keys(MODES).length, 5);
});
