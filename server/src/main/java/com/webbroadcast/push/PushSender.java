package com.webbroadcast.push;

/**
 * 기기 하나에 알림을 보낸다. iOS는 ApnsSender, Android는 FcmSender가 맡는다.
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
