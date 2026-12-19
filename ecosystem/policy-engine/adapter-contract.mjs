/**
 * Adapter contract: interface validation only.
 * The contract does not execute system commands or connect to a real component.
 */
export const ADAPTER_METHODS = Object.freeze([
  "register", "describe", "authorize", "execute",
  "status", "audit", "disable", "recover"
]);

export function validateAdapterShape(adapter) {
  const missing = ADAPTER_METHODS.filter(name => !adapter || typeof adapter[name] !== "function");
  return { valid: missing.length === 0, missing };
}

/** Safe in-memory reference adapter for contract tests; no host side effects. */
export function createMemoryAdapter() {
  const components = new Map();
  const events = [];
  const disabled = new Set();

  function record(type, details = {}) {
    events.push(Object.freeze({ type, ...details }));
    return events.at(-1);
  }

  return Object.freeze({
    register(component) {
      if (!component || typeof component.id !== "string" || !component.id) return { ok: false, reason: "invalid_component" };
      if (component.id === "core.antigem") return { ok: false, reason: "protected_external_core" };
      if (components.has(component.id)) return { ok: false, reason: "duplicate_component" };
      components.set(component.id, Object.freeze({ ...component }));
      record("register", { component: component.id });
      return { ok: true, id: component.id };
    },
    describe(id) {
      const item = components.get(id);
      return item ? { found: true, component: item } : { found: false };
    },
    authorize(request) {
      if (!request || typeof request.component !== "string") return { decision: "deny", reason: "invalid_request" };
      if (disabled.has(request.component)) return { decision: "deny", reason: "component_disabled" };
      const item = components.get(request.component);
      if (!item || item.state !== "operational") return { decision: "deny", reason: "component_not_operational" };
      const decision = request.testDecision ?? "approval_required";
      if (!["allow", "deny", "approval_required"].includes(decision)) return { decision: "deny", reason: "invalid_test_decision" };
      record("authorize", { component: request.component, decision });
      return { decision, reason: "memory_policy_result" };
    },
    execute(request, handler) {
      const auth = this.authorize(request);
      if (auth.decision !== "allow") return { executed: false, decision: auth.decision };
      if (typeof handler !== "function") return { executed: false, decision: "deny", reason: "handler_required" };
      const value = handler();
      record("execute", { component: request.component });
      return { executed: true, value };
    },
    status(id) {
      return { registered: components.has(id), disabled: disabled.has(id) };
    },
    audit() { return events.map(event => ({ ...event })); },
    disable(id) {
      if (!components.has(id)) return { ok: false, reason: "unknown_component" };
      disabled.add(id);
      record("disable", { component: id });
      return { ok: true };
    },
    recover(id) {
      if (!components.has(id)) return { ok: false, reason: "unknown_component" };
      disabled.delete(id);
      record("recover", { component: id });
      return { ok: true };
    },
  });
}
