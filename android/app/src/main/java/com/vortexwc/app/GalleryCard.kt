package com.vortexwc.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest

private const val COLUMNS = 3

/** Photos and videos found in a post, to choose which ones go to the phone's gallery. */
@Composable
fun GalleryCard(viewModel: MainViewModel, gallery: Gallery) {
    val selected = viewModel.selected
    val idle = viewModel.task == null

    val withStorage = rememberStorageAccess(viewModel)

    MainCard {
        BackToList(viewModel)
        Text(
            text = gallery.title,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (gallery.notice != null) {
            Text(text = gallery.notice, fontSize = 13.sp, color = Color(0xFF92400E))
        }
        if (gallery.truncated) {
            Text(
                text = "Hay más contenido: solo mostramos los primeros ${gallery.items.size} archivos.",
                fontSize = 13.sp,
                color = Color(0xFF92400E)
            )
        }
        if (gallery.usedAccount) {
            Text(
                text = "Leído con tu cuenta. Guardar mucho de una vez puede hacer que la red la limite.",
                fontSize = 13.sp,
                color = Color(0xFF92400E)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${selected.size} de ${gallery.items.size} seleccionadas",
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            val allSelected = selected.size == gallery.items.size
            TextButton(
                onClick = {
                    viewModel.selected = if (allSelected) emptySet() else gallery.items.indices.toSet()
                },
                enabled = idle
            ) {
                Text(if (allSelected) "Quitar todas" else "Elegir todas")
            }
        }

        gallery.items.indices.chunked(COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { index ->
                    GalleryCell(
                        item = gallery.items[index],
                        description = "${index + 1} de ${gallery.items.size}",
                        isSelected = index in selected,
                        enabled = idle,
                        onToggle = { checked ->
                            viewModel.selected = if (checked) selected + index else selected - index
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(COLUMNS - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }

        Button(
            onClick = { withStorage(viewModel::saveSelected) },
            enabled = idle && selected.isNotEmpty(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) {
            Text("Guardar en la galería (${selected.size})", fontWeight = FontWeight.Bold)
        }
        StatusBlock(viewModel)
    }
}

@Composable
private fun GalleryCell(
    item: GalleryItem,
    description: String,
    isSelected: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(12.dp)
    val kind = if (item.isVideo) "Vídeo" else "Imagen"
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(Color(0xFFE2E8F0))
            .border(3.dp, if (isSelected) Color(0xFF2563EB) else Color.Transparent, shape)
            .toggleable(value = isSelected, enabled = enabled, role = Role.Checkbox, onValueChange = onToggle)
            .semantics { contentDescription = "$kind $description" }
    ) {
        if (item.preview != null) {
            val request = remember(item) {
                ImageRequest.Builder(context)
                    .data(item.preview)
                    .apply {
                        // Previews live on public servers: they never need the session.
                        item.headers
                            .filterKeys { !it.equals("Cookie", ignoreCase = true) }
                            .forEach { (name, value) -> addHeader(name, value) }
                    }
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
            )
        }
        if (item.isVideo) {
            Text(
                text = "Vídeo",
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color(0xB3000000), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Checkbox(
            checked = isSelected,
            onCheckedChange = null,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .background(Color(0xCCFFFFFF), RoundedCornerShape(4.dp))
        )
    }
}
