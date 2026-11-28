package app.voiceagent.core

/**
 * Everything she says, in English and Hindi. Hindi uses Devanagari so a Hindi voice reads it
 * naturally, and the feminine verb forms ("कर रही हूँ") that match her female voice.
 */
object Replies {
    private fun pick(lang: Lang, en: String, hi: String) = if (lang == Lang.HI) hi else en

    fun opening(lang: Lang, app: String) = pick(lang, "Opening $app.", "$app खोल रही हूँ।")
    fun appNotFound(lang: Lang, name: String) = pick(lang, "I couldn't find an app called $name.", "$name नाम का कोई ऐप नहीं मिला।")
    fun cannotOpen(lang: Lang, app: String) = pick(lang, "I couldn't open $app.", "$app नहीं खुल पाया।")

    fun calling(lang: Lang, name: String) = pick(lang, "Calling $name.", "$name को कॉल कर रही हूँ।")
    fun contactNotFound(lang: Lang, name: String) =
        pick(lang, "I couldn't find $name in your contacts.", "$name आपके कॉन्टैक्ट्स में नहीं मिले।")
    fun needContacts(lang: Lang, name: String) =
        pick(lang, "I need contacts permission to find $name.", "$name को ढूँढने के लिए मुझे कॉन्टैक्ट्स की परमिशन चाहिए।")
    fun messageReady(lang: Lang, name: String) =
        pick(lang, "Message to $name is ready. Say \"tap send\" to send it.", "$name के लिए मैसेज तैयार है। भेजने के लिए बोलिए, सेंड दबाओ।")
    fun cannotOpenMessages(lang: Lang) = pick(lang, "I couldn't open messages.", "मैसेज ऐप नहीं खुल पाया।")
    fun whatsAppLater(lang: Lang) =
        pick(lang, "WhatsApp messages arrive in the next update.", "व्हाट्सऐप मैसेज अगले अपडेट में आएँगे।")

    fun alarmSet(lang: Lang, hour: Int, minute: Int) =
        pick(lang, "Alarm set for ${clockEn(hour, minute)}.", "${clockHi(hour, minute)} का अलार्म लगा दिया।")
    fun timerSet(lang: Lang, seconds: Int) =
        pick(lang, "Timer set for ${durationEn(seconds)}.", "${durationHi(seconds)} का टाइमर लगा दिया।")
    fun clockAppMissing(lang: Lang) = pick(lang, "I couldn't reach the clock app.", "घड़ी वाला ऐप नहीं खुल पाया।")
    fun timeNow(lang: Lang, hour: Int, minute: Int) =
        pick(lang, "It's ${clockEn(hour, minute)}.", "अभी ${clockHi(hour, minute)} हैं।")

    fun torch(lang: Lang, on: Boolean) = when {
        on -> pick(lang, "Torch on.", "टॉर्च चालू कर दी।")
        else -> pick(lang, "Torch off.", "टॉर्च बंद कर दी।")
    }
    fun noTorch(lang: Lang) = pick(lang, "I can't find a torch on this phone.", "इस फ़ोन में टॉर्च नहीं मिली।")
    fun muted(lang: Lang) = pick(lang, "Muted. I'll stay quiet and buzz instead.", "आवाज़ बंद। अब मैं चुप रहकर वाइब्रेट करूँगी।")

    fun battery(lang: Lang, percent: Int, charging: Boolean) = pick(
        lang,
        "Battery is at $percent percent${if (charging) ", charging" else ""}.",
        "बैटरी $percent प्रतिशत है${if (charging) ", और चार्ज हो रही है" else ""}।",
    )

