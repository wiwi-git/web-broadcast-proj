//! Android 뒤로 가기 버튼.
//!
//! dx(0.7)의 Android 액티비티는 웹뷰 자체의 방문 기록만 보고 뒤로 가는데, 앱 화면 이동은 Dioxus 라우터가 하므로
//! 웹뷰 기록이 늘 비어 있다. 그래서 어느 화면에서든 뒤로 가기를 누르면 앱이 닫혔고, 닫힐 때 dx(wry)가 죽었다.
//! `scripts/android/MainActivity.kt`가 뒤로 가기를 받아 아래 `window.__duseBack()`을 부른다.
//! 돌아갈 화면이 있으면 라우터로 이전 화면을 열고 true를, 없으면 false를 돌려준다(액티비티가 앱을 뒤로 보낸다).

use dioxus::prelude::*;

use crate::route::Route;

const SETUP_SCRIPT: &str = r#"
window.__duseCanGoBack ??= false;
window.__duseBack = () => {
  if (!window.__duseCanGoBack) return false;
  dioxus.send(true);
  return true;
};
"#;

#[component]
pub fn AndroidBack() -> Element {
    // 화면이 바뀔 때마다 다시 그려지도록 구독한다
    let _route = use_route::<Route>();
    let navigator = navigator();

    use_hook(move || {
        spawn(async move {
            let mut back = document::eval(SETUP_SCRIPT);
            while back.recv::<bool>().await.is_ok() {
                navigator.go_back();
            }
        });
    });

    let can_go_back = navigator.can_go_back();
    use_effect(use_reactive!(|can_go_back| {
        document::eval(&format!("window.__duseCanGoBack = {can_go_back};"));
    }));

    rsx! {}
}
