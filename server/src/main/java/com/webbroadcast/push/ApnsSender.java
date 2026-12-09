package com.webbroadcast.push;

import java.net.URI;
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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * APNs로 알림을 보낸다 (HTTP/2, 토큰 인증).
 * 인증 토큰(JWT, ES256)은 Apple 권장대로 20분 넘게 쓰고 1시간 전에 새로 만든다. 여기서는 50분마다 만든다.
 * 설정(ApnsProperties)이 없으면 보내지 않고 FAILED를 돌려준다.
 */
@Component
class ApnsSender implements PushSender {

	private static final Logger log = LoggerFactory.getLogger(ApnsSender.class);
	private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(50);

	private final ApnsProperties properties;
	private final Clock clock;
	private final HttpClient http = HttpClient.newBuilder()
		.version(HttpClient.Version.HTTP_2)
		.connectTimeout(Duration.ofSeconds(10))
		.build();

	private PrivateKey key;
	private String jwt;
	private Instant jwtIssuedAt = Instant.EPOCH;

	ApnsSender(ApnsProperties properties, Clock clock) {
		this.properties = properties;
		this.clock = clock;
		if (!properties.configured()) {
			log.info("APNs 설정이 없어 방송 시작 알림을 보내지 않습니다 (apns.*)");
		}
	}

	@Override
	public Result send(String token, PushMessage message) {
		if (!properties.configured()) {
			return Result.FAILED;
		}
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(properties.host() + "/3/device/" + token))
				.timeout(Duration.ofSeconds(10))
				.header("authorization", "bearer " + authToken())
				.header("apns-topic", properties.topic())
				.header("apns-push-type", "alert")
				.header("apns-priority", "10")
				// 방송 시작 알림은 1시간이 지나면 의미가 없다
				.header("apns-expiration", String.valueOf(clock.instant().plus(Duration.ofHours(1)).getEpochSecond()))
				.POST(HttpRequest.BodyPublishers.ofString(payload(message), StandardCharsets.UTF_8))
				.build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() == 200) {
				return Result.SENT;
			}
			String body = response.body();
			// 410: 앱을 지움. 400 BadDeviceToken: 다른 환경(sandbox/production)의 토큰이거나 망가진 토큰
			if (response.statusCode() == 410 || body.contains("BadDeviceToken") || body.contains("Unregistered")) {
				return Result.INVALID_TOKEN;
			}
			log.warn("APNs 알림 실패 {}: {}", response.statusCode(), body);
			return Result.FAILED;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Result.FAILED;
		}
		catch (Exception e) {
			log.warn("APNs 알림 실패: {}", e.getMessage());
			return Result.FAILED;
		}
	}

	/** 알림 내용. 앱은 broadcastId로 방송 화면을 연다 */
	static String payload(PushMessage message) {
		return "{\"aps\":{\"alert\":{\"title\":" + json(message.title()) + ",\"body\":" + json(message.body())
				+ "},\"sound\":\"default\"},\"broadcastId\":" + json(message.broadcastId().toString()) + "}";
	}

	synchronized String authToken() throws Exception {
		Instant now = clock.instant();
		if (jwt == null || now.isAfter(jwtIssuedAt.plus(TOKEN_LIFETIME))) {
			String header = base64Url("{\"alg\":\"ES256\",\"kid\":" + json(properties.keyId()) + "}");
			String claims = base64Url("{\"iss\":" + json(properties.teamId()) + ",\"iat\":" + now.getEpochSecond() + "}");
			Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
			signer.initSign(privateKey());
			signer.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
			jwt = header + "." + claims + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
			jwtIssuedAt = now;
		}
		return jwt;
	}

	private PrivateKey privateKey() throws Exception {
		if (key == null) {
			String pem = properties.privateKey()
				.replace("-----BEGIN PRIVATE KEY-----", "")
				.replace("-----END PRIVATE KEY-----", "")
				.replace("\\n", "")
				.replaceAll("\\s", "");
			key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
		}
		return key;
	}

	private static String base64Url(String text) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
	}

	/** JSON 문자열 값 */
	static String json(String text) {
		StringBuilder out = new StringBuilder("\"");
		for (char c : text.toCharArray()) {
			switch (c) {
				case '"' -> out.append("\\\"");
				case '\\' -> out.append("\\\\");
				case '\n' -> out.append("\\n");
				case '\r' -> out.append("\\r");
				case '\t' -> out.append("\\t");
				default -> {
					if (c < 0x20) {
						out.append(String.format("\\u%04x", (int) c));
					}
					else {
						out.append(c);
					}
				}
			}
		}
		return out.append('"').toString();
	}
}
