//! 화면 주소. web/src/App.tsx의 라우트와 같은 경로를 쓴다.

use dioxus::prelude::*;

use crate::components::Shell;
use crate::pages::*;

#[derive(Debug, Clone, PartialEq, Routable)]
#[rustfmt::skip]
pub enum Route {
    #[layout(Shell)]
        #[route("/")]
        LiveList {},
        #[route("/live/:id")]
        LiveWatch { id: String },
        #[route("/live/:id/donate")]
        Donate { id: String },
        #[route("/donations?:tab")]
        Donations { tab: String },
        // 결제 서비스가 결제 인증을 마치고 돌려보내는 곳. 쿼리 이름(paymentKey 등)은 결제 서비스가 정한다
        #[route("/donations/success?:..query")]
        DonationSuccess { query: String },
        #[route("/donations/fail?:..query")]
        DonationFail { query: String },
        #[route("/broadcast")]
        Broadcast {},
        #[route("/videos?:page")]
        VideoList { page: u32 },
        #[route("/videos/:id")]
        VideoDetail { id: String },
        #[route("/upload")]
        Upload {},
        #[route("/account")]
        Account {},
        #[route("/login?:next")]
        Login { next: String },
        #[route("/signup?:next")]
        SignUp { next: String },
        // `/@닉네임`. 고정 경로가 먼저 맞춰지므로 남은 한 단계 주소만 여기로 온다
        #[route("/:handle?:page")]
        Channel { handle: String, page: u32 },
        #[route("/:..segments")]
        NotFound { segments: Vec<String> },
}

impl Route {
    /// 로그인 뒤 이 화면으로 돌아오는 로그인 화면 주소
    pub fn login_then(self) -> Route {
        Route::Login { next: self.to_string() }
    }

    /// 후원하기·후원 내역·결제 결과 화면
    pub fn is_donation(&self) -> bool {
        matches!(
            self,
            Route::Donate { .. } | Route::Donations { .. } | Route::DonationSuccess { .. } | Route::DonationFail { .. }
        )
    }
}

/// 로그인 뒤 돌아갈 주소. 이 앱의 경로만 받고, 알 수 없으면 첫 화면으로 보낸다.
/// 앱에서 후원을 숨겼으면(config::SHOW_DONATIONS) 후원 화면 주소도 첫 화면으로 보낸다 (App Store 3.1.1)
pub fn safe_next(next: &str) -> Route {
    parse_next(next, crate::config::SHOW_DONATIONS)
}

fn parse_next(next: &str, show_donations: bool) -> Route {
    let route = if next.starts_with('/') && !next.starts_with("//") {
        next.parse().unwrap_or(Route::LiveList {})
    } else {
        Route::LiveList {}
    };
    if !show_donations && route.is_donation() { Route::LiveList {} } else { route }
}

/// 딥링크(`webbroadcast://live/{id}`, `webbroadcast://donations?tab=received`)를 앱 화면 주소로 바꾼다.
/// 스킴 뒤의 첫 부분이 경로의 첫 부분이 된다. 알 수 없으면 첫 화면으로 보낸다.
// 앱(데스크톱·모바일)에서만 쓴다
#[cfg_attr(target_arch = "wasm32", allow(dead_code))]
pub fn app_link_route(link: &str) -> Route {
    match link.split_once("://") {
        Some((scheme, rest)) if scheme == crate::config::APP_SCHEME => safe_next(&format!("/{rest}")),
        _ => Route::LiveList {},
    }
}

/// "a=1&b=%ED%95%9C" 같은 쿼리 문자열에서 name의 값을 꺼낸다
pub fn query_param(query: &str, name: &str) -> Option<String> {
    query.trim_start_matches('?').split('&').find_map(|pair| {
        let (key, value) = pair.split_once('=').unwrap_or((pair, ""));
        (key == name).then(|| decode_component(value))
    })
}

fn decode_component(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        match bytes[i] {
            b'+' => out.push(b' '),
            b'%' => {
                let hex = bytes.get(i + 1..i + 3).and_then(|h| std::str::from_utf8(h).ok());
                if let Some(byte) = hex.and_then(|h| u8::from_str_radix(h, 16).ok()) {
                    out.push(byte);
                    i += 3;
                    continue;
                }
                out.push(b'%');
            }
            other => out.push(other),
        }
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn maps_app_links_to_routes() {
        // 앱은 후원을 숨기므로 후원 내역 딥링크는 첫 화면으로 간다 (config::SHOW_DONATIONS)
        assert!(!crate::config::SHOW_DONATIONS);
        assert_eq!(app_link_route("webbroadcast://donations"), Route::LiveList {});
        assert_eq!(app_link_route("webbroadcast://donations?tab=received"), Route::LiveList {});
        // 결제를 마치면 후원한 방송 화면으로 돌아온다
        assert_eq!(app_link_route("webbroadcast://live/abc-123"), Route::LiveWatch { id: "abc-123".to_owned() });
        assert_eq!(app_link_route("https://example.com/donations"), Route::LiveList {});
        assert_eq!(app_link_route("webbroadcast:////evil.example"), Route::LiveList {});
    }

    #[test]
    fn donation_routes_are_hidden_unless_donations_are_shown() {
        for path in ["/donations", "/donations?tab=received", "/live/abc/donate", "/donations/success?orderId=1", "/donations/fail?code=X"] {
            assert_eq!(parse_next(path, false), Route::LiveList {}, "{path}");
            assert!(parse_next(path, true).is_donation(), "{path}");
        }
        assert_eq!(parse_next("/live/abc", false), Route::LiveWatch { id: "abc".to_owned() });
        assert_eq!(safe_next("/donations"), Route::LiveList {});
    }

    #[test]
    fn one_segment_paths_go_to_channel_after_fixed_routes() {
        let parse = |path: &str| path.parse::<Route>().ok();
        let channel = |handle: &str, page| Some(Route::Channel { handle: handle.to_owned(), page });
        // 고정 경로가 먼저다
        assert_eq!(parse("/broadcast"), Some(Route::Broadcast {}));
        assert_eq!(parse("/account"), Some(Route::Account {}));
        assert_eq!(parse("/upload"), Some(Route::Upload {}));
        // 남은 한 단계 주소는 Channel. `@`가 없는 것은 Channel 화면이 "찾을 수 없음"으로 보인다
        assert_eq!(parse("/@demo"), channel("@demo", 0));
        assert_eq!(parse("/@demo?page=2"), channel("@demo", 2));
        assert_eq!(parse("/%40%ED%95%9C%EA%B8%80"), channel("@한글", 0));
        // 두 단계 이상은 지금처럼 NotFound
        assert!(matches!(parse("/a/b/c"), Some(Route::NotFound { .. })));
    }

    #[test]
    fn reads_query_params() {
        let query = "paymentKey=tk_1&orderId=abc&amount=5000&message=%EC%B7%A8%EC%86%8C+%EB%90%A8";
        assert_eq!(query_param(query, "paymentKey").as_deref(), Some("tk_1"));
        assert_eq!(query_param(query, "amount").as_deref(), Some("5000"));
        assert_eq!(query_param(query, "message").as_deref(), Some("취소 됨"));
        assert_eq!(query_param(query, "code"), None);
    }
}
