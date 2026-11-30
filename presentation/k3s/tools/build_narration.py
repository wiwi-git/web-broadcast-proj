"""k3s/script.md에서 나레이션을 뽑아 Edge TTS로 음성을 만들고, 자막·장면 타이밍을 timeline.json에 쓴다.

uv run --with edge-tts python k3s/tools/build_narration.py
"""

import asyncio
import json
import re
import subprocess
from pathlib import Path

import edge_tts

ROOT = Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "script.md"
OUT = ROOT / "video" / "assets" / "audio"
TIMELINE = ROOT / "video" / "timeline.json"

VOICE = "ko-KR-SunHiNeural"
RATE = "+5%"
SAMPLE_RATE = 48000

LEAD_IN = 0.35  # 장면이 뜨고 나레이션이 시작되기까지
SENTENCE_GAP = 0.3
SCENE_TAIL = 0.45  # 장면 마지막 문장 뒤 여유
PART_BREATH = {1: 0.5, 3: 0.6, 5: 0.6, 7: 0.6, 9: 0.6, 14: 0.5}  # 출발점 · K3s 선택 · 바뀐 구조 · 오토스케일 · 결과 · 정리로 넘어갈 때 더 쉬는 시간
MAX_CHUNK = 34  # 자막 한 줄 최대 글자 수

# 대본은 읽는 대로 적혀 있다. 자막에는 원래 표기를 보여 준다. 긴 것부터.
DISPLAY = [
    ("라이브 도메인은", "live.duse.dev는"),
    ("2 곱하기 98 나누기 60", "2 × 98 ÷ 60"),
    ("4 곱하기 46 나누기 60", "4 × 46 ÷ 60"),
    ("4시 1분 31초", "04:01:31"),
    ("4시 5분 16초", "04:05:16"),
    ("4시 10분 16초", "04:10:16"),
    ("스프링", "Spring"),
    ("마이크로케이에이츠와", "MicroK8s와"),
    ("케이제로에스도", "k0s도"),
    ("캐디", "Caddy"),
    ("시크릿으로", "Secret으로"),
    ("포스트그레스큐엘", "PostgreSQL"),
    ("에이치티티피에스", "HTTPS"),
    ("케이쓰리에스의", "K3s의"),
    ("케이쓰리에스는", "K3s는"),
    ("케이쓰리에스를", "K3s를"),
    ("케이쓰리에스로", "K3s로"),
    ("케이쓰리에스에", "K3s에"),
    ("케이쓰리에스", "K3s"),
    ("도커 컴포즈", "Docker Compose"),
    ("도커 스웜은", "Docker Swarm은"),
    ("도커를", "Docker를"),
    ("컴포즈의", "Compose의"),
    ("컴포즈에서는", "Compose에서는"),
    ("컴포즈에는", "Compose에는"),
    ("컴포즈로는", "Compose로는"),
    ("컴포즈", "Compose"),
    ("큐브어드민으로", "kubeadm으로"),
    ("이티씨디", "etcd"),
    ("에스큐라이트", "SQLite"),
    ("씨엔씨에프", "CNCF"),
    ("에이알엠 육십사를", "arm64를"),
    ("에이알엠 이미지를", "arm64 이미지를"),
    ("에이알엠 서버", "ARM 서버"),
    ("메트릭스 서버", "Metrics Server"),
    ("서비스 엘비가", "ServiceLB가"),
    ("서비스 엘비", "ServiceLB"),
    ("로컬 패스 볼륨을", "local-path 볼륨을"),
    ("로컬 패스가", "local-path가"),
    ("레디니스 프로브를", "readinessProbe를"),
    ("컨테이너디에", "containerd에"),
    ("트래픽은", "Traefik은"),
    ("큐블렛이", "kubelet이"),
    ("웹알티씨", "WebRTC"),
    ("케이식스로", "k6로"),
    ("비크립트", "bcrypt"),
    ("에이치피에이가", "HPA가"),
    ("에이치피에이는", "HPA는"),
    ("에이치피에이", "HPA"),
    ("에이피아이", "API"),
    ("씨피유", "CPU"),
    ("브이엠을", "VM을"),
    ("파드", "Pod"),
    ("663메비바이트", "663MiB"),
    ("2000밀리코어", "2000m"),
    ("1900밀리코어", "1900m"),
    ("1100밀리코어", "1100m"),
    ("250밀리코어", "250m"),
    ("50밀리코어", "50m"),
    ("71메가바이트", "71MB"),
    ("138메가바이트", "138MB"),
    ("8.9메가바이트", "8.9MB"),
    ("10테라바이트", "10TB"),
    ("12기가바이트", "12GB"),
    ("101밀리초", "101ms"),
    ("231퍼센트", "231%"),
    ("223퍼센트", "223%"),
    ("220퍼센트", "220%"),
    ("400퍼센트", "400%"),
    ("98퍼센트", "98%"),
    ("46퍼센트", "46%"),
    ("95퍼센트", "95%"),
    ("60퍼센트", "60%"),
    ("6퍼센트", "6%"),
    ("5퍼센트", "5%"),
    ("4퍼센트", "4%"),
    ("1퍼센트", "1%"),
    ("5796건", "5,796건"),
    ("13528건", "13,528건"),
]

