package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.AuthRepository
import dev.duse.live.domain.Member
import dev.duse.live.domain.RepositoryError

/** 회원으로 무엇을 쓸 수 있는가 */
enum class WritePermission { SIGNED_OUT, NEEDS_VERIFICATION, ALLOWED }

/**
 * 앱 전체의 로그인 상태. 앱이 하나 만들어 화면들에 넘긴다.
 * 화면별 Controller(로그인, 가입, 내 계정)는 일이 끝나면 이 상태를 바꾼다
 */
class SessionController(internal val repository: AuthRepository) {
    sealed interface State {
        /** 앱을 켜고 서버에 처음 묻는 중 */
        data object Checking : State
        data object SignedOut : State
        data class SignedIn(val member: Member) : State
    }

    var state: State by mutableStateOf(State.Checking)
        private set

    val member: Member? get() = (state as? State.SignedIn)?.member

    /**
     * 앱을 켤 때와, 브라우저에서 이메일을 인증하고 돌아왔을 때 부른다.
     * 처음 확인에 실패하면(서버 꺼짐 등) 로그아웃 상태로 둔다. 이미 아는 상태가 있으면 그대로 둔다
     */
    suspend fun refresh() {
        try {
            state = repository.currentMember()?.let(State::SignedIn) ?: State.SignedOut
        } catch (_: RepositoryError) {
            if (state == State.Checking) state = State.SignedOut
        }
    }

    fun signedIn(member: Member) {
        state = State.SignedIn(member)
    }

    /** 서버 세션이 끝났을 때(30분 동안 요청이 없으면 끝난다)와 탈퇴 뒤에 부른다 */
    fun signedOut() {
        state = State.SignedOut
    }

    /** 댓글 쓰기·방송하기·업로드를 할 수 있는가. 로그인하고 이메일을 인증해야 한다 */
    val writePermission: WritePermission
        get() = when (member?.isEmailVerified) {
            null -> WritePermission.SIGNED_OUT
            false -> WritePermission.NEEDS_VERIFICATION
            true -> WritePermission.ALLOWED
        }

    /** 로그인한 회원이 한 일이 실패했을 때의 문구. 401이면 세션이 끝난 것이라 로그아웃 상태로 바꾼다 */
    fun message(error: RepositoryError): String {
        if (error is RepositoryError.Unauthorized) {
            state = State.SignedOut
            return "로그인이 끝났습니다. 다시 로그인해 주세요."
        }
        return ErrorMessage.of(error)
    }

    /** 로그아웃 요청을 보내기 전에 할 일. 로그인이 끝나면 못 하는 것(알림 등록 지우기)이다 */
    internal var beforeLogOut: (suspend () -> Unit)? = null

    /** 서버가 실패해도 이 기기에서는 로그아웃한다 */
    suspend fun logOut() {
        beforeLogOut?.invoke()
        attempt { repository.logOut() }
        state = State.SignedOut
    }
}
