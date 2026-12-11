# 28. 금칙어 필터 (App Store 1.2 "콘텐츠 필터링")

Status: resolved (2026-12-09, 브랜치 `profanity-filter`, 운영 배포 전)

iOS App Store 체크표 U1 항목이다. 1.2는 UGC 앱에 "부적절한 콘텐츠가 올라오지 않게 거르는 방법"을 요구한다. 지금까지는 신고·운영자 조치·차단(26)만 있었다.

## 바꾼 것 (서버만)

- `moderation/Profanity`: 금칙어가 들어 있는지 본다. 목록은 `resources/moderation/profanity.txt`(욕설, 성적 표현, 비하 표현, 영어 포함)와 `profanity-allow.txt`(금칙어를 품은 평범한 낱말: 시발점, Dickens 등)에 있다. 코드를 고치지 않고 목록만 늘릴 수 있다.
- 비교 방식:
  - 소문자로 바꾸고 전각 글자를 반각으로 바꾼다(NFKC).
  - 낱말 안의 기호를 지운다("시.발").
  - 한 글자씩 띄운 것은 이어 붙인다("시 발").
  - **모든 낱말을 이어 붙이지는 않는다.** 처음에 그렇게 했다가 "오후 3시 발표"가 "시발"로 걸리는 것을 보고 낱말 단위로 바꿨다.
- 너무 짧고 흔한 조합(새끼, 년, 놈, 보지·자지)은 넣지 않았다. "새끼 고양이", "보지 않았다"처럼 평범한 글이 많이 걸린다.
- 적용한 입력과, 걸렸을 때 400으로 돌려주는 문구:
  - 댓글(새 댓글, 수정), 방송 제목, 동영상 제목과 설명, 후원 메시지: "사용할 수 없는 표현이 들어 있습니다."
  - 닉네임(가입): "닉네임에 …"
  - 채널 이름: "채널 이름에 …"
  - 어떤 낱말이 걸렸는지는 알려 주지 않는다.
- 웹·앱은 고치지 않았다. 서버의 오류 문구(`detail`)를 이미 그대로 보여 준다.
- 이미 올라온 콘텐츠는 다시 검사하지 않는다(신고·운영자 조치가 맡는다).

## 테스트

- `ProfanityTest` 2개: 걸러야 할 것(띄어 쓰기·기호·자음·영어 대문자·전각)과 거르면 안 되는 것(3시 발표, 시발점, Dickens, 새끼 고양이)
- `ProfanityFilterTest` 3개: 댓글, 방송 제목, 닉네임, 채널 이름이 실제 API에서 400과 문구를 돌려받는지
- 서버 전체 109개 통과

## 심사 메모(영어)에 쓸 말

"User-generated text (comments, titles, nicknames) is filtered against a profanity list on the server. Users can also report content and block users, and reports are reviewed by the operator."

## 영상 메모

- 가장 단순한 "공백 지우고 찾기"가 왜 안 되는지: "3시 발표" 오탐 사례.
