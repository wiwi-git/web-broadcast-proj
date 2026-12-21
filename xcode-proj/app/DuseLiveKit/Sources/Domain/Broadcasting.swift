import Foundation

/// 유튜브 동시 송출 중계가 마지막으로 알린 상태 (ADR-0007)
public enum SimulcastStatus: Equatable, Sendable {
    case connecting
    case live
    case failed
}

/// 내 유튜브 스트림 키와 동시 송출 기본값. 키는 끝 네 자리만 온다
public struct SimulcastSetting: Equatable, Sendable {
    /// false면 서버에 동시 송출 설정이 없다. 화면에서 숨긴다
    public let available: Bool
    public let youtubeKeyLast4: String?
    public let onByDefault: Bool

    public init(available: Bool, youtubeKeyLast4: String?, onByDefault: Bool) {
        self.available = available
        self.youtubeKeyLast4 = youtubeKeyLast4
        self.onByDefault = onByDefault
    }
}

/// 방송을 만든 직후의 답. publishURL에 WHIP으로 송출한다 (스트림 키가 들어 있어 남기지 않는다)
public struct StartedBroadcast: Equatable, Sendable {
    public let broadcast: Broadcast
    public let publishURL: URL

    public init(broadcast: Broadcast, publishURL: URL) {
        self.broadcast = broadcast
        self.publishURL = publishURL
    }
}

/// 방송 만들기의 결과. 진행 중인 내 방송이 있으면 새로 만들지 못한다 (서버 409)
public enum BroadcastStartResult: Equatable, Sendable {
    case started(StartedBroadcast)
    case blocked(activeBroadcastID: String, message: String)
}

/// 방송하기 쪽 서버 일
public protocol BroadcastingRepository: Sendable {
    func start(title: String, simulcast: Bool) async throws(RepositoryError) -> BroadcastStartResult
    func fetchSimulcast() async throws(RepositoryError) -> SimulcastSetting
    func saveYouTubeKey(_ key: String) async throws(RepositoryError) -> SimulcastSetting
    func deleteYouTubeKey() async throws(RepositoryError)
}

public enum CameraPosition: Equatable, Sendable {
    case front
    case back
}

/// 송출기의 상태
public enum PublishState: Equatable, Sendable {
    /// 미디어 서버에 붙는 중
    case connecting
    case connected
    /// 송출이 끊겼다 (네트워크, 미디어 서버). 다시 붙지 않는다
    case disconnected
}

public enum PublisherError: Error, Equatable, Sendable {
    case cameraDenied
    case microphoneDenied
    /// 시뮬레이터처럼 카메라가 없다
    case noCamera
    /// 미디어 서버가 송출을 거절했다 (401·403)
    case rejected
    /// 미디어 서버에 붙지 못했다. status는 HTTP 상태 코드(있으면)
    case connectionFailed(status: Int?)
}

/// 카메라·마이크를 열고 WHIP으로 송출한다. 구현(WebRTC)은 LiveMedia에 있다
@MainActor
public protocol LivePublisher: AnyObject {
    var onStateChange: (@MainActor (PublishState) -> Void)? { get set }
    /// 미리보기를 연다. 이미 열려 있으면 그 방향으로 바꾼다. 권한을 처음이면 묻는다
    func openCamera(_ position: CameraPosition) async throws(PublisherError)
    func closeCamera()
    /// 열린 카메라·마이크를 보낸다
    func publish(to url: URL) async throws(PublisherError)
    func stopPublishing()
}
