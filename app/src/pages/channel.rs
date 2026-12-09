//! 한 회원의 Channel. web/src/pages/ChannelPage.tsx와 같은 화면이고 주소도 같은 `/@닉네임`이다.
//! 방송 중인 Broadcast를 맨 위에, 그 아래에 공개된 Video를 최신순으로 보인다.
//! 내가 차단한 회원이면 콘텐츠 대신 차단 해제 버튼을 보인다.

use dioxus::prelude::*;

use crate::api::{self, CHANNEL_NAME_MAX_LENGTH, UserSummary};
use crate::auth::use_auth;
use crate::components::{BlockButton, BroadcastCard, LoadError, VideoCard};
use crate::route::Route;
use crate::time::format_day;

#[component]
pub fn Channel(handle: String, page: u32) -> Element {
    // `/@`로 시작하지 않는 한 단계 주소는 다른 화면이 아니므로 찾을 수 없는 페이지다
    let nickname = handle.strip_prefix('@').filter(|name| !name.is_empty()).map(str::to_owned);
    let navigator = use_navigator();
    let mut channel =
        use_resource(use_reactive!(|nickname, page| async move {
            match nickname {
                Some(nickname) => Some(api::fetch_channel(&nickname, page).await),
                None => None,
            }
        }));

    let loaded = match &*channel.read() {
        _ if nickname.is_none() => return rsx! { p { class: "notice", "페이지를 찾을 수 없습니다." } },
        None | Some(None) => return rsx! { p { class: "notice", "불러오는 중…" } },
        Some(Some(Err(error))) => {
            return rsx! { LoadError { failure: error.into(), on_retry: move |_| channel.restart() } };
        }
        Some(Some(Ok(loaded))) => loaded.clone(),
    };
    let videos = loaded.videos.clone();
    let go_to = move |next: u32| {
        navigator.push(Route::Channel { handle: handle.clone(), page: next });
    };

    rsx! {
        ChannelHeader {
            owner: loaded.owner.clone(),
            created_at: loaded.created_at.clone(),
            blocked: loaded.blocked,
            on_renamed: move |owner: UserSummary| {
                if let Some(Some(Ok(current))) = channel.write().as_mut() {
                    current.owner = owner;
                }
            },
            on_block_changed: move |_| channel.restart(),
        }
        if loaded.blocked {
            p { class: "notice compact", "차단한 회원입니다. 이 회원의 방송과 동영상은 보이지 않습니다." }
        } else if let Some(live) = loaded.live {
            div { class: "channel-live",
                BroadcastCard { broadcast: live, show_owner: false }
            }
        } else {
            p { class: "notice compact channel-offline", "지금은 방송 중이 아닙니다." }
        }
        if loaded.blocked {
        } else if videos.total_items == 0 {
            h2 { class: "section-title", "동영상" }
            p { class: "meta", "아직 공개된 동영상이 없습니다." }
        } else {
            h2 { class: "section-title", "동영상" }
            ul { class: "video-grid",
                for video in videos.items {
                    li { key: "{video.id}",
                        VideoCard { video, show_owner: false }
                    }
                }
            }
            if videos.total_pages > 1 {
                nav { class: "pagination",
                    button {
                        class: "button",
                        disabled: page == 0,
                        onclick: {
                            let go_to = go_to.clone();
                            move |_| go_to(page - 1)
                        },
                        "이전"
                    }
                    span { "{page + 1} / {videos.total_pages}" }
                    button {
                        class: "button",
                        disabled: page + 1 >= videos.total_pages,
                        onclick: move |_| go_to(page + 1),
                        "다음"
                    }
                }
            }
        }
    }
}

/// Channel 이름, @닉네임, 가입일. Owner에게만 이름 바꾸기가 보인다. 서버도 로그인한 본인 것만 바꾼다.
/// 다른 사람에게는 차단(이미 차단했으면 차단 해제) 버튼이 보인다.
#[component]
fn ChannelHeader(
    owner: UserSummary,
    created_at: String,
    blocked: bool,
    on_renamed: EventHandler<UserSummary>,
    on_block_changed: EventHandler<()>,
) -> Element {
    let auth = use_auth();
    let mut editing = use_signal(|| false);
    let mut name = use_signal(String::new);
    let mut busy = use_signal(|| false);
    let mut error = use_signal(|| None::<String>);
    let is_owner = auth.me().is_some_and(|me| me.id == owner.id);
    let joined = format_day(&created_at);

    let unblock_id = owner.id.clone();
    let unblock = move |_| {
        let id = unblock_id.clone();
        async move {
            busy.set(true);
            error.set(None);
            match api::unblock_user(&id).await {
                Ok(()) => on_block_changed.call(()),
                Err(e) => error.set(Some(e.to_string())),
            }
            busy.set(false);
        }
    };

    let rename = move |event: FormEvent| async move {
        event.prevent_default();
        busy.set(true);
        error.set(None);
        match api::rename_channel(name().trim()).await {
            Ok(renamed) => {
                on_renamed.call(renamed);
                editing.set(false);
            }
            Err(e) => error.set(Some(e.to_string())),
        }
        busy.set(false);
    };

    rsx! {
        header { class: "channel-header",
            if editing() {
                form { class: "owner-actions", onsubmit: rename,
                    input {
                        r#type: "text",
                        class: "text-input",
                        aria_label: "채널 이름",
                        maxlength: CHANNEL_NAME_MAX_LENGTH,
                        value: "{name}",
                        autofocus: true,
                        oninput: move |event| name.set(event.value()),
                    }
                    button { r#type: "button", class: "button small", onclick: move |_| editing.set(false), "취소" }
                    button {
                        r#type: "submit",
                        class: "button primary small",
                        disabled: busy() || name().trim().is_empty(),
                        "저장"
                    }
                }
            } else {
                div { class: "channel-title-row",
                    h1 { class: "page-title channel-name", "{owner.channel_name}" }
                    if is_owner {
                        button {
                            r#type: "button",
                            class: "button small",
                            onclick: {
                                let current = owner.channel_name.clone();
                                move |_| {
                                    name.set(current.clone());
                                    error.set(None);
                                    editing.set(true);
                                }
                            },
                            "이름 바꾸기"
                        }
                    } else if blocked {
                        button { r#type: "button", class: "button small", disabled: busy(), onclick: unblock, "차단 해제" }
                    } else {
                        BlockButton {
                            user_id: owner.id.clone(),
                            nickname: owner.nickname.clone(),
                            class: "button small",
                            on_blocked: move |_| on_block_changed.call(()),
                        }
                    }
                }
            }
            if let Some(message) = error() {
                p { class: "hint error", "{message}" }
            }
            p { class: "meta", "@{owner.nickname} · {joined} 가입" }
        }
    }
}
