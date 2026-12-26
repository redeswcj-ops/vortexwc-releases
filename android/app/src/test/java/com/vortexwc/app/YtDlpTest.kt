package com.vortexwc.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpTest {
    @Test
    fun versionsAreComparedByNumber() {
        assertTrue(isNewerVersion("2026.12.12", "2024.09.27"))
        assertTrue(isNewerVersion("2026.12.12.1", "2026.12.12"))
        assertTrue(isNewerVersion("2026.10.01", "2026.9.30"))
        assertFalse(isNewerVersion("2026.12.12", "2026.12.12"))
        assertFalse(isNewerVersion("2025.11.12", "2026.12.12"))
        assertTrue(isNewerVersion("2026.12.12", ""))
        assertFalse(isNewerVersion("../../evil", "2026.12.12"))
    }

    @Test
    fun hashIsReadForTheExactFile() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        assertEquals(b, sha256For("$a  yt-dlp.exe\n$b  yt-dlp\n", "yt-dlp"))
        assertNull(sha256For("$a  yt-dlp.exe\n", "yt-dlp"))
        assertNull(sha256For("Not Found", "yt-dlp"))
    }

    @Test
    fun onlyTheLastErrorLineCounts() {
        val output = """
            WARNING: [youtube] YouTube said: ERROR - Precondition check failed.
            WARNING: [youtube] Some formats have been skipped as they are DRM protected
            ERROR: [youtube] aaaaaaaaaaa: This video is unavailable
        """.trimIndent()
        assertEquals("[youtube] aaaaaaaaaaa: This video is unavailable", finalError(output))
        assertFalse(isDrmError(output))
        assertEquals(Msg(R.string.error_unavailable), downloadError(output, null))
    }

    @Test
    fun commonErrorsAreExplained() {
        fun explain(error: String, link: String = "https://youtu.be/a") = downloadError("ERROR: $error", siteFor(link))
        val refused = Msg(R.string.error_refused)
        assertEquals(refused, explain("[youtube] a: Unable to download API page: HTTP Error 400: Bad Request"))
        assertEquals(refused, explain("[youtube] a: Requested format is not available. Use --list-formats"))
        assertEquals(refused, explain("[x] 1: Unable to download webpage: HTTP Error 403: Forbidden"))
        assertEquals(Msg(R.string.error_robot), explain("[youtube] a: Sign in to confirm you’re not a bot. Use --cookies"))
        assertEquals(
            Msg(R.string.error_network),
            explain("[generic] x: Unable to download webpage: [Errno 7] No address associated with hostname"),
        )
        assertEquals(
            Msg(R.string.error_account_needed, "Instagram"),
            explain("[Instagram] a: login required", "https://www.instagram.com/p/a/"),
        )
        assertEquals(
            Msg(R.string.error_vimeo),
            explain("[vimeo] 1: Unable to download webpage: HTTP Error 401: Unauthorized", "https://vimeo.com/1"),
        )
        assertEquals(Msg(R.string.error_drm), explain("[a] b: This site is known to use DRM protection"))
        assertEquals(
            Msg(R.string.error_download_detail, "Something odd"),
            explain("[abc] x1: Something odd; please report this issue"),
        )
        assertEquals(Msg(R.string.error_download), downloadError("", null))
    }
}
