import Domain
import Foundation
import Observation
import UseCases

/// 방송하기 화면: 카메라 미리보기 → 제목·유튜브 동시 송출을 정해 시작 → 방송 중(시간, 동시 송출 상태) → 종료.
/// 순서는 GoLive가 지키고, 이 Controller는 화면 상태와 문구를 맡는다
@MainActor
@Observable
public final class BroadcastController {
    public enum Phase: Equatable {
        case preview
        case starting
        case onAir(id: String)
        /// dropped면 송출이 끊겼거나 다른 화면에서 끝내 서버가 먼저 끝냈다
        case ended(dropped: Bool)
    }

    public private(set) var phase: Phase = .preview
    public private(set) var cameraPosition: CameraPosition = .front
    public private(set) var isCameraReady = false
    public private(set) var cameraError: String?
    public var title = ""
    /// 유튜브에도 송출할지 (ADR-0007). 방송 중에는 바꾸지 않는다
    public var simulcast = false
    public private(set) var error: String?
    /// 진행 중인 이전 방송이 있어 시작하지 못했다. 이것을 끝내면 다시 시작할 수 있다
    public private(set) var blockingBroadcastID: String?
    /// 방송 중에 3초마다 다시 읽은 내 방송 (방송 시간, 동시 송출 상태)
    public private(set) var broadcast: Broadcast?

    public private(set) var simulcastSetting: SimulcastSetting?
    public var youtubeKeyDraft = ""
    public private(set) var isSavingKey = false
    public private(set) var keyError: String?

    @ObservationIgnored private let goLive: GoLive
    @ObservationIgnored private let broadcasting: any BroadcastingRepository
    @ObservationIgnored private let broadcasts: any BroadcastRepository
    @ObservationIgnored private let publisher: any LivePublisher
    @ObservationIgnored private let session: SessionController

    public init(
        broadcasting: any BroadcastingRepository, broadcasts: any BroadcastRepository, publisher: any LivePublisher,
        session: SessionController
    ) {
        self.broadcasting = broadcasting
        self.broadcasts = broadcasts
        self.publisher = publisher
        self.session = session
        goLive = GoLive(broadcasting: broadcasting, broadcasts: broadcasts, publisher: publisher)
        publisher.onStateChange = { [weak self] state in
            guard let self, state == .disconnected, case .onAir = self.phase else { return }
            self.error = "송출이 끊겼습니다. 네트워크 연결을 확인해 주세요."
        }
    }

    public var permission: WritePermission { session.writePermission }

    /// 송출 중(화면이 꺼지지 않게 한다)
    public var isTransmitting: Bool {
        switch phase {
        case .starting, .onAir: true
        default: false
        }
    }

    // MARK: 카메라

    public func openCamera() async {
        isCameraReady = false
        do {
            try await publisher.openCamera(cameraPosition)
            cameraError = nil
            isCameraReady = true
        } catch {
            cameraError = Self.text(for: error)
        }
    }

    public func switchCamera() async {
        cameraPosition = cameraPosition == .front ? .back : .front
        await openCamera()
    }

    /// 화면을 떠날 때. 방송 중이 아니면 카메라를 닫는다. 방송 중이면 다른 탭을 봐도 송출을 이어 간다
    public func leave() {
        guard !isTransmitting else { return }
        publisher.closeCamera()
        isCameraReady = false
    }

    // MARK: 시작·종료

    public var titleError: String? {
        let title = title.trimmingCharacters(in: .whitespacesAndNewlines)
        return title.count > BroadcastRules.titleMaxLength ? "제목은 \(BroadcastRules.titleMaxLength)자까지 쓸 수 있습니다." : nil
    }

    public var canStart: Bool {
        phase == .preview && isCameraReady && permission == .allowed
            && !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && titleError == nil
    }

