package com.vortexwc.app

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the login page leaves in the WebView. It only exists while signing in: afterwards the
 * encrypted copy in [AccountStore] is the only one. Call from the main thread.
 */
object WebSession {
    private fun marker(context: Context) = File(context.noBackupFilesDir, "login-in-progress")

    fun begin(context: Context) {
        marker(context).createNewFile()
    }

    fun clear(context: Context, done: () -> Unit = {}) {
        WebStorage.getInstance().deleteAllData()
        val manager = CookieManager.getInstance()
        manager.removeAllCookies {
            manager.flush()
            marker(context).delete()
            done()
        }
    }

    /** If the app was closed halfway through a login, removes what it left behind. */
    fun clearInterrupted(context: Context) {
        if (marker(context).exists()) clear(context)
    }
}

class AccountsViewModel(app: Application) : AndroidViewModel(app) {
    private val context: Context = app

    var connected by mutableStateOf(emptySet<String>())
        private set
    var signingIn by mutableStateOf<Site?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    private var preparing = false

    init {
        viewModelScope.launch { refresh() }
    }

    fun connect(site: Site) {
        if (preparing || signingIn != null) return
        message = null
        try {
            preparing = true
            // Start clean, so that no other network's session is present during this login.
            WebSession.clear(context) {
                preparing = false
                WebSession.begin(context)
                signingIn = site
            }
        } catch (e: Exception) {
            preparing = false
            message = "Este teléfono no tiene disponible el navegador interno (Android System WebView)."
        }
    }

    fun cancelLogin(reason: String? = null) {
        signingIn = null
        message = reason
        WebSession.clear(context)
    }

    /** Keeps the session if the login is complete. It never sees the password. */
    suspend fun finishLoginIfReady(site: Site): Boolean {
        fun current() = parseCookies(CookieManager.getInstance().getCookie(site.cookieUrl))
        if (!site.isSignedIn(current())) return false
        delay(1_500) // the page is still setting the last cookies
        val cookies = current()
        if (signingIn !== site || !site.isSignedIn(cookies)) return false
        store(site, cookies)
        return true
    }

    // In the ViewModel's scope: the login screen disappears before this ends.
    private fun store(site: Site, cookies: Map<String, String>) = viewModelScope.launch {
        val result = try {
            withContext(Dispatchers.IO) { AccountStore.save(context, site, cookies) }
            "${site.name}: cuenta conectada."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "No se pudo guardar la sesión de forma segura en este teléfono."
        }
        if (signingIn === site) {
            cancelLogin(result)
        } else {
            // Cancelled while it was being saved.
            withContext(Dispatchers.IO) { AccountStore.delete(context, site) }
        }
        refresh()
    }

    fun disconnect(site: Site) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { AccountStore.delete(context, site) }
            refresh()
            message = "${site.name}: sesión borrada de este teléfono."
            try {
                WebSession.clear(context)
            } catch (e: Exception) {
                // Without a WebView there is nothing left to clear.
            }
        }
    }

    private suspend fun refresh() {
        connected = withContext(Dispatchers.IO) { AccountStore.connected(context) }
    }
}

class AccountsActivity : ComponentActivity() {
    private val viewModel: AccountsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VortexWCTheme {
                val site = viewModel.signingIn
                if (site == null) {
                    AccountsScreen(viewModel, onClose = { finish() })
                } else {
                    // Keep the login out of screenshots and the recent apps list.
                    DisposableEffect(Unit) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
                    }
                    LoginScreen(viewModel, site)
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing && viewModel.signingIn != null) viewModel.cancelLogin()
        super.onDestroy()
    }
}

