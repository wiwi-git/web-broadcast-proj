package com.webbroadcast.video;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VideoRepository extends JpaRepository<Video, UUID> {

	String NOT_BLOCKED = " and not exists (select 1 from UserBlock b where b.blockerId = :viewerId and b.blocked.id = v.owner.id)";

	/** 운영자 화면용. 정렬은 pageable로 준다 */
	@EntityGraph(attributePaths = "owner")
	Page<Video> findByHiddenAtIsNotNull(Pageable pageable);

	/** viewerId(없으면 null)가 차단한 User의 Video는 빠진다 (BlockService) */
	@EntityGraph(attributePaths = "owner")
	@Query(value = "select v from Video v where v.status = :status and v.hiddenAt is null" + NOT_BLOCKED
			+ " order by v.createdAt desc",
			countQuery = "select count(v) from Video v where v.status = :status and v.hiddenAt is null" + NOT_BLOCKED)
	Page<Video> findVisible(VideoStatus status, UUID viewerId, Pageable pageable);

	/** 내 동영상: 변환 중·실패한 것까지, 최신순 */
	@EntityGraph(attributePaths = "owner")
	Page<Video> findByOwnerIdAndHiddenAtIsNullOrderByCreatedAtDesc(UUID ownerId, Pageable pageable);

	/** Channel의 동영상 목록 */
	@EntityGraph(attributePaths = "owner")
	Page<Video> findByOwnerIdAndStatusAndHiddenAtIsNullOrderByCreatedAtDesc(UUID ownerId, VideoStatus status,
			Pageable pageable);

	List<Video> findByOwnerId(UUID ownerId);

	/** Owner가 올린 Original 크기의 합계(바이트). 변환 중·실패한 Video도 디스크를 쓰므로 모두 센다. */
	@Query("select coalesce(sum(v.sizeBytes), 0) from Video v where v.owner.id = :ownerId")
	long totalSizeOfOwner(@Param("ownerId") UUID ownerId);
}
