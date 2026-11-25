package com.crushlauncher.update

import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

internal data class ReleaseInfo(val tag: String, val notes: String, val apkUrl: String, val sizeBytes: Long)

/** "v1.2.3" or "1.2.3" to numeric parts; null for anything else (pre-release suffixes count as garbage). */
internal fun parseVersion(s: String): List<Int>? {
    val parts = s.trim().removePrefix("v").removePrefix("V").split(".")
    val nums = parts.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    return nums
}

/** True only when both parse and [remote] is strictly greater; missing parts count as 0. */
internal fun isNewer(remote: String, local: String): Boolean {
    val r = parseVersion(remote) ?: return false
    val l = parseVersion(local) ?: return false
    for (i in 0 until maxOf(r.size, l.size)) {
        val d = r.getOrElse(i) { 0 }.compareTo(l.getOrElse(i) { 0 })
        if (d != 0) return d > 0
    }
    return false
}

/** Latest-release API JSON to the first `.apk` asset; null if there is no tag or no apk asset. */
internal fun parseRelease(json: String): ReleaseInfo? = runCatching {
    val o = Json.parseToJsonElement(json).jsonObject
    val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
    val asset = o["assets"]?.jsonArray?.map { it.jsonObject }
        ?.firstOrNull { it.str("name")?.endsWith(".apk", ignoreCase = true) == true } ?: return null
    val url = asset.str("browser_download_url") ?: return null
    ReleaseInfo(tag, o.str("body").orEmpty().trim(), url, asset["size"]?.jsonPrimitive?.longOrNull ?: -1L)
}.getOrNull()

private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull

internal enum class AutoStep { None, Download, Prompt }

internal const val DOWNLOAD_BACKOFF_MS = 6L * 60 * 60 * 1000

/**
 * What automatic updates do on a Home resume. [available] is a found, not yet downloaded version; [downloaded] is the
 * version already stored; [declined] is the version whose install prompt was already shown this run.
 */
internal fun autoStep(
    auto: Boolean, canInstall: Boolean, available: String?, downloaded: String?, declined: String?,
    lastFailMs: Long, nowMs: Long,
): AutoStep {
    if (!auto || !canInstall) return AutoStep.None
    // A newer version than the stored one wins over prompting for the old file.
    if (available != null && available != downloaded) {
        return if (nowMs - lastFailMs in 0 until DOWNLOAD_BACKOFF_MS) AutoStep.None else AutoStep.Download
    }
    return if (downloaded != null && downloaded != declined) AutoStep.Prompt else AutoStep.None
}

/** https only, and only GitHub hosts. */
internal fun isAllowedDownloadUrl(url: String): Boolean = runCatching {
    val u = URI(url)
    val host = u.host?.lowercase() ?: return false
    u.scheme.equals("https", ignoreCase = true) &&
        (host == "github.com" || host.endsWith(".githubusercontent.com"))
}.getOrDefault(false)
