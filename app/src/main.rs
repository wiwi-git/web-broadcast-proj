//! Duse Live(Web Broadcast 프로젝트)의 웹·데스크톱(Windows, macOS)·모바일(Android, iOS) 클라이언트.
//! 같은 코드를 `dx serve --platform <web|desktop|android|ios>`로 빌드한다.

mod api;
#[cfg(not(target_arch = "wasm32"))]
mod app_link;
mod auth;
mod components;
mod config;
#[cfg(target_os = "ios")]
mod ios;
mod pages;
#[cfg(target_os = "ios")]
mod push;
mod route;
mod storage;
mod time;

use dioxus::prelude::*;

use route::Route;

const MAIN_CSS: Asset = asset!("/assets/main.css");
/// iOS·안드로이드 앱 전용 스타일: 하단 탭 바, 길게 누르기·글자 선택 막기 등 웹 화면 티를 지운다
#[cfg(any(target_os = "ios", target_os = "android"))]
const MOBILE_CSS: Asset = asset!("/assets/mobile.css");

fn main() {
    #[cfg(target_arch = "wasm32")]
    dioxus::launch(App);
    #[cfg(not(target_arch = "wasm32"))]
    dioxus::LaunchBuilder::new().with_cfg(app_link::config()).launch(App);
}

#[component]
fn App() -> Element {
    auth::use_auth_provider();
    #[cfg(target_os = "ios")]
    ios::use_playback_audio_session();
    #[cfg(target_os = "ios")]
    ios::use_full_screen_web_view();
    rsx! {
        document::Meta { name: "viewport", content: "width=device-width, initial-scale=1, viewport-fit=cover" }
        document::Stylesheet { href: MAIN_CSS }
        MobileStylesheet {}
        Router::<Route> {}
    }
}

#[component]
fn MobileStylesheet() -> Element {
    #[cfg(any(target_os = "ios", target_os = "android"))]
    return rsx! { document::Stylesheet { href: MOBILE_CSS } };
    #[cfg(not(any(target_os = "ios", target_os = "android")))]
    return rsx! {};
}
