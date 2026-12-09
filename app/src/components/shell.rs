//! 모든 화면을 감싸는 머리글과 본문 영역. web/src/App.tsx의 header와 같은 구성이다.

use dioxus::prelude::*;

use super::icons::{
    CameraIcon, CloseIcon, DownloadIcon, HeartIcon, LiveIcon, LoginIcon, LogoutIcon, UploadIcon, UserIcon, VideoIcon,
};
use crate::auth::use_auth;
use crate::config;
use crate::route::Route;

/// 데스크톱 앱 다운로드 페이지. 운영 서버의 Caddy가 내준다 (deploy/download/)
const APP_DOWNLOAD_URL: &str = "https://live.duse.dev/download/";

/// iOS·안드로이드 앱. 머리글 메뉴 대신 하단 탭 바를 쓰고(assets/mobile.css), 모든 화면 아래의 웹사이트식 바닥글을 뺀다
const MOBILE: bool = cfg!(any(target_os = "ios", target_os = "android"));

#[component]
pub fn Shell() -> Element {
    #[cfg(not(target_arch = "wasm32"))]
    crate::app_link::use_app_links();
    #[cfg(target_os = "ios")]
    crate::push::use_push_registration();

    rsx! {
        header { class: "app-header",
            nav { class: "nav",
                Link { to: Route::LiveList {}, class: "logo", "Duse Live" }
                Link { to: Route::LiveList {}, class: "nav-link", active_class: "active", title: "라이브",
                    LiveIcon {}
                    span { class: "nav-label", "라이브" }
                }
                Link { to: Route::VideoList { page: 0 }, class: "nav-link", active_class: "active", title: "동영상",
                    VideoIcon {}
                    span { class: "nav-label", "동영상" }
                }
            }
            HeaderActions {}
        }
        VerifyBanner {}
        main { class: "app-main", Outlet::<Route> {} }
        SiteFooter {}
        if MOBILE {
            TabBar {}
        }
        super::ContentNotice {}
        AndroidBackButton {}
    }
}

/// 모든 화면 아래쪽. 이용약관·개인정보처리방침·문의 연락처 (web/src/components/SiteFooter.tsx와 같다).
/// 문서는 웹 화면을 기본 브라우저로 연다.
/// 모바일 앱에서는 로그인·회원가입·내 계정 화면에만 둔다. 로그인한 뒤에는 내 정보 패널에서도 열 수 있다
#[component]
fn SiteFooter() -> Element {
    let route = use_route::<Route>();
    if MOBILE && !matches!(route, Route::Login { .. } | Route::SignUp { .. } | Route::Account {}) {
        return rsx! {};
    }
    rsx! {
        footer { class: "site-footer",
            span { "© Duse Live" }
            a { href: config::terms_url(), target: "_blank", "이용약관" }
            // 개인정보처리방침은 눈에 띄게 둔다 (관례)
            a { href: config::privacy_url(), target: "_blank", class: "footer-strong", "개인정보처리방침" }
            a { href: "mailto:{config::CONTACT_EMAIL}", "문의 {config::CONTACT_EMAIL}" }
        }
    }
}

/// 앱 다운로드 버튼. 이미 앱 안이면 필요 없으므로 웹 빌드에만 둔다
#[component]
fn DownloadButton() -> Element {
    if !cfg!(target_arch = "wasm32") {
        return rsx! {};
    }
    rsx! {
        a { href: APP_DOWNLOAD_URL, class: "button download-button", title: "앱 다운로드",
            DownloadIcon {}
            span { class: "nav-label", "앱 다운로드" }
        }
    }
}

