// The soundtrack, made as it plays with WebAudio: nothing is loaded. Five
// moods share one key (D minor) and crossfade as the game changes:
//   menu    slow chords and a sparse piano, for the title
//   calm    the camp by day: soft pads and plucked arpeggios
//   night   the camp after dark: low pads, a drone, distant bells
//   tense   a supply run: a drone, a heartbeat, glassy high notes
//   danger  the dead at the wall: drums, a driving string ostinato, swells
// A scheduler looks a quarter of a second ahead and places every note on the
// audio clock, so timing never depends on the frame rate.
import { audioContext, masterBus } from './audio.js'

const midi = (m) => 440 * Math.pow(2, (m - 69) / 12)
// D minor: chords as midi notes, low to high
const CH = {
  Dm9: [50, 57, 60, 64, 65],
  Bbmaj7: [46, 53, 57, 62, 65],
  Fmaj7: [41, 53, 57, 60, 64],
  Cadd9: [48, 55, 62, 64, 67],
  Gm9: [43, 55, 58, 62, 69],
  A7sus: [45, 52, 55, 62, 64],
  Dm: [38, 50, 53, 57, 62],
  Bb: [34, 46, 50, 53, 58],
  C: [36, 48, 52, 55, 60],
  A: [33, 45, 49, 52, 57],
}
const PENTA = [62, 65, 67, 69, 72, 74, 77, 79, 81] // D minor pentatonic, upper
const MOODS = {
  menu: { bpm: 60, prog: ['Dm9', 'Bbmaj7', 'Fmaj7', 'Cadd9'], bars: 2 },
  calm: { bpm: 72, prog: ['Dm9', 'Bbmaj7', 'Fmaj7', 'Cadd9'], bars: 2 },
  night: { bpm: 56, prog: ['Dm9', 'Gm9', 'Bbmaj7', 'A7sus'], bars: 2 },
  tense: { bpm: 64, prog: ['Dm', 'Dm', 'Bb', 'A'], bars: 2 },
  danger: { bpm: 96, prog: ['Dm', 'Bb', 'C', 'A'], bars: 1 },
}

let M = null
let volume = 0.5
let mood = null
// How hard the danger music plays, 0 (a pulse in the dark) to 1 (the whole
// band): the fight says (scenes/hordenight.js).
let force = 0.6
export function setIntensity(v) {
  force = Math.max(0, Math.min(1, +v || 0))
}
export const musicIntensity = () => force

export function initMusic() {
  const ctx = audioContext()
  if (!ctx || M) return
  const out = ctx.createGain()
  out.gain.value = 0
  out.connect(masterBus())
  // a hall made of decaying noise
  const verb = ctx.createConvolver()
  const len = Math.floor(ctx.sampleRate * 3.2)
  const ir = ctx.createBuffer(2, len, ctx.sampleRate)
  for (let c = 0; c < 2; c++) {
    const d = ir.getChannelData(c)
    for (let i = 0; i < len; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / len, 3.2)
  }
  verb.buffer = ir
  const wet = ctx.createGain()
  wet.gain.value = 0.55
  verb.connect(wet).connect(out)
  // a tape-ish echo for the plucks
  const echo = ctx.createDelay(2)
  const fb = ctx.createGain()
  fb.gain.value = 0.32
  const echoLp = ctx.createBiquadFilter()
  echoLp.type = 'lowpass'
  echoLp.frequency.value = 2200
  echo.connect(echoLp).connect(fb).connect(echo)
  const echoOut = ctx.createGain()
  echoOut.gain.value = 0.35
  echoLp.connect(echoOut).connect(out)
  echoOut.connect(verb)
  // one gain per mood, so moods crossfade
  const moodGain = {}
  for (const k of Object.keys(MOODS)) {
    const g = ctx.createGain()
    g.gain.value = 0
    g.connect(out)
    g.connect(verb)
    moodGain[k] = g
  }
  let noise = ctx.createBuffer(1, ctx.sampleRate, ctx.sampleRate)
  const nd = noise.getChannelData(0)
  for (let i = 0; i < nd.length; i++) nd[i] = Math.random() * 2 - 1
  M = { ctx, out, verb, echo, moodGain, noise, step: 0, next: 0, chord: 0, cur: null, drone: null }
  setMusicVolume(volume)
  setInterval(tick, 90)
  // a mood asked for before the sound could start plays now
  const m = mood
  mood = null
  if (m) setMood(m)
}

