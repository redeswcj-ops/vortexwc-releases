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
        assertTrue(downloadError(output, null).startsWith("Este vídeo no está disponible"))
    }

    @Test
    fun commonErrorsAreExplained() {
        fun explain(error: String, link: String = "https://youtu.be/a") = downloadError("ERROR: $error", siteFor(link))
        assertTrue(explain("[youtube] a: Unable to download API page: HTTP Error 400: Bad Request").contains("Actualizar motor"))
        assertTrue(explain("[youtube] a: Requested format is not available. Use --list-formats").contains("Actualizar motor"))
        assertTrue(explain("[youtube] a: Sign in to confirm you’re not a bot. Use --cookies").contains("robot"))
        assertTrue(explain("[generic] x: Unable to download webpage: [Errno 7] No address associated with hostname").contains("conexión"))
        assertTrue(explain("[Instagram] a: login required", "https://www.instagram.com/p/a/").contains("Mis cuentas"))
        val refused = explain("[vimeo] 1: Unable to download webpage: HTTP Error 401: Unauthorized", "https://vimeo.com/1")
        assertTrue(refused.startsWith("Vimeo ha rechazado"))
        assertTrue(explain("[x] 1: Unable to download webpage: HTTP Error 403: Forbidden").contains("Actualizar motor"))
        assertTrue(explain("[a] b: This site is known to use DRM protection").contains("DRM"))
        assertEquals("No se pudo descargar. Detalle: Something odd", explain("[abc] x1: Something odd; please report this issue"))
        assertEquals("No se pudo descargar. Inténtalo de nuevo.", downloadError("", null))
    }
}
