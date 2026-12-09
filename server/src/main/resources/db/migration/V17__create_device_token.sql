-- 휴대폰 앱이 알림(푸시)을 받을 기기 토큰. 팔로우한 Channel이 방송을 시작하면 이 토큰으로 알림을 보낸다.
-- 한 기기의 토큰은 그 기기에서 마지막으로 로그인한 User에게만 묶인다 (token unique).
-- 탈퇴하면 함께 지운다
create table device_token (
    id         uuid primary key,
    user_id    uuid                     not null references app_user (id) on delete cascade,
    token      varchar(200)             not null unique,
    platform   varchar(10)              not null,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null
);

create index device_token_user_idx on device_token (user_id);
