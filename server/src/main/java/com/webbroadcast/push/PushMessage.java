package com.webbroadcast.push;

import java.util.UUID;

/** 기기에 띄울 알림 하나. broadcastId는 알림을 누르면 열 방송 화면이다 */
record PushMessage(String title, String body, UUID broadcastId) {
}
