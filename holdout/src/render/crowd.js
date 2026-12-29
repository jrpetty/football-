// A horde, drawn as a crowd. One of the dead up close is some 11,000
// triangles in nine draw calls: a hundred of them would be more than the rest
// of the camp together. Seen from above they are a finger tall, so each look
// gets a second, lighter body made from the first (its corners pulled
// together, its materials baked into one), and everyone with the same look is
// drawn in a single call. Their bones go to the card in one shared texture:
// they move exactly as they would up close, and the nearest few still wear
// their full bodies.
import * as THREE from 'three'
import { withWeather } from './materials.js'

const BONES_MAX = 32
const W = BONES_MAX * 3
const SKIP = /eye|lash|glass|wet/i

const PARS = /* glsl */ `
attribute vec4 cIdx;
attribute vec4 cWgt;
attribute float iSlot;
uniform highp sampler2D tCrowd;
mat4 crowdBone(float b) {
  ivec2 p = ivec2(int(b + 0.5) * 3, int(iSlot + 0.5));
  vec4 r0 = texelFetch(tCrowd, p, 0);
  vec4 r1 = texelFetch(tCrowd, p + ivec2(1, 0), 0);
  vec4 r2 = texelFetch(tCrowd, p + ivec2(2, 0), 0);
  return mat4(r0.x, r1.x, r2.x, 0.0, r0.y, r1.y, r2.y, 0.0, r0.z, r1.z, r2.z, 0.0, r0.w, r1.w, r2.w, 1.0);
}
mat4 crowdPose() {
  return crowdBone(cIdx.x) * cWgt.x + crowdBone(cIdx.y) * cWgt.y + crowdBone(cIdx.z) * cWgt.z + crowdBone(cIdx.w) * cWgt.w;
}
`
const poseShader = (tex) => (sh) => {
  sh.uniforms.tCrowd = tex
  sh.vertexShader = sh.vertexShader
    .replace('#include <common>', '#include <common>\n' + PARS)
    .replace('#include <beginnormal_vertex>', '#include <beginnormal_vertex>\nobjectNormal = mat3(crowdPose()) * objectNormal;')
    .replace('#include <begin_vertex>', 'vec3 transformed = (crowdPose() * vec4(position, 1.0)).xyz;')
}

