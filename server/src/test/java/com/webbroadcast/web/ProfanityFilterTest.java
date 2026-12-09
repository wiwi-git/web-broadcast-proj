package com.webbroadcast.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/**
 * 금칙어(Profanity)가 든 댓글·방송 제목·닉네임·채널 이름을 실제 API에서 거절하는지 확인한다.
 * 어떤 낱말이 걸리는지는 ProfanityTest가 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ProfanityFilterTest {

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
	}

	private static final AtomicInteger users = new AtomicInteger();

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void commentsWithProfanityAreRejected() throws Exception {
		Cookie viewer = signUp("깨끗한시청자");
		String broadcastId = startBroadcast(signUp("깨끗한방송자"));

		mvc.perform(json(post("/api/broadcasts/" + broadcastId + "/comments"), "{\"body\":\"방송 왜 이래 씨 발\"}")
				.cookie(viewer))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("사용할 수 없는 표현이 들어 있습니다."));
		writeComment(viewer, broadcastId);
	}

	@Test
	void broadcastTitlesWithProfanityAreRejected() throws Exception {
		mvc.perform(json(post("/api/broadcasts"), "{\"title\":\"병신 같은 방송\"}").cookie(signUp("제목방송자")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("사용할 수 없는 표현이 들어 있습니다."));
	}

	@Test
	void nicknamesAndChannelNamesWithProfanityAreRejected() throws Exception {
		mvc.perform(json(post("/api/auth/signup"),
				"{\"email\":\"bad-nick@example.com\",\"password\":\"password1\",\"nickname\":\"씨발이\",\"agreeTerms\":true}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("닉네임에 사용할 수 없는 표현이 들어 있습니다."));

		Cookie owner = signUp("채널주인");
		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"fuck channel\"}").cookie(owner))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("채널 이름에 사용할 수 없는 표현이 들어 있습니다."));
		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"즐거운 채널\"}").cookie(owner))
			.andExpect(status().isOk());
	}

	private Cookie signUp(String nickname) throws Exception {
		String username = "profanity" + users.incrementAndGet() + "@example.com";
		MvcResult result = mvc.perform(json(post("/api/auth/signup"),
				"{\"email\":\"%s\",\"password\":\"password1\",\"nickname\":\"%s\",\"agreeTerms\":true}".formatted(username, nickname)))
			.andExpect(status().isCreated())
			.andReturn();
		// 방송·업로드·댓글은 이메일 인증을 마친 회원만 할 수 있다. 인증 흐름 자체는 AccountTest가 확인한다
		jdbc.update("update app_user set email_verified_at = now() where email = ?", username);
		Cookie session = result.getResponse().getCookie("SESSION");
		assertThat(session).isNotNull();
		return session;
	}

	private String startBroadcast(Cookie session) throws Exception {
		MvcResult result = mvc.perform(json(post("/api/broadcasts"), "{\"title\":\"금칙어 테스트 방송\"}").cookie(session))
			.andExpect(status().isCreated())
			.andReturn();
		return read(result, "$.broadcast.id");
	}

	private String writeComment(Cookie session, String broadcastId) throws Exception {
		MvcResult result = mvc.perform(json(post("/api/broadcasts/" + broadcastId + "/comments"), "{\"body\":\"댓글\"}")
				.cookie(session))
			.andExpect(status().isCreated())
			.andReturn();
		return read(result, "$.id");
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}

	private static String read(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path);
	}
}
