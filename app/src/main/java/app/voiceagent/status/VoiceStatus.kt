package app.voiceagent.status

import kotlinx.coroutines.flow.MutableStateFlow

enum class VoiceState { OFF, IDLE, LISTENING, THINKING, SPEAKING, WORKING }

/** Live status shared by the background service, the overlay and the screen. */
object VoiceStatus {
    val state = MutableStateFlow(VoiceState.OFF)

    /** What she is hearing right now, updated as you speak. */
    val heard = MutableStateFlow("")

    /** Her last reply, shown on screen (and the only output in silent mode). */
    val reply = MutableStateFlow("")

    /** The step of a multi-step task she is doing right now, e.g. "Sending xyz.pdf to Ayush". */
    val step = MutableStateFlow("")
}
