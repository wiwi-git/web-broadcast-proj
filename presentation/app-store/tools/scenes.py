# ⑩ App Store 편 장면. build_composition.py가 부품(rv, frame, card …)을 정의한 뒤 이 파일을 읽어 실행한다.
# S[i] = i번째 문장이 시작하는 시각. 문장 번호는 script.md의 문장 순서(0부터)다.

PHONE_W, PHONE_H = 1320, 2868
STORE_URL = "apps.apple.com/kr/app/duse-live/id6845016458"


def phone(at, name, x, y, w, crop=(0.0, 1.0), out=None, label="", lcls=""):
    """아이폰 캡처. crop=(위 비율, 아래 비율)로 세로 일부만 보여 준다."""
    y0, y1 = crop
    ih = w * PHONE_H / PHONE_W
    h = ih * (y1 - y0)
    img = f'<img src="../assets/screens/{name}.png" style="width:{w}px;height:{ih:.0f}px;left:0;top:{-ih * y0:.0f}px">'
    s = rv(at, "phonecap", img, style=f"left:{x}px;top:{y}px;width:{w}px;height:{h:.0f}px", out=out)
    if label:
        s += rv(at + 0.2, f"phonecap-label {lcls}", esc(label), style=f"left:{x - 40}px;top:{y + h + 14:.0f}px;width:{w + 80}px", out=out)
    return s


def bubble(at, who, text, cls, x, y, w=None, out=None):
    ww = f"width:{w}px;" if w else ""
    return rv(at, f"bubble {cls}", f"<small>{esc(who)}</small>{text}", style=f"left:{x}px;top:{y}px;{ww}", out=out)


def s0():
    S = Cues(0)
    return f"""
      <div class="title-hero" style="top:250px;width:760px">
        <div class="eyebrow">Web Broadcast ⑩</div>
        <h1 class="logo" style="font-size:84px">App Store에<br>Duse Live 올리기</h1>
        {rv(S[1], "tagline", "Microsoft Store 다음은 아이폰")}
        <div class="hero-row" style="margin-top:30px">{chips(S[2], ["제출 12-10 19:07", "게시 12-11 01:37"], step=0.8, cls="chip ok")}</div>
        <div class="hero-row" style="margin-top:16px">{chips(S[3], ["반려 0번"], cls="chip ok")}{chips(S[4], ["가입부터 32시간 30분"], cls="chip")}</div>
        <div class="hero-row" style="margin-top:16px">{chips(S[6], ["① 필요한 것", "② 있던 것 · 없던 것", "③ 반려가 없었던 이유"], step=0.9)}</div>
      </div>
      {frame(S.st + 0.3, 930, 230, 890, "appstore-page", url=STORE_URL, crop=(0.18, 0.0, 1.0, 0.44))}
      {tag(S[5], "Microsoft Store 통과 ≠ App Store 통과", "", "left:930px;top:720px")}
    """


def s1():
    S = Cues(1)
    acc = vs(S[1], 100, 200, 540, "① 계정", [
        "Apple Developer Program",
        rv(S[2], "", "연회비 <b>129,000원</b>", tag="span"),
        rv(S[3], "", "<span class='muted'>Microsoft Store: 개인 무료</span>", tag="span"),
    ], cls="gold", h=330)
    build = vs(S[4], 690, 200, 540, "② 빌드", [
        "배포 인증서 + 프로비저닝 프로필",
        rv(S[5], "", "아이콘 에셋 카탈로그", tag="span"),
        rv(S[5] + 1.5, "", "개인정보 매니페스트", tag="span"),
    ], cls="blue", h=330)
    rules = vs(S[6], 1280, 200, 540, "③ 심사 기준", [
        rv(S[8], "", "<b>1.2</b> 사용자 콘텐츠", tag="span"),
        rv(S[8] + 1.2, "", "<b>2.1 · 2.2</b> 완성도, 데모 금지", tag="span"),
        rv(S[8] + 2.6, "", "<b>3.1.1</b> 앱 안 결제", tag="span"),
        rv(S[8] + 3.6, "", "<b>4.2</b> 웹사이트 포장 금지", tag="span"),
        rv(S[8] + 5.0, "", "<b>5.1</b> 개인정보", tag="span"),
    ], cls="bad", h=330)
    return f"""
      {header("요구 조건", 1, "App Store에 내려면", S.st)}
      {acc}{build}{rules}
      {table(S[9], 100, 600, 1720, ["체크표", "⚠️ 고쳐야 함", "🔶 판단 필요", "✅ 갖춤", "⏳ 할 일"],
             [[("가이드라인 원문 ↔ 앱 코드 · 운영 서버", "k"), "데모 콘텐츠 …", "웹 포장 앱으로 보일까 …", "신고 · 탈퇴 · 연락처 …", "가입 · 서명 · 업로드 …"]], size=23)}
    """


