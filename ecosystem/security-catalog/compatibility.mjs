import { access, readdir } from "node:fs/promises";
import { getSecurityCatalog } from "./catalog.mjs";

const FILE_LANGUAGES = new Map([
  ["pyproject.toml","Python"],["setup.py","Python"],["requirements.txt","Python"],["Pipfile","Python"],
  ["package.json","Node.js"],["go.mod","Go"],["Cargo.toml","Rust"],["Gemfile","Ruby"],
  ["composer.json","PHP"],["Makefile","C/C++ or native build"],["CMakeLists.txt","C/C++"],
]);
const RUNTIMES = ["termux","kali","debian","ubuntu","alpine"];

async function inspectLocalPath(path) {
  if (!path) return { presence: "not_locally_mapped", manifests: [], languages: [] };
  const manifests = new Set();
  let visited = 0;
  async function walk(current, depth) {
    if (depth > 2 || visited > 120) return;
    let entries;
    try { entries = await readdir(current, { withFileTypes: true }); }
    catch (error) { if (error.code === "ENOENT") throw error; return; }
    for (const entry of entries) {
      if (++visited > 120) break;
      if (entry.isFile() && (FILE_LANGUAGES.has(entry.name) || ["configure","configure.ac","build.gradle","build.gradle.kts"].includes(entry.name))) manifests.add(entry.name);
      else if (entry.isDirectory() && depth < 2 && ![".git","node_modules","vendor","venv",".venv","target","build","dist"].includes(entry.name)) await walk(current + "/" + entry.name, depth + 1);
    }
  }
  try {
    await access(path);
    await walk(path, 0);
    const found = [...manifests];
    return { presence: "present", manifests: found, languages: [...new Set(found.filter(file => FILE_LANGUAGES.has(file)).map(file => FILE_LANGUAGES.get(file)))] };
  } catch (error) {
    return { presence: error.code === "ENOENT" ? "missing" : "unreadable", manifests: [], languages: [] };
  }
}

function declaredSupport(value) {
  if (value === true) return "declared_supported";
  if (value === false) return "declared_unsupported";
  return "unknown";
}

export async function getCompatibilityReport(options = {}) {
  const catalog = await getSecurityCatalog(options);
  const tools = [];
  for (const tool of catalog.tools) {
    const localPaths = [...new Set([tool.local_path, ...(tool.alternate_local_paths ?? [])].filter(Boolean))];
    const localResults = await Promise.all(localPaths.map(inspectLocalPath));
    const local = {
      presence: localResults.some(item => item.presence === "present") ? "present" : (localResults[0]?.presence ?? "not_locally_mapped"),
      manifests: [...new Set(localResults.flatMap(item => item.manifests))],
      languages: [...new Set(localResults.flatMap(item => item.languages))],
    };
    const declared = tool.platforms ?? {};
    const support = Object.fromEntries(RUNTIMES.map(runtime => {
      if (runtime === "termux") return [runtime, declaredSupport(declared.termux)];
      if (declared.linux === true) return [runtime, "linux_declared_distro_package_unverified"];
      if (declared.linux === false) return [runtime, "declared_unsupported"];
      return [runtime, "unknown"];
    }));
    tools.push({
      id: tool.id, name: tool.name, source_id: tool.source_id,
      local_presence: local.presence, local_path: tool.local_path ?? null, alternate_local_paths: tool.alternate_local_paths ?? [],
      detected_languages: local.languages, detected_manifests: local.manifests,
      platform_support: support,
      architecture_support: tool.architectures ?? "unknown",
      install_backend: tool.install_backend ?? tool.install?.backend ?? "unknown",
      install_package: tool.install?.termux_package ?? tool.install?.package ?? null,
      compatibility_status: local.presence === "missing" ? "local_source_missing" :
        (declared.termux === true ? "termux_declared_but_not_runtime_tested" :
        (declared.linux === true ? "linux_declared_distro_specific_checks_needed" : "not_assessed")),
    });
  }
  const counts = tools.reduce((acc, tool) => {
    acc[tool.compatibility_status] = (acc[tool.compatibility_status] ?? 0) + 1;
    return acc;
  }, {});
  return {
    schema_version: 1, mode: "read_only_compatibility_assessment",
    total_tools: tools.length, status_counts: counts, tools,
    safeguards: { no_commands_executed: true, no_packages_installed: true, no_source_files_modified: true, no_compatibility_claim_without_evidence: true },
  };
}
