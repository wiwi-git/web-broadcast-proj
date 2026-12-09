package com.webbroadcast.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import org.junit.jupiter.api.Test;

/** APNs 인증 토큰(JWT, ES256)을 .p8과 같은 PKCS#8 PEM 키로 만들고 공개키로 검증한다 */
class ApnsSenderTest {

	@Test
	void authTokenIsAnEs256JwtSignedWithTheP8Key() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
		generator.initialize(new ECGenParameterSpec("secp256r1"));
		KeyPair pair = generator.generateKeyPair();
		String pem = "-----BEGIN PRIVATE KEY-----\n"
				+ Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(pair.getPrivate().getEncoded())
				+ "\n-----END PRIVATE KEY-----\n";
		Clock clock = Clock.fixed(Instant.parse("2026-12-09T00:00:00Z"), ZoneOffset.UTC);
		ApnsSender sender = new ApnsSender(new ApnsProperties("TEAM123456", "KEY1234567", pem, "dev.duse.live.app", true),
				clock);

		String[] parts = sender.authToken().split("\\.");

		assertThat(decode(parts[0])).isEqualTo("{\"alg\":\"ES256\",\"kid\":\"KEY1234567\"}");
		assertThat(decode(parts[1])).isEqualTo("{\"iss\":\"TEAM123456\",\"iat\":" + clock.instant().getEpochSecond() + "}");
		Signature verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
		verifier.initVerify(pair.getPublic());
		verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
		assertThat(verifier.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
		// 50분 안에는 같은 토큰을 다시 쓴다
		assertThat(sender.authToken()).isEqualTo(String.join(".", parts));
	}

	@Test
	void withoutKeysNothingIsSent() {
		ApnsSender sender = new ApnsSender(new ApnsProperties("", "", "", "dev.duse.live.app", true), Clock.systemUTC());
		assertThat(sender.send("a".repeat(64), new PushMessage("t", "b", java.util.UUID.randomUUID())))
			.isEqualTo(PushSender.Result.FAILED);
	}

	private static String decode(String part) {
		return new String(Base64.getUrlDecoder().decode(part), StandardCharsets.UTF_8);
	}
}
