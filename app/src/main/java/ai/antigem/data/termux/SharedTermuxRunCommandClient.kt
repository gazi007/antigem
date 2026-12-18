package ai.antigem.data.termux

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class SharedTermuxInventorySection(val wireName: String) {
    SUMMARY("summary"),
    PACKAGES("packages"),
    COMMANDS("commands"),
    MODELS("models"),
    RUNTIMES("runtimes")
}

data class SharedTermuxConnectionStatus(
    val installed: Boolean,
    val runCommandPermissionGranted: Boolean,
    val versionName: String? = null,
    val supportsResultCallbacks: Boolean = false,
    /** Termux keeps this setting in its private data; it is confirmed by a successful probe, not guessed here. */
    val externalAppsSetting: String = "unknown_until_probe"
)

data class SharedTermuxCommandResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val termuxError: String?,
    val truncated: Boolean
)

/**
 * Read-only bridge to the user's separately installed com.termux environment.
 *
 * This deliberately exposes only the bundled inventory operation. It does not expose
 * a generic shell-command API to agents. Any future execution surface must pass through
 * EcosystemFoundation's owner-authorized policy gateway.
 */
object SharedTermuxRunCommandClient {
    const val TERMUX_PACKAGE = "com.termux"
    const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"

    private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
    private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    private const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
    private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    private const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
    private const val EXTRA_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
    private const val EXTRA_COMMAND_DESCRIPTION = "com.termux.RUN_COMMAND_COMMAND_DESCRIPTION"

    private const val RESULT_BUNDLE = "result"
    private const val RESULT_STDOUT = "stdout"
    private const val RESULT_STDERR = "stderr"
    private const val RESULT_EXIT_CODE = "exitCode"
    private const val RESULT_ERR = "err"
    private const val RESULT_ERRMSG = "errmsg"
    private const val RESULT_STDOUT_ORIGINAL_LENGTH = "stdout_original_length"
    private const val RESULT_STDERR_ORIGINAL_LENGTH = "stderr_original_length"

    private const val TERMUX_NODE = "/data/data/com.termux/files/usr/bin/node"
    private const val INVENTORY_SCRIPT =
        "/mnt/termux300/termux/home/Projects/EcosystemFoundation/integrations/termux-capabilities-cli.mjs"
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"
    private const val REQUEST_ID_EXTRA = "ai.antigem.shared_termux.request_id"
    private const val RESULT_TIMEOUT_MS = 60_000L

    private val requestIds = AtomicInteger(20_000)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<SharedTermuxCommandResult>>()

    fun connectionStatus(context: Context): SharedTermuxConnectionStatus {
        val versionName = try {
            val info = if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    TERMUX_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            }
            info.versionName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
        val permissionGranted = ContextCompat.checkSelfPermission(
            context,
            RUN_COMMAND_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED
        val versionParts = versionName.orEmpty().substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }
        val supportsCallbacks = versionParts.size >= 2 &&
            compareVersionParts(versionParts, listOf(0, 109)) >= 0
        return SharedTermuxConnectionStatus(
            installed = versionName != null,
            runCommandPermissionGranted = permissionGranted,
            versionName = versionName,
            supportsResultCallbacks = supportsCallbacks
        )
    }

