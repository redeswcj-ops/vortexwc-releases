package com.vortexwc.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountsTest {
    private fun site(id: String) = SITES.first { it.id == id }

    @Test
    fun linksAreMatchedToTheirNetwork() {
        assertEquals("instagram", siteFor("https://www.instagram.com/someone/")?.id)
        assertEquals("x", siteFor("https://x.com/a/status/1")?.id)
        assertEquals("x", siteFor("https://mobile.twitter.com/a")?.id)
        assertEquals("facebook", siteFor("https://fb.watch/abc/")?.id)
        assertEquals("tiktok", siteFor("https://vm.tiktok.com/abc/")?.id)
        assertEquals("pinterest", siteFor("https://pin.it/abc")?.id)
        assertEquals("reddit", siteFor("https://old.reddit.com/r/a?x=[1]")?.id)
    }

    @Test
    fun lookalikeHostsAreRejected() {
        assertNull(siteFor("https://notinstagram.com/p/1"))
        assertNull(siteFor("https://instagram.com.evil.example/p/1"))
        assertNull(siteFor("https://evil.example/?u=https://instagram.com/"))
        assertNull(siteFor("https://instagram.com@evil.example/"))
        assertNull(siteFor("https://netflix.com/a"))
        assertNull(siteFor("no es un enlace"))
    }

    @Test
    fun cookieHeaderIsParsed() {
        assertEquals(mapOf("a" to "1", "b" to "x=y=="), parseCookies("a=1;  b=x=y==; vacia=; suelta"))
        assertEquals(emptyMap<String, String>(), parseCookies(null))
        assertEquals(mapOf("ok" to "1"), parseCookies("ok=1; mala=a\tb; peor=a\nb"))
        val cookies = mapOf("a" to "1", "b" to "x=y")
        assertEquals(cookies, parseCookies(cookieHeader(cookies)))
    }

    @Test
    fun guestsAreNotSignedIn() {
        SITES.forEach { assertFalse(it.id, it.isSignedIn(emptyMap())) }
        assertFalse(site("instagram").isSignedIn(mapOf("csrftoken" to "a", "mid" to "b")))
        assertFalse(site("instagram").isSignedIn(mapOf("sessionid" to "")))
        assertFalse(site("x").isSignedIn(mapOf("ct0" to "a", "guest_id" to "b")))
        assertFalse(site("facebook").isSignedIn(mapOf("c_user" to "1")))
        assertFalse(site("pinterest").isSignedIn(mapOf("_auth" to "0", "_pinterest_sess" to "a")))
    }

    @Test
    fun signedInSessionsAreDetected() {
        assertTrue(site("instagram").isSignedIn(mapOf("sessionid" to "a")))
        assertTrue(site("x").isSignedIn(mapOf("auth_token" to "a", "ct0" to "b")))
        assertTrue(site("facebook").isSignedIn(mapOf("c_user" to "1", "xs" to "a")))
        assertTrue(site("tiktok").isSignedIn(mapOf("sessionid" to "a")))
        assertTrue(site("pinterest").isSignedIn(mapOf("_auth" to "1", "_pinterest_sess" to "a")))
        assertTrue(site("reddit").isSignedIn(mapOf("reddit_session" to "a")))
    }

    @Test
    fun cookieFileIsLimitedToItsDomain() {
        assertEquals(
            "# Netscape HTTP Cookie File\n.x.com\tTRUE\t/\tTRUE\t0\tct0\tabc\n",
            netscapeCookies("x.com", mapOf("ct0" to "abc")),
        )
    }

    @Test
    fun cookiesNeverLeaveTheirServer() {
        val file = "https://www.tiktok.com/video/1"
        assertTrue(mayReceiveCookies(file, "https://www.tiktok.com/video/2?a=b"))
        assertFalse(mayReceiveCookies(file, "http://www.tiktok.com/video/1"))
        assertFalse(mayReceiveCookies(file, "https://cdn.example/video/1"))
        assertFalse(mayReceiveCookies(file, "https://www.tiktok.com.evil.example/"))
        assertFalse(mayReceiveCookies("", ""))
    }

    @Test
    fun loginPagesAreOfficialAndEncrypted() {
        SITES.forEach { assertEquals(it.id, siteFor(it.loginUrl)?.id) }
        SITES.forEach { assertTrue(it.loginUrl.startsWith("https://")) }
    }
}
