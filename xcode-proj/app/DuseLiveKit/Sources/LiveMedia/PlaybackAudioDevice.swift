#if os(iOS)
import AVFAudio
import AudioToolbox
import WebRTC

/// 라이브 시청 전용 오디오 장치. 받은 소리를 내기만 하고 마이크는 열지 않는다.
///
/// libwebrtc의 기본 장치는 통화용(음성 처리 VoiceProcessingIO, playAndRecord)이라 iOS가 통화로 여긴다.
/// 그러면 음량 버튼이 통화 음량을 바꾸고 소리도 통화 음질로 나온다. 이 장치는 동영상과 같은 미디어 재생(.playback)으로
/// AVAudioEngine에 소리를 흘려, 음량 버튼이 미디어 음량을 바꾸고 무음 스위치와 상관없이 소리가 난다.
/// 송출(WHIPPublisher)은 에코 제거가 필요하므로 계속 기본 장치를 쓴다 (MediaFactory)
///
/// libwebrtc가 정한 자기 스레드에서 부르고, 소리를 채우는 일은 오디오 스레드에서 한다. 그래서 MainActor가 아니다
final class PlaybackAudioDevice: NSObject, RTCAudioDevice, @unchecked Sendable {
    /// libwebrtc가 좋아하는 형식: 48kHz 모노, 16비트 정수. 하드웨어 형식으로는 AVAudioEngine이 바꾼다
    private static let sampleRate = 48_000.0
    private static let maxFrames = 4_096

    private var delegate: RTCAudioDeviceDelegate?
    private let engine = AVAudioEngine()
    private var source: AVAudioSourceNode?
    /// libwebrtc가 채우는 16비트 소리. 오디오 스레드에서 메모리를 잡지 않도록 미리 잡아 둔다
    private let scratch = UnsafeMutablePointer<Int16>.allocate(capacity: maxFrames)
    private var configurationObserver: NSObjectProtocol?

    private(set) var isInitialized = false
    private(set) var isPlayoutInitialized = false
    private(set) var isPlaying = false
    // 마이크는 쓰지 않는다. libwebrtc가 녹음을 준비하라고 하면 받아만 두고 아무것도 보내지 않는다
    private(set) var isRecordingInitialized = false
    private(set) var isRecording = false

    var deviceInputSampleRate: Double { Self.sampleRate }
    var inputIOBufferDuration: TimeInterval { AVAudioSession.sharedInstance().ioBufferDuration }
    var inputNumberOfChannels: Int { 1 }
    var inputLatency: TimeInterval { 0 }
    var deviceOutputSampleRate: Double { Self.sampleRate }
    var outputIOBufferDuration: TimeInterval { AVAudioSession.sharedInstance().ioBufferDuration }
    var outputNumberOfChannels: Int { 1 }
    var outputLatency: TimeInterval { AVAudioSession.sharedInstance().outputLatency }

    deinit {
        scratch.deallocate()
    }

    func initialize(with delegate: RTCAudioDeviceDelegate) -> Bool {
        self.delegate = delegate
        isInitialized = true
        return true
    }

    func terminateDevice() -> Bool {
        _ = stopPlayout()
        delegate = nil
        isInitialized = false
        isPlayoutInitialized = false
        isRecordingInitialized = false
        return true
    }

    func initializePlayout() -> Bool {
        isPlayoutInitialized = true
        return true
    }

    func startPlayout() -> Bool {
        guard let delegate, !isPlaying else { return isPlaying }
        // 앱이 켤 때 정한 동영상 재생 설정과 같다. 송출하고 나면 통화용으로 바뀌어 있을 수 있어 다시 정한다
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playback, mode: .moviePlayback)
            try session.setActive(true)
        } catch {
            return false
        }

        let getPlayoutData = delegate.getPlayoutData
        let scratch = self.scratch
        let maxFrames = Self.maxFrames
        guard let format = AVAudioFormat(standardFormatWithSampleRate: Self.sampleRate, channels: 1) else { return false }
        // libwebrtc에서 16비트 소리를 받아 엔진이 쓰는 실수(float) 소리로 옮긴다
        let node = AVAudioSourceNode(format: format) { _, timestamp, frameCount, output in
            let buffers = UnsafeMutableAudioBufferListPointer(output)
            guard let out = buffers.first?.mData?.assumingMemoryBound(to: Float.self) else { return noErr }
            var done = 0
            while done < Int(frameCount) {
                let frames = min(Int(frameCount) - done, maxFrames)
                var list = AudioBufferList(
                    mNumberBuffers: 1,
                    mBuffers: AudioBuffer(
                        mNumberChannels: 1, mDataByteSize: UInt32(frames * MemoryLayout<Int16>.size), mData: scratch))
                var flags = AudioUnitRenderActionFlags()
                let status = getPlayoutData(&flags, timestamp, 0, UInt32(frames), &list)
                for i in 0..<frames {
                    out[done + i] = status == noErr ? Float(scratch[i]) / 32_768 : 0
                }
                done += frames
            }
            return noErr
        }
        engine.attach(node)
        engine.connect(node, to: engine.mainMixerNode, format: format)
        source = node
        // 이어폰을 꽂거나 빼면 엔진이 멈춘다. 다시 켠다
        configurationObserver = NotificationCenter.default.addObserver(
            forName: .AVAudioEngineConfigurationChange, object: engine, queue: nil
        ) { [weak self] _ in
            guard let self, self.isPlaying else { return }
            try? self.engine.start()
        }
        do {
            try engine.start()
        } catch {
            detachSource()
            return false
        }
        isPlaying = true
        return true
    }

    func stopPlayout() -> Bool {
        guard isPlaying else { return true }
        isPlaying = false
        engine.stop()
        detachSource()
        return true
    }

    func initializeRecording() -> Bool {
        isRecordingInitialized = true
        return true
    }

    func startRecording() -> Bool {
        isRecording = true
        return true
    }

    func stopRecording() -> Bool {
        isRecording = false
        return true
    }

    private func detachSource() {
        if let configurationObserver { NotificationCenter.default.removeObserver(configurationObserver) }
        configurationObserver = nil
        if let source { engine.detach(source) }
        source = nil
    }
}
#endif
