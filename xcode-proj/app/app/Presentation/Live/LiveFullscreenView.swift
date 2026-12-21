import LiveMedia
import SwiftUI
import UIKit

/// 라이브 전체화면. 열면 가로로 돌리고, 닫으면 세로로 돌아간다(앱의 다른 화면은 세로만)
struct LiveFullscreenView: View {
    let player: WHEPPlayer
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.black.ignoresSafeArea()
            LiveVideoView(player: player).ignoresSafeArea()
            Button {
                dismiss()
            } label: {
                Image(systemName: "arrow.down.right.and.arrow.up.left")
                    .font(.title3.bold())
                    .foregroundStyle(.white)
                    .padding(12)
                    .background(.black.opacity(0.5), in: .circle)
            }
            .accessibilityLabel("전체화면 닫기")
            .padding()
        }
        .statusBarHidden()
        .persistentSystemOverlays(.hidden)
        .background(SceneOrientation(mask: .landscape))
    }
}

/// 이 화면이 떠 있는 동안 창의 방향을 바꾼다. 사라지면 세로로 돌려놓는다
private struct SceneOrientation: UIViewControllerRepresentable {
    let mask: UIInterfaceOrientationMask

    func makeUIViewController(context: Context) -> Controller { Controller(mask: mask) }
    func updateUIViewController(_ controller: Controller, context: Context) {}

    final class Controller: UIViewController {
        let mask: UIInterfaceOrientationMask

        init(mask: UIInterfaceOrientationMask) {
            self.mask = mask
            super.init(nibName: nil, bundle: nil)
        }

        required init?(coder: NSCoder) { fatalError() }

        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            apply(mask)
        }

        override func viewWillDisappear(_ animated: Bool) {
            super.viewWillDisappear(animated)
            apply(.portrait)
        }

        private func apply(_ mask: UIInterfaceOrientationMask) {
            OrientationLock.mask = mask
            guard let scene = view.window?.windowScene else { return }
            scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
            scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask))
        }
    }
}

/// 앱이 허용하는 화면 방향. 평소에는 세로만, 라이브 전체화면일 때는 가로, 동영상 전체화면일 때는 세로·가로 (AppDelegate가 읽는다)
@MainActor
enum OrientationLock {
    static var mask: UIInterfaceOrientationMask = .portrait
}
