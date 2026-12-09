//! 여러 화면이 함께 쓰는 컴포넌트

#[cfg(target_os = "android")]
mod android_back;
mod block;
mod comments;
mod confirm_button;
mod content_cards;
mod content_notice;
mod hls_player;
mod icons;
mod live;
mod load_error;
mod permission_notice;
mod report;
mod shell;
mod share;
mod simulcast;
#[cfg(any(target_os = "ios", target_os = "android"))]
mod webview_file;

#[cfg(target_os = "android")]
pub use android_back::AndroidBack;
pub use block::BlockButton;
pub use comments::VideoComments;
pub use confirm_button::ConfirmButton;
pub use content_cards::{BroadcastCard, ChannelLink, VideoCard};
pub use content_notice::ContentNotice;
pub use hls_player::HlsPlayer;
pub use live::{BroadcastDonations, DonationAlert, LiveComments, use_broadcast_donations};
pub use load_error::{LoadError, LoadFailure};
pub use permission_notice::PermissionNotice;
pub use report::ReportButton;
pub use share::ShareButton;
pub use shell::Shell;
pub use simulcast::{SimulcastPicker, SimulcastStatusLine};
#[cfg(any(target_os = "ios", target_os = "android"))]
pub use webview_file::{PickedFile, WebViewFilePicker, copy_to_temp};
