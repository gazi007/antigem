import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, mkdir, rm, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { planRoute } from "./index.mjs";

test("route planning never executes an agent or starts a provider", () => {
  const inventory = {
    agents: [{ id: "agent.test", present: true }],
    providers: [{ id: "provider.test", present: true }],
    context: [{ id: "context.test", present: true }],
  };
  const route = planRoute({ agentId: "agent.test", providerId: "provider.test", contextId: "context.test" }, inventory);
  assert.equal(route.ok, true);
  assert.equal(route.executable, false);
  assert.equal(route.status, "plan_only");
});

test("route planner fails closed when any selected component is unavailable", () => {
  const inventory = { agents: [], providers: [], context: [] };
  const route = planRoute({ agentId: "missing", providerId: "missing", contextId: "missing" }, inventory);
  assert.equal(route.ok, false);
  assert.equal(route.executable, false);
  assert.deepEqual(route.reasons, ["agent_unavailable", "provider_unavailable", "context_unavailable"]);
});
