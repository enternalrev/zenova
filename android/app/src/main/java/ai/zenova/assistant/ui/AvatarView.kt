package ai.zenova.assistant.ui

import ai.zenova.assistant.ZenovaState
import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Hosts the bundled three.js anime avatar and drives its animation state from ZenovaState. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AvatarView(modifier: Modifier = Modifier) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    val state by ZenovaState.state.collectAsState()

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = WebViewClient()
                loadUrl("file:///android_asset/avatar/index.html")
                webView = this
            }
        },
        update = { webView = it },
    )

    LaunchedEffect(webView, state) {
        webView?.evaluateJavascript("window.zenova&&window.zenova.setState('$state')", null)
    }

    LaunchedEffect(webView) {
        snapshotFlow { ZenovaState.amplitude.value }
            .map { (Math.round(it * 20f) / 20f) }
            .distinctUntilChanged()
            .collect { amp ->
                webView?.evaluateJavascript("window.zenova&&window.zenova.setAmplitude($amp)", null)
            }
    }
}
