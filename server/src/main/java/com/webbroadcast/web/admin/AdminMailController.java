package com.webbroadcast.web.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.webbroadcast.adminmail.AdminMail;
import com.webbroadcast.adminmail.AdminMailService;
import com.webbroadcast.adminmail.AdminMailStatus;
import com.webbroadcast.adminmail.MailAudience;
import com.webbroadcast.user.CurrentUser;

/** 운영자가 회원에게 안내 메일을 보낸다. 운영자(ADMIN)만 쓴다 (SecurityConfig의 /api/admin/**). */
@RestController
public class AdminMailController {

	static final String PATH = ModerationController.PATH + "/mails";

	/** userIds는 audience가 SELECTED일 때만 쓴다 */
	record AudienceRequest(MailAudience audience, List<UUID> userIds) {
	}

	record SendRequest(MailAudience audience, List<UUID> userIds, String subject, String body) {
	}

	record AdminMailResponse(UUID id, MailAudience audience, String subject, String body, int recipientCount,
			int skippedUnverified, int sentCount, int failedCount, AdminMailStatus status, Instant createdAt,
			Instant finishedAt) {
		static AdminMailResponse from(AdminMail mail) {
			return new AdminMailResponse(mail.getId(), mail.getAudience(), mail.getSubject(), mail.getBody(),
					mail.getRecipientCount(), mail.getSkippedUnverified(), mail.getSentCount(), mail.getFailedCount(),
					mail.getStatus(), mail.getCreatedAt(), mail.getFinishedAt());
		}
	}

	record AdminMailPageResponse(List<AdminMailResponse> items, int page, int totalPages, long totalItems) {
	}

	private final AdminMailService adminMailService;

	AdminMailController(AdminMailService adminMailService) {
		this.adminMailService = adminMailService;
	}

	/** 보내기 전에 받는 사람 수와 오늘 남은 한도를 본다 */
	@PostMapping(PATH + "/preview")
	AdminMailService.Preview preview(@RequestBody AudienceRequest request) {
		return adminMailService.preview(request.audience(), request.userIds());
	}

	/** 기록을 남기고 바로 돌아온다. 발송은 이어서 하며 진행 상황은 목록에서 본다 */
	@PostMapping(PATH)
	@ResponseStatus(HttpStatus.ACCEPTED)
	AdminMailResponse send(@AuthenticationPrincipal CurrentUser admin, @RequestBody SendRequest request) {
		return AdminMailResponse.from(adminMailService.send(admin.id(), request.audience(), request.userIds(),
				request.subject(), request.body()));
	}

	/** 보낸 메일, 최근 순 20개씩 */
	@GetMapping(PATH)
	AdminMailPageResponse list(@RequestParam(defaultValue = "0") int page) {
		Page<AdminMail> found = adminMailService.list(page);
		return new AdminMailPageResponse(found.getContent().stream().map(AdminMailResponse::from).toList(),
				found.getNumber(), found.getTotalPages(), found.getTotalElements());
	}
}
