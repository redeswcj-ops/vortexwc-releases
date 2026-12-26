package com.vortexwc.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Stands for the texts, which only exist on a phone. */
internal val NAMER: (Msg) -> String = { it.toString() }

class PreviewTest {
    @Before
    fun useSpanish() = Locale.setDefault(Locale("es", "ES"))

    private val reel = """
        {"title": "Video by someone", "uploader": "Someone", "extractor_key": "Instagram", "duration": 31.4,
         "description": null, "thumbnail": "http://cdn.example/b.jpg",
         "thumbnails": [{"url": "https://cdn.example/a.jpg"}, {"url": "https://cdn.example/b.jpg"}],
         "subtitles": {"live_chat": [], "fr": [], "es": []}, "automatic_captions": {"en": []},
         "formats": [
           {"format_id": "a", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.5", "filesize": 1000000,
            "http_headers": {"User-Agent": "UA", "Cookie": "secret"}},
           {"format_id": "v1", "ext": "mp4", "vcodec": "vp9", "acodec": "none", "width": 1080, "height": 1920,
            "fps": 60, "tbr": 900, "filesize": 9000000},
           {"format_id": "v2", "ext": "mp4", "vcodec": "avc1.64", "acodec": "none", "width": 720, "height": 1280, "fps": 30},
           {"format_id": "v3", "ext": "mp4", "width": 720, "height": 1280}
         ]}
    """

    private fun video(json: String) = readInfo(JSONObject(json), usedAccount = false, NAMER) as Video

    @Test
    fun readsVideo() {
        val video = video(reel)
        assertEquals("Instagram", video.platform)
        assertEquals("Someone", video.author)
        assertEquals(31, video.duration)
        assertEquals(listOf("https://cdn.example/b.jpg", "https://cdn.example/a.jpg"), video.covers)
        assertEquals(mapOf("User-Agent" to "UA"), video.headers)
        // A vertical video of 1080 x 1920 is "1080p".
        assertEquals(listOf(1080, 720), video.qualities.map { it.res })
        assertEquals("1080p · 60 fps · ≈ 10 MB", video.qualities.first().label)
        assertEquals("720p", video.qualities.last().label)
        assertEquals(listOf("es", "en", "fr"), video.subtitles)
        assertEquals(listOf(Tab.VIDEO, Tab.AUDIO, Tab.COVER), tabsOf(video))
    }

    @Test
    fun audioHasNoVideoTab() {
        val audio = video(
            """{"title": "Song", "extractor_key": "Soundcloud",
                "formats": [{"ext": "mp3", "vcodec": "none", "acodec": "mp3"}]}""",
        )
        assertEquals("SoundCloud", audio.platform)
        assertEquals(listOf(Tab.AUDIO), tabsOf(audio))
        assertTrue(audio.qualities.isEmpty())
    }

    @Test
    fun readsList() {
        val list = readInfo(
            JSONObject(
                """{"title": "List", "entries": [null,
                    {"title": "One", "url": "https://a.example/1", "duration": 60},
                    {"title": "Two", "webpage_url": "https://a.example/", "formats": [{"ext": "mp4"}]},
                    {"title": "Bad", "url": "abc"}]}""",
            ),
            usedAccount = false,
            NAMER,
        ) as VideoList
        assertEquals(listOf("One", "Two"), list.entries.map { it.title })
        assertNull(list.entries[0].info)
        assertFalse(list.entries[1].info!!.has("webpage_url"))
    }

    @Test
    fun readsTimes() {
        assertEquals(90, parseTime("90"))
        assertEquals(90, parseTime(" 1:30 "))
        assertEquals(3_723, parseTime("1:02:03"))
        listOf("", "a", "1:60", "1:2:3:4", "-1", "1:", "1.5").forEach { assertNull(it, parseTime(it)) }
        assertEquals("1:02:03", durationText(3_723))
        assertEquals("1:05", durationText(65))
    }

    @Test
    fun checksFragment() {
        assertEquals(null to null, clip("", " ", 100))
        assertEquals(10 to 20, clip("0:10", "20", 100))
        assertEquals(null to 20, clip("", "20", null))
        listOf("x" to "", "20" to "10", "" to "0", "100" to "").forEach { (start, end) ->
            assertThrows(UserError::class.java) { clip(start, end, 100) }
        }
    }