    fun panelOpened(lang: Lang, name: String) = pick(
        lang,
        "Opened the $name panel. One-command switching comes with Power mode.",
        "$name की सेटिंग खोल दी है। सीधा चालू-बंद करना पावर मोड के साथ आएगा।",
    )
    fun cannotOpenSettings(lang: Lang, name: String) = pick(lang, "I couldn't open $name settings.", "$name की सेटिंग नहीं खुल पाई।")
    fun hotspotLater(lang: Lang) = pick(lang, "Hotspot switching comes with Power mode.", "हॉटस्पॉट चालू-बंद करना पावर मोड के साथ आएगा।")
    fun needDndAccess(lang: Lang) =
        pick(lang, "Please allow Do Not Disturb access for me, then ask again.", "पहले मुझे डू नॉट डिस्टर्ब की परमिशन दीजिए, फिर दोबारा बोलिए।")
    fun silent(lang: Lang, on: Boolean) = when {
        on -> pick(lang, "Phone is on silent.", "फ़ोन साइलेंट कर दिया।")
        else -> pick(lang, "Ringer is back on.", "रिंगर वापस चालू कर दिया।")
    }
    fun dnd(lang: Lang, on: Boolean) = when {
        on -> pick(lang, "Do Not Disturb on.", "डू नॉट डिस्टर्ब चालू।")
        else -> pick(lang, "Do Not Disturb off.", "डू नॉट डिस्टर्ब बंद।")
    }

    fun featureSwitched(lang: Lang, title: String, on: Boolean) =
        pick(lang, "$title ${if (on) "on" else "off"}.", "$title ${if (on) "चालू" else "बंद"} कर दिया।")
    fun comingSoon(lang: Lang, title: String) =
        pick(lang, "$title is coming soon. It isn't ready yet.", "$title जल्द आ रहा है, अभी तैयार नहीं है।")

    fun featureOff(lang: Lang, title: String) =
        pick(lang, "$title is switched off in settings.", "$title सेटिंग में बंद है।")
    fun numberOverlayLater(lang: Lang) = pick(lang, "The number overlay arrives in the next update.", "नंबर वाला फ़ीचर अगले अपडेट में आएगा।")

    fun needPhoneControl(lang: Lang) =
        pick(lang, "Please turn on phone control in Accessibility settings first.", "पहले एक्सेसिबिलिटी सेटिंग में फ़ोन कंट्रोल चालू कीजिए।")
    fun couldNotDoThat(lang: Lang) = pick(lang, "Sorry, I couldn't do that here.", "माफ़ कीजिए, यहाँ यह नहीं हो पाया।")
    fun notOnScreen(lang: Lang, text: String) = pick(lang, "I couldn't find \"$text\" on the screen.", "स्क्रीन पर \"$text\" नहीं मिला।")
    fun nothingToRead(lang: Lang) = pick(lang, "I can't find anything readable on this screen.", "इस स्क्रीन पर पढ़ने लायक कुछ नहीं मिला।")

    fun needPermission(lang: Lang) =
        pick(lang, "I need a permission for that. Please allow it in Settings.", "इसके लिए मुझे एक परमिशन चाहिए। सेटिंग में जाकर अनुमति दीजिए।")
    fun somethingWentWrong(lang: Lang) = pick(lang, "Something went wrong. Please try again.", "कुछ गड़बड़ हो गई। एक बार फिर कोशिश कीजिए।")
    fun didNotCatch(lang: Lang) = pick(lang, "I didn't catch that.", "माफ़ कीजिए, समझ नहीं आया।")

    fun brainOff(lang: Lang) =
        pick(lang, "My offline brain is switched off in settings.", "मेरा ऑफ़लाइन दिमाग सेटिंग में बंद है।")
    fun brainMissing(lang: Lang) = pick(
        lang,
        "I can't answer that yet. Download my offline brain from the app, under Offline brain.",
        "अभी इसका जवाब नहीं दे सकती। ऐप में ऑफ़लाइन ब्रेन वाले हिस्से से मेरा दिमाग डाउनलोड कर लीजिए।",
    )
    fun brainLoading(lang: Lang) = pick(lang, "One moment, let me think.", "एक सेकंड, सोच रही हूँ।")
    fun brainError(lang: Lang) =
        pick(lang, "My brain had trouble with that. Please try again.", "मेरे दिमाग में कुछ दिक्कत आ गई। एक बार फिर पूछिए।")

    // ---- Chats, files and messages ----