# TTS에는 영어 표기를 읽는 대로 바꿔 넣는다. 긴 것부터.
SPEAK = [
    ("8180", "팔천백팔십"),
    ("2000밀리코어", "이천 밀리코어"),
    ("1900밀리코어", "천구백 밀리코어"),
    ("1100밀리코어", "천백 밀리코어"),
]


def replace_all(text, pairs):
    for a, b in pairs:
        text = text.replace(a, b)
    return text


def parse_scenes():
    scenes, current = [], None
    for line in SCRIPT.read_text().splitlines():
        m = re.match(r"^## (\d+)\. (.+)$", line)
        if m:
            current = {"id": int(m.group(1)), "title": m.group(2), "lines": []}
            scenes.append(current)
        elif line.startswith("> ") and current:
            current["lines"].append(line[2:].strip())
    return scenes


def split_sentences(line):
    parts = re.split(r"(?<=[.?!])\s+", line)
    return [p for p in parts if p]


# 자막을 나눌 때 갈라 놓지 않을 말 묶음
PROTECT = [a for a, _ in DISPLAY if " " in a] + [
    "변환 워커", "공유 스토리지가", "가상 사용자를", "가상 사용자는", "오라클 클라우드의", "미디어 서버", "축소 안정화",
    "최대 파드 수는", "최대 파드 수를", "제어 구성요소가", "대상 목록을", "세션 쿠키 하나로", "설치 옵션 하나로",
]
ENDINGS = ("는", "은", "가", "을", "를", "에", "로", "고", "며", "서", "면", "데", "도", "마다", "까지", "부터", "와", "과", "만", "고,")
NBSP = " "


def display(text):
    return replace_all(text.replace(NBSP, " "), DISPLAY)


def chunk(sentence):
    """자막용으로 쉼표·띄어쓰기에서 나눈다. 원문(읽는 표기) 기준 조각을 돌려준다."""
    for phrase in PROTECT:
        sentence = sentence.replace(phrase, phrase.replace(" ", NBSP))
    return _chunk(sentence)


def _chunk(sentence):
    if len(display(sentence)) <= MAX_CHUNK:
        return [sentence]
    words = sentence.split(" ")
    if len(words) == 1:
        return [sentence]
    best, best_score = None, None
    for i in range(1, len(words)):
        left, right = " ".join(words[:i]), " ".join(words[i:])
        ll, rl = len(display(left)), len(display(right))
        score = abs(ll - rl) - (14 if left.endswith(",") else 6 if left.endswith(ENDINGS) else 0)
        if best_score is None or score < best_score:
            best, best_score = i, score
    left, right = " ".join(words[:best]), " ".join(words[best:])
    return _chunk(left) + _chunk(right)


async def synthesize(text, path):
    communicate = edge_tts.Communicate(text, VOICE, rate=RATE, boundary="WordBoundary")
    words = []
    with open(path, "wb") as f:
        async for event in communicate.stream():
            if event["type"] == "audio":
                f.write(event["data"])
            elif event["type"] == "WordBoundary":
                words.append((event["offset"] / 1e7, (event["offset"] + event["duration"]) / 1e7, event["text"]))
    return words


