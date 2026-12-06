"""store/video/timeline.json과 캡처로 HyperFrames 컴포지션(video/index.html)을 만든다.

python3 store/tools/build_composition.py

화면 요소는 나레이션 문장이 시작하는 시각(Cues)에 맞춰 나타나고(data-at), 필요하면 사라진다(data-out).
캡처: video/assets/screens/*.png (tools/capture.mjs가 찍는다), 로고: video/assets/logos/ (README 참고). 둘 다 git에 없다.

사용자에게 받을 캡처(OPTIONAL)는 파일이 있으면 그 화면을, 없으면 "캡처 예정" 자리를 보여 준다.
파일을 넣고 이 스크립트만 다시 돌리면 바뀐다. 개인정보(실명, 이메일, 게시자 ID)는 넣기 전에 가린다.
"""

import html
import json
import re
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VIDEO = ROOT / "video"
ASSETS = VIDEO / "assets"
SCREENS = ASSETS / "screens"
SHARED_CSS = ROOT.parent / "tools" / "composition.css"
TL = json.loads((VIDEO / "timeline.json").read_text())
SCENES = {s["id"]: s for s in TL["scenes"]}
OUTRO_HOLD = 1.6
SCENES[max(SCENES)]["duration"] += OUTRO_HOLD
TL["total"] += OUTRO_HOLD
TL["subtitles"][-1]["end"] += OUTRO_HOLD
SUBS = TL["subtitles"]

# 사용자에게 받을 화면 (없으면 자리만)
OPTIONAL = {
    "win-sign-error": "Windows · 서명 없는 MSIX 설치 오류",
    "pc-restricted": "Partner Center · 제한된 기능(runFullTrust) 사유 칸",
    "pc-submission": "Partner Center · 패키지 올리기 (runFullTrust 경고)",
    "win-installed": "Windows · Store에서 설치한 0.1.5 (시작 메뉴 검색)",
}
HAVE = {k: (SCREENS / f"{k}.png").exists() for k in OPTIONAL}


def sentence_starts(scene):
    a, b = scene["start"], scene["start"] + scene["duration"]
    starts, new = [], True
    for s in SUBS:
        if a <= s["start"] < b:
            if new:
                starts.append(s["start"])
            new = s["text"].rstrip().endswith((".", "?", "!"))
    return starts


class Cues:
    """S[i]: i번째 문장 시작 시각(절대). S.end: 장면 끝."""

    def __init__(self, sid):
        self.scene = SCENES[sid]
        self.starts = sentence_starts(self.scene)

    def __getitem__(self, i):
        return self.starts[min(i, len(self.starts) - 1)]

    @property
    def st(self):
        return self.scene["start"]

    @property
    def end(self):
        return self.scene["start"] + self.scene["duration"]


def esc(t):
    return html.escape(t, quote=True)


def png_size(path):
    with open(path, "rb") as f:
        head = f.read(24)
    return struct.unpack(">II", head[16:24])


# ---------- 부품 ----------

def rv(at, cls="", inner="", style="", tag="div", out=None, extra=""):
    o = f' data-out="{out:.2f}"' if out is not None else ""
    return f'<{tag} class="rv {cls}" data-at="{at:.2f}"{o} style="{style}" {extra}>{inner}</{tag}>'


PART_COLOR = {"도입": "var(--muted)", "왜 Store": "var(--blue)", "Store의 요구": "var(--danger)",
              "만든 것": "var(--accent)", "포장": "var(--blue)", "반전": "var(--donation)",
              "제출": "var(--blue)", "정리": "var(--muted)"}


def header(part, num, title, at):
    return (f'<div class="head">{rv(at, "part", f"<b style=\'background:{PART_COLOR[part]}\'></b>{part}")}'
            f'{rv(at + 0.1, "title", f"<span>{num:02d}</span>{esc(title)}", tag="h2")}</div>')


def frame(at, left, top, width, name, url="", label="", out=None, crop=None):
    """캡처 이미지를 비율 그대로 보여 주는 창. crop=(x0, y0, x1, y1) 비율로 일부를 확대해 보여 줄 수 있다."""
    w, h = png_size(SCREENS / f"{name}.png")
    full = width * h / w
    if crop:
        x0, y0, x1, y1 = crop
        iw = width / (x1 - x0)
        ih = iw * h / w
        ph = ih * (y1 - y0)
        img = (f'<img src="../assets/screens/{name}.png" style="width:{iw:.0f}px;height:{ih:.0f}px;'
               f'left:{-iw * x0:.0f}px;top:{-ih * y0:.0f}px">')
    else:
        ph = full
        img = f'<img src="../assets/screens/{name}.png">'
    bar = (f'<div class="bar"><i></i><i></i><i></i>' + (f'<span>{esc(url)}</span>' if url else "")
           + (f'<em>{esc(label)}</em>' if label else "") + '</div>')
    return rv(at, "frame", f'{bar}<div class="pic" style="height:{ph:.0f}px;overflow:hidden">{img}</div>',
              style=f"left:{left}px;top:{top}px;width:{width}px", out=out)


def shot_or_slot(at, key, left, top, width, height, out=None, note="확인한 뒤 캡처를 넣는다", crop=None):
    """사용자에게 받을 화면. 있으면 액자, 없으면 점선 자리."""
    if HAVE[key]:
        return frame(at, left, top, width, key, label=OPTIONAL[key], out=out, crop=crop)
    return rv(at, "slot", f"<b>{esc(OPTIONAL[key])}</b><small>{esc(note)}</small>",
              style=f"left:{left}px;top:{top}px;width:{width}px;height:{height}px", out=out)


