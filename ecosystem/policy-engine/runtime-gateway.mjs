const REQUIRED = ["register", "authorize", "execute", "status"];

function unavailable(reason) {
  return Object.freeze({
    status: () => ({ configured: false, ready: false, enforcement: "fail_closed", reason }),
    register: () => ({ ok: false, reason }),
    authorize: () => ({ decision: "deny", reasons: [reason] }),
    execute: () => ({ executed: false, decision: "deny", reasons: [reason] }),
  });
}

/**
 * Narrow runtime-facing facade over the signed in-process policy broker.
 * No caller receives the underlying broker or a path around authorization.
 */
export function createPolicyGateway({ broker = null } = {}) {
  if (!broker || REQUIRED.some(name => typeof broker[name] !== "function")) {
    return unavailable("trusted_policy_broker_not_configured");
  }
  let brokerStatus;
  try { brokerStatus = broker.status(); }
  catch { return unavailable("policy_broker_status_failed"); }
  if (brokerStatus?.initialized !== true || brokerStatus?.signatureVerified !== true || brokerStatus?.registryValid !== true) {
    return unavailable("policy_broker_not_initialized");
  }
  return Object.freeze({
    status: () => ({
      configured: true,
      ready: true,
      enforcement: "signed_policy_broker",
      policy_version: brokerStatus.policyVersion ?? null,
      registered_handlers: brokerStatus.registeredHandlers ?? 0,
    }),
    register: request => broker.register(request),
    authorize: request => broker.authorize(request),
    execute: request => broker.execute(request),
  });
}

export function getDefaultPolicyGatewayStatus() {
  return createPolicyGateway().status();
}
