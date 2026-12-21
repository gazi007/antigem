package ai.antigem.data.execution.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Versioned execution-contract data structures for the AntiGem universal gateway.
 *
 * These are contracts only: constructing or parsing one does not authorize an operation.
 * The host must independently verify principal, target, environment, capabilities, policy and approval.
 */
@Serializable
enum class PrincipalKindV1 {
    @SerialName("owner") OWNER,
    @SerialName("user") USER,
    @SerialName("agent") AGENT,
    @SerialName("component") COMPONENT,
    @SerialName("system") SYSTEM,
    @SerialName("remote") REMOTE
}

@Serializable
data class DelegationLinkV1(
    val delegatorId: String,
    val delegateId: String,
    val scope: List<String>,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val proofDigest: String
)

@Serializable
data class PrincipalClaimV1(
    val kind: PrincipalKindV1,
    val subjectId: String,
    val issuer: String,
    val authenticationMethod: String,
    val delegationChain: List<DelegationLinkV1> = emptyList()
)

@Serializable
data class TargetIdentityV1(
    val kind: String,
    val id: String,
    val descriptorVersion: String,
    val identityDigest: String
)

@Serializable
data class EnvironmentIdentityV1(
    val kind: String,
    val id: String,
    val descriptorVersion: String,
    val rootDigest: String? = null,
    val mountIdentityDigest: String? = null
)

@Serializable
data class CapabilityRequestV1(
    val name: String,
    val resourceScope: String,
    val constraints: Map<String, String> = emptyMap()
)

@Serializable
data class ExecutionRequestV1(
    val schemaVersion: Int,
    val executionRequestId: String,
    val originatingRequestContextId: String? = null,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val principal: PrincipalClaimV1,
    val componentId: String,
    val adapterId: String,
    val adapterVersion: String,
    val operationId: String,
    val target: TargetIdentityV1,
    val environment: EnvironmentIdentityV1,
    val requestedCapabilities: List<CapabilityRequestV1>,
    val inputDigest: String,
    val idempotencyKey: String,
    /** Operation input only. Secret values should be represented by protected secret handles, not embedded credentials. */
    val payload: JsonObject
)

internal data class VerifiedIdentityV1 internal constructor(
    val kind: String,
    val id: String,
    val issuer: String,
    val verificationMethod: String,
    val evidenceDigest: String,
    val verifiedAtEpochMs: Long
)

@Serializable
data class CapabilityGrantV1(
    val grantId: String,
    val subjectId: String,
    val componentId: String,
    val operationId: String,
    val capability: String,
    val resourceScope: String,
    val targetId: String,
    val environmentId: String,
    val issuerId: String,
    val policyVersion: String,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val constraints: Map<String, String> = emptyMap()
)

@Serializable
enum class PolicyEffectV1 {
    @SerialName("allow") ALLOW,
    @SerialName("deny") DENY,
    @SerialName("approval_required") APPROVAL_REQUIRED
}

@Serializable
enum class ApprovalStateV1 {
    @SerialName("not_required") NOT_REQUIRED,
    @SerialName("required") REQUIRED,
    @SerialName("approved") APPROVED,
    @SerialName("rejected") REJECTED,
    @SerialName("expired") EXPIRED,
    @SerialName("invalid") INVALID
}

@Serializable
data class PolicyDecisionV1(
    val executionRequestId: String,
    val requestDigest: String,
    val effect: PolicyEffectV1,
    val policyVersion: String,
    val policyDigest: String,
    val evaluatorVersion: String,
    val evaluatedAtEpochMs: Long,
    val validUntilEpochMs: Long,
    val principalVerified: Boolean,
    val targetVerified: Boolean,
    val environmentVerified: Boolean,
    val requiredCapabilities: List<String>,
    val satisfiedCapabilities: List<String>,
    val matchedRuleIds: List<String>,
    val approvalState: ApprovalStateV1,
    val reasonCodes: List<String>
)

@Serializable
data class ApprovalTicketV1(
    val ticketId: String,
    val executionRequestId: String,
    val requestDigest: String,
    val inputDigest: String,
    val principalId: String,
    val componentId: String,
    val operationId: String,
    val targetId: String,
    val environmentId: String,
    val policyVersion: String,
    val approverId: String,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val nonce: String,
    val signatureAlgorithm: String,
    val signatureBase64: String
)

