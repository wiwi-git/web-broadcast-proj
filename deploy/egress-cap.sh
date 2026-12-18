#!/bin/sh
# 서버에서 나가는 트래픽을 tc htb 클래스 하나(1:10)로 묶는다. 부팅 때 egress-cap.service가 한 번 실행한다.
# 처음에는 29 Mbit/s(31일 내내 꽉 채워도 약 9.7 TB, OCI 무료 송신 한도 월 10 TB 안)로 걸고,
# 바로 뒤 egress-tier.sh가 이번 달 남은 예산에 맞는 단계로 바꾼다(그 뒤로는 egress-tier.timer가 1분마다).
# 설치: deploy/egress-cap-install.sh
RATE=29mbit
IF=$(ip -o -4 route show to default | awk '{print $5}' | head -1)
tc qdisc del dev "$IF" root 2>/dev/null || true
tc qdisc add dev "$IF" root handle 1: htb default 10
tc class add dev "$IF" parent 1: classid 1:10 htb rate $RATE ceil $RATE
tc qdisc add dev "$IF" parent 1:10 fq_codel
