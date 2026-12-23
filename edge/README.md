# 보조 서버 (Render · Koyeb)

시청자가 많을 때 시청 화면이 3초마다 부르는 공개 GET 세 개(방송 상태·댓글·후원)를 OCI 대신 받는 nginx 캐시다.
같은 주소를 원본(live.duse.dev)에 2초에 한 번만 묻는다. 영상·쓰기·로그인은 받지 않는다.
설계와 이유: [.scratch/scaling/render-koyeb.md](../.scratch/scaling/render-koyeb.md)

```mermaid
flowchart LR
  C((시청자)) -->|edge-config| V[OCI live.duse.dev]
  C -->|공개 GET 세 개| R[Render 싱가포르]
  C -->|공개 GET 세 개| K[Koyeb]
  R -->|2초에 한 번| V
  K -->|2초에 한 번| V
  W[VM edge-wake 1분] -.송출 많으면 /healthz 핑.-> R
  W -.핑.-> K
```

| 부분 | 파일 | 하는 일 |
| --- | --- | --- |
| 보조 서버 | `edge/Dockerfile`, `default.conf.template` | 세 경로만 받고 쿠키·인증·Origin을 지워 원본에 묻는다. 2초 캐시, 동시 요청은 원본에 한 번, 원본이 멈추면 지난 응답 |
| 깨우기 | `deploy/edge-wake.sh` (+ `.service`, `.timer`) | 1분마다 VM 송출을 보고 기준(기본 100 Mbit/s ≈ 38명)을 넘으면 핑. 200으로 답한 서버만 `/var/lib/edge-wake/edge-config.json`에 쓴다. 켠 뒤 20분 유지 |
| 목록 | `deploy/Caddyfile`의 `/api/edge-config` | 위 파일을 그대로 준다 |
| 시청 화면 | `web/src/edge.ts` | 처음 정한 주사위로 `share` 비율만 보조 서버를 쓴다. 실패·1.5초 넘음 → 바로 OCI, 그 서버는 1분 뺀다. 로그인 시청자의 방송 상태와 댓글은 늘 OCI |
| 지표 | Grafana "보조 서버" 줄 | 송출 대비 기준, 응답한 서버 수, 핑 시간, OCI가 받은 공개 조회 양 |

## 확인 (로컬)

```bash
edge/test/run.sh
```

```bash
node edge/test/client.mts
```

`run.sh`는 가짜 원본에 붙여 허용 경로·캐시·쿠키 제거·CORS·gzip·동시 요청 묶기를 본다. `client.mts`는 시청 화면의 서버 고르기와 OCI로 돌아가기를 본다.

## 운영에 올리기

순서대로 하면 각 단계가 앞 단계 없이도 안전하다(보조 서버 주소가 없으면 edge-config는 늘 꺼짐이라 시청 화면은 지금과 같다).

### 1. VM: 깨우기와 edge-config (보조 서버 없이 먼저)

```bash
deploy/edge-wake-install.sh
```

`https://live.duse.dev/api/edge-config`가 `{"active":false,...,"reason":"no-edges"}`를 돌려주면 된다.

### 2. 웹 빌드 올리기

README의 "웹 빌드 올리기"와 같다. 보조 서버가 꺼져 있는 동안 시청 화면은 1분에 한 번 `/api/edge-config`만 더 부른다.

### 3. Render (사용자가 가입)

1. https://render.com 에 GitHub로 가입한다(무료, 카드 없음).
2. New → Blueprint → 이 저장소 → `render.yaml`을 그대로 적용한다. 서비스 이름 `duse-edge`, 싱가포르, Free.
3. 배포가 끝나면 주소(예: `https://duse-edge.onrender.com`)의 `/healthz`가 `{"status":"ok","edge":"render"}`인지 본다.

### 4. Koyeb (사용자가 가입, 카드를 요구하면 건너뛴다)

1. https://www.koyeb.com 에 GitHub로 가입한다.
2. Create Web Service → GitHub → 이 저장소.
   - Builder: Dockerfile, Work directory `edge` (Dockerfile은 그 안의 `Dockerfile`)
   - Instance: Free, Region: Frankfurt 또는 Washington
   - Environment variables: `PORT=8000`, `EDGE_NAME=koyeb`
   - Exposed port: 8000 (HTTP), Health check: HTTP `/healthz`
3. 주소(예: `https://duse-edge-<이름>.koyeb.app`)의 `/healthz`를 본다.

### 5. VM에 보조 서버 주소 넣기

```bash
EDGE_URLS="https://duse-edge.onrender.com https://duse-edge-<이름>.koyeb.app" deploy/edge-wake-install.sh
```

평소(송출이 기준 아래)에는 `active:false`로 남는다. 바로 확인하려면 VM의 `/etc/default/edge-wake`에서 `FORCE=1`로 두고 1~2분 뒤 edge-config에 서버가 들어오는지 본다. 확인 뒤 `FORCE=0`.

```bash
ssh -i ~/.ssh/oci_duse ubuntu@161.33.218.209 'sudo sed -i "s/^FORCE=.*/FORCE=1/" /etc/default/edge-wake'
```

```bash
ssh -i ~/.ssh/oci_duse ubuntu@161.33.218.209 'sudo sed -i "s/^FORCE=.*/FORCE=0/" /etc/default/edge-wake'
```

### 6. 측정

```bash
EDGE=1 STEPS=30,45,60,75 load-test/oci-viewers.sh
```

`EDGE=1`이면 k6 시청자가 비로그인으로 edge-config를 따라 방송·댓글·후원을 받는다(댓글 쓰기는 OCI). 측정 동안은 `FORCE=1`로 둔다.

## 되돌리기

- 보조 서버만 끄기: VM의 `/etc/default/edge-wake`에서 `EDGE_URLS=""` → 다음 1분부터 edge-config가 꺼지고 시청 화면은 OCI만 쓴다.
- 깨우기 자체를 멈추기: `sudo systemctl disable --now edge-wake.timer`. edge-config 파일이 5분 넘게 묵으면 시청 화면이 믿지 않으므로 OCI만 쓴다.

## 한계

- 무료 송출: 응답은 gzip이라 시청자 1명이 시간당 수 MB 정도다(댓글 100개 기준). Render 무료 송출 한도는 문서마다 달라서 측정 뒤 Grafana와 Render 대시보드로 확인한다.
- 효과: OCI CPU의 큰 몫은 영상 전송(Caddy·MediaMTX)이라 그대로다. 줄어드는 것은 Spring과 Caddy의 API 몫이다.
- 잠든 서버를 깨우는 데 Render는 최대 1분, 그동안은 OCI가 받는다.
