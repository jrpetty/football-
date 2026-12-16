// Draws the share card (tonight's session) as a PNG on a canvas. Only the numbers in SessionCard go on it.

import type { SessionCard } from '../core/hunger/shareCard.ts'

const W = 1200
const H = 675
const C = { bg: '#0a0e14', panel: '#131a24', line: '#232c3a', text: '#e8edf4', text2: '#b3bdcb', text3: '#7f8a9b', accent: '#5b93ff', good: '#2fb3a6', bad: '#e5484d', strong: '#9cbcff' }
const FONT = '"Segoe UI", system-ui, -apple-system, "Helvetica Neue", Arial, sans-serif'

function round(g: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
  g.beginPath()
  g.moveTo(x + r, y)
  g.arcTo(x + w, y, x + w, y + h, r)
  g.arcTo(x + w, y + h, x, y + h, r)
  g.arcTo(x, y + h, x, y, r)
  g.arcTo(x, y, x + w, y, r)
  g.closePath()
}

function fit(g: CanvasRenderingContext2D, text: string, max: number): string {
  if (g.measureText(text).width <= max) return text
  let t = text
  while (t.length > 1 && g.measureText(`${t}…`).width > max) t = t.slice(0, -1)
  return `${t}…`
}

export function drawShareCard(canvas: HTMLCanvasElement, c: SessionCard, who: string): void {
  canvas.width = W
  canvas.height = H
  const g = canvas.getContext('2d')
  if (!g) return
  g.fillStyle = C.bg
  g.fillRect(0, 0, W, H)
  const grad = g.createLinearGradient(0, 0, W, 0)
  grad.addColorStop(0, C.accent)
  grad.addColorStop(1, C.good)
  g.fillStyle = grad
  g.fillRect(0, 0, W, 6)

  // Header
  g.textBaseline = 'alphabetic'
  g.fillStyle = C.text3
  g.font = `600 20px ${FONT}`
  const day = new Date(c.to).toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long' })
  g.fillText(`HUNGER  ·  ${day}${who ? `  ·  ${who}` : ''}`.toUpperCase(), 48, 62)
  g.fillStyle = C.text
  g.font = `700 60px ${FONT}`
  g.fillText(c.headline, 48, 128)

  // Run strip: one block per raid
  const n = c.run.length
  const bw = Math.min(46, (W - 96 - (n - 1) * 6) / n)
  c.run.forEach((ok, i) => {
    g.fillStyle = ok ? C.good : C.bad
    round(g, 48 + i * (bw + 6), 152, bw, 14, 4)
    g.fill()
  })
  g.fillStyle = C.text3
  g.font = `500 16px ${FONT}`
  g.fillText('raid by raid: green out alive, red died', 48, 190)

  // Stat tiles. The fourth is whatever the session has most to say about: the haul, else quests, challenges or time.
  const span = c.to - c.from
  const clock = (ms: number) => (ms >= 3_600_000 ? `${Math.floor(ms / 3_600_000)} h ${Math.round((ms % 3_600_000) / 60_000)} min` : `${Math.max(1, Math.round(ms / 60_000))} min`)
  const scored = c.challenges.filter((x) => x.done !== null).length
  const fourth: [string, string, string] = c.worth
    ? ['Brought out', c.worthText, c.best && c.raids > 1 ? `best haul ${c.best.text}` : '']
    : c.quests
      ? ['Quests ticked', String(c.quests), c.raids ? `${(c.quests / c.raids).toFixed(1)} a raid` : '']
      : scored
        ? ['Challenges', `${c.beaten} of ${scored}`, 'beaten']
        : c.minutes
          ? ['In raids', clock(c.minutes * 60_000), '']
          : ['Brought out', 'Nothing', 'no haul counted']
  const tiles: [string, string, string][] = [
    ['Raids', String(c.raids), c.minutes ? `${clock(c.minutes * 60_000)} in raids` : span > 10 * 60_000 ? `over ${clock(span)}` : ''],
    ['Got out', `${c.out} of ${c.raids}`, `${Math.round((c.out / c.raids) * 100)}%${c.streak >= 2 ? `  ·  ${c.streak} in a row` : ''}`],
    ['Player kills', String(c.totalKills), c.raids ? `${(c.totalKills / c.raids).toFixed(1)} a raid` : ''],
    fourth,
  ]
  const tw = (W - 96 - 3 * 16) / 4
  tiles.forEach(([label, value, sub], i) => {
    const x = 48 + i * (tw + 16)
    g.fillStyle = C.panel
    round(g, x, 214, tw, 132, 12)
    g.fill()
    g.strokeStyle = C.line
    g.lineWidth = 1
    g.stroke()
    g.fillStyle = C.text3
    g.font = `600 16px ${FONT}`
    g.fillText(label.toUpperCase(), x + 18, 246)
    g.fillStyle = C.text
    // As large as fits the tile: long money ("1 gold 23 silver 45 copper") steps down, and only then is cut.
    for (let size = 44; size >= 18; size -= 2) {
      g.font = `700 ${size}px ${FONT}`
      if (g.measureText(value).width <= tw - 36) break
    }
    g.fillText(fit(g, value, tw - 36), x + 18, 300)
    g.fillStyle = C.text2
    g.font = `500 16px ${FONT}`
    g.fillText(fit(g, sub, tw - 36), x + 18, 328)
  })

  // Left column: kills by who (bars)
  const colY = 392
  g.fillStyle = C.text3
  g.font = `600 16px ${FONT}`
  g.fillText('KILLS', 48, colY)
  const kills = c.kills.slice(0, 5)
  const top = Math.max(1, ...kills.map((k) => k.n))
  if (!kills.length) {
    g.fillStyle = C.text2
    g.font = `500 20px ${FONT}`
    g.fillText('None counted', 48, colY + 36)
  }
  kills.forEach((k, i) => {
    const y = colY + 22 + i * 40
    g.fillStyle = C.text
    g.font = `600 20px ${FONT}`
    g.fillText(fit(g, k.who, 150), 48, y + 20)
    const bwid = Math.max(6, (k.n / top) * 280)
    g.fillStyle = k.who === 'You' ? C.accent : C.strong
    round(g, 210, y + 4, bwid, 20, 4)
    g.fill()
    g.fillStyle = C.text
    g.fillText(String(k.n), 210 + bwid + 10, y + 20)
  })

  // Right column: challenges, then maps
  const rx = 640
  g.fillStyle = C.text3
  g.font = `600 16px ${FONT}`
  g.fillText(c.challenges.length ? 'CHALLENGES' : 'MAPS', rx, colY)
  let y = colY + 22
  for (const ch of c.challenges.slice(0, 4)) {
    g.fillStyle = ch.done === null ? C.text3 : ch.done ? C.good : C.bad
    round(g, rx, y + 6, 14, 14, 3)
    g.fill()
    g.fillStyle = C.text
    g.font = `600 20px ${FONT}`
    const tail = `${ch.done === null ? 'not scored' : ch.done ? 'beaten' : 'not beaten'}${ch.score !== null ? `  ·  score ${ch.score}` : ''}`
    g.fillText(fit(g, ch.title, 300), rx + 26, y + 20)
    g.fillStyle = C.text2
    g.font = `500 18px ${FONT}`
    g.fillText(tail, rx + 340, y + 20)
    y += 36
  }
  if (c.challenges.length && c.maps.length) {
    y += 8
    g.fillStyle = C.text3
    g.font = `600 16px ${FONT}`
    g.fillText('MAPS', rx, y + 14)
    y += 26
  }
  for (const m of c.maps.slice(0, c.challenges.length ? 2 : 4)) {
    if (y > H - 80) break
    g.fillStyle = C.text
    g.font = `600 20px ${FONT}`
    g.fillText(fit(g, m.map, 300), rx, y + 20)
    g.fillStyle = C.text2
    g.font = `500 18px ${FONT}`
    g.fillText(`${m.n} raid${m.n === 1 ? '' : 's'}, out of ${m.out}`, rx + 340, y + 20)
    y += 34
  }

  // Footer
  g.fillStyle = C.line
  g.fillRect(48, H - 58, W - 96, 1)
  g.fillStyle = C.text3
  g.font = `500 16px ${FONT}`
  g.fillText(`${c.quests ? `${c.quests} quest${c.quests === 1 ? '' : 's'} ticked  ·  ` : ''}From my own notes, counted by me`, 48, H - 26)
  g.textAlign = 'right'
  g.fillText('Sightline Coach', W - 48, H - 26)
  g.textAlign = 'left'
}

export function canvasPng(canvas: HTMLCanvasElement): Promise<Uint8Array | null> {
  return new Promise((resolve) => canvas.toBlob((b) => (b ? void b.arrayBuffer().then((a) => resolve(new Uint8Array(a)), () => resolve(null)) : resolve(null)), 'image/png'))
}

export async function copyCanvas(canvas: HTMLCanvasElement): Promise<boolean> {
  try {
    const blob = await new Promise<Blob | null>((r) => canvas.toBlob(r, 'image/png'))
    if (!blob || typeof ClipboardItem === 'undefined') return false
    await navigator.clipboard.write([new ClipboardItem({ 'image/png': blob })])
    return true
  } catch {
    return false
  }
}
