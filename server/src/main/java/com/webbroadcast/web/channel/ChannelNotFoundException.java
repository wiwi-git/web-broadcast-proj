package com.webbroadcast.web.channel;

/** 탈퇴했거나 없는 닉네임의 Channel (404) */
public class ChannelNotFoundException extends RuntimeException {

	ChannelNotFoundException(String nickname) {
		super("없는 채널: " + nickname);
	}
}
