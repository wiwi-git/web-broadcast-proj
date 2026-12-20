import Controllers
import Domain
import Foundation
import Testing

/// 서버 대신 정해 둔 답을 주는 Repository
private final class FakeBroadcastRepository: BroadcastRepository, @unchecked Sendable {
    var results: [Result<LiveBoard, RepositoryError>]

    init(_ results: Result<LiveBoard, RepositoryError>...) {
        self.results = results
    }

    func fetchLiveBoard() async throws(RepositoryError) -> LiveBoard {
        try results.removeFirst().get()
    }
    func fetchBroadcast(id: String) async throws(RepositoryError) -> Broadcast { throw .unreachable }
    func fetchChannelLive(nickname: String) async throws(RepositoryError) -> ChannelLive { throw .unreachable }
    func rename(id: String, title: String) async throws(RepositoryError) -> Broadcast { throw .unreachable }
    func end(id: String) async throws(RepositoryError) {}
    func delete(id: String) async throws(RepositoryError) {}
    func sendViewerHeartbeat(id: String, viewerID: String) async throws(RepositoryError) {}
}

private let owner = UserSummary(id: "u1", nickname: "duse", channelName: "DuseLive 공식")
private let board = LiveBoard(
    live: [Broadcast(id: "b1", title: "켜진 방송", status: .live, owner: owner, createdAt: .now)],
    recentlyEnded: []
)

@MainActor
@Suite struct LiveListControllerTests {
    @Test func showsTheBoardItLoaded() async {
        let controller = LiveListController(repository: FakeBroadcastRepository(.success(board)))
        #expect(controller.phase == .loading)

        await controller.load()

        #expect(controller.phase == .loaded(board))
    }

    @Test func showsTheServerMessageWhenLoadingFails() async {
        let controller = LiveListController(
            repository: FakeBroadcastRepository(.failure(.server(status: 503, message: nil)))
        )

        await controller.load()

        #expect(controller.phase == .failed("지금 서버에 사람이 많거나 점검 중입니다. 잠시 뒤 다시 시도해 주세요."))
    }

    @Test func keepsTheBoardWhenARefreshFails() async {
        let controller = LiveListController(
            repository: FakeBroadcastRepository(.success(board), .failure(.unreachable))
        )

        await controller.load()
        await controller.load()

        #expect(controller.phase == .loaded(board))
    }
}
