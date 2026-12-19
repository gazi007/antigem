import { discover } from "../integrations/discovery.mjs";

const RUNTIME_IDS = Object.freeze(["runtime.kali", "runtime.debian", "runtime.ubuntu", "runtime.alpine"]);

export async function getRuntimeInventory(options = {}) {
  const result = await discover({ ...options, probeRuntimes: options.probeRuntimes ?? true });
  return {
    schema_version: 1,
    mode: "runtime_inventory_and_plan_only",
    runtimes: result.linux_runtimes.map(runtime => ({
      id: runtime.id, name: runtime.name, alias: runtime.proot_distro_alias,
      launcher: runtime.launcher, launcher_present: runtime.launcher_present,
      installed: runtime.proot_distro_installed, identity: runtime.identity,
      status: runtime.status, execution: "not_started",
    })),
    safeguards: { starts_no_shells: true, executes_no_user_commands: true, installs_nothing: true, changes_no_rootfs: true },
  };
}

export async function planRuntimeLaunch(runtimeId, { args = [], policyStatus = { ready: false }, inventoryOptions = {} } = {}) {
  if (!RUNTIME_IDS.includes(runtimeId)) return { ok: false, reason: "unknown_runtime", available: [...RUNTIME_IDS] };
  const inventory = await getRuntimeInventory(inventoryOptions);
  const runtime = inventory.runtimes.find(item => item.id === runtimeId);
  if (!runtime.installed || !runtime.launcher_present || runtime.status !== "container_and_launcher_verified") {
    return { ok: false, reason: "runtime_not_verified", runtime };
  }
  if (!Array.isArray(args) || args.some(value => typeof value !== "string")) return { ok: false, reason: "args_must_be_string_array" };
  if (policyStatus?.ready !== true) return { ok: false, reason: "policy_gateway_not_ready", runtime: runtimeId };
  return {
    ok: true, mode: "plan_only", runtime: runtimeId,
    executable: runtime.launcher, argv: [...args], executed: false,
    note: "A verified policy gateway is necessary but not sufficient; a separately approved runtime adapter is still required.",
  };
}
