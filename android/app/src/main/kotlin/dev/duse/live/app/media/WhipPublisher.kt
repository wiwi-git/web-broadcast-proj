package dev.duse.live.app.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import dev.duse.live.data.SdpClient
import dev.duse.live.domain.CameraPosition
import dev.duse.live.domain.LivePublisher
import dev.duse.live.domain.PublisherError
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.MediaConstraints
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RtpTransceiver
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

/**
 * 카메라·마이크를 열어 미리보기를 주고, WHIP(WebRTC-HTTP Ingestion Protocol)로 미디어 서버에 송출한다. 메인 스레드에서 쓴다.
 * 보내기 전용 트랜시버, 영상은 H.264만(HLS가 VP8/VP9를 담지 못함, ADR-0002), ICE 후보를 모은 SDP를 한 번에 POST,
 * 영상 비트레이트는 2.5Mbps로 묶는다. 끊겨도 새로 붙지 않는다. 서버가 끊김을 보고 방송을 끝내므로 새 방송을 시작하게 한다
 */
class WhipPublisher(private val context: Context, private val rtc: Rtc, private val sdp: SdpClient) : LivePublisher {
    /** 미리보기가 그리는 카메라 영상 */
    val video = VideoRelay()

    /** 앞 카메라면 미리보기를 거울처럼 뒤집는다 (보내는 영상은 그대로다) */
    var mirrorsPreview by mutableStateOf(true)
        private set
    override var onConnectionChange: ((Boolean) -> Unit)? = null

    /** 카메라와 마이크. 방송하는 동안 카메라를 바꿔도 트랙은 그대로다 */
    private class Capture(
        val videoSource: VideoSource, val videoTrack: VideoTrack, val audioSource: AudioSource, val audioTrack: AudioTrack,
        val textures: SurfaceTextureHelper,
    )

    private val scope = MainScope()
    private val cameraLock = Mutex()
    private var capture: Capture? = null
    private var camera: CameraVideoCapturer? = null
    private var cameraPosition: CameraPosition? = null
    private var connection: PeerConnection? = null

    // 카메라

    override suspend fun openCamera(position: CameraPosition) = cameraLock.withLock {
        if (!granted(Manifest.permission.CAMERA)) throw PublisherError.CameraDenied()
        if (!granted(Manifest.permission.RECORD_AUDIO)) throw PublisherError.MicrophoneDenied()
        if (camera != null && cameraPosition == position) return@withLock
        stopCamera()

        val capture = capture ?: createCapture().also { capture = it }
        val cameras: CameraEnumerator =
            if (Camera2Enumerator.isSupported(context)) Camera2Enumerator(context) else Camera1Enumerator(true)
        val names = cameras.deviceNames
        val name = names.firstOrNull { if (position == CameraPosition.FRONT) cameras.isFrontFacing(it) else cameras.isBackFacing(it) }
            ?: names.firstOrNull() ?: throw PublisherError.NoCamera()

        val opened = CompletableDeferred<Boolean>()
        val capturer = cameras.createCapturer(name, object : CameraVideoCapturer.CameraEventsHandler {
            override fun onFirstFrameAvailable() { opened.complete(true) }
            override fun onCameraError(error: String?) { opened.complete(false) }
            override fun onCameraDisconnected() { opened.complete(false) }
            override fun onCameraFreezed(error: String?) = Unit
            override fun onCameraOpening(name: String?) = Unit
            override fun onCameraClosed() { opened.complete(false) }
        }) ?: throw PublisherError.NoCamera()
        camera = capturer
        cameraPosition = position
        mirrorsPreview = cameras.isFrontFacing(name)
        capturer.initialize(capture.textures, context, capture.videoSource.capturerObserver)
        // 이 기기가 지원하는 것 중 1280×720에 가장 가까운 형식을 libwebrtc가 고른다
        capturer.startCapture(1280, 720, 30)
        if (withTimeoutOrNull(8.seconds) { opened.await() } != true) {
            if (camera === capturer) stopCamera()
            throw PublisherError.NoCamera()
        }
    }

