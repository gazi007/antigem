package ai.antigem.data.execution.contract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionContractsV1Test {
    private fun request(capabilities: List<CapabilityRequestV1> = listOf(CapabilityRequestV1("terminal.read", "session:local"))) =
        ExecutionRequestV1(
            schemaVersion = 1,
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
            inputDigest = ExecutionRequestJsonV1.inputDigest(buildJsonObject {}),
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
        signatureBase64 = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQ=="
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
    @Test
    fun allowsPolicyDecisionOnlyWithVerifiedIdentitiesAndSatisfiedCapabilities() {
        val request = request()
        val valid = PolicyDecisionV1(
            executionRequestId = request.executionRequestId,
            requestDigest = "c".repeat(64),
            effect = PolicyEffectV1.ALLOW,
            policyVersion = "policy-1",
            policyDigest = "d".repeat(64),
            evaluatorVersion = "1",
            evaluatedAtEpochMs = 2_000L,
            validUntilEpochMs = 8_000L,
            principalVerified = true,
            targetVerified = true,
            environmentVerified = true,
            requiredCapabilities = listOf("terminal.read"),
            satisfiedCapabilities = listOf("terminal.read"),
            matchedRuleIds = listOf("global-default"),
            approvalState = ApprovalStateV1.NOT_REQUIRED,
            reasonCodes = listOf("all_policy_levels_allow")
        )
        assertTrue(ExecutionContractValidatorV1.validatePolicyDecision(valid, request, "c".repeat(64), 2_000L).isEmpty())
        val invalid = valid.copy(principalVerified = false, satisfiedCapabilities = emptyList())
        val errors = ExecutionContractValidatorV1.validatePolicyDecision(invalid, request, "c".repeat(64), 2_000L)
        assertTrue("allow_without_verified_principal" in errors)
        assertTrue("allow_with_unsatisfied_capabilities" in errors)
    }

    @Test
    fun validatesCapabilityGrantAgainstExactRequestScope() {
        val request = request()
        val capability = request.requestedCapabilities.single()
        val grant = CapabilityGrantV1(
            grantId = "grant-001",
            subjectId = request.principal.subjectId,
            componentId = request.componentId,
            operationId = request.operationId,
            capability = capability.name,
            resourceScope = capability.resourceScope,
            targetId = request.target.id,
            environmentId = request.environment.id,
            issuerId = "owner-policy",
            policyVersion = "policy-1",
            issuedAtEpochMs = 1_500L,
            expiresAtEpochMs = 9_000L
        )
        assertTrue(ExecutionContractValidatorV1.validateCapabilityGrant(grant, request, capability, "policy-1", 2_000L).isEmpty())
        val errors = ExecutionContractValidatorV1.validateCapabilityGrant(
            grant.copy(resourceScope = "session:other"), request, capability, "policy-1", 2_000L
        )
        assertTrue("capability_grant_scope_mismatch" in errors)
    }
    @Test
    fun rejectsMalformedApprovalSignatureEncoding() {
        val request = request()
        val invalid = ticket(request).copy(signatureBase64 = "not-base64")
        val errors = ExecutionContractValidatorV1.validateApprovalTicket(
            invalid, request, "c".repeat(64), "policy-1", nowEpochMs = 2_000L
        )
        assertTrue("approval_signature_encoding_invalid" in errors)
    }
    @Test
    fun bindsInputDigestToCanonicalPayload() {
        val request = request()
        assertTrue(ExecutionContractValidatorV1.validateRequest(request, nowEpochMs = 2_000L).isEmpty())
        val changed = request.copy(payload = buildJsonObject { put("command", "changed") })
        assertTrue("input_digest_mismatch" in ExecutionContractValidatorV1.validateRequest(changed, nowEpochMs = 2_000L))
    }

    @Test
    fun canonicalRequestDigestIsStableForSameImmutableRequest() {
        val request = request()
        assertEquals(ExecutionRequestJsonV1.digest(request), ExecutionRequestJsonV1.digest(request.copy()))
    }
    @Test
    fun matchesSharedExecutionRequestCanonicalDigestFixture() {
        val source = requireNotNull(javaClass.getResourceAsStream("/execution/execution-request-v1.json"))
            .bufferedReader().use { it.readText() }
        val fixture = Json.parseToJsonElement(source).jsonObject
        val request = ExecutionRequestJsonV1.decode(fixture.getValue("requestJson").jsonPrimitive.content)
        assertEquals(fixture.getValue("canonicalJson").jsonPrimitive.content, ExecutionRequestJsonV1.canonicalize(request))
        assertEquals(fixture.getValue("sha256").jsonPrimitive.content, ExecutionRequestJsonV1.digest(request))
        assertTrue(ExecutionContractValidatorV1.validateRequest(request, nowEpochMs = 2_000L).isEmpty())
    }
}