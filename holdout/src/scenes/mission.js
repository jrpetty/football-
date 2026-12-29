// Supply runs, played at street level. The chosen location is rebuilt from
// its city lot: rooms with their furniture and lootable fittings, the yard,
// the street where the van waits, the neighbours behind their fences. Walls
// facing the camera are cut away so you can see inside, and the cut follows
// the camera around. Select survivors, right-click to move, search or tear
// fittings apart; carry what you find back to the van; get out before the
// horde arrives.
import { runEnd as diaryRunEnd } from '../game/diary.js'
import { spawnCount, hordeBonus, setPop } from '../game/recon.js'
import * as THREE from 'three'
import { view, screenRay, groundAt, feel, isFinger } from '../render/view.js'
import { screenIs, byHand, buzz } from '../core/touch.js'
import { Atmosphere, nightFactor, isNight } from '../render/sky.js'
import { FX, makeFlame, tickFlames, ringTex } from '../render/fx.js'
import { Splat, Terrain, wind } from '../render/terrain.js'
import { mat, setNightGlow, cloneMat, WEATHER } from '../render/materials.js'
import { fpPrefs } from '../render/firstperson.js'
import { wallFace } from '../world/finishes.js'
import { Builder, seeded } from '../models/kit.js'
import { CONTAINER_MODELS, DECOR_MODELS, addDecor } from '../models/furniture.js'
import { carModel, vanModel, pickupModel } from '../models/vehicles.js'
import { pineModel, broadleafModel } from '../models/nature.js'
import { throwableModel } from '../models/weapons.js'
import { plateMat } from '../models/detail.js'
import { sack, tire } from '../models/parts.js'
import { InstSet, PropList, mapTreeModel, mapVehicleModel, mapPropModel } from '../models/citykit.js'
import * as CB from '../models/citybuildings.js'
import { locationModel } from '../models/citylandmarks.js'
import { SurvivorAgent, ZombieAgent } from '../world/agents.js'
import { genLevel } from '../world/levelgen.js'
import { OffsetGrid } from '../core/grid.js'
import { FACE_ROT, SIDEWALK, lotToWorld } from '../world/city.js'
import { LOCATIONS, CONTAINERS, ITEMS, RARITY, RES, QUALITY, zombieMix, LEVEL_COLORS, UTILITIES, VEHICLES } from '../game/data.js'
import { NET, playerOf, S, getS, gain, addItem, gainXP, killSurvivor, hour, day, completeGoal, log, survivorStats, makeSurvivor, addMoraleEvent, researchDone, season, leafTurn, addVehicle, markLooted, modeOf, placeOf, isLooted, checkLiberation } from '../game/state.js'
import { scheduleRaid } from '../game/economy.js'
import { sfx, setAmbience } from '../core/audio.js'
import { h, rand, rint, pick, chance, weighted, clamp, fmtTime, bus, fmt } from '../core/util.js'
import { icon } from '../ui/icons.js'
import { resIcon } from '../ui/common.js'
import { infectedRange } from '../ui/mappanel.js'
import { storyAt, foundStoryItem, rollNote, storyRunEnd, NOTES } from '../game/story.js'
import { VisionMixin } from './missionvision.js'
import { deed, creditThrow, nameCheck, callName } from '../game/deeds.js'
import { soundAt } from '../world/sound.js'
import { Tracks } from '../world/tracks.js'
import { CoopMixin, agentStatus, stopTap } from './missioncoop.js'
import { TrapsMixin } from './missiontraps.js'
import { BarricadeMixin, BARRICADE_HP } from './missionbarricade.js'
import { MissionFPMixin } from './missionfp.js'
import { DoorsMixin } from './missiondoors.js'
import { MissionBossMixin } from './missionboss.js'
import { RiskMixin, STAGES, HUNTED } from './missionrisk.js'
import { LegendMixin } from './missionlegend.js'
import { makeInfected } from '../world/boss.js'
import { offerFeast } from '../game/events.js'
import { volumeControl } from '../ui/volume.js'
import { fullscreenButton } from '../ui/fullscreen.js'

const TAU = Math.PI * 2
// How much room things take in a pack.
const LOAD = { coal: 1, plates: 1, bolts: 0.05, beams: 3, carBattery: 3, tyres: 2, food: 1, water: 1, wood: 1, scrap: 1, metal: 1.5, cloth: 0.5, parts: 0.5, electronics: 0.5, chemicals: 1, gunpowder: 0.5, fuel: 1, pammo: 0.02, rammo: 0.03, shells: 0.05, meds: 0.3, medkit: 1, molotov: 1, pipebomb: 1, noisemaker: 0.5, flare: 0.5, mortar: 1.5, module: 2, cash: 0, steel: 1.5, wiring: 0.5, rubber: 0.8, circuits: 0.4, motors: 2, coils: 1, cells: 1, amps: 2, schematic: 0.2, specimen: 0.3, core: 1, antiviral: 0.3 }
const ITEM_LOAD = 4
// How likely a run turns up a car that still runs, by location type.
const CAR_FIND = { house: 0.35, garage: 0.6, gas: 0.45, hardware: 0.3, apartment: 0.25, warehouse: 0.3, police: 0.3, firestation: 0.3 }
const KEY_SPOTS = new Set(['cabinet', 'counter', 'desk', 'dresser', 'locker', 'filing', 'toolchest', 'register', 'firelocker'])
// Who can start a car without keys: mechanics, ex-cons, engineers, or
// anyone with a toolkit or real engineering skill.
const canHotwire = (a) => ['mechanic', 'excon', 'engineer'].includes(a.data.occ) || (a.st.dismantle >= 1.35 && a.data.skills.tech >= 3) || a.data.skills.tech >= 7
const CH = { generator: 1.3, aircon: 1.2, heli: 3.2, fridge: 1.9, cabinet: 2.1, counter: 1.2, wardrobe: 2.1, dresser: 1.3, desk: 1.2, filing: 1.4, bookshelf: 1.95, trash: 1.0, shelf: 1.8, register: 1.4, toolrack: 1.9, medcab: 1.8, locker: 1.95, gunlocker: 1.8, safe: 0.9, crate: 1.1, pallet: 2.6, milcrate: 1.0, server: 2.0, tv: 1.5, chemshelf: 2.0, toolchest: 1.15, firelocker: 1.95, dumpster: 1.3, pump: 1.9, shed: 2.3, car: 1.5 }
const WALL_EXT = 3.1
const WALL_INT = 2.35
const CUT_Y = 1.05
const T_WALL = 0.22
const EXT_MAT = { siding: 'siding', brick: 'brick', concrete: 'concrete', corrugated: 'corrugated' }

// Roll a container's loot table.
// luck: 0 on a quiet street, more the longer the squad has stayed.
export function rollLoot(def, level, lootMult = 1, luck = 0) {
  let rolls = rint(def.rolls[0], def.rolls[1])
  if (chance(lootMult - 1)) rolls++
  if (chance(luck * 0.5)) rolls++
  const out = []
  const qMult = (1 + 0.3 * (level - 1)) * lootMult * (1 + luck)
  for (let i = 0; i < rolls; i++) {
    const pool = def.pool.map((e) => (e.i ? { ...e, w: e.w * (1 + (level - 1) * 0.35 * (RARITY[ITEMS[e.i].rarity].rank + 1) * 0.5) * (1 + luck * 0.5 * (RARITY[ITEMS[e.i].rarity].rank + 1)) } : e))
    const e = weighted(pool)
    if (e.i) out.push({ item: e.i })
    else {
      const n = Math.max(1, Math.round(rint(e.n[0], e.n[1]) * qMult))
      const same = out.find((o) => o.r === e.r)
      if (same) same.n += n
      else out.push({ r: e.r, n })
    }
  }
  return out
}
function lootQuality(level) {
  const r = Math.random()
  if (r < 0.02 + level * 0.012) return 3
  if (r < 0.12 + level * 0.04) return 2
  if (r < 0.42 - level * 0.04) return 0
  return 1
}

// Exterior walls facing the camera drop to waist height. The test runs per
// vertex: which outside wall of which building it sits on, and whether that
// wall faces the camera.
const _tf = new THREE.Vector3()
const _tr = new THREE.Vector3()
// Cut-away uniforms per floor: floor 0 holds the rectangles, the direction
// and the height, which the upper floors share; each floor has its own count.
const CUT_US = []
const CUT_MATS = new Map()
function cutUniforms(k) {
  if (!CUT_US[k]) {
    const base = CUT_US[0]
    CUT_US[k] = base
      ? { rects: base.rects, n: { value: 0 }, dir: base.dir, y: base.y }
      : { rects: { value: Array.from({ length: 8 }, () => new THREE.Vector4(1e5, 1e5, 0, 0)) }, n: { value: 0 }, dir: { value: new THREE.Vector2(0, 1) }, y: { value: 0 } }
  }
  return CUT_US[k]
}
function cutaway(base, U) {
  return cloneMat(base, (sh) => {
    sh.uniforms.uCutR = U.rects
    sh.uniforms.uCutN = U.n
    sh.uniforms.uCutDir = U.dir
    sh.uniforms.uCutY = U.y
    sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nuniform vec4 uCutR[8];\nuniform int uCutN;\nuniform vec2 uCutDir;\nuniform float uCutY;').replace(
      '#include <begin_vertex>',
      `#include <begin_vertex>
{
  vec4 cwp = modelMatrix * vec4(transformed, 1.0);
  float cut = 0.0;
  for (int k = 0; k < 8; k++) {
    if (k >= uCutN) break;
    vec4 R = uCutR[k];
    vec2 d = cwp.xz - R.xy;
    if (abs(d.x) > R.z + 1.3 || abs(d.y) > R.w + 1.3) continue;
    vec2 n = vec2(0.0);
    if (abs(abs(d.x) - R.z) < 1.3) n.x = sign(d.x);
    if (abs(abs(d.y) - R.w) < 1.3) n.y = sign(d.y);
    float f = max(n.x * uCutDir.x, n.y * uCutDir.y);
    cut = max(cut, smoothstep(0.12, 0.35, f));
  }
  if (cut > 0.0 && transformed.y > uCutY) transformed.y = mix(transformed.y, uCutY, cut);
}`,
    )
  }, '-cut')
}

export class Mission {
  constructor(game, loc, ids, loadout = {}) {
    this.game = game
    this.loc = loc
    this.def = LOCATIONS[loc.type]
    this.level = loc.level
    this.loadout = loadout
    this.mode = 'mission'
    this.scene = new THREE.Scene()
    this.atmo = new Atmosphere(this.scene, game.pipe.renderer, { shadowSize: game.pipe.Q.shadow })
    this.fx = new FX(this.scene)
    this.squad = []
    this.barricades = []
    this.zombies = []
    this.selected = new Set()
    this.paused = false
    this.over = false
    this.elapsed = 0
    this.time = 0
    this.van = { res: {}, items: [] }
    this.fires = []
    // fire light comes from a fixed pool: adding a light mid-run would make
    // every material on the street compile its shader again
    this.fireLights = []
    for (let i = 0; i < 3; i++) {
      const l = new THREE.PointLight('#ff8a3a', 0, 10, 1.6)
      l.position.set(0, -50, 0)
      this.scene.add(l)
      this.fireLights.push(l)
    }
    this.lures = []
    this.throwing = null
    // a co-op run: everyone builds the same street from the run's seed
    this.coop = loadout.coop || null
    this.remote = this.coop?.role === 'joiner'
    // loot-once: the street is laid out the same every visit, so what was
    // taken stays taken
    this.once = modeOf() === 'once'
    this.lv = genLevel(game.city, loc, this.once ? { rnd: seeded((loc.lot.seed ^ 0x5bd1e995) >>> 0) } : this.coop ? { rnd: seeded(this.coop.seed) } : {})
    // agents walk in the lot's frame; the grid answers in its own tiles
    this.grid = new OffsetGrid(this.lv.grid, this.lv.x0, this.lv.z0)
    this.setupFloors()
    this.event = (S.events || []).find((e) => e.locId === loc.id && e.expires > S.time) || null
    // someone the story is looking for may be holed up here
    this.storyHere = storyAt(loc.id)
    if (!this.event && this.storyHere.npc) this.event = { kind: 'distress', npc: this.storyHere.npc.s, story: this.storyHere.npc, locId: loc.id, expires: Infinity }
    this.buildWorld()
    this.applyPlace()
    // winter: everyone outdoors leaves tracks in the snow
    this.tracks = season().heat ? new Tracks(this.scene) : null
    // the squad climbs out of the van
    const E = this.lv.evac
    ids.forEach((id, k) => {
      const s = getS(id)
      if (!s) return
      if (!this.remote) s.status = 'mission'
      const n = this.lv.grid.nearestOpen(E.x - this.lv.x0 + (k % 2) * 1.2 - 0.6, E.z - this.lv.z0 + Math.floor(k / 2) * 1.2 - 0.6, 4)
      const a = new SurvivorAgent(this, s, n.x + this.lv.x0 + 0.5, n.z + this.lv.z0 + 0.5)
      a.heading = Math.PI
      a.pack = { res: {}, items: [], load: 0 }
      this.squad.push(a)
    })
    if (this.remote) {
      // the leader rolled the dice: zombies, traps, the caller and the cars come from them
      this.utils = { medkit: 0, molotov: 0, pipebomb: 0, noisemaker: 0 }
      this.traps = []
    } else {
      this.takeUtilities()
      this.spawnInitial()
      this.spawnBoss()
      this.placeTraps()
      this.setupEvent()
      this.setupCars()
      this.placeStoryItems()
    }
    const walkie = this.squad.some((a) => a.st.walkie)
    this.vehicle = VEHICLES[loadout.vehicle] || (loadout.van === false ? VEHICLES.foot : VEHICLES.van)
    this.stashCap = loadout.stash ?? (loadout.van === false ? 0 : Infinity)
    this.hordeIn = clamp(175 - this.level * 13, 95, 165) + (walkie ? 45 : 0) + (this.stashCap ? 0 : 25) + (this.vehicle.armor || 0)
    this.hordeOn = false
    this.spawnT = 0
    this.riskInit()
    view.rig.minDist = 9
    view.rig.maxDist = 52
    view.rig.pitchCfg = [0.62, 0.92, 34]
    view.rig.setBounds(this.lv.x0 + 4, this.lv.z0 + 4, this.lv.x0 + this.lv.W0 - 4, this.lv.z0 + this.lv.H - 4)
    view.camera.far = 600
    view.camera.near = 0.5
    view.camera.updateProjectionMatrix()
    view.rig.jump((E.x + this.lv.bld.cx) / 2, E.z - 6, 30)
    view.rig.yaw = view.rig.yawGoal = 0.35
    this.buildHud()
    if (this.coop) this.coopInit()
    // a name earned mid-run shows at once
    this.offNick = bus.on('nickname', (s) => {
      const a = this.squad.find((x) => x.data?.id === s.id)
      if (!a) return
      if (!a.downed) a.labelEl.querySelector('.nm').textContent = callName(a.data)
      this.renderSquad()
    })
    this.setupVision()
    if (this.F) this.setView(0, true)
    // with fingers the whole squad starts chosen: the first tap moves them
    if (screenIs.touch) this.selectAll()
    else this.select(this.squad.find((a) => this.canOrder(a)) || null)
    sfx('truck')
    if (!this.remote) log(`The squad reached ${loc.name}.`, 'story')
  }
  get rightClickCommands() {
    return true
  }
  // ---------------------------------------------------------------- hearing
  // The squad hears: a sound is as loud as it is to the nearest survivor,
  // muffled when a wall stands between, and comes from its side of the screen.
  sound(id, pos, opts = {}) {
    // heard where it is drawn: a sound two floors up is above you, muffled
    soundAt(this, id, this.F ? this.rmap(pos.isVector3 ? pos : new THREE.Vector3(pos.x, pos.y || 0, pos.z)) : pos, opts)
  }
  listener(pos) {
    let best = null
    let bd = Infinity
    for (const a of this.squad) {
      if (a.npc || a.dead) continue
      const p = this.F ? a.rpos : a.pos
      const d = (p.x - pos.x) ** 2 + (p.z - pos.z) ** 2 + ((p.y || 0) - (pos.y || 0)) ** 2
      if (d < bd) {
        bd = d
        best = p
      }
    }
    return best || view.rig.target
  }
  wallBetween(a, b) {
    if (this.F) {
      // drawn positions: different storeys are always behind a floor
      const ka = this.inFoot(a.x, a.z) ? Math.floor(((a.y || 0) + 0.3) / this.lv.FH) : 0
      const kb = this.inFoot(b.x, b.z) ? Math.floor(((b.y || 0) + 0.3) / this.lv.FH) : 0
      if (ka !== kb) return true
      const sa = this.toSim(a.x, a.z, ka)
      const sb = this.toSim(b.x, b.z, kb)
      return !this.grid.los(sa.x, sa.z, sb.x, sb.z)
    }
    return !this.grid.los(a.x, a.z, b.x, b.z)
  }
  hearingK() {
    // keen ears in the squad hear further
    const h = Math.max(0, ...this.squad.filter((a) => !a.npc && !a.downed).map((a) => a.st?.hearing || 0))
    return h ? Math.max(0.8, Math.min(1.5, h / 12)) : 1
  }
  // ---------------------------------------------------------------- floors
  // A tall building's upper floors live in strips of the grid past the
  // street (see levelgen). Everything is simulated there, in "sim" x; only
  // drawing moves it: a floor's things are drawn shifted back over the
  // building and lifted to their storey. Things that sit still go in that
  // floor's group (levelRoot); moving things map their position each frame.
  setupFloors() {
    const lv = this.lv
    this.view = 0
    this.levelRoot = [this.scene]
    if (lv.levels <= 1) {
      this.F = null
      return
    }
    this.F = lv
    for (let k = 1; k < lv.levels; k++) {
      const g = new THREE.Group()
      g.position.set(-lv.off[k], k * lv.FH, 0)
      g.visible = false
      this.scene.add(g)
      this.levelRoot.push(g)
    }
    // the building's footprint where it stands, for drawing and picking
    const B = lv.bld
    this.foot = { x0: lv.x0 + B.i0, z0: lv.z0 + B.j0, x1: lv.x0 + B.i1 + 1, z1: lv.z0 + B.j1 + 1 }
    // effects and labels placed in sim space are drawn where they belong
    for (const name of ['burst', 'blood', 'decal', 'flash', 'muzzle', 'smoke', 'ember', 'sparks', 'dust', 'explosion', 'ring', 'wave', 'dragon', 'eye']) {
      const orig = this.fx[name].bind(this.fx)
      this.fx[name] = (pos, ...rest) => {
        const p = this.rmap(pos)
        if (!this.seenAt(p)) return
        return orig(p, ...rest)
      }
    }
    const tracer = this.fx.tracer.bind(this.fx)
    this.fx.tracer = (a, b, ...rest) => {
      const p = this.rmap(a)
      if (!this.seenAt(p)) return
      return tracer(p, this.rmap(b), ...rest)
    }
    const bar = this.fx.beam.bind(this.fx)
    this.fx.beam = (a, b) => {
      const p = this.rmap(a)
      if (this.seenAt(p)) bar(p, this.rmap(b))
    }
    this.scene.userData.mapPos = (p) => this.rmap(p)
    this.scene.userData.labelGate = (p) => this.seenAt(p)
  }
  // which level a sim x is on
  levelOf(x) {
    return this.F ? this.lv.grid.floorOf(Math.floor(x - this.lv.x0)) : 0
  }
  // sim -> drawn position
  mapXZ(x, z) {
    const k = this.levelOf(x)
    return k ? { x: x - this.lv.off[k], y: k * this.lv.FH, z } : { x, y: 0, z }
  }
  rmap(v) {
    if (!this.F || !v) return v
    const k = this.levelOf(v.x)
    if (!k) return v
    return new THREE.Vector3(v.x - this.lv.off[k], (v.y || 0) + k * this.lv.FH, v.z)
  }
  inFoot(x, z, m = 0.6) {
    const f = this.foot
    return !!f && x > f.x0 - m && x < f.x1 + m && z > f.z0 - m && z < f.z1 + m
  }
  // is a sim position on the floor being looked at (or out in the street)?
  onView(x, z) {
    if (!this.F) return true
    const k = this.levelOf(x)
    return k === this.view || (k === 0 && !this.inFoot(x, z, 0))
  }
  // is a drawn position on show? (inside the building only the viewed floor is)
  seenAt(p) {
    if (!this.F || !p) return true
    if (!this.inFoot(p.x, p.z)) return true
    const k = clamp(Math.floor(((p.y || 0) + 0.3) / this.lv.FH), 0, this.lv.levels - 1)
    return k === this.view
  }
  // drawn position -> sim, on a given level (inside the footprint)
  toSim(x, z, k) {
    return k && this.inFoot(x, z, 0) ? { x: x + this.lv.off[k], z } : { x, z }
  }
  // distance between agents, counting the stairs between floors
  fdist(a, b) {
    if (!this.F) return Math.hypot(a.pos.x - b.pos.x, a.pos.z - b.pos.z)
    const ka = this.levelOf(a.pos.x)
    const kb = this.levelOf(b.pos.x)
    if (ka === kb) return Math.hypot(a.pos.x - b.pos.x, a.pos.z - b.pos.z)
    const pa = this.mapXZ(a.pos.x, a.pos.z)
    const pb = this.mapXZ(b.pos.x, b.pos.z)
    return Math.hypot(pa.x - pb.x, pa.z - pb.z) + Math.abs(ka - kb) * 6
  }
  // Look at a floor: the floors above it disappear, its walls facing the
  // camera drop to waist height, and the camera rises to it.
  setView(k, snap = false) {
    if (!this.F) return
    k = clamp(k, 0, this.lv.levels - 1)
    if (k === this.view && !snap) return
    this.view = k
    // in first person every floor stands and no wall is cut away
    for (let q = 1; q < this.levelRoot.length; q++) this.levelRoot[q].visible = q <= k || !!this.fpOn
    for (let q = 0; q < this.cutUs.length; q++) this.cutUs[q].n.value = q === k && !this.fpOn ? this.cutN : 0
    view.rig.levelY = k * this.lv.FH
    if (snap) {
      view.rig.goal.y = view.rig.levelY
      view.rig.target.y = view.rig.levelY
    }
    this.fowU && (this.fowU.uFlView.value = k)
    this.renderFloorBar?.()
    this.drawMinimap?.()
  }
  floorName(k) {
    if (!this.F) return ''
    if (k === 0) return 'Ground floor'
    if (this.lv.roof && k === this.lv.levels - 1) return 'Roof'
    return `Floor ${k + 1}`
  }
  // Ground height under a point: building floors, raised sidewalks.
  floorY(x, z) {
    const lv = this.lv
    const [i, j] = this.tile(x, z)
    for (const B of lv.buildings) if (i >= B.i0 && i <= B.i1 && j >= B.j0 && j <= B.j1) return 0.07
    for (const B of lv.levelBlds) if (B && i >= B.i0 && i <= B.i1 && j >= B.j0 && j <= B.j1) return 0.07
    if ((z >= lv.zFront && z < lv.zRoad0) || (z >= lv.zRoad1 && z < lv.zFar)) return 0.15
    return 0
  }
  // tile <-> world helpers (world = the lot's own frame)
  tile(x, z) {
    return [Math.floor(x - this.lv.x0), Math.floor(z - this.lv.z0)]
  }
  center(i, j) {
    return { x: this.lv.x0 + i + 0.5, z: this.lv.z0 + j + 0.5 }
  }

