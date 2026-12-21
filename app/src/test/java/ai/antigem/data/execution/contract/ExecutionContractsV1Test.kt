package ai.antigem.data.execution.contract

import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionContractsV1Test {
    private fun request(capabilities: List<CapabilityRequestV1> = listOf(CapabilityRequestV1("terminal.read", "session:local"))) =
        ExecutionRequestV1(
            executionRequestId = "exec-001",
            originatingRequestContextId = "chat-001",
            createdAtEpochMs = 1_000L,
            expiresAtEpochMs = 10_000L,
            principal = PrincipalClaimV1(
                kind = PrincipalKindV1.USER,
                subjectId = "owner-001",
                issuer = "antigem.android",
                authenticationMethod = "local-owner-session"
            ),
            componentId = "antigem.terminal",
            adapterId = "adapter.termux",
            adapterVersion = "1.0.0",
            operationId = "session.read",
            target = TargetIdentityV1("termux_session", "session-001", "1", "a".repeat(64)),
            environment = EnvironmentIdentityV1("termux", "termux-main", "1"),
            requestedCapabilities = capabilities,
            inputDigest = "b".repeat(64),
            idempotencyKey = "idem-001",
            payload = buildJsonObject { }
        )

    private fun ticket(request: ExecutionRequestV1) = ApprovalTicketV1(
        ticketId = "ticket-001",
        executionRequestId = request.executionRequestId,
        requestDigest = "c".repeat(64),
        inputDigest = request.inputDigest,
        principalId = request.principal.subjectId,
        componentId = request.componentId,
        operationId = request.operationId,
        targetId = request.target.id,
        environmentId = request.environment.id,
        policyVersion = "policy-1",
        approverId = "owner-001",
        issuedAtEpochMs = 1_500L,
        expiresAtEpochMs = 9_000L,
        nonce = "0123456789abcdef",
        signatureAlgorithm = "Ed25519",
        signatureBase64 = "AQ=="
    )

    @Test
    fun acceptsStructurallyValidRequest() {
        assertTrue(ExecutionContractValidatorV1.validateRequest(request(), nowEpochMs = 2_000L).isEmpty())
    }

    @Test
    fun rejectsExpiredRequestAndInvalidDigest() {
        val expired = request().copy(inputDigest = "not-a-digest")
        val errors = ExecutionContractValidatorV1.validateRequest(expired, nowEpochMs = 10_000L)
        assertTrue("request_expired" in errors)
        assertTrue("input_digest_invalid" in errors)
    }

    @Test
    fun rejectsDuplicateCapabilityAndScopePairs() {
        val capability = CapabilityRequestV1("terminal.read", "session:local")
        val errors = ExecutionContractValidatorV1.validateRequest(request(listOf(capability, capability)), nowEpochMs = 2_000L)
        assertTrue("duplicate_capability_request" in errors)
    }

    @Test
    fun acceptsApprovalTicketBoundToExactRequest() {
        val request = request()
        val errors = ExecutionContractValidatorV1.validateApprovalTicket(
            ticket(request), request, "c".repeat(64), "policy-1", nowEpochMs = 2_000L
        )
        assertTrue(errors.isEmpty())
    }

    @Test
    fun rejectsApprovalTicketForDifferentTargetOrPolicy() {
        val request = request()
        val invalid = ticket(request).copy(targetId = "other-target", policyVersion = "policy-0")
        val errors = ExecutionContractValidatorV1.validateApprovalTicket(
            invalid, request, "c".repeat(64), "policy-1", nowEpochMs = 2_000L
        )
        assertTrue("approval_target_mismatch" in errors)
        assertTrue("approval_policy_version_mismatch" in errors)
    }

    @Test
    fun rejectsTicketThatOutlivesItsRequest() {
        val request = request()
        val invalid = ticket(request).copy(expiresAtEpochMs = 10_001L)
        val errors = ExecutionContractValidatorV1.validateApprovalTicket(
            invalid, request, "c".repeat(64), "policy-1", nowEpochMs = 2_000L
        )
        assertEquals(listOf("approval_expired_or_outlives_request"), errors)
    }
}