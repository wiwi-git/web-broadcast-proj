import Domain
import Foundation
import Observation

/// 앱 전체의 로그인 상태. 앱이 하나 만들어 화면들에 넘긴다.
/// 화면별 Controller(로그인, 가입, 내 계정)는 일이 끝나면 이 상태를 바꾼다
@MainActor
@Observable
public final class SessionController {
    public enum State: Equatable {
        /// 앱을 켜고 서버에 처음 묻는 중
        case checking
        case signedOut
        case signedIn(Member)
    }

    public private(set) var state: State = .checking
    /// 차단하거나 풀 때마다 1씩 오른다. 동영상 목록·채널처럼 한 번 읽어 두는 화면이 보고 다시 읽는다
    /// (실기기 확인 12-21: 차단해도, 풀어도 동영상 목록이 당겨서 새로고침하기 전까지 그대로였다)
    public private(set) var blocksVersion = 0

    public func blocksChanged() {
        blocksVersion += 1
    }

    @ObservationIgnored let repository: any AuthRepository
    /// 로그아웃하기 전에 할 일 (알림 등록 지우기, PushController가 정한다)
    @ObservationIgnored public var beforeLogOut: (@MainActor () async -> Void)?

    public init(repository: any AuthRepository) {
        self.repository = repository
    }

    public var member: Member? {
        if case .signedIn(let member) = state { member } else { nil }
    }

    /// 앱을 켤 때와, 브라우저에서 이메일을 인증하고 돌아왔을 때 부른다.
    /// 처음 확인에 실패하면(서버 꺼짐 등) 로그아웃 상태로 둔다. 이미 아는 상태가 있으면 그대로 둔다
    public func refresh() async {
        do {
            let member = try await repository.currentMember()
            state = member.map(State.signedIn) ?? .signedOut
        } catch {
            if state == .checking { state = .signedOut }
        }
    }

    public func signedIn(as member: Member) {
        state = .signedIn(member)
    }

    /// 서버 세션이 끝났을 때(30분 동안 요청이 없으면 끝난다, 다른 화면이 401을 받음)와 탈퇴 뒤에 부른다
    public func signedOut() {
        state = .signedOut
    }

    /// 댓글 쓰기·방송하기·업로드를 할 수 있는가. 로그인하고 이메일을 인증해야 한다
    public var writePermission: WritePermission {
        guard let member else { return .signedOut }
        return member.isEmailVerified ? .allowed : .needsVerification
    }

    /// 로그인한 회원이 한 일이 실패했을 때의 문구. 401이면 세션이 끝난 것이라 로그아웃 상태로 바꾼다
    public func message(for error: RepositoryError) -> String {
        if error == .unauthorized {
            state = .signedOut
            return "로그인이 끝났습니다. 다시 로그인해 주세요."
        }
        return ErrorMessage.text(for: error)
    }

    /// 서버가 실패해도 이 기기에서는 로그아웃한다
    public func logOut() async {
        await beforeLogOut?()
        try? await repository.logOut()
        state = .signedOut
    }
}

public enum WritePermission: Equatable, Sendable {
    case signedOut
    case needsVerification
    case allowed
}
