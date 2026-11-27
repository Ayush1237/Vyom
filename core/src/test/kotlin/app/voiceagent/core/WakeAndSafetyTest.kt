package app.voiceagent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WakeAndSafetyTest {
    private val router = CommandRouter()

    @Test
    fun wakesOnHeyVyomInBothScripts() {
        val phrases = listOf("hey vyom", "suno babu")
        assertEquals("hey vyom", WakeMatcher.match("हे व्योम", phrases))
        assertEquals("hey vyom", WakeMatcher.match("hey vyom", phrases))
        assertEquals("hey vyom", WakeMatcher.match("are hey viom", phrases))
        assertEquals("suno babu", WakeMatcher.match("सुनो बाबू", phrases))
    }

    @Test
    fun doesNotWakeOnOtherSpeech() {
        val phrases = listOf("hey vyom", "suno babu")
        assertNull(WakeMatcher.match("hum kal milenge", phrases))
        assertNull(WakeMatcher.match("suno beta", phrases))
        assertNull(WakeMatcher.match("suno bhai", phrases))
        assertNull(WakeMatcher.match("", phrases))
    }

    @Test
    fun rejectsTooShortWakePhrases() {
        assertFalse(WakeMatcher.isUsable("hi"))
        assertTrue(WakeMatcher.isUsable("suno mashiya"))
    }

    @Test
    fun sosCommands() {
        assertEquals(Command.Sos(true), router.route("help vyom"))
        assertEquals(Command.Sos(true), router.route("बचाओ"))
        assertEquals(Command.Sos(true), router.route("SOS"))
        assertEquals(Command.Sos(false), router.route("I am safe"))
        assertEquals(Command.Sos(false), router.route("main safe hoon"))
    }

    @Test
    fun memoryCommands() {
        assertEquals(Command.Remember("my birthday is on 5 June"), router.route("Remember that my birthday is on 5 June"))
        assertEquals(Command.Remember("mera birthday 5 June ko hai"), router.route("yaad rakho ki mera birthday 5 June ko hai"))
        assertEquals(Command.Recall, router.route("kya yaad hai"))
        assertEquals(Command.Forget("birthday"), router.route("birthday wali baat bhool jao"))
        assertEquals(Command.Forget(null), router.route("sab bhool jao"))
    }

    @Test
    fun cameraAndCurtain() {
        assertEquals(Command.CameraRead, router.route("ye padho"))
        assertEquals(Command.DescribeScene, router.route("mere saamne kya hai"))
        assertEquals(Command.ScreenCurtain(true), router.route("parda lagao"))
        assertEquals(Command.ScreenCurtain(false), router.route("parda hatao"))
    }
}

class GuardTest {
    private val router = CommandRouter()

    @Test
    fun longSentencesAreNotSos() {
        val homework = router.route("meri homework me madad karo please yaar abhi")
        assertTrue(homework !is Command.Sos, "was $homework")
        val msg = router.route("Send a message to Ayush saying I am safe")
        assertTrue(msg is Command.SendMessage, "was $msg")
    }

    @Test
    fun crisisIsNoticed() {
        assertTrue(Care.isCrisis("I want to die"))
        assertTrue(Care.isCrisis("मैं मरना चाहता हूँ"))
        assertFalse(Care.isCrisis("die hard movie dikhao"))
        assertFalse(Care.isCrisis("open whatsapp"))
    }
}
