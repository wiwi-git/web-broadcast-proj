package dev.duse.live.controllers

import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.BroadcastRepository
import dev.duse.live.domain.BroadcastStartResult
import dev.duse.live.domain.BroadcastingRepository
import dev.duse.live.domain.LivePublisher
import dev.duse.live.domain.PublisherError
import dev.duse.live.domain.RepositoryError

/**
 * 방송 시작과 종료의 순서를 지키는 유스케이스 (iOS의 GoLive.swift와 같다).
 *
 * 시작: 서버에 방송을 만들고(진행 중인 내 방송이 있으면 거기서 멈춘다) → 받은 주소로 WHIP 송출.
 * 송출에 실패하면 만들어 둔 방송을 바로 끝낸다. 실패해도 준비 시간이 지나면 서버가 끝낸다.
 * 종료: 송출을 먼저 끊고 서버에 종료를 알린다. 알리지 못해도 서버가 끊김을 보고 곧 끝낸다.
 */
class GoLive(
    private val broadcasting: BroadcastingRepository,
    private val broadcasts: BroadcastRepository,
    private val publisher: LivePublisher,
) {
    sealed interface Result {
        data class OnAir(val broadcast: Broadcast) : Result

        /** 진행 중인 내 방송이 있다. 그 방송을 끝내면 다시 시작할 수 있다 */
        data class Blocked(val activeBroadcastId: String, val message: String) : Result
        data class ServerFailed(val error: RepositoryError) : Result
        data class PublishFailed(val error: PublisherError) : Result

        /** 연결하는 동안 사용자가 그만두었다. 만든 방송은 끝냈다 */
        data object Cancelled : Result
    }

    /** isCancelled는 연결하는 동안 사용자가 그만두었는지 묻는다. 그만두었으면 송출하지 않는다 */
    suspend fun start(title: String, simulcast: Boolean, isCancelled: () -> Boolean = { false }): Result {
        val started = try {
            when (val result = broadcasting.start(title, simulcast)) {
                is BroadcastStartResult.Started -> result
                is BroadcastStartResult.Blocked -> return Result.Blocked(result.activeBroadcastId, result.message)
            }
        } catch (e: RepositoryError) {
            return Result.ServerFailed(e)
        }
        return try {
            if (!isCancelled()) publisher.publish(started.publishUrl)
            if (isCancelled()) {
                end(started.broadcast.id)
                Result.Cancelled
            } else {
                Result.OnAir(started.broadcast)
            }
        } catch (e: PublisherError) {
            attempt { broadcasts.end(started.broadcast.id) }
            Result.PublishFailed(e)
        }
    }

    suspend fun end(broadcastId: String) {
        publisher.stopPublishing()
        attempt { broadcasts.end(broadcastId) }
    }

    /** 다른 기기나 화면에서 진행 중이던 내 방송을 끝낸다 */
    suspend fun endBlocking(broadcastId: String) = broadcasts.end(broadcastId)
}
