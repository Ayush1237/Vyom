package app.voiceagent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CommandRouterTest {
    private val router = CommandRouter()
    private val predictor = IntentPredictor(router)

    @Test
    fun opensAppsInEnglishAndHinglish() {
        assertEquals(Command.OpenApp("youtube"), router.route("Open YouTube"))
        assertEquals(Command.OpenApp("whatsapp"), router.route("WhatsApp kholo"))
    }

    @Test
    fun callsContacts() {
        assertEquals(Command.Call("mom"), router.route("Call mom"))
        assertEquals(Command.Call("rahul"), router.route("Rahul ko call karo"))
    }

    @Test
    fun sendsMessages() {
        assertEquals(
            Command.SendMessage("rahul", "main late hoon", true),
            router.route("Rahul ko WhatsApp karo ki main late hoon"),
        )
        assertEquals(
            Command.SendMessage("mom", "I will be home by 8", false),
            router.route("Send a message to Mom saying I will be home by 8"),
        )
    }

    @Test
    fun setsAlarmsAndTimers() {
        assertEquals(Command.SetAlarm(7, 30), router.route("Set an alarm for 7:30 a.m."))
        assertEquals(Command.SetAlarm(22, 0), router.route("raat 10 baje ka alarm laga do"))
        assertEquals(Command.SetTimer(300), router.route("5 minute ka timer lagao"))
    }

    @Test
    fun switchesThings() {
        assertEquals(Command.Torch(true), router.route("torch chalu karo"))
        assertEquals(Command.SystemToggle(SystemTarget.WIFI, false), router.route("Turn off Wi-Fi"))
        assertEquals(Command.ToggleFeature(FeatureFlag.MOOD_SENSING, false), router.route("mood sensing off"))
    }

    @Test
    fun globalActions() {
        assertEquals(Command.Global(GlobalAction.BACK), router.route("go back"))
        assertEquals(Command.Global(GlobalAction.LOCK_SCREEN), router.route("phone lock karo"))
    }

    @Test
    fun unknownGoesToBrain() {
        assertTrue(router.route("Who won the match yesterday?") is Command.AskBrain)
    }

    @Test
    fun predictsWhileSpeaking() {
        assertEquals(GuessKind.CALL, predictor.predict("call ra").kind)
        assertFalse(predictor.isLikelyComplete("rahul ko message bhejo ki"))
        assertTrue(predictor.isLikelyComplete("torch on"))
    }
}
