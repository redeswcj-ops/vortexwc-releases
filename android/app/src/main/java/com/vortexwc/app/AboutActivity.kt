package com.vortexwc.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

private const val WEBSITE_URL = "https://vortex.wicer.app"

/** Installed version, what the app does and where to find the rest. */
class AboutActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VortexWCTheme { AboutScreen(onClose = { finish() }) }
        }
    }
}

@Composable
private fun AboutScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val engine = remember { YtDlp.currentVersion(context) }

    ScrollingScreen {
        Header(stringResource(R.string.about_title), stringResource(R.string.back), onClose)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AppIcon()
            Text("VortexWC", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp))
            Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.engine_version, engine), style = MaterialTheme.typography.bodySmall, color = mutedColor)
        }
        Section(
            stringResource(R.string.about_what),
            stringResource(R.string.about_what_1),
            stringResource(R.string.about_what_2),
            stringResource(R.string.about_what_3),
        )
        Section(
            stringResource(R.string.about_privacy),
            stringResource(R.string.about_privacy_1),
            stringResource(R.string.about_privacy_2, SITES.joinToString { it.name }),
            stringResource(R.string.about_privacy_3),
            stringResource(R.string.about_privacy_4),
        )
        Section(stringResource(R.string.about_use), stringResource(R.string.about_use_1))
        Group(stringResource(R.string.about_links)) {
            LinkRow(stringResource(R.string.about_web), WEBSITE_URL, R.drawable.ic_language)
            RowDivider(ICON_ROW_INSET)
            LinkRow(stringResource(R.string.about_releases), APP_RELEASES_URL, R.drawable.ic_download)
            RowDivider(ICON_ROW_INSET)
            LinkRow(stringResource(R.string.about_source), SOURCE_CODE_URL, R.drawable.ic_code)
            RowDivider(ICON_ROW_INSET)
            GroupRow(stringResource(R.string.licenses_title), icon = R.drawable.ic_document, end = RowEnd.OPENS) {
                context.startActivity(Intent(context, LicensesActivity::class.java))
            }
        }
    }
}

/** The launcher icon. Compose cannot paint adaptive icons, so its two layers are drawn here. */
@Composable
private fun AppIcon() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(84.dp)
            .clip(RoundedCornerShape(20.dp))
    ) {
        listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground).forEach {
            Image(painterResource(it), contentDescription = null, modifier = Modifier.requiredSize(126.dp))
        }
    }
}

@Composable
private fun Section(title: String, vararg paragraphs: String) = Group(title) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = mutedColor) }
    }
}
