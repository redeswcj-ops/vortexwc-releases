package com.vortexwc.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.util.Locale

private val MUTED = Color(0xFF475569)
private val WARNING = Color(0xFF92400E)

@Composable
private fun videoFormats() = listOf("mp4" to stringResource(R.string.format_recommended, "MP4"), "mkv" to "MKV")

@Composable
private fun audioFormats() = listOf(
    "mp3" to "MP3 (320 kbps)",
    "m4a" to "M4A (AAC)",
    "opus" to "Opus",
    "wav" to stringResource(R.string.format_uncompressed, "WAV"),
)

/** The white card every block of the screen uses. */
@Composable
fun MainCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** What the app is doing now, next to the button that started it. */
@Composable
fun StatusBlock(viewModel: MainViewModel) {
    if (viewModel.task != null) {
        val bar = Modifier
            .fillMaxWidth()
            .height(8.dp)
        val progress = viewModel.progress
        if (progress == null) {
            LinearProgressIndicator(modifier = bar)
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = bar)
        }
    }
    Text(
        text = viewModel.status.map { it.text() }.joinToString("\n"),
        fontSize = 13.sp,
        color = if (viewModel.isError) Color(0xFFBE123C) else MUTED,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/** Runs what it receives once the app may write files. Only Android 9 and older ask for it. */
@Composable
fun rememberStorageAccess(viewModel: MainViewModel): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            pending?.invoke()
        } else {
            viewModel.show(Msg(R.string.storage_denied), error = true)
        }
        pending = null
    }
    return { action ->
        val name = Manifest.permission.WRITE_EXTERNAL_STORAGE
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, name) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pending = action
            launcher.launch(name)
        } else {
            action()
        }
    }
}

/** A video found in the link, with what can be kept from it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreviewCard(viewModel: MainViewModel, video: Video) {
    val idle = viewModel.task == null
    val withStorage = rememberStorageAccess(viewModel)
    val tab = viewModel.tab

    MainCard {
        BackToList(viewModel)
        Cover(video)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = video.platform,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1D4ED8),
                modifier = Modifier
                    .background(Color(0xFFDBEAFE), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
            video.duration?.let {
                Text(
                    text = durationText(it),
                    fontSize = 12.sp,
                    color = MUTED,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
        }
        Text(text = video.title, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        video.author?.let {
            Text(text = it, fontSize = 13.sp, color = MUTED, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (video.usedAccount) {
            Text(text = stringResource(R.string.read_with_account), fontSize = 13.sp, color = WARNING)
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabsOf(video).forEach { value ->
                FilterChip(
                    selected = tab == value,
                    onClick = { viewModel.tab = value },
                    enabled = idle,
                    label = {
                        Text(
                            when (value) {
                                Tab.VIDEO -> stringResource(R.string.video)
                                Tab.AUDIO -> stringResource(R.string.audio)
                                Tab.COVER -> stringResource(R.string.cover)
                            }
                        )
                    }
                )
            }
        }

        when (tab) {
            Tab.VIDEO -> {
                Picker(
                    label = stringResource(R.string.quality),
                    options = listOf<Pair<Int?, String>>(null to stringResource(R.string.quality_best)) +
                        video.qualities.map { it.res to it.label },
                    selected = viewModel.quality,
                    enabled = idle,
                    onSelect = { viewModel.quality = it }
                )
                Picker(
                    label = stringResource(R.string.format),
                    options = videoFormats(),
                    selected = viewModel.videoFormat,
                    enabled = idle,
                    onSelect = { viewModel.videoFormat = it }
                )
            }
            Tab.AUDIO -> Picker(
                label = stringResource(R.string.format),
                options = audioFormats(),
                selected = viewModel.audioFormat,
                enabled = idle,
                onSelect = { viewModel.audioFormat = it }
            )
            Tab.COVER -> Text(
                text = stringResource(R.string.cover_text),
                fontSize = 13.sp,
                color = MUTED
            )
        }

        if (tab != Tab.COVER) MoreOptions(viewModel, video, idle)

        Button(
            onClick = { withStorage(viewModel::download) },
            enabled = idle,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) {
            Text(
                text = when {
                    viewModel.task == Task.DOWNLOADING -> stringResource(R.string.downloading_short)
                    viewModel.task == Task.SAVING -> stringResource(R.string.saving)
                    tab == Tab.VIDEO -> stringResource(R.string.download_video)
                    tab == Tab.AUDIO -> stringResource(R.string.download_audio)
                    else -> stringResource(R.string.download_cover)
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        StatusBlock(viewModel)

        if (!holdsOnlyVideos(viewModel.url) && !Reddit.supports(viewModel.url)) {
            TextButton(onClick = viewModel::searchPhotos, enabled = idle) {
                Text(stringResource(R.string.search_photos))
            }
        }
    }
}

/** Videos found in a playlist, a channel or a page. */
@Composable
fun ListCard(viewModel: MainViewModel, list: VideoList) {
    val idle = viewModel.task == null
    MainCard {
        Text(text = list.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            text = if (list.entries.size >= MAX_ENTRIES) {
                stringResource(R.string.list_truncated, MAX_ENTRIES)
            } else {
                pluralStringResource(R.plurals.list_count, list.entries.size, list.entries.size)
            },
            fontSize = 13.sp,
            color = MUTED
        )
        StatusBlock(viewModel)
        Column {
            list.entries.forEach { entry ->
                HorizontalDivider(color = Color(0xFFE2E8F0))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = idle, role = Role.Button) { viewModel.openEntry(entry) }
                        .heightIn(min = 48.dp)
                        .padding(vertical = 10.dp)
                ) {
                    Text(
                        text = entry.title,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    entry.duration?.let { Text(text = durationText(it), fontSize = 12.sp, color = MUTED) }
                }
            }
        }
    }
}

