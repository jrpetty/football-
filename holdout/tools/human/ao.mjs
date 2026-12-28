import * as THREE from 'three'
import { MeshBVH } from 'three-mesh-bvh'
import fs from 'fs'
const b = fs.readFileSync('ao.bin'); const n = b.readUInt32LE(0), nt = b.readUInt32LE(4)
const pos = new Float32Array(b.buffer.slice(b.byteOffset + 8, b.byteOffset + 8 + n * 12)), idx = new Uint32Array(b.buffer.slice(b.byteOffset + 8 + n * 12, b.byteOffset + 8 + n * 12 + nt * 12))
const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.BufferAttribute(pos, 3)); g.setIndex(new THREE.BufferAttribute(idx, 1)); g.computeVertexNormals()
const N = g.attributes.normal.array.slice(); const bvh = new MeshBVH(g)
const out = new Uint8Array(n); const ray = new THREE.Ray(); const R = 128, D = 0.045
for (let i = 0; i < n; i++) {
  const nn = new THREE.Vector3(N[i * 3], N[i * 3 + 1], N[i * 3 + 2]); if (nn.lengthSq() < .1) { out[i] = 255; continue }
  const p = new THREE.Vector3(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2]); let s = 0
  const t = new THREE.Vector3(Math.abs(nn.x) > .8 ? 0 : 1, Math.abs(nn.x) > .8 ? 1 : 0, 0).cross(nn).normalize(), u = nn.clone().cross(t)
  for (let k = 0; k < R; k++) { const a = k * 2.39996, r = Math.sqrt((k + .5) / R), h = Math.sqrt(1 - r * r); ray.direction.copy(nn).multiplyScalar(h).addScaledVector(t, r * Math.cos(a)).addScaledVector(u, r * Math.sin(a)); ray.origin.copy(p).addScaledVector(nn, .0004); const hit = bvh.raycastFirst(ray, THREE.DoubleSide); if (!hit || hit.distance > D) s++; else s += (hit.distance / D) ** 2 }
  out[i] = Math.round(s / R * 255)
}
fs.writeFileSync('ao.u8', out)
const m = out.slice(0, 13380); console.log('mean', m.reduce((a, c) => a + c, 0) / m.length, 'dark', m.filter((x) => x < 90).length)
