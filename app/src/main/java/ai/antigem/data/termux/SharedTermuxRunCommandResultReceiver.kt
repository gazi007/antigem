package ai.antigem.data.termux

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Receives one-shot results delivered through Termux's explicit PendingIntent callback. */
class SharedTermuxRunCommandResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val requestId = intent.getStringExtra(SharedTermuxRunCommandClient.RESULT_REQUEST_ID_EXTRA)
            ?: return
        val result = runCatching {
            SharedTermuxRunCommandClient.parseResult(intent)
        }.getOrElse { error ->
            SharedTermuxRunCommandClient.deliverFailure(
                requestId,
                error.message ?: "Could not parse the Termux inventory result."
            )
            return
        }
        SharedTermuxRunCommandClient.deliver(requestId, result)
    }
}
