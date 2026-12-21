import Domain
import Foundation
import Observation

/// Channel 화면: 이름, @닉네임, 팔로워, 가입일, 지금 방송, 동영상(페이지).
/// Owner는 이름을 바꾸고, 다른 회원은 팔로우·차단하고, 차단했으면 차단 해제만 한다 (지금 앱 pages/channel.rs와 같다)
@MainActor
@Observable
public final class ChannelController {
    public enum Phase: Equatable {
        case loading
        case loaded(Channel)
        case failed(String)
    }

    public let nickname: String
    public private(set) var phase: Phase = .loading
    public private(set) var isBusy = false
    public private(set) var actionError: String?
    public var isRenaming = false
    public var draftName = ""

    @ObservationIgnored private let channels: any ChannelRepository
    @ObservationIgnored private let moderation: any ModerationRepository
    @ObservationIgnored private let session: SessionController

    public init(
        nickname: String, channels: any ChannelRepository, moderation: any ModerationRepository,
        session: SessionController
    ) {
        self.nickname = nickname
        self.channels = channels
        self.moderation = moderation
        self.session = session
    }

    public var channel: Channel? {
        if case .loaded(let channel) = phase { channel } else { nil }
    }

    public var isOwner: Bool {
        channel.map { $0.owner.id == session.member?.id } ?? false
    }

    public var isSignedIn: Bool { session.member != nil }

    public func load(page: Int? = nil) async {
        let page = page ?? channel?.videos.page ?? 0
        do {
            phase = .loaded(try await channels.fetchChannel(nickname: nickname, page: page))
        } catch .server(status: 404, _) {
            phase = .failed("채널을 찾을 수 없습니다.")
        } catch {
            if channel == nil { phase = .failed(session.message(for: error)) } else { actionError = session.message(for: error) }
        }
    }

    public func toggleFollow() async {
        guard var channel, isSignedIn, !isOwner else { return }
        await run { () async throws(RepositoryError) in
            let state = try await self.channels.setFollowing(nickname: self.nickname, !channel.following)
            channel.following = state.following
            channel.followerCount = state.followerCount
            self.phase = .loaded(channel)
        }
    }

    public func startRenaming() {
        draftName = channel?.owner.channelName ?? ""
        actionError = nil
        isRenaming = true
    }

    public var nameError: String? {
        let name = draftName.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty { return "채널 이름을 입력해 주세요." }
        return name.count > ChannelRules.nameMaxLength ? "채널 이름은 \(ChannelRules.nameMaxLength)자까지 쓸 수 있습니다." : nil
    }

    public func rename() async {
        guard var channel, isOwner, nameError == nil else { return }
        let name = draftName.trimmingCharacters(in: .whitespacesAndNewlines)
        await run { () async throws(RepositoryError) in
            channel.owner = try await self.channels.renameMyChannel(name)
            self.phase = .loaded(channel)
            self.isRenaming = false
        }
    }

    /// 차단하면 이 회원의 방송과 동영상이 보이지 않는다. 팔로우도 끊긴다. 다시 읽어 그 상태를 보인다
    public func block() async {
        guard let channel, isSignedIn, !isOwner else { return }
        await run { () async throws(RepositoryError) in
            try await self.moderation.block(userID: channel.owner.id)
            self.session.blocksChanged()
            await self.load()
        }
    }

    public func unblock() async {
        guard let channel else { return }
        await run { () async throws(RepositoryError) in
            try await self.moderation.unblock(userID: channel.owner.id)
            self.session.blocksChanged()
            await self.load()
        }
    }

    private func run(_ work: @escaping () async throws(RepositoryError) -> Void) async {
        isBusy = true
        actionError = nil
        defer { isBusy = false }
        do {
            try await work()
        } catch {
            actionError = session.message(for: error)
        }
    }
}

/// 신고 화면: 사유 고르기, 자세한 내용(선택), 보내기. 같은 대상을 다시 신고하면 "이미 신고했습니다."
@MainActor
@Observable
public final class ReportController {
    public let target: ReportTarget
    public var reason: ReportReason?
    public var detail = ""
    public private(set) var isSending = false
    public private(set) var error: String?
    /// 보낸 뒤의 문구. 있으면 화면이 닫기만 보인다
    public private(set) var doneMessage: String?

    @ObservationIgnored private let moderation: any ModerationRepository
    @ObservationIgnored private let session: SessionController

    public init(target: ReportTarget, moderation: any ModerationRepository, session: SessionController) {
        self.target = target
        self.moderation = moderation
        self.session = session
    }

