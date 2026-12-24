package com.vortexwc.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

// Public players that a platform offers to any website, used because its own page asks for a login.
// They only show what the author allows to be embedded: private posts stay private.

private val VIMEO_PATH = Regex("^/(?:(?:channels|groups|album|showcase)/[^/]+/(?:videos?/)?)?(\\d+)(?:/([0-9a-f]{8,}))?/?$")
private val VIMEO_KEY = Regex("(?:^|&)h=([0-9a-f]+)(?:&|$)")

/** The embeddable player of a single vimeo.com video, or null. */
internal fun vimeoPlayer(url: String): String? {
    val uri = parseUri(url) ?: return null
    if (uri.host.orEmpty().lowercase() !in setOf("vimeo.com", "www.vimeo.com")) return null
    val match = VIMEO_PATH.find(uri.path.orEmpty()) ?: return null
    // Unlisted videos carry a key that is part of the link the user was given.
    val key = match.groupValues[2].ifEmpty { VIMEO_KEY.find(uri.query.orEmpty())?.groupValues?.get(1).orEmpty() }
    return "https://player.vimeo.com/video/${match.groupValues[1]}" + if (key.isEmpty()) "" else "?h=$key"
}

/** A video that Reddit hosts. Either address can have the best quality. */
internal class RedditStream(val addresses: List<String>, val poster: String?, val duration: Double?)

internal class RedditPost(
    val title: String,
    val community: String?,
    val stream: RedditStream?,
    val items: List<GalleryItem>,
    /** It points to another website, and Reddit only has a preview of it. */
    val linked: Boolean,
)

internal object Reddit {
    private const val MAX_REDIRECTS = 6
    private const val MAX_PAGE_BYTES = 5_000_000
    private const val USER_AGENT = "VortexWC/${BuildConfig.VERSION_NAME} (Android)"
    private const val NOT_PUBLIC = "Reddit no muestra esta publicación sin cuenta: puede ser privada, para adultos o haberse " +
        "eliminado. Si tu cuenta puede verla, conéctala en «Mis cuentas»."
    private const val REFUSED = "Reddit ha rechazado la consulta desde esta conexión. Espera un rato, prueba con otra red " +
        "(wifi o datos) o conecta tu cuenta en «Mis cuentas»."

    private val POST = Regex("^(?:/(r|user|u)/([\\w-]+))?/(?:comments|gallery)/(\\w+)(?:/|$)")
    private val SHORT = Regex("^/(\\w+)/?$")
    private val VIDEO = Regex("^/(\\w+)(?:/|$)")
    private val PERMALINK = Regex("https://www\\.reddit\\.com/(?:r|user)/[\\w-]+/comments/\\w+/")
    private val ORIGINAL = Regex("^/(?:[^/]*-v0-)?(\\w+\\.(?:jpe?g|png|gif|webp))$", RegexOption.IGNORE_CASE)

    private val TAG = Regex(
        "<(/?)(shreddit-embed-copy-link-button|shreddit-player|faceplate-tracker|img|h1)(?=[\\s/>])" +
            "((?:[^>\"']++|\"[^\"]*+\"|'[^']*+')*+)>",
    )
    private val ATTRIBUTE = Regex("([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")
    private val ANY_TAG = Regex("<[^>]*>")
    private val ENTITY = Regex("&(#x[0-9a-fA-F]{1,6}|#\\d{1,7}|amp|quot|apos|lt|gt|nbsp);")

    /** Links to one post or video. Communities, users and image files are not. */
    fun supports(url: String): Boolean {
        val uri = parseUri(url) ?: return false
        val path = uri.path.orEmpty()
        return when {
            videoId(url) != null -> true
            uri.isHost("redd.it") -> SHORT.matches(path)
            isReddit(uri) -> POST.containsMatchIn(path) || "/s/" in path
            else -> false
        }
    }

    /** The identifier of a video hosted by Reddit (v.redd.it). */
    fun videoId(url: String): String? {
        val uri = parseUri(url) ?: return null
        if (!uri.isHost("v.redd.it") && !uri.host.orEmpty().lowercase().endsWith(".v.redd.it")) return null
        return VIDEO.find(uri.path.orEmpty())?.groupValues?.get(1)
    }

    /** The post identifier of a link that does not say its community (redd.it/x, /gallery/x). */
    fun shortId(url: String): String? {
        val uri = parseUri(url) ?: return null
        if (uri.isHost("redd.it")) return SHORT.find(uri.path.orEmpty())?.groupValues?.get(1)
        val match = POST.find(uri.path.orEmpty()) ?: return null
        return if (match.groupValues[1].isEmpty()) match.groupValues[3] else null
    }

