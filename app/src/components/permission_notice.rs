//! 방송하기 전에 카메라·마이크 접근권한을 미리 알리는 화면.
//!
//! 대한민국 정보통신망법(접근권한 동의)과 원스토어 가이드라인 "앱 접근권한 법규 준수": 스마트폰 앱은
//! 운영체제의 권한 창을 띄우기 전에 필수/선택을 나눠 어떤 권한을 왜 쓰는지 알려야 한다.
//! Duse Live가 묻는 위험 권한은 카메라와 마이크 두 개뿐이고(인터넷은 고지 대상이 아니다), 둘 다 방송하기에만 쓰는 선택 권한이다.
//! 이 화면을 확인해야 방송 화면이 열리고, 그때 카메라를 열면서 운영체제가 권한을 묻는다.
//! 확인하면 기기에 기록하고 다시 묻지 않는다. 안내 내용을 바꾸면 NOTICE_KEY의 버전을 올려 다시 묻는다.

use dioxus::prelude::*;

use crate::route::Route;
use crate::storage;

const NOTICE_KEY: &str = "permission-notice-v1";

/// 권한을 나중에 바꾸는 곳. 운영체제마다 설정 메뉴가 다르다
#[cfg(target_os = "windows")]
const SETTINGS_HINT: &str = "허용한 뒤에도 Windows 설정 > 개인 정보 및 보안 > 카메라·마이크에서 언제든 바꿀 수 있습니다.";
#[cfg(target_os = "macos")]
const SETTINGS_HINT: &str = "허용한 뒤에도 시스템 설정 > 개인정보 보호 및 보안 > 카메라·마이크에서 언제든 바꿀 수 있습니다.";
#[cfg(not(any(target_os = "windows", target_os = "macos")))]
const SETTINGS_HINT: &str = "허용한 뒤에도 기기의 설정 > 애플리케이션 > Duse Live > 권한에서 언제든 바꿀 수 있습니다.";

/// 확인하기 전에는 안내만 보여 주고, 확인한 뒤에는 children(방송 화면)을 그린다
#[component]
pub fn PermissionNotice(children: Element) -> Element {
    let mut accepted = use_signal(|| storage::read(NOTICE_KEY).is_some());
    if accepted() {
        return children;
    }
    rsx! {
        section { class: "permission-notice", "aria-labelledby": "permission-notice-title",
            h2 { id: "permission-notice-title", "방송하려면 접근권한이 필요합니다" }
            p { "다음을 누르면 기기에서 권한을 허용할지 묻습니다." }
            ul { class: "permission-list",
                li {
                    strong { "카메라 (선택)" }
                    span { "방송할 화면을 찍어 송출합니다." }
                }
                li {
                    strong { "마이크 (선택)" }
                    span { "방송 소리를 송출합니다." }
                }
            }
            p {
                "두 권한 모두 "
                strong { "방송하기에만" }
                " 씁니다. 허용하지 않아도 방송·동영상 보기, 댓글 등 다른 기능은 그대로 쓸 수 있습니다."
            }
            p { class: "hint", "{SETTINGS_HINT}" }
            div { class: "first-run-actions",
                Link { to: Route::LiveList {}, class: "button", "취소" }
                button {
                    r#type: "button",
                    class: "button primary",
                    autofocus: true,
                    onclick: move |_| {
                        storage::write(NOTICE_KEY, "accepted");
                        accepted.set(true);
                    },
                    "다음"
                }
            }
        }
    }
}
