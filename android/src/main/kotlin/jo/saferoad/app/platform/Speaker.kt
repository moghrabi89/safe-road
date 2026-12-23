package jo.saferoad.app.platform

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Arabic voice from the phone's own text to speech engine. */
class Speaker(context: Context) {
    private var ready = false
    private var engine: TextToSpeech? = null

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            val tts = engine
            if (status == TextToSpeech.SUCCESS && tts != null) {
                ready = tts.setLanguage(Locale("ar")) >= TextToSpeech.LANG_AVAILABLE
                tts.setSpeechRate(0.9f) // slightly slower reads as calmer
            }
        }
    }

    fun speak(text: String) {
        if (ready) engine?.speak(text, TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
    }

    fun shutdown() {
        engine?.shutdown()
        engine = null
    }
}
