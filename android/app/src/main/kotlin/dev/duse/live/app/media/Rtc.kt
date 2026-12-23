package dev.duse.live.app.media

import android.content.Context
import android.media.AudioAttributes
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.FallbackH264EncoderFactory
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

/** libwebrtc의 공장. 송출과 시청은 소리 장치가 달라 공장을 따로 둔다 */
class Rtc(private val context: Context) {
    val egl: EglBase by lazy { EglBase.create() }

    /** 송출용. 기본 소리 장치(에코 제거)로 마이크를 연다 */
    val publisher: PeerConnectionFactory by lazy { factory(JavaAudioDeviceModule.builder(context)) }

    /**
     * 시청용. 받은 소리를 통화가 아니라 미디어 재생으로 낸다. 음량 버튼이 미디어 음량을 바꾸고 스테레오로 들린다.
     * 마이크는 열지 않는다
     */
    val viewer: PeerConnectionFactory by lazy {
        factory(
            JavaAudioDeviceModule.builder(context)
                .setUseStereoOutput(true)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                ),
        )
    }

    private fun factory(audio: JavaAudioDeviceModule.Builder): PeerConnectionFactory {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions(),
        )
        return PeerConnectionFactory.builder()
            .setAudioDeviceModule(audio.createAudioDeviceModule())
            .setVideoEncoderFactory(
                FallbackH264EncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, false), egl.eglBaseContext),
            )
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }
}

/** STUN/TURN 없이 미디어 서버가 SDP에 적어 준 주소로 바로 붙는다. 상태는 libwebrtc 스레드에서 온다 */
internal fun PeerConnectionFactory.connect(onState: (PeerConnection.PeerConnectionState) -> Unit): PeerConnection? {
    val configuration = PeerConnection.RTCConfiguration(emptyList())
    configuration.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
    return createPeerConnection(configuration, object : PeerConnection.Observer {
        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) = onState(newState)
        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
        override fun onIceCandidate(candidate: IceCandidate?) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
        override fun onAddStream(stream: MediaStream?) = Unit
        override fun onRemoveStream(stream: MediaStream?) = Unit
        override fun onDataChannel(channel: DataChannel?) = Unit
        override fun onRenegotiationNeeded() = Unit
    })
}

class SdpException(message: String?) : Exception(message)

/** offer를 만들고 ICE 후보를 다 모은 SDP를 준다 (trickle ICE 없음). 오래 걸리면 모인 것만 담는다 */
internal suspend fun PeerConnection.gatheredOffer(): String {
    val offer = sdp { createOffer(it, MediaConstraints()) } ?: throw SdpException("no offer")
    sdp { setLocalDescription(it, offer) }
    withTimeoutOrNull(3.seconds) {
        while (iceGatheringState() != PeerConnection.IceGatheringState.COMPLETE) delay(50)
    }
    return localDescription?.description ?: throw SdpException("no local description")
}

internal suspend fun PeerConnection.accept(answer: String) {
    sdp { setRemoteDescription(it, SessionDescription(SessionDescription.Type.ANSWER, answer)) }
}

private suspend fun sdp(start: (SdpObserver) -> Unit): SessionDescription? = suspendCancellableCoroutine { continuation ->
    start(object : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription?) = done(description)
        override fun onSetSuccess() = done(null)
        override fun onCreateFailure(error: String?) = fail(error)
        override fun onSetFailure(error: String?) = fail(error)

        private fun done(description: SessionDescription?) {
            if (continuation.isActive) continuation.resume(description)
        }

        private fun fail(error: String?) {
            if (continuation.isActive) continuation.resumeWithException(SdpException(error))
        }
    })
}
