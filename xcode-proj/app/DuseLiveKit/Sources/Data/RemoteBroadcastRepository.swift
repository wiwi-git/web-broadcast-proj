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
}

// MARK: - DTO (서버 JSON 그대로)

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
            webRTCURL: webrtcUrl.flatMap(client.config.resolve)
        )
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