def s2():
    S = Cues(2)
    have = ["신고와 운영자 처리", "공개 연락처", "첫 실행 사용자 콘텐츠 안내", "이용약관 · 개인정보처리방침", "앱 안 회원 탈퇴", "인증된 심사 계정"]
    lack = ["사용자 차단", "금칙어 거르기", "앱 안 후원 흔적", "웹사이트 같은 화면", "데모 같은 콘텐츠"]
    return f"""
      {header("요구 조건", 2, "이미 있던 것", S.st)}
      {tag(S[0], "⑧ Microsoft Store 때 만든 것", "accent", "left:100px;top:200px")}
      <div class="hero-row" style="position:absolute;left:100px;top:270px;width:1720px">{chips(S[2], ["✅ " + t for t in have], step=0.7, cls="chip ok")}</div>
      {tag(S[3], "4.8 Apple 로그인: 소셜 로그인이 없어 해당 없음 ➖", "", "left:100px;top:420px")}
      {tag(S[4], "문제는 나머지", "", "left:100px;top:560px")}
      <div class="hero-row" style="position:absolute;left:100px;top:630px;width:1720px">{chips(S[4] + 0.4, ["✕ " + t for t in lack], step=0.25, cls="chip x")}</div>
    """


def s3():
    S = Cues(3)
    a_end = S[5]
    reqs = rv(S[0], "pol", "".join(
        rv(S[1] + i * 0.9, "r", f"<code>{n}</code><span>{t}</span>{rv(at, 'then', st, tag='span')}")
        for i, (n, t, st, at) in enumerate([
            ("①", "불쾌한 콘텐츠 거르기", "없음", S[3]),
            ("②", "신고와 빠른 처리", "있음 ✓", S[2]),
            ("③", "악성 사용자 차단", "없음", S[3]),
            ("④", "공개 연락처", "있음 ✓", S[2]),
        ])), style="left:100px;top:210px;width:1100px", out=a_end)
    note = tag(S[4], "차단: Microsoft 조문엔 필수가 아니라 미뤄 둠", "", "left:100px;top:640px", out=a_end)
    block = (phone(S[5], "block-confirm", 1260, 190, 470, crop=(0.42, 0.66), out=S[9], label="차단 전 확인 문구")
             + vs(S[6], 100, 210, 1080, "차단하면", [
                 "그 사람의 방송 · 동영상 · 댓글이 <b>내 화면에서 바로 사라진다</b>",
                 "그 사람은 내 방송 · 동영상에 <b>댓글을 쓸 수 없다</b>",
                 rv(S[7], "", "Apple 반려 안내문: \"개발자에게도 알려야\"", tag="span"),
                 rv(S[8], "", "→ 운영자 화면에 <b>차단당한 횟수</b>", tag="span"),
             ], cls="good", out=S[9], h=420))
    flt = (card(S[9], "서버 금칙어 필터", "<ul><li>댓글 · 방송 제목 · 동영상 설명 · 닉네임 · 채널 이름</li><li>걸리면 저장하지 않음 (400)</li></ul>",
                style="position:absolute;left:100px;top:210px;width:1720px")
           + box(100, 450, 820, S[11], "처음: 모든 낱말을 이어 붙여 검사", "\"오후 3시 발표\" → \"오후3<span class='x'>시발</span>표\"", "red")
           + rv(S[12], "err", "평범한 문장이 욕으로 걸림", style="left:100px;top:620px;font-size:24px")
           + box(1000, 450, 820, S[13], "지금: 낱말 단위로 검사", "한 글자씩 띄운 것만 이어 붙임 (\"시 발\" → 걸림)<br>\"3시\" · \"발표\" → 통과", "accent"))
    return f"""
      {header("없던 것", 3, "차단과 금칙어 (1.2)", S.st)}
      {reqs}{note}{block}{flt}
    """


