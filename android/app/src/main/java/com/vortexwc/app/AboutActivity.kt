package com.vortexwc.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val WEBSITE_URL = "https://vortex.wicer.app"
private const val RELEASES_URL = "https://github.com/redeswcj-ops/vortexwc-releases/releases"

/** Installed version, what the app does and where to find the rest. */
class AboutActivity : ComponentActivity() {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Header("Acerca de", onClose)
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AppIcon()
                Column {
                    Text("VortexWC", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Versión ${BuildConfig.VERSION_NAME}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Motor yt-dlp $engine", fontSize = 13.sp, color = Color(0xFF475569))
                }
            }
            Section(
                "Qué hace",
                "Descarga vídeos, música en MP3 y fotos a partir de un enlace y los guarda en tu teléfono.",
                "Admite enlaces de YouTube, Instagram, TikTok, Facebook, X (Twitter), Pinterest, Reddit, Vimeo, " +
                    "Dailymotion, Twitch, Flickr e Imgur, y de otras webs compatibles con sus motores, yt-dlp y gallery-dl.",
                "No todos los enlaces funcionan: depende de cada red, y algunas piden iniciar sesión.",
            )
            Section(
                "Privacidad",
                "Las descargas usan la conexión de tu teléfono y van directas desde cada web, sin pasar por un servidor de VortexWC.",
                "Conectar cuentas es opcional. Puedes hacerlo con ${SITES.joinToString { it.name }}.",
                "La contraseña la escribes en la página oficial: VortexWC no la lee ni la guarda. " +
                    "La sesión se guarda cifrada en este teléfono y puedes borrarla en «Mis cuentas».",
                "Al abrirse, la app consulta GitHub como mucho una vez al día para actualizar yt-dlp.",
            )
            Section(
                "Uso responsable",
                "VortexWC no descarga contenido protegido con DRM. Respeta los derechos de autor: " +
                    "descarga solo lo que sea tuyo o tengas permiso para guardar.",
            )
            Section("Enlaces") {
                Link("Web: ${WEBSITE_URL.removePrefix("https://")}", WEBSITE_URL)
                Link("Versiones publicadas: ${RELEASES_URL.removePrefix("https://")}", RELEASES_URL)
                Link("Código fuente: ${SOURCE_CODE_URL.removePrefix("https://")}", SOURCE_CODE_URL)
                OutlinedButton(
                    onClick = { context.startActivity(Intent(context, LicensesActivity::class.java)) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Licencias")
                }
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
            .size(72.dp)
            .clip(RoundedCornerShape(18.dp))
    ) {
        listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground).forEach {
            Image(painterResource(it), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
        }
    }
}

@Composable
private fun Section(title: String, vararg paragraphs: String) = Section(title) {
    paragraphs.forEach { Text(it, fontSize = 14.sp, color = Color(0xFF475569)) }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}