def tag(at, text, cls="", style="", out=None):
    return rv(at, f"tag {cls}", esc(text), style=style, out=out)


def card(at, head, body, cls="", style="", out=None):
    return rv(at, f"card {cls}", f'<div class="card-h">{esc(head)}</div>{body}', style=style, out=out)


def chips(at, items, step=0.15, cls="chip"):
    return "".join(rv(at + i * step, cls, esc(t), tag="span") for i, t in enumerate(items))


def box(x, y, w, at, title, sub="", cls="", out=None, h=None):
    hh = f"height:{h}px;" if h else ""
    return rv(at, f"box {cls}", f"<b>{title}</b>" + (f"<small>{sub}</small>" if sub else ""),
              style=f"left:{x}px;top:{y}px;width:{w}px;{hh}", out=out)


def vs(at, x, y, w, title, items, cls="", note="", out=None, h=None):
    lis = "".join(f"<li>{i}</li>" for i in items)
    hh = f"height:{h}px;" if h else ""
    return rv(at, f"vs {cls}", f"<h3>{title}</h3><ul>{lis}</ul>" + (f"<small>{note}</small>" if note else ""),
              style=f"left:{x}px;top:{y}px;width:{w}px;{hh}", out=out)


def table(at, x, y, w, head, rows, out=None, row_at=None, size=22):
    """rows = [[셀, ...], ...] 셀은 문자열이거나 (문자열, 클래스). row_at = 줄마다 나타날 시각"""
    th = "".join(f"<th>{h}</th>" for h in head)
    body = ""
    for i, r in enumerate(rows):
        tds = ""
        for c in r:
            text, cls = (c if isinstance(c, tuple) else (c, ""))
            tds += f'<td class="{cls}">{text}</td>'
        if row_at:
            body += rv(row_at[i], "", tds, tag="tr")
        else:
            body += f"<tr>{tds}</tr>"
    return rv(at, "tbl", f"<thead><tr>{th}</tr></thead><tbody>{body}</tbody>", tag="table",
              style=f"left:{x}px;top:{y}px;width:{w}px;font-size:{size}px", out=out)


def hl_xml(line):
    out = esc(line)
    if line.strip().startswith("<!--"):
        return f'<span class="c">{out}</span>'
    out = re.sub(r"(&lt;/?)([\w:.]+)", r'\1<span class="k">\2</span>', out)
    out = re.sub(r"([\w:]+)=(&quot;[^&]*&quot;)", r'<span class="t">\1</span>=<span class="s">\2</span>', out)
    return out or "&nbsp;"


def hl_plain(line):
    out = esc(line)
    if line.strip().startswith(("#", "//")):
        return f'<span class="c">{out}</span>'
    return out or "&nbsp;"


def code_card(at, left, top, width, filename, code, lang="xml", size=19, marks=(), out=None):
    """marks = [(첫 줄, 끝 줄, 나타날 시각, 사라질 시각|None)] 줄 번호는 0부터"""
    lines = code.strip("\n").split("\n")
    lh = size * 1.55
    f = hl_xml if lang == "xml" else hl_plain
    pre = "".join(f'<div class="ln">{f(l)}</div>' for l in lines)
    bars = "".join(rv(a, "mark", out=o, style=f"top:{40 + 16 + i * lh:.1f}px;height:{(j - i + 1) * lh:.1f}px")
                   for i, j, a, o in marks)
    return rv(at, "code", f'<div class="code-h"><i></i><i></i><i></i><span>{esc(filename)}</span></div>{bars}'
              f'<pre style="font-size:{size}px">{pre}</pre>', style=f"left:{left}px;top:{top}px;width:{width}px",
              out=out)


SVG_DEFS = ('<defs><marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" '
            'orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="context-stroke"/></marker></defs>')


def arrow(x1, y1, x2, y2, at, label="", color="var(--muted)", out=None, dash=False):
    o = f' data-out="{out:.2f}"' if out is not None else ""
    d = ' stroke-dasharray="8 7"' if dash else ""
    lab = f'<text x="{(x1 + x2) / 2}" y="{(y1 + y2) / 2 - 14}" text-anchor="middle">{esc(label)}</text>' if label else ""
    return (f'<g class="rv" data-at="{at:.2f}"{o}><line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" '
            f'stroke-width="3"{d} marker-end="url(#ah)"/>{lab}</g>')


def canvas(arrows):
    return (f'<svg class="arrows" width="1920" height="1080" style="position:absolute;left:0;top:0;overflow:visible">'
            f'{SVG_DEFS}{"".join(arrows)}</svg>')


def logo_img(name, size, at, label="", sub="", x=0, y=0, out=None, radius=28):
    return rv(at, "icon-big", f'<img src="../assets/logos/{name}" style="width:{size}px;height:{size}px;border-radius:{radius}px">'
              + (f"<span>{label}</span>" if label else "") + (f"<small>{sub}</small>" if sub else ""),
              style=f"left:{x}px;top:{y}px;width:{size + 80}px;margin-left:-40px", out=out)


STORE_URL = "apps.microsoft.com/detail/9NP41B1XVGM7"


# ---------- 장면 ----------