def s4():
    S = Cues(4)
    a_end = S[8]
    rule = card(S[1], "가이드라인 3.1.1", '<b class="big">제작자에게 주는 후원도 앱 안에선 인앱결제로만</b>'
                "<ul><li>Duse Live의 후원 = 웹의 테스트 결제 → iPhone 앱에서는 숨긴다</li></ul>",
                style="position:absolute;left:100px;top:200px;width:1720px", out=a_end)
    traces = "".join(box(100 + i * 590, 470, 550, S[5] + i * 1.6, t, d, "red", out=a_end)
                     for i, (t, d) in enumerate([
                         ("① 딥링크", "<code>webbroadcast://donations</code><br>후원 화면이 열렸다"),
                         ("② 후원 알림", "웹에서 보낸 후원이<br>앱 방송 화면에 떴다"),
                         ("③ 약관 문구", "\"테스트 결제\"만 있고<br>앱에 결제가 없다는 말이 없었다"),
                     ]))
    fixed = tag(S[6], "세 곳 모두 막음 · iPhone 앱은 후원 목록을 부르지 않는다", "accent", "left:100px;top:720px", out=a_end)
    log = "\n".join(f"GET /api/broadcasts/…/donations   +{i * 0.01:.2f}s" for i in range(7))
    term = rv(S[9], "term", f'<div class="bar"><i></i><i></i><i></i></div><div class="body"><div class="out bad">{esc(log)}</div></div>',
              style="left:100px;top:200px;width:820px")
    rate = rv(S[9] + 1.0, "big-num", "<b class='x'>~100/s</b><small>방송 화면을 열어 두는 동안</small>", style="left:300px;top:560px;width:420px")
    diff = code_card(S[10], 1000, 200, 820, "components/live.rs", """// use_resource 안에서
let seen_ids = seen();        // 읽기 = 구독
…
seen.set(next);               // 쓰면 다시 깨어남 → 쉬지 않는 반복

// 고친 뒤
let seen_ids = seen.peek();   // 구독하지 않고 읽기""", lang="plain", size=21,
                     marks=[(1, 1, S[10] + 0.5, S[12]), (3, 3, S[11], S[12]), (6, 6, S[12], None)])
    since = tag(S[13], "2026-11 앱 이식 때부터 · 이미 나간 Windows · Android 앱도", "", "left:1000px;top:560px")
    return f"""
      {header("없던 것", 4, "앱 안의 후원 (3.1.1)", S.st)}
      {tag(S[0], "다음은 결제", "", "left:100px;top:200px", out=S[1])}
      {rule}{traces}{fixed}{term}{rate}{diff}{since}
    """


def s5():
    S = Cues(5)
    a_end = S[6]
    risk = card(S[0], "가이드라인 4.2", '<b class="big">웹사이트를 그냥 앱으로 감싼 것이면 반려</b>'
                "<ul><li>Duse Live 화면 = Rust로 쓴 UI가 웹뷰 안에서 그려진다</li></ul>",
                style="position:absolute;left:100px;top:200px;width:1100px", out=a_end)
    web = vs(S[3], 100, 480, 1100, "웹사이트 같았던 것", ["위쪽 메뉴", "모든 화면 아래의 바닥글", "길게 누르면 뜨는 링크 미리보기 (dioxus://)"],
             cls="bad", out=a_end, h=300)
    before = phone(S[2], "tabbar-after", 1320, 190, 360, crop=(0.0, 0.33), out=a_end, label="앱 화면 (웹뷰)")
    look = tag(S[4], "Apple이 보는 것: 웹과 같은가 ✕ · 앱으로서 쓸모가 있나 ✓", "", "left:100px;top:420px", out=a_end)
    left = vs(S[6], 100, 200, 620, "① 웹 티 지우기", [
        rv(S[7], "", "메뉴 → 아래 <b>탭 바</b>", tag="span"),
        rv(S[7] + 1.4, "", "바닥글은 계정 화면에만", tag="span"),
        rv(S[7] + 2.8, "", "글자 선택 · 길게 누르기 메뉴 막기", tag="span"),
    ], cls="blue", out=S[10], h=300)
    right = vs(S[8], 100, 540, 620, "② 휴대폰에서만 되는 기능", [
        "iPhone 공유 시트", "전체 화면 → 홈: 작은 화면(PiP)", "채널 팔로우 · 방송 시작 푸시",
    ], cls="good", out=S[10], h=300)
    phones = (phone(S[6] + 0.5, "account-menu", 780, 190, 330, crop=(0.0, 0.74), out=S[10], label="탭 바 · 내 정보 메뉴")
              + phone(S[9], "share-sheet", 1170, 190, 330, crop=(0.0, 0.74), out=S[10], label="공유 시트")
              + phone(S[9] + 2.0, "channel-follow-block", 1520, 190, 330, crop=(0.0, 0.74), out=S[10], label="팔로우"))
    flow = (box(100, 300, 300, S[10], "방송 시작", "PENDING → LIVE")
            + box(470, 300, 330, S[10] + 0.8, "서버", "팔로워의 기기 토큰", "blue")
            + box(870, 300, 280, S[10] + 1.6, "APNs", "Apple 푸시 서버")
            + box(1220, 300, 300, S[10] + 2.4, "iPhone 알림", "\"DuseLive 공식 방송 시작\"", "accent")
            + box(1590, 300, 230, S[10] + 3.2, "방송 화면", "알림을 누르면", "accent"))
    flow_arrows = canvas([arrow(405, 345, 462, 345, S[10] + 0.8), arrow(805, 345, 862, 345, S[10] + 1.6),
                          arrow(1155, 345, 1212, 345, S[10] + 2.4), arrow(1525, 345, 1582, 345, S[10] + 3.2)])
    settings = (phone(S[11], "account-settings", 1200, 470, 420, crop=(0.32, 0.53), label="내 계정 → 알림 설정")
                + tag(S[11] + 0.5, "첫 TestFlight 의견: 알림을 끌 곳이 없다 → 빌드 2", "", "left:100px;top:520px"))
    return f"""
      {header("없던 것", 5, "웹사이트처럼 보이는 앱 (4.2)", S.st)}
      {risk}{web}{before}{look}{left}{right}{phones}{flow}{flow_arrows}{settings}
    """


