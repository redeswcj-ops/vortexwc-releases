package com.vortexwc.app

import android.app.Application
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Real downloads: needs a device or emulator with internet, and sites may refuse data centres. */
@RunWith(AndroidJUnit4::class)
class DownloadTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val youtube = "https://www.youtube.com/watch?v=jNQXAC9IVRw"

    /** Link of a public Instagram reel, only for this run: -e reel https://… Without it, its tests are skipped. */
    private val reel: String
        get() {
            val link = InstrumentationRegistry.getArguments().getString("reel")
            assumeTrue("The argument «reel» is missing", !link.isNullOrBlank())
            return link!!
        }
    private val vimeo = "https://vimeo.com/22439234"
    private val commons = "https://commons.wikimedia.org/wiki/File:Big_Buck_Bunny_Trailer_400p.ogv"

    @Test
    fun bundledYtDlpRunsWithQuickJs(): Unit = runBlocking {
        Engine.ensureReady(app)
        val request = YoutubeDLRequest(emptyList<String>()).addOption("-v")
        val message = try {
            YoutubeDL.execute(request, null, null).err
        } catch (e: Exception) {
            e.message.orEmpty() // without a link it prints the details and exits with an error
        }
        Log.i(TAG, message)
        assertTrue(message, message.contains("quickjs-2"))
        assertTrue(message, message.contains("yt_dlp_ejs-"))
    }

    @Test
    fun oldCopyIsReplacedAndUpdated(): Unit = runBlocking {
        Engine.ensureReady(app)
        val dir = File(app.noBackupFilesDir, "${YoutubeDL.baseName}/${YoutubeDL.ytdlpDirName}")
        val binary = File(dir, YoutubeDL.ytdlpBin)
        // What the previous version of the app leaves: a file and no record of its version.
        File(dir, "version").delete()
        binary.writeText("old")
        YtDlp.installBundled(app)
        assertEquals(BuildConfig.YTDLP_VERSION, YtDlp.installedVersion(app))
        assertEquals(BuildConfig.YTDLP_VERSION, Engine.scriptVersion(app, binary))

        File(dir, "version").writeText("2024.09.27")
        assertTrue(YtDlp.update(app))
        assertFalse(isNewerVersion(BuildConfig.YTDLP_VERSION, YtDlp.installedVersion(app)!!))
        assertEquals(YtDlp.installedVersion(app), Engine.scriptVersion(app, binary))
        assertFalse(YtDlp.update(app))
    }

    @Test
    fun youtubeVideo() = download(youtube)

    @Test
    fun youtubeAudio() = download(youtube, Tab.AUDIO)

    @Test
    fun youtubeMkvWithSubtitles() = download(youtube) { model ->
        model.videoFormat = "mkv"
        model.subtitle = model.preview!!.subtitles.first()
        model.addCover = true
    }

    @Test
    fun instagramReel() = download(reel, ending = ".mp4")

    @Test
    fun instagramReelFragment() = download(reel, ending = ".mp4") { model ->
        model.start = "0:05"
        model.end = "0:08"
    }

    @Test
    fun vimeo() = download(vimeo, ending = ".mp4")

    @Test
    fun redditVideo() = download("https://www.reddit.com/r/aww/comments/90bu6w/")

    @Test
    fun redditVideoWithSound() =
        download("https://www.reddit.com/r/videos/comments/6rrwyj/that_small_heart_attack/", ending = ".mp4")

    @Test
    fun dailymotion() = download("https://www.dailymotion.com/video/x5kesuj") { it.quality = 288 }

    @Test
    fun dailymotionFragment() = download("https://www.dailymotion.com/video/x5kesuj", ending = ".mp4") { model ->
        model.quality = 288
        model.start = "0:05"
        model.end = "0:08"
    }

    @Test
    fun otherVideo() = download(commons)

    @Test
    fun otherFragment() = download(commons) { model ->
        model.start = "0:05"
        model.end = "0:08"
    }

    @Test
    fun otherMp3WithCover() = download(commons, Tab.AUDIO) { it.addCover = true }

    @Test
    fun otherM4a() = download(commons, Tab.AUDIO) { it.audioFormat = "m4a" }

    @Test
    fun otherOpus() = download(commons, Tab.AUDIO) { it.audioFormat = "opus" }

    @Test
    fun otherWav() = download(commons, Tab.AUDIO) { it.audioFormat = "wav" }

    @Test
    fun cover() = download(vimeo, Tab.COVER)

    @Test
    fun images() {
        val model = search("https://www.instagram.com/p/BQ0eAlwhDrw/")
        assertTrue(model.gallery!!.items.isNotEmpty())
        instrumentation.runOnMainSync(model::saveSelected)
        finish(model)
        assertEquals(R.plurals.done_gallery, model.status.single().id)
    }

    @Test
    fun searchCanBeCancelled() {
        lateinit var model: MainViewModel
        instrumentation.runOnMainSync {
            model = MainViewModel(app, SavedStateHandle())
            model.receiveText("Look: $commons")
            model.cancelSearch()
        }
        finish(model)
        assertEquals(listOf(Msg(R.string.status_cancelled)), model.status)
        assertNull(model.preview)
    }

    private fun download(
        link: String,
        tab: Tab = Tab.VIDEO,
        ending: String = "",
        options: (MainViewModel) -> Unit = {},
    ) {
        val model = search(link)
        assertNotNull(textOf(model), model.preview)
        instrumentation.runOnMainSync {
            model.tab = tab
            options(model)
            model.download()
        }
        finish(model)
        val done = model.status.first()
        assertEquals(if (tab == Tab.COVER) R.string.done_cover else R.string.done_saved, done.id)
        assertTrue(textOf(model), done.args.last().toString().endsWith(ending))
    }

    private fun search(link: String): MainViewModel {
        lateinit var model: MainViewModel
        instrumentation.runOnMainSync {
            model = MainViewModel(app, SavedStateHandle())
            model.receiveText(link)
        }
        finish(model)
        return model
    }

    private fun finish(model: MainViewModel) {
        val deadline = System.currentTimeMillis() + 300_000
        while (model.task != null && System.currentTimeMillis() < deadline) Thread.sleep(500)
        Log.i(TAG, textOf(model))
        // YouTube refuses data centres: the test is then skipped, which proves nothing either way.
        assumeFalse(textOf(model), model.isError && model.status.single().id == R.string.error_robot)
        assertFalse(textOf(model), model.isError)
    }

    private fun textOf(model: MainViewModel) = model.status.joinToString("\n") { it.text(app) }

    private companion object {
        const val TAG = "VortexTest"
    }
}
