import Controllers
import Domain
import Foundation
import Testing

/// 정해 둔 답을 주고, 불린 일을 적어 두는 AuthRepository
private final class FakeAuth: AuthRepository, @unchecked Sendable {
    var me: Result<Member?, RepositoryError> = .success(nil)
    var logInResult: Result<Member, RepositoryError> = .failure(.unauthorized)
    var signUpResult: Result<Member, RepositoryError> = .failure(.unreachable)
    var passwordResult: Result<Void, RepositoryError> = .success(())
    var withdrawResult: Result<Void, RepositoryError> = .success(())
    var logOutResult: Result<Void, RepositoryError> = .success(())
    private(set) var calls: [String] = []

    func currentMember() async throws(RepositoryError) -> Member? { calls.append("me"); return try me.get() }
    func logIn(email: String, password: String) async throws(RepositoryError) -> Member {
        calls.append("logIn \(email)"); return try logInResult.get()
    }
    func signUp(_ form: SignUpForm) async throws(RepositoryError) -> Member {
        calls.append("signUp \(form.email) \(form.nickname)"); return try signUpResult.get()
    }
    func logOut() async throws(RepositoryError) { calls.append("logOut"); try logOutResult.get() }
    func resendVerificationMail() async throws(RepositoryError) { calls.append("resend") }
    func changePassword(current: String, new: String) async throws(RepositoryError) {
        calls.append("password"); try passwordResult.get()
    }
    func withdraw(password: String) async throws(RepositoryError) { calls.append("withdraw"); try withdrawResult.get() }
}

private let member = Member(id: "u1", email: "a@duse.dev", nickname: "duse", isEmailVerified: false)

@MainActor
@Suite struct SessionControllerTests {
    @Test func startsCheckingAndSettlesOnWhatTheServerSays() async {
        let auth = FakeAuth()
        auth.me = .success(member)
        let session = SessionController(repository: auth)
        #expect(session.state == .checking)

        await session.refresh()

        #expect(session.state == .signedIn(member))
    }

    @Test func showsSignedOutWhenTheFirstCheckFails() async {
        let auth = FakeAuth()
        auth.me = .failure(.unreachable)
        let session = SessionController(repository: auth)

        await session.refresh()

        #expect(session.state == .signedOut)
    }

    @Test func keepsTheMemberWhenALaterCheckFails() async {
        let auth = FakeAuth()
        auth.me = .success(member)
        let session = SessionController(repository: auth)
        await session.refresh()

        auth.me = .failure(.unreachable)
        await session.refresh()

        #expect(session.state == .signedIn(member))
    }

    @Test func logsOutOnThisDeviceEvenIfTheServerFails() async {
        let auth = FakeAuth()
        auth.logOutResult = .failure(.unreachable)
        let session = SessionController(repository: auth)
        session.signedIn(as: member)

        await session.logOut()

        #expect(session.state == .signedOut)
    }
}

@MainActor
@Suite struct LoginControllerTests {
    @Test func signsInAndClearsThePassword() async {
        let auth = FakeAuth()
        auth.logInResult = .success(member)
        let session = SessionController(repository: auth)
        let login = LoginController(session: session)
        login.email = "  a@duse.dev "
        login.password = "secret123"

        await login.submit()

        #expect(auth.calls == ["logIn a@duse.dev"])
        #expect(session.state == .signedIn(member))
        #expect(login.password.isEmpty)
    }

    @Test func explainsAWrongPassword() async {
        let session = SessionController(repository: FakeAuth())
        let login = LoginController(session: session)
        login.email = "a@duse.dev"
        login.password = "wrong"

        await login.submit()

        #expect(login.errorMessage == "이메일 또는 비밀번호가 올바르지 않습니다.")
        #expect(session.state == .checking)
    }

    @Test func doesNothingWithEmptyFields() async {
        let auth = FakeAuth()
        let login = LoginController(session: SessionController(repository: auth))

        await login.submit()

        #expect(auth.calls.isEmpty)
    }
}

@MainActor
@Suite struct SignUpControllerTests {
    private func filled(_ auth: FakeAuth) -> SignUpController {
        let signUp = SignUpController(session: SessionController(repository: auth))
        signUp.email = "a@duse.dev"
        signUp.password = "password1"
        signUp.passwordConfirmation = "password1"
        signUp.nickname = " duse "
        signUp.agreesToTerms = true
        return signUp
    }

