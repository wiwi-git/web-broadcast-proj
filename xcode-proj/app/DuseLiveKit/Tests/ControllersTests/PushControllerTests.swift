import Controllers
import Domain
import Foundation
import Testing

/// 등록된 토큰(`device`)은 요청이 끝날 때 바뀐다. `hold()`로 요청 하나를 붙잡아 늦게 끝나는 경우를 만든다
@MainActor
final class FakePushServer: PushRepository {
    private(set) var calls: [String] = []
    private(set) var device: String?
    var isOffline = false
    private var holdsNext = false
    private var held: CheckedContinuation<Void, Never>?

    func hold() { holdsNext = true }
    func release() {
        held?.resume()
        held = nil
    }

    func register(deviceToken: String) async throws(RepositoryError) {
        try await request("register \(deviceToken)")
        device = deviceToken
    }

    func unregister(deviceToken: String) async throws(RepositoryError) {
        try await request("unregister \(deviceToken)")
        if device == deviceToken { device = nil }
    }

    private func request(_ call: String) async throws(RepositoryError) {
        calls.append(call)
        if holdsNext {
            holdsNext = false
            await withCheckedContinuation { held = $0 }
        }
        if isOffline { throw .unreachable }
    }
}

@MainActor
final class FakePushSystem: PushSystem {
    var current: PushPermission = .notAsked
    var grants = true
    private(set) var calls: [String] = []
    func permission() async -> PushPermission { current }
    func requestPermission() async -> Bool {
        calls.append("ask")
        current = grants ? .allowed : .denied
        return grants
    }
    func registerForRemoteNotifications() { calls.append("apns") }
    func openSettings() { calls.append("settings") }
}

fileprivate final class LogOutAuth: AuthRepository, @unchecked Sendable {
    func currentMember() async throws(RepositoryError) -> Member? { nil }
    func logIn(email: String, password: String) async throws(RepositoryError) -> Member { throw .unauthorized }
    func signUp(_ form: SignUpForm) async throws(RepositoryError) -> Member { throw .unauthorized }
    func logOut() async throws(RepositoryError) {}
    func resendVerificationMail() async throws(RepositoryError) {}
    func changePassword(current: String, new: String) async throws(RepositoryError) {}
    func withdraw(password: String) async throws(RepositoryError) {}
}

@MainActor
@Suite struct PushControllerTests {
    let server = FakePushServer()
    let system = FakePushSystem()
    fileprivate let session = SessionController(repository: LogOutAuth())
    let defaults = UserDefaults(suiteName: "push-\(UUID().uuidString)")!

    func controller() -> PushController {
        PushController(repository: server, system: system, session: session, defaults: defaults)
    }

    func signIn(_ id: String) {
        session.signedIn(as: Member(id: id, email: "\(id)@duse.dev", nickname: id, isEmailVerified: true))
    }

    @Test func registersTheTokenForTheSignedInMemberOnce() async {
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        await push.sync()
        #expect(server.calls == ["register abc"])
    }

    @Test func registersAgainWhenAnotherMemberSignsIn() async {
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        signIn("u2")
        await push.sync()
        #expect(server.calls == ["register abc", "register abc"])
    }

    @Test func doesNotRegisterWhenSignedOut() async {
        let push = controller()
        session.signedOut()
        await push.tokenReceived("abc")
        #expect(server.calls.isEmpty)
    }

    @Test func unregistersBeforeLoggingOut() async {
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        await session.logOut()
        #expect(server.calls == ["register abc", "unregister abc"])
    }

    @Test func asksPermissionOnTheFirstFollowOnly() async {
        let push = controller()
        await push.followed()
        await push.followed()
        #expect(system.calls == ["ask", "apns"])
        #expect(push.permission == .allowed)
    }

    @Test func turningOffUnregistersAndIsRemembered() async {
        system.current = .allowed
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        await push.setEnabled(false)
        #expect(server.calls.last == "unregister abc")
        #expect(!controller().isEnabled)
        await push.tokenReceived("def")
        #expect(server.calls.count == 2)
    }

    @Test func startAsksForATokenOnlyWhenAllowed() async {
        let push = controller()
        await push.start()
        #expect(system.calls.isEmpty)
        system.current = .allowed
        await push.start()
        #expect(system.calls == ["apns"])
    }

    @Test func turningOffOfflineUnregistersOnTheNextSyncOnce() async {
        system.current = .allowed
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        server.isOffline = true
        await push.setEnabled(false)
        await push.sync()
        #expect(server.device == "abc")
        server.isOffline = false
        await push.sync()
        #expect(server.device == nil)
        let count = server.calls.count
        await push.sync()
        #expect(server.calls.count == count)
    }

