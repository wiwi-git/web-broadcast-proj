# Render·Koyeb 보조 서버 (범위를 줄인 작업)

2026-12-18 결정: 넓은 설계(plan.md) 중 **Render와 Koyeb만** 붙인다. Workers·R2·Pages·GitHub Actions는 하지 않는다.
처음 아이디어(12-17): 사람이 많아지면 Render에 핑을 보내 깨우고, 일부 시청자는 그쪽을 쓴다.

## 무엇을 맡기나

시청 화면이 3초마다 부르는 **공개 GET 세 개만**. 영상은 맡기지 않는다(무료 송출이 수 GB라 영상 몇 분이면 끝난다).

| 요청 | 공개인가 | 보조 서버로 |
| --- | --- | --- |
| `GET /api/channels/{닉네임}/live` | 공개. 단 방송자 본인은 스트림 키가 든 응답을, 차단한 회원은 방송 없는 응답을 받는다 | 비로그인 응답만 캐시. **로그인 시청자는 OCI 고정** (12-23: 시청 주소가 `/live/@닉네임`으로 바뀌어 `GET /api/broadcasts/{id}`에서 옮김) |
| `GET /api/broadcasts/{id}/comments` | 공개. 단 로그인 시청자는 자기가 차단한 사람 댓글이 빠진다 | 비로그인 응답만 캐시. 차단 목록이 있는 로그인 시청자는 OCI 고정 (또는 화면에서 걸러 내기) |
| `GET /api/broadcasts/{id}/donations` | 공개, 사용자와 무관 | 그대로 캐시 |

쓰기(댓글 쓰기·로그인·후원)는 전부 OCI.

## 구조

```mermaid
flowchart LR
  C((시청자)) -->|edge-config 받기| V[OCI live.duse.dev]
  C -->|공개 GET 세 개| E1[Render 캐시]
  C -->|공개 GET 세 개| E2[Koyeb 캐시]
  E1 -->|2초에 한 번만| V
  E2 -->|2초에 한 번만| V
  K[VM edge-wake 1분] -.송출 많으면 핑.-> E1
  K -.핑.-> E2
  C -->|영상·쓰기| V
```

- **보조 서버 = 같은 이미지 하나.** nginx `proxy_cache` 2초, 위 세 경로만 허용, 쿠키·Authorization 헤더 제거, CORS는 `https://live.duse.dev`만, `/healthz`. 코드 없이 설정 파일만이라 512MB에도 넉넉하다.
- **깨우기는 VM에서 (만들면서 바꿈).** 처음엔 k3s CronJob + Spring API로 하려 했지만, Prometheus가 VM의 127.0.0.1에만 열려 Pod에서 닿지 않고 server Pod가 2~3개라 상태가 갈린다. 그래서 단계별 송출 제한과 같은 방식으로 systemd 타이머(`deploy/edge-wake.sh`)가 1분마다 VM 송출(시청자 1명 ≈ 2.6 Mbit/s)을 보고, 기준(100 Mbit/s ≈ 38명) 이상이면 `/healthz` 핑. 깨는 데 Render 최대 1분이라 기준을 한계(약 115명)보다 한참 낮게 둔다. 켠 뒤 20분 유지, 그 뒤 핑을 멈추면 알아서 잠든다(Render 15분, Koyeb 1시간).
- **edge-config.** 같은 스크립트가 핑에 200으로 답한 서버만 `/var/lib/edge-wake/edge-config.json`에 쓰고, Caddy가 `/api/edge-config`로 그대로 준다. Spring·DB는 바꾸지 않았다.
- **시청 화면이 고른다.** 로그인 시청자의 방송 상태와 댓글은 OCI(차단 목록을 화면에서 걸러 내는 안은 하지 않음). 아니면 비율대로 하나를 골라 폴링하고, 실패나 1.5초 넘으면 바로 OCI로 돌아가 그 서버를 잠깐 뺀다.

## 효과를 정직하게

- 75명 측정에서 CPU는 Caddy 27%, MediaMTX 14%, Java 9%. Caddy 몫 대부분과 MediaMTX는 **영상**이라 보조 서버로 안 줄어든다.
- 줄어드는 것: Java(API) 몫 대부분과 Caddy의 API 몫. 시청자 한계는 약 115명에서 **조금**(대략 10~20%) 늘어날 것으로 본다. 정확한 값은 재서 확인한다.
- 그래서 이 작업의 가치는 숫자보다 **패턴**: 잠드는 무료 서버를 수요에 맞춰 깨우고, 실패하면 원본으로 돌아가는 구조를 지표로 보여 주기.

## 사용자가 할 일

- Render 가입(GitHub 로그인), Koyeb 가입. 카드를 요구하면 그 서비스는 빼고 Render만으로 간다.
- 두 곳에서 이 저장소의 `edge/` Dockerfile로 서비스 만들기(안내는 따로 준비).

## 측정 (전/후)

같은 조건(집 Mac, 시청자 30·45·60·75명)으로 `load-test/oci-viewers.sh`를 돌려:
- OCI 쪽: API 초당 요청, Java·Caddy CPU, 전체 CPU.
- 보조 서버: 깨는 시간(핑 → 첫 200), 응답 시간 p95(미국·EU 왕복 포함), 나눠 받은 비율, 원본으로 돌아간 횟수.
- 무료 한도: 측정 한 번에 쓴 보조 서버 송출량 → 한 달에 몇 시간 버티나.

## 이슈

1. [x] `edge/` nginx 캐시 이미지 + 로컬 확인 (`edge/test/run.sh` 25개 통과, 실제 원본 TLS 확인)
2. [ ] Render·Koyeb에 배포 (사용자 가입 후, `render.yaml`, `edge/README.md`)
3. [x] 깨우기(`deploy/edge-wake.sh`) + Caddy `/api/edge-config` (컨테이너에서 7가지 상태 확인)
4. [x] 시청 화면 `web/src/edge.ts` (`edge/test/client.mts` 12개 통과)
5. [x] k6 `EDGE=1`, Grafana "보조 서버" 줄 / [ ] 운영 배포 뒤 전/후 측정, README에 기록

확인 필요: Render 무료 송출 한도, Koyeb 가입 시 카드 요구, 두 서비스 리전(미국·EU → 한국 왕복 약 150~250ms라 3초 폴링에는 괜찮다).
