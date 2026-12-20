import Controllers
import Domain
import SwiftUI

/// 내 계정 화면: 회원 정보, 이메일 인증, 알림, 로그아웃.
/// 비밀번호 변경과 회원 탈퇴(App Store 5.1.1(v))는 한 단계 아래 화면에 둔다
struct AccountView: View {
    let session: SessionController
    let links: WebLinks
    @State private var controller: AccountController
    @State private var confirmsLogOut = false

    init(session: SessionController, links: WebLinks) {
        self.session = session
        self.links = links
        _controller = State(initialValue: AccountController(session: session))
    }

    var body: some View {
        Group {
            if controller.hasWithdrawn {
                WithdrawnView { controller.finishWithdrawal() }
            } else if let member = session.member {
                form(member)
            }
        }
        .navigationTitle("내 정보")
        .navigationDestination(for: AccountRoute.self) { route in
            switch route {
            case .password:
                PasswordScreen(controller: controller)
                    .navigationTitle("비밀번호 변경")
                    .navigationBarTitleDisplayMode(.inline)
            case .withdraw:
                Group {
                    if controller.hasWithdrawn {
                        WithdrawnView { controller.finishWithdrawal() }
                    } else if let member = session.member {
                        WithdrawScreen(controller: controller, isAdmin: member.isAdmin, links: links)
                    }
                }
                .navigationTitle("회원 탈퇴")
                .navigationBarTitleDisplayMode(.inline)
                .navigationBarBackButtonHidden(controller.hasWithdrawn)
            }
        }
    }

    private func form(_ member: Member) -> some View {
        Form {
            Section("회원 정보") {
                LabeledContent("이메일") {
                    HStack(spacing: 6) {
                        Text(member.email)
                        Text(member.isEmailVerified ? "인증됨" : "인증 전")
                            .font(.caption.bold())
                            .foregroundStyle(member.isEmailVerified ? Color.accentColor : Color.red)
                    }
                }
                LabeledContent("닉네임", value: member.nickname)
                NavigationLink("내 채널", value: ChannelRoute(nickname: member.nickname))
                NavigationLink("내 동영상", value: MyVideosRoute())
                NavigationLink("팔로우한 채널", value: FollowedChannelsRoute())
                NavigationLink("차단한 회원", value: BlockedUsersRoute())
            }

            if !member.isEmailVerified {
                VerificationSection(controller: controller)
            }

            PushSection()

            Section("계정") {
                NavigationLink("비밀번호 변경", value: AccountRoute.password)
                NavigationLink("회원 탈퇴", value: AccountRoute.withdraw)
            }

            Section {
                Button("로그아웃", role: .destructive) { confirmsLogOut = true }
                    .confirmationDialog("로그아웃할까요?", isPresented: $confirmsLogOut, titleVisibility: .visible) {
                        Button("로그아웃", role: .destructive) { Task { await controller.logOut() } }
                    }
            }
        }
    }
}

/// 내 정보 → 비밀번호 변경, 회원 탈퇴
enum AccountRoute: Hashable {
    case password, withdraw
}

private struct VerificationSection: View {
    let controller: AccountController

    var body: some View {
        Section {
            Text("인증하면 방송하고 동영상을 올리고 댓글을 쓸 수 있습니다. 메일이 없으면 스팸함도 확인해 주세요.")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            Button("인증 메일 다시 받기") { Task { await controller.resendVerificationMail() } }
                .disabled(controller.isSendingMail)
            Button("인증했어요") { Task { await controller.checkVerification() } }
        } header: {
            Text("이메일 인증")
        } footer: {
            if let notice = controller.verificationNotice {
                Text(notice.text).foregroundStyle(notice.isError ? Color.red : Color.secondary)
            }
        }
    }
}

/// 비밀번호 변경. 키보드의 다음으로 칸을 차례로 옮기고, 마지막 칸에서 누르면 바꾼다. 바꾸기 버튼은 화면 아래에 둔다
private struct PasswordScreen: View {
    @Bindable var controller: AccountController
    @FocusState private var focus: Field?

    private enum Field { case current, new, confirmation }

    var body: some View {
        Form {
            Section {
                AppSecureField("지금 비밀번호", text: $controller.currentPassword)
                    .textContentType(.password)
                    .focused($focus, equals: .current)
                    .submitLabel(.next)
                    .onSubmit { focus = .new }
                AppSecureField("새 비밀번호", text: $controller.newPassword)
                    .textContentType(.newPassword)
                    .focused($focus, equals: .new)
                    .submitLabel(.next)
                    .onSubmit { focus = .confirmation }
                AppSecureField("새 비밀번호 확인", text: $controller.newPasswordConfirmation)
                    .textContentType(.newPassword)
                    .focused($focus, equals: .confirmation)
                    .submitLabel(.done)
                    .onSubmit(change)
            } footer: {
                if let error = controller.newPasswordError ?? controller.newPasswordConfirmationError {
                    Text(error).foregroundStyle(.red)
                } else if let notice = controller.passwordNotice {
                    Text(notice.text).foregroundStyle(notice.isError ? Color.red : Color.secondary)
                } else {
                    Text("새 비밀번호는 8~64자")
                }
            }
        }
        .onAppear { focus = .current }
        .safeAreaInset(edge: .bottom) {
            BottomButton(
                title: controller.isChangingPassword ? "바꾸는 중…" : "비밀번호 바꾸기",
                role: nil, isEnabled: controller.canChangePassword, action: change)
        }
    }

