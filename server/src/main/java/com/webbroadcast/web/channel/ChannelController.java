package com.webbroadcast.web.channel;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.webbroadcast.block.BlockService;
import com.webbroadcast.broadcast.BroadcastService;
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
 */
@RestController
@RequestMapping(ChannelController.PATH)
class ChannelController {

	static final String PATH = "/api/channels";

	record RenameRequest(String name) {
	}

	private final UserService userService;
	private final BroadcastService broadcastService;
	private final VideoService videoService;
	private final BlockService blockService;

	ChannelController(UserService userService, BroadcastService broadcastService, VideoService videoService,
			BlockService blockService) {
		this.userService = userService;
		this.broadcastService = broadcastService;
		this.videoService = videoService;
		this.blockService = blockService;
	}

	@GetMapping("/{nickname}")
	ChannelResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable String nickname,
			@RequestParam(defaultValue = "0") int page) {
		User owner = userService.findByNickname(nickname).orElseThrow(() -> new ChannelNotFoundException(nickname));
		if (blockService.isBlocked(CurrentUser.idOf(user), owner.getId())) {
			// 차단 해제 버튼을 보여 줄 수 있게 Channel 정보만 준다
			return new ChannelResponse(UserSummary.from(owner), owner.getCreatedAt(), null,
					new VideoPageResponse(List.of(), 0, 0, 0), true);
		}
		return new ChannelResponse(
				UserSummary.from(owner),
				owner.getCreatedAt(),
				broadcastService.findLiveOf(owner.getId()).map(BroadcastResponse::from).orElse(null),
				VideoPageResponse.from(videoService.listPublishedBy(owner.getId(), page)),
				false);
	}

	/** 로그인한 User가 자기 Channel 이름을 바꾼다 */
	@PatchMapping("/me")
	UserSummary rename(@AuthenticationPrincipal CurrentUser user, @RequestBody RenameRequest request) {
		return UserSummary.from(userService.renameChannel(user.id(), request.name()));
	}
}