def s0():
    S = Cues(0)
    return f"""
      <div class="title-hero" style="top:260px;width:820px">
        <div class="eyebrow">Web Broadcast ⑧</div>
        <h1 class="logo" style="font-size:86px">Microsoft Store에<br>Duse Live 올리기</h1>
        {rv(S[1], "tagline", "MSIX · 사용자 생성 콘텐츠 정책 · 심사")}
        <div class="hero-row" style="margin-top:34px">{chips(S[2], ["신고 버튼 ✕", "이용약관 ✕", "회원 탈퇴 ✕"], step=0.6, cls="chip x")}</div>
        <div class="hero-row" style="margin-top:18px">{chips(S[3], ["① Store가 요구한 것", "② 만든 것", "③ 반전 세 가지"], step=0.9)}</div>
      </div>
      {frame(S.st + 0.3, 960, 220, 860, "store-page", url=STORE_URL, crop=(0.05, 0.08, 0.6, 0.56))}
      {tag(S[1] + 0.8, "2026-12-04 게시", "accent", "left:1000px;top:770px")}
      {tag(S[2], "일주일 전: 2026-11-27", "", "left:1300px;top:770px")}
    """


def s1():
    S = Cues(1)
    sig = card(S[0], "서명이 보증하는 것", '<b class="big">누가 만들었나 · 그 뒤로 바뀌지 않았나</b>'
               '<ul><li>서명이 없거나 모르는 게시자면 Windows가 경고하거나 막는다</li></ul>',
               style="position:absolute;left:100px;top:190px;width:1720px")
    msi = vs(S[2], 100, 400, 820, "MSI 설치 파일", [
        "신뢰할 수 있는 인증 기관의 <b>코드 서명 인증서</b> 구매",
        "직접 서명",
        rv(S[3], "", "Store에 MSI로 내도 서명이 필요 <span class='muted'>(정책 10.2.9)</span>", tag="span"),
    ], cls="bad", h=320)
    msix = vs(S[4], 1000, 400, 820, "MSIX 패키지 + Store", [
        "서명은 <b>Microsoft</b>가 한다",
        rv(S[5], "", "개인 개발자 등록 <b>무료</b> <span class='muted'>(2025-09부터)</span>", tag="span"),
    ], cls="good", h=320)
    return f"""
      {header("왜 Store", 1, "왜 Microsoft Store인가", S.st)}
      {sig}{msi}{msix}
      {tag(S[6], "→ 돈을 들이지 않고 서명된 앱", "accent", "left:1000px;top:760px")}
    """


def s2():
    S = Cues(2)
    rows = [
        ("11.12", "약관·커뮤니티 가이드라인을 앱과 웹에", "사용자 생성 콘텐츠(UGC)", S[2]),
        ("11.12", "앱 안에서 신고 · 신고된 콘텐츠 검토·삭제", "", S[2] + 2.5),
        ("10.5", "개인정보처리방침 URL", "", S[3]),
        ("10.3", "데모 계정 · 심사 동안 서버 가동", "", S[3] + 2.2),
        ("10.2.4", "서버가 필요하면 설명 맨 앞에 밝힌다", "", S[3] + 4.6),
    ]
    body = ""
    for code, text, sub, at in rows:
        body += rv(at, "r", f"<code>{code}</code><span>{esc(text)}" + (f"<small>{esc(sub)}</small>" if sub else "")
                   + "</span>" + rv(S[4], "then", "그때: 없음", tag="span"))
    return f"""
      {header("Store의 요구", 2, "Store가 요구한 것", S.st)}
      {tag(S[0], "Microsoft Store Policies 7.20 · 발효 2026-10-22", "", "left:100px;top:180px")}
      <div style="position:absolute;left:100px;top:250px">{chips(S[1], ["방송", "동영상", "채팅"], step=0.3)}{rv(S[1] + 1.2, "chip", "→ 사용자 생성 콘텐츠 앱", tag="span")}</div>
      <div class="pol" style="left:100px;top:330px;width:1180px">{body}</div>
      {card(S[5], "Microsoft 조문에 필수로 없는 것", '<ul><li>사용자 차단</li><li>계정 삭제 <span class="muted">(Google Play는 필수)</span></li></ul>',
            style="position:absolute;left:1340px;top:330px;width:480px")}
      {card(S[6], "정한 것", '<ul><li>차단: 미룸</li><li>탈퇴: <b class="o">만든다</b></li></ul>', cls="accent-card",
            style="position:absolute;left:1340px;top:560px;width:480px")}
    """


def s3():
    S = Cues(3)
    reasons = ["스팸·광고", "욕설·혐오", "성적인 콘텐츠", "폭력·위험한 행동", "저작권 침해", "기타"]
    opts = "".join(f'<div class="opt{" on" if i == 1 else ""}"><i></i>{r}</div>' for i, r in enumerate(reasons))
    dialog = rv(S[1], "mock", f"<h4>신고하기</h4>{opts}<div class='btns'><span class='btn'>취소</span><span class='btn red'>신고</span></div>",
                style="left:100px;top:200px;width:440px")
    once = tag(S[2], "같은 대상은 한 사람이 한 번만", "", "left:100px;top:720px")
    own = tag(S[2] + 2.0, "내 콘텐츠는 신고 버튼이 없다", "", "left:100px;top:790px")
    admin = box(640, 240, 420, S[3], "운영자 화면 · 신고 관리", "대상별로 한 장의 카드<br>같은 댓글에 신고 10건 → 한 번 처리", "blue", h=170)
    acts = (box(1160, 190, 660, S[4], "내리기 = 숨김", "지우지 않는다 · 기록과 증거가 남는다<br>작성자를 포함해 누구에게도 404<br>"
                + rv(S[7], "", "진행 중인 방송이면 바로 끝낸다", tag="span"), "accent", h=180)
            + box(1160, 400, 660, S[4] + 0.5, "문제없음", "신고를 기각한다", "", h=100)
            + box(1160, 530, 660, S[4] + 1.0, "작성자 정지", "로그인 차단<br>" + rv(S[8], "", "이미 로그인된 모든 기기의 세션을 끊는다", tag="span"), "red", h=150))
    arrows = canvas([arrow(545, 325, 632, 325, S[3]), arrow(1065, 300, 1152, 270, S[4]),
                     arrow(1065, 325, 1152, 450, S[4] + 0.5), arrow(1065, 350, 1152, 600, S[4] + 1.0)])
    more = rv(S[9], "", chips(S[9], ["+ 회원 관리", "+ 내린 콘텐츠", "+ 운영자 메일"], step=0.4),
              style="position:absolute;left:640px;top:760px")
    return f"""
      {header("만든 것", 3, "신고와 운영", S.st)}
      {dialog}{once}{own}{arrows}{admin}{acts}{more}
    """