  // ---------------------------------------------------------------- world
  buildWorld() {
    const lv = this.lv
    const Lx0 = lv.x0
    const Lz0 = lv.z0
    // building bounds for the cutaway
    const rects = []
    for (const B of lv.buildings) {
      const cx = Lx0 + (B.i0 + B.i1 + 1) / 2
      const cz = Lz0 + (B.j0 + B.j1 + 1) / 2
      B.cx = cx
      B.cz = cz
      B.hx = (B.i1 - B.i0) / 2
      B.hz = (B.j1 - B.j0) / 2
      rects.push(new THREE.Vector4(cx, cz, B.hx, B.hz))
    }
    while (rects.length < 8) rects.push(new THREE.Vector4(1e5, 1e5, 0, 0))
    this.cutN = Math.min(8, lv.buildings.length)
    // the cut-away materials live for the whole session (their shaders
    // compile once), so their uniforms do too: each run fills them in
    const U0 = cutUniforms(0)
    for (let i = 0; i < 8; i++) U0.rects.value[i].copy(rects[i])
    U0.n.value = this.cutN
    U0.dir.value.set(0, 1)
    U0.y.value = CUT_Y
    this.cutU = U0
    // each floor cuts its own walls, and only the floor being looked at does
    this.cutUs = [this.cutU]
    for (let k = 1; k < (this.F ? lv.levels : 1); k++) {
      const U = cutUniforms(k)
      U.n.value = 0
      this.cutUs.push(U)
    }
    this.cutMats = CUT_MATS
    this.buildGround()
    this.buildStreet()
    this.buildBuilding()
    this.buildYard()
    this.nReach = this.buildNeighbours()
    this.buildContainers()
    this.buildVan()
    this.buildPowerLights()
  }
  cutMat(key, k = 0) {
    const id = key + '|' + k
    if (!CUT_MATS.has(id)) CUT_MATS.set(id, cutaway(mat(key), cutUniforms(k)))
    return CUT_MATS.get(id)
  }
  buildGround() {
    const lv = this.lv
    const size = Math.max(lv.W0, lv.H) + 120
    const cx = lv.x0 + lv.W0 / 2
    const cz = lv.z0 + lv.H / 2
    const sp = new Splat(cx - size / 2, cz - size / 2, size, 0.5)
    this.splat = sp
    // worn yards and dirt by the fences
    for (let k = 0; k < 60; k++) sp.circle(lv.x0 + Math.random() * lv.W0, lv.z0 + Math.random() * lv.H, 1 + Math.random() * 3, Math.random() < 0.6 ? 2 : 0, 0.5 + Math.random() * 0.3, 2, 1)
    sp.rect(-lv.fw / 2 - 0.5, -lv.fd / 2 - 0.5, -lv.fw / 2 + 1.2, lv.zFront, 0, 0.6, 1.5, 0.8)
    sp.rect(lv.fw / 2 - 1.2, -lv.fd / 2 - 0.5, lv.fw / 2 + 0.5, lv.zFront, 0, 0.6, 1.5, 0.8)
    for (const p of lv.pave) if (p.mat === 'gravel') sp.rect(p.x0, p.z0, p.x1, p.z1, 1, 1, 1, 0.5)
    sp.upload()
    this.terrain = new Terrain(this.scene, { cx, cz, size, segs: 160, splat: sp, height: (x, z) => {
      const dx = Math.max(lv.x0 - x, 0, x - (lv.x0 + lv.W0))
      const dz = Math.max(lv.z0 - z, 0, z - (lv.z0 + lv.H))
      const d = Math.hypot(dx, dz)
      return d > 0 ? Math.min(1, d / 30) * (Math.sin(x * 0.11) * Math.cos(z * 0.09) * 1.2 + 1.4) : 0
    } })
  }
  // The street out front: asphalt, curbs, sidewalks, markings, lamps.
  buildStreet() {
    const lv = this.lv
    const b = new Builder()
    const X0 = lv.x0 - 40
    const X1 = lv.x0 + lv.W0 + 40
    const len = X1 - X0
    const xm = (X0 + X1) / 2
    b.box(len, 0.1, lv.roadW, { mat: 'road', color: '#86847f', x: xm, y: -0.03, z: (lv.zRoad0 + lv.zRoad1) / 2, ao: 0, shadow: false, sharp: true })
    for (const [z0, z1] of [
      [lv.zFront, lv.zRoad0],
      [lv.zRoad1, lv.zFar],
    ]) {
      b.box(len, 0.18, z1 - z0, { mat: 'concrete', color: '#b4b0a8', x: xm, y: 0.06, z: (z0 + z1) / 2, ao: 0, shadow: false })
      for (let x = X0; x < X1; x += 1.6) b.box(0.03, 0.01, z1 - z0 - 0.3, { mat: 'plain', color: '#7a766e', x, y: 0.152, z: (z0 + z1) / 2, ao: 0, shadow: false })
      const curb = z0 === lv.zFront ? z1 : z0
      b.box(len, 0.2, 0.22, { mat: 'concrete', color: '#c8c4bc', x: xm, y: 0.05, z: curb, ao: 0 })
    }
    // markings
    const zc = (lv.zRoad0 + lv.zRoad1) / 2
    for (let x = X0; x < X1; x += 6) b.box(3, 0.01, 0.13, { mat: 'plain', color: '#b0903a', x, y: 0.025, z: zc, shadow: false, ao: 0 })
    for (const s of [-1, 1]) b.box(len, 0.01, 0.1, { mat: 'plain', color: '#9e9a90', x: xm, y: 0.025, z: zc + s * (lv.roadW / 2 - 0.6), shadow: false, ao: 0 })
    // utility cuts, cracks, manholes: square to the road, a shade off its colour
    for (let k = 0; k < 18; k++) {
      const x = X0 + Math.random() * len
      const z = lv.zRoad0 + 0.6 + Math.random() * (lv.roadW - 1.2)
      const r = Math.random()
      if (r < 0.4) b.box(0.8 + Math.random() * 2.4, 0.012, 0.6 + Math.random() * 1.2, { mat: 'road', color: '#7c7a76', x, y: 0.022, z, ry: Math.random() < 0.5 ? 0 : Math.PI / 2, shadow: false, ao: 0, sharp: true })
      else if (r < 0.55) b.cyl(0.42, 0.42, 0.01, { mat: 'metal', color: '#4a4a48', x, y: 0.026, z, seg: 16, shadow: false })
      else b.box(0.05, 0.012, 1.5 + Math.random() * 4, { mat: 'plain', color: '#2a2a28', x, y: 0.0235, z, ry: Math.random() * 3, shadow: false, ao: 0 })
    }
    this.dressStreet(b, X0, len)
    for (let x = X0 + 8; x < X1; x += 22) b.box(0.8, 0.04, 0.4, { mat: 'steel', color: '#3a3c3a', x, y: 0.03, z: lv.zRoad0 + 0.3, shadow: false })
    this.addStatic(b)
    // street lamps (dark: the grid is down)
    const pb = new Builder()
    for (const p of lv.props) {
      if (p.kind === 'lamp') {
        pb.at({ x: p.x, z: p.z, ry: p.ry }, () => {
          pb.cyl(0.07, 0.11, 6.4, { mat: 'paint', color: '#4a4e52', y: 3.2, seg: 8 })
          pb.cyl(0.14, 0.16, 0.6, { mat: 'paint', color: '#4a4e52', y: 0.3, seg: 8 })
          pb.beam([0, 6.2, 0], [0, 6.6, 1.5], 0.07, 0.07, { mat: 'paint', color: '#4a4e52' })
          pb.box(0.32, 0.14, 0.62, { mat: 'paint', color: '#4a4e52', y: 6.6, z: 1.65 })
          pb.box(0.26, 0.04, 0.5, { mat: 'glass', color: '#d8d4c8', y: 6.52, z: 1.65 })
        })
      } else if (p.kind === 'hydrant') {
        pb.cyl(0.13, 0.16, 0.6, { mat: 'paint', color: '#b8322a', x: p.x, y: 0.3, z: p.z, seg: 10 })
        pb.sphere(0.14, { mat: 'paint', color: '#b8322a', x: p.x, y: 0.62, z: p.z, ws: 10, hs: 6 })
        for (const s of [-1, 1]) pb.cyl(0.05, 0.05, 0.12, { mat: 'paint', color: '#b8322a', x: p.x + s * 0.16, y: 0.4, z: p.z, rz: Math.PI / 2, seg: 8 })
      } else if (p.kind === 'hesco') {
        const c = this.center(p.i, p.j)
        pb.box(1.0, 1.4, 1.0, { mat: 'canvas', color: '#b0a07a', x: c.x, y: 0.7, z: c.z })
        pb.box(1.02, 0.04, 1.02, { mat: 'steel', color: '#6a6e68', x: c.x, y: 1.4, z: c.z })
      }
    }
    this.addStatic(pb)
  }
  // A street left behind: litter and bin bags along the curbs, dead leaves
  // in the gutters, skid marks and dark stains on the road, knocked-over
  // cones, loose tyres, a bin on its side spilling rubbish, rubble.
  dressStreet(b, X0, len) {
    const lv = this.lv
    const R = Math.random
    const pickc = (a) => a[Math.floor(R() * a.length)]
    const SIDE = 0.152 // the top of a sidewalk
    const ROAD = 0.021
    const gutters = [lv.zRoad0 + 0.25, lv.zRoad1 - 0.25]
    const walks = [[lv.zFront + 0.3, lv.zRoad0 - 0.3], [lv.zRoad1 + 0.3, lv.zFar - 0.3]]
    const paper = ['#e6e2d6', '#d6cfbb', '#c4bca6', '#b6b2a6', '#d8c8a0']
    const litter = (x, y, z) => b.box(0.14 + R() * 0.14, 0.004, 0.18 + R() * 0.12, { mat: 'plain', color: pickc(paper), x, y: y + 0.002, z, ry: R() * 6, rx: (R() - 0.5) * 0.12, shadow: false, ao: 0 })
    const can = (x, y, z) => b.cyl(0.032, 0.032, 0.12, { mat: R() < 0.3 ? 'glass' : 'metal', color: pickc(['#a83a2a', '#3a6a3a', '#b8bcc0', '#5a3a1e', '#2a4a7a']), x, y: y + 0.032, z, rz: Math.PI / 2, ry: R() * 6, seg: 8, shadow: false })
    // paper and cans everywhere, thickest in the gutters
    for (let k = 0; k < 160; k++) {
      const x = X0 + R() * len
      if (R() < 0.55) {
        const z = pickc(gutters) + (R() - 0.5) * 0.5
        R() < 0.82 ? litter(x, ROAD, z) : can(x, ROAD, z)
      } else {
        const w = pickc(walks)
        const z = w[0] + R() * (w[1] - w[0])
        R() < 0.85 ? litter(x, SIDE, z) : can(x, SIDE, z)
      }
    }
    // dead leaves drifted against the curbs
    const leaf = ['#6a4a22', '#8a5a26', '#5a4628', '#7a6434', '#4a3a22']
    for (let k = 0; k < 26; k++) {
      const x = X0 + R() * len
      const z0 = pickc(gutters)
      for (let j = 0; j < 14; j++) b.box(0.07 + R() * 0.04, 0.006, 0.05 + R() * 0.03, { mat: 'plain', color: pickc(leaf), x: x + (R() - 0.5) * 1.4, y: ROAD + 0.003 + R() * 0.01, z: z0 + (R() - 0.5) * 0.35, ry: R() * 6, rx: (R() - 0.5) * 0.4, shadow: false, ao: 0 })
    }
    // black bin bags heaped by the curb
    for (let k = 0; k < 9; k++) {
      const x = X0 + R() * len
      const w = pickc(walks)
      const z = R() < 0.5 ? w[1] - 0.35 : w[0] + 0.35
      const n = 2 + Math.floor(R() * 3)
      for (let j = 0; j < n; j++) sack(b, { color: pickc(['#1c1e20', '#26282a', '#2e3032', '#3a3d2e']), w: 0.46, d: 0.5, h: 0.4, x: x + (R() - 0.5) * 0.9, y: SIDE, z: z + (R() - 0.5) * 0.4, ry: R() * 6 })
    }
    // skid marks, in pairs
    for (let k = 0; k < 5; k++) {
      const x = X0 + R() * len
      const z = lv.zRoad0 + 1 + R() * (lv.roadW - 2)
      const l = 3 + R() * 6
      const ry = (R() - 0.5) * 0.5
      for (const off of [-0.8, 0.8]) b.box(l, 0.004, 0.16, { mat: 'plain', color: '#1c1c1c', x: x - Math.sin(ry) * off, y: ROAD + 0.003, z: z + Math.cos(ry) * off, ry, shadow: false, ao: 0, sharp: true })
    }
    // dark stains: oil, and worse
    for (let k = 0; k < 7; k++) b.cyl(0.35 + R() * 0.8, 0.35 + R() * 0.8, 0.004, { mat: 'plain', color: pickc(['#221a16', '#1e1c1a', '#2c1610']), x: X0 + R() * len, y: ROAD + 0.002, z: lv.zRoad0 + 0.8 + R() * (lv.roadW - 1.6), seg: 11, shadow: false, ao: 0 })
    // cones, some knocked over
    for (let k = 0; k < 4; k++) {
      const x = X0 + R() * len
      const z = lv.zRoad0 + 0.8 + R() * (lv.roadW - 1.6)
      const down = R() < 0.5
      b.at({ x, y: down ? ROAD + 0.12 : ROAD, z, ry: R() * 6, rz: down ? Math.PI / 2 - 0.25 : 0 }, () => {
        b.box(0.34, 0.035, 0.34, { mat: 'rubber', color: '#2a2a2a', y: 0.018 })
        b.cyl(0.025, 0.14, 0.5, { mat: 'plastic', color: '#d4602c', y: 0.28, seg: 12 })
        b.cyl(0.085, 0.1, 0.07, { mat: 'plastic', color: '#e8e4dc', y: 0.3, seg: 12 })
      })
    }
    // loose tyres
    for (let k = 0; k < 3; k++) {
      const w = pickc(walks)
      tire(b, { x: X0 + R() * len, y: SIDE + 0.11, z: w[0] + R() * (w[1] - w[0]), rx: 0, ry: R() * 6 })
    }
    // a bin on its side, spilling
    for (let k = 0; k < 2; k++) {
      const x = X0 + R() * len
      const w = pickc(walks)
      const z = w[0] + R() * (w[1] - w[0])
      const ry = R() * 6
      b.at({ x, y: SIDE + 0.26, z, ry }, () => {
        b.cyl(0.25, 0.22, 0.72, { mat: 'metal', color: '#5a5e5a', rz: Math.PI / 2, seg: 14, open: true })
        b.cyl(0.255, 0.255, 0.04, { mat: 'metal', color: '#4a4e4a', x: -0.36, rz: Math.PI / 2, seg: 14 })
      })
      for (let j = 0; j < 9; j++) litter(x + Math.cos(ry) * (0.5 + R() * 0.9) + (R() - 0.5) * 0.4, SIDE, z - Math.sin(ry) * (0.5 + R() * 0.9) + (R() - 0.5) * 0.4)
    }
    // rubble against the buildings: bricks, a broken block or two
    for (let k = 0; k < 6; k++) {
      const x = X0 + R() * len
      const w = walks[0]
      const z = w[0] + 0.1 + R() * 0.4
      for (let j = 0; j < 8; j++) b.box(0.21, 0.065, 0.1, { mat: 'brick', color: '#ffffff', x: x + (R() - 0.5) * 0.9, y: SIDE + 0.03 + R() * 0.06, z: z + (R() - 0.5) * 0.5, rx: (R() - 0.5) * 1.2, ry: R() * 6, rz: (R() - 0.5) * 1.2 })
      if (R() < 0.5) b.box(0.39, 0.19, 0.19, { mat: 'concrete', color: '#9a968e', x: x + 0.3, y: SIDE + 0.09, z, ry: R() * 6, rz: (R() - 0.5) * 0.4 })
    }
  }
  addStatic(b, root = this.scene) {
    const g = b.build({ index: false })
    g.traverse((o) => {
      if (o.isMesh) o.matrixAutoUpdate = false
    })
    root.add(g)
    return g
  }

