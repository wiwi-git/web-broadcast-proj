# 02 API 클라이언트: 세션 쿠키, XSRF, 오류

Status: resolved

- ADR-0003: 세션 쿠키를 앱을 다시 켜도 유지한다(HTTPCookieStorage 또는 Keychain). 상태를 바꾸는 요청에 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 보낸다.
- 서버 오류 본문을 사용자 문구로 바꾸고, 401이면 로그인 만료로 다룬다(세션 30분).
- 서버 주소는 빌드 설정(Debug는 로컬, Release는 https://live.duse.dev)으로 정한다.

## Comments

### 2026-12-19 구현

- 쿠키: URLSession의 기본 쿠키 저장소를 끄고 `CookieJar`가 직접 들고 붙인다. Spring의 `SESSION`은 만료 시각 없는 세션 쿠키라
  기본 저장소는 앱을 다시 켜면 버리기 때문이다. 바뀔 때마다 키체인(`KeychainCookieVault`, 서버 주소별 항목,
  이 기기에서만·처음 잠금 해제 뒤)에 적는다. 만료된 쿠키(`Max-Age=0`)는 지운다.
- XSRF: 서버는 `XSRF-TOKEN` 쿠키를 `GET /api/auth/me`에서만 준다(`csrf.spa()`, AuthController.me).
  GET이 아닌 요청 전에 토큰이 없으면 먼저 `/api/auth/me`를 부르고, `X-XSRF-TOKEN` 헤더로 보낸다.
  403이 오면 토큰을 새로 받아 한 번만 다시 보낸다. 권한 때문에 거절된 403이면 같은 답을 그대로 돌려준다.
- 로그아웃하면 서버가 `XSRF-TOKEN`도 지운다(`Max-Age=0`). 다음 상태 변경 요청은 토큰을 다시 받아 온다.
- 오류: 401은 `unauthorized`, 나머지는 ProblemDetail의 `detail` 문구. 조회는 20초, 상태 변경은 60초에 끊는다.
- 서버 주소: 빌드 설정 `DUSE_API_ORIGIN`·`DUSE_HLS_ORIGIN`·`DUSE_WHIP_ORIGIN`·`DUSE_WEB_ORIGIN` →
  `xcode-proj/app/Config/Info.plist` → `ServerConfig`. Debug는 로컬(8180·8888·8889·5173, Dioxus 앱과 같은 기본값),
  Release는 `https://live.duse.dev`. 경로 규칙도 같다(`/hls`·`/whip` 접두사를 떼고 각 origin에 붙인다).
  로컬 http에 닿도록 `NSAllowsLocalNetworking`을 켰다. 값이 없으면 운영 서버를 쓴다.

### 확인

- `swift test`: 16개 통과 (쿠키 유지·재시작 뒤 복원·만료, XSRF 먼저 받기·403 한 번 다시 보내기·포기, 연결 실패, 주소 규칙).
- `DUSE_LIVE_SERVER=https://live.duse.dev swift test --filter LiveServerTests`: 운영 서버에서 토큰 받기 → 로그아웃 POST가
  CSRF 검사를 통과했고, 로그아웃 뒤 지워진 토큰을 다시 받아 한 번 더 통과했다. 평소 `swift test`에서는 건너뛴다.
- Release 빌드는 iPhone Duo 시뮬레이터에서 운영 서버 목록을 불러왔다. Debug 빌드는 로컬 서버가 꺼져 있어
  "서버에 연결하지 못했습니다" 화면과 다시 시도 버튼이 나왔다.
- 남은 것: 401을 받았을 때 로그인 화면으로 보내는 일은 03에서 한다.