@Composable
private fun AccountsScreen(viewModel: AccountsViewModel, onClose: () -> Unit) {
    var leaving by remember { mutableStateOf<Site?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Mis cuentas",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClose) { Text("Volver") }
        }
        Text(
            text = "Conecta una cuenta para guardar lo que ya puedes ver con ella, como los perfiles privados que sigues.",
            fontSize = 14.sp,
            color = Color(0xFF475569)
        )
        viewModel.message?.let { Text(it, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }

        SITES.forEach { site ->
            val isConnected = site.id in viewModel.connected
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(site.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (isConnected) "Conectada" else "Sin conectar",
                            fontSize = 13.sp,
                            color = if (isConnected) Color(0xFF15803D) else Color(0xFF475569)
                        )
                    }
                    if (isConnected) {
                        OutlinedButton(onClick = { leaving = site }) { Text("Cerrar sesión") }
                    } else {
                        Button(onClick = { viewModel.connect(site) }) { Text("Conectar") }
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Antes de conectar", fontWeight = FontWeight.Bold, color = Color(0xFF78350F))
                listOf(
                    "Descargar mucho en poco tiempo puede hacer que la red limite o bloquee tu cuenta. " +
                        "Ponemos pausas y un máximo de 100 archivos por búsqueda, pero el riesgo no desaparece.",
                    "La contraseña la escribes en la página oficial. VortexWC no la lee ni la guarda.",
                    "La sesión se guarda cifrada solo en este teléfono y solo se envía a su propia red.",
                    "Algunas redes no permiten «Iniciar con Google» dentro de otras apps. Usa tu usuario y contraseña.",
                ).forEach { Text(it, fontSize = 13.sp, color = Color(0xFF78350F)) }
            }
        }
    }

    leaving?.let { site ->
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text("¿Cerrar sesión de ${site.name}?") },
            text = {
                Text(
                    "Borraremos la sesión de este teléfono. Para anularla también en ${site.name}, " +
                        "ciérrala desde los ajustes de seguridad de tu cuenta."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    leaving = null
                    viewModel.disconnect(site)
                }) { Text("Cerrar sesión") }
            },
            dismissButton = { TextButton(onClick = { leaving = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun LoginScreen(viewModel: AccountsViewModel, site: Site) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var host by remember { mutableStateOf("") }

    BackHandler {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else viewModel.cancelLogin()
    }
    LaunchedEffect(site) {
        while (!viewModel.finishLoginIfReady(site)) delay(1_000)
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Entrar en ${site.name}", fontWeight = FontWeight.Bold)
                // The real address, so the user can check where the password goes.
                Text(
                    text = if (host.isEmpty()) "Cargando…" else "https://$host",
                    fontSize = 12.sp,
                    color = Color(0xFF475569),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = { viewModel.cancelLogin() }) { Text("Cancelar") }
        }
        // Android only lets a WebView use them on sites that belong to the app itself.
        Text(
            text = "Las llaves de seguridad y passkeys no funcionan aquí; elige otro método.",
            fontSize = 12.sp,
            color = Color(0xFF92400E),
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFFEF3C7))
                .padding(horizontal = 16.dp, vertical = 6.dp)
        )
        AndroidView(
            factory = { context ->
                loginWebView(
                    context = context,
                    onHost = { host = it },
                    onCrash = { viewModel.cancelLogin("La página de acceso se cerró. Inténtalo de nuevo.") },
                ).also {
                    webView = it
                    it.loadUrl(site.loginUrl)
                }
            },
            onRelease = {
                webView = null
                it.stopLoading()
                it.clearCache(true)
                it.destroy()
                // Again now that the page can no longer write anything.
                WebSession.clear(it.context.applicationContext)
            },
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
    }
}

@SuppressLint("SetJavaScriptEnabled") // the official login pages do not work without it
private fun loginWebView(context: Context, onHost: (String) -> Unit, onCrash: () -> Unit): WebView {
    WebView.setWebContentsDebuggingEnabled(false) // on by default in debug builds
    return WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            // Only encrypted pages; also ignores links that try to open other apps.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame && request.url.scheme != "https"

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                onHost(android.net.Uri.parse(url.orEmpty()).host.orEmpty())
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                onCrash()
                return true
            }
        }
    }
}
