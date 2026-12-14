package com.example.notificationreader

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.app.NotificationManager
import android.content.ComponentName
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.example.notificationreader.debug.DebugLogEntry
import com.example.notificationreader.debug.DebugLogStore
import com.example.notificationreader.history.ApplicationHistorySummary
import com.example.notificationreader.history.NotificationHistoryRecord
import com.example.notificationreader.history.NotificationHistoryRepository
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private val preferences by lazy { NotificationSpeechPrefs(this) }
    private lateinit var scrollView: ScrollView
    private var selectedRecordId: Long? = null
    private var listSize = PAGE_SIZE
    private var listScroll = 0
    private lateinit var repository: NotificationHistoryRepository
    private lateinit var statusView: TextView
    private lateinit var sectionTitleView: TextView
    private lateinit var contentLayout: LinearLayout
    private lateinit var recentButton: Button
    private lateinit var appsButton: Button
    private lateinit var settingsButton: Button
    private var currentSection = Section.RECENT
    private var selectedPackageName: String? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val dateTimeFormat by lazy {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale("pl", "PL"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = NotificationHistoryRepository.getInstance(applicationContext)
        tts = TextToSpeech(applicationContext, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 24)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val titleView = TextView(this).apply {
            text = "Czytnik powiadomień"
            textSize = 26f
            setTextColor(getColor(android.R.color.black))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        if (resources.configuration.screenHeightDp >= 520 && resources.configuration.fontScale <= 1.3f) {
            root.addView(titleView, fullWidthParams())
        }

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 18)
        }
        recentButton = navigationButton("Ostatnie") { showRecent() }
        appsButton = navigationButton("Aplikacje") { showApplications() }
        settingsButton = navigationButton("Ustawienia") { showSettings() }
        navigation.addView(recentButton, weightedParams())
        navigation.addView(appsButton, weightedParams())
        navigation.addView(settingsButton, weightedParams())
        root.addView(navigation, fullWidthParams())

        sectionTitleView = TextView(this).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            textSize = 22f
            setTextColor(getColor(android.R.color.black))
            setPadding(0, 0, 0, 12)
        }


        scrollView = ScrollView(this).apply {
            isFillViewport = false
        }
        contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(sectionTitleView, fullWidthParams())
            addView(contentLayout, fullWidthParams())
        }
        scrollView.addView(body, fullWidthParams())
        root.addView(scrollView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        setContentView(root)
        savedInstanceState?.let {
            currentSection = Section.valueOf(it.getString("section") ?: Section.RECENT.name)
            selectedPackageName = it.getString("package")
            selectedRecordId = it.getLong("record").takeIf { id -> id > 0 }
            listSize = it.getInt("size", PAGE_SIZE)
            listScroll = it.getInt("scroll")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("section", currentSection.name)
        outState.putString("package", selectedPackageName)
        outState.putLong("record", selectedRecordId ?: 0)
        outState.putInt("size", listSize)
        outState.putInt("scroll", if (selectedRecordId == null) scrollView.scrollY else listScroll)
    }

    override fun onPause() {
        if (selectedRecordId == null) listScroll = scrollView.scrollY
        super.onPause()
    }

    @Deprecated("Compatibility with Android 8 and later")
    override fun onBackPressed() {
        when {
            selectedRecordId != null -> returnToList()
            currentSection == Section.APPLICATION_DETAILS -> showApplications()
            currentSection == Section.DIAGNOSTIC_LOGS -> showSettings()
            currentSection != Section.RECENT -> showRecent()
            else -> super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        val record = selectedRecordId?.let { repository.byId(it) }
        if (record != null) showRecordDetails(record) else returnToList()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val polishStatus = tts?.setLanguage(Locale("pl", "PL"))
            ttsReady = polishStatus != null && polishStatus >= TextToSpeech.LANG_AVAILABLE
        } else {
            ttsReady = false
        }
    }

    override fun onDestroy() {
        tts?.stop()
        pauseButton?.removeCallbacks(refreshPause)
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    private fun clearContent() {
        pauseButton?.removeCallbacks(refreshPause)
        pauseButton = null
        contentLayout.removeAllViews()
    }

    private fun showRecent() {
        currentSection = Section.RECENT
        selectedPackageName = null
        sectionTitleView.text = "Ostatnie"
        updateNavigationState()
        clearContent()

        if (!isNotificationAccessEnabled()) {
            addDetailField("Dostęp wyłączony", "Aby odbierać nowe powiadomienia, zezwól na dostęp w Androidzie. Czytnik zapisze lokalnie do tysiąca powiadomień. Odczyt możesz zmienić w ustawieniach.")
            addAccessButton()
        }
        addPauseControl()
        addActionButton("Odśwież", "Odśwież ostatnie powiadomienia") { showRecent() }
        val records = repository.newest(listSize + 1)
        if (records.isEmpty()) {
            addEmptyHistoryMessage()
            return
        }
        showPage(records)
    }

    private val refreshPause = Runnable { pauseButton?.let { updatePauseControl(it) } }
    private var pauseButton: Button? = null

    private fun addPauseControl() {
        val button = Button(this).apply {
            textSize = 18f
            minHeight = dp(56)
            isAllCaps = false
        }
        contentLayout.addView(button, fullWidthParams())
        pauseButton = button
        updatePauseControl(button)
    }

    private fun updatePauseControl(button: Button) {
        button.removeCallbacks(refreshPause)
        val rules = preferences.rules()
        val remaining = rules.pausedUntilMillis - System.currentTimeMillis()
        if (!rules.enabled || remaining > 0) {
            button.text = if (!rules.enabled) {
                "Włącz automatyczny odczyt"
            } else {
                val until = android.text.format.DateFormat.getTimeFormat(this).format(Date(rules.pausedUntilMillis))
                "Pauza do $until. Wznów teraz"
            }
            button.setOnClickListener {
                preferences.set(NotificationSpeechPrefs.ENABLED, true)
                updatePauseControl(button)
            }
            if (remaining > 0) button.postDelayed(refreshPause, remaining)
            return
        }

        button.text = "Wstrzymaj odczyt"
        button.setOnClickListener {
            val durations = intArrayOf(15, 30, 60, 120)
            AlertDialog.Builder(this)
                .setTitle("Wstrzymaj automatyczny odczyt")
                .setItems(arrayOf("15 minut", "30 minut", "Godzina", "Dwie godziny")) { _, index ->
                    preferences.pauseFor(durations[index])
                    updatePauseControl(button)
                }
                .setNegativeButton("Anuluj", null)
                .show()
        }
    }

    private fun showApplications() {
        currentSection = Section.APPLICATIONS
        selectedPackageName = null
        sectionTitleView.text = "Aplikacje"
        updateNavigationState()
        clearContent()

        val summaries = repository.applicationSummaries()
        if (summaries.isEmpty()) {
            addEmptyHistoryMessage()
            return
        }
        summaries.forEach { summary -> addApplicationRow(summary) }
    }

    private fun showApplicationDetails(packageName: String, applicationName: String) {
        currentSection = Section.APPLICATION_DETAILS
        selectedPackageName = packageName
        sectionTitleView.text = applicationName
        updateNavigationState()
        clearContent()

        addAppSwitch(packageName, applicationName)
        addActionButton("Wróć do aplikacji", "Wróć do listy aplikacji") { showApplications() }
        addActionButton(
            "Usuń historię tej aplikacji",
            "Usuń historię aplikacji $applicationName"
        ) {
            confirm(
                title = "Usunąć historię tej aplikacji?",
                message = "Zostaną usunięte zapisane powiadomienia aplikacji $applicationName."
            ) {
                repository.deleteByPackage(packageName)
                showApplications()
            }
        }

        val records = repository.byPackage(packageName, listSize + 1)
        if (records.isEmpty()) {
            addEmptyHistoryMessage()
            return
        }
        showPage(records)
    }

    private fun showSettings() {
        currentSection = Section.SETTINGS
        selectedPackageName = null
        sectionTitleView.text = "Ustawienia"
        updateNavigationState()
        clearContent()

        statusView = TextView(this).apply {
            textSize = 18f
            setTextColor(getColor(android.R.color.black))
            setPadding(0, 8, 0, 20)
        }
        contentLayout.addView(statusView, fullWidthParams())
        updateNotificationAccessStatus()

        addAccessButton()
        val rules = preferences.rules()
        addSwitch("Automatyczny odczyt", rules.enabled) { preferences.set(NotificationSpeechPrefs.ENABLED, it) }
        addSwitch("Czytaj tylko nazwę aplikacji", rules.appNameOnly) {
            preferences.set(NotificationSpeechPrefs.APP_NAME_ONLY, it)
        }
        addSwitch("Tylko wiadomości i e-maile", rules.messagesOnly) {
            preferences.set(NotificationSpeechPrefs.MESSAGES_ONLY, it)
        }
        addSwitch("Pomijaj podsumowania grup", rules.skipSummaries) {
            preferences.set(NotificationSpeechPrefs.SKIP_SUMMARIES, it)
        }
        addDetailField("Filtry", "Dotyczą automatycznego odczytu. Historia nadal zawiera treść. W sekcji Aplikacje możesz wyciszyć wybrane źródła.")
        addActionButton("Próba głosu", "Odtwórz test polskiego głosu") {
            readAloud("Czytnik powiadomień. Próba głosu.")
        }
        if (rules.mutedPackages.isNotEmpty()) {
            addDetailField("Wyciszone aplikacje", "Włącz odczyt, aby usunąć aplikację z listy wyciszonych.")
            rules.mutedPackages.sorted().forEach { pkg ->
                addAppSwitch(pkg, com.example.notificationreader.history.ApplicationNameResolver.resolve(this, pkg))
            }
        }
        addActionButton("Logi diagnostyczne", "Pokaż logi diagnostyczne") { showDiagnosticLogs() }

        addActionButton("Usuń całą historię", "Usuń całą historię powiadomień") {
            confirm(
                title = "Usunąć całą historię?",
                message = "Zostaną usunięte wszystkie zapisane powiadomienia."
            ) {
                repository.clear()
                DebugLogStore.clear()
                showSettings()
            }
        }
    }

    private fun addAccessButton() {
        addActionButton("Dostęp do powiadomień", "Otwórz ustawienia dostępu do powiadomień") {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(this, "Otwórz dostęp do powiadomień w ustawieniach Androida", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun addSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
        contentLayout.addView(Switch(this).apply {
            text = label
            textSize = 20f
            minHeight = dp(56)
            isChecked = checked
            setOnCheckedChangeListener { _, value -> change(value) }
        }, fullWidthParams())
    }

    private fun addAppSwitch(pkg: String, name: String) {
        addSwitch("Zezwalaj na odczyt z aplikacji $name", pkg !in preferences.rules().mutedPackages) {
            preferences.setMuted(pkg, !it)
        }
    }

    private fun showDiagnosticLogs() {
        currentSection = Section.DIAGNOSTIC_LOGS
        selectedPackageName = null
        sectionTitleView.text = "Logi diagnostyczne"
        updateNavigationState()
        clearContent()

        addActionButton("Wróć do ustawień", "Wróć do ustawień") { showSettings() }
        addSwitch("Zbieraj logi zawierające treść powiadomień do zakończenia procesu", DebugLogStore.enabled) {
            DebugLogStore.enabled = it
            showDiagnosticLogs()
        }
        if (!DebugLogStore.enabled) return
        addActionButton("Odśwież logi", "Odśwież logi") { showDiagnosticLogs() }
        addActionButton("Kopiuj logi", "Kopiuj wszystkie logi diagnostyczne") {
            confirm("Skopiować logi?", "Do schowka mogą trafić prywatne wiadomości i kody.") { copyDiagnosticLogs() }
        }

        val logs = DebugLogStore.all()
        if (logs.isEmpty()) {
            val empty = TextView(this).apply {
                textSize = 20f
                setTextColor(getColor(android.R.color.black))
                setPadding(0, 24, 0, 24)
                text = "Brak logów diagnostycznych"
            }
            contentLayout.addView(empty, fullWidthParams())
            return
        }

        logs.forEach { entry -> addDebugLogEntry(entry) }
    }

    private fun showPage(records: List<NotificationHistoryRecord>) {
        records.take(listSize).forEach { addRecordRow(it) }
        if (records.size > listSize) {
            addActionButton("Pokaż starsze", "Pokaż kolejne starsze powiadomienia") {
                listScroll = scrollView.scrollY
                listSize += PAGE_SIZE
                returnToList()
            }
        }
    }

    private fun returnToList() {
        val scroll = listScroll
        selectedRecordId = null
        refreshCurrentSection()
        scrollView.post { scrollView.scrollTo(0, scroll) }
    }

    private fun addRecordRow(record: NotificationHistoryRecord) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12, 0, 16)
            minimumHeight = dp(72)
        }

        val summary = TextView(this).apply {
            textSize = 19f
            setTextColor(getColor(android.R.color.black))
            text = buildRecordSummary(record)
            contentDescription = buildRecordSummary(record)
        }
        container.addView(summary, fullWidthParams())

        val openButton = Button(this).apply {
            text = "Szczegóły"
            textSize = 18f
            minHeight = dp(56)
            isAllCaps = false
            contentDescription = "Pokaż szczegóły powiadomienia z aplikacji ${record.applicationName}"
            setOnClickListener {
                listScroll = scrollView.scrollY
                showRecordDetails(record)
            }
        }
        container.addView(openButton, fullWidthParams())
        addDivider(container)
        contentLayout.addView(container, fullWidthParams())
    }

    private fun showRecordDetails(record: NotificationHistoryRecord) {
        clearContent()
        selectedRecordId = record.id
        scrollView.scrollTo(0, 0)
        sectionTitleView.text = "Szczegóły powiadomienia"

        addActionButton("Wróć", "Wróć do poprzedniej listy") { returnToList() }
        addActionButton("Odczytaj", "Odczytaj pełną treść zapisanego powiadomienia") { speakRecord(record) }
        addActionButton("Zatrzymaj", "Zatrzymaj ręczny odczyt") { tts?.stop() }
        addAppSwitch(record.packageName, record.applicationName)
        addDetailField("Aplikacja", record.applicationName)
        addDetailField("Pakiet", record.packageName)
        addDetailField("Klucz powiadomienia", record.notificationKey)
        addDetailField("Data powiadomienia", formatTime(record.postedAt))
        addDetailField("Data zapisu", formatTime(record.savedAt))
        addDetailField("Tytuł", record.title)
        addDetailField("Tekst", record.text)
        addDetailField("Tekst rozszerzony", record.expandedText)
        addDetailField("Podtekst", record.subText)
        addDetailField("Zawiera obraz lub dużą ikonę", if (record.hasImageOrLargeIcon) "Tak" else "Nie")
        if (DebugLogStore.enabled) addDebugLogs(record)
        addActionButton("Usuń", "Usuń wybrane zapisane powiadomienie") {
            confirm(
                title = "Usunąć powiadomienie?",
                message = "Zostanie usunięty tylko ten zapis historii."
            ) {
                repository.delete(record.id)
                returnToList()
            }
        }
    }

    private fun addApplicationRow(summary: ApplicationHistorySummary) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12, 0, 16)
            minimumHeight = dp(72)
        }
        val text = TextView(this).apply {
            textSize = 19f
            setTextColor(getColor(android.R.color.black))
            this.text = "${summary.applicationName}\nLiczba zapisanych powiadomień: ${summary.notificationCount}"
        }
        row.addView(text, fullWidthParams())
        val button = Button(this).apply {
            this.text = "Pokaż powiadomienia"
            textSize = 18f
            minHeight = dp(56)
            isAllCaps = false
            contentDescription = "Pokaż powiadomienia aplikacji ${summary.applicationName}"
            setOnClickListener { showApplicationDetails(summary.packageName, summary.applicationName) }
        }
        row.addView(button, fullWidthParams())
        addDivider(row)
        contentLayout.addView(row, fullWidthParams())
    }

    private fun addDetailField(label: String, value: String) {
        val textValue = value.ifEmpty { "Brak" }
        val view = TextView(this).apply {
            textSize = 18f
            setTextColor(getColor(android.R.color.black))
            setPadding(0, 8, 0, 8)
            text = "$label: $textValue"
        }
        contentLayout.addView(view, fullWidthParams())
    }

    private fun addDebugLogs(record: NotificationHistoryRecord) {
        val title = TextView(this).apply {
            textSize = 20f
            setTextColor(getColor(android.R.color.black))
            setPadding(0, 20, 0, 8)
            text = "Debug logi"
        }
        contentLayout.addView(title, fullWidthParams())

        val logs = DebugLogStore.forNotification(record.notificationKey)
        if (logs.isEmpty()) {
            val empty = TextView(this).apply {
                textSize = 16f
                setTextColor(getColor(android.R.color.black))
                setPadding(0, 4, 0, 8)
                text = "Brak logów debug"
            }
            contentLayout.addView(empty, fullWidthParams())
            return
        }

        logs.forEach { entry -> addDebugLogEntry(entry) }
    }

    private fun addDebugLogEntry(entry: DebugLogEntry) {
        val view = TextView(this).apply {
            textSize = 16f
            setTextColor(getColor(android.R.color.black))
            setPadding(0, 4, 0, 4)
            text = "${formatTime(entry.timestamp)} | ${entry.stage} | ${entry.message}"
        }
        contentLayout.addView(view, fullWidthParams())
    }

    private fun addActionButton(label: String, description: String, action: () -> Unit) {
        val button = Button(this).apply {
            text = label
            textSize = 18f
            minHeight = dp(56)
            isAllCaps = false
            contentDescription = description
            setOnClickListener { action() }
        }
        contentLayout.addView(button, fullWidthParams())
    }

    private fun addEmptyHistoryMessage() {
        val emptyView = TextView(this).apply {
            text = "Brak zapisanych powiadomień"
            textSize = 20f
            setTextColor(getColor(android.R.color.black))
            setPadding(0, 24, 0, 24)
        }
        contentLayout.addView(emptyView, fullWidthParams())
    }

    private fun addDivider(parent: LinearLayout) {
        parent.addView(View(this).apply {
            setBackgroundColor(getColor(android.R.color.darker_gray))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun buildRecordSummary(record: NotificationHistoryRecord): String {
        val pieces = mutableListOf(record.applicationName, formatTime(record.postedAt))
        if (record.title.isNotEmpty()) pieces.add(record.title)
        val preview = firstNonEmpty(record.text, record.expandedText, record.subText)
        if (preview.isNotEmpty()) pieces.add(preview)
        return pieces.joinToString("\n")
    }

    private fun speakRecord(record: NotificationHistoryRecord) {
        val message = listOf(
            record.applicationName,
            record.title,
            record.text,
            record.expandedText,
            record.subText
        ).filter { it.isNotEmpty() }.distinct().joinToString(". ")
            .ifEmpty { "Brak tekstu do odczytania" }

        readAloud(message)
    }

    private fun readAloud(message: String) {
        if (!ttsReady) {
            Toast.makeText(this, "Głos nie jest gotowy. Sprawdź polski głos w ustawieniach syntezy mowy.", Toast.LENGTH_LONG).show()
            return
        }
        message.chunked(TextToSpeech.getMaxSpeechInputLength()).forEachIndexed { index, part ->
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (tts?.speak(part, mode, null, "manual-$index") != TextToSpeech.SUCCESS) {
                Toast.makeText(this, "Nie udało się odczytać tekstu", Toast.LENGTH_LONG).show()
                return
            }
        }
    }

    private fun refreshCurrentSection() {
        when (currentSection) {
            Section.RECENT -> showRecent()
            Section.APPLICATIONS -> showApplications()
            Section.APPLICATION_DETAILS -> {
                val packageName = selectedPackageName
                val summary = repository.applicationSummaries().firstOrNull { it.packageName == packageName }
                if (packageName != null && summary != null) {
                    showApplicationDetails(packageName, summary.applicationName)
                } else {
                    showApplications()
                }
            }
            Section.SETTINGS -> showSettings()
            Section.DIAGNOSTIC_LOGS -> showDiagnosticLogs()
        }
    }

    private fun updateNotificationAccessStatus() {
        if (!::statusView.isInitialized) return
        statusView.text = if (isNotificationAccessEnabled()) {
            "Status: dostęp do powiadomień włączony"
        } else {
            "Status: włącz dostęp do powiadomień w ustawieniach Androida"
        }
    }

    private fun updateNavigationState() {
        selectedRecordId = null
        scrollView.scrollTo(0, 0)
        recentButton.isSelected = currentSection == Section.RECENT
        appsButton.isSelected = currentSection == Section.APPLICATIONS || currentSection == Section.APPLICATION_DETAILS
        settingsButton.isSelected = currentSection == Section.SETTINGS
    }

    private fun copyDiagnosticLogs() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Logi diagnostyczne", diagnosticLogsText()))
        Toast.makeText(this, "Skopiowano logi", Toast.LENGTH_SHORT).show()
    }

    private fun diagnosticLogsText(): String {
        val header = listOf(
            "App version: ${BuildConfig.VERSION_NAME}",
            "Build type: ${BuildConfig.BUILD_TYPE}",
            "Current time: ${formatTime(System.currentTimeMillis())}"
        )
        val logs = DebugLogStore.all().map { entry ->
            "${formatTime(entry.timestamp)} | ${entry.stage} | ${entry.message}"
        }
        return (header + logs).joinToString("\n")
    }

    private fun confirm(title: String, message: String, onConfirmed: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Usuń") { _, _ -> onConfirmed() }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun navigationButton(label: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 18f
            minHeight = dp(56)
            isAllCaps = false
            contentDescription = "Sekcja $label"
            setOnClickListener {
                listSize = PAGE_SIZE
                action()
            }
        }
    }

    private fun isNotificationAccessEnabled(): Boolean {
        val service = ComponentName(this, ReaderNotificationListenerService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            return getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(service)
        }
        return Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == service }
    }

    private companion object {
        const val PAGE_SIZE = 30
    }

    private fun formatTime(timeMillis: Long): String {
        return dateTimeFormat.format(Date(timeMillis))
    }

    private fun firstNonEmpty(vararg values: String): String {
        return values.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    private fun fullWidthParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun weightedParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private enum class Section {
        RECENT,
        APPLICATIONS,
        APPLICATION_DETAILS,
        SETTINGS,
        DIAGNOSTIC_LOGS
    }
}
