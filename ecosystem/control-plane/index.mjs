import { readFile, mkdir, rename, writeFile } from "node:fs/promises";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { discover } from "../integrations/discovery.mjs";
import { discoverTermuxCapabilities } from "../integrations/termux-capabilities.mjs";
import { getDefaultPolicyGatewayStatus } from "../policy-engine/runtime-gateway.mjs";
import { getOrchestrationInventory } from "../orchestration/index.mjs";
import { getStorageHealth } from "../storage/health.mjs";
import { getRuntimeInventory } from "../runtimes/manager.mjs";
import { getSecurityCatalog } from "../security-catalog/catalog.mjs";
import { getCompatibilityReport } from "../security-catalog/compatibility.mjs";
import { buildInstallPlan } from "../security-catalog/install-planner.mjs";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const REGISTRY = resolve(ROOT, "component-registry.json");
const STATE = resolve(ROOT, ".state/control-plane.json");

export const MODES = Object.freeze({
  standard: Object.freeze({ description: "Balanced everyday workspace", capabilities: ["read", "develop"] }),
  development: Object.freeze({ description: "Software development workspace", capabilities: ["read", "develop", "build"] }),
  research: Object.freeze({ description: "Research and analysis workspace", capabilities: ["read", "research"] }),
  security_lab: Object.freeze({ description: "Isolated security-learning workspace; no tools are auto-executed", capabilities: ["read", "research", "lab"] }),
  recovery: Object.freeze({ description: "Inspection and recovery workspace; destructive operations remain disabled", capabilities: ["read", "recovery"] }),
});

const DEFAULT_STATE = Object.freeze({
  schema_version: 1,
  active_mode: "standard",
  mode_changed_at: null,
  settings: Object.freeze({ telemetry: false, auto_execute: false, preserve_existing_environments: true }),
});

async function readJson(path) {
  return JSON.parse(await readFile(path, "utf8"));
}

async function writeJsonAtomic(path, value) {
  await mkdir(dirname(path), { recursive: true });
  const temp = path + ".tmp";
  await writeFile(temp, JSON.stringify(value, null, 2) + "\n", { mode: 0o600 });
  await rename(temp, path);
}

export async function loadState(path = STATE) {
  try {
    const state = await readJson(path);
    if (state?.schema_version !== 1 || !Object.hasOwn(MODES, state.active_mode)) {
      throw new Error("unsupported_or_invalid_control_plane_state");
    }
    return state;
  } catch (error) {
    if (error.code === "ENOENT") return structuredClone(DEFAULT_STATE);
    throw error;
  }
}

export async function setMode(mode, { statePath = STATE, now = new Date().toISOString() } = {}) {
  if (!Object.hasOwn(MODES, mode)) {
    return { ok: false, reason: "unknown_mode", available: Object.keys(MODES) };
  }
  const state = await loadState(statePath);
  const next = { ...state, active_mode: mode, mode_changed_at: now };
  await writeJsonAtomic(statePath, next);
  return { ok: true, active_mode: mode, changed_at: now, capabilities: [...MODES[mode].capabilities] };
}

export async function getStatus({ root = ROOT, statePath = STATE } = {}) {
  const [registry, state, discovery, orchestration, storage, runtimes, security_catalog, security_compatibility, security_install_plan, termux_capabilities] = await Promise.all([readJson(resolve(root, "component-registry.json")), loadState(statePath), discover({ probeRuntimes: true }), getOrchestrationInventory(), getStorageHealth(), getRuntimeInventory(), getSecurityCatalog(), getCompatibilityReport(), buildInstallPlan(), discoverTermuxCapabilities()]);
  const components = registry.components.map(({ id, kind, state: componentState, preservation }) => ({
    id, kind, state: componentState, ...(preservation ? { preservation } : {}),
  }));
  return {
    name: "EcosystemFoundation",
    control_plane: "operational_prototype",
    policy_engine: "signed_broker_library_with_runtime_gateway_fail_closed_until_trusted_policy_configured",
    policy_gateway: getDefaultPolicyGatewayStatus(),
    active_mode: state.active_mode,
    mode: MODES[state.active_mode],
    settings: state.settings,
    components,
    discovery,
    runtimes,
    security_catalog,
    security_compatibility,
    security_install_plan,
    termux_capabilities,
    orchestration,
    storage,
    safety: {
      auto_execute: false,
      destructive_operations: "disabled_by_default",
      preserve_existing_environments: true,
      core_antigem_mutation: "prohibited_by_foundation",
    },
  };
}

export async function main(args = process.argv.slice(2)) {
  const [command = "status", value] = args;
  if (command === "status" || command === "components") {
    const status = await getStatus();
    process.stdout.write(JSON.stringify(command === "components" ? status.components : status, null, 2) + "\n");
    return 0;
  }
  if (command === "modes") {
    process.stdout.write(JSON.stringify(MODES, null, 2) + "\n");
    return 0;
  }
  if (command === "mode") {
    if (!value) {
      const state = await loadState();
      process.stdout.write(JSON.stringify({ active_mode: state.active_mode, available: Object.keys(MODES) }, null, 2) + "\n");
      return 0;
    }
    const result = await setMode(value);
    process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    return result.ok ? 0 : 2;
  }
  process.stderr.write("Usage: node control-plane/cli.mjs [status|components|modes|mode <name>]\n");
  return 2;
}
