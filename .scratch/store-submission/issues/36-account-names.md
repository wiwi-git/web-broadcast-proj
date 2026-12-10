# 36. 화면에 보이는 계정 이름에서 admin·demo 빼기

Status: resolved (2026-12-10, 운영 DB 직접 수정, 코드 변경 없음)

## 왜

- App Store 가이드라인 2.1(a): 임시·테스트 콘텐츠를 지운 최종판이어야 한다.
- 라이브·동영상 카드에 `@admin`이 보였다.
- 심사자가 심사 계정으로 댓글을 쓰면 `demo`가 보였다.
- 체크표 `.scratch/ios-store/app-store-requirements.md`의 C1 "데모·테스트 반려 대응".

## 바꾼 것 (운영 `app_user`)

| 전 닉네임 | 새 닉네임 | 채널 이름 |
|---|---|---|
| admin | duselive | DuseLive 공식 (그대로) |
| demo | duse_viewer | duse_viewer |
| demo2 | duse_viewer2 | duse_viewer2 |

- 로그인 이메일과 비밀번호는 그대로다. 심사 정보에 적는 로그인 정보도 바뀌지 않는다.
- 닉네임은 채널 주소이기도 하다(`@닉네임`). 옛 주소 `/api/channels/admin`, `/api/channels/demo`는 이제 404다.
- 닉네임 규칙은 2~20자, 금칙어 아님, 중복 아님뿐이다(`UserService.signUp`). 세 이름 모두 맞는다.
- `스토`, `마마마` 계정은 건드리지 않았다.

## 확인

- `/api/broadcasts`: "Duse Live 24시간 소개 방송 / @duselive / DuseLive 공식"
- `/api/videos`: 3개 모두 `@duselive`
- `/api/channels/duselive`, `/api/channels/duse_viewer`가 200을 준다. `admin`, `demo`는 404를 준다.
- 이미 로그인해 둔 세션은 다시 로그인할 때까지 메뉴에 옛 닉네임이 보일 수 있다.

## 영상 메모

- 심사자가 보는 것은 코드가 아니라 운영 데이터다. 데모 계정을 쓰는 것은 괜찮지만, 화면에 "demo"라는 글자가 보이면 안 된다.
