package com.webbroadcast.push;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 알림을 받을 기기 하나. 같은 기기에서 다른 User가 로그인하면 그 User에게 옮겨 간다.
 */
@Entity
@Table(name = "device_token")
class DeviceToken {

	@Id
	private UUID id;

	@Column(nullable = false)
	private UUID userId;

	@Column(nullable = false)
	private String token;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private PushPlatform platform;

	@Column(nullable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant updatedAt;

	protected DeviceToken() {
	}

	static DeviceToken of(UUID userId, String token, PushPlatform platform, Instant now) {
		DeviceToken device = new DeviceToken();
		device.id = UUID.randomUUID();
		device.userId = userId;
		device.token = token;
		device.platform = platform;
		device.createdAt = now;
		device.updatedAt = now;
		return device;
	}

	void assignTo(UUID userId, Instant now) {
		this.userId = userId;
		this.updatedAt = now;
	}

	UUID getUserId() {
		return userId;
	}

	String getToken() {
		return token;
	}

	PushPlatform getPlatform() {
		return platform;
	}
}
