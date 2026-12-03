package com.crushlauncher.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
    private fun step(
        auto: Boolean = true, can: Boolean = true, available: String? = null, downloaded: String? = null,
        declined: String? = null, fail: Long = Long.MIN_VALUE / 2, now: Long = 1_000_000_000L,
    ) = autoStep(auto, can, available, downloaded, declined, fail, now)

    @Test fun autoOffOrNotAllowedDoesNothing() {
        assertEquals(AutoStep.None, step(auto = false, available = "2"))
        assertEquals(AutoStep.None, step(can = false, available = "2"))
        assertEquals(AutoStep.None, step(auto = false, downloaded = "2"))
    }

    @Test fun foundUpdateDownloadsOnce() {
        assertEquals(AutoStep.Download, step(available = "2"))
        assertEquals(AutoStep.Prompt, step(available = "2", downloaded = "2")) // already stored: no second download
        assertEquals(AutoStep.None, step())
    }

    @Test fun declinedPromptStaysQuiet() {
        assertEquals(AutoStep.None, step(downloaded = "2", declined = "2"))
        assertEquals(AutoStep.None, step(available = "2", downloaded = "2", declined = "2"))
    }

    @Test fun newerVersionDownloadsAgainAndCanBePrompted() {
        assertEquals(AutoStep.Download, step(available = "3", downloaded = "2", declined = "2"))
        assertEquals(AutoStep.Prompt, step(downloaded = "3", declined = "2"))
    }

    @Test fun failedDownloadBacksOffSixHours() {
        val now = 1_000_000_000L
        assertEquals(AutoStep.None, step(available = "2", fail = now - DOWNLOAD_BACKOFF_MS + 1, now = now))
        assertEquals(AutoStep.Download, step(available = "2", fail = now - DOWNLOAD_BACKOFF_MS, now = now))
    }

    @Test fun checkThrottlesSuccessAndFailure() {
        val now = 1_000_000_000L
        val h = 60 * 60 * 1000L
        assertTrue(checkDue(now, 0, 0))
        assertFalse(checkDue(now, now - h, 0)) // success under 6 h ago
        assertTrue(checkDue(now, now - 6 * h, 0))
        assertFalse(checkDue(now, 0, now - 1)) // failed just now
        assertTrue(checkDue(now, 0, now - CHECK_RETRY_MS))
    }

    @Test fun newerVersions() {
        assertTrue(isNewer("v1.2.4", "1.2.3"))
        assertTrue(isNewer("1.10.0", "1.9.9"))
        assertTrue(isNewer("v2", "1.9.9"))
        assertTrue(isNewer("1.2.3.1", "1.2.3"))
    }

    @Test fun notNewer() {
        assertFalse(isNewer("v1.2.3", "1.2.3"))
        assertFalse(isNewer("1.2", "1.2.0"))
        assertFalse(isNewer("1.2.2", "1.2.3"))
    }

    @Test fun garbageIsNeverNewer() {
        assertFalse(isNewer("", "1.0.0"))
        assertFalse(isNewer("latest", "1.0.0"))
        assertFalse(isNewer("v1.x.0", "1.0.0"))
        assertFalse(isNewer("v2.0.0-beta", "1.0.0"))
        assertFalse(isNewer("v-1.0.0", "1.0.0"))
        assertFalse(isNewer("v2.0.0", "garbage"))
    }

    private fun release(assets: String, tag: String = "\"tag_name\":\"v1.2.3\",") =
        """{$tag"body":"Notes here","assets":[$assets]}"""

    @Test fun picksFirstApkAsset() {
        val r = parseRelease(
            release(
                """{"name":"notes.txt","browser_download_url":"https://github.com/a/b/x.txt","size":1},
                   {"name":"CrushLauncher-1.2.3.apk","browser_download_url":"https://github.com/a/b/c.apk","size":42},
                   {"name":"other.apk","browser_download_url":"https://github.com/a/b/o.apk","size":7}"""
            )
        )!!
        assertEquals(ReleaseInfo("v1.2.3", "Notes here", "https://github.com/a/b/c.apk", 42L), r)
    }

    @Test fun noApkAssetOrMissingFields() {
        assertNull(parseRelease(release("""{"name":"x.zip","browser_download_url":"https://github.com/x.zip"}""")))
        assertNull(parseRelease(release("")))
        assertNull(parseRelease(release("""{"name":"a.apk","browser_download_url":"https://github.com/a.apk"}""", tag = "")))
        assertNull(parseRelease(release("""{"name":"a.apk"}""")))
        assertNull(parseRelease("not json"))
    }

    @Test fun missingOptionalFieldsDefault() {
        val r = parseRelease("""{"tag_name":"v1.0.0","assets":[{"name":"a.apk","browser_download_url":"https://github.com/a.apk"}]}""")!!
        assertEquals("", r.notes)
        assertEquals(-1L, r.sizeBytes)
    }

    @Test fun hostAllowlist() {
        assertTrue(isAllowedDownloadUrl("https://github.com/o/r/releases/download/v1/a.apk"))
        assertTrue(isAllowedDownloadUrl("https://objects.githubusercontent.com/x"))
        assertFalse(isAllowedDownloadUrl("http://github.com/a.apk"))
        assertFalse(isAllowedDownloadUrl("https://evilgithub.com/a.apk"))
        assertFalse(isAllowedDownloadUrl("https://github.com.evil.com/a.apk"))
        assertFalse(isAllowedDownloadUrl("https://evilgithubusercontent.com/a.apk"))
        assertFalse(isAllowedDownloadUrl("https://github.com@evil.com/a.apk"))
        assertFalse(isAllowedDownloadUrl("ftp://github.com/a.apk"))
        assertFalse(isAllowedDownloadUrl("not a url"))
    }
}
