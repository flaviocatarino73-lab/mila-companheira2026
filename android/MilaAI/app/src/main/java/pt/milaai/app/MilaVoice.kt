package pt.milaai.app

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Local speech output. Android TTS does not expose a universal sensual voice,
 * so the intimate profile uses supported prosody controls and expressive pacing.
 */
class MilaVoice(
    context: Context,
    private val onReady: (Boolean) -> Unit
) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var languageTag = "pt-PT"
    private var selectedLocaleAvailable = false

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            ready = false
            onReady(false)
            return
        }
        ready = true
        selectedLocaleAvailable = applyLanguage()
        onReady(selectedLocaleAvailable)
    }

    fun setLanguage(tag: String) {
        languageTag = if (tag == "pt-BR") "pt-BR" else "pt-PT"
        if (ready) {
            selectedLocaleAvailable = applyLanguage()
            onReady(selectedLocaleAvailable)
        }
    }

    private fun applyLanguage(): Boolean {
        val locale = Locale.forLanguageTag(languageTag)
        val result = tts.setLanguage(locale)
        return result != TextToSpeech.LANG_MISSING_DATA &&
            result != TextToSpeech.LANG_NOT_SUPPORTED &&
            result >= 0
    }

    fun speak(text: String, intimate: Boolean = false) {
        if (!ready || !selectedLocaleAvailable || text.isBlank()) return
        // Keep the intimate delivery subtle and within the installed engine's capabilities.
        tts.setSpeechRate(if (intimate) 0.82f else 0.91f)
        tts.setPitch(if (intimate) 0.94f else 1.04f)
        val spoken = if (intimate) addExpressivePauses(text) else text
        tts.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "mila-voice")
    }

    private fun addExpressivePauses(text: String): String =
        text.replace("…", "… ")
            .replace("!", "! ")
            .replace("?", "? ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun stop() { if (ready) tts.stop() }

    fun close() {
        tts.stop()
        tts.shutdown()
        ready = false
    }
}
