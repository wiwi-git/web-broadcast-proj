package com.webbroadcast.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;
import com.webbroadcast.mail.MailService;

import jakarta.servlet.http.Cookie;

/**
 * 운영자가 회원에게 안내 메일을 보내는 흐름. 메일은 보내지 않고 MailService를 가짜로 바꿔 받는 사람과 내용을 확인한다.
 * 하루 한도는 20통으로 줄여 둔다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AdminMailTest {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("media.storage-root", storage::toString);
		registry.add("mediamtx.api-url", () -> "http://127.0.0.1:1");
		registry.add("toss.client-key", () -> "");
		registry.add("toss.secret-key", () -> "");
		registry.add("admin-mail.daily-limit", () -> "20");
		registry.add("admin-mail.send-interval", () -> "0s");
	}

	private static final AtomicInteger users = new AtomicInteger();

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@MockitoBean
	MailService mailService;

	record Account(String email, String id, Cookie session) {
	}

	@BeforeEach
	void mailIsDelivered() {
		when(mailService.send(anyString(), anyString(), anyString())).thenReturn(true);
	}

	@Test
	void onlyAdminsSendMail() throws Exception {
		Account member = signUp("메일일반", true);
		mvc.perform(json(post("/api/admin/mails"), "{\"audience\":\"ALL\",\"subject\":\"공지\",\"body\":\"내용\"}")
				.cookie(member.session()))
			.andExpect(status().isForbidden());
		mvc.perform(get("/api/admin/mails")).andExpect(status().isUnauthorized());
	}

	@Test
	void selectedMembersGetTheMailExceptUnverifiedOnes() throws Exception {
		Account admin = admin("메일운영자1");
		Account verified = signUp("메일받는회원", true);
		Account unverified = signUp("메일인증전", false);
		String audience = "\"audience\":\"SELECTED\",\"userIds\":[\"%s\",\"%s\"]".formatted(verified.id(),
				unverified.id());

		mvc.perform(json(post("/api/admin/mails/preview"), "{" + audience + "}").cookie(admin.session()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.recipients").value(1))
			.andExpect(jsonPath("$.skippedUnverified").value(1))
			.andExpect(jsonPath("$.dailyLimit").value(20));

		MvcResult result = mvc
			.perform(json(post("/api/admin/mails"),
					"{" + audience + ",\"subject\":\" 점검 안내 \",\"body\":\"내일 새벽 점검합니다.\"}")
				.cookie(admin.session()))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.recipientCount").value(1))
			.andExpect(jsonPath("$.skippedUnverified").value(1))
			.andExpect(jsonPath("$.subject").value("점검 안내"))
			.andReturn();
		String mailId = JsonPath.read(result.getResponse().getContentAsString(), "$.id");

		awaitDone(admin, mailId);
		ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
		verify(mailService).send(eq(verified.email()), eq("[Duse Live] 점검 안내"), body.capture());
		assertThat(body.getValue()).startsWith("내일 새벽 점검합니다.").contains("Duse Live 회원에게 보내는 서비스 안내");
		verify(mailService, never()).send(eq(unverified.email()), eq("[Duse Live] 점검 안내"), anyString());
		mvc.perform(get("/api/admin/mails").cookie(admin.session()))
			.andExpect(jsonPath("$.items[?(@.id == '%s')].sentCount".formatted(mailId)).value(1))
			.andExpect(jsonPath("$.items[?(@.id == '%s')].failedCount".formatted(mailId)).value(0));
	}

	@Test
	void suspendedAudienceReachesOnlySuspendedMembers() throws Exception {
		Account admin = admin("메일운영자2");
		Account suspended = signUp("메일정지회원", true);
		jdbc.update("update app_user set suspended_at = now() where email = ?", suspended.email());
		Integer expected = jdbc.queryForObject(
				"select count(*) from app_user where suspended_at is not null and email_verified_at is not null",
				Integer.class);

		mvc.perform(json(post("/api/admin/mails/preview"), "{\"audience\":\"SUSPENDED\"}").cookie(admin.session()))
			.andExpect(jsonPath("$.recipients").value(expected));
		Integer all = jdbc.queryForObject("select count(*) from app_user where email_verified_at is not null",
				Integer.class);
		mvc.perform(json(post("/api/admin/mails/preview"), "{\"audience\":\"ALL\"}").cookie(admin.session()))
			.andExpect(jsonPath("$.recipients").value(all));
		mvc.perform(json(post("/api/admin/mails/preview"), "{\"audience\":\"ACTIVE\"}").cookie(admin.session()))
			.andExpect(jsonPath("$.recipients").value(all - expected));

		MvcResult result = mvc
			.perform(json(post("/api/admin/mails"),
					"{\"audience\":\"SUSPENDED\",\"subject\":\"정지 안내\",\"body\":\"정지 사유를 알려 드립니다.\"}")
				.cookie(admin.session()))
			.andExpect(status().isAccepted())
			.andReturn();
		awaitDone(admin, JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
		verify(mailService).send(eq(suspended.email()), eq("[Duse Live] 정지 안내"), anyString());
		verify(mailService, never()).send(eq(admin.email()), eq("[Duse Live] 정지 안내"), anyString());
	}

	@Test
	void mailOverTheDailyLimitIsRefused() throws Exception {
		Account admin = admin("메일운영자3");
		Account member = signUp("메일한도회원", true);
		String selected = "\"audience\":\"SELECTED\",\"userIds\":[\"%s\"]".formatted(member.id());
		// 지난 24시간 동안 이미 20통을 보낸 것으로 만든다
		jdbc.update("""
				insert into admin_mail (id, audience, subject, body, recipient_count, skipped_unverified, status, created_at)
				values (gen_random_uuid(), 'ALL', '앞선 메일', '내용', 20, 0, 'DONE', now())""");
		try {
			mvc.perform(json(post("/api/admin/mails/preview"), "{" + selected + "}").cookie(admin.session()))
				.andExpect(jsonPath("$.remainingToday").value(0));
			mvc.perform(json(post("/api/admin/mails"), "{" + selected + ",\"subject\":\"한도\",\"body\":\"넘침\"}")
					.cookie(admin.session()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("24시간 동안 20통까지")));
		}
		finally {
			jdbc.update("delete from admin_mail where subject = '앞선 메일'");
		}
		verify(mailService, never()).send(eq(member.email()), eq("[Duse Live] 한도"), anyString());
	}

	@Test
	void invalidRequestsAreRefused() throws Exception {
		Account admin = admin("메일운영자4");
		Account unverified = signUp("메일인증전2", false);
		mvc.perform(json(post("/api/admin/mails"), "{\"audience\":\"SELECTED\",\"subject\":\"제목\",\"body\":\"내용\"}")
				.cookie(admin.session()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("메일을 받을 회원을 한 명 이상 골라 주세요."));
		mvc.perform(json(post("/api/admin/mails"), "{\"audience\":\"ALL\",\"subject\":\" \",\"body\":\"내용\"}")
				.cookie(admin.session()))
			.andExpect(status().isBadRequest());
		mvc.perform(json(post("/api/admin/mails"),
				"{\"audience\":\"SELECTED\",\"userIds\":[\"%s\"],\"subject\":\"제목\",\"body\":\"내용\"}"
					.formatted(unverified.id()))
				.cookie(admin.session()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("메일을 받을 수 있는 회원이 없습니다")));
	}

	private void awaitDone(Account admin, String mailId) throws Exception {
		for (int i = 0; i < 50; i++) {
			String json = mvc.perform(get("/api/admin/mails").cookie(admin.session()))
				.andReturn()
				.getResponse()
				.getContentAsString();
			java.util.List<String> statuses = JsonPath.read(json, "$.items[?(@.id == '%s')].status".formatted(mailId));
			if (statuses.contains("DONE")) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("메일 발송이 끝나지 않았습니다: " + mailId);
	}

	private Account admin(String nickname) throws Exception {
		Account account = signUp(nickname, true);
		jdbc.update("update app_user set role = 'ADMIN' where email = ?", account.email());
		MvcResult result = mvc
			.perform(json(post("/api/auth/login"),
					"{\"email\":\"%s\",\"password\":\"password1\"}".formatted(account.email())))
			.andExpect(status().isOk())
			.andReturn();
		return new Account(account.email(), account.id(), result.getResponse().getCookie("SESSION"));
	}

	private Account signUp(String nickname, boolean verified) throws Exception {
		String email = "adminmail" + users.incrementAndGet() + "@example.com";
		MvcResult result = mvc
			.perform(json(post("/api/auth/signup"),
					"{\"email\":\"%s\",\"password\":\"password1\",\"nickname\":\"%s\",\"agreeTerms\":true}"
						.formatted(email, nickname)))
			.andExpect(status().isCreated())
			.andReturn();
		if (verified) {
			jdbc.update("update app_user set email_verified_at = now() where email = ?", email);
		}
		return new Account(email, JsonPath.read(result.getResponse().getContentAsString(), "$.user.id"),
				result.getResponse().getCookie("SESSION"));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}
}