    @Test
    fun knowsWhatFitsMp4() {
        fun fits(picture: String?, sound: String, ext: String = "x") = video(
            JSONObject().put("title", "a").put(
                "formats",
                JSONArray()
                    .put(JSONObject().put("ext", ext).put("vcodec", picture).put("acodec", "none").put("height", 720))
                    .put(JSONObject().put("ext", "y").put("vcodec", "none").put("acodec", sound)),
            ).toString(),
        ).fitsMp4
        assertTrue(fits("vp09.00.40.08", "mp4a.40.5"))
        assertTrue(fits("avc1.64", "mp4a.40.2"))
        assertFalse(fits("vp8", "mp4a.40.2"))
        assertFalse(fits("vp9", "opus"))
        assertFalse(fits(null, "mp4a.40.2"))
        assertTrue(fits(null, "mp4a.40.2", ext = "mp4"))
    }

    @Test
    fun buildsOptions() {
        val best = downloadOptions(Choice(audioOnly = false), fitsMp4 = true)
        assertTrue("res,fps,vcodec:h264,acodec:m4a" in best)
        assertTrue("--embed-metadata" in best)
        assertFalse("--embed-thumbnail" in best)
        assertTrue("bv*+ba/b" in best)
        assertTrue("mp4" in best)
        assertTrue("mp4/mkv" in downloadOptions(Choice(audioOnly = false), fitsMp4 = false))

        val fragment = downloadOptions(Choice(audioOnly = false, res = 720, format = "mkv", start = 5, subtitle = "es"), fitsMp4 = true)
        assertTrue(fragment.any { it.startsWith("res:720,") })
        assertTrue("*5-inf" in fragment)
        assertTrue(fragment.any { it.startsWith("bv*[ext~=") && it.endsWith("/bv*+ba/b") })
        assertTrue("--embed-subs" in fragment)

        val audio = downloadOptions(Choice(audioOnly = true, format = "wav", cover = true), fitsMp4 = true)
        assertTrue("wav" in audio)
        assertFalse("--embed-thumbnail" in audio)
    }

    @Test
    fun joinsProgressOfVideoAndAudio() {
        val reader = ProgressReader(isClip = false)
        assertNull(reader.read("[info] abc: Downloading 1 format(s): 137+140"))
        assertNull(reader.read("[download] Destination: /x/media.es.vtt"))
        assertNull(reader.read("[download] 100% of 1KiB"))
        reader.read("[download] Destination: /x/media.f137.mp4")
        val video = reader.read("[download]  50.0% of 10.00MiB at 1.00MiB/s ETA 00:05")!!
        assertEquals(0.425f, video.fraction!!, 0.001f)
        assertEquals(Msg(R.string.status_downloading_left, 42, "00:05"), video.message)
        reader.read("[download] Destination: /x/media.f140.m4a")
        assertTrue(reader.read("[download]  50.0% of 1.00MiB")!!.fraction!! > 0.85f)
        assertEquals(Msg(R.string.status_processing), reader.read("[Merger] Merging formats")!!.message)
    }

    @Test
    fun errorsKnowWhetherTheAccountWasUsed() {
        val site = siteFor("https://www.instagram.com/p/a/")
        val login = "ERROR: [Instagram] a: login required"
        assertEquals(Msg(R.string.error_account_needed, "Instagram"), downloadError(login, site))
        assertEquals(Msg(R.string.error_account_not_enough, "Instagram"), downloadError(login, site, usedAccount = true))
        val expired = "WARNING: The provided YouTube account cookies are no longer valid.\nERROR: [youtube] a: Sign in, login"
        assertEquals(Msg(R.string.error_session_expired, "Instagram"), downloadError(expired, site, usedAccount = true))
        assertEquals(Failure.NO_VIDEO, failureKind("ERROR: Unsupported URL: https://a.example"))
        assertEquals(Failure.OTHER, failureKind(login))
    }

    @Test
    fun knowsTheSites() {
        assertTrue(isDrmSite("https://www.netflix.com/watch/1"))
        assertFalse(isDrmSite("https://notnetflix.com/"))
        assertTrue(holdsOnlyVideos("https://youtu.be/abc"))
        assertTrue(holdsOnlyVideos("https://www.instagram.com/reel/abc/"))
        assertFalse(holdsOnlyVideos("https://www.instagram.com/p/abc/"))
        assertFalse(holdsOnlyVideos("https://x.com/a/status/1"))
    }
}
