package ai.antigem.ui.settings

import ai.antigem.data.termux.SharedTermuxModelCatalog
import ai.antigem.data.termux.SharedTermuxModelEntry
import ai.antigem.data.termux.SharedTermuxModelSource
import ai.antigem.data.termux.SharedTermuxRunCommandClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Connection to the user's separate com.termux installation, not AntiGem's bundled Termux runtime. */
@Composable
internal fun SharedTermuxIntegrationCard(cardBg: Color, cardBorder: androidx.compose.foundation.BorderStroke) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val catalog by SharedTermuxModelCatalog.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(SharedTermuxRunCommandClient.connectionStatus(context)) }

    fun refreshStatus() {
        status = SharedTermuxRunCommandClient.connectionStatus(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshStatus() }

    LaunchedEffect(status.installed, status.runCommandPermissionGranted) {
        if (status.installed && status.supportsResultCallbacks &&
            status.runCommandPermissionGranted && catalog.lastRefreshAt == null) {
            SharedTermuxModelCatalog.refresh(context)
        }
    }

    // Returning from Termux triggers a fresh inventory so newly installed models appear automatically.
    DisposableEffect(lifecycleOwner, status.installed, status.runCommandPermissionGranted) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                status.installed && status.supportsResultCallbacks &&
                status.runCommandPermissionGranted
            ) {
                scope.launch { SharedTermuxModelCatalog.refresh(context) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = cardBorder
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Shared Termux environment", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "AntiGem can discover models, packages, agents, projects and Linux tools in your separate Termux environment. Installed models appear in this shared catalogue without copying their files into AntiGem.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Termux app", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (status.installed) "Installed ${status.versionName.orEmpty()}" else "Not installed",
                    fontSize = 12.sp,
                    color = if (status.installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Run commands permission", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (status.runCommandPermissionGranted) "Granted" else "Not granted",
                    fontSize = 12.sp,
                    color = if (status.runCommandPermissionGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
            if (status.installed && !status.supportsResultCallbacks) {
                Text(
                    "Termux 0.109 or newer is required for AntiGem to receive inventory results. Installed version: ${status.versionName ?: "unknown"}.",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (status.installed && !status.runCommandPermissionGranted) {
                OutlinedButton(
                    onClick = { permissionLauncher.launch(SharedTermuxRunCommandClient.RUN_COMMAND_PERMISSION) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Grant Termux command permission") }
            }
            Text(
                "In Termux, enable allow-external-apps=true in ~/.termux/termux.properties, then reload Termux. Android also requires the permission above. Only grant this access to an app you trust: Termux documents that it permits external command execution.",
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { scope.launch { SharedTermuxModelCatalog.refresh(context) } },
                enabled = status.installed && status.supportsResultCallbacks &&
                    status.runCommandPermissionGranted && !catalog.refreshing,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (catalog.refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp),
                        strokeWidth = 2.dp
                    )
                }
                Text(if (catalog.refreshing) "Discovering shared models…" else "Refresh shared model catalogue")
            }
            catalog.error?.let {
                Text(it, fontSize = 11.5.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.error)
            }
            if (catalog.lastRefreshAt != null) {
                if (catalog.runtimes.isEmpty()) {
                    Text("No recognized model runtime executable found", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    catalog.runtimeHealth.forEach { runtime ->
                        Text(
                            runtime.name + ": " + if (runtime.reachable) "API reachable" else runtime.detail,
                            fontSize = 11.5.sp,
                            color = if (runtime.reachable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (runtime.modelNames.isNotEmpty()) {
                            Text(
                                "Runtime API models: " + runtime.modelNames.take(8).joinToString(),
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    "${catalog.totalDiscovered} models discovered in Termux",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                if (catalog.entries.isEmpty()) {
                    Text("No supported model files or Ollama manifests were found in the scanned locations.", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    catalog.entries.take(12).forEach { model -> SharedTermuxModelRow(model) }
                    if (catalog.moreAvailable) {
                        Text(
                            "Showing ${catalog.entries.size} of ${catalog.totalDiscovered}. The catalogue is paginated to keep Android IPC responses bounded.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    "Discovered models are listed here, but are not yet marked runnable in chat. AntiGem must first verify a compatible Termux inference runtime and its local API.",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SharedTermuxModelRow(model: SharedTermuxModelEntry) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(model.name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
        val size = model.sizeBytes?.let(::formatSharedModelSize) ?: "size unknown"
        val source = when (model.source) {
            SharedTermuxModelSource.OLLAMA_MANIFEST -> "Ollama manifest"
            SharedTermuxModelSource.MODEL_FILE -> "Model file"
            SharedTermuxModelSource.UNKNOWN -> "Unknown source"
        }
        Text(
            "${model.format.uppercase()} · $size · $source · discovered, not validated",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatSharedModelSize(bytes: Long): String {
    if (bytes < 1_000_000_000L) return "%.0f MB".format(bytes / 1_000_000.0)
    return "%.2f GB".format(bytes / 1_000_000_000.0)
}
