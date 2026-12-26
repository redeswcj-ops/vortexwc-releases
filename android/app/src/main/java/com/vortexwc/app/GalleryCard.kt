package com.vortexwc.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

private const val COLUMNS = 3

/** Photos and videos found in a post, to choose which ones go to the phone's gallery. */
@Composable
fun GalleryCard(viewModel: MainViewModel, gallery: Gallery) {
    val selected = viewModel.selected
    val idle = viewModel.task == null

    val withStorage = rememberStorageAccess(viewModel)

    BackToList(viewModel)
    MainCard {
        Text(
            text = gallery.title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        gallery.notice?.let { Warning(it.text()) }
        if (gallery.truncated) {
            Warning(pluralStringResource(R.plurals.gallery_truncated, gallery.items.size, gallery.items.size))
        }
        if (gallery.usedAccount) Warning(stringResource(R.string.gallery_account))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.gallery_selected, selected.size, gallery.items.size),
                style = MaterialTheme.typography.bodyMedium,
                color = mutedColor,
                modifier = Modifier.weight(1f)
            )
            val allSelected = selected.size == gallery.items.size
            TextButton(
                onClick = {
                    viewModel.selected = if (allSelected) emptySet() else gallery.items.indices.toSet()
                },
                enabled = idle
            ) {
                Text(stringResource(if (allSelected) R.string.gallery_none else R.string.gallery_all))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            gallery.items.indices.chunked(COLUMNS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { index ->
                        GalleryCell(
                            item = gallery.items[index],
                            description = stringResource(
                                R.string.gallery_position,
                                stringResource(if (gallery.items[index].isVideo) R.string.video else R.string.image),
                                index + 1,
                                gallery.items.size,
                            ),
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
        }

        MainButton(
            text = stringResource(R.string.gallery_save, selected.size),
            enabled = idle && selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            onClick = { withStorage(viewModel::saveSelected) }
        )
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
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .toggleable(value = isSelected, enabled = enabled, role = Role.Checkbox, onValueChange = onToggle)
            .semantics { contentDescription = description }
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
                modifier = Modifier.fillMaxSize()
            )
        }
        if (item.isVideo) {
            Icon(
                painterResource(R.drawable.ic_play),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .size(24.dp)
                    .background(Color(0x99000000), CircleShape)
                    .padding(4.dp)
            )
        }
        // The white ring stands out on any picture.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(24.dp)
                .background(if (isSelected) Color(0xFF1D5BDB) else Color(0x66000000), CircleShape)
                .border(1.5.dp, Color.White, CircleShape)
        ) {
            if (isSelected) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
