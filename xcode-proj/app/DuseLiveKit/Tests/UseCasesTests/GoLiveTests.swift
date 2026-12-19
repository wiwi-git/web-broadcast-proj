import Domain
import Foundation
import Testing
import UseCases

@MainActor
@Suite struct GoLiveTests {
    let journal = Journal()

    func goLive() -> (GoLive, FakeBroadcasting, FakePublisher) {
        let broadcasting = FakeBroadcasting(journal)
        let publisher = FakePublisher(journal)
        return (GoLive(broadcasting: broadcasting, broadcasts: FakeBroadcasts(journal), publisher: publisher),
                broadcasting, publisher)
    }

    @Test func createsTheBroadcastThenPublishesWithTheStreamKey() async {
        let (goLive, _, _) = goLive()
        let result = await goLive.start(title: "첫 방송", simulcast: true)
        guard case .onAir(let broadcast) = result else { Issue.record("방송이 시작되지 않음: \(result)"); return }
        #expect(broadcast.id == "b1")
        #expect(journal.lines == ["start 첫 방송 simulcast=true", "publish key=k"])
    }

    @Test func endsTheNewBroadcastWhenPublishingFails() async {
        let (goLive, _, publisher) = goLive()
        publisher.publishFailure = .connectionFailed(status: 500)
        let result = await goLive.start(title: "첫 방송", simulcast: false)
        #expect(result == .publishFailed(.connectionFailed(status: 500)))
        #expect(journal.lines.last == "end b1")
    }

    @Test func stopsWithoutPublishingWhenAnotherBroadcastIsRunning() async {
        let (goLive, broadcasting, _) = goLive()
        broadcasting.startResult = .success(.blocked(activeBroadcastID: "old", message: "진행 중인 방송이 있습니다."))
        let result = await goLive.start(title: "첫 방송", simulcast: false)
        #expect(result == .blocked(activeBroadcastID: "old", message: "진행 중인 방송이 있습니다."))
        #expect(journal.lines == ["start 첫 방송 simulcast=false"])
    }

    @Test func endingStopsTheStreamBeforeTellingTheServer() async {
        let (goLive, _, _) = goLive()
        await goLive.end("b1")
        #expect(journal.lines == ["stop", "end b1"])
    }
}
