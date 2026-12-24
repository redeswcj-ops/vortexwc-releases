package com.vortexwc.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    @Test
    fun plainUrlIsKept() {
        assertEquals("https://youtu.be/abc?si=1&t=2", firstUrl("  https://youtu.be/abc?si=1&t=2\n"))
    }

    @Test
    fun urlIsFoundInsideText() {
        assertEquals(
            "https://vm.tiktok.com/ZMabc/",
            firstUrl("Mira este vídeo https://vm.tiktok.com/ZMabc/ ¡Descarga TikTok! https://tiktok.com"),
        )
        assertEquals("https://x.com/a/status/1", firstUrl("Título\nhttps://x.com/a/status/1"))
        assertEquals("HTTPS://Example.com/a", firstUrl("ver:HTTPS://Example.com/a"))
        assertEquals("https://example.com/a", firstUrl("https://example.com/a\u00A0más"))
    }

    @Test
    fun surroundingPunctuationIsRemoved() {
        assertEquals("https://example.com/a", firstUrl("(mira https://example.com/a)."))
        assertEquals("https://example.com/a", firstUrl("«https://example.com/a»"))
        assertEquals(
            "https://es.wikipedia.org/wiki/Luna_(desambiguación)",
            firstUrl("https://es.wikipedia.org/wiki/Luna_(desambiguación)"),
        )
    }

    @Test
    fun textWithoutUrlGivesNull() {
        assertNull(firstUrl(null))
        assertNull(firstUrl(""))
        assertNull(firstUrl("sin enlace, solo http y https://"))
    }

    @Test
    fun imagePostsAreRecognized() {
        assertTrue(looksLikeImagePost("https://www.instagram.com/p/BoHk1haB5tM/"))
        assertTrue(looksLikeImagePost("https://www.tiktok.com/@a/photo/1"))
        assertTrue(looksLikeImagePost("https://es.pinterest.com/pin/1/"))
        assertTrue(looksLikeImagePost("https://pin.it/abc"))
        assertFalse(looksLikeImagePost("https://www.instagram.com/reel/abc/"))
        assertTrue(looksLikeImagePost("https://www.instagram.com/someone/"))
        assertTrue(looksLikeImagePost("https://www.instagram.com/stories/someone/123/"))
        assertFalse(looksLikeImagePost("https://www.instagram.com/"))
        assertFalse(looksLikeImagePost("https://www.tiktok.com/@a/video/1"))
        assertFalse(looksLikeImagePost("https://notinstagram.com/p/1"))
        assertFalse(looksLikeImagePost("https://youtu.be/abc"))
    }
}
