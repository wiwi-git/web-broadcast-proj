import Controllers
import Domain
import Foundation
import Testing

private let owner = UserSummary(id: "u1", nickname: "duse", channelName: "duse")
private let viewer = UserSummary(id: "u2", nickname: "시청자", channelName: "viewer")
private let ownerMember = Member(id: "u1", email: "a@duse.dev", nickname: "duse", isEmailVerified: true)
private let viewerMember = Member(id: "u2", email: "b@duse.dev", nickname: "시청자", isEmailVerified: true)

private func video(_ status: VideoStatus, title: String = "첫 영상") -> Video {
    Video(
        id: "v1", title: title, status: status, owner: owner, createdAt: .now,
        playbackURL: status == .published ? URL(string: "https://live.duse.dev/media/v1/master.m3u8") : nil)
}

private final class FakeVideos: VideoRepository, @unchecked Sendable {
    var videos: [Result<Video, RepositoryError>] = []
    var editResult: Result<Video, RepositoryError> = .failure(.unreachable)
    var deleteResult: Result<Void, RepositoryError> = .success(())
    var qualityList: [VideoQuality] = [VideoQuality(width: 1920, height: 1080, bandwidth: 5), VideoQuality(width: 1280, height: 720, bandwidth: 2)]
    private(set) var calls: [String] = []

    func fetchPage(_ page: Int) async throws(RepositoryError) -> VideoPage {
        calls.append("page \(page)")
        return VideoPage(items: [], page: page, totalPages: 3)
    }
    /// 차례로 줄 내 동영상 목록. 마지막 것은 계속 준다
    var mine: [Result<[Video], RepositoryError>] = [.success([])]
    func fetchMine(page: Int) async throws(RepositoryError) -> VideoPage {
        calls.append("mine")
        let items = try (mine.count > 1 ? mine.removeFirst() : mine[0]).get()
        return VideoPage(items: items, page: 0, totalPages: 1)
    }
    func fetchVideo(id: String) async throws(RepositoryError) -> Video {
        calls.append("video")
        return try (videos.count > 1 ? videos.removeFirst() : videos[0]).get()
    }
    func edit(id: String, title: String, description: String) async throws(RepositoryError) -> Video {
        calls.append("edit \(title)|\(description)")
        return try editResult.get()
    }
    func delete(id: String) async throws(RepositoryError) { calls.append("delete"); try deleteResult.get() }
    func qualities(of playbackURL: URL) async throws(RepositoryError) -> [VideoQuality] {
        calls.append("qualities")
        return qualityList
    }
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
@Suite struct VideoListControllerTests {
    @Test func movesBetweenPages() async {
        let videos = FakeVideos()
        let list = VideoListController(repository: videos)

        await list.load(page: 1)
        await list.load()

        #expect(videos.calls == ["page 1", "page 1"])
        #expect(list.page == 1)
    }
}

@MainActor
@Suite struct MyVideosControllerTests {
    @Test func keepsReadingWhileAVideoIsBeingConvertedAndStopsWhenDone() async {
        let repository = FakeVideos()
        repository.mine = [.success([video(.processing)]), .success([video(.processing)]), .success([video(.published)])]
        let controller = MyVideosController(repository: repository)

        await controller.watch(every: .milliseconds(1))

        #expect(repository.calls.filter { $0 == "mine" }.count == 3)
        #expect(controller.videos.map(\.status) == [.published])
    }

    @Test func showsFailedVideosWithoutPolling() async {
        let repository = FakeVideos()
        repository.mine = [.success([video(.failed)])]
        let controller = MyVideosController(repository: repository)

        await controller.watch(every: .milliseconds(1))

        #expect(repository.calls == ["mine"])
        #expect(controller.videos.first?.status == .failed)
    }