  // ---------------------------------------------------------------- the building
  buildBuilding() {
    const levels = this.F ? this.lv.levels : 1
    for (let k = 0; k < levels; k++) this.buildLevel(k)
  }
  // One storey: the ground floor with the street, or one floor's strip (built
  // where it is in the grid; its group lifts it over the building).
  buildLevel(k) {
    const lv = this.lv
    const L = this.def
    const W = lv.W
    const c0 = k === 0 ? 0 : lv.W0 + (k - 1) * lv.regionW
    const c1 = k === 0 ? lv.W0 : c0 + lv.regionW
    const inLvl = (i) => i >= c0 && i < c1
    const xIn = (x) => inLvl(Math.floor(x - lv.x0))
    const Bk = k ? lv.levelBlds[k] : null
    const roof = !!Bk?.roof
    const cm = (key) => this.cutMat(key, k)
    const r = seeded(lv.loc.lot.seed + 5)
    const b = new Builder()
    const ext = EXT_MAT[L.ext] || 'plaster'
    const extColor = L.extColor ? L.extColor[Math.floor(r() * L.extColor.length)] : ext === 'brick' ? '#ffffff' : L.wall
    const isW = (i, j) => i >= 0 && j >= 0 && i < W && j < lv.H && lv.walls[j * W + i] === 1
    const blds = k ? [Bk] : lv.buildings
    const isExt = (i, j) => blds.some((B) => (i === B.i0 || i === B.i1) && j >= B.j0 && j <= B.j1) || blds.some((B) => (j === B.j0 || j === B.j1) && i >= B.i0 && i <= B.i1)
    const roomCol = (i, j) => {
      const k = i >= 0 && j >= 0 && i < W && j < lv.H ? lv.roomAt[j * W + i] : -1
      return k >= 0 ? lv.rooms[k].def.wall : null
    }
    const roomDef = (i, j) => {
      const k = i >= 0 && j >= 0 && i < W && j < lv.H ? lv.roomAt[j * W + i] : -1
      return k >= 0 ? lv.rooms[k].def : null
    }
    const winAt = new Map(lv.windows.map((w) => [w.i + ',' + w.j, w]))
    const doorAt = new Map(lv.doors.map((d) => [d.i + ',' + d.j, d]))
    // foundations, or the floor slab with the stairwell's opening in it
    const hole = this.F ? this.stairHole(k) : null
    for (const B of blds) {
      const c0 = this.center(B.i0, B.j0)
      const c1 = this.center(B.i1, B.j1)
      if (!k) b.box(c1.x - c0.x + 1.3, 0.1, c1.z - c0.z + 1.3, { mat: 'concrete', color: '#8e8a82', x: (c0.x + c1.x) / 2, y: 0, z: (c0.z + c1.z) / 2, ao: 0 })
      else
        for (const q of rectMinus({ x0: c0.x - 0.65, z0: c0.z - 0.65, x1: c1.x + 0.65, z1: c1.z + 0.65 }, hole))
          b.box(q.x1 - q.x0, 0.26, q.z1 - q.z0, { mat: 'concrete', color: '#8e8a82', x: (q.x0 + q.x1) / 2, y: -0.08, z: (q.z0 + q.z1) / 2, ao: 0 })
    }
    for (const room of lv.rooms) {
      if (!inLvl(room.i0)) continue
      const c0 = this.center(room.i0, room.j0)
      const c1 = this.center(room.i1, room.j1)
      const fl = room.corridor ? 'linoleum' : room.def.floor
      const tint = { tiles: '#e8e4dc', planks: '#ffffff', carpet: pick(['#8a6a5a', '#6a7a8a', '#7a8a6a', '#a89070']), checker: '#ffffff', linoleum: '#d8d4c8', concrete: '#b8b4ac', gravel: '#9a968c' }[fl] || '#ffffff'
      for (const q of rectMinus({ x0: c0.x - 0.525, z0: c0.z - 0.525, x1: c1.x + 0.525, z1: c1.z + 0.525 }, hole))
        b.box(q.x1 - q.x0, 0.02, q.z1 - q.z0, { mat: fl, color: tint, x: (q.x0 + q.x1) / 2, y: 0.06, z: (q.z0 + q.z1) / 2, ao: 0, shadow: false })
      if (room.type === 'roof' || room.type === 'stairs') continue
      // dirt, blood and debris on the floor
      for (let k = 0; k < Math.floor(((room.i1 - room.i0 + 1) * (room.j1 - room.j0 + 1)) / 14); k++) {
        const x = c0.x - 0.4 + r() * (c1.x - c0.x + 0.8)
        const z = c0.z - 0.4 + r() * (c1.z - c0.z + 0.8)
        const q = r()
        if (q < 0.35) b.box(0.3 + r() * 0.5, 0.01, 0.2 + r() * 0.4, { mat: 'plain', color: '#f0ece0', x, y: 0.075, z, ry: r() * 3, shadow: false, ao: 0 })
        else if (q < 0.5) b.box(0.6 + r() * 0.8, 0.005, 0.4 + r() * 0.7, { mat: 'plain', color: '#3a1010', x, y: 0.074, z, ry: r() * 3, shadow: false, ao: 0 })
        else if (q < 0.7) b.dodeca(0.06 + r() * 0.08, { mat: 'concrete', color: '#9a948a', x, y: 0.11, z, rx: r() * 3 })
        else if (q < 0.8) b.cyl(0.035, 0.035, 0.11, { mat: 'metal', color: '#c8ccd0', x, y: 0.105, z, rz: Math.PI / 2, ry: r() * 3, seg: 8 })
      }
    }
    // walls (a roof has a parapet, and the stairwell's hut)
    const h = (i, j) => (isExt(i, j) ? (roof ? 1.1 : WALL_EXT) : roof ? 2.6 : WALL_INT)
    for (let j = 0; j < lv.H; j++) {
      for (let i = c0; i < c1; i++) {
        if (!isW(i, j)) continue
        const c = this.center(i, j)
        const ex = isExt(i, j)
        const H = h(i, j)
        const core = ex ? { material: cm(ext), color: extColor } : { mat: 'plaster', color: roof ? '#a8a49a' : '#c8c0b0' }
        const win = winAt.get(i + ',' + j)
        // post at the tile centre
        b.box(T_WALL, H, T_WALL, { ...core, x: c.x, y: 0.05 + H / 2, z: c.z })
        const arms = [
          [1, 0, isW(i + 1, j) || doorAt.has(i + 1 + ',' + j)],
          [-1, 0, isW(i - 1, j) || doorAt.has(i - 1 + ',' + j)],
          [0, 1, isW(i, j + 1) || doorAt.has(i + ',' + (j + 1))],
          [0, -1, isW(i, j - 1) || doorAt.has(i + ',' + (j - 1))],
        ]
        for (const [di, dj, on] of arms) {
          if (!on) continue
          const ax = c.x + di * 0.25
          const az = c.z + dj * 0.25
          const alongX = di !== 0
          const w = alongX ? 0.5 : T_WALL
          const d = alongX ? T_WALL : 0.5
          if (win) {
            // window: sill wall, glass, head wall
            b.box(w, 0.9, d, { ...core, x: ax, y: 0.05 + 0.45, z: az })
            b.box(w, H - 2.15, d, { ...core, x: ax, y: 0.05 + 2.15 + (H - 2.15) / 2, z: az })
            const broken = (i * 7 + j * 3) % 5 === 0
            const boarded = (i * 5 + j) % 7 === 0
            if (boarded) b.box(alongX ? 0.52 : 0.06, 0.14, alongX ? 0.06 : 0.52, { material: cm('planks'), color: '#a8906c', x: ax + (alongX ? 0 : (dj ? 0 : 0)), y: 0.05 + 1.3 + (di + dj) * 0.15, z: az })
            if (!broken) b.box(alongX ? 0.5 : 0.04, 1.25, alongX ? 0.04 : 0.5, { material: cm('glass'), color: '#b8c8cc', x: ax, y: 0.05 + 1.53, z: az })
            b.box(alongX ? 0.5 : T_WALL + 0.08, 0.06, alongX ? T_WALL + 0.08 : 0.5, { material: cm('paint'), color: '#e8e4dc', x: ax, y: 0.05 + 0.92, z: az })
            continue
          }
          b.box(w, H, d, { ...core, x: ax, y: 0.05 + H / 2, z: az })
          // painted faces and skirting on the room sides
          for (const s of [-1, 1]) {
            const fi = alongX ? i : i + s
            const fj = alongX ? j + s : j
            const col = roomCol(fi, fj)
            if (!col) continue
            const fx = alongX ? ax : c.x + s * (T_WALL / 2 + 0.006)
            const fz = alongX ? c.z + s * (T_WALL / 2 + 0.006) : az
            const fh = ex ? H : WALL_INT
            // paint, wallpaper, or tiles or boards below (see world/finishes.js)
            wallFace(b, ex ? (key) => ({ material: cm(key) }) : (key) => ({ mat: key }), roomDef(fi, fj), col, alongX, s, 0.5, fx, fz, 0.06, 0.04 + fh)
            b.box(alongX ? 0.5 : 0.03, 0.12, alongX ? 0.03 : 0.5, { ...(ex ? { material: cm('paint') } : { mat: 'paint' }), color: '#5a4a3e', x: alongX ? ax : c.x + s * (T_WALL / 2 + 0.015), y: 0.12, z: alongX ? c.z + s * (T_WALL / 2 + 0.015) : az })
          }
        }
        if (!ex) b.box(T_WALL + 0.03, 0.04, T_WALL + 0.03, { mat: 'plain', color: '#3a3632', x: c.x, y: 0.05 + H + 0.02, z: c.z, shadow: false })
        if (!ex)
          for (const [di, dj, on] of arms) if (on) b.box(di ? 0.5 : T_WALL + 0.03, 0.04, di ? T_WALL + 0.03 : 0.5, { mat: 'plain', color: '#3a3632', x: c.x + di * 0.25, y: 0.05 + H + 0.02, z: c.z + dj * 0.25, shadow: false })
      }
    }
    // door frames, open doors, lintels
    for (const d of lv.doors) {
      if (d.passage || !inLvl(d.i)) continue
      const c = this.center(d.i, d.j)
      const ex = d.ext
      const H = ex ? WALL_EXT : roof ? 2.6 : WALL_INT
      const alongX = d.horiz
      const m = ex ? (k) => ({ material: cm(k) }) : (k) => ({ mat: k })
      const garage = ex && d.wide >= 3
      const top = garage ? 2.6 : 2.15
      // head wall over the opening
      b.box(alongX ? 1.0 : T_WALL, H - top, alongX ? T_WALL : 1.0, { ...(ex ? { material: cm(EXT_MAT[L.ext] || 'plaster'), color: extColor } : { mat: 'plaster', color: '#c8c0b0' }), x: c.x, y: 0.05 + top + (H - top) / 2, z: c.z })
      if (d.part === 0 || d.wide === 1) {
        const jx = alongX ? c.x - 0.47 : c.x
        const jz = alongX ? c.z : c.z - 0.47
        b.box(alongX ? 0.07 : T_WALL + 0.06, top, alongX ? T_WALL + 0.06 : 0.07, { ...m('wood'), color: '#e8e4dc', x: jx, y: 0.05 + top / 2, z: jz })
      }
      if (d.part === d.wide - 1) {
        const jx = alongX ? c.x + 0.47 : c.x
        const jz = alongX ? c.z : c.z + 0.47
        b.box(alongX ? 0.07 : T_WALL + 0.06, top, alongX ? T_WALL + 0.06 : 0.07, { ...m('wood'), color: '#e8e4dc', x: jx, y: 0.05 + top / 2, z: jz })
      }
      if (garage) {
        // roll-up door, rolled up
        b.box(alongX ? 1.0 : 0.3, 0.4, alongX ? 0.3 : 1.0, { ...m('roofmetal'), color: '#c8c8c0', x: c.x, y: 0.05 + 2.4, z: c.z })
      } else if (d.wide === 1) {
        // the door itself, on a hinge (scenes/missiondoors.js): open to start
        this.makeDoorLeaf(d, k, c, alongX, m(ex ? 'paint' : 'wood'), ex ? pick(['#5a3a2a', '#2a3a4a', '#6a2a2a', '#e8e4dc']) : '#c8a880')
      } else if (d.part === 0) {
        // shop doors: glass, both pushed open
        const s = alongX ? 1 : -1
        for (const k of [0, 1]) b.box(alongX ? 0.05 : 0.9, 2.05, alongX ? 0.9 : 0.05, { ...m('glass'), color: '#c8d8d8', x: alongX ? c.x - 0.45 + k * (d.wide - 0.1) : c.x + s * 0.45, y: 0.05 + 1.03, z: alongX ? c.z + 0.45 : c.z - 0.45 + k * (d.wide - 0.1) })
      }
      b.box(alongX ? 1.0 : T_WALL + 0.1, 0.02, alongX ? T_WALL + 0.1 : 1.0, { mat: 'wood', color: '#6a5a48', x: c.x, y: 0.072, z: c.z, shadow: false, ao: 0 })
    }
    // a name board over the front door of shops and public buildings, kept
    // within the front wall (homes don't get one)
    const B = lv.bld
    if (!k && B && !B.prefab && this.loc.type !== 'house') {
      const dc = this.center(B.door.i, B.door.j)
      const left = this.center(B.i0, B.j1).x
      const right = this.center(B.i1, B.j1).x
      const w = Math.min(7, (right - left) * 0.5, 2 * Math.min(dc.x - left, right - dc.x) - 0.4)
      if (w > 1.5) {
        const name = (this.loc.name || '').split(' ').slice(-2).join(' ').toUpperCase()
        b.box(w + 0.16, 0.86, 0.16, { material: cm('paint'), color: '#2a2e2a', x: dc.x, y: WALL_EXT + 0.5, z: dc.z + 0.2 })
        b.plane(w, 0.7, { material: cutaway(plateMat(name, '#e8e0c8', '#2a2420'), this.cutU), x: dc.x, y: WALL_EXT + 0.5, z: dc.z + 0.285, shadow: false })
      }
    }
    if (this.F) this.buildStairs(b, k)
    if (roof && lv.helipad) helipadMarks(b, lv.helipad)
    this.addStatic(b, this.levelRoot[k])
    // furniture
    const fb = new Builder()
    for (const d of lv.decor) if (xIn(d.x)) addDecor(fb, d.kind, { x: d.x, y: 0.07, z: d.z, ry: d.rot }, Math.floor(d.x * 13 + d.z * 7) & 0xffff)
    this.addStatic(fb, this.levelRoot[k])
    // ceiling lights as dark fittings (and a few flickering emergency lights at night)
    this.emergency ||= []
    for (const room of lv.rooms) {
      if (room.corridor || !inLvl(room.i0) || chance(0.6)) continue
      const c0 = this.center(room.i0, room.j0)
      const c1 = this.center(room.i1, room.j1)
      this.emergency.push({ x: (c0.x + c1.x) / 2, z: (c0.z + c1.z) / 2 })
    }
  }

  // ---------------------------------------------------------------- the place remembered
  applyPlace() {
    const P = (this.place = placeOf(this.loc.id))
    const base = this.lv.containers.length
    const list = this.containers.slice(0, base)
    const done = (c) => {
      c.searched = true
      c.open = c.openGoal = 1
      c.label?.el.classList.add('done')
    }
    if (this.once && (P.s || P.g)) {
      const gone = new Set(P.g || [])
      const searched = new Set(P.s || [])
      const rebuild = new Set()
      for (const c of list) {
        if (gone.has(c.id)) {
          c.gone = true
          for (const [i, j] of c.tiles) this.lv.grid.set(i, j, 0, 0, null)
          c.label?.remove()
          rebuild.add(c.bucket)
          continue
        }
        if (searched.has(c.id)) {
          done(c)
          rebuild.add(c.bucket)
        }
        const st = P.st?.[c.id]
        if (st?.length) {
          c.stash = st
          c.label?.el.classList.add('stash')
        }
      }
      for (const k of rebuild) this.buildBucket(k)
    } else if (!this.once && isLooted(this.loc.id)) {
      // back before it filled up again: only the infected are new
      for (const c of list) done(c)
      for (const k of this.buckets.keys()) this.buildBucket(k)
      this.emptyRun = true
    }
  }
  // What the squad leaves behind: the fittings it emptied (loot-once) and the
  // infected still alive. Nobody left alive and the squad got out: clear.
  recordPlace(result) {
    if (this.remote) return false
    const P = placeOf(this.loc.id)
    const alive = this.zombies.filter((z) => !z.dead).length
    P.left = alive
    setPop(this.loc.id, alive)
    P.at = S.time
    P.visits = (P.visits || 0) + 1
    if (this.once) {
      const base = this.lv.containers.length
      const s = []
      const g = []
      const st = {}
      let n = 0
      let fin = 0
      for (const c of this.containers.slice(0, base)) {
        n++
        if (c.gone) {
          g.push(c.id)
          fin++
          continue
        }
        if (c.searched) s.push(c.id)
        if (c.stash?.length) st[c.id] = c.stash
        else if (c.searched) fin++
      }
      Object.assign(P, { s, g, st, n, done: fin })
    }
    if (result === 'extracted' && alive === 0 && !P.cleared) {
      P.cleared = true
      P.clearedDay = day()
      return true
    }
    return false
  }

  // ---------------------------------------------------------------- power
  // The backup generator: loud to start, and it hums while it runs. It lights
  // the building (better sight after dark inside) and runs the lift, which the
  // infected cannot use.
  powerOn(c, remote = false) {
    if (this.powered) return
    this.powered = true
    c.searched = true
    c.openGoal = 1
    c.label?.el.classList.add('done', 'power')
    this.genAt = { x: c.x, z: c.z }
    for (const L of this.lv.links) if (L.kind === 'lift') L.off = false
    for (const g of this.powerGroups || []) g.visible = true
    view.labels.float(this.scene, new THREE.Vector3(c.x, 1.7, c.z), 'Power on', 'good')
    this.sound('dismantle', c, { loud: 1.2 })
    sfx('truck')
    if (remote) return
    this.noise(c.x, c.z, 24)
    this.toast('The generator coughs into life. The lights come on and the lift runs, but everything nearby heard it.', 'warn')
  }
  powerOff() {
    this.powered = false
    for (const L of this.lv.links) if (L.kind === 'lift') L.off = true
    for (const g of this.powerGroups || []) g.visible = false
    this.toast('The power is off. The lift stops.')
  }
  // a light on the back wall of every room, dark until the power is on
  buildPowerLights() {
    if (!this.F) return
    const lv = this.lv
    this.powerGroups = []
    for (let k = 0; k < lv.levels; k++) {
      const b = new Builder()
      const c0 = k === 0 ? 0 : lv.W0 + (k - 1) * lv.regionW
      const c1 = k === 0 ? lv.W0 : c0 + lv.regionW
      for (const r of lv.rooms) {
        if (r.i0 < c0 || r.i0 >= c1 || r.type === 'roof') continue
        if (k === 0 && r.B !== lv.bld) continue
        const ci = Math.round((r.i0 + r.i1) / 2)
        if (lv.walls[(r.j0 - 1) * lv.W + ci] !== 1) continue
        const p = this.center(ci, r.j0)
        b.box(0.42, 0.16, 0.1, { mat: 'paint', color: '#d8d4c8', x: p.x, y: 2.25, z: p.z - 0.4 })
        b.box(0.36, 0.1, 0.03, { mat: 'glowWhite', color: '#ffffff', x: p.x, y: 2.24, z: p.z - 0.34, shadow: false })
      }
      // the lift's call buttons light up
      const pan = this.zoneAt(1.5, 2.55, k)
      b.box(0.05, 0.05, 0.06, { mat: 'glowAmber', color: '#ffffff', x: pan.x + lv.stairs.sx * 0.1, y: 1.3, z: pan.z, shadow: false })
      const g = this.addStatic(b, this.levelRoot[k])
      g.visible = false
      this.powerGroups.push(g)
    }
  }

  // ---------------------------------------------------------------- stairwell
  // the centre of stairwell tile (a, b) on level k, in sim space
  zoneAt(a, b, k) {
    const Z = this.lv.stairs
    return { x: this.lv.x0 + Z.ci + Z.sx * a + this.lv.off[k] + 0.5, z: this.lv.z0 + Z.cj + Z.sz * b + 0.5 }
  }
  laneUp(k) {
    return k < this.lv.levels - 1 ? (k % 2 ? 2 : 0) : -1
  }
  laneHole(k) {
    return k >= 1 ? ((k - 1) % 2 ? 2 : 0) : -1
  }
  // the opening in level k's floor where the flight from below comes up
  stairHole(k) {
    const H = this.laneHole(k)
    if (H < 0) return null
    const a = this.zoneAt(0.5, H - 0.5, k)
    const c = this.zoneAt(3.5, H + 0.5, k)
    return { x0: Math.min(a.x, c.x), z0: Math.min(a.z, c.z), x1: Math.max(a.x, c.x), z1: Math.max(a.z, c.z) }
  }
  buildStairs(b, k) {
    const FH = this.lv.FH
    const Z = this.lv.stairs
    const P = (a, bb) => this.zoneAt(a, bb, k)
    const rail = (pa, pb, ya, yb) => {
      b.beam([pa.x, ya + 0.95, pa.z], [pb.x, yb + 0.95, pb.z], 0.05, 0.05, { mat: 'steel', color: '#5a5e60', round: true })
      b.beam([pa.x, ya + 0.5, pa.z], [pb.x, yb + 0.5, pb.z], 0.03, 0.03, { mat: 'steel', color: '#5a5e60', round: true })
      const n = Math.max(2, Math.round(Math.hypot(pb.x - pa.x, pb.z - pa.z) / 1.1) + 1)
      for (let q = 0; q < n; q++) {
        const t = q / (n - 1)
        const y = ya + (yb - ya) * t
        b.box(0.05, 0.95, 0.05, { mat: 'steel', color: '#5a5e60', x: pa.x + (pb.x - pa.x) * t, y: y + 0.475, z: pa.z + (pb.z - pa.z) * t })
      }
    }
    // the flight up: twelve steps from the foot (a = 3.5) to the top (a = 0.5)
    const U = this.laneUp(k)
    if (U >= 0) {
      const steps = 12
      const rise = FH / steps
      for (let q = 0; q < steps; q++) {
        const a = 3.5 - (q + 0.5) * (3 / steps)
        const c = P(a, U)
        const hh = (q + 1) * rise
        b.box(3 / steps + 0.01, hh, 0.96, { mat: 'concrete', color: q % 2 ? '#a8a49a' : '#b2aea4', x: c.x, y: 0.05 + hh / 2, z: c.z })
        b.box(3 / steps + 0.02, 0.025, 0.98, { mat: 'rubber', color: '#3a3a38', x: c.x - Z.sx * 0.03, y: 0.05 + hh + 0.01, z: c.z, shadow: false })
      }
      // a handrail on the open sides
      for (const side of U === 0 ? [0.5] : [-0.5, 0.5]) rail(P(3.5, U + side), P(0.5, U + side), 0.05, 0.05 + FH)
    }
    // the opening where the flight from below arrives
    const H = this.laneHole(k)
    if (H >= 0) {
      for (const side of H === 0 ? [0.5] : [-0.5, 0.5]) rail(P(3.5, H + side), P(0.5, H + side), 0.05, 0.05)
      rail(P(3.5, H - 0.5), P(3.5, H + 0.5), 0.05, 0.05)
      // the edge of the slab
      const e = P(2, H)
      b.box(3.05, 0.26, 0.04, { mat: 'concrete', color: '#7a766e', x: e.x, y: -0.08, z: e.z + Z.sz * 0.5 })
    }
    // the lift: a car at (1, 3), the shaft's machinery at (0, 3)
    const shaft = P(0, 3)
    b.box(0.96, k === this.lv.levels - 1 ? 1.4 : FH - 0.1, 0.96, { mat: 'steel', color: '#6a6e70', x: shaft.x, y: 0.05 + (k === this.lv.levels - 1 ? 0.7 : (FH - 0.1) / 2), z: shaft.z })
    const car = P(1, 3)
    const back = P(1, 3.47)
    const side = P(1, 2.53)
    b.box(1.0, 2.5, 0.06, { mat: 'steel', color: '#8a8e90', x: back.x, y: 0.05 + 1.25, z: back.z })
    b.box(1.0, 2.5, 0.06, { mat: 'steel', color: '#8a8e90', x: side.x, y: 0.05 + 1.25, z: side.z })
    b.box(1.0, 0.06, 1.0, { mat: 'steel', color: '#7a7e80', x: car.x, y: 0.05 + 2.5, z: car.z })
    b.box(0.96, 0.03, 0.96, { mat: 'steel', color: '#5a5e60', x: car.x, y: 0.07, z: car.z, shadow: false })
    const front = P(1.47, 3)
    for (const sb of [-0.45, 0.45]) b.box(0.08, 2.5, 0.1, { mat: 'chrome', color: '#b0b4b8', x: front.x, y: 0.05 + 1.25, z: front.z + Z.sz * sb })
    b.box(0.08, 0.3, 1.0, { mat: 'chrome', color: '#b0b4b8', x: front.x, y: 0.05 + 2.4, z: front.z })
    // the doors, slid open, and a call panel
    for (const sb of [-0.38, 0.38]) b.box(0.04, 2.2, 0.2, { mat: 'chrome', color: '#c8ccd0', x: front.x - Z.sx * 0.06, y: 0.05 + 1.1, z: front.z + Z.sz * sb })
    const pan = P(1.5, 2.55)
    b.box(0.06, 0.24, 0.12, { mat: 'paint', color: '#2a2c2e', x: pan.x + Z.sx * 0.06, y: 1.25, z: pan.z })
    b.box(0.07, 0.05, 0.05, { mat: 'glass', color: '#d8a040', x: pan.x + Z.sx * 0.06, y: 1.3, z: pan.z })
  }

