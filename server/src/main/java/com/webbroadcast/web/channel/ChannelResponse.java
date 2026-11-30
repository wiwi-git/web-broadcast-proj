package com.webbroadcast.web.channel;

import java.time.Instant;

import com.webbroadcast.web.UserSummary;
import com.webbroadcast.web.broadcast.BroadcastResponse;
import com.webbroadcast.web.video.VideoPageResponse;

/**
 * 한 User의 Channel. live는 지금 방송 중인 Broadcast이고 없으면 null이다.
 * videos는 공개된 Video만 최신순으로 담는다. 종료된 Broadcast는 다시보기가 생길 때까지 넣지 않는다.
 */
public record ChannelResponse(UserSummary owner, Instant createdAt, BroadcastResponse live, VideoPageResponse videos) {
}
