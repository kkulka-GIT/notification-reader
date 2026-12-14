package com.example.notificationreader

import android.content.SharedPreferences
import android.service.notification.NotificationListenerService
import com.example.notificationreader.message.MessageNotificationDetector
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import com.example.notificationreader.decision.NotificationDecisionCoordinator
import com.example.notificationreader.decision.NotificationSpeechSelection
import com.example.notificationreader.history.NotificationHistoryExtractor
import com.example.notificationreader.history.NotificationHistoryInterpreter
import com.example.notificationreader.history.NotificationHistoryRepository
import com.example.notificationreader.message.MessageNotificationSpeechPath
import java.util.ArrayDeque
import java.util.Locale

class ReaderNotificationListenerService : NotificationListenerService(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val pendingMessages = ArrayDeque<String>()
    private val speechDuplicatePolicy = NotificationSpeechDuplicatePolicy()
    private val historyInterpreter = NotificationHistoryInterpreter()
    private val decisionCoordinator = NotificationDecisionCoordinator()
    private lateinit var historyRepository: NotificationHistoryRepository

    private lateinit var preferences: NotificationSpeechPrefs
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        // Cancel even text already submitted to the engine when privacy or filters change.
        pendingMessages.clear()
        tts?.stop()
    }

    override fun onCreate() {
        super.onCreate()
        preferences = NotificationSpeechPrefs(this)
        preferences.register(preferenceListener)
        historyRepository = NotificationHistoryRepository.getInstance(applicationContext)
        tts = TextToSpeech(applicationContext, this)
    }

    override fun onInit(status: Int) {
        android.os.Handler(mainLooper).post { initializeSpeech(status) }
    }

    private fun initializeSpeech(status: Int) {
        if (tts == null) return
        if (status == TextToSpeech.SUCCESS) {
            val polishStatus = tts?.setLanguage(Locale("pl", "PL"))
            ttsReady = polishStatus != null && polishStatus >= TextToSpeech.LANG_AVAILABLE
            flushPendingMessages()
        } else {
            ttsReady = false
        }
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
        decision.finalSpeechText?.let { speak(it) }
    }

    override fun onDestroy() {
        preferences.unregister(preferenceListener)
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        pendingMessages.clear()
        super.onDestroy()
    }

    private fun speak(message: String) {
        if (!ttsReady) {
            pendingMessages.addLast(message)
            trimPendingMessages()
            return
        }

        if (preferences.quietHours.active()) return
        tts?.setSpeechRate(SpeechRates.multiplier(preferences.ratePercent))
        message.chunked(TextToSpeech.getMaxSpeechInputLength()).forEach { part ->
            tts?.speak(part, TextToSpeech.QUEUE_ADD, null, "notification-${System.nanoTime()}")
        }
    }

    private fun flushPendingMessages() {
        while (ttsReady && pendingMessages.isNotEmpty()) {
            speak(pendingMessages.removeFirst())
        }
    }

    private fun trimPendingMessages() {
        while (pendingMessages.size > MAX_PENDING_MESSAGES) {
            pendingMessages.removeFirst()
        }
    }

    companion object {
        private const val MAX_PENDING_MESSAGES = 8
    }
}
