"""k3s/video/timeline.json으로 ⑦ OCI 단일 서버 오토스케일(K3s·HPA) 영상의 HyperFrames 컴포지션(video/index.html)을 만든다.

python3 k3s/tools/build_composition.py

화면 요소는 나레이션 문장이 시작하는 시각(sentence_starts)에 맞춰 나타난다.
차트 수치는 load-test/results/oci-*.txt에서 값이 바뀐 시점만 옮겼다.
"""

import html
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VIDEO = ROOT / "video"
SHARED_CSS = ROOT.parent / "tools" / "composition.css"
TL = json.loads((VIDEO / "timeline.json").read_text())
SCENES = {s["id"]: s for s in TL["scenes"]}
# 마지막 인사가 끝난 뒤 화면을 조금 더 붙잡아 둔다 (나레이션은 그대로)
OUTRO_HOLD = 1.6
SCENES[max(SCENES)]["duration"] += OUTRO_HOLD
TL["total"] += OUTRO_HOLD
TL["subtitles"][-1]["end"] += OUTRO_HOLD
SUBS = TL["subtitles"]


def sentence_starts(scene):
    """장면 안 문장들의 시작 시각(절대). 자막 조각이 마침표로 끝나면 문장이 끝난다."""
    a, b = scene["start"], scene["start"] + scene["duration"]
    starts, new = [], True
    for s in SUBS:
        if a <= s["start"] < b:
            if new:
                starts.append(s["start"])
            new = s["text"].rstrip().endswith((".", "?", "!"))
    return starts


class Cues:
    """S[i]: i번째 문장 시작 시각. 문장 수보다 큰 i는 마지막 문장으로 맞춘다."""

    def __init__(self, sid):
        self.scene = SCENES[sid]
        self.starts = sentence_starts(self.scene)

    def __getitem__(self, i):
        return self.starts[min(i, len(self.starts) - 1)]

    @property
    def st(self):
        return self.scene["start"]


def esc(t):
    return html.escape(t, quote=True)


# ---------- 부품 ----------

def rv(at, cls="", inner="", style="", tag="div", out=None, extra=""):
    o = f' data-out="{out:.2f}"' if out is not None else ""
    return f'<{tag} class="rv {cls}" data-at="{at:.2f}"{o} style="{style}" {extra}>{inner}</{tag}>'


PART_COLOR = {"도입": "var(--muted)", "출발점": "var(--danger)", "K3s 선택": "var(--donation)", "바뀐 구조": "var(--accent)",
              "오토스케일": "#b38cff", "결과": "var(--blue)", "정리": "var(--muted)"}


def header(part, num, title, at):
    return (f'<div class="head">{rv(at, "part", f"<b style=\'background:{PART_COLOR[part]}\'></b>{part}")}'
            f'{rv(at + 0.1, "title", f"<span>{num:02d}</span>{esc(title)}", tag="h2")}</div>')


SVG_DEFS = ('<defs><marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" '
            'orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="context-stroke"/></marker></defs>')


def arrow(x1, y1, x2, y2, at, label="", color="var(--muted)", dash=False, lx=None, ly=None):
    d = ' stroke-dasharray="8 8"' if dash else ""
    lab = ""
    if label:
        lx = (x1 + x2) / 2 if lx is None else lx
        ly = (y1 + y2) / 2 - 14 if ly is None else ly
        lab = f'<text x="{lx}" y="{ly}" text-anchor="middle">{esc(label)}</text>'
    return (f'<g class="rv" data-at="{at:.2f}"><line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" '
            f'stroke-width="3"{d} marker-end="url(#ah)"/>{lab}</g>')


def node(x, y, w, h, at, title, sub="", cls=""):
    return rv(at, f"node {cls}", f"<b>{esc(title)}</b><small>{esc(sub)}</small>",
              style=f"left:{x}px;top:{y}px;width:{w}px;height:{h}px")


def canvas(arrows, nodes=""):
    """화면 전체 좌표계(1920×1080)의 화살표 + 노드."""
    return (f'<div class="dg" style="left:0;top:0;width:1920px;height:1080px">'
            f'<svg width="1920" height="1080">{SVG_DEFS}{"".join(arrows)}</svg>{nodes}</div>')


def pods(n, cls="", ghost=0, label="Pod"):
    out = "".join(f'<div class="pod {cls}">{label}</div>' for _ in range(n))
    out += "".join(f'<div class="pod {cls} ghost">+</div>' for _ in range(ghost))
    return f'<div class="pod-row">{out}</div>'


def piece(title, sub, cls=""):
    return f'<div class="piece {cls}"><b>{esc(title)}</b><small>{esc(sub)}</small></div>'


METHOD_CLASS = {"GET": "get", "POST": "post"}


def req(method, path, note=""):
    n = f'<span class="badge">{esc(note)}</span>' if note else ""
    return f'<div class="req"><span class="m {METHOD_CLASS[method]}">{method}</span><code>{esc(path)}</code>{n}</div>'


def tag(at, text, cls="", style="", out=None):
    return rv(at, f"tag {cls}", esc(text), style=style, out=out)


# ---------- 차트 ----------

def sec(t):
    h, m, s = map(int, t.split(":"))
    return h * 3600 + m * 60 + s


def step_path(points):
    d = ""
    for i, (x, y) in enumerate(points):
        d += f"M{x:.1f},{y:.1f}" if i == 0 else f"H{x:.1f}V{y:.1f}"
    return d


