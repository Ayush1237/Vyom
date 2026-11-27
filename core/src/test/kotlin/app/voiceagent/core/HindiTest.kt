package app.voiceagent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HindiTest {
    private val router = CommandRouter()

    @Test
    fun transliteratesLikePeopleWriteHinglish() {
        assertEquals("torch chalu karo", Transliterator.toLatin("टॉर्च चालू करो"))
        assertEquals("kitni", Transliterator.toLatin("कितनी"))
        assertEquals("rahul ko kol karo", Transliterator.toLatin("राहुल को कॉल करो"))
        assertEquals("minat", Transliterator.toLatin("मिनट"))
        assertEquals("instagram", Transliterator.toLatin("इंस्टाग्राम"))
        assertEquals("ghante", Transliterator.toLatin("घंटे"))
        assertEquals("band", Transliterator.toLatin("बंद"))
        assertEquals("badhao", Transliterator.toLatin("बढ़ाओ"))
        assertEquals("7 baje", Transliterator.toLatin("७ बजे"))
    }

    @Test
    fun understandsHindiCommands() {
        assertEquals(Command.Torch(true), router.route("टॉर्च चालू करो"))
        assertEquals(Command.Torch(false), router.route("टॉर्च बंद कर दो"))
        assertEquals(Command.OpenApp("youtube"), router.route("यूट्यूब खोलो"))
        assertEquals(Command.Call("rahul"), router.route("राहुल को कॉल करो"))
        assertEquals(Command.SetTimer(300), router.route("पांच मिनट का टाइमर लगाओ"))
        assertEquals(Command.SetAlarm(7, 0), router.route("सुबह सात बजे का अलार्म लगा दो"))
        assertEquals(Command.SetAlarm(22, 0), router.route("रात 10 बजे का अलार्म लगाओ"))
        assertEquals(Command.SystemToggle(SystemTarget.WIFI, false), router.route("वाईफाई बंद करो"))
        assertEquals(Command.BatteryStatus, router.route("बैटरी कितनी है"))
        assertEquals(Command.Global(GlobalAction.BACK), router.route("वापस जाओ"))
        assertEquals(Command.Volume(VolumeChange.UP), router.route("आवाज़ बढ़ाओ"))
        assertEquals(Command.TimeNow, router.route("कितने बजे हैं"))
        assertEquals(Command.ReadScreen, router.route("स्क्रीन पढ़ो"))
        assertEquals(Command.ToggleFeature(FeatureFlag.MOOD_SENSING, false), router.route("मूड सेंसिंग बंद करो"))
    }

    @Test
    fun hindiQuestionsGoToTheBrain() {
        assertTrue(router.route("भारत की राजधानी क्या है") is Command.AskBrain)
    }

    @Test
    fun detectsReplyLanguage() {
        assertEquals(Lang.HI, Lang.detect("टॉर्च चालू करो"))
        assertEquals(Lang.HI, Lang.detect("Rahul ko call karo"))
        assertEquals(Lang.EN, Lang.detect("Open YouTube"))
    }

    @Test
    fun soundAlikeAppNames() {
        val apps = listOf("YouTube", "WhatsApp", "WhatsApp Business", "Instagram", "Camera", "Calculator", "Gallery", "Facebook")
        assertEquals("YouTube", Phonetic.best("yutyub", apps) { it })
        assertEquals("WhatsApp", Phonetic.best("whatsapp", apps) { it })
        assertEquals("WhatsApp", Phonetic.best("vhatsaep", apps) { it })
        assertEquals("Camera", Phonetic.best("kaimra", apps) { it })
        assertEquals("Calculator", Phonetic.best("kailkuletar", apps) { it })
        assertEquals("Gallery", Phonetic.best("gailri", apps) { it })
        assertEquals("Facebook", Phonetic.best("fesbuk", apps) { it })
        assertEquals(null, Phonetic.best("telegram", apps) { it })
    }

    @Test
    fun hindiReplies() {
        assertEquals("सुबह 7:30 बजे का अलार्म लगा दिया।", Replies.alarmSet(Lang.HI, 7, 30))
        assertEquals("Timer set for 1 hour 5 minutes.", Replies.timerSet(Lang.EN, 3900))
    }
}
