import SwiftUI
import UIKit

/// 앱의 모든 글자 입력칸. 키보드 바로 위에 닫기(✓) 막대가 붙는다 (실기기 확인 12-20: 사파리처럼 등록하지 않아도
/// 키보드를 내릴 수 있어야 한다). 네이티브 입력칸은 사파리와 달리 이 막대가 기본으로 없어서 여기서 단다.
/// 쓰는 법은 TextField와 같고, textContentType·lineLimit·onSubmit·focused 같은 수식어도 그대로 붙인다
struct AppTextField: View {
    private let title: String
    @Binding private var text: String
    private let axis: Axis

    init(_ title: String, text: Binding<String>, axis: Axis = .horizontal) {
        self.title = title
        _text = text
        self.axis = axis
    }

    var body: some View {
        TextField(title, text: $text, axis: axis)
            .keyboardCloseBar()
    }
}

/// 비밀번호 입력칸. AppTextField와 같이 키보드 위에 닫기 막대가 붙는다
struct AppSecureField: View {
    private let title: String
    @Binding private var text: String

    init(_ title: String, text: Binding<String>) {
        self.title = title
        _text = text
    }

    var body: some View {
        SecureField(title, text: $text)
            .keyboardCloseBar()
    }
}

private struct KeyboardCloseBar: ViewModifier {
    @FocusState private var isFocused: Bool

    func body(content: Content) -> some View {
        content
            .focused($isFocused)
            .toolbar {
                // 한 화면에 입력칸이 여럿이어도 막대가 겹치지 않게, 지금 입력 중인 칸만 단추를 단다
                if isFocused {
                    ToolbarItemGroup(placement: .keyboard) {
                        Spacer()
                        Button {
                            isFocused = false
                        } label: {
                            Image(systemName: "checkmark")
                        }
                        .accessibilityLabel("키보드 닫기")
                    }
                }
            }
    }
}

private extension View {
    func keyboardCloseBar() -> some View { modifier(KeyboardCloseBar()) }
}

/// 지금 입력 중인 칸의 키보드를 내린다 (댓글을 등록한 뒤 등)
@MainActor
func dismissKeyboard() {
    UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
}
