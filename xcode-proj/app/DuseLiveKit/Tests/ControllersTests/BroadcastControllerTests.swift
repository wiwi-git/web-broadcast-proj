import Controllers
import Domain
import Foundation
import Testing

private let verified = Member(id: "u1", email: "a@duse.dev", nickname: "duse", isEmailVerified: true)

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
@Suite struct BroadcastControllerTests {
    let journal = Journal()
    let broadcasting: FakeBroadcasting
    let broadcasts: FakeMyBroadcasts
    let publisher: FakePublisher
    let session = SessionController(repository: NoAuth())

    init() {
        broadcasting = FakeBroadcasting(journal)
        broadcasts = FakeMyBroadcasts(journal)
        publisher = FakePublisher(journal)
        session.signedIn(as: verified)
    }

    func controller() -> BroadcastController {
        BroadcastController(broadcasting: broadcasting, broadcasts: broadcasts, publisher: publisher, session: session)
    }

    @Test func startsOnlyWithACameraAndATitle() async {
        let controller = controller()
        #expect(!controller.canStart)
        await controller.openCamera()
        #expect(!controller.canStart)
        controller.title = "  첫 방송  "
        #expect(controller.canStart)
        await controller.start()
        #expect(controller.phase == .onAir(id: "b1"))
        #expect(journal.lines.contains("start 첫 방송 simulcast=false"))
    }

    @Test func showsWhyTheCameraDidNotOpen() async {
        publisher.cameraFailure = .cameraDenied
        let controller = controller()
        await controller.openCamera()
        #expect(!controller.isCameraReady)
        #expect(controller.cameraError?.contains("설정 앱") == true)
    }

    @Test func switchingCameraReopensWithTheOtherSide() async {
        let controller = controller()
        await controller.openCamera()
        await controller.switchCamera()
        #expect(journal.lines == ["camera front", "camera back"])
        #expect(controller.cameraPosition == .back)
    }

    @Test func offersToEndTheBroadcastThatBlocksANewOne() async {
        broadcasting.startResult = .success(.blocked(activeBroadcastID: "old", message: "진행 중인 방송이 있습니다."))
        let controller = controller()
        await controller.openCamera()
        controller.title = "첫 방송"
        await controller.start()
        #expect(controller.phase == .preview)
        #expect(controller.blockingBroadcastID == "old")
        await controller.endBlockingBroadcast()
        #expect(controller.blockingBroadcastID == nil)
        #expect(controller.error == nil)
        #expect(journal.lines.last == "end old")
    }

    @Test func stopsPublishingWhenTheServerEndedTheBroadcast() async {
        let controller = controller()
        await controller.openCamera()
        controller.title = "첫 방송"
        await controller.start()
        broadcasts.current = myBroadcast(.ended)
        await controller.watchOnAir(every: .milliseconds(1))
        #expect(controller.phase == .ended(dropped: true))
        #expect(journal.lines.last == "stop")
    }

    @Test func endingGoesToTheEndedScreen() async {
        let controller = controller()
        await controller.openCamera()
        controller.title = "첫 방송"
        await controller.start()
        await controller.end()
        #expect(controller.phase == .ended(dropped: false))
        #expect(journal.lines.suffix(2) == ["stop", "end b1"])
    }

    @Test func simulcastIsSentOnlyWithAKey() async {
        let controller = controller()
        await controller.loadSimulcast()
        controller.simulcast = true
        await controller.openCamera()
        controller.title = "첫 방송"
        await controller.start()
        #expect(journal.lines.contains("start 첫 방송 simulcast=false"))
    }

    @Test func savingAKeyTurnsSimulcastOn() async {
        let controller = controller()
        await controller.loadSimulcast()
        controller.youtubeKeyDraft = "abcd-1234"
        await controller.saveYouTubeKey()
        #expect(controller.simulcastSetting?.youtubeKeyLast4 == "1234")
        #expect(controller.simulcast)
        #expect(controller.youtubeKeyDraft.isEmpty)
    }

    @Test func aDroppedConnectionIsReported() async {
        let controller = controller()
        await controller.openCamera()
        controller.title = "첫 방송"
        await controller.start()
        publisher.onStateChange?(.disconnected)
        #expect(controller.error?.contains("송출이 끊겼습니다") == true)
    }

    @Test func unverifiedMembersCannotStart() async {
        session.signedIn(as: Member(id: "u2", email: "b@duse.dev", nickname: "b", isEmailVerified: false))
        let controller = controller()
        await controller.openCamera()
        controller.title = "첫 방송"
        #expect(controller.permission == .needsVerification)
        #expect(!controller.canStart)
    }
}
