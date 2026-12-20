#if canImport(UIKit)
import AVFoundation
import AVKit
import CoreImage
import SwiftUI
import UIKit
import WebRTC

/// WHEPPlayer가 받은 영상을 그린다. 영상 비율은 유지하고 남는 곳은 검게 둔다.
///
/// iOS PiP(화면 속 화면)는 AVPlayer나 AVSampleBufferDisplayLayer에 그린 영상만 띄울 수 있다. 그래서 WebRTC 프레임을
/// CMSampleBuffer로 바꿔 AVSampleBufferDisplayLayer에 넣는다(예전 RTCMTLVideoView는 PiP를 지원하지 않았다).
/// allowsPictureInPicture면 왼쪽 위 PiP 버튼을 두고, 재생 중에 앱을 나가면 저절로 PiP로 이어진다
public struct LiveVideoView: UIViewRepresentable {
    let player: WHEPPlayer
    let allowsPictureInPicture: Bool

    public init(player: WHEPPlayer, allowsPictureInPicture: Bool = false) {
        self.player = player
        self.allowsPictureInPicture = allowsPictureInPicture
    }

    public func makeUIView(context: Context) -> SampleBufferVideoView {
        SampleBufferVideoView(allowsPictureInPicture: allowsPictureInPicture)
    }

    public func updateUIView(_ view: SampleBufferVideoView, context: Context) {
        let track = player.videoTrack
        guard context.coordinator.track !== track else { return }
        context.coordinator.track?.remove(view.frames)
        if track == nil { view.frames.clear() }
        track?.add(view.frames)
        context.coordinator.track = track
    }

    public static func dismantleUIView(_ view: SampleBufferVideoView, coordinator: Coordinator) {
        coordinator.track?.remove(view.frames)
        coordinator.track = nil
    }

    public func makeCoordinator() -> Coordinator { Coordinator() }

    /// 지금 그리고 있는 트랙. 다시 붙으면 새 트랙으로 바꿔 단다
    public final class Coordinator {
        var track: RTCVideoTrack?
    }
}

/// AVSampleBufferDisplayLayer를 layer로 쓰는 영상 판과 PiP
public final class SampleBufferVideoView: UIView {
    override public class var layerClass: AnyClass { AVSampleBufferDisplayLayer.self }

    private var displayLayer: AVSampleBufferDisplayLayer {
        // layerClass가 AVSampleBufferDisplayLayer이므로 항상 성공한다
        layer as! AVSampleBufferDisplayLayer // swiftlint:disable:this force_cast
    }

    let frames: SampleBufferFrames
    private let playback = LivePictureInPicturePlayback()
    private var pictureInPicture: AVPictureInPictureController?
    private var possibleObservation: NSKeyValueObservation?
    private let pipButton = UIButton(type: .system)
    /// 멈춤 안내: 반투명 상자 안의 글자
    private let stallNotice = UIView()
    private let stallText = UILabel()
    private var stallTimer: Timer?

    init(allowsPictureInPicture: Bool) {
        frames = SampleBufferFrames()
        super.init(frame: .zero)
        backgroundColor = .black
        displayLayer.videoGravity = .resizeAspect
        frames.attach(displayLayer.sampleBufferRenderer)
        setUpStallNotice()
        if allowsPictureInPicture, AVPictureInPictureController.isPictureInPictureSupported() {
            setUpPictureInPicture()
        }
    }

