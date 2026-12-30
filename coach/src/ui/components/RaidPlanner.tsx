// HUNGER: the Map tab's Plan tab, for between raids. Tick quests with objectives on this map and get one
// route through them that fits the raid time, from a spawn (or where you are) to a balloon, drawn on the
// map, with a packing list: the keys and quest items to bring, what to find on the way and what to leave in
// the stash. The packing list follows the stash as it changes; the route stays until it is planned again.

import { useMemo, useState } from 'react'
import { roundM, type Atlas, type AtlasMapId } from '../../core/hunger/atlas.ts'
import { questById, type Quest } from '../../core/hunger/quests.ts'
import { packingFor, plannableQuests, spawnPoints, SPARE_MIN, type PackItem } from '../../core/hunger/raidPlan.ts'
import { minText } from '../../core/hunger/routes.ts'
import type { CoachSession, SessionState } from '../session.ts'
import '../raidPlanner.css'

interface Props {
  readonly session: CoachSession
  readonly state: SessionState
  readonly atlas: Atlas
  readonly map: AtlasMapId
  /** The player has put themselves on this map. */
  readonly placed: boolean
  /** The raid length field (shared with the Raid tab's timer) and the minutes left when the timer runs. */
  readonly minutes: string
  readonly onMinutes: (v: string) => void
  readonly left: number | null
  /** What the plan said (for the map's note line). */
  readonly onSaid: (text: string) => void
}

const plural = (n: number, w: string) => `${n} ${w}${n === 1 ? '' : 's'}`

