//! iOS 네이티브 기능. 화면은 WKWebView 안의 Dioxus UI라서, 웹 화면으로는 할 수 없는 일만 UIKit·AVFoundation을 직접 부른다.
//!
//! - 오디오 세션을 "재생"으로 둔다. 앱을 내려도 방송 소리가 이어지고(Info.plist의 UIBackgroundModes audio와 함께),
//!   `<video>`의 PiP 버튼이 나온다. 무음 스위치를 켜도 소리가 난다 (영상 앱의 관례).
//! - 공유 버튼은 iOS 공유 시트(UIActivityViewController)를 띄운다.
//!
//! 모두 UIKit 메인 스레드에서 불러야 한다. Dioxus 모바일은 화면(VirtualDom)을 메인 스레드에서 돌리므로
//! 컴포넌트와 이벤트 처리기에서 바로 부르면 된다.

use objc2::rc::Retained;
use objc2::runtime::AnyObject;
use objc2::{class, msg_send};
use objc2_foundation::{NSArray, NSString, NSURL};

#[link(name = "AVFoundation", kind = "framework")]
unsafe extern "C" {}

/// AVAudioSessionCategoryPlayback 상수의 값
const CATEGORY_PLAYBACK: &str = "AVAudioSessionCategoryPlayback";

/// 앱 오디오 세션을 재생용으로 둔다. 앱을 켤 때 한 번 부른다.
/// 방송하기에서 카메라·마이크를 열면 WebKit이 녹음 겸 재생으로 잠시 바꿨다가 돌려놓는다.
pub fn use_playback_audio_session() {
    dioxus::prelude::use_hook(|| unsafe {
        let session: *mut AnyObject = msg_send![class!(AVAudioSession), sharedInstance];
        if session.is_null() {
            return;
        }
        let category = NSString::from_str(CATEGORY_PLAYBACK);
        let _: bool = msg_send![session, setCategory: &*category, error: std::ptr::null_mut::<*mut AnyObject>()];
    });
}

/// UIScrollViewContentInsetAdjustmentNever
const CONTENT_INSET_ADJUSTMENT_NEVER: isize = 2;

/// WKWebView 스크롤 영역에 iOS가 안전 영역만큼 여백(위 노치, 아래 홈 표시줄)을 덧붙이지 않게 한다. 앱을 켤 때 한 번 부른다.
///
/// 화면은 `viewport-fit=cover`와 CSS `env(safe-area-inset-*)`로 안전 영역을 직접 비운다.
/// iOS 기본값(자동)이면 내용이 화면보다 짧을 때 화면 높이가 위아래 여백만큼 줄어들어,
/// 아래에 고정한 탭 바가 홈 표시줄 위로 떠 보인다. 홈 버튼이 있는 아이폰은 여백이 0이라 생기지 않는다.
pub fn use_full_screen_web_view() {
    // 첫 화면을 그린 뒤에 부른다. 컴포넌트를 처음 만들 때는 창이 아직 화면에 붙지 않았을 수 있다
    dioxus::prelude::use_effect(|| unsafe {
        let app: *mut AnyObject = msg_send![class!(UIApplication), sharedApplication];
        let windows: *mut AnyObject = msg_send![app, windows];
        if windows.is_null() {
            return;
        }
        let count: usize = msg_send![windows, count];
        for i in 0..count {
            let window: *mut AnyObject = msg_send![windows, objectAtIndex: i];
            if let Some(web_view) = find_web_view(window) {
                let scroll_view: *mut AnyObject = msg_send![web_view, scrollView];
                if !scroll_view.is_null() {
                    let _: () = msg_send![scroll_view, setContentInsetAdjustmentBehavior: CONTENT_INSET_ADJUSTMENT_NEVER];
                    // 이미 그려진 화면 크기를 다시 계산하게 한다
                    let frame: objc2_foundation::NSRect = msg_send![web_view, frame];
                    let mut smaller = frame;
                    smaller.size.height -= 1.0;
                    let _: () = msg_send![web_view, setFrame: smaller];
                    let _: () = msg_send![web_view, setFrame: frame];
                }
            }
        }
    });
}

/// 화면 계층에서 WKWebView를 찾는다. 앱 화면 전체가 WKWebView 하나다
unsafe fn find_web_view(view: *mut AnyObject) -> Option<*mut AnyObject> {
    unsafe {
        let is_web_view: bool = msg_send![view, isKindOfClass: class!(WKWebView)];
        if is_web_view {
            return Some(view);
        }
        let subviews: *mut AnyObject = msg_send![view, subviews];
        let count: usize = msg_send![subviews, count];
        (0..count).find_map(|i| {
            let child: *mut AnyObject = msg_send![subviews, objectAtIndex: i];
            find_web_view(child)
        })
    }
}

/// iOS 공유 시트로 주소를 공유한다. 메시지·카카오톡·복사 등은 사용자가 시트에서 고른다.
pub fn share(url: &str) {
    unsafe {
        let Some(url) = NSURL::URLWithString(&NSString::from_str(url)) else {
            return;
        };
        let items = NSArray::from_retained_slice(&[Retained::into_super(Retained::into_super(url))]);
        let controller: *mut AnyObject = msg_send![class!(UIActivityViewController), alloc];
        let controller: *mut AnyObject = msg_send![
            controller,
            initWithActivityItems: &*items,
            applicationActivities: std::ptr::null::<AnyObject>()
        ];
        if controller.is_null() {
            return;
        }
        let Some(top) = top_view_controller() else {
            let _: () = msg_send![controller, release];
            return;
        };
        let _: () = msg_send![
            top,
            presentViewController: controller,
            animated: true,
            completion: std::ptr::null::<AnyObject>()
        ];
        // alloc·init으로 받은 소유권을 놓는다. 띄운 화면이 시트를 붙잡고 있다
        let _: () = msg_send![controller, release];
    }
}

/// 지금 맨 위에 떠 있는 화면 컨트롤러. 시트는 여기 위에 띄운다
unsafe fn top_view_controller() -> Option<*mut AnyObject> {
    unsafe {
        let app: *mut AnyObject = msg_send![class!(UIApplication), sharedApplication];
        // 창이 하나뿐인 앱이라 keyWindow로 충분하다 (scene 기반 API는 tao가 쓰지 않는다)
        let window: *mut AnyObject = msg_send![app, keyWindow];
        if window.is_null() {
            return None;
        }
        let mut top: *mut AnyObject = msg_send![window, rootViewController];
        if top.is_null() {
            return None;
        }
        loop {
            let presented: *mut AnyObject = msg_send![top, presentedViewController];
            if presented.is_null() {
                return Some(top);
            }
            top = presented;
        }
    }
}
