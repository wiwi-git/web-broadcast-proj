import Domain
import Foundation

/// 서버 API로 댓글을 다루는 CommentRepository
public struct RemoteCommentRepository: CommentRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func fetchVideoComments(videoID: String, before: String?) async throws(RepositoryError) -> CommentPage {
        let query = before.map { "?before=\($0.queryEncoded)" } ?? ""
        let dto = try await client.get("/api/videos/\(videoID.pathEncoded)/comments\(query)", as: CommentPageDTO.self)
        return CommentPage(items: dto.items.map(\.entity), nextCursor: dto.nextCursor, totalCount: dto.totalCount)
    }

    public func fetchBroadcastComments(broadcastID: String) async throws(RepositoryError) -> [Comment] {
        try await client.get(CommentTarget.broadcast(id: broadcastID).path, as: [CommentDTO].self).map(\.entity)
    }

    public func fetchHiddenVideoComments(videoID: String) async throws(RepositoryError) -> Set<String> {
        Set(try await client.get("/api/videos/\(videoID.pathEncoded)/comments/hidden", as: [String].self))
    }

    public func write(_ body: String, on target: CommentTarget) async throws(RepositoryError) -> Comment {
        try await client.send(.post, target.path, json: BodyDTO(body: body), as: CommentDTO.self).entity
    }

    public func edit(commentID: String, body: String) async throws(RepositoryError) -> Comment {
        try await client.send(.patch, "/api/comments/\(commentID.pathEncoded)", json: BodyDTO(body: body), as: CommentDTO.self)
            .entity
    }

    public func delete(commentID: String) async throws(RepositoryError) {
        try await client.send(.delete, "/api/comments/\(commentID.pathEncoded)", json: Optional<BodyDTO>.none)
    }
}

extension CommentTarget {
    var path: String {
        switch self {
        case .video(let id): "/api/videos/\(id.pathEncoded)/comments"
        case .broadcast(let id): "/api/broadcasts/\(id.pathEncoded)/comments"
        }
    }
}

// MARK: - DTO

struct CommentDTO: Decodable {
    let id: String
    let body: String
    let author: UserSummaryDTO
    let createdAt: Date
    let updatedAt: Date?

    var entity: Comment {
        Comment(id: id, body: body, author: author.entity, createdAt: createdAt, updatedAt: updatedAt)
    }
}

struct CommentPageDTO: Decodable {
    let items: [CommentDTO]
    let nextCursor: String?
    let totalCount: Int
}

struct BodyDTO: Encodable {
    let body: String
}

extension String {
    var queryEncoded: String {
        addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed.subtracting(CharacterSet(charactersIn: "&=+?#"))) ?? self
    }
}
