import Controllers
import Domain
import Foundation
import Testing

private let owner = UserSummary(id: "u2", nickname: "host", channelName: "호스트 채널")

private func channel(following: Bool = false, followers: Int = 3, blocked: Bool = false) -> Channel {
    Channel(owner: owner, createdAt: .now, live: nil, videos: VideoPage(items: [], page: 0, totalPages: 0),
            followerCount: followers, following: following, blocked: blocked)
}

final class FakeChannels: ChannelRepository, @unchecked Sendable {
    var current = channel()
    var fetchError: RepositoryError?
    private(set) var renamed: [String] = []
    var follows: [FollowedChannel] = [FollowedChannel(channel: owner, isLive: true)]
    private(set) var unfollowed: [String] = []

    func fetchChannel(nickname: String, page: Int) async throws(RepositoryError) -> Channel {
        if let fetchError { throw fetchError }
        return current
    }
    func fetchFollows() async throws(RepositoryError) -> [FollowedChannel] {
        if let fetchError { throw fetchError }
        return follows
    }
    func setFollowing(nickname: String, _ follow: Bool) async throws(RepositoryError) -> FollowState {
        if !follow { unfollowed.append(nickname) }
        return FollowState(following: follow, followerCount: current.followerCount + (follow ? 1 : -1))
    }
    func renameMyChannel(_ name: String) async throws(RepositoryError) -> UserSummary {
        renamed.append(name)
        return UserSummary(id: owner.id, nickname: owner.nickname, channelName: name)
    }
}

final class FakeModeration: ModerationRepository, @unchecked Sendable {
    var reportOutcome: ReportOutcome = .filed
    var blocks: [BlockedUser] = [BlockedUser(user: owner, blockedAt: .now)]
    private(set) var calls: [String] = []

    func report(_ target: ReportTarget, reason: ReportReason, detail: String) async throws(RepositoryError) -> ReportOutcome {
        calls.append("report \(target) \(reason.rawValue) \(detail)")
        return reportOutcome
    }
    func fetchBlocks() async throws(RepositoryError) -> [BlockedUser] { blocks }
    var blockError: RepositoryError?
    func block(userID: String) async throws(RepositoryError) {
        if let blockError { throw blockError }
        calls.append("block \(userID)")
    }
    func unblock(userID: String) async throws(RepositoryError) { calls.append("unblock \(userID)") }
}

fileprivate final class NoAuth: AuthRepository, @unchecked Sendable {
    func currentMember() async throws(RepositoryError) -> Member? { nil }
    func logIn(email: String, password: String) async throws(RepositoryError) -> Member { throw .unauthorized }
    func signUp(_ form: SignUpForm) async throws(RepositoryError) -> Member { throw .unauthorized }
    func logOut() async throws(RepositoryError) {}
    func resendVerificationMail() async throws(RepositoryError) {}
    func changePassword(current: String, new: String) async throws(RepositoryError) {}
    func withdraw(password: String) async throws(RepositoryError) {}
}

@MainActor
@Suite struct ChannelControllerTests {
    let channels = FakeChannels()
    let moderation = FakeModeration()
    fileprivate let session = SessionController(repository: NoAuth())

    func controller(as member: Member? = Member(id: "u1", email: "a@duse.dev", nickname: "me", isEmailVerified: true))
        -> ChannelController
    {
        if let member { session.signedIn(as: member) } else { session.signedOut() }
        return ChannelController(nickname: "host", channels: channels, moderation: moderation, session: session)
    }

    @Test func followingUpdatesTheCount() async {
        let controller = controller()
        await controller.load()
        await controller.toggleFollow()
        #expect(controller.channel?.following == true)
        #expect(controller.channel?.followerCount == 4)
    }

    @Test func signedOutViewersCannotFollow() async {
        let controller = controller(as: nil)
        await controller.load()
        await controller.toggleFollow()
        #expect(controller.channel?.following == false)
    }

    @Test func theOwnerRenamesWithATrimmedName() async {
        let controller = controller(as: Member(id: "u2", email: "h@duse.dev", nickname: "host", isEmailVerified: true))
        await controller.load()
        #expect(controller.isOwner)
        controller.startRenaming()
        controller.draftName = "  새 이름  "
        await controller.rename()
        #expect(channels.renamed == ["새 이름"])
        #expect(controller.channel?.owner.channelName == "새 이름")
        #expect(!controller.isRenaming)
    }

