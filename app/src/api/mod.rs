//! 서버 API. 타입과 제약은 web/src/api.ts, 서버 응답 레코드와 맞춘다.

// 화면이 아직 쓰지 않는 함수가 있다. 화면을 다 옮기면 지운다.
#![allow(dead_code)]

mod client;
mod upload;

pub use client::{ApiError, ApiResult};
pub use upload::{ALLOWED_EXTENSIONS, UploadInput, file_problem, upload_video};
#[cfg(any(target_os = "ios", target_os = "android"))]
pub use upload::upload_path;

use client::{get_json, send_empty, send_json, send_json_no_content};
use reqwest::Method;
use serde::{Deserialize, Serialize};

/// URL 경로·쿼리에 넣을 값을 percent-encoding한다
pub fn encode(segment: &str) -> String {
    segment
        .bytes()
        .map(|byte| match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => (byte as char).to_string(),
            _ => format!("%{byte:02X}"),
        })
        .collect()
}

/// 다른 사람에게 보이는 회원 정보.
/// Content의 주인을 보일 때는 channel_name을, 사람(댓글 작성자, 후원자)을 보일 때는 nickname을 쓴다.
/// nickname은 바뀌지 않으므로 Channel 주소로 쓴다.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserSummary {
    pub id: String,
    pub nickname: String,
    pub channel_name: String,
}

// 채널

/// 서버(UserService)와 같은 제약
pub const CHANNEL_NAME_MAX_LENGTH: usize = 30;

/// 한 회원의 Channel. live는 지금 방송 중인 Broadcast이고 없으면 None
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Channel {
    pub owner: UserSummary,
    /// 가입한 시각
    pub created_at: String,
    pub live: Option<Broadcast>,
    pub videos: VideoPage,
    pub follower_count: u64,
    /// 보는 회원이 이 Channel을 팔로우했는지. 로그인하지 않았으면 false
    pub following: bool,
    /// 내가 이 회원을 차단했는지. 차단했으면 live는 None, videos는 비어 있다
    #[serde(default)]
    pub blocked: bool,
}

/// 팔로우·팔로우 취소 뒤의 상태
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FollowState {
    pub following: bool,
    pub follower_count: u64,
}

#[derive(Serialize)]
struct PushDevice<'a> {
    token: &'a str,
    platform: &'static str,
}

/// 이 기기로 방송 시작 알림을 받는다 (iOS 기기 토큰). 같은 기기의 앞 회원 등록은 서버가 옮긴다
#[cfg_attr(not(target_os = "ios"), allow(dead_code))]
pub async fn register_push_device(token: &str) -> ApiResult<()> {
    send_json_no_content(Method::PUT, "/api/push/devices", &PushDevice { token, platform: "IOS" }).await
}

/// 로그아웃할 때 이 기기의 알림 등록을 지운다
#[cfg_attr(not(target_os = "ios"), allow(dead_code))]
pub async fn unregister_push_device(token: &str) -> ApiResult<()> {
    send_json_no_content(Method::DELETE, "/api/push/devices", &PushDevice { token, platform: "IOS" }).await
}

/// 로그인한 회원이 남의 Channel을 팔로우하거나 취소한다. 팔로우한 Channel이 방송을 시작하면 앱으로 알림이 간다
pub async fn set_following(nickname: &str, follow: bool) -> ApiResult<FollowState> {
    let method = if follow { Method::PUT } else { Method::DELETE };
    send_json(method, &format!("/api/channels/{}/follow", encode(nickname)), &serde_json::Value::Null).await
}

/// Channel 화면의 주소 조각 `@닉네임`. 닉네임은 바뀌지 않으므로 Channel 이름이 바뀌어도 주소는 그대로다
pub fn channel_handle(nickname: &str) -> String {
    format!("@{nickname}")
}

pub async fn fetch_channel(nickname: &str, page: u32) -> ApiResult<Channel> {
    get_json(&format!("/api/channels/{}?page={page}", encode(nickname))).await
}

#[derive(Serialize)]
struct ChannelRename<'a> {
    name: &'a str,
}

/// 로그인한 회원이 자기 Channel 이름을 바꾼다
pub async fn rename_channel(name: &str) -> ApiResult<UserSummary> {
    send_json(Method::PATCH, "/api/channels/me", &ChannelRename { name }).await
}

// 회원

