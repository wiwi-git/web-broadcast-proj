import Controllers
import Domain
import Foundation
import Testing

final class FakePushServer: PushRepository, @unchecked Sendable {
    private(set) var calls: [String] = []
    func register(deviceToken: String) async throws(RepositoryError) { calls.append("register \(deviceToken)") }
    func unregister(deviceToken: String) async throws(RepositoryError) { calls.append("unregister \(deviceToken)") }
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
