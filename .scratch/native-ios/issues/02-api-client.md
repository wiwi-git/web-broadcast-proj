# 02 API 클라이언트: 세션 쿠키, XSRF, 오류

Status: needs-triage

- ADR-0003: 세션 쿠키를 앱을 다시 켜도 유지한다(HTTPCookieStorage 또는 Keychain). 상태를 바꾸는 요청에 XSRF-TOKEN 쿠키 값을 X-XSRF-TOKEN 헤더로 보낸다.
- 서버 오류 본문을 사용자 문구로 바꾸고, 401이면 로그인 만료로 다룬다(세션 30분).
- 서버 주소는 빌드 설정(Debug는 로컬, Release는 https://live.duse.dev)으로 정한다.