def duration_of(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(path)],
        capture_output=True, text=True, check=True,
    ).stdout
    return float(out)


def to_wav(src, dst):
    trim_tail = "areverse,silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.08,areverse"
    subprocess.run(
        ["ffmpeg", "-y", "-v", "error", "-i", str(src), "-af", trim_tail, "-ar", str(SAMPLE_RATE), "-ac", "1", str(dst)],
        check=True,
    )


def chunk_times(chunks, words, total):
    """각 자막 조각의 (시작, 끝)을 TTS 단어 경계에서 찾는다. 단어 수가 안 맞으면 글자 수 비례."""
    counts = [len(replace_all(c, SPEAK).split()) for c in chunks]
    if len(words) == sum(counts) and words:
        times, i = [], 0
        for n in counts:
            times.append((words[i][0], words[i + n - 1][1]))
            i += n
        return times, True
    lengths = [len(c) for c in chunks]
    start = words[0][0] if words else 0.0
    end = words[-1][1] if words else total
    span, acc, times = end - start, 0, []
    for n in lengths:
        a = start + span * acc / sum(lengths)
        acc += n
        times.append((a, start + span * acc / sum(lengths)))
    return times, False


async def main():
    OUT.mkdir(parents=True, exist_ok=True)
    work = OUT / "parts"
    work.mkdir(exist_ok=True)
    scenes = parse_scenes()

    t = 0.0
    concat_list, subs, scene_out, mismatched = [], [], [], []
    silence_cache = {}

    def silence(seconds):
        key = round(seconds, 3)
        if key not in silence_cache:
            p = work / f"silence_{int(key * 1000)}.wav"
            subprocess.run(
                ["ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i", f"anullsrc=r={SAMPLE_RATE}:cl=mono",
                 "-t", str(key), str(p)],
                check=True,
            )
            silence_cache[key] = p
        concat_list.append(silence_cache[key])
        return key

    for scene in scenes:
        scene_start = t
        t += silence(LEAD_IN + PART_BREATH.get(scene["id"], 0))
        sentences = [s for line in scene["lines"] for s in split_sentences(line)]
        for n, sentence in enumerate(sentences):
            name = f"s{scene['id']:02d}_{n:02d}"
            mp3, wav = work / f"{name}.mp3", work / f"{name}.wav"
            words = await synthesize(replace_all(sentence, SPEAK), mp3)
            to_wav(mp3, wav)
            dur = duration_of(wav)
            chunks = chunk(sentence)
            times, exact = chunk_times(chunks, words, dur)
            if not exact:
                mismatched.append(name)
            for c, (a, b) in zip(chunks, times):
                subs.append({"start": round(t + a, 3), "end": round(t + b, 3), "text": display(c)})
            concat_list.append(wav)
            t += dur
            if n < len(sentences) - 1:
                t += silence(SENTENCE_GAP)
        t += silence(SCENE_TAIL)
        scene_out.append({"id": scene["id"], "title": scene["title"], "start": round(scene_start, 3),
                          "duration": round(t - scene_start, 3)})

    # 자막 사이 짧은 틈은 이어 붙여 깜빡이지 않게 한다
    for a, b in zip(subs, subs[1:]):
        if 0 < b["start"] - a["end"] < 0.35:
            a["end"] = b["start"]

    listing = work / "concat.txt"
    listing.write_text("".join(f"file '{p}'\n" for p in concat_list))
    subprocess.run(
        ["ffmpeg", "-y", "-v", "error", "-f", "concat", "-safe", "0", "-i", str(listing),
         "-c:a", "pcm_s16le", str(OUT / "narration.wav")],
        check=True,
    )
    TIMELINE.write_text(json.dumps({"total": round(t, 3), "scenes": scene_out, "subtitles": subs},
                                   ensure_ascii=False, indent=1))
    print(f"total {t:.1f}s, scenes {len(scene_out)}, subtitles {len(subs)}, proportional fallback: {mismatched}")


asyncio.run(main())
