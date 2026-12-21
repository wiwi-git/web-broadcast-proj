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
    /// 방송 하나 (GET /api/broadcasts/{id}). 방송 id로 연 시청 화면이 그 방송의 계정을 찾을 때
    func fetchBroadcast(id: String) async throws(RepositoryError) -> Broadcast
    /// 계정의 라이브 주소가 지금 보여 줄 것. 시청 화면이 몇 초마다 다시 읽는다 (GET /api/channels/{nickname}/live)
    func fetchChannelLive(nickname: String) async throws(RepositoryError) -> ChannelLive
    /// 아래 셋은 Owner만 할 수 있다 (아니면 403)
    func rename(id: String, title: String) async throws(RepositoryError) -> Broadcast
    func end(id: String) async throws(RepositoryError)
    func delete(id: String) async throws(RepositoryError)
    /// 시청 인원 하트비트 (POST /api/broadcasts/{id}/viewers). 로그인하지 않아도 된다. viewerID는 이 앱 실행의 임의 id
    func sendViewerHeartbeat(id: String, viewerID: String) async throws(RepositoryError)
}

/// 시청 인원을 셀 때 이 앱 실행을 가리키는 임의의 id. 사람을 가리지 않고, 앱을 다시 켜면 바뀐다
public enum ViewerIdentity {
    public static let current = UUID().uuidString.lowercased()
}

/// 방송 주인(Owner)이 바꿀 수 있는 것의 제약 (서버 Broadcast와 같다)
public enum BroadcastRules {
    public static let titleMaxLength = 100
}
