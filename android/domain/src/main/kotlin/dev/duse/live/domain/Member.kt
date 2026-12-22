package dev.duse.live.domain

/** 로그인한 회원 본인 (서버의 MeResponse). 이메일은 본인과 운영자만 본다 */
data class Member(
    val id: String,
    val email: String,
    val nickname: String,
    /** 운영자는 탈퇴할 수 없다 */
    val isAdmin: Boolean = false,
    /** false면 방송·동영상 업로드·댓글을 할 수 없다. 메일의 인증 링크를 누르면 true가 된다 */
    val isEmailVerified: Boolean = true,
)

/** 회원가입에 보내는 값. agreesToTerms가 false면 서버가 거절한다 */
data class SignUpForm(val email: String, val password: String, val nickname: String, val agreesToTerms: Boolean)

/** 회원 정보 규칙. 서버(UserService)와 같은 값이다. 최종 판단은 서버가 다시 한다 */
object AccountRules {
    val passwordLength = 8..64
    val nicknameLength = 2..20
    private const val EMAIL_MAX_LENGTH = 254

    /** 이메일 형식만 본다. 실제로 받을 수 있는 주소인지는 인증 메일로 확인한다 */
    fun isValidEmail(email: String): Boolean {
        if (email.length > EMAIL_MAX_LENGTH || email.any(Char::isWhitespace)) return false
        val parts = email.split("@")
        if (parts.size != 2 || parts[0].isEmpty()) return false
        val dot = parts[1].indexOf('.')
        return dot > 0 && dot < parts[1].length - 1
    }
}

/** 이름류의 글자 수. 서버가 codePointCount로 센다 */
fun String.codePointLength(): Int = codePointCount(0, length)

/** 로그인과 계정 */
interface AuthRepository {
    /** 로그인하지 않았으면 null. 이 요청으로 CSRF 토큰 쿠키도 받는다 */
    suspend fun currentMember(): Member?
    suspend fun logIn(email: String, password: String): Member

    /** 가입하면 바로 로그인된다. 인증 메일이 간다 */
    suspend fun signUp(form: SignUpForm): Member

    /** 서버 세션을 끝내고 이 기기의 로그인 쿠키도 지운다 */
    suspend fun logOut()

    /** 인증 메일을 다시 보낸다. 1분 안에 다시 보내면 429 */
    suspend fun resendVerificationMail()

    /** 이 기기의 로그인은 그대로, 다른 기기는 로그아웃된다 */
    suspend fun changePassword(current: String, new: String)

    /** 비밀번호가 맞으면 회원의 모든 것을 지우고 로그인이 끊긴다 */
    suspend fun withdraw(password: String)
}
