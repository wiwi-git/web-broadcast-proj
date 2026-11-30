# 사실 확인 — OCI 단일 서버 오토스케일 영상

대본([script.md](script.md))과 화면 글자([tools/build_composition.py](tools/build_composition.py))의 수치와 주장을 원본과 맞춰 본 기록이다. 확인일은 2026-11-24이다. 독립 검토 세션의 지적(HPA 결정 시각, 비교의 공정성, 자막 표기)을 반영해 다시 만들었다. 시작할 때 서비스가 꺼져 502를 내던 일은 사용자 요청으로 영상에서 뺐다. 그 뒤 옮긴 과정을 줄이고 오토스케일 장면(7, 11, 12)을 더했다.

## 저장소 기록과 맞춘 값

| 영상의 값 | 원본 | 결과 |
| --- | --- | --- |
| 상태 확인 5,796 / 5,796 | `load-test/results/oci-k6.txt`: `{ kind:state } 100.00% 5796 out of 5796` | 일치 |
| 실패 0 / 13,528 | `oci-k6.txt`: `http_req_failed 0.00% 0 out of 13528` | 일치 |
| 중앙값 101ms, 95% 지점 1.09s | `oci-k6.txt`: `med=101.03ms`, `p(95)=1.09s` | 일치 |
| k6가 받은 데이터 8.9MB (≈ 서버 송신) | `oci-k6.txt`: `data_received 8.9 MB` (k6가 받은 양, TLS 포함) | 일치 |
| 부하 조건: 30초 증가, 3분 유지, 20초 감소, 20명 | `load-test/load.js`의 stages와 `VUS=20 HOLD=3m` 실행 | 일치 |
| 부하 전 2개, 4% | `oci-hpa-watch.txt` 04:00:43 `cpu: 4%/60%`, REPLICAS 2 | 일치 |
| 04:01:31 98%를 보고 2 → 4 결정 | `oci-pods-watch.txt` 04:01:31 새 Pod 2개 Pending, `oci-hpa-watch.txt` 04:01:31 `cpu: 98%/60%` (REPLICAS 열은 다음 줄 04:01:46에야 4로 표시) | 일치 (2 × 98 / 60 올림 = 4, 2개에서 바로 4개) |
| 4개가 모두 준비된 뒤 계산상 11~15개 필요 | 4 × 152 ÷ 60 = 10.1, 4 × 223 ÷ 60 = 14.9 → 올림 11~15 (대본·화면 모두 11~15, 독립 검토 2 반영) | 일치 (maxReplicas 4에서 멈춤) |
| 새 Pod 생성 → 컨테이너 실행 1초 | `oci-pods-watch.txt`: 04:01:31 Pending → ContainerCreating, 04:01:32 Running 0/1 | 일치 |
| 새 Pod 준비까지 "1분 남짓" | `oci-pods-watch.txt`: 04:01:31 생성 → 04:02:37, 04:02:40에 1/1 | 일치 (66초, 69초) |
| 4개일 때 요청량 대비 약 150~220% | `oci-hpa-watch.txt` 04:02:01~04:04:46 값이 152~223% (요청량 250m 대비) | 일치 |
| 04:05:16 46%에도 계산은 4 | `oci-hpa-watch.txt` 04:05:16 `46%/60%`, REPLICAS 4 → ⌈4 × 46 ÷ 60⌉ = ⌈3.07⌉ = 4 | 일치 |
| 04:05:31 1% → 계산 2 | `oci-hpa-watch.txt` 04:05:31 `1%/60%` → ⌈4 × 1 ÷ 60⌉ = 1 → minReplicas 2 | 일치 |
| 마지막 4에서 5분 뒤 04:10:16 축소 | 04:05:16 + 300초 = 04:10:16, `oci-pods-watch.txt` 04:10:16 Terminating | 일치 (watch 시각은 HPA 계산 시각과 몇 초 다를 수 있다) |
| 사용률이 목표 아래로 04:05:16, 축소 04:10:16, 5분 | `oci-hpa-watch.txt` 04:05:16 `46%`, 04:10:31 REPLICAS 2 / `oci-pods-watch.txt` 04:10:16 Terminating | 일치 (HPA 기본 축소 안정화 300초) |
| 워커 CPU 한도 1코어: 변환 86초 → 154초, 로그인 중앙값 297 → 273ms | `load-test/results/oci-worker-cpu.txt` (2026-11-24, 같은 영상·같은 프로브) | 일치 |
| 노드 1대 | `oci-snapshots.txt`의 네 시점 모두 `duse-server Ready` 한 줄 | 일치 |
| 요청량 합 1900m (95%) | README "최대 Pod 수 산정" (부하 중 `kubectl describe node`) | 일치 |
| 시험 당시 API 서버 몫 1100m | 시스템 200m + DB 100m + MediaMTX 100m + 워커 500m = 900m, 2000m − 900m | 일치 |
| 운영 설정 `127.0.0.1:8180:8180`, `restart: unless-stopped` | `git show 41ef206^:compose.prod.yaml` | 일치 (화면 코드는 환경변수를 줄인 요지) |
| 옮긴 뒤 방송 6, 동영상 1, 업로드 파일 138MB | README "설치와 배포 순서", 이전 스크립트 실행 기록 | 일치 |