    fun whoToSend(lang: Lang) = pick(lang, "Who should I send it to? Please say the name.", "किसे भेजना है? नाम बताइए।")
    fun whatsAppMissing(lang: Lang) = pick(lang, "WhatsApp isn't installed on this phone.", "इस फ़ोन में व्हाट्सऐप नहीं है।")
    fun openingChat(lang: Lang, name: String) = pick(lang, "Opening $name's chat.", "$name की चैट खोल रही हूँ।")
    fun chatOpened(lang: Lang, name: String) = pick(lang, "$name's chat is open.", "$name की चैट खुल गई।")
    fun sendingFile(lang: Lang, file: String, name: String) = pick(lang, "Sending $file to $name.", "$name को $file भेज रही हूँ।")
    fun fileSent(lang: Lang, file: String, name: String) = pick(lang, "Sent $file to $name.", "$name को $file भेज दी।")
    fun sendingMessage(lang: Lang, name: String) = pick(lang, "Sending the message to $name.", "$name को मैसेज भेज रही हूँ।")
    fun messageSent(lang: Lang, name: String) = pick(lang, "Message sent to $name.", "$name को मैसेज भेज दिया।")
    fun sendFailed(lang: Lang) =
        pick(lang, "I opened it, but couldn't press Send. Please check the screen.", "खोल दिया, पर सेंड बटन नहीं दबा पाई। स्क्रीन देख लीजिए।")
    fun needFileAccess(lang: Lang) =
        pick(lang, "I need All files access to find that file. I've opened the setting.", "फ़ाइल ढूँढने के लिए मुझे ऑल फ़ाइल्स एक्सेस चाहिए। सेटिंग खोल दी है।")
    fun fileNotFound(lang: Lang, name: String) = pick(lang, "I couldn't find a file called $name.", "$name नाम की फ़ाइल नहीं मिली।")
    fun typed(lang: Lang) = pick(lang, "Typed it.", "लिख दिया।")
    fun cannotType(lang: Lang) = pick(lang, "I couldn't find a text box to type in.", "लिखने के लिए कोई बॉक्स नहीं मिला।")

    // ---- Notifications and numbers ----

    fun needNotificationAccess(lang: Lang) =
        pick(lang, "Please allow notification access for me. I've opened the setting.", "पहले मुझे नोटिफ़िकेशन पढ़ने की अनुमति दीजिए। सेटिंग खोल दी है।")
    fun noNotifications(lang: Lang) = pick(lang, "You have no new notifications.", "कोई नया नोटिफ़िकेशन नहीं है।")
    fun notificationsIntro(lang: Lang, count: Int) =
        pick(lang, "You have $count notification${if (count > 1) "s" else ""}.", "आपके $count नोटिफ़िकेशन हैं।")
    fun notificationLine(lang: Lang, app: String, title: String, text: String) =
        pick(lang, "$app: $title. $text", "$app से: $title. $text")
    fun numbersShown(lang: Lang, count: Int) =
        pick(lang, "$count numbers on screen. Say tap and a number.", "स्क्रीन पर $count नंबर हैं। टैप और नंबर बोलिए।")
    fun noNumbers(lang: Lang) = pick(lang, "There is nothing to tap on this screen.", "इस स्क्रीन पर दबाने लायक कुछ नहीं है।")
    fun numbersHidden(lang: Lang) = pick(lang, "Numbers hidden.", "नंबर हटा दिए।")
    fun showNumbersFirst(lang: Lang) = pick(lang, "Say show numbers first.", "पहले बोलिए, नंबर दिखाओ।")
    fun tapped(lang: Lang, number: Int) = pick(lang, "Tapped $number.", "$number दबा दिया।")

    // ---- Tasks ----

    fun planning(lang: Lang) = pick(lang, "Let me work out the steps.", "समझ रही हूँ, एक सेकंड।")
    fun taskDone(lang: Lang) = pick(lang, "All done!", "सब हो गया!")
    fun taskStopped(lang: Lang) = pick(lang, "I stopped there.", "मैं वहीं रुक गई।")
    fun quietMode(lang: Lang, quiet: Boolean) = when {
        quiet -> pick(lang, "Okay, I'll work quietly.", "ठीक है, अब चुपचाप काम करूँगी।")
        else -> pick(lang, "Okay, I'll tell you each step.", "ठीक है, अब हर कदम बोलकर बताऊँगी।")
    }

    // ---- Wake word ----

