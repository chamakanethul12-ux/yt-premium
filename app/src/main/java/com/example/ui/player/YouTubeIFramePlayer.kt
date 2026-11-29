package com.example.ui.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Stable
class YouTubePlayerController {
    private var webView: WebView? = null
    private var isPlayerReady: Boolean = false
    private var pendingVideoId: String? = null
    private var currentLoadedId: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    internal fun attach(view: WebView) {
        webView = view
    }

    internal fun detach() {
        webView = null
        isPlayerReady = false
    }

    internal fun markReady() {
        isPlayerReady = true
        pendingVideoId?.let { id ->
            pendingVideoId = null
            loadVideo(id)
        }
    }

    fun loadVideo(videoId: String) {
        if (videoId.isBlank()) return
        if (!isPlayerReady || webView == null) {
            pendingVideoId = videoId
            return
        }
        if (currentLoadedId == videoId) return
        currentLoadedId = videoId
        evalJs("if (window.ssLoadVideo) window.ssLoadVideo('$videoId');")
    }

    fun play() = evalJs("if (window.ssPlay) window.ssPlay();")

    fun pause() = evalJs("if (window.ssPause) window.ssPause();")

    fun seekTo(seconds: Double) = evalJs("if (window.ssSeekTo) window.ssSeekTo($seconds);")

    fun seekBy(deltaSeconds: Double) = evalJs("if (window.ssSeekBy) window.ssSeekBy($deltaSeconds);")

    fun setPlaybackRate(rate: Float) = evalJs("if (window.ssSetRate) window.ssSetRate($rate);")

    fun setCaptions(enabled: Boolean) = evalJs("if (window.ssSetCaptions) window.ssSetCaptions($enabled);")

    private fun evalJs(script: String) {
        mainHandler.post {
            webView?.evaluateJavascript(script, null)
        }
    }
}

interface YouTubePlayerCallbacks {
    fun onReady()
    fun onStateChanged(stateCode: Int)
    fun onProgress(currentSec: Double, durationSec: Double)
    fun onPlaybackRateChanged(rate: Float)
    fun onError(errorCode: Int)
}

private class PlayerJsBridge(
    private val callbacks: YouTubePlayerCallbacks
) {
    private val handler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onPlayerReady() {
        handler.post { callbacks.onReady() }
    }

    @JavascriptInterface
    fun onStateChange(stateCode: Int) {
        handler.post { callbacks.onStateChanged(stateCode) }
    }

    @JavascriptInterface
    fun onProgress(currentSec: Double, durationSec: Double) {
        handler.post { callbacks.onProgress(currentSec, durationSec) }
    }

    @JavascriptInterface
    fun onRateChange(rate: Double) {
        handler.post { callbacks.onPlaybackRateChanged(rate.toFloat()) }
    }

    @JavascriptInterface
    fun onPlayerError(errorCode: Int) {
        handler.post { callbacks.onError(errorCode) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeIFramePlayer(
    videoId: String,
    controller: YouTubePlayerController,
    callbacks: YouTubePlayerCallbacks,
    modifier: Modifier = Modifier
) {
    val initialVideoId = remember { videoId }
    val bridge = remember(callbacks) {
        PlayerJsBridge(object : YouTubePlayerCallbacks {
            override fun onReady() {
                controller.markReady()
                callbacks.onReady()
            }

            override fun onStateChanged(stateCode: Int) = callbacks.onStateChanged(stateCode)

            override fun onProgress(currentSec: Double, durationSec: Double) =
                callbacks.onProgress(currentSec, durationSec)

            override fun onPlaybackRateChanged(rate: Float) =
                callbacks.onPlaybackRateChanged(rate)

            override fun onError(errorCode: Int) = callbacks.onError(errorCode)
        })
    }

    LaunchedEffect(videoId) {
        controller.loadVideo(videoId)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.detach()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(Color.BLACK)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    cacheMode = WebSettings.LOAD_DEFAULT
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean = false
                }
                addJavascriptInterface(bridge, "StreamScopeBridge")
                controller.attach(this)
                loadDataWithBaseURL(
                    "https://www.youtube.com",
                    buildYouTubeIframeHtml(initialVideoId),
                    "text/html",
                    "utf-8",
                    null
                )
            }
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.destroy()
        }
    )
}

private fun buildYouTubeIframeHtml(initialVideoId: String): String {
    val safeId = initialVideoId.replace(Regex("[^A-Za-z0-9_-]"), "")
    return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <style>
                html, body {
                    margin: 0;
                    padding: 0;
                    width: 100%;
                    height: 100%;
                    background-color: #000000;
                    overflow: hidden;
                }
                #player {
                    width: 100%;
                    height: 100%;
                }
            </style>
        </head>
        <body>
            <div id="player"></div>
            <script src="https://www.youtube.com/iframe_api"></script>
            <script>
                var player = null;
                var progressTimer = null;

                function onYouTubeIframeAPIReady() {
                    player = new YT.Player('player', {
                        width: '100%',
                        height: '100%',
                        videoId: '$safeId',
                        playerVars: {
                            autoplay: 1,
                            playsinline: 1,
                            enablejsapi: 1,
                            rel: 0,
                            modestbranding: 1,
                            origin: 'https://www.youtube.com'
                        },
                        events: {
                            onReady: function(e) {
                                StreamScopeBridge.onPlayerReady();
                                startProgressLoop();
                            },
                            onStateChange: function(e) {
                                StreamScopeBridge.onStateChange(e.data);
                            },
                            onPlaybackRateChange: function(e) {
                                StreamScopeBridge.onRateChange(e.data);
                            },
                            onError: function(e) {
                                StreamScopeBridge.onPlayerError(e.data);
                            }
                        }
                    });
                }

                function startProgressLoop() {
                    if (progressTimer) clearInterval(progressTimer);
                    progressTimer = setInterval(function() {
                        if (player && typeof player.getCurrentTime === 'function' && typeof player.getDuration === 'function') {
                            var cur = player.getCurrentTime() || 0;
                            var dur = player.getDuration() || 0;
                            StreamScopeBridge.onProgress(cur, dur);
                        }
                    }, 500);
                }

                window.ssLoadVideo = function(videoId) {
                    if (player && typeof player.loadVideoById === 'function') {
                        player.loadVideoById(videoId);
                    }
                };
                window.ssPlay = function() {
                    if (player && typeof player.playVideo === 'function') player.playVideo();
                };
                window.ssPause = function() {
                    if (player && typeof player.pauseVideo === 'function') player.pauseVideo();
                };
                window.ssSeekTo = function(sec) {
                    if (player && typeof player.seekTo === 'function') player.seekTo(sec, true);
                };
                window.ssSeekBy = function(delta) {
                    if (player && typeof player.getCurrentTime === 'function') {
                        var target = Math.max(0, (player.getCurrentTime() || 0) + delta);
                        player.seekTo(target, true);
                    }
                };
                window.ssSetRate = function(rate) {
                    if (player && typeof player.setPlaybackRate === 'function') player.setPlaybackRate(rate);
                };
                window.ssSetCaptions = function(enabled) {
                    if (player && typeof player.loadModule === 'function') {
                        if (enabled) {
                            player.loadModule('captions');
                        } else if (typeof player.unloadModule === 'function') {
                            player.unloadModule('captions');
                        }
                    }
                };
            </script>
        </body>
        </html>
    """.trimIndent()
}