def s4():
    S = Cues(4)
    a_end = S[7]
    rows = [["MediaMTX 설정에 <code>record</code> 없음", "실시간 중계만 하고 저장하지 않음"],
            ["서버가 OCI 도쿄 리전", "국외 이전(일본) 조항"],
            ["쿠키는 <code>SESSION</code>, <code>XSRF-TOKEN</code>뿐", "분석·광고 쿠키 없음"],
            ["방송 키·결제 토큰은 해시", "안전성 확보 조치"]]
    research = table(S[2], 100, 200, 900, ["코드·배포 설정에서 확인한 사실", "방침에 적은 내용"], rows, out=a_end,
                     row_at=[S[3], S[4], S[4] + 2.0, S[4] + 3.0])
    privacy = frame(S[1], 1060, 190, 760, "privacy", url="live.duse.dev/privacy", out=S[5], crop=(0.28, 0.08, 0.74, 0.62))
    terms = frame(S[5], 1060, 190, 760, "terms", url="live.duse.dev/terms", out=a_end, crop=(0.28, 0.08, 0.74, 0.62))
    consent = rv(S[6], "mock", "<div class='opt on'><i></i>만 14세 이상이며 이용약관과 개인정보처리방침에 동의합니다</div>"
                 "<p class='muted' style='margin-top:6px'>→ 동의한 시각과 문서 버전을 저장</p>",
                 style="left:100px;top:700px;width:900px", out=a_end)
    gone = ["계정", "올린 동영상 파일", "방송", "내가 쓴 댓글", "후원 기록", "모든 기기의 로그인"]
    withdraw = rv(S[7], "mock", "<h4>회원 탈퇴</h4><div style='color:#9a9ca3'>비밀번호</div>"
                  "<div style='background:#26282c;border-radius:8px;height:44px;margin:6px 0 12px'></div>"
                  "<div class='opt on'><i></i>되돌릴 수 없다는 것을 확인했습니다</div>"
                  "<div class='btns'><span class='btn red'>탈퇴하기</span></div>", style="left:100px;top:220px;width:620px")
    deleted = rv(S[8], "", "<div class='card-h' style='margin-bottom:10px'>한 번에 지우는 것</div>"
                 + chips(S[8], gone, step=0.35, cls="chip"), style="position:absolute;left:820px;top:220px;width:1000px")
    kept = card(S[9], "남기는 것", "다른 사람이 <b>내 콘텐츠를 신고한 기록</b><br><span class='muted'>신고한 사람의 기록이기 때문</span>",
                cls="warn", style="position:absolute;left:820px;top:460px;width:1000px")
    return f"""
      {header("만든 것", 4, "약관 · 개인정보처리방침 · 탈퇴", S.st)}
      {research}{privacy}{terms}{consent}
      {withdraw}{deleted}{kept}
    """


def s5():
    S = Cues(5)
    steps = [("아이디 → 이메일", "로그인 주소를 이메일로", S[1]), ("인증 메일", "일회용 링크", S[1] + 3.0),
             ("인증한 회원만", "방송 · 동영상 올리기 · 댓글", S[2]), ("비밀번호", "변경 · 메일로 재설정", S[4])]
    flow = ""
    for i, (t, d, at) in enumerate(steps):
        if i:
            flow += rv(at - 0.2, "step-arrow", "→")
        flow += rv(at, "step", f"<b>{esc(t)}</b><small>{esc(d)}</small>")
    return f"""
      {header("만든 것", 5, "이메일 계정", S.st)}
      <div class="sumflow" style="top:330px">{flow}</div>
      {tag(S[3], "아무 주소로 가입해 스팸을 올리는 일을 줄인다", "", "left:100px;top:560px")}
      {tag(S[2] + 1.5, "서버가 막는다: 403 · 웹·앱은 미리 안내", "accent", "left:100px;top:640px")}
    """