#[derive(Debug, Clone, PartialEq, Deserialize)]
pub struct Me {
    pub id: String,
    /// 로그인 아이디. 본인과 운영자만 본다
    pub email: String,
    pub nickname: String,
    /// 운영자면 true. 운영자는 탈퇴할 수 없다
    #[serde(default)]
    pub admin: bool,
    /// false면 방송·동영상 업로드·댓글을 할 수 없다. 메일의 인증 링크를 누르면 true가 된다
    #[serde(rename = "emailVerified", default)]
    pub email_verified: bool,
}

#[derive(Deserialize)]
struct MaybeUser {
    user: Option<Me>,
}

#[derive(Deserialize)]
struct User {
    user: Me,
}

#[derive(Serialize)]
pub struct LogInInput {
    pub email: String,
    pub password: String,
}

pub const PASSWORD_MIN_LENGTH: usize = 8;
pub const PASSWORD_MAX_LENGTH: usize = 64;
pub const NICKNAME_MIN_LENGTH: usize = 2;
pub const NICKNAME_MAX_LENGTH: usize = 20;

pub const EMAIL_MAX_LENGTH: usize = 254;

/// 이메일 형식만 본다 (web의 EMAIL_PATTERN). 실제로 받을 수 있는 주소인지는 인증 메일로 확인한다
pub fn is_valid_email(email: &str) -> bool {
    let Some((local, domain)) = email.split_once('@') else { return false };
    let no_space = |s: &str| !s.is_empty() && !s.contains(char::is_whitespace) && !s.contains('@');
    email.len() <= EMAIL_MAX_LENGTH
        && no_space(local)
        && no_space(domain)
        && domain.split_once('.').is_some_and(|(a, b)| !a.is_empty() && !b.is_empty())
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SignUpInput {
    pub email: String,
    pub password: String,
    pub nickname: String,
    /// 만 14세 이상이며 이용약관·개인정보처리방침에 동의함. false면 서버가 거절한다
    pub agree_terms: bool,
}

/// 로그인하지 않았으면 None. 이 요청으로 CSRF 토큰 쿠키도 받는다.
pub async fn fetch_me() -> ApiResult<Option<Me>> {
    Ok(get_json::<MaybeUser>("/api/auth/me").await?.user)
}

pub async fn log_in(input: &LogInInput) -> ApiResult<Me> {
    Ok(send_json::<User>(Method::POST, "/api/auth/login", input).await?.user)
}

pub async fn sign_up(input: &SignUpInput) -> ApiResult<Me> {
    Ok(send_json::<User>(Method::POST, "/api/auth/signup", input).await?.user)
}

#[derive(Serialize)]
struct WithdrawInput<'a> {
    password: &'a str,
}

/// 인증 메일을 다시 보낸다. 1분 안에 다시 누르면 429
pub async fn resend_verification() -> ApiResult<()> {
    send_empty(Method::POST, "/api/auth/verify-email/resend").await
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct PasswordChange<'a> {
    current_password: &'a str,
    new_password: &'a str,
}

/// 지금 비밀번호를 알면 바꾼다. 이 기기의 로그인은 그대로, 다른 기기는 로그아웃된다
pub async fn change_password(current_password: &str, new_password: &str) -> ApiResult<()> {
    send_json_no_content(Method::POST, "/api/auth/password", &PasswordChange { current_password, new_password }).await
}

/// 회원 탈퇴. 비밀번호가 맞으면 그 회원의 모든 것을 지우고 로그인이 끊긴다
pub async fn withdraw(password: &str) -> ApiResult<()> {
    send_json_no_content(Method::POST, "/api/auth/withdraw", &WithdrawInput { password }).await
}

pub async fn log_out() -> ApiResult<()> {
    send_empty(Method::POST, "/api/auth/logout").await
}

// 동영상

