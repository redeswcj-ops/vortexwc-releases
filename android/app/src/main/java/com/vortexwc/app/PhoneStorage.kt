package com.vortexwc.app

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/** Adds files to the VortexWC folder of Movies, Music or Pictures, where every app can see them. */
object PhoneStorage {
    const val FOLDER = "VortexWC"

    /** Returns the folder it went to. */
    suspend fun save(context: Context, file: File, name: String): String = withContext(Dispatchers.IO) {
        val ext = file.extension
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "mkv" -> "video/x-matroska"
            "opus" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/x-wav"
            "mp3" -> "audio/mpeg"
            else -> "video/$ext"
        }
        file.inputStream().use { save(context, it, name, mime) }
    }

    /** Returns the folder it went to. */
    suspend fun save(context: Context, input: InputStream, name: String, mime: String): String {
        val directory = when {
            mime.startsWith("video/") -> Environment.DIRECTORY_MOVIES
            mime.startsWith("audio/") || mime == "application/ogg" -> Environment.DIRECTORY_MUSIC
            else -> Environment.DIRECTORY_PICTURES
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
            val collection = when (directory) {
                Environment.DIRECTORY_MOVIES -> MediaStore.Video.Media.getContentUri(volume)
                Environment.DIRECTORY_MUSIC -> MediaStore.Audio.Media.getContentUri(volume)
                else -> MediaStore.Images.Media.getContentUri(volume)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/$FOLDER")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IOException("Android no permitió guardar en la galería.")
            try {
                val output = resolver.openOutputStream(uri)
                    ?: throw IOException("Android no permitió guardar en la galería.")
                output.use { copy(input, it) }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null) // our own unfinished entry
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val folder = File(Environment.getExternalStoragePublicDirectory(directory), FOLDER)
            if (!folder.isDirectory && !folder.mkdirs()) {
                throw IOException("No se pudo crear la carpeta $FOLDER.")
            }
            val file = generateSequence(0) { it + 1 }
                .map { n -> if (n == 0) name else "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.')}" }
                .map { File(folder, it) }
                .first { !it.exists() }
            try {
                file.outputStream().use { copy(input, it) }
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
        }
        return "$directory/$FOLDER"
    }

    private suspend fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            coroutineContext.ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            total += read
        }
        if (total == 0L) throw IOException("El archivo llegó vacío.")
    }
}
