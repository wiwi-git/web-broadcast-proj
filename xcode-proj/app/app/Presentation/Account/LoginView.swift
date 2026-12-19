import Controllers
import SwiftUI

/// 로그인 화면. 회원가입은 여기서 넘어간다
struct LoginView: View {
    let session: SessionController
    let links: WebLinks
    @State private var controller: LoginController

    init(session: SessionController, links: WebLinks) {
        self.session = session
        self.links = links
        _controller = State(initialValue: LoginController(session: session))
    }

    private enum Field { case email, password }
    @FocusState private var focus: Field?

    var body: some View {
        Form {
            Section {
                TextField("이메일", text: $controller.email)
                    .textContentType(.username)
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($focus, equals: .email)
                    .submitLabel(.next)
                    .onSubmit { focus = .password }
                SecureField("비밀번호", text: $controller.password)
                    .textContentType(.password)
                    .focused($focus, equals: .password)
                    .submitLabel(.go)
                    .onSubmit { Task { await controller.submit() } }
            } footer: {
                if let message = controller.errorMessage {
                    Text(message).foregroundStyle(.red)
                }
            }

            Section {
                Button {
                    Task { await controller.submit() }
                } label: {
                    Text(controller.isSubmitting ? "로그인 중…" : "로그인")
                        .frame(maxWidth: .infinity)
                }
                .disabled(!controller.canSubmit)
            }

            Section {
                Link("비밀번호를 잊으셨나요?", destination: links.forgotPassword)
                NavigationLink("아직 회원이 아니신가요? 회원가입") {
                    SignUpView(session: session, links: links)
                }
            }
        }
        .navigationTitle("로그인")
    }
}