def chart(cid, left, top, w, h, start, end, series, pods_rows, pod_color, pod_max, pod_min, target, x_ticks,
          wipe_at, wipe_dur, cpu_label, cpu_max=400, cpu_ticks=(0, 100, 200, 300, 400), bands=()):
    """위: CPU 사용률, 아래: Pod 수. 선은 wipe_at부터 wipe_dur 동안 왼쪽에서 오른쪽으로 그려진다."""
    L, R, T = 92, 34, 46
    cpu_h, gap, pod_h = 300, 74, 170
    pw = w - L - R
    t0, t1 = sec(start), sec(end)
    x = lambda t: L + (sec(t) - t0) / (t1 - t0) * pw
    cpu_y = lambda v: T + cpu_h - v / cpu_max * cpu_h
    pod_top = T + cpu_h + gap
    pod_y = lambda v: pod_top + pod_h - v / pod_max * pod_h
    g = []
    g.append(f'<text class="lbl" x="{L}" y="{T - 16}">{esc(cpu_label)}</text>')
    for v in cpu_ticks:
        g.append(f'<line class="grid" x1="{L}" x2="{L + pw}" y1="{cpu_y(v)}" y2="{cpu_y(v)}"/>'
                 f'<text x="{L - 12}" y="{cpu_y(v) + 6}" text-anchor="end">{v}%</text>')
    g.append(f'<line class="tgt" x1="{L}" x2="{L + pw}" y1="{cpu_y(target)}" y2="{cpu_y(target)}"/>'
             f'<text x="{L + pw - 4}" y="{cpu_y(target) - 10}" text-anchor="end">목표 {target}%</text>')
    g.append(f'<text class="lbl" x="{L}" y="{pod_top - 16}">Pod 수</text>')
    for v in range(0, pod_max + 1):
        g.append(f'<line class="grid" x1="{L}" x2="{L + pw}" y1="{pod_y(v)}" y2="{pod_y(v)}"/>'
                 f'<text x="{L - 12}" y="{pod_y(v) + 6}" text-anchor="end">{v}</text>')
    g.append(f'<line class="tgt" x1="{L}" x2="{L + pw}" y1="{pod_y(pod_min)}" y2="{pod_y(pod_min)}"/>')
    base = pod_top + pod_h
    for t in x_ticks:
        g.append(f'<text x="{x(t)}" y="{base + 30}" text-anchor="middle">{t[:5]}</text>')
    lines = []
    for s in series:
        pts = [(x(t), cpu_y(v)) for t, v in s["rows"]]
        lines.append(f'<path d="{step_path(pts)}" fill="none" stroke="{s["color"]}" stroke-width="{s.get("width", 4)}" '
                     f'stroke-linejoin="round"/>')
    pts = [(x(t), pod_y(v)) for t, v in pods_rows]
    lines.append(f'<path d="{step_path(pts)}" fill="none" stroke="{pod_color}" stroke-width="5" stroke-linejoin="round"/>')
    for i, (t, v) in enumerate(pods_rows):
        if i == 0 or v != pods_rows[i - 1][1]:
            lines.append(f'<circle cx="{x(t):.1f}" cy="{pod_y(v):.1f}" r="7" fill="{pod_color}"/>'
                         f'<text x="{x(t) + 12:.1f}" y="{pod_y(v) - 12:.1f}" style="fill:{pod_color};font-weight:700">{v}</text>')
    for b0, b1, fill, label, at in bands:
        g.append(f'<g class="rv" data-at="{at:.2f}"><rect x="{x(b0):.1f}" y="{T}" width="{x(b1) - x(b0):.1f}" '
                 f'height="{base - T}" fill="{fill}"/><text x="{(x(b0) + x(b1)) / 2:.1f}" y="{base - 14}" text-anchor="middle" '
                 f'style="fill:var(--text);font-family:var(--font);font-weight:700">{esc(label)}</text></g>')
    clip = (f'<clipPath id="{cid}"><rect class="wipe" x="{L - 10}" y="0" width="0" height="{h}" '
            f'data-w="{pw + 40}" data-at="{wipe_at:.2f}" data-dur="{wipe_dur:.2f}"/></clipPath>')
    svg = (f'<svg width="{w}" height="{h}"><defs>{clip}</defs>{"".join(g)}'
           f'<g clip-path="url(#{cid})">{"".join(lines)}</g></svg>')
    return svg, f"left:{left}px;top:{top}px;width:{w}px;height:{h}px"


def path_arrow(points, at, color="var(--muted)", dash=False):
    d = ' stroke-dasharray="8 8"' if dash else ""
    pts = " ".join(f"{x},{y}" for x, y in points)
    return (f'<g class="rv" data-at="{at:.2f}"><polyline points="{pts}" fill="none" stroke="{color}" stroke-width="3"'
            f'{d} stroke-linejoin="round" marker-end="url(#ah)"/></g>')


# 원본: load-test/results/oci-hpa-watch.txt (HPA가 본 CPU 사용률)과 oci-pods-watch.txt (준비된 server Pod 수)
HPA_CPU = [("04:00:43", 4), ("04:01:01", 5), ("04:01:16", 26), ("04:01:31", 98), ("04:01:46", 231),
           ("04:02:01", 168), ("04:02:16", 171), ("04:02:31", 169), ("04:02:46", 171), ("04:03:01", 223),
           ("04:03:16", 158), ("04:03:31", 159), ("04:03:46", 167), ("04:04:01", 158), ("04:04:16", 152),
           ("04:04:31", 158), ("04:04:46", 152), ("04:05:01", 115), ("04:05:16", 46), ("04:05:31", 1),
           ("04:07:01", 2), ("04:09:01", 2), ("04:10:16", 2), ("04:11:46", 1), ("04:12:00", 1)]
READY_PODS = [("04:00:43", 2), ("04:02:37", 3), ("04:02:40", 4), ("04:10:17", 2), ("04:12:00", 2)]


# ---------- 장면 ----------

def s0():
    S = Cues(0)
    st = S.st
    return f"""
      <div class="hero">
        <div class="eyebrow">Web Broadcast ⑦</div>
        <h1 class="logo" style="font-size:88px">OCI 단일 서버<br>오토스케일</h1>
        {rv(S[1], "tagline", "Docker Compose 운영을 K3s로 옮기고,<br>부하에 따라 API 서버가 늘고 준다")}
        <div class="hero-row">{"".join(rv(S[2] + i * 0.15, "chip", t, tag="span") for i, t in enumerate(["출발점", "K3s를 고른 이유", "바뀐 구조", "HPA 계산", "늘고 주는 과정"]))}</div>
      </div>
      <div class="pods-hero">
        {rv(st + 0.5, "pod-row", '<span class="lbl">API 서버</span><div class="pod">Pod</div><div class="pod">Pod</div>'
            + rv(S[1] + 0.9, "pod", "Pod", out=S[2] + 3.2) + rv(S[1] + 1.3, "pod", "Pod", out=S[2] + 2.8))}
        {rv(S[1] + 2.0, "badge accent", "HPA · CPU 60% 기준 · 2~4개")}
        {rv(S[1] + 2.4, "badge", "OCI A1 · 2 OCPU · 12GB · arm64 · 노드 1대")}
      </div>
    """


