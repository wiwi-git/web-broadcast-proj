# 07 동영상 업로드

Status: ready-for-human
Blocked by: 02

- PhotosPicker로 영상을 고르고 POST /api/videos(multipart)로 올린다. 진행률을 보인다.
- 업로드 제한은 .scratch/upload-limits/spec.md를 따른다.

## Comments

### 2026-12-19 구현

- Domain: `VideoUpload`, `UploadRules`(mp4·mov·mkv·webm·avi, 500MB, 서버·웹·Dioxus 앱과 같은 문구), `VideoUploadRepository`.
  User별 총용량(2GB)과 디스크 여유(507)는 서버만 알아서 서버 문구를 그대로 보인다.
- Data: `RemoteVideoUploadRepository`가 multipart(title, description, file) 본문을 임시 파일로 쓴다. 영상은 1MB씩 옮겨
  500MB를 메모리에 올리지 않는다. `APIClient.upload`는 다른 요청처럼 쿠키·CSRF를 붙이고 403이면 토큰을 새로 받아 한 번 더 보낸다.
  `URLSessionTransport`는 `upload(for:fromFile:delegate:)`로 보내며 보낸 바이트를 진행률로 알린다.
- Controllers: `UploadController`. 고르기(임시 복사본, 다시 고르면 이전 복사본을 지운다) → 형식·크기·제목·설명 검사 →
  진행률(100%면 "파일 확인 중…") → 다 올리면 새 동영상 ID. 실패하면 서버 문구를 보이고 고른 파일은 남긴다.
- 화면: 동영상 탭 오른쪽 위 "업로드"(로그인했을 때만). 사진 보관함(PhotosPicker, 원본 그대로)이나 파일 앱에서 고른다.
  다 올리면 업로드 화면을 새 동영상 상세로 바꾸고(변환이 끝날 때까지 상세가 기다린다, 04) 목록을 다시 읽는다.
  보내는 동안 화면이 꺼지지 않는다.

### 확인

- `swift test`: 86개 통과. multipart 본문 모양·CSRF 헤더·진행률·413 문구(Data), 형식·크기 규칙, 업로드 흐름·임시 파일 정리(Controllers).
- Release 빌드(iPhone Duo 시뮬레이터) 경고 없음. 로그인 전에는 동영상 탭에 업로드 버튼이 없는 것을 확인했다.

### 아직 확인하지 못한 것 (ready-for-human)

- 로그인한 상태의 실제 업로드(사진 보관함 영상, 파일 앱 영상, 진행률, 상세로 넘어가 변환 대기). 시뮬레이터에 글자를 넣을 수 없어 03부터 같은 이유다.
  실제 운영 서버에 영상이 올라가므로 올린 뒤 지운다.
- 보내는 중 앱을 백그라운드로 보내면 업로드가 끊길 수 있다(백그라운드 URLSession은 쓰지 않았다). 큰 파일에서 문제가 되면 새 이슈로.
