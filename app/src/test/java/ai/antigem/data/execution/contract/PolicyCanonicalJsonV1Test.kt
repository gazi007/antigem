package ai.antigem.data.execution.contract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyCanonicalJsonV1Test {
    @Test
    fun sortsObjectKeysRecursivelyAndPreservesArrayOrder() {
        val input = Json.parseToJsonElement("""{"z":1,"a":{"y":2,"b":3},"items":[3,1,2]}""")
        assertEquals(
            """{"a":{"b":3,"y":2},"items":[3,1,2],"z":1}""",
            PolicyCanonicalJsonV1.canonicalize(input)
        )
    }

    @Test
    fun matchesJavaScriptJsonStringifyEscaping() {
        val input = Json.parseToJsonElement("""{"text":"quote: \" slash: \\ tab:\t newline:\n control:\u0001"}""")
        assertEquals(
            """{"text":"quote: \" slash: \\ tab:\t newline:\n control:\u0001"}""",
            PolicyCanonicalJsonV1.canonicalize(input)
        )
    }

    @Test
    fun normalizesJavaScriptNumberRepresentations() {
        val input = Json.parseToJsonElement("""{"negativeZero":-0,"small":0.000001,"tiny":0.0000001,"large":100000000000000000000,"huge":1e21,"fraction":1.25}""")
        assertEquals(
            """{"fraction":1.25,"huge":1e+21,"large":100000000000000000000,"negativeZero":0,"small":0.000001,"tiny":1e-7}""",
            PolicyCanonicalJsonV1.canonicalize(input)
        )
    }

    @Test
    fun typedPolicyRoundTripsWithExistingCamelCaseWireNames() {
        val policy = PolicySnapshotV1(
            schemaVersion = 1,
            version = "0.1.0-test",
            expiresAt = "2026-12-19T00:00:00.000Z",
            global = GlobalPolicyV1(
                defaultEffect = PolicyEffectV1.DENY,
                rules = listOf(PolicyRuleV1("provider.request", PolicyEffectV1.ALLOW))
            ),
            componentRules = listOf(
                PolicyRuleV1(
                    capability = "provider.request",
                    effect = PolicyEffectV1.APPROVAL_REQUIRED,
                    component = "provider.freellmapi"
                )
            ),
            operationRules = listOf(
                PolicyRuleV1(
                    capability = "provider.request",
                    effect = PolicyEffectV1.DENY,
                    component = "provider.freellmapi",
                    operation = "send_sensitive_context"
                )
            )
        )

        val encoded = PolicySnapshotJsonV1.encode(policy)
        assertEquals(policy, PolicySnapshotJsonV1.decode(encoded))
        assertEquals(
            """{"componentRules":[{"capability":"provider.request","component":"provider.freellmapi","effect":"approval_required"}],"expiresAt":"2026-12-19T00:00:00.000Z","global":{"defaultEffect":"deny","rules":[{"capability":"provider.request","effect":"allow"}]},"operationRules":[{"capability":"provider.request","component":"provider.freellmapi","effect":"deny","operation":"send_sensitive_context"}],"schemaVersion":1,"version":"0.1.0-test"}""",
            PolicySnapshotJsonV1.canonicalize(policy)
        )
    }

    @Test
    fun rejectsUnknownFieldsAndUnknownEffects() {
        assertThrows(Exception::class.java) {
            PolicySnapshotJsonV1.decode(
                """{"schemaVersion":1,"version":"x","expiresAt":"2026-12-19T00:00:00Z","global":{"defaultEffect":"deny","rules":[]},"componentRules":[],"operationRules":[],"unexpected":true}"""
            )
        }
        assertThrows(Exception::class.java) {
            PolicySnapshotJsonV1.decode(
                """{"schemaVersion":1,"version":"x","expiresAt":"2026-12-19T00:00:00Z","global":{"defaultEffect":"execute","rules":[]},"componentRules":[],"operationRules":[]}"""
            )
        }
    }

    @Test
    fun matchesJavaScriptGoldenVectorsForUnicodeAndUtf16KeyOrdering() {
        val unicode = buildJsonObject {
            put("emoji", "😀")
            put("line", "a\u2028b")
            put("controls", "\b\u000C\n\r\t\u0001")
            put("quote", "\"\\\"")
        }
        assertEquals(
            """{"controls":"\b\f\n\r\t\u0001","emoji":"😀","line":"a b","quote":"\"\\\""}""",
            PolicyCanonicalJsonV1.canonicalize(unicode)
        )

        val keys = Json.parseToJsonElement("""{"😀":1,"":2,"a":3,"A":4}""")
        assertEquals(
            """{"A":4,"a":3,"😀":1,"":2}""",
            PolicyCanonicalJsonV1.canonicalize(keys)
        )
    }

    @Test
    fun matchesJavaScriptGoldenVectorsForNumberBoundaries() {
        val input = Json.parseToJsonElement("""{"negativeZero":-0,"small":1e-6,"tiny":1e-7,"large":1e20,"huge":1e21,"rounded":333333333.33333329,"one":1.0000000000000001,"subnormal":5e-324,"maximum":1.7976931348623157e308,"oneE23":1e23}""")
        assertEquals(
            """{"huge":1e+21,"large":100000000000000000000,"maximum":1.7976931348623157e+308,"negativeZero":0,"one":1,"oneE23":1e+23,"rounded":333333333.3333333,"small":0.000001,"subnormal":5e-324,"tiny":1e-7}""",
            PolicyCanonicalJsonV1.canonicalize(input)
        )
    }
    @Test
    fun validatesPolicyVersionExpiryAndRuleScope() {
        val valid = PolicySnapshotV1(
            schemaVersion = 1,
            version = "policy-1",
            expiresAt = "2026-12-22T00:00:00.000Z",
            global = GlobalPolicyV1(PolicyEffectV1.DENY, emptyList()),
            componentRules = listOf(PolicyRuleV1("terminal.read", PolicyEffectV1.ALLOW, component = "antigem.terminal")),
            operationRules = listOf(PolicyRuleV1("terminal.read", PolicyEffectV1.APPROVAL_REQUIRED, component = "antigem.terminal", operation = "session.read"))
        )
        assertEquals(emptyList<String>(), PolicySnapshotValidatorV1.validate(valid, nowEpochMs = 1L))
        val invalid = valid.copy(
            schemaVersion = 2,
            expiresAt = "not-a-timestamp",
            componentRules = listOf(PolicyRuleV1("terminal.read", PolicyEffectV1.ALLOW)),
            operationRules = listOf(PolicyRuleV1("terminal.read", PolicyEffectV1.DENY, component = "antigem.terminal"))
        )
        val errors = PolicySnapshotValidatorV1.validate(invalid, nowEpochMs = 1L)
        assertTrue("policy_schema_unsupported" in errors)
        assertTrue("policy_expiry_invalid" in errors)
        assertTrue("policy_component_rule_scope_invalid_0" in errors)
        assertTrue("policy_operation_rule_scope_invalid_0" in errors)
    }

    @Test
    fun rejectsExpiredPolicySnapshot() {
        val policy = PolicySnapshotV1(
            schemaVersion = 1,
            version = "policy-expired",
            expiresAt = "2026-12-19T00:00:00Z",
            global = GlobalPolicyV1(PolicyEffectV1.DENY, emptyList()),
            componentRules = emptyList(),
            operationRules = emptyList()
        )
        assertTrue("policy_snapshot_expired" in PolicySnapshotValidatorV1.validate(policy, nowEpochMs = 1_800_000_000_000L))
    }
    @Test
    fun matchesSharedJavaScriptGoldenVectorFixture() {
        val source = requireNotNull(javaClass.getResourceAsStream("/execution/policy-canonical-json-v1.json"))
            .bufferedReader().use { it.readText() }
        val vectors = Json.parseToJsonElement(source).jsonArray
        for (vector in vectors) {
            val fields = vector.jsonObject
            val name = fields.getValue("name").jsonPrimitive.content
            val inputJson = fields.getValue("inputJson").jsonPrimitive.content
            val expected = fields.getValue("expected").jsonPrimitive.content
            assertEquals(name, expected, PolicyCanonicalJsonV1.canonicalize(Json.parseToJsonElement(inputJson)))
        }
    }
    @Test
    fun requiresGlobalDenyByDefault() {
        val policy = PolicySnapshotV1(
            schemaVersion = 1,
            version = "policy-allow-default",
            expiresAt = "2026-12-22T00:00:00.000Z",
            global = GlobalPolicyV1(PolicyEffectV1.ALLOW, emptyList()),
            componentRules = emptyList(),
            operationRules = emptyList()
        )
        assertTrue("policy_global_default_must_deny" in PolicySnapshotValidatorV1.validate(policy, nowEpochMs = 1L))
    }

    @Test
    fun sharedPolicySnapshotFixturePassesTypedAndSemanticValidation() {
        val source = requireNotNull(javaClass.getResourceAsStream("/execution/policy-snapshot-v1.json"))
            .bufferedReader().use { it.readText() }
        val policy = PolicySnapshotJsonV1.decode(source)
        assertEquals(emptyList<String>(), PolicySnapshotValidatorV1.validate(policy, nowEpochMs = 1_800_000_000_000L))
        assertEquals(policy, PolicySnapshotJsonV1.decode(PolicySnapshotJsonV1.encode(policy)))
    }
}
