package com.infinitum.veil

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebStorage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap
import com.infinitum.core.auth.AuthState

/** Consecutive renderer losses after which Veil stops reloading the start page by itself. */
private const val MAX_RENDERER_RESTARTS = 3

private const val START_HTML = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>body{font-family:sans-serif;background:#F7F5F0;color:#111214;padding:24px}
h1{font-size:22px}p{color:#5B6270;line-height:1.5}</style></head>
<body><h1>Veil</h1>
<p>Type an address or a search above. Only https pages open.</p>
<p><strong>Tor routing is not active in this build.</strong> Do not rely on Veil to hide your location.</p>
</body></html>
"""

/** Browse tab: address bar, hardened WebView, and the in-memory history feed. */
@Composable
fun BrowseScreen(history: VeilHistory) {
    val context = LocalContext.current
    var address by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    // Bumped when the page's renderer process dies: a WebView whose renderer is gone cannot be
    // reused, so a fresh one replaces it instead of the whole app being killed.
    var generation by remember { mutableIntStateOf(0) }
    // Renderer losses since a page last finished loading. Past the cap the replacement view stays
    // empty instead of loading again, so a renderer that dies on every load cannot loop forever.
    var rendererLosses by remember { mutableIntStateOf(0) }
    val webView = remember(generation) {
        WebView(context).apply {
            configureHardened()
            webViewClient = VeilWebClient(
                onPageDone = { url ->
                    rendererLosses = 0
                    if (url != null && url != VeilRules.START_PAGE) history.record(url)
                },
                onAddressChanged = { url -> address = url },
                onBlocked = { url -> message = "Blocked: ${url.take(80)}" },
                onRendererGone = {
                    message = "The page stopped. Open it again."
                    rendererLosses++
                    generation++
                },
            )
            if (rendererLosses <= MAX_RENDERER_RESTARTS) {
                loadDataWithBaseURL(null, START_HTML, "text/html", "utf-8", VeilRules.START_PAGE)
            }
        }
    }

    DisposableEffect(webView) {
        onDispose { webView.wipeAndDestroy() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Veil")
        Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it.take(VeilRules.MAX_URL_LENGTH) },
                label = { Text("Address or search") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        when (val d = VeilRules.decide(address)) {
                            is NavDecision.Open -> {
                                message = null
                                webView.loadUrl(d.url)
                            }
                            is NavDecision.Refused -> message = d.reason
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Ink),
                ) { Text("Go", color = InfinitumColors.PaperRaised) }
                InfinitumSecondaryButton(text = "Back", onClick = { if (webView.canGoBack()) webView.goBack() })
                InfinitumSecondaryButton(text = "Reload", onClick = { webView.reload() })
            }
            message?.let { Text(text = it, color = InfinitumColors.Danger, style = MaterialTheme.typography.bodyMedium) }
        }
        VerticalGap(8)
        key(webView) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebView.configureHardened() {
    settings.apply {
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setSupportMultipleWindows(false)
        @Suppress("DEPRECATION")
        saveFormData = false
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
}

/**
 * Leaves nothing from the browsing session on disk: page cache, form data, DOM storage and
 * cookies are cleared before the WebView is destroyed. Failures never block the teardown.
 */
private fun WebView.wipeAndDestroy() {
    try {
        stopLoading()
        clearCache(true)
        clearFormData()
        clearHistory()
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
    } catch (_: RuntimeException) {
        // WebView provider missing or already torn down: nothing more to clear.
    }
    destroy()
}

private class VeilWebClient(
    private val onPageDone: (String?) -> Unit,
    private val onAddressChanged: (String) -> Unit,
    private val onBlocked: (String) -> Unit,
    private val onRendererGone: () -> Unit,
) : WebViewClient() {

    /**
     * Without this override a renderer crash or low-memory kill of the page process takes the
     * whole app down. Returning true keeps Veil alive; the dead WebView is replaced.
     */
    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
        onRendererGone()
        return true
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return true
        if (url == VeilRules.START_PAGE) return false
        if (VeilRules.isAllowedNavigation(url)) return false
        onBlocked(url)
        return true // cancel: the page never loads
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        url?.let(onAddressChanged)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        url?.let(onAddressChanged)
        onPageDone(url)
    }
}

/** Privacy tab: what Veil is and is not doing right now, plus the in-memory history. */
@Composable
fun PrivacyScreen(history: VeilHistory) {
    var entries by remember { mutableStateOf(history.all()) }
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Privacy")
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfinitumMetricCard(
                label = "Tor routing",
                value = if (VeilRules.torRoutingActive) "On" else "Not active in this build",
                caption = "Veil does not claim Tor protection until a Tor proxy is wired in.",
            )
            InfinitumMetricCard(
                label = "Page rules",
                value = "https only",
                caption = "No file, intent or javascript pages. Third-party cookies off. No location or camera access.",
            )
            InfinitumMetricCard(
                label = "History",
                value = "${entries.size} recent",
                caption = "Kept in memory for this session only. Nothing is written to disk.",
            )
            InfinitumSecondaryButton(
                text = "Clear history",
                onClick = {
                    history.clear()
                    entries = history.all()
                },
            )
        }
        LazyColumn {
            itemsIndexed(entries, key = { index, it -> "$index-$it" }) { _, url ->
                InfinitumListRow(title = url.removePrefix("https://").take(48), subtitle = "Visited")
                InfinitumDivider()
            }
        }
    }
}

@Composable
fun VeilSettingsScreen(container: VeilContainer) {
    val state by container.auth.state.collectAsState()
    val email = (state as? AuthState.SignedIn)?.session?.email ?: "Signed in"
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfinitumTopBar(title = "Settings")
        InfinitumMetricCard(label = "Account", value = email, caption = "Cumulus ID")
        InfinitumMetricCard(
            label = "Sign-in issuer",
            value = BuildConfig.CUMULUS_ISSUER.removePrefix("https://"),
            caption = "Set cumulus.issuer in gradle properties to use a mirror.",
        )
        InfinitumMetricCard(
            label = "Analytics",
            value = "None",
            caption = "Veil has no analytics. No Amplitude or other tracker is built in.",
        )
        VerticalGap(8)
        InfinitumSecondaryButton(text = "Sign out", onClick = { container.auth.signOut() })
    }
}
