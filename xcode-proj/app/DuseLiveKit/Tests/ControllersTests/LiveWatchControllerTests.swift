import Controllers
import Domain
import Foundation
import Testing

private let host = UserSummary(id: "u1", nickname: "duse", channelName: "duse")
private let hostMember = Member(id: "u1", email: "a@duse.dev", nickname: "duse", isEmailVerified: true)
private let whep = URL(string: "https://live.duse.dev/whip/live/b1/whep")!

private func broadcast(_ status: BroadcastStatus, title: String = "방송") -> Broadcast {
    Broadcast(
        id: "b1", title: title, status: status, owner: host, createdAt: .now,
        startedAt: status == .pending ? nil : .now, endedAt: status == .ended ? .now : nil,
        webRTCURL: status == .live ? whep : nil)
}

/// 차례로 정해 둔 방송을 준다. 마지막 것은 계속 준다
private final class FakeBroadcasts: BroadcastRepository, @unchecked Sendable {
    var answers: [Result<Broadcast, RepositoryError>]
    var renameResult: Result<Broadcast, RepositoryError> = .failure(.unreachable)
    var endResult: Result<Void, RepositoryError> = .success(())
    private(set) var calls: [String] = []

    init(_ answers: Result<Broadcast, RepositoryError>...) { self.answers = answers }

    func fetchLiveBoard() async throws(RepositoryError) -> LiveBoard { LiveBoard(live: [], recentlyEnded: []) }
    func fetchBroadcast(id: String) async throws(RepositoryError) -> Broadcast {
        calls.append("fetch")
        return try (answers.count > 1 ? answers.removeFirst() : answers[0]).get()
    }
    func rename(id: String, title: String) async throws(RepositoryError) -> Broadcast {
        calls.append("rename \(title)")
        return try renameResult.get()
    }
    func end(id: String) async throws(RepositoryError) {
        calls.append("end")
        try endResult.get()
        answers = [.success(broadcast(.ended))]
    }
    func delete(id: String) async throws(RepositoryError) { calls.append("delete") }
    func sendViewerHeartbeat(id: String, viewerID: String) async throws(RepositoryError) { calls.append("heartbeat") }
}

@MainActor
private final class FakePlayer: LivePlayer {
    var onStateChange: (@MainActor (LivePlaybackState) -> Void)?
    private(set) var calls: [String] = []
    func play(_ url: URL) { calls.append("play \(url.lastPathComponent)") }
    func stop() { calls.append("stop") }
}

private final class NoAuth: AuthRepository, @unchecked Sendable {
    func currentMember() async throws(RepositoryError) -> Member? { nil }
    func logIn(email: String, password: String) async throws(RepositoryError) -> Member { throw .unauthorized }
    func signUp(_ form: SignUpForm) async throws(RepositoryError) -> Member { throw .unauthorized }
    func logOut() async throws(RepositoryError) {}
    func resendVerificationMail() async throws(RepositoryError) {}
    func changePassword(current: String, new: String) async throws(RepositoryError) {}
    func withdraw(password: String) async throws(RepositoryError) {}
}

@MainActor
private func session(_ member: Member?) -> SessionController {
    let session = SessionController(repository: NoAuth())
    if let member { session.signedIn(as: member) } else { session.signedOut() }
    return session
}

@MainActor
@Suite struct LiveWatchControllerTests {
    @Test func startsPlayingWhenTheBroadcastGoesLiveAndStopsWhenItEnds() async {
        let repository = FakeBroadcasts(.success(broadcast(.pending)), .success(broadcast(.live)), .success(broadcast(.live)), .success(broadcast(.ended)))
        let player = FakePlayer()
        let watch = LiveWatchController(broadcastID: "b1", repository: repository, player: player, session: session(nil))

        await watch.watch(every: .milliseconds(1))

        // 방송 중에 여러 번 읽어도 한 번만 붙는다. 끝나면 멈추고 더 읽지 않는다
        #expect(player.calls == ["play whep", "stop"])
        #expect(repository.calls.filter { $0 == "fetch" }.count == 4)
        #expect(watch.broadcast?.status == .ended)
        #expect(watch.playback == nil)
    }

    @Test func sendsViewerHeartbeatsOnlyWhileLive() async {
        let repository = FakeBroadcasts(
            .success(broadcast(.pending)), .success(broadcast(.live)), .success(broadcast(.live)), .success(broadcast(.ended)))
        let watch = LiveWatchController(broadcastID: "b1", repository: repository, player: FakePlayer(), session: session(nil))

        await watch.watch(every: .milliseconds(1), heartbeatInterval: .zero)

        // 준비 중·종료에는 보내지 않고, 방송 중에 읽은 두 번만 보낸다
        #expect(repository.calls == ["fetch", "fetch", "heartbeat", "fetch", "heartbeat", "fetch"])
    }

    @Test func sendsAHeartbeatAtMostOncePerInterval() async {
        let repository = FakeBroadcasts(
            .success(broadcast(.live)), .success(broadcast(.live)), .success(broadcast(.live)), .success(broadcast(.ended)))
        let watch = LiveWatchController(broadcastID: "b1", repository: repository, player: FakePlayer(), session: session(nil))

        await watch.watch(every: .milliseconds(1), heartbeatInterval: .seconds(60))

        #expect(repository.calls.filter { $0 == "heartbeat" }.count == 1)
    }

