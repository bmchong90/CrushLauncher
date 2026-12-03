package com.crushlauncher.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Generic core of [mergeApps]: dedupe by [key] (first list wins), sort by [label] ignoring case. */
internal fun <T> mergeBy(first: List<T>, second: List<T>, key: (T) -> String, label: (T) -> String): List<T> =
    (first + second).distinctBy(key).sortedBy { label(it).lowercase() }

/** TV entries win over plain launcher entries for the same package. */
fun mergeApps(tv: List<AppEntry>, phone: List<AppEntry>): List<AppEntry> =
    mergeBy(tv, phone, { it.packageName }, { it.label })

class AppRepository(context: Context) {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pkg = i.data?.schemeSpecificPart // the caches are keyed by package
            if (pkg == null) { artCache.evictAll(); iconCache.evictAll(); phoneIconCache.evictAll() }
            else { artCache.remove(pkg); iconCache.remove(pkg); phoneIconCache.remove(pkg) }
            refresh()
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        this.context.registerReceiver(receiver, filter)
        refresh()
    }

    fun close() { context.unregisterReceiver(receiver); scope.cancel() }

    private var loading: Job? = null

    private fun refresh() {
        loading?.cancel() // a newer package event supersedes a load in flight
        loading = scope.launch {
            val list = runCatching { load() }.getOrNull() ?: return@launch // keep the old list
            ensureActive() // a superseded load must not overwrite the newer one
            // AppEntry holds an Intent (no equals): compare the visible fields so a no-op package event does not re-emit.
            fun List<AppEntry>.sig() = map { listOf(it.packageName, it.label, it.isTvApp, it.launchIntent.component) } // an update can rename the launch activity
            if (list.sig() != _apps.value.sig()) _apps.value = list
        }
    }

    private fun load(): List<AppEntry> {
        val pm = context.packageManager
        fun query(category: String, isTv: Boolean): List<AppEntry> {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            return pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != context.packageName }
                .map { it.toEntry(pm, category, isTv) }
        }
        return mergeApps(
            tv = query(Intent.CATEGORY_LEANBACK_LAUNCHER, true),
            phone = query(Intent.CATEGORY_LAUNCHER, false),
        )
    }

    private fun ResolveInfo.toEntry(pm: PackageManager, category: String, isTv: Boolean) = AppEntry(
        packageName = activityInfo.packageName,
        label = loadLabel(pm).toString(),
        launchIntent = Intent(Intent.ACTION_MAIN).addCategory(category)
            .setClassName(activityInfo.packageName, activityInfo.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        isTvApp = isTv,
    )

    fun launch(app: AppEntry) {
        try {
            context.startActivity(app.launchIntent)
        } catch (e: Exception) { // gone, disabled or not exported: never take Home down with it
            Log.w("AppRepository", "Cannot launch ${app.packageName}", e)
        }
    }
}
