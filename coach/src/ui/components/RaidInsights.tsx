// HUNGER: what your raids add up to. Before a raid, the map briefing (bosses and how to beat them, where you die,
// where you get out) and your quests split over raids. After, the death review with a way round, the money
// tracker (worth over time, per hour, best map and way out) and the week against the week before.

import { useState } from 'react'
import { moneyText } from '../../core/hunger/catalogue.ts'
import type { CoachSession, SessionState } from '../session.ts'

const coin = (c: number) => moneyText(Math.round(c)) || '0 copper'
const plural = (n: number, w: string) => `${n} ${w}${n === 1 ? '' : 's'}`

/** Before a raid: the map you picked, in one card. */
export function MapBriefingCard({ session, map }: { session: CoachSession; map: string }) {
  const b = session.briefing(map)
  const notes = session.notesLine(map)
  if (!b.bosses.length && !b.raids && !notes) return null
  return (
    <div className="ri ri-brief" aria-label={`Briefing: ${b.name}`}>
      <span className="qn-label">Briefing · {b.name}</span>
      {b.bosses.length ? (
        <ul className="ri-list small">
          {b.bosses.map((x) => (
            <li key={x.name}>
              <b>{x.name}</b>
              {x.near ? <span className="muted"> near {x.near}</span> : null}
              {x.tip ? <>: {x.tip}</> : null}
            </li>
          ))}
        </ul>
      ) : null}
      {b.raids ? (
        <p className="small ri-line">
          You got out of {b.out} of {plural(b.raids, 'raid')} here.
          {b.dieNear[0] ? ` You die most near ${b.dieNear[0].place} (${b.dieNear[0].n} of ${b.dieNear[0].of}).` : ''}
          {b.outNear[0] ? ` You get out most near ${b.outNear[0].place} (${b.outNear[0].n}).` : ''}
          {b.killers[0] ? ` ${b.killers[0].killer} killed you most here (${b.killers[0].n}).` : ''}
        </p>
      ) : (
        <p className="small muted ri-line">No raids logged here yet: your death and way-out spots show after a few.</p>
      )}
      {notes ? <p className="small ri-line">{notes}</p> : null}
    </div>
  )
}

/** Before a raid: the quests you are on, split into raids by map. */
export function QuestRaidsCard({ session, pick }: { session: CoachSession; pick: (id: string) => void }) {
  const [open, setOpen] = useState(false)
  if (!open)
    return (
      <button type="button" className="btn sm ghost" onClick={() => setOpen(true)} title="Which quests to do on which map, raid by raid">
        Plan my quests over raids
      </button>
    )
  const r = session.questRaidPlan()
  return (
    <div className="ri ri-quests" aria-label="Your quests over several raids">
      <div className="ri-head">
        <span className="qn-label">Your quests, raid by raid</span>
        <button type="button" className="btn sm ghost" onClick={() => setOpen(false)} aria-label="Hide the quest plan">
          ✕
        </button>
      </div>
      {r.raids.length ? (
        <ol className="ri-list small">
          {r.raids.map((x, i) => (
            <li key={`${x.map}-${i}`}>
              <b>{x.mapName}</b>: {x.names.join(', ')}
              {x.totalMin ? <span className="muted"> (about {Math.round(x.totalMin)} min)</span> : null}{' '}
              <button type="button" className="link-btn" onClick={() => pick(x.map)}>
                Pick this map
              </button>
            </li>
          ))}
        </ol>
      ) : (
        <p className="small muted">Press “I’m on it” on some quests first.</p>
      )}
      {r.elsewhere.length ? <p className="small muted">Not planned yet: {r.elsewhere.join(', ')}.</p> : null}
    </div>
  )
}

/** After a death (and on Progress): where your deaths bunch up, with a way round on the map. */
export function DeathReviewLine({ session, map }: { session: CoachSession; map: string }) {
  const r = session.deathReviewFor(map)
  const [said, setSaid] = useState('')
  if (!r) return null
  return (
    <div className="ri ri-deaths">
      <p className="small ri-line">{r.text}</p>
      <div className="btn-row">
        <button type="button" className="btn sm" onClick={() => setSaid(session.showDeathReview(map))}>
          Show a way round on the map
        </button>
        {said ? (
          <span className="small muted" role="status">
            {said.includes('drawn') ? 'Drawn on the map.' : said}
          </span>
        ) : null}
      </div>
    </div>
  )
}

