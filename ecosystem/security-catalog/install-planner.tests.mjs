import test from "node:test";
import assert from "node:assert/strict";
import { buildInstallPlan } from "./install-planner.mjs";

test("builds target-specific non-executing plans for the full unique catalogue", async () => {
  const plan = await buildInstallPlan({ binaryLookup: async () => null });
  assert.equal(plan.total_tools, 78);
  assert.equal(plan.tools.length, 78);
  assert.deepEqual(plan.targets, ["termux", "kali", "debian", "ubuntu", "alpine"]);
  assert.equal(plan.safeguards.no_package_manager_invoked, true);
});

test("detects an existing Termux executable without installing anything", async () => {
  const plan = await buildInstallPlan({ binaryLookup: async name => name === "nmap" ? "/usr/bin/nmap" : null });
  const nmap = plan.tools.find(tool => tool.name === "Nmap");
  assert.equal(nmap.termux_state, "present");
  assert.equal(nmap.targets.termux.state, "already_available_in_termux");
  assert.equal(nmap.targets.debian.package, "nmap");
});

test("does not generate install steps for high-risk or unreviewed entries", async () => {
  const plan = await buildInstallPlan({ binaryLookup: async () => null });
  const phishing = plan.tools.find(tool => tool.id === "zphisher");
  assert.ok(phishing);
  assert.equal(phishing.targets.termux.state, "requires_separate_safety_review");
  assert.equal(phishing.install_action, "not_executed");
});

test("retains source-build and unknown states rather than inventing package names", async () => {
  const plan = await buildInstallPlan({ binaryLookup: async () => null });
  const alpine = plan.tools.find(tool => tool.name === "Nmap");
  assert.equal(alpine.targets.alpine.kind, "unknown_no_apk_metadata");
  const reference = plan.tools.find(tool => tool.name === "SecLists");
  assert.equal(reference.targets.termux.kind, "unknown_no_install_metadata");
});