def s1():
    S = Cues(1)
    nodes = (node(100, 430, 240, 130, S[3], "인터넷", "HTTPS 443", "plain")
             + node(430, 420, 300, 150, S[3] + 0.4, "Caddy", "호스트 · 인증서 · 경로 분배", "host"))
    compose = rv(S[3] + 0.8, "box before",
                 '<div class="box-h">Docker Compose <small>compose.yaml + compose.prod.yaml</small></div><div class="part-row">'
                 + rv(S[4], "piece", "<b>API 서버</b><small>×1 · :8180</small>")
                 + rv(S[4] + 0.3, "piece", "<b>변환 워커</b><small>×1</small>")
                 + rv(S[4] + 0.6, "piece", "<b>PostgreSQL</b><small>×1</small>")
                 + rv(S[4] + 0.9, "piece", "<b>MediaMTX</b><small>×1 · :8189</small>") + "</div>",
                 style="left:830px;top:380px;width:990px")
    arrows = [arrow(345, 495, 422, 495, S[3] + 0.4), arrow(735, 495, 822, 495, S[3] + 0.8)]
    return f"""
      {header("출발점", 1, "Docker Compose로 운영하던 live.duse.dev", S.st)}
      {tag(S[1], "OCI 도쿄 · VM.Standard.A1.Flex · Ubuntu 24.04", "", "left:100px;top:210px")}
      {tag(S[2], "CPU 2개 · 메모리 12GB · arm64", "", "left:100px;top:280px")}
      {canvas(arrows, nodes)}
      {compose}
      {rv(S[5], "card accent-card", '<div class="card-h">앞 단계(⑤)에서 끝낸 것</div>세션 · 데이터는 PostgreSQL, 파일은 공유 볼륨<br>'
          '<span class="muted">Docker Desktop 쿠버네티스에서 HPA로 API 서버 2 → 4 → 2 확인</span>',
          style="position:absolute;left:100px;top:660px;width:980px")}
      {rv(S[6], "badge danger", "남은 일: 운영 서버에 적용", style="position:absolute;left:100px;top:840px;font-size:28px")}
    """


COMPOSE_PROD = [
    ("# compose.prod.yaml (운영 덮어쓰기, 이전한 뒤 삭제)", "c"),
    ("server:", ""),
    ("  restart: unless-stopped", ""),
    ("  ports: !override", ""),
    ('    - "127.0.0.1:8180:8180"', "hl"),
    ("", ""),
    ("# 수를 바꾸는 방법은 사람이 직접", "c"),
    ("$ docker compose up -d --scale server=3", ""),
]


def s2():
    S = Cues(2)
    code = "".join(f'<div class="ln {c}">{esc(t) or "&nbsp;"}</div>' for t, c in COMPOSE_PROD)
    code_card = rv(S[0] + 0.3, "code", '<div class="code-h"><i></i><i></i><i></i><span>운영 설정 (요지)</span></div>'
                   f'<pre style="font-size:23px">{code}</pre>', style="position:absolute;left:100px;top:200px;width:860px")
    probs = [
        (S[1], "1", "지표를 보고 수를 바꾸는 기능이 없다", "늘리고 줄이려면 사람이 --scale을 실행"),
        (S[3], "2", "고정 포트 8180은 컨테이너 하나만", "같은 설정으로 늘리면 호스트 포트가 겹친다"),
        (S[4], "3", "준비된 컨테이너만 골라 주는 장치가 없다", "Caddy가 DNS로 새 컨테이너를 찾을 수는 있지만, 준비 상태로 거르지는 못한다"),
    ]
    cards = "".join(rv(a, "problem", f"<span>{n}</span><b>{esc(t)}</b><small>{esc(s)}</small>") for a, n, t, s in probs)
    return f"""
      {header("출발점", 2, "Compose로는 왜 오토스케일이 안 되나", S.st)}
      {code_card}
      <div class="problems">{cards}</div>
    """


OPTS = [
    ("CPU 지표로 자동 확장",
     [("no", "없음", "replicas를 사람이 정함"), ("no", "없음", "복제본 · 내부 LB는 있음"), ("yes", "HPA", "autoscaling/v2"), ("yes", "HPA", "autoscaling/v2")]),
    ("서버 한 대에 올릴 부담",
     [("yes", "가벼움", "Docker만"), ("yes", "가벼움", "Docker만"), ("mid", "무거움", "etcd · 제어부가 각각 따로 돎"), ("yes", "가벼움", "실행 파일 하나")]),
    ("직접 설치할 것",
     [("yes", "—", ""), ("yes", "—", ""), ("mid", "많음", "네트워크 · 지표 · LB · 저장소"), ("yes", "거의 없음", "기본 포함 · 필요 없는 건 끔")]),
    ("⑤ 매니페스트 재사용",
     [("no", "불가", "Compose 파일 따로"), ("no", "불가", "Stack 파일 따로"), ("yes", "가능", "표준 쿠버네티스 API"), ("yes", "가능", "표준 쿠버네티스 API")]),
]


def s3():
    S = Cues(3)
    col_at = [S[0] + 0.3, S[1], S[2], S[4]]
    head = '<div class="oh"></div>' + "".join(
        rv(col_at[i], "oh" + (" ok-col" if i == 3 else ""), name)
        for i, name in enumerate(["Docker Compose", "Docker Swarm", "쿠버네티스 (kubeadm)", "K3s"]))
    body = ""
    for r, (k, cells) in enumerate(OPTS):
        body += rv(S[0] + 0.5 + r * 0.25, "k", esc(k))
        for i, (cls, b, small) in enumerate(cells):
            body += rv(col_at[i] + 0.3 + r * 0.2, "c", f'<b class="{cls}">{esc(b)}</b><small>{esc(small)}</small>')
    return f"""
      {header("K3s 선택", 3, "서버 한 대에서 쓸 수 있는 선택지", S.st)}
      <div class="opts">{head}{body}</div>
      {rv(S[4] + 0.6, "pick", "", style="left:1460px;top:198px;width:365px;height:556px")}
      {tag(S[3], "CPU 2개짜리 서버 한 대에는 무겁고 손이 많이 간다", "", "left:1065px;top:780px")}
      {tag(S[5], "MicroK8s · k0s: LB · 볼륨은 따로 켜거나 설치 / K3s: 기본으로 켜져 있고 Traefik은 옵션 하나로 끔", "accent", "left:100px;top:840px")}
    """