    /** The embeddable card of a post. Without its community the card is not found. */
    fun cardAddress(url: String): String? {
        val uri = parseUri(url)?.takeIf(::isReddit) ?: return null
        val (kind, name, id) = POST.find(uri.path.orEmpty())?.destructured ?: return null
        return if (kind.isEmpty()) null else "https://embed.reddit.com/$kind/$name/comments/$id/"
    }

    fun streamOf(videoId: String, signed: String? = null, poster: String? = null, duration: Double? = null): RedditStream {
        val base = "https://v.redd.it/$videoId"
        return RedditStream(listOf("$base/DASHPlaylist.mpd", signed ?: "$base/HLSPlaylist.m3u8"), poster, duration)
    }

    /** @throws IOException with a message for the user */
    suspend fun read(link: String): RedditPost = runInterruptible(Dispatchers.IO) {
        videoId(link)?.let { id ->
            return@runInterruptible RedditPost("Vídeo de Reddit $id", null, streamOf(id), emptyList(), linked = false)
        }
        try {
            var url = link.toHttps()
            if ("/s/" in parseUri(url)?.path.orEmpty()) url = behindShareLink(url)
            shortId(url)?.let { id ->
                val post = URLEncoder.encode("https://www.reddit.com/r/all/comments/$id/", "UTF-8")
                val answer = JSONObject(page("https://www.reddit.com/oembed?url=$post"))
                url = PERMALINK.find(answer.optString("html"))?.value ?: url
            }
            val card = cardAddress(url) ?: throw RedditException(NOT_PUBLIC)
            parse(page(card)) ?: throw RedditException(NOT_PUBLIC)
        } catch (e: RedditException) {
            throw e
        } catch (e: JSONException) {
            throw RedditException(NOT_PUBLIC)
        } catch (e: IOException) {
            throw RedditException("No hay conexión o Reddit no responde. Comprueba internet e inténtalo de nuevo.")
        }
    }

    /** Reads title, video and photos from a card. Null when the post is not public. */
    fun parse(html: String): RedditPost? {
        var permalink: String? = null
        var title: String? = null
        var player: Map<String, String>? = null
        var trackers = 0
        val items = mutableListOf<GalleryItem>()
        for (tag in TAG.findAll(html)) {
            val closes = tag.groupValues[1].isNotEmpty()
            when (tag.groupValues[2]) {
                "faceplate-tracker" -> trackers = maxOf(0, trackers + if (closes) -1 else 1)
                "shreddit-embed-copy-link-button" -> if (!closes && permalink == null) permalink = attributes(tag)["permalink"]
                "shreddit-player" -> if (!closes && player == null) player = attributes(tag)
                "h1" -> if (!closes && title == null) {
                    val text = html.substring(tag.range.last + 1).substringBefore("</h1")
                    title = unescape(text.replace(ANY_TAG, " ")).replace(Regex("\\s+"), " ").trim()
                }
                // Avatars and community icons are outside the link that opens the post media.
                "img" -> if (trackers > 0) {
                    image(attributes(tag))?.let { found -> if (items.none { it.url == found.url }) items += found }
                }
            }
        }
        val address = permalink.orEmpty()
        if (!address.startsWith("https://www.reddit.com/")) return null
        val parts = parseUri(address)?.path.orEmpty().split('/')
        val community = if (parts.size > 2 && parts[1] == "r") "r/${parts[2]}" else null
        val name = title.orEmpty().ifEmpty { "Publicación de Reddit" }

        val source = player?.get("src")?.takeIf(::isMedia)
        if (source != null) {
            val poster = player?.get("poster")?.takeIf(::isMedia)
            val id = videoId(source)
            if (id != null) {
                val stream = streamOf(id, source, poster, duration(player?.get("packaged-media-json")))
                return RedditPost(name, community, stream, emptyList(), linked = false)
            }
            // A GIF, which Reddit converts to a small silent MP4
            val clip = GalleryItem(true, source, "mp4", poster, emptyMap(), emptyList())
            return RedditPost(name, community, null, listOf(clip), linked = false)
        }
        val linked = items.isNotEmpty() && items.all { parseUri(it.url)?.isHost("external-preview.redd.it") == true }
        return RedditPost(name, community, null, items, linked)
    }

