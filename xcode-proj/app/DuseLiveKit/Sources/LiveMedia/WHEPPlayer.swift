import AVFAudio
import Domain
import Foundation
import Observation
import WebRTC

/// WHEP(WebRTC-HTTP Egress Protocol)로 미디어 서버(MediaMTX)에서 라이브를 받는다 (ADR-0006).
/// 웹의 web/src/live/whep.ts와 같은 순서다:
/// 받기 전용(recvonly) 영상·소리 트랜시버로 offer를 만들고, ICE 후보를 다 모은 SDP를 한 번에 POST해 answer를 받는다(trickle ICE 없음).
/// 실패하거나 끊기면 2초 뒤 다시 붙는다. 방송 직후에는 미디어 서버에 아직 스트림이 없어 404가 오는데, 이것도 다시 붙으면 풀린다.
@MainActor
@Observable
public final class WHEPPlayer: NSObject, LivePlayer {
    /// 화면(LiveVideoView)이 그리는 영상
    public private(set) var videoTrack: RTCVideoTrack?
    @ObservationIgnored public var onStateChange: (@MainActor (LivePlaybackState) -> Void)?

    @ObservationIgnored private var connection: RTCPeerConnection?
    @ObservationIgnored private var url: URL?
    @ObservationIgnored private var task: Task<Void, Never>?
    @ObservationIgnored private var hasPlayed = false
    @ObservationIgnored private let session: URLSession

    static let iceGatheringTimeout: Duration = .seconds(3)
    static let retryDelay: Duration = .seconds(2)

    /// libwebrtc의 공장은 앱에 하나만 둔다
    private static let factory: RTCPeerConnectionFactory = {
        RTCInitializeSSL()
        return RTCPeerConnectionFactory(
            encoderFactory: RTCDefaultVideoEncoderFactory(), decoderFactory: RTCDefaultVideoDecoderFactory())
    }()

    public init(session: URLSession = .shared) {
        self.session = session
    }

    public func play(_ url: URL) {
        stop()
        self.url = url
        hasPlayed = false
        Self.useSpeaker()
        connect()
    }

    public func stop() {
        url = nil
        task?.cancel()
        task = nil
        connection?.close()
        connection = nil
        videoTrack = nil
    }

    // MARK: - 연결

    private func connect() {
        guard let url else { return }
        onStateChange?(hasPlayed ? .reconnecting : .connecting)

        let configuration = RTCConfiguration()
        configuration.sdpSemantics = .unifiedPlan
        // 송출(whip.ts)처럼 STUN/TURN 없이 미디어 서버가 SDP에 적어 준 주소로 바로 붙는다
        configuration.iceServers = []
        let constraints = RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil)
        guard let connection = Self.factory.peerConnection(with: configuration, constraints: constraints, delegate: self)
        else { return retry() }
        self.connection = connection

        let receiveOnly = RTCRtpTransceiverInit()
        receiveOnly.direction = .recvOnly
        connection.addTransceiver(of: .video, init: receiveOnly)
        connection.addTransceiver(of: .audio, init: receiveOnly)

        task = Task { [session] in
            do {
                let offer = try await connection.offer(for: constraints)
                try await connection.setLocalDescription(offer)
                await Self.waitForIceGathering(connection)
                guard let sdp = connection.localDescription?.sdp, !Task.isCancelled else { return }

                var request = URLRequest(url: url)
                request.httpMethod = "POST"
                request.setValue("application/sdp", forHTTPHeaderField: "Content-Type")
                request.httpBody = Data(sdp.utf8)
                request.timeoutInterval = 10
                let (body, response) = try await session.data(for: request)
                guard (response as? HTTPURLResponse)?.statusCode == 201 || (response as? HTTPURLResponse)?.statusCode == 200,
                      let answer = String(data: body, encoding: .utf8)
                else { throw WHEPError.rejected }
                guard !Task.isCancelled, self.connection === connection else { return }

                try await connection.setRemoteDescription(RTCSessionDescription(type: .answer, sdp: answer))
                self.videoTrack = connection.transceivers
                    .first { $0.mediaType == .video }?.receiver.track as? RTCVideoTrack
            } catch {
                if !Task.isCancelled, self.connection === connection { self.retry() }
            }
        }
    }

    private func retry() {
        connection?.close()
        connection = nil
        videoTrack = nil
        guard url != nil else { return }
        onStateChange?(.reconnecting)
        task = Task {
            try? await Task.sleep(for: Self.retryDelay)
            if !Task.isCancelled { self.connect() }
        }
    }

    private func connectionChanged(_ state: RTCPeerConnectionState, of id: ObjectIdentifier) {
        guard let connection, ObjectIdentifier(connection) == id else { return }
        switch state {
        case .connected:
            hasPlayed = true
            onStateChange?(.playing)
        case .failed, .disconnected:
            retry()
        default:
            break
        }
    }

    /// 후보 주소가 SDP에 다 담길 때까지 기다린다. 오래 걸리면 모인 것만 보낸다
    private static func waitForIceGathering(_ connection: RTCPeerConnection) async {
        let deadline = ContinuousClock.now + iceGatheringTimeout
        while connection.iceGatheringState != .complete, ContinuousClock.now < deadline, !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(50))
        }
    }

    /// libwebrtc는 받기만 해도 소리를 통화용(수화부 스피커)으로 내려 한다. 아래쪽 스피커로 내고 다른 앱 소리와 섞지 않는다.
    /// 마이크는 쓰지 않으므로 녹음 권한을 묻지 않는다
    private static func useSpeaker() {
        #if os(iOS)
        let configuration = RTCAudioSessionConfiguration.webRTC()
        configuration.category = AVAudioSession.Category.playAndRecord.rawValue
        configuration.categoryOptions = [.defaultToSpeaker, .allowBluetoothA2DP]
        configuration.mode = AVAudioSession.Mode.default.rawValue
        RTCAudioSessionConfiguration.setWebRTC(configuration)
        #endif
    }
}

enum WHEPError: Error {
    /// 미디어 서버가 answer를 주지 않았다 (방송 직후의 404 등)
    case rejected
}

// libwebrtc는 자기 스레드에서 부른다. 상태는 메인 스레드로 옮겨 다룬다
extension WHEPPlayer: RTCPeerConnectionDelegate {
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCPeerConnectionState) {
        // 연결 객체는 스레드를 넘기지 않고, 어느 연결이었는지만 넘긴다
        let id = ObjectIdentifier(peerConnection)
        Task { @MainActor in self.connectionChanged(newState, of: id) }
    }

    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didChange stateChanged: RTCSignalingState) {}
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didAdd stream: RTCMediaStream) {}
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didRemove stream: RTCMediaStream) {}
    nonisolated public func peerConnectionShouldNegotiate(_ peerConnection: RTCPeerConnection) {}
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceConnectionState) {}
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceGatheringState) {}
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didGenerate candidate: RTCIceCandidate) {}
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didRemove candidates: [RTCIceCandidate]) {}
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didOpen dataChannel: RTCDataChannel) {}
}
