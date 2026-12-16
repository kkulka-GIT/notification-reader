package com.example.notificationreader

import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.SystemClock

internal data class Pcm(val rate: Int, val encoding: Int, val channels: Int, val bytes: ByteArray)

/** No private samples are written until a playing track has reported the expected route. */
internal class GuardedPlayer(
    private val audio: ReaderAudio,
    private val worker: Handler,
    private val allowed: () -> Boolean,
    private val finished: (Boolean) -> Unit
) {
    @Volatile private var track: AudioTrack? = null
    private var focus: AudioFocusRequest? = null
    private var current: Announcement? = null
    private var pcm: Pcm? = null
    private var bytesPerFrame = 0
    private var position = 0
    private var written = 0
    private var deadline = 0L
    private var warmupUntil = 0L
    private var maxLead = 0
    private var nextCheck = 0L
    private var verified = false
    private lateinit var silence: ByteArray
    val playing get() = track != null

    private val change = AudioRouting.OnRoutingChangedListener { route ->
        val player = track
        if (player != null && route === player && verified && !matches(player)) fail()
    }
    private val tick = Runnable {
        try {
            pump()
        } catch (_: RuntimeException) {
            fail()
        }
    }

    fun play(item: Announcement, clip: Pcm) {
        try {
            start(item, clip)
        } catch (_: RuntimeException) {
            fail()
        }
    }

    private fun start(item: Announcement, clip: Pcm) {
        val frameSize = when (clip.encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> return fail()
        }
        val channelMask = when (clip.channels) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            else -> return fail()
        }
        bytesPerFrame = frameSize * clip.channels
        if (clip.rate !in 4000..192000 || clip.bytes.isEmpty() || clip.bytes.size % bytesPerFrame != 0) return fail()
        val minimum = AudioTrack.getMinBufferSize(clip.rate, channelMask, clip.encoding)
        if (minimum <= 0 || !allowed()) return fail()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(audio.attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ event ->
                if (event < 0 && current === item) fail()
            }, worker).build()
        if (audio.manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return fail()
        focus = request
        current = item
        val player = AudioTrack.Builder().setAudioAttributes(audio.attributes)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(clip.rate)
                .setChannelMask(channelMask).setEncoding(clip.encoding).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minimum, clip.rate / 25 * bytesPerFrame))
            .build()
        track = player
        if (player.state != AudioTrack.STATE_INITIALIZED) return fail()
        pcm = clip
        position = 0
        written = 0
        nextCheck = 0
        verified = item.output == null
        warmupUntil = SystemClock.elapsedRealtime() + 2000
        deadline = warmupUntil + 4000 + clip.bytes.size * 1000L / bytesPerFrame / clip.rate
        // At most 20 ms per write. A route change can invalidate even a connected headset.
        silence = ByteArray(clip.rate / 50 * bytesPerFrame)
        if (frameSize == 1) silence.fill(0x80.toByte())
        val threshold = if (Build.VERSION.SDK_INT >= 31) {
            player.setStartThresholdInFrames(minOf(player.bufferSizeInFrames, clip.rate / 25))
        } else player.bufferSizeInFrames
        maxLead = maxOf(threshold * bytesPerFrame, silence.size * 2)
        player.addOnRoutingChangedListener(change, worker)
        if (!verified) {
            player.setVolume(0f)
            if (!prime(player)) return fail()
        }
        player.play()
        worker.post(tick)
    }

    private fun prime(player: AudioTrack): Boolean {
        val n = player.write(silence, 0, silence.size, AudioTrack.WRITE_NON_BLOCKING)
        if (n < 0) return false
        written += n
        return true
    }

    private fun matches(player: AudioTrack): Boolean {
        val item = current ?: return false
        val output = item.output ?: return true
        return try {
            item.matches(audio.actual(player, output))
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun pump() {
        val player = track ?: return
        val clip = pcm ?: return fail()
        val now = SystemClock.elapsedRealtime()
        if (now > deadline) return fail()
        if (now >= nextCheck) {
            if (!allowed()) return fail()
            nextCheck = now + 100
        }
        if (!verified) {
            if (now > warmupUntil) return fail()
            val item = current ?: return fail()
            val actual = audio.actual(player, requireNotNull(item.output))
            if (actual.isEmpty()) {
                if (!prime(player)) return fail()
                worker.postDelayed(tick, 10)
                return
            }
            if (!item.matches(actual)) return fail()
            verified = true
            player.setVolume(1f)
        }
        if (!matches(player)) return fail()
        val played = player.playbackHeadPosition * bytesPerFrame
        if (position < clip.bytes.size) {
            // Keep the queued private audio short even on devices with large native buffers.
            if (written - played < maxLead) {
                val n = player.write(clip.bytes, position, minOf(clip.bytes.size - position, silence.size),
                    AudioTrack.WRITE_NON_BLOCKING)
                if (n < 0) return fail()
                written += n
                position += n
            }
        } else if (played == 0 && written < maxLead) {
            if (!prime(player)) return fail()
        } else if (played >= written) {
            stop()
            finished(true)
            return
        }
        worker.postDelayed(tick, 10)
    }

    private fun fail() {
        stop()
        finished(false)
    }

    fun stop() {
        worker.removeCallbacks(tick)
        val player = track
        track = null
        pcm?.bytes?.fill(0)
        pcm = null
        current = null
        if (player != null) {
            runCatching { player.setVolume(0f) }
            runCatching { player.pause() }
            runCatching { player.flush() }
            runCatching { player.removeOnRoutingChangedListener(change) }
            runCatching { player.release() }
        }
        focus?.let { runCatching { audio.manager.abandonAudioFocusRequest(it) } }
        focus = null
    }
}