def s4():
    S = Cues(4)
    reasons = [
        (S[1], "1", "실행 파일 하나", "설치 · 업데이트 · 삭제가 바이너리 하나 단위"),
        (S[3], "2", "제어부와 kubelet이 한 프로세스", "API 서버 · 스케줄러 · 컨트롤러 · kubelet이 k3s server 안에"),
        (S[5], "3", "etcd 대신 SQLite", "노드가 하나일 때 기본 저장소 · 파일 하나"),
        (S[6], "4", "필요한 부품 기본 포함", "Metrics Server · ServiceLB · local-path · CoreDNS"),
        (S[7], "5", "arm64 · 표준 쿠버네티스 API", "로컬(⑤)에서 만든 매니페스트를 거의 그대로"),
    ]
    cards = "".join(rv(a, "reason", f"<span>{n}</span><b>{esc(t)}</b><small>{esc(s)}</small>") for a, n, t, s in reasons)
    stats = (rv(S[2], "stat", '<span class="big ok">71MB</span><small>/usr/local/bin/k3s 실행 파일</small>')
             + rv(S[4], "stat", '<span class="big ok">약 663MiB</span><small>k3s server 프로세스 메모리 · 전체 12GB의 약 5.6%</small>')
             + rv(S[5] + 0.5, "stat", '<span class="big ok">state.db</span><small>/var/lib/rancher/k3s/server/db/</small>'))
    return f"""
      {header("K3s 선택", 4, "K3s가 가벼운 이유", S.st)}
      {rv(S[0], "badge accent", "CNCF 적합성 인증 경량 쿠버네티스 배포판", style="position:absolute;left:1240px;top:110px;font-size:24px")}
      <div class="reasons">{cards}</div>
      <div class="stat-col" style="left:1240px;top:200px;width:580px">
        {rv(S[2] - 0.2, "badge", "이 서버에서 직접 확인한 값")}
        {stats}
      </div>
    """


def s5():
    S = Cues(5)
    k3s = rv(S[0] + 0.3, "box k3s", '<div class="box-h">K3s <small>노드 1대 · v1.37.2</small></div>',
             style="left:470px;top:360px;width:1350px;height:520px")
    server = rv(S[4], "box server", '<div class="box-h">API 서버 <small>Deployment · HPA 2~4</small></div>' + pods(2, ghost=2),
                style="left:870px;top:430px;width:520px")
    nodes = (node(100, 210, 260, 110, S[1], "인터넷", "HTTPS 443", "plain")
             + node(100, 400, 260, 130, S[1] + 0.4, "Caddy", "호스트 · HTTPS", "host")
             + node(520, 430, 270, 130, S[3], "ServiceLB", "127.0.0.1:8180 · 8888 · 8889", "k3s")
             + node(1450, 430, 340, 96, S[6], "변환 워커 ×1", "고정", "worker")
             + node(1450, 546, 340, 96, S[6] + 0.3, "PostgreSQL ×1", "세션 · 데이터", "store")
             + node(1450, 662, 340, 96, S[6] + 0.6, "MediaMTX ×1", "hostPort 8189", "")
             + node(1560, 210, 260, 110, S[6] + 0.9, "WebRTC", "UDP · TCP 8189", "plain")
             + node(520, 790, 1270, 72, S[7], "VM 디스크 · local-path PVC", "postgres-data · media-data", "store"))
    arrows = [
        arrow(230, 325, 230, 392, S[1] + 0.4),
        arrow(365, 470, 512, 495, S[3]),
        arrow(795, 495, 862, 495, S[4], "", "var(--blue)"),
        path_arrow([(1690, 325), (1690, 380), (1808, 380), (1808, 710), (1798, 710)], S[6] + 0.9, "var(--live)"),
        arrow(1330, 640, 1330, 782, S[7], "", "var(--accent)", True),
        arrow(1620, 762, 1620, 782, S[7], "", "var(--accent)", True),
    ]
    return f"""
      {header("바뀐 구조", 5, "K3s 위의 live.duse.dev", S.st)}
      {k3s}
      {canvas(arrows, nodes)}
      {server}
      {tag(S[2], "Traefik 끔 · 80/443은 Caddy", "", "left:100px;top:560px")}
      {tag(S[4] + 0.6, "readinessProbe를 통과한 Pod에만 요청", "accent", "left:870px;top:650px")}
      {tag(S[5], "HPA · CPU 60% · 최소 2 · 최대 4", "", "left:870px;top:715px")}
    """


def s6():
    S = Cues(6)
    steps = [
        ("VM에서", "install.sh", ["K3s 설치 · Traefik 끔", "iptables: 파드 대역 허용"]),
        ("VM에서", "secrets.sh", ["서버의 .env → Secret", "저장소에는 비밀 값 없음"]),
        ("맥에서", "deploy.sh", ["arm64 이미지 빌드", "k3s ctr images import", "kubectl apply · overlays/oci"]),
        ("VM에서 · 한 번", "migrate-from-compose.sh", ["pg_dump → pg_restore", "업로드 파일 138MB → PVC"]),
    ]
    cards = "".join(rv(S[1] + i * 0.45, "step4", f'<span class="where">{esc(w)}</span><code>{esc(n)}</code><ul>'
                       + "".join(f"<li>{li}</li>" for li in items) + "</ul>") for i, (w, n, items) in enumerate(steps))
    return f"""
      {header("바뀐 구조", 6, "옮긴 과정", S.st)}
      <div class="steps4 short">{cards}</div>
      {rv(S[2], "stat", '<span class="big ok">방송 6 · 동영상 1</span><small>옮긴 뒤 같은 주소에서 그대로</small>',
          style="position:absolute;left:100px;top:490px;width:820px")}
      {rv(S[2] + 2.5, "stat", '<span class="big">Docker 제거</span><small>이제 서버의 컨테이너 실행 환경은 K3s 하나</small>',
          style="position:absolute;left:1000px;top:490px;width:820px")}
    """


def s7():
    S = Cues(7)
    nodes = (node(100, 200, 330, 120, S[1], "API 서버 Pod", "실제 CPU 사용량", "server")
             + node(540, 200, 330, 120, S[1] + 0.4, "Metrics Server", "kubelet에서 수집 · K3s 기본", "k3s")
             + node(980, 200, 330, 120, S[1] + 0.8, "HPA", "약 15초마다 계산", "accent")
             + node(1420, 200, 400, 120, S[1] + 1.2, "Deployment", "replicas 2 → 4", "server"))
    arrows = [arrow(435, 260, 532, 260, S[1] + 0.4), arrow(875, 260, 972, 260, S[1] + 0.8),
              arrow(1315, 260, 1412, 260, S[1] + 1.2)]
    util = rv(S[2], "card", '<div class="card-h">사용률 = 사용량 ÷ 요청량</div>'
              '<div class="eq">요청량 <b>250m</b> 기준</div>'
              '<div class="eq"><b>150m</b> 사용 → <b class="ok">60%</b> <span class="muted">· 목표</span></div>'
              + rv(S[3], "eq", '<b>1000m</b> (코어 하나) → <b class="sv">400%</b> <span class="muted">· 한도 1코어라 최대</span>'),
              style="position:absolute;left:100px;top:380px;width:760px")
    formula = rv(S[4], "card accent-card", '<div class="card-h">필요한 Pod 수</div>'
                 '<div class="formula">⌈ 현재 수 × 현재 사용률 ÷ 목표 60% ⌉</div>'
                 + rv(S[5], "eq", '04:01:31 · 2개 · 98% → ⌈2 × 98 ÷ 60⌉ = ⌈3.27⌉ = <b class="sv">4</b>')
                 + rv(S[8], "eq", '4개 · 152~223% → ⌈10.1~14.9⌉ = 11~15 → <b class="sv">최대 4</b>'),
                 style="position:absolute;left:940px;top:380px;width:880px")
    return f"""
      {header("오토스케일", 7, "HPA는 몇 개를 정하나", S.st)}
      {canvas(arrows, nodes)}
      {util}
      {formula}
      {rv(S[6], "badge accent", "늘릴 때: 안정화 0초 · 15초마다 최대 max(2배, +4개) (기본값)",
          style="position:absolute;left:100px;top:650px;font-size:26px")}
    """