  // ---------------------------------------------------------------- yard and fences
  buildYard() {
    const lv = this.lv
    const site = lv.loc.site
    const b = new Builder()
    for (const p of lv.pave) {
      b.box(p.x1 - p.x0, 0.06, p.z1 - p.z0, { mat: p.mat === 'gravel' ? 'gravel' : p.mat, color: p.c, x: (p.x0 + p.x1) / 2, y: 0, z: (p.z0 + p.z1) / 2, shadow: false, ao: 0 })
      // worn paint: each stall line is a few broken dashes
      if (p.stalls)
        for (let x = p.x0 + 2; x < p.x1 - 1; x += 2.7)
          for (let z = p.z1 - 6.3; z < p.z1 - 1.7; ) {
            const len = Math.min(p.z1 - 1.7 - z, 0.5 + Math.random() * 1.6)
            b.box(0.11, 0.01, len, { mat: 'concrete', color: '#a6a296', x, y: 0.034, z: z + len / 2, shadow: false, ao: 0 })
            z += len + Math.random() * 0.35
          }
    }
    // fences around our lot and the neighbours'
    const fence = (ax, az, bx, bz, kind) => {
      const len = Math.hypot(bx - ax, bz - az)
      const n = Math.max(1, Math.round(len / 2.4))
      for (let k = 0; k < n; k++) {
        const t0 = k / n
        const t1 = (k + 1) / n
        const pa = [ax + (bx - ax) * t0, az + (bz - az) * t0]
        const pb = [ax + (bx - ax) * t1, az + (bz - az) * t1]
        if (kind === 'wood') {
          b.box(0.1, 1.9, 0.1, { mat: 'wood', color: '#8a7058', x: pa[0], y: 0.95, z: pa[1] })
          b.beam([pa[0], 0.95, pa[1]], [pb[0], 0.95, pb[1]], 0.06, 1.8, { mat: 'planks', color: '#b09878' })
        } else {
          b.cyl(0.035, 0.035, 2.0, { mat: 'steel', color: '#8a8e90', x: pa[0], y: 1.0, z: pa[1], seg: 6 })
          b.beam([pa[0], 1.95, pa[1]], [pb[0], 1.95, pb[1]], 0.04, 0.04, { mat: 'steel', color: '#8a8e90', round: true })
          b.beam([pa[0], 1.0, pa[1]], [pb[0], 1.0, pb[1]], 0.02, 1.9, { mat: 'glass', color: '#a8b0b4' })
        }
      }
    }
    const gapZ = site.bz - site.bd / 2 - 2
    for (const s of [-1, 1]) {
      fence(s * (lv.fw / 2), -lv.fd / 2, s * (lv.fw / 2), gapZ - 1.2, lv.fences[0].kind)
      fence(s * (lv.fw / 2), gapZ + 1.2, s * (lv.fw / 2), lv.zFront - 2, lv.fences[0].kind)
    }
    fence(-lv.fw / 2, -lv.fd / 2, -1.5, -lv.fd / 2, lv.fences[0].kind)
    fence(1.5, -lv.fd / 2, lv.fw / 2, -lv.fd / 2, lv.fences[0].kind)
    // trees in the yard
    for (const t of lv.trees) {
      const g = t.kind === 'pine' ? pineModel(Math.floor(t.x * 31 + t.z * 17), { h: 7 + Math.random() * 3 }) : broadleafModel(Math.floor(t.x * 31 + t.z * 17), { h: 5 + Math.random() * 2.5 })
      mergeGroup(b, g, { x: t.x, z: t.z, ry: Math.random() * TAU })
    }
    // the canopy over the pumps
    if (lv.canopy) {
      const C = lv.canopy
      b.box(C.w, 0.9, C.d, { mat: 'paint', color: '#e8e4dc', x: C.x, y: 5.3, z: C.z })
      b.box(C.w + 0.1, 0.4, C.d + 0.1, { mat: 'paint', color: '#c8302a', x: C.x, y: 5.1, z: C.z })
      for (const s of [-1, 1]) b.box(0.5, 4.9, 0.5, { mat: 'paint', color: '#d8d4cc', x: C.x + (s * C.w) / 4, y: 2.45, z: C.z })
    }
    for (const t of lv.trucks || []) mergeGroup(b, mapVehicleModel('semi'), { x: t.x, z: t.z, ry: t.rot })
    this.addStatic(b)
  }
  // Neighbouring lots from the city, built exactly as they stand on the map.
  // First person adds a second ring further out (rMin..rMax, into its own
  // group, without the fires).
  buildNeighbours(rMin = -1, rMax = null, root = this.scene, far = false) {
    const lv = this.lv
    const city = this.game.city
    const me = lv.loc.lot
    const r0 = FACE_ROT[me.face]
    const c = Math.cos(r0)
    const s = Math.sin(r0)
    const toLocal = (wx, wz) => {
      const dx = wx - me.cx
      const dz = wz - me.cz
      return { x: dx * c - dz * s, z: dx * s + dz * c }
    }
    const P = new PropList()
    const b = new Builder()
    const reach = rMax ?? Math.max(lv.W0, lv.H) * 0.75 + 20
    for (const lot of city.lots) {
      if (lot === me || lot.taken) continue
      const p = toLocal(lot.cx, lot.cz)
      if (Math.abs(p.x) > reach || Math.abs(p.z) > reach) continue
      if (Math.abs(p.x) <= rMin && Math.abs(p.z) <= rMin) continue
      const r = seeded(lot.seed)
      b.at({ x: p.x, z: p.z, ry: FACE_ROT[lot.face] - r0 }, () => {
        if (lot.loc) locationModel(b, lot.loc, r, P)
        else if (lot.bld) CB.fillerLot(b, lot, r, P)
      })
    }
    this.addStatic(b, root)
    // their small props, instanced
    const inst = far ? (this.fpInst = []) : (this.inst = [])
    const make = (key, template, opts) => {
      const list = P.by[key]
      if (!list?.length) return
      const set = new InstSet(root, template, list.length, opts)
      set.set(list)
      inst.push(set)
    }
    for (const k of ['oak', 'maple', 'poplar', 'pine', 'spruce', 'dead']) make('tree-' + k, mapTreeModel(k), { tint: ['leaf', 'needle'], wind: true })
    make('bush', mapTreeModel('bush'), { tint: ['leaf'], shadow: false })
    make('hedge', mapTreeModel('hedge'), { tint: ['leaf'], shadow: false })
    for (const k of ['sedan', 'hatch', 'suv', 'pickup', 'van', 'police', 'truck', 'semi', 'bus', 'ambulance', 'firetruck', 'humvee', 'mtruck', 'heli']) make('car-' + k, mapVehicleModel(k), { tint: ['paint'] })
    make('car-burnt', mapVehicleModel('sedan', { burnt: true }), {})
    for (const k of ['semi', 'truck', 'ambulance', 'firetruck', 'humvee', 'mtruck', 'heli']) make(k, mapVehicleModel(k), { tint: ['paint'] })
    make('bus-school', mapVehicleModel('schoolbus'), { tint: ['paint'] })
    for (const k of ['lamp', 'hydrant', 'bench', 'trash', 'mailbox', 'dumpster', 'pallets', 'tires', 'rubble', 'tent', 'tomb', 'cross', 'swing', 'container', 'barrier', 'sandbags', 'hesco', 'policeline', 'car-pile', 'crane', 'busstop', 'pole', 'poleT', 'signal']) make(k, mapPropModel(k), { tint: k === 'container' ? ['corrugated'] : k === 'dumpster' || k === 'mailbox' ? ['paint'] : k === 'tent' ? ['canvas'] : [] })
    // fires in the neighbourhood
    if (!far) for (const f of P.by.fire || []) this.addFire(f.x, f.y || 3, f.z, 2.5 * (f.s || 1), 1e9)
    return reach
  }

  // ---------------------------------------------------------------- containers
  buildContainers() {
    const lv = this.lv
    this.containers = lv.containers
    this.buckets = new Map()
    for (const c of this.containers) {
      c.searched = false
      c.gone = false
      c.open = 0
      c.openGoal = 0
      c.seed = (c.id * 7919 + lv.loc.lot.seed) & 0xffff
      const key = c.room != null ? 'r' + (lv.roomAt[c.tiles[0][1] * lv.W + c.tiles[0][0]] ?? 'o') : 'o' + Math.floor(c.x / 10) + ',' + Math.floor(c.z / 10)
      c.bucket = key
      if (!this.buckets.has(key)) this.buckets.set(key, { list: [], group: null })
      this.buckets.get(key).list.push(c)
      // a box for picking
      let x0 = 1e9
      let z0 = 1e9
      let x1 = -1e9
      let z1 = -1e9
      for (const [i, j] of c.tiles) {
        const p = this.center(i, j)
        x0 = Math.min(x0, p.x - 0.5)
        z0 = Math.min(z0, p.z - 0.5)
        x1 = Math.max(x1, p.x + 0.5)
        z1 = Math.max(z1, p.z + 0.5)
      }
      c.box = this.pickBox(x0, z0, x1, z1, CH[c.kind] || 1.2)
      c.label = view.labels.add(h('div.lootmark' + (c.locked ? '.locked' : ''), { html: c.locked ? icon('lock') : '' }), new THREE.Vector3(c.x, (CH[c.kind] || 1.2) + 0.35, c.z), { scene: this.scene, maxDist: 40 })
    }
    for (const key of this.buckets.keys()) this.buildBucket(key)
  }
  // a picking box for something standing on the ground in sim space, where it is drawn
  pickBox(x0, z0, x1, z1, h) {
    const k = this.levelOf((x0 + x1) / 2)
    const dx = k ? this.lv.off[k] : 0
    const y = k ? k * this.lv.FH : 0
    return new THREE.Box3(new THREE.Vector3(x0 - dx, y, z0), new THREE.Vector3(x1 - dx, y + h, z1))
  }
  buildBucket(key) {
    const bk = this.buckets.get(key)
    if (bk.group) {
      bk.group.parent?.remove(bk.group)
      bk.group.traverse((o) => o.isMesh && o.geometry.dispose())
    }
    const b = new Builder()
    const ranges = []
    for (const c of bk.list) {
      if (c.gone) continue
      const start = b.pivots.length
      const y = this.floorY(c.x, c.z)
      if (c.kind === 'car') {
        const g = c.model === 'humvee' ? mapVehicleModel('humvee') : carModel({ seed: c.seed, wreck: c.seed % 3 === 0 ? 0.5 + (c.seed % 50) / 100 : 0.1 })
        mergeGroup(b, g, { x: c.x, y: 0, z: c.z, ry: c.rot })
      } else if (c.kind === 'heli') {
        const g = mapVehicleModel('heli')
        g.scale.setScalar(0.7)
        mergeGroup(b, g, { x: c.x, y: 0.08, z: c.z, ry: c.rot })
      } else {
        const fn = CONTAINER_MODELS[c.kind] || CONTAINER_MODELS.crate
        b.at({ x: c.x, y, z: c.z, ry: c.rot }, () => fn(b, seeded(c.seed)))
      }
      ranges.push([c, start, b.pivots.length])
    }
    const g = b.build({ index: false })
    const list = g.userData.pivotList || []
    for (const [c, s0, s1] of ranges) {
      c.pivots = list.slice(s0, s1)
      for (const p of c.pivots) p.userData.base = { x: p.position.x, y: p.position.y, z: p.position.z, ry: p.rotation.y, rx: p.rotation.x }
      this.applyOpen(c)
    }
    const first = bk.list.find((c) => !c.gone)
    ;(first ? this.levelRoot[this.levelOf(first.x)] || this.scene : this.scene).add(g)
    bk.group = g
  }
  applyOpen(c) {
    const t = c.open
    for (const o of c.pivots || []) {
      const B = o.userData.base
      const name = o.name
      if (name.startsWith('drawer')) {
        const dir = new THREE.Vector3(Math.sin(c.rot), 0, Math.cos(c.rot))
        o.position.set(B.x + dir.x * t * 0.3, B.y, B.z + dir.z * t * 0.3)
      } else if (name === 'door' && (c.kind === 'trash' || c.kind === 'milcrate' || c.kind === 'dumpster')) o.rotation.x = B.rx - t * 1.5
      else if (name === 'doorR') o.rotation.y = B.ry + t * 1.8
      else o.rotation.y = B.ry - t * 1.8
    }
  }
  removeContainer(c) {
    c.gone = true
    for (const [i, j] of c.tiles) this.lv.grid.set(i, j, 0, 0, null)
    c.label?.remove()
    this.buildBucket(c.bucket)
  }
  buildVan() {
    const lv = this.lv
    const kind = this.loadout.vehicle || (this.loadout.van === false ? 'foot' : 'van')
    if (kind === 'foot' || kind === 'bikes') {
      this.vanGroup = null
      if (kind === 'bikes') this.bikesAtEvac()
    } else {
      const g = kind === 'car' ? carModel({ seed: this.loadout.look || 7, wreck: 0, kind: 'sedan' }) : vanModel(kind === 'truck' ? { color: '#5a6248' } : {})
      g.position.set(lv.van.x, 0, lv.van.z)
      g.rotation.y = lv.van.rot
      g.traverse((o) => {
        if (o.isMesh) {
          o.castShadow = true
          o.receiveShadow = true
        }
      })
      this.scene.add(g)
      this.vanGroup = g
    }
    const E = lv.evac
    const ring = new THREE.Mesh(new THREE.RingGeometry(E.r - 0.14, E.r, 48), new THREE.MeshBasicMaterial({ color: new THREE.Color('#6fd08a').multiplyScalar(1.5), transparent: true, opacity: 0.7, depthWrite: false }))
    ring.rotation.x = -Math.PI / 2
    ring.position.set(E.x, 0.06, E.z)
    ring.renderOrder = 2
    this.scene.add(ring)
    const fill = new THREE.Mesh(new THREE.CircleGeometry(E.r, 48), new THREE.MeshBasicMaterial({ color: '#6fd08a', transparent: true, opacity: 0.1, depthWrite: false }))
    fill.rotation.x = -Math.PI / 2
    fill.position.set(E.x, 0.055, E.z)
    this.scene.add(fill)
    this.evacRing = ring
    this.evacFill = fill
    view.labels.add(h('div.evac-tag', 'EVAC'), new THREE.Vector3(E.x, 0.3, E.z + E.r + 0.4), { scene: this.scene })
    // headlights at night: one light for the pair (every light in the scene
    // is paid for on every lit pixel)
    this.vanLights = []
    if (this.vanGroup) {
      const l = new THREE.SpotLight('#fff0d0', 0, 26, 0.62, 0.6, 1.4)
      l.position.set(lv.van.x + 2.6, 1.0, lv.van.z)
      l.target.position.set(lv.van.x + 14, 0, lv.van.z)
      this.scene.add(l, l.target)
      this.vanLights.push(l)
    }
  }

  // ---------------------------------------------------------------- zombies and events
  takeUtilities() {
    this.utils = { medkit: 0, molotov: 0, pipebomb: 0, noisemaker: 0 }
    for (const a of this.squad) {
      const k = a.data.util
      if (!k || !UTILITIES.includes(k)) continue
      const n = Math.min(a.st.utilSlots, Math.floor(S.res[k] || 0))
      if (n <= 0) continue
      S.res[k] -= n
      this.utils[k] += n
    }
  }
  spawnZombie(kind, i, j, theme = this.def.zombieTheme) {
    const c = this.center(i, j)
    const z = makeInfected(this, kind, c.x, c.z, this.level, theme)
    z.nid = this.znid = (this.znid || 0) + 1
    this.zombies.push(z)
    return z
  }
  spawnInitial() {
    const lv = this.lv
    // today's count (it drifts day to day; whoever the squad left alive last
    // time is still here), more on every floor of a tall building, and far
    // more if the roaming horde is near; a place that was cleared stays clear
    const n = spawnCount(lv.loc, lv.levels || 1)
    this.hordeHere = hordeBonus(lv.loc) > 0
    const mix = zombieMix(this.level, this.def.zombieTheme)
    const used = new Set()
    for (let k = 0; k < n; k++) {
      const pool = Math.random() < 0.66 && lv.spawns.inside.length ? lv.spawns.inside : lv.spawns.outside
      for (let t = 0; t < 30; t++) {
        const [i, j] = pool[Math.floor(Math.random() * pool.length)]
        if (used.has(i + ',' + j)) continue
        used.add(i + ',' + j)
        const z = this.spawnZombie(weighted(mix).t, i, j)
        z.heading = Math.random() * TAU
        break
      }
    }
  }
  // One more of them, from the street or over a fence. up: how much worse
  // than the place itself.
  spawnHorde(up = 1, at = null, kind = null) {
    const lv = this.lv
    const mix = zombieMix(Math.min(5, this.level + up), this.def.zombieTheme)
    const end = at || (chance(0.7) ? pick(lv.streetEnds) : pick(lv.spawns.outside))
    const n = lv.grid.nearestOpen(end[0] + rint(-1, 1), end[1] + rint(-2, 2), 4)
    if (!n) return null
    const z = this.spawnZombie(kind || weighted(mix).t, n.x, n.z)
    const alive = this.squad.filter((a) => !a.downed)
    if (alive.length) {
      z.state = 'chase'
      z.target = alive.reduce((a, b) => (z.dist(a) < z.dist(b) ? a : b))
    }
    return z
  }
  setupEvent() {
    const ev = this.event
    const lv = this.lv
    if (!ev) return
    if (ev.kind === 'distress' && ev.npc) {
      // the caller hides in a room deep inside
      const spots = lv.spawns.inside.length ? lv.spawns.inside : lv.spawns.outside
      let best = spots[0]
      let bd = -1
      for (let k = 0; k < 40; k++) {
        const s = spots[Math.floor(Math.random() * spots.length)]
        const p = this.center(s[0], s[1])
        const d = Math.hypot(p.x - lv.evac.x, p.z - lv.evac.z)
        if (d > bd) {
          bd = d
          best = s
        }
      }
      const p = this.center(best[0], best[1])
      ev.npc.hp = ev.npc.hp || 60
      const a = new SurvivorAgent(this, ev.npc, p.x, p.z)
      a.npc = true
      a.pack = { res: {}, items: [], load: 0 }
      a.labelEl.classList.add('npc')
      a.labelEl.querySelector('.nm').textContent = 'SOS · ' + ev.npc.first
      this.npc = a
    } else if (ev.kind === 'airdrop') {
      // two military crates where the parachute came down, marked with smoke
      const spots = lv.spawns.outside.filter(([i, j]) => {
        const p = this.center(i, j)
        return p.z < lv.zFront - 2 && Math.abs(p.x) < lv.fw / 2 - 2
      })
      const s = spots.length ? pick(spots) : pick(lv.spawns.outside)
      for (let k = 0; k < 2; k++) {
        const n = lv.grid.nearestOpen(s[0] + k * 2, s[1], 4, (i, j) => !lv.grid.owner[lv.grid.i(i, j)])
        if (!n) continue
        const p = this.center(n.x, n.z)
        const c = { id: this.containers.length, kind: 'milcrate', def: CONTAINERS.milcrate, room: null, tiles: [[n.x, n.z]], x: p.x, z: p.z, rot: Math.random() * TAU, locked: false, searched: false, gone: false, open: 0, openGoal: 0, seed: 99 + k, bucket: 'drop' }
        c.box = new THREE.Box3(new THREE.Vector3(p.x - 0.5, 0, p.z - 0.5), new THREE.Vector3(p.x + 0.5, 1.1, p.z + 0.5))
        c.label = view.labels.add(h('div.lootmark.drop'), new THREE.Vector3(p.x, 1.5, p.z), { scene: this.scene })
        lv.grid.set(n.x, n.z, 255, 0, c)
        this.containers.push(c)
        if (!this.buckets.has('drop')) this.buckets.set('drop', { list: [], group: null })
        this.buckets.get('drop').list.push(c)
        this.dropAt = p
      }
      this.buildBucket('drop')
      // parachute draped over the crates
      if (this.dropAt) {
        const pb = new Builder()
        pb.cloth(4, 3, { mat: 'canvas', color: '#d8d0b8', x: this.dropAt.x + 1.5, y: 0.2, z: this.dropAt.z + 2, corners: [0.1, 0.4, 0.05, 0.2], sag: -0.3, wrinkle: 0.2 })
        this.addStatic(pb)
        this.fx.addEmitter((fx, dt) => {
          if (Math.random() < dt * 9) fx.smoke(new THREE.Vector3(this.dropAt.x, 0.4, this.dropAt.z), { size: 1.4, life: 5, color: '#5ad87a', a: 0.45, vy: 1.6, spread: 0.4 })
        })
      }
    }
  }

