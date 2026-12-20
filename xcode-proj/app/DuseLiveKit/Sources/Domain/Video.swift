import Foundation

/// 업로드한 동영상의 처리 상태 (서버 VideoStatus)
public enum VideoStatus: Equatable, Sendable {
    /// ffmpeg가 HLS로 바꾸는 중
    case processing
    case published
    case failed
}

/// 회원이 올린 동영상
public struct Video: Identifiable, Equatable, Sendable {
    public let id: String
    public let title: String
    public let description: String?
    public let status: VideoStatus
    public let owner: UserSummary
    /// 처리가 끝나야 안다
    public let duration: TimeInterval?
    public let createdAt: Date
    /// 공개 상태일 때만 있다
    public let playbackURL: URL?
    public let thumbnailURL: URL?

    public init(
        id: String, title: String, description: String? = nil, status: VideoStatus, owner: UserSummary,
        duration: TimeInterval? = nil, createdAt: Date, playbackURL: URL? = nil, thumbnailURL: URL? = nil
    ) {
        self.id = id
        self.title = title
        self.description = description
        self.status = status
        self.owner = owner
        self.duration = duration
        self.createdAt = createdAt
        self.playbackURL = playbackURL
        self.thumbnailURL = thumbnailURL
    }
}

/// 동영상 목록의 한 쪽. page는 0부터 센다
public struct VideoPage: Equatable, Sendable {
    public let items: [Video]
    public let page: Int
    public let totalPages: Int

    public init(items: [Video], page: Int, totalPages: Int) {
        self.items = items
        self.page = page
        self.totalPages = totalPages
    }

    public var hasPrevious: Bool { page > 0 }
    public var hasNext: Bool { page + 1 < totalPages }
}

/// 서버(Video, VideoService)와 같은 제약
public enum VideoRules {
    public static let titleMaxLength = 100
    public static let descriptionMaxLength = 5000
}

/// HLS 마스터 재생목록에 있는 화질 하나
public struct VideoQuality: Hashable, Sendable, Comparable {
    /// 짧은 변의 픽셀 수. 세로 영상도 1080p처럼 부르기 위해서다
    public let height: Int
    public let width: Int
    public let bandwidth: Int

    public init(width: Int, height: Int, bandwidth: Int) {
        self.width = width
        self.height = height
        self.bandwidth = bandwidth
    }

    public var label: String { "\(min(width, height))p" }

    public static func < (lhs: VideoQuality, rhs: VideoQuality) -> Bool {
        (min(lhs.width, lhs.height), lhs.bandwidth) < (min(rhs.width, rhs.height), rhs.bandwidth)
    }
}

/// 동영상을 읽고 고치고 지운다
public protocol VideoRepository: Sendable {
    func fetchPage(_ page: Int) async throws(RepositoryError) -> VideoPage
    func fetchVideo(id: String) async throws(RepositoryError) -> Video
    /// 로그인한 회원의 동영상. 변환 중·실패한 것까지 최신순 (GET /api/videos/mine)
    func fetchMine(page: Int) async throws(RepositoryError) -> VideoPage
    /// 올린 사람만 할 수 있다 (아니면 403)
    func edit(id: String, title: String, description: String) async throws(RepositoryError) -> Video
    func delete(id: String) async throws(RepositoryError)
    /// HLS 마스터 재생목록을 읽어 화질 목록을 준다. 화질이 하나뿐이면 빈 배열이다
    func qualities(of playbackURL: URL) async throws(RepositoryError) -> [VideoQuality]
}
