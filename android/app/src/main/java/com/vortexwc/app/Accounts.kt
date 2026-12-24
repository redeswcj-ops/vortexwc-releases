package com.vortexwc.app

import java.net.URI

/**
 * A network the user can sign in to.
 *
 * @param domain the only domain that ever receives this account's cookies
 * @param sessionCookies cookies that exist only when signed in (with their value, if it matters)
 * @param extractor name of the network inside gallery-dl
 * @param linkHosts other domains whose links lead to this network
 */
class Site(
    val id: String,
    val name: String,
    val domain: String,
    val loginUrl: String,
    private val sessionCookies: Map<String, String?>,
    val extractor: String = id,
    private val linkHosts: List<String> = emptyList(),
) {
    /** Address used to ask the WebView for this network's cookies, and only them. */
    val cookieUrl: String get() = loginUrl

    fun isSignedIn(cookies: Map<String, String>): Boolean = sessionCookies.all { (name, expected) ->
        val value = cookies[name]
        !value.isNullOrEmpty() && (expected == null || value == expected)
    }

    fun matches(host: String): Boolean = (linkHosts + domain).any { belongsTo(host, it) }
}

val SITES = listOf(
    Site(
        "instagram", "Instagram", "instagram.com",
        "https://www.instagram.com/accounts/login/", mapOf("sessionid" to null),
    ),
    Site(
        "x", "X (Twitter)", "x.com",
        "https://x.com/i/flow/login", mapOf("auth_token" to null, "ct0" to null),
        extractor = "twitter", linkHosts = listOf("twitter.com", "t.co"),
    ),
    Site(
        "facebook", "Facebook", "facebook.com",
        "https://www.facebook.com/login/", mapOf("c_user" to null, "xs" to null),
        linkHosts = listOf("fb.watch", "fb.com"),
    ),
    Site("tiktok", "TikTok", "tiktok.com", "https://www.tiktok.com/login", mapOf("sessionid" to null)),
    Site(
        // Guests also get _pinterest_sess; _auth is "1" only when signed in.
        "pinterest", "Pinterest", "pinterest.com",
        "https://www.pinterest.com/login/", mapOf("_auth" to "1", "_pinterest_sess" to null),
        // Regional addresses: their cookies are still sent only to pinterest.com.
        linkHosts = listOf(
            "pin.it", "pinterest.es", "pinterest.com.mx", "pinterest.co.uk", "pinterest.ca",
            "pinterest.fr", "pinterest.de", "pinterest.it", "pinterest.pt", "pinterest.cl",
        ),
    ),
    Site(
        "reddit", "Reddit", "reddit.com",
        "https://www.reddit.com/login/", mapOf("reddit_session" to null),
        linkHosts = listOf("redd.it"),
    ),
)

fun siteFor(url: String): Site? {
    val host = hostOf(url) ?: return null
    return SITES.firstOrNull { it.matches(host) }
}

/** Reads a "name=value; other=value" header. */
fun parseCookies(header: String?): Map<String, String> =
    header.orEmpty().split(';').mapNotNull { part ->
        val name = part.substringBefore('=').trim()
        val value = part.substringAfter('=', "").trim()
        // Anything with control characters could forge extra lines or headers.
        if (name.isEmpty() || value.isEmpty() || part.any { it.isISOControl() }) null else name to value
    }.toMap()

fun cookieHeader(cookies: Map<String, String>): String =
    cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" }

/** cookies.txt understood by yt-dlp, valid only for [domain] and only over HTTPS. */
fun netscapeCookies(domain: String, cookies: Map<String, String>): String = buildString {
    append("# Netscape HTTP Cookie File\n")
    cookies.forEach { (name, value) -> append(".$domain\tTRUE\t/\tTRUE\t0\t$name\t$value\n") }
}

/** Whether cookies meant for [original] may go to [target]: same server and encrypted. */
fun mayReceiveCookies(original: String, target: String): Boolean {
    val host = secureHost(target) ?: return false
    return host == secureHost(original)
}

private fun belongsTo(host: String, domain: String) = host == domain || host.endsWith(".$domain")

private fun secureHost(url: String): String? =
    if (url.startsWith("https://", ignoreCase = true)) hostOf(url) else null

private fun hostOf(url: String): String? = try {
    URI(url.substringBefore('?').substringBefore('#')).host?.lowercase()
} catch (e: Exception) {
    null
}