    public var detailError: String? {
        detail.count > ReportRules.detailMaxLength ? "자세한 내용은 \(ReportRules.detailMaxLength)자까지 쓸 수 있습니다." : nil
    }

    public var canSend: Bool { reason != nil && detailError == nil && !isSending && doneMessage == nil }

    public func send() async {
        guard canSend, let reason else { return }
        isSending = true
        error = nil
        defer { isSending = false }
        do {
            switch try await moderation.report(
                target, reason: reason, detail: detail.trimmingCharacters(in: .whitespacesAndNewlines))
            {
            case .filed: doneMessage = "신고했습니다. 운영자가 확인할게요."
            case .alreadyReported: doneMessage = "이미 신고했습니다."
            }
        } catch {
            self.error = session.message(for: error)
        }
    }
}

/// 다른 회원 차단. 화면은 한 번 더 묻고 부른다. 성공하면 그 회원의 콘텐츠를 화면에서 바로 뺀다
@MainActor
@Observable
public final class BlockController {
    public private(set) var isBlocking = false
    public private(set) var error: String?

    @ObservationIgnored private let moderation: any ModerationRepository
    @ObservationIgnored private let session: SessionController

    public init(moderation: any ModerationRepository, session: SessionController) {
        self.moderation = moderation
        self.session = session
    }

    /// 로그인했고 내가 아닌 회원이면 신고·차단을 보인다
    public func canModerate(_ owner: UserSummary) -> Bool {
        guard let me = session.member else { return false }
        return me.id != owner.id
    }

    public static func confirmation(for user: UserSummary) -> String {
        "\(user.nickname)님을 차단할까요? 이 회원의 방송·동영상·댓글이 보이지 않고, 이 회원은 내 방송과 동영상에 댓글을 쓸 수 없습니다. 내 정보에서 언제든 풀 수 있습니다."
    }

    /// 성공하면 true
    public func block(_ user: UserSummary) async -> Bool {
        isBlocking = true
        error = nil
        defer { isBlocking = false }
        do {
            try await moderation.block(userID: user.id)
            session.blocksChanged()
            return true
        } catch {
            self.error = session.message(for: error)
            return false
        }
    }
}

/// 내 정보의 차단한 회원 목록과 차단 해제
@MainActor
@Observable
public final class BlockedUsersController {
    public enum Phase: Equatable {
        case loading
        case loaded([BlockedUser])
        case failed(String)
    }

    public private(set) var phase: Phase = .loading
    public private(set) var unblockingID: String?
    public private(set) var error: String?

    @ObservationIgnored private let moderation: any ModerationRepository
    @ObservationIgnored private let session: SessionController

    public init(moderation: any ModerationRepository, session: SessionController) {
        self.moderation = moderation
        self.session = session
    }

    public func load() async {
        do {
            phase = .loaded(try await moderation.fetchBlocks())
        } catch {
            phase = .failed(session.message(for: error))
        }
    }

    public func unblock(_ user: UserSummary) async {
        guard case .loaded(let list) = phase else { return }
        unblockingID = user.id
        error = nil
        defer { unblockingID = nil }
        do {
            try await moderation.unblock(userID: user.id)
            session.blocksChanged()
            phase = .loaded(list.filter { $0.user.id != user.id })
        } catch {
            self.error = session.message(for: error)
        }
    }
}

/// 내 정보의 팔로우한 채널 목록과 팔로우 취소
@MainActor
@Observable
public final class FollowedChannelsController {
    public enum Phase: Equatable {
        case loading
        case loaded([FollowedChannel])
        case failed(String)
    }

    public private(set) var phase: Phase = .loading
    public private(set) var unfollowingID: String?
    public private(set) var error: String?

    @ObservationIgnored private let channels: any ChannelRepository
    @ObservationIgnored private let session: SessionController

    public init(channels: any ChannelRepository, session: SessionController) {
        self.channels = channels
        self.session = session
    }

    public func load() async {
        do {
            phase = .loaded(try await channels.fetchFollows())
        } catch {
            phase = .failed(session.message(for: error))
        }
    }

    public func unfollow(_ channel: UserSummary) async {
        guard case .loaded(let list) = phase else { return }
        unfollowingID = channel.id
        error = nil
        defer { unfollowingID = nil }
        do {
            _ = try await channels.setFollowing(nickname: channel.nickname, false)
            phase = .loaded(list.filter { $0.channel.id != channel.id })
        } catch {
            self.error = session.message(for: error)
        }
    }
}