    public func start() async {
        guard canStart else { return }
        error = nil
        blockingBroadcastID = nil
        phase = .starting
        let wantsSimulcast = simulcast && simulcastSetting?.youtubeKeyLast4 != nil
        switch await goLive.start(title: title.trimmingCharacters(in: .whitespacesAndNewlines), simulcast: wantsSimulcast) {
        case .onAir(let broadcast):
            self.broadcast = broadcast
            phase = .onAir(id: broadcast.id)
        case .blocked(let id, let message):
            blockingBroadcastID = id
            error = message
            phase = .preview
        case .serverFailed(let failure):
            error = session.message(for: failure)
            phase = .preview
        case .publishFailed(let failure):
            error = Self.text(for: failure)
            phase = .preview
        }
    }

    public func endBlockingBroadcast() async {
        guard let id = blockingBroadcastID else { return }
        do {
            try await goLive.endBlocking(id)
            blockingBroadcastID = nil
            error = nil
        } catch {
            self.error = session.message(for: error)
        }
    }

    public func end() async {
        guard case .onAir(let id) = phase else { return }
        await goLive.end(id)
        phase = .ended(dropped: false)
    }

    /// 방송 중에 몇 초마다 내 방송을 다시 읽는다. 서버가 먼저 끝냈으면(송출 끊김, 다른 화면에서 종료) 송출을 멈춘다
    public func watchOnAir(every interval: Duration = .seconds(3)) async {
        while case .onAir(let id) = phase, !Task.isCancelled {
            if let latest = try? await broadcasts.fetchBroadcast(id: id) {
                broadcast = latest
                if latest.status == .ended {
                    publisher.stopPublishing()
                    phase = .ended(dropped: true)
                    return
                }
            }
            try? await Task.sleep(for: interval)
        }
    }

    /// 끝난 화면에서 "새 방송 시작"
    public func reset() {
        title = ""
        error = nil
        broadcast = nil
        phase = .preview
    }

    // MARK: 유튜브 동시 송출 (ADR-0007)

    public func loadSimulcast() async {
        guard permission == .allowed, let setting = try? await broadcasting.fetchSimulcast() else { return }
        simulcastSetting = setting
        simulcast = setting.onByDefault && setting.youtubeKeyLast4 != nil
    }

    public var canSaveKey: Bool {
        !isSavingKey && !youtubeKeyDraft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    public func saveYouTubeKey() async {
        guard canSaveKey else { return }
        isSavingKey = true
        keyError = nil
        defer { isSavingKey = false }
        do {
            simulcastSetting = try await broadcasting.saveYouTubeKey(
                youtubeKeyDraft.trimmingCharacters(in: .whitespacesAndNewlines))
            youtubeKeyDraft = ""
            simulcast = true
        } catch {
            keyError = session.message(for: error)
        }
    }

    public func deleteYouTubeKey() async {
        isSavingKey = true
        keyError = nil
        defer { isSavingKey = false }
        do {
            try await broadcasting.deleteYouTubeKey()
            if let setting = simulcastSetting {
                simulcastSetting = SimulcastSetting(available: setting.available, youtubeKeyLast4: nil, onByDefault: false)
            }
            simulcast = false
        } catch {
            keyError = session.message(for: error)
        }
    }

    // MARK: 문구

    static func text(for error: PublisherError) -> String {
        switch error {
        case .cameraDenied: "카메라 권한이 없습니다. 설정 앱의 Duse Live에서 카메라를 허용해 주세요."
        case .microphoneDenied: "마이크 권한이 없습니다. 설정 앱의 Duse Live에서 마이크를 허용해 주세요."
        case .noCamera: "이 기기에서 카메라를 찾지 못했습니다."
        case .rejected: "미디어 서버가 송출을 거부했습니다."
        case .connectionFailed(let status?): "미디어 서버 연결에 실패했습니다. (\(status))"
        case .connectionFailed(nil): "미디어 서버 연결에 실패했습니다. 네트워크 연결을 확인해 주세요."
        }
    }
}

extension SimulcastStatus {
    /// 방송 중 화면의 "유튜브: …" 문구
    public var text: String {
        switch self {
        case .connecting: "연결 중…"
        case .live: "송출 중"
        case .failed: "연결 실패 (방송은 계속됩니다)"
        }
    }
}
