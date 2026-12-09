//! 한 회원의 Channel. web/src/pages/ChannelPage.tsx와 같은 화면이고 주소도 같은 `/@닉네임`이다.
//! 방송 중인 Broadcast를 맨 위에, 그 아래에 공개된 Video를 최신순으로 보인다.
//! 내가 차단한 회원이면 콘텐츠 대신 차단 해제 버튼을 보인다.

use dioxus::prelude::*;

use crate::api::{self, CHANNEL_NAME_MAX_LENGTH, FollowState, UserSummary};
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
            follow: FollowState { following: loaded.following, follower_count: loaded.follower_count },
            blocked: loaded.blocked,
            on_renamed: move |owner: UserSummary| {
                if let Some(Some(Ok(current))) = channel.write().as_mut() {
                    current.owner = owner;
                }
            },
            on_follow_changed: move |state: FollowState| {
                if let Some(Some(Ok(current))) = channel.write().as_mut() {
                    current.following = state.following;
                    current.follower_count = state.follower_count;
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

/// Channel 이름, @닉네임, 가입일, 팔로워 수. Owner에게만 이름 바꾸기가 보인다. 서버도 로그인한 본인 것만 바꾼다.
/// 다른 사람에게는 팔로우와 차단 버튼이, 이미 차단했으면 차단 해제 버튼만 보인다. 차단하면 팔로우도 끊긴다.
#[component]
fn ChannelHeader(
    owner: UserSummary,
    created_at: String,
    follow: FollowState,
    blocked: bool,
    on_renamed: EventHandler<UserSummary>,
    on_follow_changed: EventHandler<FollowState>,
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
                        FollowButton { nickname: owner.nickname.clone(), following: follow.following, on_changed: on_follow_changed }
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
            p { class: "meta", "@{owner.nickname} · 팔로워 {follow.follower_count}명 · {joined} 가입" }
        }
    }
}

/// 팔로우·팔로잉 버튼. 로그인하지 않았으면 로그인 화면으로 보낸다
#[component]
fn FollowButton(nickname: String, following: bool, on_changed: EventHandler<FollowState>) -> Element {
    let auth = use_auth();
    let route = use_route::<Route>();
    let mut busy = use_signal(|| false);
    let mut error = use_signal(|| None::<String>);

    if auth.me().is_none() {
        return rsx! {
            Link { to: route.login_then(), class: "button primary small", "팔로우" }
        };
    }
    let toggle = move |_| {
        let nickname = nickname.clone();
        async move {
            busy.set(true);
            error.set(None);
            match api::set_following(&nickname, !following).await {
                Ok(state) => {
                    // 처음 팔로우할 때 방송 시작 알림 권한을 묻는다. 이미 답했으면 iOS가 다시 묻지 않는다
                    #[cfg(target_os = "ios")]
                    if state.following {
                        crate::push::request_permission();
                    }
                    on_changed.call(state);
                }
                Err(e) => error.set(Some(e.to_string())),
            }
            busy.set(false);
        }
    };

    rsx! {
        button {
            r#type: "button",
            class: if following { "button small" } else { "button primary small" },
            "aria-pressed": "{following}",
            disabled: busy(),
            onclick: toggle,
            if following { "팔로잉" } else { "팔로우" }
        }
        if let Some(message) = error() {
            span { class: "hint error", "{message}" }
        }
    }
}