    private func change() {
        guard controller.canChangePassword else { return }
        focus = nil
        Task { await controller.changePassword() }
    }
}

/// 회원 탈퇴. 탈퇴하기 버튼은 화면 아래에 둔다
private struct WithdrawScreen: View {
    @Bindable var controller: AccountController
    let isAdmin: Bool
    let links: WebLinks
    @FocusState private var passwordFocused: Bool

    var body: some View {
        Form {
            Section {
                if isAdmin {
                    Text("운영자 계정은 탈퇴할 수 없습니다. 먼저 운영자 역할을 해제해 주세요.")
                        .foregroundStyle(.secondary)
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("탈퇴하면 아래 것들이 바로 지워지고 되돌릴 수 없습니다.")
                        Group {
                            Text("• 계정(이메일, 닉네임). 같은 이메일로 다시 가입할 수는 있습니다")
                            Text("• 올린 동영상과 영상 파일, 내 방송 기록")
                            Text("• 내가 쓴 댓글, 그리고 내 동영상·방송에 다른 사람이 단 댓글")
                            Text("• 보내거나 받은 후원 기록 (상대방의 후원 내역에서도 사라집니다)")
                            Text("• 팔로우한 채널과 나를 팔로우한 기록, 차단한 회원 목록")
                            Text("• 내가 한 신고, 등록한 유튜브 키")
                            Text("• 모든 기기의 로그인")
                        }
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    }
                    Link("개인정보처리방침 보기", destination: links.privacy)
                    AppSecureField("비밀번호 확인", text: $controller.withdrawPassword)
                        .textContentType(.password)
                        .focused($passwordFocused)
                        .submitLabel(.done)
                    Toggle("위 내용이 모두 지워지고 되돌릴 수 없다는 것을 확인했습니다.", isOn: $controller.confirmsWithdrawal)
                        .toggleStyle(CheckboxToggleStyle())
                }
            } footer: {
                if let error = controller.withdrawError {
                    Text(error).foregroundStyle(.red)
                } else if !isAdmin {
                    Text("로그인할 수 없다면 \(links.contactEmail)로 요청해 주세요.")
                }
            }
        }
        .safeAreaInset(edge: .bottom) {
            if !isAdmin {
                BottomButton(
                    title: controller.isWithdrawing ? "탈퇴하는 중…" : "탈퇴하기", role: .destructive,
                    isEnabled: controller.canWithdraw
                ) {
                    passwordFocused = false
                    Task { await controller.withdraw() }
                }
            }
        }
    }
}

/// 화면 아래에 붙는 큰 버튼. 키보드가 올라오면 키보드 위로 따라 올라간다
private struct BottomButton: View {
    let title: String
    let role: ButtonRole?
    let isEnabled: Bool
    let action: () -> Void

    var body: some View {
        Button(role: role, action: action) {
            Text(title)
                .font(.headline)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
        }
        .buttonStyle(.borderedProminent)
        .tint(role == .destructive ? .red : .accentColor)
        .disabled(!isEnabled)
        .padding(.horizontal)
        .padding(.vertical, 10)
        .background(.bar)
    }
}

private struct WithdrawnView: View {
    let done: () -> Void

    var body: some View {
        ContentUnavailableView {
            Label("탈퇴했습니다", systemImage: "checkmark.circle")
        } description: {
            Text("계정과 기록을 모두 지웠습니다. 그동안 이용해 주셔서 감사합니다.")
        } actions: {
            Button("확인", action: done)
                .buttonStyle(.borderedProminent)
        }
    }
}

/// 이 기기의 방송 시작 알림 켜고 끄기. iOS 설정에서 꺼 두었으면 설정 앱을 연다
private struct PushSection: View {
    @Environment(PushController.self) private var push

    var body: some View {
        Section {
            switch push.permission {
            case nil:
                Text("확인하는 중…").foregroundStyle(.secondary)
            case .denied:
                Text("iOS 설정에서 Duse Live 알림이 꺼져 있습니다. 설정에서 알림을 허용하면 받을 수 있습니다.")
                Button("iOS 설정 열기") { push.openSettings() }
            case .notAsked, .allowed:
                Toggle("방송 시작 알림 받기", isOn: Binding(
                    get: { push.isEnabled && push.permission == .allowed },
                    set: { on in Task { await push.setEnabled(on) } }))
                    .disabled(push.isBusy)
            }
        } header: {
            Text("알림")
        } footer: {
            Text("팔로우한 채널이 방송을 시작하면 이 기기로 알림을 보냅니다.")
        }
        .task { await push.refreshPermission() }
    }
}

/// 체크박스 모양의 Toggle. iOS에는 기본 체크박스 스타일이 없다. 글을 눌러도 바뀐다
private struct CheckboxToggleStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button {
            configuration.isOn.toggle()
        } label: {
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Image(systemName: configuration.isOn ? "checkmark.square.fill" : "square")
                    .font(.title3)
                    .foregroundStyle(configuration.isOn ? Color.accentColor : Color.secondary)
                configuration.label
                    .foregroundStyle(.primary)
                    .multilineTextAlignment(.leading)
            }
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(configuration.isOn ? .isSelected : [])
    }
}
