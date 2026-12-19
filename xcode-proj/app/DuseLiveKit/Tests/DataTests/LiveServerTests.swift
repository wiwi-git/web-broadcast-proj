@testable import Data
import Domain
import Foundation
import Testing

/// 실제 서버에 요청을 보내는 확인. 평소에는 건너뛴다.
///
///     DUSE_LIVE_SERVER=https://live.duse.dev swift test --filter LiveServerTests
///
/// 로그인하지 않은 채 로그아웃만 보낸다. 서버 상태는 바뀌지 않는다
@Suite(.enabled(if: ProcessInfo.processInfo.environment["DUSE_LIVE_SERVER"] != nil))
struct LiveServerTests {
    private var config: ServerConfig {
        let origin = ProcessInfo.processInfo.environment["DUSE_LIVE_SERVER"] ?? ""
        return ServerConfig(infoDictionary: [
            "DuseAPIOrigin": origin, "DuseHLSOrigin": origin + "/hls",
            "DuseWHIPOrigin": origin + "/whip", "DuseWebOrigin": origin,
        ])
    }

    @Test func aStateChangingRequestPassesTheServersCSRFCheck() async throws {
        let api = APIClient(config: config, cookies: CookieJar(vault: InMemoryCookieVault()))

        // 토큰이 없으므로 /api/auth/me로 받아 온 뒤 X-XSRF-TOKEN을 붙여 보낸다. 토큰이 틀리면 403으로 던진다
        try await api.send(.post, "/api/auth/logout", json: Optional<String>.none)

        // 로그아웃하면 서버가 XSRF-TOKEN도 지운다(Max-Age=0). 쿠키 저장소도 따라 지웠는지 본다
        #expect(api.cookies.value(named: "XSRF-TOKEN", for: config.apiOrigin) == nil)

        // 다음 상태 변경 요청은 토큰을 다시 받아 와서 통과한다
        try await api.send(.post, "/api/auth/logout", json: Optional<String>.none)
    }

    /// 로그인도 CSRF 검사를 받는 POST다. 없는 회원이면 403(토큰 문제)이 아니라 401(로그인 실패)이어야 한다
    @Test func aWrongLogInIsRejectedAsUnauthorized() async throws {
        let api = APIClient(config: config, cookies: CookieJar(vault: InMemoryCookieVault()))
        let auth = RemoteAuthRepository(client: api)

        await #expect(throws: RepositoryError.unauthorized) {
            _ = try await auth.logIn(email: "nobody@example.invalid", password: "wrongpass1")
        }
        #expect(try await auth.currentMember() == nil)
    }

    @Test func readsTheLiveBoard() async throws {
        let api = APIClient(config: config, cookies: CookieJar(vault: InMemoryCookieVault()))
        let board = try await RemoteBroadcastRepository(client: api).fetchLiveBoard()
        #expect(board.live.count + board.recentlyEnded.count >= 0)
    }
}
