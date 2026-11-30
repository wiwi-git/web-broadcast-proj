package com.webbroadcast.adminmail;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * dailyLimit: 지난 24시간 동안 운영자 메일로 보낼 수 있는 통수. 발송 서비스(Resend 무료 플랜)의 하루 100통 가운데
 * 나머지는 이메일 인증·비밀번호 재설정 메일 몫으로 남긴다.
 * sendInterval: 한 통을 보내고 다음 통까지 쉬는 시간. 발송 서비스의 초당 요청 한도를 넘지 않게 한다.
 */
@ConfigurationProperties("admin-mail")
public record AdminMailProperties(Integer dailyLimit, Duration sendInterval) {

	public AdminMailProperties {
		dailyLimit = dailyLimit == null ? 80 : dailyLimit;
		sendInterval = sendInterval == null ? Duration.ofMillis(600) : sendInterval;
	}
}