  // ---------------------------------------------------------------- world API for agents
  ammoLeft(type) {
    return S.res[type] || 0
  }
  useAmmo(type, n) {
    S.res[type] = Math.max(0, (S.res[type] || 0) - n)
  }
  isNight() {
    return isNight(hour())
  }
  nightAcc(a) {
    return 0.72 + (a.st?.nightSight || 0) * 0.28
  }
  nearCamera(p) {
    return Math.hypot(p.x - view.rig.target.x, p.z - view.rig.target.z) < view.rig.dist * 0.8 + 6
  }
  noise(x, z, r, src = null) {
    this.addLoud(r, src)
    // in a tall building, noise carries up and down the stairwell, fainter a
    // floor at a time: a gunshot upstairs brings the floor below up the stairs
    const k0 = this.F ? this.levelOf(x) : 0
    const lx = this.F ? this.mapXZ(x, z).x : x
    for (const zz of this.zombies) {
      if (zz.dead || zz === src) continue
      if (!this.F) {
        if (Math.hypot(zz.pos.x - x, zz.pos.z - z) <= r) zz.alertTo(x, z)
        continue
      }
      const k = this.levelOf(zz.pos.x)
      const dk = Math.abs(k - k0)
      if (!dk) {
        if (Math.hypot(zz.pos.x - x, zz.pos.z - z) <= r) zz.alertTo(x, z)
        continue
      }
      // through the floor itself, close by; or up the stairwell: a noise
      // that reaches the stairs carries along it to each floor, fainter
      // a floor at a time, and spreads out from the stairs there
      const zx = this.mapXZ(zz.pos.x, zz.pos.z).x
      const slab = Math.hypot(zx - lx, zz.pos.z - z) <= r * Math.pow(0.5, dk)
      const sa = this.zoneAt(2, 1, k0)
      const sb = this.zoneAt(2, 1, k)
      const well = Math.hypot(x - sa.x, z - sa.z) <= r && Math.hypot(zz.pos.x - sb.x, zz.pos.z - sb.z) <= r * Math.pow(0.8, dk)
      if (slab || well) zz.alertTo(x, z)
    }
  }
  hasMedkit() {
    return this.utils.medkit > 0
  }
  consumeMedkit() {
    this.utils.medkit = Math.max(0, this.utils.medkit - 1)
    this.renderUtils()
  }
  accessTile(c, agent = null) {
    const g = this.lv.grid
    const cand = []
    for (const [ti, tj] of c.tiles) {
      for (const [di, dj] of [
        [0, 1],
        [0, -1],
        [1, 0],
        [-1, 0],
        [1, 1],
        [-1, 1],
        [1, -1],
        [-1, -1],
      ]) {
        const i = ti + di
        const j = tj + dj
        if (!g.open(i, j) || g.owner[g.i(i, j)]) continue
        if (this.lv.reach && !this.lv.reach[g.i(i, j)]) continue
        if (di && dj && !g.open(ti + di, tj) && !g.open(ti, tj + dj)) continue
        // don't search a fitting through a wall
        if (!this.lv.walls[(tj + dj) * this.lv.W + ti] && !this.lv.walls[tj * this.lv.W + ti + di]) cand.push({ ...this.center(i, j), diag: di && dj ? 1 : 0 })
      }
    }
    if (!cand.length) return null
    const ax = agent ? agent.pos.x : this.lv.evac.x
    const az = agent ? agent.pos.z : this.lv.evac.z
    cand.sort((a, b) => a.diag - b.diag || Math.hypot(a.x - ax, a.z - az) - Math.hypot(b.x - ax, b.z - az))
    return cand[0]
  }
  workTime(agent, c, kind) {
    if (c.def?.isTrap) return c.armed ? this.disarmTime(agent, c) : null
    if (kind === 'take') return 0.8
    // shoving a wardrobe across a door: heavier takes longer, strong arms help
    if (kind === 'barricade') return (2.5 + (BARRICADE_HP[c.kind] || 400) / 300) / Math.max(0.8, agent.st.dismantle)
    if (kind === 'unbarricade') return 2.2
    if (kind === 'hotwire') return c.drive?.keys ? 2 : (['mechanic', 'excon'].includes(agent.data.occ) ? 7 : 10) / Math.max(0.8, agent.st.dismantle)
    if (kind === 'search' && c.def?.power) return c.searched ? null : 6 / Math.max(0.7, 0.8 + (agent.data.skills.tech || 1) * 0.08)
    if (kind === 'search') {
      if (c.stash) return 1
      if (c.needsKey) return S.story?.keys?.[c.needsKey] ? 2.5 : null
      if (c.locked && !agent.st.picklock && !c.smash) return null
      // (what is worth staying for takes a while to get at)
      return (c.def.time * (c.smash ? 2.2 : 1) + (c.prize && !c.searched ? 5 : 0)) / agent.st.search
    }
    return (c.def.time * 1.8 + 2) / agent.st.dismantle
  }
  workTick(agent, wk, dt) {
    if (wk.c.def?.isTrap) return
    wk.noiseT = (wk.noiseT || 0) - dt
    wk.sfxT = (wk.sfxT || 0) - dt
    if (wk.noiseT <= 0) {
      wk.noiseT = 1
      const n = wk.kind === 'dismantle' ? 7 : wk.kind === 'barricade' || wk.kind === 'unbarricade' ? 3.5 : wk.kind === 'hotwire' ? (wk.c.drive?.keys ? 3 : 6) : wk.c.smash ? 12 : 1.6
      this.noise(agent.pos.x, agent.pos.z, n * agent.st.noiseMult)
    }
    if (wk.sfxT <= 0) {
      wk.sfxT = wk.kind === 'dismantle' || wk.c.smash ? 0.45 : 0.9
      if (this.nearCamera(agent.pos)) sfx(wk.kind === 'dismantle' || wk.c.smash ? 'dismantle' : 'search', 100)
      if (wk.kind === 'dismantle' || wk.c.smash) this.fx.burst(new THREE.Vector3(wk.c.x, 0.9, wk.c.z), '#8a7a60', 3, 1.5, 0.5, 2)
    }
    if (wk.kind === 'search' && !wk.c.smash) {
      wk.c.openGoal = Math.max(wk.c.openGoal, Math.min(1, (wk.t / wk.total) * 1.5))
    }
  }
  finishWork(agent, c, kind) {
    if (c.def?.isTrap) return this.finishDisarm(agent, c)
    if (kind === 'barricade') {
      const plan = this.barricadeDoor(c)
      if (!plan) return this.toast('No clear doorway for it now.', 'bad')
      this.placeBarricade(c, plan)
      gainXP(agent.data, 'build', 4)
      view.labels.float(this.scene, new THREE.Vector3(c.x, 2.2, c.z), 'Barricaded', 'good')
      return
    }
    if (kind === 'unbarricade') {
      if (c.barricade) this.takeDownBarricade(c.barricade)
      return
    }
    if (kind === 'search' && c.def?.power) {
      gainXP(agent.data, 'tech', 6)
      return this.powerOn(c)
    }
    const pos = new THREE.Vector3(c.x, (CH[c.kind] || 1.2) + 0.4, c.z)
    if (kind === 'hotwire') {
      if (!c.drive || c.drive.started) return
      c.drive.started = true
      c.label?.el.classList.add('started')
      view.labels.float(this.scene, pos, 'Engine running', 'good')
      this.fx.smoke?.(new THREE.Vector3(c.x, 0.4, c.z), { size: 0.5, life: 2, color: '#5a5654', a: 0.4, vy: 0.5 })
      sfx('truck')
      this.toast(`${agent.data.first} got the car started. It drives home with you when you leave.`, 'good')
      gainXP(agent.data, 'tech', 6)
      return
    }
    if (kind === 'search' && c.storyItem && !c.storyFound) {
      c.storyFound = true
      const msg = foundStoryItem(c.storyItem)
      if (msg) {
        view.labels.float(this.scene, pos.clone().setY(pos.y + 0.8), 'Story item', 'item')
        this.toast(msg, 'good')
        sfx('rare')
      }
      c.label?.el.classList.remove('story')
    }
    if (kind === 'search' && !c.searched && !c.stash) {
      const note = rollNote(this.loc.type, c.kind, this.level)
      if (note) {
        view.labels.float(this.scene, pos.clone().setY(pos.y + 0.6), 'A note', 'item')
        this.toast(`${agent.data.first} found a note: "${NOTES[note].title}". It is in the journal.`, 'good')
      }
    }
    if (kind === 'search' && c.carKeys && !c.searched) {
      c.carKeys.drive.keys = true
      view.labels.float(this.scene, pos.clone().setY(pos.y + 0.6), 'Car keys!', 'item')
      this.toast(`${agent.data.first} found a set of car keys. One of the cars out front should start.`, 'good')
    }
    if (kind === 'search') {
      let found
      if (c.stash) {
        found = c.stash
        c.stash = null
      } else {
        c.searched = true
        c.openGoal = 1
        found = rollLoot(c.def, this.level, agent.st.loot, this.findK() - 1)
        this.countExtra(found)
        found.unshift(...this.prizeIn(c, agent))
        deed(agent.data, 'searched')
        S.stats.searched = (S.stats.searched || 0) + 1
        gainXP(agent.data, 'scavenge', 3 + this.level)
        if (c.smash) sfx('dismantle')
        if (c.locked) sfx('unlock')
      }
      if (!found.length) view.labels.float(this.scene, pos, 'Nothing useful', 'dim')
      const left = this.stow(agent, found, pos)
      if (left.length) {
        c.stash = left
        c.label?.el.classList.add('stash')
        this.toast(`${agent.data.first}'s pack is full. Some loot is still in the ${c.def.name.toLowerCase()}.`)
      } else {
        c.label?.el.classList.remove('stash')
        if (c.searched) c.label?.el.classList.add('done')
      }
      sfx(found.some((f) => f.item && RARITY[ITEMS[f.item].rarity].rank >= 1) ? 'rare' : 'loot')
    } else {
      if (c.def?.power && this.powered) this.powerOff()
      const yieldRes = []
      for (const [k, [a, b]] of Object.entries(c.def.strip)) {
        const n = Math.round(rint(a, b) * (0.8 + agent.st.dismantle * 0.25))
        if (n > 0) yieldRes.push({ r: k, n })
      }
      if (c.kind === 'car' && agent.st.carParts) yieldRes.push({ r: 'parts', n: 2 })
      // whatever was inside spills out too
      if (!c.searched && !c.locked) for (const f of rollLoot(c.def, this.level, agent.st.loot * 0.6, this.findK() - 1)) yieldRes.push(f)
      if (!c.searched) yieldRes.unshift(...this.prizeIn(c, agent))
      if (c.stash) yieldRes.push(...c.stash)
      const left = this.stow(agent, yieldRes, pos)
      this.fx.burst(pos.clone().setY(0.7), '#7a6a52', 18, 3, 0.9, 3, 1.4)
      if (c.kind === 'car') this.fx.sparks(pos.clone().setY(0.6), 14)
      gainXP(agent.data, 'build', 3)
      sfx('dismantle')
      if (left.length) {
        // what doesn't fit lands in a pile on the floor
        const p = { id: this.containers.length, kind: 'crate', def: { ...CONTAINERS.crate, name: 'Pile of salvage', strip: {} }, room: c.room, tiles: [c.tiles[0]], x: c.x, z: c.z, rot: 0, searched: true, gone: false, open: 1, openGoal: 1, seed: 7, stash: left, bucket: c.bucket }
        this.removeContainer(c)
        p.box = this.pickBox(c.x - 0.5, c.z - 0.5, c.x + 0.5, c.z + 0.5, 0.8)
        p.label = view.labels.add(h('div.lootmark.stash'), new THREE.Vector3(c.x, 1.1, c.z), { scene: this.scene, maxDist: 40 })
        this.lv.grid.set(c.tiles[0][0], c.tiles[0][1], 255, 0, p)
        this.containers.push(p)
        this.buckets.get(c.bucket).list.push(p)
        this.buildBucket(c.bucket)
      } else this.removeContainer(c)
    }
    this.updateHaul()
  }
  // Put finds in a survivor's pack; returns what didn't fit.
  stow(agent, found, pos) {
    const left = []
    const cap = agent.st.carry
    let k = 0
    for (const f of found) {
      if (f.item) {
        if (agent.pack.load + ITEM_LOAD > cap) {
          left.push(f)
          continue
        }
        agent.pack.items.push(f.item)
        deed(agent.data, 'loot')
        agent.pack.load += ITEM_LOAD
        const it = ITEMS[f.item]
        if (!this.legend) setTimeout(() => view.labels.float(this.scene, pos.clone().setY(pos.y + k * 0.35), `<b style="color:${RARITY[it.rarity].color}">${it.name}</b>`, 'item'), k * 160)
      } else {
        const w = LOAD[f.r] ?? 1
        const fit = w > 0 ? Math.min(f.n, Math.floor((cap - agent.pack.load) / w + 1e-6)) : f.n
        if (fit < f.n) left.push({ r: f.r, n: f.n - fit })
        if (fit <= 0) continue
        agent.pack.res[f.r] = (agent.pack.res[f.r] || 0) + fit
        deed(agent.data, 'loot', fit)
        agent.pack.load += fit * w
        const n = fit
        const kk = k
        if (!this.legend) setTimeout(() => view.labels.float(this.scene, pos.clone().setY(pos.y + kk * 0.35), `+${n} ${RES[f.r].name}`, 'res res-' + f.r), kk * 160)
      }
      k++
    }
    return left
  }
  onKill(z, from) {
    S.stats.kills++
    this.kills = (this.kills || 0) + 1
    // special infected leave tissue worth studying
    if (!this.drive && (z.def.stalk || z.def.scream || z.def.burst) && chance(0.65)) {
      const a = from?.pack && !from.npc ? from : this.squad.filter((x) => !x.npc && !x.downed).sort((p, q) => p.dist(z) - q.dist(z))[0]
      if (a?.pack) {
        a.pack.res.specimen = (a.pack.res.specimen || 0) + 1
        view.labels.float(this.scene, z.chestPos(1.6), '+1 specimen', 'res')
        this.toast(`${a.data.first} took a tissue sample from the ${z.def.name.toLowerCase()}.`, 'good')
      }
    }
  }
  // A survivor whose infection reaches 100 on a run turns where they stand.
  checkTurning() {
    for (const a of [...this.squad]) {
      if (a.npc || a.dead || !(a.data.infection >= 100)) continue
      const x = a.pos.x
      const z = a.pos.z
      this.toast(`${a.data.first} has turned!`, 'bad')
      this.sound('scream', a.pos, { pitch: 0.9 })
      a.dead = true
      a.remove()
      this.squad = this.squad.filter((o) => o !== a)
      this.selected.delete(a)
      killSurvivor(a.data, `Turned on a supply run at ${this.loc.name}`)
      this.lost = (this.lost || []).concat(a.data.first)
      const zz = new ZombieAgent(this, 'walker', x, z, this.level, this.def.zombieTheme)
      zz.state = 'chase'
      this.zombies.push(zz)
      this.renderSquad()
      if (!this.squad.filter((o) => !o.npc).length) this.end('wiped')
    }
  }
  onDowned(a) {
    this.toast(`${a.data.first} is down! Send someone to help them up.`, 'bad')
  }
  onBledOut(a) {
    a.dead = true
    a.remove()
    this.squad = this.squad.filter((x) => x !== a)
    this.selected.delete(a)
    if (a.npc) return
    killSurvivor(a.data, `Killed on a supply run at ${this.loc.name}`)
    this.lost = (this.lost || []).concat(a.data.first)
    this.renderSquad()
    if (!this.squad.filter((x) => !x.npc).length) this.end('wiped')
  }
  onLabelClick(a) {
    if (a.npc) return
    this.select(a, false)
  }
  dmgBonus() {
    return 1
  }
  toastFn(msg, kind) {
    this.toast(msg, kind)
  }

  // ---------------------------------------------------------------- throwables
  throwItem(agent, item, x, z) {
    const from = agent.chestPos(1.5)
    const to = this.rmap(new THREE.Vector3(x, 0.2 + this.floorY(x, z), z))
    const m = throwableModel(item)
    m.position.copy(from)
    this.scene.add(m)
    const dur = clamp(from.distanceTo(to) / 12, 0.35, 0.9)
    this.flying = (this.flying || []).concat({ m, from, to, t: 0, dur, item, agent, sx: x, sz: z })
    if (agent?.data && !agent.npc) creditThrow(agent.data, item)
    sfx('throw')
    this.utils[item] = Math.max(0, this.utils[item] - 1)
    this.renderUtils()
  }
  updateThrown(dt) {
    for (const f of [...(this.flying || [])]) {
      f.t += dt
      const k = Math.min(1, f.t / f.dur)
      f.m.position.lerpVectors(f.from, f.to, k)
      f.m.position.y += Math.sin(k * Math.PI) * (1.5 + f.from.distanceTo(f.to) * 0.18)
      f.m.rotation.x += dt * 9
      f.m.rotation.z += dt * 5
      if (k >= 1) {
        this.scene.remove(f.m)
        this.flying = this.flying.filter((x) => x !== f)
        if (f.remote) {
          if (f.item === 'pipebomb') view.rig.shake = 1
          continue
        }
        this.detonate(f.item, f.sx ?? f.to.x, f.sz ?? f.to.z, f.agent)
      }
    }
  }
  detonate(item, x, z, agent) {
    const p = new THREE.Vector3(x, 0.3 + this.floorY(x, z), z)
    if (item === 'molotov') {
      this.sound('glass', p)
      this.sound('fire', p)
      this.addFire(x, 0.2, z, 2.6, 9, agent)
      this.noise(x, z, 9)
    } else if (item === 'pipebomb') {
      this.sound('boom', p, { loud: 1.3 })
      this.fx.explosion(p, 3.2)
      view.rig.shake = 1
      for (const zz of this.zombies) {
        if (zz.dead) continue
        const d = Math.hypot(zz.pos.x - x, zz.pos.z - z)
        if (d < 4.5) zz.hurt(160 * (1 - d / 5), agent, { knock: true })
      }
      // a blast inside a building brings plaster down on the floors around it
      if (this.F && this.levelOf(x) + 1 < this.lv.levels) this.noise(x + this.lv.off[this.levelOf(x) + 1] - this.lv.off[this.levelOf(x)], z, 14)
      for (const a of this.squad) {
        const d = Math.hypot(a.pos.x - x, a.pos.z - z)
        if (d < 3) a.hurt(40 * (1 - d / 3.2), null)
      }
      this.noise(x, z, 30)
    } else if (item === 'noisemaker') {
      const lure = { x, z, until: this.time + 15, mesh: throwableModel('noisemaker'), beepT: 0 }
      lure.mesh.position.set(x, 0.05 + this.floorY(x, z), z)
      ;(this.levelRoot[this.levelOf(x)] || this.scene).add(lure.mesh)
      this.lures.push(lure)
      for (const zz of this.zombies) {
        if (zz.dead || zz.state === 'chase') continue
        if (Math.hypot(zz.pos.x - x, zz.pos.z - z) < 20) {
          zz.state = 'lured'
          zz.lured = lure
          zz.path = null
        }
      }
    }
  }
  addFire(x, y, z, r, life, agent = null) {
    const grp = new THREE.Group()
    grp.position.set(x, y, z)
    const root = this.levelRoot[this.levelOf(x)] || this.scene
    const n = Math.max(3, Math.round(r * 2.4))
    for (let k = 0; k < n; k++) {
      const fl = makeFlame(0.9 + Math.random() * 0.6, 1.4 + Math.random() * 1.2, 2.8)
      const a = Math.random() * TAU
      const rr = Math.sqrt(Math.random()) * r * 0.8
      fl.position.set(Math.cos(a) * rr, 0, Math.sin(a) * rr)
      grp.add(fl)
    }
    root.add(grp)
    // the oldest fire gives up its light when the pool runs out
    let light = this.fireLights.find((l) => !this.fires.some((f) => f.light === l))
    if (!light) {
      const old = this.fires.find((f) => f.light)
      light = old.light
      old.light = null
    }
    light.distance = r * 6
    light.position.copy(this.rmap(new THREE.Vector3(x, y + 1.2, z)))
    this.fires.push({ x, y, z, r, life, t: 0, grp, light, agent })
  }
  updateFires(dt) {
    for (const f of [...this.fires]) {
      f.t += dt
      const fade = f.life > 1e8 ? 1 : clamp((f.life - f.t) / 1.5, 0, 1)
      if (f.light) f.light.intensity = 30 * f.r * fade * (0.8 + Math.sin(this.time * 11 + f.x) * 0.1 + Math.sin(this.time * 7 + f.z) * 0.1)
      f.grp.scale.setScalar(Math.max(0.01, fade))
      if (Math.random() < dt * 6 * f.r) this.fx.smoke(new THREE.Vector3(f.x + (Math.random() - 0.5) * f.r, f.y + 1.5, f.z + (Math.random() - 0.5) * f.r), { size: 1 + f.r * 0.3, life: 3, color: '#2a2624', a: 0.4, vy: 1.6 })
      if (Math.random() < dt * 10) this.fx.ember(new THREE.Vector3(f.x + (Math.random() - 0.5) * f.r, f.y + 0.6, f.z + (Math.random() - 0.5) * f.r), 0.6)
      if (f.life < 1e8 && !this.remote) {
        for (const z of this.zombies) if (!z.dead && Math.hypot(z.pos.x - f.x, z.pos.z - f.z) < f.r) z.ignite(5)
        for (const a of this.squad) if (!a.downed && !a.st.fireproof && Math.hypot(a.pos.x - f.x, a.pos.z - f.z) < f.r * 0.8) a.hurt(dt * 18, null)
      }
      if (f.t >= f.life) {
        f.grp.parent?.remove(f.grp)
        if (f.light) {
          f.light.intensity = 0
          f.light.position.set(0, -50, 0)
        }
        this.fires = this.fires.filter((x) => x !== f)
      }
    }
    for (const L of [...this.lures]) {
      L.beepT -= 0
      if (Math.floor(this.time * 2) !== L.lastBeep) {
        L.lastBeep = Math.floor(this.time * 2)
        if (this.nearCamera(L)) sfx('beep', 300)
        this.fx.ring(new THREE.Vector3(L.x, 0.1, L.z), '#58d0ff', 1.6)
      }
      if (this.time >= L.until) {
        L.mesh.parent?.remove(L.mesh)
        this.lures = this.lures.filter((x) => x !== L)
      }
    }
  }

