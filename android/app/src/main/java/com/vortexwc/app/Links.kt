package com.vortexwc.app

import java.net.URI

// Stops at spaces of any kind, control characters, quotes and angle brackets.
private val URL_REGEX = Regex("https?://[^\\s\\p{Z}\\p{C}<>\"«»“”]+", RegexOption.IGNORE_CASE)

// Subscription services that only serve DRM content. Never try to get around it.
private val DRM_HOSTS = listOf(
    "netflix.com", "disneyplus.com", "primevideo.com", "max.com", "hbomax.com",
    "tv.apple.com", "hulu.com", "paramountplus.com",
)
private val VIDEO_HOSTS = listOf("youtube.com", "youtu.be", "vimeo.com", "dailymotion.com", "dai.ly", "twitch.tv")

private const val TRAILING_PUNCTUATION = ".,;:!?'’…*。，！？、）"

/** First web address inside a text such as the ones apps share, or null. */
fun firstUrl(text: String?): String? {
    var url = URL_REGEX.find(text.orEmpty())?.value ?: return null
    while (true) {
        val last = url.last()
        val unmatchedBracket = (last == ')' && url.count { it == '(' } < url.count { it == ')' }) ||
            (last == ']' && url.count { it == '[' } < url.count { it == ']' })
        if (last !in TRAILING_PUNCTUATION && !unmatchedBracket) break
        url = url.dropLast(1)
    }
    return url.takeIf { it.substringAfter("://").isNotEmpty() }
}

fun isDrmSite(url: String): Boolean = isOn(url, DRM_HOSTS)

/** Links where looking for photos makes no sense. */
fun holdsOnlyVideos(url: String): Boolean =
    isOn(url, VIDEO_HOSTS) || isOn(url, listOf("instagram.com")) && ("/reel" in url || "/tv/" in url)

private fun isOn(url: String, domains: List<String>): Boolean {
    val host = try {
        URI(url.substringBefore('?').substringBefore('#')).host.orEmpty().lowercase()
    } catch (e: Exception) {
        return false
    }
    return domains.any { host == it || host.endsWith(".$it") }
}

/** Links that usually hold photos: there we look for them before looking for a video. */
fun looksLikeImagePost(url: String): Boolean {
    val uri = try {
        URI(url)
    } catch (e: Exception) {
        return false
    }
    val host = uri.host.orEmpty().lowercase()
    val path = uri.path.orEmpty()
    fun on(domain: String) = host == domain || host.endsWith(".$domain")
    return when {
        // Everything but reels: posts, profiles and stories mix photos and videos.
        on("instagram.com") -> path.length > 1 && listOf("/reel/", "/reels/", "/tv/", "/share/").none { it in path }
        on("tiktok.com") -> "/photo/" in path
        on("pin.it") || on("imgur.com") || on("flickr.com") || on("flic.kr") -> true
        else -> host.split('.').contains("pinterest") ||
            Regex("\\.(jpe?g|png|webp|gif|avif)$", RegexOption.IGNORE_CASE).containsMatchIn(path)
    }
}
