package com.atoncode.app.core.shell

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import java.io.File

/**
 * Handles `<packageName>.api` broadcasts sent by [AtonApiBridge]'s shell script.
 *
 * The answer is written to the file named in the `out` extra, because a
 * broadcast is fire-and-forget and the guest script is the one that decides when
 * to stop waiting. Every handler swallows its own failure: a bridge that crashes
 * the app is worse than one that reports "no response".
 *
 * Components must be registered in the manifest with the matching action and
 * `android:exported="true"` (see AndroidManifest.xml), otherwise `am broadcast`
 * cannot reach this class.
 */
class AtonApiReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val method = intent.getStringExtra("method") ?: return
        val outPath = intent.getStringExtra("out") ?: return

        val value = runCatching { dispatch(context, method, intent) }.getOrElse { "" }
        writeAnswer(outPath, value)
    }

    private fun dispatch(context: Context, method: String, intent: Intent): String = when (method) {
        "Toast" -> {
            val text = intent.getStringExtra("text").orEmpty()
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            "ok"
        }
        "Vibrate" -> {
            val ms = intent.getStringExtra("duration")?.toLongOrNull() ?: 100L
            vibrate(context, ms)
            "ok"
        }
        "ClipboardGet" -> clipboard(context)?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        "ClipboardSet" -> {
            val text = intent.getStringExtra("text").orEmpty()
            clipboard(context)?.setPrimaryClip(ClipData.newPlainText("aton", text))
            "ok"
        }
        "BatteryStatus" -> battery(context)
        else -> ""
    }

    private fun clipboard(context: Context): ClipboardManager? =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    @Suppress("DEPRECATION")
    private fun vibrate(context: Context, ms: Long) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            vibrator.vibrate(ms)
        }
    }

    private fun battery(context: Context): String {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val charging = manager?.isCharging ?: false
        return """{"percentage":$level,"plugged":$charging,"status":"$level"}"""
    }

    private fun writeAnswer(outPath: String, value: String) {
        runCatching {
            val file = File(outPath)
            file.parentFile?.mkdirs()
            file.writeText(value, Charsets.UTF_8)
        }.onFailure {
            // Best effort: the guest script times out and reports failure.
            android.util.Log.w(TAG, "Could not write bridge answer to $outPath", it)
        }
    }

    private companion object {
        const val TAG = "AtonApiReceiver"
    }
}
