import AVKit
import Domain
import SwiftUI

/// AVPlayerViewController를 그대로 쓴다. 시스템 재생 조작, 전체 화면, PiP(화면 속 화면)가 따라온다.
/// 앱을 나가도 소리가 이어지는 것은 Info.plist의 UIBackgroundModes(audio)와 DuseLiveApp의 오디오 세션 설정 덕이다
struct VideoPlayerView: UIViewControllerRepresentable {
    let player: AVPlayer

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let controller = AVPlayerViewController()
        controller.player = player
        controller.allowsPictureInPicturePlayback = true
        // 재생 중에 앱을 나가면 PiP로 이어 본다
        controller.canStartPictureInPictureAutomaticallyFromInline = true
        return controller
    }

    func updateUIViewController(_ controller: AVPlayerViewController, context: Context) {
        if controller.player !== player { controller.player = player }
    }
}

extension AVPlayerItem {
    /// 고른 화질을 넘지 않게 한다. nil(자동)이면 제한을 푼다.
    /// AVPlayer는 HLS 화질을 직접 고르게 하지 않으므로, 해상도와 비트레이트 상한으로 그 화질에 묶는다
    func limit(to quality: VideoQuality?) {
        if let quality {
            preferredMaximumResolution = CGSize(width: quality.width, height: quality.height)
            preferredPeakBitRate = Double(quality.bandwidth)
        } else {
            preferredMaximumResolution = .zero
            preferredPeakBitRate = 0
        }
    }
}
