import Domain
import Foundation
import Observation

/// 동영상 탭의 목록. 한 쪽씩 넘긴다
@MainActor
@Observable
public final class VideoListController {
    public enum Phase: Equatable {
        case loading
        case loaded(VideoPage)
        case failed(String)
    }

    public private(set) var phase: Phase = .loading
    @ObservationIgnored private let repository: any VideoRepository

    public init(repository: any VideoRepository) {
        self.repository = repository
    }

    public var page: Int {
        if case .loaded(let result) = phase { result.page } else { 0 }
    }

    /// 당겨서 새로 고칠 때는 지금 쪽을 다시 읽는다. 실패해도 보던 목록은 그대로 둔다
    public func load(page: Int? = nil) async {
        let target = page ?? self.page
        let hadPage = if case .loaded = phase { true } else { false }
        if !hadPage { phase = .loading }
        do {
            phase = .loaded(try await repository.fetchPage(target))
        } catch {
            if !hadPage { phase = .failed(ErrorMessage.text(for: error)) }
        }
    }
}

/// 내 정보 → 내 동영상. 변환 중·실패한 것까지 보여 주고, 변환 중인 것이 있으면 몇 초마다 다시 읽는다
@MainActor
@Observable
public final class MyVideosController {
    public enum Phase: Equatable {
        case loading
        case loaded([Video])
        case failed(String)
    }

    public private(set) var phase: Phase = .loading
    @ObservationIgnored private let repository: any VideoRepository

    public init(repository: any VideoRepository) {
        self.repository = repository
    }

    public var videos: [Video] {
        if case .loaded(let videos) = phase { videos } else { [] }
    }

    /// 첫 쪽(최신 것)만 읽는다. 실패해도 보던 목록은 그대로 둔다
    public func load() async {
        do {
            phase = .loaded(try await repository.fetchMine(page: 0).items)
        } catch {
            if case .loaded = phase { return }
            phase = .failed(ErrorMessage.text(for: error))
        }
    }

    /// 화면이 열려 있는 동안, 변환 중인 동영상이 있으면 끝날 때까지 다시 읽는다
    public func watch(every interval: Duration = .seconds(3)) async {
        await load()
        while !Task.isCancelled, videos.contains(where: { $0.status == .processing }) {
            try? await Task.sleep(for: interval)
            if Task.isCancelled { break }
            await load()
        }
    }
}

/// 동영상 상세: 재생할 주소와 화질, 올린 사람의 수정·삭제
@MainActor
@Observable
public final class VideoDetailController {
    public enum Phase: Equatable {
        case loading
        case loaded(Video)
        case failed(String)
    }

    public let videoID: String
    public private(set) var phase: Phase = .loading

    /// 화질이 둘 이상일 때만 채운다. 높은 것부터
    public private(set) var qualities: [VideoQuality] = []
    /// nil이면 자동(네트워크에 맞춰 AVPlayer가 고른다)
    public var selectedQuality: VideoQuality?

    public var isEditing = false
    public var draftTitle = ""
    public var draftDescription = ""
    public private(set) var isSaving = false
    public private(set) var editError: String?

    public private(set) var isDeleting = false
    public private(set) var deleteError: String?
    /// 지웠다. 화면은 목록으로 돌아간다
    public private(set) var isDeleted = false

    @ObservationIgnored private let repository: any VideoRepository
    @ObservationIgnored private let session: SessionController

    public init(videoID: String, repository: any VideoRepository, session: SessionController) {
        self.videoID = videoID
        self.repository = repository
        self.session = session
    }

    public var video: Video? {
        if case .loaded(let video) = phase { video } else { nil }
    }

    public var isOwner: Bool {
        guard let video, let member = session.member else { return false }
        return video.owner.id == member.id
    }

    public func load() async {
        do {
            let video = try await repository.fetchVideo(id: videoID)
            let firstPublished = self.video?.playbackURL == nil && video.playbackURL != nil
            phase = .loaded(video)
            if firstPublished, let url = video.playbackURL {
                // 화질 목록을 못 읽어도 자동 화질로 재생은 된다
                qualities = (try? await repository.qualities(of: url)) ?? []
            }
        } catch .server(status: 404, _) {
            phase = .failed("동영상을 찾을 수 없습니다.")
        } catch {
            if video == nil { phase = .failed(ErrorMessage.text(for: error)) }
        }
    }

