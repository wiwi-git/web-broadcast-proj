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

/// 계정의 라이브 주소가 차례로 정해 둔 답을 준다. nil은 오프라인이다.
/// 답을 다 쓰면 마지막 답을 주고 지금 Task를 취소해서 watch()의 반복을 끝낸다 (화면을 떠난 것과 같다)
private final class FakeBroadcasts: BroadcastRepository, @unchecked Sendable {
    var answers: [Result<Broadcast?, RepositoryError>]
    var byID: Result<Broadcast, RepositoryError> = .success(broadcast(.ended))
    var renameResult: Result<Broadcast, RepositoryError> = .failure(.unreachable)
    var endResult: Result<Void, RepositoryError> = .success(())
    var lastEndedAt: Date?
    var blocked = false
    private(set) var calls: [String] = []

    init(_ answers: Result<Broadcast?, RepositoryError>...) { self.answers = answers }

    func fetchLiveBoard() async throws(RepositoryError) -> LiveBoard { LiveBoard(live: [], recentlyEnded: []) }
    func fetchBroadcast(id: String) async throws(RepositoryError) -> Broadcast {
        calls.append("fetch \(id)")
        return try byID.get()
    }
    func fetchChannelLive(nickname: String) async throws(RepositoryError) -> ChannelLive {
        calls.append("live @\(nickname)")
        let answer: Result<Broadcast?, RepositoryError>
        if answers.count > 1 {
            answer = answers.removeFirst()
        } else {
            answer = answers[0]
            withUnsafeCurrentTask { $0?.cancel() }
        }
        return ChannelLive(owner: host, broadcast: try answer.get(), lastEndedAt: lastEndedAt, blocked: blocked)
    }
    func rename(id: String, title: String) async throws(RepositoryError) -> Broadcast {
        calls.append("rename \(id) \(title)")
        return try renameResult.get()
    }
    func end(id: String) async throws(RepositoryError) {
        calls.append("end \(id)")
        try endResult.get()
        answers = [.success(nil)]
    }
    func delete(id: String) async throws(RepositoryError) { calls.append("delete \(id)") }
    func sendViewerHeartbeat(id: String, viewerID: String) async throws(RepositoryError) { calls.append("heartbeat \(id)") }
}