## 서버에서 직접 확인한 값 (저장소에 원본 없음)

| 값 | 확인 방법 | 날짜 |
| --- | --- | --- |
| K3s 실행 파일 71MB | `ls -lh /usr/local/bin/k3s` | 2026-11-24 |
| `k3s server` 메모리 약 663MiB (12GB의 약 5.6%, 대본은 "약 6퍼센트") | `/proc/<pid>/status`의 `VmRSS: 678844 kB`, `free -m` 전체 11,925MiB | 2026-11-24 |
| 데이터 저장소가 SQLite 파일 | `/var/lib/rancher/k3s/server/db/state.db` (etcd 디렉터리 없음) | 2026-11-24 |
| `live-off` → `live-on` 43초 만에 응답, 데이터 그대로 | 맥의 `live-on` 실행 시간, 뒤이어 `/actuator/health` UP과 `/api/videos` 목록 확인 | 2026-11-21 |
| 남은 CPU 요청량 50m | short-url이 K3s로 들어온 뒤 `kubectl describe node` (server 2개 1450m) + 계산 (server 4개 1950m) | 2026-11-21 |

## 일반 기술 주장

일반 지식과 공식 문서의 내용으로 판단했다.

- Docker Compose에는 지표를 보고 수를 바꾸는 기능이 없다. 수를 바꾸려면 `--scale`이나 `deploy.replicas`로 사람이 정한다.
- Docker Swarm에는 복제본과 내부 로드밸런싱(routing mesh)이 있다. 하지만 자동 확장은 기본 기능이 아니다.
- kubeadm으로 설치하는 쿠버네티스는 etcd와 제어부 구성요소가 각각 별도로 돈다(kubeadm init이 static pod로 띄운다). CNI, Metrics Server, 베어메탈 로드밸런서, 스토리지 프로비저너는 직접 설치해야 한다.
- 단일 노드 경량 배포판 MicroK8s는 로드밸런서(MetalLB)와 hostpath 스토리지를 애드온으로 켜야 하고, k0s는 기본으로 로드밸런서와 스토리지 프로비저너가 없다. K3s는 ServiceLB와 local-path가 기본으로 켜져 있고 `--disable traefik`으로 Traefik을 끌 수 있다.
- HPA(autoscaling/v2) 동작은 쿠버네티스 공식 문서의 기본값을 따랐다.
  - 컨트롤러는 기본 15초마다 계산한다. 필요한 수 = ⌈현재 수 × 현재 사용률 ÷ 목표 사용률⌉이고, minReplicas·maxReplicas로 자른다.
  - 사용률은 요청량 대비다. server의 요청량이 250m, 한도가 1코어라서 Pod 하나는 최대 400%까지 보인다([k8s/base/server.yaml](../../k8s/base/server.yaml)).
  - 확대의 기본 정책은 15초마다 100%(두 배) 또는 4개 추가 중 큰 쪽이고(2개면 6개까지 허용), 확대 안정화 시간은 0이다. 2 → 4는 정책이 아니라 계산값 4 때문이다.
  - HPA는 Pod 수만 바꾼다. 죽은 Pod를 다시 띄우는 것은 Deployment(ReplicaSet)다.
- Caddy는 `dynamic a`로 Docker DNS에서 새 컨테이너를 찾을 수 있지만, 동적 업스트림에는 액티브 헬스 체크가 돌지 않는다. 그래서 Compose의 한계는 "준비된 컨테이너만 골라 주는 장치가 없다"로 표현했다.
- 공식 문서 대조 기록(2026-11-24)은 [REVIEW-2.md](REVIEW-2.md)에 있다.
  - 축소 안정화 시간 기본값은 300초다. 그동안 나온 계산값 중 가장 큰 값을 따른다.
- 늘어나는 1분 동안 그래프의 사용률(231% 등)은 준비된 기존 2개만의 평균이다. HPA는 아직 준비되지 않은 Pod를 평균에서 빼고 보고한다(공식 문서 Algorithm details, 독립 검토 2 확인). 04:03:01 223%부터가 4개 전부의 평균이다.
- 새 Pod가 늦게 준비된 이유는 "이미 꽉 찬 CPU 2개를 나눠 쓰며 Spring 서버가 떠야 했다"는 상황 설명까지만 했다. 시작 시간을 따로 나눠 재지는 않았다.
- K3s에 대한 주장들:
  - CNCF 인증 쿠버네티스 배포판이다.
  - 실행 파일이 하나다.
  - 서버가 하나일 때 기본 데이터 저장소는 내장 SQLite다.
  - Metrics Server, ServiceLB, local-path-provisioner, CoreDNS, Traefik이 기본으로 들어 있다.
  - `k3s server` 한 프로세스 안에서 제어부와 kubelet이 함께 돈다. containerd는 별도 프로세스다.
  - arm64를 지원한다.

## 말하지 않은 것

- VM을 재부팅한 뒤 K3s가 서비스를 자동으로 다시 띄우는지는 측정하지 않았다. 그래서 영상에서 주장하지 않았다.
- 대신 `live-off`·`live-on`(Deployment를 0개로 내렸다가 다시 올리기)의 복구 시간만 말했다.
- 줄어드는 동안 들어온 요청은 확인하지 않았다. 축소는 부하가 끝난 뒤에 일어났다.
