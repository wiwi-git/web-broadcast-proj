package com.webbroadcast.moderation;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 금칙어 필터. 댓글, 방송·동영상 제목과 설명, 닉네임, 채널 이름, 후원 메시지에 쓴다 (App Store 1.2 "콘텐츠 필터링").
 * 거른 뒤에도 남는 것은 신고와 운영자 조치(Moderation)가 맡는다.
 *
 * <p>목록은 {@code moderation/profanity.txt}(금칙어)와 {@code moderation/profanity-allow.txt}(금칙어를 품은 평범한 낱말,
 * 예: 시발점)에 둔다. 비교는 띄어쓰기로 나눈 낱말마다 한다. 낱말 안의 기호는 지우고("시.발"), 한 글자씩 띄운 것은
 * 이어 붙인다("시 발"). 모든 낱말을 이어 붙이지는 않는다: "3시 발표"가 "시발"로 걸리기 때문이다.
 */
public final class Profanity {

	/** 걸렸을 때 보이는 문구. 어떤 낱말이 걸렸는지는 알려 주지 않는다 */
	public static final String MESSAGE = "사용할 수 없는 표현이 들어 있습니다.";

	private static final List<String> WORDS = load("moderation/profanity.txt");

	private static final List<String> ALLOWED = load("moderation/profanity-allow.txt");

	private Profanity() {
	}

	public static boolean contains(String text) {
		if (text == null || text.isBlank()) {
			return false;
		}
		for (String token : tokens(text)) {
			for (String allowed : ALLOWED) {
				token = token.replace(allowed, " ");
			}
			for (String word : WORDS) {
				if (token.contains(word)) {
					return true;
				}
			}
		}
		return false;
	}

	/** 띄어쓰기로 나눠 낱말마다 normalize한다. 한 글자짜리 낱말이 이어지면 하나로 붙인다 ("시 발" → "시발") */
	static List<String> tokens(String text) {
		List<String> tokens = new ArrayList<>();
		StringBuilder singles = new StringBuilder();
		for (String raw : text.split("\\s+")) {
			String token = normalize(raw);
			if (token.isEmpty()) {
				continue;
			}
			if (token.codePointCount(0, token.length()) == 1) {
				singles.append(token);
				continue;
			}
			if (!singles.isEmpty()) {
				tokens.add(singles.toString());
				singles.setLength(0);
			}
			tokens.add(token);
		}
		if (!singles.isEmpty()) {
			tokens.add(singles.toString());
		}
		return tokens;
	}

	/** 소문자로, 전각·호환 글자는 보통 글자로 바꾸고, 글자와 숫자만 남긴다. 목록도 같은 방식으로 바꿔 둔다 */
	static String normalize(String text) {
		String nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
		StringBuilder out = new StringBuilder(nfkc.length());
		nfkc.codePoints().filter(Character::isLetterOrDigit).forEach(out::appendCodePoint);
		return out.toString();
	}

	private static List<String> load(String resource) {
		InputStream in = Profanity.class.getClassLoader().getResourceAsStream(resource);
		if (in == null) {
			throw new IllegalStateException(resource + " 이 없습니다.");
		}
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			return reader.lines()
				.map(String::strip)
				.filter(line -> !line.isEmpty() && !line.startsWith("#"))
				.map(Profanity::normalize)
				.filter(word -> !word.isEmpty())
				.distinct()
				.toList();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
