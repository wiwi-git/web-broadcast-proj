package dev.duse.live.app.media

import dev.duse.live.data.SdpClient
import dev.duse.live.domain.LivePlaybackState
import dev.duse.live.domain.LivePlayer
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.AudioTrack
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RtpTransceiver
import org.webrtc.VideoTrack

/**
 * WHEP(WebRTC-HTTP Egress Protocol)로 미디어 서버(MediaMTX)에서 라이브를 받는다 (ADR-0006). 메인 스레드에서 쓴다.
 * 받기 전용 영상·소리 트랜시버로 offer를 만들고, ICE 후보를 다 모은 SDP를 한 번에 POST해 answer를 받는다.
 * 실패하거나 끊기면 2초 뒤 다시 붙는다. 방송 직후에는 미디어 서버에 아직 스트림이 없어 404가 오는데, 이것도 다시 붙으면 풀린다
 */
class WhepPlayer(private val rtc: Rtc, private val sdp: SdpClient, private val focus: PlaybackAudioFocus) : LivePlayer {
    val video = VideoRelay()
    override var onStateChange: ((LivePlaybackState) -> Unit)? = null

    private val scope = MainScope()
    private var job: Job? = null
    private var connection: PeerConnection? = null
    private var audio: AudioTrack? = null
    private var audible = true
    private var url: String? = null
    private var hasPlayed = false

    override fun play(url: String) {
        stop()
        this.url = url
        hasPlayed = false
        audible = true
        focus.request { on ->
            audible = on
            audio?.setEnabled(on)
        }
        connect()
    }

    override fun stop() {
        if (url == null) return
        url = null
        job?.cancel()
        disconnect()
        focus.abandon()
    }

    private fun connect() {
        val url = url ?: return
        onStateChange?.invoke(if (hasPlayed) LivePlaybackState.RECONNECTING else LivePlaybackState.CONNECTING)
        var opened: PeerConnection? = null
        val connection = rtc.viewer.connect { state -> scope.launch { opened?.let { connectionChanged(it, state) } } }
        opened = connection
        if (connection == null) return retry()
        this.connection = connection

        val receiveOnly = RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY)
        val videoReceiver = connection.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO, receiveOnly).receiver
        val audioReceiver = connection.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO, receiveOnly).receiver
        (videoReceiver.track() as? VideoTrack)?.addSink(video)
        audio = (audioReceiver.track() as? AudioTrack)?.also { it.setEnabled(audible) }

        job = scope.launch {
            try {
                val answer = sdp.exchange(url, connection.gatheredOffer())
                if (answer == null || answer.status !in 200..299) return@launch retry()
                connection.accept(answer.sdp)
            } catch (_: SdpException) {
                retry()
            }
        }
    }

    private fun retry() {
        disconnect()
        if (url == null) return
        onStateChange?.invoke(LivePlaybackState.RECONNECTING)
        // 이 함수를 부른 것이 job 자신일 수 있다. 새 job으로 바꾸고, 앞 것은 여기서 끝난다
        job = scope.launch {
            delay(RETRY_DELAY)
            connect()
        }
    }

    /** dispose가 트랜시버와 트랙까지 정리한다 */
    private fun disconnect() {
        audio = null
        connection?.dispose()
        connection = null
        video.reset()
    }

    private fun connectionChanged(from: PeerConnection, state: PeerConnection.PeerConnectionState) {
        if (from !== connection) return
        when (state) {
            PeerConnection.PeerConnectionState.CONNECTED -> {
                hasPlayed = true
                onStateChange?.invoke(LivePlaybackState.PLAYING)
            }
            PeerConnection.PeerConnectionState.FAILED, PeerConnection.PeerConnectionState.DISCONNECTED -> {
                job?.cancel()
                retry()
            }
            else -> Unit
        }
    }

    private companion object {
        val RETRY_DELAY = 2.seconds
    }
}
