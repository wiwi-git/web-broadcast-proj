package com.webbroadcast.push;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Apple 푸시 알림 서비스(APNs) 접속 정보. Apple Developer 계정의 Keys에서 만든 .p8 키로 토큰 인증을 한다.
 * teamId·keyId: 개발자 계정의 Team ID와 키 ID. privateKey: .p8 파일 내용(PEM).
 * topic: 앱 번들 ID. production: 스토어·TestFlight 빌드는 true, Xcode로 설치한 개발 빌드는 false(sandbox).
 * privateKey가 비어 있으면 알림을 보내지 않는다(로컬·테스트).
 */
@ConfigurationProperties("apns")
public record ApnsProperties(String teamId, String keyId, String privateKey, String topic, boolean production) {

	public boolean configured() {
		return notBlank(teamId) && notBlank(keyId) && notBlank(privateKey) && notBlank(topic);
	}

	public String host() {
		return production ? "https://api.push.apple.com" : "https://api.sandbox.push.apple.com";
	}

	private static boolean notBlank(String value) {
		return value != null && !value.isBlank();
	}
}
