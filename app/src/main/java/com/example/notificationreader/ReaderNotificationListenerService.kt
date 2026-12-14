package com.example.notificationreader

import android.content.SharedPreferences
import android.service.notification.NotificationListenerService
import com.example.notificationreader.message.MessageNotificationDetector
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import com.example.notificationreader.debug.DebugLogStore
import com.example.notificationreader.decision.NotificationDecision
import com.example.notificationreader.decision.NotificationDecisionCoordinator
import com.example.notificationreader.decision.NotificationDecisionLogFormatter
import com.example.notificationreader.decision.NotificationSpeechSelection
import com.example.notificationreader.history.NotificationHistoryExtractor
import com.example.notificationreader.history.NotificationHistoryInterpretation
import com.example.notificationreader.history.NotificationHistoryInterpretationAction
import com.example.notificationreader.history.NotificationHistoryInterpreter
import com.example.notificationreader.history.NotificationHistoryRepository
import com.example.notificationreader.history.RawNotificationEvent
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
        DebugLogStore.add(sbn.key, "RECEIVED", receivedMessage(sbn))

        val rawEvent = NotificationHistoryExtractor.rawEventFromStatusBarNotification(applicationContext, sbn)
        if (rawEvent == null) {
            DebugLogStore.add(sbn.key, "SKIPPED", "Raw notification event could not be extracted")
            return
        }

        DebugLogStore.add(sbn.key, "EXTRACTED", rawEventMessage(rawEvent))
        val interpretation = historyInterpreter.interpret(rawEvent)
        if (interpretation.action != NotificationHistoryInterpretationAction.SKIPPED) {
            DebugLogStore.add(sbn.key, interpretation.action.name, interpretationMessage(interpretation, rawEvent))
        }
        when (interpretation.action) {
            NotificationHistoryInterpretationAction.IGNORE -> {
                DebugLogStore.add(sbn.key, "SKIPPED", skippedInterpretationMessage(interpretation, rawEvent))
            }
            NotificationHistoryInterpretationAction.SKIPPED -> {
                DebugLogStore.add(sbn.key, "SKIPPED", skippedInterpretationMessage(interpretation, rawEvent))
            }
            NotificationHistoryInterpretationAction.CREATE,
            NotificationHistoryInterpretationAction.UPDATE -> {
                if (interpretation.shouldWriteHistory) {
                    historyRepository.saveAsync(requireNotNull(interpretation.record))
                }
            }
        }

        if (!interpretation.shouldSpeak) {
            logDecision(sbn.key, rawEvent, decisionCoordinator.decide(rawEvent, interpretation))
            return
        }
        val rules = preferences.rules()
        val isMessage = MessageNotificationDetector.isMessageCandidate(sbn) || NotificationAnnouncementMapper.isEmail(sbn)
        if (!rules.allows(rawEvent.packageName, rawEvent.isGroupSummary, isMessage)) {
            logDecision(
                sbn.key,
                rawEvent,
                decisionCoordinator.decide(
                    event = rawEvent,
                    historyInterpretation = interpretation,
                    speechPrefsEnabled = false
                )
            )
            return
        }
        val speechFingerprint = NotificationSpeechFingerprint.fromStatusBarNotification(sbn)
        val speechDuplicateDecision = speechDuplicatePolicy.evaluate(sbn.key, speechFingerprint)
        when (speechDuplicateDecision) {
            NotificationSpeechDuplicateDecision.Allow -> Unit
            NotificationSpeechDuplicateDecision.DuplicateNotificationKey -> {
                logDecision(sbn.key, rawEvent, decisionCoordinator.decide(rawEvent, interpretation, speechDuplicateDecision))
                DebugLogStore.add(
                    sbn.key,
                    "SKIPPED",
                    "Duplicate speech notification key | notificationKey=${sbn.key} | speechFingerprint=" + speechFingerprint
                )
                return
            }
            NotificationSpeechDuplicateDecision.DuplicateFingerprintWithinWindow -> {
                logDecision(sbn.key, rawEvent, decisionCoordinator.decide(rawEvent, interpretation, speechDuplicateDecision))
                DebugLogStore.add(
                    sbn.key,
                    "SKIPPED",
                    "Duplicate speech fingerprint within 5 seconds | notificationKey=${sbn.key} | speechFingerprint=" + speechFingerprint
                )
                return
            }
        }

        val messageSpeechResult = if (rules.appNameOnly) null else MessageNotificationSpeechPath.resultFor(sbn)
        val speechSelection = if (rules.appNameOnly) {
            NotificationSpeechSelection(text = rawEvent.applicationName, templateId = "APP_NAME_ONLY")
        } else if (messageSpeechResult != null) {
            NotificationSpeechSelection(
                text = messageSpeechResult.text,
                templateId = "MESSAGE_" + messageSpeechResult.variant.name
            )
        } else {
            NotificationSpeechSelection(
                text = NotificationAnnouncementMapper.messageFor(sbn, rawEvent.applicationName),
                templateId = "ANNOUNCEMENT_FALLBACK"
            )
        }
        logDecision(
            sbn.key,
            rawEvent,
            decisionCoordinator.decide(rawEvent, interpretation, speechDuplicateDecision, speechSelection)
        )
        DebugLogStore.add(
            sbn.key,
            "SPOKEN",
            speechSelection.text + " | notificationKey=${sbn.key} | speechFingerprint=" + speechFingerprint
        )
        speak(speechSelection.text)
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

    private fun logDecision(
        notificationKey: String,
        event: RawNotificationEvent,
        decision: NotificationDecision
    ) {
        NotificationDecisionLogFormatter.diagnosticEntries(event, decision).forEach { entry ->
            DebugLogStore.add(notificationKey, entry.stage, entry.message)
        }
    }

    private fun interpretationMessage(
        interpretation: NotificationHistoryInterpretation,
        event: RawNotificationEvent
    ): String {
        return "action=" + interpretation.action.name + " | reason=" + interpretation.reason +
            " | explanation=" + interpretation.explanation + " | " +
            "notificationKey=" + event.notificationKey + " | packageName=" + event.packageName +
            " | category=" + event.category + historyDuplicateMessage(interpretation)
    }

    private fun skippedInterpretationMessage(
        interpretation: NotificationHistoryInterpretation,
        event: RawNotificationEvent
    ): String {
        return "action=" + interpretation.action.name + " | reason=" + interpretation.reason +
            " | explanation=" + interpretation.explanation + " | " +
            "notificationKey=" + event.notificationKey + " | packageName=" + event.packageName +
            " | category=" + event.category + historyDuplicateMessage(interpretation)
    }

    private fun historyDuplicateMessage(interpretation: NotificationHistoryInterpretation): String {
        val fingerprintHash = interpretation.historyFingerprintHash ?: return ""
        val ageMillis = interpretation.matchingRecordAgeMillis
        return " | historyFingerprintHash=$fingerprintHash" +
            if (ageMillis != null) " | matchingRecordAgeMillis=$ageMillis" else ""
    }

    private fun receivedMessage(sbn: StatusBarNotification): String {
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        return "${sbn.packageName} | $title | $text"
    }

    private fun rawEventMessage(event: RawNotificationEvent): String {
        return "${event.packageName} | ${event.title} | ${event.text} | category=${event.category} | " +
            "id=${event.notificationId} | tag=${event.tag} | groupKey=${event.groupKey} | " +
            "isGroupSummary=${event.isGroupSummary} | hasImageOrLargeIcon=${event.hasImageOrLargeIcon}"
    }

    companion object {
        private const val MAX_PENDING_MESSAGES = 8
    }
}
