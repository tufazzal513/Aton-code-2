package com.atoncode.app.core.termux

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

/**
 * Non-exported receiver targeted via explicit mutable PendingIntent for Termux RunCommandService results.
 */
class TermuxResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_EXECUTION_ID) ?: return
        val deferred = pendingResults.remove(id) ?: return

        val bundle = intent.getBundleExtra("result") ?: intent.extras
        val stdout = bundle?.getString("stdout")
        val stderr = bundle?.getString("stderr")
        val exitCode = if (bundle != null && bundle.containsKey("exitCode")) {
            bundle.getInt("exitCode", 0)
        } else {
            null
        }
        val internalErr = bundle?.getInt("err", 0) ?: 0
        val errmsg = bundle?.getString("errmsg")

        deferred.complete(
            TermuxOutputProcessor.parseResultBundleData(
                stdout = stdout,
                stderr = stderr,
                exitCode = exitCode,
                internalErr = internalErr,
                errmsg = errmsg
            )
        )
    }

    companion object {
        const val EXTRA_EXECUTION_ID = "com.atoncode.app.termux.EXECUTION_ID"
        private val pendingResults = ConcurrentHashMap<String, CompletableDeferred<TermuxRunResult>>()

        fun registerPending(executionId: String): CompletableDeferred<TermuxRunResult> {
            val deferred = CompletableDeferred<TermuxRunResult>()
            pendingResults[executionId] = deferred
            return deferred
        }

        fun removePending(executionId: String) {
            pendingResults.remove(executionId)
        }
    }
}