export function setMusicVolume(v) {
  volume = Math.max(0, Math.min(1, +v || 0))
  if (M) M.out.gain.setTargetAtTime(volume * 1.1, M.ctx.currentTime, 0.4)
}
export const musicVolume = () => volume

export function setMood(m) {
  if (!MOODS[m] || m === mood) return
  mood = m
  if (!M) return
  const t = M.ctx.currentTime
  for (const [k, g] of Object.entries(M.moodGain)) {
    g.gain.cancelScheduledValues(t)
    g.gain.setTargetAtTime(k === m ? 1 : 0, t, k === m ? 1.2 : 0.9)
  }
  // start the new mood on the next beat, from the top of its progression
  M.cur = m
  M.step = 0
  M.chord = 0
  M.next = Math.max(M.next, t + 0.1)
  setDrone(m)
}

// ---------------------------------------------------------------- the clock
function tick() {
  if (!M || !M.cur || M.ctx.state !== 'running') return
  const ahead = M.ctx.currentTime + 0.25
  if (M.next < M.ctx.currentTime - 0.5) M.next = M.ctx.currentTime + 0.05
  while (M.next < ahead) {
    const D = MOODS[M.cur]
    const s16 = 60 / (D.bpm + (M.cur === 'danger' ? Math.round((force - 0.4) * 5) * 4 : 0)) / 4
    play(M.cur, M.step, M.next, s16)
    M.step++
    M.next += s16
  }
}

// One sixteenth of the current mood.
function play(m, step, t, s16) {
  const D = MOODS[m]
  const g = M.moodGain[m]
  const barSteps = 16
  const chordSteps = barSteps * D.bars
  const inChord = step % chordSteps
  if (inChord === 0) M.chord = Math.floor(step / chordSteps) % D.prog.length
  const notes = CH[D.prog[M.chord]]
  const R = Math.random
  if (m === 'menu' || m === 'calm' || m === 'night') {
    if (inChord === 0) pad(notes.slice(1), t, chordSteps * s16, g, m === 'night' ? 0.55 : 1, m === 'night' ? 0.05 : 0.055)
    if (m === 'menu' && step % 4 === 0 && R() < 0.3) piano(midi(PENTA[Math.floor(R() * PENTA.length)]), t, g, 0.08)
    if (m === 'calm' && step % 2 === 0 && R() < 0.38) pluck(midi(PENTA[Math.floor(R() * 6)] - (R() < 0.3 ? 12 : 0)), t, g, 0.07)
    if (m === 'calm' && inChord === 0) pluck(midi(notes[0] + 12), t, g, 0.06)
    if (m === 'night' && step % 8 === 0 && R() < 0.22) bell(midi(PENTA[3 + Math.floor(R() * 5)]), t, g, 0.045)
  } else if (m === 'tense') {
    // heartbeat on one, a ghost of it just after
    if (step % 16 === 0) drum(t, g, 0.32, 60)
    if (step % 16 === 3) drum(t, g, 0.16, 56)
    if (inChord === 0) pad([notes[1], notes[3]], t, chordSteps * s16, g, 0.4, 0.04)
    if (step % 8 === 4 && R() < 0.3) glass(midi([86, 87, 89, 93][Math.floor(R() * 4)]), t, g, 0.025)
  } else if (m === 'danger') {
    // a taiko figure, a string ostinato in sixteenths, brass swells
    const pat = [1, 0, 0, 0.5, 0, 0, 1, 0, 0.7, 0, 0.5, 0, 1, 0, 0.6, 0.4]
    const at = step % 16
    const k = pat[at]
    const root = notes[0] + 12
    const f = force
    if (f < 0.2) {
      // a breather: the heart, and one held note
      if (at === 0) drum(t, g, 0.34, 54)
      if (at === 3) drum(t, g, 0.18, 50)
      if (inChord === 0) pad([notes[1], notes[3]], t, D.bars * barSteps * s16, g, 0.5, 0.045)
      return
    }
    // the drums come in first, then the strings under them, then the brass
    if (k && (f > 0.34 || k > 0.6)) drum(t, g, (0.34 + 0.28 * f) * k, k > 0.9 ? 52 : 74)
    if (f > 0.3 && (f > 0.5 || step % 2 === 0)) strings(midi(step % 4 === 2 ? root + 12 : root), t, s16 * 0.9, g, (step % 4 === 0 ? 0.09 : 0.055) * (0.55 + 0.6 * f))
    if (inChord === 0) swell(notes.slice(1, 4), t, D.bars * barSteps * s16, g, 0.02 + 0.045 * f)
    // it is going badly: a second line climbing over the first
    if (f > 0.66 && step % 2 === 1) strings(midi(root + [24, 27, 31, 27][Math.floor(step / 2) % 4]), t, s16 * 0.8, g, 0.045 * f)
    if (f > 0.66 && (at === 4 || at === 12)) snare(t, g, 0.2 * f)
    // the very worst of it: rolls, and the brass an octave up
    if (f > 0.84) {
      if (at >= 12) drum(t, g, 0.12 + (at - 12) * 0.07, 96)
      if (inChord === 0) swell(notes.slice(2, 5).map((n) => n + 12), t, D.bars * barSteps * s16, g, 0.035)
    }
  }
}

