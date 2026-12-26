package com.vortexwc.app

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Published releases of a repository, given the address of its releases page. */
internal object GitHub {
    /** The "latest" page redirects to the tag of the last release that is not a preview; unlike the API, it has no low hourly limit. */
    fun latestTag(releases: String): String {
        val connection = connect("$releases/latest")
        connection.instanceFollowRedirects = false
        try {
            val target = connection.getHeaderField("Location").orEmpty()
            val tag = target.substringAfter("/releases/tag/", "")
            if (tag.isEmpty()) throw IOException("Unexpected answer looking for a release: ${connection.responseCode}")
            return tag
        } finally {
            connection.disconnect()
        }
    }

    /** The most recent releases, previews included, as Atom. */
    fun feed(releases: String): InputStream = connect("$releases.atom").inputStream

    /** One of the files of a release. */
    fun open(releases: String, tag: String, file: String): InputStream = connect("$releases/download/$tag/$file").inputStream

    private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
    }
}
