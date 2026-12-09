//! iOS 방송 시작 알림. 팔로우한 Channel이 방송을 시작하면 서버가 APNs로 알림을 보낸다 (server의 push 패키지).
//!
//! 흐름:
//! 1. 처음 팔로우할 때 알림 권한을 묻는다 (`request_permission`). 이미 허용했으면 앱을 켤 때마다 기기 토큰을 다시 받는다.
//! 2. iOS가 기기 토큰을 앱 델리게이트로 알려 준다. 화면 쪽(`use_push_registration`)이 로그인한 회원으로 서버에 등록한다.
//! 3. 알림을 누르면 그 방송 화면을 연다. 딥링크와 같은 길(app_link)로 보낸다.
//!
//! 내 계정 화면의 "알림"(`PushSettings`)에서 이 기기의 방송 시작 알림을 켜고 끈다. 끄면 서버의 기기 등록을 지우고,
//! 그 선택을 NSUserDefaults에 남겨 다시 켤 때까지 등록하지 않는다. iOS 설정에서 알림을 꺼 두었으면 설정 앱을 열어 준다.
//!
//! 앱 델리게이트 클래스는 tao가 만든 `AppDelegate`라서 우리가 소스를 고칠 수 없다. 그래서 알림 콜백 메서드를
//! Objective-C 런타임(class_addMethod)으로 그 클래스에 붙인다.
//!
//! 알림을 받으려면 서명할 때 App ID에 Push Notifications 기능이 켜져 있어야 한다(프로비저닝 프로필의
//! aps-environment 권한). 시뮬레이터에서는 기기 토큰이 나오지 않을 수 있다.

use std::ffi::{CStr, c_char};
use std::sync::{Arc, Mutex, Once};
use std::time::Duration;

use block2::{Block, RcBlock};
use dioxus::prelude::*;
use objc2::runtime::{AnyClass, AnyObject, Bool, Imp, Sel};
use objc2::{class, msg_send, sel};
use objc2_foundation::{NSString, NSURL};

use crate::api;
use crate::auth::use_auth;
use crate::time::sleep;

#[link(name = "UserNotifications", kind = "framework")]
unsafe extern "C" {}

/// iOS가 알려 준 기기 토큰(16진수)
static TOKEN: Mutex<Option<String>> = Mutex::new(None);

/// 앱 안에서 알림을 껐는지 (NSUserDefaults). 기본은 켜짐
const DISABLED_KEY: &str = "pushNotificationsDisabled";

/// UNAuthorizationOptions: badge(1) | sound(2) | alert(4)
const AUTHORIZATION_OPTIONS: usize = 1 | 2 | 4;
/// UNNotificationPresentationOptions: sound(2) | list(8) | banner(16). 앱을 보고 있을 때도 알림을 띄운다
const PRESENTATION_OPTIONS: usize = 2 | 8 | 16;

/// 앱 델리게이트에 알림 콜백을 붙이고, 이미 허용했으면 기기 토큰을 받는다.
/// 창 이벤트가 처음 올 때(앱이 막 켜졌을 때) 한 번 부른다. 알림을 눌러 앱이 켜진 경우도 받으려면 일찍 붙여야 한다
pub fn install() {
    static INSTALL: Once = Once::new();
    INSTALL.call_once(|| unsafe {
        let app: *mut AnyObject = msg_send![class!(UIApplication), sharedApplication];
        let delegate: *mut AnyObject = msg_send![app, delegate];
        if delegate.is_null() {
            return;
        }
        let delegate_class: *const AnyClass = msg_send![delegate, class];
        let cls = delegate_class as *mut AnyClass;
        add_method(
            cls,
            sel!(application:didRegisterForRemoteNotificationsWithDeviceToken:),
            did_register as *const (),
            c"v@:@@",
        );
        add_method(
            cls,
            sel!(application:didFailToRegisterForRemoteNotificationsWithError:),
            did_fail_to_register as *const (),
            c"v@:@@",
        );
        add_method(
            cls,
            sel!(userNotificationCenter:willPresentNotification:withCompletionHandler:),
            will_present as *const (),
            c"v@:@@@?",
        );
        add_method(
            cls,
            sel!(userNotificationCenter:didReceiveNotificationResponse:withCompletionHandler:),
            did_receive_response as *const (),
            c"v@:@@@?",
        );

        let center: *mut AnyObject = msg_send![class!(UNUserNotificationCenter), currentNotificationCenter];
        let _: () = msg_send![center, setDelegate: delegate];

        // 이미 허용했으면 묻지 않고 토큰만 다시 받는다 (토큰은 앱을 다시 깔거나 기기를 바꾸면 달라진다)
        let check = RcBlock::new(|settings: *mut AnyObject| {
            // UNAuthorizationStatus: authorized(2), provisional(3), ephemeral(4)
            let status: isize = msg_send![settings, authorizationStatus];
            if status >= 2 {
                register_on_main_thread();
            }
        });
        let _: () = msg_send![center, getNotificationSettingsWithCompletionHandler: &*check];
    });
}

