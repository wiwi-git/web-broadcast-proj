package com.webbroadcast.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.sql.Timestamp;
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
 * Channel은 닉네임으로 찾고, 그 User의 방송 중인 Broadcast와 공개된 Video만 보여 준다.
 * Channel 이름은 처음에 닉네임이고 Owner만 바꿀 수 있다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ChannelTest {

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
	void aNewMembersChannelIsNamedAfterTheirNickname() throws Exception {
		signUp("새채널");

		mvc.perform(get("/api/channels/{nickname}", "새채널"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.owner.nickname").value("새채널"))
			.andExpect(jsonPath("$.owner.channelName").value("새채널"))
			.andExpect(jsonPath("$.owner.email").doesNotExist())
			.andExpect(jsonPath("$.createdAt").isNotEmpty())
			.andExpect(jsonPath("$.live").isEmpty())
			.andExpect(jsonPath("$.videos.totalItems").value(0));
	}

	@Test
	void unknownChannelsAreNotFound() throws Exception {
		mvc.perform(get("/api/channels/{nickname}", "없는사람"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("채널을 찾을 수 없습니다."));
	}

	@Test
	void theChannelShowsOnlyThatMembersLiveBroadcastAndPublishedVideos() throws Exception {
		Cookie owner = signUp("채널주인");
		Cookie other = signUp("다른사람");
		UUID ownerId = userId("채널주인");
		String liveId = liveBroadcast(owner);
		liveBroadcast(other);

		UUID older = insertVideo(ownerId, "PUBLISHED", Instant.now().minus(2, ChronoUnit.HOURS), false);
		UUID newer = insertVideo(ownerId, "PUBLISHED", Instant.now().minus(1, ChronoUnit.HOURS), false);
		insertVideo(ownerId, "PROCESSING", Instant.now(), false);
		insertVideo(ownerId, "FAILED", Instant.now(), false);
		insertVideo(ownerId, "PUBLISHED", Instant.now(), true);
		insertVideo(userId("다른사람"), "PUBLISHED", Instant.now(), false);

		// Owner가 자기 Channel을 볼 때도 처리 중·실패한 Video는 빠진다
		mvc.perform(get("/api/channels/{nickname}", "채널주인").cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.live.id").value(liveId))
			.andExpect(jsonPath("$.live.owner.channelName").value("채널주인"))
			.andExpect(jsonPath("$.videos.totalItems").value(2))
			.andExpect(jsonPath("$.videos.items[0].id").value(newer.toString()))
			.andExpect(jsonPath("$.videos.items[1].id").value(older.toString()));
	}

	@Test
	void endedOrHiddenBroadcastsAreNotOnTheChannel() throws Exception {
		Cookie owner = signUp("끝난방송");
		String ended = liveBroadcast(owner);
		jdbc.update("update broadcast set status = 'ENDED', ended_at = now() where id = ?", UUID.fromString(ended));
		mvc.perform(get("/api/channels/{nickname}", "끝난방송")).andExpect(jsonPath("$.live").isEmpty());

		// 숨기면 방송이 끝나지만, 숨김 표시만 된 순간에도 Channel에는 보이지 않는다
		String hidden = liveBroadcast(owner);
		jdbc.update("update broadcast set hidden_at = now() where id = ?", UUID.fromString(hidden));
		mvc.perform(get("/api/channels/{nickname}", "끝난방송")).andExpect(jsonPath("$.live").isEmpty());
	}

	@Test
	void suspendedMembersChannelsStayVisible() throws Exception {
		signUp("정지된사람");
		jdbc.update("update app_user set suspended_at = now() where nickname = ?", "정지된사람");

		mvc.perform(get("/api/channels/{nickname}", "정지된사람"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.owner.channelName").value("정지된사람"));
	}

	@Test
	void theOwnerRenamesTheirChannelAndTheAddressStays() throws Exception {
		Cookie owner = signUp("이름바꿈");
		String broadcastId = liveBroadcast(owner);

		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"  나의 첫 채널  \"}").cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nickname").value("이름바꿈"))
			.andExpect(jsonPath("$.channelName").value("나의 첫 채널"));

		mvc.perform(get("/api/channels/{nickname}", "이름바꿈"))
			.andExpect(jsonPath("$.owner.channelName").value("나의 첫 채널"));
		// Content의 주인 표시에도 바뀐 이름이 나온다
		mvc.perform(get("/api/broadcasts/{id}", broadcastId))
			.andExpect(jsonPath("$.owner.nickname").value("이름바꿈"))
			.andExpect(jsonPath("$.owner.channelName").value("나의 첫 채널"));
	}

	@Test
	void channelNamesMayRepeatButMustFitTheLength() throws Exception {
		Cookie first = signUp("같은이름1");
		Cookie second = signUp("같은이름2");
		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"같은 채널\"}").cookie(first)).andExpect(status().isOk());
		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"같은 채널\"}").cookie(second)).andExpect(status().isOk());

		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"   \"}").cookie(first))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("채널 이름은 1~30자여야 합니다."));
		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"%s\"}".formatted("가".repeat(31))).cookie(first))
			.andExpect(status().isBadRequest());
		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"%s\"}".formatted("가".repeat(30))).cookie(first))
			.andExpect(status().isOk());
	}

	@Test
	void renamingNeedsLogin() throws Exception {
		mvc.perform(json(patch("/api/channels/me"), "{\"name\":\"익명\"}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void myVideosIncludeProcessingAndFailedButOnlyMine() throws Exception {
		Cookie owner = signUp("내영상주인");
		UUID ownerId = userId("내영상주인");
		UUID published = insertVideo(ownerId, "PUBLISHED", Instant.now().minus(3, ChronoUnit.HOURS), false);
		UUID failed = insertVideo(ownerId, "FAILED", Instant.now().minus(2, ChronoUnit.HOURS), false);
		UUID processing = insertVideo(ownerId, "PROCESSING", Instant.now().minus(1, ChronoUnit.HOURS), false);
		insertVideo(ownerId, "PUBLISHED", Instant.now(), true);
		signUp("남의영상");
		insertVideo(userId("남의영상"), "PROCESSING", Instant.now(), false);

		mvc.perform(get("/api/videos/mine").cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalItems").value(3))
			.andExpect(jsonPath("$.items[0].id").value(processing.toString()))
			.andExpect(jsonPath("$.items[0].status").value("PROCESSING"))
			.andExpect(jsonPath("$.items[1].id").value(failed.toString()))
			.andExpect(jsonPath("$.items[2].id").value(published.toString()));

		mvc.perform(get("/api/videos/mine")).andExpect(status().isUnauthorized());
	}

	private Cookie signUp(String nickname) throws Exception {
		String email = "channel" + users.incrementAndGet() + "@example.com";
		MvcResult result = mvc.perform(json(post("/api/auth/signup"),
				"{\"email\":\"%s\",\"password\":\"password1\",\"nickname\":\"%s\",\"agreeTerms\":true}".formatted(email, nickname)))
			.andExpect(status().isCreated())
			.andReturn();
		// 방송·업로드·댓글은 이메일 인증을 마친 회원만 할 수 있다. 인증 흐름 자체는 AccountTest가 확인한다
		jdbc.update("update app_user set email_verified_at = now() where email = ?", email);
		Cookie session = result.getResponse().getCookie("SESSION");
		assertThat(session).isNotNull();
		return session;
	}

	private UUID userId(String nickname) {
		return jdbc.queryForObject("select id from app_user where nickname = ?", UUID.class, nickname);
	}

	/** 미디어 서버 없이 방송 중으로 만든다 */
	private String liveBroadcast(Cookie session) throws Exception {
		MvcResult result = mvc.perform(json(post("/api/broadcasts"), "{\"title\":\"채널 테스트 방송\"}").cookie(session))
			.andExpect(status().isCreated())
			.andReturn();
		String id = JsonPath.read(result.getResponse().getContentAsString(), "$.broadcast.id");
		jdbc.update("update broadcast set status = 'LIVE', started_at = now(), version = version + 1 where id = ?",
				UUID.fromString(id));
		return id;
	}

	/** 변환 없이 상태만 정한 Video를 넣는다 */
	private UUID insertVideo(UUID ownerId, String status, Instant createdAt, boolean hidden) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				insert into video (id, owner_id, title, status, original_extension, size_bytes, created_at, hidden_at)
				values (?, ?, '채널 영상', ?, 'mp4', 1, ?, ?)""",
				id, ownerId, status, Timestamp.from(createdAt), hidden ? Timestamp.from(Instant.now()) : null);
		return id;
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}
}
