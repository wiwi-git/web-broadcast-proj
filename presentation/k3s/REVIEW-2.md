# 독립 검토 2 — 공식 문서 대조 (Web Broadcast ⑦)

- 검토일: 2026-11-24
- 검토 대상
  - `script.md`
  - `tools/build_composition.py`(s0~s15)
  - `tools/build_narration.py`의 DISPLAY 표
  - `FACT-CHECK.md`
  - 렌더된 mp4(629.97초)
  - `load-test/results/oci-*.txt`
  - `k8s/base`, `k8s/overlays/oci`
  - 루트 README "OCI 운영 (K3s)"
- 프레임 확인: 장면 3, 7, 10, 11, 12, 14
- 공식 문서 확인일: 모두 2026-11-24. 아래 인용은 15단어 이내로 줄였다.

요약하면, 수치는 원본 기록과 거의 맞고 장면 흐름도 오토스케일 쪽으로 무게가 잘 옮겨졌다. 공식 문서와 어긋나는 곳이 세 군데 있다(꼭 고칠 것 1~3).

---

## 꼭 고칠 것 (3) — 2026-11-24 모두 반영하고 다시 렌더함

- 1번: 대본과 화면을 아래 제안대로 바꿨다.
- 2번: 화면을 "Pod 장애는 Deployment가 다시 띄우지만, VM 장애는 막지 못한다"로 바꿨다.
- 3번: 화면 제목·부제와 대본을 제안대로 바꿨다.

### 1. 장면 7 — 확대 기본 정책을 반대로 읽게 하는 문장

**현재 대본:** "기본 설정은 15초마다 두 배 또는 4개까지 늘릴 수 있어서, 2개에서 바로 4개가 됐습니다."

**현재 화면:** "늘릴 때: 기다리지 않음 · 15초마다 2배 또는 +4개까지 (기본값)"

**공식 문서:** https://kubernetes.io/docs/concepts/workloads/autoscaling/horizontal-pod-autoscale/ (default behavior)
- 기본 scaleUp은 `stabilizationWindowSeconds: 0`이다.
- 정책은 `Percent 100 / 15s`와 `Pods 4 / 15s` 두 개이고, `selectPolicy: Max`로 둘 중 큰 쪽을 쓴다.
- 문서 문구: "4 pods or a 100% … may at most be added every 15 seconds"

**문제**
- "4개**까지**"는 상한이 4개라는 뜻으로 들린다. 실제 기본값은 15초에 **4개를 더하는 것과 두 배 중 큰 쪽**이다.
- 그래서 2개에서는 한 번에 6개까지 늘 수 있었다.
- 2개가 바로 4개가 된 이유는 확대 정책이 아니다. 계산값이 ⌈3.27⌉ = 4였고, maxReplicas도 4였기 때문이다.
- 지금 문장은 "정책 때문에 4가 됐다"는 인과로 들린다.

**제안 대본:** "늘릴 때는 기다리지 않습니다. 기본 설정은 15초마다 지금의 두 배, 또는 4개를 더하는 것 중 큰 쪽까지 허용합니다. 계산값이 4였으니 2개에서 한 번에 4개가 됐습니다."

**제안 화면:** "늘릴 때: 안정화 0초 · 15초마다 최대 max(2배, +4개) (기본값)"

### 2. 장면 14 — "HPA는 Pod 장애만 대신한다"(화면)

**현재 화면:** "VM이 멈추면 전부 멈춘다" 카드 아래에 "→ HPA는 Pod 장애만 대신한다"

