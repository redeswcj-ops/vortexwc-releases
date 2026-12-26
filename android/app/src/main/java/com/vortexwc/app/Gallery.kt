package com.vortexwc.app

import android.content.Context
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class GalleryItem(
    val isVideo: Boolean,
    val url: String,
    val ext: String,
    val preview: String?,
    val headers: Map<String, String>,
    val fallbacks: List<String>,
)

/**
 * @param truncated there was more to read than the limits allow
 * @param usedAccount it was read with the user's account, so saving must also go slowly
 */
data class Gallery(
    val title: String,
    val items: List<GalleryItem>,
    val truncated: Boolean,
    val usedAccount: Boolean,
    val notice: Msg? = null,
) : Found

object GalleryService {
    private const val MAX_REDIRECTS = 6
    private val REDIRECTS = setOf(301, 302, 303, 307, 308)

    suspend fun inspect(context: Context, url: String): Gallery {
        val output = Engine.runGalleryScript(context, url, accountFor(context, url))
        val json = try {
            JSONObject(output)
        } catch (e: JSONException) {
            throw UserError(Msg(R.string.error_images_answer), e)
        }
        json.text("error")?.let { throw UserError(scriptError(it, json.text("detail"))) }

        val array = json.getJSONArray("items")
        val items = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val headers = item.getJSONObject("headers")
            val fallbacks = item.getJSONArray("fallbacks")
            GalleryItem(
                isVideo = item.getString("type") == "video",
                url = item.getString("url").toHttps(),
                ext = item.getString("ext"),
                preview = item.text("preview")?.toHttps(),
                headers = headers.keys().asSequence().associateWith { headers.getString(it) },
                fallbacks = (0 until fallbacks.length()).map { fallbacks.getString(it).toHttps() },
            )
        }
        val title = json.text("title")?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
            ?: untitled(json.text("uploader") ?: json.text("platform")).text(Language.localized(context))
        return Gallery(title, items, json.optBoolean("truncated"), json.optBoolean("account"))
    }

    private fun untitled(author: String?) =
        if (author == null) Msg(R.string.title_post_images) else Msg(R.string.title_post_from, author)

    /** The session of the link's own network, if the user connected it. */
    private suspend fun accountFor(context: Context, url: String): String? = withContext(Dispatchers.IO) {
        val site = siteFor(url) ?: return@withContext null
        val cookies = AccountStore.load(context, site) ?: return@withContext null
        JSONObject()
            .put("extractor", site.extractor)
            .put("domain", site.domain)
            .put("cookies", JSONObject(cookies))
            .toString()
    }

    /** Downloads one item and adds it to the phone's gallery. */
    suspend fun save(context: Context, item: GalleryItem, baseName: String): Unit = withContext(Dispatchers.IO) {
        var failure: Exception? = null
        for (url in listOf(item.url) + item.fallbacks) {
            try {
                download(context, item, url, baseName)
                return@withContext
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = failure ?: e
            }
        }
        throw failure ?: UserError(Msg(R.string.error_file))
    }

    /** File name made from the post title: safe on every storage and short enough. */
    fun baseName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}\\s]+"), " ")
            .take(60)
            .trimEnd { it.isHighSurrogate() } // never cut an emoji in half
            .trim(' ', '.')
            .ifEmpty { PhoneStorage.FOLDER }

    private suspend fun download(context: Context, item: GalleryItem, url: String, baseName: String) {
        val connection = open(item, url)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw UserError(Msg(R.string.error_server_code, code))

            val mime = mimeType(connection.contentType, item.ext)
                ?: throw UserError(Msg(R.string.error_server_type))
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: item.ext
            connection.inputStream.use { PhoneStorage.save(context, it, "$baseName.$ext", mime) }
        } finally {
            connection.disconnect()
        }
    }

    /** Follows redirects by hand: cookies must not travel to a different server. */
    private fun open(item: GalleryItem, url: String): HttpURLConnection {
        var target = URL(url)
        repeat(MAX_REDIRECTS) {
            val connection = target.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            val withCookies = mayReceiveCookies(item.url, target.toString())
            item.headers.forEach { (name, value) ->
                if (withCookies || !name.equals("Cookie", ignoreCase = true)) {
                    connection.setRequestProperty(name, value)
                }
            }
            val location = try {
                if (connection.responseCode in REDIRECTS) connection.getHeaderField("Location") else null
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
            if (location == null) return connection
            connection.disconnect()
            target = URL(target, location)
            if (target.protocol != "https") throw UserError(Msg(R.string.error_server_insecure))
        }
        throw UserError(Msg(R.string.error_server_redirects))
    }

    private fun mimeType(contentType: String?, ext: String): String? {
        val declared = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            declared == "image/jpg" -> "image/jpeg"
            declared.startsWith("image/") || declared.startsWith("video/") -> declared
            declared.isEmpty() || declared.endsWith("/octet-stream") ->
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            else -> null // an HTML page with an error, for instance
        }
    }
}

/** Explains the error codes of vortex_gallery.py. */
internal fun scriptError(code: String, detail: String?): Msg = when (code) {
    "drm" -> Msg(R.string.error_drm)
    "challenge" -> Msg(R.string.error_images_challenge)
    "account" -> Msg(R.string.error_images_account)
    "login" -> Msg(R.string.error_images_login)
    "rate_limit" -> Msg(R.string.error_images_too_many)
    "not_found" -> Msg(R.string.error_images_not_found)
    "network" -> Msg(R.string.error_images_network)
    "unsupported" -> Msg(R.string.error_images_unsupported)
    "empty" -> Msg(R.string.error_images_empty)
    else -> Msg(R.string.error_images_read, detail ?: code)
}