  // ---------------------------------------------------------------- input
  select(a, add = false) {
    if (!add) {
      for (const s of this.selected) s.select(false)
      this.selected.clear()
    }
    if (a && !a.downed && !a.npc && this.canOrder(a)) {
      if (add && this.selected.has(a)) {
        a.select(false)
        this.selected.delete(a)
      } else {
        a.select(true)
        this.selected.add(a)
      }
    }
    this.renderSquad()
  }
  selectAll() {
    this.select(null)
    for (const a of this.squad) if (!a.downed && !a.npc && this.canOrder(a)) this.select(a, true)
  }
  agentAt(x, y, list) {
    const ray = screenRay(x, y)
    let best = null
    let bd = 1e9
    const box = new THREE.Box3()
    const hit = new THREE.Vector3()
    for (const a of list) {
      if (a.dead || (this.F && !a.root.visible)) continue
      const r = a.def?.crawl ? 0.6 : 0.45
      const p = a.rpos
      box.min.set(p.x - r, p.y - 0.05, p.z - r)
      box.max.set(p.x + r, p.y + (a.def?.crawl ? 0.8 : 1.9), p.z + r)
      if (ray.ray.intersectBox(box, hit)) {
        const d = hit.distanceTo(ray.ray.origin)
        if (d < bd) {
          bd = d
          best = a
        }
      }
    }
    return best ? { a: best, d: bd } : null
  }
  containerAt(x, y) {
    const ray = screenRay(x, y)
    let best = null
    let bd = 1e9
    const hit = new THREE.Vector3()
    for (const c of this.containers) {
      if (c.gone || !this.onView(c.x, c.z)) continue
      if (ray.ray.intersectBox(c.box, hit)) {
        const d = hit.distanceTo(ray.ray.origin)
        if (d < bd) {
          bd = d
          best = c
        }
      }
    }
    return best ? { c: best, d: bd } : null
  }
  hitTest(x, y) {
    return feel(x, y, (a, b) => this.hitExact(a, b))
  }
  hitExact(x, y) {
    const s = this.agentAt(x, y, this.squad)
    const z = this.agentAt(x, y, this.zombies.filter((z) => !z.dead))
    const c = this.containerAt(x, y)
    const t = this.trapAt(x, y)
    const dr = this.doorList?.length ? this.doorAtScreen(screenRay(x, y).ray) : null
    const opts = [s && { type: 'survivor', a: s.a, d: s.d - 0.6 }, z && !z.a.fogHidden && { type: 'zombie', z: z.a, d: z.d - 0.4 }, c && { type: 'container', c: c.c, d: c.d }, t && { type: 'trap', c: t.t, d: t.d - 0.5 }, dr && { type: 'door', D: dr.D, d: dr.d + 0.3 }].filter(Boolean)
    opts.sort((a, b) => a.d - b.d)
    return opts[0] || null
  }
  onPress(x, y, e) {
    // left drag on open ground draws a selection box; a finger moves the view
    if (isFinger(e)) return false
    if (e.button !== 0 || this.throwing) return false
    const hit = this.hitTest(x, y)
    if (hit) return false
    this.boxSel = { x0: x, y0: y, x1: x, y1: y }
    return true
  }
  onDragMove(x, y) {
    if (!this.boxSel) return
    this.boxSel.x1 = x
    this.boxSel.y1 = y
    const B = this.boxSel
    this.boxEl.hidden = false
    Object.assign(this.boxEl.style, { left: Math.min(B.x0, B.x1) + 'px', top: Math.min(B.y0, B.y1) + 'px', width: Math.abs(B.x1 - B.x0) + 'px', height: Math.abs(B.y1 - B.y0) + 'px' })
  }
  onRelease(x, y, moved) {
    const B = this.boxSel
    this.boxSel = null
    this.boxEl.hidden = true
    if (!B || !moved) return
    const x0 = Math.min(B.x0, B.x1)
    const x1 = Math.max(B.x0, B.x1)
    const y0 = Math.min(B.y0, B.y1)
    const y1 = Math.max(B.y0, B.y1)
    const add = false
    this.select(null)
    for (const a of this.squad) {
      if (a.downed || a.npc || (this.F && !this.onView(a.pos.x, a.pos.z))) continue
      const p = new THREE.Vector3(a.rpos.x, a.rpos.y + 1, a.rpos.z).project(view.camera)
      const sx = (p.x * 0.5 + 0.5) * window.innerWidth
      const sy = (-p.y * 0.5 + 0.5) * window.innerHeight
      if (sx >= x0 && sx <= x1 && sy >= y0 && sy <= y1) this.select(a, true)
    }
    void add
  }
  // A finger held on something: one of the squad joins or leaves the
  // selection, anything else says what it is.
  onHold(x, y) {
    if (this.over || this.throwing) return false
    const hit = this.hitTest(x, y)
    if (!hit) return false
    if (hit.type === 'survivor') {
      if (hit.a.downed) return false
      this.select(hit.a, true)
      sfx('select')
      return true
    }
    this.onHover(x, y)
    clearTimeout(this.tipT)
    this.tipT = setTimeout(() => {
      this.tip.hidden = true
      this.hoverC = null
    }, 2600)
    return hit.type !== 'zombie'
  }
  onTap(x, y, e) {
    this.quiet = true
    try {
      return this.tapInner(x, y, e)
    } finally {
      this.quiet = false
    }
  }
  tapInner(x, y, e) {
    this.closeMenu()
    if (this.over) return
    if (this.throwing) {
      if (e.button === 2) return this.cancelThrow()
      const p = this.pickGround(x, y)
      if (p) this.doThrow(p.x, p.z)
      return
    }
    const hit = this.hitTest(x, y)
    // a finger has one button: with somebody chosen, a tap on the ground or on
    // the dead is an order; things to search open their menu
    const thing = hit && ['container', 'trap', 'door', 'survivor'].includes(hit.type)
    if (e.touch && !thing && !this.selected.size) {
      if (this.squad.some((a) => !a.downed && !a.npc && this.canOrder(a))) this.toast('Choose who goes first: tap a survivor, or All.')
      return
    }
    const command = e.button === 2 || (e.touch && !thing)
    if (hit?.type === 'survivor') {
      const a = hit.a
      if (a.downed) {
        const helper = this.pickHelper(a.pos)
        if (helper) {
          helper.command({ type: 'revive', a })
          sfx('move')
        }
        return
      }
      if (!command) {
        this.select(a, e.shift || e.ctrl)
        sfx('select')
        return
      }
    }
    if (hit?.type === 'zombie' && command) {
      const who = [...this.selected]
      for (const a of who) a.command({ type: 'attack', z: hit.z })
      if (who.length) sfx('move')
      if (e.touch) buzz()
      return
    }
    if (hit?.type === 'trap') {
      const helper = this.pickHelper(hit.c)
      if (command && helper) {
        helper.command({ type: 'dismantle', c: hit.c })
        sfx('move')
        return
      }
      return this.openMenu(hit.c, x, y)
    }
    if (hit?.type === 'container') {
      if (command && this.selected.size) return this.defaultAction(hit.c)
      return this.openMenu(hit.c, x, y)
    }
    if (hit?.type === 'door') {
      // someone goes and shuts it (or opens it)
      const helper = this.pickHelper({ x: hit.D.x, z: hit.D.z })
      if (!helper) return this.toast(byHand('Select a survivor first: click them, their card, or drag a box.', 'Choose who goes first: tap a survivor, or All.'))
      if (helper.command({ type: 'door', D: hit.D }) !== false) sfx('move')
      return
    }
    if (!command) {
      if (!e.shift) this.select(null)
      return
    }
    let p = this.pickGround(x, y)
    if (!p) return
    const who = [...this.selected].filter((a) => !a.downed)
    if (!who.length) return this.toast(byHand('Select a survivor first: click them, their card, or drag a box.', 'Choose who goes first: tap a survivor, or All.'))
    // a click on the stairs takes them up (or down) a floor
    const up = this.stairTarget(p.x, p.z)
    if (up) p = up
    this.fx.ring(new THREE.Vector3(p.x, 0.05, p.z))
    sfx('move')
    const used = new Set()
    const g = this.lv.grid
    who.forEach((a, k) => {
      const [ti, tj] = this.tile(p.x, p.z)
      const n = g.nearestOpen(ti + (k ? rint(-1, 1) : 0), tj + (k ? rint(-1, 1) : 0), 5, (i, j) => !used.has(i + ',' + j) && !g.owner[g.i(i, j)])
      if (!n) return
      used.add(n.x + ',' + n.z)
      const c = this.center(n.x, n.z)
      a.command({ type: 'move', x: k ? c.x : p.x, z: k ? c.z : p.z })
    })
  }
  defaultAction(c) {
    const helper = this.pickHelper(c)
    if (!helper) return
    if (c.def?.power) {
      if (!this.powered) helper.command({ type: 'search', c })
      return sfx('move')
    }
    if (c.stash || (!c.searched && (!c.locked || helper.st.picklock))) {
      c.smash = false
      helper.command({ type: 'search', c })
    } else if (!c.searched && c.locked) {
      c.smash = true
      helper.command({ type: 'search', c })
    } else helper.command({ type: 'dismantle', c })
    sfx('move')
  }
  onHover(x, y) {
    if (this.throwing) {
      const p = this.pickGround(x, y)
      if (p) this.aimRing.position.set(p.rx, p.ry + 0.25, p.rz)
      return
    }
    const hit = this.hitTest(x, y)
    view.canvas.style.cursor = hit ? 'pointer' : ''
    // an open menu says it all: no name tag over it
    if (this.menuOpen) {
      this.hoverC = null
      this.tip.hidden = true
      return
    }
    const c = hit?.type === 'container' || hit?.type === 'trap' ? hit.c : hit?.type === 'door' ? hit.D : null
    if (c !== this.hoverC) {
      this.hoverC = c
      this.tip.hidden = !c
      if (hit?.type === 'door') this.tip.innerHTML = `<b>${c.ext ? 'Outside door' : 'Door'}</b><span>${c.shut ? `Shut: it stops the dead, and their eyes, until they break it (${Math.round((c.hp / c.max) * 100)}%)` : 'Open'}</span><small>Click: ${c.shut ? 'open it' : 'shut it'}</small>`
      else if (c?.def?.isTrap) this.tip.innerHTML = `<b>${c.def.name}</b><span>${c.trap.desc}</span><small>${byHand('Right-click: disarm for parts', 'Tap: disarm for parts')}</small>`
      else if (c?.drive) this.tip.innerHTML = c.drive.started ? `<b>Your car</b><span>Engine running: it drives home with you.</span>` : `<b>${c.def.name}</b><span>This one might still run. ${c.drive.keys ? 'You have its keys.' : 'Find the keys inside, or hotwire it.'}</span><small>Click for options</small>`
      else if (c?.def?.power) this.tip.innerHTML = this.powered ? `<b>${c.def.name}</b><span>Running. The lights are on and the lift works.</span>` : `<b>${c.def.name}</b><span>Start it for the lights and the lift. Everything nearby will hear it.</span><small>${byHand('Right-click: start it', 'Tap to start it')}</small>`
      else if (c) this.tip.innerHTML = `<b>${c.def.name}</b><span>${c.stash ? 'Loot left inside' : c.searched ? 'Searched · can be broken down' : c.locked ? 'Locked' : 'Not searched'}</span><small>${byHand('Right-click', 'Tap')}: ${c.stash || !c.searched ? 'search' : 'break down'}</small>`
    }
    if (c) {
      // beside the pointer, flipped back on screen near the right and bottom edges
      const w = this.tip.offsetWidth
      const hh = this.tip.offsetHeight
      const tx = x + 16 + w > window.innerWidth - 8 ? x - w - 12 : x + 16
      const ty = y + 14 + hh > window.innerHeight - 8 ? y - hh - 12 : y + 14
      this.tip.style.transform = `translate(${Math.max(6, tx)}px, ${Math.max(6, ty)}px)`
    }
  }
  onKey(e) {
    if (e._handled || this.over || this.drive) return
    const k = e.key.toLowerCase()
    if (k === 'u' && this.legendEl && !e.ctrlKey) return this.legendTake()
    if (k === ' ') {
      e.preventDefault()
      if (this.coop) return this.toast('No pausing on a run with friends.')
      this.paused = !this.paused
      this.renderPause()
      return
    }
    if (k === 'escape') {
      if (this.throwing) return this.cancelThrow()
      if (this.menuOpen) return this.closeMenu()
      this.select(null)
      return
    }
    const n = parseInt(e.key, 10)
    const team = this.squad.filter((a) => !a.npc && this.canOrder(a))
    if (n >= 1 && n <= team.length) {
      const a = team[n - 1]
      const now = performance.now()
      if (this.lastKey === n && now - this.lastKeyT < 350) this.focusOn(a)
      this.lastKey = n
      this.lastKeyT = now
      this.select(a, e.shiftKey)
      return
    }
    if (k === 'a' && (e.ctrlKey || e.metaKey)) {
      e.preventDefault()
      return this.selectAll()
    }
    if (k === 'tab') {
      e.preventDefault()
      return this.selectAll()
    }
    const U = { z: 'molotov', x: 'pipebomb', c: 'noisemaker', v: 'medkit' }
    if (U[k]) return this.useUtil(U[k])
    if (k === 'enter') return this.tryExtract()
    if (k === 'b') return this.fallBack()
    if (k === 'n') return this.oneMore()
    if (k === 'f' && this.selected.size) this.focusOn([...this.selected][0])
    // floors: look up and down a tall building
    if (this.F && (k === 'pageup' || k === ']')) {
      e.preventDefault?.()
      this.manualView = true
      return this.setView(this.view + 1)
    }
    if (this.F && (k === 'pagedown' || k === '[')) {
      e.preventDefault?.()
      this.manualView = true
      return this.setView(this.view - 1)
    }
  }
  // Survivor to send for a job: a selected one, else the nearest free one.
  pickHelper(target, need = null) {
    const p = target.pos || target
    let pool = [...this.selected].filter((a) => !a.downed && a !== target && (!need || need(a)))
    if (!pool.length) pool = this.squad.filter((a) => !a.downed && !a.npc && a !== target && this.canOrder(a) && (!need || need(a)))
    pool.sort((a, b) => Math.hypot(a.pos.x - p.x, a.pos.z - p.z) - Math.hypot(b.pos.x - p.x, b.pos.z - p.z))
    return pool[0] || null
  }
  useUtil(kind) {
    if (this.utils[kind] <= 0) {
      sfx('error')
      return this.toast(`No ${RES[kind].name.toLowerCase()} left`)
    }
    if (kind === 'medkit') {
      const a = [...this.selected].find((x) => x.hp < x.maxHp) || this.squad.filter((x) => !x.downed && !x.npc && this.canOrder(x)).sort((p, q) => p.hp / p.maxHp - q.hp / q.maxHp)[0]
      if (this.remote) {
        if (!a || a.hp >= a.maxHp) return this.toast('Nobody needs patching up')
        a.command({ type: 'medkit' })
        return sfx('click')
      }
      if (!a || a.hp >= a.maxHp) return this.toast('Nobody needs patching up')
      this.utils.medkit--
      a.hp = Math.min(a.maxHp, a.hp + a.maxHp * (researchDone('fieldmed') ? 0.75 : 0.5))
      view.labels.float(this.scene, a.chestPos(2), 'First aid kit', 'good')
      sfx('levelup')
      return this.renderUtils()
    }
    if (this.throwing?.kind === kind) return this.cancelThrow()
    const who = this.pickHelper(view.rig.target)
    if (!who) return
    this.throwing = { kind }
    this.aimRing.visible = true
    this.aimRing.scale.setScalar(kind === 'pipebomb' ? 4.5 : kind === 'molotov' ? 2.6 : 3)
    document.body.classList.add('aiming')
    this.toast(`Click where to throw the ${RES[kind].name.toLowerCase()}. ${byHand('Right-click cancels.', 'Tap its button again to cancel.')}`)
  }
  doThrow(x, z) {
    const kind = this.throwing.kind
    const who = this.pickHelper({ x, z })
    this.cancelThrow()
    if (!who) return
    const d = Math.hypot(who.pos.x - x, who.pos.z - z)
    if (this.remote) return who.command({ type: 'throw', item: kind, x, z })
    if (d > 16) {
      // walk closer first, then throw
      const dir = Math.atan2(x - who.pos.x, z - who.pos.z)
      who.command({ type: 'move', x: x - Math.sin(dir) * 12, z: z - Math.cos(dir) * 12 })
      who.pendingThrow = { item: kind, x, z }
      return
    }
    who.command({ type: 'throw', item: kind, x, z })
  }
  cancelThrow() {
    this.throwing = null
    this.aimRing.visible = false
    document.body.classList.remove('aiming')
  }
  openMenu(c, x, y) {
    const menu = this.menu
    menu.innerHTML = ''
    // the hover name tag steps aside for the menu
    this.hoverC = null
    this.tip.hidden = true
    const helper = this.pickHelper(c)
    const who = helper ? helper.data.first : 'nobody'
    const btn = (label, sub, fn, disabled = false, cls = '') => h('button.cm-btn' + cls, { disabled, onclick: (e) => (e.stopPropagation(), fn(), this.closeMenu()) }, h('span', label), h('small', sub))
    if (c.def?.isTrap) {
      const t = helper ? this.disarmTime(helper, c) : c.trap.disarm
      const gets = Object.entries(c.trap.yield).map(([k, n]) => `${n} ${RES[k].name.toLowerCase()}`).join(', ')
      menu.append(h('div.cm-title', h('b', c.def.name), h('span', c.trap.desc)))
      menu.append(btn('Disarm', `${who} · ${t.toFixed(1)}s · ${gets}`, () => helper.command({ type: 'dismantle', c }), !helper))
      menu.hidden = false
      this.menuOpen = true
      const r = menu.getBoundingClientRect()
      menu.style.transform = `translate(${Math.max(10, Math.min(x + 10, window.innerWidth - r.width - 10))}px, ${Math.max(10, Math.min(y + 10, window.innerHeight - r.height - 10))}px)`
      sfx('click')
      return
    }
    if (c.def?.power) {
      menu.append(h('div.cm-title', h('b', c.def.name), h('span', this.powered ? 'Running: the lights are on and the lift works' : 'There is still a little diesel in the tank')))
      if (!this.powered) {
        const t = helper ? this.workTime(helper, c, 'search') : 6
        menu.append(btn('Start it', `${who} · ${(t || 6).toFixed(0)}s · very loud · lights and the lift`, () => helper.command({ type: 'search', c }), !helper, '.loud'))
      }
      const strip = Object.keys(c.def.strip || {}).map((k) => RES[k].name.toLowerCase()).join(', ')
      menu.append(btn('Break it down', `${who} · loud · ${strip}${this.powered ? ' · the power goes off' : ''}`, () => helper.command({ type: 'dismantle', c }), !helper, '.loud'))
      menu.hidden = false
      this.menuOpen = true
      const r = menu.getBoundingClientRect()
      menu.style.transform = `translate(${Math.max(10, Math.min(x + 10, window.innerWidth - r.width - 10))}px, ${Math.max(10, Math.min(y + 10, window.innerHeight - r.height - 10))}px)`
      sfx('click')
      return
    }
    if (c.barricade) {
      const B = c.barricade
      menu.append(h('div.cm-title', h('b', `${c.def.name} · barricade`), h('span', `Holding at ${Math.max(0, Math.round((B.hp / B.max) * 100))}%${B.region ? ' · the room behind it is shut' : ' · the room has another way in'}`)))
      const t = 2.2
      menu.append(btn('Take it down', `${who} · ${t.toFixed(1)}s · slides it back`, () => helper.command({ type: 'unbarricade', c }), !helper))
      menu.hidden = false
      this.menuOpen = true
      const r = menu.getBoundingClientRect()
      menu.style.transform = `translate(${Math.max(10, Math.min(x + 10, window.innerWidth - r.width - 10))}px, ${Math.max(10, Math.min(y + 10, window.innerHeight - r.height - 10))}px)`
      sfx('click')
      return
    }
    menu.append(h('div.cm-title', h('b', c.drive?.started ? 'Your car' : c.def.name), h('span', c.drive?.started ? 'Engine running' : c.drive ? 'This one might still run' : c.stash ? 'Loot left inside' : c.searched ? 'Already searched' : c.locked ? 'Locked' : `Level ${this.level} location`)))
    if (c.drive && !c.drive.started) {
      if (c.drive.keys) menu.append(btn('Start it', `${who} · keys · 2s`, () => helper.command({ type: 'hotwire', c }), !helper))
      else {
        const wirer = this.pickHelper(c, canHotwire)
        menu.append(btn('Hotwire it', wirer ? `${wirer.data.first} · ${this.workTime(wirer, c, 'hotwire').toFixed(0)}s · noisy` : 'Needs a mechanic, ex-con or engineer (or a toolkit and some know-how)', () => wirer.command({ type: 'hotwire', c }), !wirer))
        menu.append(h('div.cm-note', 'Or search the house for its keys.'))
      }
    }
    if (c.stash) menu.append(btn('Take the rest', `${who} · ${c.stash.length} lot${c.stash.length === 1 ? '' : 's'}`, () => helper.command({ type: 'search', c }), !helper))
    else if (!c.searched) {
      if (c.needsKey) {
        const have = S.story?.keys?.[c.needsKey]
        menu.append(btn(have ? 'Open it with the keycard' : 'Locked tight', have ? `${who} · 2.5s · quiet` : 'Needs Colonel Hart\'s keycard. No amount of noise will open it.', () => helper.command({ type: 'search', c }), !have || !helper))
      } else if (c.locked) {
        const picker = this.pickHelper(c, (a) => a.st.picklock)
        menu.append(btn('Pick the lock', picker ? `${picker.data.first} · quiet` : 'Needs lockpicks or an Ex-Con', () => ((c.smash = false), picker.command({ type: 'search', c })), !picker))
        menu.append(btn('Smash it open', helper ? `${who} · very loud` : '', () => ((c.smash = true), helper.command({ type: 'search', c })), !helper, '.loud'))
      } else {
        const t = helper ? this.workTime(helper, c, 'search') : c.def.time
        menu.append(btn('Search', `${who} · ${t.toFixed(1)}s · quiet`, () => ((c.smash = false), helper.command({ type: 'search', c })), !helper))
      }
    }
    // push it across the nearest doorway to shut the room
    const plan = this.barricadeDoor(c)
    if (plan) {
      const bt = helper ? this.workTime(helper, c, 'barricade') : 4
      const shuts = this.regionBehind(plan.inside, plan.door)
      menu.append(btn('Barricade the door', `${who} · ${bt.toFixed(1)}s · ${shuts ? 'shuts the room for a few minutes' : 'the room has another way in: block that too'}`, () => helper.command({ type: 'barricade', c }), !helper))
    }
    const strip = Object.keys(c.def.strip || {}).map((k) => RES[k].name.toLowerCase()).join(', ')
    if (strip && !c.drive?.started && !c.needsKey && !(c.storyItem && !c.storyFound)) {
      const dt = helper ? this.workTime(helper, c, 'dismantle') : c.def.time * 2
      menu.append(btn('Break it down', `${who} · ${dt.toFixed(1)}s · loud · ${strip}`, () => helper.command({ type: 'dismantle', c }), !helper, '.loud'))
    }
    menu.hidden = false
    this.menuOpen = true
    const r = menu.getBoundingClientRect()
    menu.style.transform = `translate(${Math.max(10, Math.min(x + 10, window.innerWidth - r.width - 10))}px, ${Math.max(10, Math.min(y + 10, window.innerHeight - r.height - 10))}px)`
    sfx('click')
  }
  closeMenu() {
    if (this.menu) this.menu.hidden = true
    this.menuOpen = false
  }
  // The ground under the cursor, in sim space ({x, z}) and where it is drawn
  // ({rx, ry, rz}): the floor in view inside a tall building, else the street.
  pickGround(sx, sy) {
    if (this.F && this.view) {
      const y = this.view * this.lv.FH + 0.07
      const p = groundAt(sx, sy, y)
      if (p && this.inFoot(p.x, p.z, -0.2)) {
        const q = this.toSim(p.x, p.z, this.view)
        return { x: q.x, z: q.z, rx: p.x, ry: y, rz: p.z }
      }
    }
    const p = groundAt(sx, sy)
    return p ? { x: p.x, z: p.z, rx: p.x, ry: 0, rz: p.z } : null
  }
  // A click on a flight of stairs means "go up" (or on the opening, "go down")
  stairTarget(x, z) {
    if (!this.F) return null
    const g = this.lv.grid
    const [i, j] = this.tile(x, z)
    const own = g.owner[g.i(i, j)]
    if (own !== 'stairs' && own !== 'stairhole') return null
    const k = this.levelOf(x)
    if (own === 'stairs') return this.zoneAt(0, this.laneUp(k), k + 1)
    return this.zoneAt(4, this.laneHole(k), k - 1)
  }
  focusOn(a) {
    if (!a) return
    if (this.F && !a.climb) {
      this.manualView = false
      this.setView(this.levelOf(a.pos.x))
    }
    view.rig.focus(a.rpos.x, a.rpos.z)
  }
  // which way someone faces on a flight: up it or down it
  stairHeading(c) {
    const a = this.mapXZ(c.from.x, c.from.z)
    const b = this.mapXZ(c.to.x, c.to.z)
    return Math.atan2(b.x - a.x, b.z - a.z)
  }
  onLift(a, wp) {
    if (this.nearCamera(a.rpos)) sfx('beep', 300)
    // the car hums and clanks: anyone near either end hears it
    this.noise(wp.from.x, wp.from.z, 6)
    this.noise(wp.x, wp.z, 6)
  }
  onClimbed(a) {
    // the floor in view follows whoever you are watching
    if (!this.F || this.manualView) return
    if (a.selected && [...this.selected][0] === a) this.setView(this.levelOf(a.pos.x))
  }
  // Floors: a small bar to look up and down the building.
  buildFloorBar() {
    if (!this.F) return
    this.floorEl = h('div.floorbar')
    this.root.append(this.floorEl)
    this.renderFloorBar()
  }
  renderFloorBar() {
    const el = this.floorEl
    if (!el) return
    const n = this.lv.levels
    const who = new Map()
    for (const a of this.squad) {
      if (a.dead || a.npc) continue
      const k = this.levelOf(a.pos.x)
      who.set(k, (who.get(k) || 0) + 1)
    }
    const key = this.view + '|' + [...who].join(';')
    if (key === this.floorKey) return
    this.floorKey = key
    el.innerHTML = ''
    el.append(h('div.fb-head', h('small', 'Floors'), h('kbd', '[ ]')))
    for (let k = n - 1; k >= 0; k--) {
      const c = who.get(k) || 0
      el.append(
        h(
          'button.fb-btn' + (k === this.view ? '.on' : ''),
          {
            onclick: () => {
              this.manualView = true
              this.setView(k)
              sfx('click')
            },
            'data-tip': this.floorName(k),
          },
          h('b', this.lv.roof && k === n - 1 ? 'R' : k === 0 ? 'G' : String(k + 1)),
          c ? h('span.fb-n', c) : null,
        ),
      )
    }
  }

