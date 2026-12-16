package com.example.notificationreader

import org.junit.Assert.*
import org.junit.Test

class ListeningPolicyTest {
    private val secret = "Prywatna treść od nadawcy"
    private val app = "Poczta"
    private val primary = Output(8, "0A:11:22:33:44:55", bluetooth = true, headset = true)
    private val secondary = primary.copy(id = 9, address = "1B:22:33:44:55:66")
    private val car = secondary.copy(headset = false)
    private val phone = Output(1, phoneSpeaker = true)
    private val selected = ListeningPolicy(address = primary.address)
    private val anyHeadset = ListeningPolicy(destination = Destination.HEADSETS)
    private val always = ListeningPolicy(destination = Destination.SYSTEM)

    private fun ListeningPolicy.auto(vararg devices: Output) = plan(secret, app, devices.toList(), false)
    private fun ListeningPolicy.manual(vararg devices: Output) = plan(secret, null, devices.toList(), false)

    @Test fun installationIsSilentUntilExplicitSelection() {
        assertNull(ListeningPolicy().auto(phone))
        assertNull(ListeningPolicy().auto(primary))
        assertNull(ListeningPolicy().manual(primary))
        assertEquals(OutsideHeadset.SILENT, ListeningPolicy().outside)
        assertTrue(ListeningPolicy().pauseOnConversation)
    }

    @Test fun selectedHeadsetUsesExactAddressInsteadOfTheDisplayName() {
        assertEquals(secret, selected.auto(primary)?.text)
        assertEquals(secret, selected.manual(primary)?.text)
        assertNull(selected.auto(secondary))
        assertNull(selected.manual(secondary))
        assertNull(selected.auto(primary.copy(bluetooth = false)))
        assertNull(selected.auto(phone))
    }

    @Test fun redactedInvalidOrMissingIdentityCannotAuthorizeAudio() {
        listOf("", "00:00:00:00:00:00", "02:00:00:00:00:00", "FF:FF:FF:FF:FF:FF", "Headset").forEach {
            val unknown = primary.copy(address = it)
            assertNull(selected.copy(address = it).auto(unknown))
            assertNull(anyHeadset.auto(unknown))
        }
    }

    @Test fun multipleOutputsAndMissingOutputAreRejectedEvenWithAnOptedInCue() {
        for (policy in listOf(selected, anyHeadset, selected.copy(outside = OutsideHeadset.GENERIC))) {
            assertNull(policy.auto(primary, phone))
            assertNull(policy.manual(phone, primary))
            assertNull(policy.auto())
            assertNull(policy.auto(primary, secondary))
        }
    }

    @Test fun anyHeadsetExcludesUnknownDevicesAndCarSpeakers() {
        assertEquals(secret, anyHeadset.auto(primary)?.text)
        assertEquals(secret, anyHeadset.auto(secondary)?.text)
        assertNull(anyHeadset.auto(car))
        assertNull(anyHeadset.auto(phone))
        assertNull(anyHeadset.manual(car))
    }

    @Test fun publicCueNeverContainsOriginalTextAndCannotBecomePrivateOnReconnect() {
        val generic = selected.copy(outside = OutsideHeadset.GENERIC)
        val cue = requireNotNull(generic.auto(phone))
        assertEquals("Nowa wiadomość", cue.text)
        assertTrue(cue.matches(listOf(phone)))
        assertFalse(cue.matches(listOf(primary)))
        assertNull(generic.auto(car))
        assertNull(generic.manual(phone))
        assertEquals(secret, generic.auto(primary)?.text)
        assertEquals(app, selected.copy(outside = OutsideHeadset.APP_NAME).auto(phone)?.text)
    }

    @Test fun manualHistoryAndSampleAreNeverRenderedToPublicOutput() {
        for (fallback in OutsideHeadset.entries) {
            assertNull(selected.copy(outside = fallback).manual(phone))
            assertNull(selected.copy(outside = fallback).manual())
        }
    }

    @Test fun routeChangeDuringSpeechInvalidatesEvenAnotherTrustedHeadset() {
        val privateSpeech = requireNotNull(anyHeadset.auto(primary))
        assertTrue(privateSpeech.matches(listOf(primary)))
        assertFalse(privateSpeech.matches(listOf(primary, phone)))
        assertFalse(privateSpeech.matches(listOf(secondary)))
        assertFalse(privateSpeech.matches(listOf(phone)))
        assertFalse(privateSpeech.matches(listOf(primary.copy(id = primary.id + 1))))
        assertFalse(privateSpeech.matches(listOf(primary.copy(address = ""))))
        assertFalse(privateSpeech.matches(emptyList()))
    }

    @Test fun conversationAndMuteOverrideEveryModeIncludingCuesAndHistory() {
        for (policy in listOf(selected, anyHeadset, always, selected.copy(outside = OutsideHeadset.GENERIC))) {
            for (device in listOf(primary, phone)) {
                assertNull(policy.plan(secret, app, listOf(device), true))
                assertNull(policy.plan(secret, null, listOf(device), true))
                assertNull(policy.copy(muted = true).auto(device))
                assertNull(policy.copy(muted = true, pauseOnConversation = false).manual(device))
            }
        }
        assertEquals(secret, selected.copy(pauseOnConversation = false)
            .plan(secret, app, listOf(primary), true)?.text)
    }

    @Test fun systemRouteRequiresExplicitChoice() {
        assertEquals(secret, always.auto(phone)?.text)
        assertEquals(secret, always.manual(phone)?.text)
    }

    @Test fun cutOffDropsWaitingAnnouncementsAndKeepsOnlyNewOnes() {
        val queue = SpeechQueue()
        repeat(5) { queue.offer(requireNotNull(selected.auto(primary))) }
        queue.clear()
        assertNull(queue.next())
        queue.offer(Announcement("Następna", false, primary))
        assertEquals("Następna", queue.next()?.text)
        assertNull(queue.next())
    }

    @Test fun manualPlaybackReplacesQueuedAutomaticSpeech() {
        val queue = SpeechQueue(2)
        queue.offer(Announcement("Pierwsza", false, primary))
        queue.offer(Announcement("Druga", false, primary))
        queue.offer(Announcement("Trzecia", false, primary))
        assertEquals("Druga", queue.next()?.text)
        queue.offer(requireNotNull(selected.manual(primary)))
        assertTrue(queue.next()!!.manual)
        assertNull(queue.next())
    }

    @Test fun longSpeechRetainsAllTextAndSurrogates() {
        val text = "a".repeat(319) + "📞" + "Zażółć gęślą jaźń. ".repeat(110)
        val parts = speechParts(text).toList()
        assertEquals(text, parts.joinToString(""))
        assertTrue(parts.all { it.length <= 320 && !it.last().isHighSurrogate() })
    }
}
