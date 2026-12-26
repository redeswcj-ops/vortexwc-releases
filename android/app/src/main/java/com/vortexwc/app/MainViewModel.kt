package com.vortexwc.app

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** What to keep from a video. */
enum class Tab { VIDEO, AUDIO, COVER }

enum class Task { INSPECTING, DOWNLOADING, SAVING }

/** Screen state. Lives here so rotating the phone or receiving a link does not lose a download. */
class MainViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    var url by mutableStateOf(saved.get<String>(KEY_URL).orEmpty())
        private set
    var task by mutableStateOf<Task?>(null)
        private set

    /** Null while there is no way to know how much is left. */
    var progress by mutableStateOf<Float?>(null)
        private set

    /** One text per line. */
    var status by mutableStateOf(listOf(Msg(R.string.status_start)))
        private set
    var isError by mutableStateOf(false)
        private set

    // What the link holds. On screen: the video, else the photos, else the list.
    var preview by mutableStateOf<Video?>(null)
        private set
    var gallery by mutableStateOf<Gallery?>(null)
        private set
    var list by mutableStateOf<VideoList?>(null)
        private set
    var selected by mutableStateOf(emptySet<Int>())

    // Options of the video on screen
    var tab by mutableStateOf(Tab.VIDEO)
    /** Null means the best one. */
    var quality by mutableStateOf<Int?>(null)
    var videoFormat by mutableStateOf("mp4")
    var audioFormat by mutableStateOf("mp3")
    var start by mutableStateOf("")
    var end by mutableStateOf("")
    var subtitle by mutableStateOf<String?>(null)
    var addMetadata by mutableStateOf(true)
    var addCover by mutableStateOf(false)

    /** Installed yt-dlp, or the result of the last update the user asked for. */
    var engineStatus by mutableStateOf(Msg(R.string.engine_version, YtDlp.currentVersion(app)))
        private set
    var updatingEngine by mutableStateOf(false)
        private set

    /** A newer version of the app to offer. */
    var update by mutableStateOf<AppUpdate?>(null)
        private set

    private val context: Context = app
    private var inspection: Job? = null

    /** Address of the video on screen. In a list it is not the link the user wrote. */
    private var source = url

    /** Whether a search can start: a download already running comes first. */
    val canSearch: Boolean get() = task == null || task == Task.INSPECTING

    fun changeUrl(value: String) {
        if (value == url) return
        url = value
        saved[KEY_URL] = value
        // What is on screen (or being looked up) belongs to the previous link.
        // A download already running keeps going.
        inspection?.cancel()
        clearResults()
    }

    /** Text shared by another app or pasted: keeps only its link and looks it up. */
    fun receiveText(text: String?) {
        val link = firstUrl(text)
        if (link == null) {
            if (task == null) show(Msg(R.string.status_no_link), error = true)
            return
        }
        changeUrl(link)
        if (canSearch) search()
    }

    fun search() {
        if (!canSearch) return
        val link = firstUrl(url)
        if (link == null) {
            show(Msg(R.string.status_bad_link), error = true)
            return
        }
        changeUrl(link)
        launchSearch {
            clearResults()
            source = link
            display(Finder.find(context, link, this::say))
        }
    }

    fun openEntry(entry: Entry) {
        val from = list ?: return
        if (task != null) return
        launchSearch {
            say(Msg(R.string.status_searching))
            val found = Finder.open(context, entry, from.usedAccount, this::say)
            source = entry.url ?: source
            display(found)
        }
    }

    fun backToList() {
        if (task != null) return
        preview = null
        gallery = null
        show(Msg(R.string.status_choose_video))
    }

    /** For posts whose video is not all they have. The video stays on screen until there are photos. */
    fun searchPhotos() {
        if (task != null) return
        launchSearch {
            say(Msg(R.string.status_searching_photos))
            display(GalleryService.inspect(context, source))
        }
    }

    fun cancelSearch() {
        inspection?.cancel()
    }

    private fun launchSearch(block: suspend () -> Unit) {
        val previous = inspection
        inspection = viewModelScope.launch {
            try {
                previous?.cancelAndJoin()
                task = Task.INSPECTING
                progress = null
                block()
            } catch (e: CancellationException) {
                show(Msg(R.string.status_cancelled))
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Search failed: ${e.javaClass.simpleName}")
                show(e.explanation(R.string.error_link), error = true)
            } finally {
                task = null
            }
        }
    }

    private fun display(found: Found) {
        when (found) {
            is Video -> {
                resetOptions(found)
                preview = found
                gallery = null
                show(Msg(R.string.status_choose))
            }
            is Gallery -> {
                preview = null
                gallery = found
                selected = found.items.indices.toSet()
                show(Msg(R.string.status_choose))
            }
            is VideoList -> {
                preview = null
                gallery = null
                list = found
                show(Msg(R.string.status_choose_video))
            }
        }
    }

    private fun clearResults() {
        preview = null
        gallery = null
        list = null
        selected = emptySet()
    }

    /** Formats are a matter of taste and stay; the rest depends on each video. */
    private fun resetOptions(video: Video) {
        val tabs = tabsOf(video)
        if (tab !in tabs || tab == Tab.COVER) tab = tabs.first()
        quality = null
        start = ""
        end = ""
        subtitle = null
    }

    fun download() {
        val video = preview ?: return
        if (task != null) return
        if (tab == Tab.COVER) {
            saveCover(video)
            return
        }
        val audioOnly = tab == Tab.AUDIO
        val choice = try {
            val (from, to) = clip(start, end, video.duration)
            Choice(
                audioOnly = audioOnly,
                res = quality,
                format = if (audioOnly) audioFormat else videoFormat,
                start = from,
                end = to,
                subtitle = if (audioOnly) null else subtitle,
                metadata = addMetadata,
                cover = addCover,
            )
        } catch (e: UserError) {
            show(e.msg, error = true)
            return
        }
        val link = source
        work(Task.DOWNLOADING, Msg(R.string.status_starting)) {
            status = Downloader.download(context, link, video, choice) { fraction, message ->
                progress = fraction
                status = listOf(message)
            }
        }
    }

    private fun saveCover(video: Video) = work(Task.SAVING, Msg(R.string.status_saving_cover)) {
        val item = GalleryItem(
            isVideo = false,
            url = video.covers.firstOrNull() ?: throw UserError(Msg(R.string.error_no_cover)),
            ext = "jpg",
            preview = null,
            headers = video.headers,
            fallbacks = video.covers.drop(1),
        )
        GalleryService.save(context, item, GalleryService.baseName(video.title))
        show(Msg(R.string.done_cover, PhoneStorage.FOLDER))
    }

    fun saveSelected() {
        val from = gallery ?: return
        val chosen = selected.sorted()
        if (task != null || chosen.isEmpty()) return
        work(Task.SAVING, Msg(R.string.saving)) {
            progress = 0f
            val name = GalleryService.baseName(from.title)
            val failed = mutableSetOf<Int>()
            var lastError: Msg? = null
            chosen.forEachIndexed { done, index ->
                // Go easy on the network when the user's own account is involved.
                if (from.usedAccount && done > 0) delay(Random.nextLong(500, 1_500))
                show(Msg(R.string.status_saving_item, done + 1, chosen.size))
                try {
                    val suffix = if (from.items.size > 1) " %02d".format(index + 1) else ""
                    GalleryService.save(context, from.items[index], name + suffix)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed += index
                    lastError = e.explanation(R.string.error_file)
                }
                progress = (done + 1f) / chosen.size
            }
            val savedCount = chosen.size - failed.size
            if (failed.isEmpty()) {
                show(Msg(R.plurals.done_gallery, listOf(savedCount, PhoneStorage.FOLDER), quantity = savedCount))
            } else {
                show(Msg(R.string.done_partly, savedCount, chosen.size, lastError!!), error = true)
            }
            // Leave only the failed ones selected, ready to retry.
            if (gallery === from) selected = failed
        }
    }

    private fun work(kind: Task, message: Msg, block: suspend () -> Unit) {
        task = kind
        progress = null
        show(message)
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "$kind failed: ${e.javaClass.simpleName}")
                show(e.explanation(R.string.error_download), error = true)
            } finally {
                task = null
            }
        }
    }

    fun updateEngine() {
        if (updatingEngine) return
        updatingEngine = true
        engineStatus = Msg(R.string.engine_checking)
        viewModelScope.launch {
            try {
                Engine.ensureReady(context)
                val updated = YtDlp.update(context)
                val version = YtDlp.installedVersion(context).orEmpty()
                engineStatus = if (updated) Msg(R.string.engine_updated, version) else Msg(R.string.engine_latest, version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "yt-dlp was not updated", e)
                engineStatus = Msg(R.string.engine_not_updated, YtDlp.installedVersion(context).orEmpty())
            } finally {
                updatingEngine = false
            }
        }
    }

    fun checkAppUpdate() {
        viewModelScope.launch { update = AppUpdates.find(context) }
    }

    fun postponeAppUpdate() {
        update?.let { AppUpdates.postpone(context, it) }
        update = null
    }

    fun show(message: Msg, error: Boolean = false) {
        status = listOf(message)
        isError = error
    }

    private fun say(message: Msg) = show(message)

    private companion object {
        const val KEY_URL = "url"
        const val TAG = "VortexWC"
    }
}

/** What this video can give. */
internal fun tabsOf(video: Video): List<Tab> = buildList {
    if (video.hasVideo) add(Tab.VIDEO)
    if (video.hasAudio) add(Tab.AUDIO)
    if (video.covers.isNotEmpty()) add(Tab.COVER)
}

/**
 * The fragment written by the user, in seconds; an empty end means "no limit".
 *
 * @throws UserError when it makes no sense
 */
internal fun clip(start: String, end: String, duration: Int?): Pair<Int?, Int?> {
    fun time(text: String): Int? =
        if (text.isBlank()) null else parseTime(text) ?: throw UserError(Msg(R.string.clip_bad_time))

    val from = time(start)
    val to = time(end)
    if (to != null && to <= (from ?: 0)) throw UserError(Msg(R.string.clip_bad_end))
    if (from != null && duration != null && from >= duration) {
        throw UserError(Msg(R.string.clip_bad_start, durationText(duration)))
    }
    return from to to
}
