package com.nazcarbon.music

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.nazcarbon.music.ui.theme.PipesPalette

@Composable
internal fun YouTubePlayer(embed: String, watch: String, retry: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var unavailable by remember(embed) { mutableStateOf(false) }
    fun open(url: Uri) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url))
        } catch (_: ActivityNotFoundException) {
            unavailable = true
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = close) { Text("Back") }
            TextButton(onClick = retry) { Text("Retry audio") }
        }
        // Removing the view also stops playback when Pipes leaves the foreground.
        if (WebView.getCurrentWebViewPackage() == null) {
            Text("Android System WebView is unavailable. Open the song in YouTube.")
        } else if (state.isAtLeast(Lifecycle.State.STARTED)) {
            key(embed) {
                AndroidView(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp).aspectRatio(16f / 9f),
                    factory = { activity ->
                        WebView(activity).apply {
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = true
                            @Suppress("SetJavaScriptEnabled")
                            settings.javaScriptEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    if (!request.isForMainFrame) return false
                                    if (request.hasGesture() && request.url.scheme == "https") open(request.url)
                                    return true
                                }
                            }
                            loadUrl(embed, mapOf("Referer" to "https://${activity.packageName}/"))
                        }
                    },
                    onRelease = { it.stopLoading(); it.destroy() },
                )
            }
        }
        Text("YouTube requested verification for audio streaming. Tap Play in the YouTube player and keep this screen open.",
            color = PipesPalette.TextSoft, modifier = Modifier.padding(12.dp))
        TextButton(onClick = { open(watch.toUri()) }) { Text("Open in YouTube") }
        if (unavailable) Text("No app could open this link.")
    }
}
