import Foundation

/// 신고할 수 있는 것 (App Store 1.2)
public enum ReportTarget: Hashable, Sendable {
    case broadcast(id: String)
    case video(id: String)
    case comment(id: String)
}

/// 화면에 보이는 순서대로다 (웹 api.ts의 REPORT_REASONS와 같다)
public enum ReportReason: String, CaseIterable, Identifiable, Sendable {
    case spam = "SPAM"
    case hate = "HATE"
    case sexual = "SEXUAL"
    case violence = "VIOLENCE"
    case copyright = "COPYRIGHT"
    case other = "OTHER"

    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .spam: "스팸·광고"
        case .hate: "욕설·혐오"
        case .sexual: "성적인 콘텐츠"
        case .violence: "폭력·위험한 행동"
        case .copyright: "저작권 침해"
        case .other: "기타"
        }
    }
}

/// 서버(Report)와 같은 제약
public enum ReportRules {
    public static let detailMaxLength = 200
}

public enum ReportOutcome: Equatable, Sendable {
    case filed
    /// 같은 대상을 이미 신고했다 (서버 409)
    case alreadyReported
}

/// 내가 차단한 회원
public struct BlockedUser: Identifiable, Equatable, Sendable {
    public let user: UserSummary
    public let blockedAt: Date

    public var id: String { user.id }

    public init(user: UserSummary, blockedAt: Date) {
        self.user = user
        self.blockedAt = blockedAt
    }
}

/// 신고와 차단. 차단하면 그 회원의 방송·동영상·댓글이 내게 보이지 않고, 그 회원은 내 방송·동영상에 댓글을 쓸 수 없다
public protocol ModerationRepository: Sendable {
    func report(_ target: ReportTarget, reason: ReportReason, detail: String) async throws(RepositoryError) -> ReportOutcome
    /// 최근에 차단한 순
    func fetchBlocks() async throws(RepositoryError) -> [BlockedUser]
    /// 이미 차단했어도 성공한다
    func block(userID: String) async throws(RepositoryError)
    /// 차단하지 않았어도 성공한다
    func unblock(userID: String) async throws(RepositoryError)
}