// The light body: every corner of the full one goes to its cell of a coarse
// grid (kept apart by bone, so an arm never grows into the ribs beside it),
// and triangles with two corners in the same cell are gone.
export function lightBody(geometry, mats, cell) {
  const P = geometry.attributes.position
  const N = geometry.attributes.normal
  const C = geometry.attributes.color
  const SI = geometry.attributes.skinIndex
  const SW = geometry.attributes.skinWeight
  const ix = geometry.index
  const n = P.count
  const to = new Int32Array(n).fill(-1)
  const cells = new Map()
  const pos = []
  const nor = []
  const col = []
  const cnt = []
  const src = []
  const tris = []
  const groups = geometry.groups.length ? geometry.groups : [{ start: 0, count: ix ? ix.count : n, materialIndex: 0 }]
  const white = new THREE.Color(1, 1, 1)
  for (const g of groups) {
    const m = Array.isArray(mats) ? mats[g.materialIndex] : mats
    if (!m || m.visible === false || SKIP.test(m.userData?.key || '')) continue
    const tone = m.color || white
    const end = g.start + g.count
    for (let i = g.start; i < end; i += 3) {
      const t = [0, 0, 0]
      for (let k = 0; k < 3; k++) {
        const v = ix ? ix.getX(i + k) : i + k
        if (to[v] < 0) {
          let b = 0
          let bw = -1
          for (let q = 0; q < 4; q++) {
            const w = SW.getComponent(v, q)
            if (w > bw) {
              bw = w
              b = SI.getComponent(v, q)
            }
          }
          const key = `${Math.round(P.getX(v) / cell)},${Math.round(P.getY(v) / cell)},${Math.round(P.getZ(v) / cell)},${b}`
          let c = cells.get(key)
          if (c === undefined) {
            c = cnt.length
            cells.set(key, c)
            cnt.push(0)
            src.push(v)
            pos.push(0, 0, 0)
            nor.push(0, 0, 0)
            col.push(0, 0, 0)
          }
          cnt[c]++
          pos[c * 3] += P.getX(v)
          pos[c * 3 + 1] += P.getY(v)
          pos[c * 3 + 2] += P.getZ(v)
          nor[c * 3] += N.getX(v)
          nor[c * 3 + 1] += N.getY(v)
          nor[c * 3 + 2] += N.getZ(v)
          col[c * 3] += tone.r * (C ? C.getX(v) : 1)
          col[c * 3 + 1] += tone.g * (C ? C.getY(v) : 1)
          col[c * 3 + 2] += tone.b * (C ? C.getZ(v) : 1)
          to[v] = c
        }
        t[k] = to[v]
      }
      if (t[0] !== t[1] && t[1] !== t[2] && t[0] !== t[2]) tris.push(t[0], t[1], t[2])
    }
  }
  const m = cnt.length
  const idx = new Float32Array(m * 4)
  const wgt = new Float32Array(m * 4)
  for (let c = 0; c < m; c++) {
    for (let a = 0; a < 3; a++) {
      pos[c * 3 + a] /= cnt[c]
      col[c * 3 + a] /= cnt[c]
    }
    let l = Math.hypot(nor[c * 3], nor[c * 3 + 1], nor[c * 3 + 2])
    // two sides of a thin sleeve cancel out: no direction at all would come
    // out of the shader as a hole in the picture, so it takes one side's
    if (!(l > 0.05 * cnt[c])) {
      nor[c * 3] = N.getX(src[c])
      nor[c * 3 + 1] = N.getY(src[c])
      nor[c * 3 + 2] = N.getZ(src[c])
      l = Math.hypot(nor[c * 3], nor[c * 3 + 1], nor[c * 3 + 2])
      if (!(l > 0.01)) (nor[c * 3 + 1] = 1, (l = 1))
    }
    for (let a = 0; a < 3; a++) nor[c * 3 + a] /= l
    let s = 0
    for (let q = 0; q < 4; q++) s += SW.getComponent(src[c], q)
    for (let q = 0; q < 4; q++) {
      idx[c * 4 + q] = SI.getComponent(src[c], q)
      wgt[c * 4 + q] = SW.getComponent(src[c], q) / (s || 1)
    }
  }
  const g = new THREE.InstancedBufferGeometry()
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3))
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3))
  g.setAttribute('cIdx', new THREE.BufferAttribute(idx, 4))
  g.setAttribute('cWgt', new THREE.BufferAttribute(wgt, 4))
  g.setIndex(m > 65535 ? new THREE.Uint32BufferAttribute(tris, 1) : new THREE.Uint16BufferAttribute(tris, 1))
  return g
}

const _s = new THREE.Sphere()
const _m = new THREE.Matrix4()
const _f = new THREE.Frustum()
const _c = new THREE.Vector3()

