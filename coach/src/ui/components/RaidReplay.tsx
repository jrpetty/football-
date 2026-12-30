// HUNGER: the raid replay under the recap's map. Your health over the raid as a line, the moments on it, and a
// slider (or Play) that moves through it while the map shows where you were. All from numbers noted while it watched.

import { useEffect, useState } from 'react'
import { clockText, healthAt, momentText, replayNotes, type Moment, type MomentKind, type Replay } from '../../core/hunger/replay.ts'
import '../raidRecap.css'

const W = 600
const H = 120
const TONE: Readonly<Record<MomentKind, 'bad' | 'warn' | 'good' | 'plain'>> = { hit: 'bad', bleeding: 'bad', poisoned: 'bad', maimed: 'bad', armour: 'warn', empty: 'warn', healed: 'good', balloon: 'good', kill: 'good', item: 'plain', place: 'plain', gun: 'plain' }
/** A whole raid plays in about this long. */
const PLAY_MS = 20_000
const FEW = 8

export function RaidReplay({ r, outcome, t, onTime }: { r: Replay; outcome: 'extracted' | 'died'; t: number | null; onTime: (t: number) => void }) {
  const [playing, setPlaying] = useState(false)
  const [all, setAll] = useState(false)
  const at = t ?? r.secs
  useEffect(() => {
    if (!playing) return
    const step = Math.max(1, r.secs / (PLAY_MS / 100))
    let now = at >= r.secs ? 0 : at
    const id = setInterval(() => {
      now = Math.min(r.secs, now + step)
      onTime(Math.round(now))
      if (now >= r.secs) setPlaying(false)
    }, 100)
    return () => clearInterval(id)
  }, [playing])

  const x = (s: number) => (s / Math.max(1, r.secs)) * W
  const y = (p: number) => H - (p / 100) * H
  const pts = r.rough ? r.health.flatMap(([s, p], i) => (i ? [`${x(s)},${y(r.health[i - 1][1])}`, `${x(s)},${y(p)}`] : [`${x(s)},${y(p)}`])) : r.health.map(([s, p]) => `${x(s)},${y(p)}`)
  const line = r.health.length >= 2
  const pct = line ? healthAt(r, at) : null
  const notes = replayNotes(r, outcome)
  const big = (m: Moment) => m.k !== 'gun' && (m.k !== 'hit' || (m.n ?? 0) >= 20) && (m.k !== 'healed' || (m.n ?? 0) >= 25)
  const shown = all ? r.moments : r.moments.filter(big).slice(0, FEW)
  const near = [...r.moments].reverse().find((m) => m.t <= at && at - m.t <= Math.max(6, r.secs / 60))

  return (
    <section className="replay" aria-label="Raid replay">
      <div className="replay-head">
        <span className="qn-label">Replay</span>
        <span className="replay-now" aria-live="off">
          <b>{clockText(at)}</b>
          {pct !== null ? <span>{r.rough ? `health about ${pct}%` : `health ${pct}%`}</span> : null}
          {near ? <span className="muted">{momentText(near)}</span> : null}
        </span>
      </div>
      {line ? (
        <svg className="replay-chart" viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" role="img" aria-label={`Your health over ${clockText(r.secs)}. ${notes.join(' ')}`}>
          <line x1={0} x2={W} y1={y(50)} y2={y(50)} className="replay-half" />
          <polygon points={`${x(r.health[0][0])},${H} ${pts.join(' ')} ${x(r.health.at(-1)![0])},${H}`} className="replay-area" />
          <polyline points={pts.join(' ')} className="replay-line" />
          <line x1={x(at)} x2={x(at)} y1={0} y2={H} className="replay-cursor" />
        </svg>
      ) : null}
      <div className="replay-marks" aria-hidden>
        {r.moments.filter(big).map((m, i) => (
          <i key={i} className={`replay-dot replay-${TONE[m.k]}`} style={{ left: `${(m.t / Math.max(1, r.secs)) * 100}%` }} />
        ))}
      </div>
      <div className="replay-bar">
        <button type="button" className="btn sm" onClick={() => setPlaying(!playing)}>
          {playing ? 'Pause' : 'Play'}
        </button>
        <input type="range" min={0} max={r.secs} value={at} onChange={(e) => (setPlaying(false), onTime(Number(e.target.value)))} aria-label="Time in the raid" aria-valuetext={`${clockText(at)}${pct !== null ? `, health ${pct}%` : ''}`} />
        <span className="small muted">{clockText(r.secs)}</span>
      </div>
      {notes.length ? <p className="small replay-notes">{notes.join(' ')}</p> : null}
      {shown.length ? (
        <ul className="replay-list" aria-label="What happened when">
          {shown.map((m, i) => (
            <li key={i}>
              <button type="button" className="chip" onClick={() => (setPlaying(false), onTime(m.t))}>
                <i className={`replay-dot replay-${TONE[m.k]}`} aria-hidden /> {clockText(m.t)} {momentText(m)}
              </button>
            </li>
          ))}
          {r.moments.length > shown.length || all ? (
            <li>
              <button type="button" className="link-btn small" onClick={() => setAll(!all)}>
                {all ? 'Show fewer' : `Show all ${r.moments.length}`}
              </button>
            </li>
          ) : null}
        </ul>
      ) : null}
      {r.rough ? <p className="small muted">Rough: the AI’s readings in four steps, as the bar itself was not read this raid.</p> : null}
    </section>
  )
}
