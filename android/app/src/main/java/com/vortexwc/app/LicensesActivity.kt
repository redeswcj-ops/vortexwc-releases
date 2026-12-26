package com.vortexwc.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

/** Where the source code of the app is offered. */
const val SOURCE_CODE_URL = "https://github.com/redeswcj-ops/vortexwc-releases/tree/main/android"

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
    val assets = LocalContext.current.assets
    fun read(file: String) = assets.open("licenses/$file").bufferedReader().use { it.readText() }

    val components = remember { parseLicenses(read("index.json")) }
    var openName by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val open = components.find { it.name == openName }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (open == null) {
            Header(stringResource(R.string.licenses_title), onClose)
            LazyColumn(state = listState, contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 24.dp)) {
                item {
                    Text(
                        text = stringResource(R.string.licenses_intro, BuildConfig.VERSION_NAME),
                        fontSize = 14.sp,
                        color = Color(0xFF475569)
                    )
                    Link(stringResource(R.string.about_source, SOURCE_CODE_URL.removePrefix("https://")), SOURCE_CODE_URL)
                }
                components.groupBy { it.group }.forEach { (group, members) ->
                    item {
                        Text(
                            text = stringResource(LICENSE_GROUPS.getValue(group)),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp)
                        )
                    }
                    items(members) { component ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openName = component.name }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(component.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(licenseName(component.license), fontSize = 13.sp, color = Color(0xFF475569))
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
            Header(open.title) { openName = null }
            SelectionContainer {
                LazyColumn(contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 24.dp)) {
                    item {
                        Text(licenseName(open.license), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Link(open.url.removePrefix("https://"), open.url)
                        if (open.note.isNotEmpty()) {
                            Text(LICENSE_NOTES[open.note]?.let { stringResource(it) } ?: open.note, fontSize = 14.sp, color = Color(0xFF475569))
                        }
                    }
                    items(paragraphs) { paragraph ->
                        Text(
                            text = paragraph.trimIndent(),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun Header(title: String, onBack: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, end = 12.dp, bottom = 8.dp)
    ) {
        Text(
            text = title,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
    }
}

@Composable
internal fun Link(text: String, url: String) {
    val context = LocalContext.current
    Text(
        text = text,
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clickable { openPage(context, url) }
            .padding(vertical = 8.dp)
    )
}

internal fun openPage(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Log.w("VortexWC", "No browser to open $url")
    }
}