    private func setUpStallNotice() {
        stallText.text = "방송 화면이 잠시 멈췄습니다.\n방송자가 돌아오면 이어집니다."
        stallText.numberOfLines = 0
        stallText.textAlignment = .center
        stallText.font = .preferredFont(forTextStyle: .footnote)
        stallText.adjustsFontForContentSizeCategory = true
        stallText.textColor = .white
        stallText.translatesAutoresizingMaskIntoConstraints = false
        stallNotice.addSubview(stallText)
        stallNotice.backgroundColor = UIColor.black.withAlphaComponent(0.6)
        stallNotice.layer.cornerRadius = 10
        stallNotice.isHidden = true
        stallNotice.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stallNotice)
        NSLayoutConstraint.activate([
            stallText.leadingAnchor.constraint(equalTo: stallNotice.leadingAnchor, constant: 14),
            stallText.trailingAnchor.constraint(equalTo: stallNotice.trailingAnchor, constant: -14),
            stallText.topAnchor.constraint(equalTo: stallNotice.topAnchor, constant: 10),
            stallText.bottomAnchor.constraint(equalTo: stallNotice.bottomAnchor, constant: -10),
            stallNotice.centerXAnchor.constraint(equalTo: centerXAnchor),
            stallNotice.centerYAnchor.constraint(equalTo: centerYAnchor),
            stallNotice.widthAnchor.constraint(lessThanOrEqualTo: widthAnchor, constant: -24),
        ])
    }

    /// 화면에 붙어 있는 동안만 1초마다 멈춤을 확인한다
    override public func didMoveToWindow() {
        super.didMoveToWindow()
        stallTimer?.invalidate()
        stallTimer = nil
        guard window != nil else { return }
        stallTimer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.updateStallNotice() }
        }
    }

    private func updateStallNotice() {
        let stalled = FrameStall.isStalled(lastFrameAt: frames.lastFrameAt, now: .now)
        guard stallNotice.isHidden == stalled else { return }
        stallNotice.isHidden = !stalled
        if stalled { UIAccessibility.post(notification: .announcement, argument: stallText.text) }
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError() }

    private func setUpPictureInPicture() {
        let source = AVPictureInPictureController.ContentSource(
            sampleBufferDisplayLayer: displayLayer, playbackDelegate: playback)
        let controller = AVPictureInPictureController(contentSource: source)
        // 재생 중에 홈으로 나가면 PiP로 이어 본다 (동영상의 AVPlayerViewController와 같다)
        controller.canStartPictureInPictureAutomaticallyFromInline = true
        // 라이브라 되감기·건너뛰기 단추가 없다
        controller.requiresLinearPlayback = true
        pictureInPicture = controller

        pipButton.setImage(UIImage(systemName: "pip.enter"), for: .normal)
        pipButton.tintColor = .white
        pipButton.backgroundColor = UIColor.black.withAlphaComponent(0.5)
        pipButton.layer.cornerRadius = 18
        pipButton.accessibilityLabel = "화면 속 화면으로 보기"
        pipButton.isHidden = true
        pipButton.addTarget(self, action: #selector(togglePictureInPicture), for: .touchUpInside)
        pipButton.translatesAutoresizingMaskIntoConstraints = false
        addSubview(pipButton)
        NSLayoutConstraint.activate([
            pipButton.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 10),
            pipButton.topAnchor.constraint(equalTo: topAnchor, constant: 10),
            pipButton.widthAnchor.constraint(equalToConstant: 36),
            pipButton.heightAnchor.constraint(equalToConstant: 36),
        ])
        // 영상이 들어와야 PiP를 띄울 수 있다
        possibleObservation = controller.observe(\.isPictureInPicturePossible, options: [.initial, .new]) {
            [weak self] controller, _ in
            let possible = controller.isPictureInPicturePossible
            Task { @MainActor in self?.pipButton.isHidden = !possible }
        }
    }

    @objc private func togglePictureInPicture() {
        guard let pictureInPicture else { return }
        if pictureInPicture.isPictureInPictureActive {
            pictureInPicture.stopPictureInPicture()
        } else {
            pictureInPicture.startPictureInPicture()
        }
    }
}

/// 라이브 PiP의 재생 상태. 멈추거나 되감을 수 없는 끝없는 영상으로 알린다
private final class LivePictureInPicturePlayback: NSObject, AVPictureInPictureSampleBufferPlaybackDelegate,
    @unchecked Sendable
{
    func pictureInPictureController(_ controller: AVPictureInPictureController, setPlaying playing: Bool) {}

    func pictureInPictureControllerTimeRangeForPlayback(_ controller: AVPictureInPictureController) -> CMTimeRange {
        CMTimeRange(start: .negativeInfinity, duration: .positiveInfinity)
    }

    func pictureInPictureControllerIsPlaybackPaused(_ controller: AVPictureInPictureController) -> Bool { false }

    func pictureInPictureController(
        _ controller: AVPictureInPictureController, didTransitionToRenderSize newRenderSize: CMVideoDimensions
    ) {}

    func pictureInPictureController(
        _ controller: AVPictureInPictureController, skipByInterval skipInterval: CMTime,
        completion completionHandler: @escaping @Sendable () -> Void
    ) {
        completionHandler()
    }
}

