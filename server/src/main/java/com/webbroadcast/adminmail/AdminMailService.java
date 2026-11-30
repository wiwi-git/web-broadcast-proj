package com.webbroadcast.adminmail;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.webbroadcast.mail.MailProperties;
import com.webbroadcast.mail.MailService;
import com.webbroadcast.user.User;
import com.webbroadcast.user.UserRepository;

import jakarta.annotation.PreDestroy;

/**
 * 운영자가 회원에게 안내 메일을 보낸다.
 *
 * - 어떤 대상을 고르든 이메일 인증을 마친 회원에게만 보낸다. 인증 전 주소는 오타나 남의 주소일 수 있어,
 *   보내면 반송과 스팸 신고로 발송 도메인의 평판이 떨어진다.
 * - 지난 24시간 동안 보낸 통수가 하루 한도(AdminMailProperties.dailyLimit)를 넘으면 보내지 않는다.
 * - 받는 사람마다 따로 보낸다(다른 회원의 주소가 보이지 않는다). 요청은 바로 끝나고, 발송은 한 줄로 차례대로 한다.
 */
@Service
public class AdminMailService {

	public static final int SUBJECT_MAX_LENGTH = 100;
	public static final int BODY_MAX_LENGTH = 5000;
	/** 직접 고를 수 있는 회원 수 */
	public static final int SELECTED_MAX = 100;

	private static final Logger log = LoggerFactory.getLogger(AdminMailService.class);

	/** 받는 사람 수 미리 보기 */
	public record Preview(int recipients, int skippedUnverified, int dailyLimit, int remainingToday) {
	}

	private record Recipients(List<String> emails, int skippedUnverified) {
	}

	private final AdminMailRepository repository;
	private final UserRepository users;
	private final MailService mailService;
	private final MailProperties mailProperties;
	private final AdminMailProperties properties;
	private final Clock clock;
	private final TransactionTemplate transaction;
	/** 발송은 한 번에 하나씩. 두 운영자가 동시에 보내도 발송 서비스의 초당 한도를 넘지 않는다 */
	private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
		Thread thread = new Thread(r, "admin-mail");
		thread.setDaemon(true);
		return thread;
	});

	AdminMailService(AdminMailRepository repository, UserRepository users, MailService mailService,
			MailProperties mailProperties, AdminMailProperties properties, Clock clock,
			PlatformTransactionManager transactionManager) {
		this.repository = repository;
		this.users = users;
		this.mailService = mailService;
		this.mailProperties = mailProperties;
		this.properties = properties;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	@PreDestroy
	void stop() {
		sender.shutdown();
	}

	@Transactional(readOnly = true)
	public Preview preview(MailAudience audience, List<UUID> userIds) {
		Recipients recipients = recipients(audience, userIds);
		return new Preview(recipients.emails().size(), recipients.skippedUnverified(), properties.dailyLimit(),
				remainingToday());
	}

	/**
	 * 기록을 남기고 발송을 시작한다. 발송은 이 요청이 끝난 뒤 이어서 하며, 진행 상황은 기록(list)에서 본다.
	 * 두 요청이 한도를 함께 넘지 않게, 한도 확인부터 기록 저장(커밋)까지 한 번에 하나씩 한다.
	 */
	public synchronized AdminMail send(UUID senderId, MailAudience audience, List<UUID> userIds, String subject,
			String body) {
		String title = subject == null ? "" : subject.strip();
		String text = body == null ? "" : body.strip();
		if (title.isEmpty() || title.length() > SUBJECT_MAX_LENGTH) {
			throw new InvalidAdminMailException("제목은 1~%d자로 써 주세요.".formatted(SUBJECT_MAX_LENGTH));
		}
		if (text.isEmpty() || text.length() > BODY_MAX_LENGTH) {
			throw new InvalidAdminMailException("내용은 1~%d자로 써 주세요.".formatted(BODY_MAX_LENGTH));
		}
		Recipients recipients = transaction.execute(status -> recipients(audience, userIds));
		if (recipients.emails().isEmpty()) {
			throw new InvalidAdminMailException("메일을 받을 수 있는 회원이 없습니다. 이메일 인증을 마친 회원에게만 보냅니다.");
		}
		int remaining = remainingToday();
		if (recipients.emails().size() > remaining) {
			throw new InvalidAdminMailException(
					"운영자 메일은 24시간 동안 %d통까지 보낼 수 있습니다. 지금은 %d명까지 보낼 수 있는데 받을 회원이 %d명입니다."
						.formatted(properties.dailyLimit(), remaining, recipients.emails().size()));
		}
		AdminMail mail = repository.save(AdminMail.sending(senderId, audience, title, text,
				recipients.emails().size(), recipients.skippedUnverified(), clock.instant()));
		String fullSubject = "[Duse Live] " + title;
		String fullBody = text + footer();
		sender.execute(() -> deliver(mail.getId(), recipients.emails(), fullSubject, fullBody));
		return mail;
	}

	@Transactional(readOnly = true)
	public Page<AdminMail> list(int page) {
		return repository.findAllByOrderByCreatedAtDesc(PageRequest.of(Math.max(page, 0), 20));
	}

	private Recipients recipients(MailAudience audience, List<UUID> userIds) {
		if (audience == null) {
			throw new InvalidAdminMailException("받을 회원을 골라 주세요.");
		}
		List<User> chosen = switch (audience) {
			case SELECTED -> {
				List<UUID> ids = userIds == null ? List.of() : List.copyOf(new LinkedHashSet<>(userIds));
				if (ids.isEmpty()) {
					throw new InvalidAdminMailException("메일을 받을 회원을 한 명 이상 골라 주세요.");
				}
				if (ids.size() > SELECTED_MAX) {
					throw new InvalidAdminMailException("직접 고를 수 있는 회원은 %d명까지입니다.".formatted(SELECTED_MAX));
				}
				yield users.findAllById(ids);
			}
			case ALL -> users.findBySuspended(null);
			case ACTIVE -> users.findBySuspended(false);
			case SUSPENDED -> users.findBySuspended(true);
		};
		List<String> emails = new ArrayList<>();
		int skipped = 0;
		for (User user : chosen) {
			if (user.isEmailVerified()) {
				emails.add(user.getEmail());
			}
			else {
				skipped++;
			}
		}
		return new Recipients(emails, skipped);
	}

	private int remainingToday() {
		long used = repository.recipientsSince(clock.instant().minus(Duration.ofHours(24)));
		return (int) Math.max(0, properties.dailyLimit() - used);
	}

	private String footer() {
		return """


				--
				Duse Live 운영자
				이 메일은 Duse Live 회원에게 보내는 서비스 안내입니다. %s
				""".formatted(mailProperties.link("/"));
	}

	private void deliver(UUID mailId, List<String> emails, String subject, String body) {
		int sent = 0;
		int failed = 0;
		for (int i = 0; i < emails.size(); i++) {
			if (i > 0 && !properties.sendInterval().isZero()) {
				try {
					Thread.sleep(properties.sendInterval());
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					break;
				}
			}
			if (mailService.send(emails.get(i), subject, body)) {
				sent++;
			}
			else {
				failed++;
			}
			repository.progress(mailId, sent, failed, AdminMailStatus.SENDING, null);
		}
		// 서버가 멈춰 끊겼으면 보내지 못한 나머지는 실패로 센다
		failed = emails.size() - sent;
		repository.progress(mailId, sent, failed, AdminMailStatus.DONE, clock.instant());
		log.info("운영자 메일을 보냈습니다. id={} 보냄={} 실패={}", mailId, sent, failed);
	}
}
