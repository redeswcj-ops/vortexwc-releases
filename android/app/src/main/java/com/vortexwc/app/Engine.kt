package com.vortexwc.app

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

/** Prepares yt-dlp, FFmpeg and the bundled Python packages. The first run unpacks them (seconds). */
object Engine {
    private const val PYTHON_TIMEOUT_MS = 120_000L
    private const val PYTHON_ACCOUNT_TIMEOUT_MS = 300_000L // profiles are read slowly on purpose
    private val mutex = Mutex()
    private var toolsReady = false
    private var galleryDir: File? = null

    /** Safe to call as often as needed: only the first successful call does the work. */
    suspend fun ensureReady(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!toolsReady) {
                val app = context.applicationContext
                YtDlp.installBundled(app) // before init, which would keep any older copy
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                toolsReady = true
            }
        }
    }

    /**
     * Runs the gallery script with the Python that youtubedl-android ships and returns its stdout.
     * [account] holds session cookies: it goes through stdin, never as an argument or a file.
     */
    suspend fun runGalleryScript(context: Context, url: String, account: String?): String {
        ensureReady(context)
        return withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val script = File(unpackGallery(app), "vortex_gallery.py")
            val process = startPython(app, script.absolutePath, url)
            try {
                process.outputStream.use { it.write(account.orEmpty().toByteArray()) }
            } catch (e: IOException) {
                // Python ended before reading: its own error, read below, says why.
            }
            readOutput(process, if (account == null) PYTHON_TIMEOUT_MS else PYTHON_ACCOUNT_TIMEOUT_MS)
        }
    }

    /** What [script] prints when asked for its version. Fails if this Python cannot run it. */
    suspend fun scriptVersion(context: Context, script: File): String = withContext(Dispatchers.IO) {
        val process = startPython(context.applicationContext, script.absolutePath, "--version")
        readOutput(process, PYTHON_TIMEOUT_MS).trim()
    }

    /** Same layout and environment as YoutubeDL.execute() in youtubedl-android 0.18.1. */
    private fun startPython(app: Context, vararg args: String): Process {
        val binDir = app.applicationInfo.nativeLibraryDir
        val python = File(app.noBackupFilesDir, "${YoutubeDL.baseName}/packages/python/usr").absolutePath
        val builder = ProcessBuilder("$binDir/libpython.so", *args)
        builder.environment().apply {
            put("LD_LIBRARY_PATH", "$python/lib")
            put("SSL_CERT_FILE", "$python/etc/tls/cert.pem")
            put("PATH", "${System.getenv("PATH")}:$binDir")
            put("PYTHONHOME", python)
            put("HOME", python)
            put("TMPDIR", app.cacheDir.absolutePath)
        }
        return builder.start()
    }

    private suspend fun readOutput(process: Process, timeoutMs: Long): String = coroutineScope {
        // Killing the process is what unblocks the reads below on timeout or cancellation.
        val timedOut = AtomicBoolean(false)
        val killer = launch(Dispatchers.Default, CoroutineStart.UNDISPATCHED) {
            try {
                delay(timeoutMs)
                timedOut.set(true)
            } finally {
                process.destroy()
            }
        }
        val errors = async { process.errorStream.bufferedReader().readTextOrEmpty() }
        val output = process.inputStream.bufferedReader().readTextOrEmpty()
        val errorText = errors.await()
        process.waitFor()
        killer.cancel()
        when {
            output.isNotBlank() -> output
            timedOut.get() -> throw IOException("La red ha tardado demasiado en responder. Inténtalo de nuevo.")
            else -> throw IOException("El motor de imágenes falló: ${errorText.trim().takeLast(180)}")
        }
    }

    private fun java.io.Reader.readTextOrEmpty(): String = try {
        use { it.readText() }
    } catch (e: IOException) {
        "" // the stream closes abruptly when the process is killed
    }

    private suspend fun unpackGallery(app: Context): File = mutex.withLock {
        galleryDir?.let { return@withLock it }
        val root = File(app.noBackupFilesDir, "vortex-python")
        val stamp = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        val target = File(root, stamp.toString())
        if (!target.isDirectory) {
            root.deleteRecursively() // left over from a previous version of the app
            val partial = File(root, "partial")
            ZipInputStream(app.assets.open("vortex_python.zip").buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val file = File(partial, entry.name)
                    file.parentFile?.mkdirs()
                    file.outputStream().use { zip.copyTo(it) }
                }
            }
            if (!partial.renameTo(target)) throw IOException("No se pudo preparar el motor de imágenes.")
        }
        galleryDir = target
        target
    }
}
