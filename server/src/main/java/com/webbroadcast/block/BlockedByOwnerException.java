package com.webbroadcast.block;

/** Content의 Owner가 이 User를 차단해서 Comment를 쓸 수 없다 */
public class BlockedByOwnerException extends RuntimeException {

	public BlockedByOwnerException() {
		super("이 채널에는 댓글을 쓸 수 없습니다.");
	}
}
