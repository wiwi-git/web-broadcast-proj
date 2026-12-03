# 20. 머리글·푸터 정리 (2026-12-03)

## 왜

배포된 웹을 보던 중 사용자가 두 가지를 고치자고 했다.

1. 하단 푸터의 "GitHub 저장소" 바로가기를 지운다.
2. 머리글의 방송하기·업로드 버튼을 닉네임을 누르면 열리는 계정 패널로 옮긴다.

## 바꾼 것

- 웹 `web/src/components/SiteFooter.tsx`: GitHub 링크와 `GITHUB_URL` 상수를 지웠다. 푸터에는 © Duse Live, 이용약관, 개인정보처리방침, 문의 메일만 남는다.
- 웹 `web/src/App.tsx`: 로그인한 머리글에는 앱 다운로드와 닉네임만 남는다. 계정 패널 맨 위에 방송하기·업로드를 두고, 구분선(`.drawer-divider`) 아래에 내 채널·내 계정·후원 내역·운영자·로그아웃을 둔다.
- 앱 `app/src/components/shell.rs`, `app/assets/main.css`: 웹과 똑같이 옮겼다. 앱에는 원래 GitHub 푸터가 없었다.
- 앱 버전 `0.1.0` → `0.1.5`. 릴리스 태그(`desktop-v0.1.5`)와 MSIX 버전(`0.1.5.0`)을 맞춘다.

## 확인

- 웹: 로컬(postgres + server + vite)에서 시험 계정으로 가입해 머리글과 계정 패널을 확인했다. 푸터에 GitHub 링크가 없다.
- 앱: `cargo check --no-default-features --features desktop` 통과. 실제 창은 띄워 보지 않았다.

## 영상 메모

- 머리글 버튼이 많으면 휴대폰 폭에서 아이콘만 남아 뜻을 알기 어렵다. 자주 쓰지 않는 "만들기" 동작을 계정 패널로 모았다.
