package com.atoncode.app.core.termux

import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

/**
 * Non-exported service targeted via explicit mutable PendingIntent.getService(...)
 * for Termux RunCommandService result delivery.
 */
class TermuxResultService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handleResultIntent(intent)
        stopSelfResult(startId)
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_EXECUTION_ID = "com.atoncode.app.termux.EXECUTION_ID"
        const val ACTION_RESULT_PREFIX = "com.atoncode.app.termux.ACTION_RESULT_"

        private val pendingResults = ConcurrentHashMap<String, CompletableDeferred<TermuxRunResult>>()
        private val callbackReceivedIds = ConcurrentHashMap.newKeySet<String>()

        fun registerPending(executionId: String): CompletableDeferred<TermuxRunResult> {
            callbackReceivedIds.remove(executionId)
            val deferred = CompletableDeferred<TermuxRunResult>()
            pendingResults[executionId] = deferred
            return deferred
        }

        fun removePending(executionId: String) {
            pendingResults.remove(executionId)
            callbackReceivedIds.remove(executionId)
        }

        fun wasCallbackReceived(executionId: String): Boolean =
            callbackReceivedIds.contains(executionId)

        internal fun resolveExecutionId(intent: Intent?): String? {
            if (intent == null) return null
            intent.getStringExtra(EXTRA_EXECUTION_ID)?.takeIf { it.isNotBlank() }?.let { return it }
            intent.action?.takeIf { it.startsWith(ACTION_RESULT_PREFIX) }?.let { actionStr ->
                val id = actionStr.removePrefix(ACTION_RESULT_PREFIX)
                if (id.isNotBlank()) return id
            }
            intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() }?.let { return it }
            return null
        }

        @Suppress("DEPRECATION")
        internal fun handleResultIntent(intent: Intent?): Boolean {
            val id = resolveExecutionId(intent) ?: return false
            callbackReceivedIds.add(id)
            val deferred = pendingResults.remove(id) ?: return false

            val bundle = intent?.getBundleExtra("result") ?: intent?.extras
            val stdout = bundle?.getString("stdout")
            val stderr = bundle?.getString("stderr")
            val exitCode = if (bundle != null && bundle.containsKey("exitCode")) {
                val raw = bundle.get("exitCode")
                (raw as? Number)?.toInt()
                    ?: (raw as? String)?.trim()?.toIntOrNull()
                    ?: bundle.getInt("exitCode", 0)
            } else {
                null
            }
            val internalErr = if (bundle != null && bundle.containsKey("err")) {
                val raw = bundle.get("err")
                (raw as? Number)?.toInt()
                    ?: (raw as? String)?.trim()?.toIntOrNull()
                    ?: bundle.getInt("err", 0)
            } else {
                0
            }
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
            return true
        }
    }
}