/// 알림 권한을 묻는다. 이미 답했으면 iOS가 다시 묻지 않는다. 허용하면 기기 토큰을 받는다.
/// 앱 안에서 알림을 꺼 두었으면 묻지 않는다 (팔로우할 때 부른다)
pub fn request_permission() {
    if !enabled() {
        return;
    }
    unsafe {
        let center: *mut AnyObject = msg_send![class!(UNUserNotificationCenter), currentNotificationCenter];
        let done = RcBlock::new(|granted: Bool, _error: *mut AnyObject| {
            if granted.as_bool() {
                register_on_main_thread();
            }
        });
        let _: () =
            msg_send![center, requestAuthorizationWithOptions: AUTHORIZATION_OPTIONS, completionHandler: &*done];
    }
}

/// 로그인한 회원으로 기기 토큰을 서버에 등록한다. 회원이 바뀌거나 토큰이 바뀌면 다시 등록한다. Shell에서 부른다
pub fn use_push_registration() {
    let auth = use_auth();
    use_future(move || async move {
        let mut registered: Option<(String, String)> = None;
        loop {
            let token = TOKEN.lock().ok().and_then(|token| token.clone());
            let user = auth.me().map(|me| me.id);
            match (token, user) {
                (Some(token), Some(user)) if enabled() => {
                    let key = (user, token);
                    if registered.as_ref() != Some(&key) && api::register_push_device(&key.1).await.is_ok() {
                        registered = Some(key);
                    }
                }
                _ => registered = None,
            }
            sleep(Duration::from_secs(2)).await;
        }
    });
}

/// 로그아웃하기 전에 부른다. 이 기기로는 앞 회원의 알림이 오지 않게 한다
pub async fn unregister() {
    let token = TOKEN.lock().ok().and_then(|token| token.clone());
    if let Some(token) = token {
        let _ = api::unregister_push_device(&token).await;
    }
}

/// iOS 알림 권한
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Permission {
    /// 아직 묻지 않았다
    NotAsked,
    /// 거절했거나 iOS 설정에서 껐다
    Denied,
    Allowed,
}

/// 앱 안의 알림 설정이 켜져 있는지
pub fn enabled() -> bool {
    unsafe {
        let defaults: *mut AnyObject = msg_send![class!(NSUserDefaults), standardUserDefaults];
        let key = NSString::from_str(DISABLED_KEY);
        let disabled: Bool = msg_send![defaults, boolForKey: &*key];
        !disabled.as_bool()
    }
}

fn save_enabled(on: bool) {
    unsafe {
        let defaults: *mut AnyObject = msg_send![class!(NSUserDefaults), standardUserDefaults];
        let key = NSString::from_str(DISABLED_KEY);
        let _: () = msg_send![defaults, setBool: Bool::new(!on), forKey: &*key];
    }
}

/// 지금 iOS 알림 권한. iOS가 다른 스레드의 콜백으로 알려 주므로 올 때까지 기다린다
pub async fn permission() -> Permission {
    let result: Arc<Mutex<Option<isize>>> = Arc::new(Mutex::new(None));
    let slot = result.clone();
    unsafe {
        let center: *mut AnyObject = msg_send![class!(UNUserNotificationCenter), currentNotificationCenter];
        let done = RcBlock::new(move |settings: *mut AnyObject| {
            let status: isize = msg_send![settings, authorizationStatus];
            if let Ok(mut slot) = slot.lock() {
                *slot = Some(status);
            }
        });
        let _: () = msg_send![center, getNotificationSettingsWithCompletionHandler: &*done];
    }
    loop {
        if let Some(status) = result.lock().ok().and_then(|status| *status) {
            // UNAuthorizationStatus: notDetermined(0), denied(1), authorized(2), provisional(3), ephemeral(4)
            return match status {
                0 => Permission::NotAsked,
                1 => Permission::Denied,
                _ => Permission::Allowed,
            };
        }
        sleep(Duration::from_millis(50)).await;
    }
}

/// 알림을 켠다. 아직 묻지 않았으면 권한을 묻고 답을 기다린다. 바뀐 권한을 돌려준다
async fn turn_on() -> Permission {
    save_enabled(true);
    match permission().await {
        Permission::NotAsked => {
            request_permission();
            // 사용자가 권한 창에 답할 때까지 기다린다
            loop {
                sleep(Duration::from_millis(300)).await;
                let now = permission().await;
                if now != Permission::NotAsked {
                    return now;
                }
            }
        }
        Permission::Allowed => {
            register_on_main_thread();
            Permission::Allowed
        }
        Permission::Denied => Permission::Denied,
    }
}

/// 알림을 끈다. 서버에서 이 기기 등록을 지운다
async fn turn_off() {
    save_enabled(false);
    unregister().await;
}

/// iOS 설정 앱의 Duse Live 화면을 연다 (UIApplicationOpenSettingsURLString)
fn open_settings() {
    unsafe {
        let Some(url) = NSURL::URLWithString(&NSString::from_str("app-settings:")) else {
            return;
        };
        let app: *mut AnyObject = msg_send![class!(UIApplication), sharedApplication];
        let options: *mut AnyObject = msg_send![class!(NSDictionary), dictionary];
        let _: () = msg_send![
            app,
            openURL: &*url,
            options: options,
            completionHandler: std::ptr::null::<AnyObject>()
        ];
    }
}

