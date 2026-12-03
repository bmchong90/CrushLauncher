package com.crushlauncher.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.crushlauncher.BuildConfig
import com.crushlauncher.data.Prefs
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val version: String, val notes: String, val apkUrl: String, val sizeBytes: Long) : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    /** Automatic updates stored and verified the apk; only the install is left. */
    data class Ready(val version: String) : UpdateState
    data object Installing : UpdateState
    data class Failed(val message: String) : UpdateState
}

object Updater {
    private const val LATEST_URL = "https://api.github.com/repos/bmchong90/CrushLauncher-releases/releases/latest"
    private const val INSTALL_WAIT_MS = 5L * 60 * 1000
    private const val ACTION_RESULT = "com.crushlauncher.update.INSTALL_RESULT"

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private val busy = Mutex()
    // Process level: leaving the settings screen must not cancel a check or install and strand the state.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var checkFail = 0L
    @Volatile private var lastCheck = 0L // in memory, so a restart checks again and the badge comes back

    const val PREF_AUTO = "updates.auto"
    private class Staged(val info: UpdateState.Available, val file: File)
    // All in memory on purpose: a restart forgets a declined prompt and re-downloads rather than trusting an old file.
    @Volatile private var staged: Staged? = null
    @Volatile private var declined: String? = null
    @Volatile private var lastFail = Long.MIN_VALUE / 2
    @Volatile private var appContext: Context? = null

    /** Called whenever Home is resumed: the periodic check, then the automatic download or install prompt if enabled. */
    fun onHomeResumed(context: Context) {
        appContext = context.applicationContext
        check()
        scope.launch { autoTick() }
    }

    private suspend fun autoTick() {
        val app = appContext ?: return
        val s = _state.value
        if (s !is UpdateState.Available && s !is UpdateState.Ready) return // not busy, not failed, not current
        val auto = Prefs(app).string(PREF_AUTO, "true").first() == "true"
        val have = staged?.takeIf { it.file.exists() }?.info?.version
        val step = autoStep(
            auto, canInstall(app), (s as? UpdateState.Available)?.version, have, declined, lastFail, System.currentTimeMillis(),
        )
        when (step) {
            AutoStep.Download -> autoDownload(app, s as UpdateState.Available)
            AutoStep.Prompt -> staged?.let { declined = it.info.version; downloadAndInstall(app) } // marked before: once per version
            AutoStep.None -> {}
        }
    }

    private fun autoDownload(app: Context, info: UpdateState.Available) {
        if (!busy.tryLock()) return
        scope.launch { try {
            _state.value = UpdateState.Downloading(0f)
            val file = withContext(Dispatchers.IO) { download(app, info) }
            staged = Staged(info, file)
            _state.value = UpdateState.Ready(info.version)
        } catch (e: Exception) {
            lastFail = System.currentTimeMillis() // silent in the background: back to Available, retry after the backoff
            _state.value = info
        } finally {
            busy.unlock()
        } }
    }

    /** Cheap to call often: unless [force], GitHub is asked at most every 6 hours. */
    fun check(force: Boolean = false) {
        val s = _state.value
        if (s is UpdateState.Downloading || s is UpdateState.Installing || s is UpdateState.Checking) return
        val now = System.currentTimeMillis()
        if (!force && !checkDue(now, lastCheck, checkFail)) return
        _state.value = UpdateState.Checking
        scope.launch { try {
            val body = withContext(Dispatchers.IO) { httpGetText(LATEST_URL) }
            val release = parseRelease(body)
            val found = if (release != null && isNewer(release.tag, BuildConfig.VERSION_NAME)) {
                UpdateState.Available(release.tag.removePrefix("v"), release.notes, release.apkUrl, release.sizeBytes)
            } else null
            // The stored file stays "ready" when the same version is found again.
            _state.value = when {
                found == null -> UpdateState.UpToDate
                staged?.takeIf { it.file.exists() }?.info?.version == found.version -> UpdateState.Ready(found.version)
                else -> found
            }
            lastCheck = now
            autoTick() // right after the periodic check
        } catch (e: Exception) {
            // Silent in the background: go back to what we showed before.
            checkFail = now // offline or rate-limited (60 req/h): don't retry on every Home resume
            _state.value = if (force) UpdateState.Failed("Could not check for updates: ${e.message ?: "network error"}") else s
        } }
    }