// ---------------------------------------------------------------- the band
function env(g, t, a, peak, dur, rel) {
  g.gain.setValueAtTime(0.0001, t)
  g.gain.exponentialRampToValueAtTime(peak, t + a)
  g.gain.setValueAtTime(peak, t + Math.max(a, dur))
  g.gain.exponentialRampToValueAtTime(0.0001, t + Math.max(a, dur) + rel)
}
// Warm pad: two detuned saws per note through a soft low-pass.
function pad(notes, t, dur, dest, bright = 1, gain = 0.05) {
  const { ctx } = M
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.value = 700 * bright + 200
  f.Q.value = 0.4
  const g = ctx.createGain()
  env(g, t, 1.6, gain, dur - 0.4, 2.6)
  f.connect(g).connect(dest)
  for (const n of notes)
    for (const det of [-7, 6]) {
      const o = ctx.createOscillator()
      o.type = 'sawtooth'
      o.frequency.value = midi(n)
      o.detune.value = det
      o.connect(f)
      o.start(t)
      o.stop(t + dur + 3)
    }
}
// A soft piano-ish note: triangle and sine an octave up, quick strike, long fade.
function piano(freq, t, dest, gain) {
  const { ctx } = M
  const g = ctx.createGain()
  env(g, t, 0.006, gain, 0.05, 2.4)
  g.connect(dest)
  g.connect(M.echo)
  for (const [mul, type, k] of [[1, 'triangle', 1], [2, 'sine', 0.3]]) {
    const o = ctx.createOscillator()
    o.type = type
    o.frequency.value = freq * mul
    const og = ctx.createGain()
    og.gain.value = k
    o.connect(og).connect(g)
    o.start(t)
    o.stop(t + 2.6)
  }
}
// A plucked string: bright attack, darkening as it fades.
function pluck(freq, t, dest, gain) {
  const { ctx } = M
  const o = ctx.createOscillator()
  o.type = 'triangle'
  o.frequency.value = freq
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.setValueAtTime(3200, t)
  f.frequency.exponentialRampToValueAtTime(500, t + 0.8)
  const g = ctx.createGain()
  env(g, t, 0.004, gain, 0.02, 1.2)
  o.connect(f).connect(g).connect(dest)
  g.connect(M.echo)
  o.start(t)
  o.stop(t + 1.4)
}
// A distant bell: a tone and an inharmonic partial, slow fade.
function bell(freq, t, dest, gain) {
  const { ctx } = M
  for (const [mul, k, rel] of [[1, 1, 3.5], [2.76, 0.4, 1.6], [5.4, 0.15, 0.8]]) {
    const o = ctx.createOscillator()
    o.frequency.value = freq * mul
    const g = ctx.createGain()
    env(g, t, 0.005, gain * k, 0.01, rel)
    o.connect(g).connect(dest)
    o.start(t)
    o.stop(t + rel + 0.1)
  }
}
// A glassy high note for the tension: sine with a slow vibrato.
function glass(freq, t, dest, gain) {
  const { ctx } = M
  const o = ctx.createOscillator()
  o.frequency.value = freq
  const lfo = ctx.createOscillator()
  lfo.frequency.value = 5
  const lg = ctx.createGain()
  lg.gain.value = freq * 0.004
  lfo.connect(lg).connect(o.frequency)
  const g = ctx.createGain()
  env(g, t, 0.4, gain, 0.6, 1.8)
  o.connect(g).connect(dest)
  o.start(t)
  lfo.start(t)
  o.stop(t + 3)
  lfo.stop(t + 3)
}
// A big drum: a falling sine for the body, a burst of noise for the skin.
function drum(t, dest, gain, pitch = 60) {
  const { ctx } = M
  const o = ctx.createOscillator()
  o.frequency.setValueAtTime(pitch * 2.2, t)
  o.frequency.exponentialRampToValueAtTime(pitch * 0.7, t + 0.35)
  const g = ctx.createGain()
  env(g, t, 0.003, gain, 0.02, 0.5)
  o.connect(g).connect(dest)
  o.start(t)
  o.stop(t + 0.6)
  const n = ctx.createBufferSource()
  n.buffer = M.noise
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.value = 420
  const ng = ctx.createGain()
  env(ng, t, 0.002, gain * 0.5, 0.01, 0.16)
  n.connect(f).connect(ng).connect(dest)
  n.start(t)
  n.stop(t + 0.3)
}
// The crack on the back beat: noise with a little body.
function snare(t, dest, gain) {
  const { ctx } = M
  const n = ctx.createBufferSource()
  n.buffer = M.noise
  const f = ctx.createBiquadFilter()
  f.type = 'bandpass'
  f.frequency.value = 1900
  f.Q.value = 0.6
  const g = ctx.createGain()
  env(g, t, 0.002, gain, 0.01, 0.14)
  n.connect(f).connect(g).connect(dest)
  n.start(t)
  n.stop(t + 0.25)
}
// A short bowed string for the ostinato.
function strings(freq, t, dur, dest, gain) {
  const { ctx } = M
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.value = 1400
  const g = ctx.createGain()
  env(g, t, 0.015, gain, dur * 0.6, 0.12)
  f.connect(g).connect(dest)
  for (const det of [-8, 7]) {
    const o = ctx.createOscillator()
    o.type = 'sawtooth'
    o.frequency.value = freq
    o.detune.value = det
    o.connect(f)
    o.start(t)
    o.stop(t + dur + 0.3)
  }
}
// A brass-ish swell: saws through a filter that opens and closes.
function swell(notes, t, dur, dest, gain) {
  const { ctx } = M
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.setValueAtTime(260, t)
  f.frequency.exponentialRampToValueAtTime(1800, t + dur * 0.55)
  f.frequency.exponentialRampToValueAtTime(300, t + dur)
  const g = ctx.createGain()
  env(g, t, dur * 0.45, gain, dur * 0.5, dur * 0.4)
  f.connect(g).connect(dest)
  for (const n of notes) {
    const o = ctx.createOscillator()
    o.type = 'sawtooth'
    o.frequency.value = midi(n)
    o.connect(f)
    o.start(t)
    o.stop(t + dur * 1.5)
  }
}
// A low drone under the darker moods, held for as long as the mood lasts.
function setDrone(m) {
  const { ctx } = M
  const t = ctx.currentTime
  if (M.drone) {
    const d = M.drone
    d.g.gain.setTargetAtTime(0.0001, t, 0.8)
    setTimeout(() => d.oscs.forEach((o) => o.stop()), 4000)
    M.drone = null
  }
  if (m !== 'night' && m !== 'tense') return
  const g = ctx.createGain()
  g.gain.value = 0.0001
  g.gain.setTargetAtTime(m === 'tense' ? 0.07 : 0.045, t, 1.5)
  const f = ctx.createBiquadFilter()
  f.type = 'lowpass'
  f.frequency.value = 260
  const lfo = ctx.createOscillator()
  lfo.frequency.value = 0.09
  const lg = ctx.createGain()
  lg.gain.value = 90
  lfo.connect(lg).connect(f.frequency)
  f.connect(g).connect(M.moodGain[m])
  const oscs = [lfo]
  for (const [n, type] of [[26, 'sawtooth'], [38, 'sine'], [45, 'sine']]) {
    const o = ctx.createOscillator()
    o.type = type
    o.frequency.value = midi(n)
    o.connect(f)
    o.start(t)
    oscs.push(o)
  }
  lfo.start(t)
  M.drone = { g, oscs }
}
