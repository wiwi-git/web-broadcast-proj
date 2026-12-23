package dev.duse.live.domain

enum class LivePlaybackState {
    /** 처음 붙는 중 */
    CONNECTING,

    /** 영상이 오고 있다 */
    PLAYING,

    /** 끊겨서(또는 방송 직후라 미디어 서버에 아직 스트림이 없어서) 잠시 뒤 다시 붙는다 */
    RECONNECTING,
}

/** 라이브를 받아 재생한다. 구현(WebRTC WHEP)은 app의 media에 있다 (ADR-0006) */
interface LivePlayer {
    var onStateChange: ((LivePlaybackState) -> Unit)?

    /** 끊기면 멈출 때까지 다시 붙는다 */
    fun play(url: String)
    fun stop()
}
