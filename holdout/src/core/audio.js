// Procedural sound effects with WebAudio. Nothing is loaded from disk.

let ctx = null
let master = null
let noiseBuf = null
let ambience = null
let enabled = true
let volume = 0.8 // the player's volume, 0 to 1
let lastPlay = {}
// a sound placed in the world plays through its own chain (see sfxAt)
let out = null
let pitchMul = 1
// loudness follows the square of the slider, which is how ears hear it;
// 80% is the level the game always had
const level = () => (enabled ? 0.86 * volume * volume : 0)

export function initAudio() {
  if (ctx) {
    // (an iPhone calls it 'interrupted' after a call or a trip to another app)
    if (ctx.state !== 'running') ctx.resume()
    return
  }
  try {
    ctx = new (window.AudioContext || window.webkitAudioContext)()
  } catch {
    return
  }
  master = ctx.createGain()
  master.gain.value = level()
  master.connect(ctx.destination)
  noiseBuf = ctx.createBuffer(1, ctx.sampleRate * 2, ctx.sampleRate)
  const d = noiseBuf.getChannelData(0)
  for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1
  startAmbience()
}

export function setSound(on) {
  enabled = on
  if (master) master.gain.setTargetAtTime(level(), ctx.currentTime, 0.05)
}
export function setVolume(v) {
  volume = Math.max(0, Math.min(1, +v || 0))
  if (master) master.gain.setTargetAtTime(level(), ctx.currentTime, 0.05)
}
export const soundOn = () => enabled
// the soundtrack (core/music.js) plays through the same context and volume
export const audioContext = () => ctx
export const masterBus = () => master
export const getVolume = () => volume

function noise(dur, { type = 'lowpass', freq = 1000, q = 1, gain = 0.5, attack = 0.002, decay = dur, freqEnd = null, pan = 0 } = {}) {
  const t = ctx.currentTime
  const src = ctx.createBufferSource()
  src.buffer = noiseBuf
  src.playbackRate.value = 0.8 + Math.random() * 0.4
  const f = ctx.createBiquadFilter()
  f.type = type
  f.frequency.setValueAtTime(freq * pitchMul, t)
  if (freqEnd) f.frequency.exponentialRampToValueAtTime(freqEnd * pitchMul, t + dur)
  f.Q.value = q
  const g = ctx.createGain()
  g.gain.setValueAtTime(0.0001, t)
  g.gain.exponentialRampToValueAtTime(gain, t + attack)
  g.gain.exponentialRampToValueAtTime(0.0001, t + decay)
  const p = ctx.createStereoPanner ? ctx.createStereoPanner() : null
  src.connect(f).connect(g)
  if (p && !out) {
    p.pan.value = pan
    g.connect(p).connect(master)
  } else g.connect(out || master)
  src.start(t, Math.random())
  src.stop(t + dur + 0.05)
}

function tone(freq, dur, { type = 'sine', gain = 0.2, attack = 0.005, freqEnd = null, delay = 0 } = {}) {
  const t = ctx.currentTime + delay
  const o = ctx.createOscillator()
  o.type = type
  o.frequency.setValueAtTime(freq * pitchMul, t)
  if (freqEnd) o.frequency.exponentialRampToValueAtTime(freqEnd * pitchMul, t + dur)
  const g = ctx.createGain()
  g.gain.setValueAtTime(0.0001, t)
  g.gain.exponentialRampToValueAtTime(gain, t + attack)
  g.gain.exponentialRampToValueAtTime(0.0001, t + dur)
  o.connect(g).connect(out || master)
  o.start(t)
  o.stop(t + dur + 0.05)
}

// a big chest: two rough voices a little apart, and the air through them
function roar(f, dur, k = 1, air = 400, drop = 0.6) {
  tone(f, dur, { type: 'sawtooth', gain: 0.2 * k, attack: 0.14, freqEnd: f * drop })
  tone(f * 1.51, dur * 0.9, { type: 'sawtooth', gain: 0.1 * k, attack: 0.2, freqEnd: f * 1.4 * drop })
  tone(f * 2.03, dur * 0.7, { type: 'square', gain: 0.04 * k, attack: 0.1, freqEnd: f * 1.7 * drop })
  noise(dur, { type: 'bandpass', freq: air, q: 1.6, gain: 0.3 * k, attack: 0.16, freqEnd: air * 0.5 })
}
// the weight of it landing
function thud(k = 1) {
  tone(82, 0.6, { gain: 0.55 * k, freqEnd: 30 })
  noise(0.5, { freq: 900, freqEnd: 110, gain: 0.6 * k })
  noise(0.9, { type: 'bandpass', freq: 1700, q: 0.7, gain: 0.12 * k, freqEnd: 500 })
}
// something is coming
function tellHum(a, b, dur) {
  tone(a, dur, { type: 'sawtooth', gain: 0.09, attack: dur * 0.7, freqEnd: b })
  tone(b * 4, 0.09, { type: 'triangle', gain: 0.08 })
}

// Throttle each sound id so twenty zombies don't groan in the same frame.
function gate(id, ms) {
  const now = performance.now()
  if (lastPlay[id] && now - lastPlay[id] < ms) return false
  lastPlay[id] = now
  return true
}

