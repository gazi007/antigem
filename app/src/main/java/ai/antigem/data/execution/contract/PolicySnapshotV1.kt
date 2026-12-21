package ai.antigem.data.execution.contract

import kotlinx.serialization.SerialName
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

    fun decode(source: String): PolicySnapshotV1 =
        format.decodeFromString(PolicySnapshotV1.serializer(), source)

    fun canonicalize(policy: PolicySnapshotV1): String =
        PolicyCanonicalJsonV1.canonicalize(format.encodeToJsonElement(PolicySnapshotV1.serializer(), policy))
}
