# OCI 단일 서버 오토스케일 (K3s·HPA) 설명 영상

`k3s-autoscale-presentation.mp4`는 Web Broadcast ⑦ 단계를 설명하는 약 10분 55초 영상입니다. 다루는 내용은 다음과 같습니다.

- 출발점: Docker Compose로 운영하던 live.duse.dev
- 왜 Compose로는 오토스케일을 할 수 없는지
- 여러 선택지 가운데 K3s를 고른 이유 (가벼운 구조, 기본으로 들어 있는 부품, 표준 API)
- 바뀐 구조와 옮긴 과정 (짧게)
- HPA가 Pod 수를 계산하는 방법과 최대 Pod 수를 정한 근거
- OCI에서 실제로 건 부하 시험: 늘어나는 1분, 줄어드는 5분
- 결과 수치와 한계 (워커 CPU 한도 시험 포함)

대본은 [script.md](script.md)에 있습니다. 사실 확인 기록은 [FACT-CHECK.md](FACT-CHECK.md)에 있습니다.

만드는 방식은 [로컬 오토스케일 영상](../autoscale/README.md)과 같습니다. Edge TTS로 나레이션을 만들고, HyperFrames HTML 장면을 렌더해 MP4로 만듭니다. 차트와 수치는 [load-test/results/oci-*.txt](../../load-test/results/)에 남은 실제 기록입니다. 서버에서 직접 확인한 값(K3s 실행 파일 크기, 메모리, 데이터 저장 파일)은 FACT-CHECK.md에 정리했습니다.

## 다시 만들기

`presentation/` 폴더에서 실행합니다.

1. 나레이션과 자막 타이밍을 만듭니다. 음성은 Edge TTS `ko-KR-SunHiNeural`입니다.
   ```bash
   uv run --with edge-tts python k3s/tools/build_narration.py
   ```
   실행하면 `k3s/video/assets/audio/narration.wav`와 `k3s/video/timeline.json`이 생깁니다.
2. 장면을 만들고 렌더합니다.
   ```bash
   python3 k3s/tools/build_composition.py
   cd k3s/video && npx --yes hyperframes@0.9.28 check && npx --yes hyperframes@0.9.28 render -q standard -w 4 -o ../k3s-autoscale-presentation.mp4
   ```

글꼴 파일(`video/assets/fonts/`)은 저장소에 없습니다. 소개 영상 폴더의 `video/assets/fonts/`에서 복사해 오세요. 한글은 macOS의 Apple SD Gothic Neo를 쓰기 때문에, macOS에서 렌더해야 같은 모양이 나옵니다.

## 장면

| # | 장면 | 내용 |
| --- | --- | --- |
| 0 | 타이틀 | 이번 단계가 하는 일 |
| 1–2 | 출발점 | Compose로 운영하던 구조와, Compose로는 오토스케일이 안 되는 이유 (자동 조절 기능 없음, 고정 포트, 요청 분배) |
| 3–4 | K3s 선택 | Compose · Swarm · kubeadm · K3s 비교와, K3s가 가벼운 이유 다섯 가지 (서버에서 확인한 값 포함) |
| 5–6 | 바뀐 구조 | K3s 위의 구조, 옮긴 과정(스크립트 4개) |
| 7–8 | 오토스케일 | HPA가 Pod 수를 계산하는 식(⌈현재 수 × 사용률 ÷ 목표⌉)과 실제 값, 최대 Pod 수 4개의 근거 |
| 9–13 | 결과 | k6 시험 조건, API 서버 2 → 4 → 2 차트, 새 Pod가 준비되기까지의 1분, 축소 안정화 5분, 상태 유지와 응답 수치 |
| 14–15 | 정리 | 한계(워커 CPU 한도 시험 포함), Compose와 K3s 비교 |
