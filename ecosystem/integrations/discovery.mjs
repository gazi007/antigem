import { access, readFile } from "node:fs/promises";
import { constants } from "node:fs";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";

const ROOT = resolve(fileURLToPath(new URL("..", import.meta.url)));
const HOME = "/mnt/termux300/termux/home";

const PROJECTS = [
  { id: "security.alhacking", name: "ALHacking", path: "Projects/ALHacking", category: "security_workspace", status: "restricted_review", policy: "inventory_only_no_execution", reason: "Legacy launcher includes credential theft, phishing, bombing, and disruption workflows." },
  { id: "security.darkfly", name: "DarkFly-Tool", path: "Projects/DarkFly-Tool", category: "security_workspace", status: "present_unvalidated", policy: "dry_run_and_allowlisted_defensive_tools_only" },
  { id: "ai.darkgpt", name: "DarkGPT-Chatbot", path: "Projects/DarkGPT-Chatbot", category: "ai_application", status: "partial_recovery", policy: "no_production_launch_until_entrypoint_and_tests_verified" },
  { id: "ai.freellmapi", name: "FreeLLMAPI", path: "Projects/freellmapi", category: "model_gateway", status: "source_present", policy: "local_api_adapter_pending" },
  { id: "context.billion", name: "Billion Context", path: "Projects/billion-context", category: "context_engine", status: "source_present", policy: "cli_or_plugin_adapter_pending" },
  { id: "agent.robin", name: "Robin", path: "Projects/robin", category: "agent_platform", status: "source_present", policy: "local_mcp_adapter_pending" },
  { id: "agent.rea", name: "REA CLI", path: "Projects/rea-cli", category: "agent_cli", status: "source_present", policy: "cli_adapter_pending" },
];

const DISTROS = [
  { id: "runtime.kali", name: "Kali", alias: "kali", launcher: "bin/kali" },
  { id: "runtime.debian", name: "Debian", alias: "debian13", launcher: "bin/debian" },
  { id: "runtime.ubuntu", name: "Ubuntu", alias: "ubuntu", launcher: "bin/ubuntu" },
  { id: "runtime.alpine", name: "Alpine", alias: "alpine", launcher: "bin/alpine" },
];

async function exists(path) {
  try { await access(path, constants.F_OK); return true; }
  catch { return false; }
}

function parseOsRelease(text) {
  const fields = Object.fromEntries(text.split(/\r?\n/).filter(Boolean).map(line => {
    const i = line.indexOf("=");
    return i < 0 ? [line, ""] : [line.slice(0, i), line.slice(i + 1).replace(/^"|"$/g, "")];
  }));
  return { id: fields.ID ?? null, name: fields.PRETTY_NAME ?? fields.NAME ?? null, version: fields.VERSION_ID ?? null };
}

async function distroIdentity(root) {
  try { return parseOsRelease(await readFile(resolve(root, "etc/os-release"), "utf8")); }
  catch { return null; }
}

function probeContainerIdentity(alias) {
  const result = spawnSync("proot-distro", ["login", "--isolated", alias, "--", "/bin/cat", "/etc/os-release"], {
    encoding: "utf8", timeout: 15000,
  });
  return result.status === 0 ? parseOsRelease(result.stdout) : null;
}

export async function discover({ home = HOME, probeRuntimes = false } = {}) {
  let installedAliases = [];
  let runtimeProbe = { attempted: false, available: false };
  if (probeRuntimes) {
    const result = spawnSync("proot-distro", ["list"], { encoding: "utf8", timeout: 10000 });
    runtimeProbe = { attempted: true, available: result.status === 0 };
    if (result.status === 0) {
      installedAliases = [...(result.stdout + "\n" + result.stderr).matchAll(/^\s*\*\s+([a-z0-9_-]+)\s*$/gm)].map(match => match[1]);
    }
  }
  const projects = [];
  for (const item of PROJECTS) {
    const path = resolve(home, item.path);
    projects.push({ ...item, path, present: await exists(path) });
  }
  const distros = [];
  for (const item of DISTROS) {
    const launcher = resolve(home, item.launcher);
    const launcherPresent = await exists(launcher);
    const alias = item.alias;
    const containerInstalled = installedAliases.includes(alias);
    const identity = probeRuntimes && containerInstalled ? probeContainerIdentity(alias) : null;
    distros.push({
      ...item, launcher, launcher_present: launcherPresent,
      proot_distro_alias: alias, proot_distro_installed: probeRuntimes ? containerInstalled : null,
      identity,
      status: containerInstalled && launcherPresent ? "container_and_launcher_verified" :
        containerInstalled ? "container_installed_launcher_missing" :
        launcherPresent ? "launcher_present_container_unverified" : "not_found",
    });
  }
  return {
    schema_version: 1,
    mode: "read_only_discovery",
    runtime_probe: runtimeProbe,
    generated_at: new Date().toISOString(),
    projects,
    linux_runtimes: distros,
    safeguards: {
      executes_nothing: true,
      installs_nothing: true,
      mutates_existing_projects: false,
      restricted_security_projects_are_not_launchable: true,
      rootfs_paths_are_not_assumed_from_launcher_names: true,
      distro_identity_is_read_from_container_os_release: true,
    },
  };
}

export async function main() {
  const result = await discover({ probeRuntimes: true });
  process.stdout.write(JSON.stringify(result, null, 2) + "\n");
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) await main();
