import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { validateComponentRegistry, assertValidComponentRegistry } from "./registry-validator.mjs";

const registry = JSON.parse(await readFile(new URL("../component-registry.json", import.meta.url), "utf8"));

test("current scaffold registry passes strict metadata validation", () => {
  assert.deepEqual(validateComponentRegistry(registry), { valid: true, errors: [] });
});
test("duplicate component ids are rejected", () => {
  const bad = structuredClone(registry);
  bad.components.push(structuredClone(bad.components[0]));
  assert.ok(validateComponentRegistry(bad).errors.some(x => x.code === "duplicate_id"));
});
test("unknown component states are rejected", () => {
  const bad = structuredClone(registry);
  bad.components[1].state = "active_magic";
  assert.ok(validateComponentRegistry(bad).errors.some(x => x.code === "invalid_state"));
});
test("unknown kinds and malformed ids are rejected", () => {
  const bad = structuredClone(registry);
  bad.components[1].id = "Bad ID";
  bad.components[1].kind = "mystery";
  const codes = validateComponentRegistry(bad).errors.map(x => x.code);
  assert.ok(codes.includes("invalid_id"));
  assert.ok(codes.includes("invalid_kind"));
});
test("AntiGem cannot be reclassified as owned or operational", () => {
  const bad = structuredClone(registry);
  bad.components[0].state = "operational";
  assert.ok(validateComponentRegistry(bad).errors.some(x => x.code === "core_state_protected"));
});
test("AntiGem cannot receive adapter or execution metadata", () => {
  const bad = structuredClone(registry);
  bad.components[0].adapter = "local-shell";
  assert.ok(validateComponentRegistry(bad).errors.some(x => x.code === "core_mutation_field_forbidden"));
});
test("duplicate and malformed capabilities are rejected", () => {
  const bad = structuredClone(registry);
  bad.components[1].capabilities = ["provider.request", "provider.request", "Bad Capability"];
  const codes = validateComponentRegistry(bad).errors.map(x => x.code);
  assert.ok(codes.includes("duplicate_capability"));
  assert.ok(codes.includes("invalid_capabilities"));
});
test("unresolved component references are rejected", () => {
  const bad = structuredClone(registry);
  bad.components[1].references = ["component.does.not.exist"];
  assert.ok(validateComponentRegistry(bad).errors.some(x => x.code === "unresolved_reference"));
});
test("assert helper throws a structured error on invalid registry", () => {
  assert.throws(() => assertValidComponentRegistry({}), error => error.code === "REGISTRY_INVALID" && Array.isArray(error.issues));
});
test("missing components array fails closed", () => {
  const bad = structuredClone(registry);
  delete bad.components;
  assert.ok(validateComponentRegistry(bad).errors.some(x => x.code === "invalid_components"));
});
