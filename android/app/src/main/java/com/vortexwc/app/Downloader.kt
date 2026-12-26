package com.vortexwc.app

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/** What the user chose for a video. [res] null means the best one; times are in seconds. */
data class Choice(
    val audioOnly: Boolean,
    val res: Int? = null,
    val format: String = if (audioOnly) "mp3" else "mp4",
    val start: Int? = null,
    val end: Int? = null,
    val subtitle: String? = null,
    val metadata: Boolean = true,
    val cover: Boolean = false,
) {
    val isClip: Boolean get() = start != null || end != null
}

/** yt-dlp could not do it. */
class YtDlpFailure(msg: Msg, val kind: Failure) : UserError(msg)

/** Titles are also file names, so they stay in the language they were found in. */
private fun namer(context: Context): (Msg) -> String = { it.text(Language.localized(context)) }

/** Finds what a link holds: a video, a list of them, or the photos and videos of a post. */
object Finder {
    private const val MAX_STEPS = 3
    private val FINAL = setOf(Failure.DRM, Failure.NETWORK, Failure.LIVE)

    suspend fun find(context: Context, link: String, say: (Msg) -> Unit): Found {
        if (isDrmSite(link)) throw UserError(Msg(R.string.error_drm))
        if (Reddit.supports(link)) return reddit(context, link, say)
        // vimeo.com asks visitors for a login even when the video is public.
        val target = vimeoPlayer(link) ?: link
        return if (looksLikeImagePost(target)) photosFirst(context, target, say) else videoFirst(context, target, say)
    }

    /** The public card first; the account only when that is not enough. */
    private suspend fun reddit(context: Context, link: String, say: (Msg) -> Unit): Found {
        say(Msg(R.string.status_searching))
        val post = try {
            Reddit.read(link)
        } catch (e: RedditException) {
            val hasSession = withContext(Dispatchers.IO) { siteFor(link)?.let { AccountStore.load(context, it) } != null }
            if (!hasSession) throw e
            return videoFirst(context, link, say)
        }
        if (post.stream != null) return redditVideo(context, link, post, post.stream, say)
        if (post.items.isEmpty()) throw UserError(Msg(R.string.reddit_empty))
        return Gallery(
            title = titleOf(context, link, post),
            items = post.items,
            truncated = false,
            usedAccount = false,
            notice = if (post.linked) Msg(R.string.reddit_linked) else null,
        )
    }

    private fun titleOf(context: Context, link: String, post: RedditPost): String {
        if (post.title != null) return post.title
        val id = Reddit.videoId(link)
        val title = if (id == null) Msg(R.string.title_reddit_post) else Msg(R.string.title_reddit_video, id)
        return title.text(Language.localized(context))
    }

    private suspend fun redditVideo(context: Context, link: String, post: RedditPost, stream: RedditStream, say: (Msg) -> Unit): Found {
        var failure: IOException? = null
        val found = stream.addresses.mapNotNull { address ->
            try {
                Downloader.inspect(context, address, say) as? Video
            } catch (e: IOException) {
                failure = failure ?: e
                null
            }
        }
        val best = found.maxByOrNull { it.qualities.firstOrNull()?.res ?: 0 }
            ?: throw failure ?: UserError(Msg(R.string.reddit_no_video))
        // Those lists of qualities know nothing about the post.
        val json = JSONObject(best.info).put("title", titleOf(context, link, post)).put("extractor_key", "Reddit")
        json.remove("thumbnails")
        post.community?.let { json.put("uploader", it) }
        stream.poster?.let { json.put("thumbnail", it) }
        stream.duration?.let { json.put("duration", it) }
        return readVideo(json, usedAccount = false, namer(context))
    }

