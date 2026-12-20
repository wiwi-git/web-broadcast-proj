import Foundation

/// 회원을 짧게 나타낸 것. 채널 링크와 작성자 표시에 쓴다
public struct UserSummary: Equatable, Sendable {
    public let id: String
    public let nickname: String
    public let channelName: String

    public init(id: String, nickname: String, channelName: String) {
        self.id = id
        self.nickname = nickname
        self.channelName = channelName
    }
}

/// Broadcast의 상태 (GLOSSARY.md)
public enum BroadcastStatus: Equatable, Sendable {
    case pending
    case live
    case ended
}

/// 한 번의 라이브 방송 (GLOSSARY.md의 Broadcast)
public struct Broadcast: Identifiable, Equatable, Sendable {
    public let id: String
    public let title: String
    public let status: BroadcastStatus
    public let owner: UserSummary
    public let createdAt: Date
    public let startedAt: Date?
    public let endedAt: Date?
    /// 방송 중일 때만 있다. LL-HLS 주소
    public let playbackURL: URL?
    /// 방송 중일 때만 있다. WebRTC(WHEP) 시청 주소 (ADR-0006)
    public let webRTCURL: URL?
    /// Owner에게만, 유튜브 동시 송출을 켠 방송일 때만 있다 (ADR-0007)
    public let simulcastStatus: SimulcastStatus?
    /// 방송 중일 때만 있다. 최근 45초 안에 시청 화면을 연 기기 수 (서버 BroadcastViewers)
    public let viewerCount: Int?

    public init(
        id: String,
        title: String,
        status: BroadcastStatus,
        owner: UserSummary,
        createdAt: Date,
        startedAt: Date? = nil,
        endedAt: Date? = nil,
        playbackURL: URL? = nil,
        webRTCURL: URL? = nil,
        simulcastStatus: SimulcastStatus? = nil,
        viewerCount: Int? = nil
    ) {
        self.id = id
        self.title = title
        self.status = status
        self.owner = owner
        self.createdAt = createdAt
        self.startedAt = startedAt
        self.endedAt = endedAt
        self.playbackURL = playbackURL
        self.webRTCURL = webRTCURL
        self.simulcastStatus = simulcastStatus
        self.viewerCount = viewerCount
    }

    public var isLive: Bool { status == .live }
}

/// 계정마다 하나인 라이브 주소(/live/@닉네임)가 지금 보여 줄 것. broadcast가 없으면 오프라인이다
public struct ChannelLive: Equatable, Sendable {
    public let owner: UserSummary
    /// 준비 중이거나 방송 중인 방송
    public let broadcast: Broadcast?
    /// 마지막으로 방송을 끝낸 시각
    public let lastEndedAt: Date?
    /// 내가 차단한 회원이면 방송을 주지 않는다
    public let blocked: Bool

    public init(owner: UserSummary, broadcast: Broadcast? = nil, lastEndedAt: Date? = nil, blocked: Bool = false) {
        self.owner = owner
        self.broadcast = broadcast
        self.lastEndedAt = lastEndedAt
        self.blocked = blocked
    }

    public func replacing(broadcast: Broadcast?) -> ChannelLive {
        ChannelLive(owner: owner, broadcast: broadcast, lastEndedAt: lastEndedAt, blocked: blocked)
    }
}

/// 시청 화면을 여는 곳. 목록·채널은 닉네임으로, 알림·예전 링크는 방송 id로 연다(그 방송을 한 계정의 주소로 옮긴다)
public enum LiveTarget: Hashable, Sendable {
    case channel(nickname: String)
    case broadcast(id: String)
}

/// 라이브 탭에 보이는 방송: 지금 방송 중인 것과 최근 끝난 것
public struct LiveBoard: Equatable, Sendable {
    public let live: [Broadcast]
    public let recentlyEnded: [Broadcast]

    public init(live: [Broadcast], recentlyEnded: [Broadcast]) {
        self.live = live
        self.recentlyEnded = recentlyEnded
    }
}
