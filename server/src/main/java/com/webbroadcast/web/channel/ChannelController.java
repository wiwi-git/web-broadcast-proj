package com.webbroadcast.web.channel;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.webbroadcast.broadcast.BroadcastService;
import com.webbroadcast.follow.FollowService;
import com.webbroadcast.user.CurrentUser;
import com.webbroadcast.user.User;
import com.webbroadcast.user.UserService;
import com.webbroadcast.video.VideoService;
import com.webbroadcast.web.UserSummary;
import com.webbroadcast.web.broadcast.BroadcastResponse;
import com.webbroadcast.web.video.VideoPageResponse;

/**
 * Channel은 닉네임으로 찾는다. 닉네임은 바뀌지 않으므로 Channel 이름이 바뀌어도 주소는 그대로다.
 * 조회는 누구나, 이름 바꾸기는 로그인한 Owner가 자기 Channel만 (SecurityConfig).
 * 팔로우·팔로우 취소는 로그인한 User가 남의 Channel에만 한다.
 */
@RestController
@RequestMapping(ChannelController.PATH)
class ChannelController {

	static final String PATH = "/api/channels";

	record RenameRequest(String name) {
	}

	/** 팔로우·팔로우 취소 뒤의 상태 */
	record FollowState(boolean following, long followerCount) {
	}

	private final UserService userService;
	private final BroadcastService broadcastService;
	private final VideoService videoService;
	private final FollowService followService;

	ChannelController(UserService userService, BroadcastService broadcastService, VideoService videoService,
			FollowService followService) {
		this.userService = userService;
		this.broadcastService = broadcastService;
		this.videoService = videoService;
		this.followService = followService;
	}

	@GetMapping("/{nickname}")
	ChannelResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable String nickname,
			@RequestParam(defaultValue = "0") int page) {
		User owner = find(nickname);
		return new ChannelResponse(
				UserSummary.from(owner),
				owner.getCreatedAt(),
				broadcastService.findLiveOf(owner.getId()).map(BroadcastResponse::from).orElse(null),
				VideoPageResponse.from(videoService.listPublishedBy(owner.getId(), page)),
				followService.followerCount(owner.getId()),
				followService.isFollowing(user == null ? null : user.id(), owner.getId()));
	}

	@PutMapping("/{nickname}/follow")
	FollowState follow(@AuthenticationPrincipal CurrentUser user, @PathVariable String nickname) {
		User owner = find(nickname);
		followService.follow(user.id(), owner);
		return new FollowState(true, followService.followerCount(owner.getId()));
	}

	@DeleteMapping("/{nickname}/follow")
	FollowState unfollow(@AuthenticationPrincipal CurrentUser user, @PathVariable String nickname) {
		User owner = find(nickname);
		followService.unfollow(user.id(), owner.getId());
		return new FollowState(false, followService.followerCount(owner.getId()));
	}

	private User find(String nickname) {
		return userService.findByNickname(nickname).orElseThrow(() -> new ChannelNotFoundException(nickname));
	}

	/** 로그인한 User가 자기 Channel 이름을 바꾼다 */
	@PatchMapping("/me")
	UserSummary rename(@AuthenticationPrincipal CurrentUser user, @RequestBody RenameRequest request) {
		return UserSummary.from(userService.renameChannel(user.id(), request.name()));
	}
}
