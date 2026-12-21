package ai.antigem.data.execution.contract

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import java.security.MessageDigest

/** Strict JSON encoding and digest helpers for immutable execution requests. */
object ExecutionRequestJsonV1 {
    val format: Json = Json {
        encodeDefaults = false
        explicitNulls = false
        ignoreUnknownKeys = false
        isLenient = false
        allowSpecialFloatingPointValues = false
        coerceInputValues = false
    }

    fun encode(request: ExecutionRequestV1): String =
        format.encodeToString(ExecutionRequestV1.serializer(), request)

    fun decode(source: String): ExecutionRequestV1 {
        JsonDuplicateKeyGuard.requireNoDuplicateKeys(source)
        return format.decodeFromString(ExecutionRequestV1.serializer(), source)
    }

    fun canonicalize(request: ExecutionRequestV1): String =
        PolicyCanonicalJsonV1.canonicalize(format.encodeToJsonElement(ExecutionRequestV1.serializer(), request))

    fun digest(request: ExecutionRequestV1): String = sha256(canonicalize(request))

    fun inputDigest(payload: JsonObject): String =
        sha256(PolicyCanonicalJsonV1.canonicalize(payload))

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}