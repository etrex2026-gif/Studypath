package com.example.media

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.util.YouTubeUrlParser

/**
 * In-app YouTube IFrame Player hosted inside a locked-down Android WebView.
 * Never launches external YouTube/browser apps, blocks untrusted navigation,
 * disables local file access, and displays a clear in-app message when offline.
 */
@Composable
fun YouTubeEmbedPlayer(
    youtubeUrl: String,
    videoTitle: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val videoId = remember(youtubeUrl) { YouTubeUrlParser.extractVideoId(youtubeUrl) }
    val isOnline by rememberNetworkOnlineState(context)

    var isPlaying by remember(videoId) { mutableStateOf(false) }
    var isPlayerReady by remember(videoId) { mutableStateOf(false) }
    var currentSeconds by remember(videoId) { mutableFloatStateOf(0f) }
    var durationSeconds by remember(videoId) { mutableFloatStateOf(0f) }
    var playbackRate by remember(videoId) { mutableFloatStateOf(1.0f) }
    var playerErrorMessage by remember(videoId) { mutableStateOf<String?>(null) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color(0xFF071126)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                videoId == null -> {
                    InAppVideoMessage(
                        icon = Icons.Default.ErrorOutline,
                        title = "Invalid YouTube link",
                        message = "This lesson contains an unsupported or invalid YouTube URL and was blocked for safety.",
                    )
                }
                !isOnline -> {
                    InAppVideoMessage(
                        icon = Icons.Default.WifiOff,
                        title = stringResource(R.string.youtube_offline_message),
                        message = "All other StudyPath features—notes, reading, spelling, and schedules—continue to work offline.",
                    )
                }
                playerErrorMessage != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        InAppVideoMessage(
                            icon = Icons.Default.PlayDisabled,
                            title = "Video unavailable inside player",
                            message = playerErrorMessage!!,
                        )
                        OutlinedButton(
                            onClick = {
                                playerErrorMessage = null
                                isPlayerReady = false
                                webViewRef?.reload()
                            },
                        ) {
                            Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry Video")
                        }
                    }
                }
                else -> {
                    YouTubeWebView(
                        videoId = videoId,
                        onReady = { isPlayerReady = true },
                        onStateChanged = { state ->
                            // 1 = PLAYING, 2 = PAUSED, 0 = ENDED
                            isPlaying = state == 1
                        },
                        onProgress = { cur, dur ->
                            currentSeconds = cur
                            durationSeconds = dur
                        },
                        onErrorCode = { code ->
                            playerErrorMessage = mapYouTubeError(code)
                        },
                        onWebViewCreated = { wv -> webViewRef = wv },
                        onEnterFullscreen = { view, cb ->
                            customFullscreenView = view
                            fullscreenCallback = cb
                        },
                        onExitFullscreen = {
                            customFullscreenView = null
                            fullscreenCallback = null
                        },
                    )

                    if (!isPlayerReady) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }
        }

        if (videoId != null && isOnline && playerErrorMessage == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (durationSeconds > 0f) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = formatDuration(currentSeconds.toInt()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = currentSeconds.coerceIn(0f, durationSeconds),
                            onValueChange = { target ->
                                currentSeconds = target
                                webViewRef?.evaluateJavascript("seekToSeconds(${target.toInt()});", null)
                            },
                            valueRange = 0f..durationSeconds,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = formatDuration(durationSeconds.toInt()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val cmd = if (isPlaying) "pauseVideo();" else "playVideo();"
                                webViewRef?.evaluateJavascript(cmd, null)
                            },
                            enabled = isPlayerReady,
                            modifier = Modifier.testTag("video_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause $videoTitle" else "Play $videoTitle",
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isPlaying) "Pause" else "Play")
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val rates = listOf(0.75f, 1.0f, 1.25f, 1.5f)
                        rates.forEach { rate ->
                            FilterChip(
                                selected = playbackRate == rate,
                                onClick = {
                                    playbackRate = rate
                                    webViewRef?.evaluateJavascript("setSpeed($rate);", null)
                                },
                                label = { Text("${rate}x") },
                            )
                        }
                    }
                }
            }
        }
    }

    if (customFullscreenView != null) {
        Dialog(
            onDismissRequest = {
                fullscreenCallback?.onCustomViewHidden()
                customFullscreenView = null
                fullscreenCallback = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            val view = customFullscreenView!!
                            (view.parent as? ViewGroup)?.removeView(view)
                            addView(
                                view,
                                ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun InAppVideoMessage(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = Color(0xFF93C5FD),
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
            textAlign = TextAlign.Center,
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeWebView(
    videoId: String,
    onReady: () -> Unit,
    onStateChanged: (Int) -> Unit,
    onProgress: (Float, Float) -> Unit,
    onErrorCode: (Int) -> Unit,
    onWebViewCreated: (WebView) -> Unit,
    onEnterFullscreen: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onExitFullscreen: () -> Unit,
) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(android.graphics.Color.BLACK)

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }

                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onPlayerReady() {
                            post { onReady() }
                        }

                        @JavascriptInterface
                        fun onPlayerStateChange(state: Int) {
                            post { onStateChanged(state) }
                        }

                        @JavascriptInterface
                        fun onPlayerProgress(current: Float, duration: Float) {
                            post { onProgress(current, duration) }
                        }

                        @JavascriptInterface
                        fun onPlayerError(code: Int) {
                            post { onErrorCode(code) }
                        }
                    },
                    "StudyPathBridge",
                )

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val uri = request?.url ?: return true
                        if (!"https".equals(uri.scheme, ignoreCase = true)) return true
                        val host = uri.host
                        // Keep navigation inside embedded YouTube player; never open external browser or YouTube app
                        return !YouTubeUrlParser.isTrustedNavigationHost(host) ||
                            uri.path?.startsWith("/watch") == true
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        if (view != null && callback != null) {
                            onEnterFullscreen(view, callback)
                        }
                    }

                    override fun onHideCustomView() {
                        onExitFullscreen()
                    }
                }

                loadDataWithBaseURL(
                    "https://www.youtube.com",
                    buildIFrameHtml(videoId),
                    "text/html",
                    "UTF-8",
                    null,
                )
                onWebViewCreated(this)
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

