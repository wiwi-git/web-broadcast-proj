# 03 로그인·회원가입·로그아웃·계정

Status: ready-for-human
Blocked by: 02

- /api/auth/login, signup, logout, me, password, withdraw, verify-email/resend.
- 약관·비밀번호 찾기는 지금처럼 기본 브라우저로 웹 화면을 연다.
- 탈퇴(App Store 5.1.1(v) 요구)를 앱 안에 둔다.

## Comments

### 2026-12-19 구현

- Domain: `Member`, `SignUpForm`, `AccountRules`(비밀번호 8~64자, 닉네임 2~20자, 이메일 형식 — 웹·서버와 같은 값), `AuthRepository`.
- Data: `RemoteAuthRepository`가 /api/auth의 me·login·signup·logout·verify-email/resend·password·withdraw를 부른다.
  로그아웃은 서버가 실패해도 이 기기의 쿠키를 지운다. 탈퇴하면 쿠키를 지운다.
- Controllers:
  - `SessionController`: 앱 전체 로그인 상태(확인 중·로그아웃·로그인). 앱을 켤 때와 앱 밖에 다녀왔을 때(브라우저에서 이메일 인증) 다시 묻는다.
    처음 확인이 실패하면 로그아웃 상태로, 이미 아는 상태는 그대로 둔다.
  - `LoginController`·`SignUpController`·`AccountController`: 화면마다 입력값, 칸별 오류, 보내는 중 표시, 결과 문구.
    401은 "세션이 끝남"으로 보고 로그아웃 상태로 바꾼다. 틀린 비밀번호(변경·탈퇴)는 서버가 400과 문구로 준다.
  - 탈퇴하면 완료 안내를 먼저 보여 주고, 확인을 누르면 로그아웃 상태로 넘긴다. 운영자는 탈퇴 버튼이 없다.
- 화면: 네 번째 탭이 로그인하지 않았으면 "로그인"(로그인 → 회원가입), 로그인하면 "내 정보"(회원 정보, 이메일 인증, 비밀번호 변경,
  로그아웃, 회원 탈퇴)다. 문구는 Dioxus 앱(app/src/pages/account.rs)과 같다.
  이용약관·개인정보처리방침·비밀번호 찾기는 기본 브라우저로 웹(`DUSE_WEB_ORIGIN` + /terms, /privacy, /forgot-password)을 연다.
- XSRF: 로그아웃·탈퇴 뒤 서버가 토큰 쿠키를 지워도 02의 APIClient가 다음 요청 전에 다시 받는다. Dioxus 앱의 `renew_csrf_token`이 따로 필요 없다.

### 확인

- `swift test`: 35개 통과 (세션 상태, 로그인 성공·실패·빈 칸, 가입 규칙·서버 거절 문구, 비밀번호 변경·세션 만료·탈퇴 확인·운영자, DTO 읽기).
- 운영 서버(`DUSE_LIVE_SERVER=https://live.duse.dev swift test --filter LiveServerTests`): 없는 회원으로 로그인하면 CSRF 검사를 지나 401이 오고,
  로그인 상태는 nil이다.
- iPhone Duo 시뮬레이터(Release, 운영 서버): 로그인 화면과 회원가입 화면이 뜬다. 탭 이름은 "로그인".

### 아직 확인하지 못한 것 (ready-for-human)

- 실제 계정으로 로그인한 뒤의 "내 정보" 화면, 앱을 다시 켰을 때 로그인 유지(키체인), 비밀번호 변경, 로그아웃.
  시뮬레이터 도구가 글자를 붙여넣기로만 넣을 수 있어 입력 칸을 채우지 못했다. 시험 계정으로 직접 해 봐야 한다.
- 실제 가입과 탈퇴는 운영 서버에 계정을 만들고 지우는 일이라 하지 않았다. 로컬 서버에서 하는 것이 좋다.
- 차단한 회원(09)과 알림 설정(10)은 각 이슈에서 내 정보 화면에 붙인다.

### 2026-12-20 실기기에서 고친 것

- 회원가입이 성공해도 화면이 닫히지 않았다: 경로에 없는 NavigationLink로 열어서. 값 경로(`SignUpRoute`)로 바꾸고, 로그인 상태가 바뀌면 내 정보 탭의 경로를 비운다.
- 비밀번호 변경: 키보드의 다음 키로 다음 칸에 가고 마지막 칸에서 제출한다(FocusState). 비밀번호 바꾸기·탈퇴 버튼을 화면 아래에 고정했다.
- 탈퇴 안내에 "팔로우한 채널과 나를 팔로우한 기록, 차단한 회원 목록"을 넣었다. 탈퇴한 계정이 운영 DB에서 모두 지워진 것을 확인했다(11개 표, 고아 행 0).
- 내 정보 → 내 동영상 추가(04 참고).
- 사용자 확인(12-20): 비밀번호 변경의 다음 키·닫기 막대, 탈퇴 화면. 7e4de7c, 71f1f7b.
