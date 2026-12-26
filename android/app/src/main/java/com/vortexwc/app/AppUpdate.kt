package com.vortexwc.app

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream

internal const val APP_RELEASES_URL = "https://github.com/redeswcj-ops/vortexwc-releases/releases"

/** A published version newer than the installed one. */
class AppUpdate(val version: String, private val news: Map<String, String>) {
    val apkUrl get() = "$APP_RELEASES_URL/download/v$version/VortexWC-Android.apk"

    /** What it brings. Null when the release does not say it. */
    fun news(language: String): String? = news[language] ?: news["en"]
}

/** Looks for new versions of the app. It only tells the user: Android asks before installing anything. */
object AppUpdates {
    private const val CHECK_EVERY_MS = 24 * 60 * 60 * 1000L
    private const val REMIND_AFTER_MS = 7 * CHECK_EVERY_MS
    private const val MAX_NEWS_BYTES = 16_000
    private const val MAX_FEED_BYTES = 500_000

    /** The version to offer now, or null. Connects at most once a day; betas count too. */
    suspend fun find(context: Context): AppUpdate? = withContext(Dispatchers.IO) {
        val prefs = preferences(context)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked", 0) !in 0 until CHECK_EVERY_MS) {
            try {
                val version = newestApp(GitHub.feed(APP_RELEASES_URL).use { it.readText(MAX_FEED_BYTES) })
                    ?: throw IOException("No versions in the list of releases")
                val news = if (isNewerApp(version, BuildConfig.VERSION_NAME)) readNews(version) else null
                prefs.edit {
                    putLong("checked", now)
                    putString("version", version)
                    putString("news", news)
                }
            } catch (e: IOException) {
                Log.w("VortexWC", "No answer about new versions") // offline, for example: next time
            }
        }
        val version = prefs.getString("version", null).orEmpty()
        val postponed = prefs.getString("postponed", null) == version &&
            now - prefs.getLong("postponed_at", 0) in 0 until REMIND_AFTER_MS
        if (postponed || !isNewerApp(version, BuildConfig.VERSION_NAME)) return@withContext null
        AppUpdate(version, parseNews(prefs.getString("news", null)))
    }

    /** Hides this version for a week. A later one is shown at once. */
    fun postpone(context: Context, update: AppUpdate) = preferences(context).edit {
        putString("postponed", update.version)
        putLong("postponed_at", System.currentTimeMillis())
    }

    /** The notice is worth showing without it. */
    private fun readNews(version: String): String? = try {
        GitHub.open(APP_RELEASES_URL, "v$version", "news.json").use { it.readText(MAX_NEWS_BYTES) }
    } catch (e: IOException) {
        null
    }

    private fun InputStream.readText(maxBytes: Int): String {
        val buffer = ByteArray(maxBytes)
        var size = 0
        while (size < buffer.size) {
            val read = read(buffer, size, buffer.size - size)
            if (read < 0) break
            size += read
        }
        return buffer.decodeToString(0, size)
    }

    private fun preferences(context: Context) = context.getSharedPreferences("app-update", Context.MODE_PRIVATE)
}

private val APP_VERSION = Regex("""\d{1,5}(\.\d{1,5}){2}""")

internal fun isNewerApp(candidate: String, installed: String): Boolean =
    APP_VERSION.matches(candidate) && APP_VERSION.matches(installed) && isHigher(candidate, installed)

private val RELEASE_LINK = Regex("""/releases/tag/v([^"<]+)"""")

/** The highest version in the feed of releases, which is ordered by date. */
internal fun newestApp(feed: String): String? =
    RELEASE_LINK.findAll(feed).map { it.groupValues[1] }.filter(APP_VERSION::matches)
        .reduceOrNull { newest, version -> if (isHigher(version, newest)) version else newest }

/** Texts by language, from {"es": "…", "en": "…"}. */
internal fun parseNews(json: String?): Map<String, String> = try {
    val texts = JSONObject(json.orEmpty())
    texts.keys().asSequence()
        .mapNotNull { key -> (texts.opt(key) as? String)?.trim()?.take(600)?.takeIf { it.isNotEmpty() }?.let { key to it } }
        .toMap()
} catch (e: JSONException) {
    emptyMap()
}