def s8():
    S = Cues(8)
    px = 1720 / 2000
    segs = [("sys", 0, 200, "시스템", "200m", S[2]), ("db", 200, 100, "DB", "100m", S[2] + 0.3),
            ("mtx", 300, 100, "미디어", "100m", S[2] + 0.6), ("wk", 400, 500, "변환 워커", "500m", S[2] + 0.9)]
    segs += [("sv", 900 + i * 250, 250, f"API 서버 {i + 1}", "250m", S[3] + i * 0.35) for i in range(4)]
    bar = "".join(rv(a, f"seg {c}", f"{esc(t)}<small>{v}</small>", style=f"left:{x * px:.1f}px;width:{w * px:.1f}px")
                  for c, x, w, t, v, a in segs)
    ticks = "".join(f'<span style="left:{v * px:.1f}px">{v}m</span>' for v in (0, 500, 1000, 1500, 2000))
    return f"""
      {header("오토스케일", 8, "최대 Pod 수 4개의 근거", S.st)}
      {tag(S[1], "노드의 할당 가능 CPU 2000m · 요청량 합이 넘으면 새 Pod는 Pending", "", "left:100px;top:185px")}
      {rv(S[1] + 0.4, "bar", bar)}
      {rv(S[1] + 0.4, "ticks", ticks)}
      {rv(S[2] + 1.4, "card", '<div class="card-h">API 서버 몫 (시험 당시)</div>2000m − 900m = <b>1100m</b>'
          '<br><span class="muted">250m × 4 = 1000m → 최대 4개 · 5개(1250m)는 들어가지 않음</span>',
          style="position:absolute;left:100px;top:450px;width:820px")}
      {rv(S[4], "stat", '<span class="big server">1900m · 95%</span><small>서버 4개일 때 실제 노드 요청량 (kubectl describe node)</small>',
          style="position:absolute;left:1000px;top:450px;width:820px")}
      {rv(S[5], "card warn", '<div class="card-h">변환 워커는 1개 고정</div>워커 2개면 500m이 더 필요 → 서버 4개가 들어갈 자리가 없다'
          '<br><span class="muted">로컬(⑤)은 워커 1~2개 HPA · 운영은 오버레이로 1개</span>',
          style="position:absolute;left:100px;top:680px;width:1720px")}
    """


def s9():
    S = Cues(9)
    W, H, L, B, T = 820, 470, 90, 400, 70
    pw = W - L - 40
    x = lambda s: L + s / 230 * pw
    y = lambda v: B - v / 20 * (B - T)
    pts = f"M{x(0)},{y(0)} L{x(30)},{y(20)} L{x(210)},{y(20)} L{x(230)},{y(0)}"
    grid = "".join(f'<line class="grid" x1="{L}" x2="{L + pw}" y1="{y(v)}" y2="{y(v)}"/>'
                   f'<text x="{L - 12}" y="{y(v) + 6}" text-anchor="end">{v}</text>' for v in (0, 5, 10, 15, 20))
    ticks = "".join(f'<text x="{x(s)}" y="{B + 34}" text-anchor="middle">{lbl}</text>'
                    for s, lbl in ((0, "0:00"), (30, "0:30"), (210, "3:30"), (230, "3:50")))
    stage = (f'<svg width="{W}" height="{H}"><defs><clipPath id="k6"><rect class="wipe" x="{L - 6}" y="0" width="0" '
             f'height="{H}" data-w="{pw + 12}" data-at="{S[2]:.2f}" data-dur="3.6"/></clipPath></defs>'
             f'<text class="lbl" x="{L}" y="44">가상 사용자 수</text>{grid}{ticks}'
             f'<g clip-path="url(#k6)"><path d="{pts}" fill="rgba(77,163,255,.14)" stroke="var(--blue)" stroke-width="5"/></g></svg>')
    load = rv(S[3], "card", '<div class="card-h">부하용 · 매 반복</div>'
              + req("GET", "/api/auth/me", "CSRF 토큰") + req("POST", "/api/auth/login", "bcrypt · CPU 많이 씀")
              + req("GET", "/api/broadcasts") + req("GET", "/api/videos"))
    state = rv(S[4], "card accent-card", '<div class="card-h">상태 확인용 · 세션 쿠키 하나로</div>'
               + req("GET", "/api/auth/me", "로그인 유지") + req("GET", "/api/broadcasts/{id}", "방송 유지")
               + req("GET", "/api/broadcasts/{id}/comments", "댓글 유지"))
    return f"""
      {header("결과", 9, "부하 시험 조건", S.st)}
      {rv(S[1], "chart", stage, style="left:100px;top:210px;width:820px;height:470px")}
      <div class="iter">{load}{state}</div>
      {tag(S[1] + 0.6, "맥 → https://live.duse.dev → Caddy → K3s · BASE_URL=… VUS=20 HOLD=3m load-test/run.sh", "accent", "left:100px;top:730px")}
    """


