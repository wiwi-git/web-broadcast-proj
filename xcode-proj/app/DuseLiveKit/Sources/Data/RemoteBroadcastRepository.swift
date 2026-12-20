import Domain
import Foundation

/// 서버 API로 방송을 다루는 BroadcastRepository
public struct RemoteBroadcastRepository: BroadcastRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func fetchLiveBoard() async throws(RepositoryError) -> LiveBoard {
        let dto = try await client.get("/api/broadcasts", as: BroadcastListDTO.self)
        return LiveBoard(
            live: dto.live.map { $0.toEntity(client) },
            recentlyEnded: dto.recentlyEnded.map { $0.toEntity(client) }
        )
    }

    public func fetchBroadcast(id: String) async throws(RepositoryError) -> Broadcast {
        try await client.get("/api/broadcasts/\(id.pathEncoded)", as: BroadcastDTO.self).toEntity(client)
    }

    public func fetchChannelLive(nickname: String) async throws(RepositoryError) -> ChannelLive {
        let dto = try await client.get("/api/channels/\(nickname.pathEncoded)/live", as: ChannelLiveDTO.self)
        return ChannelLive(
            owner: dto.owner.entity, broadcast: dto.broadcast?.toEntity(client), lastEndedAt: dto.lastEndedAt,
            blocked: dto.blocked)
    }

    public func rename(id: String, title: String) async throws(RepositoryError) -> Broadcast {
        try await client.send(.patch, "/api/broadcasts/\(id.pathEncoded)", json: TitleDTO(title: title), as: BroadcastDTO.self)
            .toEntity(client)
    }

    public func end(id: String) async throws(RepositoryError) {
        try await client.send(.post, "/api/broadcasts/\(id.pathEncoded)/end", json: Optional<TitleDTO>.none)
    }

    public func delete(id: String) async throws(RepositoryError) {
        try await client.send(.delete, "/api/broadcasts/\(id.pathEncoded)", json: Optional<TitleDTO>.none)
    }

    public func sendViewerHeartbeat(id: String, viewerID: String) async throws(RepositoryError) {
        try await client.send(.post, "/api/broadcasts/\(id.pathEncoded)/viewers", json: HeartbeatDTO(viewerId: viewerID))
    }
}

struct ChannelLiveDTO: Decodable {
    let owner: UserSummaryDTO
    let broadcast: BroadcastDTO?
    let lastEndedAt: Date?
    let blocked: Bool
}

struct HeartbeatDTO: Encodable {
    let viewerId: String
}

// MARK: - DTO (서버 JSON 그대로)

struct TitleDTO: Encodable {
    let title: String
}

struct UserSummaryDTO: Decodable {
    let id: String
    let nickname: String
    let channelName: String

    var entity: UserSummary { UserSummary(id: id, nickname: nickname, channelName: channelName) }
}

struct BroadcastDTO: Decodable {
    let id: String
    let title: String
    let status: String
    let owner: UserSummaryDTO
    let createdAt: Date
    let startedAt: Date?
    let endedAt: Date?
    let playbackUrl: String?
    let webrtcUrl: String?
    let simulcastStatus: String?
    let viewerCount: Int?

    func toEntity(_ client: APIClient) -> Broadcast {
        Broadcast(
            id: id,
            title: title,
            status: Self.status(status),
            owner: owner.entity,
            createdAt: createdAt,
            startedAt: startedAt,
            endedAt: endedAt,
            playbackURL: playbackUrl.flatMap(client.config.resolve),
            webRTCURL: webrtcUrl.flatMap(client.config.resolve),
            simulcastStatus: simulcastStatus.flatMap(Self.simulcast),
            viewerCount: viewerCount
        )
    }

    static func simulcast(_ raw: String) -> SimulcastStatus? {
        switch raw {
        case "CONNECTING": .connecting
        case "LIVE": .live
        case "FAILED": .failed
        default: nil
        }
    }

    /// 서버는 PENDING, LIVE, ENDED를 보낸다. 모르는 값은 끝난 방송으로 본다
    static func status(_ raw: String) -> BroadcastStatus {
        switch raw {
        case "PENDING": .pending
        case "LIVE": .live
        default: .ended
        }
    }
}

struct BroadcastListDTO: Decodable {
    let live: [BroadcastDTO]
    let recentlyEnded: [BroadcastDTO]
}