/** Your stash's worth after each raid, as a line (one series; points carry their value as a tooltip). */
function WorthChart({ points }: { points: readonly { at: number; worth: number }[] }) {
  const W = 320
  const H = 90
  const max = Math.max(...points.map((p) => p.worth), 1)
  const xs = (i: number) => 6 + (i * (W - 12)) / Math.max(1, points.length - 1)
  const ys = (v: number) => H - 6 - (v / max) * (H - 18)
  const line = points.map((p, i) => `${xs(i)},${ys(p.worth)}`).join(' ')
  return (
    <figure className="ri-chart">
      <svg viewBox={`0 0 ${W} ${H}`} role="img" aria-label={`Stash worth over your last ${points.length} raids: from ${coin(points[0]!.worth)} to ${coin(points[points.length - 1]!.worth)}`}>
        <line x1={6} x2={W - 6} y1={H - 6} y2={H - 6} className="ri-axis" />
        <polyline points={line} className="ri-line-mark" />
        {points.map((p, i) => (
          <circle key={i} cx={xs(i)} cy={ys(p.worth)} r={4} className="ri-dot">
            <title>{`${new Date(p.at).toLocaleDateString()}: ${coin(p.worth)}`}</title>
          </circle>
        ))}
      </svg>
      <figcaption className="small muted">
        Stash worth after each raid · now {coin(points[points.length - 1]!.worth)} (top {coin(max)})
      </figcaption>
    </figure>
  )
}

/** Progress: the money side of your raids. */
export function MoneyCard({ state, session }: { state: SessionState; session: CoachSession }) {
  void state.expeditions
  const m = session.money()
  if (!m.priced && m.stash.length < 2) return null
  const bestMap = m.byMap[0]
  const bestOut = m.byWayOut[0]
  return (
    <div className="ri ri-money" aria-label="Money">
      <h3 className="hx-h3">Money</h3>
      <ul className="ri-list small">
        <li>
          Brought out {coin(m.earned)}; lost {coin(m.lost)} on deaths.
        </li>
        {m.perHour !== null ? <li>About {coin(m.perHour)} an hour (timed raids).</li> : <li className="muted">Start the raid timer to see money per hour.</li>}
        {bestMap ? (
          <li>
            Best map: {bestMap.key}, {coin(bestMap.perRaid)} a raid{bestMap.perHour !== null ? `, ${coin(bestMap.perHour)} an hour` : ''}.
          </li>
        ) : null}
        {bestOut ? (
          <li>
            Best way out: near {bestOut.key}, {coin(bestOut.perRaid)} a raid ({plural(bestOut.raids, 'raid')}).
          </li>
        ) : null}
      </ul>
      {m.stash.length >= 2 ? <WorthChart points={m.stash.slice(-30)} /> : null}
    </div>
  )
}

/** Progress: this week against the week before. */
export function WeekCard({ state, session }: { state: SessionState; session: CoachSession }) {
  void state.expeditions
  const w = session.week()
  if (!w.week.raids && !w.before.raids) return null
  const rate = (n: { raids: number; out: number }) => (n.raids ? `${Math.round((n.out / n.raids) * 100)}%` : '–')
  return (
    <div className="ri ri-week" aria-label="Your week">
      <h3 className="hx-h3">
        Your week{w.trend ? <span className={`ri-trend ri-${w.trend}`}> · {w.trend === 'better' ? 'getting better' : w.trend === 'worse' ? 'a harder week' : 'about the same'}</span> : null}
      </h3>
      <table className="table small ri-table">
        <thead>
          <tr>
            <th scope="col" />
            <th scope="col">This week</th>
            <th scope="col">Week before</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <th scope="row">Raids</th>
            <td>{w.week.raids}</td>
            <td>{w.before.raids}</td>
          </tr>
          <tr>
            <th scope="row">Got out</th>
            <td>{rate(w.week)}</td>
            <td>{rate(w.before)}</td>
          </tr>
          <tr>
            <th scope="row">Brought out</th>
            <td>{coin(w.week.earned)}</td>
            <td>{coin(w.before.earned)}</td>
          </tr>
          {w.week.kills.map((k) => (
            <tr key={k.who}>
              <th scope="row">{k.who === 'You' ? 'Your' : `${k.who}’s`} kills a raid</th>
              <td>{k.perRaid.toFixed(1)}</td>
              <td>{w.before.kills.find((b) => b.who === k.who)?.perRaid.toFixed(1) ?? '–'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {w.bestGun || w.bestMap ? (
        <p className="small ri-line">
          {w.bestGun ? `Best gun: ${w.bestGun}. ` : ''}
          {w.bestMap ? `Best map: ${w.bestMap}.` : ''}
        </p>
      ) : null}
    </div>
  )
}
