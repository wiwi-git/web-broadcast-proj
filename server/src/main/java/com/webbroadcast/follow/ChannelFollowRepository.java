package com.webbroadcast.follow;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface ChannelFollowRepository extends JpaRepository<ChannelFollow, UUID> {

	@Query("select count(f) > 0 from ChannelFollow f where f.followerId = :followerId and f.channel.id = :channelId")
	boolean isFollowing(UUID followerId, UUID channelId);

	@Query("select count(f) from ChannelFollow f where f.channel.id = :channelId")
	long countFollowers(UUID channelId);

	/** 최근에 팔로우한 순 */
	@EntityGraph(attributePaths = "channel")
	List<ChannelFollow> findByFollowerIdOrderByCreatedAtDesc(UUID followerId);

	@Query("select f.followerId from ChannelFollow f where f.channel.id = :channelId")
	List<UUID> findFollowerIds(UUID channelId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from ChannelFollow f where f.followerId = :followerId and f.channel.id = :channelId")
	int deleteFollow(UUID followerId, UUID channelId);

	/** 탈퇴. 그 User가 한 팔로우와 그 User의 Channel을 향한 팔로우 모두 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from ChannelFollow f where f.followerId = :userId or f.channel.id = :userId")
	int deleteInvolving(UUID userId);
}