    fun wakeHello(lang: Lang) = pick(lang, "Yes?", "हाँ, बोलिए?")

    // ---- SOS ----

    fun sosSending(lang: Lang) = pick(lang, "Sending SOS to your trusted contacts now.", "आपके भरोसेमंद लोगों को अभी SOS भेज रही हूँ।")
    fun sosSent(lang: Lang, count: Int) = pick(
        lang,
        "SOS sent to $count contact${if (count > 1) "s" else ""} with your location. I'll keep sending updates. Say \"I am safe\" to stop.",
        "$count लोगों को आपकी लोकेशन के साथ SOS भेज दिया। मैं अपडेट भेजती रहूँगी। रोकने के लिए बोलिए, मैं सेफ़ हूँ।",
    )
    fun sosNoContacts(lang: Lang) = pick(
        lang,
        "No trusted contacts are set. Add them in Vyom's Settings under Emergency SOS.",
        "कोई भरोसेमंद नंबर सेट नहीं है। Vyom की सेटिंग में इमरजेंसी SOS में नंबर जोड़िए।",
    )
    fun sosNeedPermission(lang: Lang) =
        pick(lang, "I need SMS and location permission for SOS. Please allow them in the app.", "SOS के लिए SMS और लोकेशन की परमिशन चाहिए। ऐप में अनुमति दीजिए।")
    fun sosStopped(lang: Lang) = pick(lang, "Glad you're safe. I've told your contacts.", "अच्छा हुआ आप सेफ़ हैं। आपके लोगों को बता दिया।")
    fun sosNotRunning(lang: Lang) = pick(lang, "No SOS is running.", "कोई SOS नहीं चल रहा।")

    // ---- Memory ----

    fun remembered(lang: Lang) = pick(lang, "Got it, I'll remember that.", "ठीक है, याद रख लिया।")
    fun nothingRemembered(lang: Lang) = pick(lang, "You haven't asked me to remember anything yet.", "अभी तक आपने मुझे कुछ याद रखने को नहीं कहा।")
    fun recallIntro(lang: Lang) = pick(lang, "Here's what I remember:", "मुझे ये याद है:")
    fun forgotten(lang: Lang) = pick(lang, "Done, I've forgotten that.", "ठीक है, भूल गई।")
    fun forgotAll(lang: Lang) = pick(lang, "I've forgotten everything you told me.", "आपने जो भी बताया था, सब भूल गई।")
    fun notInMemory(lang: Lang) = pick(lang, "I don't remember anything like that.", "ऐसा कुछ मुझे याद नहीं है।")

    // ---- Screen curtain and camera ----

    fun curtain(lang: Lang, on: Boolean) = when {
        on -> pick(lang, "Screen curtain on. Nobody can see your screen.", "पर्दा लगा दिया। अब कोई आपकी स्क्रीन नहीं देख सकता।")
        else -> pick(lang, "Screen curtain off.", "पर्दा हटा दिया।")
    }
    fun openingCamera(lang: Lang) = pick(lang, "Opening the camera. Point it at the text.", "कैमरा खोल रही हूँ। जिस पर लिखा है, उसकी तरफ़ फ़ोन कीजिए।")
    fun lookingAround(lang: Lang) = pick(lang, "Let me look. Hold the phone up in front of you.", "देखती हूँ। फ़ोन अपने सामने पकड़िए।")
    fun cameraTip(lang: Lang) = pick(
        lang,
        "Hold the phone about a foot away, steady, with good light. Tap anywhere on the screen to try again.",
        "फ़ोन को लगभग एक फ़ुट दूर, स्थिर और रोशनी में रखिए। दोबारा करने के लिए स्क्रीन पर कहीं भी टैप कीजिए।",
    )
    fun noTextFound(lang: Lang) = pick(lang, "I couldn't find any text.", "मुझे कोई लिखा हुआ नहीं मिला।")
    fun needCamera(lang: Lang) = pick(lang, "I need camera permission for this.", "इसके लिए कैमरे की परमिशन चाहिए।")
    fun scenePrompt(lang: Lang) = pick(
        lang,
        "Describe what is in front of me.",
        "मेरे सामने क्या है? हिंदी में बताइए।",
    )
    fun needBrainForScene(lang: Lang) =
        pick(lang, "To describe what's around you, please download my brain first.", "आसपास बताने के लिए पहले मेरा दिमाग डाउनलोड कीजिए।")

