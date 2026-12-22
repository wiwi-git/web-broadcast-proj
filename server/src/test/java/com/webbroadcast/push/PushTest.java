package com.webbroadcast.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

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

import com.webbroadcast.broadcast.BroadcastWentLive;

import jakarta.servlet.http.Cookie;

/**
 * 방송 시작 알림. 앱이 기기 토큰을 등록하고, 팔로우한 Channel이 방송을 시작하면 그 기기로 보낸다.
 * APNs와 FCM은 가짜로 바꿔 보낸 내용만 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PushTest {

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

	@Autowired
	PushService pushService;

	@MockitoBean
	ApnsSender sender;

	@MockitoBean
	FcmSender fcm;

	@Test
	void registeringNeedsLoginAndAValidToken() throws Exception {
		mvc.perform(json(put("/api/push/devices"), device(token('a')))).andExpect(status().isUnauthorized());
		Cookie me = signUp("pushbad");
		mvc.perform(json(put("/api/push/devices"), device("not-a-token")).cookie(me)).andExpect(status().isBadRequest());
		mvc.perform(json(put("/api/push/devices"), "{\"token\":\"%s\"}".formatted(token('a'))).cookie(me))
			.andExpect(status().isBadRequest());
	}

	@Test
	void followersGetANotificationWhenTheChannelGoesLive() throws Exception {
		Cookie streamer = signUp("pushstreamer");
		Cookie fan = signUp("pushfan");
		Cookie other = signUp("pushother");
		String fanToken = token('b');
		mvc.perform(json(put("/api/push/devices"), device(fanToken)).cookie(fan)).andExpect(status().isNoContent());
		mvc.perform(json(put("/api/push/devices"), device(token('c'))).cookie(other)).andExpect(status().isNoContent());
		mvc.perform(put("/api/channels/pushstreamer/follow").with(csrf()).cookie(fan)).andExpect(status().isOk());
		when(sender.send(any(), any())).thenReturn(PushSender.Result.SENT);

		BroadcastWentLive event = new BroadcastWentLive(UUID.randomUUID(), userId("pushstreamer"), "스트리머 채널",
				"오늘의 방송");
		assertThat(pushService.notifyFollowers(event)).isEqualTo(1);

		ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
		verify(sender).send(eq(fanToken), message.capture());
		// 팔로우하지 않은 User의 기기에는 보내지 않는다
		verify(sender, never()).send(eq(token('c')), any());
		assertThat(message.getValue().title()).isEqualTo("스트리머 채널 방송 시작");
		assertThat(message.getValue().body()).isEqualTo("오늘의 방송");
		assertThat(message.getValue().broadcastId()).isEqualTo(event.broadcastId());

		// 송출이 끊겼다 바로 다시 시작해도 또 보내지 않는다
		clearInvocations(sender);
		assertThat(pushService.notifyFollowers(event)).isZero();
		verify(sender, never()).send(any(), any());
		assertThat(streamer).isNotNull();
	}

	@Test
	void deadTokensAreRemoved() throws Exception {
		signUp("pushstreamer2");
		Cookie fan = signUp("pushfan2");
		String dead = token('d');
		mvc.perform(json(put("/api/push/devices"), device(dead)).cookie(fan)).andExpect(status().isNoContent());
		mvc.perform(put("/api/channels/pushstreamer2/follow").with(csrf()).cookie(fan)).andExpect(status().isOk());
		when(sender.send(eq(dead), any())).thenReturn(PushSender.Result.INVALID_TOKEN);

		pushService.notifyFollowers(new BroadcastWentLive(UUID.randomUUID(), userId("pushstreamer2"), "채널", "제목"));

		assertThat(tokens(dead)).isZero();
	}

	@Test
	void aDeviceBelongsToTheLastUserAndLogoutRemovesIt() throws Exception {
		Cookie first = signUp("pushfirst");
		Cookie second = signUp("pushsecond");
		String shared = token('e');
		mvc.perform(json(put("/api/push/devices"), device(shared)).cookie(first)).andExpect(status().isNoContent());
		mvc.perform(json(put("/api/push/devices"), device(shared.toUpperCase())).cookie(second))
			.andExpect(status().isNoContent());
		assertThat(jdbc.queryForObject("select user_id from device_token where token = ?", UUID.class, shared))
			.isEqualTo(userId("pushsecond"));

		// 앞 User가 로그아웃하며 지워도 지금 주인의 토큰은 남는다
		mvc.perform(json(delete("/api/push/devices"), device(shared)).cookie(first)).andExpect(status().isNoContent());
		assertThat(tokens(shared)).isOne();
		mvc.perform(json(delete("/api/push/devices"), device(shared)).cookie(second)).andExpect(status().isNoContent());
		assertThat(tokens(shared)).isZero();
	}

	@Test
	void androidDevicesGoThroughFcmAndKeepTheTokenAsIs() throws Exception {
		signUp("pushstreamer3");
		Cookie fan = signUp("pushfan3");
		// Firebase 설치 번호는 대소문자를 가린다
		String token = "fKx_9-ZqAbCdEfGhIjKl42";
		mvc.perform(json(put("/api/push/devices"), device(token, "IOS")).cookie(fan)).andExpect(status().isBadRequest());
		mvc.perform(json(put("/api/push/devices"), device(token, "ANDROID")).cookie(fan))
			.andExpect(status().isNoContent());
		mvc.perform(put("/api/channels/pushstreamer3/follow").with(csrf()).cookie(fan)).andExpect(status().isOk());
		when(fcm.send(any(), any())).thenReturn(PushSender.Result.SENT);

		assertThat(pushService
			.notifyFollowers(new BroadcastWentLive(UUID.randomUUID(), userId("pushstreamer3"), "채널", "제목"))).isOne();

		verify(fcm).send(eq(token), any());
		verify(sender, never()).send(eq(token), any());
		mvc.perform(json(delete("/api/push/devices"), device(token, "ANDROID")).cookie(fan))
			.andExpect(status().isNoContent());
		assertThat(tokens(token)).isZero();
	}

	@Test
	void apnsPayloadOpensTheBroadcast() {
		UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
		assertThat(ApnsSender.payload(new PushMessage("채널 \"A\" 방송 시작", "줄\n바꿈", id))).isEqualTo(
				"{\"aps\":{\"alert\":{\"title\":\"채널 \\\"A\\\" 방송 시작\",\"body\":\"줄\\n바꿈\"},\"sound\":\"default\"},"
						+ "\"broadcastId\":\"00000000-0000-0000-0000-000000000001\"}");
	}

	private static String token(char digit) {
		return String.valueOf(digit).repeat(64);
	}

	private static String device(String token) {
		return device(token, "IOS");
	}

	private static String device(String token, String platform) {
		return "{\"token\":\"%s\",\"platform\":\"%s\"}".formatted(token, platform);
	}

	private int tokens(String token) {
		return jdbc.queryForObject("select count(*) from device_token where token = ?", Integer.class, token);
	}

	private UUID userId(String nickname) {
		return jdbc.queryForObject("select id from app_user where nickname = ?", UUID.class, nickname);
	}

	private Cookie signUp(String nickname) throws Exception {
		String username = "push" + users.incrementAndGet() + "@example.com";
		MvcResult result = mvc.perform(json(post("/api/auth/signup"),
				"{\"email\":\"%s\",\"password\":\"password1\",\"nickname\":\"%s\",\"agreeTerms\":true}".formatted(username, nickname)))
			.andExpect(status().isCreated())
			.andReturn();
		Cookie session = result.getResponse().getCookie("SESSION");
		assertThat(session).isNotNull();
		return session;
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body).with(csrf());
	}
}
