// Who you are to a camp. Each browser keeps one random secret (mp.js
// `myKey`). A camp never sees it: it gets a hash made for that camp alone, so
// whoever runs one camp can't use what they were given to pose as you in
// another. Written out here because crypto.subtle is missing on plain http.
const K = []
const H0 = []
for (let n = 2; K.length < 64; n++) {
  let prime = true
  for (let i = 2; i * i <= n; i++) if (n % i === 0) prime = false
  if (!prime) continue
  if (H0.length < 8) H0.push((Math.sqrt(n) * 2 ** 32) | 0)
  K.push((Math.cbrt(n) * 2 ** 32) | 0)
}
const rot = (x, n) => (x >>> n) | (x << (32 - n))
export function sha256(text) {
  const msg = new TextEncoder().encode(text)
  const len = ((msg.length + 9 + 63) >> 6) << 6
  const b = new Uint8Array(len)
  b.set(msg)
  b[msg.length] = 0x80
  const v = new DataView(b.buffer)
  v.setUint32(len - 4, msg.length * 8)
  const h = H0.slice()
  const w = new Int32Array(64)
  for (let o = 0; o < len; o += 64) {
    for (let i = 0; i < 16; i++) w[i] = v.getInt32(o + i * 4)
    for (let i = 16; i < 64; i++) {
      const a = w[i - 15]
      const c = w[i - 2]
      w[i] = (w[i - 16] + (rot(a, 7) ^ rot(a, 18) ^ (a >>> 3)) + w[i - 7] + (rot(c, 17) ^ rot(c, 19) ^ (c >>> 10))) | 0
    }
    let [A, B, C, D, E, F, G, H] = h
    for (let i = 0; i < 64; i++) {
      const t1 = (H + (rot(E, 6) ^ rot(E, 11) ^ rot(E, 25)) + ((E & F) ^ (~E & G)) + K[i] + w[i]) | 0
      const t2 = ((rot(A, 2) ^ rot(A, 13) ^ rot(A, 22)) + ((A & B) ^ (A & C) ^ (B & C))) | 0
      H = G
      G = F
      F = E
      E = (D + t1) | 0
      D = C
      C = B
      B = A
      A = (t1 + t2) | 0
    }
    const r = [A, B, C, D, E, F, G, H]
    for (let i = 0; i < 8; i++) h[i] = (h[i] + r[i]) | 0
  }
  return h.map((x) => (x >>> 0).toString(16).padStart(8, '0')).join('')
}
export const campKey = (secret, code) => sha256(`holdout:${String(code).toUpperCase()}:${secret}`).slice(0, 40)
