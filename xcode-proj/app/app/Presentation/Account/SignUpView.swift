import Controllers
import SwiftUI

/// 회원가입 화면. 가입하면 바로 로그인되고 탭이 내 계정 화면으로 바뀐다
struct SignUpView: View {
    let links: WebLinks
    @State private var controller: SignUpController
    /// Return을 누르면 다음 칸으로 간다 (실기기 확인 12-21: 다음 칸으로 가지 않고 키보드가 닫혔다)
    @FocusState private var focus: Field?

    private enum Field { case email, password, confirmation, nickname }

    init(session: SessionController, links: WebLinks) {
        self.links = links
        _controller = State(initialValue: SignUpController(session: session))
    }

    var body: some View {
        Form {
            Section {
                AppTextField("이메일", text: $controller.email)
                    .textContentType(.username)
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focus, equals: .email)
                    .submitLabel(.next)
                    .onSubmit { focus = .password }
            } footer: {
                FieldHint(error: controller.emailError,
                          hint: "로그인할 때 씁니다. 가입하면 인증 메일을 보냅니다. 다른 회원에게는 보이지 않습니다.")
            }

            Section {
                AppSecureField("비밀번호", text: $controller.password)
                    .textContentType(.newPassword)
                    .focused($focus, equals: .password)
                    .submitLabel(.next)
                    .onSubmit { focus = .confirmation }
                AppSecureField("비밀번호 확인", text: $controller.passwordConfirmation)
                    .textContentType(.newPassword)
                    .focused($focus, equals: .confirmation)
                    .submitLabel(.next)
                    .onSubmit { focus = .nickname }
            } footer: {
                FieldHint(error: controller.passwordError ?? controller.confirmationError, hint: "8~64자")
            }

            Section {
                AppTextField("닉네임", text: $controller.nickname)
                    .textContentType(.nickname)
                    .textInputAutocapitalization(.never)
                    .focused($focus, equals: .nickname)
                    .submitLabel(.done)
                    .onSubmit { focus = nil }
            } footer: {
                FieldHint(error: controller.nicknameError,
                          hint: "방송과 댓글에 보이는 이름입니다. 다른 회원과 겹칠 수 없습니다. 2~20자")
            }

            Section {
                Toggle(isOn: $controller.agreesToTerms) {
                    Text("만 14세 이상이며 이용약관과 개인정보처리방침에 동의합니다. (필수)")
                }
                Link("이용약관 보기", destination: links.terms)
                Link("개인정보처리방침 보기", destination: links.privacy)
            }

            Section {
                Button {
                    Task { await controller.submit() }
                } label: {
                    Text(controller.isSubmitting ? "가입 중…" : "가입하기")
                        .frame(maxWidth: .infinity)
                }
                .disabled(!controller.canSubmit)
            } footer: {
                if let message = controller.errorMessage {
                    Text(message).foregroundStyle(.red)
                }
            }
        }
        .navigationTitle("회원가입")
    }
}

/// 칸 아래 안내. 오류가 있으면 안내 대신 빨간 오류를 보인다
struct FieldHint: View {
    let error: String?
    let hint: String

    var body: some View {
        Text(error ?? hint)
            .foregroundStyle(error == nil ? Color.secondary : Color.red)
    }
}
