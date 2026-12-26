package com.vortexwc.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

class MainActivity : LocalizedActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // On rotation Android delivers the original intent again: only the first time counts.
        if (savedInstanceState == null) receive(intent)
        // Links shared while the app is already open (launchMode is singleTask).
        addOnNewIntentListener { receive(it) }

        setContent {
            VortexWCTheme {
                VortexWCScreen(viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.checkAppUpdate()
    }

    private fun receive(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            // Some apps send styled text, which getStringExtra would drop.
            viewModel.receiveText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
        }
    }
}

@Composable
fun VortexWCScreen(viewModel: MainViewModel) {
    val preview = viewModel.preview
    val gallery = viewModel.gallery
    val list = viewModel.list
    val nothingFound = preview == null && gallery == null && list == null

    ScrollingScreen {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 4.dp, top = 20.dp, end = 4.dp)
        ) {
            Text(
                text = "VortexWC",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.semantics { heading() }
            )
            Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyLarge, color = mutedColor)
        }

        viewModel.update?.let { UpdateCard(it, onLater = viewModel::postponeAppUpdate) }
        SearchCard(viewModel, showStatus = nothingFound)

        when {
            preview != null -> PreviewCard(viewModel, preview)
            gallery != null -> GalleryCard(viewModel, gallery)
            list != null -> ListCard(viewModel, list)
            else -> MainCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(R.drawable.ic_share)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.tip_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.tip_text), style = MaterialTheme.typography.bodyMedium, color = mutedColor)
                    }
                }
            }
        }

        Settings(viewModel)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchCard(viewModel: MainViewModel, showStatus: Boolean) {
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val search = {
        keyboard?.hide()
        viewModel.search()
    }
    MainCard {
        TextField(
            value = viewModel.url,
            onValueChange = viewModel::changeUrl,
            placeholder = { Text(stringResource(R.string.link)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_link), contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                if (viewModel.url.isNotEmpty()) {
                    IconButton(onClick = { viewModel.changeUrl("") }) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.clear),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            shape = ControlShape,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        if (viewModel.task == Task.INSPECTING) {
            SoftButton(stringResource(R.string.cancel_search), Modifier.fillMaxWidth(), onClick = viewModel::cancelSearch)
        } else {
            // One below the other when the text is large.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = if (largeText) 1 else 2
            ) {
                SoftButton(
                    text = stringResource(R.string.paste),
                    icon = R.drawable.ic_paste,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.receiveText(clipboard.getText()?.text) }
                )
                MainButton(
                    text = stringResource(R.string.search),
                    enabled = viewModel.task == null,
                    modifier = Modifier.weight(1f),
                    onClick = search
                )
            }
        }
        if (showStatus) StatusBlock(viewModel)
    }
}

/** What does not depend on a link. */
@Composable
private fun Settings(viewModel: MainViewModel) {
    val context = LocalContext.current
    Group {
        GroupRow(stringResource(R.string.accounts_title), icon = R.drawable.ic_person, end = RowEnd.OPENS) {
            context.startActivity(Intent(context, AccountsActivity::class.java))
        }
        RowDivider(ICON_ROW_INSET)
        LanguageRow()
        RowDivider(ICON_ROW_INSET)
        // yt-dlp must keep up with the changes of each website
        GroupRow(
            title = stringResource(R.string.update_engine),
            icon = R.drawable.ic_refresh,
            detail = viewModel.engineStatus.text(),
            enabled = !viewModel.updatingEngine,
            onClick = viewModel::updateEngine
        )
        RowDivider(ICON_ROW_INSET)
        GroupRow(
            title = stringResource(R.string.about_title),
            icon = R.drawable.ic_info,
            value = BuildConfig.VERSION_NAME,
            end = RowEnd.OPENS
        ) {
            context.startActivity(Intent(context, AboutActivity::class.java))
        }
    }
}

/** Offers a newer version. The browser downloads it, and Android asks before installing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateCard(update: AppUpdate, onLater: () -> Unit) {
    val context = LocalContext.current
    MainCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(R.drawable.ic_download)
            Text(stringResource(R.string.update_title, update.version), style = MaterialTheme.typography.titleMedium)
        }
        update.news(stringResource(R.string.language_code))?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(stringResource(R.string.update_hint), style = MaterialTheme.typography.bodySmall, color = mutedColor)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = if (largeText) 1 else 2
        ) {
            SoftButton(stringResource(R.string.update_later), Modifier.weight(1f), onClick = onLater)
            MainButton(stringResource(R.string.update_download), Modifier.weight(1f)) { openPage(context, update.apkUrl) }
        }
    }
}
