package io.github.chrisvobi.audroid.driver

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService

private const val SAMPLE_RATE = 16_000

// Why: 10 ms of 16 kHz mono 16-bit PCM; returning almost no audio keeps TalkBack's speech queue fast.
private val SILENCE = ByteArray(320)

internal class SpeechService : TextToSpeechService() {

    @Volatile
    private var language = arrayOf("eng", "USA", "")

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?) =
        TextToSpeech.LANG_COUNTRY_AVAILABLE

    override fun onGetLanguage(): Array<String> = language

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        language = arrayOf(lang.orEmpty().ifEmpty { "eng" }, country.orEmpty(), variant.orEmpty())
        return TextToSpeech.LANG_COUNTRY_AVAILABLE
    }

    override fun onStop() {
        Driver.journal.record("speech-stop")
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        Driver.journal.record(
            "speech",
            mapOf(
                "text" to request.charSequenceText?.toString(),
                "utteranceId" to request.params?.getString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID),
                "callerUid" to request.callerUid,
            ),
        )
        callback.start(SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 1)
        callback.audioAvailable(SILENCE, 0, SILENCE.size)
        callback.done()
    }
}
