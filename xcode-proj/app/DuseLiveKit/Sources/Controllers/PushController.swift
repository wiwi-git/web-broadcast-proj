import Domain
import Foundation
import Observation

/// iOS 알림 권한
public enum PushPermission: Equatable, Sendable {
    /// 아직 묻지 않았다
    case notAsked
    /// 거절했거나 iOS 설정에서 껐다
    case denied
    case allowed
}

/// UserNotifications·UIApplication. 앱이 구현한다
@MainActor
public protocol PushSystem: AnyObject {
    func permission() async -> PushPermission
    /// 권한을 묻는다. 허용하면 true
    func requestPermission() async -> Bool
    /// APNs에 기기 토큰을 달라고 한다. 토큰은 앱 델리게이트로 와서 `tokenReceived`로 들어온다
    func registerForRemoteNotifications()
    func openSettings()
}

/// 방송 시작 알림. 지금 앱(app/src/push.rs)과 같다.
/// 1. 처음 팔로우할 때 권한을 묻는다. 이미 허용했으면 앱을 켤 때마다 기기 토큰을 다시 받는다.
/// 2. 로그인한 회원으로 토큰을 서버에 등록한다. 회원이나 토큰이 바뀌면 다시 등록한다.
/// 3. 로그아웃하기 전에 등록을 지운다. 이 기기로 앞 회원의 알림이 오지 않게 한다.
/// 내 정보의 "알림"에서 끄면 등록을 지우고, 다시 켤 때까지 등록하지 않는다(UserDefaults, 지금 앱과 같은 키라 업데이트해도 이어진다).
/// 서버에 닿지 못해 못 지운 등록은 다음에 앱이 보일 때 다시 지운다
@MainActor
@Observable
public final class PushController {
    public static let disabledKey = "pushNotificationsDisabled"
    /// 서버에 등록돼 있을 수 있는 토큰. 앱을 새로 켜도 지울 수 있게 남기고, 해제에 성공하면 지운다
    static let registeredTokenKey = "pushRegisteredToken"
    /// 0.2.0까지는 토큰을 남기지 않아, 꺼 두었어도 서버에 등록이 남았을 수 있다. 해제에 한 번 성공하면 true
    static let staleRegistrationClearedKey = "pushStaleRegistrationCleared"

    public private(set) var permission: PushPermission?
    public private(set) var isEnabled: Bool
    public private(set) var isBusy = false

    @ObservationIgnored private let repository: any PushRepository
    @ObservationIgnored private let system: any PushSystem
    @ObservationIgnored private let session: SessionController
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var token: String?
    /// 서버에 등록한 (회원 ID, 토큰)
    @ObservationIgnored private var registered: (member: String, token: String)?
    /// 마지막으로 줄 세운 등록·해제 요청
    @ObservationIgnored private var lastRequest: Task<Void, Never>?

    public init(repository: any PushRepository, system: any PushSystem, session: SessionController, defaults: UserDefaults = .standard) {
        self.repository = repository
        self.system = system
        self.session = session
        self.defaults = defaults
        isEnabled = !defaults.bool(forKey: Self.disabledKey)
        session.beforeLogOut = { [weak self] in await self?.unregister() }
    }

    /// 앱을 켤 때와 앱이 다시 보일 때. 이미 허용했으면 토큰을 받고, 서버에 못 보낸 등록·해제를 다시 보낸다
    public func start() async {
        await refreshPermission()
        if isEnabled, permission == .allowed, token == nil { system.registerForRemoteNotifications() }
        await sync()
    }

    /// iOS 설정에서 바꾸고 돌아올 수 있으므로 화면이 보일 때마다 다시 읽는다
    public func refreshPermission() async {
        permission = await system.permission()
    }

    public func tokenReceived(_ token: String) async {
        self.token = token
        await sync()
    }

