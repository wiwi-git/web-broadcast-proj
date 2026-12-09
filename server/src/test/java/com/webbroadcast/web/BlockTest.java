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
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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
 * Block 규칙을 실제 PostgreSQL과 보안 필터를 거쳐 확인한다.
 * Blocker에게는 Blocked User의 Broadcast·Video·Comment가 보이지 않고,
 * Blocked User는 Blocker의 Broadcast·Video에 Comment를 쓸 수 없다. 다른 사람에게는 그대로 보인다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class BlockTest {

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

	private record Account(String username, String id, Cookie session) {
	}

	private static final AtomicInteger users = new AtomicInteger();

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void blockingNeedsLogin() throws Exception {
		Account someone = signUp("로그인필요");
		mvc.perform(put("/api/blocks/" + someone.id()).with(csrf())).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/blocks")).andExpect(status().isUnauthorized());
	}

	@Test
	void aBlockerListsAndRemovesBlocks() throws Exception {
		Account blocker = signUp("목록차단자");
		Account troll = signUp("목록악플러");

		mvc.perform(put("/api/blocks/" + troll.id()).with(csrf()).cookie(blocker.session()))
			.andExpect(status().isNoContent());
		// 두 번 차단해도 하나다
		mvc.perform(put("/api/blocks/" + troll.id()).with(csrf()).cookie(blocker.session()))
			.andExpect(status().isNoContent());

		mvc.perform(get("/api/blocks").cookie(blocker.session()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].user.id").value(troll.id()))
			.andExpect(jsonPath("$[0].user.nickname").value("목록악플러"))
			.andExpect(jsonPath("$[0].blockedAt").isNotEmpty());
		// 차단당한 사람의 목록에는 없다
		mvc.perform(get("/api/blocks").cookie(troll.session())).andExpect(jsonPath("$.length()").value(0));

		mvc.perform(delete("/api/blocks/" + troll.id()).with(csrf()).cookie(blocker.session()))
			.andExpect(status().isNoContent());
		mvc.perform(get("/api/blocks").cookie(blocker.session())).andExpect(jsonPath("$.length()").value(0));
		// 차단하지 않은 사람을 해제해도 괜찮다
		mvc.perform(delete("/api/blocks/" + troll.id()).with(csrf()).cookie(blocker.session()))
			.andExpect(status().isNoContent());
	}

	@Test
	void selfAndMissingUsersCannotBeBlocked() throws Exception {
		Account me = signUp("자기차단");
		mvc.perform(put("/api/blocks/" + me.id()).with(csrf()).cookie(me.session()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("나를 차단할 수는 없습니다."));
		mvc.perform(put("/api/blocks/" + UUID.randomUUID()).with(csrf()).cookie(me.session()))
			.andExpect(status().isNotFound());
	}

	@Test
	void theBlockerNoLongerSeesCommentsOfTheBlockedUser() throws Exception {
		Account streamer = signUp("채팅방송자");
		Account troll = signUp("채팅악플러");
		Account viewer = signUp("채팅시청자");
		String broadcastId = startBroadcast(streamer);
		writeOnBroadcast(troll, broadcastId, "악플");
		writeOnBroadcast(viewer, broadcastId, "안녕하세요");

		block(viewer, troll);

		assertThat(broadcastCommentBodies(broadcastId, viewer.session())).containsExactly("안녕하세요");
		// 다른 사람과 로그인하지 않은 사람에게는 그대로 보인다
		assertThat(broadcastCommentBodies(broadcastId, streamer.session())).containsExactly("악플", "안녕하세요");
		assertThat(broadcastCommentBodies(broadcastId, null)).containsExactly("악플", "안녕하세요");

		UUID videoId = insertVideo(UUID.fromString(streamer.id()), "동영상");
		writeOnVideo(troll, videoId, "동영상 악플").andExpect(status().isCreated());
		writeOnVideo(viewer, videoId, "좋은 영상").andExpect(status().isCreated());
		mvc.perform(get("/api/videos/" + videoId + "/comments").cookie(viewer.session()))
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].body").value("좋은 영상"))
			.andExpect(jsonPath("$.totalCount").value(1));
		mvc.perform(get("/api/videos/" + videoId + "/comments"))
			.andExpect(jsonPath("$.totalCount").value(2));
	}

	@Test
	void theBlockedUserCannotCommentOnTheBlockersContent() throws Exception {
		Account streamer = signUp("댓글막는방송자");
		Account troll = signUp("댓글막힌악플러");
		String broadcastId = startBroadcast(streamer);
		UUID videoId = insertVideo(UUID.fromString(streamer.id()), "막힌 동영상");

		block(streamer, troll);

		mvc.perform(json(post("/api/broadcasts/" + broadcastId + "/comments"), "{\"body\":\"또 왔다\"}")
				.cookie(troll.session()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.detail").value("이 채널에는 댓글을 쓸 수 없습니다."));
		writeOnVideo(troll, videoId, "또 왔다").andExpect(status().isForbidden());

		// 반대 방향은 막지 않는다: 방송자는 차단한 사람의 Content에 쓸 수 있다
		String trollBroadcast = startBroadcast(troll);
		mvc.perform(json(post("/api/broadcasts/" + trollBroadcast + "/comments"), "{\"body\":\"그만하세요\"}")
				.cookie(streamer.session()))
			.andExpect(status().isCreated());

		// 해제하면 다시 쓸 수 있다
		mvc.perform(delete("/api/blocks/" + troll.id()).with(csrf()).cookie(streamer.session()));
		mvc.perform(json(post("/api/broadcasts/" + broadcastId + "/comments"), "{\"body\":\"미안해요\"}")
				.cookie(troll.session()))
			.andExpect(status().isCreated());
	}

	@Test
	void theBlockerNoLongerSeesBroadcastsVideosAndChannelOfTheBlockedUser() throws Exception {
		Account blocker = signUp("목록숨김차단자");
		Account troll = signUp("목록숨김대상");
		String liveId = startBroadcast(troll);
		jdbc.update("update broadcast set status = 'LIVE' where id = ?::uuid", liveId);
		UUID videoId = insertVideo(UUID.fromString(troll.id()), "숨길 동영상");

		block(blocker, troll);

		assertThat(liveIds(blocker.session())).doesNotContain(liveId);
		assertThat(liveIds(null)).contains(liveId);
		assertThat(videoIds(blocker.session())).doesNotContain(videoId.toString());
		assertThat(videoIds(null)).contains(videoId.toString());

		mvc.perform(get("/api/channels/{nickname}", "목록숨김대상").cookie(blocker.session()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.blocked").value(true))
			.andExpect(jsonPath("$.live").isEmpty())
			.andExpect(jsonPath("$.videos.items.length()").value(0));
		mvc.perform(get("/api/channels/{nickname}", "목록숨김대상"))
			.andExpect(jsonPath("$.blocked").value(false))
			.andExpect(jsonPath("$.live.id").value(liveId))
			.andExpect(jsonPath("$.videos.items.length()").value(1));
	}

	@Test
	void adminsSeeHowManyTimesAUserWasBlocked() throws Exception {
		Account troll = signUp("여러번차단됨");
		block(signUp("차단자하나"), troll);
		block(signUp("차단자둘"), troll);
		Account admin = admin("차단통계운영자");

		mvc.perform(get("/api/admin/users").param("q", "여러번차단됨").cookie(admin.session()))
			.andExpect(jsonPath("$.items[0].blockedCount").value(2));
		mvc.perform(get("/api/admin/users").param("q", "차단자하나").cookie(admin.session()))
			.andExpect(jsonPath("$.items[0].blockedCount").value(0));
	}

	@Test
	void withdrawalRemovesBlocksOnBothSides() throws Exception {
		Account blocker = signUp("탈퇴차단자");
		Account troll = signUp("탈퇴대상");
		Account other = signUp("탈퇴다른사람");
		block(blocker, troll);
		block(troll, other);

		mvc.perform(json(post("/api/auth/withdraw"), "{\"password\":\"password1\"}").cookie(troll.session()))
			.andExpect(status().isNoContent());

		mvc.perform(get("/api/blocks").cookie(blocker.session())).andExpect(jsonPath("$.length()").value(0));
		assertThat(jdbc.queryForObject("select count(*) from user_block where blocker_id = ?::uuid or blocked_id = ?::uuid",
				Long.class, troll.id(), troll.id())).isZero();
	}

	private void block(Account blocker, Account target) throws Exception {
		mvc.perform(put("/api/blocks/" + target.id()).with(csrf()).cookie(blocker.session()))
			.andExpect(status().isNoContent());
	}

	private List<String> broadcastCommentBodies(String broadcastId, Cookie session) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/broadcasts/" + broadcastId + "/comments");
		if (session != null) {
			request.cookie(session);
		}
		return JsonPath.read(mvc.perform(request).andReturn().getResponse().getContentAsString(), "$[*].body");
	}

	private List<String> liveIds(Cookie session) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/broadcasts");
		if (session != null) {
			request.cookie(session);
		}
		return JsonPath.read(mvc.perform(request).andReturn().getResponse().getContentAsString(), "$.live[*].id");
	}

	private List<String> videoIds(Cookie session) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/videos");
		if (session != null) {
			request.cookie(session);
		}
		return JsonPath.read(mvc.perform(request).andReturn().getResponse().getContentAsString(), "$.items[*].id");
	}

	private void writeOnBroadcast(Account author, String broadcastId, String body) throws Exception {
		mvc.perform(json(post("/api/broadcasts/" + broadcastId + "/comments"), "{\"body\":\"%s\"}".formatted(body))
				.cookie(author.session()))
			.andExpect(status().isCreated());
	}

	private org.springframework.test.web.servlet.ResultActions writeOnVideo(Account author, UUID videoId, String body)
			throws Exception {
		return mvc.perform(json(post("/api/videos/" + videoId + "/comments"), "{\"body\":\"%s\"}".formatted(body))
			.cookie(author.session()));
	}

	/** 변환 없이 공개 상태의 Video를 넣는다 */
	private UUID insertVideo(UUID ownerId, String title) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				insert into video (id, owner_id, title, status, original_extension, size_bytes, created_at)
				values (?, ?, ?, 'PUBLISHED', 'mp4', 1, ?)""",
				id, ownerId, title, Timestamp.from(Instant.now()));
		return id;
	}

	private String startBroadcast(Account owner) throws Exception {
		MvcResult result = mvc.perform(json(post("/api/broadcasts"), "{\"title\":\"차단 테스트 방송\"}").cookie(owner.session()))
			.andExpect(status().isCreated())
			.andReturn();
		return read(result, "$.broadcast.id");
	}

	/** 역할은 로그인할 때 세션에 담기므로 DB에서 바꾼 뒤 다시 로그인한다 */
	private Account admin(String nickname) throws Exception {
		Account account = signUp(nickname);
		jdbc.update("update app_user set role = 'ADMIN' where email = ?", account.username());
		MvcResult result = mvc.perform(json(post("/api/auth/login"),
				"{\"email\":\"%s\",\"password\":\"password1\"}".formatted(account.username())))
			.andExpect(status().isOk())
			.andReturn();
		return new Account(account.username(), account.id(), result.getResponse().getCookie("SESSION"));
	}

	private Account signUp(String nickname) throws Exception {
		String username = "block" + users.incrementAndGet() + "@example.com";
		MvcResult result = mvc.perform(json(post("/api/auth/signup"),
				"{\"email\":\"%s\",\"password\":\"password1\",\"nickname\":\"%s\",\"agreeTerms\":true}".formatted(username, nickname)))
			.andExpect(status().isCreated())
			.andReturn();
		// 방송·댓글은 이메일 인증을 마친 회원만 할 수 있다. 인증 흐름 자체는 AccountTest가 확인한다
		jdbc.update("update app_user set email_verified_at = now() where email = ?", username);
		Cookie session = result.getResponse().getCookie("SESSION");
		assertThat(session).isNotNull();
		return new Account(username, read(result, "$.user.id"), session);
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}

	private static String read(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path);
	}
}
