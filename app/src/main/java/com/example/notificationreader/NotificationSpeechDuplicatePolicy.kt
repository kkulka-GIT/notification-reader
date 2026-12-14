package com.example.notificationreader

import android.app.Notification
import android.service.notification.StatusBarNotification
import com.example.notificationreader.history.NotificationTextNormalizer

data class NotificationSpeechFingerprint(
    val packageName: String,
    val title: String,
    val text: String,
    val expandedText: String,
    val subText: String
) {
    override fun toString(): String {
        return listOf(packageName, title, text, expandedText, subText).joinToString("|")
    }

    companion object {
        fun fromStatusBarNotification(sbn: StatusBarNotification): NotificationSpeechFingerprint {
            val extras = sbn.notification?.extras
            return NotificationSpeechFingerprint(
                packageName = NotificationTextNormalizer.normalize(sbn.packageName),
                title = NotificationTextNormalizer.normalize(extras?.getCharSequence(Notification.EXTRA_TITLE)),
                text = NotificationTextNormalizer.normalize(extras?.getCharSequence(Notification.EXTRA_TEXT)),
                expandedText = NotificationTextNormalizer.normalize(
                    extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                        ?: extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)
                ),
                subText = NotificationTextNormalizer.normalize(extras?.getCharSequence(Notification.EXTRA_SUB_TEXT))
            )
        }
    }
}

sealed class NotificationSpeechDuplicateDecision {
    object Allow : NotificationSpeechDuplicateDecision()
    object DuplicateNotificationKey : NotificationSpeechDuplicateDecision()
    object DuplicateFingerprintWithinWindow : NotificationSpeechDuplicateDecision()
}

class NotificationSpeechDuplicatePolicy(
    private val maxRecentNotificationKeys: Int = 32,
    private val duplicateFingerprintWindowMillis: Long = DEFAULT_DUPLICATE_FINGERPRINT_WINDOW_MILLIS
) {
    private val recent = LinkedHashMap<NotificationSpeechFingerprint, Pair<String, Long>>()

    @Synchronized
    fun evaluate(
        notificationKey: String,
        speechFingerprint: NotificationSpeechFingerprint,
        nowMillis: Long = System.currentTimeMillis()
    ): NotificationSpeechDuplicateDecision {
        // Messengers reuse the same notification key for successive messages.
        recent.entries.removeAll { nowMillis - it.value.second !in 0..duplicateFingerprintWindowMillis }
        val previous = recent[speechFingerprint]
        if (previous != null) {
            return if (previous.first == notificationKey) {
                NotificationSpeechDuplicateDecision.DuplicateNotificationKey
            } else {
                NotificationSpeechDuplicateDecision.DuplicateFingerprintWithinWindow
            }
        }
        recent[speechFingerprint] = notificationKey to nowMillis
        if (recent.size > maxRecentNotificationKeys) recent.remove(recent.keys.first())
        return NotificationSpeechDuplicateDecision.Allow
    }

    companion object {
        const val DEFAULT_DUPLICATE_FINGERPRINT_WINDOW_MILLIS = 5_000L
    }
}
