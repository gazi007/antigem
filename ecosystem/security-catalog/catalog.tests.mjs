import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, writeFile, rm } from "node:fs/promises";
import { join } from "node:path";
import { tmpdir } from "node:os";
import { getSecurityCatalog, registerSource, validateSource } from "./catalog.mjs";

test("loads DarkFly, ALHacking, and local DarkFly Git collection", async () => {
  const catalog = await getSecurityCatalog();
  assert.equal(catalog.sources.length, 3);
  assert.equal(catalog.sources.every(source => source.loaded), true);
  assert.equal(catalog.sources.find(source => source.id === "security.darkfly").tool_count, 62);
  assert.equal(catalog.sources.find(source => source.id === "security.alhacking").tool_count, 15);
  assert.equal(catalog.sources.find(source => source.id === "security.darkfly_git").tool_count, 17);
  assert.equal(catalog.tool_count, 78);
  assert.ok(catalog.tools.some(tool => tool.name === "Nmap"));
  assert.ok(catalog.tools.some(tool => tool.name === "zphisher"));
  assert.ok(catalog.tools.some(tool => tool.name === "Metasploit Framework"));
  assert.ok(catalog.tools.some(tool => tool.name === "SecLists"));
  assert.equal(catalog.safeguards.catalogue_does_not_execute, true);
});

test("future source requires a GitHub HTTPS repository", () => {
  assert.equal(validateSource({ id: "future.repo", name: "Future", repository: "https://github.com/example/repo" }).ok, true);
  assert.equal(validateSource({ id: "future.repo", name: "Future", repository: "file:///tmp/repo" }).ok, false);
});

test("future sources register pending and are never auto-enabled", async () => {
  const dir = await mkdtemp(join(tmpdir(), "security-catalog-"));
  const path = join(dir, "sources.json");
  try {
    await writeFile(path, JSON.stringify({ schema_version: 1, sources: [] }));
    const result = await registerSource({ id: "future.repo", name: "Future", repository: "https://github.com/example/repo" }, { registryPath: path });
    assert.equal(result.ok, true);
    assert.equal(result.source.enabled, false);
    assert.equal(result.source.kind, "remote_repository_pending_review");
  } finally { await rm(dir, { recursive: true, force: true }); }
});

test("duplicate sources are rejected", async () => {
  const dir = await mkdtemp(join(tmpdir(), "security-catalog-"));
  const path = join(dir, "sources.json");
  try {
    await writeFile(path, JSON.stringify({ schema_version: 1, sources: [{ id: "old.repo", name: "Old", repository: "https://github.com/example/repo", enabled: false }] }));
    const result = await registerSource({ id: "new.repo", name: "New", repository: "https://github.com/example/repo" }, { registryPath: path });
    assert.equal(result.ok, false);
    assert.equal(result.reason, "source_already_registered");
  } finally { await rm(dir, { recursive: true, force: true }); }
});
