import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { getSecurityCatalog } from "./catalog.mjs";

const execFileAsync = promisify(execFile);
const TARGETS = ["termux", "kali", "debian", "ubuntu", "alpine"];
const BLOCKED_INSTALL_RISKS = new Set(["high_risk", "unreviewed"]);
const SAFE_COMMAND = /^[A-Za-z0-9_.+-]{1,100}$/;

const BINARY_HINTS = {
  "darkflygit.aircrack-ng": "aircrack-ng",
  "darkflygit.dnsenum": "dnsenum",
  "darkflygit.enum4linux-ng": "enum4linux-ng",
  "darkflygit.hashcat": "hashcat",
  "darkflygit.john": "john",
  "darkflygit.masscan": "masscan",
  "darkflygit.metasploit-framework": "msfconsole",
  "darkflygit.nikto": "nikto",
  "darkflygit.responder": "Responder.py",
  "darkflygit.searchsploit": "searchsploit",
  "darkflygit.sqlmap": "sqlmap",
  "darkflygit.wpscan": "wpscan",
  "darkflygit.xsstrike": "xsstrike",
};

async function defaultBinaryLookup(binary) {
  if (!SAFE_COMMAND.test(binary)) return null;
  try {
    const { stdout } = await execFileAsync("which", [binary], { timeout: 2500, maxBuffer: 4096 });
    return stdout.trim().split("\n")[0] || null;
  } catch { return null; }
}

function packageCandidate(tool, target) {
  const install = tool.install ?? {};
  if (target === "termux") return install.termux_package ?? null;
  if (["kali", "debian", "ubuntu"].includes(target)) return install.package ?? null;
  return null;
}

function installRoute(tool, target) {
  const pkg = packageCandidate(tool, target);
  if (pkg) return { kind: target === "termux" ? "termux_package_candidate" : "apt_package_candidate", package: pkg };
  if (target === "alpine") return { kind: "unknown_no_apk_metadata" };
  if (tool.local_path && (tool.detected_manifests?.length || tool.source_id === "security.darkfly_git")) {
    return { kind: "source_build_candidate_requires_review" };
  }
  return { kind: "unknown_no_install_metadata" };
}

export async function buildInstallPlan(options = {}) {
  const catalog = await getSecurityCatalog(options);
  const binaryLookup = options.binaryLookup ?? defaultBinaryLookup;
  const plan = [];
  for (const tool of catalog.tools) {
    const hinted = tool.run ?? BINARY_HINTS[tool.id] ?? null;
    const binaryPath = hinted ? await binaryLookup(hinted) : null;
    const riskBlocked = BLOCKED_INSTALL_RISKS.has(tool.risk);
    const targets = Object.fromEntries(TARGETS.map(target => {
      const route = installRoute(tool, target);
      let state;
      if (binaryPath && target === "termux") state = "already_available_in_termux";
      else if (riskBlocked) state = "requires_separate_safety_review";
      else if (route.kind.endsWith("_candidate") || route.kind === "source_build_candidate_requires_review") state = "candidate_not_installed";
      else state = "unknown";
      return [target, { ...route, state }];
    }));
    plan.push({
      id: tool.id, name: tool.name, source_id: tool.source_id, risk: tool.risk,
      local_path: tool.local_path ?? null, executable_hint: hinted,
      detected_executable: binaryPath, termux_state: binaryPath ? "present" : "not_detected",
      storage_estimate_mb: Number.isFinite(tool.size_mb_estimate) ? tool.size_mb_estimate : null,
      targets,
      install_action: "not_executed",
      note: riskBlocked ? "Catalogue entry retained; no install instructions generated for this high-risk or unreviewed item." :
        "Package names are candidates from source metadata, not confirmation of repository availability or compatibility.",
    });
  }
  const statusCounts = plan.reduce((acc, item) => {
    const key = item.termux_state;
    acc[key] = (acc[key] ?? 0) + 1;
    return acc;
  }, {});
  const estimatedKnownMb = plan.reduce((sum, item) => sum + (item.storage_estimate_mb ?? 0), 0);
  return {
    schema_version: 1, mode: "non_executing_installation_plan",
    total_tools: plan.length, status_counts: statusCounts,
    known_size_estimate_mb: estimatedKnownMb,
    targets: TARGETS, tools: plan,
    safeguards: {
      no_package_manager_invoked: true, no_network_requests: true, no_install_or_upgrade: true,
      no_source_code_executed: true, high_risk_and_unreviewed_entries_not_given_install_steps: true,
      version_pins_preserved: true,
    },
  };
}
