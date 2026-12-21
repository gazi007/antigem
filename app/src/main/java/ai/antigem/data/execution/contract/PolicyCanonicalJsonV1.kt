package ai.antigem.data.execution.contract

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Kotlin port of EcosystemFoundation policy-engine/signature-verifier.mjs canonicalizeJson().
 *
 * This preserves the existing schemaVersion-1 signing format; it is NOT an assertion of full
 * RFC 8785 compliance. Input must already be parsed JSON. Object keys use UTF-16 lexical order,
 * arrays retain order, and numbers follow JavaScript JSON.stringify number formatting.
 */
object PolicyCanonicalJsonV1 {
    fun canonicalize(value: JsonElement): String = when (value) {
        JsonNull -> "null"
        is JsonObject -> value.keys.sorted().joinToString(
            separator = ",",
            prefix = "{",
            postfix = "}"
        ) { key -> quote(key) + ":" + canonicalize(value.getValue(key)) }
        is JsonArray -> value.joinToString(
            separator = ",",
            prefix = "[",
            postfix = "]"
        ) { canonicalize(it) }
        is JsonPrimitive -> when {
            value.isString -> quote(value.content)
            value.booleanOrNull != null -> value.content
            else -> canonicalNumber(value.content)
        }
    }

    private fun canonicalNumber(source: String): String {
        val number = source.toDoubleOrNull()
            ?: throw IllegalArgumentException("policy_json_number_invalid")
        require(number.isFinite()) { "policy_json_non_finite_number" }
        if (number == 0.0) return "0" // JSON.stringify(-0) is "0".

        val magnitude = kotlin.math.abs(number)
        // BigDecimal.valueOf() delegates to the JDK's Double.toString(), whose shortest
        // representation is not identical to ECMAScript Number::toString for all doubles
        // (notably 5e-324 and 1e23). Round the exact binary value until the shortest
        // decimal candidate round-trips to the same IEEE-754 value.
        val exact = BigDecimal(magnitude)
        val decimal = (1..17)
            .asSequence()
            .map { precision -> exact.round(MathContext(precision, RoundingMode.HALF_EVEN)).stripTrailingZeros() }
            .firstOrNull { it.toDouble() == magnitude }
            ?: throw IllegalArgumentException("policy_json_number_unrepresentable")

        val sign = if (number < 0.0) "-" else ""
        return sign + if (magnitude >= 1e-6 && magnitude < 1e21) {
            decimal.toPlainString()
        } else {
            val exponent = decimal.precision() - decimal.scale() - 1
            val mantissa = decimal.movePointLeft(exponent).stripTrailingZeros().toPlainString()
            mantissa + "e" + if (exponent >= 0) "+$exponent" else exponent.toString()
        }
    }

    private fun quote(value: String): String {
        val out = StringBuilder(value.length + 2).append('"')
        var index = 0
        while (index < value.length) {
            val char = value[index]
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> when {
                    char.code < 0x20 -> out.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                    char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate() -> {
                        out.append(char).append(value[index + 1])
                        index++
                    }
                    char.isSurrogate() -> out.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                    else -> out.append(char)
                }
            }
            index++
        }
        return out.append('"').toString()
    }
}