    @Test func turningOffOfflineUnregistersAfterRelaunch() async {
        system.current = .allowed
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        server.isOffline = true
        await push.setEnabled(false)
        server.isOffline = false

        let relaunched = controller()
        await relaunched.start()
        #expect(server.device == nil)
        #expect(system.calls.isEmpty)
    }

    /// 등록 요청이 서버에는 닿고 응답만 잃었을 수 있다. 실패한 등록도 끄면 지운다
    @Test func unregistersAfterRelaunchEvenIfRegisteringSeemedToFail() async {
        system.current = .allowed
        let push = controller()
        signIn("u1")
        server.isOffline = true
        await push.tokenReceived("abc")
        await push.setEnabled(false)
        server.isOffline = false
        await controller().start()
        #expect(server.calls == ["register abc", "unregister abc", "unregister abc"])
    }

    @Test func loggingOutAfterRelaunchUnregistersWithoutANewToken() async {
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")

        let relaunched = controller()
        await session.logOut()
        #expect(server.device == nil)
        withExtendedLifetime(relaunched) {}
    }

    @Test func loggingOutOfflineStillSignsOut() async {
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        server.isOffline = true
        await session.logOut()
        #expect(session.state == .signedOut)
        withExtendedLifetime(push) {}
    }

    @Test func turningOffThenOnQuicklyEndsRegistered() async {
        system.current = .allowed
        let push = controller()
        signIn("u1")
        await push.tokenReceived("abc")
        server.hold()
        let off = Task { await push.setEnabled(false) }
        await wait { server.calls.last == "unregister abc" }
        let on = Task { await push.setEnabled(true) }
        await wait { system.calls == ["apns"] }
        server.release()
        await off.value
        await on.value
        #expect(server.device == "abc")
        #expect(server.calls == ["register abc", "unregister abc", "register abc"])
    }

    @Test func turningOffWhileRegisteringEndsUnregistered() async {
        system.current = .allowed
        let push = controller()
        signIn("u1")
        server.hold()
        let registering = Task { await push.tokenReceived("abc") }
        await wait { server.calls == ["register abc"] }
        let off = Task { await push.setEnabled(false) }
        await wait { !push.isEnabled }
        server.release()
        await registering.value
        await off.value
        #expect(server.device == nil)
    }

    /// 0.2.0까지는 토큰을 남기지 않았다. 꺼 둔 채 업데이트했으면 토큰을 한 번 받아 지운다
    @Test func cleansUpOnceWhenTurnedOffBeforeTheTokenWasStored() async {
        defaults.set(true, forKey: PushController.disabledKey)
        system.current = .allowed
        signIn("u1")
        let push = controller()
        await push.start()
        #expect(system.calls == ["apns"])
        server.isOffline = true
        await push.tokenReceived("abc")
        server.isOffline = false
        await push.sync()
        #expect(server.calls == ["unregister abc", "unregister abc"])

        await controller().start()
        #expect(system.calls == ["apns"])
        #expect(server.calls.count == 2)
    }

    private func wait(until condition: () -> Bool) async {
        for _ in 0..<1000 where !condition() { await Task.yield() }
        #expect(condition())
        // 조건이 맞은 뒤 이어지는 일도 다음 기다림까지 가게 한다
        for _ in 0..<20 { await Task.yield() }
    }
}

@Suite struct AppLinkTests {
    @Test func opensOnlyLiveLinks() {
        #expect(AppLink.liveTarget(from: URL(string: "webbroadcast://live/abc-123")!) == .broadcast(id: "abc-123"))
        #expect(AppLink.liveTarget(from: URL(string: "webbroadcast://live/@duse_viewer")!) == .channel(nickname: "duse_viewer"))
        #expect(AppLink.liveTarget(from: URL(string: "webbroadcast://live/@%ED%95%9C%EA%B8%80")!) == .channel(nickname: "한글"))
        #expect(AppLink.liveTarget(from: URL(string: "webbroadcast://live/@")!) == nil)
        #expect(AppLink.liveTarget(from: URL(string: "webbroadcast://donations?tab=received")!) == nil)
        #expect(AppLink.liveTarget(from: URL(string: "webbroadcast:////evil.example")!) == nil)
        #expect(AppLink.liveTarget(from: URL(string: "https://live.duse.dev/live/abc")!) == nil)
        #expect(AppLink.liveTarget(from: URL(string: "webbroadcast://live/a/b")!) == nil)
    }
}
