import Domain
import Foundation
import Observation

/// 로그인 화면
@MainActor
@Observable
public final class LoginController {
    public var email = ""
    public var password = ""
    public private(set) var isSubmitting = false
    public private(set) var errorMessage: String?

    @ObservationIgnored private let session: SessionController

    public init(session: SessionController) {
        self.session = session
    }

    public var canSubmit: Bool {
        !isSubmitting && !email.trimmingCharacters(in: .whitespaces).isEmpty && !password.isEmpty
    }

    public func submit() async {
        guard canSubmit else { return }
        isSubmitting = true
        errorMessage = nil
        defer { isSubmitting = false }
        do {
            let member = try await session.repository.logIn(
                email: email.trimmingCharacters(in: .whitespaces), password: password)
            password = ""
            session.signedIn(as: member)
        } catch .unauthorized {
            // 로그인 실패는 401이다(ApiExceptionHandler.loginFailed). 아이디가 없는 것과 비밀번호가 틀린 것을 나누지 않는다
            errorMessage = "이메일 또는 비밀번호가 올바르지 않습니다."
        } catch {
            errorMessage = ErrorMessage.text(for: error)
        }
    }
}

/// 회원가입 화면. 칸마다의 오류는 입력하는 동안 바로 보여 주고, 서버가 거절한 이유는 보낸 뒤에 보여 준다
@MainActor
@Observable
public final class SignUpController {
    public var email = ""
    public var password = ""
    public var passwordConfirmation = ""
    public var nickname = ""
    public var agreesToTerms = false
    public private(set) var isSubmitting = false
    public private(set) var errorMessage: String?

    @ObservationIgnored private let session: SessionController

    public init(session: SessionController) {
        self.session = session
    }

    private var trimmedEmail: String { email.trimmingCharacters(in: .whitespaces) }
    private var trimmedNickname: String { nickname.trimmingCharacters(in: .whitespaces) }

    public var emailError: String? {
        !trimmedEmail.isEmpty && !AccountRules.isValidEmail(trimmedEmail) ? "이메일 주소 형식이 아닙니다." : nil
    }

    public var passwordError: String? {
        !password.isEmpty && !AccountRules.passwordLength.contains(password.count)
            ? "비밀번호는 \(AccountRules.passwordLength.lowerBound)~\(AccountRules.passwordLength.upperBound)자로 정해 주세요." : nil
    }

    public var confirmationError: String? {
        !passwordConfirmation.isEmpty && passwordConfirmation != password ? "비밀번호가 서로 다릅니다." : nil
    }

    public var nicknameError: String? {
        !trimmedNickname.isEmpty && !AccountRules.nicknameLength.contains(trimmedNickname.count)
            ? "닉네임은 \(AccountRules.nicknameLength.lowerBound)~\(AccountRules.nicknameLength.upperBound)자로 정해 주세요." : nil
    }

    public var canSubmit: Bool {
        !isSubmitting && AccountRules.isValidEmail(trimmedEmail)
            && AccountRules.passwordLength.contains(password.count) && passwordConfirmation == password
            && AccountRules.nicknameLength.contains(trimmedNickname.count) && agreesToTerms
    }

    public func submit() async {
        guard canSubmit else { return }
        isSubmitting = true
        errorMessage = nil
        defer { isSubmitting = false }
        let form = SignUpForm(email: trimmedEmail, password: password, nickname: trimmedNickname, agreesToTerms: agreesToTerms)
        do {
            session.signedIn(as: try await session.repository.signUp(form))
        } catch {
            // 이미 쓰는 이메일·닉네임 등은 서버 문구(detail)로 온다
            errorMessage = ErrorMessage.text(for: error)
        }
    }
}

/// 내 계정 화면: 이메일 인증, 비밀번호 변경, 로그아웃, 탈퇴
@MainActor
@Observable
public final class AccountController {
    /// 화면 아래에 잠깐 보여 줄 결과. isError면 빨간 글씨
    public struct Notice: Equatable {
        public let text: String
        public let isError: Bool

        public init(text: String, isError: Bool) {
            self.text = text
            self.isError = isError
        }
    }