    fun downloadAndInstall(context: Context) {
        val app = context.applicationContext
        val s = _state.value
        val info = (s as? UpdateState.Available) ?: (s as? UpdateState.Ready)?.let { staged?.info } ?: return
        if (!busy.tryLock()) return
        scope.launch { try {
            if (!canInstall(app)) return@launch // stays Available; the settings screen shows the "Allow installs" hint
            val stored = staged?.takeIf { it.info.version == info.version && it.file.exists() }
            val apk = stored?.file ?: run {
                _state.value = UpdateState.Downloading(0f)
                withContext(Dispatchers.IO) { download(app, info) }
            }
            _state.value = UpdateState.Installing
            staged = null // install() deletes the file whatever the outcome
            install(app, apk)
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(e.message ?: "Update failed")
        } finally {
            busy.unlock()
        } }
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the "install unknown apps" page for this app; falls back to broader settings pages. */
    fun openInstallSettings(context: Context) {
        val attempts = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in attempts) {
            if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }
    }

    private fun httpGetText(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "CrushLauncher")
            if (c.responseCode == 404) return "{}" // no release published yet: parses to "up to date"
            if (c.responseCode != 200) error("GitHub answered ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Follows redirects by hand so every hop can be checked against the host allowlist. */
    private suspend fun download(context: Context, info: UpdateState.Available): File {
        val dir = File(context.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "update.apk")
        var url = info.apkUrl
        repeat(6) {
            if (!isAllowedDownloadUrl(url)) error("Refusing to download from an untrusted address")
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("User-Agent", "CrushLauncher")
                val code = c.responseCode
                if (code in 300..399) {
                    url = URL(URL(url), c.getHeaderField("Location") ?: error("Bad redirect")).toString()
                    return@repeat
                }
                if (code != 200) error("Download failed (HTTP $code)")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
                var done = 0L
                var lastPct = -1
                c.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val pct = if (total > 0) (done * 100 / total).toInt().coerceAtMost(100) else 0
                            if (pct != lastPct) { lastPct = pct; _state.value = UpdateState.Downloading(pct / 100f) }
                        }
                    }
                }
                if (total > 0 && done != total) error("Download was incomplete")
                return file
            } finally {
                c.disconnect()
            }
        }
        error("Too many redirects")
    }

    // Android itself rejects an APK signed with a different key than the installed app: that is the integrity check.
    private suspend fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(apk.length())
        val sessionId = installer.createSession(params)
        val result = CompletableDeferred<Unit>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION")
                        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        runCatching { confirm?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                            .onFailure { _state.value = UpdateState.Failed("Could not open the install prompt"); result.complete(Unit) }
                    }
                    PackageInstaller.STATUS_SUCCESS -> result.complete(Unit) // the app is normally restarted by the system
                    else -> {
                        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        _state.value = UpdateState.Failed(installFailure(msg))
                        result.complete(Unit)
                    }
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION_RESULT), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            installer.openSession(sessionId).use { session ->
                withContext(Dispatchers.IO) {
                    apk.inputStream().use { input ->
                        session.openWrite("update.apk", 0, apk.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                }
                // The system fills in status extras, so the PendingIntent must be mutable on API 31+.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val pi = PendingIntent.getBroadcast(
                    context, sessionId, Intent(ACTION_RESULT).setPackage(context.packageName), flags,
                )
                session.commit(pi.intentSender)
            }
            withTimeoutOrNull(INSTALL_WAIT_MS) { result.await() } ?: error("The install was not confirmed. Check for updates to try again.")
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
            apk.delete()
        }
    }

    private fun installFailure(msg: String?): String = when {
        msg != null && msg.contains("INCONSISTENT_CERTIFICATES", true) ->
            "Update was signed with a different key than the installed app. Uninstall and reinstall once."
        else -> "Install failed${msg?.let { ": $it" } ?: ""}"
    }
}

internal const val CHECK_RETRY_MS = 15L * 60 * 1000

/** A check is due unless the last success was under 6 h ago or the last failed attempt under 15 min ago. */
internal fun checkDue(now: Long, lastOk: Long, lastFail: Long) =
    now - lastOk !in 0 until 6L * 60 * 60 * 1000 && now - lastFail !in 0 until CHECK_RETRY_MS
