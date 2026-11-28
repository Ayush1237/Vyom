package app.voiceagent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SituationTest {
    @Test
    fun wakeWordRestsDuringCallsRecordingsAndLowBattery() {
        assertEquals(WakePause.NONE, SituationPolicy.wakePause(Situation(), smartPause = true, saveBattery = true))
        assertEquals(WakePause.CALL, SituationPolicy.wakePause(Situation(inCall = true), true, true))
        assertEquals(WakePause.RECORDING, SituationPolicy.wakePause(Situation(otherAppRecording = true), true, true))
        assertEquals(WakePause.BATTERY, SituationPolicy.wakePause(Situation(batteryPercent = 8), true, true))
        assertEquals(WakePause.BATTERY, SituationPolicy.wakePause(Situation(batterySaver = true), true, true))
        // Charging, or the switches off: keep listening.
        assertEquals(WakePause.NONE, SituationPolicy.wakePause(Situation(batteryPercent = 8, charging = true), true, true))
        assertEquals(WakePause.NONE, SituationPolicy.wakePause(Situation(inCall = true, batterySaver = true), false, false))
    }

    @Test
    fun neverTalksOverACall() {
        assertFalse(SituationPolicy.speakAloud(Situation(inCall = true), smartPause = true))
        assertTrue(SituationPolicy.speakAloud(Situation(), smartPause = true))
    }

    @Test
    fun volumeKeyIsLeftAloneForMusicCallsAndCamera() {
        assertTrue(SituationPolicy.volumeKeyTalks(musicPlaying = false, inCall = false, cameraOpen = false))
        assertFalse(SituationPolicy.volumeKeyTalks(musicPlaying = true, inCall = false, cameraOpen = false))
        assertFalse(SituationPolicy.volumeKeyTalks(musicPlaying = false, inCall = true, cameraOpen = false))
        assertFalse(SituationPolicy.volumeKeyTalks(musicPlaying = false, inCall = false, cameraOpen = true))
    }

    @Test
    fun paymentAppsList() {
        val apps = SensitiveApps.build(
            upiApps = listOf("com.example.bankupi", "com.whatsapp", "in.amazon.mShop.android.shopping"),
            added = listOf("com.example.trading"),
            removed = listOf("net.one97.paytm"),
        )
        assertTrue("com.phonepe.app" in apps)
        assertTrue("com.example.bankupi" in apps)
        assertTrue("com.example.trading" in apps)
        assertFalse("com.whatsapp" in apps, "WhatsApp stays usable with Vyom")
        assertFalse("in.amazon.mShop.android.shopping" in apps)
        assertFalse("net.one97.paytm" in apps, "the owner removed it")
    }

    @Test
    fun resumeControlCommand() {
        val router = CommandRouter()
        assertEquals(Command.ResumeControl, router.route("control chalu karo"))
        assertEquals(Command.ResumeControl, router.route("turn phone control on"))
    }

    @Test
    fun compiledWakeTargetsOnlyLookAtRecentWords() {
        val targets = WakeMatcher.compile(listOf("hey vyom", "hi"))
        assertEquals(1, targets.size, "too-short phrases are dropped")
        val long = "aaj ka mausam bahut accha hai hum bahar ghoomne jayenge shaam ko phir khana khayenge hey vyom"
        assertEquals("hey vyom", WakeMatcher.match(long, targets))
        assertEquals(null, WakeMatcher.match("hey vyom " + "baat ".repeat(10).trim(), targets))
    }
}
