package com.example.notificationreader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.app.Application
import android.os.Build
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.atomic.AtomicInteger

/** Main-thread clients share one engine. All rendering, audio events and playback are serialized. */
internal class ReaderSpeech private constructor(private val context: Application) {
    private val thread = HandlerThread("ReaderSpeech").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val prefs = NotificationSpeechPrefs(context)
    private val audio = ReaderAudio(context)
    private val queue = SpeechQueue()
    private val revision = AtomicInteger()
    private var owners = 0
    private var activeRevision = 0
    private var ready: Boolean? = null
    private var active: Announcement? = null
    private var parts = emptyList<String>().iterator()
    private val player = GuardedPlayer(audio, worker, ::allowed, ::played)
    private val renderer = SpeechRenderer(context, worker, ::initialized, ::rendered)
    val playing get() = player.playing

    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> stop() }
    private val becomingNoisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) outputLost()
        }
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (removed.any { it.isSink }) outputLost()
        }
    }

    init {
        prefs.register(settingsChanged)
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(becomingNoisy, filter, null, worker, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(becomingNoisy, filter, null, worker)
        }
        audio.manager.registerAudioDeviceCallback(devices, worker)
        worker.post { renderer.initialize() }
    }

    private fun initialized(success: Boolean) {
        ready = success
        if (!success) {
            if (active?.manual == true) hint("Sprawdź polski głos w ustawieniach syntezy mowy.")
            interrupt()
        } else next()
    }

    fun announce(text: String, applicationName: String) = submit(text, applicationName)
    fun read(text: String) = submit(text, null)

    private fun submit(text: String, application: String?) {
        val token = revision.get()
        worker.post {
            if (revision.get() != token) return@post
            val manual = application == null
            val policy = prefs.listening
            val conversation = policy.pauseOnConversation && audio.conversation(player.playing)
            val predicted = if (policy.destination == Destination.SYSTEM) emptyList() else audio.predicted()
            val item = policy.plan(text, application, predicted, conversation)
            if (item == null || ready == false) {
                if (manual) hint(when {
                    policy.muted -> "Czytnik jest wyciszony."
                    conversation -> "Pauza podczas rozmowy lub nagrywania."
                    item == null -> "Brak potwierdzonego wyjścia. Sprawdź słuchawkę w Opcjach."
                    else -> "Sprawdź polski głos w ustawieniach syntezy mowy."
                })
                return@post
            }
            if (manual) interrupt()
            queue.offer(item)
            if (active == null) next()
        }
    }

    private fun next() {
        if (ready != true || active != null) return
        val item = queue.next() ?: return
        active = item
        activeRevision = revision.get()
        parts = speechParts(item.text).iterator()
        renderPart()
    }

    private fun allowed(): Boolean {
        val item = active ?: return false
        if (revision.get() != activeRevision) return false
        val policy = prefs.listening
        if (policy.blocked(policy.pauseOnConversation && audio.conversation(player.playing))) return false
        if (item.manual) return true
        val rules = prefs.rules()
        return rules.enabled && !rules.quietHours.active() && rules.pausedUntilMillis <= System.currentTimeMillis()
    }

    private fun renderPart() {
        val item = active ?: return
        if (!allowed() || (item.output != null && !item.matches(audio.predicted()))) return interrupt()
        renderer.render(parts.next(), SpeechRates.multiplier(prefs.ratePercent))
    }

    private fun rendered(pcm: Pcm?) {
        val item = active ?: return
        if (pcm == null || !allowed() || (item.output != null && !item.matches(audio.predicted()))) {
            played(false)
        } else {
            player.play(item, pcm)
        }
    }

    private fun played(success: Boolean) {
        if (!success) {
            if (active?.manual == true) hint("Odczyt zatrzymany. Sprawdź słuchawkę i syntezę mowy.")
            interrupt()
        } else if (parts.hasNext()) {
            renderPart()
        } else {
            active = null
            next()
        }
    }

    fun stop() {
        revision.incrementAndGet()
        worker.post { interrupt() }
    }

    private fun outputLost() {
        // Also invalidate work submitted before the event but not yet handled.
        revision.incrementAndGet()
        interrupt()
    }

    fun stopManual() {
        worker.post { if (active?.manual == true) interrupt() }
    }

    private fun interrupt() {
        active = null
        parts = emptyList<String>().iterator()
        queue.clear()
        player.stop()
        renderer.cancel()
    }

    private fun hint(message: String) {
        main.post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }

    fun release() {
        if (--owners > 0) return
        instance = null
        prefs.unregister(settingsChanged)
        audio.manager.unregisterAudioDeviceCallback(devices)
        context.unregisterReceiver(becomingNoisy)
        revision.incrementAndGet()
        worker.post {
            interrupt()
            renderer.shutdown()
            thread.quit()
        }
    }

    companion object {
        private var instance: ReaderSpeech? = null
        fun acquire(context: Context): ReaderSpeech {
            val speech = instance ?: ReaderSpeech(context.applicationContext as Application).also { instance = it }
            speech.owners++
            return speech
        }
    }
}

/** Keep synthesis latency and memory bounded without breaking a surrogate pair. */
internal fun speechParts(message: String): Sequence<String> = sequence {
    var start = 0
    while (start < message.length) {
        var end = minOf(start + 320, message.length)
        if (end < message.length) {
            val boundary = message.lastIndexOf(' ', end - 1)
            if (boundary > start + 160) end = boundary + 1
            if (message[end - 1].isHighSurrogate()) end--
        }
        yield(message.substring(start, end))
        start = end
    }
}
