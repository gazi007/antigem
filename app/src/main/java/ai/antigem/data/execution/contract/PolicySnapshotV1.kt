package ai.antigem.data.execution.contract

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement

/**
 * Typed representation of EcosystemFoundation policy-engine snapshot schemaVersion 1.
 *
 * This is a declarative policy contract only. It does not authorize or execute operations.
 * Keep field names and enum wire values compatible with policy-engine/evaluator.mjs.
 */
@Serializable
data class PolicySnapshotV1(
    val schemaVersion: Int,
    val version: String,
    val expiresAt: String,
    val global: GlobalPolicyV1,
    val componentRules: List<PolicyRuleV1>,
    val operationRules: List<PolicyRuleV1>
)

@Serializable
data class GlobalPolicyV1(
    val defaultEffect: PolicyEffectV1,
    val rules: List<PolicyRuleV1>
)

@Serializable
data class PolicyRuleV1(
    val capability: String,
    val effect: PolicyEffectV1,
    val component: String? = null,
    val operation: String? = null
)

/**
 * Serialization settings are deliberately strict. Unknown fields, special floating-point
 * values and lenient JSON are not accepted. Nullable optional rule fields are omitted, matching
 * the JavaScript policy snapshot wire format.
 */
object PolicySnapshotJsonV1 {
    val format: Json = Json {
        encodeDefaults = false
        explicitNulls = false
        ignoreUnknownKeys = false
        isLenient = false
        allowSpecialFloatingPointValues = false
        coerceInputValues = false
    }

    fun encode(policy: PolicySnapshotV1): String =
        format.encodeToString(PolicySnapshotV1.serializer(), policy)

    fun decode(source: String): PolicySnapshotV1 {
        JsonDuplicateKeyGuard.requireNoDuplicateKeys(source)
        return format.decodeFromString(PolicySnapshotV1.serializer(), source)
    }

    fun canonicalize(policy: PolicySnapshotV1): String =
        PolicyCanonicalJsonV1.canonicalize(format.encodeToJsonElement(PolicySnapshotV1.serializer(), policy))
}

/** Semantic checks for a parsed policy snapshot. Signature verification remains a separate step. */
object PolicySnapshotValidatorV1 {
    private val CAPABILITY = Regex("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*")
    private val IDENTIFIER = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")
    private val TIMESTAMP_PATTERNS = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX")

    fun validate(policy: PolicySnapshotV1, nowEpochMs: Long): List<String> = buildList {
        if (policy.schemaVersion != 1) add("policy_schema_unsupported")
        if (policy.version.isBlank() || policy.version.length > 128) add("policy_version_invalid")
        if (policy.global.defaultEffect != PolicyEffectV1.DENY) add("policy_global_default_must_deny")
        val expiry = parseTimestamp(policy.expiresAt)
        if (expiry == null) add("policy_expiry_invalid")
        else if (expiry <= nowEpochMs) add("policy_snapshot_expired")
        policy.global.rules.forEachIndexed { index, rule -> validateRule(rule, "global", index, this) }
        policy.componentRules.forEachIndexed { index, rule -> validateRule(rule, "component", index, this) }
        policy.operationRules.forEachIndexed { index, rule -> validateRule(rule, "operation", index, this) }
    }

    private fun validateRule(rule: PolicyRuleV1, kind: String, index: Int, errors: MutableList<String>) {
        if (!CAPABILITY.matches(rule.capability)) errors += "policy_${kind}_rule_capability_invalid_$index"
        when (kind) {
            "global" -> if (rule.component != null || rule.operation != null) errors += "policy_global_rule_scope_invalid_$index"
            "component" -> if (rule.component?.let(IDENTIFIER::matches) != true || rule.operation != null) {
                errors += "policy_component_rule_scope_invalid_$index"
            }
            "operation" -> if (rule.component?.let(IDENTIFIER::matches) != true || rule.operation?.let(IDENTIFIER::matches) != true) {
                errors += "policy_operation_rule_scope_invalid_$index"
            }
        }
    }

    private fun parseTimestamp(value: String): Long? = TIMESTAMP_PATTERNS.firstNotNullOfOrNull { pattern ->
        val formatter = java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
            isLenient = false
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        val position = java.text.ParsePosition(0)
        val parsed = formatter.parse(value, position)
        parsed?.time?.takeIf { position.index == value.length && position.errorIndex < 0 }
    }
}