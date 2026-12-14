package com.example.notificationreader

import android.content.Context
import android.content.SharedPreferences

class NotificationSpeechPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("notification_speech", Context.MODE_PRIVATE)

    val ratePercent get() = prefs.getInt("rate", 100)
    val quietHours get() = QuietHours(
        prefs.getInt("quiet_start", 1320),
        prefs.getInt("quiet_end", 420),
        prefs.getBoolean("quiet_enabled", false)
    )

    fun setRate(percent: Int) {
        require(percent in SpeechRates.choices)
        prefs.edit().putInt("rate", percent).apply()
    }

    fun setQuietHours(hours: QuietHours) {
        prefs.edit().putInt("quiet_start", hours.start).putInt("quiet_end", hours.end)
            .putBoolean("quiet_enabled", hours.enabled).apply()
    }

    fun rules() = SpeechRules(
        quietHours = quietHours,
        pausedUntilMillis = prefs.getLong(PAUSED_UNTIL, 0),
        enabled = prefs.getBoolean(ENABLED, true),
        mutedPackages = prefs.getStringSet(MUTED, emptySet()).orEmpty(),
        messagesOnly = prefs.getBoolean(MESSAGES_ONLY, false),
        skipSummaries = prefs.getBoolean(SKIP_SUMMARIES, true),
        appNameOnly = prefs.getBoolean(APP_NAME_ONLY, false)
    )

    fun set(key: String, enabled: Boolean) {
        val edit = prefs.edit().putBoolean(key, enabled)
        if (key == ENABLED) edit.remove(PAUSED_UNTIL)
        edit.apply()
    }

    fun pauseFor(minutes: Int) {
        prefs.edit().putLong(PAUSED_UNTIL, System.currentTimeMillis() + minutes * 60_000L).apply()
    }

    fun setMuted(packageName: String, muted: Boolean) {
        val packages = rules().mutedPackages
        prefs.edit().putStringSet(MUTED, if (muted) packages + packageName else packages - packageName).apply()
    }

    fun register(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregister(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    companion object {
        const val ENABLED = "speaking_enabled"
        const val MESSAGES_ONLY = "messages_only"
        const val SKIP_SUMMARIES = "skip_summaries"
        const val APP_NAME_ONLY = "app_name_only"
        private const val PAUSED_UNTIL = "paused_until"
        private const val MUTED = "muted_packages"
    }
}
