import Foundation

/// 라이브 재생기의 상태
public enum LivePlaybackState: Equatable, Sendable {
    /// 처음 붙는 중
    case connecting
    /// 영상이 오고 있다
    case playing
    /// 끊겨서(또는 방송 직후라 미디어 서버에 아직 스트림이 없어서) 잠시 뒤 다시 붙는다
    case reconnecting
}

/// 라이브를 받아 재생한다. 구현(WebRTC WHEP)은 LiveMedia 모듈에 있고, Controller는 이 프로토콜만 안다 (ADR-0006)
@MainActor
public protocol LivePlayer: AnyObject {
    /// 상태가 바뀔 때마다 부른다
    var onStateChange: (@MainActor (LivePlaybackState) -> Void)? { get set }
    /// 끊기면 멈출 때까지 다시 붙는다
    func play(_ url: URL)
    func stop()
}
