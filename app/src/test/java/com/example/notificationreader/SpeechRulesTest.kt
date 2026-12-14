package com.example.notificationreader

import com.example.notificationreader.debug.DebugLogStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRulesTest {
    @Test fun defaultsAllowRegularEventsAndSuppressGroupSummaries() {
        assertTrue(SpeechRules().allows("mail", false, false))
        assertFalse(SpeechRules().allows("chat", true, true))
        assertTrue(SpeechRules(skipSummaries = false).allows("chat", true, true))
    }

    @Test fun pauseExpiresAtDeadlineWithoutBypassingOtherFilters() {
        val rules = SpeechRules(pausedUntilMillis = 100, mutedPackages = setOf("muted"))
        assertFalse(rules.allows("mail", false, true, 99))
        assertTrue(rules.allows("mail", false, true, 100))
        assertFalse(rules.allows("muted", false, true, 101))
        assertFalse(rules.copy(enabled = false).allows("mail", false, true, 101))
    }

    @Test fun masterSwitchOverridesOtherSettings() {
        val rules = SpeechRules(enabled = false, skipSummaries = false, appNameOnly = true)
        assertFalse(rules.allows("mail", false, true))
        assertFalse(rules.allows("chat", true, true))
    }

    @Test fun mutingUsesExactPackageAndWinsOverMessageMode() {
        val rules = SpeechRules(mutedPackages = setOf("chat"), messagesOnly = true)
        assertFalse(rules.allows("chat", false, true))
        assertTrue(rules.allows("chat.work", false, true))
        assertFalse(rules.allows("news", false, false))
    }

    @Test fun diagnosticsRequireOptInAndDisablingErasesMessages() {
        DebugLogStore.enabled = false
        DebugLogStore.add("key", "TEST", "private")
        assertTrue(DebugLogStore.all().isEmpty())
        try {
            DebugLogStore.enabled = true
            DebugLogStore.add("key", "TEST", "private")
            assertTrue(DebugLogStore.all().size == 1)
        } finally {
            DebugLogStore.enabled = false
        }
        assertTrue(DebugLogStore.all().isEmpty())
    }
}