    @Test func keepsTheListWhenARefreshFails() async {
        let repository = FakeVideos()
        repository.mine = [.success([video(.processing)]), .failure(.unreachable)]
        let controller = MyVideosController(repository: repository)
        await controller.load()
        await controller.load()
        #expect(controller.videos.count == 1)

        let empty = FakeVideos()
        empty.mine = [.failure(.unreachable)]
        let failing = MyVideosController(repository: empty)
        await failing.load()
        if case .failed = failing.phase {} else { Issue.record("실패를 보여야 한다") }
    }
}

@MainActor
@Suite struct VideoDetailControllerTests {
    @Test func readsQualitiesOnceTheVideoIsPublished() async {
        let videos = FakeVideos()
        videos.videos = [.success(video(.processing)), .success(video(.published))]
        let detail = VideoDetailController(videoID: "v1", repository: videos, session: session(nil))

        await detail.load()
        #expect(detail.qualities.isEmpty)

        await detail.waitWhileProcessing(every: .milliseconds(1))

        #expect(detail.video?.status == .published)
        #expect(detail.qualities.map(\.label) == ["1080p", "720p"])
        #expect(videos.calls == ["video", "video", "qualities"])
    }

    @Test func saysWhenTheVideoIsGone() async {
        let videos = FakeVideos()
        videos.videos = [.failure(.server(status: 404, message: nil))]
        let detail = VideoDetailController(videoID: "v1", repository: videos, session: session(nil))

        await detail.load()

        #expect(detail.phase == .failed("동영상을 찾을 수 없습니다."))
    }

    @Test func onlyTheOwnerCanEditAndTheTitleIsRequired() async {
        let videos = FakeVideos()
        videos.videos = [.success(video(.published))]
        videos.editResult = .success(video(.published, title: "고친 제목"))

        let asViewer = VideoDetailController(videoID: "v1", repository: videos, session: session(viewerMember))
        await asViewer.load()
        #expect(!asViewer.isOwner)

        let detail = VideoDetailController(videoID: "v1", repository: videos, session: session(ownerMember))
        await detail.load()
        #expect(detail.isOwner)

        detail.startEditing()
        detail.draftTitle = "   "
        #expect(detail.titleError == "제목을 입력해 주세요.")
        #expect(!detail.canSave)

        detail.draftTitle = " 고친 제목 "
        detail.draftDescription = "설명 "
        await detail.save()

        #expect(videos.calls.last == "edit 고친 제목|설명")
        #expect(detail.video?.title == "고친 제목")
        #expect(!detail.isEditing)
    }

    @Test func showsWhyADeleteFailed() async {
        let videos = FakeVideos()
        videos.videos = [.success(video(.published))]
        videos.deleteResult = .failure(.server(status: 403, message: "본인의 동영상만 삭제할 수 있습니다."))
        let detail = VideoDetailController(videoID: "v1", repository: videos, session: session(ownerMember))
        await detail.load()

        await detail.delete()

        #expect(!detail.isDeleted)
        #expect(detail.deleteError == "본인의 동영상만 삭제할 수 있습니다.")
    }
}

private final class FakeComments: CommentRepository, @unchecked Sendable {
    var pages: [String?: CommentPage] = [:]
    var hidden: Set<String> = []
    var writeResult: Result<Domain.Comment, RepositoryError> = .failure(.unreachable)
    private(set) var calls: [String] = []

    func fetchVideoComments(videoID: String, before: String?) async throws(RepositoryError) -> CommentPage {
        calls.append("page \(before ?? "first")")
        return pages[before] ?? CommentPage(items: [], nextCursor: nil, totalCount: 0)
    }
    func fetchBroadcastComments(broadcastID: String) async throws(RepositoryError) -> [Domain.Comment] { [] }
    func fetchHiddenVideoComments(videoID: String) async throws(RepositoryError) -> Set<String> { hidden }
    func write(_ body: String, on target: CommentTarget) async throws(RepositoryError) -> Domain.Comment {
        calls.append("write \(body)")
        return try writeResult.get()
    }
    func edit(commentID: String, body: String) async throws(RepositoryError) -> Domain.Comment {
        calls.append("edit \(commentID) \(body)")
        return Domain.Comment(id: commentID, body: body, author: viewer, createdAt: .now, updatedAt: .now)
    }
    func delete(commentID: String) async throws(RepositoryError) { calls.append("delete \(commentID)") }
}

private func comment(_ id: String, by author: UserSummary = viewer) -> Domain.Comment {
    Domain.Comment(id: id, body: "댓글 \(id)", author: author, createdAt: .now)
}

@MainActor
@Suite struct VideoCommentsControllerTests {
    private func loaded(_ repository: FakeComments, as member: Member?) async -> VideoCommentsController {
        repository.pages = [
            nil: CommentPage(items: [comment("c3"), comment("c2")], nextCursor: "c2", totalCount: 3),
            "c2": CommentPage(items: [comment("c2"), comment("c1", by: owner)], nextCursor: nil, totalCount: 3),
        ]
        let controller = VideoCommentsController(videoID: "v1", repository: repository, session: session(member))
        await controller.load()
        return controller
    }

