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

private val VIDEO_FORMATS = listOf("mp4" to "MP4 (recomendado)", "mkv" to "MKV")
private val AUDIO_FORMATS = listOf(
    "mp3" to "MP3 (320 kbps)",
    "m4a" to "M4A (AAC)",
    "opus" to "Opus",
    "wav" to "WAV (sin compresión)",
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
        text = viewModel.status,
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
            viewModel.show("Sin permiso de almacenamiento no podemos guardar en el teléfono.", error = true)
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
            Text(text = "Leído con tu cuenta: sin ella esta web no lo muestra.", fontSize = 13.sp, color = WARNING)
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
                                Tab.VIDEO -> "Vídeo"
                                Tab.AUDIO -> "Audio"
                                Tab.COVER -> "Portada"
                            }
                        )
                    }
                )
            }
        }

        when (tab) {
            Tab.VIDEO -> {
                Picker(
                    label = "Calidad",
                    options = listOf<Pair<Int?, String>>(null to "Máxima disponible") +
                        video.qualities.map { it.res to it.label },
                    selected = viewModel.quality,
                    enabled = idle,
                    onSelect = { viewModel.quality = it }
                )
                Picker(
                    label = "Formato",
                    options = VIDEO_FORMATS,
                    selected = viewModel.videoFormat,
                    enabled = idle,
                    onSelect = { viewModel.videoFormat = it }
                )
            }
            Tab.AUDIO -> Picker(
                label = "Formato",
                options = AUDIO_FORMATS,
                selected = viewModel.audioFormat,
                enabled = idle,
                onSelect = { viewModel.audioFormat = it }
            )
            Tab.COVER -> Text(
                text = "Guarda la imagen de portada con el mayor tamaño que ofrezca la web.",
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
                    viewModel.task == Task.DOWNLOADING -> "Descargando…"
                    viewModel.task == Task.SAVING -> "Guardando…"
                    tab == Tab.VIDEO -> "Descargar vídeo"
                    tab == Tab.AUDIO -> "Descargar audio"
                    else -> "Descargar portada"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        StatusBlock(viewModel)

        if (!holdsOnlyVideos(viewModel.url) && !Reddit.supports(viewModel.url)) {
            TextButton(onClick = viewModel::searchPhotos, enabled = idle) {
                Text("¿La publicación tiene fotos? Buscarlas")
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
                "Mostramos los primeros $MAX_ENTRIES. Toca uno para ver sus opciones."
            } else {
                "${list.entries.size} vídeos. Toca uno para ver sus opciones."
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
        Text("‹ Volver a la lista")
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
            contentDescription = "Portada de ${video.title}",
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
        Text(if (expanded) "Menos opciones" else "Más opciones")
    }
    if (!expanded) return

    val audioOnly = viewModel.tab == Tab.AUDIO
    Text(
        text = "Solo un fragmento (vacío = entero). Ejemplo: 1:30",
        fontSize = 13.sp,
        color = MUTED
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2
    ) {
        TimeField("Desde", viewModel.start, idle, Modifier.weight(1f)) { viewModel.start = it }
        TimeField("Hasta", viewModel.end, idle, Modifier.weight(1f)) { viewModel.end = it }
    }
    if (!audioOnly && video.subtitles.isNotEmpty()) {
        Picker(
            label = "Subtítulos dentro del vídeo",
            options = listOf<Pair<String?, String>>(null to "Sin subtítulos") +
                video.subtitles.map { it to languageName(it) },
            selected = viewModel.subtitle,
            enabled = idle,
            onSelect = { viewModel.subtitle = it }
        )
    }
    Option("Guardar título y autor en el archivo", viewModel.addMetadata, idle) { viewModel.addMetadata = it }
    // WAV has nowhere to put a picture.
    if (!(audioOnly && viewModel.audioFormat == "wav") && video.covers.isNotEmpty()) {
        Option("Añadir la portada al archivo", viewModel.addCover, idle) { viewModel.addCover = it }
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
    val spanish = Locale("es")
    val name = Locale.forLanguageTag(code.replace('_', '-')).getDisplayName(spanish)
    return if (name.isBlank() || name == code) code else "${name.replaceFirstChar { it.uppercase(spanish) }} ($code)"
}