def s10():
    S = Cues(10)
    svg, style = chart("c10", 100, 200, 1180, 650, "04:00:40", "04:12:00",
                       [{"rows": HPA_CPU, "color": "var(--blue)"}],
                       READY_PODS, "var(--blue)", 4, 2, 60,
                       ["04:01:00", "04:03:00", "04:05:00", "04:07:00", "04:09:00", "04:11:00"],
                       S[1], S[3] + 2.5 - S[1], "HPA가 본 API 서버 CPU 사용률 (요청량 250m 대비)",
                       cpu_max=250, cpu_ticks=(0, 50, 100, 150, 200, 250),
                       bands=[("04:01:31", "04:02:40", "rgba(255,200,61,.16)", "늘어나는 1분", S[5]),
                              ("04:05:16", "04:10:16", "rgba(0,214,143,.12)", "줄어드는 5분", S[5] + 0.8)])
    stats = (rv(S[1] + 0.3, "stat", '<span class="big server">2개 · 4%</span><small>부하 전 · 최소 Pod 수</small>')
             + rv(S[2] + 0.6, "stat", '<span class="big server">4개</span><small>사용률이 목표 60%를 넘자 최대까지</small>')
             + rv(S[3] + 0.6, "stat", '<span class="big ok">다시 2개</span><small>부하가 끝나고 몇 분 뒤</small>'))
    return f"""
      {header("결과", 10, "API 서버 2 → 4 → 2", S.st)}
      {rv(S[0] + 0.3, "chart", svg, style=style)}
      <div class="stat-col" style="left:1320px;top:200px;width:500px">{stats}</div>
      {tag(S[4], "kubectl get nodes: 작업 전 · 중 · 후 모두 duse-server 1대 · 아래 선은 준비된 Pod 수", "", "left:100px;top:870px")}
    """


def gantt_x(t, t0, t1, L, W):
    return L + (sec(t) - sec(t0)) / (sec(t1) - sec(t0)) * W


def s11():
    S = Cues(11)
    t0, t1, L, W = "04:01:25", "04:02:50", 330, 1380
    gx = lambda t: gantt_x(t, t0, t1, L, W)
    rows = [("기존 Pod 1", [("04:01:25", "04:02:50", "ready", "요청 받음", S[0])]),
            ("기존 Pod 2", [("04:01:25", "04:02:50", "ready", "요청 받음", S[0])]),
            ("새 Pod · xs929", [("04:01:31", "04:01:32", "create", "", S[1]), ("04:01:32", "04:02:37", "boot", "시작 중 · 0/1 · 요청 없음", S[2]),
                                ("04:02:37", "04:02:50", "ready", "", S[2] + 0.6)]),
            ("새 Pod · pwnwc", [("04:01:31", "04:01:32", "create", "", S[1] + 0.2), ("04:01:32", "04:02:40", "boot", "시작 중 · 0/1 · 요청 없음", S[2] + 0.2),
                                ("04:02:40", "04:02:50", "ready", "", S[2] + 0.8)])]
    top0, rh = 275, 88
    out = ""
    for i, (name, segs) in enumerate(rows):
        y = top0 + i * rh
        first = segs[0][4]
        out += rv(first, "g-lbl", esc(name), style=f"top:{y}px")
        for a, b, cls, label, at in segs:
            x1, x2 = gx(a), gx(b)
            out += rv(at, f"g-seg {cls}", esc(label), style=f"left:{x1:.1f}px;top:{y}px;width:{max(6, x2 - x1):.1f}px")
    marks = [("04:01:31", "HPA 결정 · Pod 생성 04:01:31", S[0], "left:10px"), ("04:02:37", "준비 66초 · 69초", S[2] + 0.6, "left:auto;right:10px"),
             ("04:02:40", "", S[2] + 0.8, "left:10px")]
    for t, label, at, pos in marks:
        out += rv(at, "g-mark", f"<span style='top:0;{pos}'>{esc(label)}</span>", style=f"left:{gx(t):.1f}px")
    axis = "".join(f'<span style="left:{gx(t):.1f}px">{t}</span>' for t in ("04:01:30", "04:02:00", "04:02:30"))
    return f"""
      {header("결과", 11, "늘어나는 1분", S.st)}
      <div class="gantt">{out}<div class="g-axis">{axis}</div></div>
      {rv(S[1], "badge", "스케줄 · 컨테이너 실행 1초", style="position:absolute;left:100px;top:180px;font-size:22px")}
      {rv(S[4], "card", '<div class="card-h">Service가 요청을 보내는 Pod</div>readinessProbe 통과한 Pod만 · 2개 → 3개 → 4개',
          style="position:absolute;left:100px;top:700px;width:820px")}
      {tag(S[5], "이 1분의 사용률 = 준비된 기존 2개만의 평균 → 231%까지", "", "left:100px;top:850px")}
      {rv(S[6], "stat", '<span class="big ok">실패 0</span><small>새 Pod가 준비되는 동안에도</small>',
          style="position:absolute;left:960px;top:700px;width:380px")}
      {rv(S[7], "card accent-card", '<div class="card-h">결정 ≠ 도움</div>새 Pod가 준비된 뒤부터 효과<br>'
          + rv(S[8], "muted", "최소 2개가 이 틈을 버틴다", tag="span"),
          style="position:absolute;left:1380px;top:700px;width:440px")}
    """


# 원본: oci-hpa-watch.txt. 계산값 = min(4, max(2, ⌈Pod 수 × 사용률 ÷ 60⌉)), Pod 수는 그 시각의 REPLICAS
DOWN_RECS = [("04:04:31", 158, 4), ("04:04:46", 152, 4), ("04:05:01", 115, 4), ("04:05:16", 46, 4), ("04:05:31", 1, 2),
             ("04:06:01", 2, 2), ("04:06:31", 3, 2), ("04:07:01", 2, 2), ("04:08:16", 1, 2), ("04:08:46", 2, 2),
             ("04:09:46", 1, 2), ("04:10:16", 2, 2), ("04:10:31", 2, 2), ("04:10:46", 3, 2)]


