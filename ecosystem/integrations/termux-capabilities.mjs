import { access, readFile, readdir, stat } from "node:fs/promises";
import { constants } from "node:fs";
import { resolve, extname, basename } from "node:path";

const MODEL_EXTENSIONS = new Set([".gguf", ".ggml", ".ggjt", ".safetensors", ".onnx", ".tflite", ".litertlm", ".pte", ".pt", ".pth", ".bin", ".ckpt", ".pb", ".h5", ".keras", ".model", ".params", ".weights"]);
const SKIP_DIRS = new Set([".git", "node_modules", ".venv", "venv", "__pycache__", "proc", "sys", "dev", "tmp"]);
const KNOWN_COMMAND_TYPES = new Map([
  ["ollama", "model_runtime"], ["llama-server", "model_runtime"], ["llama-cli", "model_runtime"],
  ["llamafile", "model_runtime"], ["koboldcpp", "model_runtime"], ["vllm", "model_runtime"],
  ["codex", "agent"], ["crush", "agent"], ["claude", "agent"], ["opencode", "agent"],
  ["dsh", "agent"], ["robin", "agent"], ["rea", "agent"], ["freellmapi", "provider"],
  ["bili", "context_engine"], ["proot-distro", "linux_runtime"], ["git", "development"],
  ["python", "development"], ["python3", "development"], ["node", "development"],
  ["npm", "development"], ["cargo", "development"], ["rustc", "development"], ["go", "development"],
]);

function parseParagraphs(text) {
  return text.split(/\r?\n\s*\r?\n/).map(block => {
    const fields = {};
    for (const line of block.split(/\r?\n/)) {
      const match = /^([A-Za-z0-9-]+):\s*(.*)$/.exec(line);
      if (match) fields[match[1]] = match[2];
    }
    return fields;
  });
}

async function isAccessible(path) {
  try { await access(path, constants.F_OK); return true; }
  catch { return false; }
}

async function discoverPackages(statusPath) {
  if (!await isAccessible(statusPath)) return { available: false, packages: [] };
  try {
    const text = await readFile(statusPath, "utf8");
    const packages = parseParagraphs(text)
      .filter(item => item.Status === "install ok installed" && item.Package)
      .map(item => ({ name: item.Package, version: item.Version ?? null, architecture: item.Architecture ?? null }))
      .sort((a, b) => a.name.localeCompare(b.name));
    return { available: true, count: packages.length, packages };
  } catch { return { available: false, packages: [] }; }
}

async function discoverCommands(pathValue, maxCommands) {
  const directories = String(pathValue ?? "").split(":").filter(Boolean).map(entry => resolve(entry));
  const commands = new Map();
  // Reserve slots for recognized runtimes and agents before transient npx/node_modules bins.
  for (const [name, category] of KNOWN_COMMAND_TYPES) {
    for (const dir of directories) {
      const path = resolve(dir, name);
      try {
        const info = await stat(path);
        if (info.isFile() && (info.mode & 0o111) !== 0) {
          commands.set(name, { name, path, category });
          break;
        }
      } catch {}
    }
  }
  for (const dir of directories) {
    let entries;
    try { entries = await readdir(dir, { withFileTypes: true }); }
    catch { continue; }
    for (const entry of entries) {
      if (!entry.isFile() && !entry.isSymbolicLink()) continue;
      if (!/^[A-Za-z0-9_.+-]{1,100}$/.test(entry.name) || commands.has(entry.name)) continue;
      const path = resolve(dir, entry.name);
      try {
        const info = await stat(path);
        if (!info.isFile() || (info.mode & 0o111) === 0) continue;
        commands.set(entry.name, { name: entry.name, path, category: "cli_tool" });
      } catch {}
      if (commands.size >= maxCommands) break;
    }
    if (commands.size >= maxCommands) break;
  }
  return [...commands.values()].sort((a, b) => a.name.localeCompare(b.name));
}

async function scanModelFiles(root, { maxDepth, maxEntries, budget }) {
  const models = [];
  const stack = [{ path: root, depth: 0 }];
  while (stack.length && budget.visited < maxEntries) {
    const current = stack.pop();
    let entries;
    try { entries = await readdir(current.path, { withFileTypes: true }); }
    catch { continue; }
    for (const entry of entries) {
      budget.visited++;
      if (budget.visited > maxEntries) break;
      const path = resolve(current.path, entry.name);
      if (entry.isDirectory()) {
        if (current.depth < maxDepth && !SKIP_DIRS.has(entry.name)) stack.push({ path, depth: current.depth + 1 });
        continue;
      }
      if (!entry.isFile()) continue;
      const extension = extname(entry.name).toLowerCase();
      if (!MODEL_EXTENSIONS.has(extension)) continue;
      try {
        const info = await stat(path);
        if (info.isFile() && info.size > 0) models.push({
          id: "model.file:" + path, name: basename(entry.name), format: extension.slice(1),
          path, size_bytes: info.size, source: "model_file", state: "discovered_unvalidated", executable: false,
        });
      } catch {}
    }
  }
  return models;
}

