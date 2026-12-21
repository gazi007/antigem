package ai.antigem.data.execution.contract

import org.junit.Assert.assertTrue
import org.junit.Test

class JsonDuplicateKeyGuardTest {
    @Test
    fun rejectsDuplicateKeysAtTheSameObjectLevel() {
        val error = runCatching { JsonDuplicateKeyGuard.requireNoDuplicateKeys("{\"mode\":\"read\",\"mode\":\"write\"}") }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().startsWith("json_duplicate_object_key"))
    }

    @Test
    fun rejectsEscapedKeysThatDecodeToTheSameString() {
        val error = runCatching { JsonDuplicateKeyGuard.requireNoDuplicateKeys("{\"a\":1,\"\\u0061\":2}") }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().startsWith("json_duplicate_object_key"))
    }

    @Test
    fun allowsTheSameKeyInDifferentObjects() {
        JsonDuplicateKeyGuard.requireNoDuplicateKeys("{\"left\":{\"id\":1},\"right\":{\"id\":2}}")
    }

    @Test
    fun rejectsMalformedJsonAndExcessiveNesting() {
        assertTrue(runCatching { JsonDuplicateKeyGuard.requireNoDuplicateKeys("{\"x\":}") }.isFailure)
        val nested = "[".repeat(4) + "0" + "]".repeat(4)
        assertTrue(runCatching { JsonDuplicateKeyGuard.requireNoDuplicateKeys(nested, maxDepth = 3) }.isFailure)
    }
    @Test
    fun strictPolicyAndRequestDecodersRejectDuplicateKeysBeforeParsing() {
        val duplicate = "{\"schemaVersion\":1,\"schemaVersion\":1}"
        val requestError = runCatching { ExecutionRequestJsonV1.decode(duplicate) }.exceptionOrNull()
        val policyError = runCatching { PolicySnapshotJsonV1.decode(duplicate) }.exceptionOrNull()
        assertTrue(requestError?.message.orEmpty().startsWith("json_duplicate_object_key"))
        assertTrue(policyError?.message.orEmpty().startsWith("json_duplicate_object_key"))
    }
}