const SFX = {
  click: () => tone(880, 0.06, { type: 'triangle', gain: 0.08 }),
  select: () => {
    tone(520, 0.07, { type: 'triangle', gain: 0.08 })
    tone(780, 0.08, { type: 'triangle', gain: 0.06, delay: 0.05 })
  },
  move: () => tone(340, 0.08, { type: 'triangle', gain: 0.06, freqEnd: 420 }),
  error: () => tone(160, 0.18, { type: 'square', gain: 0.05, freqEnd: 110 }),
  pistol: () => {
    noise(0.22, { freq: 2600, freqEnd: 300, gain: 0.5 })
    tone(140, 0.12, { type: 'sine', gain: 0.35, freqEnd: 50 })
  },
  shotgun: () => {
    noise(0.45, { freq: 1800, freqEnd: 150, gain: 0.7 })
    tone(90, 0.25, { type: 'sine', gain: 0.5, freqEnd: 35 })
  },
  rifle: () => {
    noise(0.35, { freq: 3200, freqEnd: 200, gain: 0.6 })
    tone(110, 0.2, { type: 'sine', gain: 0.4, freqEnd: 40 })
  },
  flame: () => {
    noise(0.34, { type: 'lowpass', freq: 900, freqEnd: 420, gain: 0.3, attack: 0.05 })
    noise(0.3, { type: 'bandpass', freq: 2600, freqEnd: 1500, q: 1, gain: 0.08, attack: 0.06 })
  },
  smg: () => noise(0.12, { freq: 3000, freqEnd: 500, gain: 0.35 }),
  crossbow: () => {
    noise(0.08, { type: 'highpass', freq: 2500, gain: 0.2 })
    tone(220, 0.1, { type: 'triangle', gain: 0.1, freqEnd: 120 })
  },
  // ---- the four named weapons (world/named.js)
  // a held breath of light: an arc struck, then a long hot hum falling away
  daybreak: () => {
    noise(0.05, { type: 'highpass', freq: 5200, gain: 0.22 })
    tone(1480, 0.5, { type: 'sawtooth', gain: 0.055, freqEnd: 520 })
    tone(1110, 0.62, { type: 'triangle', gain: 0.13, freqEnd: 370, delay: 0.01 })
    tone(74, 0.5, { gain: 0.34, freqEnd: 48 })
    noise(0.7, { type: 'bandpass', freq: 3600, freqEnd: 900, q: 1.2, gain: 0.16, attack: 0.02 })
  },
  // a station horn with far too much behind it, and the squeal after
  lastcall: () => {
    tone(58, 0.9, { gain: 0.75, freqEnd: 30 })
    for (const f of [155.6, 233.1, 311.1]) tone(f, 0.62, { type: 'sawtooth', gain: 0.12, attack: 0.012, freqEnd: f * 0.86 })
    noise(0.55, { freq: 1500, freqEnd: 90, gain: 0.7 })
    tone(2350, 0.42, { type: 'sine', gain: 0.03, attack: 0.12, delay: 0.32, freqEnd: 2900 })
  },
  // a hushed crack, and a glass note that opens out
  thirdeye: () => {
    noise(0.13, { type: 'bandpass', freq: 2100, freqEnd: 500, q: 0.8, gain: 0.42 })
    tone(150, 0.12, { gain: 0.28, freqEnd: 60 })
    ;[659, 988, 1319].forEach((f, i) => tone(f, 0.85, { type: 'sine', gain: 0.055, attack: 0.03, delay: 0.05 + i * 0.07 }))
  },
  // both barrels, and the fire coming out after them
  oldflame: () => {
    noise(0.4, { freq: 1500, freqEnd: 120, gain: 0.72 })
    tone(76, 0.32, { gain: 0.6, freqEnd: 30 })
    noise(0.75, { freq: 420, freqEnd: 1500, gain: 0.34, attack: 0.07 })
    noise(0.8, { type: 'bandpass', freq: 2400, freqEnd: 900, q: 0.8, gain: 0.1, attack: 0.1 })
  },
  crank: () => {
    noise(1, { type: 'bandpass', freq: 900, freqEnd: 2600, q: 3, gain: 0.05, attack: 0.5 })
    for (let i = 0; i < 9; i++) {
      tone(120 + i * 22, 0.09, { type: 'sawtooth', gain: 0.022, delay: i * 0.11 })
      tone(900 + i * 70, 0.02, { type: 'square', gain: 0.022, delay: i * 0.11 })
    }
  },
  crankUp: () => {
    tone(330, 0.24, { type: 'triangle', gain: 0.07, freqEnd: 880 })
    tone(1760, 0.09, { type: 'triangle', gain: 0.05, delay: 0.2 })
  },
  breech: () => {
    noise(0.05, { type: 'bandpass', freq: 1300, q: 3, gain: 0.2 })
    tone(620, 0.06, { type: 'square', gain: 0.03, freqEnd: 380 })
    for (const d of [0.16, 0.22]) tone(2100, 0.05, { type: 'triangle', gain: 0.03, delay: d, freqEnd: 1700 })
  },
  breechShut: () => {
    noise(0.07, { type: 'bandpass', freq: 900, q: 2, gain: 0.3 })
    tone(210, 0.08, { type: 'square', gain: 0.05, freqEnd: 120 })
  },
  // One of the four, found: a breath in, a chord that climbs, a bell on top.
  legend: () => {
    noise(1.0, { type: 'bandpass', freq: 500, freqEnd: 4200, q: 1.5, gain: 0.12, attack: 0.8 })
    tone(65.4, 3.4, { gain: 0.34, attack: 0.5, delay: 0.7 })
    ;[261.6, 392, 523.3, 659.3].forEach((f, i) => {
      tone(f, 2.9 - i * 0.2, { type: 'triangle', gain: 0.085, attack: 0.06, delay: 0.72 + i * 0.13 })
      tone(f * 1.004, 2.6 - i * 0.2, { type: 'sawtooth', gain: 0.016, attack: 0.2, delay: 0.72 + i * 0.13 })
    })
    ;[1046.5, 1318.5, 1568, 2093].forEach((f, i) => tone(f, 1.5, { type: 'sine', gain: 0.06, attack: 0.004, delay: 1.35 + i * 0.15 }))
  },
  // one is in here somewhere
  legendNear: () => {
    ;[523.3, 784, 1046.5].forEach((f, i) => tone(f, 1.3, { type: 'triangle', gain: 0.09, attack: 0.01, delay: i * 0.16 }))
    tone(130.8, 1.8, { gain: 0.22, attack: 0.15 })
  },
  // first person: footfalls and an empty chamber
  step: () => noise(0.07, { type: 'lowpass', freq: 520, freqEnd: 180, gain: 0.07, attack: 0.004 }),
  stepRun: () => noise(0.09, { type: 'lowpass', freq: 700, freqEnd: 200, gain: 0.11, attack: 0.003 }),
  dry: () => tone(2200, 0.03, { type: 'square', gain: 0.05, freqEnd: 1600 }),
  // reloading: a magazine out and in, a slide or bolt worked, a round thumbed in
  magOut: () => {
    noise(0.05, { type: 'bandpass', freq: 2400, q: 3, gain: 0.12 })
    tone(900, 0.04, { type: 'square', gain: 0.03, freqEnd: 600 })
  },
  magIn: () => {
    noise(0.06, { type: 'bandpass', freq: 1500, q: 2, gain: 0.18 })
    tone(420, 0.05, { type: 'square', gain: 0.04, freqEnd: 300, delay: 0.02 })
  },
  rack: () => {
    noise(0.07, { type: 'bandpass', freq: 3200, q: 2, gain: 0.14 })
    noise(0.06, { type: 'bandpass', freq: 1800, q: 2, gain: 0.16 })
    tone(700, 0.04, { type: 'square', gain: 0.03, delay: 0.06 })
  },
  shellIn: () => {
    noise(0.04, { type: 'bandpass', freq: 2000, q: 3, gain: 0.12 })
    tone(1100, 0.03, { type: 'triangle', gain: 0.03 })
  },
  // a quiet kill from behind
  takedown: () => {
    noise(0.14, { type: 'lowpass', freq: 600, freqEnd: 150, gain: 0.22 })
    tone(90, 0.12, { type: 'sine', gain: 0.18, freqEnd: 50 })
  },
  // doors: shut, opened, battered
  doorShut: () => {
    noise(0.16, { type: 'lowpass', freq: 500, freqEnd: 120, gain: 0.35 })
    tone(70, 0.14, { type: 'sine', gain: 0.25, freqEnd: 45 })
  },
  doorOpen: () => noise(0.35, { type: 'bandpass', freq: 700, freqEnd: 1100, q: 6, gain: 0.08, attack: 0.08 }),
  doorBash: () => {
    noise(0.12, { type: 'lowpass', freq: 800, freqEnd: 150, gain: 0.3 })
    tone(85, 0.1, { type: 'sine', gain: 0.2, freqEnd: 55 })
  },
  hitmark: () => tone(1900, 0.035, { type: 'triangle', gain: 0.045, freqEnd: 2400 }),
  killmark: () => {
    tone(1500, 0.05, { type: 'triangle', gain: 0.05, freqEnd: 900 })
    tone(2600, 0.04, { type: 'triangle', gain: 0.03, delay: 0.03 })
  },
  swing: () => noise(0.18, { type: 'bandpass', freq: 900, freqEnd: 2400, q: 2, gain: 0.18, attack: 0.05 }),
  hit: () => {
    noise(0.1, { freq: 500, gain: 0.35 })
    tone(90, 0.1, { type: 'sine', gain: 0.25, freqEnd: 60 })
  },
  hurt: () => tone(300, 0.2, { type: 'sawtooth', gain: 0.07, freqEnd: 180 }),
  groan: () => {
    const base = 70 + Math.random() * 50
    tone(base, 0.9, { type: 'sawtooth', gain: 0.045, attack: 0.2, freqEnd: base * 0.7 })
    noise(0.8, { type: 'bandpass', freq: 500, q: 4, gain: 0.05, attack: 0.25 })
  },
  zdie: () => {
    noise(0.35, { freq: 400, freqEnd: 120, gain: 0.3 })
    tone(90, 0.4, { type: 'sawtooth', gain: 0.05, freqEnd: 45 })
  },
  // ---- the great infected (world/boss.js)
  bossRoar_foreman: () => roar(52, 1.9, 0.9, 340),
  bossRoar_bullbar: () => {
    roar(62, 1.3, 0.7, 520)
    // and the horn, still wired up
    for (const f of [311, 392]) tone(f, 1.1, { type: 'sawtooth', gain: 0.05, attack: 0.04, delay: 0.35 })
  },
  bossRoar_matron: () => {
    roar(88, 1.8, 0.8, 700)
    noise(1.4, { type: 'bandpass', freq: 900, q: 6, gain: 0.12, attack: 0.3, freqEnd: 300 })
  },
  bossRoar_choir: () => [220, 262, 311].forEach((f, i) => (tone(f, 2, { type: 'sawtooth', gain: 0.035, attack: 0.25, freqEnd: f * 0.92, delay: i * 0.12 }), tone(f * 2.01, 1.8, { type: 'triangle', gain: 0.03, attack: 0.3, delay: i * 0.12 }))),
  bossRoar_cinder: () => {
    roar(58, 1.6, 0.75, 420)
    noise(1.8, { freq: 700, freqEnd: 2400, gain: 0.22, attack: 0.5 })
  },
  bossTell_slam: () => tellHum(70, 110, 1.2),
  bossTell_hurl: () => (noise(0.5, { freq: 700, freqEnd: 240, gain: 0.25 }), tellHum(80, 130, 1.2)),
  bossTell_charge: () => {
    // an engine that has been dead for months, turning over
    for (let i = 0; i < 3; i++) tone(44 + i * 8, 0.3, { type: 'sawtooth', gain: 0.13, delay: i * 0.36, freqEnd: 92 + i * 30 })
    noise(1.2, { type: 'bandpass', freq: 220, q: 2, gain: 0.18, attack: 0.2, freqEnd: 600 })
  },
  bossTell_horn: () => tellHum(120, 180, 0.7),
  bossTell_litter: () => {
    noise(2.1, { type: 'bandpass', freq: 260, q: 5, gain: 0.3, attack: 0.6, freqEnd: 620 })
    for (let i = 0; i < 4; i++) tone(92, 0.16, { gain: 0.16, delay: i * (0.52 - i * 0.07), freqEnd: 56 })
  },
  bossTell_spew: () => noise(1.1, { type: 'bandpass', freq: 200, q: 7, gain: 0.35, attack: 0.5, freqEnd: 900 }),
  bossTell_hymn: () => {
    // one long breath in, three voices looking for the note
    noise(2.6, { type: 'bandpass', freq: 500, q: 2, gain: 0.18, attack: 2, freqEnd: 2600 })
    ;[110, 131, 165].forEach((f, i) => tone(f, 2.7, { type: 'triangle', gain: 0.05, attack: 1.6, freqEnd: f * 2, delay: i * 0.08 }))
  },
  bossTell_lash: () => tellHum(160, 240, 0.7),
  bossTell_pitch: () => noise(1, { freq: 300, freqEnd: 1600, gain: 0.24, attack: 0.6 }),
  bossTell_flare: () => {
    noise(1.6, { freq: 200, freqEnd: 3800, gain: 0.32, attack: 1.3 })
    tone(60, 1.6, { type: 'sawtooth', gain: 0.08, attack: 1.2, freqEnd: 190 })
  },
  bossGo_slam: () => noise(0.2, { freq: 900, freqEnd: 200, gain: 0.3 }),
  bossGo_hurl: () => noise(0.35, { type: 'bandpass', freq: 600, freqEnd: 1300, q: 1, gain: 0.25 }),
  bossGo_charge: () => {
    tone(70, 1.1, { type: 'sawtooth', gain: 0.2, freqEnd: 150 })
    tone(105, 1.1, { type: 'square', gain: 0.06, freqEnd: 226 })
    noise(1.1, { freq: 500, freqEnd: 1300, gain: 0.25 })
  },
  bossGo_horn: () => noise(0.2, { freq: 900, gain: 0.25 }),
  bossGo_litter: () => (noise(0.5, { freq: 1200, freqEnd: 180, gain: 0.45 }), tone(120, 0.4, { type: 'sawtooth', gain: 0.08, freqEnd: 40 })),
  bossGo_spew: () => noise(0.6, { type: 'bandpass', freq: 1100, freqEnd: 320, q: 1.4, gain: 0.45 }),
  bossGo_hymn: () => {
    for (const f of [220, 277.2, 329.6, 440, 554.4]) {
      tone(f, 1.7, { type: 'sawtooth', gain: 0.05, attack: 0.02, freqEnd: f * 1.01 })
      tone(f * 1.014, 1.7, { type: 'triangle', gain: 0.06, attack: 0.05 })
    }
    tone(55, 1.4, { gain: 0.35, freqEnd: 40 })
  },
  bossGo_lash: () => noise(0.25, { type: 'bandpass', freq: 2200, freqEnd: 700, q: 1, gain: 0.28 }),
  bossGo_pitch: () => noise(0.5, { freq: 900, freqEnd: 2200, gain: 0.25 }),
  bossGo_flare: () => noise(0.2, { freq: 3000, gain: 0.3 }),
  bossHit_slam: () => thud(1),
  bossHit_hurl: () => thud(0.7),
  bossHit_horn: () => {
    thud(0.5)
    tone(210, 0.3, { type: 'square', gain: 0.07, freqEnd: 140 })
  },
  bossHit_lash: () => noise(0.18, { freq: 2400, freqEnd: 400, gain: 0.4 }),
  bossHit_pitch: () => noise(0.7, { freq: 1500, freqEnd: 260, gain: 0.45 }),
  bossHit_flare: () => {
    thud(0.9)
    noise(1.4, { freq: 2600, freqEnd: 180, gain: 0.55 })
  },
  bossCrash: () => {
    thud(1)
    for (const f of [163, 247, 381, 522]) tone(f, 0.5, { type: 'square', gain: 0.05, freqEnd: f * 0.8 })
    noise(0.7, { type: 'highpass', freq: 2500, gain: 0.25, decay: 0.6 })
  },
  // gold: it is open
  bossOpen: () => {
    tone(784, 0.16, { type: 'triangle', gain: 0.14 })
    tone(1175, 0.34, { type: 'triangle', gain: 0.13, delay: 0.09 })
  },
  bossCrit: () => {
    tone(1480 + Math.random() * 220, 0.09, { type: 'triangle', gain: 0.09 })
    noise(0.06, { freq: 3400, gain: 0.16 })
  },
  bossChoke: () => {
    for (let i = 0; i < 4; i++) noise(0.14, { type: 'bandpass', freq: 700 - i * 90, q: 3, gain: 0.34 })
    ;[330, 294, 233].forEach((f, i) => tone(f, 0.5, { type: 'sawtooth', gain: 0.05, delay: i * 0.09, freqEnd: f * 0.45 }))
  },
  bossDie: () => {
    roar(60, 2.4, 0.9, 420, 0.4)
    tone(48, 1.6, { gain: 0.4, delay: 1.0, freqEnd: 26 })
    ;[392, 523, 659, 784].forEach((f, i) => tone(f, 1.2, { type: 'triangle', gain: 0.07, delay: 1.5 + i * 0.11 }))
  },
  search: () => noise(0.25, { type: 'bandpass', freq: 1400, q: 1.5, gain: 0.08, attack: 0.05 }),
  dismantle: () => {
    noise(0.12, { freq: 1200, gain: 0.25 })
    tone(200 + Math.random() * 80, 0.08, { type: 'square', gain: 0.05 })
  },
  loot: () => {
    tone(660, 0.1, { type: 'triangle', gain: 0.1 })
    tone(990, 0.16, { type: 'triangle', gain: 0.09, delay: 0.08 })
  },
  rare: () => {
    tone(660, 0.12, { type: 'triangle', gain: 0.1 })
    tone(880, 0.12, { type: 'triangle', gain: 0.1, delay: 0.09 })
    tone(1320, 0.3, { type: 'triangle', gain: 0.1, delay: 0.18 })
  },
  build: () => {
    noise(0.07, { freq: 900, gain: 0.3 })
    tone(180, 0.07, { type: 'square', gain: 0.05, delay: 0.01 })
  },
  complete: () => {
    tone(392, 0.15, { type: 'triangle', gain: 0.1 })
    tone(523, 0.15, { type: 'triangle', gain: 0.1, delay: 0.12 })
    tone(784, 0.35, { type: 'triangle', gain: 0.1, delay: 0.24 })
  },
  alarm: () => {
    for (let i = 0; i < 3; i++) {
      tone(440, 0.28, { type: 'square', gain: 0.06, delay: i * 0.4, freqEnd: 660 })
    }
  },
  // the horn on the gate: everyone to the wall
  horn: () => {
    for (const [f, d, t] of [[196, 0.5, 0], [294, 1.3, 0.42]]) {
      tone(f, d, { type: 'sawtooth', gain: 0.1, attack: 0.05, delay: t })
      tone(f * 1.005, d, { type: 'sawtooth', gain: 0.08, attack: 0.05, delay: t })
      tone(f / 2, d, { type: 'triangle', gain: 0.16, attack: 0.05, delay: t })
    }
  },
  // theirs: something far off, and low
  horn2: () => {
    tone(58, 1.9, { type: 'sawtooth', gain: 0.14, attack: 0.5, freqEnd: 73 })
    tone(87, 1.7, { type: 'sawtooth', gain: 0.07, attack: 0.6, freqEnd: 104, delay: 0.1 })
    noise(1.6, { type: 'bandpass', freq: 380, q: 1.4, gain: 0.09, attack: 0.6 })
  },
  // a bomb leaving the tube
  thump: () => {
    tone(130, 0.16, { type: 'sine', gain: 0.4, freqEnd: 52 })
    noise(0.12, { type: 'lowpass', freq: 900, freqEnd: 200, gain: 0.34 })
    noise(0.5, { type: 'bandpass', freq: 2400, q: 1.2, gain: 0.05, attack: 0.05 })
  },
  climb: () => {
    noise(0.1, { type: 'bandpass', freq: 1100, q: 1.1, gain: 0.14 })
    tone(150, 0.08, { type: 'triangle', gain: 0.12, freqEnd: 90 })
    noise(0.1, { type: 'bandpass', freq: 800, q: 1.1, gain: 0.12, attack: 0.02 })
  },
  radio: () => {
    noise(0.5, { type: 'bandpass', freq: 1800, q: 3, gain: 0.08 })
    tone(1200, 0.08, { type: 'sine', gain: 0.05, delay: 0.5 })
  },
  ping: () => {
    tone(1480, 0.09, { type: 'sine', gain: 0.07 })
    tone(1980, 0.16, { type: 'sine', gain: 0.05, delay: 0.09 })
  },
  coin: () => {
    tone(1200, 0.07, { type: 'square', gain: 0.04 })
    tone(1600, 0.12, { type: 'square', gain: 0.04, delay: 0.06 })
  },
  levelup: () => {
    ;[523, 659, 784, 1046].forEach((f, i) => tone(f, 0.2, { type: 'triangle', gain: 0.08, delay: i * 0.08 }))
  },
  down: () => tone(220, 0.6, { type: 'sawtooth', gain: 0.07, freqEnd: 90 }),
  truck: () => noise(1.4, { freq: 160, gain: 0.2, attack: 0.3 }),
  boom: () => {
    noise(1.6, { freq: 900, freqEnd: 60, gain: 0.9, attack: 0.002 })
    tone(70, 0.9, { type: 'sine', gain: 0.5, freqEnd: 30 })
  },
  fire: () => {
    noise(0.5, { type: 'bandpass', freq: 600, q: 0.7, gain: 0.25, attack: 0.01 })
    noise(1.4, { freq: 300, gain: 0.12, attack: 0.2 })
  },
  glass: () => {
    for (let k = 0; k < 4; k++) tone(2400 + Math.random() * 2400, 0.12, { type: 'triangle', gain: 0.05, delay: k * 0.03 })
    noise(0.2, { type: 'highpass', freq: 3000, gain: 0.2 })
  },
  beep: () => tone(1320, 0.09, { type: 'square', gain: 0.05 }),
  throw: () => noise(0.25, { type: 'bandpass', freq: 700, freqEnd: 1800, q: 1.5, gain: 0.12, attack: 0.03 }),
  unlock: () => {
    tone(520, 0.07, { type: 'square', gain: 0.05 })
    tone(780, 0.09, { type: 'square', gain: 0.05, delay: 0.08 })
  },
  // a zombie comes into view: a low tense sting
  spot: () => {
    tone(196, 0.32, { type: 'sawtooth', gain: 0.035, freqEnd: 185 })
    tone(233, 0.28, { type: 'triangle', gain: 0.03, delay: 0.04 })
  },
  // a new room opens up
  reveal: () => noise(0.6, { type: 'bandpass', freq: 500, freqEnd: 900, q: 0.8, gain: 0.05, attack: 0.15 }),
  // a trap spotted / tripped
  trapSpot: () => {
    tone(980, 0.06, { type: 'triangle', gain: 0.05 })
    tone(1240, 0.08, { type: 'triangle', gain: 0.05, delay: 0.07 })
  },
  snap: () => {
    noise(0.12, { freq: 4200, freqEnd: 900, gain: 0.4 })
    tone(140, 0.25, { type: 'square', gain: 0.08, freqEnd: 60 })
  },
  scream: () => {
    tone(880, 0.9, { type: 'sawtooth', gain: 0.06, freqEnd: 1320 })
    tone(1100, 0.8, { type: 'sawtooth', gain: 0.04, freqEnd: 1500, delay: 0.05 })
    noise(0.9, { type: 'bandpass', freq: 2200, q: 2, gain: 0.08, attack: 0.05 })
  },
  // ---- the camp at work (scenes/baseworks.js). Metal rings (two partials
  // that don't quite agree), wood knocks, soft goods land without an edge.
  clank: () => {
    noise(0.03, { type: 'highpass', freq: 2600, gain: 0.16 })
    tone(1240, 0.2, { type: 'triangle', gain: 0.07 })
    tone(2110, 0.12, { type: 'sine', gain: 0.045 })
    tone(330, 0.06, { type: 'triangle', gain: 0.1, freqEnd: 200 })
  },
  knock: () => {
    noise(0.05, { type: 'bandpass', freq: 850, freqEnd: 420, q: 2.5, gain: 0.3 })
    tone(210, 0.08, { type: 'triangle', gain: 0.16, freqEnd: 120 })
  },
  chop: () => {
    noise(0.04, { type: 'highpass', freq: 1500, gain: 0.18 })
    noise(0.12, { type: 'bandpass', freq: 620, freqEnd: 260, q: 1.6, gain: 0.36 })
    tone(150, 0.12, { type: 'triangle', gain: 0.2, freqEnd: 75 })
  },
  rasp: () => noise(0.22, { type: 'bandpass', freq: 2200, freqEnd: 3400, q: 1.8, gain: 0.12, attack: 0.06 }),
  dig: () => {
    noise(0.16, { type: 'bandpass', freq: 1500, freqEnd: 500, q: 0.8, gain: 0.16, attack: 0.012 })
    tone(120, 0.08, { type: 'sine', gain: 0.12, freqEnd: 70 })
  },
  scrape: () => noise(0.3, { type: 'bandpass', freq: 1300, freqEnd: 1700, q: 5, gain: 0.07, attack: 0.1 }),
  slam: () => {
    tone(92, 0.22, { type: 'sine', gain: 0.42, freqEnd: 44 })
    noise(0.07, { type: 'lowpass', freq: 1600, freqEnd: 240, gain: 0.42 })
    tone(760, 0.26, { type: 'triangle', gain: 0.05 })
    tone(1180, 0.18, { type: 'sine', gain: 0.03 })
    noise(0.4, { type: 'highpass', freq: 3800, gain: 0.03, attack: 0.09 })
  },
  flump: () => {
    noise(0.14, { type: 'lowpass', freq: 520, freqEnd: 130, gain: 0.34, attack: 0.006 })
    tone(105, 0.1, { type: 'sine', gain: 0.16, freqEnd: 60 })
  },
  drumLand: () => {
    tone(175, 0.24, { type: 'sine', gain: 0.24, freqEnd: 128 })
    tone(410, 0.14, { type: 'triangle', gain: 0.06, freqEnd: 330 })
    noise(0.04, { type: 'bandpass', freq: 900, q: 1.2, gain: 0.16 })
  },
  clack: () => {
    noise(0.025, { type: 'bandpass', freq: 1800, q: 2, gain: 0.26 })
    tone(420, 0.04, { type: 'triangle', gain: 0.08, freqEnd: 260 })
  },
  pop: () => {
    tone(260, 0.1, { type: 'sine', gain: 0.18, freqEnd: 620 })
    noise(0.05, { type: 'highpass', freq: 2400, gain: 0.05 })
  },
  // a struck bar: the note a station rings when it is in its stride
  note: () => {
    tone(523.25, 0.9, { type: 'sine', gain: 0.1, attack: 0.003 })
    tone(2093, 0.22, { type: 'sine', gain: 0.025, attack: 0.002 })
    tone(1318, 0.12, { type: 'triangle', gain: 0.012, attack: 0.002 })
  },
  medal: () => {
    ;[392, 523.25, 659.25, 783.99, 1046.5].forEach((f, i) => tone(f, 0.9 - i * 0.05, { type: 'triangle', gain: 0.085, delay: i * 0.085, attack: 0.004 }))
    tone(130.8, 1.2, { type: 'sine', gain: 0.16, delay: 0.02 })
    noise(0.7, { type: 'highpass', freq: 5200, gain: 0.02, attack: 0.3 })
  },
  // one of the great infected is dead: low bells and a held breath
  bossTrophy: () => {
    ;[98, 146.8, 196, 246.9, 293.7, 392].forEach((f, i) => (tone(f, 2.4 - i * 0.18, { type: 'triangle', gain: 0.1, delay: i * 0.13, attack: 0.006 }), tone(f * 2.76, 0.8, { type: 'sine', gain: 0.02, delay: i * 0.13, attack: 0.003 })))
    tone(49, 2.6, { type: 'sine', gain: 0.24, attack: 0.02 })
    noise(1.8, { type: 'highpass', freq: 4200, gain: 0.03, attack: 0.6 })
  },
  // an air horn at the gate: two notes, a lorry being polite
  evHorn: () => {
    for (const [d, l] of [[0, 0.22], [0.32, 0.6]]) for (const f of [233, 294, 349]) tone(f, l, { type: 'sawtooth', gain: 0.05, delay: d, attack: 0.02 })
  },
  // a bucket on a fire
  splash: () => {
    noise(0.35, { freq: 1400, freqEnd: 500, gain: 0.3 })
    noise(1.8, { type: 'highpass', freq: 3200, gain: 0.12, attack: 0.12 })
  },
  // thunder: the crack, then the roll going away
  thunder: () => {
    noise(0.16, { type: 'highpass', freq: 1500, gain: 0.16 })
    noise(2.8, { freq: 420, freqEnd: 60, gain: 0.5, attack: 0.03 })
    noise(1.9, { freq: 190, freqEnd: 45, gain: 0.45, attack: 0.5 })
  },
  burst: () => {
    noise(0.5, { freq: 600, freqEnd: 120, gain: 0.45 })
    tone(90, 0.4, { type: 'sine', gain: 0.12, freqEnd: 40 })
  },
}

