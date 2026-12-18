# 모니터링: Prometheus + Grafana

Status: resolved (2026-12-17, 1~3단계)

## 왜

- 강의 내용: "성능이 낮은 무료 서버에서 어떻게 목표를 이뤘는지"를 **수치로 증명**해야 한다. 얼마나 걸리는지, 무엇이 얼마나 느린지, 자원을 얼마나 쓰는지. 강의가 추천한 스택은 Prometheus, Grafana, Grafana Loki, Grafana Dashboard였다.
- 이 서버는 OCI 무료 A1(2 OCPU / 12GB) 한 대다. 송출은 `egress-cap.sh`가 29Mbit/s(시청자 약 10명)로 묶는다. 시청자를 더 받으려는 고민(다른 무료 서버로 나누기, 단계별 송출 제한)에 앞서 지금 상태를 숫자로 보려고 붙였다.

## 고려한 것과 결정

- **다른 무료 서버(Render)로 시청자 나누기**: Render 무료는 송출이 월 5GB(2.5Mbps 시청자 1명이 약 4시간)라 의미가 없었다. 무료 호스팅은 대부분 송출이 짜고, OCI의 월 10TB가 가장 넉넉하다. → 보류.
- **단계별 송출 제한**(월 누적 송출량을 보고 29Mbit/s를 풀었다 묶었다): 아이디어로 남겨 둠. 지금 `egress-cap.sh`는 출구(enp0s6) 전체에 htb 클래스 하나(29Mbit rate = ceil)뿐이고, 월 누적량을 재는 도구가 없다.
- **설치 범위**: 1~5단계 중 1~3만. Loki(4)는 메모리를 가장 많이 써서 미뤘고, 로그는 `kubectl logs`로 본다. k6 연결(5)은 설치가 아니라 부하 테스트 때 설정만 하면 된다.
- **kube-prometheus-stack(Helm) 대신 직접 매니페스트**: 오퍼레이터, Alertmanager, kube-state-metrics까지 따라와 이 서버에는 무겁다.
- **노출 방식**: short-url과 같은 hostNetwork + `127.0.0.1` 바인딩. 새 포트를 열지 않는다. Grafana만 Caddy로 `grafana.duse.dev`.
- **CPU 요청량**: 노드 요청량이 1450m / 2000m이었다. 모니터링을 90m으로 잡았고, HPA 최대 4는 그대로 두었다(4번째 server Pod는 Pending).

## 구현

- Spring: `micrometer-registry-prometheus`, `management.endpoints.web.exposure.include=health,prometheus`, `http.server.requests` 히스토그램 버킷, `SecurityConfig`에서 `/actuator/prometheus` permitAll. 테스트 `MetricsEndpointTest`(지표가 나오고, 다른 Actuator는 닫혀 있음).
- `k8s/monitoring/`: Prometheus v3.17.0(15일·2GB 보관, 30초 수집, webbroadcast의 server Pod 탐색용 Role), node_exporter v1.13.1, Grafana 13.3.3(대시보드·데이터소스 프로비저닝).
- 대시보드 "Duse 서버 한눈에": TPS, p50/p95/p99, 5xx 오류율, 느린 API Top 5, 많이 불린 API Top 5, JVM 힙·CPU, server Pod 수·DB 커넥션, VM CPU·메모리·디스크, 송출 속도와 29Mbit/s 제한선, 24시간·7일 송출량.
- `deploy/k3s/monitoring.sh`: Grafana 관리자 비밀번호 Secret을 VM에서 무작위로 만들고(맥으로 가져오지 않음) 매니페스트를 적용.
- `deploy/Caddyfile`: `grafana.duse.dev` 블록. VM에 넣기 전에 `/etc/caddy/Caddyfile.bak-202612170808`로 백업했다.

## 확인 (2026-12-17)

- 수집 대상 4개 모두 `up=1`: server Pod 2개, node, prometheus.
- 공개 주소 `https://live.duse.dev/actuator/prometheus`는 지표가 아니라 React `index.html`을 준다(Caddy가 넘기지 않음).
- `127.0.0.1:3000/9090/9100`에만 열림(`ss -ltnp`).
- Grafana: 로그인 화면 200, 로그인 없는 API 401, 대시보드 프로비저닝됨, Prometheus 데이터소스 health OK.
- 실제 사용량: Grafana 약 300Mi(그래서 메모리 한도를 384Mi에서 512Mi로 올림), Prometheus 약 40Mi, node_exporter 약 7Mi. 노드 CPU 요청량 1540m(77%).
- 설치 직후 송출은 약 0.3Mbit/s, 메모리 사용률 24%.

## 다음 후보

- ~~k6 부하 테스트를 돌리며 대시보드로 TPS·p95·CPU를 같이 기록~~ → 2026-12-17 완료. README "두 번째 측정". 병목은 VM CPU(최대 100%), 느린 건 로그인(bcrypt, p95 1.45s). 4번째 server Pod는 예상대로 Pending. → 같은 날 OCI 오버레이에서 server HPA 최대값을 3으로 낮추고 운영에 적용(MAXPODS 3 확인).
- Loki + Alloy(로그). Promtail은 지원이 끝났다.
- ~~시청자 부하 테스트(HLS + 3초 폴링)~~ → 2026-12-18 완료. README "시청자 측정". 병목은 송출 제한 29Mbit/s(10~12명에서 포화), VM CPU는 20% 밑.
- ~~단계별 송출 제한~~ → 2026-12-18 완료. README "단계별 송출 제한". 제한 200Mbit/s 적용, 24명 버퍼링 0%.
- ~~송출을 풀었으니 다음 한계(CPU) 측정~~ → 2026-12-18 완료. 75명(185Mbit/s)에 CPU 62%, Caddy가 가장 많이 씀. 110~120명 부근에서 CPU 100% 예상.
- SSH 몫 분리(선택).
- Pod별 CPU·메모리(kubelet cAdvisor 수집).
