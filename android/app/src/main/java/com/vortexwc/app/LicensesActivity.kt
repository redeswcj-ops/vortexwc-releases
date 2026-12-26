package com.vortexwc.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

/** Where the source code of the app is offered. */
const val SOURCE_CODE_URL = "https://github.com/redeswcj-ops/vortexwc-releases/tree/main/android"

private val LIST_EDGES = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp)

/** Codes of index.json and the text of each one. */
internal val LICENSE_GROUPS = mapOf(
    "app" to R.string.licenses_group_app,
    "android" to R.string.licenses_group_android,
    "download" to R.string.licenses_group_download,
    "python" to R.string.licenses_group_python,
    "ffmpeg_video" to R.string.licenses_group_ffmpeg_video,
    "ffmpeg_audio" to R.string.licenses_group_ffmpeg_audio,
    "ffmpeg_text" to R.string.licenses_group_ffmpeg_text,
    "ffmpeg_system" to R.string.licenses_group_ffmpeg_system,
)

/** The other notes are quotes of each licence. */
internal val LICENSE_NOTES = mapOf(
    "@youtubedl" to R.string.license_note_youtubedl,
    "@ffmpeg" to R.string.license_note_ffmpeg,
    "@ytdlp" to R.string.license_note_ytdlp,
    "@ytdlp_ejs" to R.string.license_note_ytdlp_ejs,
    "@sqlite" to R.string.license_note_sqlite,
)

/** Licences go by their international name, except this one. */
@Composable
private fun licenseName(name: String) = name.replace("@public_domain", stringResource(R.string.license_public_domain))

/** A third-party component inside the APK. [texts] are files of assets/licenses, without ".txt". */
data class LicensedComponent(
    val group: String,
    val name: String,
    val version: String,
    val license: String,
    val url: String,
    val note: String,
    val texts: List<String>,
) {
    val title get() = "$name $version".trim()
}

fun parseLicenses(index: String): List<LicensedComponent> {
    val array = JSONArray(index)
    return List(array.length()) { i ->
        val item = array.getJSONObject(i)
        val texts = item.getJSONArray("texts")
        LicensedComponent(
            group = item.getString("group"),
            name = item.getString("name"),
            version = item.getString("version"),
            license = item.getString("license"),
            url = item.getString("url"),
            note = item.optString("note"),
            texts = List(texts.length()) { texts.getString(it) },
        )
    }
}

/** Licences of what the app contains. Everything is inside the APK, so it works offline. */
class LicensesActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VortexWCTheme { LicensesScreen(onClose = { finish() }) }
        }
    }
}

@Composable
private fun LicensesScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val assets = context.assets
    fun read(file: String) = assets.open("licenses/$file").bufferedReader().use { it.readText() }

    val components = remember { parseLicenses(read("index.json")) }
    var openName by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val open = components.find { it.name == openName }

    Screen {
        if (open == null) {
            LazyColumn(state = listState, contentPadding = LIST_EDGES, modifier = Modifier.navigationBarsPadding()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Header(stringResource(R.string.licenses_title), stringResource(R.string.back), onClose)
                        Text(
                            text = stringResource(R.string.licenses_intro, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodyMedium,
                            color = mutedColor,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        Group { LinkRow(stringResource(R.string.about_source), SOURCE_CODE_URL, R.drawable.ic_code) }
                    }
                }
                components.groupBy { it.group }.forEach { (group, members) ->
                    item {
                        GroupTitle(stringResource(LICENSE_GROUPS.getValue(group)), Modifier.padding(top = 28.dp, bottom = 8.dp))
                    }
                    itemsIndexed(members) { index, component ->
                        // Each row is drawn on its own, so the ends of the card are rounded here.
                        val top = if (index == 0) 20.dp else 0.dp
                        val bottom = if (index == members.lastIndex) 20.dp else 0.dp
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(top, top, bottom, bottom))
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            if (index > 0) RowDivider()
                            GroupRow(component.title, detail = licenseName(component.license), end = RowEnd.OPENS) {
                                openName = component.name
                            }
                        }
                    }
                }
            }
        } else {
            BackHandler { openName = null }
            // In paragraphs: a whole licence is too long for a single Text.
            val paragraphs = remember(open) {
                open.texts.flatMap { read("$it.txt").trim('\n').split(Regex("\n{2,}")) + "———" }.dropLast(1)
            }
            LazyColumn(contentPadding = LIST_EDGES, modifier = Modifier.navigationBarsPadding()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Header(open.title, stringResource(R.string.licenses_title)) { openName = null }
                        SelectionContainer {
                            Column(modifier = Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(licenseName(open.license), style = MaterialTheme.typography.titleMedium)
                                if (open.note.isNotEmpty()) {
                                    Text(
                                        text = LICENSE_NOTES[open.note]?.let { stringResource(it) } ?: open.note,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = mutedColor
                                    )
                                }
                            }
                        }
                        Group {
                            GroupRow(open.url.removePrefix("https://"), end = RowEnd.LEAVES, highlighted = true) {
                                openPage(context, open.url)
                            }
                        }
                    }
                }
                items(paragraphs) { paragraph ->
                    SelectionContainer {
                        Text(
                            text = paragraph.trimIndent(),
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 12.dp, end = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

/** A row that opens a page in the browser. */
@Composable
internal fun LinkRow(title: String, url: String, @DrawableRes icon: Int) {
    val context = LocalContext.current
    GroupRow(title, icon = icon, detail = url.removePrefix("https://"), end = RowEnd.LEAVES) { openPage(context, url) }
}

internal fun openPage(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Log.w("VortexWC", "No browser to open $url")
    }
}
