package com.webbroadcast.web;

import java.util.UUID;

import com.webbroadcast.user.User;

/**
 * 다른 사람에게 보이는 User 정보. 이메일은 내보내지 않는다.
 * Content의 주인을 보여 줄 때는 channelName을, 사람을 보여 줄 때는 nickname을 쓴다. nickname은 Channel 주소이기도 하다.
 */
public record UserSummary(UUID id, String nickname, String channelName) {

	public static UserSummary from(User user) {
		return new UserSummary(user.getId(), user.getNickname(), user.getChannelName());
	}
}
