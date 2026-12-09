package com.webbroadcast.web.follow;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.webbroadcast.broadcast.BroadcastService;
import com.webbroadcast.follow.FollowService;
import com.webbroadcast.user.CurrentUser;
import com.webbroadcast.web.UserSummary;

/**
 * 로그인한 User가 팔로우한 Channel 목록 (SecurityConfig가 로그인을 요구한다).
 * 팔로우·팔로우 취소는 ChannelController가 맡는다.
 */
@RestController
@RequestMapping(FollowController.PATH)
public class FollowController {

	public static final String PATH = "/api/follows";

	/** live는 그 Channel이 지금 방송 중인지 */
	record FollowingResponse(UserSummary channel, boolean live) {
	}

	private final FollowService followService;
	private final BroadcastService broadcastService;

	FollowController(FollowService followService, BroadcastService broadcastService) {
		this.followService = followService;
		this.broadcastService = broadcastService;
	}

	/** 최근에 팔로우한 순 */
	@GetMapping
	List<FollowingResponse> list(@AuthenticationPrincipal CurrentUser user) {
		return followService.followingOf(user.id())
			.stream()
			.map(f -> new FollowingResponse(UserSummary.from(f.getChannel()),
					broadcastService.findLiveOf(f.getChannel().getId()).isPresent()))
			.toList();
	}
}
