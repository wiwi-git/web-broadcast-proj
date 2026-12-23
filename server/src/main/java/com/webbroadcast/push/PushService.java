package com.webbroadcast.push;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.webbroadcast.broadcast.BroadcastWentLive;
import com.webbroadcast.follow.FollowService;

/**
 * 방송 시작 알림. 휴대폰 앱이 로그인한 뒤 기기 토큰을 등록하고, 팔로우한 Channel이 방송을 시작하면 그 기기로 알림을 보낸다.
 * 송출이 끊겼다 다시 시작해도 알림이 쏟아지지 않게 Channel마다 COOLDOWN 안에는 한 번만 보낸다.
 * 보내기는 방송 동기화(BroadcastSync)를 붙잡지 않도록 따로 돈다.
 */
@Service
public class PushService {

	private static final Logger log = LoggerFactory.getLogger(PushService.class);
	static final Duration COOLDOWN = Duration.ofMinutes(5);

	private final DeviceTokenRepository repository;
	private final FollowService followService;
	private final ApnsSender apns;
	private final FcmSender fcm;
	private final Clock clock;
	private final Map<UUID, Instant> lastNotified = new ConcurrentHashMap<>();
	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	PushService(DeviceTokenRepository repository, FollowService followService, ApnsSender apns, FcmSender fcm,
			Clock clock) {
		this.repository = repository;
		this.followService = followService;
		this.apns = apns;
		this.fcm = fcm;
		this.clock = clock;
	}

	/** 로그인한 User의 기기를 등록한다. 같은 기기가 다른 User로 등록돼 있었으면 이 User에게 옮긴다 */
	@Transactional
	public void register(UUID userId, String token, PushPlatform platform) {
		if (platform == null) {
			throw new InvalidDeviceTokenException("기기 종류를 알 수 없습니다.");
		}
		if (token == null || !platform.accepts(token)) {
			throw new InvalidDeviceTokenException("기기 토큰 형식이 올바르지 않습니다.");
		}
		String normalized = platform.normalize(token);
		var existing = repository.findByToken(normalized);
		if (existing.isPresent()) {
			existing.get().assignTo(userId, clock.instant());
			return;
		}
		try {
			repository.saveAndFlush(DeviceToken.of(userId, normalized, platform, clock.instant()));
		}
		catch (DataIntegrityViolationException e) {
			// 같은 토큰을 동시에 두 번 보낸 경우
		}
	}

	/** 로그아웃. 내 기기로 등록된 토큰만 지운다 */
	@Transactional
	public void unregister(UUID userId, String token, PushPlatform platform) {
		if (token != null) {
			// 종류를 보내지 않으면 iOS로 본다
			repository.deleteOwned((platform == null ? PushPlatform.IOS : platform).normalize(token), userId);
		}
	}

	/** 회원 탈퇴 */
	public void forget(UUID userId) {
		repository.deleteAllOf(userId);
	}

	@EventListener
	void onBroadcastWentLive(BroadcastWentLive event) {
		executor.submit(() -> {
			try {
				notifyFollowers(event);
			}
			catch (RuntimeException e) {
				log.warn("방송 시작 알림 실패: Broadcast {}", event.broadcastId(), e);
			}
		});
	}

	/** 팔로워의 기기마다 알림을 보낸다. 보낸 기기 수를 돌려준다 */
	public int notifyFollowers(BroadcastWentLive event) {
		Instant now = clock.instant();
		Instant last = lastNotified.put(event.ownerId(), now);
		if (last != null && now.isBefore(last.plus(COOLDOWN))) {
			return 0;
		}
		List<UUID> followers = followService.followerIds(event.ownerId());
		if (followers.isEmpty()) {
			return 0;
		}
		PushMessage message = new PushMessage(event.channelName() + " 방송 시작", event.title(), event.broadcastId());
		int sent = 0;
		for (DeviceToken device : repository.findByUserIdIn(followers)) {
			switch (sender(device.getPlatform()).send(device.getToken(), message)) {
				case SENT -> sent++;
				case INVALID_TOKEN -> repository.deleteByTokenValue(device.getToken());
				case FAILED -> {
				}
			}
		}
		log.info("Broadcast {} 방송 시작 알림: 팔로워 {}명, 기기 {}대", event.broadcastId(), followers.size(), sent);
		return sent;
	}

	private PushSender sender(PushPlatform platform) {
		return switch (platform) {
			case IOS -> apns;
			case ANDROID -> fcm;
		};
	}
}
