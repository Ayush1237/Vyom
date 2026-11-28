package app.voiceagent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Bundle
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.GlobalAction
import app.voiceagent.core.Lang
import app.voiceagent.core.Replies
import app.voiceagent.core.ScrollDirection
import app.voiceagent.core.SituationPolicy
import app.voiceagent.output.Feedback
import app.voiceagent.overlay.CurtainOverlay
import app.voiceagent.overlay.NumberOverlay
import app.voiceagent.overlay.TaskOverlay
import app.voiceagent.safety.PaymentGuard
import app.voiceagent.situation.SituationMonitor
import app.voiceagent.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The assistant's hands: reads the screen, taps, types, scrolls and presses system buttons,
 * and draws the task overlay and number badges. Also catches the volume-down long press.
 * Turned on once by the user in Settings > Accessibility.
 * Security: it only acts on commands from our own app, never from other apps.
 */
class PhoneControlService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var taskOverlay: TaskOverlay
    private lateinit var numberOverlay: NumberOverlay
    private lateinit var curtainOverlay: CurtainOverlay
    private var numbered: List<AccessibilityNodeInfo> = emptyList()

    @Volatile
    private var volumeTrigger = false
    private var longPressFired = false

    /** Whether this volume-down press is ours (decided when it goes down). */
    private var intercepting = false
    private var smartPause = true
    private var paymentSafe = true
    private var hindi = true

    /** The app on screen, from window changes. */
    @Volatile
    private var currentPackage: String? = null
    private var cameraApps: Set<String> = emptySet()

    /** Payment, UPI and bank apps that refuse to work while phone control is on. */
    @Volatile
    private var sensitiveApps: Set<String> = emptySet()
    private var steppingAside = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        taskOverlay = TaskOverlay(this)
        numberOverlay = NumberOverlay(this)
        curtainOverlay = CurtainOverlay(this)
        instance = this
        // Back on (by herself or switched on by the user) after stepping aside for a payment app.
        PaymentGuard.clearPaused(this)
        cameraApps = cameraPackages()
        val settings = SettingsRepository(this)
        scope.launch {
            settings.paymentAdded.combine(settings.paymentRemoved) { _, _ -> Unit }.collect {
                sensitiveApps = PaymentGuard.sensitiveApps(this@PhoneControlService)
                // Reconnected while a payment app is still open: step aside again straight away.
                val onScreen = rootInActiveWindow?.packageName?.toString()
                if (paymentSafe && onScreen != null && onScreen in sensitiveApps) stepAside(onScreen)
            }
        }
        scope.launch {
            // New UPI apps get installed now and then.
            while (true) {
                delay(REFRESH_APPS_MS)
                sensitiveApps = PaymentGuard.sensitiveApps(this@PhoneControlService)
                cameraApps = cameraPackages()
            }
        }
        scope.launch {
            // After a restart the system reconnects this service first: bring Vyom back too.
            if (settings.flags.first()[FeatureFlag.MASTER] == true && AssistantService.instance == null) {
                try {
                    startForegroundService(Intent(this@PhoneControlService, AssistantService::class.java))
                } catch (e: Exception) {
                    // Android refused in the background: one tap on this notification starts her.
                    AssistantService.postTapToStart(this@PhoneControlService)
                }
            }
        }
        scope.launch {
            settings.flags.collect { flags ->
                volumeTrigger = flags[FeatureFlag.MASTER] == true && flags[FeatureFlag.VOLUME_KEY_TRIGGER] == true
                smartPause = flags[FeatureFlag.SMART_PAUSE] != false
                paymentSafe = flags[FeatureFlag.PAYMENT_SAFE] != false
                hindi = flags[FeatureFlag.LANG_HINDI] != false || flags[FeatureFlag.LANG_HINGLISH] != false
            }
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        if (::taskOverlay.isInitialized) taskOverlay.hide()
        if (::numberOverlay.isInitialized) numberOverlay.hide()
        if (::curtainOverlay.isInitialized) curtainOverlay.hide()
        scope.cancel()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // The notification shade and keyboard come and go over the app; they are not "the app".
        if (pkg != SYSTEM_UI && !pkg.contains("inputmethod") && !pkg.contains("keyboard")) currentPackage = pkg
        if (paymentSafe && pkg in sensitiveApps) stepAside(pkg)
    }

    /**
     * A payment or bank app is open. Those apps refuse to work while any screen-control app is on,
     * so Vyom hides her overlays and switches her phone control off. Voice, calls, messages and
     * questions keep working; she switches control back on when the app is left.
     */
    private fun stepAside(pkg: String) {
        if (steppingAside) return
        steppingAside = true
        hideTask()
        hideNumbers()
        curtainOverlay.hide()
        PaymentGuard.markPaused(this, pkg)
        val auto = PaymentGuard.canAutoResume(this) && PaymentGuard.hasUsageAccess(this)
        val label = PaymentGuard.label(this, pkg)
        PaymentGuard.notifyPaused(this, label, auto)
        val feedback = Feedback.get(this)
        val now = System.currentTimeMillis()
        if (!auto && now - lastToldAt > TELL_AGAIN_MS) {
            // Tell the user once in a while how to bring her back; otherwise just a short buzz.
            lastToldAt = now
            feedback.say(Replies.paymentPaused(if (hindi) Lang.HI else Lang.EN, label, autoResume = false))
        } else {
            feedback.buzz()
        }
        disableSelf()
    }

    private fun cameraPackages(): Set<String> = listOf(
        Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA),
    ).flatMap { intent ->
        try {
            packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
        } catch (e: Exception) {
            emptyList()
        }
    }.toSet()

    override fun onInterrupt() = Unit

    /**
     * Hold volume-down for about half a second = talk to her (also interrupts her if she is speaking).
     * A short press still lowers the volume as usual.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!volumeTrigger || event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            // Leave the key alone where people hold it for the volume itself or to take photos.
            val audio = getSystemService(AudioManager::class.java)
            intercepting = !smartPause || SituationPolicy.volumeKeyTalks(
                musicPlaying = audio.isMusicActive,
                inCall = SituationMonitor.isCallMode(audio.mode),
                cameraOpen = currentPackage in cameraApps,
            )
        }
        if (!intercepting) return false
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
        return click(target)
    }

    /**
     * Waits up to [timeoutMs] for a button with one of [labels] or view [ids] to appear in an app
     * whose package starts with [packagePrefix], then taps it.
     */
    suspend fun waitAndTap(
        labels: List<String>,
        ids: List<String>,
        packagePrefix: String?,
        timeoutMs: Long,
        exact: Boolean = false,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val found = withContext(Dispatchers.Main) { findButton(labels, ids, packagePrefix, exact) }
            if (found != null && withContext(Dispatchers.Main) { click(found) }) return true
            delay(POLL_MS)
        }
        return false
    }

    private fun findButton(labels: List<String>, ids: List<String>, packagePrefix: String?, exact: Boolean): AccessibilityNodeInfo? {
        for (window in windows) {
            val root = window.root ?: continue
            val pkg = root.packageName?.toString()
            if (pkg == packageName) continue
            if (packagePrefix != null && pkg?.startsWith(packagePrefix) != true) continue
            for (id in ids) {
                root.findAccessibilityNodeInfosByViewId(id).firstOrNull { it.isVisibleToUser }?.let { return it }
            }
            findFirst(root) { node ->
                if (!node.isVisibleToUser) return@findFirst false
                val label = labelOf(node)?.trim() ?: return@findFirst false
                labels.any { wanted -> if (exact) label.equals(wanted, ignoreCase = true) else label.equals(wanted, ignoreCase = true) || label.startsWith("$wanted ", ignoreCase = true) }
            }?.let { return it }
        }
        return null
    }

    /** Types [text] into the focused text box (or the first one on screen). */
    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findFirst(root) { it.isEditable && it.isVisibleToUser }
            ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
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

    // ---- Task overlay ----

    /** Screen curtain on or off. */
    fun curtain(on: Boolean): Boolean = if (on) curtainOverlay.show() else {
        curtainOverlay.hide()
        true
    }

    fun showTask(text: String, animated: Boolean) = taskOverlay.show(text, animated)

    fun hideTask() = taskOverlay.hide()

    // ---- Number badges: "show numbers", then "tap 7" ----

    /** Numbers every tappable item on screen. Returns how many were numbered. */
    fun showNumbers(): Int {
        val root = rootInActiveWindow ?: return 0
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectClickable(root, nodes)
        numbered = nodes.take(MAX_NUMBERS)
        val boxes = numbered.map { Rect().also { r -> it.getBoundsInScreen(r) } }
        numberOverlay.show(boxes)
        return numbered.size
    }

    fun hideNumbers() {
        numberOverlay.hide()
        numbered = emptyList()
    }

    fun hasNumbers(): Boolean = numbered.isNotEmpty()

    /** Taps item [number] (1-based) from the last "show numbers". */
    fun tapNumber(number: Int): Boolean {
        val node = numbered.getOrNull(number - 1) ?: return false
        hideNumbers()
        return click(node)
    }

    private fun collectClickable(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        if (node.isVisibleToUser && (node.isClickable || node.isCheckable || node.isEditable)) {
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.width() > 8 && r.height() > 8) out += node
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collectClickable(it, out) }
    }

    // ---- Helpers ----

    /** Clicks the node or its nearest clickable parent; falls back to a real tap on its centre. */
    private fun click(target: AccessibilityNodeInfo): Boolean {
        var node: AccessibilityNodeInfo? = target
        while (node != null && !node.isClickable) node = node.parent
        if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        val r = Rect()
        target.getBoundsInScreen(r)
        if (r.isEmpty) return false
        val path = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, max: Int) {
        if (out.size >= max) return
        if (node.isVisibleToUser && !node.isPassword) {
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
        private const val REFRESH_APPS_MS = 15 * 60_000L
        private const val SYSTEM_UI = "com.android.systemui"
        private const val TELL_AGAIN_MS = 10 * 60_000L
        private const val LONG_PRESS_MS = 500L

        /** When she last explained how to bring her back after a payment app. */
        private var lastToldAt = 0L
        private const val POLL_MS = 150L
        private const val MAX_NUMBERS = 60

        /** The running service, or null if the user has not turned on phone control. */
        @Volatile
        var instance: PhoneControlService? = null
            private set
    }
}
