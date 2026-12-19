import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, mkdir, writeFile, chmod, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { resolve } from "node:path";
import { discoverTermuxCapabilities } from "./termux-capabilities.mjs";

test("discovers installed dpkg packages, executable tools and model files read-only", async () => {
  const root = await mkdtemp(resolve(tmpdir(), "termux-capabilities-"));
  try {
    const home = resolve(root, "home");
    const prefix = resolve(root, "prefix");
    const bin = resolve(prefix, "bin");
    const models = resolve(home, "models");
    await mkdir(bin, { recursive: true });
    await mkdir(models, { recursive: true });
    await mkdir(resolve(prefix, "var/lib/dpkg"), { recursive: true });
    await writeFile(resolve(prefix, "var/lib/dpkg/status"),
      "Package: demo-pkg\nStatus: install ok installed\nVersion: 2.4\nArchitecture: aarch64\n\n" +
      "Package: removed-pkg\nStatus: deinstall ok config-files\nVersion: 1.0\n\n");
    const tool = resolve(bin, "demo-tool");
    await writeFile(tool, "#!/bin/sh\nexit 0\n");
    await chmod(tool, 0o755);
    await writeFile(resolve(models, "tiny.gguf"), "weights");
    await writeFile(resolve(models, "encoder.safetensors"), "weights");
    await writeFile(resolve(models, "vision.onnx"), "weights");
    await writeFile(resolve(models, "pytorch.bin"), "weights");
    const result = await discoverTermuxCapabilities({ home, prefix, path: bin, sharedHome: resolve(root, "shared") });
    assert.equal(result.packages.available, true);
    assert.deepEqual(result.packages.items.map(item => item.name), ["demo-pkg"]);
    assert.ok(result.commands.items.some(item => item.name === "demo-tool"));
    assert.equal(result.models.count, 4);
    assert.deepEqual(result.models.items.map(item => item.format).sort(), ["bin", "gguf", "onnx", "safetensors"]);
    assert.equal(result.safeguards.executes_commands, false);
    assert.equal(result.safeguards.modifies_existing_files, false);
  } finally { await rm(root, { recursive: true, force: true }); }
});

test("ignores non-model files and missing package databases", async () => {
  const root = await mkdtemp(resolve(tmpdir(), "termux-capabilities-empty-"));
  try {
    const home = resolve(root, "home");
    await mkdir(resolve(home, "models"), { recursive: true });
    await writeFile(resolve(home, "models", "notes.txt"), "not a model");
    const result = await discoverTermuxCapabilities({
      home, prefix: resolve(root, "missing-prefix"), path: "", sharedHome: resolve(root, "missing-shared"),
    });
    assert.equal(result.packages.available, false);
    assert.equal(result.packages.count, null);
    assert.equal(result.models.count, 0);
    assert.equal(result.commands.count, 0);
  } finally { await rm(root, { recursive: true, force: true }); }
});

test("prioritizes recognized runtimes and agents ahead of transient PATH entries", async () => {
  const root = await mkdtemp(resolve(tmpdir(), "termux-capabilities-priority-"));
  try {
    const noisy = resolve(root, "noisy");
    const bin = resolve(root, "bin");
    await mkdir(noisy, { recursive: true });
    await mkdir(bin, { recursive: true });
    for (let i = 0; i < 20; i++) {
      const file = resolve(noisy, "tool-" + i);
      await writeFile(file, "#!/bin/sh\n");
      await chmod(file, 0o755);
    }
    const ollama = resolve(bin, "ollama");
    await writeFile(ollama, "#!/bin/sh\n");
    await chmod(ollama, 0o755);
    const result = await discoverTermuxCapabilities({
      home: resolve(root, "home"), prefix: resolve(root, "prefix"),
      path: noisy + ":" + bin, sharedHome: resolve(root, "shared"), maxCommands: 1,
    });
    assert.ok(result.commands.items.some(item => item.name === "ollama" && item.category === "model_runtime"));
  } finally { await rm(root, { recursive: true, force: true }); }
});

test("capability CLI pages inventory without returning oversized result sets", async () => {
  const { buildCapabilityPage } = await import("./termux-capabilities-cli.mjs");
  const inventory = {
    mode: "read_only_termux_capability_discovery",
    generated_at: "2026-12-19T00:00:00.000Z",
    environment: { home: "/termux/home" },
    packages: { available: true, count: 3, items: [{ name: "a" }, { name: "b" }, { name: "c" }] },
    commands: { count: 3, truncated: false, counts_by_category: { cli_tool: 2, model_runtime: 1 }, items: [
      { name: "x", category: "cli_tool" }, { name: "y", category: "cli_tool" },
      { name: "ollama", path: "/usr/bin/ollama", category: "model_runtime" },
    ] },
    models: { count: 1, scan_limit_reached: false, items: [{ id: "m1", name: "model.gguf", format: "gguf", size_bytes: 10, source: "model_file", state: "discovered_unvalidated" }] },
    safeguards: { executes_commands: false },
  };
  const page = buildCapabilityPage(inventory, "packages", 1, 1);
  assert.deepEqual(page.items, [{ name: "b" }]);
  assert.equal(page.total, 3);
  assert.equal(page.has_more, true);
  assert.throws(() => buildCapabilityPage(inventory, "execute", 0, 10), /unsupported_inventory_section/);
  assert.equal(buildCapabilityPage(inventory, "commands", 0, 1000).items.length, 3);
  const runtimes = buildCapabilityPage(inventory, "runtimes", 0, 100);
  assert.equal(runtimes.total, 1);
  assert.equal(runtimes.items[0].name, "ollama");
  assert.equal(buildCapabilityPage(inventory, "summary").models.items[0].name, "model.gguf");
});