#[derive(Debug, Clone, Copy, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum VideoStatus {
    Processing,
    Published,
    Failed,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Video {
    pub id: String,
    pub title: String,
    pub description: Option<String>,
    pub status: VideoStatus,
    pub owner: UserSummary,
    /// 소수로 온다 (예: 156.27)
    pub duration_seconds: Option<f64>,
    pub created_at: String,
    /// 공개 상태일 때만 존재
    pub playback_url: Option<String>,
    pub thumbnail_url: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VideoPage {
    pub items: Vec<Video>,
    pub page: u32,
    pub total_pages: u32,
    pub total_items: u64,
}

pub async fn fetch_videos(page: u32) -> ApiResult<VideoPage> {
    get_json(&format!("/api/videos?page={page}")).await
}

pub async fn fetch_video(id: &str) -> ApiResult<Video> {
    get_json(&format!("/api/videos/{}", encode(id))).await
}

// 서버(Video, VideoService)와 같은 제약
pub const TITLE_MAX_LENGTH: usize = 100;
pub const DESCRIPTION_MAX_LENGTH: usize = 5000;

#[derive(Serialize)]
pub struct VideoEdit {
    pub title: String,
    pub description: String,
}

pub async fn edit_video(id: &str, input: &VideoEdit) -> ApiResult<Video> {
    send_json(Method::PATCH, &format!("/api/videos/{}", encode(id)), input).await
}

pub async fn delete_video(id: &str) -> ApiResult<()> {
    send_empty(Method::DELETE, &format!("/api/videos/{}", encode(id))).await
}

// 댓글

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Comment {
    pub id: String,
    pub body: String,
    pub author: UserSummary,
    pub created_at: String,
    /// 수정한 적이 있을 때만 존재
    pub updated_at: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VideoComments {
    pub items: Vec<Comment>,
    /// 다음 요청의 before로 넘긴다. None이면 더 없다
    pub next_cursor: Option<String>,
    pub total_count: u64,
}

pub const COMMENT_MAX_LENGTH: usize = 500;

#[derive(Serialize)]
struct CommentBody<'a> {
    body: &'a str,
}

pub async fn fetch_video_comments(video_id: &str, before: Option<&str>) -> ApiResult<VideoComments> {
    let query = before.map(|cursor| format!("?before={}", encode(cursor))).unwrap_or_default();
    get_json(&format!("/api/videos/{}/comments{query}", encode(video_id))).await
}

/// 댓글을 다는 곳
#[derive(Debug, Clone, PartialEq)]
pub enum CommentTarget {
    Video(String),
    Broadcast(String),
}

impl CommentTarget {
    fn url(&self) -> String {
        match self {
            CommentTarget::Video(id) => format!("/api/videos/{}/comments", encode(id)),
            CommentTarget::Broadcast(id) => format!("/api/broadcasts/{}/comments", encode(id)),
        }
    }
}

/// 최근 100개, 오래된 순
pub async fn fetch_broadcast_comments(broadcast_id: &str) -> ApiResult<Vec<Comment>> {
    get_json(&CommentTarget::Broadcast(broadcast_id.to_owned()).url()).await
}

/// 운영자가 숨긴 동영상 댓글의 ID들. 열어 둔 화면이 주기적으로 받아 화면에서 뺀다
pub async fn fetch_hidden_video_comments(video_id: &str) -> ApiResult<Vec<String>> {
    get_json(&format!("/api/videos/{}/comments/hidden", encode(video_id))).await
}

pub async fn write_comment(target: &CommentTarget, body: &str) -> ApiResult<Comment> {
    send_json(Method::POST, &target.url(), &CommentBody { body }).await
}

pub async fn edit_comment(id: &str, body: &str) -> ApiResult<Comment> {
    send_json(Method::PATCH, &format!("/api/comments/{}", encode(id)), &CommentBody { body }).await
}

pub async fn delete_comment(id: &str) -> ApiResult<()> {
    send_empty(Method::DELETE, &format!("/api/comments/{}", encode(id))).await
}

// 신고

#[derive(Debug, Clone, Copy, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ReportTargetType {
    Broadcast,
    Video,
    Comment,
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ReportReason {
    Spam,
    Hate,
    Sexual,
    Violence,
    Copyright,
    Other,
}

/// 화면에 보여 주는 순서와 문구 (web/src/api.ts의 REPORT_REASONS와 같다)
pub const REPORT_REASONS: [(ReportReason, &str); 6] = [
    (ReportReason::Spam, "스팸·광고"),
    (ReportReason::Hate, "욕설·혐오"),
    (ReportReason::Sexual, "성적인 콘텐츠"),
    (ReportReason::Violence, "폭력·위험한 행동"),
    (ReportReason::Copyright, "저작권 침해"),
    (ReportReason::Other, "기타"),
];

/// 서버(Report)와 같은 제약
pub const REPORT_DETAIL_MAX_LENGTH: usize = 200;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ReportInput<'a> {
    target_type: ReportTargetType,
    target_id: &'a str,
    reason: ReportReason,
    detail: &'a str,
}

#[derive(Deserialize)]
struct Filed {
    #[allow(dead_code)]
    id: String,
}

