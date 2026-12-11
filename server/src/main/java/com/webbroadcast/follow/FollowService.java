package com.webbroadcast.follow;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.webbroadcast.user.User;

/**
 * 로그인한 User가 다른 User의 Channel을 팔로우한다. 팔로우한 Channel에서 방송을 시작하면
 * 팔로워의 휴대폰에 알림이 간다(push 패키지). 내 Channel은 팔로우할 수 없다.
 */
@Service
public class FollowService {

	private final ChannelFollowRepository repository;
	private final Clock clock;

	FollowService(ChannelFollowRepository repository, Clock clock) {
		this.repository = repository;
		this.clock = clock;
	}

	/** 이미 팔로우했으면 그대로 둔다 */
	public void follow(UUID followerId, User channel) {
		if (followerId.equals(channel.getId())) {
			throw new InvalidFollowException("내 채널은 팔로우할 수 없습니다.");
		}
		if (repository.isFollowing(followerId, channel.getId())) {
			return;
		}
		try {
			repository.saveAndFlush(ChannelFollow.of(followerId, channel, clock.instant()));
		}
		catch (DataIntegrityViolationException e) {
			// 같은 팔로우를 동시에 두 번 보낸 경우
		}
	}

	/** 팔로우하지 않았으면 아무 일도 없다 */
	@Transactional
	public void unfollow(UUID followerId, UUID channelId) {
		repository.deleteFollow(followerId, channelId);
	}

	/** followerId가 null(로그인하지 않음)이면 false */
	public boolean isFollowing(UUID followerId, UUID channelId) {
		return followerId != null && repository.isFollowing(followerId, channelId);
	}

	public long followerCount(UUID channelId) {
		return repository.countFollowers(channelId);
	}

	/** 최근에 팔로우한 순 */
	public List<ChannelFollow> followingOf(UUID followerId) {
		return repository.findByFollowerIdOrderByCreatedAtDesc(followerId);
	}

	/** 방송 시작 알림을 받을 User들 */
	public List<UUID> followerIds(UUID channelId) {
		return repository.findFollowerIds(channelId);
	}

	/** 회원 탈퇴. 그 User가 한 팔로우와 그 User의 Channel을 향한 팔로우를 지운다 */
	public void forget(UUID userId) {
		repository.deleteInvolving(userId);
	}
}