def s6():
    S = Cues(6)
    don = vs(S[1], 100, 190, 540, "후원 숨김", [
        "토스 <b>테스트 결제</b> · 실제 청구 없음",
        rv(S[2], "", "앱: 숨김 · 웹: 그대로", tag="span"),
    ], cls="gold", h=280, note="<code>SHOW_DONATIONS = false</code><br>app/src/config.rs")
    old = rv(S[3], "mock old", "<p>요청에 실패했습니다. (502)</p><p style='color:#9a9ca3;margin-top:6px'>불러오는 중…</p>",
             style="left:690px;top:190px;width:540px")
    new = rv(S[4], "mock", "지금 서버에 사람이 많거나 점검 중입니다. 잠시 뒤 다시 시도해 주세요."
             "<div class='btns'><span class='btn pri'>다시 시도</span></div>", style="left:690px;top:330px;width:540px")
    timeout = tag(S[4] + 2.5, "응답 없음 20초 → 끊고 안내", "", "left:690px;top:560px")
    notice = rv(S[6], "mock", "<h4>Duse Live를 시작하기 전에</h4>회원이 직접 올린 <b>라이브 방송, 동영상, 채팅</b>을 보여 줍니다. "
                "운영자가 미리 검토하지 않으므로 일부 콘텐츠가 불쾌하거나 어린이에게 적합하지 않을 수 있습니다."
                "<div class='btns'><span class='btn'>이용약관 보기</span><span class='btn pri'>확인하고 시작</span></div>",
                style="left:1280px;top:190px;width:540px;font-size:20px")
    policy = tag(S[5], "정책 11.11.3 · 로그인 없이 볼 수 있다", "", "left:1280px;top:600px")
    css = rv(S[7], "err", ".notice ← 오류 안내(LoadError)가 이미 쓰는 이름<br>→ .first-run 으로 바꿈",
             style="left:1280px;top:680px;width:540px")
    return f"""
      {header("만든 것", 6, "앱을 심사에 맞게", S.st)}
      {don}{old}{new}{timeout}{notice}{policy}{css}
    """


MANIFEST = """
<Identity Name="8458D277.DuseLive"
  Publisher="CN=…" ProcessorArchitecture="x64" />
<DisplayName>Duse Live</DisplayName>
<Logo>Images\\StoreLogo.png</Logo>
<!-- Rust(MSVC) 실행 파일이 쓰는 런타임 -->
<PackageDependency Name="Microsoft.VCLibs.140.00.UWPDesktop" />
<Application Executable="web-broadcast-app.exe"
  EntryPoint="Windows.FullTrustApplication">
<Capability Name="internetClient" />
<rescap:Capability Name="runFullTrust" />
<DeviceCapability Name="webcam" />
<DeviceCapability Name="microphone" />
"""


def s7():
    S = Cues(7)
    name = card(S[1], "이름", '<b class="big">Duse Live</b><span class="muted">live.duse.dev · Partner Center에 예약</span>',
                style="position:absolute;left:100px;top:190px;width:960px")
    manifest = code_card(S[2], 100, 380, 960, "app/msix/AppxManifest.xml (발췌)", MANIFEST, size=19,
                         marks=[(0, 1, S[3], S[3] + 2.5), (8, 11, S[3] + 2.5, S[4]), (4, 5, S[4], S[5])])
    flow = (box(1140, 200, 680, S[5], "GitHub Actions · Windows 러너", "desktop.yml", "blue")
            + box(1140, 340, 320, S[5] + 0.8, "MSI", "WiX")
            + box(1500, 340, 320, S[5] + 1.6, "MSIX", "makeappx pack", "accent"))
    crash = (box(1140, 520, 320, S[7], "<code>assets/</code>", "dx 빌드 폴더", "red")
             + box(1500, 520, 320, S[7] + 0.5, "<code>Assets/</code>", "아이콘 폴더", "red")
             + rv(S[7] + 2.0, "err", "대소문자를 가리지 않는 Windows → 한 폴더<br>아이콘이 assets\\Assets\\ 안으로",
                  style="left:1140px;top:680px;width:680px"))
    fix = tag(S[8], "Assets → Images 로 바꿈 · DuseLive-windows-x64.msix ≈ 4MB", "accent", "left:1140px;top:820px")
    fail = tag(S[6], "첫 빌드 실패", "", "left:1140px;top:460px")
    return f"""
      {header("포장", 7, "MSIX 포장", S.st)}
      {name}{manifest}{flow}{fail}{crash}{fix}
    """


def s8():
    S = Cues(8)
    a_end = S[6]
    cmp = table(S[1], 100, 200, 900, ["", "Store에 올리는 MSIX", "내 PC에 설치하는 MSIX"], [
        [("서명", "k"), ("없음 (Store가 서명)", "good"), ("반드시 필요", "bad")],
        [("인증서", "k"), "필요 없음", "그 PC가 신뢰하는 인증서"],
        [("게시자", "k"), "Partner Center 값", "인증서 Subject와 같아야"],
    ], out=a_end)
    err = shot_or_slot(S[2], "win-sign-error", 1060, 200, 760, 330, out=S[5], crop=(0, 0, 1, 0.73))
    ai = rv(S[3], "mock", "<span class='strike'>“개발자 모드를 켜고 Add-AppxPackage로 설치”</span>"
            "<p style='color:#9a9ca3;margin-top:10px;font-family:var(--font);font-size:20px'>AI의 안내 · 틀림</p>",
            style="left:100px;top:470px;width:900px", out=a_end)
    dev = card(S[4], "개발자 모드가 열어 주는 것", "압축을 푼 <b>폴더 등록</b>만 <code>Add-AppxPackage -Register</code><br>"
               "<span class='muted'>.msix 파일 자체는 여전히 서명이 필요</span>", cls="warn",
               style="position:absolute;left:100px;top:640px;width:900px", out=a_end)
    zipflow = rv(S[5], "term", '<div class="bar"><i></i><i></i><i></i></div><div class="body">'
                 '<div class="cmd">DuseLive-windows-x64.msix → .zip</div><div class="out">압축 풀기</div>'
                 '<div class="cmd">web-broadcast-app.exe</div><div class="out ok">앱이 켜진다 (기능 확인용)</div></div>',
                 style="left:1060px;top:580px;width:760px", out=a_end)
    methods = table(S[6], 100, 190, 1720, ["방법", "하는 일", "확인할 수 있는 것"], [
        [("1. 자체 서명 인증서", "k"), "같은 Subject로 시험용 사본에 서명, PC가 신뢰하게 등록", "실제 설치와 가장 가깝다"],
        [("2. 폴더 등록", "k"), "개발자 모드 + <code>Add-AppxPackage -Register</code>", "인증서 없이 · 설치 위치·업데이트는 다름"],
        [("3. MSI로 기능만", "k"), "같은 빌드의 .msi 설치", "MSIX만의 동작은 못 봄"],
        [("4. Store 비공개 배포", "k"), "비공개 대상·플라이트로 올려 Store에서 받기", "진짜 설치 · 심사 한 번 필요"],
        [("5. 압축 풀어 실행", "k"), ".msix → .zip → exe 실행 <b>(실제로 한 방법)</b>", "가장 빠름 · 설치 아님"],
    ], row_at=[S[6] + i * 0.5 for i in range(5)], size=23)
    lesson = tag(S[7], "배포 방식을 정할 때 ‘올리기 전에 어떻게 시험하나’도 정한다", "accent", "left:100px;top:780px")
    return f"""
      {header("반전", 8, "반전 ① 서명은 공짜, 그런데", S.st)}
      {cmp}{err}{ai}{dev}{zipflow}{methods}{lesson}
    """


