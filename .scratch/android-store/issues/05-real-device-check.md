# 05. Android 실기기 확인

Status: ready-for-human (폰이 필요하다. 04의 진짜 키로 만든 APK가 있으면 좋다)
Blocked by: 02, 04

## 할 일

릴리스 빌드를 Android 폰에 설치하고 확인한다. `.scratch/device-testing/issues/`의 Android 항목과 함께 묶어서 해도 된다.

- [ ] 방송하기: 카메라·마이크 권한 요청이 뜨고, 송출이 웹에서 보인다(매니페스트 권한, 웹뷰 권한 처리)
- [ ] 업로드: 웹뷰 파일 선택(`components/webview_file.rs`)으로 갤러리 영상을 올린다
- [ ] 딥링크 `webbroadcast://` 수신(후원을 숨겨서 지금은 쓰는 곳이 적다. 안 되면 기록만)
- [ ] 화면 회전, 뒤로 가기 버튼, 백그라운드에서 돌아오기
- [ ] 인증 전 회원의 방송하기 안내(store-submission 23편)
- [ ] (02에서 고친 것) 뒤로 가기: 동영상·방송 화면에서 누르면 이전 화면, 첫 화면에서 누르면 앱이 뒤로 간다(다시 열면 그대로). "앱이 중지됨" 창이 뜨지 않는다
- [ ] (02에서 고친 것) Android 15 이상 폰이면 가로·세로 모두 상태 표시줄과 머리글이 겹치지 않고, 아래 내비게이션 바가 내용을 가리지 않는다
- [ ] (02에서 못 한 것) 로그인 유지(앱을 완전히 껐다 켜기), 라이브 시청 소리(Opus), 신고 창, 내 계정·탈퇴 화면
- [ ] 삼성 런처에서 아이콘 모양(03)

## 준비해 둔 것 (2026-12-08)

폰에 설치하는 법(맥에 USB로 연결):

1. 폰: 설정 → 휴대전화 정보 → 소프트웨어 정보 → 빌드 번호를 7번 눌러 개발자 옵션을 켠다 → 개발자 옵션에서 USB 디버깅을 켠다
2. 맥에서 `~/Library/Android/sdk/platform-tools/adb devices`로 폰이 보이는지 확인한다(폰에 뜨는 "USB 디버깅 허용"을 누른다)
3. 디버그 빌드: `app/scripts/android.sh` (연결된 폰에 바로 설치·실행. 에뮬레이터가 켜져 있으면 끄고 한다)
   릴리스 빌드: `app/scripts/android.sh release` 뒤 `adb install -r app/dist/DuseLive-0.1.6.apk`
   디버그와 릴리스는 서명이 달라서 바꿔 설치하려면 먼저 `adb uninstall dev.duse.live.app` (앱 데이터가 지워진다)
4. 로그 보기: `adb logcat | grep -E "RustStdoutStderr|chromium|FATAL"`

### USB 없이 폰에 받기: Firebase App Distribution (2026-12-08)

원스토어에는 TestFlight 같은 테스터 배포가 없다(베타게임존은 게임만, 테스트 ID는 인앱결제 시험용). 그래서 Google의 Firebase App Distribution을 쓴다. 푸시 알림을 넣을 때도 같은 Firebase 프로젝트를 쓴다.

- Firebase 프로젝트: `duse-live` (표시 이름 Duse Live), 콘솔 <https://console.firebase.google.com/project/duse-live/appdistribution>
- Android 앱: 패키지 `dev.duse.live.app`, App ID `1:839503199129:android:ff976c6fea18f922547108`, 업로드 키 SHA-256 지문 등록함
- 올린 릴리스: 0.1.6 (106), 서명한 APK(SHA-256 `c905d20d…9e10`, `app/dist`의 네 번째 빌드와 같다). 테스터는 아직 사용자 본인 한 명
- 옛 패키지 `com.webbroadcast.app`으로 먼저 등록한 앱(App ID `…:5149a4b7c4f93563547108`)은 사용자 요청으로 12-08에 콘솔에서 삭제했다(30일 뒤 영구 삭제, 그 전에는 되살릴 수 있다). 폰에 그 앱을 설치했다면 따로 지워야 한다
- 다음 버전 올리기:

  ```bash
  firebase appdistribution:distribute app/dist/DuseLive-<버전>.apk --app 1:839503199129:android:ff976c6fea18f922547108 --project duse-live --release-notes "..." --testers "<이메일>"
  ```
- 폰에서: 초대 메일 → Firebase App Tester로 설치(출처를 알 수 없는 앱 설치 허용 필요). 원스토어판과 같은 키로 서명했으므로 나중에 원스토어판으로 업데이트될 것으로 보지만 확인하지 않았다
- 확인하지 못한 것: 초대 메일이 왔는지, 폰에 설치되는지
- 2026-12-09: 원스토어 반려 수정판을 같은 0.1.6 (106)으로 다시 올림(SHA-256 `52da5c8c…8a02`, 릴리스 ID `6eqdb1t24h32o`). 같은 날 사용자 요청으로 사용자 본인에게 배포(초대 메일 발송)
- 2026-12-09: 패치 버전 0.1.7 (107)을 올리고 사용자 본인에게 배포(릴리스 ID `1ad33g8p7lt38`, SHA-256 `4288d65b…862c`)

지금 빌드는 arm64-v8a만 넣었다. 2017년 이전의 32비트 전용 폰에는 설치되지 않는다.

## 끝난 기준

- 결과와 고친 것을 이 파일에 적었다. 안 되는 기능이 있으면 숨길지 고칠지 사용자와 정했다.

## 결정: 실기기 확인 없이 제출 (2026-12-08)

테스터에게서 연락이 오지 않아 실기기 확인을 건너뛰고 원스토어에 바로 올리기로 했다.
에뮬레이터 릴리스 통합 테스트(02)만 거친 상태다. 원스토어 검증이 사실상 첫 실기기 확인이 된다.
반려되면 검증 결과서 내용을 07에 적고, 실기기에서만 나는 문제인지 먼저 본다.
