import AVFoundation
import Domain
import Foundation
import Observation
import WebRTC

/// 카메라·마이크를 열어 미리보기를 주고, WHIP(WebRTC-HTTP Ingestion Protocol)로 미디어 서버에 송출한다.
/// 웹의 web/src/live/whip.ts와 같은 순서다: 보내기 전용 트랜시버, 영상은 H.264만(HLS가 VP8/VP9를 담지 못함, ADR-0002),
/// ICE 후보를 모은 SDP를 한 번에 POST, answer를 받은 뒤 영상 비트레이트를 2.5Mbps로 묶는다.
/// 끊겨도 다시 붙지 않는다. 서버가 끊김을 보고 방송을 끝내므로, 화면이 알리고 새 방송을 시작하게 한다
@MainActor
@Observable
public final class WHIPPublisher: NSObject, LivePublisher {
    /// 미리보기(LocalPreviewView)가 그리는 카메라 영상
    public private(set) var videoTrack: RTCVideoTrack?
    /// 앞 카메라면 미리보기를 거울처럼 뒤집는다 (보내는 영상은 그대로다)
    public private(set) var position: CameraPosition = .front
    @ObservationIgnored public var onStateChange: (@MainActor (PublishState) -> Void)?

    @ObservationIgnored private var capturer: RTCCameraVideoCapturer?
    @ObservationIgnored private var videoSource: RTCVideoSource?
    @ObservationIgnored private var audioTrack: RTCAudioTrack?
    @ObservationIgnored private var connection: RTCPeerConnection?
    @ObservationIgnored private let session: URLSession

    static let maxVideoBitrate = 2_500_000
    /// 1280×720에 가장 가까운 카메라 형식을 고른다
    static let preferredSize = (width: 1280, height: 720)

    public init(session: URLSession = .shared) {
        self.session = session
    }

    // MARK: - 카메라

    public func openCamera(_ position: CameraPosition) async throws(PublisherError) {
        guard await Self.allowed(.video) else { throw .cameraDenied }
        guard await Self.allowed(.audio) else { throw .microphoneDenied }
        let wanted: AVCaptureDevice.Position = position == .front ? .front : .back
        let devices = RTCCameraVideoCapturer.captureDevices()
        guard let device = devices.first(where: { $0.position == wanted }) ?? devices.first,
              let format = Self.bestFormat(for: device)
        else { throw .noCamera }

        let factory = MediaFactory.shared
        if videoSource == nil {
            Self.useSpeakerAndMicrophone()
            let source = factory.videoSource()
            videoSource = source
            capturer = RTCCameraVideoCapturer(delegate: source)
            videoTrack = factory.videoTrack(with: source, trackId: "video0")
            audioTrack = factory.audioTrack(with: factory.audioSource(with: nil), trackId: "audio0")
        }
        let maxRate = format.videoSupportedFrameRateRanges.map(\.maxFrameRate).max() ?? 30
        // 송출 중에 바꿔도 같은 트랙에 새 카메라 영상이 들어간다. 다시 협상하지 않는다
        do {
            try await capturer?.startCapture(with: device, format: format, fps: Int(min(30, maxRate)))
        } catch {
            throw .noCamera
        }
        self.position = position
    }

    public func closeCamera() {
        stopPublishing()
        capturer?.stopCapture()
        capturer = nil
        videoSource = nil
        videoTrack = nil
        audioTrack = nil
    }

    // MARK: - 송출

    public func publish(to url: URL) async throws(PublisherError) {
        guard let videoTrack, let audioTrack else { throw .noCamera }
        stopPublishing()
        onStateChange?(.connecting)

        let configuration = RTCConfiguration()
        configuration.sdpSemantics = .unifiedPlan
        configuration.iceServers = []
        let constraints = RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil)
        guard let connection = MediaFactory.shared.peerConnection(
            with: configuration, constraints: constraints, delegate: self)
        else { throw .connectionFailed(status: nil) }
        self.connection = connection

