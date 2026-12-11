package com.webbroadcast.broadcast;

import java.util.UUID;

/**
 * 송출이 들어와 Broadcast가 준비에서 방송 중(LIVE)으로 바뀌었다. BroadcastSync가 저장한 뒤에 알린다.
 * 팔로워에게 방송 시작 알림을 보낸다(push 패키지).
 */
public record BroadcastWentLive(UUID broadcastId, UUID ownerId, String channelName, String title) {
}
