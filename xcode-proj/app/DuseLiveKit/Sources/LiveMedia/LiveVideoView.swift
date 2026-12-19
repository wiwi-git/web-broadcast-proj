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
