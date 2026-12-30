// The picture behind the loading and title screens: the people on the wall and
// the horde out in the fog, rendered in Blender as two layers that slide over
// each other. Between them drift fog and sparks from the fires.
import { back, front } from '../art/title.js'
import { h } from '../core/util.js'

const calm = () => matchMedia('(prefers-reduced-motion: reduce)').matches
let art = null

export const artOn = () => !!art
export function showArt(hud) {
  if (art) return
  const b = h('img.ka-back', { src: back, alt: '', draggable: false })
  const f = h('img.ka-front', { src: front, alt: '', draggable: false })
  const air = h('canvas.ka-air')
  const el = h('div.keyart', b, air, f, h('div.ka-lamp'), h('div.ka-shade'))
  hud.prepend(el)
  const g = air.getContext('2d')
  const still = calm()
  let mx = 0, my = 0, x = 0, y = 0, on = true, last = performance.now(), t = 0, W = 0, H = 0
  const size = () => {
    W = air.width = Math.min(1280, innerWidth)
    H = air.height = Math.round((W * innerHeight) / Math.max(1, innerWidth))
  }
  size()
  const move = (e) => {
    mx = e.clientX / innerWidth - 0.5
    my = e.clientY / innerHeight - 0.5
  }
  const R = Math.random
  // near sparks rise past the wall, far ones hang over the horde
  const sparks = Array.from({ length: 64 }, () => ({ x: R(), y: R(), v: 0.02 + R() * 0.06, s: R(), p: R() * 6.28 }))
  const puffs = Array.from({ length: 7 }, (_, i) => ({ x: R() * 1.4 - 0.2, y: 0.5 + R() * 0.16, r: 0.2 + R() * 0.2, v: (i % 2 ? 1 : -1) * (0.004 + R() * 0.006), a: 0.05 + R() * 0.05 }))
  const draw = (now) => {
    if (!on) return
    if (!still) requestAnimationFrame(draw)
    const dt = Math.min(0.1, (now - last) / 1000)
    // half the frames are plenty, and leave the graphics to the camp loading
    if (!still && dt < 0.03) return
    last = now
    t += dt
    x += (mx - x) * Math.min(1, dt * 2.5)
    y += (my - y) * Math.min(1, dt * 2.5)
    const dx = x + Math.sin(t * 0.11) * 0.22, dy = y * 0.6 + Math.sin(t * 0.083) * 0.12
    b.style.transform = `scale(1.05) translate(${(-dx * 0.7).toFixed(3)}%, ${(-dy * 0.7).toFixed(3)}%)`
    f.style.transform = `scale(1.075) translate(${(-dx * 2.6).toFixed(3)}%, ${(0.6 - dy * 1.6).toFixed(3)}%)`
    g.clearRect(0, 0, W, H)
    g.globalCompositeOperation = 'lighter'
    for (const p of puffs) {
      p.x += p.v * dt
      if (p.x > 1.3) p.x = -0.3
      if (p.x < -0.3) p.x = 1.3
      const X = p.x * W, Y = p.y * H, r = p.r * W
      const q = g.createRadialGradient(X, Y, 0, X, Y, r)
      q.addColorStop(0, `rgba(190,96,48,${p.a})`)
      q.addColorStop(1, 'rgba(190,96,48,0)')
      g.setTransform(1, 0, 0, 0.32, 0, Y * 0.68)
      g.fillStyle = q
      g.fillRect(X - r, Y - r, r * 2, r * 2)
    }
    g.setTransform(1, 0, 0, 1, 0, 0)
    for (const s of sparks) {
      s.y -= s.v * dt
      s.x += Math.sin(t * 0.9 + s.p) * 0.012 * dt + 0.006 * dt
      if (s.y < 0.02) {
        s.y = 0.78
        s.x = R()
      }
      const a = Math.min(1, (0.8 - s.y) * 6) * Math.min(1, s.y * 2.2) * (0.5 + 0.5 * Math.sin(t * (3 + s.s * 5) + s.p))
      if (a <= 0) continue
      g.fillStyle = `rgba(255,${(120 + s.s * 70) | 0},50,${(a * 0.9).toFixed(3)})`
      const r = 0.7 + s.s * 1.5
      g.fillRect(s.x * W, s.y * H, r, r * 1.3)
    }
  }
  addEventListener('resize', size)
  addEventListener('pointermove', move, { passive: true })
  art = {
    drop() {
      art = null
      removeEventListener('resize', size)
      removeEventListener('pointermove', move)
      el.classList.add('go')
      setTimeout(() => {
        on = false
        el.remove()
      }, 900)
    },
  }
  requestAnimationFrame(draw)
}
export const dropArt = () => art?.drop()
