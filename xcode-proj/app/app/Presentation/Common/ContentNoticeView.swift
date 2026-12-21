import SwiftUI

/// 첫 실행 안내. 회원이 올린 콘텐츠를 보여 준다는 것을 알리고 확인을 받는다 (지금 앱 components/content_notice.rs와 같은 문구).
/// 확인하면 기기에 기록하고 다시 묻지 않는다. 안내 내용을 바꾸면 키의 버전을 올려 다시 묻는다
struct ContentNoticeView: View {
    static let storageKey = "content-notice-v1"
    let terms: URL
    let accept: () -> Void

    /// 글과 버튼을 합친 높이. 시트를 이 높이로 띄운다. 작은 화면(아이폰 SE)에서 반 화면 시트가 버튼을 가리던 문제
    @State private var contentHeight: CGFloat = 0

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Duse Live를 시작하기 전에").font(.title2.bold())
                Text("Duse Live는 회원이 직접 올린 **라이브 방송, 동영상, 채팅**을 보여 줍니다.")
                Text("운영자가 미리 검토하지 않으므로 일부 콘텐츠가 불쾌하거나 어린이에게 적합하지 않을 수 있습니다.")
                Text("이용약관이나 커뮤니티 가이드라인을 어기는 콘텐츠는 **신고**로 알려 주세요. 운영자가 확인하고 내립니다. 불쾌한 회원은 **차단**할 수 있습니다.")
                Link("이용약관 보기", destination: terms)
            }
            .padding([.horizontal, .top], 24)
            .padding(.bottom, 8)
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { contentHeight = $0 }
        }
        .scrollBounceBehavior(.basedOnSize)
        // 버튼은 스크롤 밖 아래에 붙여 시트 높이와 상관없이 늘 보이게 한다
        .safeAreaInset(edge: .bottom) {
            Button {
                accept()
            } label: {
                Text("확인하고 시작").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            .padding(.horizontal, 24)
            .padding(.vertical, 16)
        }
        .interactiveDismissDisabled()
        .presentationDetents(contentHeight > 0 ? [.height(contentHeight + Self.buttonAreaHeight)] : [.large])
    }

    /// 아래 버튼 영역(큰 버튼 + 위아래 여백)과 시트 손잡이 몫
    private static let buttonAreaHeight: CGFloat = 110
}
