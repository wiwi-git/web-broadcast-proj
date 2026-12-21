import Domain
import Foundation
import Observation

/// 라이브 탭의 Controller. 방송 목록을 불러오고, 화면이 그릴 상태를 갖는다
@MainActor
@Observable
public final class LiveListController {
    public enum Phase: Equatable {
        /// 처음 불러오는 중 (아직 보여 줄 목록이 없다)
        case loading
        case loaded(LiveBoard)
        /// 불러오지 못했다. 사용자에게 보일 문구
        case failed(String)
    }

    public private(set) var phase: Phase = .loading

    @ObservationIgnored private let repository: any BroadcastRepository

    public init(repository: any BroadcastRepository) {
        self.repository = repository
    }

    /// 화면이 처음 나타날 때와 당겨서 새로고침할 때 부른다.
    /// 이미 목록이 있으면 새로고침하는 동안 그대로 보여 주고, 실패해도 지우지 않는다
    public func load() async {
        let hadBoard: Bool
        if case .loaded = phase { hadBoard = true } else { hadBoard = false }
        if !hadBoard { phase = .loading }

        do {
            phase = .loaded(try await repository.fetchLiveBoard())
        } catch {
            if !hadBoard { phase = .failed(ErrorMessage.text(for: error)) }
        }
    }
}

/// RepositoryError를 사용자 문구로 바꾼다. 문구는 Dioxus 앱(app/src/api/client.rs)과 같다
public enum ErrorMessage {
    public static func text(for error: RepositoryError) -> String {
        switch error {
        case .unreachable:
            "서버에 연결하지 못했습니다. 인터넷 연결을 확인해 주세요."
        case .unauthorized:
            "로그인이 필요합니다."
        case .server(_, let message?):
            message
        case .server(429, nil):
            "요청이 너무 많습니다. 잠시 뒤 다시 시도해 주세요."
        case .server(502...504, nil):
            "지금 서버에 사람이 많거나 점검 중입니다. 잠시 뒤 다시 시도해 주세요."
        case .server(let status, nil) where status >= 500:
            "서버에 문제가 생겼습니다. 잠시 뒤 다시 시도해 주세요."
        case .server(let status, nil):
            "요청을 처리하지 못했습니다. (\(status))"
        case .invalidResponse:
            "서버 응답을 읽지 못했습니다. 앱을 업데이트해 주세요."
        }
    }
}