@Serializable
data class AdapterDescriptorV1(
    val adapterId: String,
    val version: String,
    val provenanceDigest: String,
    val supportedOperations: List<String>,
    val requiredCapabilities: List<String>,
    val targetKinds: List<String>,
    val environmentKinds: List<String>,
    val trustLevel: String,
    val supportsCancellation: Boolean,
    val recoveryMode: String
)

@Serializable
enum class ExecutionJobStateV1 {
    @SerialName("created") CREATED,
    @SerialName("waiting_approval") WAITING_APPROVAL,
    @SerialName("queued") QUEUED,
    @SerialName("running") RUNNING,
    @SerialName("succeeded") SUCCEEDED,
    @SerialName("failed") FAILED,
    @SerialName("cancelled") CANCELLED,
    @SerialName("interrupted") INTERRUPTED,
    @SerialName("outcome_unknown") OUTCOME_UNKNOWN
}

@Serializable
data class ExecutionJobV1(
    val jobId: String,
    val executionRequestId: String,
    val requestDigest: String,
    val state: ExecutionJobStateV1,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val attempt: Int,
    val idempotencyKey: String,
    val adapterId: String,
    val adapterVersion: String,
    val lastReasonCode: String? = null
)

@Serializable
data class ExecutionReceiptV1(
    val receiptId: String,
    val executionRequestId: String,
    val requestDigest: String,
    val adapterId: String,
    val adapterVersion: String,
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long,
    val outcome: String,
    val exitCode: Int? = null,
    val outputDigest: String? = null,
    val outputReference: String? = null,
    val recoveryRequired: Boolean = false
)

@Serializable
data class AuditEventV1(
    val eventId: String,
    val executionRequestId: String,
    val requestDigest: String,
    val actorId: String,
    val componentId: String,
    val operationId: String,
    val adapterId: String? = null,
    val policyVersion: String? = null,
    val eventType: String,
    val decision: String? = null,
    val reasonCodes: List<String>,
    val timestampEpochMs: Long,
    val previousEventDigest: String? = null
)

/** Host-created context. Its internal constructor prevents external modules from treating caller JSON as verified context. */
internal data class VerifiedExecutionContextV1 internal constructor(
    val executionRequest: ExecutionRequestV1,
    val requestDigest: String,
    val verifiedPrincipal: VerifiedIdentityV1,
    val verifiedTarget: VerifiedIdentityV1,
    val verifiedEnvironment: VerifiedIdentityV1,
    val effectiveCapabilities: List<CapabilityGrantV1>,
    val policyVersion: String,
    val policyDigest: String,
    val deadlineEpochMs: Long
)

/** Structural validation only. Cryptographic verification and current-state revalidation are separate host operations. */
object ExecutionContractValidatorV1 {
    private val SAFE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")
    private val CAPABILITY = Regex("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*")
    private val SHA256 = Regex("[a-f0-9]{64}")
    private val BASE64 = Regex("^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$")

