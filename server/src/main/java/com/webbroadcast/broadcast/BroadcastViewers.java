package com.webbroadcast.broadcast;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 라이브 시청 인원. 시청 화면이 HEARTBEAT_INTERVAL마다 하트비트를 보내고, 최근 ACTIVE_WINDOW 안에 보낸 기기 수를 센다.
 * HLS·WebRTC·보조 서버(엣지 캐시) 중 어디로 보든 같이 센다. 로그인하지 않은 시청자도 센다.
 * 기기 id는 시청 화면이 만든 임의의 값이라 사람을 가리지 않는다. 한 사람이 여러 기기·탭으로 보면 그만큼 센다
 */
@Service
public class BroadcastViewers {

	/** 시청 화면이 하트비트를 보내는 간격. 웹·앱이 같은 값을 쓴다 */
	public static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(20);

	/** 하트비트를 한 번 놓쳐도 빠지지 않도록 간격의 두 배보다 조금 길게 */
	static final Duration ACTIVE_WINDOW = Duration.ofSeconds(45);

	private final JdbcClient jdbc;
	private final BroadcastService broadcasts;
	private final Clock clock;

	BroadcastViewers(JdbcClient jdbc, BroadcastService broadcasts, Clock clock) {
		this.jdbc = jdbc;
		this.broadcasts = broadcasts;
		this.clock = clock;
	}

	/** 방송 중인 Broadcast에만 센다. 없거나 끝난 방송이면 BroadcastNotFoundException·무시 */
	public void heartbeat(UUID broadcastId, UUID viewerId) {
		if (broadcasts.get(broadcastId).getStatus() != BroadcastStatus.LIVE) {
			return;
		}
		jdbc.sql("""
				insert into broadcast_viewer (broadcast_id, viewer_id, seen_at) values (:broadcast, :viewer, :now)
				on conflict (broadcast_id, viewer_id) do update set seen_at = excluded.seen_at
				""")
			.param("broadcast", broadcastId)
			.param("viewer", viewerId)
			.param("now", at(clock.instant()))
			.update();
	}

	/** 지금 보고 있는 기기 수. 없는 Broadcast는 0 */
	public Map<UUID, Integer> count(Collection<UUID> broadcastIds) {
		Map<UUID, Integer> counts = new HashMap<>();
		if (broadcastIds.isEmpty()) {
			return counts;
		}
		jdbc.sql("""
				select broadcast_id, count(*) as viewers from broadcast_viewer
				where broadcast_id in (:ids) and seen_at > :since
				group by broadcast_id
				""")
			.param("ids", broadcastIds)
			.param("since", at(clock.instant().minus(ACTIVE_WINDOW)))
			.query((rs, row) -> Map.entry(rs.getObject("broadcast_id", UUID.class), rs.getInt("viewers")))
			.list()
			.forEach(e -> counts.put(e.getKey(), e.getValue()));
		return counts;
	}

	public int count(UUID broadcastId) {
		return count(List.of(broadcastId)).getOrDefault(broadcastId, 0);
	}

	/** 오래된 하트비트를 지운다. 서버가 여러 대면 각자 돌지만 같은 줄을 지울 뿐이다 */
	@Scheduled(fixedDelay = 60_000)
	void sweep() {
		jdbc.sql("delete from broadcast_viewer where seen_at < :before")
			.param("before", at(clock.instant().minus(ACTIVE_WINDOW.multipliedBy(2))))
			.update();
	}

	private static OffsetDateTime at(Instant instant) {
		return instant.atOffset(ZoneOffset.UTC);
	}
}
