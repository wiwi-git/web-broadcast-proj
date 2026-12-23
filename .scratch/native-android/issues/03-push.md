# 03 방송 시작 알림 (Android, FCM)

Status: ready-for-human (코드 끝. 서버에 Firebase 서비스 계정 키를 넣어야 실제로 보낼 수 있다)

팔로우한 채널이 방송을 시작하면 Android 폰에 알림이 온다. 누르면 그 방송이 열린다. iOS(APNs, `.scratch/native-ios/issues/10-push.md`)와 같은 기능이다.

## 흐름

```
앱: 로그인 + 알림 허용 → FirebaseMessaging.register() → onRegistered(설치 번호) → PUT /api/push/devices (platform ANDROID)
서버: BroadcastSync가 방송 시작을 봄 → PushService → 기기 종류에 따라 ApnsSender / FcmSender → FCM HTTP v1
앱: 뒤에 있거나 꺼져 있으면 시스템이, 보고 있으면 LivePushService가 알림을 띄움 → 누르면 MainActivity가 broadcastId로 시청 화면을 연다
```

## 정한 것

- **등록 토큰이 아니라 Firebase 설치 번호(FID)를 쓴다.** `getToken`과 메시지의 `token` 칸은 폐기 예정이고 `register()`와 `fid`가 새 방식이다(firebase-messaging 26.0.3). 22자쯤이라 DB의 `varchar(200)`을 그대로 쓴다. 대소문자를 가리므로 iOS 토큰처럼 소문자로 바꾸지 않는다.
- **로그인하고 알림을 허용했을 때만 번호를 만든다.** 자동 등록은 껐다(`firebase_messaging_auto_init_enabled=false`). Analytics는 넣지 않았다.
- **권한 창 전에 왜 쓰는지 알린다**(접근권한 고지). 처음 팔로우할 때 한 번만 묻고, "나중에"를 누르면 내 정보에서 켤 수 있다. Android 12까지는 권한 창이 없고 처음부터 허용이다.
- **서버는 Firebase 라이브러리 없이** HTTP로 보낸다(APNs와 같은 방식). 응답의 `UNREGISTERED`·`SENDER_ID_MISMATCH`일 때만 기기를 지운다. 404만 보고 지우면 프로젝트 이름을 잘못 적었을 때 모든 기기를 지우게 된다.
- **구글 Gradle 플러그인을 쓰지 않는다.** `app/build.gradle.kts`가 `google-services.json`을 직접 읽는다. 파일이 없으면 알림 기능이 숨은 앱이 되고 빌드는 된다. 단, `release.sh`는 멈춘다(`WITHOUT_PUSH=1`로 넘길 수 있다).
- Google Play 서비스가 없는 기기에서는 알림 설정과 문구를 숨긴다.
- `play-services-base`가 끌어오는 옛 `fragment` 1.0 때문에 린트가 막혀 1.8.9로 올렸다.
- 라이브 시청 화면에 PiP 버튼도 넣었다(iOS에 있고 Android에 없던 것).

## 사람이 할 일

1. ~~Firebase 프로젝트와 앱 만들기~~ 이미 있다. 테스터 배포(App Distribution)에 쓴 프로젝트 `duse-live`의 앱 `dev.duse.live.app`을 그대로 쓴다(`.scratch/android-store/issues/05`).
2. ~~`google-services.json` 넣기~~ 2026-12-22에 `android/app/`에 넣었다(git에는 올라가지 않는다). 다른 PC에서는 다시 받는다:
   `firebase apps:sdkconfig ANDROID 1:839503199129:android:ff976c6fea18f922547108 --project duse-live`
