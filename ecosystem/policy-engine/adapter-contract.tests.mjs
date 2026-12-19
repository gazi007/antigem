import test from "node:test";
import assert from "node:assert/strict";
import { ADAPTER_METHODS, validateAdapterShape, createMemoryAdapter } from "./adapter-contract.mjs";

test("adapter contract declares all eight required methods", () => {
  assert.deepEqual(ADAPTER_METHODS, ["register", "describe", "authorize", "execute", "status", "audit", "disable", "recover"]);
});
test("incomplete adapters are rejected", () => {
  const result = validateAdapterShape({ register() {} });
  assert.equal(result.valid, false);
  assert.ok(result.missing.includes("execute"));
});
test("memory adapter implements the complete contract", () => {
  assert.deepEqual(validateAdapterShape(createMemoryAdapter()), { valid: true, missing: [] });
});
test("register and describe work without touching the host", () => {
  const adapter = createMemoryAdapter();
  assert.deepEqual(adapter.register({ id: "demo.adapter", state: "operational" }), { ok: true, id: "demo.adapter" });
  assert.equal(adapter.describe("demo.adapter").found, true);
});
test("protected AntiGem core cannot be registered as an owned component", () => {
  const adapter = createMemoryAdapter();
  assert.deepEqual(adapter.register({ id: "core.antigem", state: "operational" }), { ok: false, reason: "protected_external_core" });
});
test("execution is blocked unless authorization explicitly allows", () => {
  const adapter = createMemoryAdapter();
  adapter.register({ id: "demo.adapter", state: "operational" });
  let called = false;
  const denied = adapter.execute({ component: "demo.adapter", testDecision: "deny" }, () => { called = true; });
  assert.equal(denied.executed, false);
  assert.equal(called, false);
  const approval = adapter.execute({ component: "demo.adapter", testDecision: "approval_required" }, () => { called = true; });
  assert.equal(approval.executed, false);
  assert.equal(called, false);
});
test("explicit allow is the only path to the in-memory test handler", () => {
  const adapter = createMemoryAdapter();
  adapter.register({ id: "demo.adapter", state: "operational" });
  const out = adapter.execute({ component: "demo.adapter", testDecision: "allow" }, () => "memory-only");
  assert.deepEqual(out, { executed: true, value: "memory-only" });
});
test("disable blocks authorization and recover restores test availability", () => {
  const adapter = createMemoryAdapter();
  adapter.register({ id: "demo.adapter", state: "operational" });
  assert.deepEqual(adapter.disable("demo.adapter"), { ok: true });
  assert.equal(adapter.authorize({ component: "demo.adapter", testDecision: "allow" }).decision, "deny");
  assert.deepEqual(adapter.recover("demo.adapter"), { ok: true });
  assert.equal(adapter.authorize({ component: "demo.adapter", testDecision: "allow" }).decision, "allow");
});
test("status and audit expose bounded in-memory state", () => {
  const adapter = createMemoryAdapter();
  adapter.register({ id: "demo.adapter", state: "operational" });
  adapter.authorize({ component: "demo.adapter", testDecision: "approval_required" });
  assert.equal(adapter.status("demo.adapter").registered, true);
  assert.ok(adapter.audit().some(event => event.type === "authorize"));
});
