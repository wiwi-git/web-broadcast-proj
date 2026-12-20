-- 라이브 시청 인원. 시청 화면(웹·앱)이 20초마다 보내는 하트비트를 기기(viewer_id)마다 한 줄로 받는다.
-- 최근 45초 안에 보낸 기기 수가 시청 인원이다. 서버가 여러 대라 메모리가 아니라 여기에 둔다.
-- 오래된 줄은 서버가 1분마다 지운다(BroadcastViewers). Broadcast를 지우면 함께 지운다
create table broadcast_viewer (
    broadcast_id uuid                     not null references broadcast (id) on delete cascade,
    viewer_id    uuid                     not null,
    seen_at      timestamp with time zone not null,
    primary key (broadcast_id, viewer_id)
);

create index broadcast_viewer_seen_idx on broadcast_viewer (seen_at);