**공식 문서**
- HPA 문서(https://kubernetes.io/docs/concepts/workloads/autoscaling/horizontal-pod-autoscale/)는 HPA를 이렇게 설명한다: "automatically updates a workload resource … to automatically scale"
  - 즉 HPA는 수(replicas)만 바꾼다.
- 죽은 Pod를 다시 만드는 것은 ReplicaSet/Deployment다(https://kubernetes.io/docs/concepts/workloads/controllers/replicaset/).
  - 문서 문구: "maintain a stable set of replica Pods running at any given time"

**문제:** HPA가 Pod 장애를 대신한다는 것은 사실과 다르다. 대본("HPA는 서버 장애를 막지 못합니다")은 맞는데, 화면만 틀렸다.

**제안 화면:** "→ Pod 장애는 Deployment가 다시 띄우지만, VM 장애는 막지 못한다" 또는 "→ HPA는 Pod 수만 조절한다"

### 3. 장면 2 — 셋째 이유의 화면 제목이 과장됨

**현재 화면:**
- 제목: "대상 목록을 자동으로 맞춰 주는 장치가 없다"
- 부제: "늘고 줄 때 준비된 컨테이너만 Caddy에 연결해 주지 않는다"

**현재 대본:** "컨테이너가 늘고 줄 때, 준비된 것만 골라 캐디의 대상 목록을 자동으로 맞춰 주는 장치가 없습니다."

**공식 문서:** https://caddyserver.com/docs/caddyfile/directives/reverse_proxy
- Caddy에는 `dynamic a` / `dynamic srv` 동적 업스트림이 있고, 기본 1분마다 다시 조회한다.
- Docker 내장 DNS와 함께 쓰면 `--scale`로 늘어난 컨테이너를 **자동으로** 찾는다.
- 다만 이 경우 액티브 헬스 체크는 돌지 않는다.
  - 문서 문구: "active health checks do not run for dynamic upstreams"
  - 문서 문구: "Ideally, dynamic upstream modules only return healthy, usable backends"
  - 즉 "준비된 것만 골라내는 일"은 DNS 쪽에 맡겨진다. Docker DNS는 healthcheck 상태로 걸러 주지 않는다(문서 인용이 아니라 일반 지식).

**문제**
- 대본은 "준비된 것만 골라"라는 조건이 붙어 있어 대체로 맞다.
- 화면 제목만 보면 "목록 자동 갱신 자체가 불가능하다"로 읽히는데, Caddy 공식 기능과 어긋난다.

**제안 화면 제목:** "준비된 컨테이너만 골라 주는 장치가 없다"

**제안 부제:** "Caddy가 DNS로 새 컨테이너를 찾을 수는 있지만, 준비 상태로 거르지는 못한다"

**제안 대본(선택):** "캐디가 새 컨테이너를 찾게 할 수는 있지만, 요청을 받을 준비가 된 것만 골라 보내 주는 장치는 컴포즈에 없습니다."

---

## 고치면 좋은 것 — 2026-11-24 모두 반영하고 다시 렌더함

### 4. 장면 7 — "10개에서 15개"는 실제 값으로는 11~15개

**현재:**
- 대본: "4개일 때 사용률은 150에서 220퍼센트라 계산상으로는 10개에서 15개가 필요했지만"
- 화면: "⌈10~15⌉"

**원본:** 모든 Pod가 준비된 뒤(04:03:01~04:04:46)의 값은 152~223%다(`oci-hpa-watch.txt`).
- ⌈4 × 152 ÷ 60⌉ = ⌈10.13⌉ = **11**
- ⌈4 × 223 ÷ 60⌉ = ⌈14.87⌉ = **15**

**문제:** 바로 앞에서 "올림"을 가르쳤는데 올림한 결과가 10으로 나온다. 반올림한 150을 넣으면 10이 맞으니 큰 오류는 아니다. 하지만 이 장면을 꼼꼼히 보는 시청자는 어긋남을 알아챈다.

**제안:**
- 대본: "계산상으로는 11개에서 15개가 필요했지만"
- 화면: "4개 · 152~223% → ⌈10.1~14.9⌉ = 11~15 → 최대 4에서 멈춤"

### 5. 장면 10·11 — 늘어나는 1분 동안의 사용률은 "기존 2개의 평균"이다 (설명을 더하면 좋은 대목)

**공식 문서:** HPA 문서, Algorithm details
- 계산할 때 아직 준비되지 않은 Pod는 따로 빼 둔다("set aside").
- 확대할 때는 그 Pod를 0%로 넣어 다시 계산한다(문서 문구: "not-yet-ready pods are consuming 0%").
- 상태에 보고하는 평균은 준비되지 않은 Pod를 빼고 계산한 원래 값이다.
  - 문서 문구: "reported … without factoring in the not-yet-ready pods"

**원본과 맞춰 보면**
- 04:01:46~04:02:46에 REPLICAS는 4였지만 새 Pod는 아직 0/1이었다. 이 구간의 231%, 168~171%는 **기존 Pod 2개만의 평균**이다.
- 새 Pod가 04:02:37/40에 준비되고 지표 창이 지나면 4개 전부의 평균이 된다. 04:03:01의 223%부터가 그렇다.
- 이 해석의 결론(maxReplicas 4에서 멈춤)은 그대로다. 0%로 넣어 다시 계산해도 ⌈4 × 85 ÷ 60⌉ = 6 > 4이다.

**제안:**
- 장면 11에 한 줄 덧붙이기: "이 1분 동안 그래프의 사용률은 준비된 기존 2개만의 평균이라, 231%까지 치솟았습니다." 장면 10 그래프의 첫 봉우리가 왜 생겼는지도 설명된다.
- 장면 7·14의 "4개일 때 150~220%"는 4개 전부가 준비된 뒤의 값으로 밝혀 두면 정확하다.

### 6. 장면 4 — "약 5퍼센트"는 5.6%

**원본:** `FACT-CHECK.md` 기록 기준으로 VmRSS 678,844kB = 662.9MiB이고, `free -m` 전체는 11,925MiB다. 662.9 ÷ 11,925 = **5.56%**다.

**제안:**
- 대본: "전체의 약 6퍼센트" 또는 "5.6퍼센트"
- 화면: "전체 12GB의 약 5.6%"

### 7. 장면 4 — 화면 제목 "제어부가 한 프로세스"

**공식 문서**
- https://docs.k3s.io/architecture: "Both servers and agents run the kubelet, container runtime, and CNI"
- https://docs.k3s.io/: "encapsulated in a single binary and process"

**문제:** kubelet은 제어부(control plane)가 아니다. 부제에 kubelet이 들어 있으니 제목과 맞지 않는다. 대본("API 서버, 스케줄러, 컨트롤러, 큐블렛이 한 프로세스로")은 맞다.

**제안 제목:** "제어부와 kubelet이 한 프로세스" (containerd는 k3s가 띄우는 별도 자식 프로세스라 넣지 않는 것이 맞다)

### 8. 장면 3 — 맨 아래 띠의 주어가 모호함

**현재 화면:** "MicroK8s · k0s도 후보 → LB · 볼륨 기본 켜짐, Traefik은 옵션 하나로 끔 → K3s"

**문제:** 화살표 때문에 "MicroK8s·k0s는 LB·볼륨이 기본으로 켜져 있다"로 읽히기 쉽다. 사실은 반대다.
- MicroK8s: https://microk8s.io/docs/getting-started 는 `microk8s enable hostpath-storage`를 따로 안내한다. MetalLB도 애드온이다.
- k0s: https://docs.k0sproject.io/stable/ 는 "Includes Konnectivity service, CoreDNS and Metrics Server"라고만 쓴다. LB와 스토리지 프로비저너는 기본 포함이 아니다.

**제안 화면:** "MicroK8s · k0s: LB · 볼륨은 따로 켜거나 설치 / K3s: 기본으로 켜져 있고 Traefik은 옵션 하나로 끔"

### 9. 장면 12 — "HPA 계산값 (15초마다)" 원 사이의 빈칸

**문제**
- 원은 `kubectl get hpa -w`가 출력한 줄, 즉 상태가 바뀐 시각에만 있다. 04:07:01~04:08:16, 04:09:01~04:09:46 등에 빈칸이 생긴다.
- 라벨은 "15초마다"라서 그 사이에 HPA가 계산을 쉰 것처럼 보인다.
- 프레임을 확인해 보니 안정화 창의 점선 사각형 테두리가 04:05:16의 "4"와 04:10:16의 "2" 원을 가로지른다.

**제안:**
- 라벨: "HPA 계산값 (값이 바뀐 시각만 기록)"
- 사각형 양 끝을 원 중심에서 반지름만큼 바깥으로 빼기

### 10. 장면 8 — 대본의 "노드의 2000밀리코어"

**공식 문서:** https://kubernetes.io/docs/concepts/configuration/manage-resources-containers/
- 스케줄러는 node의 `status.allocatable`과 비교한다.
- 문서 문구: "sum of the resource requests of the scheduled containers is less than the capacity"
- 문서 문구: "the scheduler still refuses" (실제 사용량이 낮아도 거절한다)

**원본:** README 기준 Allocatable은 2000m이다. 화면은 이미 "할당 가능 CPU 2000m"으로 맞게 쓰고 있다.

**제안 대본:** "노드가 파드에 내줄 수 있는 2000밀리코어를 넘으면"

### 11. 장면 13 — "서버가 내보낸 데이터 8.9MB"

**원본:** `oci-k6.txt`의 `data_received 8.9 MB`는 k6(맥)가 받은 양이다. 서버 쪽에서 잰 송신량이 아니다(FACT-CHECK에도 "k6가 받은 양"이라고 적혀 있다).

**공식 문서:** https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm 의 문구는 "10 TB per month of outbound data"다. 화면의 "무료 한도 월 10TB"는 맞다.

**제안:**
- 대본: "이 시험에서 받은 데이터는 8.9메가바이트로, 무료 송신 한도 월 10테라바이트에 비하면 무시할 양이었습니다."
- 화면: "k6가 받은 데이터(≈ 서버 송신)"

### 12. 장면 14 — 대본의 "남은 씨피유 요청량은 50밀리코어뿐"

화면에는 "서버 4개일 때 1950m / 2000m"라는 조건이 붙어 있다. 대본에는 없어서, 지금 당장 50m만 남은 것처럼 들린다. 서버 2개일 때 요청량 합은 1450m다(README).

**제안 대본:** "서버가 4개로 늘면 남는 씨피유 요청량이 50밀리코어뿐이라"

### 13. 장면 11 — "66초"와 "69초" 표시가 붙어 있음

프레임에서 두 표시가 "66초 69초"처럼 한 덩어리로 읽힌다. 시각 차이가 3초뿐이라 생기는 일이다.

**제안:** 66초는 막대 아래쪽에, 69초는 위쪽에 두거나 "66초 · 69초"를 하나의 표시로 합친다.

### 14. 장면 4 — "CNCF 인증"(선택)

**공식 문서**
- https://docs.k3s.io/ 는 "fully compliant Kubernetes distribution"이라고 쓴다.
- GitHub README는 "fully conformant"이고 CNCF conformance 링크를 단다.

K3s는 CNCF Certified Kubernetes 목록에 올라 있으니 "CNCF 인증"은 틀린 말이 아니다. 공식 문서 표현에 맞추고 싶다면 "CNCF 적합성 인증을 받은"으로 바꿀 수 있다.

---

## 확인했고 맞는 것

### HPA (https://kubernetes.io/docs/concepts/workloads/autoscaling/horizontal-pod-autoscale/)

- **계산식:** "desiredReplicas = ceil[currentReplicas × currentMetricValue / desiredMetricValue]"
  - 장면 7의 ⌈현재 수 × 현재 사용률 ÷ 목표⌉와 일치한다.
- **동기화 주기:** "the default interval is 15 seconds"
  - 장면 7 "약 15초마다"와 맞다.
  - metrics-server도 15초마다 수집하므로 "약"을 붙인 것이 적절하다.
- **허용 오차:** "configurable tolerance, 0.1 by default"
  - HPA마다 정하는 `behavior.*.tolerance`는 v1.37부터 안정 기능이다. 이 저장소는 쓰지 않으므로 기본 0.1이 적용된다.
  - 영상의 예시는 모두 허용 오차의 영향을 받지 않는다.
    - 98/60 = 1.63
    - 46/60 = 0.767: |1 − 0.767| = 0.23 > 0.1이라 계산이 적용되고, 결과는 ⌈3.07⌉ = 4로 수가 그대로다.
    - 1/60: 결과 1을 minReplicas 2로 맞춘다.
- **축소 안정화:** 기본 300초. 문서 문구는 "choosing the highest recommendation from within that window"다.
  - 장면 12의 "지난 5분 동안 나온 계산값 가운데 가장 큰 값을 따른다"와 정확히 맞다.
  - 기본 축소 정책(Percent 100 / 15s)이라 4 → 2로 한 번에 줄어든 것도 맞다.
- **요청량 대비 사용률:** "ratio between the current usage of resource to the requested resources"
  - 250m 요청량에 1코어 한도라 최대 400%다(`k8s/base/server.yaml`의 requests 250m, limits 1). 장면 7과 맞다.
- **준비되지 않은 Pod와 지표 없는 Pod:**
  - 확대할 때는 0%, 지표 없는 Pod는 축소할 때 100%로 넣는다. 이 보정은 늘어나는 폭을 줄이는 쪽으로만 작용한다.
  - 98% → 4는 결정 시점(04:01:31)에 기존 2개가 모두 준비 상태였으므로 영향이 없다.
  - 46% → 4, 1% → 2는 4개 모두 준비된 상태라 영향이 없다.
  - 4개일 때 "최대 4에서 멈춤"이라는 결론도 바뀌지 않는다(위 5번 참고).

### readiness·스케줄러·Pending

- **readiness:** https://kubernetes.io/docs/concepts/workloads/pods/pod-lifecycle/ — "removes the Pod's IP address from the EndpointSlices of all Services"
  - 장면 5·11 "레디니스 프로브를 통과하지 못한 파드에는 서비스가 요청을 보내지 않았다"와 맞다.
  - `k8s/base/server.yaml`의 readinessProbe `/actuator/health/readiness`도 확인했다.
- **스케줄러:** 요청량 합으로 배치한다(위 10번 URL). 장면 8의 요지와 맞다.
- **Pending:** 같은 pod-lifecycle 문서 — "time a Pod spends waiting to be scheduled as well as … downloading container images"
  - 장면 8 화면 "요청량 합이 넘으면 새 Pod는 Pending"과 맞다.

### metrics-server

- https://github.com/kubernetes-sigs/metrics-server — "collecting metrics every 15 seconds", "meant only for autoscaling purposes"
- 장면 7의 "kubelet에서 수집"과 맞다.

### K3s (https://docs.k3s.io/, /architecture, /installation/packaged-components)

- **실행 파일 하나:** 문서는 "single binary of less than 100 MB"다. 영상의 71MB는 이 서버에서 직접 잰 값이라 문제없다. 일반론으로 크기를 말하려면 "100MB 미만"을 쓴다.
- **단일 서버의 기본 저장소:** "embedded SQLite datastore used in single-server setups"
  - 장면 4와 맞고, 서버에서 확인한 `state.db` 기록과도 맞는다.
- **기본 포함 부품:** CoreDNS, Traefik, ServiceLB, local-path-provisioner, metrics-server가 문서 목록에 있다. 장면 4·7과 맞다.
- **Traefik 끄기:** 문서는 `--disable=traefik`이다. `--disable traefik`도 같은 플래그 문법이다. 장면 5와 맞다.
- **arm64:** "x86_64, armhf, arm64/aarch64"
- **한 프로세스:** "single binary and process", kubelet 포함(위 7번).

### 다른 도구

- **Docker Compose:** https://docs.docker.com/reference/cli/docker/compose/up/ — "--scale  Scale SERVICE to NUM instances"
  - https://docs.docker.com/reference/compose-file/deploy/ 에 `deploy.replicas`가 있다. 지표 기반 자동 확장은 없다.
  - 장면 2·15와 맞다.
  - 고정 호스트 포트(`127.0.0.1:8180:8180`)로 scale하면 포트가 겹친다는 설명도 맞다.
- **Docker Swarm:** https://docs.docker.com/engine/swarm/ — "declare the number of tasks you want to run"
  - 수는 `docker service scale`로 직접 바꾼다. routing mesh와 내부 LB가 있다(/engine/swarm/ingress/). 자동 확장은 없다.
  - 장면 3과 맞다.
- **kubeadm:** https://kubernetes.io/docs/reference/setup-tools/kubeadm/implementation-details/ — "writes static Pod manifest files for control plane components"
  - CNI는 따로 설치한다("You must deploy a … Pod network add-on"). LB·스토리지·metrics-server도 기본 포함이 아니다.
  - 장면 3과 맞다.
- **MicroK8s·k0s:** LB·스토리지가 기본 포함이 아니다(위 8번). 대본 장면 3의 문장 자체는 맞다.

### OCI

- https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm
- 현재 Always Free A1은 "first 1,500 OCPU hours and 9,000 GB hours per month", "equivalent to 2 OCPUs and 12 GB"다. 예전 4 OCPU/24GB에서 줄었다.
- 영상의 "2 OCPU · 12GB"는 실제 VM 사양이고, 현재 무료 한도와도 맞다. 송신 "10 TB per month"도 맞다.

### 원본 기록과 맞춘 수치

- 장면 7: 04:01:31 98%, ⌈2 × 98 ÷ 60⌉ = ⌈3.27⌉ = 4. `oci-hpa-watch.txt`와 `oci-pods-watch.txt`의 04:01:31 Pending과 맞다.
- 장면 8: 900m + 4 × 250m = 1900m(95%), 2000 − 900 = 1100m에서 최대 4개. 워커 2개면 1400m이라 서버는 2개만 들어간다. README와 맞다.
- 장면 9: `load.js`의 stages(30초, HOLD 3m, 20초), 반복마다 bcrypt 로그인과 목록 조회, setup 세션으로 me·방송·댓글 조회. 화면 요청 목록과 맞다.
- 장면 10: 부하 전 2개·4%, 노드는 네 시점 모두 `duse-server` 1대(`oci-snapshots.txt`).
- 장면 11: Pending → ContainerCreating 04:01:31, Running 04:01:32(1초), 1/1은 04:02:37(66초)과 04:02:40(69초).
- 장면 12: 04:05:16 46%·REPLICAS 4, ⌈3.07⌉ = 4. 04:05:31 1%에서 2. 04:10:16 Terminating(04:05:16 + 300초), 04:10:31 REPLICAS 2.
- 장면 13: 5,796/5,796(= 1,932회 반복 × 3), 실패 0/13,528, 중앙값 101.03ms, p95 1.09s, 8.9MB.
- 장면 14: 워커 한도 1코어 시험(`oci-worker-cpu.txt`)은 변환 86초 → 154초, 변환 중 로그인 중앙값 297 → 273ms, 95% 지점은 344 → 346ms. "거의 같다"는 표현이 맞다. 50m과 1950m은 README와 맞다.

### 측정하지 않은 것을 단정하는지

- 재부팅 뒤 자동 복구는 말하지 않았다.
- 늦게 준비된 이유는 상황 설명("꽉 찬 CPU 2개를 나눠 쓰며")까지만 했다.
- "그래서 이 사이에도 실패한 요청은 없었다"는 전체 실패 0건과 readiness 동작에 근거한 추론이다. 시험 결과와 모순되지 않는다.

### 자막·흐름

- **자막:** 렌더된 자막 196줄에서 읽는 대로 적은 표기(에이치피에이, 케이쓰리에스, 퍼센트, 밀리코어 등)가 남은 곳은 없다. DISPLAY 표의 순서도 문제없다("95퍼센트"가 "5퍼센트"보다 먼저 바뀐다).
- **흐름:** 장면 7(계산)·8(최대값)·10(전체)·11(늘어나는 1분)·12(줄어드는 5분)가 약 3분 50초로, 전체의 약 37%를 차지한다. 설정 장면 5·6은 약 67초다. "설정보다 오토스케일을 자세히"라는 의도가 잘 드러난다.
  - 5번 제안(준비되지 않은 Pod는 평균에서 빠진다)을 장면 11에 넣으면 이 흐름에 가장 잘 맞는 보강이 된다.