3. ~~디버그 앱 등록~~ 2026-12-22에 `dev.duse.live.app.debug`를 같은 프로젝트에 추가했다(App ID `1:839503199129:android:839a947caa9cbee8547108`). 2의 명령 하나로 두 앱 설정이 함께 온다.
4. 프로젝트 설정 → 서비스 계정 → 새 비공개 키 생성. 받은 JSON은 **비밀 키**다. 저장소에 두지 않는다.
5. 키를 VM에 넣고 배포한다. Mac의 이 워크트리 폴더에서:
   ```bash
   scp -i ~/.ssh/oci_duse <받은 키>.json ubuntu@161.33.218.209:/opt/web-broadcast/fcm-service-account.json
   ssh -i ~/.ssh/oci_duse ubuntu@161.33.218.209 'chmod 600 /opt/web-broadcast/fcm-service-account.json && echo FCM_SERVICE_ACCOUNT_FILE=/opt/web-broadcast/fcm-service-account.json >> /opt/web-broadcast/.env'
   ssh -i ~/.ssh/oci_duse ubuntu@161.33.218.209 'bash -s' < deploy/k3s/secrets.sh
   deploy/k3s/deploy.sh
   ```
   웹(개인정보처리방침)도 같은 날 올린다. README "OCI 운영 (K3s)"의 5번.
6. 개인정보처리방침이 바뀌었다(Google LLC 추가). 시행일(`web/src/legal.ts`)과 `UserService.TERMS_VERSION`을 2026-12-22로 두었다. **배포하는 날이 다르면 둘 다 그날로 고친다.**
7. 원스토어 0.2.0의 권한 고지에 알림(선택)을 더한다.

서버를 앱보다 먼저 배포한다. 옛 서버는 `ANDROID`를 모르므로 등록이 실패한다(앱은 다음에 켤 때 다시 한다).

## 확인한 것 (2026-12-22)

- 서버 테스트 143개 통과. FcmSender는 가짜 Google 서버로 서명, 접근 토큰 재사용, 응답별 처리를 본다.
- Android 단위 테스트(PushController 8개, 등록 요청 1개 추가) 통과. 린트 오류 0. R8 릴리스 빌드 됨.
- 에뮬레이터 API 36 + 로컬 서버 + 가짜 Google 서버. 서버가 보낸 메시지를 앱의 FCM 수신부에 그대로 넣었다:
  팔로우 → 안내 → 권한 창 → 서버 등록 → 방송 시작 → 알림 → 눌러서 그 방송 열기. 앱이 앞·뒤에 있을 때와 프로세스가 죽었을 때 모두.
  스위치를 끄면 등록이 지워지고 다시 켜면 돌아온다. 기기 설정에서 끄면 설정 열기 버튼이 보인다. 로그아웃하면 등록이 지워진다.
- R8 빌드에서도 알림이 뜨고 눌러서 앱이 열린다.
- PiP 버튼: 시험 영상을 재생하며 눌러 PiP로 들어가는 것.

## 확인하지 못한 것

- **진짜 FCM 발송**: Google을 거쳐 알림이 오는 것. 설치 번호를 받아 서버에 등록하는 것까지는 진짜 `duse-live`로 확인했다(디버그 앱, 에뮬레이터, 로그인 뒤 4초 안에 22자 번호).
- 실제 폰(절전 상태에서 늦지 않는지), Android 12 이하, Play 서비스가 없는 기기.

## 운영 배포 (2026-12-22)

- 사용자가 Firebase 키를 VM에 넣고(`secret/fcm`) `deploy.sh`로 서버를 배포했다. server 2개 정상.
- worker만 새 Pod가 `Insufficient cpu`로 대기하다 시간 초과. 변환 중인 영상이 없는 것을 보고 옛 Pod를 지워 끝냈다.
- 되풀이되지 않게 운영 worker의 배포 방식을 `Recreate`로 바꿨다(`k8s/overlays/oci/worker-fixed.yaml`). 운영 클러스터 dry-run에서 이 항목만 바뀌는 것을 확인했고, 다음 배포 때 적용된다.
- 웹도 같은 날 올렸다(사용자). 운영 웹에 시행일 12월 22일과 Google LLC·Firebase 문구가 있는 것을 확인했다.
- 폰 시험용 앱: `android/dist/DuseLive-0.2.0-push-test.apk` (디버그, 운영 서버, git에 없음). `./gradlew :app:assembleDebug -Pduse.server=https://live.duse.dev`로 만든다. 에뮬레이터에서 운영 방송 목록이 열린다.
