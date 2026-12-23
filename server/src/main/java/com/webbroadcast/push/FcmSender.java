package com.webbroadcast.push;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * FCM HTTP v1으로 Android 기기에 알림을 보낸다.
 * 서비스 계정 키로 서명한 JWT(RS256)를 Google의 접근 토큰으로 바꿔 쓰고, 토큰은 끝나기 5분 전까지 다시 쓴다.
 * 설정(FcmProperties)이 없으면 보내지 않고 FAILED를 돌려준다.
 */
@Component
class FcmSender implements PushSender {

	private static final Logger log = LoggerFactory.getLogger(FcmSender.class);
	private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
	private static final Duration TIMEOUT = Duration.ofSeconds(10);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private record ServiceAccount(String projectId, String clientEmail, PrivateKey key, String tokenUri) {
	}

	private final FcmProperties properties;
	private final Clock clock;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

	private ServiceAccount account;
	private String accessToken;
	private Instant accessTokenExpiresAt = Instant.EPOCH;

	FcmSender(FcmProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
		if (!properties.configured()) {
			log.info("FCM 설정이 없어 Android로 방송 시작 알림을 보내지 않습니다 (fcm.*)");
		}
	}

	@Override
	public Result send(String token, PushMessage message) {
		if (!properties.configured()) {
			return Result.FAILED;
		}
		try {
			String authorization = "Bearer " + accessToken();
			HttpRequest request = HttpRequest
				.newBuilder(URI.create(properties.apiUrl() + "/v1/projects/" + account.projectId() + "/messages:send"))
				.timeout(TIMEOUT)
				.header("authorization", authorization)
				.header("content-type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(payload(token, message), StandardCharsets.UTF_8))
				.build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() == 200) {
				return Result.SENT;
			}
			if (response.statusCode() == 401) {
				forgetAccessToken();
			}
			if (isDeadToken(response.body())) {
				return Result.INVALID_TOKEN;
			}
			log.warn("FCM 알림 실패 {}: {}", response.statusCode(), response.body());
			return Result.FAILED;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Result.FAILED;
		}
		catch (Exception e) {
			log.warn("FCM 알림 실패: {}", e.getMessage());
			return Result.FAILED;
		}
	}

	/**
	 * UNREGISTERED: 앱을 지웠거나 설치 번호가 바뀜. SENDER_ID_MISMATCH: 다른 Firebase 프로젝트의 번호.
	 * 상태 코드로 판단하지 않는다. 프로젝트 이름을 잘못 적어도 404가 와서 모든 기기를 지우게 된다
	 */
	private static boolean isDeadToken(String body) {
		return body.contains("\"UNREGISTERED\"") || body.contains("\"SENDER_ID_MISMATCH\"");
	}

	/**
	 * 앱이 뒤에 있으면 시스템이 notification을 그대로 띄우고, 누르면 data가 앱에 전달된다. 앱이 앞에 있으면 앱이 직접 띄운다.
	 * channel_id는 앱이 만드는 알림 채널(android/의 LiveNotifications)과 같아야 한다. 1시간이 지나면 버린다.
	 * token은 앱이 등록한 Firebase 설치 번호(FID)다
	 */
	static String payload(String token, PushMessage message) {
		return JSON.writeValueAsString(Map.of("message",
				Map.of("fid", token,
						"notification", Map.of("title", message.title(), "body", message.body()),
						"data", Map.of("broadcastId", message.broadcastId().toString()),
						"android", Map.of("priority", "HIGH", "ttl", "3600s",
								"notification", Map.of("channel_id", "live_start")))));
	}

	private synchronized void forgetAccessToken() {
		accessToken = null;
	}

	private synchronized String accessToken() throws Exception {
		Instant now = clock.instant();
		if (accessToken != null && now.isBefore(accessTokenExpiresAt)) {
			return accessToken;
		}
		if (account == null) {
			account = readAccount(properties.serviceAccount());
		}
		String form = "grant_type=" + encode("urn:ietf:params:oauth:grant-type:jwt-bearer") + "&assertion=" + jwt(now);
		HttpRequest request = HttpRequest.newBuilder(URI.create(account.tokenUri()))
			.timeout(TIMEOUT)
			.header("content-type", "application/x-www-form-urlencoded")
			.POST(HttpRequest.BodyPublishers.ofString(form))
			.build();
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			throw new IllegalStateException("Google 접근 토큰을 받지 못했습니다 (" + response.statusCode() + ")");
		}
		JsonNode body = JSON.readTree(response.body());
		accessToken = body.path("access_token").asString();
		accessTokenExpiresAt = now.plusSeconds(body.path("expires_in").asLong(3600)).minus(Duration.ofMinutes(5));
		return accessToken;
	}

	private String jwt(Instant now) throws Exception {
		String header = base64Url(JSON.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT")));
		String claims = base64Url(JSON.writeValueAsBytes(Map.of("iss", account.clientEmail(), "scope", SCOPE, "aud",
				account.tokenUri(), "iat", now.getEpochSecond(), "exp", now.plus(Duration.ofHours(1)).getEpochSecond())));
		Signature signer = Signature.getInstance("SHA256withRSA");
		signer.initSign(account.key());
		signer.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
		return header + "." + claims + "." + base64Url(signer.sign());
	}

	private static ServiceAccount readAccount(String text) throws Exception {
		JsonNode json;
		try {
			json = JSON.readTree(text);
		}
		catch (RuntimeException e) {
			// 원래 예외의 문구에는 키의 일부가 들어 있을 수 있어 로그에 남기지 않는다
			throw new IllegalStateException("서비스 계정 키가 JSON이 아닙니다");
		}
		String pem = json.path("private_key").asString("")
			.replace("-----BEGIN PRIVATE KEY-----", "")
			.replace("-----END PRIVATE KEY-----", "")
			.replaceAll("\\s", "");
		PrivateKey key = KeyFactory.getInstance("RSA")
			.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
		return new ServiceAccount(json.path("project_id").asString(""), json.path("client_email").asString(""), key,
				json.path("token_uri").asString("https://oauth2.googleapis.com/token"));
	}

	private static String base64Url(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static String encode(String text) {
		return URLEncoder.encode(text, StandardCharsets.UTF_8);
	}
}