// Co-op runs listen in on the leader's sounds to replay them for friends.
export const sfxTap = { fn: null }
export function sfx(id, throttleMs = 40) {
  sfxTap.fn?.(id)
  if (!ctx || !enabled || volume <= 0 || !SFX[id]) return
  if (!gate(id, throttleMs)) return
  try {
    SFX[id]()
  } catch {}
}

// A sound somewhere in the world: panned left or right, quieter with
// distance, and muffled (a low-pass) when a wall is in the way. `pitch`
// gives each zombie its own voice.
export function sfxAt(id, { pan = 0, gain = 1, muffle = 0, pitch = 1 } = {}, throttleMs = 40) {
  sfxTap.fn?.(id)
  if (!ctx || !enabled || volume <= 0 || !SFX[id] || gain <= 0.01) return
  if (!gate(id, throttleMs)) return
  const g = ctx.createGain()
  g.gain.value = gain
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.value = 18000 * Math.pow(420 / 18000, Math.max(0, Math.min(1, muffle)))
  f.Q.value = 0.6
  g.connect(f)
  let tail = f
  if (ctx.createStereoPanner) {
    const p = ctx.createStereoPanner()
    p.pan.value = Math.max(-1, Math.min(1, pan))
    f.connect(p)
    tail = p
  }
  tail.connect(master)
  out = g
  pitchMul = pitch
  try {
    SFX[id]()
  } catch {
  } finally {
    out = null
    pitchMul = 1
  }
  // the longest sounds are done within a couple of seconds
  setTimeout(() => g.disconnect(), 4000)
}