private fun buildIFrameHtml(videoId: String): String = """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
      <style>
        html, body, #player { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
      </style>
    </head>
    <body>
      <div id="player"></div>
      <script src="https://www.youtube.com/iframe_api"></script>
      <script>
        var player;
        var progressTimer = null;
        function onYouTubeIframeAPIReady() {
          player = new YT.Player('player', {
            videoId: '$videoId',
            playerVars: {
              playsinline: 1,
              rel: 0,
              modestbranding: 1,
              fs: 1
            },
            events: {
              'onReady': function() {
                StudyPathBridge.onPlayerReady();
              },
              'onStateChange': function(event) {
                StudyPathBridge.onPlayerStateChange(event.data);
                if (event.data === YT.PlayerState.PLAYING) {
                  if (progressTimer) clearInterval(progressTimer);
                  progressTimer = setInterval(function() {
                    if (player && player.getCurrentTime && player.getDuration) {
                      StudyPathBridge.onPlayerProgress(player.getCurrentTime(), player.getDuration());
                    }
                  }, 500);
                } else {
                  if (progressTimer) { clearInterval(progressTimer); progressTimer = null; }
                }
              },
              'onError': function(event) {
                StudyPathBridge.onPlayerError(event.data);
              }
            }
          });
        }
        function playVideo() { if (player && player.playVideo) player.playVideo(); }
        function pauseVideo() { if (player && player.pauseVideo) player.pauseVideo(); }
        function seekToSeconds(sec) { if (player && player.seekTo) player.seekTo(sec, true); }
        function setSpeed(rate) { if (player && player.setPlaybackRate) player.setPlaybackRate(rate); }
      </script>
    </body>
    </html>
""".trimIndent()

private fun mapYouTubeError(code: Int): String = when (code) {
    2 -> "The video link parameters are invalid."
    5 -> "This video could not be played in the embedded player."
    100 -> "This video was removed or marked private by its owner."
    101, 150 -> "The video owner has disabled embedding or the video is age/region restricted. StudyPath keeps you inside the app."
    else -> "Unable to load this YouTube video (code $code)."
}

private fun formatDuration(totalSeconds: Int): String {
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return "%d:%02d".format(mins, secs)
}

@Composable
private fun rememberNetworkOnlineState(context: Context): State<Boolean> {
    val cm = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    fun checkOnline(): Boolean {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    val state = remember { mutableStateOf(checkOnline()) }
    DisposableEffect(cm) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                state.value = checkOnline()
            }

            override fun onLost(network: Network) {
                state.value = checkOnline()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                state.value = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            cm.registerNetworkCallback(req, callback)
        } catch (_: Exception) {
        }
        onDispose {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }
    return state
}
