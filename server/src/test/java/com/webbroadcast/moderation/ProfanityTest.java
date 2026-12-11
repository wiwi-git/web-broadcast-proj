package com.webbroadcast.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProfanityTest {

	@Test
	void catchesProfanityEvenWhenSpacedOrDisguised() {
		assertThat(Profanity.contains("이 방송 씨발")).isTrue();
		assertThat(Profanity.contains("병신같네")).isTrue();
		assertThat(Profanity.contains("시.발")).isTrue();
		assertThat(Profanity.contains("시 발 진짜")).isTrue();
		assertThat(Profanity.contains("ㅅㅂ")).isTrue();
		assertThat(Profanity.contains("FUCK this")).isTrue();
		// 전각 글자
		assertThat(Profanity.contains("ｆｕｃｋ")).isTrue();
	}

	@Test
	void leavesOrdinaryTextAlone() {
		assertThat(Profanity.contains("오늘 저녁 산책 라이브")).isFalse();
		assertThat(Profanity.contains("오후 3시 발표 준비합니다")).isFalse();
		assertThat(Profanity.contains("여기가 시발점입니다")).isFalse();
		assertThat(Profanity.contains("Charles Dickens 읽기")).isFalse();
		assertThat(Profanity.contains("새끼 고양이 보러 오세요")).isFalse();
		assertThat(Profanity.contains("")).isFalse();
		assertThat(Profanity.contains(null)).isFalse();
	}
}
