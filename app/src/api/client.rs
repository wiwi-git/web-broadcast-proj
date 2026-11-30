//! 서버와 주고받는 공통 HTTP 처리.
//!
//! 로그인은 세션 쿠키로 유지한다 (ADR-0003). 상태를 바꾸는 요청에는 서버가 `XSRF-TOKEN` 쿠키로 준
//! CSRF 토큰을 `X-XSRF-TOKEN` 헤더로 돌려보낸다. 웹은 브라우저가 쿠키를 관리하고,
//! 데스크톱·모바일은 앱이 가진 쿠키 저장소가 같은 일을 한다.

use reqwest::{Method, RequestBuilder, Response, StatusCode};
use serde::Serialize;
use serde::de::DeserializeOwned;

use crate::config;

#[derive(Debug, Clone, PartialEq, thiserror::Error)]
pub enum ApiError {
    /// 서버가 ProblemDetail로 보낸 오류. message는 사용자에게 보여줄 문구다.
    #[error("{message}")]
    Server {
        status: u16,
        message: String,
        /// ProblemDetail의 나머지 필드 (예: activeBroadcastId)
        problem: serde_json::Value,
    },
    /// 서버에 닿지 못했거나 응답이 오지 않았다 (인터넷 끊김, 서버 꺼짐, 시간 초과)
    #[error("서버에 연결하지 못했습니다. 인터넷 연결을 확인하고 잠시 뒤 다시 시도해 주세요.")]
    Network(String),
    /// 응답은 왔지만 앱이 아는 모양이 아니다. 대개 서버 응답과 api 타입이 어긋난 것이다.
    #[error("서버 응답을 읽지 못했습니다. 앱을 최신 버전으로 업데이트해 주세요.")]
    Decode(String),
}

impl ApiError {
    pub fn status(&self) -> Option<u16> {
        match self {
            ApiError::Server { status, .. } => Some(*status),
            ApiError::Network(_) | ApiError::Decode(_) => None,
        }
    }

    /// 잠시 뒤 같은 요청을 다시 보내면 될 수도 있는 오류인가.
    /// 연결 실패, 서버 오류(5xx), 혼잡(429)이 그렇다. 입력이 틀렸거나(4xx) 앱과 서버가 어긋난 것은 아니다.
    pub fn is_retryable(&self) -> bool {
        match self {
            ApiError::Network(_) => true,
            ApiError::Server { status, .. } => *status >= 500 || *status == 429 || *status == 408,
            ApiError::Decode(_) => false,
        }
    }
}

pub type ApiResult<T> = Result<T, ApiError>;

impl From<reqwest::Error> for ApiError {
    fn from(error: reqwest::Error) -> Self {
        if error.is_decode() {
            ApiError::Decode(error.to_string())
        } else {
            ApiError::Network(error.to_string())
        }
    }
}

#[cfg(not(target_arch = "wasm32"))]
mod native {
    use std::sync::{Arc, LazyLock};

    use std::path::PathBuf;

    use reqwest::cookie::{CookieStore, Jar};

    pub struct Http {
        pub client: reqwest::Client,
        jar: Arc<Jar>,
    }

    pub static HTTP: LazyLock<Http> = LazyLock::new(|| {
        let jar = Arc::new(Jar::default());
        restore_cookies(&jar);
        let client = reqwest::Client::builder()
            .cookie_provider(jar.clone())
            // 서버가 꺼져 있거나 닿지 않을 때 끝없이 기다리지 않는다.
            // 응답 전체 시간은 제한하지 않는다(큰 동영상 업로드가 오래 걸린다). 조회 요청은 get_json이 따로 제한한다.
            .connect_timeout(std::time::Duration::from_secs(10))
            .build()
            .expect("HTTP 클라이언트를 만들 수 없습니다.");
        Http { client, jar }
    });

    fn api_url() -> Option<reqwest::Url> {
        crate::config::resolve("/api").parse().ok()
    }

    impl Http {
        pub fn xsrf_token(&self) -> Option<String> {
            let cookies = self.jar.cookies(&api_url()?)?;
            super::find_cookie(cookies.to_str().ok()?, "XSRF-TOKEN")
        }

