//! 화면을 불러오지 못했을 때 보여 주는 안내와 "다시 시도" 버튼.
//!
//! 서버가 꺼졌거나 혼잡해도 빈 화면이나 날것의 오류 대신 읽을 수 있는 문구를 보여 주고,
//! 다시 해 볼 만한 오류면 그 자리에서 다시 불러올 수 있게 한다 (Microsoft Store 정책 10.4.2).

use dioxus::prelude::*;

use crate::api::ApiError;

/// 화면에 보여 줄 불러오기 실패
#[derive(Debug, Clone, PartialEq)]
pub struct LoadFailure {
    pub message: String,
    /// 연결 실패, 서버 오류, 혼잡처럼 잠시 뒤 다시 하면 될 수도 있는 실패
    pub retryable: bool,
}

impl LoadFailure {
    /// 다시 해도 결과가 같은 실패 (없는 방송·동영상 등)
    pub fn fixed(message: &str) -> Self {
        Self { message: message.to_owned(), retryable: false }
    }
}

impl From<&ApiError> for LoadFailure {
    fn from(error: &ApiError) -> Self {
        Self { message: error.to_string(), retryable: error.is_retryable() }
    }
}

impl From<ApiError> for LoadFailure {
    fn from(error: ApiError) -> Self {
        Self::from(&error)
    }
}

#[component]
pub fn LoadError(failure: LoadFailure, on_retry: EventHandler<()>) -> Element {
    rsx! {
        div { class: "notice", role: "alert",
            p { class: "error", "{failure.message}" }
            if failure.retryable {
                button { r#type: "button", class: "button primary", onclick: move |_| on_retry.call(()), "다시 시도" }
            }
        }
    }
}