private func second(_ status: BroadcastStatus) -> Broadcast {
    Broadcast(
        id: "b2", title: "다음 방송", status: status, owner: host, createdAt: .now, startedAt: .now, endedAt: nil,
        webRTCURL: URL(string: "https://live.duse.dev/whip/live/b2/whep")!)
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
    private let channel = LiveTarget.channel(nickname: "duse")

    @Test func playsWhileLiveStopsWhenOfflineAndKeepsWatchingForTheNextBroadcast() async {
        let repository = FakeBroadcasts(
            .success(nil), .success(broadcast(.pending)), .success(broadcast(.live)), .success(broadcast(.live)),
            .success(nil), .success(second(.live)))
        let player = FakePlayer()
        let watch = LiveWatchController(target: channel, repository: repository, player: player, session: session(nil))

        await watch.watch(every: .milliseconds(1), heartbeatInterval: .seconds(60))

        // 방송 중에 여러 번 읽어도 한 번만 붙고, 오프라인이 돼도 계속 읽다가 다음 방송에 다시 붙는다
        #expect(player.calls == ["play whep", "stop", "play whep"])
        #expect(repository.calls.filter { $0 == "live @duse" }.count == 6)
        #expect(watch.broadcast?.id == "b2")
    }

    @Test func showsOfflineWithTheLastBroadcastTime() async {
        let repository = FakeBroadcasts(.success(nil))
        let ended = Date(timeIntervalSince1970: 1_000)
        repository.lastEndedAt = ended
        let player = FakePlayer()
        let watch = LiveWatchController(target: channel, repository: repository, player: player, session: session(nil))

        await watch.load()

        #expect(watch.broadcast == nil)
        #expect(watch.live?.lastEndedAt == ended)
        #expect(watch.live?.owner == host)
        #expect(player.calls.isEmpty)
    }

    @Test func aBroadcastLinkOpensItsOwnersAddress() async {
        let repository = FakeBroadcasts(.success(broadcast(.live)))
        repository.byID = .success(broadcast(.ended))
        let watch = LiveWatchController(
            target: .broadcast(id: "old"), repository: repository, player: FakePlayer(), session: session(nil))

        await watch.load()
        await watch.load()

        // 방송 id는 처음 한 번만 읽고, 그다음부터는 그 계정의 주소를 읽는다
        #expect(repository.calls == ["fetch old", "live @duse", "live @duse"])
        #expect(watch.target == channel)
        #expect(watch.broadcast?.status == .live)
    }

    @Test func sendsViewerHeartbeatsOnlyWhileLive() async {
        let repository = FakeBroadcasts(
            .success(broadcast(.pending)), .success(broadcast(.live)), .success(broadcast(.live)), .success(nil))
        let watch = LiveWatchController(target: channel, repository: repository, player: FakePlayer(), session: session(nil))

        await watch.watch(every: .milliseconds(1), heartbeatInterval: .zero)

        // 준비 중·오프라인에는 보내지 않고, 방송 중에 읽은 두 번만 보낸다
        #expect(repository.calls == ["live @duse", "live @duse", "heartbeat b1", "live @duse", "heartbeat b1", "live @duse"])
    }

    @Test func sendsAHeartbeatAtMostOncePerIntervalButRightAwayForANewBroadcast() async {
        let repository = FakeBroadcasts(
            .success(broadcast(.live)), .success(broadcast(.live)), .success(second(.live)), .success(second(.live)))
        let watch = LiveWatchController(target: channel, repository: repository, player: FakePlayer(), session: session(nil))

        await watch.watch(every: .milliseconds(1), heartbeatInterval: .seconds(60))

        #expect(repository.calls.filter { $0.hasPrefix("heartbeat") } == ["heartbeat b1", "heartbeat b2"])
    }

    @Test func theOwnerIsNotCountedAsAViewer() async {
        let repository = FakeBroadcasts(.success(broadcast(.live)), .success(nil))
        let watch = LiveWatchController(
            target: channel, repository: repository, player: FakePlayer(), session: session(hostMember))

        await watch.watch(every: .milliseconds(1), heartbeatInterval: .zero)

        #expect(!repository.calls.contains { $0.hasPrefix("heartbeat") })
    }

    @Test func passesThePlayersStateToTheScreen() async {
        let player = FakePlayer()
        let watch = LiveWatchController(
            target: channel, repository: FakeBroadcasts(.success(broadcast(.live))), player: player, session: session(nil))
        await watch.load()
        #expect(watch.playback == .connecting)

        player.onStateChange?(.playing)
        #expect(watch.playback == .playing)
    }

    @Test func saysWhenTheChannelOrBroadcastIsGoneAndKeepsTheScreenOnOtherFailures() async {
        let noChannel = LiveWatchController(
            target: channel, repository: FakeBroadcasts(.failure(.server(status: 404, message: nil))), player: FakePlayer(),
            session: session(nil))
        await noChannel.load()
        #expect(noChannel.phase == .failed("채널을 찾을 수 없습니다."))

        let missing = FakeBroadcasts(.success(nil))
        missing.byID = .failure(.server(status: 404, message: nil))
        let noBroadcast = LiveWatchController(
            target: .broadcast(id: "old"), repository: missing, player: FakePlayer(), session: session(nil))
        await noBroadcast.load()
        #expect(noBroadcast.phase == .failed("방송을 찾을 수 없습니다."))

        let flaky = LiveWatchController(
            target: channel, repository: FakeBroadcasts(.success(broadcast(.live)), .failure(.unreachable)),
            player: FakePlayer(), session: session(nil))
        await flaky.load()
        await flaky.load()
        #expect(flaky.broadcast?.status == .live)
        #expect(flaky.refreshError != nil)
    }

    @Test func passesOnBlockedChannels() async {
        let repository = FakeBroadcasts(.success(nil))
        repository.blocked = true
        let watch = LiveWatchController(target: channel, repository: repository, player: FakePlayer(), session: session(nil))
        await watch.load()
        #expect(watch.live?.blocked == true)
    }

    @Test func theOwnerCanRenameAndEndTheCurrentBroadcast() async {
        let repository = FakeBroadcasts(.success(broadcast(.live)))
        repository.renameResult = .success(broadcast(.live, title: "새 제목"))
        let player = FakePlayer()
        let watch = LiveWatchController(target: channel, repository: repository, player: player, session: session(hostMember))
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
        #expect(repository.calls.contains("end b1"))
        // 끝나면 오프라인이 된다
        #expect(watch.live != nil)
        #expect(watch.broadcast == nil)
        #expect(player.calls.last == "stop")
    }

    @Test func viewersAreNotOwners() async {
        let viewer = Member(id: "u2", email: "b@duse.dev", nickname: "시청자", isEmailVerified: true)
        let watch = LiveWatchController(
            target: channel, repository: FakeBroadcasts(.success(broadcast(.live))), player: FakePlayer(),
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
