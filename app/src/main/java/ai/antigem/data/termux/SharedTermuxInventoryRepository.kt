package ai.antigem.data.termux

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SharedTermuxInventorySummary(
    val generatedAt: String,
    val home: String,
    val prefix: String,
    val sharedHome: String,
    val packageInventoryAvailable: Boolean,
    val packageCount: Int?,
    val commandCount: Int,
    val commandInventoryTruncated: Boolean,
    val commandCategories: Map<String, Int>,
    val modelCount: Int,
    val modelScanLimitReached: Boolean,
    val models: List<SharedTermuxModelRecord>
)

data class SharedTermuxModelRecord(
    val id: String,
    val name: String,
    val format: String,
    val path: String,
    val sizeBytes: Long?,
    val source: String,
    val state: String
)

data class SharedTermuxCommandRecord(
    val name: String,
    val path: String,
    val category: String
)

data class SharedTermuxPackageRecord(
    val name: String,
    val version: String?,
    val architecture: String?
)

data class SharedTermuxRuntimeRecord(
    val name: String,
    val path: String,
    val category: String = "model_runtime"
)

data class SharedTermuxPage<T>(
    val total: Int,
    val offset: Int,
    val limit: Int,
    val hasMore: Boolean,
    val items: List<T>
)

/** Typed, paged access to the shared Termux inventory; model weights and package payloads are never transferred. */
object SharedTermuxInventoryRepository {
    suspend fun summary(context: Context): SharedTermuxInventorySummary {
        val json = request(context, SharedTermuxInventorySection.SUMMARY, 0, 1)
        val environment = json.optJSONObject("environment") ?: JSONObject()
        val packages = json.optJSONObject("packages") ?: JSONObject()
        val commands = json.optJSONObject("commands") ?: JSONObject()
        val models = json.optJSONObject("models") ?: JSONObject()
        val categories = commands.optJSONObject("counts_by_category") ?: JSONObject()
        val categoryMap = buildMap {
            val keys = categories.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                put(key, categories.optInt(key, 0))
            }
        }
        val modelItems = parseModels(models.optJSONArray("items") ?: JSONArray())
        return SharedTermuxInventorySummary(
            generatedAt = json.optString("generated_at"),
            home = environment.optString("home"),
            prefix = environment.optString("prefix"),
            sharedHome = environment.optString("shared_home"),
            packageInventoryAvailable = packages.optBoolean("available", false),
            packageCount = if (packages.isNull("count")) null else packages.optInt("count"),
            commandCount = commands.optInt("count", 0),
            commandInventoryTruncated = commands.optBoolean("truncated", false),
            commandCategories = categoryMap,
            modelCount = models.optInt("count", modelItems.size),
            modelScanLimitReached = models.optBoolean("scan_limit_reached", false),
            models = modelItems
        )
    }

    suspend fun packages(context: Context, offset: Int = 0, limit: Int = 100): SharedTermuxPage<SharedTermuxPackageRecord> {
        val json = request(context, SharedTermuxInventorySection.PACKAGES, offset, limit)
        val items = buildList {
            val array = json.optJSONArray("items") ?: JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(SharedTermuxPackageRecord(
                    name = item.optString("name"),
                    version = item.optString("version").takeIf { it.isNotBlank() && it != "null" },
                    architecture = item.optString("architecture").takeIf { it.isNotBlank() && it != "null" }
                ))
            }
        }
        return json.toPackagePage(items)
    }

    suspend fun commands(context: Context, offset: Int = 0, limit: Int = 100): SharedTermuxPage<SharedTermuxCommandRecord> {
        val json = request(context, SharedTermuxInventorySection.COMMANDS, offset, limit)
        val items = buildList {
            val array = json.optJSONArray("items") ?: JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(SharedTermuxCommandRecord(
                    name = item.optString("name"),
                    path = item.optString("path"),
                    category = item.optString("category", "cli_tool")
                ))
            }
        }
        return json.toCommandPage(items)
    }

    suspend fun models(context: Context, offset: Int = 0, limit: Int = 100): SharedTermuxPage<SharedTermuxModelRecord> {
        val json = request(context, SharedTermuxInventorySection.MODELS, offset, limit)
        return json.toModelPage(parseModels(json.optJSONArray("items") ?: JSONArray()))
    }

    suspend fun runtimes(context: Context, offset: Int = 0, limit: Int = 100): SharedTermuxPage<SharedTermuxRuntimeRecord> {
        val json = request(context, SharedTermuxInventorySection.RUNTIMES, offset, limit)
        val items = buildList {
            val array = json.optJSONArray("items") ?: JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(SharedTermuxRuntimeRecord(
                    name = item.optString("name"),
                    path = item.optString("path"),
                    category = item.optString("category", "model_runtime")
                ))
            }
        }
        return json.toRuntimePage(items)
    }

    private suspend fun request(
        context: Context,
        section: SharedTermuxInventorySection,
        offset: Int,
        limit: Int
    ): JSONObject {
        val result = SharedTermuxRunCommandClient.inventory(context, section, offset, limit)
        check(result.termuxError == null) { result.termuxError ?: "Termux command failed." }
        check(result.exitCode == 0) {
            result.stderr.ifBlank { "Termux inventory exited with code " + result.exitCode }
        }
        check(!result.truncated) { "Termux inventory response exceeded Android's result-size limit; request a smaller page." }
        return JSONObject(result.stdout)
    }

    private fun parseModels(array: JSONArray): List<SharedTermuxModelRecord> = buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            add(SharedTermuxModelRecord(
                id = item.optString("id"),
                name = item.optString("name"),
                format = item.optString("format"),
                path = item.optString("path"),
                sizeBytes = if (item.isNull("size_bytes")) null else item.optLong("size_bytes"),
                source = item.optString("source"),
                state = item.optString("state", "discovered_unvalidated")
            ))
        }
    }

    private fun JSONObject.toPackagePage(items: List<SharedTermuxPackageRecord>) = SharedTermuxPage(
        total = optInt("total", items.size), offset = optInt("offset", 0),
        limit = optInt("limit", items.size), hasMore = optBoolean("has_more", false), items = items
    )

    private fun JSONObject.toCommandPage(items: List<SharedTermuxCommandRecord>) = SharedTermuxPage(
        total = optInt("total", items.size), offset = optInt("offset", 0),
        limit = optInt("limit", items.size), hasMore = optBoolean("has_more", false), items = items
    )

    private fun JSONObject.toModelPage(items: List<SharedTermuxModelRecord>) = SharedTermuxPage(
        total = optInt("total", items.size), offset = optInt("offset", 0),
        limit = optInt("limit", items.size), hasMore = optBoolean("has_more", false), items = items
    )

    private fun JSONObject.toRuntimePage(items: List<SharedTermuxRuntimeRecord>) = SharedTermuxPage(
        total = optInt("total", items.size), offset = optInt("offset", 0),
        limit = optInt("limit", items.size), hasMore = optBoolean("has_more", false), items = items
    )
}
