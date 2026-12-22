package com.webbroadcast.push;

import java.util.regex.Pattern;

/** 알림을 보내는 길. iOS는 APNs, Android는 FCM */
public enum PushPlatform {

	/** APNs 기기 토큰은 16진수다 (지금은 64자, Apple은 길이가 바뀔 수 있다고 한다) */
	IOS("[0-9a-fA-F]{32,200}") {
		@Override
		String normalize(String token) {
			return token.toLowerCase();
		}
	},
	/** Firebase 설치 번호(FID). 대소문자를 가린다. 지금은 22자. 예전 방식의 등록 토큰은 폐기 예정이라 쓰지 않는다 */
	ANDROID("[0-9a-zA-Z_\\-]{16,200}");

	private final Pattern format;

	PushPlatform(String format) {
		this.format = Pattern.compile(format);
	}

	boolean accepts(String token) {
		return format.matcher(token).matches();
	}

	String normalize(String token) {
		return token;
	}
}