/// 내 계정 화면의 알림 설정. 이 기기에서 팔로우한 Channel의 방송 시작 알림을 받을지 고른다
#[component]
pub fn PushSettings() -> Element {
    let mut current = use_signal(|| None::<Permission>);
    let mut on = use_signal(enabled);
    let mut busy = use_signal(|| false);

    // iOS 설정에서 바꾸고 돌아올 수 있으므로 권한을 계속 본다
    use_future(move || async move {
        loop {
            let now = permission().await;
            if current() != Some(now) {
                current.set(Some(now));
            }
            sleep(Duration::from_secs(2)).await;
        }
    });

    let toggle = move |want: bool| async move {
        busy.set(true);
        if want {
            current.set(Some(turn_on().await));
            on.set(true);
        } else {
            turn_off().await;
            on.set(false);
        }
        busy.set(false);
    };

    rsx! {
        section { class: "account-section",
            h2 { "알림" }
            p { class: "meta", "팔로우한 채널이 방송을 시작하면 이 기기로 알림을 보냅니다." }
            match current() {
                None => rsx! { p { class: "meta", "확인하는 중…" } },
                Some(Permission::Denied) => rsx! {
                    p { class: "hint", "iOS 설정에서 Duse Live 알림이 꺼져 있습니다. 설정에서 알림을 허용하면 받을 수 있습니다." }
                    button { r#type: "button", class: "button small", onclick: move |_| open_settings(), "iOS 설정 열기" }
                },
                Some(permission) => rsx! {
                    label { class: "agree-check",
                        input {
                            r#type: "checkbox",
                            checked: on() && permission == Permission::Allowed,
                            disabled: busy(),
                            onchange: move |e| toggle(e.checked()),
                        }
                        span { "방송 시작 알림 받기" }
                    }
                },
            }
        }
    }
}

unsafe fn add_method(cls: *mut AnyClass, name: Sel, imp: *const (), types: &CStr) {
    unsafe {
        let imp: Imp = std::mem::transmute(imp);
        objc2::ffi::class_addMethod(cls, name, imp, types.as_ptr() as *const c_char);
    }
}

/// registerForRemoteNotifications는 메인 스레드에서 불러야 한다. 권한 콜백은 다른 스레드에서 온다
fn register_on_main_thread() {
    unsafe {
        let app: *mut AnyObject = msg_send![class!(UIApplication), sharedApplication];
        let _: () = msg_send![
            app,
            performSelectorOnMainThread: sel!(registerForRemoteNotifications),
            withObject: std::ptr::null::<AnyObject>(),
            waitUntilDone: false
        ];
    }
}

extern "C-unwind" fn did_register(_this: *mut AnyObject, _cmd: Sel, _app: *mut AnyObject, data: *mut AnyObject) {
    let token = unsafe {
        let length: usize = msg_send![data, length];
        let bytes: *const u8 = msg_send![data, bytes];
        if bytes.is_null() {
            return;
        }
        std::slice::from_raw_parts(bytes, length).iter().map(|b| format!("{b:02x}")).collect::<String>()
    };
    if let Ok(mut saved) = TOKEN.lock() {
        *saved = Some(token);
    }
}

extern "C-unwind" fn did_fail_to_register(_this: *mut AnyObject, _cmd: Sel, _app: *mut AnyObject, error: *mut AnyObject) {
    unsafe {
        let description: *mut NSString = msg_send![error, localizedDescription];
        if let Some(description) = description.as_ref() {
            eprintln!("알림 기기 토큰을 받지 못했습니다: {description}");
        }
    }
}

extern "C-unwind" fn will_present(
    _this: *mut AnyObject,
    _cmd: Sel,
    _center: *mut AnyObject,
    _notification: *mut AnyObject,
    completion: *mut Block<dyn Fn(usize)>,
) {
    if let Some(completion) = unsafe { completion.as_ref() } {
        completion.call((PRESENTATION_OPTIONS,));
    }
}

extern "C-unwind" fn did_receive_response(
    _this: *mut AnyObject,
    _cmd: Sel,
    _center: *mut AnyObject,
    response: *mut AnyObject,
    completion: *mut Block<dyn Fn()>,
) {
    unsafe {
        let notification: *mut AnyObject = msg_send![response, notification];
        let request: *mut AnyObject = msg_send![notification, request];
        let content: *mut AnyObject = msg_send![request, content];
        let user_info: *mut AnyObject = msg_send![content, userInfo];
        let key = NSString::from_str("broadcastId");
        let value: *mut AnyObject = msg_send![user_info, objectForKey: &*key];
        let is_string: bool = !value.is_null() && msg_send![value, isKindOfClass: class!(NSString)];
        if is_string {
            let id = (*(value as *mut NSString)).to_string();
            // 딥링크와 같은 길로 방송 화면을 연다 (app_link)
            crate::app_link::open(&format!("webbroadcast://live/{id}"));
        }
        if let Some(completion) = completion.as_ref() {
            completion.call(());
        }
    }
}