// Low wind bed that keeps the world from feeling silent.
function startAmbience() {
  const src = ctx.createBufferSource()
  src.buffer = noiseBuf
  src.loop = true
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.value = 380
  const g = ctx.createGain()
  g.gain.value = 0.035
  const lfo = ctx.createOscillator()
  lfo.frequency.value = 0.07
  const lg = ctx.createGain()
  lg.gain.value = 160
  lfo.connect(lg).connect(f.frequency)
  src.connect(f).connect(g).connect(master)
  src.start()
  lfo.start()
  ambience = { g }
}
export function setAmbience(level) {
  if (ambience) ambience.g.gain.setTargetAtTime(level, ctx.currentTime, 0.5)
}

// ---- machines: one running voice for each kind, louder with every machine
// of that kind near the camera, so a busy corner hums and an idle one is
// quiet. `mix` is { kind: { gain, pan } }; what isn't in it fades away.
const VOICES = {
  // [oscillators: [type, Hz, level]], [noise: filter, Hz, Q, level], [throb Hz, depth], level
  engine: { osc: [['sawtooth', 46, 0.5], ['sawtooth', 69.5, 0.22]], lp: 260, noise: ['lowpass', 320, 0.7, 0.5], throb: [11, 0.4], level: 0.12 },
  saw: { osc: [['sawtooth', 171, 0.16], ['sawtooth', 173.5, 0.14]], lp: 2400, noise: ['bandpass', 2700, 1.2, 0.5], throb: [0.9, 0.35], level: 0.055 },
  furnace: { osc: [['sine', 52, 0.3]], lp: 200, noise: ['lowpass', 240, 0.8, 1.4], throb: [2.3, 0.22], level: 0.14 },
  boil: { osc: [], lp: 900, noise: ['bandpass', 620, 3, 1], throb: [6.5, 0.6], level: 0.055 },
  grind: { osc: [['square', 58, 0.2]], lp: 600, noise: ['bandpass', 900, 0.8, 0.9], throb: [7.5, 0.55], level: 0.07 },
  mill: { osc: [['triangle', 98, 0.5], ['triangle', 147.4, 0.22]], lp: 700, noise: ['bandpass', 1500, 1.4, 0.35], throb: [8.2, 0.5], level: 0.07 },
  hum: { osc: [['sine', 100, 0.6], ['sine', 200, 0.25]], lp: 500, noise: null, throb: [0.4, 0.15], level: 0.045 },
  water: { osc: [], lp: 900, noise: ['bandpass', 1100, 0.9, 1], throb: [3.1, 0.4], level: 0.04 },
  wind: { osc: [], lp: 900, noise: ['bandpass', 420, 1.4, 1], throb: [1.1, 0.7], level: 0.06 },
  belt: { osc: [['triangle', 74, 0.3]], lp: 420, noise: ['bandpass', 520, 1.6, 0.9], throb: [9.4, 0.65], level: 0.045 },
}
const voices = {}
function makeVoice(kind) {
  const V = VOICES[kind]
  const sum = ctx.createGain()
  sum.gain.value = 1 - V.throb[1] * 0.5
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.value = V.lp
  const src = []
  for (const [type, hz, lv] of V.osc) {
    const o = ctx.createOscillator()
    o.type = type
    o.frequency.value = hz
    const g = ctx.createGain()
    g.gain.value = lv
    o.connect(g).connect(f)
    src.push(o)
  }
  f.connect(sum)
  if (V.noise) {
    const n = ctx.createBufferSource()
    n.buffer = noiseBuf
    n.loop = true
    const nf = ctx.createBiquadFilter()
    nf.type = V.noise[0]
    nf.frequency.value = V.noise[1]
    nf.Q.value = V.noise[2]
    const g = ctx.createGain()
    g.gain.value = V.noise[3]
    n.connect(nf).connect(g).connect(sum)
    src.push(n)
  }
  const lfo = ctx.createOscillator()
  lfo.frequency.value = V.throb[0]
  const lg = ctx.createGain()
  lg.gain.value = V.throb[1] * 0.5
  lfo.connect(lg).connect(sum.gain)
  src.push(lfo)
  const g = ctx.createGain()
  g.gain.value = 0
  const p = ctx.createStereoPanner ? ctx.createStereoPanner() : null
  sum.connect(g)
  if (p) g.connect(p).connect(master)
  else g.connect(master)
  for (const o of src) o.start()
  return { g, p, src, quiet: 0 }
}
export function machineMix(mix) {
  if (!ctx || !enabled || volume <= 0) mix = {}
  if (!ctx) return
  const t = ctx.currentTime
  for (const kind in mix) if (VOICES[kind] && !voices[kind]) voices[kind] = makeVoice(kind)
  for (const kind in voices) {
    const v = voices[kind]
    const m = mix[kind]
    // four machines are louder than one, not four times as loud
    const goal = m ? VOICES[kind].level * Math.min(1.6, Math.sqrt(m.gain)) : 0
    v.g.gain.setTargetAtTime(goal, t, goal ? 0.25 : 0.4)
    if (v.p && m) v.p.pan.setTargetAtTime(m.pan / Math.max(0.01, m.gain), t, 0.3)
    v.quiet = m ? 0 : v.quiet + 1
    if (v.quiet > 40) {
      for (const o of v.src) o.stop()
      v.g.disconnect()
      v.p?.disconnect()
      delete voices[kind]
    }
  }
}
