import { verifyPolicySnapshot } from "./signature-verifier.mjs";
import { evaluatePolicy, createAuditRecord } from "./evaluator.mjs";
import { assertValidComponentRegistry } from "./registry-validator.mjs";

function cloneAndFreeze(value) {
  const copy = structuredClone(value);
  const freeze = item => {
    if (item && typeof item === "object" && !Object.isFrozen(item)) {
      for (const child of Object.values(item)) freeze(child);
      Object.freeze(item);
    }
    return item;
  };
  return freeze(copy);
}

function keyFor(component, operation) {
  return component + "::" + operation;
}

/**
 * Local in-process broker. It never accepts shell strings or loads code.
 * The caller supplies a public key from a separately trusted source.
 * Only handlers explicitly registered by the host can be invoked.
 */
export function createPolicyBroker({
  policy,
  signatureBase64,
  trustedPublicKeyPem,
  registry,
  signatureAlgorithm = "Ed25519",
}) {
  const safePolicy = cloneAndFreeze(policy);
  const safeRegistry = cloneAndFreeze(registry);
  const handlers = new Map();
  const disabled = new Set();
  const auditLog = [];

  let registryError = null;
  try { assertValidComponentRegistry(safeRegistry); }
  catch (error) { registryError = error; }

  const verification = registryError
    ? { signatureValid: false, policyVersion: safePolicy?.version ?? null, verifiedAt: new Date().toISOString(), reason: "registry_invalid" }
    : verifyPolicySnapshot({
        policy: safePolicy,
        signatureBase64,
        publicKeyPem: trustedPublicKeyPem,
        signatureAlgorithm,
        now: Date.now(),
      });

  function record(request, evaluation, event = "authorize") {
    const item = createAuditRecord({
      request,
      evaluation,
      timestamp: new Date().toISOString(),
      adapter: "termux-in-process-policy-broker",
    });
    auditLog.push(Object.freeze({ event, ...item }));
    return item;
  }

  function evaluate(request, timestamp = Date.now()) {
    if (!verification.signatureValid) {
      return { decision: "deny", policyVersion: safePolicy?.version ?? null, reasons: ["broker_not_initialized:" + verification.reason] };
    }
    if (!request || typeof request.component !== "string" || typeof request.operation !== "string") {
      return { decision: "deny", policyVersion: safePolicy.version, reasons: ["invalid_request"] };
    }
    if (disabled.has(request.component)) {
      return { decision: "deny", policyVersion: safePolicy.version, reasons: ["component_disabled"] };
    }
    const handler = handlers.get(keyFor(request.component, request.operation));
    if (!handler) {
      return { decision: "deny", policyVersion: safePolicy.version, reasons: ["handler_not_registered"] };
    }
    return evaluatePolicy({
      policy: safePolicy,
      registry: safeRegistry,
      request: {
        component: handler.component,
        operation: handler.operation,
        capability: handler.capability,
      },
      verification,
      now: timestamp,
    });
  }

  return Object.freeze({
    register({ component, operation, capability, handler }) {
      if (!verification.signatureValid || registryError) return { ok: false, reason: "broker_not_initialized" };
      if (component === "core.antigem") return { ok: false, reason: "protected_external_core" };
      if (typeof component !== "string" || typeof operation !== "string" ||
          typeof capability !== "string" || typeof handler !== "function" ||
          !component.trim() || !operation.trim() || !capability.trim() ||
          handler.constructor?.name === "AsyncFunction") {
        return { ok: false, reason: "invalid_handler_registration" };
      }
      const entry = safeRegistry.components.find(item => item.id === component);
      if (!entry || entry.state !== "operational") return { ok: false, reason: "component_not_operational" };
      const key = keyFor(component, operation);
      if (handlers.has(key)) return { ok: false, reason: "handler_already_registered" };
      handlers.set(key, Object.freeze({ component, operation, capability, handler }));
      return { ok: true, component, operation };
    },
    describe(component, operation) {
      const entry = handlers.get(keyFor(component, operation));
      return entry ? { found: true, component, operation, capability: entry.capability } : { found: false };
    },
    authorize(request) {
      const decision = evaluate(request);
      record(request, decision, "authorize");
      return decision;
    },
    execute(request) {
      const entry = request && typeof request.component === "string" && typeof request.operation === "string"
        ? handlers.get(keyFor(request.component, request.operation))
        : null;
      const decision = evaluate(request);
      record(request, decision, "execute");
      if (decision.decision !== "allow") return { executed: false, decision: decision.decision, reasons: [...decision.reasons] };
      if (!entry) return { executed: false, decision: "deny", reasons: ["handler_not_registered"] };
      try {
        const value = entry.handler();
        return { executed: true, decision: "allow", value };
      } catch {
        return { executed: false, decision: "deny", reasons: ["handler_failed"] };
      }
    },
    status() {
      return {
        initialized: verification.signatureValid && !registryError,
        signatureVerified: verification.signatureValid,
        registryValid: !registryError,
        registeredHandlers: handlers.size,
        disabledComponents: [...disabled],
        policyVersion: safePolicy?.version ?? null,
      };
    },
    audit() { return auditLog.map(item => ({ ...item })); },
    disable(component) {
      if (!safeRegistry.components.some(item => item.id === component)) return { ok: false, reason: "unknown_component" };
      disabled.add(component);
      return { ok: true };
    },
    recover(component) {
      if (!safeRegistry.components.some(item => item.id === component)) return { ok: false, reason: "unknown_component" };
      disabled.delete(component);
      return { ok: true };
    },
  });
}
