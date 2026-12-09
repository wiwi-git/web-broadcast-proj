package com.webbroadcast.follow;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.webbroadcast.user.User;

/**
 * Follower가 다른 User의 Channel 하나를 팔로우한 기록. 팔로잉 목록 화면은 channel의 닉네임과 Channel 이름을 보여 준다.
 */
@Entity
@Table(name = "channel_follow")
public class ChannelFollow {

	@Id
	private UUID id;

	@Column(nullable = false)
	private UUID followerId;

	@ManyToOne(optional = false)
	@JoinColumn(name = "channel_id")
	private User channel;

	@Column(nullable = false)
	private Instant createdAt;

	protected ChannelFollow() {
	}

	static ChannelFollow of(UUID followerId, User channel, Instant now) {
		ChannelFollow follow = new ChannelFollow();
		follow.id = UUID.randomUUID();
		follow.followerId = followerId;
		follow.channel = channel;
		follow.createdAt = now;
		return follow;
	}

	/** 팔로우한 Channel의 주인 */
	public User getChannel() {
		return channel;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
