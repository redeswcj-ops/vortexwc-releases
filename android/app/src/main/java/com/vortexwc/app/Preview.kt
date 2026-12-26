package com.vortexwc.app

import org.json.JSONObject
import java.util.Locale

/** What a link holds, read without downloading it. */
sealed interface Found

class Quality(val res: Int, val label: String)

/**
 * One video or audio.
 *
 * @param covers addresses of the thumbnail, best first: some of them may not exist
 * @param fitsMp4 whether its picture and sound can go together in an MP4 file
 * @param info what yt-dlp said about it, to download without reading the page again. With
 *   [usedAccount] it holds session cookies: never log it or keep it in a file.
 */
class Video(
    val title: String,
    val author: String?,
    val platform: String,
    val duration: Int?,
    val covers: List<String>,
    val headers: Map<String, String>,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val qualities: List<Quality>,
    val subtitles: List<String>,
    val fitsMp4: Boolean,
    val info: String,
    val usedAccount: Boolean,
) : Found

/** An element of a list: either its address or, when yt-dlp already read it, its details. */
class Entry(val title: String, val duration: Int?, val url: String?, val info: JSONObject?)

class VideoList(val title: String, val entries: List<Entry>, val usedAccount: Boolean) : Found

const val MAX_ENTRIES = 100
private const val MAX_SUBTITLES = 25
private val MP4_PICTURE = listOf("avc", "h264", "hev", "hvc", "h265", "vp9", "vp09", "av01")
private val MP4_SOUND = listOf("mp4a", "aac")

/** After the language of the app. */
private val PREFERRED_LANGUAGES = listOf("es", "en", "pt", "fr", "de", "it", "ja")
private val LANGUAGE_CODE = Regex("[A-Za-z0-9_-]+")
private val AUDIO_EXTS = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba")
private val PLATFORM_NAMES = mapOf(
    "Twitter" to "X", "Tiktok" to "TikTok", "TikTok" to "TikTok", "Youtube" to "YouTube", "YoutubeTab" to "YouTube",
    "TwitchClips" to "Twitch", "TwitchVod" to "Twitch", "Soundcloud" to "SoundCloud",
)

/**
 * Reads the output of "yt-dlp -J".
 *
 * @param name writes the title of what has none
 */
internal fun readInfo(json: JSONObject, usedAccount: Boolean, name: (Msg) -> String): Found {
    val array = json.optJSONArray("entries") ?: return readVideo(json, usedAccount, name)
    val entries = (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapIndexed { index, item ->
        val ready = item.optJSONArray("formats") != null
        // If its links expire, yt-dlp would go back to the page, which holds several videos.
        if (ready) item.remove("webpage_url")
        Entry(
            title = item.text("title") ?: name(Msg(R.string.title_listed, index + 1)),
            duration = item.seconds(),
            url = if (ready) null else item.text("url") ?: item.text("webpage_url"),
            info = if (ready) item else null,
        )
    }.filter { it.info != null || it.url?.startsWith("http") == true }
    return VideoList(json.text("title") ?: name(Msg(R.string.title_list)), entries, usedAccount)
}

internal fun readVideo(json: JSONObject, usedAccount: Boolean, name: (Msg) -> String): Video {
    val array = json.optJSONArray("formats")
    val formats = (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it) }
    // HLS sound often comes without a codec name, and yt-dlp then avoids MP4 for no reason.
    formats.filter { it.text("vcodec") == "none" && it.text("acodec") == null && it.text("ext") == "mp4" }
        .forEach { it.put("acodec", "mp4a") }
    val videos = formats.filter { it.hasPicture() }
    val sounds = formats.filter { it.hasSound() }
    val headers = formats.firstOrNull()?.optJSONObject("http_headers")
    return Video(
        title = json.text("title") ?: name(Msg(R.string.title_none)),
        author = json.text("uploader") ?: json.text("channel") ?: json.text("artist"),
        platform = platformName(json),
        duration = json.seconds(),
        covers = covers(json),
        headers = headers?.keys()?.asSequence().orEmpty()
            .filterNot { it.equals("Cookie", ignoreCase = true) }
            .associateWith { headers!!.getString(it) },
        hasVideo = videos.isNotEmpty(),
        hasAudio = sounds.isNotEmpty(),
        qualities = qualities(videos, sounds.filterNot { it.hasPicture() }),
        subtitles = subtitles(json),
        // Instagram does not name the codecs of its ready-made MP4 files.
        fitsMp4 = videos.all { it.codecIn("vcodec", MP4_PICTURE) || (it.text("vcodec") == null && it.text("ext") == "mp4") } &&
            // The download prefers AAC, so the rest do not matter when there is some.
            (sounds.isEmpty() || sounds.any { !it.hasPicture() && it.codecIn("acodec", MP4_SOUND) }),
        info = json.toString(),
        usedAccount = usedAccount,
    )
}

