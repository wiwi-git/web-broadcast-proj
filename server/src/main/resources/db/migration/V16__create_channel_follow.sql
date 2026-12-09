-- User가 다른 User의 Channel을 팔로우한 기록 (Follow).
-- 팔로우한 Channel에서 방송을 시작하면 팔로워의 휴대폰에 알림을 보낸다.
-- 어느 쪽이든 탈퇴하면 함께 지운다
create table channel_follow (
    id          uuid primary key,
    follower_id uuid                     not null references app_user (id) on delete cascade,
    channel_id  uuid                     not null references app_user (id) on delete cascade,
    created_at  timestamp with time zone not null,
    constraint channel_follow_once unique (follower_id, channel_id),
    constraint channel_follow_not_self check (follower_id <> channel_id)
);

-- Channel의 팔로워 수와 방송 시작 알림 대상
create index channel_follow_channel_idx on channel_follow (channel_id);
