package com.vortexwc.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
fun VortexWCTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = Color(0xFF2563EB),
        secondary = Color(0xFF0EA5E9),
        background = Color(0xFFF4F7FB),
        surface = Color(0xFFFFFFFF),
        onPrimary = Color.White,
        onBackground = Color(0xFF0F172A),
        onSurface = Color(0xFF0F172A),
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VortexWCScreen(viewModel: MainViewModel) {
    val task = viewModel.task
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val preview = viewModel.preview
    val gallery = viewModel.gallery
    val list = viewModel.list
    val search = {
        keyboard?.hide()
        viewModel.search()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFEFF6FF), Color(0xFFF4F7FB))
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        // Header
        Column {
            // The buttons go below the name when the text is large.
            FlowRow(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "VortexWC",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF2563EB)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LanguageButton(short = true)
                    OutlinedButton(
                        onClick = { context.startActivity(Intent(context, AccountsActivity::class.java)) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(stringResource(R.string.accounts_title))
                    }
                }
            }
            Text(
                text = stringResource(R.string.tagline),
                fontSize = 14.sp,
                color = Color(0xFF5B6B82)
            )
        }

        viewModel.update?.let { UpdateCard(it, onLater = viewModel::postponeAppUpdate) }

        MainCard {
            OutlinedTextField(
                value = viewModel.url,
                onValueChange = viewModel::changeUrl,
                label = { Text(stringResource(R.string.link)) },
                placeholder = { Text("https://…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { viewModel.receiveText(clipboard.getText()?.text) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.paste))
                }
                OutlinedButton(
                    onClick = { viewModel.changeUrl("") },
                    enabled = viewModel.url.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.clear))
                }
            }
            val buttonModifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
            if (task == Task.INSPECTING) {
                OutlinedButton(
                    onClick = viewModel::cancelSearch,
                    shape = RoundedCornerShape(14.dp),
                    modifier = buttonModifier
                ) {
                    Text(stringResource(R.string.cancel_search), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = search,
                    enabled = task == null,
                    shape = RoundedCornerShape(14.dp),
                    modifier = buttonModifier
                ) {
                    Text(stringResource(R.string.search), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (preview == null && gallery == null && list == null) StatusBlock(viewModel)
        }

        when {
            preview != null -> PreviewCard(viewModel, preview)
            gallery != null -> GalleryCard(viewModel, gallery)
            list != null -> ListCard(viewModel, list)
        }

        // Info Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFE0F2FE)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.tip_title),
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0369A1),
                    fontSize = 14.sp
                )
                Text(
                    text = stringResource(R.string.tip_text),
                    color = Color(0xFF0C4A6E),
                    fontSize = 13.sp
                )
            }
        }

        // yt-dlp must keep up with the changes of each website
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = viewModel.engineStatus.text(),
                fontSize = 12.sp,
                color = Color(0xFF5B6B82),
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = viewModel::updateEngine, enabled = !viewModel.updatingEngine) {
                Text(stringResource(R.string.update_engine), fontSize = 12.sp)
            }
        }
        OutlinedButton(
            onClick = { context.startActivity(Intent(context, AboutActivity::class.java)) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.about_app, BuildConfig.VERSION_NAME))
        }
    }
}

/** Offers a newer version. The browser downloads it, and Android asks before installing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateCard(update: AppUpdate, onLater: () -> Unit) {
    val context = LocalContext.current
    MainCard {
        Text(
            text = stringResource(R.string.update_title, update.version),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF2563EB)
        )
        update.news(stringResource(R.string.language_code))?.let { Text(it, fontSize = 14.sp) }
        Text(stringResource(R.string.update_hint), fontSize = 13.sp, color = Color(0xFF5B6B82))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { openPage(context, update.apkUrl) }, shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.update_download))
            }
            OutlinedButton(onClick = onLater, shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.update_later))
            }
        }
    }
}
