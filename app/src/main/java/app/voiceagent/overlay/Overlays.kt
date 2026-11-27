package app.voiceagent.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Small floating card with the animated orb and the current step, shown over other apps
 * while she works ("Sending xyz.pdf to Ayush…"). It never takes touches, so it never blocks
 * the app underneath. Uses the phone-control (Accessibility) window type: no extra permission.
 */
class TaskOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var label: TextView? = null
    private var orb: OrbView? = null

    val isShowing: Boolean get() = root != null

    fun show(text: String, animated: Boolean) {
        if (root == null) {
            val orbView = OrbView(context).apply { animating = animated }
            val textView = TextView(context).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                maxLines = 2
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(18), dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(32).toFloat()
                    setColor(Color.argb(232, 22, 12, 46))
                    setStroke(dp(1), Color.argb(140, 139, 92, 246))
                }
                addView(orbView, LinearLayout.LayoutParams(dp(52), dp(52)))
                addView(textView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(10)
                })
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(56)
            }
            try {
                windows.addView(card, params)
            } catch (e: Exception) {
                return
            }
            root = card
            label = textView
            orb = orbView
        }
        orb?.animating = animated
        label?.text = text
    }

    fun hide() {
        root?.let {
            try {
                windows.removeView(it)
            } catch (e: Exception) {
                // Already gone.
            }
        }
        root = null
        label = null
        orb = null
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}

/** Numbered badges over every tappable item, for "show numbers" then "tap 7". */
class NumberOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: View? = null

    fun show(boxes: List<Rect>) {
        hide()
        val badgeView = object : View(context) {
            private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 214, 0) }
            private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = dp(1.5f)
            }
            private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = dp(14f)
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }
            private val location = IntArray(2)

            override fun onDraw(canvas: Canvas) {
                getLocationOnScreen(location)
                val radius = dp(13f)
                boxes.forEachIndexed { i, box ->
                    val x = box.left - location[0] + radius
                    val y = box.top - location[1] + radius
                    canvas.drawCircle(x, y, radius, fill)
                    canvas.drawCircle(x, y, radius, border)
                    canvas.drawText("${i + 1}", x, y + text.textSize / 3f, text)
                }
            }
        }.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            windows.addView(badgeView, params)
            view = badgeView
        } catch (e: Exception) {
            view = null
        }
    }

    fun hide() {
        view?.let {
            try {
                windows.removeView(it)
            } catch (e: Exception) {
                // Already gone.
            }
        }
        view = null
    }

    private fun dp(value: Float): Float = value * context.resources.displayMetrics.density
}

/**
 * Screen curtain: blacks out the whole screen so people nearby cannot read it, while touches,
 * gestures and screen readers keep working underneath (it never takes touches).
 */
class CurtainOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: View? = null

    val isShowing: Boolean get() = view != null

    fun show(): Boolean {
        if (view != null) return true
        val black = View(context).apply {
            setBackgroundColor(Color.BLACK)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            screenBrightness = 0.01f
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        return try {
            windows.addView(black, params)
            view = black
            true
        } catch (e: Exception) {
            false
        }
    }

    fun hide() {
        view?.let {
            try {
                windows.removeView(it)
            } catch (e: Exception) {
                // Already gone.
            }
        }
        view = null
    }
}
