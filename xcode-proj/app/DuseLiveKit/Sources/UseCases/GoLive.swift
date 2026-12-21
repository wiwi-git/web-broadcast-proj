import Domain
import Foundation

/// 방송 시작과 종료의 순서를 지킨다.
///
/// 시작: 서버에 방송을 만들고(진행 중인 내 방송이 있으면 거기서 멈춘다) → 받은 주소로 WHIP 송출.
/// 송출에 실패하면 만들어 둔 방송을 바로 끝낸다. 실패해도 준비 시간이 지나면 서버가 끝낸다.
/// 종료: 송출을 먼저 끊고 서버에 종료를 알린다. 알리지 못해도 서버가 끊김을 보고 곧 끝낸다.
/// Dioxus 앱(app/src/pages/live.rs의 Broadcaster)과 같은 순서다
@MainActor
public struct GoLive {
    public enum StartResult: Equatable {
        case onAir(Broadcast)
        /// 진행 중인 내 방송이 있다. 그 방송을 끝내면 다시 시작할 수 있다
        case blocked(activeBroadcastID: String, message: String)
        case serverFailed(RepositoryError)
        case publishFailed(PublisherError)
    }

    private let broadcasting: any BroadcastingRepository
    private let broadcasts: any BroadcastRepository
    private let publisher: any LivePublisher

    public init(broadcasting: any BroadcastingRepository, broadcasts: any BroadcastRepository, publisher: any LivePublisher) {
        self.broadcasting = broadcasting
        self.broadcasts = broadcasts
        self.publisher = publisher
    }

    public func start(title: String, simulcast: Bool) async -> StartResult {
        let started: StartedBroadcast
        do {
            switch try await broadcasting.start(title: title, simulcast: simulcast) {
            case .started(let value):
                started = value
            case .blocked(let id, let message):
                return .blocked(activeBroadcastID: id, message: message)
            }
        } catch {
            return .serverFailed(error)
        }

        do {
            try await publisher.publish(to: started.publishURL)
            return .onAir(started.broadcast)
        } catch {
            try? await broadcasts.end(id: started.broadcast.id)
            return .publishFailed(error)
        }
    }

    public func end(_ broadcastID: String) async {
        publisher.stopPublishing()
        try? await broadcasts.end(id: broadcastID)
    }

    /// 다른 기기나 화면에서 진행 중이던 내 방송을 끝낸다
    public func endBlocking(_ broadcastID: String) async throws(RepositoryError) {
        try await broadcasts.end(id: broadcastID)
    }
}