    public private(set) var verificationNotice: Notice?
    public private(set) var isSendingMail = false

    public var currentPassword = ""
    public var newPassword = ""
    public var newPasswordConfirmation = ""
    public private(set) var passwordNotice: Notice?
    public private(set) var isChangingPassword = false

    public var withdrawPassword = ""
    public var confirmsWithdrawal = false
    public private(set) var withdrawError: String?
    public private(set) var isWithdrawing = false
    /// 탈퇴를 마쳤다. 화면은 완료 안내를 보여 준다 (로그인 화면으로 바로 넘기지 않는다)
    public private(set) var hasWithdrawn = false

    @ObservationIgnored private let session: SessionController

    public init(session: SessionController) {
        self.session = session
    }

    // MARK: 이메일 인증

    public func resendVerificationMail() async {
        isSendingMail = true
        defer { isSendingMail = false }
        do {
            try await session.repository.resendVerificationMail()
            verificationNotice = Notice(text: "인증 메일을 다시 보냈습니다. 메일의 링크를 누른 뒤 \"인증했어요\"를 눌러 주세요.", isError: false)
        } catch {
            verificationNotice = Notice(text: handle(error), isError: true)
        }
    }

    /// 브라우저에서 메일의 링크를 누른 뒤 부른다
    public func checkVerification() async {
        await session.refresh()
        if session.member?.isEmailVerified == false {
            verificationNotice = Notice(text: "아직 인증되지 않았습니다. 메일의 링크를 눌렀는지 확인해 주세요.", isError: true)
        } else {
            verificationNotice = nil
        }
    }

    // MARK: 비밀번호 변경

    public var newPasswordError: String? {
        !newPassword.isEmpty && !AccountRules.passwordLength.contains(newPassword.count)
            ? "비밀번호는 \(AccountRules.passwordLength.lowerBound)~\(AccountRules.passwordLength.upperBound)자로 정해 주세요." : nil
    }

    public var newPasswordConfirmationError: String? {
        !newPasswordConfirmation.isEmpty && newPasswordConfirmation != newPassword ? "새 비밀번호가 서로 다릅니다." : nil
    }

    public var canChangePassword: Bool {
        !isChangingPassword && !currentPassword.isEmpty
            && AccountRules.passwordLength.contains(newPassword.count) && newPasswordConfirmation == newPassword
    }

    public func changePassword() async {
        guard canChangePassword else { return }
        isChangingPassword = true
        passwordNotice = nil
        defer { isChangingPassword = false }
        do {
            try await session.repository.changePassword(current: currentPassword, new: newPassword)
            currentPassword = ""
            newPassword = ""
            newPasswordConfirmation = ""
            passwordNotice = Notice(text: "비밀번호를 바꿨습니다. 다른 기기의 로그인은 끊겼습니다.", isError: false)
        } catch {
            passwordNotice = Notice(text: handle(error), isError: true)
        }
    }

    // MARK: 로그아웃·탈퇴

    public func logOut() async {
        await session.logOut()
    }

    public var canWithdraw: Bool {
        !isWithdrawing && !withdrawPassword.isEmpty && confirmsWithdrawal && session.member?.isAdmin == false
    }

    public func withdraw() async {
        guard canWithdraw else { return }
        isWithdrawing = true
        withdrawError = nil
        defer { isWithdrawing = false }
        do {
            try await session.repository.withdraw(password: withdrawPassword)
            withdrawPassword = ""
            hasWithdrawn = true
        } catch {
            withdrawError = handle(error)
        }
    }

    /// 탈퇴 완료 안내를 본 뒤 로그아웃 상태로 넘긴다
    public func finishWithdrawal() {
        session.signedOut()
    }

    /// 세션이 끝났으면(401) 로그아웃 상태로 바꾼다. 비밀번호가 틀린 것은 서버가 400과 문구로 준다
    private func handle(_ error: RepositoryError) -> String {
        if error == .unauthorized {
            session.signedOut()
            return "로그인이 끝났습니다. 다시 로그인해 주세요."
        }
        return ErrorMessage.text(for: error)
    }
}
