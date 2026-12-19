import { resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { discoverTermuxCapabilities } from "./termux-capabilities.mjs";

const SECTIONS = new Set(["summary", "packages", "commands", "models", "runtimes"]);

export function buildCapabilityPage(inventory, section = "summary", offsetValue = 0, limitValue = 50) {
  if (!SECTIONS.has(section)) throw new Error("unsupported_inventory_section");
  const offset = Math.max(0, Math.min(10_000_000, Number.parseInt(offsetValue, 10) || 0));
  const limit = Math.max(1, Math.min(100, Number.parseInt(limitValue, 10) || 50));
  if (section === "summary") {
    return {
      schema_version: 1,
      mode: inventory.mode,
      generated_at: inventory.generated_at,
      environment: inventory.environment,
      packages: { available: inventory.packages.available, count: inventory.packages.count },
      commands: { count: inventory.commands.count, truncated: inventory.commands.truncated, counts_by_category: inventory.commands.counts_by_category },
      models: { count: inventory.models.count, scan_limit_reached: inventory.models.scan_limit_reached,
        items: inventory.models.items.map(({ id, name, format, size_bytes, source, state }) => ({ id, name, format, size_bytes, source, state })) },
      safeguards: inventory.safeguards,
    };
  }
  const sourceItems = section === "runtimes"
    ? inventory.commands.items.filter(item => item.category === "model_runtime")
    : inventory[section].items;
  const items = sourceItems;
  return {
    schema_version: 1,
    section,
    total: items.length,
    offset,
    limit,
    has_more: offset + limit < items.length,
    items: items.slice(offset, offset + limit),
    safeguards: inventory.safeguards,
  };
}

export async function main(args = process.argv.slice(2)) {
  const [section = "summary", offset = "0", limit = "50"] = args;
  try {
    const inventory = await discoverTermuxCapabilities();
    process.stdout.write(JSON.stringify(buildCapabilityPage(inventory, section, offset, limit)) + "\n");
    return 0;
  } catch (error) {
    process.stderr.write(JSON.stringify({ error: error.message || "inventory_failed" }) + "\n");
    return 2;
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  process.exitCode = await main();
}
