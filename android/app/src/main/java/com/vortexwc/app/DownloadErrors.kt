package com.vortexwc.app

/** The reason yt-dlp gives in the end: its last ERROR line. The WARNING ones before it are not fatal. */
internal fun finalError(output: String): String {
    val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
    return lines.lastOrNull { it.startsWith("ERROR:") }?.removePrefix("ERROR:")?.trim()
        ?: lines.lastOrNull { !it.startsWith("WARNING:") }.orEmpty()
}

internal fun isDrmError(output: String): Boolean = finalError(output).contains("drm", ignoreCase = true)

/** What to do next after a failure. */
enum class Failure {
    DRM,
    NETWORK,
    LIVE,

    /** The page was read and has no video: it may still have photos. */
    NO_VIDEO,
    OTHER,
}

internal fun failureKind(output: String): Failure {
    val error = finalError(output)
    fun mentions(texts: Array<String>) = texts.any { error.contains(it, ignoreCase = true) }
    return when {
        mentions(arrayOf("drm")) -> Failure.DRM
        mentions(NETWORK_ERRORS) -> Failure.NETWORK
        mentions(NO_VIDEO_ERRORS) -> Failure.NO_VIDEO
        else -> Failure.OTHER
    }
}

private val NETWORK_ERRORS = arrayOf(
    "getaddrinfo", "name resolution", "no address associated", "network is unreachable",
    "timed out", "connection reset", "connection refused", "connection aborted",
)
private val NO_VIDEO_ERRORS = arrayOf("no video", "unsupported url", "/photo/")

/**
 * Explains to the user why a download failed.
 *
 * @param site the network of the link, if it has accounts
 * @param usedAccount the user's session was already tried
 */
internal fun downloadError(output: String, site: Site?, usedAccount: Boolean = false): Msg {
    val error = finalError(output)
    fun mentions(vararg texts: String) = texts.any { error.contains(it, ignoreCase = true) }
    return when {
        mentions("drm") -> Msg(R.string.error_drm)
        mentions("no space left") -> Msg(R.string.error_space)
        mentions("permission denied", "read-only file system") ->
            Msg(R.string.error_folder_permission)
        mentions("not a bot") ->
            Msg(R.string.error_robot)
        mentions("http error 429", "too many requests", "rate-limit", "rate limit") ->
            Msg(R.string.error_too_many)
        mentions("confirm your age", "age-restricted", "inappropriate for some users") && site == null ->
            Msg(R.string.error_age)
        mentions("your country", "geo restrict", "geo-restrict", "your location") ->
            Msg(R.string.error_country)
        mentions("premieres in", "will begin in", "live event will") -> Msg(R.string.error_premiere)
        mentions(*NETWORK_ERRORS) -> Msg(R.string.error_network)
        usedAccount && site != null && output.contains("cookies are no longer valid", ignoreCase = true) ->
            Msg(R.string.error_session_expired, site.name)
        site != null && mentions("login", "log in", "logged in", "authentication", "cookies", "private") ->
            if (usedAccount) {
                Msg(R.string.error_account_not_enough, site.name)
            } else {
                Msg(R.string.error_account_needed, site.name)
            }
        // Updating yt-dlp does not help: Vimeo also answers this for some public videos.
        error.startsWith("[vimeo]") && mentions("http error 401") ->
            Msg(R.string.error_vimeo)
        mentions("private video", "video is private") -> Msg(R.string.error_private)
        mentions("members-only", "join this channel") -> Msg(R.string.error_members)
        mentions("video unavailable", "video is unavailable", "not available", "has been removed", "http error 404") &&
            !mentions("requested format") ->
            Msg(R.string.error_unavailable)
        mentions(*NO_VIDEO_ERRORS) -> Msg(R.string.error_nothing_found)
        mentions("postprocessing", "ffmpeg", "conversion failed") ->
            Msg(R.string.error_convert)
        mentions(
            "precondition check failed", "http error 400", "http error 403", "unable to extract",
            "failed to extract", "requested format", "unable to download",
        ) -> Msg(R.string.error_refused)
        error.isEmpty() -> Msg(R.string.error_download)
        else -> Msg(R.string.error_download_detail, detail(error))
    }
}

/** Without the "[extractor] id:" prefix or the advice meant for people who use yt-dlp by hand. */
private fun detail(error: String): String =
    error.replace(Regex("""^\[[^\]]+] (\S+: )?"""), "")
        .substringBefore("; please report")
        .substringBefore(" (caused by")
        .take(200)
