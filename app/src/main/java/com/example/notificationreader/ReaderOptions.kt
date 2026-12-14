package com.example.notificationreader

import com.example.notificationreader.history.NotificationHistoryRecord
import java.time.LocalTime
import java.util.Locale

data class QuietHours(val start: Int = 1320, val end: Int = 420, val enabled: Boolean = false) {
    fun active(minute: Int = LocalTime.now().toSecondOfDay() / 60): Boolean =
        enabled && if (start <= end) minute in start until end else minute >= start || minute < end

    fun label() = clock(start) + " – " + clock(end)

    companion object {
        fun clock(minutes: Int) = String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)
    }
}

object SpeechRates {
    val choices = listOf(75, 90, 100, 110, 125, 150, 175, 200)
    fun multiplier(percent: Int) = (percent.takeIf { it in choices } ?: 100) / 100f
}

fun NotificationHistoryRecord.body(): String =
    listOf(expandedText.ifBlank { text }, text.takeUnless { expandedText.contains(it) }.orEmpty(), subText)
        .filter { it.isNotBlank() && it != title }.distinct().joinToString("\n")

class HistorySearch(query: String) {
    private val terms = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    fun matches(record: NotificationHistoryRecord): Boolean {
        val fields = listOf(record.applicationName, record.title, record.text, record.expandedText, record.subText)
        return terms.all { term -> fields.any { it.contains(term, ignoreCase = true) } }
    }
}
