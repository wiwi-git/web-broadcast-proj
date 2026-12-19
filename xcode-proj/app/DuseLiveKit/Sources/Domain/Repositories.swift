import Foundation

/// Repository가 던지는 오류. Controller는 이것만 보고 사용자 문구를 고른다
public enum RepositoryError: Error, Equatable, Sendable {
    /// 서버에 닿지 못했다 (오프라인, 시간 초과)
    case unreachable
    /// 로그인이 필요하거나 세션이 끝났다 (서버 세션은 30분, ADR-0003)
    case unauthorized
    /// 서버가 오류로 답했다. message는 서버가 준 사용자용 문구
    case server(status: Int, message: String?)
    /// 응답을 읽지 못했다
    case invalidResponse
}

/// 방송(Broadcast)을 읽고 바꾼다
public protocol BroadcastRepository: Sendable {
    /// 라이브 탭의 방송 목록 (GET /api/broadcasts)
    func fetchLiveBoard() async throws(RepositoryError) -> LiveBoard
}
