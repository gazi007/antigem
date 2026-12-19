import { access, readFile } from "node:fs/promises";
import { constants } from "node:fs";
import { resolve } from "node:path";
import { createPolicyGateway } from "../policy-engine/runtime-gateway.mjs";

const HOME = "/mnt/termux300/termux/home";
const AGENTS = [
  { id: "agent.codex", name: "Codex CLI", path: "/data/data/com.termux/files/usr/bin/codex", interface: "cli", state: "installed_unvalidated" },
  { id: "agent.crush", name: "Crush", path: "/data/data/com.termux/files/usr/bin/crush", interface: "cli", state: "installed_unvalidated" },
  { id: "agent.rea", name: "REA CLI", path: resolve(HOME, "bin/rea"), interface: "cli", state: "installed_unvalidated" },
  { id: "agent.robin", name: "Robin", path: resolve(HOME, "bin/robin"), interface: "mcp_or_cli", state: "installed_unvalidated" },
  { id: "agent.darkgpt", name: "DarkGPT", path: resolve(HOME, "Projects/DarkGPT-Chatbot"), interface: "recovered_backend", state: "partial_recovery" },
];
const PROVIDERS = [
  { id: "provider.freellmapi", name: "FreeLLMAPI", path: resolve(HOME, "bin/freellmapi"), interface: "openai_compatible_local_gateway", state: "launcher_present_unvalidated", credentials: "never_read_or_exported" },
  { id: "provider.groq", name: "Groq", source: "DarkGPT recovered backend", interface: "openai_compatible_remote", state: "configuration_not_verified", credentials: "never_read_or_exported" },
  { id: "provider.openai_compatible", name: "OpenAI-compatible providers", source: "DarkGPT recovered backend", interface: "openai_compatible_remote", state: "configuration_not_verified", credentials: "never_read_or_exported" },
  { id: "provider.local_smollm", name: "Local SmolLM2 fallback", source: "DarkGPT recovery notes", interface: "local_inference", state: "runtime_not_verified" },
];
const CONTEXT = [
  { id: "context.billion", name: "Billion Context", path: "/data/data/com.termux/files/usr/bin/bili", interface: "cli_plugin", state: "installed_unvalidated" },
];

async function exists(path) {
  try { await access(path, constants.F_OK); return true; }
  catch { return false; }
}

async function enrich(items) {
  return Promise.all(items.map(async item => ({ ...item, present: item.path ? await exists(item.path) : null })));
}

export async function getOrchestrationInventory() {
  const [agents, providers, context] = await Promise.all([
    enrich(AGENTS), enrich(PROVIDERS), enrich(CONTEXT),
  ]);
  const robinConfig = resolve(HOME, "Projects/robin/server.json");
  let robinTransport = null;
  try {
    const config = JSON.parse(await readFile(robinConfig, "utf8"));
    robinTransport = config.packages?.[0]?.transport?.type ?? null;
  } catch {}
  const robin = agents.find(item => item.id === "agent.robin");
  if (robin) robin.declared_transport = robinTransport;
  return {
    schema_version: 1,
    mode: "inventory_and_route_planning_only",
    agents, providers, context,
    execution: {
      enabled: false,
      reason: "runtime_adapters_and_trusted_signed_policy_not_yet_configured",
      policy_gateway: createPolicyGateway().status(),
    },
    safeguards: {
      executes_agents: false,
      starts_provider_servers: false,
      reads_credential_values: false,
      modifies_agent_projects: false,
    },
  };
}

export function planRoute({ agentId, providerId, contextId = null }, inventory) {
  const agent = inventory.agents.find(item => item.id === agentId);
  const provider = inventory.providers.find(item => item.id === providerId);
  const context = contextId ? inventory.context.find(item => item.id === contextId) : null;
  const missing = [];
  if (!agent || agent.present !== true) missing.push("agent_unavailable");
  if (!provider || provider.present !== true) missing.push("provider_unavailable");
  if (contextId && (!context || context.present !== true)) missing.push("context_unavailable");
  if (missing.length) return { ok: false, executable: false, reasons: missing };
  return {
    ok: true,
    executable: false,
    status: "plan_only",
    route: { agent: agent.id, provider: provider.id, context: context?.id ?? null },
    reasons: ["policy_gateway_not_ready", "runtime_execution_adapter_not_implemented"],
  };
}
