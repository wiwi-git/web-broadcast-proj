package com.webbroadcast.push;

/**
 * 기기 하나에 알림을 보낸다. 운영은 ApnsSender, 테스트는 가짜를 쓴다.
 */
interface PushSender {

	enum Result {
		SENT,
		/** 앱을 지웠거나 토큰이 바뀌어 다시는 닿지 않는다. 토큰을 지운다 */
		INVALID_TOKEN,
		/** 일시적 실패나 설정 없음. 토큰은 그대로 둔다 */
		FAILED
	}

	Result send(String token, PushMessage message);
}
