//! 첫 실행 안내. 앱을 처음 켜면 "회원이 올린 콘텐츠를 보여 준다"를 알리고 확인을 받는다.
//!
//! Microsoft Store 정책 11.11.3: 등급이 높을 수 있는 사용자 콘텐츠(방송, 동영상, 채팅)는 사용자가 직접 골라서
//! 보게 해야 한다. 로그인하지 않아도 방송을 볼 수 있으므로, 처음 한 번 안내하고 확인을 받는 것으로 그 선택을 대신한다.
//! 확인하면 기기에 기록하고 다시 묻지 않는다. 안내 내용을 바꾸면 NOTICE_KEY의 버전을 올려 다시 묻는다.

use dioxus::prelude::*;

use crate::{config, storage};

const NOTICE_KEY: &str = "content-notice-v1";

#[component]
pub fn ContentNotice() -> Element {
    let mut accepted = use_signal(|| storage::read(NOTICE_KEY).is_some());
    if accepted() {
        return rsx! {};
    }
    rsx! {
        div { class: "first-run-backdrop",
            section {
                class: "first-run",
                role: "dialog",
                "aria-modal": "true",
                "aria-labelledby": "content-notice-title",
                h2 { id: "content-notice-title", "Duse Live를 시작하기 전에" }
                p { "Duse Live는 회원이 직접 올린 " strong { "라이브 방송, 동영상, 채팅" } "을 보여 줍니다." }
                p { "운영자가 미리 검토하지 않으므로 일부 콘텐츠가 불쾌하거나 어린이에게 적합하지 않을 수 있습니다." }
                p { "이용약관이나 커뮤니티 가이드라인을 어기는 콘텐츠는 " strong { "신고" } "로 알려 주세요. 운영자가 확인하고 내립니다." }
                div { class: "first-run-actions",
                    a { href: config::terms_url(), target: "_blank", class: "button", "이용약관 보기" }
                    button {
                        r#type: "button",
                        class: "button primary",
                        autofocus: true,
                        onclick: move |_| {
                            storage::write(NOTICE_KEY, "accepted");
                            accepted.set(true);
                        },
                        "확인하고 시작"
                    }
                }
            }
        }
    }
}