    fun validateRequest(request: ExecutionRequestV1, nowEpochMs: Long, allowedClockSkewMs: Long = 300_000L): List<String> = buildList {
        if (request.schemaVersion != 1) add("unsupported_request_schema")
        if (!SAFE_ID.matches(request.executionRequestId)) add("execution_request_id_invalid")
        request.originatingRequestContextId?.let { if (!SAFE_ID.matches(it)) add("originating_context_id_invalid") }
        if (request.createdAtEpochMs <= 0L || request.expiresAtEpochMs <= request.createdAtEpochMs) add("request_time_window_invalid")
        if (request.createdAtEpochMs > nowEpochMs + allowedClockSkewMs) add("request_created_in_future")
        if (request.expiresAtEpochMs <= nowEpochMs) add("request_expired")
        if (!SAFE_ID.matches(request.principal.subjectId)) add("principal_subject_invalid")
        if (request.principal.issuer.isBlank() || request.principal.authenticationMethod.isBlank()) add("principal_claim_incomplete")
        if (request.principal.delegationChain.size > 16) add("delegation_chain_too_long")
        request.principal.delegationChain.forEachIndexed { index, link ->
            if (link.delegatorId.isBlank() || link.delegateId.isBlank() || link.scope.isEmpty()) add("delegation_link_invalid_$index")
            if (link.expiresAtEpochMs <= link.issuedAtEpochMs || link.expiresAtEpochMs <= nowEpochMs) add("delegation_link_expired_$index")
            if (!SHA256.matches(link.proofDigest)) add("delegation_proof_digest_invalid_$index")
        }
        if (!SAFE_ID.matches(request.componentId)) add("component_id_invalid")
        if (!SAFE_ID.matches(request.adapterId) || request.adapterVersion.isBlank()) add("adapter_identity_invalid")
        if (!SAFE_ID.matches(request.operationId)) add("operation_id_invalid")
        if (request.target.kind.isBlank() || !SAFE_ID.matches(request.target.id) || request.target.descriptorVersion.isBlank()) add("target_identity_incomplete")
        if (!SHA256.matches(request.target.identityDigest)) add("target_identity_digest_invalid")
        if (request.environment.kind.isBlank() || !SAFE_ID.matches(request.environment.id) || request.environment.descriptorVersion.isBlank()) add("environment_identity_incomplete")
        request.environment.rootDigest?.let { if (!SHA256.matches(it)) add("environment_root_digest_invalid") }
        request.environment.mountIdentityDigest?.let { if (!SHA256.matches(it)) add("environment_mount_digest_invalid") }
        if (request.requestedCapabilities.isEmpty()) add("capability_request_empty")
        val capabilityKeys = request.requestedCapabilities.map { it.name + "\u0000" + it.resourceScope }
        if (capabilityKeys.distinct().size != capabilityKeys.size) add("duplicate_capability_request")
        request.requestedCapabilities.forEachIndexed { index, capability ->
            if (!CAPABILITY.matches(capability.name)) add("capability_name_invalid_$index")
            if (capability.resourceScope.isBlank() || capability.resourceScope.any { it.code < 0x20 || it.code in 0x7f..0x9f }) add("capability_scope_invalid_$index")
        }
        if (!SHA256.matches(request.inputDigest)) add("input_digest_invalid")
        val computedInputDigest = runCatching { ExecutionRequestJsonV1.inputDigest(request.payload) }.getOrNull()
        if (computedInputDigest == null || computedInputDigest != request.inputDigest) add("input_digest_mismatch")
        if (!SAFE_ID.matches(request.idempotencyKey)) add("idempotency_key_invalid")
    }

    fun validatePolicyDecision(
        decision: PolicyDecisionV1,
        request: ExecutionRequestV1,
        expectedRequestDigest: String,
        nowEpochMs: Long,
        allowedClockSkewMs: Long = 300_000L
    ): List<String> = buildList {
        if (decision.executionRequestId != request.executionRequestId) add("decision_request_id_mismatch")
        if (!SHA256.matches(expectedRequestDigest) || decision.requestDigest != expectedRequestDigest) add("decision_request_digest_mismatch")
        if (decision.policyVersion.isBlank() || decision.evaluatorVersion.isBlank()) add("decision_policy_identity_incomplete")
        if (!SHA256.matches(decision.policyDigest)) add("decision_policy_digest_invalid")
        if (decision.evaluatedAtEpochMs <= 0L || decision.evaluatedAtEpochMs > nowEpochMs + allowedClockSkewMs) add("decision_timestamp_invalid")
        if (decision.validUntilEpochMs <= nowEpochMs || decision.validUntilEpochMs > request.expiresAtEpochMs) add("decision_validity_invalid")
        if (decision.requiredCapabilities.distinct().size != decision.requiredCapabilities.size) add("decision_required_capabilities_duplicated")
        if (decision.satisfiedCapabilities.distinct().size != decision.satisfiedCapabilities.size) add("decision_satisfied_capabilities_duplicated")
        val requested = request.requestedCapabilities.map { it.name }.toSet()
        if (decision.requiredCapabilities.any { it !in requested }) add("decision_requires_unrequested_capability")
        if (decision.satisfiedCapabilities.any { it !in decision.requiredCapabilities }) add("decision_satisfies_unrequired_capability")
        if (decision.effect == PolicyEffectV1.ALLOW) {
            if (!decision.principalVerified) add("allow_without_verified_principal")
            if (!decision.targetVerified) add("allow_without_verified_target")
            if (!decision.environmentVerified) add("allow_without_verified_environment")
            if (!decision.satisfiedCapabilities.containsAll(decision.requiredCapabilities)) add("allow_with_unsatisfied_capabilities")
            if (decision.approvalState !in setOf(ApprovalStateV1.NOT_REQUIRED, ApprovalStateV1.APPROVED)) add("allow_without_approval")
        }
        if (decision.effect == PolicyEffectV1.APPROVAL_REQUIRED && decision.approvalState != ApprovalStateV1.REQUIRED) {
            add("approval_required_state_mismatch")
        }
        if (decision.effect == PolicyEffectV1.DENY && decision.reasonCodes.isEmpty()) add("deny_without_reason")
    }