        /// 앱을 다시 켜도 로그인이 유지되도록 API 서버로 보낼 쿠키(세션, XSRF-TOKEN)를 파일에 적어 둔다.
        /// 서버 세션은 30분 동안 요청이 없으면 끝나므로(spring.session.timeout) 그 뒤에는 다시 로그인해야 한다.
        pub fn save_cookies(&self) {
            let (Some(path), Some(url)) = (cookie_file(), api_url()) else { return };
            let cookies = self.jar.cookies(&url).and_then(|value| value.to_str().ok().map(str::to_owned)).unwrap_or_default();
            if let Some(dir) = path.parent() {
                let _ = std::fs::create_dir_all(dir);
            }
            let _ = std::fs::write(path, cookies);
        }
    }

    fn restore_cookies(jar: &Jar) {
        let (Some(path), Some(url)) = (cookie_file(), api_url()) else { return };
        let Ok(saved) = std::fs::read_to_string(path) else { return };
        for cookie in saved.split("; ").filter(|cookie| cookie.contains('=')) {
            jar.add_cookie_str(&format!("{cookie}; Path=/"), &url);
        }
    }

    /// 앱 데이터 폴더의 쿠키 파일. 테스트는 실제 앱의 로그인을 건드리지 않도록 저장하지 않는다
    fn cookie_file() -> Option<PathBuf> {
        if cfg!(test) {
            return None;
        }
        const APP_ID: &str = "com.webbroadcast.app";
        let home = || std::env::var_os("HOME").map(PathBuf::from);
        let dir = if cfg!(any(target_os = "macos", target_os = "ios")) {
            home()?.join("Library/Application Support").join(APP_ID)
        } else if cfg!(target_os = "windows") {
            PathBuf::from(std::env::var_os("APPDATA")?).join(APP_ID)
        } else if cfg!(target_os = "android") {
            // Android 앱의 내부 저장소. dx는 번들 ID를 패키지 이름으로 쓴다
            PathBuf::from("/data/data").join(APP_ID).join("files")
        } else {
            std::env::var_os("XDG_DATA_HOME").map(PathBuf::from).or_else(|| Some(home()?.join(".local/share")))?.join(APP_ID)
        };
        Some(dir.join("cookies"))
    }
}

fn find_cookie(cookies: &str, name: &str) -> Option<String> {
    cookies
        .split("; ")
        .find_map(|cookie| cookie.strip_prefix(name)?.strip_prefix('='))
        .map(percent_decode)
}

