package app.voiceagent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TaskTest {
    private val router = CommandRouter()
    private val splitter = TaskSplitter(router)

    @Test
    fun whatsAppFileAndMessageInEnglish() {
        val task = splitter.split(
            "Open WhatsApp, open Ayush chat, send him a file named xyz.pdf, then write message that Work is done and send it to Ayush",
        )
        assertEquals(
            Command.Task(
                listOf(
                    Command.SendFile("ayush", "xyz.pdf"),
                    Command.SendMessage("ayush", "Work is done", viaWhatsApp = true),
                ),
            ),
            task,
        )
    }

    @Test
    fun whatsAppFileAndMessageInHindi() {
        val task = splitter.split("व्हाट्सएप खोलो, आयुष की चैट खोलो, उसको xyz.pdf भेजो, फिर मैसेज लिखो कि काम हो गया और आयुष को भेज दो")
        assertEquals(
            Command.Task(
                listOf(
                    Command.SendFile("ayush", "xyz.pdf"),
                    Command.SendMessage("ayush", "काम हो गया", viaWhatsApp = true),
                ),
            ),
            task,
        )
    }

    @Test
    fun simpleChains() {
        assertEquals(
            Command.Task(listOf(Command.Torch(true), Command.SetTimer(300))),
            splitter.split("turn on the torch and set a timer for 5 minutes"),
        )
        assertEquals(
            Command.Task(listOf(Command.OpenApp("youtube"), Command.Scroll(ScrollDirection.DOWN))),
            splitter.split("YouTube kholo phir scroll karo"),
        )
    }

    @Test
    fun singleCommandsAreNotTasks() {
        assertNull(splitter.split("Rahul ko WhatsApp karo ki main late hoon, thoda wait karo"))
        assertNull(splitter.split("open YouTube"))
    }

    @Test
    fun newSingleCommands() {
        assertEquals(Command.OpenChat("ayush"), router.route("open Ayush chat"))
        assertEquals(Command.OpenChat("ayush"), router.route("आयुष की चैट खोलो"))
        assertEquals(Command.SendFile("rahul", "report.pdf"), router.route("send report.pdf to Rahul"))
        assertEquals(Command.SendFile("rahul", "report.pdf"), router.route("Rahul ko report.pdf bhejo"))
        assertEquals(
            Command.SendMessage("rahul", "main late hoon", viaWhatsApp = true),
            router.route("Rahul ko WhatsApp karo ki main late hoon"),
        )
        assertEquals(Command.ToggleFeature(FeatureFlag.NARRATE_STEPS, false), router.route("bina bole kaam karo"))
        assertEquals(Command.ToggleFeature(FeatureFlag.NARRATE_STEPS, true), router.route("bol ke batao"))
        assertEquals(Command.ShowNumbers(true), router.route("numbers dikhao"))
        assertEquals(Command.TapNumber(7), router.route("tap 7"))
        assertEquals(Command.ReadNotifications, router.route("notifications padho"))
        assertEquals(Command.TypeText("hello world"), router.route("type hello world"))
    }
}