def s9():
    S = Cues(9)
    web = vs(S[1], 100, 200, 560, "웹 (React)", ["/@닉네임 채널 <b class='o'>있음</b>", "방송·동영상 모아 보기", "이름 바꾸기"], cls="good", h=260)
    app = vs(S[1] + 0.8, 1260, 200, 560, "앱 (Rust · Dioxus)",
             ["채널 <b class='x'>없음</b>", rv(S[4], "", "→ 채널 화면 · 내 채널 · 카드 옮김", tag="span")], cls="bad", h=260)
    server = box(760, 560, 400, S[3], "같은 서버 API", "/api/users/…/channel", "blue")
    arrows = canvas([arrow(380, 470, 800, 555, S[3], "화면 따로"), arrow(1540, 470, 1120, 555, S[3], "화면 따로")])
    scope = tag(S[2], "채널 기능: 웹과 서버만 · 앱은 범위 밖", "", "left:700px;top:330px")
    ver = rv(S[4] + 1.5, "", chips(S[4] + 1.5, ["머리글 정리", "앱 0.1.5"], step=0.4), style="position:absolute;left:1220px;top:580px")
    return f"""
      {header("반전", 9, "반전 ② 켜 보니 없던 기능", S.st)}
      {web}{app}{scope}{arrows}{server}{ver}
    """


def s10():
    S = Cues(10)
    a_end = S[5]
    old = logo_img("old-icon.svg", 300, S[1], "지금까지의 앱 아이콘", "Vite 프로젝트 템플릿의 기본 로고", x=200, y=230, out=a_end, radius=40)
    path = rv(S[2], "term", '<div class="bar"><i></i><i></i><i></i></div><div class="body">'
              '<div class="out">web/public/favicon.svg   ← 템플릿이 만든 파일</div>'
              '<div class="out">app/icons/make-icons.sh  → 앱·MSIX 아이콘</div></div>',
              style="left:100px;top:700px;width:760px", out=a_end)
    ip = tag(S[3], "다른 회사 로고 → 정책 10.1 지식재산 위험", "", "left:960px;top:200px", out=a_end)
    new = logo_img("logo.svg", 300, S[3] + 1.5, "새 Duse Live 로고", "화면 테두리 · 재생 버튼 · 방송 중 점", x=1180, y=290, out=a_end, radius=40)
    arr = canvas([arrow(620, 380, 1080, 440, S[3] + 1.0, out=a_end)])
    src = logo_img("logo.svg", 150, S[5], "logo.svg", "하나에서 전부", x=150, y=230, radius=24)
    outs = rv(S[5] + 0.5, "", chips(S[5] + 0.5, ["web favicon.svg", "Windows icon.ico", "MSIX Images/*.png", "macOS .icns", "iOS AppIcon", "Store 이미지 7장"], step=0.3),
              style="position:absolute;left:420px;top:250px;width:1400px;display:flex;flex-wrap:wrap;gap:12px")
    gal = rv(S[5] + 2.5, "gallery",
             '<figure><img src="../assets/logos/poster-720x1080.png" style="height:330px"><figcaption>포스터 720×1080</figcaption></figure>'
             '<figure><img src="../assets/logos/box-1080x1080.png" style="height:220px"><figcaption>박스 1080</figcaption></figure>'
             '<figure><img src="../assets/logos/tile-300.png" style="height:150px"><figcaption>타일 300</figcaption></figure>'
             '<figure><img src="../assets/logos/tile-150.png" style="height:100px"><figcaption>150</figcaption></figure>'
             '<figure><img src="../assets/logos/tile-71.png" style="height:71px"><figcaption>71</figcaption></figure>',
             style="left:420px;top:400px")
    xml = rv(S[6], "err", "&lt;!-- 화면 -- 재생 버튼 --&gt;   ← 주석 안의 -- 는 XML 오류<br>→ 아이콘이 오류 화면으로 찍혔다 · xmllint로 검사",
             style="left:420px;top:880px;width:1100px")
    return f"""
      {header("반전", 10, "반전 ③ 앱 아이콘이 템플릿 로고였다", S.st)}
      {old}{path}{ip}{arr}{new}{src}{outs}{gal}{xml}
    """