/// 같은 대상을 다시 신고하면 409로 거절된다
pub async fn file_report(
    target_type: ReportTargetType,
    target_id: &str,
    reason: ReportReason,
    detail: &str,
) -> ApiResult<()> {
    let input = ReportInput { target_type, target_id, reason, detail };
    send_json::<Filed>(Method::POST, "/api/reports", &input).await.map(|_| ())
}

// 차단 (App Store 가이드라인 1.2)

/// 내가 차단한 회원
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BlockedUser {
    pub user: UserSummary,
    pub blocked_at: String,
}

/// 최근에 차단한 순
pub async fn fetch_blocks() -> ApiResult<Vec<BlockedUser>> {
    get_json("/api/blocks").await
}

/// 차단하면 그 회원의 방송·동영상·댓글이 내게 보이지 않고, 그 회원은 내 방송·동영상에 댓글을 쓸 수 없다.
/// 이미 차단했어도 성공한다
pub async fn block_user(user_id: &str) -> ApiResult<()> {
    send_empty(Method::PUT, &format!("/api/blocks/{}", encode(user_id))).await
}

/// 차단하지 않았어도 성공한다
pub async fn unblock_user(user_id: &str) -> ApiResult<()> {
    send_empty(Method::DELETE, &format!("/api/blocks/{}", encode(user_id))).await
}

// 라이브

#[derive(Debug, Clone, Copy, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum BroadcastStatus {
    Pending,
    Live,
    Ended,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Broadcast {
    pub id: String,
    pub title: String,
    pub status: BroadcastStatus,
    pub owner: UserSummary,
    pub created_at: String,
    pub started_at: Option<String>,
    pub ended_at: Option<String>,
    /// 방송 중일 때만 존재
    pub playback_url: Option<String>,
    /// 방송 중일 때만 존재. WebRTC(WHEP) 시청 주소 (ADR-0006)
    #[serde(default)]
    pub webrtc_url: Option<String>,
    /// Owner에게만, 유튜브 동시 송출을 켠 방송일 때만 존재 (ADR-0007)
    #[serde(default)]
    pub simulcast_status: Option<SimulcastStatus>,
}

/// 유튜브 동시 송출 중계가 마지막으로 알린 상태
#[derive(Debug, Clone, Copy, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum SimulcastStatus {
    Connecting,
    Live,
    Failed,
}

/// 내 YouTube Key와 동시 송출 기본값. 키는 끝 네 자리만 온다. available이 false면 서버에 동시 송출 설정이 없다
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SimulcastSetting {
    pub available: bool,
    pub youtube_key_last4: Option<String>,
    pub on_by_default: bool,
}

pub async fn fetch_simulcast() -> ApiResult<SimulcastSetting> {
    get_json("/api/simulcast").await
}

#[derive(Serialize)]
struct YouTubeKey<'a> {
    key: &'a str,
}

pub async fn save_youtube_key(key: &str) -> ApiResult<SimulcastSetting> {
    send_json(Method::PUT, "/api/simulcast/youtube-key", &YouTubeKey { key }).await
}

pub async fn delete_youtube_key() -> ApiResult<()> {
    send_empty(Method::DELETE, "/api/simulcast/youtube-key").await
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BroadcastList {
    pub live: Vec<Broadcast>,
    pub recently_ended: Vec<Broadcast>,
}

pub async fn fetch_broadcasts() -> ApiResult<BroadcastList> {
    get_json("/api/broadcasts").await
}

pub async fn fetch_broadcast(id: &str) -> ApiResult<Broadcast> {
    get_json(&format!("/api/broadcasts/{}", encode(id))).await
}

pub const BROADCAST_TITLE_MAX_LENGTH: usize = 100;

/// 시작 직후 Owner에게만 오는 응답. streamKey는 서버에 남지 않으므로 다시 필요하면 새로 발급받는다.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StartedBroadcast {
    pub broadcast: Broadcast,
    pub stream_key: String,
    pub whip_url: String,
}

#[derive(Serialize)]
struct BroadcastTitle<'a> {
    title: &'a str,
}

#[derive(Serialize)]
struct BroadcastStart<'a> {
    title: &'a str,
    simulcast: bool,
}

/// simulcast면 내 유튜브 채널로도 내보낸다 (ADR-0007)
pub async fn start_broadcast(title: &str, simulcast: bool) -> ApiResult<StartedBroadcast> {
    send_json(Method::POST, "/api/broadcasts", &BroadcastStart { title, simulcast }).await
}