    @Test func rejectsEmptyAndLongNames() async {
        let controller = controller()
        controller.draftName = " "
        #expect(controller.nameError != nil)
        controller.draftName = String(repeating: "가", count: ChannelRules.nameMaxLength + 1)
        #expect(controller.nameError?.contains("30자") == true)
    }

    @Test func blockingReloadsTheChannel() async {
        let controller = controller()
        await controller.load()
        channels.current = channel(blocked: true)
        await controller.block()
        #expect(moderation.calls == ["block u2"])
        #expect(controller.channel?.blocked == true)
        #expect(session.blocksVersion == 1)

        await controller.unblock()
        #expect(session.blocksVersion == 2)
    }

    @Test func aMissingChannelSaysSo() async {
        channels.fetchError = .server(status: 404, message: nil)
        let controller = controller()
        await controller.load()
        #expect(controller.phase == .failed("채널을 찾을 수 없습니다."))
    }
}

@MainActor
@Suite struct ReportAndBlockControllerTests {
    let moderation = FakeModeration()
    fileprivate let session = SessionController(repository: NoAuth())

    init() {
        session.signedIn(as: Member(id: "u1", email: "a@duse.dev", nickname: "me", isEmailVerified: true))
    }

    @Test func reportsWithAReasonAndTrimmedDetail() async {
        let controller = ReportController(target: .video(id: "v1"), moderation: moderation, session: session)
        #expect(!controller.canSend)
        controller.reason = .spam
        controller.detail = "  광고  "
        await controller.send()
        #expect(moderation.calls == ["report video(id: \"v1\") SPAM 광고"])
        #expect(controller.doneMessage == "신고했습니다. 운영자가 확인할게요.")
        #expect(!controller.canSend)
    }

    @Test func reportingTwiceSaysItWasAlreadyReported() async {
        moderation.reportOutcome = .alreadyReported
        let controller = ReportController(target: .comment(id: "c1"), moderation: moderation, session: session)
        controller.reason = .other
        await controller.send()
        #expect(controller.doneMessage == "이미 신고했습니다.")
    }

    @Test func cannotModerateMyselfOrWhenSignedOut() {
        let blocker = BlockController(moderation: moderation, session: session)
        #expect(blocker.canModerate(owner))
        #expect(!blocker.canModerate(UserSummary(id: "u1", nickname: "me", channelName: "me")))
        session.signedOut()
        #expect(!blocker.canModerate(owner))
    }

    @Test func unblockingRemovesTheRow() async {
        let controller = BlockedUsersController(moderation: moderation, session: session)
        await controller.load()
        await controller.unblock(owner)
        #expect(controller.phase == .loaded([]))
        #expect(moderation.calls == ["unblock u2"])
        #expect(session.blocksVersion == 1)
    }

    @Test func blockingTellsOtherScreensOnlyWhenItSucceeds() async {
        let blocker = BlockController(moderation: moderation, session: session)
        moderation.blockError = .unreachable
        #expect(await blocker.block(owner) == false)
        #expect(session.blocksVersion == 0)

        moderation.blockError = nil
        #expect(await blocker.block(owner))
        #expect(session.blocksVersion == 1)
    }

    @Test func listsFollowedChannelsAndUnfollows() async {
        let channels = FakeChannels()
        let controller = FollowedChannelsController(channels: channels, session: session)
        await controller.load()
        #expect(controller.phase == .loaded([FollowedChannel(channel: owner, isLive: true)]))

        await controller.unfollow(owner)
        #expect(controller.phase == .loaded([]))
        #expect(channels.unfollowed == ["host"])
    }

    @Test func showsWhyTheFollowListFailed() async {
        let channels = FakeChannels()
        channels.fetchError = .unreachable
        let controller = FollowedChannelsController(channels: channels, session: session)
        await controller.load()
        guard case .failed = controller.phase else {
            Issue.record("목록을 못 읽으면 실패를 보여 줘야 한다")
            return
        }
    }
}
