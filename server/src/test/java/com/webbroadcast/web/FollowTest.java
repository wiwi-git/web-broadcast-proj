package com.webbroadcast.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
 * Follow 규칙을 실제 PostgreSQL과 보안 필터를 거쳐 확인한다.
 * 로그인한 User가 남의 Channel을 팔로우하고, Channel 조회는 팔로워 수와 내가 팔로우했는지를 알려 준다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class FollowTest {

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
	void followingNeedsLogin() throws Exception {
		signUp("follownologin");
		mvc.perform(put("/api/channels/follownologin/follow").with(csrf())).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/follows")).andExpect(status().isUnauthorized());
		// 로그인하지 않아도 Channel은 보이고, 팔로우하지 않은 것으로 나온다
		mvc.perform(get("/api/channels/follownologin"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.followerCount").value(0))
			.andExpect(jsonPath("$.following").value(false));
	}

	@Test
	void aUserFollowsAndUnfollowsAChannel() throws Exception {
		signUp("followee1");
		Cookie fan = signUp("fan1");

		mvc.perform(put("/api/channels/followee1/follow").with(csrf()).cookie(fan))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.following").value(true))
			.andExpect(jsonPath("$.followerCount").value(1));
		// 두 번 눌러도 한 번만 센다
		mvc.perform(put("/api/channels/followee1/follow").with(csrf()).cookie(fan))
			.andExpect(jsonPath("$.followerCount").value(1));
		mvc.perform(put("/api/channels/followee1/follow").with(csrf()).cookie(signUp("fan2")))
			.andExpect(jsonPath("$.followerCount").value(2));

		mvc.perform(get("/api/channels/followee1").cookie(fan))
			.andExpect(jsonPath("$.following").value(true))
			.andExpect(jsonPath("$.followerCount").value(2));
		mvc.perform(get("/api/follows").cookie(fan))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].channel.nickname").value("followee1"))
			.andExpect(jsonPath("$[0].live").value(false));

		mvc.perform(delete("/api/channels/followee1/follow").with(csrf()).cookie(fan))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.following").value(false))
			.andExpect(jsonPath("$.followerCount").value(1));
		// 팔로우하지 않은 Channel의 팔로우 취소도 오류가 아니다
		mvc.perform(delete("/api/channels/followee1/follow").with(csrf()).cookie(fan)).andExpect(status().isOk());
		mvc.perform(get("/api/follows").cookie(fan)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void followingListShowsLiveChannels() throws Exception {
		Cookie streamer = signUp("followlive");
		Cookie fan = signUp("fan3");
		mvc.perform(put("/api/channels/followlive/follow").with(csrf()).cookie(fan)).andExpect(status().isOk());
		String broadcastId = startBroadcast(streamer);
		jdbc.update("update broadcast set status = 'LIVE', started_at = now() where id = ?::uuid", broadcastId);

		mvc.perform(get("/api/follows").cookie(fan)).andExpect(jsonPath("$[0].live").value(true));
	}

	@Test
	void ownChannelAndMissingChannelsCannotBeFollowed() throws Exception {
		Cookie me = signUp("followself");
		mvc.perform(put("/api/channels/followself/follow").with(csrf()).cookie(me))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("내 채널은 팔로우할 수 없습니다."));
		mvc.perform(put("/api/channels/nobody-here/follow").with(csrf()).cookie(me)).andExpect(status().isNotFound());
	}

	@Test
	void withdrawingRemovesFollows() throws Exception {
		signUp("followee2");
		Cookie fan = signUp("fan4");
		mvc.perform(put("/api/channels/followee2/follow").with(csrf()).cookie(fan)).andExpect(status().isOk());

		mvc.perform(json(post("/api/auth/withdraw"), "{\"password\":\"password1\"}").cookie(fan))
			.andExpect(status().is2xxSuccessful());

		mvc.perform(get("/api/channels/followee2")).andExpect(jsonPath("$.followerCount").value(0));
	}

	@Test
	void blockingAChannelUnfollowsIt() throws Exception {
		signUp("followee3");
		Cookie fan = signUp("fan5");
		mvc.perform(put("/api/channels/followee3/follow").with(csrf()).cookie(fan)).andExpect(status().isOk());
		String followeeId = jdbc.queryForObject("select id::text from app_user where nickname = 'followee3'", String.class);

		mvc.perform(put("/api/blocks/" + followeeId).with(csrf()).cookie(fan)).andExpect(status().is2xxSuccessful());

		mvc.perform(get("/api/channels/followee3").cookie(fan))
			.andExpect(jsonPath("$.blocked").value(true))
			.andExpect(jsonPath("$.following").value(false))
			.andExpect(jsonPath("$.followerCount").value(0));
		mvc.perform(get("/api/follows").cookie(fan)).andExpect(jsonPath("$.length()").value(0));
	}

	private Cookie signUp(String nickname) throws Exception {
		String username = "follow" + users.incrementAndGet() + "@example.com";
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
		MvcResult result = mvc.perform(json(post("/api/broadcasts"), "{\"title\":\"팔로우 테스트 방송\"}").cookie(session))
			.andExpect(status().isCreated())
			.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.broadcast.id");
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}
}
