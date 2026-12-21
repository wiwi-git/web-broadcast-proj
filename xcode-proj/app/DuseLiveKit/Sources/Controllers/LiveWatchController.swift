import Domain
import Foundation
import Observation

/// 라이브 시청 화면. 주소는 계정마다 하나(/live/@닉네임)이고, 그 계정이 지금 하는 방송을 몇 초마다 다시 읽어
/// 방송 중이면 WHEP로 재생한다 (ADR-0006). 방송하지 않을 때는 오프라인이고, 방송을 켜면 같은 화면에서 재생된다.
/// Owner에게는 제목 변경·종료·삭제를 준다
@MainActor
@Observable
public final class LiveWatchController {
    public enum Phase: Equatable {
        case loading
        case loaded(ChannelLive)
        case failed(String)
    }

    /// 방송 id로 열었으면 처음 읽을 때 그 방송의 계정으로 바뀐다
    public private(set) var target: LiveTarget
    public private(set) var phase: Phase = .loading
    /// 다시 읽다 실패했다. 보던 화면은 그대로 두고 알리기만 한다
    public private(set) var refreshError: String?
    /// nil이면 재생하지 않는 중(준비 중, 오프라인)
    public private(set) var playback: LivePlaybackState?

    public var isRenaming = false
    public var draftTitle = ""
    public private(set) var isBusy = false
    public private(set) var ownerError: String?
    /// 지웠다. 화면은 목록으로 돌아간다
    public private(set) var isDeleted = false

    @ObservationIgnored private let repository: any BroadcastRepository
    @ObservationIgnored private let player: any LivePlayer
    @ObservationIgnored private let session: SessionController
    /// 지금 재생 중인 주소. 같은 주소로 다시 붙지 않게 한다
    @ObservationIgnored private var playingURL: URL?

    public init(target: LiveTarget, repository: any BroadcastRepository, player: any LivePlayer, session: SessionController) {
        self.target = target
        self.repository = repository
        self.player = player
        self.session = session
        player.onStateChange = { [weak self] state in
            if self?.playingURL != nil { self?.playback = state }
        }
    }

    public var live: ChannelLive? {
        if case .loaded(let live) = phase { live } else { nil }
    }

    /// 지금 방송(준비 중이거나 방송 중). nil이면 오프라인
    public var broadcast: Broadcast? { live?.broadcast }

    public var isOwner: Bool {
        guard let owner = live?.owner, let member = session.member else { return false }
        return owner.id == member.id
    }

    // MARK: 읽기와 재생

    public func load() async {
        do {
            if case .broadcast(let id) = target {
                target = .channel(nickname: try await repository.fetchBroadcast(id: id).owner.nickname)
            }
            guard case .channel(let nickname) = target else { return }
            apply(try await repository.fetchChannelLive(nickname: nickname))
            refreshError = nil
        } catch .server(status: 404, _) {
            stopPlaying()
            if case .broadcast = target {
                phase = .failed("방송을 찾을 수 없습니다.")
            } else {
                phase = .failed("채널을 찾을 수 없습니다.")
            }
        } catch {
            if live == nil {
                phase = .failed(ErrorMessage.text(for: error))
            } else {
                refreshError = ErrorMessage.text(for: error)
            }
        }
    }

    /// 화면이 열려 있는 동안 몇 초마다 다시 읽는다. 오프라인이어도 계속 읽어 방송을 켜면 바로 재생한다
    /// (web/src/live/useChannelLive.ts와 같다). 방송 중이면 heartbeatInterval마다 시청 인원 하트비트도 보낸다
    /// (Owner 본인은 세지 않는다, web/src/live/useViewerHeartbeat.ts)
    public func watch(every interval: Duration = .seconds(3), heartbeatInterval: Duration = .seconds(20)) async {
        let clock = ContinuousClock()
        var lastHeartbeat: (broadcast: String, at: ContinuousClock.Instant)?
        await load()
        while !Task.isCancelled, live != nil {
            if let broadcast, broadcast.status == .live, !isOwner,
               lastHeartbeat.map({ $0.broadcast != broadcast.id || clock.now - $0.at >= heartbeatInterval }) ?? true
            {
                lastHeartbeat = (broadcast.id, clock.now)
                // 실패해도 시청에는 영향이 없다
                try? await repository.sendViewerHeartbeat(id: broadcast.id, viewerID: ViewerIdentity.current)
            }
            try? await Task.sleep(for: interval)
            if Task.isCancelled { break }
            await load()
        }
    }

    /// 화면을 떠날 때 부른다
    public func leave() {
        stopPlaying()
    }

