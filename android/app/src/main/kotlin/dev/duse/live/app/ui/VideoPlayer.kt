package dev.duse.live.app.ui

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.duse.live.app.Fullscreen
import dev.duse.live.domain.VideoQuality

/** 다른 화면에 다녀와도 보던 자리에서 잇게 한다 */
class PlaybackPosition(var millis: Long = 0)

/** 동영상(HLS) 재생기. 이 화면이 보이는 동안만 있다. 소리는 다른 앱과 번갈아 낸다(오디오 포커스) */
@Composable
fun rememberVideoPlayer(url: String?, quality: VideoQuality?, position: PlaybackPosition): ExoPlayer {
    val context = LocalContext.current
    val window = LocalWindow.current
    val player = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
    LaunchedEffect(player, url) {
        if (url == null) return@LaunchedEffect
        player.setMediaItem(MediaItem.fromUri(url), position.millis)
        player.prepare()
    }
    LaunchedEffect(player, quality) {
        // 고른 화질을 넘지 않게 한다. null(자동)이면 제한을 푼다
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(quality?.width ?: Int.MAX_VALUE, quality?.height ?: Int.MAX_VALUE)
            .setMaxVideoBitrate(quality?.bandwidth ?: Int.MAX_VALUE)
            .build()
    }
    DisposableEffect(player) {
        fun update() {
            window.keepScreenOn(player, player.isPlaying)
            // 재생 중에 앱을 나가면 PiP로 이어 본다
            window.setPip(if (player.isPlaying) player.videoSize.aspect ?: (16f / 9) else null)
        }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = update()
            override fun onVideoSizeChanged(videoSize: VideoSize) = update()
        }
        player.addListener(listener)
        onDispose {
            position.millis = player.currentPosition
            player.removeListener(listener)
            player.release()
            window.keepScreenOn(player, false)
            window.setPip(null)
            window.showFullscreen(null)
        }
    }
    // 화면이 꺼지거나 PiP를 닫으면 멈춘다. PiP로 보는 동안은 멈추지 않는다
    LifecycleStartEffect(player) { onStopOrDispose { player.pause() } }
    return player
}

private val VideoSize.aspect: Float? get() = if (width > 0 && height > 0) width * pixelWidthHeightRatio / height else null

/** 시스템 재생 조작(되감기, 속도, 전체화면)이 붙은 화면 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(player: ExoPlayer, modifier: Modifier) {
    val window = LocalWindow.current
    AndroidView(
        modifier = modifier,
        factory = { context ->
            PlayerView(context).apply {
                setShowPreviousButton(false)
                setShowNextButton(false)
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setFullscreenButtonClickListener { entering ->
                    // 세로 영상은 세로 그대로 크게 보인다
                    val portrait = (player.videoSize.aspect ?: 1.78f) < 1
                    window.showFullscreen(
                        if (!entering) null else if (portrait) Fullscreen.PORTRAIT else Fullscreen.LANDSCAPE,
                    )
                }
                this.player = player
            }
        },
        update = {
            it.useController = !window.isInPip
            it.setFullscreenButtonState(window.fullscreen != null)
        },
        onRelease = { it.player = null },
    )
}
