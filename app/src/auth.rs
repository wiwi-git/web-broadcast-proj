//! 로그인 상태. 앱 전체가 하나의 [`Auth`]를 context로 공유한다.

use dioxus::prelude::*;

use crate::api::{self, Me};
use crate::route::Route;

#[derive(Clone, Copy)]
pub struct Auth {
    /// 첫 확인이 끝나기 전에는 None, 끝나면 Some(로그인한 회원 또는 None)
    state: Signal<Option<Option<Me>>>,
}

impl Auth {
    pub fn ready(&self) -> bool {
        self.state.read().is_some()
    }

    pub fn me(&self) -> Option<Me> {
        self.state.read().clone().flatten()
    }

    pub fn set(&mut self, me: Option<Me>) {
        self.state.set(Some(me));
    }

    /// 로그인 상태를 서버에서 다시 읽는다 (브라우저에서 이메일을 인증한 뒤 등)
    pub async fn refresh(&mut self) {
        if let Ok(me) = api::fetch_me().await {
            self.set(me);
        }
    }

    /// 로그아웃하면 서버가 CSRF 토큰 쿠키도 지운다. 새 토큰 없이 로그인하면 403("요청이 거부되었습니다")이 나므로
    /// 웹(AuthProvider.logOut)처럼 바로 로그인 상태를 다시 읽어 새 토큰을 받는다
    /// 로그인 상태는 맨 마지막에 지운다. 지우는 순간 로그인한 회원에게만 보이는 화면(머리글 계정 메뉴 등)이
    /// 사라지고, 그 화면에서 시작한 작업도 함께 취소되기 때문이다(Android 0.1.8에서 이 때문에 새 토큰을 못 받았다)
    pub async fn log_out(&mut self) -> api::ApiResult<()> {
        // 이 기기로 앞 회원의 방송 시작 알림이 오지 않게 한다
        #[cfg(target_os = "ios")]
        crate::push::unregister().await;
        let result = api::log_out().await;
        self.renew_csrf_token().await;
        self.set(None);
        result
    }

    /// 세션이 지워진 뒤(로그아웃, 탈퇴) 다음 요청에 쓸 CSRF 토큰 쿠키를 새로 받는다
    pub async fn renew_csrf_token(&self) {
        let _ = api::fetch_me().await;
    }
}

/// 앱 시작 시 한 번 호출해 로그인 상태를 확인하고 context에 넣는다.
pub fn use_auth_provider() {
    let mut state = use_signal(|| None);
    use_context_provider(|| Auth { state });
    use_future(move || async move {
        // 확인에 실패해도 화면은 로그아웃 상태로 띄운다
        state.set(Some(api::fetch_me().await.ok().flatten()));
    });
}

pub fn use_auth() -> Auth {
    use_context()
}

/// 이메일 인증을 마친 회원에게만 children을 보여 준다. 서버도 다시 확인한다.
/// action은 "방송할", "동영상을 올릴"처럼 안내 문구 "… 수 있어요"에 들어간다.
#[component]
pub fn VerifiedOnly(action: &'static str, children: Element) -> Element {
    let auth = use_auth();
    if auth.me().is_some_and(|me| !me.email_verified) {
        return rsx! {
            div { class: "notice",
                p { "이메일 인증을 마친 회원만 {action} 수 있어요." }
                Link { to: Route::Account {}, class: "button", "내 계정에서 인증하기" }
            }
        };
    }
    children
}

/// 로그인하지 않았으면 로그인 화면으로 보내고, 로그인하면 이 화면으로 돌아온다.
#[component]
pub fn RequireLogin(children: Element) -> Element {
    let auth = use_auth();
    let route = use_route::<Route>();
    let navigator = use_navigator();
    let logged_out = auth.ready() && auth.me().is_none();

    // 렌더링 중에는 이동하지 않고, 화면을 그린 뒤 로그인 화면으로 보낸다
    use_effect(use_reactive!(|logged_out| {
        if logged_out {
            navigator.replace(route.clone().login_then());
        }
    }));

    if !auth.ready() || logged_out {
        return rsx! { p { class: "notice", "불러오는 중…" } };
    }
    children
}
