package dev.duse.live.domain

/** 로그인한 회원이 방송 시작 알림을 받을 기기 */
interface PushRepository {
    suspend fun register(deviceToken: String)
    suspend fun unregister(deviceToken: String)
}