def s6():
    S = Cues(6)
    rows = [["방송 제목", ("Demo Live - 4", "bad"), ("Duse Live 24시간 소개 방송", "good")],
            ["동영상", ("demo vod 1 · 2", "bad"), ("지우고 직접 올린 쇼츠 3개", "good")],
            ["카드의 채널", ("@admin", "bad"), ("DuseLive 공식 (@duselive)", "good")],
            ["심사 계정 닉네임", ("demo", "bad"), ("duse_viewer", "good")]]
    return f"""
      {header("없던 것", 6, "데모처럼 보이는 콘텐츠 (2.1 · 2.2)", S.st)}
      {tag(S[1], "심사자는 앱 안의 콘텐츠도 본다", "", "left:100px;top:200px")}
      {table(S[2], 100, 280, 1180, ["", "전", "후"], rows, row_at=[S[2], S[2] + 1.5, S[2] + 3.0, S[6]], size=25)}
      {tag(S[3] + 3.0, "소개 방송: 직접 올린 쇼츠를 반복 송출", "accent", "left:100px;top:640px")}
      {tag(S[5], "데모 계정은 Apple이 요구한다 · 화면 닉네임에서만 demo를 뺀다", "", "left:100px;top:730px")}
      {phone(S[3], "shot-01-live-watch", 1400, 190, 360, crop=(0.0, 0.36), label="24시간 소개 방송")}
    """


def s7():
    S = Cues(7)
    steps = [("ios-release.sh", "운영 서버 · 릴리스 앱", ""), (".ipa", "배포 인증서로 서명", "blue"),
             ("altool 업로드", "App Store Connect API 키", "blue"), ("TestFlight", "약 2분 뒤 설치 가능", "accent")]
    at = [S[0], S[1], S[4], S[5]]
    flow = "".join(box(100 + i * 440, 220, 380, at[i], t, d, c) for i, (t, d, c) in enumerate(steps))
    arr = canvas([arrow(485 + i * 440, 270, 532 + i * 440, 270, at[i + 1]) for i in range(3)])
    added = (tag(S[2], "Dioxus가 만든 iOS 앱에 빠져 있던 것", "", "left:100px;top:400px")
             + "<div class='hero-row' style='position:absolute;left:100px;top:470px'>"
             + chips(S[3], ["＋ 아이콘 에셋 카탈로그 (Assets.car)", "＋ 개인정보 매니페스트 (PrivacyInfo.xcprivacy)"], step=0.8, cls="chip ok") + "</div>")
    tl = rv(S[6], "timeline", "".join([
        "<div class='tstep done'><b>가입</b><small>12-09 17:06</small></div><span class='ta'>→</span>",
        "<div class='tstep done'><b>빌드 1</b><small>12-09 21:53</small></div><span class='ta'>→</span>",
        rv(S[7], "tstep done", "<b>빌드 2</b><small>알림 설정</small>") + "<span class='ta'>→</span>",
        rv(S[7] + 1.5, "tstep done", "<b>빌드 3</b><small>재로그인 · 내 목소리</small>") + "<span class='ta'>→</span>",
        "<div class='tstep'><b>빌드 4</b><small>12-10 · 뒤에서</small></div>",
    ]), style="left:100px;top:640px")
    return f"""
      {header("빌드", 7, "빌드와 TestFlight", S.st)}
      {flow}{arr}{added}{tl}
    """