  // ---------------------------------------------------------------- loop
  // The keys that matter right now, in one line at the bottom.
  updateHint() {
    const el = this.hintEl
    if (!el) return
    const hide = !!this.game.fp?.active || this.over || !!this.remote
    el.hidden = hide
    if (hide) return
    const sel = [...this.selected]
    const late = this.stage >= HUNTED || this.homing
    let keys
    if (screenIs.touch) {
      if (late) keys = [['', this.depart ? 'Hold the circle until the engine starts' : 'Get out brings everyone back to the van']]
      else if (!sel.length) keys = [['', 'Tap a survivor, or All']]
      else if (sel.some((a) => (a.pack?.load || 0) > 0)) keys = [['', 'Tap to move, attack or search · finds go in the van']]
      else keys = [['', 'Tap to move, attack or search']]
    } else if (late) keys = this.depart ? [['', 'Hold the circle until the engine starts']] : [['B', 'everyone back to the van'], ['N', 'one more room']]
    else if (!sel.length) keys = [['Click', 'select a survivor'], ['Drag', 'select several'], ['Tab', 'everyone']]
    else if (sel.some((a) => (a.pack?.load || 0) > 0)) keys = [['Right-click', 'move, attack or search'], ['', 'carry finds back to the van']]
    else keys = [['Right-click', 'move, attack or search'], ['Space', 'pause']]
    const sig = keys.map((k) => k.join(':')).join('|')
    if (sig === this.hintSig) return
    this.hintSig = sig
    el.innerHTML = ''
    for (const [k, t] of keys) el.append(h('span', k ? h('kbd', k) : null, t))
  }
  update(dt) {
    WEATHER.uSnow.value = season().heat ? 0.6 : 0
    if (!this.snowHole) {
      // the buildings' footprint stays free of snow indoors
      let x0 = Infinity, z0 = Infinity, x1 = -Infinity, z1 = -Infinity
      for (const B of this.lv.buildings || []) {
        const a = this.center(B.i0, B.j0)
        const b = this.center(B.i1, B.j1)
        x0 = Math.min(x0, a.x - 0.5, b.x - 0.5)
        z0 = Math.min(z0, a.z - 0.5, b.z - 0.5)
        x1 = Math.max(x1, a.x + 0.5, b.x + 0.5)
        z1 = Math.max(z1, a.z + 0.5, b.z + 0.5)
      }
      this.snowHole = isFinite(x0) ? [x0, z0, x1, z1] : [0, 0, 0, 0]
    }
    WEATHER.uSnowHole.value.set(...this.snowHole)
    WEATHER.uAutumn.value = leafTurn()
    if (this.over) return
    this.hintT = (this.hintT ?? 0) - dt
    if (this.hintT <= 0) {
      this.hintT = 0.3
      this.updateHint()
    }
    const hr = hour()
    const night = nightFactor(hr)
    const a = this.atmo.update(hr, view.rig.target, view.rig.dist, dt)
    this.game.pipe.exposure = a.exposure
    this.game.pipe.grade(this.scene, { saturation: a.saturation * 1.12 })
    setNightGlow(night)
    this.fx?.setLight?.(1 - night * 0.8)
    tickFlames(performance.now() / 1000)
    wind.time.value = performance.now() / 1000
    // the cutaway follows the camera around
    const cam = view.camera.position
    const B = this.lv.bld
    if (B) this.cutU.dir.value.set(cam.x - B.cx, cam.z - B.cz).normalize()
    if (this.remote) {
      this.coopJoinerTick(dt)
      this.riskJoinerTick(dt)
      this.updateBarricades(dt, true)
      this.updateDoors(dt)
    } else if (!this.paused) {
      this.elapsed += dt
      this.time += dt
      for (const s of this.squad) {
        if (s.pendingThrow && !s.path && s.order?.type !== 'move') {
          const t = s.pendingThrow
          s.pendingThrow = null
          s.command({ type: 'throw', item: t.item, x: t.x, z: t.z })
        }
        if (!s.downed) s.pos.y = this.floorY(s.pos.x, s.pos.z)
        if (s.fp) s.fpUpdate(dt)
        else s.update(dt)
      }
      if (this.fpOn) this.fpTickWork(dt)
      for (const z of this.zombies) {
        if (!z.dead) z.pos.y = this.floorY(z.pos.x, z.pos.z)
        z.update(dt)
      }
      const all = [...this.squad, ...this.zombies.filter((z) => !z.dead)]
      for (const x of all) x.separate(dt, all)
      this.updateBarricades(dt)
      this.updateDoors(dt)
      this.zombies = this.zombies.filter((z) => {
        if (z.dead && z.deadT > (z.def.boss ? 9 : 6)) {
          z.remove()
          return false
        }
        return true
      })
      this.updateThrown(dt)
      this.updateFires(dt)
      this.updateTraps(dt)
      this.updateClouds(dt)
      this.checkTurning()
      this.updateNpc()
      this.unloadAtVan()
      for (const c of this.containers) {
        if (c.open < c.openGoal) {
          c.open = Math.min(c.openGoal, c.open + dt * 2.2)
          this.applyOpen(c)
        }
      }
      // how bad the street has got, who comes, and getting away from it
      this.riskTick(dt)
      if (this.over) return
      const team = this.squad.filter((x) => !x.npc)
      if (team.length && team.every((x) => x.downed)) this.end('wiped')
      if (this.coop) this.coopLeaderTick(dt)
    } else for (const s of this.squad) s.sync()
    if (this.F) this.updateFloors(dt)
    if (this.tracks && !this.paused) this.updateTracks(dt)
    // (the world slows for it; the moment itself does not)
    if (this.legend || this.legendEl) this.legendTick(this.game.slowmo > 0 ? dt / 0.3 : dt)
    this.updateLights(night)
    this.updateVision(this.paused ? 0 : dt)
    this.fx.setViewport(window.innerHeight, view.camera.fov)
    this.fx.update(this.paused ? 0 : dt)
    this.evacRing.material.opacity = 0.45 + Math.sin(performance.now() / 330) * 0.25
    this.updateHud(dt)
  }
  // Prints in the snow from everyone walking outdoors.
  updateTracks(dt) {
    const T = this.tracks
    T.update(dt, S.weather?.type === 'snow')
    const out = (a) => this.levelOf(a.pos.x) === 0 && this.floorY(a.pos.x, a.pos.z) !== 0.07
    for (const a of this.squad) if (!a.downed && !a.dead && !a.climb && out(a)) T.step(a, a.pos.x, a.pos.z, a.rpos, 's')
    for (const z of this.zombies) if (!z.dead && !z.climb && out(z)) T.step(z, z.pos.x, z.pos.z, z.rpos, 'z')
    if (!this.tracksTold && this.elapsed > 4) {
      this.tracksTold = true
      this.toast('Snow on the ground: everyone leaves tracks. The infected that find yours will follow them back to the van.', 'warn')
    }
  }
  // an infected wandering outside finds a fresh trail of the squad's prints
  trackNear(z) {
    if (!this.tracks || this.remote || this.levelOf(z.pos.x) !== 0) return null
    const p = this.tracks.trailNear(z.pos.x, z.pos.z)
    if (p && !this.trailTold) {
      this.trailTold = true
      this.toast('Something has picked up your tracks in the snow. Watch the way back to the van.', 'bad')
    }
    return p
  }
  // Who is drawn on which floor, and the floor in view following the squad.
  updateFloors(dt) {
    const lead = [...this.selected][0]
    if (lead && !this.manualView && !lead.climb) {
      const k = this.levelOf(lead.pos.x)
      if (k !== this.view) this.setView(k)
    }
    for (const a of this.squad) {
      const on = a.climb ? this.onView(a.climb.from.x, a.climb.from.z) || this.onView(a.climb.to.x, a.climb.to.z) : this.onView(a.pos.x, a.pos.z)
      a.root.visible = on
      if (a.labelEl) {
        a.labelEl.classList.toggle('away', !on)
        const tag = on ? '' : this.floorName(this.levelOf((a.climb?.to || a.pos).x))
        if (a._floorTag !== tag) {
          a._floorTag = tag
          a.labelEl.dataset.floor = tag
        }
      }
    }
    this.floorT = (this.floorT || 0) - dt
    if (this.floorT <= 0) {
      this.floorT = 0.3
      this.renderFloorBar()
    }
    // the generator hums while it runs
    if (this.powered && this.genAt && !this.paused) {
      this.humT = (this.humT || 0) - dt
      if (this.humT <= 0) {
        this.humT = 3
        this.noise(this.genAt.x, this.genAt.z, 7)
      }
    }
  }
  // Rescue: reach the caller and they follow you out.
  updateNpc() {
    const n = this.npc
    if (!n || n.joined || n.dead) return
    const by = this.squad.find((a) => !a.npc && !a.downed && a.dist(n) < 2.6)
    if (by) {
      n.joined = true
      n.npc = false
      deed(by.data, 'rescues')
      n.labelEl.classList.remove('npc')
      n.labelEl.querySelector('.nm').textContent = callName(n.data)
      this.squad.push(n)
      this.toast(`${n.data.first} is with you. Get them to the van.`, 'good')
      sfx('levelup')
      this.renderSquad()
    } else n.finish(0.016, 'idle')
  }
  // What is already stashed, by carrying weight.
  stashLoad() {
    let n = this.van.items.length * ITEM_LOAD
    for (const [k, v] of Object.entries(this.van.res)) n += v * (LOAD[k] ?? 1)
    return n
  }
  unloadAtVan() {
    if (!this.stashCap) return
    const V = this.lv.van
    for (const a of this.squad) {
      if (a.downed || !a.pack.load) continue
      const E = this.lv.evac
      if (Math.hypot(a.pos.x - V.x, a.pos.z - V.z) > 4.2 && Math.hypot(a.pos.x - E.x, a.pos.z - E.z) > E.r + 0.3) continue
      let room = this.stashCap - this.stashLoad()
      if (room < 0.5) {
        if (!a.fullWarned) this.toast(`The ${this.vehicle.name.toLowerCase()} is full. The rest rides home in packs.`)
        a.fullWarned = true
        continue
      }
      const keep = { res: {}, items: [], load: 0 }
      for (const it of a.pack.items) {
        if (room >= ITEM_LOAD) {
          this.van.items.push(it)
          room -= ITEM_LOAD
        } else {
          keep.items.push(it)
          keep.load += ITEM_LOAD
        }
      }
      for (const [k, v] of Object.entries(a.pack.res)) {
        const w = LOAD[k] ?? 1
        const fit = w > 0 ? Math.min(v, Math.floor(room / w + 1e-6)) : v
        if (fit > 0) {
          this.van.res[k] = (this.van.res[k] || 0) + fit
          room -= fit * w
        }
        if (v - fit > 0) {
          keep.res[k] = v - fit
          keep.load += (v - fit) * w
        }
      }
      if (keep.load >= a.pack.load - 1e-6) continue
      a.pack = keep
      view.labels.float(this.scene, a.chestPos(2.2), keep.load ? 'Stashed what fits' : `Stashed in the ${this.vehicle.name.replace(/^The /, '').toLowerCase()}`, 'good')
      sfx('loot')
      this.updateHaul()
    }
  }
  // Bicycles leaning by the evac point: nowhere to stash, but a quick ride home.
  bikesAtEvac() {
    const E = this.lv.evac
    const b = new Builder()
    for (let i = 0; i < 4; i++) {
      b.at({ x: E.x - 1.2 + i * 0.75, z: E.z - E.r - 0.6, ry: 0.15 * (i - 1.5), rz: 0.25 }, () => {
        for (const s of [-0.5, 0.5]) b.torus(0.33, 0.025, { mat: 'rubber', color: '#1a1a1a', y: 0.35, z: s, ry: Math.PI / 2, rs: 6, ts2: 18 })
        b.beam([0, 0.35, -0.5], [0, 0.75, 0.05], 0.04, 0.04, { mat: 'paint', color: ['#c8302a', '#2a5a9a', '#3a7a4a', '#d8a020'][i] })
        b.beam([0, 0.35, 0.5], [0, 0.75, 0.05], 0.04, 0.04, { mat: 'paint', color: ['#c8302a', '#2a5a9a', '#3a7a4a', '#d8a020'][i] })
        b.beam([0, 0.75, 0.05], [0, 0.85, 0.45], 0.03, 0.03, { mat: 'steel', color: '#8a8e92' })
        b.box(0.5, 0.025, 0.025, { mat: 'steel', color: '#8a8e92', y: 0.88, z: 0.45 })
        b.box(0.12, 0.05, 0.22, { mat: 'leather', color: '#1a1a1a', y: 0.82, z: -0.12 })
      })
    }
    const g = b.build()
    g.traverse((o) => o.isMesh && (o.castShadow = true))
    this.scene.add(g)
  }
  // Story items go in the container that best fits them (the right room,
  // the right kind of furniture). Their marker shows once the room is seen.
  placeStoryItems() {
    for (const it of this.storyHere.items) {
      const score = (c) => (it.rooms.includes(c.room) ? 2 : 0) + (it.kinds.includes(c.kind) ? 1 : 0) + (c.room ? 0.5 : 0)
      const c = this.containers.filter((x) => !x.gone && !x.storyItem && !x.drive && (x.kind !== 'car' || it.kinds.includes('car'))).sort((a, b) => score(b) - score(a))[0]
      if (!c) continue
      c.storyItem = it.key
      c.def = { ...c.def, name: it.name }
      c.searched = false
      if (it.needsKey) {
        c.locked = true
        c.needsKey = it.needsKey
      }
      c.label?.el.classList.add('story')
    }
  }
  // Now and then a car here still runs: find its keys inside, or hotwire it.
  setupCars() {
    const cars = this.containers.filter((c) => c.kind === 'car' && c.model !== 'humvee' && c.seed % 3 !== 0)
    if (!cars.length) return
    const owned = (S.vehicles || []).filter((v) => v.kind === 'car').length
    if (owned >= 3 || !chance((CAR_FIND[this.loc.type] ?? 0.15) * (owned ? 0.6 : 1))) return
    const c = pick(cars)
    c.drive = { keys: false, started: false }
    const inside = this.containers.filter((x) => !x.locked && KEY_SPOTS.has(x.kind))
    if (inside.length && chance(0.75)) pick(inside).carKeys = c
    c.label?.el.classList.add('drivable')
  }
  updateLights(night) {
    if (!this.torches) {
      // one per squad place (four)
      this.torches = []
      for (let k = 0; k < 4; k++) {
        const l = new THREE.SpotLight('#fff2dc', 0, 22, 0.55, 0.55, 1.3)
        l.castShadow = false
        this.scene.add(l, l.target)
        this.torches.push(l)
      }
    }
    // flashlights after dark
    this.torches.forEach((l, k) => {
      const a = this.squad[k]
      if (!a || a.downed || (night < 0.15 && !(a.fp && this.fpTorch))) {
        l.intensity = 0
        return
      }
      if (a.fp) {
        // the player's torch is in their hand, pointing where they look
        // (over the shoulder: from their chest)
        const cam = view.camera
        const f = _tf.set(0, 0, -1).applyQuaternion(cam.quaternion)
        const r = _tr.set(1, 0, 0).applyQuaternion(cam.quaternion)
        if (this.game.fp?.isThird()) {
          const p = a.rpos
          l.position.set(p.x, p.y + 1.35 * (a.data.look?.height || 1), p.z).addScaledVector(f, 0.35).addScaledVector(r, 0.12)
        } else l.position.copy(cam.position).addScaledVector(r, 0.18).addScaledVector(f, 0.2).y -= 0.15
        l.target.position.copy(l.position).addScaledVector(f, 8)
        l.intensity = this.fpTorchOn() ? 120 * Math.max(night, this.fpTorch ? 0.85 : 0) * (a.st.nightSight ? 1.3 : 1) : 0
        return
      }
      const fwd = _tf.set(Math.sin(a.heading), 0, Math.cos(a.heading))
      const p = a.rpos
      l.position.set(p.x + fwd.x * 0.3, p.y + 1.45, p.z + fwd.z * 0.3)
      l.target.position.set(p.x + fwd.x * 8, p.y, p.z + fwd.z * 8)
      l.intensity = 160 * night * (a.st.nightSight ? 1.3 : 1)
    })
    for (const l of this.vanLights) l.intensity = 330 * night
  }

