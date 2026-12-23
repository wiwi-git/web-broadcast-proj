package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.AccountRules
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.SignUpForm
import dev.duse.live.domain.codePointLength

/** 로그인 화면 */
class LoginController(private val session: SessionController) {
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var isSubmitting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val canSubmit: Boolean get() = !isSubmitting && email.isNotBlank() && password.isNotEmpty()

    suspend fun submit() {
        if (!canSubmit) return
        isSubmitting = true
        errorMessage = null
        try {
            val member = session.repository.logIn(email.trim(), password)
            password = ""
            session.signedIn(member)
        } catch (_: RepositoryError.Unauthorized) {
            // 로그인 실패는 401이다. 아이디가 없는 것과 비밀번호가 틀린 것을 나누지 않는다
            errorMessage = "이메일 또는 비밀번호가 올바르지 않습니다."
        } catch (e: RepositoryError) {
            errorMessage = ErrorMessage.of(e)
        } finally {
            isSubmitting = false
        }
    }
}

private fun passwordLengthError(password: String): String? =
    if (password.isNotEmpty() && password.length !in AccountRules.passwordLength) {
        "비밀번호는 ${AccountRules.passwordLength.first}~${AccountRules.passwordLength.last}자로 정해 주세요."
    } else null

/** 회원가입 화면. 칸마다의 오류는 입력하는 동안 바로 보여 주고, 서버가 거절한 이유는 보낸 뒤에 보여 준다 */
class SignUpController(private val session: SessionController) {
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var passwordConfirmation by mutableStateOf("")
    var nickname by mutableStateOf("")
    var agreesToTerms by mutableStateOf(false)
    var isSubmitting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val emailError: String?
        get() = if (email.isNotBlank() && !AccountRules.isValidEmail(email.trim())) "이메일 주소 형식이 아닙니다." else null

    val passwordError: String? get() = passwordLengthError(password)

    val confirmationError: String?
        get() = if (passwordConfirmation.isNotEmpty() && passwordConfirmation != password) "비밀번호가 서로 다릅니다." else null

    val nicknameError: String?
        get() = if (nickname.isNotBlank() && nickname.trim().codePointLength() !in AccountRules.nicknameLength) {
            "닉네임은 ${AccountRules.nicknameLength.first}~${AccountRules.nicknameLength.last}자로 정해 주세요."
        } else null

    val canSubmit: Boolean
        get() = !isSubmitting && AccountRules.isValidEmail(email.trim()) &&
            password.length in AccountRules.passwordLength && passwordConfirmation == password &&
            nickname.trim().codePointLength() in AccountRules.nicknameLength && agreesToTerms

    suspend fun submit() {
        if (!canSubmit) return
        isSubmitting = true
        errorMessage = null
        try {
            session.signedIn(session.repository.signUp(SignUpForm(email.trim(), password, nickname.trim(), agreesToTerms)))
        } catch (e: RepositoryError) {
            // 이미 쓰는 이메일·닉네임 등은 서버 문구(detail)로 온다
            errorMessage = ErrorMessage.of(e)
        } finally {
            isSubmitting = false
        }
    }
}

/** 내 계정 화면: 이메일 인증, 비밀번호 변경, 로그아웃, 탈퇴 */
class AccountController(private val session: SessionController) {
    /** 화면 아래에 잠깐 보여 줄 결과. isError면 빨간 글씨 */
    data class Notice(val text: String, val isError: Boolean)

    var verificationNotice by mutableStateOf<Notice?>(null)
        private set
    var isSendingMail by mutableStateOf(false)
        private set

    var currentPassword by mutableStateOf("")
    var newPassword by mutableStateOf("")
    var newPasswordConfirmation by mutableStateOf("")
    var passwordNotice by mutableStateOf<Notice?>(null)
        private set
    var isChangingPassword by mutableStateOf(false)
        private set

    var withdrawPassword by mutableStateOf("")
    var confirmsWithdrawal by mutableStateOf(false)
    var withdrawError by mutableStateOf<String?>(null)
        private set
    var isWithdrawing by mutableStateOf(false)
        private set

    /** 탈퇴를 마쳤다. 화면은 완료 안내를 보여 준다 (로그인 화면으로 바로 넘기지 않는다) */
    var hasWithdrawn by mutableStateOf(false)
        private set

    suspend fun resendVerificationMail() {
        if (isSendingMail) return
        isSendingMail = true
        verificationNotice = try {
            session.repository.resendVerificationMail()
            Notice("인증 메일을 다시 보냈습니다. 메일의 링크를 누른 뒤 \"인증했어요\"를 눌러 주세요.", isError = false)
        } catch (e: RepositoryError) {
            Notice(session.message(e), isError = true)
        } finally {
            isSendingMail = false
        }
    }

    /** 브라우저에서 메일의 링크를 누른 뒤 부른다 */
    suspend fun checkVerification() {
        session.refresh()
        verificationNotice = if (session.member?.isEmailVerified == false) {
            Notice("아직 인증되지 않았습니다. 메일의 링크를 눌렀는지 확인해 주세요.", isError = true)
        } else null
    }

    val newPasswordError: String? get() = passwordLengthError(newPassword)

    val newPasswordConfirmationError: String?
        get() = if (newPasswordConfirmation.isNotEmpty() && newPasswordConfirmation != newPassword) {
            "새 비밀번호가 서로 다릅니다."
        } else null

    val canChangePassword: Boolean
        get() = !isChangingPassword && currentPassword.isNotEmpty() &&
            newPassword.length in AccountRules.passwordLength && newPasswordConfirmation == newPassword

    suspend fun changePassword() {
        if (!canChangePassword) return
        isChangingPassword = true
        passwordNotice = null
        try {
            session.repository.changePassword(currentPassword, newPassword)
            currentPassword = ""
            newPassword = ""
            newPasswordConfirmation = ""
            passwordNotice = Notice("비밀번호를 바꿨습니다. 다른 기기의 로그인은 끊겼습니다.", isError = false)
        } catch (e: RepositoryError) {
            // 비밀번호가 틀린 것은 서버가 400과 문구로 준다
            passwordNotice = Notice(session.message(e), isError = true)
        } finally {
            isChangingPassword = false
        }
    }

    suspend fun logOut() = session.logOut()

    val canWithdraw: Boolean
        get() = !isWithdrawing && withdrawPassword.isNotEmpty() && confirmsWithdrawal && session.member?.isAdmin == false

    suspend fun withdraw() {
        if (!canWithdraw) return
        isWithdrawing = true
        withdrawError = null
        try {
            session.repository.withdraw(withdrawPassword)
            withdrawPassword = ""
            hasWithdrawn = true
        } catch (e: RepositoryError) {
            withdrawError = session.message(e)
        } finally {
            isWithdrawing = false
        }
    }

    /** 탈퇴 완료 안내를 본 뒤 로그아웃 상태로 넘긴다 */
    fun finishWithdrawal() = session.signedOut()
}
