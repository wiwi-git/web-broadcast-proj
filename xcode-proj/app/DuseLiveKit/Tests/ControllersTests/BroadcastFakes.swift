import Domain
import Foundation

let goLivePublishURL = URL(string: "https://live.duse.dev/whip/live/b1/whip?key=k")!
let broadcaster = UserSummary(id: "u1", nickname: "duse", channelName: "duse")

func myBroadcast(_ status: BroadcastStatus = .live, simulcast: SimulcastStatus? = nil) -> Broadcast {
    Broadcast(id: "b1", title: "첫 방송", status: status, owner: broadcaster, createdAt: .now, startedAt: .now,
              simulcastStatus: simulcast)
}

/// 일어난 일을 한 줄씩 남긴다. 순서를 확인하려고 저장소와 송출기가 같이 쓴다
@MainActor
final class Journal {
    var lines: [String] = []
}

final class FakeBroadcasting: BroadcastingRepository, @unchecked Sendable {
    let journal: Journal
    var startResult: Result<BroadcastStartResult, RepositoryError> =
        .success(.started(StartedBroadcast(broadcast: myBroadcast(.pending), publishURL: goLivePublishURL)))
    var setting = SimulcastSetting(available: true, youtubeKeyLast4: nil, onByDefault: false)

    init(_ journal: Journal) { self.journal = journal }

    func start(title: String, simulcast: Bool) async throws(RepositoryError) -> BroadcastStartResult {
        await MainActor.run { journal.lines.append("start \(title) simulcast=\(simulcast)") }
        return try startResult.get()
    }
    func fetchSimulcast() async throws(RepositoryError) -> SimulcastSetting { setting }
    func saveYouTubeKey(_ key: String) async throws(RepositoryError) -> SimulcastSetting {
        setting = SimulcastSetting(available: true, youtubeKeyLast4: String(key.suffix(4)), onByDefault: true)
        return setting
    }
    func deleteYouTubeKey() async throws(RepositoryError) {
        setting = SimulcastSetting(available: true, youtubeKeyLast4: nil, onByDefault: false)
    }
}

final class FakeMyBroadcasts: BroadcastRepository, @unchecked Sendable {
    let journal: Journal
    var current: Broadcast = myBroadcast()
    init(_ journal: Journal) { self.journal = journal }

    func fetchLiveBoard() async throws(RepositoryError) -> LiveBoard { LiveBoard(live: [], recentlyEnded: []) }
    func fetchBroadcast(id: String) async throws(RepositoryError) -> Broadcast { current }
    func fetchChannelLive(nickname: String) async throws(RepositoryError) -> ChannelLive { ChannelLive(owner: current.owner, broadcast: current) }
    func rename(id: String, title: String) async throws(RepositoryError) -> Broadcast { current }
    func end(id: String) async throws(RepositoryError) {
        await MainActor.run { journal.lines.append("end \(id)") }
    }
    func delete(id: String) async throws(RepositoryError) {}
    func sendViewerHeartbeat(id: String, viewerID: String) async throws(RepositoryError) {}
}

@MainActor
final class FakePublisher: LivePublisher {
    let journal: Journal
    var onStateChange: (@MainActor (PublishState) -> Void)?
    var cameraFailure: PublisherError?
    var publishFailure: PublisherError?
    init(_ journal: Journal) { self.journal = journal }

    func openCamera(_ position: CameraPosition) async throws(PublisherError) {
        journal.lines.append("camera \(position)")
        if let cameraFailure { throw cameraFailure }
    }
    func closeCamera() { journal.lines.append("close camera") }
    func publish(to url: URL) async throws(PublisherError) {
        journal.lines.append("publish \(url.query ?? "")")
        if let publishFailure { throw publishFailure }
    }
    func stopPublishing() { journal.lines.append("stop") }
}