@Composable
fun BackToList(viewModel: MainViewModel) {
    if (viewModel.list == null) return
    TextButton(onClick = viewModel::backToList, enabled = viewModel.task == null) {
        Text(stringResource(R.string.back_to_list))
    }
}

@Composable
private fun Cover(video: Video) {
    var candidate by remember(video) { mutableIntStateOf(0) }
    val address = video.covers.getOrNull(candidate) ?: return
    val context = LocalContext.current
    val request = remember(address) {
        ImageRequest.Builder(context)
            .data(address)
            .apply { video.headers.forEach { (name, value) -> addHeader(name, value) } }
            .crossfade(true)
            .build()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0F172A))
    ) {
        AsyncImage(
            model = request,
            contentDescription = stringResource(R.string.cover_of, video.title),
            contentScale = ContentScale.Fit,
            onError = { if (address == video.covers.getOrNull(candidate)) candidate++ },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoreOptions(viewModel: MainViewModel, video: Video, idle: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) stringResource(R.string.options_less) else stringResource(R.string.options_more))
    }
    if (!expanded) return

    val audioOnly = viewModel.tab == Tab.AUDIO
    Text(
        text = stringResource(R.string.fragment),
        fontSize = 13.sp,
        color = MUTED
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2
    ) {
        TimeField(stringResource(R.string.from), viewModel.start, idle, Modifier.weight(1f)) { viewModel.start = it }
        TimeField(stringResource(R.string.to), viewModel.end, idle, Modifier.weight(1f)) { viewModel.end = it }
    }
    if (!audioOnly && video.subtitles.isNotEmpty()) {
        Picker(
            label = stringResource(R.string.subtitles),
            options = listOf<Pair<String?, String>>(null to stringResource(R.string.subtitles_none)) +
                video.subtitles.map { it to languageName(it) },
            selected = viewModel.subtitle,
            enabled = idle,
            onSelect = { viewModel.subtitle = it }
        )
    }
    Option(stringResource(R.string.option_metadata), viewModel.addMetadata, idle) { viewModel.addMetadata = it }
    // WAV has nowhere to put a picture.
    if (!(audioOnly && viewModel.audioFormat == "wav") && video.covers.isNotEmpty()) {
        Option(stringResource(R.string.option_cover), viewModel.addCover, idle) { viewModel.addCover = it }
    }
}

@Composable
private fun TimeField(label: String, value: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        // The numeric keyboards of many phones have no colon.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    )
}

@Composable
private fun Option(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(text = text, fontSize = 14.sp, modifier = Modifier.weight(1f))
    }
}

/** Drop-down list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Picker(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = it }
    ) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == selected }?.second.orEmpty(),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun languageName(code: String): String {
    val locale = Locale.getDefault()
    val name = Locale.forLanguageTag(code.replace('_', '-')).getDisplayName(locale)
    return if (name.isBlank() || name == code) code else "${name.replaceFirstChar { it.uppercase(locale) }} ($code)"
}