export class Crowd {
  // max: how many at once. cell: how coarse the light bodies are, in metres.
  // near: closer to the camera than this they wear their full bodies, but no
  // more than `full` of them.
  constructor(scene, { max = 170, cell = 0.042, near = 12, full = 10 } = {}) {
    this.scene = scene
    this.max = max
    this.cell = cell
    this.near = near
    this.full = full
    this.data = new Float32Array(W * max * 4)
    this.tex = { value: new THREE.DataTexture(this.data, W, max, THREE.RGBAFormat, THREE.FloatType) }
    this.tex.value.needsUpdate = true
    this.mat = withWeather(new THREE.MeshStandardMaterial({ vertexColors: true, roughness: 0.86, metalness: 0 }), 'crowd', poseShader(this.tex), 'pose1')
    this.depth = new THREE.MeshDepthMaterial({ depthPacking: THREE.RGBADepthPacking })
    this.depth.onBeforeCompile = poseShader(this.tex)
    this.depth.customProgramCacheKey = () => 'crowd-depth1'
    this.kinds = new Map() // cacheKey -> { mesh, slots, n }
    this.free = Array.from({ length: max }, (_, i) => max - 1 - i)
    this.drawn = 0
  }
  // The look's light body, made the first time it is asked for.
  kind(ch) {
    const key = ch.spec.cacheKey
    let k = this.kinds.get(key)
    if (!k) {
      const g = lightBody(ch.mesh.geometry, ch.mesh.material, this.cell)
      const slots = new THREE.InstancedBufferAttribute(new Float32Array(this.max), 1)
      slots.setUsage(THREE.DynamicDrawUsage)
      g.setAttribute('iSlot', slots)
      g.instanceCount = 0
      const mesh = new THREE.Mesh(g, this.mat)
      mesh.customDepthMaterial = this.depth
      mesh.castShadow = true
      mesh.receiveShadow = true
      mesh.frustumCulled = false
      mesh.visible = false
      mesh.matrixAutoUpdate = false
      this.scene.add(mesh)
      this.kinds.set(key, (k = { mesh, slots, n: 0 }))
    }
    return k
  }
  // Draw these (ZombieAgents) this frame: in the crowd, or as themselves.
  update(list, camera) {
    for (const k of this.kinds.values()) k.n = 0
    camera.updateMatrixWorld()
    _f.setFromProjectionMatrix(_m.multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse))
    camera.getWorldPosition(_c)
    const near = []
    for (const a of list) {
      if (a.def.boss || !a.ch.spec.cacheKey) continue
      const d = a.rpos.distanceTo(_c)
      // a little slack, so nobody flickers between the two on the line
      if (d < this.near * (a.inCrowd ? 1 : 1.15)) near.push([d, a])
    }
    near.sort((a, b) => a[0] - b[0])
    const full = new Set(near.slice(0, this.full).map((x) => x[1]))
    let moved = false
    this.drawn = 0
    for (const a of list) {
      if (a.def.boss || !a.ch.spec.cacheKey) continue
      if (full.has(a)) {
        this.leave(a)
        continue
      }
      if (a.slot == null) {
        if (!this.free.length) {
          this.leave(a)
          continue
        }
        a.slot = this.free.pop()
        a.slotSet = false
      }
      if (!a.inCrowd) {
        a.inCrowd = true
        a.slotSet = false
        a.ch.mesh.visible = false
        a.root.matrixWorldAutoUpdate = false
      }
      // out of sight (with room for a long shadow): neither drawn nor posed
      _s.center.copy(a.rpos)
      _s.radius = 7
      if (!_f.intersectsSphere(_s)) {
        a.slotSet = false
        continue
      }
      // one that lies still needs no new pose
      if (!(a.slotSet && a.dead && a.deadT > 2 && !a.fly && a.still)) {
        this.pose(a)
        a.slotSet = true
        moved = true
      }
      const k = this.kind(a.ch)
      k.slots.array[k.n++] = a.slot
      this.drawn++
    }
    for (const k of this.kinds.values()) {
      k.mesh.visible = k.n > 0
      k.mesh.geometry.instanceCount = k.n
      if (k.n) {
        k.slots.clearUpdateRanges()
        k.slots.addUpdateRange(0, k.n)
        k.slots.needsUpdate = true
      }
    }
    if (moved) this.tex.value.needsUpdate = true
  }
  pose(a) {
    const mesh = a.ch.mesh
    // (the scene leaves these alone; here is where they are worked out)
    a.root.matrixWorldAutoUpdate = true
    a.root.updateMatrixWorld(true)
    a.root.matrixWorldAutoUpdate = false
    const { bones, boneInverses } = mesh.skeleton
    const D = this.data
    let o = a.slot * W * 4
    for (let i = 0; i < bones.length; i++) {
      const e = _m.multiplyMatrices(bones[i].matrixWorld, boneInverses[i]).elements
      for (let r = 0; r < 3; r++) {
        D[o++] = e[r]
        D[o++] = e[r + 4]
        D[o++] = e[r + 8]
        D[o++] = e[r + 12]
      }
    }
  }
  // back in its own body
  leave(a) {
    if (!a.inCrowd) return
    a.inCrowd = false
    a.ch.mesh.visible = true
    a.root.matrixWorldAutoUpdate = true
  }
  // gone for good
  drop(a) {
    this.leave(a)
    if (a.slot == null) return
    this.free.push(a.slot)
    a.slot = null
  }
  // the horde is over: its bodies stay for the next one, hidden
  rest() {
    for (const k of this.kinds.values()) {
      k.n = 0
      k.mesh.visible = false
      k.mesh.geometry.instanceCount = 0
    }
  }
  dispose() {
    for (const k of this.kinds.values()) {
      this.scene.remove(k.mesh)
      k.mesh.geometry.dispose()
    }
    this.kinds.clear()
    this.mat.dispose()
    this.depth.dispose()
    this.tex.value.dispose()
  }
}