    private suspend fun photosFirst(context: Context, link: String, say: (Msg) -> Unit): Found {
        say(Msg(R.string.status_searching_post))
        var failure: IOException? = null
        val gallery = try {
            GalleryService.inspect(context, link)
        } catch (e: IOException) {
            failure = e
            null
        }
        // A post with a single video deserves the options of a video.
        if (gallery != null && gallery.items.singleOrNull()?.isVideo != true) return gallery
        // Instagram posts were already tried with yt-dlp there.
        if (gallery == null && siteFor(link)?.id == "instagram") throw failure!!
        return try {
            video(context, link, say)
        } catch (e: IOException) {
            gallery ?: throw failure!!
        }
    }

    private suspend fun videoFirst(context: Context, link: String, say: (Msg) -> Unit): Found {
        say(Msg(R.string.status_searching))
        return try {
            video(context, link, say)
        } catch (e: YtDlpFailure) {
            if (e.kind in FINAL || holdsOnlyVideos(link)) throw e
            say(Msg(R.string.status_searching_photos))
            try {
                GalleryService.inspect(context, link)
            } catch (ignored: IOException) {
                throw e
            }
        }
    }

    suspend fun open(context: Context, entry: Entry, usedAccount: Boolean, say: (Msg) -> Unit): Found =
        if (entry.info != null) readVideo(entry.info, usedAccount, namer(context)) else find(context, entry.url!!, say)

    private suspend fun video(context: Context, link: String, say: (Msg) -> Unit): Found {
        var target = link
        repeat(MAX_STEPS) {
            val found = Downloader.inspect(context, target, say)
            val only = (found as? VideoList)?.entries?.singleOrNull() ?: return found
            if (only.info != null) return readVideo(only.info, found.usedAccount, namer(context))
            target = only.url!!
        }
        throw YtDlpFailure(Msg(R.string.error_no_video_found), Failure.NO_VIDEO)
    }
}

/** Runs yt-dlp. Public content goes without an account; the session is used only when it is needed. */
object Downloader {
    private const val INFO_FILE = "info.json"
    private val NOT_MEDIA = setOf("json", "part", "ytdl", "temp") + SIDE_EXTS

    suspend fun inspect(context: Context, link: String, say: (Msg) -> Unit): Found {
        Engine.ensureReady(context)
        val site = siteFor(link)
        try {
            return read(context, link, null, null)
        } catch (e: YoutubeDLException) {
            val output = e.message.orEmpty()
            val kind = failureKind(output)
            val session = if (site != null && kind == Failure.OTHER) loadSession(context, site) else null
            if (site == null || session == null) throw failure(output, site, usedAccount = false)
            say(Msg(R.string.status_retry_account, site.name))
            try {
                return read(context, link, site, session)
            } catch (e: YoutubeDLException) {
                throw failure(e.message.orEmpty(), site, usedAccount = true)
            }
        }
    }

    private suspend fun read(context: Context, link: String, site: Site?, session: Map<String, String>?): Found {
        val request = YoutubeDLRequest(link).addCommands(
            listOf(
                "-J", "--flat-playlist", "--no-playlist", "--playlist-end", "$MAX_ENTRIES",
                "--socket-timeout", "20",
            ),
        )
        val output = execute(context, request, site, session, null).out
        val json = try {
            JSONObject(output.substring(output.indexOf('{').coerceAtLeast(0)))
        } catch (e: JSONException) {
            // Its message quotes the text, which may hold cookies.
            throw YtDlpFailure(Msg(R.string.error_answer), Failure.OTHER)
        }
        if (json.optBoolean("is_live")) {
            throw YtDlpFailure(Msg(R.string.error_live), Failure.LIVE)
        }
        val found = withContext(Dispatchers.Default) { readInfo(json, session != null, namer(context)) }
        val isEmpty = when (found) {
            is VideoList -> found.entries.isEmpty()
            is Video -> !found.hasVideo && !found.hasAudio
            else -> false
        }
        if (isEmpty) throw YtDlpFailure(Msg(R.string.error_nothing_found), Failure.NO_VIDEO)
        return found
    }

