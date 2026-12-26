package com.vortexwc.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbedsTest {
    private val share = """<shreddit-embed-copy-link-button permalink="https://www.reddit.com/r/aww/comments/abc/x/">"""

    @Test
    fun findsVimeoPlayer() {
        val player = "https://player.vimeo.com/video/22439234"
        assertEquals(player, vimeoPlayer("https://vimeo.com/22439234"))
        assertEquals(player, vimeoPlayer("https://vimeo.com/channels/staffpicks/22439234?share=copy"))
        assertEquals("$player?h=ab12cd34ef", vimeoPlayer("https://vimeo.com/22439234/ab12cd34ef"))
        assertEquals("$player?h=ab12", vimeoPlayer("https://vimeo.com/22439234?a=1&h=ab12"))
        assertNull(vimeoPlayer(player))
        assertNull(vimeoPlayer("https://vimeo.com/staffpicks"))
    }

    @Test
    fun readsRedditLinks() {
        val card = "https://embed.reddit.com/r/aww/comments/90bu6w/"
        assertEquals(card, Reddit.cardAddress("https://old.reddit.com/r/aww/comments/90bu6w/title/?x=1"))
        assertNull(Reddit.cardAddress("https://www.reddit.com/r/aww/"))
        assertNull(Reddit.cardAddress("https://notreddit.com/r/aww/comments/90bu6w/"))
        assertEquals("90bu6w", Reddit.shortId("https://redd.it/90bu6w"))
        assertEquals("90bu6w", Reddit.shortId("https://www.reddit.com/gallery/90bu6w"))
        assertNull(Reddit.shortId("https://www.reddit.com/r/aww/comments/90bu6w/"))
        assertEquals("gyh95", Reddit.videoId("https://v.redd.it/gyh95/HLSPlaylist.m3u8?a=1"))
        assertTrue(Reddit.supports("https://www.reddit.com/r/aww/s/AbC123"))
        assertFalse(Reddit.supports("https://i.redd.it/gyh95.jpg"))
        assertFalse(Reddit.supports("https://www.reddit.com/r/aww/"))
    }

    @Test
    fun redditGalleryKeepsOriginalsAndSkipsIcons() {
        fun photo(id: String) =
            """<faceplate-tracker data='{"a":">"}'><a><img src="https://preview.redd.it/a-dog-v0-$id.jpg?width=640&amp;s=1"
               srcset="https://preview.redd.it/a-dog-v0-$id.jpg?width=1080&amp;s=3 1080w,
               https://preview.redd.it/a-dog-v0-$id.jpg?width=320&amp;s=2 320w"></a></faceplate-tracker>"""
        val post = Reddit.parse(
            """<h1 class="a">Dos <b>perros</b> &amp; un gato</h1><img src="https://i.redd.it/icon.png" srcset="x 1w">""" +
                share + photo("one1") + photo("two2") + photo("one1"),
        )!!
        assertEquals("Dos perros & un gato", post.title)
        assertEquals("r/aww", post.community)
        assertFalse(post.linked)
        assertEquals(listOf("https://i.redd.it/one1.jpg", "https://i.redd.it/two2.jpg"), post.items.map { it.url })
        assertEquals(listOf("https://preview.redd.it/a-dog-v0-one1.jpg?width=1080&s=3"), post.items.first().fallbacks)
    }

    @Test
    fun redditVideoAndUntrustedAddresses() {
        fun player(src: String) =
            """<shreddit-player src="$src" poster="http://10.0.0.1/a.png"
               packaged-media-json="{&quot;playbackMp4s&quot;:{&quot;duration&quot;:13}}"></shreddit-player>"""
        val stream = Reddit.parse(share + player("https://v.redd.it/id1/HLSPlaylist.m3u8?a=1&amp;v=1"))!!.stream!!
        assertEquals(
            listOf("https://v.redd.it/id1/DASHPlaylist.mpd", "https://v.redd.it/id1/HLSPlaylist.m3u8?a=1&v=1"),
            stream.addresses,
        )
        assertNull(stream.poster)
        assertEquals(13.0, stream.duration!!, 0.0)
        val untrusted = Reddit.parse(share + player("http://10.0.0.1/a.m3u8"))!!
        assertNull(untrusted.stream)
        assertTrue(untrusted.items.isEmpty())
        assertNull(Reddit.parse("<h1>Page not found</h1>"))
    }

    @Test
    fun namesTheSoundOfHls() {
        val video = readVideo(
            JSONObject(
                """{"title": "a", "formats": [{"format_id": "s", "ext": "mp4", "vcodec": "none", "acodec": null},
                    {"format_id": "v", "ext": "mp4", "vcodec": "avc1", "acodec": "none", "height": 720}]}""",
            ),
            usedAccount = false,
            NAMER,
        )
        assertTrue(video.hasAudio)
        val formats = JSONObject(video.info).getJSONArray("formats")
        assertEquals("mp4a", formats.getJSONObject(0).getString("acodec"))
        assertEquals("none", formats.getJSONObject(1).getString("acodec"))
    }
}
