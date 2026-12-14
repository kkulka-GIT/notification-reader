package com.example.notificationreader

import com.example.notificationreader.history.NotificationHistoryRecord
import org.junit.Assert.*
import org.junit.Test

class ReaderOptionsTest {
    private val record = NotificationHistoryRecord(
        notificationKey = "key", packageName = "hidden", applicationName = "Poczta",
        title = "Łukasz", text = "Pociąg", expandedText = "Pociąg do Łodzi", subText = "Biuro",
        postedAt = 1, savedAt = 1, hasImageOrLargeIcon = false, storageKey = "storage"
    )

    @Test fun overnightIncludesStartAndExcludesEnd() {
        val hours = QuietHours(1320, 420, true)
        assertFalse(hours.active(1319))
        assertTrue(hours.active(1320))
        assertTrue(hours.active(0))
        assertTrue(hours.active(419))
        assertFalse(hours.active(420))
        assertEquals("22:00 – 07:00", hours.label())
    }

    @Test fun daytimeAndDisabledHours() {
        val hours = QuietHours(480, 540, true)
        assertFalse(hours.active(479))
        assertTrue(hours.active(480))
        assertFalse(hours.active(540))
        assertFalse(hours.copy(enabled = false).active(500))
        assertFalse(hours.copy(end = 480).active(480))
    }

    @Test fun searchAcrossFieldsMatchesPolishCase() {
        assertTrue(HistorySearch("  poczTA  łUKASZ  łodzi ").matches(record))
        assertTrue(HistorySearch("pociĄg biuro").matches(record))
        assertFalse(HistorySearch("pociąg warszawa").matches(record))
    }

    @Test fun searchIgnoresTechnicalIdsAndTreatsWildcardsLiterally() {
        assertFalse(HistorySearch("hidden").matches(record))
        assertFalse(HistorySearch("%").matches(record))
        assertTrue(HistorySearch("  ").matches(record))
    }

    @Test fun speechSpeedFallsBackToNormal() {
        assertEquals(1f, SpeechRates.multiplier(-20), 0f)
        assertEquals(1.25f, SpeechRates.multiplier(125), 0f)
    }

    @Test fun expandedBodyDoesNotRepeatPreview() {
        assertEquals("Pociąg do Łodzi\nBiuro", record.body())
        assertEquals("Pociąg", record.copy(expandedText = "", subText = "Pociąg").body())
        assertEquals("Dzisiaj\nPociąg\nBiuro", record.copy(expandedText = "Dzisiaj").body())
    }
}
