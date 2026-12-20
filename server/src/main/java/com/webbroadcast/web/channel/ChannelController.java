package com.webbroadcast.web.channel;

import com.webbroadcast.broadcast.BroadcastStatus;

import java.time.Instant;

import java.util.List;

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

import com.webbroadcast.block.BlockService;
import com.webbroadcast.broadcast.BroadcastService;
import com.webbroadcast.broadcast.BroadcastViewers;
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

	/**
	 * 계정의 고정 라이브 주소(/live/@닉네임). broadcast: 지금 방송(준비 중이거나 방송 중), 없으면 null(오프라인).
	 * lastEndedAt: 마지막으로 방송을 끝낸 시각. blocked: 내가 차단한 회원이면 방송을 주지 않는다
	 */
	record LiveResponse(UserSummary owner, BroadcastResponse broadcast, Instant lastEndedAt, boolean blocked) {
	}

	/** 팔로우·팔로우 취소 뒤의 상태 */
	record FollowState(boolean following, long followerCount) {
	}

	private final UserService userService;
	private final BroadcastService broadcastService;
	private final VideoService videoService;
	private final FollowService followService;
	private final BlockService blockService;

	private final BroadcastViewers viewers;

	ChannelController(UserService userService, BroadcastService broadcastService, VideoService videoService,
			FollowService followService, BlockService blockService, BroadcastViewers viewers) {
		this.userService = userService;
		this.viewers = viewers;
		this.broadcastService = broadcastService;
		this.videoService = videoService;
		this.followService = followService;
		this.blockService = blockService;
	}

	@GetMapping("/{nickname}")
	ChannelResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable String nickname,
			@RequestParam(defaultValue = "0") int page) {
		User owner = find(nickname);
		long followerCount = followService.followerCount(owner.getId());
		if (blockService.isBlocked(CurrentUser.idOf(user), owner.getId())) {
			// 차단 해제 버튼을 보여 줄 수 있게 Channel 정보만 준다. 차단하면 팔로우도 끊긴다(BlockService)
			return new ChannelResponse(UserSummary.from(owner), owner.getCreatedAt(), null,
					new VideoPageResponse(List.of(), 0, 0, 0), followerCount, false, true);
		}
		return new ChannelResponse(
				UserSummary.from(owner),
				owner.getCreatedAt(),
				broadcastService.findLiveOf(owner.getId()).map(b -> BroadcastResponse.from(b, viewers.count(b.getId()))).orElse(null),
				VideoPageResponse.from(videoService.listPublishedBy(owner.getId(), page)),
				followerCount,
				followService.isFollowing(CurrentUser.idOf(user), owner.getId()),
				false);
	}

	/** 누구나 볼 수 있다. 시청 화면이 몇 초마다 다시 읽는다 */
	@GetMapping("/{nickname}/live")
	LiveResponse live(@AuthenticationPrincipal CurrentUser user, @PathVariable String nickname) {
		User owner = find(nickname);
		Instant lastEndedAt = broadcastService.lastEndedAtOf(owner.getId()).orElse(null);
		if (blockService.isBlocked(CurrentUser.idOf(user), owner.getId())) {
			return new LiveResponse(UserSummary.from(owner), null, lastEndedAt, true);
		}
		boolean isOwner = user != null && owner.getId().equals(user.id());
		BroadcastResponse broadcast = broadcastService.findCurrentOf(owner.getId()).map(b -> {
			int count = b.getStatus() == BroadcastStatus.LIVE ? viewers.count(b.getId()) : 0;
			return isOwner ? BroadcastResponse.forOwner(b, count) : BroadcastResponse.from(b, count);
		}).orElse(null);
		return new LiveResponse(UserSummary.from(owner), broadcast, lastEndedAt, false);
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
