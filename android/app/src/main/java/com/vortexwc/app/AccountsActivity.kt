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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    var message by mutableStateOf<Msg?>(null)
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
            message = Msg(R.string.accounts_no_webview)
        }
    }

    fun cancelLogin(reason: Msg? = null) {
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
            Msg(R.string.accounts_saved, site.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Msg(R.string.accounts_not_saved)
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
            message = Msg(R.string.accounts_deleted, site.name)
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

class AccountsActivity : LocalizedActivity() {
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

    ScrollingScreen {
        Header(stringResource(R.string.accounts_title), stringResource(R.string.back), onClose)
        Text(
            text = stringResource(R.string.accounts_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = mutedColor,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        viewModel.message?.let {
            Text(it.text(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 4.dp))
        }

        Group {
            SITES.forEachIndexed { index, site ->
                if (index > 0) RowDivider(ICON_ROW_INSET)
                SiteRow(
                    site = site,
                    isConnected = site.id in viewModel.connected,
                    onConnect = { viewModel.connect(site) },
                    onLeave = { leaving = site }
                )
            }
        }

        Group(stringResource(R.string.accounts_before)) {
            listOf(
                R.string.accounts_warning_limits,
                R.string.accounts_warning_password,
                R.string.accounts_warning_session,
                R.string.accounts_warning_google,
            ).forEachIndexed { index, text ->
                if (index > 0) RowDivider()
                // The first one is the only one with a risk for the account.
                Text(
                    text = stringResource(text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (index == 0) warningColor else mutedColor,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }

    leaving?.let { site ->
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text(stringResource(R.string.accounts_leave_title, site.name)) },
            text = {
                Text(stringResource(R.string.accounts_leave_text, site.name))
            },
            confirmButton = {
                TextButton(onClick = {
                    leaving = null
                    viewModel.disconnect(site)
                }) { Text(stringResource(R.string.accounts_sign_out), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { leaving = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun SiteRow(site: Site, isConnected: Boolean, onConnect: () -> Unit, onLeave: () -> Unit) {
    val button = @Composable {
        if (isConnected) {
            TextButton(onClick = onLeave) { Text(stringResource(R.string.accounts_sign_out), style = MaterialTheme.typography.bodyMedium) }
        } else {
            SoftButton(stringResource(R.string.accounts_connect), small = true, onClick = onConnect)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Tile {
            Text(site.name.take(1), style = MaterialTheme.typography.labelLarge, modifier = Modifier.clearAndSetSemantics {})
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(site.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(if (isConnected) R.string.accounts_connected else R.string.accounts_not_connected),
                style = MaterialTheme.typography.bodySmall,
                color = if (isConnected) successColor else mutedColor
            )
            if (largeText) button()
        }
        if (!largeText) button()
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .safeDrawingPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.accounts_enter, site.name), style = MaterialTheme.typography.titleMedium)
                // The real address, so the user can check where the password goes.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (host.isNotEmpty()) {
                        Icon(
                            painterResource(R.drawable.ic_lock),
                            contentDescription = null,
                            tint = mutedColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = if (host.isEmpty()) stringResource(R.string.accounts_loading) else "https://$host",
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(onClick = { viewModel.cancelLogin() }) { Text(stringResource(R.string.cancel)) }
        }
        // Android only lets a WebView use them on sites that belong to the app itself.
        Text(
            text = stringResource(R.string.accounts_passkeys),
            style = MaterialTheme.typography.bodySmall,
            color = warningColor,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AndroidView(
            factory = { context ->
                loginWebView(
                    context = context,
                    onHost = { host = it },
                    onCrash = { viewModel.cancelLogin(Msg(R.string.accounts_page_closed)) },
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
