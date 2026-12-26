package com.vortexwc.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppUpdatesTest {
    @Test
    fun onlyHigherVersionsAreOffered() {
        assertTrue(isNewerApp("1.10.0", "1.9.3"))
        assertTrue(isNewerApp("2.0.0", "1.9.9"))
        assertFalse(isNewerApp("1.5.0", "1.5.0"))
        assertFalse(isNewerApp("1.3.2", "1.4.1")) // a preview is installed and the latest release is older
        listOf("", "v1.6.0", "1.6", "2.0.0-beta", "../../2.0.0", "99999999999999999999.0.0").forEach {
            assertFalse(it, isNewerApp(it, "1.5.0"))
        }
    }

    @Test
    fun newsAreShownInTheLanguageOfTheApp() {
        val update = AppUpdate("1.6.0", parseNews("""{"es": " Hola ", "en": "Hi", "fr": 3, "de": ""}"""))
        assertEquals("Hola", update.news("es"))
        assertEquals("Hi", update.news("fr"))
        assertEquals("Hi", update.news("de"))
        assertEquals("$APP_RELEASES_URL/download/v1.6.0/VortexWC-Android.apk", update.apkUrl)
        listOf(null, "", "<html>", "[]", "{\"es\": ").forEach { assertNull(AppUpdate("1.6.0", parseNews(it)).news("es")) }
    }

    /** The file that is published next to the APK. */
    @Test
    fun newsOfThisVersionAreInEveryLanguage() {
        val news = parseNews(File("../news.json").readText())
        assertEquals(Language.NAMES.keys, news.keys)
    }
}
