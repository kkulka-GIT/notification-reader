package com.example.notificationreader

import android.content.SharedPreferences
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Separate switch so resuming never clears a timer, quiet hours or the Bluetooth guard. */
class ReaderMuteTile : TileService() {
    private val prefs by lazy { NotificationSpeechPrefs(this) }
    private val change = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onStartListening() {
        super.onStartListening()
        prefs.register(change)
        refresh()
    }

    override fun onStopListening() {
        prefs.unregister(change)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked && prefs.listening.muted) {
            unlockAndRun { setMute(false) }
        } else {
            setMute(!prefs.listening.muted)
        }
    }

    private fun setMute(mute: Boolean) {
        prefs.set(NotificationSpeechPrefs.QUICK_MUTE, mute)
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val muted = prefs.listening.muted
        tile.label = "Wycisz czytnik"
        tile.state = if (muted) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val status = if (muted) "Wyciszony" else "Według ustawień"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = status
        tile.contentDescription = if (muted) "Czytnik wyciszony. Cofnij wyciszenie" else "Wycisz czytnik"
        tile.updateTile()
    }
}
