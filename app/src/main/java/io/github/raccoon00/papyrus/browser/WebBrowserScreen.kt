package io.github.raccoon00.papyrus.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.raccoon00.papyrus.tabs.WebTab

private const val TAG = "PapyrusBrowser"

// Some sites, notably Google Scholar, treat the default WebView user agent as
// automated traffic. A normal mobile Chrome string keeps ordinary browsing
// working without exposing any native bridge.
private const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserScreen(
    tab: WebTab,
    savedState: Bundle?,
    onSaveState: (Long, Bundle) -> Unit,
    onTitleChange: (Long, String) -> Unit,
    onUrlChange: (Long, String) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val webView = remember(tab.id) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.setSupportZoom(true)
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportMultipleWindows(false)
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mediaPlaybackRequiresUserGesture = true
            settings.userAgentString = BROWSER_USER_AGENT
            setBackgroundColor(Color.WHITE)
        }
    }
    var currentUrl by remember(tab.id) { mutableStateOf(tab.url) }
    var canGoBack by remember(tab.id) { mutableStateOf(false) }
    var canGoForward by remember(tab.id) { mutableStateOf(false) }
    var loading by remember(tab.id) { mutableStateOf(true) }
    var error by remember(tab.id) { mutableStateOf<String?>(null) }

    DisposableEffect(tab.id) {
        val client = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val scheme = request.url.scheme?.lowercase()
                if (scheme == "http" || scheme == "https") return false
                if (scheme == "mailto" || scheme == "tel") {
                    return launchExternal(context, request.url)
                }
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                currentUrl = url
                loading = true
                error = null
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
                onUrlChange(tab.id, url)
                Log.d(TAG, "tab=${tab.id} start=$url")
            }

            override fun onPageFinished(view: WebView, url: String) {
                loading = false
                currentUrl = url
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
                onUrlChange(tab.id, url)
                view.title?.takeIf { it.isNotBlank() }?.let { onTitleChange(tab.id, it) }
                Log.d(TAG, "tab=${tab.id} finish=$url title=${view.title}")
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                currentUrl = url
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
                onUrlChange(tab.id, url)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                webError: WebResourceError,
            ) {
                if (!request.isForMainFrame) return
                loading = false
                val message = webError.description?.toString()?.takeIf { it.isNotBlank() }
                    ?: "The page could not be loaded."
                error = message
                Log.d(TAG, "tab=${tab.id} error=$message url=${request.url}")
            }
        }
        val chrome = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (newProgress >= 100) loading = false
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                title?.takeIf { it.isNotBlank() }?.let { onTitleChange(tab.id, it) }
            }
        }
        webView.webViewClient = client
        webView.webChromeClient = chrome
        val restored = savedState?.let { state ->
            runCatching { webView.restoreState(state) }.getOrNull()
        }
        if (restored == null) {
            webView.loadUrl(tab.url)
        } else {
            currentUrl = webView.url ?: tab.url
            loading = false
            canGoBack = webView.canGoBack()
            canGoForward = webView.canGoForward()
        }

        onDispose {
            val state = Bundle()
            runCatching { webView.saveState(state) }
            if (!state.isEmpty) {
                onSaveState(tab.id, state)
            }
            webView.stopLoading()
            webView.webViewClient = WebViewClient()
            webView.webChromeClient = null
            (webView.parent as? ViewGroup)?.removeView(webView)
            runCatching { webView.destroy() }
        }
    }

    BackHandler {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            onExit()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        enabled = canGoBack,
                        onClick = { webView.goBack() },
                    ) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    IconButton(
                        enabled = canGoForward,
                        onClick = { webView.goForward() },
                    ) {
                        Icon(Icons.Outlined.ArrowForward, contentDescription = "Forward")
                    }
                    IconButton(
                        onClick = {
                            if (loading) {
                                webView.stopLoading()
                                loading = false
                            } else {
                                error = null
                                webView.reload()
                            }
                        },
                    ) {
                        Icon(
                            if (loading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                            contentDescription = if (loading) "Stop loading" else "Reload",
                        )
                    }
                    Text(
                        text = currentUrl.removePrefix("https://").removePrefix("http://"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                    )
                    IconButton(
                        onClick = {
                            launchExternal(context, Uri.parse(webView.url ?: currentUrl))
                        },
                    ) {
                        Icon(
                            Icons.Outlined.OpenInBrowser,
                            contentDescription = "Open in system browser",
                        )
                    }
                }
                if (loading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
            )
            error?.let { message ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Could not load this page",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = {
                            error = null
                            webView.reload()
                        },
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        Text("Retry")
                    }
                }
            }
        }
    }
}

private fun launchExternal(context: Context, uri: Uri): Boolean {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }.onFailure {
        Toast.makeText(context, "Could not open this link", Toast.LENGTH_SHORT).show()
    }
    return true
}
