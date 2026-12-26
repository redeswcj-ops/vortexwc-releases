package com.vortexwc.app

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VortexApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Language.migrate(this)
        try {
            WebSession.clearInterrupted(this)
        } catch (e: Exception) {
            Log.w("VortexWC", "WebView not available")
        }
        // Warm up in the background; downloads wait for it and retry if it failed.
        scope.launch {
            AccountStore.deleteLeftovers(this@VortexApplication)
            Downloader.deleteLeftovers(this@VortexApplication)
            try {
                Engine.ensureReady(this@VortexApplication)
            } catch (e: Exception) {
                Log.e("VortexWC", "Error initializing yt-dlp / FFmpeg", e)
                return@launch
            }
            try {
                YtDlp.updateIfDue(this@VortexApplication)
            } catch (e: Exception) {
                // Offline, for example. The installed copy keeps working; retried on the next start.
                Log.w("VortexWC", "yt-dlp was not updated", e)
            }
        }
    }
}
