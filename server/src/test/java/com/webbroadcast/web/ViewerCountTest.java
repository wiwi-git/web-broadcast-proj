package com.webbroadcast.web;

import static org.assertj.core.api.Assertions.assertThat;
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
 * 라이브 시청 인원을 실제 PostgreSQL과 보안 필터를 거쳐 확인한다.
 * 시청 화면이 보내는 하트비트는 로그인·CSRF 없이 받고, 최근 45초 안에 보낸 기기 수를 방송 상세·목록·Channel에 담는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ViewerCountTest {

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
	void countsDevicesWatchingALiveBroadcast() throws Exception {
		String id = startBroadcast(signUp("viewersowner1"));
		goLive(id);

		UUID phone = UUID.randomUUID();
		// 로그인도 CSRF 토큰도 없이 받는다
		heartbeat(id, phone).andExpect(status().isNoContent());
		heartbeat(id, phone).andExpect(status().isNoContent());
		heartbeat(id, UUID.randomUUID()).andExpect(status().isNoContent());

		// 같은 기기는 한 번만 센다
		mvc.perform(get("/api/broadcasts/" + id)).andExpect(jsonPath("$.viewerCount").value(2));
		mvc.perform(get("/api/broadcasts")).andExpect(jsonPath("$.live[?(@.id == '%s')].viewerCount".formatted(id)).value(2));
		mvc.perform(get("/api/channels/viewersowner1")).andExpect(jsonPath("$.live.viewerCount").value(2));
	}

	@Test
	void forgetsDevicesThatStoppedWatching() throws Exception {
		String id = startBroadcast(signUp("viewersowner2"));
		goLive(id);
		UUID gone = UUID.randomUUID();
		heartbeat(id, gone);
		heartbeat(id, UUID.randomUUID());
		// 1분 전에 마지막으로 보낸 기기는 나간 것으로 본다
		jdbc.update("update broadcast_viewer set seen_at = now() - interval '1 minute' where viewer_id = ?", gone);

		mvc.perform(get("/api/broadcasts/" + id)).andExpect(jsonPath("$.viewerCount").value(1));
	}

	@Test
	void doesNotCountBroadcastsThatAreNotLive() throws Exception {
		String id = startBroadcast(signUp("viewersowner3"));
		// 아직 송출 전(PENDING)이면 받기만 하고 세지 않는다
		heartbeat(id, UUID.randomUUID()).andExpect(status().isNoContent());
		assertThat(jdbc.queryForObject("select count(*) from broadcast_viewer where broadcast_id = ?::uuid",
				Integer.class, id)).isZero();
		mvc.perform(get("/api/broadcasts/" + id)).andExpect(jsonPath("$.viewerCount").doesNotExist());

		heartbeat(UUID.randomUUID().toString(), UUID.randomUUID()).andExpect(status().isNotFound());
		mvc.perform(post("/api/broadcasts/" + id + "/viewers").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest());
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
		String username = "viewers" + users.incrementAndGet() + "@example.com";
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
		MvcResult result = mvc.perform(json(post("/api/broadcasts"), "{\"title\":\"시청 인원 테스트\"}").cookie(session))
			.andExpect(status().isCreated())
			.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.broadcast.id");
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}
}
