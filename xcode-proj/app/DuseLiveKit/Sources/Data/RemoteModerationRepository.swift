import Domain
import Foundation

/// /api/reports, /api/blocks
public struct RemoteModerationRepository: ModerationRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func report(_ target: ReportTarget, reason: ReportReason, detail: String)
        async throws(RepositoryError) -> ReportOutcome
    {
        let (type, id) = switch target {
        case .broadcast(let id): ("BROADCAST", id)
        case .video(let id): ("VIDEO", id)
        case .comment(let id): ("COMMENT", id)
        }
        let (data, response) = try await client.exchange(
            .post, "/api/reports", json: ReportDTO(targetType: type, targetId: id, reason: reason.rawValue, detail: detail))
        if response.statusCode == 409 { return .alreadyReported }
        _ = try APIClient.check(data, response)
        return .filed
    }

    public func fetchBlocks() async throws(RepositoryError) -> [BlockedUser] {
        try await client.get("/api/blocks", as: [BlockedUserDTO].self).map {
            BlockedUser(user: $0.user.entity, blockedAt: $0.blockedAt)
        }
    }

    public func block(userID: String) async throws(RepositoryError) {
        try await client.send(.put, "/api/blocks/\(userID.pathEncoded)", json: Optional<KeyDTO>.none)
    }

    public func unblock(userID: String) async throws(RepositoryError) {
        try await client.send(.delete, "/api/blocks/\(userID.pathEncoded)", json: Optional<KeyDTO>.none)
    }
}

struct ReportDTO: Encodable {
    let targetType: String
    let targetId: String
    let reason: String
    let detail: String
}

struct BlockedUserDTO: Decodable {
    let user: UserSummaryDTO
    let blockedAt: Date
}
