package com.webbroadcast.block;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface UserBlockRepository extends JpaRepository<UserBlock, UUID> {

	boolean existsByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);

	/** 최근에 차단한 순 */
	@EntityGraph(attributePaths = "blocked")
	List<UserBlock> findByBlockerIdOrderByCreatedAtDesc(UUID blockerId);

	@Query("select b.blocked.id from UserBlock b where b.blockerId = :blockerId")
	List<UUID> findBlockedIds(UUID blockerId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from UserBlock b where b.blockerId = :blockerId and b.blocked.id = :blockedId")
	int deleteByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);

	/** 탈퇴. 그 User가 한 차단과 그 User를 막은 차단 모두 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from UserBlock b where b.blockerId = :userId or b.blocked.id = :userId")
	int deleteInvolving(UUID userId);

	/** [blocked ID, 차단한 사람 수] */
	@Query("select b.blocked.id, count(b) from UserBlock b where b.blocked.id in :userIds group by b.blocked.id")
	List<Object[]> countByBlockedIds(Collection<UUID> userIds);
}
