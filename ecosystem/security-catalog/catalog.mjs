import { readFile, writeFile, mkdir } from "node:fs/promises";
import { dirname, resolve, isAbsolute } from "node:path";
import { fileURLToPath } from "node:url";
const DIR = dirname(fileURLToPath(import.meta.url));
const SOURCES = resolve(DIR, "sources.json");
const VALID_RISKS = new Set(["low", "dual_use", "high_risk", "unreviewed"]);
async function json(path) { return JSON.parse(await readFile(path, "utf8")); }

export function validateSource(source) {
  if (!source || typeof source !== "object") return { ok: false, reason: "source_must_be_object" };
  if (!/^[a-z0-9][a-z0-9._-]{1,80}$/.test(source.id ?? "")) return { ok: false, reason: "invalid_source_id" };
  if (typeof source.name !== "string" || !source.name.trim()) return { ok: false, reason: "source_name_required" };
  if (typeof source.repository !== "string" || !/^https:\/\/github\.com\/[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+(?:\.git)?$/.test(source.repository)) return { ok: false, reason: "repository_must_be_github_https_url" };
  return { ok: true };
}

export async function registerSource(source, { registryPath = SOURCES } = {}) {
  const valid = validateSource(source);
  if (!valid.ok) return valid;
  const registry = await json(registryPath);
  if (registry.sources.some(item => item.id === source.id || item.repository.toLowerCase() === source.repository.toLowerCase())) return { ok: false, reason: "source_already_registered" };
  registry.sources.push({ id: source.id, name: source.name, kind: "remote_repository_pending_review", repository: source.repository, enabled: false });
  await mkdir(dirname(registryPath), { recursive: true });
  await writeFile(registryPath, JSON.stringify(registry, null, 2) + "\n", { mode: 0o600 });
  return { ok: true, source: registry.sources.at(-1), note: "Registered as pending; no clone, network fetch, install, or execution was performed." };
}

export async function getSecurityCatalog({ registryPath = SOURCES } = {}) {
  const registry = await json(registryPath);
  const tools = [], sourceResults = [];
  for (const source of registry.sources.filter(item => item.enabled)) {
    const catalogPath = isAbsolute(source.catalog_file ?? "") ? source.catalog_file : resolve(dirname(registryPath), source.catalog_file ?? "");
    try {
      const data = await json(catalogPath), entries = data.tools ?? [];
      for (const entry of entries) {
        if (source.id === "security.darkfly") {
          const cats = entry.categories ?? [];
          tools.push({
            id: "darkfly." + entry.id, name: entry.name, source_id: source.id,
            source_repository: source.repository, upstream_source: entry.source,
            homepage: entry.homepage ?? null, license: entry.license ?? null, local_path: "/mnt/termux300/termux/home/Projects/DarkFly-Tool",
            run: entry.run ?? null, install: entry.install ?? {}, size_mb_estimate: entry.size_mb_estimate ?? null,
            description: entry.description, categories: cats, status: entry.status ?? "unverified",
            platforms: entry.platforms ?? {}, install_backend: entry.install?.backend ?? "unknown",
            version_pin: entry.install?.version_pin ?? null,
            risk: cats.includes("offensive") || cats.includes("post-exploitation") ? "high_risk" : "dual_use",
            execution_state: "not_assessed",
          });
        } else if (VALID_RISKS.has(entry.risk)) {
          tools.push({ ...entry, source_id: source.id, source_repository: source.repository, execution_state: "not_assessed" });
        }
      }
      sourceResults.push({ id: source.id, loaded: true, tool_count: entries.length, catalog_path: catalogPath });
    } catch (error) {
      sourceResults.push({ id: source.id, loaded: false, reason: error.code ?? "catalog_read_failed" });
    }
  }
  const unique = new Map();
  for (const tool of tools) {
    const normalizeSource = value => { let result = String(value ?? "").toLowerCase(); if (result.endsWith(".git")) result = result.slice(0, -4); while (result.endsWith("/")) result = result.slice(0, -1); return result; };
    const key = tool.name.toLowerCase() + "|" + normalizeSource(tool.upstream_source ?? tool.source);
    if (!unique.has(key)) unique.set(key, tool);
    else {
      const prior = unique.get(key);
      unique.set(key, {
        ...prior,
        local_path: prior.local_path ?? tool.local_path,
        alternate_local_paths: [...new Set([...(prior.alternate_local_paths ?? []), ...(tool.local_path ? [tool.local_path] : [])].filter(path => path !== (prior.local_path ?? tool.local_path)))],
        presence: prior.presence ?? tool.presence,
        platforms: Object.keys(prior.platforms ?? {}).length ? prior.platforms : (tool.platforms ?? {}),
        install: prior.install ?? tool.install,
        alternate_sources: [...new Set([...(prior.alternate_sources ?? []), tool.source_repository].filter(Boolean))],
      });
    }
  }
  return {
    schema_version: 1, mode: "catalogue_only", generated_at: new Date().toISOString(),
    source_count: registry.sources.length, active_source_count: registry.sources.filter(item => item.enabled).length,
    tool_count: unique.size, tools: [...unique.values()], sources: sourceResults,
    safeguards: { catalogue_does_not_install: true, catalogue_does_not_execute: true, future_sources_pending_review_by_default: true, repository_code_is_not_run: true },
  };
}
