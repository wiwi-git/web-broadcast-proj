package com.webbroadcast.broadcast;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface BroadcastRepository extends JpaRepository<Broadcast, UUID> {

	@EntityGraph(attributePaths = "owner")
	List<Broadcast> findByStatusAndHiddenAtIsNullOrderByStartedAtDesc(BroadcastStatus status);

	/** 최근 종료 목록을 계정마다 하나로 줄이기 전의 후보 */
	@EntityGraph(attributePaths = "owner")
	List<Broadcast> findTop200ByStatusAndHiddenAtIsNullOrderByEndedAtDesc(BroadcastStatus status);

	/** 계정의 고정 라이브 주소(/live/@닉네임)에 띄울 지금 방송(준비 중이거나 방송 중) */
	@EntityGraph(attributePaths = "owner")
	Optional<Broadcast> findFirstByOwnerIdAndStatusInAndHiddenAtIsNullOrderByCreatedAtDesc(UUID ownerId,
			Collection<BroadcastStatus> statuses);

	/** 계정의 마지막으로 끝난 방송. 오프라인 안내에 그 시각을 보여 준다 */
	Optional<Broadcast> findFirstByOwnerIdAndStatusAndHiddenAtIsNullOrderByEndedAtDesc(UUID ownerId,
			BroadcastStatus status);

	/** 운영자 화면용. 정렬은 pageable로 준다 */
	@EntityGraph(attributePaths = "owner")
	Page<Broadcast> findByHiddenAtIsNotNull(Pageable pageable);

	/** Channel에 띄울 방송 중인 Broadcast */
	@EntityGraph(attributePaths = "owner")
	Optional<Broadcast> findFirstByOwnerIdAndStatusAndHiddenAtIsNullOrderByStartedAtDesc(UUID ownerId,
			BroadcastStatus status);

	Optional<Broadcast> findFirstByOwnerIdAndStatusIn(UUID ownerId, Collection<BroadcastStatus> statuses);

	List<Broadcast> findByStatusIn(Collection<BroadcastStatus> statuses);

	/** 탈퇴하는 User의 Broadcast 모두. Comment는 DB에서 함께 지워진다 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from Broadcast b where b.owner.id = :ownerId")
	int deleteByOwnerId(UUID ownerId);
}