    /// 처리 중인 동영상은 끝날 때까지 몇 초마다 다시 읽는다. 화면이 사라지면 Task가 취소되어 멈춘다
    public func waitWhileProcessing(every interval: Duration = .seconds(3)) async {
        while video?.status == .processing {
            try? await Task.sleep(for: interval)
            if Task.isCancelled { return }
            await load()
        }
    }

    // MARK: 수정·삭제 (올린 사람만)

    public func startEditing() {
        guard let video else { return }
        draftTitle = video.title
        draftDescription = video.description ?? ""
        editError = nil
        isEditing = true
    }

    public var titleError: String? {
        let title = draftTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        if title.isEmpty { return "제목을 입력해 주세요." }
        if title.count > VideoRules.titleMaxLength { return "제목은 \(VideoRules.titleMaxLength)자까지 쓸 수 있습니다." }
        return nil
    }

    public var descriptionError: String? {
        draftDescription.count > VideoRules.descriptionMaxLength
            ? "설명은 \(VideoRules.descriptionMaxLength)자까지 쓸 수 있습니다." : nil
    }

    public var canSave: Bool { !isSaving && titleError == nil && descriptionError == nil }

    public func save() async {
        guard canSave else { return }
        isSaving = true
        editError = nil
        defer { isSaving = false }
        do {
            let saved = try await repository.edit(
                id: videoID, title: draftTitle.trimmingCharacters(in: .whitespacesAndNewlines),
                description: draftDescription.trimmingCharacters(in: .whitespacesAndNewlines))
            phase = .loaded(saved)
            isEditing = false
        } catch {
            editError = session.message(for: error)
        }
    }

    public func delete() async {
        isDeleting = true
        deleteError = nil
        defer { isDeleting = false }
        do {
            try await repository.delete(id: videoID)
            isDeleted = true
        } catch {
            deleteError = session.message(for: error)
        }
    }
}

/// 동영상 댓글: 최신순 20개씩 더 보기, 쓰기, 내 댓글 고치기·지우기, 운영자가 숨긴 댓글 빼기
@MainActor
@Observable
public final class VideoCommentsController {
    public let videoID: String
    public private(set) var comments: [Comment]?
    public private(set) var totalCount = 0
    public private(set) var nextCursor: String?
    public private(set) var isLoadingMore = false
    public private(set) var loadError: String?

    public var draft = ""
    public private(set) var isPosting = false
    public private(set) var postError: String?

    /// 고치는 중인 댓글
    public private(set) var editingID: String?
    public var editDraft = ""
    /// 고치거나 지우는 중인 댓글
    public private(set) var busyID: String?
    public private(set) var rowError: (id: String, message: String)?

    @ObservationIgnored private let repository: any CommentRepository
    @ObservationIgnored private let session: SessionController

    public init(videoID: String, repository: any CommentRepository, session: SessionController) {
        self.videoID = videoID
        self.repository = repository
        self.session = session
    }

    // MARK: 읽기

    public func load() async {
        loadError = nil
        do {
            let page = try await repository.fetchVideoComments(videoID: videoID, before: nil)
            comments = page.items
            nextCursor = page.nextCursor
            totalCount = page.totalCount
        } catch {
            loadError = ErrorMessage.text(for: error)
        }
    }

    public var hasMore: Bool { nextCursor != nil }

    public func loadMore() async {
        guard let cursor = nextCursor, !isLoadingMore else { return }
        isLoadingMore = true
        defer { isLoadingMore = false }
        do {
            let page = try await repository.fetchVideoComments(videoID: videoID, before: cursor)
            // 그 사이 새로 쓴 댓글이 있어도 겹치지 않게 ID로 거른다
            let seen = Set((comments ?? []).map(\.id))
            comments = (comments ?? []) + page.items.filter { !seen.contains($0.id) }
            nextCursor = page.nextCursor
            totalCount = page.totalCount
        } catch {
            loadError = ErrorMessage.text(for: error)
        }
    }