def s8():
    S = Cues(8)
    page = card(S[0], "제품 페이지 글", "<ul><li>PC 카메라 → iPhone 카메라</li><li>다른 플랫폼 이름 뺌</li>"
                + rv(S[2], "", "\"베타 · 테스트 · 데모\" 쓰지 않음", tag="li") + "</ul>",
                style="position:absolute;left:100px;top:200px;width:820px")
    label = (tag(S[3], "개인정보 라벨: 모으는 것 다섯 가지", "", "left:100px;top:470px")
             + "<div class='hero-row' style='position:absolute;left:100px;top:530px;width:860px'>"
             + chips(S[4], ["이메일", "사진 · 동영상", "소리", "그 밖의 사용자 콘텐츠", "회원 ID"], step=0.6) + "</div>"
             + tag(S[5], "앱 기능에만 · 추적 없음", "accent", "left:100px;top:680px"))
    notes = code_card(S[6], 1000, 200, 820, "App Review Notes (발췌)", """Background audio: it is used only for
  Picture in Picture.
Native features (Guideline 4.2): … camera and
  microphone, push notifications, PiP, share sheet
User-generated content (Guideline 1.2): word filter,
  report, block, reviews reports within 24 hours
24-hour intro broadcast: not a demo version
Payments: donations are hidden in the iOS app.""", lang="plain", size=20, marks=[(0, 8, S[8], None)])
    return f"""
      {header("빌드", 8, "제품 페이지와 심사 메모", S.st)}
      {page}{label}{notes}
      {tag(S[7], "반려될 만한 지점을 먼저 설명한다", "", "left:1000px;top:470px", out=S[8])}
    """


def s9():
    S = Cues(9)
    return f"""
      {header("반전", 9, "반려가 없었던 진짜 이유", S.st)}
      {bubble(S[1], "AI · 12-10 18:36", "앱 정보, 개인정보, 가격까지 채워 저장했습니다.", "ai", 100, 210, 900)}
      {rv(S[2], "slot", "<b>iPhone 6.9형 스크린샷</b><small>0장</small>", style="left:1100px;top:200px;width:720px;height:250px")}
      {tag(S[3], "20분 전 점검: \"스크린샷 … 칸이 아직 비어 있어서\" — 스스로 적어 놓고도 빠뜨림", "", "left:100px;top:380px")}
      {bubble(S[5], "사용자 · 12-10 18:37", "스크린샷을 하나도 안올렸는데? 이러면 반려당해", "user", 820, 500, 1000)}
      {tag(S[7], "스크린샷이 없으면 제출 버튼부터 막힌다", "", "left:100px;top:700px")}
      {tag(S[9], "→ 찍다가 반려될 만한 것들이 나왔다", "accent", "left:100px;top:780px")}
    """