/// WebRTC가 디코딩 스레드에서 넘기는 프레임을 CMSampleBuffer로 바꿔 넣는다.
/// 하드웨어 디코딩(H.264)은 CVPixelBuffer로 오고, 소프트웨어 디코딩(VP8 등)은 I420이라 NV12로 옮겨 담는다.
/// 앱 송출(RTCCameraVideoCapturer)처럼 회전 정보가 붙은 프레임은 돌려서 넣는다
final class SampleBufferFrames: NSObject, RTCVideoRenderer, @unchecked Sendable {
    private let lock = NSLock()
    private var renderer: AVSampleBufferVideoRenderer?
    private var nv12Pool: (pool: CVPixelBufferPool, width: Int, height: Int)?
    private var rotatedPool: (pool: CVPixelBufferPool, width: Int, height: Int)?
    private lazy var ciContext = CIContext()
    private var lastFrame: Date?

    /// 마지막으로 화면을 받은 때. 트랙이 없어지면 nil
    var lastFrameAt: Date? { lock.withLock { lastFrame } }

    func attach(_ renderer: AVSampleBufferVideoRenderer) {
        lock.withLock { self.renderer = renderer }
    }

    /// 트랙이 없어지면 마지막 장면을 지운다
    func clear() {
        let renderer = lock.withLock {
            lastFrame = nil
            return renderer
        }
        renderer?.flush(removingDisplayedImage: true, completionHandler: nil)
    }

    func setSize(_ size: CGSize) {}

    func renderFrame(_ frame: RTCVideoFrame?) {
        guard let frame, let renderer = lock.withLock({ () -> AVSampleBufferVideoRenderer? in
            lastFrame = .now
            return renderer
        }) else { return }
        guard let source = pixelBuffer(of: frame.buffer) else { return }
        guard let upright = rotated(source, by: frame.rotation) else { return }
        guard let sample = Self.sampleBuffer(upright) else { return }
        if renderer.status == .failed { renderer.flush() }
        if renderer.isReadyForMoreMediaData { renderer.enqueue(sample) }
    }

    // MARK: 프레임 → CVPixelBuffer

    private func pixelBuffer(of buffer: RTCVideoFrameBuffer) -> CVPixelBuffer? {
        if let native = buffer as? RTCCVPixelBuffer { return native.pixelBuffer }
        let i420 = buffer.toI420()
        let width = Int(i420.width), height = Int(i420.height)
        guard let out = makeBuffer(&nv12Pool, width: width, height: height,
                                   format: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange) else { return nil }
        CVPixelBufferLockBaseAddress(out, [])
        defer { CVPixelBufferUnlockBaseAddress(out, []) }
        guard let yDest = CVPixelBufferGetBaseAddressOfPlane(out, 0),
              let uvDest = CVPixelBufferGetBaseAddressOfPlane(out, 1) else { return nil }
        let yStride = CVPixelBufferGetBytesPerRowOfPlane(out, 0)
        let uvStride = CVPixelBufferGetBytesPerRowOfPlane(out, 1)
        for row in 0..<height {
            memcpy(yDest + row * yStride, i420.dataY + row * Int(i420.strideY), width)
        }
        let chromaWidth = Int(i420.chromaWidth), chromaHeight = Int(i420.chromaHeight)
        let uvRows = uvDest.assumingMemoryBound(to: UInt8.self)
        for row in 0..<chromaHeight {
            let u = i420.dataU + row * Int(i420.strideU)
            let v = i420.dataV + row * Int(i420.strideV)
            let line = uvRows + row * uvStride
            for column in 0..<chromaWidth {
                line[column * 2] = u[column]
                line[column * 2 + 1] = v[column]
            }
        }
        return out
    }

