package com.webbroadcast.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.UUID;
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
 * 계정마다 하나인 라이브 주소(/live/@닉네임)와 계정마다 하나만 남기는 최근 종료 목록.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class LiveByChannelTest {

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
	void theSameAddressShowsWhateverTheAccountIsBroadcastingNow() throws Exception {
		Cookie owner = signUp("liveowner1");
		// 방송한 적 없으면 오프라인
		mvc.perform(get("/api/channels/liveowner1/live"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.owner.nickname").value("liveowner1"))
			.andExpect(jsonPath("$.broadcast").doesNotExist())
			.andExpect(jsonPath("$.lastEndedAt").doesNotExist());

		String first = startBroadcast(owner);
		mvc.perform(get("/api/channels/liveowner1/live"))
			.andExpect(jsonPath("$.broadcast.id").value(first))
			.andExpect(jsonPath("$.broadcast.status").value("PENDING"));
		goLive(first);
		heartbeat(first, UUID.randomUUID());
		mvc.perform(get("/api/channels/liveowner1/live"))
			.andExpect(jsonPath("$.broadcast.status").value("LIVE"))
			.andExpect(jsonPath("$.broadcast.viewerCount").value(1));

		// 끝나면 오프라인, 마지막 종료 시각이 보인다
		end(first);
		mvc.perform(get("/api/channels/liveowner1/live"))
			.andExpect(jsonPath("$.broadcast").doesNotExist())
			.andExpect(jsonPath("$.lastEndedAt").exists());

		// 다시 켜면 같은 주소에 새 방송이 나온다
		String second = startBroadcast(owner);
		mvc.perform(get("/api/channels/liveowner1/live")).andExpect(jsonPath("$.broadcast.id").value(second));

		mvc.perform(get("/api/channels/nobody-here/live")).andExpect(status().isNotFound());
	}

	@Test
	void recentlyEndedListsEachAccountOnce() throws Exception {
		Cookie owner = signUp("liveowner2");
		for (int i = 0; i < 3; i++) {
			String id = startBroadcast(owner);
			goLive(id);
			end(id);
		}
		mvc.perform(get("/api/broadcasts"))
			.andExpect(jsonPath("$.recentlyEnded[?(@.owner.nickname == 'liveowner2')]", hasSize(1)));

		// 지금 방송 중인 계정은 종료 목록에 없다
		String live = startBroadcast(owner);
		goLive(live);
		mvc.perform(get("/api/broadcasts"))
			.andExpect(jsonPath("$.recentlyEnded[?(@.owner.nickname == 'liveowner2')]", hasSize(0)))
			.andExpect(jsonPath("$.live[?(@.owner.nickname == 'liveowner2')]", hasSize(1)));
	}

	private void end(String id) {
		jdbc.update("update broadcast set status = 'ENDED', ended_at = now() where id = ?::uuid", id);
	}

	private org.springframework.test.web.servlet.ResultActions heartbeat(String broadcastId, UUID viewerId)
			throws Exception {
		return mvc.perform(post("/api/broadcasts/" + broadcastId + "/viewers")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"viewerId\":\"%s\"}".formatted(viewerId)));
	}

	private void goLive(String id) {
		jdbc.update("update broadcast set status = 'LIVE', started_at = now() where id = ?::uuid", id);
	}

	private Cookie signUp(String nickname) throws Exception {
		String username = "liveowner" + users.incrementAndGet() + "@example.com";
		MvcResult result = mvc.perform(json(post("/api/auth/signup"),
				"{\"email\":\"%s\",\"password\":\"password1\",\"nickname\":\"%s\",\"agreeTerms\":true}".formatted(username, nickname)))
			.andExpect(status().isCreated())
			.andReturn();
		jdbc.update("update app_user set email_verified_at = now() where email = ?", username);
		Cookie session = result.getResponse().getCookie("SESSION");
		assertThat(session).isNotNull();
		return session;
	}

	private String startBroadcast(Cookie session) throws Exception {
		MvcResult result = mvc.perform(json(post("/api/broadcasts"), "{\"title\":\"고정 주소 테스트\"}").cookie(session))
			.andExpect(status().isCreated())
			.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.broadcast.id");
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}
}
