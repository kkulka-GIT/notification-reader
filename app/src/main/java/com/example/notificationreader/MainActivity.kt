package com.example.notificationreader

import android.app.*
import android.content.*
import android.os.*
import android.provider.Settings
import android.graphics.drawable.Icon
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.text.TextUtils
import android.view.*
import android.widget.*
import com.example.notificationreader.history.ApplicationNameResolver
import com.example.notificationreader.history.NotificationHistoryRecord
import com.example.notificationreader.history.NotificationHistoryRepository
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private enum class Tab { HISTORY, APPS, SETTINGS }
    private var tab = Tab.HISTORY
    private var pkg: String? = null
    private var appName = ""
    private var selected: Long? = null
    private var query = ""
    private var starredOnly = false
    private var limit = PAGE
    private var listScroll = 0
    private var generation = 0
    private val ui by lazy { ReaderViews(this) }
    private val repository by lazy { NotificationHistoryRepository.getInstance(this) }
    private val prefs by lazy { NotificationSpeechPrefs(this) }
    private lateinit var scroll: ScrollView
    private lateinit var body: LinearLayout
    private lateinit var navigation: LinearLayout
    private lateinit var speech: ReaderSpeech
    private val audio by lazy { ReaderAudio(applicationContext) }
    private var resumeDevicePicker = false
    private val handler = Handler(Looper.getMainLooper())
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refreshAfterSwitch()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refreshAfterSwitch()
    }

    private fun refreshAfterSwitch() {
        if (tab == Tab.HISTORY && selected == null && pkg == null && !isDestroyed) {
            handler.removeCallbacks(updateStatus)
            handler.postDelayed(updateStatus, 350)
        }
    }
    private val clock = DateFormat.getTimeInstance(DateFormat.SHORT, Locale("pl", "PL"))
    private val date = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale("pl", "PL"))

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        state?.let {
            resumeDevicePicker = it.getBoolean("picker")
            tab = Tab.valueOf(it.getString("tab") ?: Tab.HISTORY.name)
            pkg = it.getString("pkg")
            appName = it.getString("name").orEmpty()
            selected = it.getLong("selected").takeIf { id -> id > 0 }
            query = it.getString("query").orEmpty()
            starredOnly = it.getBoolean("starred")
            limit = it.getInt("limit", PAGE)
            listScroll = it.getInt("y")
        }
        with(ui) {
            val root = box()
            scroll = ScrollView(this@MainActivity)
            body = box(padding = 16)
            scroll.addView(body, FrameLayout.LayoutParams(-1, -2))
            root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            navigation = box(horizontal = true, padding = 6).apply { setBackgroundColor(panel) }
            root.addView(navigation, full())
            setContentView(root)
        }
        speech = ReaderSpeech.acquire(this)
    }

    override fun onResume() {
        super.onResume()
        render(if (selected == null) listScroll else 0)
        audio.manager.registerAudioDeviceCallback(devices, handler)
    }

    override fun onPause() {
        audio.manager.unregisterAudioDeviceCallback(devices)
        if (selected == null) listScroll = scroll.scrollY
        handler.removeCallbacks(updateStatus)
        super.onPause()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("picker", resumeDevicePicker)
        out.putString("tab", tab.name)
        out.putString("pkg", pkg)
        out.putString("name", appName)
        out.putLong("selected", selected ?: 0)
        out.putString("query", query)
        out.putBoolean("starred", starredOnly)
        out.putInt("limit", limit)
        out.putInt("y", if (selected == null) scroll.scrollY else listScroll)
    }

    override fun onDestroy() {
        generation++
        handler.removeCallbacksAndMessages(null)
        if (!isChangingConfigurations) speech.stopManual()
        speech.release()
        super.onDestroy()
    }

    @Deprecated("System back for API 26+")
    override fun onBackPressed() {
        when {
            selected != null -> closeDetails()
            query.isNotEmpty() || starredOnly -> filter("", false)
            pkg != null -> open(Tab.APPS)
            tab != Tab.HISTORY -> open(Tab.HISTORY)
            else -> super.onBackPressed()
        }
    }

    private fun open(target: Tab) {
        tab = target
        selected = null
        pkg = null
        filter("", false)
    }

    private fun filter(value: String, starred: Boolean) {
        query = value.trim()
        starredOnly = starred
        limit = PAGE
        render()
    }

    private fun add(view: View, gap: Int = 10) = body.addView(view, ui.full(gap))

    private fun render(y: Int = 0) {
        generation++
        handler.removeCallbacks(updateStatus)
        body.removeAllViews()
        navigation.removeAllViews()
        with(ui) {
            fun item(title: String, icon: Int, target: Tab) {
                navigation.addView(navigation(title, icon, tab == target) { open(target) }, share())
            }
            item("Historia", R.drawable.history, Tab.HISTORY)
            item("Aplikacje", R.drawable.apps, Tab.APPS)
            item("Opcje", R.drawable.settings, Tab.SETTINGS)
        }
        val record = selected?.let { repository.byId(it) }
        if (record != null) {
            details(record)
        } else {
            selected = null
            when {
                tab == Tab.SETTINGS -> settings()
                tab == Tab.APPS && pkg == null -> applications()
                else -> {
                    history(y)
                    return
                }
            }
        }
        restoreScroll(y)
    }

    private fun restoreScroll(y: Int) {
        val token = generation
        scroll.post { if (token == generation) scroll.scrollTo(0, y) }
    }

    private fun header(title: String, symbol: Int, description: String, action: () -> Unit) = with(ui) {
        val row = box(horizontal = true)
        row.addView(heading(title, 28), share())
        val iconButton = ImageButton(this@MainActivity).apply {
            setImageDrawable(icon(symbol, accent))
            contentDescription = description
            touch(this, panel, action)
        }
        row.addView(iconButton, LinearLayout.LayoutParams(dp(52), dp(52)))
        add(row, 0)
    }

    private lateinit var status: TextView
    private lateinit var statusAction: Button
    private lateinit var graphic: LinearLayout
    private val updateStatus: Runnable = Runnable { refreshStatus() }

    private fun statusPanel() = with(ui) {
        val card = box(padding = 18, fill = navy)
        val top = box(horizontal = true)
        val copy = box()
        copy.addView(label("ODCZYT GŁOSOWY", 13, mint, true).apply { letterSpacing = .09f })
        status = label("", 22, color("#FFFFFF"), true)
        copy.addView(status, full(3))
        top.addView(copy, share())
        graphic = box()
        if (!isLarge) top.addView(graphic, LinearLayout.LayoutParams(dp(78), dp(50)))
        card.addView(top, full())
        statusAction = button("", fill = mint, tint = navy) {}
        card.addView(statusAction, full(14))
        add(card, 14)
        refreshStatus()
    }

    private fun refreshStatus(): Unit = with(ui) {
        handler.removeCallbacks(updateStatus)
        val rules = prefs.rules()
        val now = System.currentTimeMillis()
        val paused = rules.pausedUntilMillis > now
        val quiet = rules.quietHours.active()
        val access = hasAccess()
        val policy = prefs.listening
        val setup = policy.destination != Destination.SYSTEM && (!audio.permissionGranted() ||
            (policy.destination == Destination.SELECTED && policy.address.isBlank()))
        val conversation = policy.pauseOnConversation && audio.conversation(speech.playing)
        val predicted = if (policy.destination == Destination.SYSTEM) null else audio.predicted().singleOrNull()
        val waiting = policy.destination != Destination.SYSTEM && predicted?.let(policy::accepts) != true
        val cue = waiting && predicted?.phoneSpeaker == true && policy.outside != OutsideHeadset.SILENT
        val headset = waiting && !cue
        val active = access && rules.enabled && !paused && !quiet && !policy.muted && !conversation && !headset
        val message = when {
            !access -> "Brak dostępu"
            policy.muted -> "Wyciszony"
            !rules.enabled -> "Wyłączony"
            paused -> "Pauza do " + clock.format(Date(rules.pausedUntilMillis))
            quiet -> "Cisza do " + QuietHours.clock(rules.quietHours.end)
            conversation -> "Pauza podczas rozmowy lub nagrywania"
            cue && policy.outside == OutsideHeadset.APP_NAME -> "Głośnik · tylko nazwa aplikacji"
            cue -> "Głośnik · tylko „Nowa wiadomość”"
            setup -> "Skonfiguruj słuchawkę"
            headset -> "Czekam na słuchawkę"
            policy.destination == Destination.SELECTED -> "Słuchawka · " + prefs.headsetName
            rules.appNameOnly -> "Tylko nazwy aplikacji"
            rules.messagesOnly -> "Tylko wiadomości"
            else -> "Włączony"
        }
        if (status.text != message) {
            status.text = message
            graphic.removeAllViews()
            graphic.addView(wave(active), LinearLayout.LayoutParams(-1, -1))
        }
        val title = when {
            !access -> "Nadaj dostęp"
            policy.muted -> "Cofnij wyciszenie"
            !rules.enabled -> "Włącz odczyt"
            paused -> "Zakończ pauzę"
            quiet -> "Godziny ciszy"
            setup || headset -> "Ustawienia słuchawki"
            else -> "Wstrzymaj odczyt"
        }
        statusAction.text = title
        statusAction.contentDescription = title
        val symbol = when {
            !access -> R.drawable.settings
            policy.muted || !rules.enabled || paused -> R.drawable.play
            quiet || setup || headset -> R.drawable.settings
            else -> R.drawable.pause
        }
        statusAction.setCompoundDrawablesRelative(icon(symbol, navy), null, null, null)
        statusAction.setOnClickListener {
            when {
                !access -> explainAccess()
                policy.muted -> {
                    prefs.set(NotificationSpeechPrefs.QUICK_MUTE, false)
                    refreshStatus()
                }
                !rules.enabled || paused -> {
                    prefs.set(NotificationSpeechPrefs.ENABLED, true)
                    refreshStatus()
                }
                quiet || setup || headset -> open(Tab.SETTINGS)
                else -> choosePause()
            }
        }
        val nextMinute = 60_000L - now % 60_000L
        handler.postDelayed(updateStatus, if (paused) minOf(nextMinute, rules.pausedUntilMillis - now) else nextMinute)
        Unit
    }

    private fun choosePause() {
        val durations = intArrayOf(15, 30, 60, 120)
        AlertDialog.Builder(this).setTitle("Wstrzymaj odczyt")
            .setItems(arrayOf("15 minut", "30 minut", "Godzina", "Dwie godziny")) { _, i ->
                prefs.pauseFor(durations[i])
                refreshStatus()
            }.setNegativeButton("Anuluj", null).show()
    }

    private fun history(y: Int) = with(ui) {
        if (pkg == null) {
            header("Czytnik", R.drawable.refresh, "Odśwież historię") { render() }
            statusPanel()
        } else {
            add(button("Aplikacje", R.drawable.back) { open(Tab.APPS) }, 0)
            header(appName, R.drawable.refresh, "Odśwież historię aplikacji") { render() }
            appSwitch(requireNotNull(pkg), appName)
        }
        val bar = box(horizontal = !isLarge)
        val find = button(if (query.isBlank()) "Szukaj" else "Zmień", R.drawable.search) { search() }
        val star = button("Ważne", R.drawable.star, if (starredOnly) soft else panel) {
            filter(query, !starredOnly)
        }.apply { isSelected = starredOnly }
        bar.addView(find, if (isLarge) full() else share())
        bar.addView(star, if (isLarge) full(8) else share(8))
        add(bar, 14)
        if (query.isNotBlank()) add(button("Wyczyść wyszukiwanie „$query”") { filter("", starredOnly) })
        val title = when {
            query.isNotEmpty() -> "Wyniki wyszukiwania"
            starredOnly -> "Ważne"
            else -> "Ostatnie"
        }
        add(heading(title), 20)
        val token = generation
        repository.loadPage(pkg, starredOnly, query, limit + 1) { records ->
            runOnUiThread {
                if (token != generation || isDestroyed) return@runOnUiThread
                if (records.isEmpty()) {
                    val message = when {
                        query.isNotBlank() -> "Spróbuj podać krótszy fragment."
                        starredOnly -> "Otwórz powiadomienie i wybierz „Oznacz jako ważne”."
                        !hasAccess() -> "Nadaj dostęp, aby zapisywać nowe powiadomienia na tym urządzeniu."
                        else -> "Tutaj pojawią się nowe powiadomienia. Użyj przycisku odświeżania u góry."
                    }
                    val empty = box(padding = 18, fill = panel)
                    val icon = when {
                        query.isNotBlank() -> R.drawable.search
                        starredOnly -> R.drawable.star
                        else -> R.drawable.history
                    }
                    val name = when {
                        query.isNotBlank() -> "Nic nie znaleziono"
                        starredOnly -> "Brak ważnych wpisów"
                        else -> "Historia jest pusta"
                    }
                    empty.addView(label(name, 19, ink, true).apply {
                        compoundDrawablePadding = dp(10)
                        setCompoundDrawablesRelative(ui.icon(icon, accent), null, null, null)
                    })
                    empty.addView(label(message, 17, muted), full(10))
                    add(empty)
                }
                records.take(limit).forEach { recordCard(it) }
                if (records.size > limit) add(button("Pokaż starsze") {
                    limit += PAGE
                    render(scroll.scrollY)
                })
                pkg?.let { source ->
                    add(button("Usuń historię tej aplikacji", tint = danger) {
                        confirm("Usunąć powiadomienia z aplikacji $appName, również ważne?") {
                            repository.deleteByPackage(source)
                            open(Tab.APPS)
                        }
                    })
                }
                restoreScroll(y)
            }
        }
    }

    private fun search() {
        val input = EditText(this).apply {
            filters = arrayOf(android.text.InputFilter.LengthFilter(120))
            hint = "Aplikacja, nadawca lub treść"
            setSingleLine()
            setText(query)
            setSelection(text.length)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        val holder = ui.box(padding = 16)
        holder.addView(input, ui.full())
        val dialog = AlertDialog.Builder(this).setTitle("Szukaj w historii").setView(holder)
            .setPositiveButton("Szukaj") { _, _ -> filter(input.text.toString(), starredOnly) }
            .setNegativeButton("Anuluj", null).create()
        input.setOnEditorActionListener { _, action, _ ->
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                true
            } else false
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        input.requestFocus()
    }

    private fun recordCard(record: NotificationHistoryRecord) = with(ui) {
        val card = box(padding = 16)
        val top = box(horizontal = true)
        val stamp = Date(record.postedAt)
        val time = if (android.text.format.DateUtils.isToday(record.postedAt)) clock.format(stamp)
            else date.format(stamp) + "  " + clock.format(stamp)
        val source = label(record.applicationName, 16, accent, true)
        if (record.starred) {
            source.setCompoundDrawablesRelative(icon(R.drawable.star, accent, 18), null, null, null)
            source.compoundDrawablePadding = dp(6)
        }
        top.addView(source, share())
        val stacked = isLarge || time.length > 8
        if (!stacked) top.addView(label(time, 15, muted))
        card.addView(top, full())
        if (stacked) card.addView(label(time, 15, muted))
        if (record.title.isNotBlank()) card.addView(label(record.title, 19, ink, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, full(6))
        val preview = record.body()
        if (preview.isNotEmpty()) card.addView(label(preview, 17, muted).apply {
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }, full(4))
        card.contentDescription = listOfNotNull("Ważne".takeIf { record.starred }, record.applicationName,
            time, record.title, preview.take(180)).filter { it.isNotBlank() }.joinToString(". ")
        for (i in 0 until card.childCount) {
            card.getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        card.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        touch(card, panel) {
            listScroll = scroll.scrollY
            selected = record.id
            render()
        }
        add(card)
    }

    private fun closeDetails() {
        speech.stopManual()
        selected = null
        render(listScroll)
    }

    private fun details(record: NotificationHistoryRecord) = with(ui) {
        add(button("Wróć", R.drawable.back) { closeDetails() }, 0)
        val card = box(padding = 18, fill = panel)
        card.addView(label(record.applicationName, 18, accent, true))
        val stamp = Date(record.postedAt)
        card.addView(label(date.format(stamp) + "  " + clock.format(stamp), 16, muted))
        if (record.title.isNotBlank()) card.addView(heading(record.title, 23), full(12))
        if (record.body().isNotBlank()) card.addView(label(record.body(), 19), full(8))
        add(card)
        val controls = box(horizontal = !isLarge)
        controls.addView(button("Odczytaj", R.drawable.play, soft) {
            read(listOf(record.applicationName, record.title, record.body())
                .distinct().filter { it.isNotBlank() }.joinToString(". "))
        }, if (isLarge) full() else share())
        controls.addView(button("Zatrzymaj") { speech.stopManual() }, if (isLarge) full(8) else share(8))
        add(controls)
        add(toggle("Ważne", record.starred) { repository.setStarred(record.id, it) })
        appSwitch(record.packageName, record.applicationName)
        add(button("Usuń powiadomienie", tint = danger) {
            confirm("Usunąć to powiadomienie z historii?") {
                repository.delete(record.id)
                closeDetails()
            }
        })
    }

    private fun applications() = with(ui) {
        header("Aplikacje", R.drawable.refresh, "Odśwież aplikacje") { render() }
        val summaries = repository.applicationSummaries()
        val mutedSources = prefs.rules().mutedPackages
        val names = summaries.associate { it.packageName to it.applicationName }.toMutableMap()
        mutedSources.filterNot { it in names }.forEach { names[it] = ApplicationNameResolver.resolve(this@MainActivity, it) }
        if (names.isEmpty()) add(label("Po otrzymaniu powiadomienia możesz tu wyciszyć jego źródło.", 17, muted))
        val counts = summaries.associate { it.packageName to it.notificationCount }
        names.forEach { (source, name) ->
            val summary = if (source in mutedSources) "Wyciszona" else "W historii • ${counts[source] ?: 0}"
            val row = box(horizontal = true, padding = 16)
            val copy = box()
            copy.addView(label(name, 19, ink, true))
            copy.addView(label(summary, 16, muted))
            row.addView(copy, share())
            row.addView(ImageView(this@MainActivity).apply { setImageDrawable(icon(R.drawable.next, accent)) })
            copy.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            row.contentDescription = "$name. $summary. Otwórz historię i ustawienia odczytu"
            touch(row, panel) {
                pkg = source
                appName = name
                filter("", false)
            }
            add(row)
        }
    }

    private fun appSwitch(source: String, name: String) {
        add(ui.toggle("Zezwalaj na odczyt z aplikacji $name", source !in prefs.rules().mutedPackages) {
            prefs.setMuted(source, !it)
        })
    }

    private fun settings() = with(ui) {
        add(heading("Opcje", 28), 0)
        val rules = prefs.rules()
        val quiet = rules.quietHours
        listeningSettings()
        add(heading("Głos"), 18)
        add(toggle("Automatyczny odczyt", rules.enabled) { prefs.set(NotificationSpeechPrefs.ENABLED, it) })
        add(button("Tempo mowy  ·  ${prefs.ratePercent}%", R.drawable.voice) { chooseRate() })
        add(button("Próba głosu", R.drawable.play, soft) { read("Czytnik powiadomień. Tak brzmi wybrane tempo mowy.") })
        add(heading("Godziny ciszy"), 20)
        add(toggle("Codzienne godziny ciszy", quiet.enabled) { prefs.setQuietHours(prefs.quietHours.copy(enabled = it)) })
        add(button(quiet.label(), R.drawable.history, description = "Zmień godziny ciszy od ${QuietHours.clock(quiet.start)} do ${QuietHours.clock(quiet.end)}") {
            chooseHours()
        })
        add(label("Po włączeniu ciszy nowe powiadomienia w tym przedziale trafią do historii bez odczytu.", 16, muted))
        add(heading("Co czytać"), 20)
        add(toggle("Tylko nazwę aplikacji", rules.appNameOnly) { prefs.set(NotificationSpeechPrefs.APP_NAME_ONLY, it) })
        add(toggle("Tylko wiadomości i e-maile", rules.messagesOnly) { prefs.set(NotificationSpeechPrefs.MESSAGES_ONLY, it) })
        add(toggle("Pomijaj podsumowania grup", rules.skipSummaries) { prefs.set(NotificationSpeechPrefs.SKIP_SUMMARIES, it) })
        add(heading("Prywatność"), 20)
        add(label("Filtry dotyczą automatycznej mowy. Historia zawiera treść do tysiąca ostatnich powiadomień, również ważnych. Przycisk „Odczytaj” pomija filtry treści, ale respektuje wybór słuchawki, wyciszenie i pauzę na rozmowę.", 16, muted))
        add(button(if (hasAccess()) "Zarządzaj dostępem" else "Nadaj dostęp") { explainAccess() })
        add(button("Usuń całą historię", tint = danger) {
            confirm("Usunąć całą historię, również ważne powiadomienia?") {
                repository.clear()
                toast("Historia usunięta")
            }
        })
    }

    private val destinations = arrayOf("Wybrana słuchawka", "Dowolne słuchawki Bluetooth", "Zawsze, także przez głośnik")
    private val outsideOptions = arrayOf("Cisza", "„Nowa wiadomość”", "Tylko nazwa aplikacji")

    private fun listeningSettings() = with(ui) {
        val policy = prefs.listening
        add(heading("Gdzie czytać"), 16)
        add(button(destinations[policy.destination.ordinal], R.drawable.voice, soft,
            description = "Gdzie czytać. " + destinations[policy.destination.ordinal] + ". Zmień") {
            AlertDialog.Builder(this@MainActivity).setTitle("Gdzie czytać")
                .setSingleChoiceItems(destinations, policy.destination.ordinal) { dialog, index ->
                    dialog.dismiss()
                    val chosen = Destination.entries[index]
                    if (chosen == Destination.SYSTEM) {
                        AlertDialog.Builder(this@MainActivity).setTitle("Zezwolić na głośnik?")
                            .setMessage("Po rozłączeniu słuchawki telefon może przeczytać prywatne wiadomości na głos.")
                            .setPositiveButton("Zezwól") { _, _ ->
                                prefs.setDestination(chosen)
                                render(scroll.scrollY)
                            }.setNegativeButton("Anuluj", null).show()
                    } else {
                        prefs.setDestination(chosen)
                        render(scroll.scrollY)
                        if (chosen == Destination.SELECTED || !audio.permissionGranted()) {
                            requestBluetooth(chosen == Destination.SELECTED)
                        }
                    }
                }.setNegativeButton("Anuluj", null).show()
        })
        if (policy.destination != Destination.SYSTEM) {
            if (policy.destination == Destination.SELECTED) {
                val name = prefs.headsetName
                add(button(if (name.isBlank()) "Wybierz słuchawkę" else "Słuchawka · $name") {
                    requestBluetooth(true)
                })
            } else if (!audio.permissionGranted()) {
                add(button("Zezwól na rozpoznawanie słuchawek") { requestBluetooth(false) })
            }
            val description = when {
                Build.VERSION.SDK_INT < 28 -> "Rozpoznanie urządzenia wymaga Androida 9 lub nowszego."
                !audio.permissionGranted() -> "Do rozpoznania słuchawek potrzebna jest zgoda na dostęp do urządzeń w pobliżu."
                policy.destination == Destination.SELECTED && policy.address.isBlank() ->
                    "Wybierz swoją słuchawkę z listy sparowanych urządzeń. Do tego czasu Czytnik milczy."
                policy.destination == Destination.HEADSETS ->
                    "Odczyt działa na rozpoznanych słuchawkach. Jeśli telefon nie rozpoznaje typu, wybierz konkretną słuchawkę."
                else -> "Pełny odczyt tylko w wybranej słuchawce. Po rozłączeniu odczyt się zatrzyma. Zaległe wiadomości zostaną w historii."
            }
            add(label(description, 16, muted))
            add(button("Bez słuchawki · " + outsideOptions[policy.outside.ordinal]) {
                AlertDialog.Builder(this@MainActivity).setTitle("Na głośniku telefonu")
                    .setSingleChoiceItems(outsideOptions, policy.outside.ordinal) { dialog, index ->
                        prefs.setOutside(OutsideHeadset.entries[index])
                        dialog.dismiss()
                        render(scroll.scrollY)
                    }.setNegativeButton("Anuluj", null).show()
            })
            if (policy.outside != OutsideHeadset.SILENT) {
                add(label("Przez głośnik usłyszysz tylko wybrany komunikat. Nadawca i treść pozostaną w historii.", 16, muted))
            }
        }
        add(heading("Wyciszenie"), 20)
        add(toggle("Wycisz czytnik", policy.muted) { prefs.set(NotificationSpeechPrefs.QUICK_MUTE, it) })
        add(toggle("Wstrzymaj na czas rozmowy", policy.pauseOnConversation) {
            prefs.set(NotificationSpeechPrefs.PAUSE_CONVERSATION, it)
        })
        add(label("Czytnik poczeka, gdy Android zgłosi rozmowę, użycie mikrofonu lub odtwarzanie mowy. Nie nagrywa dźwięku.", 16, muted))
        if (Build.VERSION.SDK_INT >= 33) {
            add(button("Dodaj kafelek „Wycisz czytnik”", R.drawable.pause) { addTile() })
        } else {
            add(label("W edycji szybkich ustawień Androida dodaj kafelek „Wycisz czytnik”.", 16, muted))
        }
    }

    private fun requestBluetooth(picker: Boolean) {
        if (Build.VERSION.SDK_INT >= 31 && !audio.permissionGranted()) {
            resumeDevicePicker = picker
            requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), CONNECT_REQUEST)
        } else if (picker) chooseHeadset()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != CONNECT_REQUEST) return
        val picker = resumeDevicePicker
        resumeDevicePicker = false
        render(scroll.scrollY)
        if (!audio.permissionGranted()) {
            AlertDialog.Builder(this).setTitle("Brak dostępu do Bluetooth")
                .setMessage("Odczyt treści przez Bluetooth pozostanie wyłączony. W ustawieniach aplikacji zezwól na dostęp do urządzeń w pobliżu.")
                .setPositiveButton("Ustawienia") { _, _ ->
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
                }.setNegativeButton("Zamknij", null).show()
        } else if (picker) chooseHeadset()
    }

    private fun chooseHeadset() {
        val paired = audio.paired()
        if (paired.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Brak sparowanych urządzeń")
                .setMessage("Włącz Bluetooth i sparuj słuchawkę z telefonem. Następnie wróć do wyboru słuchawki.")
                .setPositiveButton("Bluetooth") { _, _ ->
                    try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    catch (_: ActivityNotFoundException) { toast("Otwórz ustawienia Bluetooth telefonu.") }
                }.setNegativeButton("Anuluj", null).show()
            return
        }
        val labels = paired.map { entry ->
            if (paired.count { it.name == entry.name } > 1) entry.name + " · " + entry.address.takeLast(5)
            else entry.name
        }
        AlertDialog.Builder(this).setTitle("Wybierz swoją słuchawkę")
            .setSingleChoiceItems(labels.toTypedArray(), paired.indexOfFirst { it.address == prefs.listening.address }) { dialog, index ->
                val choice = paired[index]
                prefs.selectHeadset(choice.address, labels[index])
                dialog.dismiss()
                render(scroll.scrollY)
            }.setNegativeButton("Anuluj", null).show()
    }

    private fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(this, ReaderMuteTile::class.java), "Wycisz czytnik",
                Icon.createWithResource(this, R.drawable.voice), mainExecutor
            ) { result ->
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> toast("Dodano kafelek")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> toast("Kafelek jest już dodany")
                    else -> toast("Kafelek można dodać w edycji szybkich ustawień.")
                }
            }
        } catch (_: RuntimeException) {
            toast("Dodaj kafelek w edycji szybkich ustawień Androida.")
        }
    }

    private fun chooseRate() {
        val options = SpeechRates.choices
        AlertDialog.Builder(this).setTitle("Tempo mowy")
            .setSingleChoiceItems(options.map { "$it%" }.toTypedArray(), options.indexOf(prefs.ratePercent)) { dialog, index ->
                prefs.setRate(options[index])
                dialog.dismiss()
                render(scroll.scrollY)
                read("Tak brzmi wybrane tempo mowy.")
            }.setNegativeButton("Anuluj", null).show()
    }

    private fun chooseHours() {
        val hours = prefs.quietHours
        fun pick(title: String, value: Int, save: (Int) -> Unit) {
            TimePickerDialog(this, { _, h, m -> save(h * 60 + m) }, value / 60, value % 60, true)
                .apply { setTitle(title) }.show()
        }
        pick("Początek ciszy", hours.start) { start ->
            pick("Koniec ciszy", hours.end) { end ->
                if (start == end) toast("Wybierz dwie różne godziny") else {
                    prefs.setQuietHours(QuietHours(start, end, hours.enabled))
                    render(scroll.scrollY)
                }
            }
        }
    }

    private fun read(message: String) = speech.read(message)

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun confirm(title: String, action: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setPositiveButton("Usuń") { _, _ -> action() }
            .setNegativeButton("Anuluj", null).show()
    }

    private fun explainAccess() {
        if (hasAccess()) {
            accessSettings()
            return
        }
        AlertDialog.Builder(this).setTitle("Dostęp do powiadomień")
            .setMessage("Czytnik będzie zapisywać lokalnie do tysiąca powiadomień. W Opcjach wybierz słuchawkę. Przy dozwolonym wyjściu głos działa także przy zablokowanym ekranie. Wyłącz automatyczny odczyt w poprzedniej wersji Czytnika.")
            .setPositiveButton("Ustawienia Androida") { _, _ -> accessSettings() }
            .setNegativeButton("Anuluj", null).show()
    }

    private fun accessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            toast("Otwórz dostęp do powiadomień w ustawieniach Androida")
        }
    }

    private fun hasAccess(): Boolean {
        val service = ComponentName(this, ReaderNotificationListenerService::class.java)
        if (Build.VERSION.SDK_INT >= 27) {
            return getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(service)
        }
        return Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == service }
    }

    private companion object {
        const val PAGE = 30
        const val CONNECT_REQUEST = 24
    }
}
