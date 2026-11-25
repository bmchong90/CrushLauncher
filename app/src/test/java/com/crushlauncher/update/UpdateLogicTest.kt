package com.crushlauncher.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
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