NOTES = """
Duse Live is a live broadcasting app. All features require
an internet connection to our server (https://live.duse.dev).

The app UI is in Korean. Key menu labels:
- "라이브" = live broadcasts list, "방송하기" = start broadcasting
- "동영상" = videos, "로그인" = sign in, "내 계정" = my account

Demo account (email verified):
- Email: demo@duse.dev
- Password: ********

How to test: 1. Watching  2. Chat  3. Broadcasting
4. Reporting (policy 11.12)  5. Account deletion
"""

RUNFULLTRUST = """
Duse Live is a Win32 desktop app (Rust with Microsoft Edge
WebView2) packaged as MSIX. runFullTrust is required to run
the packaged desktop executable. The app does not request
administrator rights, does not install drivers or services,
and only uses the internet, the camera and the microphone.
"""


def s11():
    S = Cues(11)
    desc = frame(S[1], 100, 190, 860, "store-page-more", url=STORE_URL, crop=(0.08, 0.27, 0.64, 0.52), out=S[4])
    first = tag(S[2], "정책 10.2.4 → 서버가 필요하다는 말을 맨 앞에", "accent", "left:100px;top:560px", out=S[4])
    iarc = card(S[3], "연령 등급 설문 (IARC)", "<ul><li>사용자끼리 소통한다: <b class='o'>예</b></li>"
                "<li>사용자가 만든 콘텐츠를 공유한다: <b class='o'>예</b></li><li>디지털 상품 구매: 아니요</li></ul>"
                "<span class='muted'>Store 표시: 12+ · 사용자 상호 작용</span>",
                style="position:absolute;left:1020px;top:190px;width:800px", out=S[4])
    notes = code_card(S[4], 100, 190, 1180, "Notes for certification (발췌)", NOTES, lang="text", size=22,
                      marks=[(3, 5, S[4] + 1.0, S[5]), (7, 9, S[5], S[6])], out=S[6])
    pw = tag(S[5] + 1.0, "비밀번호는 Partner Center에만", "", "left:1340px;top:420px", out=S[6])
    rft = code_card(S[6], 100, 190, 1000, "제한된 기능 runFullTrust · 사용 이유", RUNFULLTRUST, lang="text", size=21,
                    marks=[(3, 4, S[7], S[8])], out=S[8])
    pc_s = shot_or_slot(S[6], "pc-submission", 1160, 190, 660, 330, out=S[7], crop=(0.22, 0.12, 1.0, 0.6))
    pc_r = shot_or_slot(S[7], "pc-restricted", 1160, 190, 660, 330, out=S[8], crop=(0.23, 0.42, 0.98, 0.96))
    steps = [("제출", "12-03", True), ("사전 처리 · 인증", "", True), ("게시", "12-04", True)]
    tl = ""
    for i, (t, d, done) in enumerate(steps):
        if i:
            tl += rv(S[8] + i * 0.6 - 0.2, "ta", "→", tag="span")
        tl += rv(S[8] + i * 0.6, "tstep done" if done else "tstep", f"<b>{t}</b>" + (f"<small>{d}</small>" if d else ""))
    return f"""
      {header("제출", 11, "등록 정보와 제출", S.st)}
      {desc}{first}{iarc}{notes}{pw}{rft}{pc_s}{pc_r}
      <div class="timeline" style="left:100px;top:220px">{tl}</div>
    """


def s12():
    S = Cues(12)
    a_end = S[7]
    pod = rv(S[1], "box blue", "<b>MediaMTX 파드</b><small>유튜브 동시 송출용 ffmpeg가 이미 있다</small>",
             style="left:100px;top:200px;width:820px;height:300px", out=a_end)
    ff = box(130, 290, 360, S[2], "ffmpeg", "60초 영상 무한 반복<br><code>-stream_loop -1 -c copy</code>", "accent", out=a_end)
    mtx = box(540, 290, 340, S[2] + 0.8, "MediaMTX", "RTSP 127.0.0.1:8554<br>→ HLS · WebRTC", "", out=a_end)
    viewer = box(1060, 290, 340, S[2] + 1.6, "심사자의 앱", "언제 열어도 방송 중", "accent", out=a_end)
    arrows = canvas([arrow(495, 360, 532, 360, S[2] + 0.8, out=a_end), arrow(925, 360, 1052, 360, S[2] + 1.6, out=a_end)])
    cpu = tag(S[3], "인코딩 없이 복사만 → 서버 CPU 거의 0", "accent", "left:100px;top:540px", out=a_end)
    gate = card(S[4], "서버의 규칙", "<b>PENDING</b> 방송에만 송출을 허락한다 <span class='muted'>(canPublish)</span><br>"
                + rv(S[5], "", "남의 방송을 가로채지 못하게 → 우리 트릭도 막았다 (401)", tag="span"), cls="warn",
                style="position:absolute;left:100px;top:640px;width:820px", out=a_end)
    insert = tag(S[6], "PENDING 방송을 DB에 직접 넣고 그리로 송출 → LIVE", "", "left:1000px;top:700px", out=a_end)
    cmp = table(S[7], 100, 200, 1300, ["", "원본", "다시 인코딩"], [
        [("프로필", "k"), "H.264 High", "Constrained Baseline"],
        [("B프레임", "k"), ("있음", "bad"), ("없음", "good")],
        [("키프레임", "k"), ("8.3초마다", "bad"), ("1초마다", "good")],
        [("WebRTC(WHEP)로 받기", "k"), ("12초 동안 0프레임", "bad"), ("10초 동안 270프레임", "good")],
    ], out=S[11], row_at=[S[8], S[8] + 1.2, S[8] + 2.4, S[9]], size=25)
    web_mac = tag(S[7], "웹(Chrome): 보임 · 맥 앱: 안 보임", "", "left:1450px;top:200px", out=S[11])
    mistake = (box(100, 250, 560, S[12], "① 새 방송 INSERT", "실패: broadcast_one_active_per_owner<br>한 계정에 진행 중 방송은 하나", "red")
               + box(720, 250, 560, S[12] + 2.0, "② 이전 송출 끄기", "명령을 ; 로 이어 둬서 그대로 실행", "red")
               + rv(S[12] + 4.0, "err", "심사 중 라이브 30~40초 끊김", style="left:1340px;top:280px;font-size:26px"))
    m_arrows = canvas([arrow(665, 320, 712, 320, S[12] + 2.0)])
    lesson = tag(S[12] + 6.0, "같은 계정으로 바꿀 땐 끊김을 피할 수 없다 → 먼저 알린다", "", "left:100px;top:480px")
    return f"""
      {header("제출", 12, "심사 중 데모 방송", S.st)}
      {tag(S[0], "심사자는 언제 앱을 열지 모른다", "", "left:1000px;top:200px", out=a_end)}
      {pod}{ff}{mtx}{arrows}{viewer}{cpu}{gate}{insert}
      {cmp}{web_mac}{m_arrows}{mistake}{lesson}
    """


