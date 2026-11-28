package app.voiceagent.core

enum class GlobalAction { BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, LOCK_SCREEN, SCREENSHOT }

enum class VolumeChange { UP, DOWN, MUTE }

enum class ScrollDirection { UP, DOWN }

enum class SystemTarget { WIFI, BLUETOOTH, MOBILE_DATA, AIRPLANE_MODE, HOTSPOT, DO_NOT_DISTURB, SILENT }

/** What she understood. Anything the fast router cannot map becomes [AskBrain] for the LLM. */
sealed interface Command {
    data class OpenApp(val appName: String) : Command
    data class Global(val action: GlobalAction) : Command
    data class Call(val contact: String) : Command

    /** [contact] null = the person from the previous step ("send him ..."). */
    data class SendMessage(val contact: String?, val text: String, val viaWhatsApp: Boolean) : Command
    data class OpenChat(val contact: String?) : Command
    data class SendFile(val contact: String?, val fileName: String) : Command
    data class TypeText(val text: String) : Command

    data class SetAlarm(val hour: Int, val minute: Int) : Command
    data class SetTimer(val seconds: Int) : Command
    data class Torch(val on: Boolean) : Command
    data class Volume(val change: VolumeChange) : Command
    data class SystemToggle(val target: SystemTarget, val on: Boolean) : Command
    data class TapText(val text: String) : Command
    data class TapNumber(val number: Int) : Command
    data class ShowNumbers(val show: Boolean) : Command
    data class Scroll(val direction: ScrollDirection) : Command
    data object ReadScreen : Command

    /** "Control chalu karo": turn phone control back on after Vyom stepped aside for a payment app. */
    data object ResumeControl : Command
    data object ReadNotifications : Command
    data object BatteryStatus : Command
    data object TimeNow : Command
    data class ToggleFeature(val flag: FeatureFlag, val on: Boolean) : Command

    /** Emergency: [start] = send SOS to trusted contacts, false = "I'm safe". */
    data class Sos(val start: Boolean) : Command
    data class Remember(val fact: String) : Command
    data object Recall : Command
    data class Forget(val fact: String?) : Command
    data class ScreenCurtain(val on: Boolean) : Command
    data object CameraRead : Command
    data object DescribeScene : Command

    /** Several steps done one after another, e.g. open WhatsApp, open a chat, send a file. */
    data class Task(val steps: List<Command>) : Command
    data class AskBrain(val text: String) : Command
}
