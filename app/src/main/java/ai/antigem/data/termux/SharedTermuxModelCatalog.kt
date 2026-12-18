package ai.antigem.data.termux

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SharedTermuxModelSource { OLLAMA_MANIFEST, MODEL_FILE, UNKNOWN }

data class SharedTermuxModelEntry(
    val id: String,
    val name: String,
    val format: String,
    val path: String,
    val sizeBytes: Long?,
    val source: SharedTermuxModelSource,
    val state: String,
    val executionReady: Boolean = false
)

data class SharedTermuxModelCatalogState(
    val refreshing: Boolean = false,
    val lastRefreshAt: String? = null,
    val entries: List<SharedTermuxModelEntry> = emptyList(),
    val runtimes: List<SharedTermuxRuntimeRecord> = emptyList(),
    val runtimeHealth: List<SharedTermuxRuntimeHealth> = emptyList(),
    val totalDiscovered: Int = 0,
    val moreAvailable: Boolean = false,
    val error: String? = null
)

/** Shared Termux model inventory; file presence never implies runtime compatibility. */
object SharedTermuxModelCatalog {
    private val refreshMutex = Mutex()
    private val _state = MutableStateFlow(SharedTermuxModelCatalogState())
    val state: StateFlow<SharedTermuxModelCatalogState> = _state.asStateFlow()

    suspend fun refresh(context: Context, maxEntries: Int = 500): SharedTermuxModelCatalogState =
        withContext(Dispatchers.IO) {
            refreshMutex.withLock {
            _state.value = _state.value.copy(refreshing = true, error = null)
            try {
                val summary = SharedTermuxInventoryRepository.summary(context)
                val entries = mutableListOf<SharedTermuxModelEntry>()
                val runtimePage = SharedTermuxInventoryRepository.runtimes(context, 0, 100)
                val runtimeHealth = runtimePage.items.map { SharedTermuxRuntimeProbe.inspect(it) }
                var offset = 0
                var hasMore = true
                val boundedMaximum = maxEntries.coerceIn(1, 2_000)
                while (hasMore && entries.size < boundedMaximum) {
                    val pageSize = minOf(100, boundedMaximum - entries.size)
                    val page = SharedTermuxInventoryRepository.models(context, offset, pageSize)
                    entries += page.items.map { model ->
                        SharedTermuxModelEntry(
                            id = model.id,
                            name = model.name,
                            format = model.format,
                            path = model.path,
                            sizeBytes = model.sizeBytes,
                            source = when (model.source) {
                                "ollama_manifest" -> SharedTermuxModelSource.OLLAMA_MANIFEST
                                "model_file" -> SharedTermuxModelSource.MODEL_FILE
                                else -> SharedTermuxModelSource.UNKNOWN
                            },
                            state = model.state
                        )
                    }
                    offset += page.items.size
                    hasMore = page.hasMore && page.items.isNotEmpty()
                }
                val result = SharedTermuxModelCatalogState(
                    refreshing = false,
                    lastRefreshAt = summary.generatedAt,
                    entries = entries.distinctBy { it.id },
                    runtimes = runtimePage.items,
                    runtimeHealth = runtimeHealth,
                    totalDiscovered = summary.modelCount,
                    moreAvailable = hasMore || summary.modelCount > entries.size
                )
                _state.value = result
                result
            } catch (failure: Exception) {
                val result = _state.value.copy(
                    refreshing = false,
                    error = failure.message ?: "Shared Termux model discovery failed."
                )
                _state.value = result
                result
            }
            }
        }
}
