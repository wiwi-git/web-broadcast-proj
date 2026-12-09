-- User가 다른 User를 차단한 기록 (Block).
-- Blocker에게는 Blocked User의 Broadcast·Video·Comment가 보이지 않고,
-- Blocked User는 Blocker의 Broadcast·Video에 Comment를 쓸 수 없다.
-- 어느 쪽이든 탈퇴하면 함께 지운다
create table user_block (
    id         uuid primary key,
    blocker_id uuid                     not null references app_user (id) on delete cascade,
    blocked_id uuid                     not null references app_user (id) on delete cascade,
    created_at timestamp with time zone not null,
    constraint user_block_once unique (blocker_id, blocked_id),
    constraint user_block_not_self check (blocker_id <> blocked_id)
);

-- 운영자 화면의 "차단당한 횟수"
create index user_block_blocked_idx on user_block (blocked_id);
