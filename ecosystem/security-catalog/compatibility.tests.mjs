import test from "node:test";
import assert from "node:assert/strict";
import { getCompatibilityReport } from "./compatibility.mjs";

test("compatibility report covers all catalogue entries", async () => {
  const report = await getCompatibilityReport();
  assert.equal(report.total_tools, 78);
  assert.equal(report.tools.length, 78);
  assert.equal(report.safeguards.no_commands_executed, true);
});

test("uses explicit DarkFly platform metadata without claiming runtime testing", async () => {
  const report = await getCompatibilityReport();
  const nmap = report.tools.find(tool => tool.name === "Nmap");
  assert.equal(nmap.platform_support.termux, "declared_supported");
  assert.equal(nmap.platform_support.kali, "linux_declared_distro_package_unverified");
  assert.equal(nmap.compatibility_status, "termux_declared_but_not_runtime_tested");
});

test("reports local language manifests as evidence, not proof of compatibility", async () => {
  const report = await getCompatibilityReport();
  const metasploit = report.tools.find(tool => tool.name === "Metasploit Framework");
  assert.equal(metasploit.local_presence, "present");
  assert.ok(metasploit.detected_manifests.includes("Gemfile") || metasploit.detected_languages.includes("Ruby"));
  assert.equal(metasploit.compatibility_status, "termux_declared_but_not_runtime_tested");
});

test("menu-only references remain visible with unknown compatibility", async () => {
  const report = await getCompatibilityReport();
  const darkarmy = report.tools.find(tool => tool.name === "DARKARMY");
  assert.ok(darkarmy);
  assert.equal(darkarmy.local_presence, "not_locally_mapped");
  assert.equal(darkarmy.platform_support.termux, "unknown");
});
