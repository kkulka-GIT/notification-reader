package com.example.notificationreader

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build

internal data class PairedAudio(val name: String, val address: String, val headset: Boolean)

internal class ReaderAudio(private val context: Context) {
    val manager: AudioManager = context.getSystemService(AudioManager::class.java)
    val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .apply {
            if (Build.VERSION.SDK_INT >= 29) setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE)
        }.build()

    fun permissionGranted(): Boolean = Build.VERSION.SDK_INT < 31 ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    // Read already paired devices only. Never scan, connect or change the system's route.
    @SuppressLint("MissingPermission")
    fun paired(): List<PairedAudio> {
        if (!permissionGranted()) return emptyList()
        return try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            adapter?.bondedDevices.orEmpty().mapNotNull { device ->
                val address = device.address.uppercase()
                if (!ListeningPolicy.validAddress(address)) return@mapNotNull null
                val deviceClass = device.bluetoothClass?.deviceClass
                val headset = deviceClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
                    deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES
                PairedAudio(device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth", address, headset)
            }.sortedBy { it.name.lowercase() }
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private fun bluetooth(device: AudioDeviceInfo) = when (device.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID -> true
        else -> false
    }

    private fun address(device: AudioDeviceInfo) =
        if (Build.VERSION.SDK_INT >= 28 && bluetooth(device)) device.address.uppercase() else ""

    private fun speaker(device: AudioDeviceInfo) = device.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
        (Build.VERSION.SDK_INT >= 30 && device.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE)

    /** This is a preflight only. Private audio must pass the live AudioTrack check as well. */
    fun predicted(): List<Output> = try {
        val ports = if (Build.VERSION.SDK_INT >= 33) {
            manager.getAudioDevicesForAttributes(attributes)
        } else {
            val all = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            // Older versions cannot predict a route. Only try a unique BT endpoint.
            all.filter(::bluetooth).ifEmpty { all.filter(::speaker) }
        }
        ports.map { device ->
            val bt = bluetooth(device)
            val id = address(device)
            val paired = if (bt) paired().firstOrNull { it.address == id } else null
            val headset = paired != null && when (device.type) {
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> paired.headset
            }
            Output(device.id, if (paired != null) id else "", bt, headset, speaker(device))
        }
    } catch (_: RuntimeException) {
        emptyList()
    }

    /** Preserve the original pairing check; verify port, address and exclusivity on every write. */
    fun actual(track: AudioTrack, expected: Output): List<Output> {
        if (expected.bluetooth && !permissionGranted()) return emptyList()
        val ports = if (Build.VERSION.SDK_INT >= 36) track.routedDevices
            else listOfNotNull(track.routedDevice)
        return ports.map { port ->
            Output(port.id, address(port), bluetooth(port), expected.headset, speaker(port))
        }
    }

    // Only Android's activity metadata is inspected. No microphone permission or audio data.
    fun conversation(playing: Boolean = false): Boolean {
        return try {
            if (manager.mode != AudioManager.MODE_NORMAL) return true
            if (manager.activeRecordingConfigurations.any {
                    Build.VERSION.SDK_INT < 29 || !it.isClientSilenced
                }) return true
            val playback = manager.activePlaybackConfigurations.map { it.audioAttributes }
            if (playback.any { it.usage == AudioAttributes.USAGE_VOICE_COMMUNICATION ||
                    it.usage == AudioAttributes.USAGE_ASSISTANT }) return true
            // Exclude the reader's own media player. Never try to take over TalkBack.
            val speech = playback.count { it.usage == AudioAttributes.USAGE_MEDIA &&
                it.contentType == AudioAttributes.CONTENT_TYPE_SPEECH }
            speech > (if (playing) 1 else 0)
        } catch (_: RuntimeException) {
            true
        }
    }
}
