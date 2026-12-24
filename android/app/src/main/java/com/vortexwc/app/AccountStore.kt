package com.vortexwc.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Session cookies, one encrypted file per network. The key never leaves Android Keystore, and
 * noBackupFilesDir is left out of every backup. Never log what these functions handle.
 */
object AccountStore {
    private const val KEY_ALIAS = "vortexwc-accounts"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12

    fun connected(context: Context): Set<String> =
        SITES.map { it.id }.filterTo(mutableSetOf()) { file(context, it).exists() }

    fun save(context: Context, site: Site, cookies: Map<String, String>) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(site.id.toByteArray())
        val encrypted = cipher.iv + cipher.doFinal(cookieHeader(cookies).toByteArray())

        val target = file(context, site.id)
        target.parentFile?.mkdirs()
        val atomic = AtomicFile(target)
        val output = atomic.startWrite()
        try {
            output.write(encrypted)
            atomic.finishWrite(output)
        } catch (e: IOException) {
            atomic.failWrite(output)
            throw e
        }
    }

    /** Null when not connected. A file that can no longer be decrypted counts as signed out. */
    fun load(context: Context, site: Site): Map<String, String>? {
        val source = file(context, site.id)
        if (!source.exists()) return null
        return try {
            val data = AtomicFile(source).readFully()
            if (data.size <= IV_SIZE) throw GeneralSecurityException("Archivo incompleto")
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, IV_SIZE))
            cipher.updateAAD(site.id.toByteArray())
            parseCookies(String(cipher.doFinal(data, IV_SIZE, data.size - IV_SIZE)))
        } catch (e: GeneralSecurityException) {
            delete(context, site)
            null
        }
    }

    fun delete(context: Context, site: Site) = AtomicFile(file(context, site.id)).delete()

    /** yt-dlp only accepts cookies as a file: it lives in private storage while [block] runs. */
    fun <T> withCookieFile(context: Context, site: Site, cookies: Map<String, String>, block: (File) -> T): T {
        val folder = temporaryFolder(context).apply { mkdirs() }
        val file = File.createTempFile("session", ".txt", folder)
        try {
            file.writeText(netscapeCookies(site.domain, cookies))
            return block(file)
        } finally {
            file.delete()
        }
    }

    /** Removes what a crash may have left behind. Call it only when the app starts. */
    fun deleteLeftovers(context: Context) {
        temporaryFolder(context).deleteRecursively()
    }

    private fun temporaryFolder(context: Context) = File(context.noBackupFilesDir, "session-tmp")

    private fun file(context: Context, id: String) = File(context.noBackupFilesDir, "accounts/$id")

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }
}