def s12():
    S = Cues(12)
    t0, t1, L, W = "04:04:20", "04:11:00", 150, 1620
    gx = lambda t: L + (sec(t) - sec(t0)) / (sec(t1) - sec(t0)) * (W - 50)
    g = []
    ry, py = 110, 290
    g.append(f'<text class="lbl" x="0" y="{ry - 60}">HPA 계산값 (kubectl get hpa -w가 출력한 시각만)</text>')
    for t, cpu, rec in DOWN_RECS:
        at = S[1] if t <= "04:05:16" else (S[2] if t == "04:05:31" else S[2] + 0.5)
        col = "var(--blue)" if rec == 4 else "var(--accent)"
        g.append(f'<g class="rv" data-at="{at:.2f}"><circle cx="{gx(t):.1f}" cy="{ry}" r="22" fill="none" stroke="{col}" stroke-width="3"/>'
                 f'<text x="{gx(t):.1f}" y="{ry + 8}" text-anchor="middle" style="fill:{col};font-weight:700;font-size:22px">{rec}</text></g>')
    x1, x2 = gx("04:05:16") - 30, gx("04:10:16") + 30
    g.append(f'<g class="rv" data-at="{S[3]:.2f}"><rect x="{x1:.1f}" y="{ry - 40}" width="{x2 - x1:.1f}" height="80" rx="14" '
             f'fill="rgba(0,214,143,.07)" stroke="var(--accent)" stroke-width="2" stroke-dasharray="8 6"/>'
             f'<text x="{(x1 + x2) / 2:.1f}" y="{ry + 70}" text-anchor="middle" style="fill:var(--accent);font-weight:700;font-size:20px;font-family:var(--font)">'
             f'축소 안정화 5분: 이 안에 4가 있으면 4를 따른다</text></g>')
    g.append(f'<text class="lbl" x="0" y="{py - 50}">실제 Pod 수</text>')
    yv = lambda v: py + 80 - v * 30
    d = f"M{gx(t0):.1f},{yv(4):.1f} H{gx('04:10:16'):.1f}"
    g.append(f'<g class="rv" data-at="{S[1]:.2f}"><path d="{d}" fill="none" stroke="var(--blue)" stroke-width="5"/>'
             f'<text x="{gx(t0) + 8:.1f}" y="{yv(4) - 12:.1f}" style="fill:var(--blue);font-weight:700">4</text></g>')
    g.append(f'<g class="rv" data-at="{S[5]:.2f}"><path d="M{gx("04:10:16"):.1f},{yv(4):.1f} V{yv(2):.1f} H{gx(t1):.1f}" fill="none" '
             f'stroke="var(--blue)" stroke-width="5"/><circle cx="{gx("04:10:16"):.1f}" cy="{yv(2):.1f}" r="7" fill="var(--blue)"/>'
             f'<text x="{gx("04:10:16") + 12:.1f}" y="{yv(2) - 12:.1f}" style="fill:var(--blue);font-weight:700">2 · 04:10:16</text></g>')
    for t in ("04:05:00", "04:06:00", "04:07:00", "04:08:00", "04:09:00", "04:10:00"):
        g.append(f'<text x="{gx(t):.1f}" y="{py + 130}" text-anchor="middle">{t[:5]}</text>')
    svg = f'<svg width="1720" height="460">{"".join(g)}</svg>'
    return f"""
      {header("결과", 12, "줄어드는 5분", S.st)}
      <div class="chart plain" style="left:100px;top:190px;width:1720px;height:460px">{svg}</div>
      {rv(S[1], "card", '<div class="card-h">04:05:16 · 사용률 46% (목표 아래)</div>⌈4 × 46 ÷ 60⌉ = ⌈3.07⌉ = <b class="sv">4</b>',
          style="position:absolute;left:100px;top:690px;width:560px")}
      {rv(S[2], "card", '<div class="card-h">04:05:31 · 사용률 1%</div>⌈4 × 1 ÷ 60⌉ = 1 → 최소 <b class="ok">2</b>',
          style="position:absolute;left:690px;top:690px;width:520px")}
      {rv(S[6], "card accent-card", '<div class="card-h">왜 기다리나</div>바로 줄이면, 부하가 다시 올 때 또 1분'
          + rv(S[7], "muted", "<br>로컬(⑤) 60초 · 운영 기본 300초", tag="span"),
          style="position:absolute;left:1240px;top:690px;width:580px")}
    """


def s13():
    S = Cues(13)
    cells = [
        (S[1], "ok", "5,796 / 5,796", "로그인 · 방송 · 댓글 상태 확인 통과"),
        (S[2], "ok", "0 / 13,528", "실패한 요청"),
        (S[3], "server", "101ms", "응답 시간 중앙값"),
        (S[3] + 0.6, "server", "1.09s", "응답 시간 95% 지점"),
        (S[4], "", "8.9MB", "k6가 받은 데이터(≈ 서버 송신) · 무료 한도 월 10TB"),
        (S[5], "ok", "43초", "live-off → live-on 뒤 다시 응답 · 데이터 그대로"),
    ]
    grid = "".join(rv(a, "stat", f'<span class="big {c}">{esc(b)}</span><small>{esc(s)}</small>') for a, c, b, s in cells)
    return f"""
      {header("결과", 13, "상태 유지와 응답", S.st)}
      <div class="statgrid">{grid}</div>
      {tag(S[0] + 0.5, "k6 요약 · load-test/results/oci-k6.txt", "", "left:100px;top:700px")}
    """


def s14():
    S = Cues(14)
    items = [
        (S[1], "노드 하나 = CPU 2개", "4개 모두 준비된 뒤에도 요청량 대비 약 150~220% · 사실상 CPU 2개를 다 씀", "", S[2]),
        (S[3], "워커 CPU 한도 1코어 시험 → 되돌림", "변환 86초 → 154초 · 변환 중 로그인 중앙값 297 → 273ms로 거의 같음", "", None),
        (S[4], "VM이 멈추면 전부 멈춘다", "모든 Pod · DB · MediaMTX · Caddy가 같은 VM에 있다", "Pod 장애는 Deployment가 다시 띄우지만, VM 장애는 막지 못한다", S[5]),
        (S[6], "자동 백업이 없다", "부트 볼륨이 손상되면 DB와 영상 파일이 함께 사라진다", "", None),
        (S[7], "서버 4개면 남는 CPU 요청량 50m", "같은 VM에 short-url이 들어와 서버 4개일 때 1950m / 2000m", "서비스를 더 올리면 maxReplicas도 줄인다", S[7] + 1.5),
        (S[8], "더 키우려면", "VM Shape를 키우거나 노드를 추가", "노드가 늘면 ReadWriteOnce 대신 공유 스토리지", S[8] + 1.2),
    ]
    out = ""
    for a, b, small, nxt, na in items:
        inner = f"<b>{esc(b)}</b><small>{esc(small)}</small>"
        if nxt:
            inner += rv(na, "next", "→ " + esc(nxt))
        out += rv(a, "limit", inner)
    return f"""
      {header("정리", 14, "한계", S.st)}
      <div class="limits six">{out}</div>
    """


