// What kind of screen this is, and words to match. `touch`: fingers are the
// main way in. `phone`: too small for the desktop layout, so the tab bar and
// sheets take over (see phone.css and ui/phone.js); `side`: a phone held
// sideways. No imports, and nothing here runs without a page: the server
// loads the same helpers.
const mq = (q) => typeof matchMedia === 'function' && matchMedia(q).matches
export const screenIs = { touch: false, phone: false, side: false, ios: false, app: false }

let forced = false
// Called at the start and on every resize or turn of the phone.
export function readScreen(w = window.innerWidth, hh = window.innerHeight) {
  const s = screenIs
  // a keyboard sliding up is not the phone being turned
  if (s.phone && !s.side && document.activeElement?.matches?.('input, textarea')) hh = Math.max(hh, w + 1)
  s.touch = forced || mq('(pointer: coarse)')
  s.phone = s.touch ? Math.min(w, hh) < 600 || w < 900 : w < 700
  s.side = s.phone && w > hh && hh < 600
  s.ios = /iP(hone|ad|od)/.test(navigator.userAgent) || (/Mac/.test(navigator.platform || '') && navigator.maxTouchPoints > 1)
  s.app = mq('(display-mode: standalone)') || mq('(display-mode: fullscreen)') || !!navigator.standalone
  const c = document.body?.classList
  if (c) {
    c.toggle('touch', s.touch)
    c.toggle('phone', s.phone)
    c.toggle('side', s.side)
    c.toggle('upright', s.phone && !s.side)
  }
  return s
}
// A real finger on a screen that never said it was a touch screen.
export function sawFinger() {
  if (screenIs.touch || forced || mq('(any-pointer: fine)')) return false
  forced = true
  return true
}

// "Click" is for a mouse. Everything put on screen through h() comes by here.
const CLICK = /(^|[^a-z-])(double-)?click(s|ed|ing)?(?![a-z])/gi
export function words(t) {
  if (!screenIs.touch || typeof t !== 'string' || !/click/i.test(t)) return t
  return t.replace(CLICK, (m, pre, dbl = '', end = '') => {
    const up = m[pre.length] === m[pre.length].toUpperCase()
    const tap = { '': 'tap', s: 'taps', ed: 'tapped', ing: 'tapping' }[end.toLowerCase()]
    const out = dbl ? `double-${tap}` : tap
    return pre + (up ? out[0].toUpperCase() + out.slice(1) : out)
  })
}
// One wording for a mouse, another for a finger.
export const byHand = (mouse, finger) => (screenIs.touch ? finger : mouse)

// A tick in the hand, where the phone has one (iPhones keep theirs to apps).
export function buzz(ms = 8) {
  if (!screenIs.touch) return
  try {
    navigator.vibrate?.(ms)
  } catch {}
}
