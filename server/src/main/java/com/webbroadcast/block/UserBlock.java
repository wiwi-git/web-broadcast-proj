package com.webbroadcast.block;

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
 * Blocker가 다른 User 하나를 차단한 기록. 목록 쿼리는 blockerId로 거르고, 차단 목록 화면은 blocked의 닉네임을 보여 준다.
 */
@Entity
@Table(name = "user_block")
public class UserBlock {

	@Id
	private UUID id;

	@Column(nullable = false)
	private UUID blockerId;

	@ManyToOne(optional = false)
	@JoinColumn(name = "blocked_id")
	private User blocked;

	@Column(nullable = false)
	private Instant createdAt;

	protected UserBlock() {
	}

	static UserBlock of(UUID blockerId, User blocked, Instant now) {
		UserBlock block = new UserBlock();
		block.id = UUID.randomUUID();
		block.blockerId = blockerId;
		block.blocked = blocked;
		block.createdAt = now;
		return block;
	}

	public User getBlocked() {
		return blocked;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