    /// 로그인한 회원이 바뀌면 부른다
    public func sync() async {
        guard let member = session.member?.id else {
            registered = nil
            return
        }
        guard isEnabled else { return await clearLeftoverRegistration() }
        guard let token else { return }
        await enqueue { [self] in
            // 차례를 기다리는 사이 끄거나 로그아웃했거나, 이미 등록했을 수 있다
            guard isEnabled, session.member?.id == member, registered?.member != member || registered?.token != token
            else { return }
            // 응답만 잃고 서버에는 등록될 수 있으므로 보내기 전에 남긴다
            defaults.set(token, forKey: Self.registeredTokenKey)
            if (try? await repository.register(deviceToken: token)) != nil {
                registered = (member, token)
            }
        }
    }

    /// 처음 팔로우했을 때. 알림을 켜 두었고 아직 묻지 않았으면 묻는다
    public func followed() async {
        guard isEnabled else { return }
        await refreshPermission()
        guard permission == .notAsked else { return }
        if await system.requestPermission() { system.registerForRemoteNotifications() }
        await refreshPermission()
    }

    public func setEnabled(_ on: Bool) async {
        isBusy = true
        defer { isBusy = false }
        isEnabled = on
        defaults.set(!on, forKey: Self.disabledKey)
        if on {
            await refreshPermission()
            switch permission {
            case .notAsked:
                if await system.requestPermission() { system.registerForRemoteNotifications() }
                await refreshPermission()
            case .allowed:
                system.registerForRemoteNotifications()
                await sync()
            default:
                break
            }
        } else {
            await unregister()
        }
    }

    public func openSettings() {
        system.openSettings()
    }

    private var storedToken: String? { defaults.string(forKey: Self.registeredTokenKey) }

    /// 꺼 두었는데 서버에 남은 등록을 지운다
    private func clearLeftoverRegistration() async {
        if storedToken == nil {
            guard !defaults.bool(forKey: Self.staleRegistrationClearedKey) else { return }
            // 0.2.0에서 꺼 둔 채 업데이트했다. 지울 토큰을 받으면 tokenReceived에서 다시 온다
            guard token != nil else {
                if permission == .allowed { system.registerForRemoteNotifications() }
                return
            }
        }
        await unregister()
    }

    private func unregister() async {
        await enqueue { [self] in
            guard let token = storedToken ?? token else { return }
            registered = nil
            // 실패하면 토큰을 남겨 둔다. 로그아웃은 그대로 진행한다
            guard (try? await repository.unregister(deviceToken: token)) != nil else { return }
            defaults.removeObject(forKey: Self.registeredTokenKey)
            defaults.set(true, forKey: Self.staleRegistrationClearedKey)
        }
    }

    /// 등록·해제를 부른 차례대로 하나씩 보낸다. 빠르게 껐다 켜도 마지막 선택이 서버에 남는다
    private func enqueue(_ request: @escaping @MainActor () async -> Void) async {
        let previous = lastRequest
        let task = Task {
            await previous?.value
            await request()
        }
        lastRequest = task
        await task.value
    }
}

/// 앱 밖에서 앱을 여는 주소. webbroadcast://live/@{닉네임}이면 그 계정의 라이브 주소를,
/// webbroadcast://live/{방송 id}(웹의 "앱에서 보기", 예전 링크)면 그 방송을 한 계정의 라이브 주소를 연다
public enum AppLink {
    public static func liveTarget(from url: URL) -> LiveTarget? {
        guard url.scheme == "webbroadcast", url.host() == "live" else { return nil }
        let parts = url.path(percentEncoded: false).split(separator: "/")
        guard parts.count == 1, let key = parts.first else { return nil }
        if key.hasPrefix("@") {
            let nickname = key.dropFirst()
            guard !nickname.isEmpty else { return nil }
            return .channel(nickname: String(nickname))
        }
        guard key.allSatisfy({ $0.isLetter || $0.isNumber || $0 == "-" }) else { return nil }
        return .broadcast(id: String(key))
    }
}
