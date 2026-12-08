//! 앱이 기기에 남겨 두는 작은 값(로그인 쿠키, 첫 실행 안내 확인).
//!
//! - 앱(데스크톱·모바일): 앱 데이터 폴더의 파일. Windows MSIX 앱은 이 경로가 패키지 전용 폴더로 바뀐다.
//! - 웹 빌드: 브라우저의 localStorage
//!
//! 테스트는 실제 앱의 값을 건드리지 않도록 읽지도 쓰지도 않는다.

#[cfg(not(target_arch = "wasm32"))]
use std::path::PathBuf;

/// 앱 데이터 폴더. 테스트 중에는 None
#[cfg(not(target_arch = "wasm32"))]
pub fn app_data_dir() -> Option<PathBuf> {
    if cfg!(test) {
        return None;
    }
    // 데스크톱·iOS의 데이터 폴더 이름. 번들 ID를 dev.duse.live.app으로 바꾸기 전 이름이다.
    // 바꾸면 이미 설치한 Windows·Mac 앱의 로그인과 첫 실행 안내 확인이 사라지므로 그대로 둔다
    const APP_ID: &str = "com.webbroadcast.app";
    // Android는 앱 내부 저장소 경로가 패키지 이름(Dioxus.toml의 identifier)으로 정해진다
    const ANDROID_PACKAGE: &str = "dev.duse.live.app";
    let home = || std::env::var_os("HOME").map(PathBuf::from);
    let dir = if cfg!(any(target_os = "macos", target_os = "ios")) {
        home()?.join("Library/Application Support").join(APP_ID)
    } else if cfg!(target_os = "windows") {
        PathBuf::from(std::env::var_os("APPDATA")?).join(APP_ID)
    } else if cfg!(target_os = "android") {
        // Android 앱의 내부 저장소. dx는 번들 ID를 패키지 이름으로 쓴다
        PathBuf::from("/data/data").join(ANDROID_PACKAGE).join("files")
    } else {
        std::env::var_os("XDG_DATA_HOME")
            .map(PathBuf::from)
            .or_else(|| Some(home()?.join(".local/share")))?
            .join(APP_ID)
    };
    Some(dir)
}

/// 저장해 둔 값. 없거나 읽을 수 없으면 None
pub fn read(key: &str) -> Option<String> {
    #[cfg(target_arch = "wasm32")]
    {
        web_sys::window()?.local_storage().ok()??.get_item(key).ok()?
    }
    #[cfg(not(target_arch = "wasm32"))]
    {
        std::fs::read_to_string(app_data_dir()?.join(key)).ok()
    }
}

/// 값을 저장한다. 저장하지 못해도 앱은 계속 동작한다(다음 실행 때 다시 물을 뿐이다)
pub fn write(key: &str, value: &str) {
    #[cfg(target_arch = "wasm32")]
    {
        if let Some(storage) = web_sys::window().and_then(|window| window.local_storage().ok().flatten()) {
            let _ = storage.set_item(key, value);
        }
    }
    #[cfg(not(target_arch = "wasm32"))]
    {
        let Some(dir) = app_data_dir() else { return };
        let _ = std::fs::create_dir_all(&dir);
        let _ = std::fs::write(dir.join(key), value);
    }
}