    fun validateCapabilityGrant(
        grant: CapabilityGrantV1,
        request: ExecutionRequestV1,
        requestedCapability: CapabilityRequestV1,
        expectedPolicyVersion: String,
        nowEpochMs: Long
    ): List<String> = buildList {
        if (!SAFE_ID.matches(grant.grantId) || grant.issuerId.isBlank()) add("capability_grant_identity_invalid")
        if (grant.subjectId != request.principal.subjectId) add("capability_grant_subject_mismatch")
        if (grant.componentId != request.componentId || grant.operationId != request.operationId) add("capability_grant_operation_mismatch")
        if (grant.targetId != request.target.id || grant.environmentId != request.environment.id) add("capability_grant_target_mismatch")
        if (grant.capability != requestedCapability.name || grant.resourceScope != requestedCapability.resourceScope) add("capability_grant_scope_mismatch")
        if (grant.policyVersion != expectedPolicyVersion) add("capability_grant_policy_version_mismatch")
        if (grant.issuedAtEpochMs <= 0L || grant.issuedAtEpochMs > nowEpochMs) add("capability_grant_issue_time_invalid")
        if (grant.expiresAtEpochMs <= nowEpochMs || grant.expiresAtEpochMs <= grant.issuedAtEpochMs) add("capability_grant_expired")
    }

    /** Checks exact request binding and time bounds; signature verification must happen separately. */
    fun validateApprovalTicket(
        ticket: ApprovalTicketV1,
        request: ExecutionRequestV1,
        expectedRequestDigest: String,
        expectedPolicyVersion: String,
        nowEpochMs: Long
    ): List<String> = buildList {
        if (!SHA256.matches(expectedRequestDigest) || ticket.requestDigest != expectedRequestDigest) add("approval_request_digest_mismatch")
        if (ticket.executionRequestId != request.executionRequestId) add("approval_request_id_mismatch")
        if (ticket.inputDigest != request.inputDigest) add("approval_input_digest_mismatch")
        if (ticket.principalId != request.principal.subjectId) add("approval_principal_mismatch")
        if (ticket.componentId != request.componentId || ticket.operationId != request.operationId) add("approval_operation_mismatch")
        if (ticket.targetId != request.target.id) add("approval_target_mismatch")
        if (ticket.environmentId != request.environment.id) add("approval_environment_mismatch")
        if (ticket.policyVersion != expectedPolicyVersion) add("approval_policy_version_mismatch")
        if (ticket.approverId.isBlank() || !SAFE_ID.matches(ticket.ticketId)) add("approval_identity_invalid")
        if (ticket.nonce.length !in 16..128) add("approval_nonce_invalid")
        if (ticket.issuedAtEpochMs <= 0L || ticket.issuedAtEpochMs > nowEpochMs) add("approval_issue_time_invalid")
        if (ticket.expiresAtEpochMs <= nowEpochMs || ticket.expiresAtEpochMs > request.expiresAtEpochMs) add("approval_expired_or_outlives_request")
        if (ticket.signatureAlgorithm !in setOf("Ed25519", "SHA256withECDSA")) add("approval_signature_algorithm_unsupported")
        if (ticket.signatureBase64.isBlank()) add("approval_signature_missing")
        else if (!BASE64.matches(ticket.signatureBase64)) add("approval_signature_encoding_invalid")
        else {
            val padding = if (ticket.signatureBase64.endsWith("==")) 2 else if (ticket.signatureBase64.endsWith("=")) 1 else 0
            val decodedLength = (ticket.signatureBase64.length / 4) * 3 - padding
            if (ticket.signatureAlgorithm == "Ed25519" && decodedLength != 64) {
                add("approval_signature_length_invalid")
            } else if (ticket.signatureAlgorithm == "SHA256withECDSA" && decodedLength !in 8..80) {
                add("approval_signature_length_invalid")
            }
        }
    }
}