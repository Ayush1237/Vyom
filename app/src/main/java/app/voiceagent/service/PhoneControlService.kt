package app.voiceagent.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.GlobalAction
import app.voiceagent.core.ScrollDirection
import app.voiceagent.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The assistant's hands: reads the screen and taps, scrolls and presses system buttons.
 * Also listens for the volume-down long press that starts a conversation.
 * Turned on once by the user in Settings > Accessibility.
 * Security: it only acts on commands from our own app, never from other apps.
 */
class PhoneControlService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile
    private var volumeTrigger = false
    private var longPressFired = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        scope.launch {
            SettingsRepository(this@PhoneControlService).flags.collect { flags ->
                volumeTrigger = flags[FeatureFlag.MASTER] == true && flags[FeatureFlag.VOLUME_KEY_TRIGGER] == true
            }
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    /**
     * Hold volume-down for about half a second = talk to her (also interrupts her if she is speaking).
     * A short press still lowers the volume as usual.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!volumeTrigger || event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) longPressFired = false
                val held = event.eventTime - event.downTime
                if (!longPressFired && held >= LONG_PRESS_MS) {
                    longPressFired = true
                    AssistantService.instance?.listenNow()
                }
            }
            KeyEvent.ACTION_UP -> {
                if (!longPressFired) {
                    getSystemService(AudioManager::class.java).adjustSuggestedStreamVolume(
                        AudioManager.ADJUST_LOWER,
                        AudioManager.USE_DEFAULT_STREAM_TYPE,
                        AudioManager.FLAG_SHOW_UI,
                    )
                }
            }
        }
        return true
    }

    fun global(action: GlobalAction): Boolean = performGlobalAction(
        when (action) {
            GlobalAction.BACK -> GLOBAL_ACTION_BACK
            GlobalAction.HOME -> GLOBAL_ACTION_HOME
            GlobalAction.RECENTS -> GLOBAL_ACTION_RECENTS
            GlobalAction.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            GlobalAction.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            GlobalAction.LOCK_SCREEN -> GLOBAL_ACTION_LOCK_SCREEN
            GlobalAction.SCREENSHOT -> GLOBAL_ACTION_TAKE_SCREENSHOT
        },
    )

    /** Taps the first visible item whose text or label contains [text], e.g. "Send". */
    fun tapText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findFirst(root) { node ->
            node.isVisibleToUser && labelOf(node)?.contains(text, ignoreCase = true) == true
        } ?: return false
        var node: AccessibilityNodeInfo? = target
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    fun scroll(direction: ScrollDirection): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findFirst(root) { it.isScrollable } ?: return false
        val action = if (direction == ScrollDirection.DOWN) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        return scrollable.performAction(action)
    }

    /** Everything readable on screen, top to bottom, for "read the screen". */
    fun readScreen(maxItems: Int = 40): String {
        val root = rootInActiveWindow ?: return ""
        val parts = mutableListOf<String>()
        collect(root, parts, maxItems)
        return parts.distinct().joinToString(". ")
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, max: Int) {
        if (out.size >= max) return
        if (node.isVisibleToUser) {
            labelOf(node)?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collect(it, out, max) }
        }
    }

    private fun findFirst(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findFirst(child, predicate)?.let { return it }
        }
        return null
    }

    private fun labelOf(node: AccessibilityNodeInfo): String? =
        node.text?.toString() ?: node.contentDescription?.toString()

    companion object {
        private const val LONG_PRESS_MS = 500L

        /** The running service, or null if the user has not turned on phone control. */
        @Volatile
        var instance: PhoneControlService? = null
            private set
    }
}