        do {
            let sendOnly = RTCRtpTransceiverInit()
            sendOnly.direction = .sendOnly
            sendOnly.streamIds = ["stream0"]
            if let video = connection.addTransceiver(with: videoTrack, init: sendOnly) {
                try video.setCodecPreferences(Self.h264Codecs(), error: ())
            }
            connection.addTransceiver(with: audioTrack, init: sendOnly)

            let offer = try await connection.offer(for: constraints)
            try await connection.setLocalDescription(offer)
            await WHEPPlayer.waitForIceGathering(connection)
            guard let sdp = connection.localDescription?.sdp else { throw PublisherError.connectionFailed(status: nil) }

            var request = URLRequest(url: url)
            request.httpMethod = "POST"
            request.setValue("application/sdp", forHTTPHeaderField: "Content-Type")
            request.httpBody = Data(sdp.utf8)
            request.timeoutInterval = 15
            let (body, response) = try await session.data(for: request)
            let status = (response as? HTTPURLResponse)?.statusCode
            if status == 401 || status == 403 { throw PublisherError.rejected }
            guard let status, (200..<300).contains(status), let answer = String(data: body, encoding: .utf8)
            else { throw PublisherError.connectionFailed(status: status) }

            try await connection.setRemoteDescription(RTCSessionDescription(type: .answer, sdp: answer))
            Self.limitVideoBitrate(connection)
        } catch {
            stopPublishing()
            throw (error as? PublisherError) ?? .connectionFailed(status: nil)
        }
    }

    public func stopPublishing() {
        connection?.close()
        connection = nil
    }

    private func connectionChanged(_ state: RTCPeerConnectionState, of id: ObjectIdentifier) {
        guard let connection, ObjectIdentifier(connection) == id else { return }
        switch state {
        case .connected: onStateChange?(.connected)
        case .failed, .disconnected, .closed: onStateChange?(.disconnected)
        default: break
        }
    }

    // MARK: - 도움

    private static func allowed(_ media: AVMediaType) async -> Bool {
        switch AVCaptureDevice.authorizationStatus(for: media) {
        case .authorized: true
        case .notDetermined: await AVCaptureDevice.requestAccess(for: media)
        default: false
        }
    }

    /// 1280×720에 가장 가까운 형식. 세로·가로 어느 쪽이든 넓이 차이로 고른다
    static func bestFormat(for device: AVCaptureDevice) -> AVCaptureDevice.Format? {
        let target = preferredSize.width * preferredSize.height
        return RTCCameraVideoCapturer.supportedFormats(for: device).min { a, b in
            let da = CMVideoFormatDescriptionGetDimensions(a.formatDescription)
            let db = CMVideoFormatDescriptionGetDimensions(b.formatDescription)
            return abs(Int(da.width) * Int(da.height) - target) < abs(Int(db.width) * Int(db.height) - target)
        }
    }

    static func h264Codecs() throws -> [RTCRtpCodecCapability] {
        let codecs = MediaFactory.shared.rtpSenderCapabilities(forKind: kRTCMediaStreamTrackKindVideo).codecs
            .filter { $0.name == kRTCVideoCodecH264Name }
        guard !codecs.isEmpty else { throw PublisherError.connectionFailed(status: nil) }
        return codecs
    }

    private static func limitVideoBitrate(_ connection: RTCPeerConnection) {
        for sender in connection.senders where sender.track?.kind == kRTCMediaStreamTrackKindVideo {
            let parameters = sender.parameters
            guard let encoding = parameters.encodings.first else { continue }
            encoding.maxBitrateBps = NSNumber(value: maxVideoBitrate)
            sender.parameters = parameters
        }
    }

    /// 방송은 마이크로 녹음하고 아래쪽 스피커로 낸다
    private static func useSpeakerAndMicrophone() {
        #if os(iOS)
        let configuration = RTCAudioSessionConfiguration.webRTC()
        configuration.category = AVAudioSession.Category.playAndRecord.rawValue
        configuration.categoryOptions = [.defaultToSpeaker, .allowBluetoothHFP]
        configuration.mode = AVAudioSession.Mode.videoRecording.rawValue
        RTCAudioSessionConfiguration.setWebRTC(configuration)
        #endif
    }
}

extension WHIPPublisher: RTCPeerConnectionDelegate {
    nonisolated public func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCPeerConnectionState) {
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

/// libwebrtc의 공장. 송출과 시청은 소리 장치가 달라 공장을 따로 둔다
enum MediaFactory {
    /// 송출용. 기본 소리 장치(통화용, 에코 제거)로 마이크를 연다
    @MainActor static let shared: RTCPeerConnectionFactory = {
        RTCInitializeSSL()
        return RTCPeerConnectionFactory(
            encoderFactory: RTCDefaultVideoEncoderFactory(), decoderFactory: RTCDefaultVideoDecoderFactory())
    }()

    /// 시청용. 받은 소리를 미디어 재생으로만 낸다(음량 버튼이 미디어 음량을 바꾼다, PlaybackAudioDevice)
    @MainActor static let viewer: RTCPeerConnectionFactory = {
        RTCInitializeSSL()
        #if os(iOS)
        return RTCPeerConnectionFactory(
            encoderFactory: RTCDefaultVideoEncoderFactory(), decoderFactory: RTCDefaultVideoDecoderFactory(),
            audioDevice: PlaybackAudioDevice())
        #else
        return shared
        #endif
    }()
}
