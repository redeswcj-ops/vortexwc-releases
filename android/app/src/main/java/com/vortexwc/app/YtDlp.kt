package com.vortexwc.app

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The yt-dlp file that youtubedl-android runs. The APK brings a pinned one, and newer official
 * releases replace it without reinstalling the app.
 *
 * The updater of the library is not used: it neither checks the hash nor tries the new file before
 * deleting the old one.
 */
object YtDlp {
    private const val RELEASES = "https://github.com/yt-dlp/yt-dlp/releases"
    private const val CHECK_EVERY_MS = 24 * 60 * 60 * 1000L

    /** Held while yt-dlp runs and while its file is replaced. */
    val inUse = Mutex()
    private val updating = Mutex()

    private fun dir(context: Context) =
        File(context.noBackupFilesDir, "${YoutubeDL.baseName}/${YoutubeDL.ytdlpDirName}")

    private fun binary(context: Context) = File(dir(context), YoutubeDL.ytdlpBin)

    private fun versionFile(context: Context) = File(dir(context), "version")

    fun installedVersion(context: Context): String? = try {
        if (binary(context).isFile) versionFile(context).readText().trim() else null
    } catch (e: IOException) {
        null // installed by an app version that did not record it
    }

    /** What to show the user: until the first start ends, the version that the APK is about to install. */
    fun currentVersion(context: Context): String = installedVersion(context) ?: BuildConfig.YTDLP_VERSION

    /** Puts the yt-dlp of the APK in place unless the installed one is the same or newer. */
    fun installBundled(context: Context) {
        val installed = installedVersion(context)
        if (installed != null && !isNewerVersion(BuildConfig.YTDLP_VERSION, installed)) return
        val candidate = File(dir(context).apply { mkdirs() }, "candidate")
        context.resources.openRawResource(R.raw.ytdlp).use { input ->
            candidate.outputStream().use { input.copyTo(it) }
        }
        replace(context, candidate, BuildConfig.YTDLP_VERSION)
    }

    /** Looks for a new version at most once a day. */
    suspend fun updateIfDue(context: Context) {
        val prefs = context.getSharedPreferences("yt-dlp", Context.MODE_PRIVATE)
        val elapsed = System.currentTimeMillis() - prefs.getLong("checked", 0)
        if (elapsed in 0 until CHECK_EVERY_MS) return
        update(context)
        prefs.edit().putLong("checked", System.currentTimeMillis()).apply()
    }

    /**
     * Installs the latest stable release if it is newer. Returns whether it did. On any failure the
     * installed copy stays untouched. Needs [Engine.ensureReady] first.
     */
    suspend fun update(context: Context): Boolean = withContext(Dispatchers.IO) {
        updating.withLock {
            val latest = latestVersion()
            val installed = installedVersion(context)
            if (installed != null && !isNewerVersion(latest, installed)) return@withLock false

            val sums = open("$RELEASES/download/$latest/SHA2-256SUMS").use { it.readBytes().decodeToString() }
            val expected = sha256For(sums, "yt-dlp") ?: throw IOException("No hash for yt-dlp $latest")
            val candidate = File(dir(context), "candidate-update")
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                open("$RELEASES/download/$latest/yt-dlp").use { input ->
                    candidate.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != expected) throw IOException("Unexpected hash for yt-dlp $latest")
                // A future release may need a newer Python than the one in this app.
                val reported = Engine.scriptVersion(context, candidate)
                if (reported != latest) throw IOException("yt-dlp $latest does not run here: ${reported.take(200)}")
                inUse.withLock { replace(context, candidate, latest) }
            } finally {
                candidate.delete()
            }
            true
        }
    }

    private fun replace(context: Context, candidate: File, version: String) {
        // Without the version file, an interruption here means "unknown": the next start reinstalls.
        versionFile(context).delete()
        if (!candidate.renameTo(binary(context))) throw IOException("yt-dlp could not be installed")
        versionFile(context).writeText(version)
    }

    /** The "latest" page redirects to the release tag; unlike the API, it has no low hourly limit. */
    private fun latestVersion(): String {
        val connection = connect("$RELEASES/latest")
        connection.instanceFollowRedirects = false
        try {
            val target = connection.getHeaderField("Location").orEmpty()
            val tag = target.substringAfter("/releases/tag/", "")
            if (!isVersion(tag)) throw IOException("Unexpected answer looking for yt-dlp: ${connection.responseCode}")
            return tag
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String) = connect(url).inputStream

    private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
    }
}

private val VERSION = Regex("""\d{4}\.\d{1,2}\.\d{1,2}(\.\d+)?""")

internal fun isVersion(text: String): Boolean = VERSION.matches(text)

/** Compares yt-dlp versions (year.month.day). Anything unreadable counts as older. */
internal fun isNewerVersion(candidate: String, installed: String): Boolean {
    if (!isVersion(candidate)) return false
    if (!isVersion(installed)) return true
    val a = candidate.split('.').map { it.toLong() }
    val b = installed.split('.').map { it.toLong() }
    for (i in 0 until maxOf(a.size, b.size)) {
        val difference = a.getOrElse(i) { 0L }.compareTo(b.getOrElse(i) { 0L })
        if (difference != 0) return difference > 0
    }
    return false
}

/** Hash of [file] in the text of a SHA2-256SUMS file. */
internal fun sha256For(sums: String, file: String): String? =
    sums.lineSequence()
        .map { it.trim().split(Regex("\\s+")) }
        .firstOrNull { it.size == 2 && it[1].removePrefix("*") == file && it[0].length == 64 }
        ?.get(0)?.lowercase()
