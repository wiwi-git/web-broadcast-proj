package com.webbroadcast.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 가짜 Google 서버를 띄워 접근 토큰을 받고 알림을 보내는 데까지 확인한다 */
class FcmSenderTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

	private final PushMessage message = new PushMessage("채널 \"A\" 방송 시작", "줄\n바꿈",
			UUID.fromString("00000000-0000-0000-0000-000000000001"));
	private final List<String> tokenRequests = new ArrayList<>();
	private final List<String> sends = new ArrayList<>();
	private final List<String> authorizations = new ArrayList<>();
	private HttpServer google;
	private String origin;
	private KeyPair keys;
	private int status = 200;
	private String answer = "{\"name\":\"projects/duse/messages/1\"}";

	@BeforeEach
	void setUp() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		keys = generator.generateKeyPair();
		google = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		origin = "http://127.0.0.1:" + google.getAddress().getPort();
		google.createContext("/token", exchange -> {
			tokenRequests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			reply(exchange, 200, "{\"access_token\":\"at-" + tokenRequests.size() + "\",\"expires_in\":3599}");
		});
		google.createContext("/v1/projects/duse/messages:send", exchange -> {
			authorizations.add(exchange.getRequestHeaders().getFirst("authorization"));
			sends.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			reply(exchange, status, answer);
		});
		google.start();
	}

	@AfterEach
	void tearDown() {
		google.stop(0);
	}

	@Test
	void signsInWithTheServiceAccountAndSends() throws Exception {
		FcmSender sender = sender();

		assertThat(sender.send("device-1", message)).isEqualTo(PushSender.Result.SENT);
		assertThat(sender.send("device-2", message)).isEqualTo(PushSender.Result.SENT);

		// 접근 토큰은 한 번만 받는다
		assertThat(tokenRequests).hasSize(1);
		assertThat(authorizations).containsExactly("Bearer at-1", "Bearer at-1");
		String form = URLDecoder.decode(tokenRequests.getFirst(), StandardCharsets.UTF_8);
		assertThat(form).startsWith("grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=");
		String[] jwt = form.substring(form.lastIndexOf('=') + 1).split("\\.");
		JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(jwt[1]));
		assertThat(claims.path("iss").asString()).isEqualTo("push@duse.iam.gserviceaccount.com");
		assertThat(claims.path("aud").asString()).isEqualTo(origin + "/token");
		assertThat(claims.path("scope").asString()).isEqualTo("https://www.googleapis.com/auth/firebase.messaging");
		assertThat(claims.path("exp").asLong() - claims.path("iat").asLong()).isEqualTo(3600);
		Signature verifier = Signature.getInstance("SHA256withRSA");
		verifier.initVerify(keys.getPublic());
		verifier.update((jwt[0] + "." + jwt[1]).getBytes(StandardCharsets.US_ASCII));
		assertThat(verifier.verify(Base64.getUrlDecoder().decode(jwt[2]))).isTrue();

		JsonNode sent = JSON.readTree(sends.getFirst()).path("message");
		assertThat(sent.path("fid").asString()).isEqualTo("device-1");
		assertThat(sent.path("notification").path("title").asString()).isEqualTo(message.title());
		assertThat(sent.path("notification").path("body").asString()).isEqualTo(message.body());
		assertThat(sent.path("data").path("broadcastId").asString()).isEqualTo(message.broadcastId().toString());
		assertThat(sent.path("android").path("notification").path("channel_id").asString()).isEqualTo("live_start");
	}

	@Test
	void deadTokensAreToldApartFromOtherFailures() throws Exception {
		assertThat(sendWith(404, error("NOT_FOUND", "Requested entity was not found.", "UNREGISTERED")))
			.isEqualTo(PushSender.Result.INVALID_TOKEN);
		assertThat(sendWith(403, error("PERMISSION_DENIED", "SenderId mismatch", "SENDER_ID_MISMATCH")))
			.isEqualTo(PushSender.Result.INVALID_TOKEN);
		// 보낸 내용이나 프로젝트 설정이 틀린 것은 기기 탓이 아니다. 토큰을 지우지 않는다
		assertThat(sendWith(400, error("INVALID_ARGUMENT", "Invalid JSON payload received.", "INVALID_ARGUMENT")))
			.isEqualTo(PushSender.Result.FAILED);
		assertThat(sendWith(404, "{\"error\":{\"code\":404,\"status\":\"NOT_FOUND\"}}"))
			.isEqualTo(PushSender.Result.FAILED);
		assertThat(sendWith(503, "")).isEqualTo(PushSender.Result.FAILED);
	}

	@Test
	void aRejectedAccessTokenIsReplaced() throws Exception {
		FcmSender sender = sender();
		status = 401;
		assertThat(sender.send("device", message)).isEqualTo(PushSender.Result.FAILED);
		status = 200;
		assertThat(sender.send("device", message)).isEqualTo(PushSender.Result.SENT);
		assertThat(authorizations).containsExactly("Bearer at-1", "Bearer at-2");
	}

	@Test
	void withoutAKeyOrWithABrokenKeyNothingIsSent() {
		assertThat(new FcmSender(new FcmProperties("", origin), Clock.systemUTC()).send("device", message))
			.isEqualTo(PushSender.Result.FAILED);
		assertThat(new FcmSender(new FcmProperties("not json", origin), Clock.systemUTC()).send("device", message))
			.isEqualTo(PushSender.Result.FAILED);
		assertThat(sends).isEmpty();
	}

	private PushSender.Result sendWith(int status, String answer) {
		this.status = status;
		this.answer = answer;
		return sender().send("device", message);
	}

	private FcmSender sender() {
		String pem = "-----BEGIN PRIVATE KEY-----\n"
				+ Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(keys.getPrivate().getEncoded())
				+ "\n-----END PRIVATE KEY-----\n";
		String account = JSON.writeValueAsString(Map.of("project_id", "duse", "client_email",
				"push@duse.iam.gserviceaccount.com", "private_key", pem, "token_uri", origin + "/token"));
		return new FcmSender(new FcmProperties(account, origin), Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private static String error(String status, String message, String code) {
		return """
				{"error":{"status":"%s","message":"%s","details":[{
				"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode": "%s"}]}}"""
			.formatted(status, message, code);
	}

	private static void reply(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}
}