    /** Downloads [video] and adds it to the phone. Returns what to tell the user, one text per line. */
    suspend fun download(
        context: Context,
        link: String,
        video: Video,
        choice: Choice,
        onProgress: (Float?, Msg) -> Unit,
    ): List<Msg> {
        Engine.ensureReady(context)
        val site = siteFor(link)
        val session = if (video.usedAccount && site != null) {
            loadSession(context, site)
                ?: throw UserError(Msg(R.string.error_session_gone, site.name))
        } else {
            null
        }
        // yt-dlp works in private storage: the user's folders only ever get finished files.
        val folder = File(downloads(context), UUID.randomUUID().toString())
        try {
            withContext(Dispatchers.IO) {
                if (!folder.mkdirs()) throw UserError(Msg(R.string.error_space))
                File(folder, INFO_FILE).writeText(video.info)
            }
            val request = YoutubeDLRequest(emptyList<String>()).addCommands(
                listOf(
                    "--load-info-json", File(folder, INFO_FILE).absolutePath,
                    "-o", "${folder.absolutePath}/media.%(ext)s",
                ) + downloadOptions(choice, video.fitsMp4),
            )
            val reader = ProgressReader(choice.isClip)
            val response = try {
                execute(context, request, site, session) { line ->
                    reader.read(line)?.let { onProgress(it.fraction, it.message) }
                }
            } catch (e: YoutubeDLException) {
                throw failure(e.message.orEmpty(), site, video.usedAccount)
            }
            onProgress(null, Msg(R.string.status_saving_phone))
            val file = withContext(Dispatchers.IO) {
                folder.listFiles().orEmpty().filter { it.isFile && it.extension !in NOT_MEDIA }.maxByOrNull { it.length() }
            } ?: throw UserError(Msg(R.string.error_no_file))
            val name = "${GalleryService.baseName(video.title)}.${file.extension}"
            val place = PhoneStorage.save(context, file, name)
            return listOfNotNull(
                Msg(R.string.done_saved, place, name),
                if (file.extension != choice.format) {
                    Msg(R.string.done_other_format, file.extension.uppercase(), choice.format.uppercase())
                } else {
                    null
                },
                if (choice.subtitle != null && response.err.contains("Unable to download video subtitles")) {
                    Msg(R.string.done_no_subtitles)
                } else {
                    null
                },
            )
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Removes what a crash may have left behind. Call it only when the app starts. */
    fun deleteLeftovers(context: Context) {
        downloads(context).deleteRecursively()
    }

    private fun downloads(context: Context) = File(context.noBackupFilesDir, "downloads")

    private suspend fun loadSession(context: Context, site: Site): Map<String, String>? =
        withContext(Dispatchers.IO) { AccountStore.load(context, site) }

    /** Cancelling interrupts the thread, and then the library stops the process. */
    private suspend fun execute(
        context: Context,
        request: YoutubeDLRequest,
        site: Site?,
        session: Map<String, String>?,
        onLine: ((String) -> Unit)?,
    ): YoutubeDLResponse {
        val callback: ((Float, Long, String) -> Unit)? = onLine?.let { report -> { _, _, line -> report(line) } }
        // An update must not replace yt-dlp while it is running.
        return YtDlp.inUse.withLock {
            runInterruptible(Dispatchers.IO) {
                if (site == null || session == null) {
                    YoutubeDL.getInstance().execute(request, null, callback)
                } else {
                    AccountStore.withCookieFile(context, site, session) { file ->
                        request.addOption("--cookies", file.absolutePath)
                        YoutubeDL.getInstance().execute(request, null, callback)
                    }
                }
            }
        }
    }

    private fun failure(output: String, site: Site?, usedAccount: Boolean): YtDlpFailure {
        Log.w("VortexWC", "yt-dlp: ${finalError(output)}")
        return YtDlpFailure(downloadError(output, site, usedAccount), failureKind(output))
    }
}

/** Files that go with a video but are not the video. */
internal val SIDE_EXTS = setOf("vtt", "srt", "ttml", "ass", "lrc", "srv1", "srv2", "srv3", "json3", "jpg", "jpeg", "png", "webp")

/** Cutting encodes the video again, which gives broken files in other containers, such as OGV. */
private const val CUTTABLE = "[ext~='^(mp4|m4v|mov|webm|mkv|flv|ts)$']"

/** @param fitsMp4 whether every codec it may choose can go in MP4 */
internal fun downloadOptions(choice: Choice, fitsMp4: Boolean): List<String> = buildList {
    add("--no-playlist")
    add("--no-embed-info-json") // the details may hold cookies
    if (choice.audioOnly) {
        addAll(listOf("-f", "ba/b", "-x", "--audio-format", choice.format))
        addAll(listOf("--audio-quality", if (choice.format == "mp3") "320K" else "0"))
    } else {
        val res = if (choice.res == null) "res" else "res:${choice.res}"
        val best = "bv*+ba/b"
        val formats = if (choice.isClip) "bv*$CUTTABLE+ba/b$CUTTABLE/$best" else best
        addAll(listOf("-f", formats, "-S", "$res,fps,vcodec:h264,acodec:m4a"))
        if (choice.format == "mkv") {
            addAll(listOf("--merge-output-format", "mkv", "--remux-video", "mkv"))
        } else {
            // Given the choice, yt-dlp puts VP9 in MKV although MP4 takes it too.
            addAll(listOf("--merge-output-format", if (fitsMp4) "mp4" else "mp4/mkv"))
        }
        if (choice.subtitle != null) {
            addAll(listOf("--write-subs", "--write-auto-subs", "--sub-langs", choice.subtitle, "--embed-subs"))
        }
    }
    if (choice.isClip) {
        addAll(listOf("--download-sections", "*${choice.start ?: 0}-${choice.end ?: "inf"}"))
        if (!choice.audioOnly) add("--force-keyframes-at-cuts") // exact cut
    }
    if (choice.metadata) add("--embed-metadata")
    if (choice.cover && choice.format != "wav") addAll(listOf("--embed-thumbnail", "--convert-thumbnails", "jpg"))
}

/** @param fraction null while there is no way to know how much is left */
class Progress(val fraction: Float?, val message: Msg)

/** Turns the lines of yt-dlp into a single progress: video first, then audio, then conversion. */
internal class ProgressReader(private val isClip: Boolean) {
    private var parts = 1
    private var current = 0

    fun read(line: String): Progress? {
        if ("format(s):" in line) {
            parts = if ('+' in line.substringAfter("format(s):")) 2 else 1
            return null
        }
        if (line.startsWith("[download] Destination:")) {
            if (line.trim().substringAfterLast('.') in SIDE_EXTS) return null
            current++
            return if (isClip) Progress(null, Msg(R.string.status_cutting)) else null
        }
        if (PROCESSING.any { line.startsWith(it) }) return Progress(if (isClip) null else DONE, Msg(R.string.status_processing))
        val percent = PERCENT.find(line)?.groupValues?.get(1)?.toFloatOrNull() ?: return null
        if (current == 0 || isClip) return null // subtitles, for instance
        val part = (percent / 100f).coerceIn(0f, 1f)
        val fraction = when {
            parts == 1 -> part * DONE
            current == 1 -> part * VIDEO_SHARE
            else -> VIDEO_SHARE + part * (DONE - VIDEO_SHARE)
        }
        val left = ETA.find(line)?.groupValues?.get(1)
        val done = (fraction * 100).toInt()
        val message = if (left == null) Msg(R.string.status_downloading, done) else Msg(R.string.status_downloading_left, done, left)
        return Progress(fraction, message)
    }

    private companion object {
        const val VIDEO_SHARE = 0.85f
        const val DONE = 0.97f
        val PERCENT = Regex("""^\[download]\s+([\d.]+)%""")
        val ETA = Regex("""ETA (\d[\d:]*)""")
        val PROCESSING = listOf(
            "[Merger]", "[ExtractAudio]", "[VideoRemuxer]", "[Metadata]", "[EmbedThumbnail]", "[EmbedSubtitle]",
        )
    }
}