    private fun compareVersionParts(actual: List<Int>, minimum: List<Int>): Int {
        for (index in 0 until maxOf(actual.size, minimum.size)) {
            val left = actual.getOrElse(index) { 0 }
            val right = minimum.getOrElse(index) { 0 }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }

    /**
     * Requests a bounded inventory page from Termux. The only executable is the fixed
     * Node.js binary and the only script is the read-only capability inventory CLI.
     */
    suspend fun inventory(
        context: Context,
        section: SharedTermuxInventorySection = SharedTermuxInventorySection.SUMMARY,
        offset: Int = 0,
        limit: Int = 50
    ): SharedTermuxCommandResult {
        val status = connectionStatus(context)
        check(status.installed) { "The separate Termux app (com.termux) is not installed." }
        check(status.supportsResultCallbacks) {
            "Termux 0.109 or newer is required to return inventory results."
        }
        check(status.runCommandPermissionGranted) {
            "Grant AntiGem the 'Run commands in Termux environment' permission in Android App permissions."
        }

        val safeOffset = offset.coerceIn(0, 10_000_000)
        val safeLimit = limit.coerceIn(1, 100)
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<SharedTermuxCommandResult>()
        pending[requestId] = deferred

        val callbackIntent = Intent(context, SharedTermuxRunCommandResultReceiver::class.java).apply {
            action = ACTION_RESULT
            putExtra(REQUEST_ID_EXTRA, requestId)
        }
        val flags = PendingIntent.FLAG_ONE_SHOT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val callback = PendingIntent.getBroadcast(
            context,
            requestIds.getAndIncrement(),
            callbackIntent,
            flags
        )

        val commandIntent = Intent(ACTION_RUN_COMMAND).setClassName(
            TERMUX_PACKAGE,
            RUN_COMMAND_SERVICE
        ).apply {
            putExtra(EXTRA_COMMAND_PATH, TERMUX_NODE)
            putExtra(
                EXTRA_ARGUMENTS,
                arrayOf(INVENTORY_SCRIPT, section.wireName, safeOffset.toString(), safeLimit.toString())
            )
            putExtra(EXTRA_WORKDIR, TERMUX_HOME)
            putExtra(EXTRA_BACKGROUND, true)
            putExtra(EXTRA_COMMAND_LABEL, "AntiGem shared Termux inventory")
            putExtra(
                EXTRA_COMMAND_DESCRIPTION,
                "Read-only inventory of installed packages, executable commands and model metadata."
            )
            putExtra(EXTRA_PENDING_INTENT, callback)
        }

        try {
            context.startService(commandIntent)
            return withTimeout(RESULT_TIMEOUT_MS) { deferred.await() }
        } finally {
            pending.remove(requestId)
            callback.cancel()
        }
    }

    internal fun deliver(requestId: String, result: SharedTermuxCommandResult) {
        pending.remove(requestId)?.complete(result)
    }

    internal fun deliverFailure(requestId: String, message: String) {
        pending.remove(requestId)?.complete(
            SharedTermuxCommandResult(
                stdout = "",
                stderr = message,
                exitCode = -1,
                termuxError = message,
                truncated = false
            )
        )
    }

    internal fun parseResult(intent: Intent): SharedTermuxCommandResult {
        val bundle = intent.getBundleExtra(RESULT_BUNDLE)
            ?: return SharedTermuxCommandResult("", "", -1, "Termux returned no result bundle.", false)
        val stdout = bundle.getString(RESULT_STDOUT).orEmpty()
        val stderr = bundle.getString(RESULT_STDERR).orEmpty()
        val stdoutOriginal = bundle.getString(RESULT_STDOUT_ORIGINAL_LENGTH)?.toIntOrNull()
        val stderrOriginal = bundle.getString(RESULT_STDERR_ORIGINAL_LENGTH)?.toIntOrNull()
        val errCode = bundle.getInt(RESULT_ERR, Activity.RESULT_OK)
        val errorMessage = bundle.getString(RESULT_ERRMSG)
            ?.takeIf { it.isNotBlank() }
            ?: if (errCode != Activity.RESULT_OK) "Termux rejected or could not start the requested inventory command." else null
        return SharedTermuxCommandResult(
            stdout = stdout,
            stderr = stderr,
            exitCode = bundle.getInt(RESULT_EXIT_CODE, -1),
            termuxError = errorMessage,
            truncated = (stdoutOriginal != null && stdoutOriginal > stdout.length) ||
                (stderrOriginal != null && stderrOriginal > stderr.length)
        )
    }

    internal const val ACTION_RESULT = "ai.antigem.action.SHARED_TERMUX_RESULT"
    internal const val RESULT_REQUEST_ID_EXTRA = REQUEST_ID_EXTRA
}