    // ---- Stepping aside for other apps ----

    fun paymentPaused(lang: Lang, app: String, autoResume: Boolean) = when {
        autoResume -> pick(lang, "$app is open, so I've paused phone control. I'll be back when you leave it.", "$app खुला है, इसलिए मैंने फ़ोन कंट्रोल रोक दिया। आप इससे निकलेंगे तो मैं वापस आ जाऊँगी।")
        else -> pick(
            lang,
            "$app is open, so I've paused phone control. When you're done, hold both volume keys for 3 seconds or say \"control chalu karo\".",
            "$app खुला है, इसलिए मैंने फ़ोन कंट्रोल रोक दिया। काम हो जाए तो दोनों वॉल्यूम बटन 3 सेकंड दबाइए, या बोलिए कंट्रोल चालू करो।",
        )
    }
    fun controlPaused(lang: Lang) = pick(
        lang,
        "Phone control is paused for a payment app. Say \"control chalu karo\" when you're done.",
        "पेमेंट ऐप की वजह से फ़ोन कंट्रोल रुका है। काम हो जाए तो बोलिए, कंट्रोल चालू करो।",
    )
    fun controlResumed(lang: Lang) = pick(lang, "Phone control is back on.", "फ़ोन कंट्रोल वापस चालू है।")
    fun controlAlreadyOn(lang: Lang) = pick(lang, "Phone control is already on.", "फ़ोन कंट्रोल पहले से चालू है।")
    fun controlOpenSettings(lang: Lang) =
        pick(lang, "I've opened the setting. Turn on Vyom there.", "सेटिंग खोल दी है। वहाँ Vyom को चालू कर दीजिए।")
    fun stillInPaymentApp(lang: Lang) =
        pick(lang, "You're still in a payment app, so I'll wait until you leave it.", "आप अभी पेमेंट ऐप में हैं, निकलते ही मैं वापस आ जाऊँगी।")
    fun unlockFirst(lang: Lang) = pick(lang, "Your phone is locked. Please unlock it first.", "फ़ोन लॉक है। पहले अनलॉक कर दीजिए।")

    // ---- Care ----

    /** Said whenever someone sounds like they might hurt themselves, even without the brain. */
    fun crisisSupport(lang: Lang) = pick(
        lang,
        "I'm really glad you told me, and I'm here with you. You don't have to face this alone. " +
            "You can talk to Tele-MANAS anytime for free on 14416. Would you like me to call someone you trust?",
        "मुझे बताने के लिए शुक्रिया, मैं आपके साथ हूँ। आपको ये अकेले नहीं झेलना है। " +
            "आप कभी भी Tele-MANAS पर 14416 नंबर पर मुफ़्त बात कर सकते हैं। क्या मैं आपके किसी अपने को कॉल करूँ?",
    )

    fun clockEn(hour: Int, minute: Int): String {
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        return "$h12:${"%02d".format(minute)} ${if (hour < 12) "AM" else "PM"}"
    }

    fun clockHi(hour: Int, minute: Int): String {
        val part = when (hour) {
            in 4..11 -> "सुबह"
            in 12..15 -> "दोपहर"
            in 16..19 -> "शाम"
            else -> "रात"
        }
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val time = if (minute == 0) "$h12" else "$h12:${"%02d".format(minute)}"
        return "$part $time बजे"
    }

    fun durationEn(seconds: Int): String {
        fun part(n: Int, unit: String) = if (n > 0) "$n $unit${if (n > 1) "s" else ""}" else null
        return listOfNotNull(part(seconds / 3600, "hour"), part(seconds % 3600 / 60, "minute"), part(seconds % 60, "second"))
            .joinToString(" ")
    }

    fun durationHi(seconds: Int): String {
        fun part(n: Int, unit: String) = if (n > 0) "$n $unit" else null
        return listOfNotNull(part(seconds / 3600, "घंटे"), part(seconds % 3600 / 60, "मिनट"), part(seconds % 60, "सेकंड"))
            .joinToString(" ")
    }
}
