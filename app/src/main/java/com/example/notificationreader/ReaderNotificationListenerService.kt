package com.example.notificationreader

import android.service.notification.NotificationListenerService
import com.example.notificationreader.message.MessageNotificationDetector
import android.service.notification.StatusBarNotification
import com.example.notificationreader.decision.NotificationDecisionCoordinator
import com.example.notificationreader.decision.NotificationSpeechSelection
import com.example.notificationreader.history.NotificationHistoryExtractor
import com.example.notificationreader.history.NotificationHistoryInterpreter
import com.example.notificationreader.history.NotificationHistoryRepository
import com.example.notificationreader.message.MessageNotificationSpeechPath

class ReaderNotificationListenerService : NotificationListenerService() {
    private lateinit var speech: ReaderSpeech
    private val speechDuplicatePolicy = NotificationSpeechDuplicatePolicy()
    private val historyInterpreter = NotificationHistoryInterpreter()
    private val decisionCoordinator = NotificationDecisionCoordinator()
    private lateinit var historyRepository: NotificationHistoryRepository

    private lateinit var preferences: NotificationSpeechPrefs

    override fun onCreate() {
        super.onCreate()
        preferences = NotificationSpeechPrefs(this)
        historyRepository = NotificationHistoryRepository.getInstance(applicationContext)
        speech = ReaderSpeech.acquire(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val event = NotificationHistoryExtractor.rawEventFromStatusBarNotification(applicationContext, sbn) ?: return
        val interpretation = historyInterpreter.interpret(event)
        if (interpretation.shouldWriteHistory) {
            historyRepository.saveAsync(requireNotNull(interpretation.record))
        }
        if (!interpretation.shouldSpeak) return

        val rules = preferences.rules()
        val isMessage = MessageNotificationDetector.isMessageCandidate(sbn) || NotificationAnnouncementMapper.isEmail(sbn)
        if (!rules.allows(event.packageName, event.isGroupSummary, isMessage)) return

        val fingerprint = NotificationSpeechFingerprint.fromStatusBarNotification(sbn)
        val duplicate = speechDuplicatePolicy.evaluate(sbn.key, fingerprint)
        if (duplicate != NotificationSpeechDuplicateDecision.Allow) return

        val messageSpeechResult = if (rules.appNameOnly) null else MessageNotificationSpeechPath.resultFor(sbn)
        val speechSelection = if (rules.appNameOnly) {
            NotificationSpeechSelection(text = event.applicationName, templateId = "APP_NAME_ONLY")
        } else if (messageSpeechResult != null) {
            NotificationSpeechSelection(
                text = messageSpeechResult.text,
                templateId = "MESSAGE_" + messageSpeechResult.variant.name
            )
        } else {
            NotificationSpeechSelection(
                text = NotificationAnnouncementMapper.messageFor(sbn, event.applicationName),
                templateId = "ANNOUNCEMENT_FALLBACK"
            )
        }
        val decision = decisionCoordinator.decide(event, interpretation, duplicate, speechSelection)
        decision.finalSpeechText?.let { speech.announce(it, event.applicationName) }
    }

    override fun onListenerDisconnected() {
        speech.stop()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        speech.stop()
        speech.release()
        super.onDestroy()
    }
}