pub async fn rename_broadcast(id: &str, title: &str) -> ApiResult<Broadcast> {
    send_json(Method::PATCH, &format!("/api/broadcasts/{}", encode(id)), &BroadcastTitle { title }).await
}

pub async fn end_broadcast(id: &str) -> ApiResult<()> {
    send_empty(Method::POST, &format!("/api/broadcasts/{}/end", encode(id))).await
}

pub async fn delete_broadcast(id: &str) -> ApiResult<()> {
    send_empty(Method::DELETE, &format!("/api/broadcasts/{}", encode(id))).await
}

// 후원

#[derive(Debug, Clone, Copy, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum DonationStatus {
    Pending,
    Done,
    Failed,
    Canceled,
    Expired,
}

/// 방송 화면에 공개되는 완료된 후원
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublicDonation {
    pub id: String,
    pub donor: UserSummary,
    pub amount: u64,
    pub message: Option<String>,
    pub completed_at: String,
}

/// 후원한 방송이 삭제되었으면 id가 None이고 제목만 남는다
#[derive(Debug, Clone, PartialEq, Deserialize)]
pub struct BroadcastRef {
    pub id: Option<String>,
    pub title: String,
}

/// 후원자 본인에게 보이는 후원
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SentDonation {
    pub id: String,
    pub recipient: UserSummary,
    pub broadcast: BroadcastRef,
    pub amount: u64,
    pub message: Option<String>,
    pub status: DonationStatus,
    /// 실패했을 때만 존재
    pub failure_message: Option<String>,
    pub created_at: String,
    pub completed_at: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReceivedDonation {
    pub id: String,
    pub donor: UserSummary,
    pub broadcast: BroadcastRef,
    pub amount: u64,
    pub message: Option<String>,
    pub completed_at: String,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReceivedDonations {
    pub items: Vec<ReceivedDonation>,
    pub total_count: u64,
    pub total_amount: u64,
}

/// 결제위젯으로 결제를 요청할 때 쓰는 값. orderId는 후원의 id다
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DonationCheckout {
    pub donation: SentDonation,
    pub order_id: String,
    pub order_name: String,
    pub customer_key: String,
}

// 서버(Donation)와 같은 제약
pub const DONATION_MIN_AMOUNT: u64 = 1_000;
pub const DONATION_MAX_AMOUNT: u64 = 500_000;
pub const DONATION_AMOUNT_UNIT: u64 = 1_000;
pub const DONATION_PRESETS: [u64; 4] = [1_000, 5_000, 10_000, 50_000];
pub const DONATION_MESSAGE_MAX_LENGTH: usize = 100;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct PaymentConfig {
    client_key: Option<String>,
}

/// 서버에 토스페이먼츠 키가 설정되지 않았으면 None
pub async fn fetch_payment_client_key() -> ApiResult<Option<String>> {
    Ok(get_json::<PaymentConfig>("/api/payments/config").await?.client_key)
}

/// 최근 완료된 후원 100개, 오래된 순
pub async fn fetch_broadcast_donations(broadcast_id: &str) -> ApiResult<Vec<PublicDonation>> {
    get_json(&format!("/api/broadcasts/{}/donations", encode(broadcast_id))).await
}

#[derive(Serialize)]
struct DonationInput<'a> {
    amount: u64,
    message: &'a str,
}

pub async fn start_donation(broadcast_id: &str, amount: u64, message: &str) -> ApiResult<DonationCheckout> {
    send_json(Method::POST, &format!("/api/broadcasts/{}/donations", encode(broadcast_id)), &DonationInput { amount, message }).await
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ApproveInput<'a> {
    payment_key: &'a str,
    amount: u64,
}

/// 결과를 아직 모르면 503. 같은 요청을 다시 보내면 된다
pub async fn approve_donation(id: &str, payment_key: &str, amount: u64) -> ApiResult<SentDonation> {
    send_json(Method::POST, &format!("/api/donations/{}/approve", encode(id)), &ApproveInput { payment_key, amount }).await
}

#[derive(Serialize)]
struct AbandonInput<'a> {
    code: Option<&'a str>,
    message: Option<&'a str>,
}

/// 결제창을 닫았거나 결제 인증에 실패했을 때 결제 서비스가 준 code, message를 그대로 넘긴다
pub async fn abandon_donation(id: &str, code: Option<&str>, message: Option<&str>) -> ApiResult<SentDonation> {
    send_json(Method::POST, &format!("/api/donations/{}/abandon", encode(id)), &AbandonInput { code, message }).await
}

