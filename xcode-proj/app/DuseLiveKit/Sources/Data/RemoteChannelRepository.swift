import Domain
import Foundation

/// /api/channels
public struct RemoteChannelRepository: ChannelRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func fetchChannel(nickname: String, page: Int) async throws(RepositoryError) -> Channel {
        try await client.get("/api/channels/\(nickname.pathEncoded)?page=\(page)", as: ChannelDTO.self).toEntity(client)
    }

    public func setFollowing(nickname: String, _ follow: Bool) async throws(RepositoryError) -> FollowState {
        let dto = try await client.send(
            follow ? .put : .delete, "/api/channels/\(nickname.pathEncoded)/follow", json: Optional<KeyDTO>.none,
            as: FollowDTO.self)
        return FollowState(following: dto.following, followerCount: dto.followerCount)
    }

    public func fetchFollows() async throws(RepositoryError) -> [FollowedChannel] {
        try await client.get("/api/follows", as: [FollowedChannelDTO].self)
            .map { FollowedChannel(channel: $0.channel.entity, isLive: $0.live) }
    }

    public func renameMyChannel(_ name: String) async throws(RepositoryError) -> UserSummary {
        try await client.send(.patch, "/api/channels/me", json: NameDTO(name: name), as: UserSummaryDTO.self).entity
    }
}

struct FollowedChannelDTO: Decodable {
    let channel: UserSummaryDTO
    let live: Bool
}

struct ChannelDTO: Decodable {
    let owner: UserSummaryDTO
    let createdAt: Date
    let live: BroadcastDTO?
    let videos: VideoPageDTO
    let followerCount: Int
    let following: Bool
    let blocked: Bool?

    func toEntity(_ client: APIClient) -> Channel {
        Channel(
            owner: owner.entity, createdAt: createdAt, live: live?.toEntity(client),
            videos: VideoPage(items: videos.items.map { $0.toEntity(client) }, page: videos.page, totalPages: videos.totalPages),
            followerCount: followerCount, following: following, blocked: blocked ?? false)
    }
}

struct FollowDTO: Decodable {
    let following: Bool
    let followerCount: Int
}

struct NameDTO: Encodable {
    let name: String
}
