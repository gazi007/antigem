/**
 * Strict component-registry validator.
 * Validation only: it never loads modules, changes component state, or grants authority.
 */
const STATES = new Set([
  "planned", "source_present_unvalidated", "partial_source_present_unvalidated",
  "installed_proot_unvalidated", "existing_external", "inventory_incomplete",
  "existing_layout_unvalidated", "existing_artifacts_unverified", "scaffold_only",
  "operational", "disabled", "quarantined"
]);
const KINDS = new Set([
  "core", "policy", "provider", "context", "agent_platform", "ai_application",
  "workspace", "discovery", "linux_runtime", "storage", "operations",
  "recovery", "integration"
]);
const ID = /^[a-z][a-z0-9]*(?:[.-][a-z0-9]+)*$/;
const CAPABILITY = /^[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*$/;
const ALLOWED_REGISTRY_STATUSES = new Set(["scaffold_only", "validated_metadata"]);

function issue(code, path, message) { return { code, path, message }; }

export function validateComponentRegistry(registry) {
  const errors = [];
  if (!registry || typeof registry !== "object" || Array.isArray(registry)) {
    return { valid: false, errors: [issue("invalid_root", "$", "Registry must be an object")] };
  }
  if (registry.schema_version !== 1) errors.push(issue("unsupported_schema", "$.schema_version", "schema_version must be 1"));
  if (!ALLOWED_REGISTRY_STATUSES.has(registry.registry_status)) errors.push(issue("invalid_registry_status", "$.registry_status", "Unknown registry status"));
  if (typeof registry.created_for !== "string" || !registry.created_for.trim()) errors.push(issue("missing_created_for", "$.created_for", "created_for must be a non-empty string"));
  if (!Array.isArray(registry.components)) {
    errors.push(issue("invalid_components", "$.components", "components must be an array"));
  }
  if (!registry.state_definitions || typeof registry.state_definitions !== "object" || Array.isArray(registry.state_definitions)) {
    errors.push(issue("invalid_state_definitions", "$.state_definitions", "state_definitions must be an object"));
  }

  const components = Array.isArray(registry.components) ? registry.components : [];
  const ids = new Set();
  for (let i = 0; i < components.length; i++) {
    const c = components[i];
    const p = `$.components[${i}]`;
    if (!c || typeof c !== "object" || Array.isArray(c)) {
      errors.push(issue("invalid_component", p, "Component must be an object"));
      continue;
    }
    if (typeof c.id !== "string" || !ID.test(c.id)) errors.push(issue("invalid_id", p + ".id", "Component id has invalid syntax"));
    else if (ids.has(c.id)) errors.push(issue("duplicate_id", p + ".id", "Component ids must be unique"));
    else ids.add(c.id);
    if (!KINDS.has(c.kind)) errors.push(issue("invalid_kind", p + ".kind", "Unknown component kind"));
    if (!STATES.has(c.state)) errors.push(issue("invalid_state", p + ".state", "Unknown component state"));
    if (c.id === "core.antigem") {
      if (c.kind !== "core") errors.push(issue("core_identity_protected", p + ".kind", "core.antigem must remain kind core"));
      if (c.state !== "existing_external") errors.push(issue("core_state_protected", p + ".state", "Registry cannot claim AntiGem is operationally owned or mutate its state"));
      if (c.preservation !== "immutable_by_default") errors.push(issue("core_preservation_required", p + ".preservation", "core.antigem must remain immutable_by_default"));
      for (const forbidden of ["capabilities", "entrypoint", "adapter", "references", "install", "update", "delete"]) {
        if (Object.hasOwn(c, forbidden)) errors.push(issue("core_mutation_field_forbidden", p + "." + forbidden, "Core AntiGem ownership or execution metadata is not permitted"));
      }
    }
    if (c.capabilities !== undefined) {
      if (!Array.isArray(c.capabilities)) {
        errors.push(issue("invalid_capabilities", p + ".capabilities", "capabilities must be an array of valid capability identifiers"));
      } else {
        if (c.capabilities.some(x => typeof x !== "string" || !CAPABILITY.test(x))) {
          errors.push(issue("invalid_capabilities", p + ".capabilities", "capabilities must be an array of valid capability identifiers"));
        }
        const validCapabilities = c.capabilities.filter(x => typeof x === "string" && CAPABILITY.test(x));
        if (new Set(validCapabilities).size !== validCapabilities.length) {
          errors.push(issue("duplicate_capability", p + ".capabilities", "Capabilities must be unique"));
        }
      }
    }
    if (c.references !== undefined) {
      if (!Array.isArray(c.references) || c.references.some(x => typeof x !== "string" || !ID.test(x))) {
        errors.push(issue("invalid_references", p + ".references", "references must be an array of component ids"));
      }
    }
    for (const field of ["authority", "preservation"]) {
      if (c[field] !== undefined && (typeof c[field] !== "string" || !c[field].trim())) {
        errors.push(issue("invalid_" + field, p + "." + field, field + " must be a non-empty string when present"));
      }
    }
  }
  for (let i = 0; i < components.length; i++) {
    const refs = components[i]?.references;
    if (Array.isArray(refs)) for (const ref of refs) {
      if (!ids.has(ref)) errors.push(issue("unresolved_reference", `$.components[${i}].references`, "Reference does not resolve: " + ref));
    }
  }
  if (registry.state_definitions && typeof registry.state_definitions === "object") {
    for (const [state, description] of Object.entries(registry.state_definitions)) {
      if (!STATES.has(state)) errors.push(issue("unknown_state_definition", "$.state_definitions." + state, "State definition has no recognized state"));
      if (typeof description !== "string" || !description.trim()) errors.push(issue("invalid_state_description", "$.state_definitions." + state, "State description must be non-empty"));
    }
  }
  return { valid: errors.length === 0, errors };
}

export function assertValidComponentRegistry(registry) {
  const result = validateComponentRegistry(registry);
  if (!result.valid) {
    const error = new Error("Component registry validation failed");
    error.code = "REGISTRY_INVALID";
    error.issues = result.errors;
    throw error;
  }
  return registry;
}
