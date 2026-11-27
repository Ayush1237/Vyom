package app.voiceagent.core

enum class GlobalAction { BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, LOCK_SCREEN, SCREENSHOT }

enum class VolumeChange { UP, DOWN, MUTE }

enum class ScrollDirection { UP, DOWN }

enum class SystemTarget { WIFI, BLUETOOTH, MOBILE_DATA, AIRPLANE_MODE, HOTSPOT, DO_NOT_DISTURB, SILENT }

/** What the fast router understood. Anything it cannot map becomes [AskBrain] for the LLM. */
sealed interface Command {
    data class OpenApp(val appName: String) : Command
    data class Global(val action: GlobalAction) : Command
    data class Call(val contact: String) : Command
    data class SendMessage(val contact: String, val text: String, val viaWhatsApp: Boolean) : Command
    data class SetAlarm(val hour: Int, val minute: Int) : Command
    data class SetTimer(val seconds: Int) : Command
    data class Torch(val on: Boolean) : Command
    data class Volume(val change: VolumeChange) : Command
    data class SystemToggle(val target: SystemTarget, val on: Boolean) : Command
    data class TapText(val text: String) : Command
    data class TapNumber(val number: Int) : Command
    data class Scroll(val direction: ScrollDirection) : Command
    data object ReadScreen : Command
    data object BatteryStatus : Command
    data object TimeNow : Command
    data class ToggleFeature(val flag: FeatureFlag, val on: Boolean) : Command
    data class AskBrain(val text: String) : Command
}