    private func apply(_ live: ChannelLive) {
        phase = .loaded(live)
        if let broadcast = live.broadcast, broadcast.status == .live, let url = broadcast.webRTCURL {
            guard url != playingURL else { return }
            playingURL = url
            playback = .connecting
            player.play(url)
        } else {
            stopPlaying()
        }
    }

    private func stopPlaying() {
        guard playingURL != nil else { return }
        playingURL = nil
        playback = nil
        player.stop()
    }

    // MARK: Owner

    public func startRenaming() {
        draftTitle = broadcast?.title ?? ""
        ownerError = nil
        isRenaming = true
    }

    public var titleError: String? {
        let title = draftTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        if title.isEmpty { return "제목을 입력해 주세요." }
        if title.count > BroadcastRules.titleMaxLength { return "제목은 \(BroadcastRules.titleMaxLength)자까지 쓸 수 있습니다." }
        return nil
    }

    public var canRename: Bool { !isBusy && titleError == nil }

    public func rename() async {
        guard canRename else { return }
        await run { () async throws(RepositoryError) in
            guard let live = self.live, let id = live.broadcast?.id else { return }
            let saved = try await self.repository.rename(
                id: id, title: self.draftTitle.trimmingCharacters(in: .whitespacesAndNewlines))
            self.phase = .loaded(live.replacing(broadcast: saved))
            self.isRenaming = false
        }
    }

    public func end() async {
        await run { () async throws(RepositoryError) in
            guard let id = self.broadcast?.id else { return }
            try await self.repository.end(id: id)
            await self.load()
        }
    }

    public func delete() async {
        await run { () async throws(RepositoryError) in
            guard let id = self.broadcast?.id else { return }
            try await self.repository.delete(id: id)
            self.stopPlaying()
            self.isDeleted = true
        }
    }

    private func run(_ work: () async throws(RepositoryError) -> Void) async {
        isBusy = true
        ownerError = nil
        defer { isBusy = false }
        do {
            try await work()
        } catch {
            ownerError = session.message(for: error)
        }
    }
}

/// 라이브 댓글: 최근 100개를 오래된 순으로 보여 주고, 방송 중에는 몇 초마다 다시 읽는다
@MainActor
@Observable
public final class LiveCommentsController {
    public let broadcastID: String
    public private(set) var comments: [Comment]?
    public private(set) var loadError: String?
    public var draft = ""
    public private(set) var isPosting = false
    public private(set) var postError: String?

    @ObservationIgnored private let repository: any CommentRepository
    @ObservationIgnored private let session: SessionController

    public init(broadcastID: String, repository: any CommentRepository, session: SessionController) {
        self.broadcastID = broadcastID
        self.repository = repository
        self.session = session
    }

    public var writePermission: WritePermission { session.writePermission }

    public func load() async {
        do {
            comments = try await repository.fetchBroadcastComments(broadcastID: broadcastID)
            loadError = nil
        } catch {
            // 다시 읽기에 실패해도 보던 댓글은 그대로 둔다
            loadError = ErrorMessage.text(for: error)
        }
    }

    /// 방송이 끝나면 마지막으로 한 번 읽고 멈춘다. 화면은 active가 바뀔 때 이 Task를 다시 만든다
    public func watch(active: Bool, every interval: Duration = .seconds(3)) async {
        await load()
        while active, !Task.isCancelled {
            try? await Task.sleep(for: interval)
            if Task.isCancelled { return }
            await load()
        }
    }

    public var canPost: Bool {
        let body = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        return !isPosting && writePermission == .allowed && !body.isEmpty && body.count <= CommentRules.maxLength
    }

    /// 차단한 회원의 댓글을 바로 뺀다
    public func hideComments(by authorID: String) {
        comments?.removeAll { $0.author.id == authorID }
    }

    public func post() async {
        guard canPost else { return }
        isPosting = true
        postError = nil
        defer { isPosting = false }
        do {
            let comment = try await repository.write(
                draft.trimmingCharacters(in: .whitespacesAndNewlines), on: .broadcast(id: broadcastID))
            // 다음 주기를 기다리지 않고 바로 붙인다. 다음에 읽으면 서버 목록으로 바뀐다
            if comments?.contains(where: { $0.id == comment.id }) != true {
                comments = (comments ?? []) + [comment]
            }
            draft = ""
        } catch {
            postError = session.message(for: error)
        }
    }
}

extension TimeText {
    /// 방송 시작부터 지금까지 ("12:34", "1:02:03")
    public static func elapsed(since start: Date, now: Date = .now) -> String {
        duration(now.timeIntervalSince(start))
    }
}
