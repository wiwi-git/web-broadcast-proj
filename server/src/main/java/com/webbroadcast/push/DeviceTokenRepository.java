package com.webbroadcast.push;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface DeviceTokenRepository extends JpaRepository<DeviceToken, UUID> {

	Optional<DeviceToken> findByToken(String token);

	List<DeviceToken> findByUserIdIn(Collection<UUID> userIds);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DeviceToken d where d.token = :token and d.userId = :userId")
	int deleteOwned(String token, UUID userId);

	/** 알림을 보내다 죽은 토큰을 알게 되면 바로 지운다 (트랜잭션 밖에서 부른다) */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DeviceToken d where d.token = :token")
	int deleteByTokenValue(String token);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DeviceToken d where d.userId = :userId")
	int deleteAllOf(UUID userId);
}
