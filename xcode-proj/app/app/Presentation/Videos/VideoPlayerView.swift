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
        controller.delegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ controller: AVPlayerViewController, context: Context) {
        if controller.player !== player { controller.player = player }
    }

    func makeCoordinator() -> FullscreenRotation { FullscreenRotation() }

    /// 앱은 평소 세로만 허용한다(OrientationLock). 시스템 전체화면 동안만 가로도 허용해 폰을 돌리는 대로 따라 돌고,
    /// 전체화면을 닫으면 다시 세로로 돌린다. 라이브는 LiveFullscreenView가 같은 일을 한다
    final class FullscreenRotation: NSObject, AVPlayerViewControllerDelegate {
        func playerViewController(
            _ playerViewController: AVPlayerViewController,
            willBeginFullScreenPresentationWithAnimationCoordinator coordinator: any UIViewControllerTransitionCoordinator
        ) {
            apply(.allButUpsideDown, from: playerViewController, rotate: false)
        }

        func playerViewController(
            _ playerViewController: AVPlayerViewController,
            willEndFullScreenPresentationWithAnimationCoordinator coordinator: any UIViewControllerTransitionCoordinator
        ) {
            coordinator.animate(alongsideTransition: nil) { context in
                // 끌어내리다 취소하면 전체화면이 그대로 남는다
                guard !context.isCancelled else { return }
                self.apply(.portrait, from: playerViewController, rotate: true)
            }
        }

        @MainActor
        private func apply(_ mask: UIInterfaceOrientationMask, from controller: UIViewController, rotate: Bool) {
            OrientationLock.mask = mask
            guard let scene = controller.view.window?.windowScene else { return }
            scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
            controller.presentedViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
            if rotate { scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) }
        }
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