/// 앱이 브라우저에서 결제하도록 받는 결제 토큰 (ADR-0005). 토큰은 다시 받을 수 없으므로 바로 쓴다
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IssuedCheckoutToken {
    pub token: String,
    pub expires_at: String,
}

/// 후원자 본인이, 결제 대기일 때만 받는다. 다시 받으면 이전 토큰은 쓸 수 없다
pub async fn issue_checkout_token(donation_id: &str) -> ApiResult<IssuedCheckoutToken> {
    send_json(Method::POST, &format!("/api/donations/{}/checkout-token", encode(donation_id)), &serde_json::json!({})).await
}

pub async fn fetch_sent_donations() -> ApiResult<Vec<SentDonation>> {
    get_json("/api/donations/sent").await
}

pub async fn fetch_received_donations() -> ApiResult<ReceivedDonations> {
    get_json("/api/donations/received").await
}

/// 실제 서버에 붙어 데스크톱·모바일 경로(앱 쿠키 저장소 + CSRF 헤더)를 확인한다.
/// 서버를 띄운 뒤 `cargo test --no-default-features --features desktop -- --ignored`로 실행한다.
#[cfg(test)]
mod tests {
    #[test]
    fn checks_email_shape() {
        assert!(super::is_valid_email("a@b.co"));
        assert!(!super::is_valid_email("ab.co"));
        assert!(!super::is_valid_email("a@b"));
        assert!(!super::is_valid_email("a b@c.de"));
        assert!(!super::is_valid_email("a@@b.co"));
    }
}

#[cfg(all(test, not(target_arch = "wasm32")))]
mod live_server_tests {
    use super::*;

    #[tokio::test]
    #[ignore = "localhost:8180에 서버가 떠 있어야 한다"]
    async fn signs_up_logs_out_and_logs_in_with_cookie_session() {
        let suffix = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_millis() % 1_000_000_000;
        let email = format!("app{suffix}@example.com");
        let password = format!("pw-{suffix}-check");

        // 첫 요청으로 XSRF-TOKEN 쿠키를 받는다
        assert_eq!(fetch_me().await.unwrap(), None);

        let me = sign_up(&SignUpInput { email: email.clone(), password: password.clone(), nickname: format!("앱{}", suffix % 10_000), agree_terms: true })
            .await
            .unwrap();
        assert_eq!(fetch_me().await.unwrap().as_ref(), Some(&me), "가입 뒤 세션 쿠키로 로그인 상태가 유지된다");

        log_out().await.unwrap();
        assert_eq!(fetch_me().await.unwrap(), None, "로그아웃(CSRF 헤더 필요)이 받아들여진다");

        let again = log_in(&LogInInput { email, password }).await.unwrap();
        assert_eq!(again.id, me.id);
        assert!(fetch_me().await.unwrap().is_some());

        fetch_videos(0).await.unwrap();
        fetch_broadcasts().await.unwrap();
        log_out().await.unwrap();
    }

    /// 테스트용 영상은 ffmpeg로 만든다. 파일 경로를 UPLOAD_TEST_FILE로 넘긴다.
    #[tokio::test]
    #[ignore = "localhost:8180에 서버가 떠 있어야 하고 UPLOAD_TEST_FILE이 필요하다"]
    async fn uploads_video_with_progress() {
        use std::sync::Arc;
        use std::sync::atomic::{AtomicU64, Ordering};

        let Ok(path) = std::env::var("UPLOAD_TEST_FILE") else { return };
        let path = std::path::PathBuf::from(path);
        let size = std::fs::metadata(&path).unwrap().len();
        let suffix = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_millis() % 1_000_000_000;
        fetch_me().await.unwrap();
        sign_up(&SignUpInput { email: format!("up{suffix}@example.com"), password: format!("pw-{suffix}-check"), nickname: format!("업{}", suffix % 10_000), agree_terms: true })
            .await
            .unwrap();

        let sent = Arc::new(AtomicU64::new(0));
        let input = UploadInput { title: "앱 업로드 연동 테스트".to_owned(), description: String::new() };
        let video = upload::upload_path(&path, "test.mp4".to_owned(), size, input, sent.clone()).await.unwrap();
        assert_eq!(video.title, "앱 업로드 연동 테스트");
        assert_eq!(sent.load(Ordering::Relaxed), size, "보낸 바이트를 모두 셌다");
    }
}
