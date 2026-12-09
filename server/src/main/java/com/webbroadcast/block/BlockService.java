package com.webbroadcast.block;

import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.webbroadcast.follow.FollowService;
import com.webbroadcast.user.User;
import com.webbroadcast.user.UserNotFoundException;
import com.webbroadcast.user.UserService;

/**
 * 로그인한 User가 다른 User를 차단한다(App Store 가이드라인 1.2). 차단은 한 방향이다.
 * Blocker에게는 Blocked User의 Broadcast·Video·Comment가 보이지 않고(각 목록 쿼리가 user_block을 본다),
 * Blocked User는 Blocker의 Broadcast·Video에 Comment를 쓸 수 없다(CommentService).
 * 차단하면 그 User의 Channel 팔로우도 끊긴다(방송 시작 알림도 오지 않는다).
 * 운영자는 User마다 차단당한 횟수를 본다.
 */
@Service
public class BlockService {

	private final UserBlockRepository repository;
	private final UserService userService;
	private final FollowService followService;
	private final Clock clock;

	BlockService(UserBlockRepository repository, UserService userService, FollowService followService, Clock clock) {
		this.repository = repository;
		this.userService = userService;
		this.followService = followService;
		this.clock = clock;
	}

	/** 이미 차단했으면 그대로 둔다 */
	public void block(UUID blockerId, UUID targetId) {
		if (blockerId.equals(targetId)) {
			throw new InvalidBlockException("나를 차단할 수는 없습니다.");
		}
		User target = userService.find(targetId).orElseThrow(UserNotFoundException::new);
		followService.unfollow(blockerId, targetId);
		if (repository.existsByBlockerIdAndBlockedId(blockerId, targetId)) {
			return;
		}
		try {
			repository.saveAndFlush(UserBlock.of(blockerId, target, clock.instant()));
		}
		catch (DataIntegrityViolationException e) {
			// 같은 차단을 동시에 두 번 보낸 경우
		}
	}

	/** 차단하지 않았으면 아무 일도 없다 */
	@Transactional
	public void unblock(UUID blockerId, UUID targetId) {
		repository.deleteByBlockerIdAndBlockedId(blockerId, targetId);
	}

	/** 최근에 차단한 순 */
	public List<UserBlock> listOf(UUID blockerId) {
		return repository.findByBlockerIdOrderByCreatedAtDesc(blockerId);
	}

	/** viewerId가 null(로그인하지 않음)이면 비어 있다 */
	public Set<UUID> blockedBy(UUID viewerId) {
		return viewerId == null ? Set.of() : new HashSet<>(repository.findBlockedIds(viewerId));
	}

	public boolean isBlocked(UUID blockerId, UUID blockedId) {
		return blockerId != null && repository.existsByBlockerIdAndBlockedId(blockerId, blockedId);
	}

	/** 운영자 화면용. User마다 차단당한 횟수. 없으면 0 */
	public Map<UUID, Long> blockedCounts(Collection<UUID> userIds) {
		if (userIds.isEmpty()) {
			return Map.of();
		}
		return repository.countByBlockedIds(userIds)
			.stream()
			.collect(Collectors.toMap(row -> (UUID) row[0], row -> (Long) row[1]));
	}

	/** 회원 탈퇴. 그 User가 한 차단과 그 User를 막은 차단을 지운다 */
	public void forget(UUID userId) {
		repository.deleteInvolving(userId);
	}
}