    private func rotated(_ buffer: CVPixelBuffer, by rotation: RTCVideoRotation) -> CVPixelBuffer? {
        let orientation: CGImagePropertyOrientation
        switch rotation {
        case ._90: orientation = .right
        case ._180: orientation = .down
        case ._270: orientation = .left
        default: return buffer
        }
        let image = CIImage(cvPixelBuffer: buffer).oriented(orientation)
        let width = Int(image.extent.width), height = Int(image.extent.height)
        guard let out = makeBuffer(&rotatedPool, width: width, height: height, format: kCVPixelFormatType_32BGRA)
        else { return nil }
        ciContext.render(image.transformed(by: .init(translationX: -image.extent.minX, y: -image.extent.minY)), to: out)
        return out
    }

    private func makeBuffer(
        _ pool: inout (pool: CVPixelBufferPool, width: Int, height: Int)?, width: Int, height: Int, format: OSType
    ) -> CVPixelBuffer? {
        if pool?.width != width || pool?.height != height {
            let attributes: [CFString: Any] = [
                kCVPixelBufferPixelFormatTypeKey: format,
                kCVPixelBufferWidthKey: width,
                kCVPixelBufferHeightKey: height,
                kCVPixelBufferIOSurfacePropertiesKey: [:] as [CFString: Any],
            ]
            var created: CVPixelBufferPool?
            CVPixelBufferPoolCreate(nil, nil, attributes as CFDictionary, &created)
            guard let created else { return nil }
            pool = (created, width, height)
        }
        guard let pool else { return nil }
        var out: CVPixelBuffer?
        CVPixelBufferPoolCreatePixelBuffer(nil, pool.pool, &out)
        return out
    }

    // MARK: CVPixelBuffer → CMSampleBuffer

    private static func sampleBuffer(_ pixelBuffer: CVPixelBuffer) -> CMSampleBuffer? {
        var format: CMVideoFormatDescription?
        CMVideoFormatDescriptionCreateForImageBuffer(
            allocator: nil, imageBuffer: pixelBuffer, formatDescriptionOut: &format)
        guard let format else { return nil }
        var timing = CMSampleTimingInfo(
            duration: .invalid, presentationTimeStamp: CMClockGetTime(CMClockGetHostTimeClock()), decodeTimeStamp: .invalid)
        var sample: CMSampleBuffer?
        CMSampleBufferCreateReadyWithImageBuffer(
            allocator: nil, imageBuffer: pixelBuffer, formatDescription: format, sampleTiming: &timing,
            sampleBufferOut: &sample)
        guard let sample else { return nil }
        // 라이브라 시각을 맞추지 않고 받는 대로 바로 보여 준다
        if let attachments = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: true),
           CFArrayGetCount(attachments) > 0
        {
            let first = unsafeBitCast(CFArrayGetValueAtIndex(attachments, 0), to: CFMutableDictionary.self)
            CFDictionarySetValue(
                first, Unmanaged.passUnretained(kCMSampleAttachmentKey_DisplayImmediately).toOpaque(),
                Unmanaged.passUnretained(kCFBooleanTrue).toOpaque())
        }
        return sample
    }
}
#endif

#if canImport(UIKit)
/// 송출 전·중의 카메라 미리보기. 앞 카메라는 거울처럼 보여 준다 (보내는 영상은 뒤집지 않는다)
public struct LocalPreviewView: UIViewRepresentable {
    let publisher: WHIPPublisher

    public init(publisher: WHIPPublisher) {
        self.publisher = publisher
    }

    public func makeUIView(context: Context) -> RTCMTLVideoView {
        let view = RTCMTLVideoView()
        view.videoContentMode = .scaleAspectFill
        view.backgroundColor = .black
        view.clipsToBounds = true
        return view
    }

    public func updateUIView(_ view: RTCMTLVideoView, context: Context) {
        view.transform = publisher.position == .front ? CGAffineTransform(scaleX: -1, y: 1) : .identity
        let track = publisher.videoTrack
        guard context.coordinator.track !== track else { return }
        context.coordinator.track?.remove(view)
        track?.add(view)
        context.coordinator.track = track
    }

    public static func dismantleUIView(_ view: RTCMTLVideoView, coordinator: LiveVideoView.Coordinator) {
        coordinator.track?.remove(view)
        coordinator.track = nil
    }

    public func makeCoordinator() -> LiveVideoView.Coordinator { LiveVideoView.Coordinator() }
}
#endif
