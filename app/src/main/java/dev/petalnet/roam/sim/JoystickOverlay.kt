package dev.petalnet.roam.sim

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.os.Build
import dev.petalnet.roam.geo.Joystick
import dev.petalnet.roam.geo.Stick
import kotlin.math.hypot
import kotlin.math.min

/**
 * The floating joystick, drawn over other apps. Drag the knob to move; drag the small grip
 * above the pad to reposition it.
 */
@SuppressLint("ViewConstructor")
class JoystickOverlay(context: Context, private val onStick: (Stick) -> Unit) : View(context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = resources.displayMetrics.density
    private val padSize = (168 * density).toInt()
    private val grip = 28 * density
    private val params = WindowManager.LayoutParams(
        padSize, padSize + grip.toInt(),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        // Right edge, a third of the way down: clear of most apps' bottom controls and of Roam's own panel.
        x = resources.displayMetrics.widthPixels - padSize - (16 * density).toInt()
        y = resources.displayMetrics.heightPixels / 3
    }

    // The wallpaper-derived accent on Android 12+, like the app's dynamic colour scheme.
    private val accent = if (Build.VERSION.SDK_INT >= 31) context.getColor(android.R.color.system_accent1_300) else 0xFFD0BCFF.toInt()
    private val padPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 28, 27, 31) }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * density; color = Color.argb(200, 255, 255, 255) }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val gripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 255, 255, 255); strokeWidth = 4 * density; strokeCap = Paint.Cap.ROUND }

    private var knobX = 0f
    private var knobY = 0f
    private var dragging = false
    private var moving = false
    private var lastRawX = 0f
    private var lastRawY = 0f

    init {
        contentDescription = "Roam joystick"
    }

    fun show() = wm.addView(this, params)

    fun hide() = runCatching { wm.removeView(this) }

    private val cx get() = width / 2f
    private val cy get() = grip + (height - grip) / 2f
    private val radius get() = min(width, (height - grip).toInt()) / 2f - 4 * density
    private val knobRadius get() = radius * 0.36f

    override fun onDraw(canvas: Canvas) {
        canvas.drawLine(cx - 18 * density, grip / 2, cx + 18 * density, grip / 2, gripPaint)
        canvas.drawCircle(cx, cy, radius, padPaint)
        canvas.drawCircle(cx, cy, radius, ringPaint)
        canvas.drawCircle(cx + knobX, cy + knobY, knobRadius, knobPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                moving = e.y < grip
                dragging = !moving
                lastRawX = e.rawX
                lastRawY = e.rawY
                if (dragging) knob(e)
            }
            MotionEvent.ACTION_MOVE -> if (moving) {
                params.x += (e.rawX - lastRawX).toInt()
                params.y += (e.rawY - lastRawY).toInt()
                lastRawX = e.rawX
                lastRawY = e.rawY
                wm.updateViewLayout(this, params)
            } else if (dragging) knob(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                moving = false
                knobX = 0f
                knobY = 0f
                onStick(Stick.IDLE)
                invalidate()
            }
        }
        return true
    }

    private fun knob(e: MotionEvent) {
        val dx = e.x - cx
        val dy = e.y - cy
        val r = radius - knobRadius
        val d = hypot(dx, dy)
        val scale = if (d > r) r / d else 1f
        knobX = dx * scale
        knobY = dy * scale
        onStick(Joystick.read(dx, dy, r))
        invalidate()
    }
}
