package ai.antigem.data.termux

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class SharedTermuxRuntimeHealth(
    val name: String,
    val executablePath: String,
    val endpoint: String?,
    val reachable: Boolean,
    val modelNames: List<String> = emptyList(),
    val detail: String
)

/** Read-only loopback checks; never starts a process, loads weights, or sends an inference prompt. */
object SharedTermuxRuntimeProbe {
    suspend fun inspect(runtime: SharedTermuxRuntimeRecord): SharedTermuxRuntimeHealth =
        withContext(Dispatchers.IO) {
            val endpoint = when (runtime.name) {
                "ollama" -> "http://127.0.0.1:11434/api/tags"
                "llama-server" -> "http://127.0.0.1:8080/health"
                "vllm" -> "http://127.0.0.1:8000/v1/models"
                "koboldcpp" -> "http://127.0.0.1:5001/api/v1/model"
                else -> null
            }
            if (endpoint == null) {
                return@withContext SharedTermuxRuntimeHealth(
                    name = runtime.name,
                    executablePath = runtime.path,
                    endpoint = null,
                    reachable = false,
                    detail = "Executable detected; no automatic HTTP health probe is defined."
                )
            }

            var connection: HttpURLConnection? = null
            try {
                val activeConnection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 1_200
                    readTimeout = 1_200
                    instanceFollowRedirects = false
                }
                connection = activeConnection
                val code = activeConnection.responseCode
                if (code !in 200..299) {
                    return@withContext SharedTermuxRuntimeHealth(
                        name = runtime.name,
                        executablePath = runtime.path,
                        endpoint = endpoint,
                        reachable = false,
                        detail = "Local endpoint returned HTTP " + code + "."
                    )
                }
                val body = activeConnection.inputStream.bufferedReader().use { it.readText().take(256_000) }
                val models = if (runtime.name == "ollama") {
                    val array = JSONObject(body).optJSONArray("models")
                    buildList {
                        if (array != null) {
                            for (index in 0 until array.length()) {
                                val item = array.optJSONObject(index) ?: continue
                                val name = item.optString("name")
                                if (name.isNotBlank()) add(name)
                            }
                        }
                    }
                } else {
                    emptyList()
                }
                SharedTermuxRuntimeHealth(
                    name = runtime.name,
                    executablePath = runtime.path,
                    endpoint = endpoint,
                    reachable = true,
                    modelNames = models,
                    detail = if (runtime.name == "ollama") {
                        "Ollama API reachable; " + models.size + " API model entries reported."
                    } else {
                        "Local inference API health endpoint reachable."
                    }
                )
            } catch (failure: Exception) {
                SharedTermuxRuntimeHealth(
                    name = runtime.name,
                    executablePath = runtime.path,
                    endpoint = endpoint,
                    reachable = false,
                    detail = failure.message ?: "Local inference API is not reachable."
                )
            } finally {
                connection?.disconnect()
            }
        }
}
