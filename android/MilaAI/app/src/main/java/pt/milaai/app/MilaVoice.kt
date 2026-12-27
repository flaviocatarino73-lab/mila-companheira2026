package pt.milaai.app

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class MilaVoice(
    context: Context,
    private val onReady: (Boolean) -> Unit
) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var languageTag = "pt-PT"

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            tts.setSpeechRate(0.91f)
            tts.setPitch(1.04f)
            setLanguage(languageTag)
        }
        onReady(ready)
    }

    fun setLanguage(tag: String) {
        languageTag = if (tag == "pt-BR") "pt-BR" else "pt-PT"
        if (!ready) return
        val locale = if (languageTag == "pt-BR") Locale.forLanguageTag("pt-BR") else Locale.forLanguageTag("pt-PT")
        val result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            onReady(false)
        }
    }

    fun speak(text: String) {
        if (ready && text.isNotBlank()) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mila-voice")
        }
    }

    fun stop() { if (ready) tts.stop() }
    fun close() { tts.stop(); tts.shutdown(); ready = false }
}
