# 07. 원스토어 검증 요청과 결과

Status: approved (2026-12-11 등록 완료, 0.1.9)
Blocked by: 04, 05, 06

## 할 일

- 서명된 릴리스 파일을 올리고 검증을 요청한다(영업일 최대 5일). 올릴 파일: `app/dist/DuseLive-0.1.6.apk` (04에서 **APK**를 권함. AAB로 올리면 APK로 되돌릴 수 없다)
- 심사 기간에는 운영 서버와 데모 방송을 켜 둔다(MS Store 때처럼, live-on).
- 반려되면 검증 결과서 내용과 고친 것을 이 파일에 적는다.
- 공개되면 다운로드 페이지(`deploy/download/index.html`)에 Android 카드와 원스토어 링크를 넣는다.
- 심사가 끝나면 데모 방송과 서버를 다시 끈다(live-off).

## 준비해 둔 것 (2026-12-08)

- 올릴 파일 만드는 법: 04의 업로드 키를 만든 뒤 `app/scripts/android.sh release` → `app/dist/DuseLive-0.1.6.apk`
- 붙여 넣을 글(설명, 검증 시 참고사항): 06
- 제출 직전 순서: `live-on` → 데모 방송 켜기(store-submission 22) → 06의 "제출 전에 확인할 것" → 검증 요청
- 다운로드 페이지에 넣을 Android 카드는 원스토어 링크(공개 뒤에 나옴)가 있어야 만들 수 있어 손대지 않았다

## 다음

- Google Play: 같은 키와 빌드로 비공개 테스트(테스터 12명, 14일)를 시작한다. 새 기능 폴더로 따로 연다.

## 영상 메모

- MS Store(Microsoft가 서명)와 원스토어(내 키로 서명)의 차이, 키를 잃으면 업데이트가 막힌다는 점.
- 갤럭시 스토어를 건너뛴 이유(개인은 무료 앱도 사업자 검증이 필요).

## 진행 (2026-12-08)

