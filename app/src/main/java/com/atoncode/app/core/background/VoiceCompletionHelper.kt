package com.atoncode.app.core.background

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Lightweight Android TextToSpeech helper for voice task completion alerts and settings preview.
 */
object VoiceCompletionHelper {

    const val COMPLETION_PHRASE = "Your task is completed, sir."

    @Volatile
    private var activeTts: TextToSpeech? = null

    fun speakCompletionPhrase(
        context: Context,
        phrase: String = COMPLETION_PHRASE,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        runCatching {
            activeTts?.stop()
            activeTts?.shutdown()
            var instance: TextToSpeech? = null
            instance = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    runCatching {
                        instance?.language = Locale.US
                        instance?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "aton_voice_completion")
                    }
                    onResult?.invoke(true)
                } else {
                    onResult?.invoke(false)
                }
            }
            activeTts = instance
        }.onFailure {
            onResult?.invoke(false)
        }
    }

    fun shutdown() {
        runCatching {
            activeTts?.stop()
            activeTts?.shutdown()
            activeTts = null
        }
    }
}
