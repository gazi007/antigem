/**
 * Shared Policy Engine — evaluator prototype.
 *
 * This module evaluates a policy snapshot after a trusted host has verified
 * its cryptographic signature. It does NOT verify signatures itself and is
 * NOT an enforcement boundary until called by trusted local adapters.
 *
 * Restriction hierarchy:
 *   global policy > component restrictions > operation restrictions
 * Lower layers can restrict but can never relax a higher-layer decision.
 */

const EFFECTS = new Set(["allow", "deny", "approval_required"]);
const RANK = Object.freeze({ allow: 0, approval_required: 1, deny: 2 });

function result(decision, reasons, policyVersion = null) {
  return Object.freeze({
    decision,
    policyVersion,
    reasons: Object.freeze([...reasons]),
  });
}

function mostRestrictive(effects) {
  return effects.reduce(
    (best, current) => RANK[current] > RANK[best] ? current : best,
    "allow",
  );
}

function validRule(rule, kind) {
  if (!rule || typeof rule !== "object" || !EFFECTS.has(rule.effect)) return false;
  if (typeof rule.capability !== "string" || !rule.capability.trim()) return false;
  if (kind === "component" && (typeof rule.component !== "string" || !rule.component.trim())) return false;
  if (kind === "operation" &&
      (typeof rule.component !== "string" || !rule.component.trim() ||
       typeof rule.operation !== "string" || !rule.operation.trim())) return false;
  return true;
}

function validPolicy(policy) {
  if (!policy || typeof policy !== "object" || policy.schemaVersion !== 1) return false;
  if (typeof policy.version !== "string" || !policy.version.trim()) return false;
  if (!policy.global || !EFFECTS.has(policy.global.defaultEffect) ||
      !Array.isArray(policy.global.rules)) return false;
  if (!policy.global.rules.every(rule => validRule(rule, "global"))) return false;
  if (!Array.isArray(policy.componentRules) ||
      !policy.componentRules.every(rule => validRule(rule, "component"))) return false;
  if (!Array.isArray(policy.operationRules) ||
      !policy.operationRules.every(rule => validRule(rule, "operation"))) return false;
  if (!Number.isFinite(Date.parse(policy.expiresAt))) return false;
  return true;
}

function isRegisteredOperational(registry, component) {
  if (!registry || !Array.isArray(registry.components)) return false;
  return registry.components.some(entry =>
    entry && entry.id === component && entry.state === "operational"
  );
}

/**
 * @param {object} args
 * @param {object} args.policy Policy snapshot.
 * @param {object} args.registry Component registry.
 * @param {object} args.request {component, operation, capability}.
 * @param {object} args.verification Trusted verifier output:
 *   {signatureValid:true, policyVersion:"...", verifiedAt:"ISO timestamp"}.
 *   Never construct this object from untrusted policy fields.
 * @param {number} [args.now] Unix milliseconds, injectable for tests.
 */
export function evaluatePolicy({
  policy,
  registry,
  request,
  verification,
  now = Date.now(),
}) {
  if (!validPolicy(policy)) {
    return result("deny", ["invalid_or_unsupported_policy"], policy?.version ?? null);
  }

  if (!verification || verification.signatureValid !== true ||
      verification.policyVersion !== policy.version ||
      !Number.isFinite(Date.parse(verification.verifiedAt)) ||
      Date.parse(verification.verifiedAt) > now) {
    return result("deny", ["policy_signature_not_verified"], policy.version);
  }

  if (Date.parse(policy.expiresAt) <= now) {
    return result("deny", ["policy_snapshot_expired"], policy.version);
  }

  if (!request || typeof request.component !== "string" ||
      typeof request.operation !== "string" ||
      typeof request.capability !== "string" ||
      !request.component.trim() || !request.operation.trim() ||
      !request.capability.trim()) {
    return result("deny", ["invalid_request"], policy.version);
  }

  if (!isRegisteredOperational(registry, request.component)) {
    return result("deny", ["component_not_registered_and_operational"], policy.version);
  }

  const globalMatches = policy.global.rules
    .filter(rule => rule.capability === request.capability)
    .map(rule => rule.effect);
  const globalEffect = globalMatches.length
    ? mostRestrictive(globalMatches)
    : policy.global.defaultEffect;

  const componentMatches = policy.componentRules
    .filter(rule => rule.component === request.component &&
                    rule.capability === request.capability)
    .map(rule => rule.effect);
  const componentEffect = componentMatches.length
    ? mostRestrictive(componentMatches)
    : "allow";

  const operationMatches = policy.operationRules
    .filter(rule => rule.component === request.component &&
                    rule.operation === request.operation &&
                    rule.capability === request.capability)
    .map(rule => rule.effect);
  const operationEffect = operationMatches.length
    ? mostRestrictive(operationMatches)
    : "allow";

  const decision = mostRestrictive([
    globalEffect,
    componentEffect,
    operationEffect,
  ]);

  const reasons = [];
  if (globalEffect !== "allow") reasons.push("global_policy:" + globalEffect);
  if (componentEffect !== "allow") reasons.push("component_restriction:" + componentEffect);
  if (operationEffect !== "allow") reasons.push("operation_restriction:" + operationEffect);
  if (!reasons.length) reasons.push("all_policy_levels_allow");

  return result(decision, reasons, policy.version);
}

/** Minimal audit record. Deliberately excludes target values and secrets. */
export function createAuditRecord({ request, evaluation, timestamp = new Date().toISOString(), adapter = "unbound-prototype" }) {
  return Object.freeze({
    timestamp,
    component: request?.component ?? null,
    operation: request?.operation ?? null,
    capability: request?.capability ?? null,
    policyVersion: evaluation?.policyVersion ?? null,
    decision: evaluation?.decision ?? "deny",
    reasons: [...(evaluation?.reasons ?? ["missing_evaluation"])],
    adapter,
  });
}