    private fun createCapture(): Capture {
        val factory = rtc.publisher
        val videoSource = factory.createVideoSource(false)
        val videoTrack = factory.createVideoTrack("video0", videoSource)
        videoTrack.addSink(video)
        val audioSource = factory.createAudioSource(MediaConstraints())
        return Capture(
            videoSource, videoTrack, audioSource, factory.createAudioTrack("audio0", audioSource),
            SurfaceTextureHelper.create("camera", rtc.egl.eglBaseContext),
        )
    }

    private fun stopCamera() {
        camera?.let {
            it.stopCapture()
            it.dispose()
        }
        camera = null
        cameraPosition = null
    }

    override fun closeCamera() {
        stopPublishing()
        stopCamera()
        capture?.run {
            videoTrack.dispose()
            videoSource.dispose()
            audioTrack.dispose()
            audioSource.dispose()
            textures.dispose()
        }
        capture = null
        video.reset()
    }

    private var pausedPosition: CameraPosition? = null

    /** 앱이 안 보이면 Android가 카메라를 막는다. 방송 중이면 카메라만 놓고 소리는 계속 보낸다 */
    fun appHidden() {
        if (connection == null) return
        pausedPosition = cameraPosition
        stopCamera()
    }

    fun appShown() {
        val position = pausedPosition ?: return
        pausedPosition = null
        if (connection == null) return
        scope.launch {
            try {
                openCamera(position)
            } catch (_: PublisherError) {
                // 다른 앱이 카메라를 쓰는 중이다. 소리는 이어지고, 카메라 전환을 누르면 다시 연다
            }
        }
    }

    // 송출

    override suspend fun publish(url: String) {
        val capture = capture ?: throw PublisherError.NoCamera()
        stopPublishing()
        val h264 = rtc.publisher.getRtpSenderCapabilities(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO).codecs
            .filter { it.name.equals("H264", ignoreCase = true) }
        if (h264.isEmpty()) throw PublisherError.NoH264()

        var opened: PeerConnection? = null
        val connection = rtc.publisher.connect { state -> scope.launch { opened?.let { connectionChanged(it, state) } } }
            ?: throw PublisherError.ConnectionFailed(null)
        opened = connection
        this.connection = connection
        var published = false
        try {
            val sendOnly = RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_ONLY, listOf("stream0"))
            val videoSender = connection.addTransceiver(capture.videoTrack, sendOnly)
            videoSender.setCodecPreferences(h264)
            connection.addTransceiver(capture.audioTrack, sendOnly)

            val answer = sdp.exchange(url, connection.gatheredOffer()) ?: throw PublisherError.ConnectionFailed(null)
            if (answer.status == 401 || answer.status == 403) throw PublisherError.Rejected()
            if (answer.status !in 200..299) throw PublisherError.ConnectionFailed(answer.status)
            connection.accept(answer.sdp)

            val parameters = videoSender.sender.parameters
            parameters.encodings.forEach { it.maxBitrateBps = MAX_VIDEO_BITRATE }
            videoSender.sender.parameters = parameters
            published = true
        } catch (_: SdpException) {
            throw PublisherError.ConnectionFailed(null)
        } finally {
            if (!published && this.connection === connection) stopPublishing()
        }
    }

    override fun stopPublishing() {
        val connection = connection ?: return
        this.connection = null
        pausedPosition = null
        // dispose는 보내던 트랙까지 없앤다. 미리보기가 같은 트랙을 계속 쓰므로 먼저 떼어 낸다
        connection.senders.forEach { it.setTrack(null, false) }
        connection.dispose()
    }

    private fun connectionChanged(from: PeerConnection, state: PeerConnection.PeerConnectionState) {
        if (from !== connection) return
        when (state) {
            PeerConnection.PeerConnectionState.CONNECTED -> onConnectionChange?.invoke(true)
            PeerConnection.PeerConnectionState.FAILED, PeerConnection.PeerConnectionState.DISCONNECTED ->
                onConnectionChange?.invoke(false)
            else -> Unit
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MAX_VIDEO_BITRATE = 2_500_000
    }
}