def s10():
    S = Cues(10)
    a_end = S[5]
    a = (vs(S[0], 100, 200, 820, "① 다시 생긴 시험 방송", ["\"qqqq\" · \"바바바\" · \"방방방\"", "\"소리가 잘들리나요?\"",
                                                     rv(S[2], "", "DB 백업 → 시험 방송 4 · 옛 소개 방송 1 · 댓글 15 삭제", tag="span")], cls="bad", out=a_end, h=360)
         + vs(S[3], 1000, 200, 820, "② 영상 설명", ["<span class='strike'>유x브에 업로드한 쇼츠 영상입니다.</span>",
                                                rv(S[4], "", "→ 쿠키의 HttpOnly 옵션이 무엇이고 왜 쓰는지 2분 안에 정리한 영상입니다.", tag="span")],
              cls="gold", out=a_end, h=360))
    b_end = S[13]
    before = phone(S[5] + 0.3, "tabbar-before", 100, 190, 340, label="고치기 전: 탭 바가 떠 있다", lcls="bad")
    dev = tag(S[7], "개발자 폰: 홈 버튼 아이폰 → 멀쩡", "", "left:520px;top:200px", out=b_end)
    nums = (rv(S[9], "big-num", "<b class='x'>860</b><small>웹 화면 높이 (innerHeight)</small>", style="left:520px;top:300px;width:360px", out=b_end)
            + rv(S[9] + 1.0, "big-num", "<b class='o'>956</b><small>이어야 할 높이</small>", style="left:940px;top:300px;width:360px", out=b_end)
            + rv(S[10], "eq", "956 <span class='op'>−</span> 62 <span class='op'>−</span> 34 <span class='op'>=</span> <span class='r'>860</span>",
                 style="left:520px;top:520px", out=b_end)
            + rv(S[10] + 1.5, "", "<span class='muted' style='font-size:22px'>위 다이내믹 아일랜드 쪽 62 · 아래 홈 표시줄 쪽 34</span>",
                 style="position:absolute;left:520px;top:610px", out=b_end))
    why = (box(520, 680, 640, S[11], "여백이 두 번", "CSS <code>env(safe-area-inset-*)</code><br>+ iOS 웹뷰 자동 여백 (contentInsetAdjustment)", "red", out=b_end)
           + box(1200, 680, 620, S[12], "홈 버튼 아이폰", "안전 영역 = 0 → 차이가 없다", "", out=b_end))
    fix = code_card(S[13], 520, 200, 820, "app/src/ios.rs (요약)", """scroll_view.setContentInsetAdjustmentBehavior(Never)
// 이미 계산된 높이는 그대로 → 다시 계산시키기
let frame = web_view.frame();
web_view.setFrame(frame - 1pt);
web_view.setFrame(frame);""", lang="plain", size=21, marks=[(0, 0, S[13], None), (2, 4, S[14], None)])
    tries = tag(S[15], "다섯 번째 시도", "", "left:520px;top:470px")
    after = phone(S[15] + 0.5, "tabbar-after", 1440, 190, 340, label="고친 뒤: 맨 아래", lcls="good")
    reviewer = tag(S[16], "최신 아이폰으로 봤다면 깨진 화면", "", "left:520px;top:560px")
    done = tag(S[17], "빌드 4 → 스크린샷 4장 다시 → 19:07 제출", "accent", "left:520px;top:650px")
    return f"""
      {header("반전", 10, "찍다가 찾은 세 가지", S.st)}
      {a}{before}{dev}{nums}{why}{fix}{tries}{after}{reviewer}{done}
    """


def s11():
    S = Cues(11)
    a_end = S[2]
    cmp = table(S[0], 100, 200, 1720, ["", "Microsoft Store", "App Store"], [
        [("등록 비용", "k"), "개인 무료", "연 129,000원"],
        [("서명", "k"), "Microsoft가 MSIX에 서명", "개발자가 배포 인증서로 서명"],
        [("핵심 조항", "k"), "7.20 (사용자 콘텐츠)", "1.2 (사용자 콘텐츠) · 4.2 (웹 포장) · 3.1.1 (결제)"],
        [("새로 만든 것", "k"), "신고 · 운영 · 약관 · 탈퇴 · 이메일 인증", "차단 · 금칙어 · 후원 숨김 · 탭 바 · 푸시 · 팔로우"],
        [("제출 → 게시", "k"), "12-03 → 12-04", "12-10 19:07 → 12-11 01:37"],
        [("반려", "k"), ("0번", "good"), ("0번", "good")],
    ], out=a_end, row_at=[S[0] + 0.3 + i * 0.5 for i in range(6)], size=25)
    ls = [("1", "스토어마다 기준이 다르다", "한 곳을 통과해도 다른 곳은 다시 맞춘다", S[3]),
          ("2", "웹뷰 앱은 기능으로 증명", "탭 바 · 공유 · 푸시 · PiP", S[5]),
          ("3", "보고로 끝내지 않는다", "심사자의 눈으로 직접 찍어 본 마지막 한 시간", S[6])]
    lessons = "".join(rv(at, "lesson", f"<span>{n}</span><b>{esc(t)}</b><small>{esc(d)}</small>",
                         style=f"left:{100 + i * 590}px;top:280px;width:550px;height:330px", out=S[8])
                      for i, (n, t, d, at) in enumerate(ls))
    return f"""
      {header("정리", 11, "결과와 교훈", S.st)}
      {cmp}
      {tag(S[2], "배운 것 세 가지", "", "left:100px;top:200px", out=S[8])}
      {lessons}
      {rv(S[8], "outro", '<div class="eyebrow">Web Broadcast ⑩</div><h1 class="logo" style="font-size:80px;text-align:center">App Store에<br>Duse Live 올리기</h1><p>감사합니다</p>')}
    """


SCENE_FUNCS = [s0, s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11]
