//! 방송·동영상 주소를 공유하는 버튼. 공유하는 주소는 웹 화면(live.duse.dev)이라 앱이 없는 사람도 열 수 있다.
//!
//! - iOS: 공유 시트를 띄운다 (src/ios.rs).
//! - 그 밖: 브라우저·웹뷰가 공유 창(navigator.share)을 지원하면 그것을, 아니면 주소를 클립보드에 복사한다.

use dioxus::prelude::*;

use super::icons::ShareIcon;
use crate::config;

/// `path`는 웹 화면 경로다 (`/live/{id}`, `/videos/{id}`)
#[component]
pub fn ShareButton(path: String) -> Element {
    let mut copied = use_signal(|| false);
    let url = format!("{}{}", config::web_origin(), path);

    let onclick = move |_| {
        let url = url.clone();
        async move {
            #[cfg(target_os = "ios")]
            {
                crate::ios::share(&url);
                let _ = &mut copied;
            }
            #[cfg(not(target_os = "ios"))]
            {
                let url = serde_json::to_string(&url).unwrap_or_default();
                let script = format!(
                    r#"
                    const url = {url};
                    if (navigator.share) {{
                      try {{ await navigator.share({{ url }}); }} catch (e) {{}}
                      return false;
                    }}
                    try {{ await navigator.clipboard.writeText(url); return true; }} catch (e) {{ return false; }}
                    "#
                );
                if document::eval(&script).join::<bool>().await.unwrap_or(false) {
                    copied.set(true);
                }
            }
        }
    };

    rsx! {
        button { r#type: "button", class: "link-button share-button", onclick,
            ShareIcon {}
            if copied() { "주소를 복사했습니다" } else { "공유" }
        }
    }
}
