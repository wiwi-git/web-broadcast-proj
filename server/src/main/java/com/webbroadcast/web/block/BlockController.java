package com.webbroadcast.web.block;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.webbroadcast.block.BlockService;
import com.webbroadcast.user.CurrentUser;
import com.webbroadcast.web.UserSummary;

/** 로그인한 User가 자기 차단 목록을 보고 바꾼다 (SecurityConfig의 나머지 요청 규칙). */
@RestController
@RequestMapping("/api/blocks")
class BlockController {

	record BlockResponse(UserSummary user, Instant blockedAt) {
	}

	private final BlockService blockService;

	BlockController(BlockService blockService) {
		this.blockService = blockService;
	}

	/** 최근에 차단한 순 */
	@GetMapping
	List<BlockResponse> list(@AuthenticationPrincipal CurrentUser user) {
		return blockService.listOf(user.id())
			.stream()
			.map(b -> new BlockResponse(UserSummary.from(b.getBlocked()), b.getCreatedAt()))
			.toList();
	}

	/** 이미 차단했어도 204 */
	@PutMapping("/{userId}")
	ResponseEntity<Void> block(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID userId) {
		blockService.block(user.id(), userId);
		return ResponseEntity.noContent().build();
	}

	/** 차단하지 않았어도 204 */
	@DeleteMapping("/{userId}")
	ResponseEntity<Void> unblock(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID userId) {
		blockService.unblock(user.id(), userId);
		return ResponseEntity.noContent().build();
	}
}