/// 쿠키 값은 URL 인코딩되어 있을 수 있다. 토큰에 쓰이는 문자만 다루면 되므로 %XX만 푼다.
fn percent_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        let hex = bytes.get(i + 1..i + 3).and_then(|hex| std::str::from_utf8(hex).ok());
        if let (b'%', Some(Ok(byte))) = (bytes[i], hex.map(|hex| u8::from_str_radix(hex, 16))) {
            out.push(byte);
            i += 3;
            continue;
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

#[cfg(not(target_arch = "wasm32"))]
fn builder(method: Method, url: &str) -> RequestBuilder {
    native::HTTP.client.request(method, url)
}

#[cfg(not(target_arch = "wasm32"))]
fn xsrf_token() -> Option<String> {
    native::HTTP.xsrf_token()
}

#[cfg(target_arch = "wasm32")]
fn builder(method: Method, url: &str) -> RequestBuilder {
    // reqwest는 wasm에서 상대 경로를 받지 않으므로 현재 origin을 붙인다
    let origin = web_sys::window()
        .and_then(|window| window.location().origin().ok())
        .unwrap_or_default();
    reqwest::Client::new().request(method, format!("{origin}{url}"))
}

#[cfg(target_arch = "wasm32")]
pub(super) fn xsrf_token() -> Option<String> {
    use wasm_bindgen::JsCast;
    let document = web_sys::window()?.document()?.dyn_into::<web_sys::HtmlDocument>().ok()?;
    find_cookie(&document.cookie().ok()?, "XSRF-TOKEN")
}

pub(super) fn request(method: Method, path: &str) -> RequestBuilder {
    let changes_state = method != Method::GET;
    let builder = builder(method, &config::resolve(path));
    match xsrf_token() {
        Some(token) if changes_state => builder.header("X-XSRF-TOKEN", token),
        _ => builder,
    }
}

/// 서버는 오류를 ProblemDetail로 보내며, detail이 사용자에게 보여줄 문구다.
pub(super) async fn check(response: Response) -> ApiResult<Response> {
    // 응답이 쿠키를 바꿨을 수 있다 (로그인, 로그아웃, 새 XSRF-TOKEN)
    #[cfg(not(target_arch = "wasm32"))]
    native::HTTP.save_cookies();
    let status = response.status();
    if status.is_success() {
        return Ok(response);
    }
    let body = response.text().await.unwrap_or_default();
    Err(server_error(status.as_u16(), &body))
}

/// ProblemDetail 본문을 ApiError로 바꾼다.
/// 서버가 문구(detail)를 주지 않은 오류는 상태 코드로 문구를 정한다. 서버가 처리하지 못한 예외(500)나
/// 서버가 꺼졌을 때 앞단 프록시가 보내는 502·503·504가 그렇다.
pub(super) fn server_error(status: u16, body: &str) -> ApiError {
    let problem: serde_json::Value = serde_json::from_str(body).unwrap_or_default();
    let message = problem
        .get("detail")
        .and_then(|detail| detail.as_str())
        .filter(|detail| !detail.trim().is_empty())
        .map_or_else(|| fallback_message(status), str::to_owned);
    ApiError::Server { status, message, problem }
}

fn fallback_message(status: u16) -> String {
    match status {
        429 => "요청이 너무 많습니다. 잠시 뒤 다시 시도해 주세요.".to_owned(),
        502..=504 => "지금 서버에 사람이 많거나 점검 중입니다. 잠시 뒤 다시 시도해 주세요.".to_owned(),
        500.. => "서버에 문제가 생겼습니다. 잠시 뒤 다시 시도해 주세요.".to_owned(),
        _ => format!("요청을 처리하지 못했습니다. ({status})"),
    }
}

/// 조회 요청이 응답 없이 멈춰 있지 않게 하는 시간 제한. 넘으면 Network 오류가 되어 다시 시도 버튼이 나온다.
fn with_read_limit(builder: RequestBuilder) -> RequestBuilder {
    builder.timeout(std::time::Duration::from_secs(20))
}

pub async fn get_json<T: DeserializeOwned>(path: &str) -> ApiResult<T> {
    let response = check(with_read_limit(request(Method::GET, path)).send().await?).await?;
    Ok(response.json().await?)
}

pub async fn send_json<T: DeserializeOwned>(method: Method, path: &str, body: &impl Serialize) -> ApiResult<T> {
    let response = check(request(method, path).json(body).send().await?).await?;
    Ok(response.json().await?)
}

/// JSON 본문을 보내고 응답 본문은 쓰지 않는 요청 (204를 돌려주는 탈퇴 등)
pub async fn send_json_no_content(method: Method, path: &str, body: &impl Serialize) -> ApiResult<()> {
    check(request(method, path).json(body).send().await?).await?;
    Ok(())
}

/// 본문 없이 보내고 응답 본문도 쓰지 않는 요청 (로그아웃, 삭제 등)
pub async fn send_empty(method: Method, path: &str) -> ApiResult<()> {
    let response = check(request(method, path).send().await?).await?;
    debug_assert!(response.status() == StatusCode::NO_CONTENT || response.status().is_success());
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_and_decodes_cookie() {
        let cookies = "SESSION=abc; XSRF-TOKEN=a%2Bb%3D";
        assert_eq!(find_cookie(cookies, "XSRF-TOKEN").as_deref(), Some("a+b="));
        assert_eq!(find_cookie(cookies, "OTHER"), None);
    }

    #[test]
    fn server_errors_without_detail_get_readable_messages() {
        // 서버가 준 문구가 있으면 그대로 쓴다
        let error = server_error(400, r#"{"detail":"제목을 입력해 주세요."}"#);
        assert_eq!(error.to_string(), "제목을 입력해 주세요.");
        assert!(!error.is_retryable());

        // 서버가 꺼져 앞단 프록시가 HTML로 답한 경우
        let error = server_error(502, "<html>Bad Gateway</html>");
        assert_eq!(error.to_string(), "지금 서버에 사람이 많거나 점검 중입니다. 잠시 뒤 다시 시도해 주세요.");
        assert!(error.is_retryable());

        // Spring이 처리하지 못한 예외는 detail 없이 온다
        let error = server_error(500, r#"{"status":500,"error":"Internal Server Error"}"#);
        assert_eq!(error.to_string(), "서버에 문제가 생겼습니다. 잠시 뒤 다시 시도해 주세요.");
        assert!(error.is_retryable());

        assert!(server_error(429, "").is_retryable());
        assert_eq!(server_error(418, "").to_string(), "요청을 처리하지 못했습니다. (418)");
        assert!(ApiError::Network("refused".into()).is_retryable());
        assert!(!ApiError::Decode("bad".into()).is_retryable());
    }
}
