import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, mkdir, rm, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { discover } from "./discovery.mjs";

test("discovery is read-only and marks restricted projects non-executable", async () => {
  const home = await mkdtemp(join(process.cwd(), ".test-discovery-"));
  try {
    await mkdir(join(home, "Projects/ALHacking"), { recursive: true });
    const result = await discover({ home });
    const restricted = result.projects.find(item => item.id === "security.alhacking");
    assert.equal(restricted.present, true);
    assert.equal(restricted.policy, "inventory_only_no_execution");
    assert.equal(result.safeguards.executes_nothing, true);
    assert.equal(result.safeguards.mutates_existing_projects, false);
  } finally { await rm(home, { recursive: true, force: true }); }
});

test("without an explicit runtime probe, launchers are not mistaken for verified containers", async () => {
  const home = await mkdtemp(join(process.cwd(), ".test-distro-"));
  try {

    await mkdir(join(home, "bin"), { recursive: true });
    await writeFile(join(home, "bin/kali"), "#!/bin/sh\n");
    const result = await discover({ home });
    const kali = result.linux_runtimes.find(item => item.id === "runtime.kali");
    assert.equal(kali.status, "launcher_present_container_unverified");
    assert.equal(kali.identity, null);
    assert.equal(kali.proot_distro_alias, "kali");
    const debian = result.linux_runtimes.find(item => item.id === "runtime.debian");
    assert.equal(debian.identity, null);
  } finally { await rm(home, { recursive: true, force: true }); }
});

test("missing paths remain missing rather than being fabricated", async () => {
  const home = await mkdtemp(join(process.cwd(), ".test-empty-"));
  try {
    const result = await discover({ home });
    assert.ok(result.projects.every(item => !item.present));
    assert.ok(result.linux_runtimes.every(item => item.status === "not_found"));
  } finally { await rm(home, { recursive: true, force: true }); }
});
