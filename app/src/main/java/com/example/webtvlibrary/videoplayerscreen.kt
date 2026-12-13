package com.example.webtvlibrary

import android.app.Activity
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    stream: ResolvedStream,
    nextEpisodeLabel: String? = null,
    onNextEpisode: (() -> Unit)? = null,
    onPlaybackError: (() -> Unit)? = null,
    onProgressUpdate: (positionMs: Long, durationMs: Long) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var isBuffering by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var hasRenderedFirstFrame by remember { mutableStateOf(false) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // Keep screen awake & enable immersive fullscreen while playing
    DisposableEffect(context) {
        val activity = context as? Activity
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val exoPlayer = remember(stream) {
        val headers = mutableMapOf("Referer" to stream.referer)
        if (stream.origin.isNotEmpty()) {
            headers["Origin"] = stream.origin
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
            .setDefaultRequestProperties(headers)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(10_000)
            .setAllowCrossProtocolRedirects(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                50_000,
                1_000,
                2_000
            )
            .build()

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        isBuffering = playbackState == Player.STATE_BUFFERING
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onRenderedFirstFrame() {
                        hasRenderedFirstFrame = true
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            hasRenderedFirstFrame = true
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        onPlaybackError?.invoke()
                    }
                })
                setMediaItem(MediaItem.fromUri(stream.streamUrl))
                prepare()
                if (stream.startPositionMs > 0L) {
                    seekTo(stream.startPositionMs)
                }
                playWhenReady = true
            }
    }

    // If audio plays for > 6 seconds with zero video frames rendered (black screen), trigger fallback
    LaunchedEffect(stream, isPlaying, hasRenderedFirstFrame) {
        if (isPlaying && !hasRenderedFirstFrame && onPlaybackError != null) {
            delay(6_000)
            if (!hasRenderedFirstFrame) {
                onPlaybackError()
            }
        }
    }

    // If stream stays stuck buffering for > 12 seconds, trigger fallback
    LaunchedEffect(stream, isBuffering) {
        if (isBuffering && onPlaybackError != null) {
            delay(12_000)
            if (isBuffering) {
                onPlaybackError()
            }
        }
    }

    // Auto-hide custom overlay controls after 4 seconds when playing
    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(4_000)
            controlsVisible = false
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(5_000)
            if (exoPlayer.duration > 0L) {
                onProgressUpdate(exoPlayer.currentPosition, exoPlayer.duration)
            }
        }
    }

    fun handleExit() {
        if (exoPlayer.duration > 0L) {
            onProgressUpdate(exoPlayer.currentPosition, exoPlayer.duration)
        }
        onBack()
    }

    BackHandler { handleExit() }

    DisposableEffect(Unit) {
        onDispose {
            if (exoPlayer.duration > 0L) {
                onProgressUpdate(exoPlayer.currentPosition, exoPlayer.duration)
            }
            exoPlayer.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                controlsVisible = !controlsVisible
                if (controlsVisible) {
                    playerViewRef?.showController()
                } else {
                    playerViewRef?.hideController()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Render directly to a TextureView so Compose never clips or hides the video surface
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    keepScreenOn = true
                    exoPlayer.setVideoTextureView(this)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Overlay PlayerView solely for transport controls (scrubber, seek, pause/play)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    playerViewRef = this
                    player = exoPlayer
                    useController = true
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    requestFocus()
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top bar overlay (Back + Title + Next Episode button) always responsive on tap
        AnimatedVisibility(
            visible = controlsVisible || isBuffering,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x99000000))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { handleExit() },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF4B5563)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xCC111827),
                            contentColor = Color.White
                        )
                    ) {
                        Text("‹ Back", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = stream.title,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        if (stream.subtitle.isNotEmpty()) {
                            Text(
                                text = stream.subtitle,
                                color = Color.LightGray,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (onNextEpisode != null && nextEpisodeLabel != null) {
                    OutlinedButton(
                        onClick = {
                            if (exoPlayer.duration > 0L) {
                                onProgressUpdate(exoPlayer.currentPosition, exoPlayer.duration)
                            }
                            onNextEpisode()
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF3B82F6)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xCC111827),
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = nextEpisodeLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (isBuffering) {
            CircularProgressIndicator(color = Color(0xFF3B82F6))
        }
    }
}
