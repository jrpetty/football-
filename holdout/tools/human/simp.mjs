import { MeshoptSimplifier as S } from 'meshoptimizer'
import fs from 'fs'
await S.ready
const b = fs.readFileSync('simp.bin'); const nv = b.readUInt32LE(0), nt = b.readUInt32LE(4)
let o = 8; const f32 = (n) => { const a = new Float32Array(b.buffer.slice(b.byteOffset + o, b.byteOffset + o + n * 4)); o += n * 4; return a }
const PM = f32(nv * 3), PF = f32(nv * 3); const tri = new Uint32Array(b.buffer.slice(b.byteOffset + o, b.byteOffset + o + nt * 12)); o += nt * 12; const W = f32(nv * 28)
const G=['root','hips','spine','chest','neck','head','shoulderL','upperArmL','foreArmL','handL','shoulderR','upperArmR','foreArmR','handR','thighL','shinL','footL','thighR','shinR','footR','jaw','fingersL','tipsL','thumbL','fingersR','tipsR','thumbR','lids']
const reg = (v) => { let m = 0, k = 0; for (let g = 0; g < 28; g++) if (W[v * 28 + g] > m) { m = W[v * 28 + g]; k = g } const n = G[k]; return /head|jaw|lids/.test(n) ? 0 : /hand|finger|tips|thumb/.test(n) ? 1 : /foot/.test(n) ? 2 : 3 }
const R = [...Array(nv).keys()].map(reg)
const pos = new Float32Array(nv * 3); for (let i = 0; i < nv * 3; i++) pos[i] = (PM[i] + PF[i]) / 2
// normals + the female difference as attributes so both shapes survive
const nor = new Float32Array(nv * 3)
const map = new Map(); const rep = new Uint32Array(nv); for (let i = 0; i < nv; i++) { const k = pos.slice(i * 3, i * 3 + 3).join(); if (!map.has(k)) map.set(k, i); rep[i] = map.get(k) }
for (let t = 0; t < nt; t++) { const [a, c, d] = [0, 1, 2].map((k) => tri[t * 3 + k]); const v = (i, k) => pos[i * 3 + k]; const u = [0, 1, 2].map((k) => v(c, k) - v(a, k)), w = [0, 1, 2].map((k) => v(d, k) - v(a, k)); const n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]; for (const i of [a, c, d]) for (let k = 0; k < 3; k++) nor[rep[i] * 3 + k] += n[k] }
const at = new Float32Array(nv * 3); for (let i = 0; i < nv; i++) { const r = rep[i]; const l = Math.hypot(nor[r * 3], nor[r * 3 + 1], nor[r * 3 + 2]) || 1; for (let k = 0; k < 3; k++) at[i * 3 + k] = nor[r * 3 + k] / l }
const y = (i) => pos[i * 3 + 1], z = (i) => pos[i * 3 + 2]
function level(src, targets) {
  const parts = [[], [], [], [], []]
  // region 0 split: face (front) and scalp/back of the head
  for (let t = 0; t < src.length; t += 3) { const v = [src[t], src[t + 1], src[t + 2]]; let r = Math.min(...v.map((i) => R[i])); if (r === 0 && (v.every((i) => z(i) < 0.045) || v.every((i) => y(i) > 1.745)) && !v.some((i) => Math.abs(pos[i * 3]) > 0.082)) r = 4; parts[r].push(...v) }
  const out = []
  const cnt = []
  parts.forEach((p, r) => {
    const idx = new Uint32Array(p); if (!p.length) return
    const lock = new Uint8Array(nv)
    // vertices shared between regions stay put
    parts.forEach((q, s) => { if (s !== r) for (const i of q) lock[i] = 1 })
    const inP = new Set(p); 
    const [res, err] = S.simplifyWithAttributes(idx, pos, 3, at, 3, [r === 0 ? 0.6 : 0.35, r === 0 ? 0.6 : 0.35, r === 0 ? 0.6 : 0.35], lock, targets[r] * 3, 1, [])
    cnt.push(res.length / 3); out.push(...res)
  })
  console.log('level', cnt, out.length / 3)
  return out
}
const L0 = level(tri, [5200, 1900, 700, 4600, 500])
const L1 = level(new Uint32Array(L0), [1900, 700, 260, 2300, 380])
fs.writeFileSync('levels.json', JSON.stringify({ L0, L1 }))
