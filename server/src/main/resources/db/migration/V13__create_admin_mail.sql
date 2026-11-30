-- 운영자가 회원에게 보낸 안내 메일의 기록. 받는 사람 목록은 남기지 않고 수만 남긴다
create table admin_mail (
    id                 uuid primary key,
    -- 보낸 운영자. 탈퇴하면 비운다
    sender_id          uuid                     references app_user (id) on delete set null,
    -- SELECTED(직접 고름), ALL(전체), ACTIVE(정지되지 않은 회원), SUSPENDED(정지된 회원)
    audience           varchar(20)              not null,
    subject            varchar(100)             not null,
    body               text                     not null,
    -- 보낼 회원 수(인증한 회원). 하루 한도는 이 값의 합으로 센다
    recipient_count    integer                  not null,
    -- 고른 대상 가운데 이메일 인증을 하지 않아 뺀 회원 수
    skipped_unverified integer                  not null,
    sent_count         integer                  not null default 0,
    failed_count       integer                  not null default 0,
    -- SENDING, DONE
    status             varchar(20)              not null,
    created_at         timestamp with time zone not null,
    finished_at        timestamp with time zone
);

create index admin_mail_created_idx on admin_mail (created_at desc);
