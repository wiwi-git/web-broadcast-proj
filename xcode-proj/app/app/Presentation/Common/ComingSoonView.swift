import SwiftUI

/// 아직 만들지 않은 탭의 자리. 이슈 번호는 .scratch/native-ios/issues/
struct ComingSoonView: View {
    let title: LocalizedStringKey
    let issue: String

    var body: some View {
        NavigationStack {
            ContentUnavailableView(
                "준비 중",
                systemImage: "hammer",
                description: Text("네이티브 앱으로 옮기는 중입니다. (이슈 \(issue))")
            )
            .navigationTitle(title)
        }
    }
}