export function RaidPlanner({ session, state, atlas, map, placed, minutes, onMinutes, left, onSaid }: Props) {
  const book = state.stash
  const list = useMemo(() => plannableQuests(atlas, book), [atlas, book])
  const spawns = useMemo(() => spawnPoints(atlas), [atlas])
  const last = state.raidPlan?.map === map ? state.raidPlan : null
  const [picks, setPicks] = useState<ReadonlySet<string>>(() => new Set(last?.picks ?? list.filter((p) => p.state === 'active').map((p) => p.quest.id)))
  const [start, setStart] = useState(() => last?.start ?? 'best')
  const [said, setSaid] = useState<string | null>(null)
  const timed = left !== null && left > 0
  const shown = list.filter((p) => picks.has(p.quest.id)).length

  // The packing list from the stash as it is now (the route as planned).
  const pack = useMemo(() => (last ? packingFor(atlas, last.plan.ids.map((id) => questById(id)).filter((q): q is Quest => !!q), book) : null), [last, atlas, book])

  const toggle = (id: string, on: boolean) =>
    setPicks((s) => {
      const next = new Set(s)
      if (on) next.add(id)
      else next.delete(id)
      return next
    })
  const plan = () => {
    const text = session.planRaid(map, [...picks].filter((id) => list.some((p) => p.quest.id === id)), start, timed ? left! : Number(minutes) || 25)
    setSaid(text)
    onSaid(text)
  }

  return (
    <div className="hm-panel rp" role="tabpanel" aria-label="Plan">
      <div className="hm-block">
        <h3>Plan a raid</h3>
        <p className="small muted">Tick the quests for this raid: one route through them that fits the raid time, from a spawn to a balloon, and what to pack.</p>
        {list.length ? (
          <fieldset className="rp-quests">
            <legend className="small">
              Quests with objectives on {atlas.name}{' '}
              <button type="button" className="link-btn" onClick={() => setPicks(new Set(list.map((p) => p.quest.id)))}>
                Tick all
              </button>{' '}
              ·{' '}
              <button type="button" className="link-btn" onClick={() => setPicks(new Set())}>
                None
              </button>
            </legend>
            {list.map((p) => (
              <label key={p.quest.id} className="rp-quest">
                <input type="checkbox" checked={picks.has(p.quest.id)} onChange={(e) => toggle(p.quest.id, e.target.checked)} />
                <span className="rp-q-name">{p.quest.name}</span>
                <span className="small muted">
                  {plural(p.spots.length, 'spot')}
                  {p.state === 'active' ? ' · on it' : ''}
                  {p.quest.type !== 'story' ? ` · ${p.quest.type}` : ''}
                </span>
              </label>
            ))}
          </fieldset>
        ) : (
          <p className="small">No quest you are on, and no open quest, has an objective on {atlas.name}. Press “I’m on it” on a quest in Quests &amp; stash, or try another map.</p>
        )}
        <div className="rp-opts">
          <label className="small rp-field">
            Start
            <select value={start} onChange={(e) => setStart(e.target.value)} aria-label="Where the raid starts">
              <option value="best">The best spawn for this plan</option>
              {placed || start === 'here' ? <option value="here">Where you are now</option> : null}
              {spawns.map((s) => (
                <option key={s.key} value={s.key}>
                  {s.label}
                </option>
              ))}
            </select>
          </label>
          {timed ? (
            <span className="small">Fitted to the {Math.floor(left!)} min left on the raid timer.</span>
          ) : (
            <label className="small rp-field">
              <input className="sm" type="number" min={1} max={120} value={minutes} onChange={(e) => onMinutes(e.target.value)} style={{ width: 56 }} aria-label="Raid length in minutes" /> min raid
            </label>
          )}
        </div>
        <div className="btn-row">
          <button type="button" className="btn sm primary" disabled={!shown} onClick={plan}>
            Plan the raid
          </button>
          {last ? (
            <button type="button" className="btn sm ghost" onClick={() => (session.clearRaidPlan(), setSaid(null))}>
              Clear the plan
            </button>
          ) : null}
        </div>
        {said && said !== last?.text ? <p className="small rp-said">{said}</p> : null}
      </div>

      {last ? (
        <>
          <div className="hm-block rp-route">
            <h3>The route</h3>
            <p className={`small rp-fit${last.plan.fits ? '' : ' warn-text'}`}>
              {last.plan.fits
                ? `About ${Math.round(last.plan.totalMin)} min of your ${Math.round(last.plan.raidMin)} (${Math.max(SPARE_MIN, Math.round(last.plan.raidMin - last.plan.totalMin))} min to spare).`
                : `About ${Math.round(last.plan.totalMin)} min: more than your ${Math.round(last.plan.raidMin)}-minute raid, even with one quest.`}
            </p>
            <p className="small rp-start">From {last.plan.startLabel}:</p>
            <ol className="rp-stops small">
              {last.plan.stops.map((s, i) => (
                <li key={i}>
                  <b>{s.place}</b>
                  {s.u ? ' (below ground)' : ''}: {s.quests.map((q) => (q.what ? `${q.name} (${q.what})` : q.name)).join('; ')}{' '}
                  <span className="muted">
                    · {roundM(s.path.metres)} m, {minText(s.path.minutes)}
                  </span>
                  {s.doors.length ? <span className="rp-door"> · locked door: {s.doors.join(', ')}</span> : null}
                </li>
              ))}
            </ol>
            {last.plan.extract ? (
              <p className="small rp-out">
                Then out: {last.plan.extract.label}, {roundM(last.plan.extract.path.metres)} m ({minText(last.plan.extract.path.minutes)}), and the 30-second countdown.
              </p>
            ) : null}
            {last.plan.left.length ? (
              <p className="small rp-left">
                <b>Left out to fit:</b> {last.plan.left.map((l) => `${l.name} (about ${Math.max(1, Math.round(l.moreMin))} min more)`).join(', ')}. Untick another quest, or plan a longer raid, to make room.
              </p>
            ) : null}
            <p className="small muted">
              Spawns are random: if you land somewhere else, start with the stop nearest you.
              {last.plan.balloonsKnown ? '' : ' Only some balloons are up each expedition: mark the ones that are up on the Raid tab and plan again.'}
            </p>
          </div>

          {pack ? (
            <div className="hm-block rp-pack">
              <h3>Packing list</h3>
              {pack.keys.length || pack.bring.length ? (
                <>
                  <h4>Bring</h4>
                  <ul>
                    {[...pack.keys, ...pack.bring].map((r) => (
                      <PackRow key={r.item} r={r} />
                    ))}
                  </ul>
                </>
              ) : null}
              {pack.carry.length ? (
                <>
                  <h4>Take what the quest gives you</h4>
                  <ul>
                    {pack.carry.map((c) => (
                      <li key={c.text}>
                        {c.text} <span className="muted">({c.quest})</span>
                      </li>
                    ))}
                  </ul>
                </>
              ) : null}
              {pack.find.length ? (
                <>
                  <h4>Find on the way</h4>
                  <ul>
                    {pack.find.map((r) => (
                      <li key={r.item}>
                        {r.need - r.have} × {r.item}{' '}
                        <span className="muted">
                          for {r.for.join(', ')}
                          {r.have ? ` (you have ${r.have} of ${r.need})` : ''}
                        </span>
                      </li>
                    ))}
                  </ul>
                </>
              ) : null}
              {pack.leave.length ? (
                <>
                  <h4>Leave in the stash</h4>
                  <ul>
                    {pack.leave.map((l) => (
                      <li key={l.item}>
                        {l.have} × {l.item} <span className="muted">{l.why}</span>
                      </li>
                    ))}
                  </ul>
                </>
              ) : null}
              {!pack.keys.length && !pack.bring.length && !pack.carry.length && !pack.find.length && !pack.leave.length ? <p className="small muted">Nothing to bring for these quests, and nothing in your stash to keep back.</p> : null}
              <p className="small muted">From your stash on the Quests &amp; stash tab: it follows what you tell me you have.</p>
            </div>
          ) : null}
        </>
      ) : null}
    </div>
  )
}

function PackRow({ r }: { r: PackItem }) {
  const short = r.have < r.need
  return (
    <li className={short ? 'rp-short' : undefined}>
      {r.need} × {r.item} <span className="muted">for {r.for.join(', ')}</span>
      <span className={short ? 'rp-need' : 'muted'}> · {short ? (r.have ? `you have ${r.have}` : 'you have none') : 'in your stash'}</span>
    </li>
  )
}