/// 머리글 오른쪽. 로그인하지 않았으면 로그인만, 로그인했으면 닉네임을 보인다 (방송하기·업로드는 닉네임 패널 안에 있다)
#[component]
fn HeaderActions() -> Element {
    let auth = use_auth();
    let route = use_route::<Route>();

    if !auth.ready() {
        return rsx! {};
    }
    let Some(me) = auth.me() else {
        // 로그인·회원가입 화면에서는 돌아갈 곳을 그대로 둔다
        let to = match route {
            Route::Login { next } | Route::SignUp { next } => Route::Login { next },
            other => other.login_then(),
        };
        return rsx! {
            div { class: "header-actions",
                DownloadButton {}
                Link { to, class: "button", title: "로그인",
                    LoginIcon {}
                    span { class: "nav-label", "로그인" }
                }
            }
        };
    };
    rsx! {
        div { class: "header-actions",
            DownloadButton {}
            AccountMenu { nickname: me.nickname }
        }
    }
}

/// 모바일 앱의 하단 탭 바: 라이브, 동영상, 방송하기, 내 정보(로그인하지 않았으면 로그인)
#[component]
fn TabBar() -> Element {
    let auth = use_auth();
    let route = use_route::<Route>();
    let me = auth.me();
    let broadcast = if me.is_some() { Route::Broadcast {} } else { Route::Broadcast {}.login_then() };

    rsx! {
        nav { class: "tab-bar", "aria-label": "주 메뉴",
            Link { to: Route::LiveList {}, class: "tab", active_class: "active",
                LiveIcon {}
                span { "라이브" }
            }
            Link { to: Route::VideoList { page: 0 }, class: "tab", active_class: "active",
                VideoIcon {}
                span { "동영상" }
            }
            Link { to: broadcast, class: "tab", active_class: "active",
                CameraIcon {}
                span { "방송하기" }
            }
            if let Some(me) = me {
                AccountMenu { nickname: me.nickname, tab: true }
            } else if auth.ready() {
                Link {
                    to: match route {
                        Route::Login { next } | Route::SignUp { next } => Route::Login { next },
                        other => other.login_then(),
                    },
                    class: "tab",
                    active_class: "active",
                    LoginIcon {}
                    span { "로그인" }
                }
            } else {
                span { class: "tab" }
            }
        }
    }
}

