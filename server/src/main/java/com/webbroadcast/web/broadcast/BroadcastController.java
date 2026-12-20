package com.webbroadcast.web.broadcast;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.webbroadcast.block.BlockService;
import com.webbroadcast.broadcast.Broadcast;
import com.webbroadcast.broadcast.BroadcastService;
import com.webbroadcast.broadcast.BroadcastStatus;
import com.webbroadcast.broadcast.BroadcastViewers;
import com.webbroadcast.broadcast.MediaPath;
import com.webbroadcast.user.CurrentUser;

/** 목록·상세는 누구나, 시작은 로그인한 User, 그 밖의 제어는 Owner만 (SecurityConfig, BroadcastService). */
@RestController
@RequestMapping("/api/broadcasts")
public class BroadcastController {

	/** 미디어 서버의 WHIP 송출 주소. 웹 서버(개발 중에는 Vite)가 이 경로를 미디어 서버로 넘긴다. */
	private static final String WHIP_PATH = "/whip/";

	record TitleRequest(String title) {
	}

	/** simulcast: 유튜브에도 송출할지 (ADR-0007). 없으면 하지 않는다 */
	record StartRequest(String title, Boolean simulcast) {
	}

	/** 송출할 때 whipUrl에 streamKey를 붙인다 */
	record StreamCredentials(String streamKey, String whipUrl) {
	}

	/** Owner에게만 돌려주는 응답 */
	record StartResponse(BroadcastResponse broadcast, String streamKey, String whipUrl) {
	}

	record ListResponse(List<BroadcastResponse> live, List<BroadcastResponse> recentlyEnded) {
	}

	/** 시청 화면이 만든 기기 id. 앱을 다시 켜거나 페이지를 새로 열면 바뀌어도 된다 */
	record HeartbeatRequest(UUID viewerId) {
	}

	/** 시청 인원 하트비트 주소. SecurityConfig가 로그인·CSRF 없이 받는다 */
	public static final String VIEWERS_PATH = "/api/broadcasts/*/viewers";

	private final BroadcastService broadcastService;
	private final BlockService blockService;
	private final BroadcastViewers viewers;

	BroadcastController(BroadcastService broadcastService, BlockService blockService, BroadcastViewers viewers) {
		this.broadcastService = broadcastService;
		this.blockService = blockService;
		this.viewers = viewers;
	}

	@PostMapping
	ResponseEntity<StartResponse> start(@AuthenticationPrincipal CurrentUser user, @RequestBody StartRequest request) {
		BroadcastService.Started started = broadcastService.start(user.id(), request.title(),
				Boolean.TRUE.equals(request.simulcast()));
		UUID id = started.broadcast().getId();
		return ResponseEntity.created(URI.create("/api/broadcasts/" + id))
			.body(new StartResponse(BroadcastResponse.forOwner(started.broadcast(), 0), started.streamKey(), whipUrl(id)));
	}

	/** 로그인했으면 차단한 User의 Broadcast는 빠진다 */
	@GetMapping
	ListResponse list(@AuthenticationPrincipal CurrentUser user) {
		Set<UUID> blocked = blockService.blockedBy(CurrentUser.idOf(user));
		List<Broadcast> live = broadcastService.listLive();
		Map<UUID, Integer> counts = viewers.count(live.stream().map(Broadcast::getId).toList());
		return new ListResponse(visible(live, blocked, counts),
				visible(broadcastService.listRecentlyEnded(), blocked, Map.of()));
	}

	private static List<BroadcastResponse> visible(List<Broadcast> broadcasts, Set<UUID> blockedOwners,
			Map<UUID, Integer> viewerCounts) {
		return broadcasts.stream()
			.filter(b -> !blockedOwners.contains(b.getOwner().getId()))
			.map(b -> BroadcastResponse.from(b, viewerCounts.getOrDefault(b.getId(), 0)))
			.toList();
	}

	/** 로그인하지 않아도 볼 수 있다. Owner가 보면 유튜브 동시 송출 상태가 함께 담긴다 */
	@GetMapping("/{id}")
	BroadcastResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		Broadcast broadcast = broadcastService.get(id);
		boolean owner = user != null && broadcast.getOwner().is(user.id());
		int count = broadcast.getStatus() == BroadcastStatus.LIVE ? viewers.count(id) : 0;
		return owner ? BroadcastResponse.forOwner(broadcast, count) : BroadcastResponse.from(broadcast, count);
	}

	/**
	 * 시청 화면이 BroadcastViewers.HEARTBEAT_INTERVAL마다 보낸다. 로그인하지 않아도 된다.
	 * 방송 중이 아니면 세지 않고 그냥 204를 준다(방송이 막 끝난 시청 화면이 오류를 보지 않게)
	 */
	@PostMapping("/{id}/viewers")
	ResponseEntity<Void> heartbeat(@PathVariable UUID id, @RequestBody HeartbeatRequest request) {
		if (request.viewerId() == null) {
			return ResponseEntity.badRequest().build();
		}
		viewers.heartbeat(id, request.viewerId());
		return ResponseEntity.noContent().build();
	}

	@PatchMapping("/{id}")
	BroadcastResponse rename(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
			@RequestBody TitleRequest request) {
		Broadcast renamed = broadcastService.rename(id, user.id(), request.title());
		return BroadcastResponse.forOwner(renamed, renamed.getStatus() == BroadcastStatus.LIVE ? viewers.count(id) : 0);
	}

	@PostMapping("/{id}/end")
	ResponseEntity<Void> end(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		broadcastService.end(id, user.id());
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		broadcastService.delete(id, user.id());
		return ResponseEntity.noContent().build();
	}

	/** Stream Key는 해시만 저장하므로, 다시 필요하면 새로 발급한다. 이전 값은 무효가 된다. */
	@PostMapping("/{id}/stream-key")
	StreamCredentials reissueStreamKey(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
		return new StreamCredentials(broadcastService.reissueStreamKey(id, user.id()), whipUrl(id));
	}

	private static String whipUrl(UUID id) {
		return WHIP_PATH + MediaPath.of(id) + "/whip";
	}
}
