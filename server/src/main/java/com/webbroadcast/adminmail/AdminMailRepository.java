package com.webbroadcast.adminmail;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface AdminMailRepository extends JpaRepository<AdminMail, UUID> {

	Page<AdminMail> findAllByOrderByCreatedAtDesc(Pageable pageable);

	/** since 이후에 보내기 시작한 운영자 메일의 받는 사람 수 합 */
	@Query("select coalesce(sum(m.recipientCount), 0) from AdminMail m where m.createdAt > :since")
	long recipientsSince(@Param("since") Instant since);

	/** 보내는 동안 진행 상황을 적는다. finishedAt이 있으면 끝난 것이다 */
	@Transactional
	@Modifying
	@Query("""
			update AdminMail m set m.sentCount = :sent, m.failedCount = :failed, m.status = :status,
			       m.finishedAt = :finishedAt
			where m.id = :id""")
	void progress(@Param("id") UUID id, @Param("sent") int sent, @Param("failed") int failed,
			@Param("status") AdminMailStatus status, @Param("finishedAt") Instant finishedAt);
}