/// 닉네임 버튼. 누르면 화면 오른쪽에서 방송하기·업로드·내 계정·로그아웃이 있는 패널이 열린다 (후원 내역은 config::SHOW_DONATIONS일 때만).
/// `tab`이면 하단 탭 바의 "내 정보" 탭으로 그린다
#[component]
fn AccountMenu(nickname: String, #[props(default)] tab: bool) -> Element {
    let mut auth = use_auth();
    let route = use_route::<Route>();
    let navigator = use_navigator();
    // 연 화면을 기억한다. 다른 화면으로 가면(후원 내역, 뒤로 가기) 저절로 닫힌다
    let mut opened_at = use_signal(|| None::<Route>);
    let open = opened_at.read().as_ref() == Some(&route);

    rsx! {
        button {
            r#type: "button",
            class: if tab { if open { "tab active" } else { "tab" } } else { "button account-button" },
            title: "{nickname}",
            "aria-haspopup": "dialog",
            "aria-expanded": "{open}",
            onclick: {
                let route = route.clone();
                move |_| opened_at.set(Some(route.clone()))
            },
            UserIcon {}
            if tab {
                span { "내 정보" }
            } else {
                span { class: "nav-label", "{nickname}" }
            }
        }
        if open {
            div { class: "drawer-backdrop", onclick: move |_| opened_at.set(None),
                aside {
                    class: "drawer",
                    role: "dialog",
                    "aria-label": "내 계정",
                    onclick: move |event| event.stop_propagation(),
                    div { class: "drawer-head",
                        span { class: "drawer-name",
                            UserIcon {}
                            span { "{nickname}" }
                        }
                        button {
                            r#type: "button",
                            class: "drawer-close",
                            title: "닫기",
                            onclick: move |_| opened_at.set(None),
                            CloseIcon {}
                        }
                    }
                    nav { class: "drawer-menu",
                        Link { to: Route::Broadcast {}, class: "drawer-item",
                            CameraIcon {}
                            "방송하기"
                        }
                        Link { to: Route::Upload {}, class: "drawer-item",
                            UploadIcon {}
                            "업로드"
                        }
                        hr { class: "drawer-divider" }
                        Link {
                            to: Route::Channel { handle: crate::api::channel_handle(&nickname), page: 0 },
                            class: "drawer-item",
                            VideoIcon {}
                            "내 채널"
                        }
                        Link { to: Route::Account {}, class: "drawer-item",
                            UserIcon {}
                            "내 계정"
                        }
                        if config::SHOW_DONATIONS {
                            Link { to: Route::Donations { tab: String::new() }, class: "drawer-item",
                                HeartIcon {}
                                "후원 내역"
                            }
                        }
                        button {
                            r#type: "button",
                            class: "drawer-item",
                            onclick: move |_| {
                                opened_at.set(None);
                                // 로그아웃하면 이 계정 메뉴가 사라지고 여기서 시작한 작업도 취소된다.
                                // 그래서 앱 전체(root)에 작업을 걸어 로그아웃 뒤 화면 이동까지 끝까지 하게 한다
                                dioxus::core::spawn_forever(async move {
                                    let _ = auth.log_out().await;
                                    // 화면이 그대로면 로그아웃됐는지 알기 어렵다는 테스터 의견(2026-12-09)에 따라 로그인 화면으로 보낸다
                                    navigator.replace(Route::Login { next: String::new() });
                                });
                            },
                            LogoutIcon {}
                            "로그아웃"
                        }
                    }
                    // 모바일 앱은 바닥글을 빼므로 문서와 문의를 여기 둔다
                    if MOBILE {
                        div { class: "drawer-legal",
                            a { href: config::terms_url(), target: "_blank", "이용약관" }
                            a { href: config::privacy_url(), target: "_blank", class: "footer-strong", "개인정보처리방침" }
                            a { href: "mailto:{config::CONTACT_EMAIL}", "문의" }
                        }
                    }
                }
            }
        }
    }
}

/// 로그인했지만 이메일 인증을 하지 않은 회원에게 머리글 아래에 띄운다 (web/src/components/VerifyBanner.tsx와 같다).
/// 인증 링크는 메일에서 브라우저로 열리므로, 인증한 뒤 "인증했어요"로 상태를 다시 읽는다
#[component]
fn VerifyBanner() -> Element {
    let mut auth = use_auth();
    let mut message = use_signal(|| None::<String>);
    let mut busy = use_signal(|| false);

    let Some(me) = auth.me().filter(|me| !me.email_verified) else {
        return rsx! {};
    };
    let resend = move |_| async move {
        busy.set(true);
        message.set(Some(match crate::api::resend_verification().await {
            Ok(()) => "인증 메일을 다시 보냈습니다.".to_owned(),
            Err(e) => e.to_string(),
        }));
        busy.set(false);
    };

    rsx! {
        div { class: "verify-banner", role: "status",
            span {
                strong { "{me.email}" }
                "로 보낸 메일의 링크를 눌러 이메일을 인증해 주세요. 인증하면 방송하고 동영상을 올리고 댓글을 쓸 수 있어요."
            }
            span { class: "verify-banner-actions",
                button { r#type: "button", class: "button small", disabled: busy(), onclick: resend, "메일 다시 받기" }
                button {
                    r#type: "button",
                    class: "button small",
                    onclick: move |_| async move { auth.refresh().await },
                    "인증했어요"
                }
            }
            if let Some(text) = message() {
                span { class: "hint", "{text}" }
            }
        }
    }
}

/// Android 뒤로 가기 버튼을 라우터의 이전 화면으로 잇는다 (components/android_back.rs). 다른 플랫폼에서는 아무것도 없다
#[component]
fn AndroidBackButton() -> Element {
    #[cfg(target_os = "android")]
    return rsx! { super::AndroidBack {} };
    #[cfg(not(target_os = "android"))]
    return rsx! {};
}
