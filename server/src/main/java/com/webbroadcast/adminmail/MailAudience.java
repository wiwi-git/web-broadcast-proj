package com.webbroadcast.adminmail;

/** 운영자 메일을 받을 회원. 어느 쪽이든 이메일 인증을 마친 회원에게만 보낸다 */
public enum MailAudience {
	/** 운영자가 직접 고른 회원 */
	SELECTED,
	/** 모든 회원 */
	ALL,
	/** 정지되지 않은 회원 */
	ACTIVE,
	/** 정지된 회원 */
	SUSPENDED
}
