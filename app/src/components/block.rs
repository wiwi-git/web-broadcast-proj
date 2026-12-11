//! 다른 회원을 차단하는 버튼. web/src/components/BlockButton.tsx와 같다.

use dioxus::prelude::*;

use crate::api;
use crate::auth::use_auth;
use crate::route::Route;

/// 한 번 더 묻고 차단한다. 차단하면 그 회원의 방송·동영상·댓글이 내게 보이지 않고,
/// 그 회원은 내 방송·동영상에 댓글을 쓸 수 없다. 내 것에는 보이지 않고, 로그인하지 않았으면 로그인 화면으로 보낸다.
#[component]
pub fn BlockButton(
    user_id: String,
    nickname: String,
    /// 차단에 성공하면 차단한 회원의 ID로 부른다. 화면에서 그 회원의 콘텐츠를 바로 뺀다
    on_blocked: EventHandler<String>,
    #[props(default = "link-button".to_owned())] class: String,
) -> Element {
    let auth = use_auth();
    let route = use_route::<Route>();
    let mut asking = use_signal(|| false);
    let mut busy = use_signal(|| false);
    let mut error = use_signal(|| None::<String>);

    let me = auth.me();
    if me.as_ref().is_some_and(|me| me.id == user_id) {
        return rsx! {};
    }
    if me.is_none() {
        return rsx! {
            Link { class: "{class}", to: route.login_then(), "차단" }
        };
    }
    if !asking() {
        return rsx! {
            button { r#type: "button", class: "{class}", onclick: move |_| asking.set(true), "차단" }
        };
    }

    let block = move |_| {
        let id = user_id.clone();
        async move {
            busy.set(true);
            error.set(None);
            match api::block_user(&id).await {
                Ok(()) => {
                    asking.set(false);
                    on_blocked.call(id);
                }
                Err(e) => error.set(Some(e.to_string())),
            }
            busy.set(false);
        }
    };

    rsx! {
        span { class: "confirm-inline block-confirm", role: "group", aria_label: "{nickname}님 차단",
            span { class: "confirm-message",
                "{nickname}님을 차단할까요? 이 회원의 방송·동영상·댓글이 보이지 않고, 이 회원은 내 방송과 동영상에 댓글을 쓸 수 없습니다. 내 계정에서 언제든 풀 수 있습니다."
            }
            button { r#type: "button", class: "button small danger", disabled: busy(), onclick: block, "차단" }
            button { r#type: "button", class: "button small", autofocus: true, onclick: move |_| asking.set(false), "취소" }
            if let Some(message) = error() {
                span { class: "hint error", "{message}" }
            }
        }
    }
}
