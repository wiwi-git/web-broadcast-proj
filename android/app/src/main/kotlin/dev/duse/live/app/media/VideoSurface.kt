package dev.duse.live.app.media

import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

/**
 * WebRTC 영상을 그린다. 영상 비율을 지켜 칸 안에 맞추고, 남는 곳은 뒤 배경이 보인다.
 * SurfaceViewRenderer는 크기를 딱 정해 주면 맞춤(FIT)을 무시하고 영상을 잘라 채운다.
 * 그래서 칸을 채우는 FrameLayout 안에 "이 안에서 알아서"(WRAP_CONTENT) 크기로 둔다
 */
@Composable
fun VideoSurface(relay: VideoRelay, egl: EglBase, modifier: Modifier = Modifier, mirror: Boolean = false) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val renderer = SurfaceViewRenderer(context).apply {
                init(egl.eglBaseContext, null)
                setEnableHardwareScaler(true)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
            }
            relay.add(renderer)
            FrameLayout(context).apply {
                addView(renderer, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            }
        },
        update = { it.renderer.setMirror(mirror) },
        onRelease = {
            relay.remove(it.renderer)
            it.renderer.release()
        },
    )
}

private val FrameLayout.renderer get() = getChildAt(0) as SurfaceViewRenderer