    @Test func loadsMoreWithoutDuplicates() async {
        let controller = await loaded(FakeComments(), as: nil)
        #expect(controller.hasMore)

        await controller.loadMore()

        #expect(controller.comments?.map(\.id) == ["c3", "c2", "c1"])
        #expect(!controller.hasMore)
    }

    @Test func dropsCommentsAnAdminHid() async {
        let repository = FakeComments()
        let controller = await loaded(repository, as: nil)
        repository.hidden = ["c3", "unknown"]

        await controller.removeHiddenComments()

        #expect(controller.comments?.map(\.id) == ["c2"])
        #expect(controller.totalCount == 2)
    }

    @Test func blockingAnAuthorDropsTheirCommentsAndTheCount() async {
        let controller = await loaded(FakeComments(), as: viewerMember)
        await controller.loadMore()
        #expect(controller.totalCount == 3)

        controller.hideComments(by: viewer.id)

        #expect(controller.comments?.map(\.id) == ["c1"])
        #expect(controller.totalCount == 1)
    }

    @Test func onlyVerifiedMembersCanWrite() async {
        #expect(await loaded(FakeComments(), as: nil).writePermission == .signedOut)
        let unverified = Member(id: "u3", email: "c@duse.dev", nickname: "새회원", isEmailVerified: false)
        #expect(await loaded(FakeComments(), as: unverified).writePermission == .needsVerification)
        #expect(await loaded(FakeComments(), as: viewerMember).writePermission == .allowed)
    }

    @Test func putsANewCommentOnTop() async {
        let repository = FakeComments()
        repository.writeResult = .success(comment("c4"))
        let controller = await loaded(repository, as: viewerMember)

        controller.draft = "  "
        #expect(!controller.canPost)
        controller.draft = String(repeating: "가", count: CommentRules.maxLength + 1)
        #expect(!controller.canPost)

        controller.draft = " 새 댓글 "
        await controller.post()

        #expect(repository.calls.last == "write 새 댓글")
        #expect(controller.comments?.first?.id == "c4")
        #expect(controller.totalCount == 4)
        #expect(controller.draft.isEmpty)
    }

    @Test func editsAndDeletesOwnComments() async {
        let repository = FakeComments()
        let controller = await loaded(repository, as: viewerMember)
        let mine = comment("c3")
        #expect(controller.isMine(mine))
        #expect(!controller.isMine(comment("c1", by: owner)))

        controller.startEditing(mine)
        controller.editDraft = "고친 댓글"
        await controller.saveEdit()
        #expect(controller.comments?.first?.body == "고친 댓글")
        #expect(controller.editingID == nil)

        await controller.delete(mine)
        #expect(controller.comments?.map(\.id) == ["c2"])
        #expect(controller.totalCount == 2)
    }
}

@Suite struct TimeTextTests {
    @Test func formatsDurationsLikeTheOtherApps() {
        #expect(TimeText.duration(156.27) == "2:36")
        #expect(TimeText.duration(3723) == "1:02:03")
        #expect(TimeText.duration(-1) == "0:00")
    }

    @Test func formatsRecentTimes() {
        let now = Date(timeIntervalSince1970: 1_000_000)
        #expect(TimeText.relative(now.addingTimeInterval(-30), now: now) == "방금 전")
        #expect(TimeText.relative(now.addingTimeInterval(-5 * 60), now: now) == "5분 전")
        #expect(TimeText.relative(now.addingTimeInterval(-3 * 3600), now: now) == "3시간 전")
    }
}
