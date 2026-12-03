package com.crushlauncher.ui.widgets

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/**
 * One shared ticker, hard terminal steps only: [spin] 0..7 (dot-matrix ring head) every 100 ms, [cursor] on/off every 530 ms, [slow] on/off every 700 ms (needs-input blink).
 * Each is a derived state, so a reader recomposes only when its own step changes. [reduce]: system animations are off.
 */
class ClaudeMotion(val spin: State<Int>, val cursor: State<Boolean>, val slow: State<Boolean>, val reduce: Boolean)

/** The ticker runs only while [active]; otherwise (or with animations removed) everything rests at step 0 (cursor and blink on). */
@Composable
fun rememberClaudeMotion(active: Boolean): ClaudeMotion {
    val context = LocalContext.current
    val reduce = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val t = remember { mutableLongStateOf(0L) }
    if (!reduce && active) LaunchedEffect(Unit) {
        val start = SystemClock.uptimeMillis()
        while (true) { t.longValue = SystemClock.uptimeMillis() - start; delay(40) }
    }
    return remember(reduce) {
        ClaudeMotion(
            derivedStateOf { ((t.longValue / 100) % 8).toInt() },
            derivedStateOf { (t.longValue / 530) % 2 == 0L },
            derivedStateOf { (t.longValue / 700) % 2 == 0L },
            reduce,
        )
    }
}