def s15():
    S = Cues(15)
    rows = [
        (S[1], "서버 수", "사람이 --scale로 정함", "HPA가 CPU를 보고 2~4개"),
        (S[2], "요청 분배", "고정 포트 8180 · 컨테이너 하나", "Service가 준비된 Pod에만"),
        (S[3], "로컬 → 운영", "로컬은 쿠버네티스, 운영은 Compose로 따로", "같은 매니페스트 + oci 오버레이"),
        (S[4], "사용자 입장", "https://live.duse.dev", "같은 주소 · 바뀐 것 없음"),
    ]
    # 마지막 인사가 나오면 표를 치워 겹치지 않게 한다
    body = "".join(rv(a, "cmp-r", f'<div class="k"><span>{i + 1}</span>{esc(k)}</div><div class="b">{esc(b)}</div>'
                      f'<div class="a">{esc(af)}</div>', out=S[5]) for i, (a, k, b, af) in enumerate(rows))
    return f"""
      {header("정리", 15, "Compose에서 K3s로", S.st)}
      <div class="cmp">
        {rv(S[0] + 0.3, "cmp-h", '<div></div><div class="b">Docker Compose</div><div class="a">K3s · HPA</div>', out=S[5])}
        {body}
      </div>
      {rv(S[5], "outro", '<div class="eyebrow">Web Broadcast</div><h1 class="logo">OCI 단일 서버 오토스케일</h1><p>감사합니다</p>')}
    """


# ---------- 조립 ----------

def subtitles():
    return "".join(
        f'<div id="sub{i}" class="clip sub" data-start="{s["start"]:.3f}" data-duration="{max(0.2, s["end"] - s["start"]):.3f}">'
        f'<span>{esc(s["text"])}</span></div>'
        for i, s in enumerate(SUBS))


CSS = SHARED_CSS.read_text() + (ROOT / "tools" / "k3s.css").read_text()
FONTS = """
@font-face { font-family: 'Apple SD Gothic Neo'; src: local('Apple SD Gothic Neo'), local('AppleSDGothicNeo-Regular'); font-weight: 400; }
@font-face { font-family: 'Apple SD Gothic Neo'; src: local('AppleSDGothicNeo-SemiBold'); font-weight: 600; }
@font-face { font-family: 'Apple SD Gothic Neo'; src: local('AppleSDGothicNeo-Bold'); font-weight: 700; }
@font-face { font-family: 'Apple SD Gothic Neo'; src: local('AppleSDGothicNeo-ExtraBold'); font-weight: 800; }
@font-face { font-family: 'JetBrainsMonoNL Nerd Font'; src: url('../assets/fonts/JetBrainsMonoNLNerdFont-Regular.ttf'); font-weight: 400; }
@font-face { font-family: 'JetBrainsMonoNL Nerd Font'; src: url('../assets/fonts/JetBrainsMonoNLNerdFont-Bold.ttf'); font-weight: 700; }
"""
GSAP = '<script src="https://cdn.jsdelivr.net/npm/gsap@3.15.0/dist/gsap.min.js"></script>'

SCENE_SCRIPT = """
<script>
(() => {
  const id = %(id)s, OFFSET = %(offset).3f, D = %(dur).3f;
  const root = document.querySelector('[data-composition-id="' + id + '"]');
  const tl = gsap.timeline({ paused: true });
  // 첫 장면은 첫 프레임(썸네일)부터 보이도록 서서히 나타나지 않는다
  if (OFFSET > 0) tl.fromTo(root.querySelector('.scene'), { opacity: 0 }, { opacity: 1, duration: 0.45, ease: 'power1.out' }, 0);
  tl.to(root.querySelector('.scene'), { opacity: 0, duration: 0.35, ease: 'power1.in' }, D - 0.35);
  root.querySelectorAll('.rv').forEach((el) => {
    const at = Math.max(0, +el.dataset.at - OFFSET);
    tl.fromTo(el, { opacity: 0, y: 22 }, { opacity: 1, y: 0, duration: 0.5, ease: 'power2.out' }, at);
    if (el.dataset.out) tl.to(el, { opacity: 0, duration: 0.2 }, Math.max(0, +el.dataset.out - OFFSET) - 0.2);
  });
  // 차트 선: 클립 사각형을 넓혀 왼쪽에서 오른쪽으로 그린다
  root.querySelectorAll('.wipe').forEach((el) => {
    const at = Math.max(0, +el.dataset.at - OFFSET);
    tl.fromTo(el, { attr: { width: 0 } }, { attr: { width: +el.dataset.w }, duration: +el.dataset.dur, ease: 'none' }, at);
  });
  window.__timelines = window.__timelines || {};
  window.__timelines[id] = tl;
})();
</script>"""

SCENE_FUNCS = [s0, s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11, s12, s13, s14, s15]
COMP = VIDEO / "compositions"
COMP.mkdir(exist_ok=True)
mounts = []
for f in SCENE_FUNCS:
    sid = int(f.__name__[1:])
    sc = SCENES[sid]
    cid = f"scene{sid}"
    doc = f"""<!doctype html>
<html lang="ko">
<head>
<meta charset="UTF-8">
{GSAP}
<style>{FONTS}{CSS}</style>
</head>
<body>
<div id="{cid}-root" data-composition-id="{cid}" data-width="1920" data-height="1080" data-duration="{sc['duration']:.3f}">
  <section class="scene">{f()}</section>
  {SCENE_SCRIPT % {'id': json.dumps(cid), 'offset': sc['start'], 'dur': sc['duration']}}
</div>
</body>
</html>
"""
    (COMP / f"{cid}.html").write_text(doc)
    mounts.append(f'<div id="{cid}" class="clip" data-composition-id="{cid}" data-composition-src="compositions/{cid}.html" '
                  f'data-start="{sc["start"]:.3f}" data-duration="{sc["duration"]:.3f}"></div>')

total = TL["total"]
page = f"""<!doctype html>
<html lang="ko" data-resolution="landscape">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=1920, height=1080">
{GSAP}
<style>{FONTS.replace("../assets", "assets")}{CSS}</style>
</head>
<body>
<div id="root" data-composition-id="main" data-start="0" data-duration="{total:.3f}" data-width="1920" data-height="1080">
  <audio id="narration" class="clip" src="assets/audio/narration.wav" data-start="0" data-duration="{total:.3f}"></audio>
  {''.join(mounts)}
  <div class="subs">{subtitles()}</div>
</div>
<script>
  const tl = gsap.timeline({{ paused: true }});
  document.querySelectorAll('.sub').forEach((el) => {{
    tl.fromTo(el, {{ opacity: 0 }}, {{ opacity: 1, duration: 0.12 }}, +el.dataset.start);
  }});
  window.__timelines = window.__timelines || {{}};
  window.__timelines["main"] = tl;
  tl.seek(0);
</script>
</body>
</html>
"""
(VIDEO / "index.html").write_text(page)
print(f"wrote index.html + {len(SCENE_FUNCS)} scenes", f"{total:.1f}s", len(SUBS), "subtitles")