    private fun image(attributes: Map<String, String>): GalleryItem? {
        val sizes = attributes["srcset"]?.split(Regex(",\\s+")) ?: return null
        val sorted = sizes.mapNotNull { part ->
            val width = part.trim().substringAfterLast(' ').removeSuffix("w").toIntOrNull() ?: return@mapNotNull null
            width to part.trim().substringBeforeLast(' ')
        }.sortedBy { it.first }.map { it.second }
        val options = (listOf(attributes["src"].orEmpty()) + sorted).filter(::isMedia)
        if (options.isEmpty()) return null
        val original = options.firstNotNullOfOrNull { address ->
            val uri = parseUri(address)
            if (uri?.isHost("i.redd.it") == true || uri?.isHost("preview.redd.it") == true) {
                ORIGINAL.find(uri.path.orEmpty())?.groupValues?.get(1)
            } else {
                null
            }
        }
        val best = if (original != null) "https://i.redd.it/$original" else options.last()
        val ext = parseUri(best)?.path.orEmpty().substringAfterLast('.', "jpg").lowercase()
        return GalleryItem(false, best, ext, options.first(), emptyMap(), (options.takeLast(1) - best))
    }

    private fun duration(json: String?): Double? = try {
        JSONObject(json.orEmpty()).optJSONObject("playbackMp4s")?.optDouble("duration")?.takeIf { it > 0 }
    } catch (e: JSONException) {
        null
    }

    private fun attributes(tag: MatchResult): Map<String, String> =
        ATTRIBUTE.findAll(tag.groupValues[3]).associate { it.groupValues[1] to unescape(it.groupValues[2] + it.groupValues[3]) }

    private fun unescape(text: String): String = ENTITY.replace(text) { match ->
        val name = match.groupValues[1]
        val code = when {
            name.startsWith("#x") -> name.drop(2).toInt(16)
            name.startsWith("#") -> name.drop(1).toInt()
            else -> mapOf("amp" to 38, "quot" to 34, "apos" to 39, "lt" to 60, "gt" to 62, "nbsp" to 32).getValue(name)
        }
        if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
    }

    /** The address of the post is enough: its page may ask for a login. */
    private fun behindShareLink(link: String): String {
        var url = link
        repeat(MAX_REDIRECTS) {
            if (POST.containsMatchIn(parseUri(url)?.path.orEmpty())) return url
            val connection = open(url)
            try {
                val location = connection.getHeaderField("Location") ?: return url
                url = URL(URL(url), location).toString()
            } finally {
                connection.disconnect()
            }
        }
        return url
    }

    private fun page(address: String): String {
        var url = address
        repeat(MAX_REDIRECTS) {
            val connection = open(url)
            try {
                val code = connection.responseCode
                val location = connection.getHeaderField("Location")
                when {
                    code in 300..399 && location != null -> {
                        url = URL(URL(url), location).toString()
                    }
                    code == 404 -> throw RedditException(NOT_PUBLIC)
                    code !in 200..299 -> throw RedditException(REFUSED)
                    else -> return connection.inputStream.use { input ->
                        val bytes = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(16_384)
                        while (bytes.size() < MAX_PAGE_BYTES) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            bytes.write(buffer, 0, count)
                        }
                        bytes.toString("UTF-8")
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        throw RedditException(NOT_PUBLIC)
    }

    /** Only talks to Reddit, whatever a redirect says. No cookies are sent. */
    private fun open(url: String): HttpURLConnection {
        val uri = parseUri(url)
        if (uri == null || uri.scheme != "https" || !isReddit(uri) && !uri.isHost("redd.it")) throw RedditException(NOT_PUBLIC)
        return (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", USER_AGENT)
            // In any other language Reddit replaces the title with an automatic translation.
            setRequestProperty("Accept-Language", "*")
        }
    }

    private fun isReddit(uri: URI): Boolean =
        uri.host.orEmpty().lowercase().let { it == "reddit.com" || it.endsWith(".reddit.com") }

    private fun isMedia(url: String): Boolean {
        val uri = parseUri(url) ?: return false
        return uri.scheme == "https" && uri.host.orEmpty().lowercase().endsWith(".redd.it")
    }
}

/** Its message is ready to show. */
internal class RedditException(message: String) : IOException(message)

private fun URI.isHost(name: String): Boolean = host.orEmpty().equals(name, ignoreCase = true)

private fun parseUri(url: String): URI? = try {
    URI(url)
} catch (e: Exception) {
    null
}
