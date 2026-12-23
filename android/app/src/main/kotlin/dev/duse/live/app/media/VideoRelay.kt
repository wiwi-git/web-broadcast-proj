package dev.duse.live.app.media

import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArraySet
import org.webrtc.VideoFrame
import org.webrtc.VideoSink

/**
 * 영상 트랙과 화면 사이의 중계. 다시 연결하면 트랙이 바뀌고, 전체화면이나 PiP로 가면 화면이 바뀐다.
 * 서로의 수명을 몰라도 되게 트랙은 여기에만, 화면도 여기에만 붙는다. 프레임은 libwebrtc 스레드에서 온다
 */
class VideoRelay : VideoSink {
    private val screens = CopyOnWriteArraySet<VideoSink>()

    @Volatile
    private var lastFrameAt: Long? = null

    /** 회전까지 반영한 영상의 가로÷세로 */
    @Volatile
    var aspectRatio: Float? = null
        private set

    override fun onFrame(frame: VideoFrame) {
        lastFrameAt = SystemClock.elapsedRealtime()
        if (frame.rotatedHeight > 0) aspectRatio = frame.rotatedWidth.toFloat() / frame.rotatedHeight
        screens.forEach { it.onFrame(frame) }
    }

    fun add(screen: VideoSink) {
        screens += screen
    }

    fun remove(screen: VideoSink) {
        screens -= screen
    }

    /** 새로 연결할 때 */
    fun reset() {
        lastFrameAt = null
    }

    /**
     * 새 화면이 한동안 안 들어오는지. 방송자가 앱을 나가면(홈, 잠금) 영상이 멈추지만 방송은 LIVE로 남는다.
     * 한 장이라도 받은 뒤에만 멈춤으로 본다
     */
    val isStalled: Boolean get() = isStalled(lastFrameAt, SystemClock.elapsedRealtime())

    companion object {
        const val STALL_MILLIS = 3_000L

        fun isStalled(lastFrameAt: Long?, now: Long): Boolean = lastFrameAt != null && now - lastFrameAt >= STALL_MILLIS
    }
}
