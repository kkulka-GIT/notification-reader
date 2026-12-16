package com.example.notificationreader

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

/** Render one bounded block to PCM. Never let the TTS service choose or play an output. */
internal class SpeechRenderer(
    private val context: Context,
    private val worker: Handler,
    private val ready: (Boolean) -> Unit,
    private val result: (Pcm?) -> Unit
) : UtteranceProgressListener() {
    private var engine: TextToSpeech? = null
    private var sequence = 0L
    private var id: String? = null
    private var format: Pcm? = null
    private var data = ByteArrayOutputStream()
    private val timeout = Runnable { cancel(); result(null) }

    fun initialize() {
        engine = TextToSpeech(context) { status ->
            worker.post {
                val tts = engine ?: return@post
                ready(status == TextToSpeech.SUCCESS &&
                    tts.setLanguage(Locale.forLanguageTag("pl-PL")) >= TextToSpeech.LANG_AVAILABLE &&
                    tts.setOnUtteranceProgressListener(this) == TextToSpeech.SUCCESS)
            }
        }
    }

    fun render(text: String, rate: Float) {
        val token = (++sequence).toString()
        id = token
        // Android opens the descriptor synchronously. Unlink the private temporary file
        // immediately; only the byte callbacks below are used, never a public media file.
        val ok = runCatching {
            val tts = checkNotNull(engine)
            check(tts.setSpeechRate(rate) == TextToSpeech.SUCCESS)
            val temp = File.createTempFile("reader-", ".wav", context.cacheDir)
            try {
                tts.synthesizeToFile(text, Bundle(), temp, token) == TextToSpeech.SUCCESS
            } finally {
                temp.delete()
            }
        }.getOrDefault(false)
        if (ok) worker.postDelayed(timeout, 30_000) else finish(null)
    }

    private fun accept(token: String?, process: () -> Unit) {
        worker.post { if (id != null && id == token) process() }
    }

    override fun onStart(utteranceId: String?) = Unit
    override fun onBeginSynthesis(utteranceId: String?, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) =
        accept(utteranceId) { format = Pcm(sampleRateInHz, audioFormat, channelCount, ByteArray(0)) }

    override fun onAudioAvailable(utteranceId: String?, audio: ByteArray) = accept(utteranceId) {
        if (data.size() + audio.size > 16 * 1024 * 1024) {
            cancel()
            result(null)
        } else data.write(audio)
    }

    override fun onDone(utteranceId: String?) = accept(utteranceId) {
        finish(format?.copy(bytes = data.toByteArray()))
    }

    @Deprecated("Compatibility callback")
    override fun onError(utteranceId: String?) = accept(utteranceId) { finish(null) }
    override fun onError(utteranceId: String?, errorCode: Int) = accept(utteranceId) { finish(null) }
    override fun onStop(utteranceId: String?, interrupted: Boolean) = accept(utteranceId) { finish(null) }

    private fun finish(audio: Pcm?) {
        reset()
        result(audio)
    }

    private fun reset() {
        worker.removeCallbacks(timeout)
        id = null
        format = null
        data = ByteArrayOutputStream()
    }

    fun cancel() {
        reset()
        engine?.stop()
    }

    fun shutdown() {
        cancel()
        engine?.shutdown()
        engine = null
    }
}
