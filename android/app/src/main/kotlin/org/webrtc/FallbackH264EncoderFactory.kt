package org.webrtc

import android.media.MediaCodecInfo
import android.media.MediaCodecList

/**
 * WebRTC 기본 공장에 H.264가 없는 기기에서 그 기기의 다른 H.264 인코더(주로 소프트웨어)를 쓴다.
 *
 * 기본 공장은 하드웨어 인코더만 인정하고, Android 9 이하에서는 그중에서도 Qualcomm·Exynos만 받는다. 우리 방송은 H.264만
 * 보내므로(MediaMTX가 HLS와 유튜브로 그대로 넘긴다) 그런 기기에서는 방송을 켤 수 없었다. 에뮬레이터도 여기에 든다.
 *
 * HardwareVideoEncoder(MediaCodec을 WebRTC에 잇는 클래스)가 패키지 안에만 열려 있어 이 파일을 org.webrtc에 둔다
 */
class FallbackH264EncoderFactory(private val base: VideoEncoderFactory, private val egl: EglBase.Context) : VideoEncoderFactory {
    private val fallback: MediaCodecInfo? by lazy {
        if (base.supportedCodecs.any { it.name.equals("H264", ignoreCase = true) }) return@lazy null
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull {
            it.isEncoder && MediaCodecUtils.codecSupportsType(it, VideoCodecMimeType.H264) && yuvFormat(it) != null
        }
    }

    override fun getSupportedCodecs(): Array<VideoCodecInfo> =
        if (fallback == null) base.supportedCodecs else base.supportedCodecs + H264Utils.DEFAULT_H264_BASELINE_PROFILE_CODEC

    override fun createEncoder(info: VideoCodecInfo): VideoEncoder? {
        val codec = fallback
        if (codec == null || !info.name.equals("H264", ignoreCase = true)) return base.createEncoder(info)
        return HardwareVideoEncoder(
            MediaCodecWrapperFactoryImpl(), codec.name, VideoCodecMimeType.H264,
            MediaCodecUtils.selectColorFormat(MediaCodecUtils.TEXTURE_COLOR_FORMATS, codec.capabilities), yuvFormat(codec),
            info.params, KEY_FRAME_INTERVAL_SECONDS, 0, BaseBitrateAdjuster(), egl as? EglBase14.Context,
        )
    }

    private val MediaCodecInfo.capabilities get() = getCapabilitiesForType(VideoCodecMimeType.H264.mimeType())

    private fun yuvFormat(codec: MediaCodecInfo) =
        MediaCodecUtils.selectColorFormat(MediaCodecUtils.ENCODER_COLOR_FORMATS, codec.capabilities)

    private companion object {
        /** WebRTC 기본값. 키프레임은 받는 쪽이 달라고 할 때(PLI) 만든다 */
        const val KEY_FRAME_INTERVAL_SECONDS = 3600
    }
}
