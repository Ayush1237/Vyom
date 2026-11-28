package app.voiceagent.core

/** What else is happening on the phone, so Vyom can step aside by herself instead of getting in the way. */
data class Situation(
    /** A phone, WhatsApp or video call is ringing or going on. */
    val inCall: Boolean = false,
    /** Another app is using the microphone (voice note, recording, video, voice typing, another assistant). */
    val otherAppRecording: Boolean = false,
    val batterySaver: Boolean = false,
    val batteryPercent: Int = 100,
    val charging: Boolean = false,
)

/** Why the wake word listener is resting right now. */
enum class WakePause { NONE, CALL, RECORDING, BATTERY }

/** The rules for stepping aside. Kept here, without Android, so they are tested. */
object SituationPolicy {
    /** At or below this battery level (when not charging) the wake word rests. */
    const val LOW_BATTERY = 10

    fun wakePause(s: Situation, smartPause: Boolean, saveBattery: Boolean): WakePause = when {
        smartPause && s.inCall -> WakePause.CALL
        smartPause && s.otherAppRecording -> WakePause.RECORDING
        saveBattery && !s.charging && (s.batterySaver || s.batteryPercent <= LOW_BATTERY) -> WakePause.BATTERY
        else -> WakePause.NONE
    }

    /** She never talks over a call: replies are shown and confirmed with a vibration instead. */
    fun speakAloud(s: Situation, smartPause: Boolean): Boolean = !(smartPause && s.inCall)

    /**
     * Holding volume-down talks to Vyom, except where people hold it for the volume itself:
     * while music or a video plays, during a call, and in the camera (where it takes photos).
     */
    fun volumeKeyTalks(musicPlaying: Boolean, inCall: Boolean, cameraOpen: Boolean): Boolean =
        !musicPlaying && !inCall && !cameraOpen
}

/**
 * Apps that refuse to work while a screen-control (accessibility) app is on: UPI and payment apps,
 * banks, trading, wallets and government ID apps. They do this to stop fraud, and they cannot tell
 * Vyom apart from a harmful app, so Vyom turns her phone control off while one is open and turns it
 * back on afterwards. UPI apps on the phone are also found automatically ("upi://pay" handlers).
 */
object SensitiveApps {
    val KNOWN = setOf(
        // UPI and wallets
        "com.phonepe.app", "com.google.android.apps.nbu.paisa.user", "net.one97.paytm", "in.org.npci.upiapp",
        "com.dreamplug.androidapp", "com.mobikwik_new", "com.freecharge.android", "money.super.payments",
        "com.naviapp", "com.enstage.wibmo.hdfc", "com.google.android.apps.walletnfcrel",
        // Banks
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.sbi.upi", "com.csam.icici.bank.imobile",
        "com.snapwork.hdfc", "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect",
        "com.canarabank.mobility", "com.infrasoft.uboi",
        // Trading
        "com.zerodha.kite3", "com.nextbillion.groww", "in.upstox.app", "com.msf.angelmobile",
        // Government ID
        "in.gov.uidai.mAadhaarPlus", "com.digilocker.android",
    )

    /** Never paused for, even though some of them can also take UPI payments. */
    val NEVER = setOf(
        "app.voiceagent", "com.whatsapp", "com.whatsapp.w4b", "com.android.systemui", "com.android.settings",
        "com.google.android.googlequicksearchbox", "in.amazon.mShop.android.shopping", "com.flipkart.android",
    )

    /** The apps to step aside for: known + UPI apps found on the phone + the owner's additions, minus removals. */
    fun build(upiApps: Collection<String>, added: Collection<String>, removed: Collection<String>): Set<String> =
        (KNOWN + upiApps - NEVER + added) - removed.toSet()
}
