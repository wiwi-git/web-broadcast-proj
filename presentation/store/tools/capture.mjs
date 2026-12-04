// Store 상세 페이지와 live.duse.dev의 약관·개인정보처리방침을 로그인 없이 찍는다.
//
//   PUPPETEER_CORE=<puppeteer-core 경로> node presentation/store/tools/capture.mjs
//
// 결과: video/assets/screens/*.png (1440×900, 2배 해상도).
// 게시자 표시 이름(실명)은 매니페스트에서 읽어, 그 글자가 든 요소를 흐리게 한 뒤 찍는다.
// 이름을 이 파일에 적지 않기 위해서다. 찍은 뒤 화면 글자에 그 이름이 남았는지 검사해 알려 준다.
import { createRequire } from 'node:module'
import { mkdirSync, readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const require = createRequire(import.meta.url)
const puppeteer = require(process.env.PUPPETEER_CORE)
const HERE = dirname(fileURLToPath(import.meta.url))
const SCREENS = join(HERE, '../video/assets/screens')
mkdirSync(SCREENS, { recursive: true })
const manifest = readFileSync(join(HERE, '../../../app/msix/AppxManifest.xml'), 'utf8')
const SECRET = manifest.match(/<PublisherDisplayName>([^<]+)</)[1].trim()
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const browser = await puppeteer.launch({
  executablePath: '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  headless: true,
  args: ['--lang=ko-KR'],
})
const page = await browser.newPage()
await page.setViewport({ width: 1440, height: 900, deviceScaleFactor: 2 })
await page.setExtraHTTPHeaders({ 'Accept-Language': 'ko-KR,ko;q=0.9' })

// Store 웹은 Shadow DOM을 써서 document.body.innerText에 글자가 나오지 않는다. 그림자 안까지 다 돈다.
async function hideSecret() {
  return page.evaluate((secret) => {
    let hidden = 0
    let text = ''
    const visit = (root) => {
      const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT)
      while (walker.nextNode()) {
        const n = walker.currentNode
        if (n.nodeType === Node.TEXT_NODE) {
          if (n.nodeValue.includes(secret)) {
            n.nodeValue = n.nodeValue.replaceAll(secret, '■■■')
            hidden++
          }
          text += n.nodeValue + ' '
        } else if (n.shadowRoot) {
          visit(n.shadowRoot)
        }
      }
    }
    visit(document.body)
    return { hidden, leaked: text.includes(secret), text: text.replace(/\s+/g, ' ') }
  }, SECRET)
}

async function shot(name, url, { wait = 2500, scrollTo } = {}) {
  await page.goto(url, { waitUntil: 'networkidle2', timeout: 60000 })
  await sleep(wait)
  if (scrollTo) await page.evaluate((y) => window.scrollTo(0, y), scrollTo)
  await sleep(500)
  const { hidden, leaked, text } = await hideSecret()
  if (leaked) throw new Error(`${name}: publisher name still in the page`)
  await page.screenshot({ path: join(SCREENS, `${name}.png`) })
  console.log(`${name}: replaced ${hidden} text node(s)`)
  console.log('  ', text.slice(0, 260))
}

await shot('store-page', 'https://apps.microsoft.com/detail/9np41b1xvgm7?hl=ko-KR&gl=KR', { wait: 4000 })
await shot('store-page-more', 'https://apps.microsoft.com/detail/9np41b1xvgm7?hl=ko-KR&gl=KR', { wait: 3000, scrollTo: 700 })
await shot('terms', 'https://live.duse.dev/terms#community-guidelines', { wait: 2000 })
await shot('privacy', 'https://live.duse.dev/privacy', { wait: 2000 })
await browser.close()
