// App Store의 Duse Live 페이지를 로그인 없이 찍는다. puppeteer 없이 Chrome DevTools Protocol을 바로 쓴다.
//
//   node presentation/app-store/tools/capture-store.mjs
//
// 결과: video/assets/screens/appstore-page.png (1440×900, 2배 해상도)
// 판매자 이름(실명)은 키체인의 "Apple Distribution: 이름 (팀)" 인증서에서 읽어 ■■■로 바꾼 뒤 찍는다.
// 이름을 이 파일에 적지 않기 위해서다. 찍은 뒤 화면 글자에 이름이 남아 있으면 멈춘다.
import { spawn, execFileSync } from 'node:child_process'
import { mkdirSync, writeFileSync, mkdtempSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { tmpdir } from 'node:os'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const OUT = join(HERE, '../video/assets/screens')
mkdirSync(OUT, { recursive: true })
const URL = 'https://apps.apple.com/kr/app/duse-live/id6845016458'

const ids = execFileSync('security', ['find-identity', '-v', '-p', 'codesigning'], { encoding: 'utf8' })
const m = ids.match(/Apple Distribution: (.+?) \(/)
if (!m) throw new Error('배포 인증서에서 이름을 찾지 못했다')
const SECRETS = [m[1], ...m[1].split(/\s+/).filter((w) => w.length >= 2)]

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const port = 9333
const chrome = spawn('/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', [
  '--headless=new', `--remote-debugging-port=${port}`, '--lang=ko-KR', '--hide-scrollbars',
  `--user-data-dir=${mkdtempSync(join(tmpdir(), 'cap-'))}`, 'about:blank',
], { stdio: 'ignore' })

try {
  let target
  for (let i = 0; i < 50 && !target; i++) {
    await sleep(200)
    try { target = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find((t) => t.type === 'page') } catch {}
  }
  const ws = new WebSocket(target.webSocketDebuggerUrl)
  await new Promise((r) => ws.addEventListener('open', r, { once: true }))
  let seq = 0
  const pending = new Map()
  ws.addEventListener('message', (e) => {
    const msg = JSON.parse(e.data)
    if (msg.id && pending.has(msg.id)) { pending.get(msg.id)(msg); pending.delete(msg.id) }
  })
  const send = (method, params = {}) => new Promise((resolve, reject) => {
    const id = ++seq
    pending.set(id, (msg) => (msg.error ? reject(new Error(msg.error.message)) : resolve(msg.result)))
    ws.send(JSON.stringify({ id, method, params }))
  })
  const evaluate = async (fn, arg) => (await send('Runtime.evaluate', {
    expression: `(${fn})(${JSON.stringify(arg)})`, returnByValue: true, awaitPromise: true,
  })).result.value

  await send('Emulation.setDeviceMetricsOverride', { width: 1440, height: 900, deviceScaleFactor: 2, mobile: false })
  await send('Network.enable')
  await send('Network.setExtraHTTPHeaders', { headers: { 'Accept-Language': 'ko-KR,ko;q=0.9' } })
  await send('Page.enable')
  await send('Page.navigate', { url: URL })
  await sleep(6000)

  // 그림자 DOM까지 돌며 이름이 든 글자를 ■■■로 바꾼다.
  const scrub = (secrets) => {
    let text = ''
    const visit = (root) => {
      const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT)
      while (w.nextNode()) {
        const n = w.currentNode
        if (n.nodeType === Node.TEXT_NODE) {
          let v = n.nodeValue
          for (const s of secrets) v = v.replace(new RegExp(s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'gi'), '■■■')
          if (v !== n.nodeValue) n.nodeValue = v
          text += v + '\n'
        } else if (n.shadowRoot) visit(n.shadowRoot)
      }
    }
    visit(document)
    const left = secrets.some((s) => text.toLowerCase().includes(s.toLowerCase()))
    return { left, chars: text.length }
  }
  const r = await evaluate(scrub, SECRETS)
  if (r.left) throw new Error('이름이 화면에 남아 있어 찍지 않았다')
  await sleep(500)
  const shot = await send('Page.captureScreenshot', { format: 'png' })
  const file = join(OUT, 'appstore-page.png')
  writeFileSync(file, Buffer.from(shot.data, 'base64'))
  console.log(`찍음: ${file} (글자 ${r.chars}자 검사, 이름 없음)`)
  ws.close()
} finally {
  chrome.kill()
}
