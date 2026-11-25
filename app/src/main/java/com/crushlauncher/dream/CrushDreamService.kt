package com.crushlauncher.dream

import android.graphics.Color
import android.service.dreams.DreamService
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextClock

/** Stub: black screen with the time. Another agent replaces it. */
class CrushDreamService : DreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val clock = TextClock(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 72f)
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
        }
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(clock, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            },
        )
    }
}
