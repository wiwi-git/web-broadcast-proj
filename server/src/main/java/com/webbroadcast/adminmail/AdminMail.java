package com.webbroadcast.adminmail;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 운영자가 회원에게 보낸 안내 메일 한 번. 받는 사람 목록은 남기지 않고 수만 남긴다 */
@Entity
@Table(name = "admin_mail")
public class AdminMail {

	@Id
	private UUID id;

	/** 보낸 운영자. 탈퇴했으면 null */
	private UUID senderId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MailAudience audience;

	@Column(nullable = false, length = 100)
	private String subject;

	@Column(nullable = false)
	private String body;

	@Column(nullable = false)
	private int recipientCount;

	@Column(nullable = false)
	private int skippedUnverified;

	@Column(nullable = false)
	private int sentCount;

	@Column(nullable = false)
	private int failedCount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private AdminMailStatus status;

	@Column(nullable = false)
	private Instant createdAt;

	private Instant finishedAt;

	protected AdminMail() {
	}

	static AdminMail sending(UUID senderId, MailAudience audience, String subject, String body, int recipientCount,
			int skippedUnverified, Instant now) {
		AdminMail mail = new AdminMail();
		mail.id = UUID.randomUUID();
		mail.senderId = senderId;
		mail.audience = audience;
		mail.subject = subject;
		mail.body = body;
		mail.recipientCount = recipientCount;
		mail.skippedUnverified = skippedUnverified;
		mail.status = AdminMailStatus.SENDING;
		mail.createdAt = now;
		return mail;
	}

	public UUID getId() {
		return id;
	}

	public UUID getSenderId() {
		return senderId;
	}

	public MailAudience getAudience() {
		return audience;
	}

	public String getSubject() {
		return subject;
	}

	public String getBody() {
		return body;
	}

	public int getRecipientCount() {
		return recipientCount;
	}

	public int getSkippedUnverified() {
		return skippedUnverified;
	}

	public int getSentCount() {
		return sentCount;
	}

	public int getFailedCount() {
		return failedCount;
	}

	public AdminMailStatus getStatus() {
		return status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getFinishedAt() {
		return finishedAt;
	}
}