    /// 운영자가 숨긴 댓글을 뺀다. 실패하면 다음 주기에 다시 한다
    public func removeHiddenComments() async {
        guard let hidden = try? await repository.fetchHiddenVideoComments(videoID: videoID), let current = comments
        else { return }
        let kept = current.filter { !hidden.contains($0.id) }
        if kept.count != current.count {
            totalCount = max(0, totalCount - (current.count - kept.count))
            comments = kept
        }
    }

    /// 화면이 열려 있는 동안 몇 초마다 숨긴 댓글을 확인한다
    public func watchHiddenComments(every interval: Duration = .seconds(3)) async {
        while !Task.isCancelled {
            try? await Task.sleep(for: interval)
            if Task.isCancelled { return }
            await removeHiddenComments()
        }
    }

    // MARK: 쓰기

    public var writePermission: WritePermission { session.writePermission }

    /// 차단한 회원의 댓글을 바로 뺀다
    /// 차단한 회원의 댓글을 뺀다. 위의 "댓글 n개"도 뺀 만큼 줄인다 (실기기 확인 12-21: 댓글은 사라졌는데 숫자는 그대로였다)
    public func hideComments(by authorID: String) {
        guard let current = comments else { return }
        let kept = current.filter { $0.author.id != authorID }
        totalCount = max(0, totalCount - (current.count - kept.count))
        comments = kept
    }

    public func isMine(_ comment: Comment) -> Bool {
        session.member?.id == comment.author.id
    }

    public static func lengthError(_ text: String) -> String? {
        text.count > CommentRules.maxLength ? "댓글은 \(CommentRules.maxLength)자까지 쓸 수 있습니다." : nil
    }

    private static func trimmed(_ text: String) -> String { text.trimmingCharacters(in: .whitespacesAndNewlines) }

    public var canPost: Bool {
        !isPosting && writePermission == .allowed && !Self.trimmed(draft).isEmpty && Self.lengthError(draft) == nil
    }

    public func post() async {
        guard canPost else { return }
        isPosting = true
        postError = nil
        defer { isPosting = false }
        do {
            let comment = try await repository.write(Self.trimmed(draft), on: .video(id: videoID))
            comments = [comment] + (comments ?? [])
            totalCount += 1
            draft = ""
        } catch {
            postError = session.message(for: error)
        }
    }

    // MARK: 내 댓글 고치기·지우기

    public func startEditing(_ comment: Comment) {
        editingID = comment.id
        editDraft = comment.body
        rowError = nil
    }

    public func cancelEditing() {
        editingID = nil
    }

    public var canSaveEdit: Bool {
        busyID == nil && !Self.trimmed(editDraft).isEmpty && Self.lengthError(editDraft) == nil
    }

    public func saveEdit() async {
        guard let id = editingID, canSaveEdit else { return }
        busyID = id
        rowError = nil
        defer { busyID = nil }
        do {
            let saved = try await repository.edit(commentID: id, body: Self.trimmed(editDraft))
            comments = comments?.map { $0.id == id ? saved : $0 }
            editingID = nil
        } catch {
            rowError = (id, session.message(for: error))
        }
    }

    public func delete(_ comment: Comment) async {
        busyID = comment.id
        rowError = nil
        defer { busyID = nil }
        do {
            try await repository.delete(commentID: comment.id)
            comments = comments?.filter { $0.id != comment.id }
            totalCount = max(0, totalCount - 1)
        } catch {
            rowError = (comment.id, session.message(for: error))
        }
    }
}

/// 화면에 보이는 시간 글자. Dioxus 앱(app/src/time.rs)과 같은 모양이다
public enum TimeText {
    /// 156.27초 → "2:36", 1시간이 넘으면 "1:02:03"
    public static func duration(_ seconds: TimeInterval) -> String {
        let total = Int(max(0, seconds))
        let (h, m, s) = (total / 3600, total % 3600 / 60, total % 60)
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }

    /// "방금 전", "5분 전", "3시간 전", 하루가 넘으면 날짜
    public static func relative(_ date: Date, now: Date = .now) -> String {
        let minutes = Int(now.timeIntervalSince(date) / 60)
        switch minutes {
        case ..<1: return "방금 전"
        case 1..<60: return "\(minutes)분 전"
        case 60..<1440: return "\(minutes / 60)시간 전"
        default: return date.formatted(date: .abbreviated, time: .shortened)
        }
    }
}
