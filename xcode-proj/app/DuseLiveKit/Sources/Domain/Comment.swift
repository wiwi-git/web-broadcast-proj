import Foundation

/// 동영상이나 방송에 단 댓글
public struct Comment: Identifiable, Equatable, Sendable {
    public let id: String
    public let body: String
    public let author: UserSummary
    public let createdAt: Date
    /// 고친 적이 있을 때만 있다
    public let updatedAt: Date?

    public init(id: String, body: String, author: UserSummary, createdAt: Date, updatedAt: Date? = nil) {
        self.id = id
        self.body = body
        self.author = author
        self.createdAt = createdAt
        self.updatedAt = updatedAt
    }
}

/// 동영상 댓글의 한 묶음. 최신순 20개씩
public struct CommentPage: Equatable, Sendable {
    public let items: [Comment]
    /// 다음 요청에 넘긴다. nil이면 더 없다
    public let nextCursor: String?
    public let totalCount: Int

    public init(items: [Comment], nextCursor: String?, totalCount: Int) {
        self.items = items
        self.nextCursor = nextCursor
        self.totalCount = totalCount
    }
}

/// 댓글을 다는 곳
public enum CommentTarget: Equatable, Sendable {
    case video(id: String)
    case broadcast(id: String)
}

public enum CommentRules {
    public static let maxLength = 500
}

public protocol CommentRepository: Sendable {
    /// before가 nil이면 가장 최근 것부터
    func fetchVideoComments(videoID: String, before: String?) async throws(RepositoryError) -> CommentPage
    /// 방송 댓글. 최근 100개를 오래된 순으로 준다. 방송 중에는 몇 초마다 다시 읽는다 (숨긴 댓글도 이때 빠진다)
    func fetchBroadcastComments(broadcastID: String) async throws(RepositoryError) -> [Comment]
    /// 운영자가 숨긴 동영상 댓글의 ID들. 열어 둔 화면이 주기적으로 받아 뺀다
    func fetchHiddenVideoComments(videoID: String) async throws(RepositoryError) -> Set<String>
    func write(_ body: String, on target: CommentTarget) async throws(RepositoryError) -> Comment
    /// 쓴 사람만 고치고 지울 수 있다
    func edit(commentID: String, body: String) async throws(RepositoryError) -> Comment
    func delete(commentID: String) async throws(RepositoryError)
}