  // ---------------------------------------------------------------- HUD
  buildHud() {
    const L = this.def
    const col = LEVEL_COLORS[this.level - 1]
    this.root = h('div.mhud')
    this.tip = h('div.tip.ctip', { hidden: true })
    this.menu = h('div.cmenu', { hidden: true })
    this.toastEl = h('div.mtoasts')
    this.timerEl = h('div.htimer')
    this.haulEl = h('div.haul')
    this.ammoEl = h('div.mammo')
    this.utilEl = h('div.mutils')
    this.boxEl = h('div.selbox', { hidden: true })
    // no pausing a street friends are playing in
    this.pauseBtn = h('button.btn.ghost.small', { hidden: !!this.coop, onclick: () => ((this.paused = !this.paused), this.renderPause()), 'data-tip': 'Pause <kbd>Space</kbd>' }, 'Pause')
    this.extractBtn = h('button.btn.go', { onclick: () => this.tryExtract(), 'data-tip': 'Everyone back to the van, then away <kbd>B</kbd>' }, 'Leave')
    const ev = this.event
    this.root.append(
      h(
        'div.mtop',
        h('div.mlocard', h('span.lvlbadge', { style: { '--c': col } }, this.level), h('div', h('b', this.loc.name), h('small', `${L.name}${this.F ? ` · ${this.lv.floors} floors${this.lv.roof ? ' and a roof' : ''}` : ''}${ev ? (ev.kind === 'distress' ? ' · rescue the survivor inside' : ' · supply drop in the yard') : ''}`))),
        this.timerEl,
        h('div.mright', this.ammoEl, h('button.btn.ghost.small.fpbtn', { hidden: !!this.remote, onclick: () => this.game.toggleFirstPerson?.(), 'data-tip': 'Walk in your survivor’s boots <kbd>`</kbd> or <kbd>F5</kbd>; <kbd>T</kbd> swaps first and third person (and Settings keeps your choice)' }, fpPrefs.third ? 'Third person' : 'First person'), volumeControl(this.game), fullscreenButton(this.game.ui, 'button.btn.ghost.small.mfull'), this.pauseBtn),
      ),
      this.haulEl,
      h('div.mbottom', (this.squadEl = h('div.squad')), this.utilEl, h('div.mact', h('button.btn.ghost', { onclick: () => this.selectAll(), 'data-tip': 'Select everyone <kbd>Tab</kbd>' }, 'All'), this.extractBtn)),
      // the whole idea, once, on a first run; after that a line of the keys
      // that matter right now (see updateHint)
      (this.helpEl = (S.stats?.runs || 0) === 0 ? h('div.mhelp', h('b', 'Supply run'), byHand(' You only see what your people see: rooms reveal as you walk in, and ripples mark what they hear. ', ' '), byHand('Click a survivor (or drag a box), then right-click to move, attack or search.', 'Tap the ground to send them, the dead to attack, and shelves and cars to search. Take finds to the van, then everyone into the green circle to leave.'), byHand(' Watch for traps. Bring finds to the van, then everyone into the green circle to leave.', '')) : ''),
      (this.hintEl = h('div.mhint')),
      this.toastEl,
      this.menu,
      this.tip,
      this.boxEl,
      (this.pauseEl = h('div.pausebanner', { hidden: true }, byHand('PAUSED · Space to resume', 'PAUSED'))),
    )
    document.getElementById('hud').appendChild(this.root)
    setTimeout(() => this.helpEl && this.helpEl.remove(), screenIs.phone ? 18000 : 40000)
    this.aimRing = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.MeshBasicMaterial({ map: ringTex(), color: new THREE.Color('#ff9a40').multiplyScalar(1.6), transparent: true, depthWrite: false }))
    this.aimRing.rotation.x = -Math.PI / 2
    this.aimRing.visible = false
    this.aimRing.renderOrder = 3
    this.scene.add(this.aimRing)
    this.renderSquad()
    this.renderUtils()
    this.updateHaul()
    this.buildFloorBar()
  }
  renderPause() {
    this.pauseEl.hidden = !this.paused
    this.pauseBtn.textContent = this.paused ? 'Resume' : 'Pause'
  }
  renderUtils() {
    if (!this.utilEl) return
    this.utilEl.innerHTML = ''
    const keys = { molotov: 'Z', pipebomb: 'X', noisemaker: 'C', medkit: 'V' }
    for (const k of ['molotov', 'pipebomb', 'noisemaker', 'medkit']) {
      const n = this.utils[k]
      this.utilEl.append(h('button.ubtn' + (n ? '' : '.empty'), { onclick: () => this.useUtil(k), 'data-tip': `${RES[k].name} <kbd>${keys[k]}</kbd><br><small>${RES[k].desc}</small>` }, h('i', { html: resIcon(k) }), h('b', n), h('kbd', keys[k])))
    }
  }
  renderSquad() {
    if (!this.squadEl) return
    this.squadEl.innerHTML = ''
    this.cards = new Map()
    let n = 0
    this.squad
      .filter((a) => !a.npc)
      .forEach((a) => {
        const bar = h('i')
        const load = h('i')
        const status = h('small.st')
        // on a co-op run, a friend's survivors show whose they are
        const mine = this.canOrder(a)
        const P = mine ? null : playerOf(this.leaderOf(a))
        const key = mine ? String(++n) : (P?.name || '?')[0]
        const card = h(
          'button.scard' + (a.selected ? '.sel' : '') + (mine ? '' : '.theirs'),
          {
            style: P ? { '--pc': P.color } : null,
            'data-tip': P ? `Led by ${P.name.replace(/[<>&]/g, '')}` : null,
            onclick: (e) => {
              this.select(a, e.shiftKey)
              sfx('select')
            },
            ondblclick: () => this.focusOn(a),
            onhold: (e) => (e.preventDefault(), this.select(a, true), sfx('select')),
          },
          h('span.key', key),
          h('img', { src: this.game.portrait(a.data), alt: '' }),
          h('div.sc-info', h('b', callName(a.data)), status, h('div.hpbar', bar), h('div.loadbar', { 'data-tip': 'Pack' }, load)),
        )
        this.cards.set(a, { card, bar, status, load })
        this.squadEl.append(card)
      })
  }
  updateHaul() {
    const tot = { res: { ...this.van.res }, items: [...this.van.items] }
    const risk = this.packsWorth()
    for (const a of this.squad) {
      for (const [k, v] of Object.entries(a.pack.res)) tot.res[k] = (tot.res[k] || 0) + v
      tot.items.push(...a.pack.items)
    }
    const parts = []
    for (const [k, v] of Object.entries(tot.res).sort((a, b) => b[1] - a[1])) if (v > 0) parts.push(h('span.hres', { style: { '--c': RES[k].color }, 'data-tip': RES[k].name }, h('i', { html: resIcon(k) }), fmt(v)))
    for (const id of tot.items) parts.push(h('span.hitem', { style: { '--c': RARITY[ITEMS[id].rarity].color } }, ITEMS[id].name))
    this.haulEl.innerHTML = ''
    const vanTxt = !this.stashCap ? `${this.vehicle.name}: only what you carry` : this.stashCap === Infinity ? `Loot is safe once it is in the ${this.vehicle.name.replace(/^The /, '').toLowerCase()}` : `Car boot: ${Math.round(this.stashLoad())} / ${this.stashCap}`
    this.haulEl.append(h('div.hhead', h('b', 'Haul'), h('small', vanTxt)), risk ? h('div.hrisk', h('b', risk), ` still in packs: lost if they fall`) : '', h('div.hlist', parts.length ? parts : h('span.dim', 'Nothing yet')))
  }
  updateHud(dt) {
    this.hudT = (this.hudT || 0) - dt
    if (this.hudT > 0) return
    this.hudT = 0.15
    this.updateRisk()
    const guns = new Set(this.squad.map((a) => a.st.ammoType).filter(Boolean))
    this.ammoEl.innerHTML = [...guns].map((k) => `<span style="--c:${RES[k].color}"><i>${resIcon(k)}</i><b>${Math.floor(S.res[k] || 0)}</b> ${RES[k].short}</span>`).join('') || '<span class="dim">No guns</span>'
    for (const [a, { card, bar, status, load }] of this.cards || []) {
      bar.style.width = `${clamp(a.hp / a.maxHp, 0, 1) * 100}%`
      load.style.width = `${clamp(a.pack.load / a.st.carry, 0, 1) * 100}%`
      card.classList.toggle('sel', a.selected)
      card.classList.toggle('down', a.downed)
      card.classList.toggle('full', a.pack.load >= a.st.carry - 1)
      const st = this.remote ? a.remoteStatus || 'Holding' : agentStatus(a)
      if (status.textContent !== st) status.textContent = st
    }
    this.leaveButton()
  }
  toast(msg, kind = '') {
    const t = h('div.mt' + (kind ? '.' + kind : ''), msg)
    this.toastEl.prepend(t)
    while (this.toastEl.children.length > 4) this.toastEl.lastChild.remove()
    setTimeout(() => t.classList.add('out'), 3800)
    setTimeout(() => t.remove(), 4400)
  }
  tryExtract() {
    if (this.over || this.drive) return
    const standing = this.squad.filter((a) => !a.downed)
    // not all here yet: call them back
    if (standing.some((a) => !this.inCircle(a, this.depart ? 0.8 : 0.3))) return this.fallBack()
    if (this.remote) return this.toast(`${playerOf(this.coop.run.leader)?.name || 'The leader'} calls the extraction. Hold the green circle.`)
    // anyone down inside the circle is carried
    const downed = this.squad.filter((a) => a.downed && !a.npc && !this.inCircle(a, 0.9))
    if (downed.length) {
      this.game.ui.confirm(`Leave ${downed.map((a) => a.data.first).join(' and ')} behind?`, 'They are down and will not survive. Help them up first to bring everyone home.', 'Leave them', () => {
        for (const a of downed) {
          killSurvivor(a.data, `Left behind at ${this.loc.name}`)
          this.lost = (this.lost || []).concat(a.data.first)
        }
        for (const a of this.squad) if (downed.includes(a)) a.remove()
        this.squad = this.squad.filter((a) => !downed.includes(a))
        this.selected.clear()
        this.renderSquad()
        this.leaveNow()
      })
      return
    }
    this.leaveNow()
  }

  // ---------------------------------------------------------------- the end
  end(result) {
    if (this.over) return
    if (this.fpOn) this.game.toggleFirstPerson?.(false)
    this.over = true
    this.saveVision()
    const report = { result, loc: this.loc, loot: {}, items: [], lost: [...(this.lost || [])], injured: [] }
    const L = this.level
    // unused utility items go back into storage
    for (const [k, v] of Object.entries(this.utils)) S.res[k] = (S.res[k] || 0) + v
    if (this.event) S.events = (S.events || []).filter((e) => e !== this.event)
    if (result === 'extracted') {
      const haul = { ...this.van.res }
      const items = [...this.van.items]
      for (const a of this.squad) {
        for (const [k, v] of Object.entries(a.pack.res)) haul[k] = (haul[k] || 0) + v
        items.push(...a.pack.items)
      }
      const before = { ...S.res }
      gain(haul)
      for (const k of Object.keys(haul)) report.loot[k] = Math.round((S.res[k] || 0) - (before[k] || 0))
      // the longer they stayed, the better kept what they found; what was
      // worth staying for is never junk
      const worth = [...(this.prizeIds || [])]
      const Lq = L + this.riskLog.stage * 0.6
      for (const id of items) {
        const w = worth.indexOf(id)
        if (w >= 0) worth.splice(w, 1)
        report.items.push(addItem(id, ITEMS[id].named ? { q: 1, cond: 100 } : { q: w >= 0 ? Math.max(2, lootQuality(Lq)) : lootQuality(Lq), cond: w >= 0 ? rint(80, 100) : rint(35, 95) }))
      }
      report.items.unshift(...this.legendHome(true))
      this.legendBrought(report.items)
      if (!this.once && !this.emptyRun) markLooted(this.loc.id)
      S.stats.runs++
      S.stats.places ||= []
      if (!S.stats.places.includes(this.loc.id)) S.stats.places.push(this.loc.id)
      completeGoal('firstRun')
      if (L >= 3) completeGoal('loot3')
      for (const a of this.squad) {
        const d = a.data
        if (a === this.npc || d === this.event?.npc) {
          // the rescued survivor joins the camp
          d.status = 'ok'
          d.hp = Math.max(10, a.hp)
          d.joined = day()
          if (!S.survivors.includes(d)) S.survivors.push(d)
          S.stats.recruited++
          S.stats.rescued = (S.stats.rescued || 0) + 1
          addMoraleEvent(`Rescued ${d.first}`, 6, 1.5)
          log(`${d.name} was rescued from ${this.loc.name} and joined the camp.`, 'good')
          report.rescued = d.first
          if (this.event?.story) report.rescuedStory = this.event.story
          continue
        }
        d.hp = Math.max(1, a.hp)
        d.runs = (d.runs || 0) + 1
        nameCheck(d)
        d.status = d.hp < a.maxHp * 0.3 ? 'injured' : 'ok'
        if (d.status === 'injured') report.injured.push(d.first)
      }
      const car = this.containers.find((c) => c.drive?.started && !c.gone)
      if (car) {
        const v = addVehicle('car', { cond: rint(40, 80), look: car.seed, log: `The squad drove a car home from ${this.loc.name}.` })
        report.vehicle = v.name
      }
      const got = Object.values(report.loot).reduce((a, b) => a + b, 0)
      const came = this.stashCap ? `The ${this.vehicle.name.replace(/^The /, '').toLowerCase()} came back` : report.vehicle ? 'The squad drove home in a car they got running,' : this.vehicle === VEHICLES.bikes ? 'The squad cycled home' : 'The squad walked home'
      report.title = `Back from ${this.loc.name}`
      report.text = `${got ? `${came} with ${got} supplies` : `${came} nearly empty`}${report.items.length ? ` and ${report.items.length} item${report.items.length === 1 ? '' : 's'}` : ''}.${this.kills ? ` ${this.kills} infected put down.` : ''}${this.bossLine()}${report.rescued ? ` ${report.rescued} came home with you.` : ''}${report.vehicle && this.stashCap ? ' They drove home a car that still runs, too.' : ''}`
      log(`The squad returned from ${this.loc.name}.`, 'good')
    } else {
      for (const a of this.squad) {
        if (a.npc || a === this.npc) continue
        const d = a.data
        if (chance(0.5)) {
          d.hp = 1
          d.status = 'injured'
          report.injured.push(d.first)
        } else {
          killSurvivor(d, `Killed on a supply run at ${this.loc.name}`)
          report.lost.push(d.first)
        }
      }
      report.title = 'The run went wrong'
      report.text = `The squad was overrun at ${this.loc.name}. Whatever they carried is gone.`
      // what already lay in the van comes home with whoever crawled back to it
      if (report.injured.length && this.stashCap) {
        const haul = {}
        for (const [k, v] of Object.entries(this.van.res)) if (Math.floor(v / 2) > 0) haul[k] = Math.floor(v / 2)
        const before = { ...S.res }
        gain(haul)
        for (const k of Object.keys(haul)) report.loot[k] = Math.round((S.res[k] || 0) - (before[k] || 0))
        for (const id of this.van.items) if (ITEMS[id].named || chance(0.5)) report.items.push(addItem(id, ITEMS[id].named ? { q: 1, cond: 100 } : { q: lootQuality(L), cond: rint(35, 95) }))
        if (Object.keys(haul).length || report.items.length) report.text += ` ${report.injured.join(' and ')} got the ${this.vehicle.name.replace(/^The /, '').toLowerCase()} home with half of what was in it.`
      }
      // (and one of the four, if it was still in somebody's hands)
      report.items.push(...this.legendHome(false))
      this.legendBrought(report.items)
      log(`The run to ${this.loc.name} went badly wrong.`, 'bad')
    }
    for (const a of this.squad) if (a.data.status === 'mission') a.data.status = 'ok'
    // the place remembers: what is left inside and who is left alive
    if (this.recordPlace(result)) {
      report.cleared = true
      report.text = (report.text || '') + ' Nothing is left alive in there: the place is clear.'
      log(`${this.loc.name} is clear. Nothing is left alive inside.`, 'good')
      const L = checkLiberation()
      report.liberation = `${L.cleared} of ${L.total} places cleared`
    }
    report.risk = this.riskReport(result)
    storyRunEnd(this.loc.id, result, report)
    diaryRunEnd(this.squad.map((a) => a.data), report)
    // a heavy haul: the camp may want to celebrate (game/events.js)
    if (result === 'extracted' && report.loot) offerFeast(report.loot)
    if (this.coop) this.coopEnd(result, report)
    this.game.endMission(report)
  }
  dispose() {
    this.riskDispose()
    this.offNick?.()
    this.restoreFloat?.()
    if (this.coop) stopTap()
    for (const a of this.squad) a.remove()
    for (const z of this.zombies) z.remove()
    if (this.npc && !this.npc.joined) this.npc.remove()
    for (const c of this.containers) c.label?.remove()
    view.labels.clearScene(this.scene)
    this.root?.remove()
    document.body.classList.remove('aiming')
    view.canvas.style.cursor = ''
    setAmbience(0.035)
    this.game.pipe.forget?.(this.scene)
    this.scene.traverse((o) => {
      if (o.isMesh) o.geometry?.dispose?.()
    })
    this.terrain?.mesh.geometry.dispose()
    this.atmo.dispose()
    this.fx.dispose()
    this.tracks?.dispose()
    this.disposeVision()
  }
}
Object.assign(Mission.prototype, VisionMixin, TrapsMixin, CoopMixin, BarricadeMixin, MissionFPMixin, DoorsMixin, MissionBossMixin, RiskMixin, LegendMixin)

// A rectangle with a hole taken out of it, as up to four rectangles.
function rectMinus(r, h) {
  if (!h || h.x1 <= r.x0 || h.x0 >= r.x1 || h.z1 <= r.z0 || h.z0 >= r.z1) return [r]
  const hx0 = Math.max(r.x0, h.x0)
  const hx1 = Math.min(r.x1, h.x1)
  const hz0 = Math.max(r.z0, h.z0)
  const hz1 = Math.min(r.z1, h.z1)
  const out = []
  if (hz0 > r.z0) out.push({ x0: r.x0, z0: r.z0, x1: r.x1, z1: hz0 })
  if (hz1 < r.z1) out.push({ x0: r.x0, z0: hz1, x1: r.x1, z1: r.z1 })
  if (hx0 > r.x0) out.push({ x0: r.x0, z0: hz0, x1: hx0, z1: hz1 })
  if (hx1 < r.x1) out.push({ x0: hx1, z0: hz0, x1: r.x1, z1: hz1 })
  return out
}
// A painted helipad: a yellow ring and a white H on a dark square.
function helipadMarks(b, p) {
  const r = p.r
  b.box(r * 2 + 0.6, 0.012, r * 2 + 0.6, { mat: 'concrete', color: '#4a4c4a', x: p.x, y: 0.082, z: p.z, shadow: false, ao: 0 })
  const n = 40
  for (let q = 0; q < n; q++) {
    const a = (q / n) * Math.PI * 2
    b.box(0.3, 0.012, (Math.PI * 2 * (r - 0.4)) / n + 0.04, { mat: 'paint', color: '#e8c03a', x: p.x + Math.cos(a) * (r - 0.4), y: 0.09, z: p.z + Math.sin(a) * (r - 0.4), ry: -a, shadow: false, ao: 0 })
  }
  const s = r * 0.42
  for (const sx of [-1, 1]) b.box(0.5, 0.012, s * 2, { mat: 'paint', color: '#f0ece0', x: p.x + sx * s * 0.6, y: 0.091, z: p.z, shadow: false, ao: 0 })
  b.box(s * 1.2, 0.012, 0.5, { mat: 'paint', color: '#f0ece0', x: p.x, y: 0.092, z: p.z, shadow: false, ao: 0 })
}

// Merge a built model group into a builder, keeping its vertex colours.
function mergeGroup(b, g, o = {}) {
  g.updateMatrixWorld(true)
  g.traverse((m) => {
    if (!m.isMesh) return
    const geo = m.geometry.clone()
    geo.applyMatrix4(m.matrixWorld)
    b.add(geo, { material: m.material, keepColor: true, x: o.x || 0, y: o.y || 0, z: o.z || 0, ry: o.ry || 0, shadow: m.castShadow })
  })
}