- 05 실기기 확인은 건너뛰었다(05의 "결정" 참고). 이 파일의 Blocked by에서 05는 사실상 풀림.
- ONEconsole(https://dev.onestore.net/dev)을 열었다. 다음은 사용자 로그인 또는 가입(06).
- 신규 바이너리: 바이너리 유형 **APK**, 서명키 **앱 서명 사용 안함**(내 업로드 키로 서명한 APK를 그대로 배포, 04의 결정). 화면 안내: 멀티바이너리는 글로벌 판매 불가.
- 올릴 파일 확인: `app/dist/DuseLive-0.1.6.apk` SHA-256 `c905d20d…`, 패키지 `dev.duse.live.app`, versionCode 106, targetSdk 36, 라벨 Duse Live.
- APK 업로드 끝(사용자, 18:31). 콘솔 분석: 0.1.6/106, 12.23MB, OS Min 7.0~Max 17.0, 권한 4개, 하드웨어 기능 3개, arm64-v8a, ALC 미적용, 지원 단말 "전체 단말 지원".
- **Android 개발자 인증: 미인증.** 업로드할 때 안내 창: "개발자 미인증 상태인 경우 2027년부터 Android 기기에서 설치가 제한됩니다. 등록 대상이라면 Google에서 개발자 인증을 완료해 주세요." 검증 요청은 막지 않는다. 공개 뒤 따로 처리할 일로 남긴다.
- 배포 국가: **대한민국만** (앱이 한국어뿐). 저장 확인.
- 검증정보 화면: 배포 옵션(필수), 검증 시 참고사항(**300자 제한**), 첨부파일. 06의 긴 참고사항이 안 들어가서 253자로 줄여 넣었다. 비밀번호는 끝에 사용자가 직접 붙인다.

## 검증 요청 직전 (2026-12-08 18:35 KST)

- 운영은 이미 켜져 있었다(server 2, postgres·mediamtx·worker 1).
- 데모 방송: admin 계정으로 PENDING 방송 `705c4006-7e17-48db-b873-ce270d03eb4d` "Demo Live - 8"을 넣고(Stream Key는 새로 만들어 해시만 저장), MediaMTX 파드에서 `ffmpeg -nostats -loglevel warning -re -stream_loop -1 -i /tmp/demo-live-loop.mp4 -c copy -f rtsp …`로 반복 송출. 09:35:37 UTC에 LIVE.
- 확인: `/api/broadcasts` live 목록에 "Demo Live - 8", HLS 재생 목록 200.
- 끄기(심사 끝난 뒤): `ssh duse "kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f demo-live-loop"`
- 검증정보: 배포 옵션 "직접 적용"(사용자가 고름), 참고사항 끝에 비밀번호(사용자가 입력).
- 내장 브라우저가 확인 창을 자동 취소해서 "검증요청" 버튼이 안 눌린다. 마지막 제출은 사용자가 한다.

## 검증 요청 완료 (2026-12-08 18:39:54 KST)

- 사용자가 "검증요청"을 눌렀다. 확인 창은 내가 "예"로 답하게만 풀어 두었다. 확인 창 문구: "검증 과정에서 원스토어 검증팀이 실제 결제를 진행할 수 있으며 … 자체적으로 취소 처리합니다." (우리 앱은 결제가 없다)
- 결과 알림: "검증요청이 완료 되었습니다." 검증 히스토리에 요청일 2026-12-08 18:39:54가 생겼다.
- 배포 옵션: 직접 적용. 승인되어도 자동 공개되지 않는다. "배포관리"에서 직접 적용해야 공개된다.
- 기다리는 동안(영업일 최대 5일): 운영과 데모 방송 "Demo Live - 8"을 켜 둔다.
- 끝나면: 승인 → 적용하기 → 다운로드 페이지에 Android 카드·원스토어 링크 → 데모 방송 끄기(live-off 여부는 사용자에게 묻는다). 반려 → 검증 결과서 내용을 여기에 적는다.

## Android 개발자 인증 (Google) 정리 (2026-12-08 조사)

- 원스토어 FAQ: 업로드 때 뜨는 "Android 개발자 인증 대상 여부 확인" 창은 APK에 `assets/adi-registration.properties`가 없으면 뜨는 **정보성 안내**다. 등록·검수·출시에 영향이 없고 반려 사유도 아니다. 원스토어는 Google 인증 여부를 조회하지 못하고 이 파일만 본다.
- Google 일정: 2026-09-30 브라질·싱가포르·인도네시아·태국에서 시작, **2027년에 전 세계로 확대** 예정. 인증된 Android 기기(Android 8 이상)에서 인증 안 된 개발자의 앱 설치를 막는다(스토어 설치 포함, 고급 사용자용 우회 흐름 있음).
- 할 일(공개 뒤, 2027년 전): Android Developer Console 또는 Play Console에서 개발자 인증 → 패키지 `dev.duse.live.app` 등록 → 받은 스니펫을 `assets/adi-registration.properties`로 넣어 다시 빌드·업데이트. 우리는 원스토어 앱 서명이 아니라 **내 키로 서명**해서 서명 키 소유 확인이 쉽다.
- Google Play에 낼 때 Play Console로 하면 인증이 같이 처리된다(Play 앱은 자동 등록). 수수료·신분증 조건은 Google 가이드에서 확인한다(조사 안 함).
- 출처: https://onestore-dev.gitbook.io/dev/help/faq/apps/developer-verification , https://developer.android.com/developer-verification
- 등록비 확인(2026-12-08, Google FAQ): 공개 배포용 **Full Distribution 계정(Android Developer Console)은 $25**, 신분증 인증 필요("Play의 $25 등록비와 비슷"). 무료는 **Limited Distribution 계정**뿐이고 지정한 기기 최대 50대(테스트·개인용), 신분증 없음 → 스토어 공개 배포에는 못 쓴다. Play Console 계정이 있으면 그걸로 Play 밖 앱도 인증할 수 있다(따로 ADC 안 만듦). 그래서 Google Play에도 낼 거면 Play Console 등록비 $25 한 번으로 둘 다 처리된다. 출처: https://developer.android.com/developer-verification/guides/faq

## 운영 웹 배포 (2026-12-08)

- PR #22(android-store)를 main에 스쿼시 머지(`bc7c984`). 운영에 반영할 것은 웹 채팅 안내 문구(`LiveComments.tsx`, `index.css`)뿐이었다. 서버 코드는 바뀌지 않았다.
- README "웹 빌드 올리기" 절차: `(cd web && npm run build)` → `rsync -az --delete … web/dist/ ubuntu@161.33.218.209:/var/www/live.duse.dev/`. 빌드 파일 `index-ByYyPhVE.js`.
- 서버 이미지 배포(`deploy/k3s/deploy.sh`)와 MediaMTX 재시작은 하지 않았다. 그래서 심사용 데모 방송 "Demo Live - 8"은 끊기지 않았다.
- 확인: 운영 시청 화면(Demo Live - 8)의 댓글 칸 맨 위에 채팅 안내 문구가 나오고 방송이 재생된다.

## 반려 (2026-12-09 15:09 KST)

검증 결과서 내용:

- 상품명 Duse Live, AID `OA01014651`, Mobile APK Only, 결과 **반려**.
- 현상(앱 동작 오류): 권한을 허용했는데도 "카메라와 마이크 권한을 허용해 주세요." 메시지가 나오고 방송을 못 한다.
- 경로: 앱 실행 > 방송하기. 조치: 오류를 고친 뒤 다시 검증 요청.
- 스크린샷 2장(원스토어 콘솔에 로그인해야 열린다): 방송하기 화면 미리보기에 빨간 글씨로 그 문구, 카메라 화면은 회색.

원인:

- 이 문구는 `app/assets/broadcaster.js`의 `cameraErrorMessage()`가 `getUserMedia`의 `NotAllowedError`에 보여 주는 것이다. 웹뷰가 카메라·마이크 요청을 거부한 것이다.
- dx(wry)가 만드는 `RustWebChromeClient.onPermissionRequest`는 웹뷰가 마이크를 열면 `RECORD_AUDIO`와 함께 `MODIFY_AUDIO_SETTINGS`도 Android에 요청한다. 결과 중 하나라도 false면 `request.deny()`로 웹뷰 요청 전체를 거부한다.
- 우리 매니페스트에는 Dioxus.toml `[permissions]`에서 나온 `CAMERA`, `RECORD_AUDIO`만 있고 `MODIFY_AUDIO_SETTINGS`가 없다. 매니페스트에 없는 권한은 요청하면 늘 거부로 돌아온다. 그래서 카메라·마이크를 허용해도 방송하기에서 항상 거부됐다.
- 실기기 테스트를 건너뛴 탓에(issues/05) 제출 전에 못 잡았다.

고친 것:

- `app/scripts/android.sh`가 dx build 뒤 매니페스트에 `<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />`를 넣는다. 설치 때 자동으로 주어지는 일반 권한이라 사용자에게 묻는 창은 늘지 않는다.

확인 (에뮬레이터 Duse_API_36, 2026-12-09):

- 로그인하지 않고도 같은 경로를 확인하려고, WebView DevTools(adb forward)로 앱 웹뷰에서 `getUserMedia({video:true, audio:true})`를 직접 불렀다. `pm grant`로 카메라·마이크를 먼저 허용했다(심사 때와 같은 상태).
- 제출했던 APK(SHA-256 `c905d20d…`): `NotAllowedError Permission denied` → 반려를 재현했다.
- 고친 디버그 빌드, 다시 서명한 릴리스 APK 둘 다: `OK tracks=audio:live,video:live`.
- 새 릴리스 `app/dist/DuseLive-0.1.6.apk`: SHA-256 `52da5c8c8704e5e3343f7434d381b3b38613d0673b9af547fb34e719a08a8a02`. 권한은 INTERNET, CAMERA, RECORD_AUDIO, MODIFY_AUDIO_SETTINGS. versionCode는 106 그대로다(반려된 요청의 바이너리 교체라 버전을 올리지 않았다. 원스토어가 더 큰 값을 요구하면 Cargo.toml 버전을 올린다).
- 로그인한 상태로 방송하기 화면의 카메라 미리보기와 실제 송출은 아직 확인하지 않았다(비밀번호는 사용자 몫).

버전 올림 (2026-12-09, 사용자 결정): 버그 수정이라 패치 버전을 올려 **0.1.7 (versionCode 107)**로 다시 빌드했다. `app/dist/DuseLive-0.1.7.apk` SHA-256 `4288d65ba0752554c7970621991d5dd2cb73dd7205f2c21690216cda2038862c`, 서명 `CN=Duse Live`, 에뮬레이터 getUserMedia `OK`. Cargo.toml 버전은 Windows·macOS와 같이 쓰므로 그쪽 다음 빌드도 0.1.7이 된다. Firebase에는 아직 0.1.6(수정판)만 있다.

다음: ONEconsole에서 바이너리를 `DuseLive-0.1.7.apk`로 바꾸고 다시 검증 요청(마지막 클릭은 사용자). 검증 메모에 "마이크 권한 처리 오류 수정"을 적는다.

## 재검증 준비 (2026-12-09 밤)

- 23:29 KST: 심사용 반복 송출을 다시 켰다. admin 계정 PENDING 방송 `e0f66424-fa3e-4505-8a26-d1a7134c456e`(Stream Key는 새로 만들어 해시만 저장) → MediaMTX 파드에서 `ffmpeg -nostats -loglevel warning -re -stream_loop -1 -i /tmp/demo-live-loop.mp4 -c copy -f rtsp …`. LIVE, HLS 200.
- 처음에 제목을 "Demo Live - 9"로 넣었다가 사용자가 지적해서 **"Duse Live 24시간 소개 방송"**으로 바꿨다(DB title 수정). iOS 심사 준비(`.scratch/ios-store/app-store-requirements.md`)에서 "데모"가 들어간 제목을 쓰지 않기로 정했다. 운영자 닉네임 `admin`은 그대로다.
- 사용자가 재검증을 잠시 멈추고, 새 테스터 의견(로그아웃·다시 로그인)을 먼저 고쳐 **0.1.8 (108)**로 올리기로 했다(issues/08). 원스토어에는 `app/dist/DuseLive-0.1.8.apk`를 올린다. SHA-256 `bcc15fe74030d8335427479f0f71534d7bffc579b4675c185f756af04c01dc76`. Firebase 릴리스 `1jadk0m47efa8`, 사용자 본인에게 배포.

## 재검증 요청 완료 (2026-12-10 00:09:02 KST, 0.1.9)

- 바이너리: 사용자가 처음에 0.1.8을 "새로운 바이너리 추가"로 올려 0.1.6(전체 단말)과 0.1.8(특정 단말만)이 함께 있었다. 이대로면 심사 폰에 0.1.6이 깔린다. 0.1.8을 "파일 삭제"하고, 사용자가 "기존 바이너리를 업데이트 → 파일찾기"로 0.1.9를 올렸다. 결과: 0.1.9 (109) 하나, 전체 단말 지원, 권한 5개, arm64-v8a, 개발자 인증 미인증(정보성).
- 0.1.9에 든 것: 마이크 권한(MODIFY_AUDIO_SETTINGS, 반려 사유), 로그아웃 뒤 로그인 화면·재로그인 403, 방송 미리보기 음소거(issues/08).
- 배포 옵션: 직접 적용. 참고사항(211자 + 사용자가 비밀번호): 반려 사유 수정 내용, 시청은 로그인 없이·소개 방송 상시 송출, 방송하기 순서, 테스트 계정 `demo@duse.dev`.
- 소개 방송 "Duse Live 24시간 소개 방송" LIVE, HLS 200. 운영 서버 켜 둠.
- 확인 창은 내가 "예"로 답하게만 풀어 두고 사용자가 "검증요청"을 눌렀다. 검증 히스토리에 요청일 2026-12-10 00:09:02 생김(이전: 12-08 요청 → 12-09 반려).
- 기다리는 동안: 운영과 소개 방송을 켜 둔다. 승인 → 배포관리에서 적용 → 다운로드 페이지 Android 카드 → 소개 방송 끄기. 반려 → 결과서를 여기에 적는다.

## 승인·등록 완료 (2026-12-11)

- 사용자가 심사가 끝나고 등록 완료됐다고 알려 줬다. 0.1.9 (109).
- 2026-12-11 11:35 KST: 사용자 요청으로 소개 방송을 껐다. 이번 반복 송출 파일 이름은 `shorts-live-loop.mp4`였다. 그래서 `pkill -f demo-live-loop`로는 안 잡혔고, `ssh duse "kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f shorts-live-loop"`로 껐다. 방송 `097c6d14-c243-4e90-809d-b8b69138f05a`는 ENDED(02:35:06 UTC), live 목록 0개.
- 남은 일: 다운로드 페이지 Android 카드, live-off 여부(사용자에게 묻기), issues/08 할 일, android-mic-permission 브랜치 PR 머지.