def s13():
    S = Cues(13)
    a_end = S[5]
    page = frame(S.st + 0.3, 100, 190, 860, "store-page", url=STORE_URL, crop=(0.05, 0.08, 0.6, 0.56), out=a_end)
    pub = tag(S[0] + 1.0, "2026-12-04 게시 · 데모 방송 끔", "accent", "left:100px;top:750px", out=a_end)
    if HAVE["win-installed"]:
        icon = (frame(S[2], 1020, 190, 800, "win-installed", label=OPTIONAL["win-installed"], out=a_end,
                      crop=(0.265, 0.255, 0.735, 0.47))
                + logo_img("old-icon.svg", 150, S[3], "설치된 앱", "옛 Vite 로고", x=1200, y=520, out=a_end, radius=24)
                + logo_img("logo.svg", 150, S[4], "0.1.6", "새 로고 · 심사 중", x=1520, y=520, out=a_end, radius=24))
    else:
        icon = (logo_img("old-icon.svg", 180, S[2], "0.1.5 패키지 안 아이콘", "새 로고를 넣기 전 빌드", x=1120, y=230, out=a_end, radius=28)
                + logo_img("logo.svg", 180, S[2] + 1.0, "Store 목록 아이콘", "새 로고", x=1480, y=230, out=a_end, radius=28)
                + rv(S[3], "slot", "<b>설치한 앱의 시작 메뉴 아이콘</b><small>확인 중 · 옛 로고면 0.1.6을 다시 제출</small>",
                     style="left:1020px;top:560px;width:800px;height:200px", out=a_end))
    ls = [("1", "올리기 전에 어떻게 시험하나", "배포 방식과 함께 정한다", S[6]),
          ("2", "웹과 앱은 화면을 따로 확인", "같은 서버를 써도 기능은 따로 옮겨야 한다", S[7]),
          ("3", "템플릿 기본 파일 점검", "파비콘 하나가 Store 직전까지 남아 있었다", S[8])]
    lessons = "".join(rv(at, "lesson", f"<span>{n}</span><b>{esc(t)}</b><small>{esc(d)}</small>",
                         style=f"left:{100 + i * 590}px;top:300px;width:550px;height:330px", out=S[9])
                      for i, (n, t, d, at) in enumerate(ls))
    return f"""
      {header("정리", 13, "결과와 교훈", S.st)}
      {page}{pub}{icon}
      {tag(S[5], "배운 것 세 가지", "", "left:100px;top:210px", out=S[9])}
      {lessons}
      {rv(S[9], "outro", '<div class="eyebrow">Web Broadcast ⑧</div><h1 class="logo" style="font-size:80px;text-align:center">Microsoft Store에<br>Duse Live 올리기</h1><p>감사합니다</p>')}
    """


# ---------- 조립 ----------

def subtitles():
    return "".join(
        f'<div id="sub{i}" class="clip sub" data-start="{s["start"]:.3f}" data-duration="{max(0.2, s["end"] - s["start"]):.3f}">'
        f'<span>{esc(s["text"])}</span></div>'
        for i, s in enumerate(SUBS))


CSS = SHARED_CSS.read_text() + (ROOT / "tools" / "store.css").read_text()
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
  if (OFFSET > 0) tl.fromTo(root.querySelector('.scene'), { opacity: 0 }, { opacity: 1, duration: 0.45, ease: 'power1.out' }, 0);
  tl.to(root.querySelector('.scene'), { opacity: 0, duration: 0.35, ease: 'power1.in' }, D - 0.35);
  root.querySelectorAll('.rv').forEach((el) => {
    const at = Math.max(0, +el.dataset.at - OFFSET);
    tl.fromTo(el, { opacity: 0, y: 22 }, { opacity: 1, y: 0, duration: 0.5, ease: 'power2.out' }, at);
    if (el.dataset.out) tl.to(el, { opacity: 0, duration: 0.3 }, Math.max(0, +el.dataset.out - OFFSET) - 0.3);
  });
  window.__timelines = window.__timelines || {};
  window.__timelines[id] = tl;
})();
</script>"""

SCENE_FUNCS = [s0, s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11, s12, s13]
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
missing = [k for k, v in HAVE.items() if not v]
print(f"wrote index.html + {len(SCENE_FUNCS)} scenes", f"{total:.1f}s", len(SUBS), "subtitles",
      f"slots: {missing}" if missing else "all captures present")
