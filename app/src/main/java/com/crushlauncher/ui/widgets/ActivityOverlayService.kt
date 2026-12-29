package com.crushlauncher.ui.widgets

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.crushlauncher.R
import com.crushlauncher.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.math.roundToInt

private fun Prefs.overlayEnabledFlow(allowed: Boolean) = combine(
    string(PREF_CLAUDE_ON, "0"), string(PREF_ACTIVITY_OVERLAY, "smart"),
    string(PREF_CLAUDE_HOST, ""), string(PREF_CLAUDE_TOKEN, ""),
) { on, mode, host, token -> overlayEnabled(on, mode, host, token, allowed) }.distinctUntilChanged()

/** Package replacement stops the old service even when another app stays in front. */
class OverlayUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || !Settings.canDrawOverlays(context)) return
        val app = context.applicationContext
        val result = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                if (withTimeout(6000L) { Prefs(app).overlayEnabledFlow(allowed = true).first() }) {
                    app.startForegroundService(Intent(app, ActivityOverlayService::class.java))
                }
            } catch (_: Exception) {
                // The launcher retries on resume if the device declined a background start.
                ActivityOverlayService.unavailable.value = true
            } finally {
                result.finish()
            }
        }
    }
}

/** One passive window, only outside Crush. The foreground Home poller stops on ON_STOP. */
class ActivityOverlayService : Service() {
    companion object {
        private const val CHANNEL = "activity-monitor"
        // After an update or service restart, Home may never have been created in this process.
        private val away = MutableStateFlow(true)
        internal val permission = MutableStateFlow(false)
        internal val unavailable = MutableStateFlow(false)

        fun bindToLauncher(activity: ComponentActivity) {
            val prefs = Prefs(activity)
            val service = Intent(activity, ActivityOverlayService::class.java)
            activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) { away.value = false }
                override fun onStop(owner: LifecycleOwner) { away.value = true }
            })
            // Recheck preferences and permission whenever the launcher returns.
            activity.lifecycleScope.launch {
                activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    permission.value = Settings.canDrawOverlays(activity)
                    prefs.overlayEnabledFlow(permission.value).collect { enabled ->
                        unavailable.value = false
                        if (enabled) {
                            runCatching { activity.startForegroundService(service) }
                                .onFailure { unavailable.value = true }
                        } else activity.stopService(service)
                    }
                }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private var chip: ActivityIsland? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(
            CHANNEL, "Activity overlay", NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) })
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_activity_monitor)
            .setContentTitle("Crush activity overlay")
            .setContentText("Monitoring the paired hub. Turn off in Home settings under Activity.")
            .setOngoing(true).setOnlyAlertOnce(true).build()
        startForeground(101, notification)
        val prefs = Prefs(this)
        val power = getSystemService(PowerManager::class.java)
        val lock = getSystemService(KeyguardManager::class.java)
        scope.launch {
            away.collectLatest { outside ->
                if (!outside) {
                    show(emptyList())
                    return@collectLatest
                }
                val mode = prefs.string(PREF_ACTIVITY_OVERLAY, "smart").first()
                val host = prefs.string(PREF_CLAUDE_HOST, "").first()
                val token = prefs.string(PREF_CLAUDE_TOKEN, "").first()
                if (!overlayEnabled(prefs.string(PREF_CLAUDE_ON, "0").first(), mode, host, token, Settings.canDrawOverlays(this@ActivityOverlayService))) {
                    stopSelf()
                    return@collectLatest
                }
                val previewMode = prefs.string(PREF_DECISION_PREVIEW, "choices").first()
                var alerts = ActivityAlerts(ClaudeData.sessions.value, previewMode)
                while (isActive) {
                    if (!Settings.canDrawOverlays(this@ActivityOverlayService)) {
                        permission.value = false
                        hide()
                        stopSelf()
                        return@collectLatest
                    }
                    if (!power.isInteractive || lock.isKeyguardLocked) {
                        hide()
                        alerts = ActivityAlerts(emptyList(), previewMode)
                    } else {
                        ClaudeData.refresh(true, host, token)
                        if (!away.value) return@collectLatest
                        if (!power.isInteractive || lock.isKeyguardLocked) {
                            hide()
                        } else if (!ClaudeData.online.value) {
                            show(emptyList())
                        } else {
                            val alert = alerts.update(ClaudeData.sessions.value, mode == "live", SystemClock.elapsedRealtime())
                            show(alert, alerts.newRequest)
                        }
                    }
                    delay(CLAUDE_POLL_MS)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun show(alerts: List<ActivityAlert>, newRequest: ActivitySource? = null) {
        chip?.let { current ->
            current.display(alerts, newRequest) { if (chip === current) hide() }
            return
        }
        if (alerts.isEmpty()) return
        val row = ActivityIsland(this)
        val params = WindowManager.LayoutParams(
            dp(ISLAND_WINDOW_WIDTH_DP), dp(118),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(22)
            y = dp(18)
            title = "Crush activity"
        }
        try {
            windows.addView(row, params)
            chip = row
            row.display(alerts)
        } catch (_: RuntimeException) {
            // Permission may disappear between canDrawOverlays and addView.
            unavailable.value = true
            stopSelf()
        }
    }

    private fun hide() {
        chip?.let { runCatching { windows.removeViewImmediate(it) } }
        chip = null
    }

    override fun onDestroy() {
        scope.cancel()
        hide()
        super.onDestroy()
    }
}
