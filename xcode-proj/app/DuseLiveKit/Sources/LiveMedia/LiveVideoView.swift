#if canImport(UIKit)
import SwiftUI
import UIKit
import WebRTC

/// WHEPPlayer가 받은 영상을 그린다. 영상 비율은 유지하고 남는 곳은 검게 둔다
public struct LiveVideoView: UIViewRepresentable {
    let player: WHEPPlayer

    public init(player: WHEPPlayer) {
        self.player = player
    }

    public func makeUIView(context: Context) -> RTCMTLVideoView {
        let view = RTCMTLVideoView()
        view.videoContentMode = .scaleAspectFit
        view.backgroundColor = .black
        return view
    }

    public func updateUIView(_ view: RTCMTLVideoView, context: Context) {
        let track = player.videoTrack
        guard context.coordinator.track !== track else { return }
        context.coordinator.track?.remove(view)
        track?.add(view)
        context.coordinator.track = track
    }

    public static func dismantleUIView(_ view: RTCMTLVideoView, coordinator: Coordinator) {
        coordinator.track?.remove(view)
        coordinator.track = nil
    }

    public func makeCoordinator() -> Coordinator { Coordinator() }

    /// 지금 그리고 있는 트랙. 다시 붙으면 새 트랙으로 바꿔 단다
    public final class Coordinator {
        var track: RTCVideoTrack?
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
