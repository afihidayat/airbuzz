package com.davort.airbuzz.feature

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import com.davort.airbuzz.engine
import com.davort.airbuzz.ui.MainActivity
import kotlin.math.abs

/**
 * Local feature build: the floating countdown Timer and Workouts show over other apps when "Display over other apps"
 * is allowed. A small dark pill, top right; drag to move it, tap to open AirBuzz on [openPage].
 */
class FloatingPill(private val context: Context, private val description: String, private val openPage: String) {
    private var view: TextView? = null

    var text: CharSequence
        get() = view?.text ?: ""
        set(value) { view?.text = value }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (view != null || !Settings.canDrawOverlays(context)) return
        val wm = context.getSystemService(WindowManager::class.java)
        val dp = context.resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.END; x = (16 * dp).toInt(); y = (96 * dp).toInt() }
        val v = TextView(context).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply { cornerRadius = 999f; setColor(0xE6141414.toInt()) }
            elevation = 6 * dp
            contentDescription = description
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        v.setOnTouchListener { view, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) + abs(dy) > 8 * dp) moved = true
                    // Gravity END: x grows leftwards.
                    params.x = (startX - dx).toInt(); params.y = (startY + dy).toInt()
                    if (moved) wm.updateViewLayout(view, params)
                }
                MotionEvent.ACTION_UP -> if (!moved) context.startActivity(Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN, openPage))
            }
            true
        }
        runCatching { wm.addView(v, params); view = v }
            .onFailure { context.engine.note("$description overlay not shown: ${it.message}") }
    }

    fun hide() {
        view?.let { v -> runCatching { context.getSystemService(WindowManager::class.java).removeView(v) } }
        view = null
    }
}
