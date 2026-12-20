import Foundation

/// 한 회원의 Channel. live는 지금 방송 중인 Broadcast이고 없으면 nil.
/// blocked면 내가 차단한 회원이라 live는 nil, videos는 비어 있다
public struct Channel: Equatable, Sendable {
    public var owner: UserSummary
    /// 가입한 시각
    public let createdAt: Date
    public let live: Broadcast?
    public let videos: VideoPage
    public var followerCount: Int
    /// 보는 회원이 팔로우했는지. 로그인하지 않았으면 false
    public var following: Bool
    public let blocked: Bool

    public init(
        owner: UserSummary, createdAt: Date, live: Broadcast?, videos: VideoPage, followerCount: Int, following: Bool,
        blocked: Bool
    ) {
        self.owner = owner
        self.createdAt = createdAt
        self.live = live
        self.videos = videos
        self.followerCount = followerCount
        self.following = following
        self.blocked = blocked
    }
}

public struct FollowState: Equatable, Sendable {
    public let following: Bool
    public let followerCount: Int

    public init(following: Bool, followerCount: Int) {
        self.following = following
        self.followerCount = followerCount
    }
}

/// 내가 팔로우한 Channel (GET /api/follows)
public struct FollowedChannel: Identifiable, Equatable, Sendable {
    public let channel: UserSummary
    /// 지금 방송 중인지
    public let isLive: Bool

    public var id: String { channel.id }

    public init(channel: UserSummary, isLive: Bool) {
        self.channel = channel
        self.isLive = isLive
    }
}

/// 서버(UserService)와 같은 제약
public enum ChannelRules {
    public static let nameMaxLength = 30
}

public protocol ChannelRepository: Sendable {
    /// nickname은 바뀌지 않으므로 Channel 주소로 쓴다. page는 동영상 쪽
    func fetchChannel(nickname: String, page: Int) async throws(RepositoryError) -> Channel
    /// 팔로우한 Channel이 방송을 시작하면 알림이 간다 (10)
    func setFollowing(nickname: String, _ follow: Bool) async throws(RepositoryError) -> FollowState
    /// 로그인한 회원이 팔로우한 Channel, 최근에 팔로우한 순
    func fetchFollows() async throws(RepositoryError) -> [FollowedChannel]
    /// 로그인한 회원이 자기 Channel 이름을 바꾼다
    func renameMyChannel(_ name: String) async throws(RepositoryError) -> UserSummary
}
