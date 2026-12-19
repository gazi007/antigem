import test from "node:test";
import assert from "node:assert/strict";
import { planRuntimeLaunch } from "./manager.mjs";

test("unknown runtime is rejected", async () => {
  const result = await planRuntimeLaunch("runtime.unknown");
  assert.equal(result.ok, false);
  assert.equal(result.reason, "unknown_runtime");
});

test("unverified runtime cannot produce a launch plan", async () => {
  const result = await planRuntimeLaunch("runtime.kali", { inventoryOptions: { home: "/path/that/does/not/exist", probeRuntimes: false }, policyStatus: { ready: true } });
  assert.equal(result.ok, false);
  assert.equal(result.reason, "runtime_not_verified");
});

test("policy gateway not ready fails closed for verified runtime", async () => {
  const result = await planRuntimeLaunch("runtime.kali", { policyStatus: { ready: false } });
  assert.equal(result.ok, false);
  assert.equal(result.reason, "policy_gateway_not_ready");
});

test("verified runtime produces argv-only plan but never executes", async () => {
  const result = await planRuntimeLaunch("runtime.kali", { args: ["--", "/bin/true"], policyStatus: { ready: true } });
  assert.equal(result.ok, true);
  assert.equal(result.mode, "plan_only");
  assert.deepEqual(result.argv, ["--", "/bin/true"]);
  assert.equal(result.executed, false);
});

test("argument values must be an array of strings", async () => {
  const result = await planRuntimeLaunch("runtime.kali", { args: ["ok", 3], policyStatus: { ready: true } });
  assert.equal(result.ok, false);
  assert.equal(result.reason, "args_must_be_string_array");
});
