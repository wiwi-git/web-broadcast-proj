"""app-store/video/timeline.json과 캡처로 HyperFrames 컴포지션(video/index.html)을 만든다.

python3 app-store/tools/build_composition.py

⑧ store/tools/build_composition.py의 부품을 그대로 쓰고, 장면은 tools/scenes.py에 있다.
화면 요소는 나레이션 문장이 시작하는 시각(Cues)에 맞춰 나타나고(data-at), 필요하면 사라진다(data-out).
캡처는 video/assets/screens/*.png (README 참고, git에 없음).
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



def sentence_starts(scene):
    a, b = scene["start"], scene["start"] + scene["duration"]
    starts, new = [], True
    for s in SUBS:
        if a <= s["start"] < b:
            if new:
                starts.append(s["start"])
            new = s["text"].rstrip().rstrip('"”').endswith((".", "?", "!"))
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


PART_COLOR = {"도입": "var(--muted)", "요구 조건": "var(--danger)", "없던 것": "var(--accent)",
              "빌드": "var(--blue)", "반전": "var(--donation)", "정리": "var(--muted)"}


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


def _unused_shot_or_slot(at, key, left, top, width, height, out=None, note="확인한 뒤 캡처를 넣는다", crop=None):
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



# ---------- 장면 ----------

exec((ROOT / "tools" / "scenes.py").read_text())


# ---------- 조립 ----------

def subtitles():
    return "".join(
        f'<div id="sub{i}" class="clip sub" data-start="{s["start"]:.3f}" data-duration="{max(0.2, s["end"] - s["start"]):.3f}">'
        f'<span>{esc(s["text"])}</span></div>'
        for i, s in enumerate(SUBS))


CSS = SHARED_CSS.read_text() + (ROOT / "tools" / "appstore.css").read_text()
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
