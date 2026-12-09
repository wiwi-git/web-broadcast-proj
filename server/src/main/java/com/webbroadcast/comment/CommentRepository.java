package com.webbroadcast.comment;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * 목록은 모두 최신순(작성 시각, 같으면 ID 역순)이고, 운영자가 숨긴 Comment는 빠진다.
 * viewerId가 차단한 User의 Comment도 빠진다. viewerId가 null(로그인하지 않음)이면 차단 조건은 아무것도 빼지 않는다.
 */
interface CommentRepository extends JpaRepository<Comment, UUID> {

	/** viewerId가 Author를 차단하지 않았다 (BlockService) */
	String NOT_BLOCKED = " and not exists (select 1 from UserBlock b where b.blockerId = :viewerId and b.blocked.id = c.author.id)";

	@EntityGraph(attributePaths = "author")
	@Query("select c from Comment c where c.videoId = :videoId and c.hiddenAt is null" + NOT_BLOCKED
			+ " order by c.createdAt desc, c.id desc")
	List<Comment> findLatestOnVideo(UUID videoId, UUID viewerId, Limit limit);

	/** cursor로 주어진 Comment보다 오래된 것들 */
	@EntityGraph(attributePaths = "author")
	@Query("""
			select c from Comment c
			where c.videoId = :videoId and c.hiddenAt is null
			  and (c.createdAt < :createdAt or (c.createdAt = :createdAt and c.id < :id))""" + NOT_BLOCKED
			+ " order by c.createdAt desc, c.id desc")
	List<Comment> findOnVideoOlderThan(UUID videoId, UUID viewerId, Instant createdAt, UUID id, Limit limit);

	@Query("select count(c) from Comment c where c.videoId = :videoId and c.hiddenAt is null" + NOT_BLOCKED)
	long countVisibleOnVideo(UUID videoId, UUID viewerId);

	/** 운영자 화면용. 정렬은 pageable로 준다 */
	@EntityGraph(attributePaths = "author")
	Page<Comment> findByHiddenAtIsNotNull(Pageable pageable);

	/** 탈퇴하는 User가 쓴 Comment 모두. 다른 사람의 Content에 단 것도 지운다 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from Comment c where c.author.id = :authorId")
	int deleteByAuthorId(UUID authorId);

	/** 운영자가 숨긴 Video의 Comment ID들 */
	@Query("select c.id from Comment c where c.videoId = :videoId and c.hiddenAt is not null")
	List<UUID> findHiddenIdsOnVideo(UUID videoId);

	@EntityGraph(attributePaths = "author")
	@Query("select c from Comment c where c.broadcastId = :broadcastId and c.hiddenAt is null" + NOT_BLOCKED
			+ " order by c.createdAt desc, c.id desc")
	List<Comment> findLatestOnBroadcast(UUID broadcastId, UUID viewerId, Limit limit);
}