async function discoverOllamaManifests(root, maxEntries) {
  const models = [];
  let visited = 0;
  const stack = [root];
  while (stack.length && visited < maxEntries) {
    const dir = stack.pop();
    let entries;
    try { entries = await readdir(dir, { withFileTypes: true }); }
    catch { continue; }
    for (const entry of entries) {
      if (++visited > maxEntries) break;
      const path = resolve(dir, entry.name);
      if (entry.isDirectory()) { stack.push(path); continue; }
      if (!entry.isFile()) continue;
      try {
        const manifest = JSON.parse(await readFile(path, "utf8"));
        if (!manifest.config?.digest || !Array.isArray(manifest.layers)) continue;
        const layerBytes = manifest.layers.reduce((sum, layer) => sum + (Number(layer.size) || 0), 0);
        models.push({
          id: "model.ollama:" + path,
          name: path.slice(root.length).replace(/^[/\\]+/, "").replace(/[/\\]+/g, ":"),
          format: "ollama", path, size_bytes: layerBytes || null,
          source: "ollama_manifest", state: "discovered_unvalidated", executable: false,
        });
      } catch {}
    }
  }
  return models;
}

/** Read-only inventory: no commands, model loads, credential reads or filesystem mutations. */
export async function discoverTermuxCapabilities(options = {}) {
  const home = resolve(options.home ?? process.env.HOME ?? "/data/data/com.termux/files/home");
  const prefix = resolve(options.prefix ?? process.env.PREFIX ?? "/data/data/com.termux/files/usr");
  const pathValue = options.path ?? process.env.PATH ?? "";
  const sharedHome = options.sharedHome ?? "/mnt/termux300/termux/home";
  const maxCommands = options.maxCommands ?? 10000;
  const maxModelEntries = options.maxModelEntries ?? 8000;
  const maxModelDepth = options.maxModelDepth ?? 5;

  const packageInventory = await discoverPackages(resolve(prefix, "var/lib/dpkg/status"));
  const commands = await discoverCommands(pathValue, maxCommands);
  const modelRoots = [
    { path: resolve(home, ".cache/huggingface/hub"), maxDepth: maxModelDepth, maxEntries: 2500 },
    { path: resolve(home, ".cache/modelscope"), maxDepth: maxModelDepth, maxEntries: 1500 },
    { path: resolve(home, "models"), maxDepth: maxModelDepth, maxEntries: 1500 },
    { path: resolve(home, "Models"), maxDepth: maxModelDepth, maxEntries: 1000 },
    { path: resolve(home, "ai/models"), maxDepth: maxModelDepth, maxEntries: 1000 },
    { path: resolve(sharedHome, "models"), maxDepth: maxModelDepth, maxEntries: 1000 },
    { path: resolve(sharedHome, "Models"), maxDepth: maxModelDepth, maxEntries: 1000 },
    { path: resolve(home, "storage/shared/Models"), maxDepth: maxModelDepth, maxEntries: 1000 },
    // Downloads can contain thousands of unrelated files: inspect only its top level with a separate budget.
    { path: resolve(home, "storage/shared/Download"), maxDepth: 1, maxEntries: 1500 },
  ];
  const modelFiles = [];
  const scannedRoots = [];
  let entriesVisited = 0;
  for (const item of modelRoots) {
    if (entriesVisited >= maxModelEntries || !await isAccessible(item.path)) continue;
    scannedRoots.push(item.path);
    const budget = { visited: 0 };
    modelFiles.push(...await scanModelFiles(item.path, {
      maxDepth: item.maxDepth, maxEntries: Math.min(item.maxEntries, maxModelEntries - entriesVisited), budget,
    }));
    entriesVisited += budget.visited;
  }
  const ollamaModels = await discoverOllamaManifests(resolve(home, ".ollama/models/manifests"), maxModelEntries);
  const modelMap = new Map();
  for (const model of [...ollamaModels, ...modelFiles]) modelMap.set(model.id, model);
  const models = [...modelMap.values()].sort((a, b) => a.name.localeCompare(b.name));
  const countsByCategory = {};
  for (const command of commands) countsByCategory[command.category] = (countsByCategory[command.category] ?? 0) + 1;

  return {
    schema_version: 1, mode: "read_only_termux_capability_discovery", generated_at: new Date().toISOString(),
    environment: { home, prefix, shared_home: sharedHome },
    packages: { available: packageInventory.available, count: packageInventory.count ?? null, items: packageInventory.packages },
    commands: { count: commands.length, truncated: commands.length >= maxCommands, counts_by_category: countsByCategory, items: commands },
    models: { count: models.length, scanned_roots: scannedRoots, entries_visited: entriesVisited,
      scan_limit_reached: entriesVisited >= maxModelEntries, items: models },
    safeguards: {
      executes_commands: false, loads_model_weights: false, reads_credentials: false,
      installs_or_removes_packages: false, modifies_existing_files: false, follows_directory_symlinks: false,
      command_execution_requires_separate_policy_authorization: true,
      discovered_models_are_not_assumed_runtime_compatible: true,
    },
  };
}