    @Test func theOwnerIsNotCountedAsAViewer() async {
        let repository = FakeBroadcasts(.success(broadcast(.live)), .success(broadcast(.ended)))
        let watch = LiveWatchController(
            broadcastID: "b1", repository: repository, player: FakePlayer(), session: session(hostMember))

        await watch.watch(every: .milliseconds(1), heartbeatInterval: .zero)

        #expect(!repository.calls.contains("heartbeat"))
    }

    @Test func passesThePlayersStateToTheScreen() async {
        let player = FakePlayer()
        let watch = LiveWatchController(
            broadcastID: "b1", repository: FakeBroadcasts(.success(broadcast(.live))), player: player, session: session(nil))
        await watch.load()
        #expect(watch.playback == .connecting)

        player.onStateChange?(.playing)
        #expect(watch.playback == .playing)
    }

    @Test func saysWhenTheBroadcastIsGoneAndKeepsTheScreenOnOtherFailures() async {
        let gone = LiveWatchController(
            broadcastID: "b1", repository: FakeBroadcasts(.failure(.server(status: 404, message: nil))), player: FakePlayer(),
            session: session(nil))
        await gone.load()
        #expect(gone.phase == .failed("방송을 찾을 수 없습니다."))

        let flaky = LiveWatchController(
            broadcastID: "b1", repository: FakeBroadcasts(.success(broadcast(.live)), .failure(.unreachable)),
            player: FakePlayer(), session: session(nil))
        await flaky.load()
        await flaky.load()
        #expect(flaky.broadcast?.status == .live)
        #expect(flaky.refreshError != nil)
    }

    @Test func theOwnerCanRenameAndEnd() async {
        let repository = FakeBroadcasts(.success(broadcast(.live)))
        repository.renameResult = .success(broadcast(.live, title: "새 제목"))
        let player = FakePlayer()
        let watch = LiveWatchController(broadcastID: "b1", repository: repository, player: player, session: session(hostMember))
        await watch.load()
        #expect(watch.isOwner)

        watch.startRenaming()
        watch.draftTitle = "  "
        #expect(!watch.canRename)
        watch.draftTitle = " 새 제목 "
        await watch.rename()
        #expect(watch.broadcast?.title == "새 제목")
        #expect(!watch.isRenaming)

        await watch.end()
        #expect(repository.calls.contains("end"))
        #expect(watch.broadcast?.status == .ended)
        #expect(player.calls.last == "stop")
    }

    @Test func viewersAreNotOwners() async {
        let viewer = Member(id: "u2", email: "b@duse.dev", nickname: "시청자", isEmailVerified: true)
        let watch = LiveWatchController(
            broadcastID: "b1", repository: FakeBroadcasts(.success(broadcast(.live))), player: FakePlayer(),
            session: session(viewer))
        await watch.load()
        #expect(!watch.isOwner)
    }
}

private final class FakeLiveComments: CommentRepository, @unchecked Sendable {
    var list: [Domain.Comment] = []
    var written: Domain.Comment?
    func fetchVideoComments(videoID: String, before: String?) async throws(RepositoryError) -> CommentPage {
        CommentPage(items: [], nextCursor: nil, totalCount: 0)
    }
    func fetchBroadcastComments(broadcastID: String) async throws(RepositoryError) -> [Domain.Comment] { list }
    func fetchHiddenVideoComments(videoID: String) async throws(RepositoryError) -> Set<String> { [] }
    func write(_ body: String, on target: CommentTarget) async throws(RepositoryError) -> Domain.Comment {
        guard let written, target == .broadcast(id: "b1") else { throw .unreachable }
        return written
    }
    func edit(commentID: String, body: String) async throws(RepositoryError) -> Domain.Comment { throw .unreachable }
    func delete(commentID: String) async throws(RepositoryError) {}
}

@MainActor
@Suite struct LiveCommentsControllerTests {
    @Test func appendsANewCommentAtTheBottomWithoutWaiting() async {
        let repository = FakeLiveComments()
        let first = Domain.Comment(id: "c1", body: "안녕", author: host, createdAt: .now)
        repository.list = [first]
        repository.written = Domain.Comment(id: "c2", body: "반가워요", author: host, createdAt: .now)
        let comments = LiveCommentsController(broadcastID: "b1", repository: repository, session: session(hostMember))
        await comments.load()

        comments.draft = " 반가워요 "
        await comments.post()

        #expect(comments.comments?.map(\.id) == ["c1", "c2"])
        #expect(comments.draft.isEmpty)
    }

    @Test func readsOnceForAnEndedBroadcast() async {
        let repository = FakeLiveComments()
        let comments = LiveCommentsController(broadcastID: "b1", repository: repository, session: session(nil))
        await comments.watch(active: false)
        #expect(comments.comments == [])
        #expect(comments.writePermission == .signedOut)
    }
}

@Suite struct ElapsedTimeTests {
    @Test func countsFromTheStart() {
        let start = Date(timeIntervalSince1970: 0)
        #expect(TimeText.elapsed(since: start, now: start.addingTimeInterval(754)) == "12:34")
    }
}