    @Test func needsEveryRuleBeforeSending() {
        let signUp = filled(FakeAuth())
        #expect(signUp.canSubmit)

        signUp.agreesToTerms = false
        #expect(!signUp.canSubmit)
        signUp.agreesToTerms = true

        signUp.passwordConfirmation = "password2"
        #expect(signUp.confirmationError == "비밀번호가 서로 다릅니다.")
        #expect(!signUp.canSubmit)
        signUp.passwordConfirmation = "password1"

        signUp.email = "a@duse"
        #expect(signUp.emailError == "이메일 주소 형식이 아닙니다.")
        signUp.email = "a@duse.dev"

        signUp.nickname = "d"
        #expect(signUp.nicknameError == "닉네임은 2~20자로 정해 주세요.")
        #expect(!signUp.canSubmit)
    }

    @Test func sendsTrimmedValuesAndShowsTheServersReason() async {
        let auth = FakeAuth()
        auth.signUpResult = .failure(.server(status: 400, message: "이미 사용 중인 닉네임입니다."))
        let signUp = filled(auth)

        await signUp.submit()

        #expect(auth.calls == ["signUp a@duse.dev duse"])
        #expect(signUp.errorMessage == "이미 사용 중인 닉네임입니다.")
    }
}

@MainActor
@Suite struct AccountControllerTests {
    private func signedIn(_ auth: FakeAuth) -> (SessionController, AccountController) {
        let session = SessionController(repository: auth)
        session.signedIn(as: member)
        return (session, AccountController(session: session))
    }

    @Test func clearsThePasswordFieldsAfterAChange() async {
        let (_, account) = signedIn(FakeAuth())
        account.currentPassword = "old-password"
        account.newPassword = "new-password"
        account.newPasswordConfirmation = "new-password"

        await account.changePassword()

        #expect(account.currentPassword.isEmpty && account.newPassword.isEmpty)
        #expect(account.passwordNotice?.isError == false)
    }

    @Test func showsTheServersReasonForAWrongCurrentPassword() async {
        let auth = FakeAuth()
        auth.passwordResult = .failure(.server(status: 400, message: "지금 비밀번호가 올바르지 않습니다."))
        let (session, account) = signedIn(auth)
        account.currentPassword = "wrong"
        account.newPassword = "new-password"
        account.newPasswordConfirmation = "new-password"

        await account.changePassword()

        #expect(account.passwordNotice == .init(text: "지금 비밀번호가 올바르지 않습니다.", isError: true))
        #expect(session.member == member)
    }

    @Test func signsOutWhenTheSessionHasEnded() async {
        let auth = FakeAuth()
        auth.passwordResult = .failure(.unauthorized)
        let (session, account) = signedIn(auth)
        account.currentPassword = "old-password"
        account.newPassword = "new-password"
        account.newPasswordConfirmation = "new-password"

        await account.changePassword()

        #expect(session.state == .signedOut)
    }

    @Test func withdrawsOnlyAfterConfirmingAndShowsTheDoneScreenFirst() async {
        let auth = FakeAuth()
        let (session, account) = signedIn(auth)
        account.withdrawPassword = "password1"
        #expect(!account.canWithdraw)

        account.confirmsWithdrawal = true
        await account.withdraw()

        #expect(auth.calls == ["withdraw"])
        #expect(account.hasWithdrawn)
        // 완료 안내를 보는 동안에는 로그인 화면으로 넘어가지 않는다
        #expect(session.member == member)

        account.finishWithdrawal()
        #expect(session.state == .signedOut)
    }

    @Test func anAdminCannotWithdraw() {
        let session = SessionController(repository: FakeAuth())
        session.signedIn(as: Member(id: "a", email: "admin@duse.dev", nickname: "운영자", isAdmin: true))
        let account = AccountController(session: session)
        account.withdrawPassword = "password1"
        account.confirmsWithdrawal = true

        #expect(!account.canWithdraw)
    }
}

@Suite struct AccountRulesTests {
    @Test func checksTheEmailShapeLikeTheWeb() {
        #expect(AccountRules.isValidEmail("a@duse.dev"))
        #expect(!AccountRules.isValidEmail("a@duse"))
        #expect(!AccountRules.isValidEmail("a@.dev"))
        #expect(!AccountRules.isValidEmail("a@duse."))
        #expect(!AccountRules.isValidEmail("a b@duse.dev"))
        #expect(!AccountRules.isValidEmail("a@b@duse.dev"))
        #expect(!AccountRules.isValidEmail("@duse.dev"))
    }
}
