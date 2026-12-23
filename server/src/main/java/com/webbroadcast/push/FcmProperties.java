package com.webbroadcast.push;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Firebase Cloud Messaging(FCM) 접속 정보.
 * serviceAccount: Firebase 콘솔의 프로젝트 설정 → 서비스 계정에서 받은 비공개 키 JSON의 내용.
 * apiUrl: FCM 주소 (테스트에서만 바꾼다).
 * serviceAccount가 비어 있으면 Android로 알림을 보내지 않는다(로컬·테스트).
 */
@ConfigurationProperties("fcm")
public record FcmProperties(String serviceAccount, String apiUrl) {

	public boolean configured() {
		return serviceAccount != null && !serviceAccount.isBlank();
	}
}