/** The qualities this video really has, best first. Vertical videos count by their width. */
private fun qualities(videos: List<JSONObject>, sounds: List<JSONObject>): List<Quality> {
    val sound = sounds.mapNotNull { it.size() }.maxOrNull()
    return videos.groupBy { it.resolution() }
        .filterKeys { it > 0 }
        .toSortedMap(reverseOrder())
        .map { (res, same) ->
            // Same preferences as the download: more frames per second, then H.264, then bitrate.
            val best = same.maxWith(
                compareBy<JSONObject>({ it.optDouble("fps", 0.0) }, { it.isH264() }, { it.optDouble("tbr", 0.0) }),
            )
            val fps = best.optDouble("fps", 0.0)
            val size = best.size()?.let { if (best.hasSound()) it else sound?.plus(it) }
            Quality(
                res,
                listOfNotNull(
                    resolutionName(res),
                    if (fps > 31) "${Math.round(fps)} fps" else null,
                    size?.let { "≈ ${sizeText(it)}" },
                ).joinToString(" · "),
            )
        }
}

private fun resolutionName(res: Int): String = when {
    res >= 4320 -> "8K (${res}p)"
    res >= 2160 -> "4K (${res}p)"
    res >= 1440 -> "2K (${res}p)"
    else -> "${res}p"
}

private fun covers(json: JSONObject): List<String> {
    val array = json.optJSONArray("thumbnails")
    val all = (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it)?.text("url") }
    return (all.reversed() + listOfNotNull(json.text("thumbnail")))
        .filter { it.startsWith("http") }
        .map { it.toHttps() }
        .distinct()
}

private fun subtitles(json: JSONObject): List<String> {
    val languages = listOf("subtitles", "automatic_captions")
        .flatMap { json.optJSONObject(it)?.keys()?.asSequence()?.toList().orEmpty() }
        .filter { it != "live_chat" && LANGUAGE_CODE.matches(it) }
        .toSortedSet()
    val preferred = (listOf(Locale.getDefault().language) + PREFERRED_LANGUAGES).distinct().filter { it in languages }
    return (preferred + (languages - preferred.toSet())).take(MAX_SUBTITLES)
}

private fun platformName(json: JSONObject): String {
    val key = json.text("extractor_key")
    val domain = json.text("webpage_url_domain")?.removePrefix("www.")
    if (key == null || key == "Generic" || key == "HTML5MediaEmbed") return domain ?: "Web"
    return PLATFORM_NAMES[key] ?: key
}

private fun JSONObject.hasPicture(): Boolean {
    val codec = text("vcodec")
    return codec != "none" && !(codec == null && text("ext") in AUDIO_EXTS)
}

private fun JSONObject.codecIn(key: String, names: List<String>): Boolean =
    text(key).orEmpty().let { codec -> names.any { codec.startsWith(it) } }

private fun JSONObject.hasSound(): Boolean = text("acodec") != "none"

private fun JSONObject.isH264(): Boolean = text("vcodec").orEmpty().let { it.startsWith("avc") || it.startsWith("h264") }

private fun JSONObject.resolution(): Int {
    val sides = listOf(optInt("width"), optInt("height")).filter { it > 0 }
    return sides.minOrNull() ?: 0
}

private fun JSONObject.size(): Long? =
    listOf(optDouble("filesize", 0.0), optDouble("filesize_approx", 0.0)).firstOrNull { it > 0 }?.toLong()

private fun JSONObject.seconds(): Int? = optDouble("duration", 0.0).takeIf { it >= 1 }?.toInt()

internal fun JSONObject.text(key: String): String? =
    if (isNull(key)) null else optString(key).trim().ifEmpty { null }

// Android blocks plain HTTP by default and these networks all serve HTTPS.
internal fun String.toHttps(): String =
    if (startsWith("http://")) "https://" + removePrefix("http://") else this

internal fun sizeText(bytes: Long): String {
    val mb = bytes / 1_000_000.0
    val locale = Locale.getDefault()
    return when {
        mb >= 1000 -> "%.1f GB".format(locale, mb / 1000)
        mb >= 10 -> "%.0f MB".format(locale, mb)
        else -> "%.1f MB".format(locale, maxOf(mb, 0.1))
    }
}

internal fun durationText(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds % 60)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, seconds % 60)
    }
}

/** Seconds of "SS", "MM:SS" or "HH:MM:SS". Null when it is none of them. */
internal fun parseTime(text: String): Int? {
    val parts = text.trim().split(':').map { part ->
        if (part.length in 1..5 && part.all { it in '0'..'9' }) part.toInt() else return null
    }
    if (parts.size > 3 || parts.drop(1).any { it >= 60 }) return null
    return parts.fold(0L) { total, part -> total * 60 + part }.takeIf { it <= Int.MAX_VALUE }?.toInt()
}
