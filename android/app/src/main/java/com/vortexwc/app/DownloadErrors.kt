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
 * Explains in Spanish why a download failed.
 *
 * @param site the network of the link, if it has accounts
 * @param usedAccount the user's session was already tried
 */
internal fun downloadError(output: String, site: Site?, usedAccount: Boolean = false): String {
    val error = finalError(output)
    fun mentions(vararg texts: String) = texts.any { error.contains(it, ignoreCase = true) }
    return when {
        mentions("drm") -> "Este contenido está protegido por DRM y no se puede descargar."
        mentions("no space left") -> "No queda espacio libre en el teléfono."
        mentions("permission denied", "read-only file system") ->
            "El teléfono no permite guardar en la carpeta de descargas. Revisa los permisos de VortexWC."
        mentions("not a bot") ->
            "YouTube pide comprobar que no eres un robot y ha rechazado la descarga. Espera un rato o prueba con otra conexión (wifi o datos)."
        mentions("http error 429", "too many requests", "rate-limit", "rate limit") ->
            "La web ha recibido demasiadas peticiones desde tu conexión. Espera un rato e inténtalo de nuevo."
        mentions("confirm your age", "age-restricted", "inappropriate for some users") && site == null ->
            "Este vídeo tiene restricción de edad y exige una cuenta, así que no se puede descargar."
        mentions("your country", "geo restrict", "geo-restrict", "your location") ->
            "Este contenido no está disponible en tu país."
        mentions("premieres in", "will begin in", "live event will") -> "Este vídeo todavía no se ha emitido."
        mentions(*NETWORK_ERRORS) -> "No hay conexión o la web no responde. Comprueba internet e inténtalo de nuevo."
        usedAccount && site != null && output.contains("cookies are no longer valid", ignoreCase = true) ->
            "Tu sesión de ${site.name} ha caducado. Vuelve a conectarla en «Mis cuentas»."
        site != null && mentions("login", "log in", "logged in", "authentication", "cookies", "private") ->
            if (usedAccount) {
                "Lo hemos intentado con tu cuenta de ${site.name} y tampoco deja verlo. Comprueba en ${site.name} que esa cuenta puede abrir este enlace."
            } else {
                "${site.name} exige una cuenta que pueda ver este contenido. Si tienes una, conéctala en «Mis cuentas»."
            }
        // Updating yt-dlp does not help: Vimeo also answers this for some public videos.
        error.startsWith("[vimeo]") && mentions("http error 401") ->
            "Vimeo ha rechazado la descarga de este vídeo. Puede ser privado o no permitir descargas desde VortexWC."
        mentions("private video", "video is private") -> "Este vídeo es privado."
        mentions("members-only", "join this channel") -> "Este vídeo es solo para miembros del canal."
        mentions("video unavailable", "video is unavailable", "not available", "has been removed", "http error 404") &&
            !mentions("requested format") ->
            "Este vídeo no está disponible: puede que lo hayan borrado o que el enlace sea incorrecto."
        mentions(*NO_VIDEO_ERRORS) -> "No encontramos vídeos ni fotos en este enlace."
        mentions("postprocessing", "ffmpeg", "conversion failed") ->
            "El archivo se descargó, pero no se pudo convertir. Prueba con otra calidad o formato."
        mentions(
            "precondition check failed", "http error 400", "http error 403", "unable to extract",
            "failed to extract", "requested format", "unable to download",
        ) -> "La web ha rechazado la descarga; puede que haya cambiado algo. Pulsa «Actualizar motor», abajo, e inténtalo de nuevo."
        error.isEmpty() -> "No se pudo descargar. Inténtalo de nuevo."
        else -> "No se pudo descargar. Detalle: ${detail(error)}"
    }
}

/** Without the "[extractor] id:" prefix or the advice meant for people who use yt-dlp by hand. */
private fun detail(error: String): String =
    error.replace(Regex("""^\[[^\]]+] (\S+: )?"""), "")
        .substringBefore("; please report")
        .substringBefore(" (caused by")
        .take(200)
