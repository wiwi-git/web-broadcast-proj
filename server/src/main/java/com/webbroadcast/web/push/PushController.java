package com.webbroadcast.web.push;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.webbroadcast.push.PushPlatform;
import com.webbroadcast.push.PushService;
import com.webbroadcast.user.CurrentUser;

/**
 * 휴대폰 앱이 알림 받을 기기를 등록·해제한다. 로그인한 User만 (SecurityConfig의 기본 규칙).
 * 앱은 로그인하면 등록하고, 로그아웃할 때 해제한다.
 */
@RestController
@RequestMapping("/api/push/devices")
class PushController {

	record DeviceRequest(String token, PushPlatform platform) {
	}

	private final PushService pushService;

	PushController(PushService pushService) {
		this.pushService = pushService;
	}

	@PutMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void register(@AuthenticationPrincipal CurrentUser user, @RequestBody DeviceRequest request) {
		pushService.register(user.id(), request.token(), request.platform());
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unregister(@AuthenticationPrincipal CurrentUser user, @RequestBody DeviceRequest request) {
		pushService.unregister(user.id(), request.token(), request.platform());
	}
}
