// HUNGER expedition log on the Progress tab: how often you get out, on each map, what you bring out and
// lose, how long raids last, where they end most, and every expedition logged (with a note you can add).

import { useMemo, useState, useSyncExternalStore } from 'react'
import { isAtlasMap, levelOf } from '../../core/hunger/atlas.ts'
import { byMap, expeditionStats, hotspotLine, hotspots, itemCount, outTrend, placeOf, questNames, raidMinutes, statsLine, whereName, agoText, MAX_NOTE, type Expedition } from '../../core/hunger/expeditions.ts'
import type { Tab } from '../App.tsx'
import type { CoachSession } from '../session.ts'
import { Notice } from './common.tsx'
import { END_COLOURS } from './raidEnds.tsx'
import { deathsToFill, gunStats, killerStats, killStats } from '../../core/hunger/raidStats.ts'
import { RaidRecap } from './RaidRecap.tsx'
import { DeathReviewLine, MoneyCard, WeekCard } from './RaidInsights.tsx'
import { ShareCard } from './ShareCard.tsx'
import '../expeditions.css'

const pct = (x: number | null) => (x === null ? '–' : `${Math.round(x * 100)}%`)
const num = (x: number | null) => (x === null ? '–' : x >= 10 || Number.isInteger(x) ? String(Math.round(x)) : x.toFixed(1))
const PARTY = { 1: 'solo', 2: 'duo', 3: 'trio' } as const
const SHOW = 12

export function ExpeditionLog({ session, onTab }: { session: CoachSession; onTab: (t: Tab) => void }) {
  const state = useSyncExternalStore(session.subscribe, session.getState)
  const list = state.expeditions
  const atlases = state.atlases
  const atlasFor = useMemo(() => (m: string) => (isAtlasMap(m) ? (atlases[m] ?? null) : null), [atlases])
  const s = useMemo(() => expeditionStats(list), [list])
  const rows = useMemo(() => byMap(list), [list])
  const trend = useMemo(() => outTrend(list), [list])
  const [all, setAll] = useState(false)
  const [editing, setEditing] = useState<{ id: string; note: string } | null>(null)
  const [clearing, setClearing] = useState(false)
  const now = Date.now()
  const latest = [...list].reverse()
  const recent = all ? latest : latest.slice(0, SHOW)
  const dies = hotspotLine(list, 'died', atlasFor)
  const outs = hotspotLine(list, 'extracted', atlasFor)
  const guns = useMemo(() => gunStats(list), [list])
  const killers = useMemo(() => killerStats(list), [list])
  const kills = useMemo(() => killStats(list), [list])
  const toFill = useMemo(() => deathsToFill(list), [list])
  const [filling, setFilling] = useState<string | null>(null)
  const [said, setSaid] = useState('')
  const fillE = toFill.find((e) => e.id === filling) ?? (filling ? list.find((e) => e.id === filling) : undefined)

  return (
    <section className="panel hx" aria-labelledby="hx-h">
      <div className="panel-head">
        <h2 id="hx-h">Expeditions</h2>
        {list.length ? (
          <button type="button" className="btn sm" onClick={() => onTab('map')}>
            See where they ended
          </button>
        ) : null}
      </div>
      {!list.length ? (
        <p className="small muted hx-empty">{statsLine([])}</p>
      ) : (
        <>
          <div className="hx-stats" role="list" aria-label="Your expeditions in numbers">
            <Tile value={String(s.raids)} label={s.raids === 1 ? 'expedition logged' : 'expeditions logged'} sub={s.streak && s.streak.n >= 2 ? `${s.streak.n} ${s.streak.outcome === 'died' ? 'deaths' : 'out alive'} in a row` : null} />
            <Tile value={pct(s.outRate)} label="out alive" sub={`${s.out} of ${s.raids}`} />
            <Tile value={num(s.itemsOut)} label="items out per raid" sub={s.out ? 'when you got out' : 'no extractions yet'} />
            <Tile value={num(s.itemsLost)} label="items lost per death" sub={s.died ? `${s.died} ${s.died === 1 ? 'death' : 'deaths'}` : 'no deaths yet'} />
            <Tile value={s.minutes === null ? '–' : s.minutes < 1 ? '<1 min' : `${Math.round(s.minutes)} min`} label="a raid, on average" sub={s.timed ? `${s.timed} with the raid timer on` : 'start the raid timer to time them'} />
          </div>
          {trend || dies || outs ? (
            <ul className="hx-lines small">
              {trend ? (
                <li>
                  Out of {trend.last.out} of your last {trend.last.of}
                  {trend.before ? `; ${trend.before.out} of the ${trend.before.of} before that` : ''}.
                </li>
              ) : null}
              {dies ? <li>{dies}</li> : null}
              {outs ? <li>{outs}</li> : null}
            </ul>
          ) : null}
          {rows.length ? (
            <table className="table hx-table small">
              <caption className="sr-only">Each map</caption>
              <thead>
                <tr>
                  <th scope="col">Map</th>
                  <th scope="col">Raids</th>
                  <th scope="col">Out alive</th>
                  <th scope="col">Items out per raid</th>
                  <th scope="col">Lost per death</th>
                  <th scope="col">Dies most near</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => {
                  const top = hotspots(list.filter((e) => e.map === r.map), 'died', atlasFor)[0]
                  return (
                    <tr key={r.map}>
                      <th scope="row">{r.name}</th>
                      <td>{r.stats.raids}</td>
                      <td>
                        {pct(r.stats.outRate)} <span className="muted">({r.stats.out})</span>
                      </td>
                      <td>{num(r.stats.itemsOut)}</td>
                      <td>{num(r.stats.itemsLost)}</td>
                      <td>{top && top.n >= 2 ? `${top.label} (${top.n} of ${top.of})` : <span className="muted">{r.stats.died ? 'no place twice yet' : 'no deaths'}</span>}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          ) : null}
          {toFill.length ? (
            <div className="hx-fill">
              <h3 className="hx-h3">Fill in your deaths</h3>
              <p className="small muted">
                {toFill.length} {toFill.length === 1 ? 'death has' : 'deaths have'} no place or no cause yet. Two taps each: where on the map, and what killed you.
              </p>
              <div className="chips" role="group" aria-label="Deaths to fill in">
                {toFill.slice(0, 8).map((e) => (
                  <button key={e.id} type="button" className="chip" aria-pressed={filling === e.id} onClick={() => setFilling(filling === e.id ? null : e.id)}>
                    {whereName(e)} · {agoText(e.endedAt, now)}
                  </button>
                ))}
              </div>
              {fillE ? <RaidRecap state={state} session={session} e={fillE} say={setSaid} /> : null}
            </div>
          ) : null}
          {guns.length ? (
            <>
              <h3 className="hx-h3">Your guns</h3>
              <table className="table hx-table small">
                <caption className="sr-only">Each gun you took in</caption>
                <thead>
                  <tr>
                    <th scope="col">Gun</th>
                    <th scope="col">Raids</th>
                    <th scope="col">Out alive</th>
                    <th scope="col">Items out per raid</th>
                    <th scope="col">Seen using</th>
                  </tr>
                </thead>
                <tbody>
                  {guns.slice(0, 12).map((g) => (
                    <tr key={g.gun}>
                      <th scope="row">{g.gun}</th>
                      <td>{g.raids}</td>
                      <td>
                        {pct(g.outRate)} <span className="muted">({g.out})</span>
                      </td>
                      <td>{num(g.itemsOut)}</td>
                      <td>{g.used || <span className="muted">–</span>}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </>
          ) : null}
          <ShareCard state={state} session={session} />
          <WeekCard state={state} session={session} />
          <MoneyCard state={state} session={session} />
          <DeathReviewLine session={session} map={session.hungerMap()} />
          {kills.length ? (
            <>
              <h3 className="hx-h3">Player kills</h3>
              <table className="table hx-table small">
                <caption className="sr-only">Player kills by who got them</caption>
                <thead>
                  <tr>
                    <th scope="col">Who</th>
                    <th scope="col">Kills</th>
                    <th scope="col">Raids</th>
                    <th scope="col">Per raid</th>
                    <th scope="col">Best raid</th>
                  </tr>
                </thead>
                <tbody>
                  {kills.map((k) => (
                    <tr key={k.who}>
                      <th scope="row">{k.who}</th>
                      <td>{k.kills}</td>
                      <td>{k.raids}</td>
                      <td>{num(k.perRaid)}</td>
                      <td>{k.best}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </>
          ) : null}
          {killers.length ? (
            <p className="small hx-killers">
              <span className="qn-label">What kills you</span> {killers.slice(0, 5).map((k) => `${k.killer} ${k.n}`).join(' · ')}
            </p>
          ) : null}
          <h3 className="hx-h3">Latest</h3>
          <ul className="hx-list">
            {recent.map((e) => (
              <Row
                key={e.id}
                e={e}
                place={placeOf(e, atlasFor(e.map))}
                now={now}
                editing={editing?.id === e.id ? editing.note : null}
                onEdit={(note) => setEditing(note === null ? null : { id: e.id, note })}
                onSave={(note) => (session.editExpedition(e.id, { note }), setEditing(null))}
                onFlip={() => session.editExpedition(e.id, { outcome: e.outcome === 'died' ? 'extracted' : 'died' })}
                onRemove={() => session.removeExpedition(e.id)}
              />
            ))}
          </ul>
          <div className="btn-row">
            {list.length > SHOW ? (
              <button type="button" className="btn sm ghost" onClick={() => setAll(!all)}>
                {all ? `Show the latest ${SHOW}` : `Show all ${list.length}`}
              </button>
            ) : null}
            <button type="button" className="btn sm" onClick={() => void session.saveRecordsCsv().then((r) => setSaid(r.ok ? `Saved ${r.name ?? 'your records'}.` : (r.error ?? '')))}>
              Save as a spreadsheet
            </button>
            {clearing ? (
              <>
                <span className="small">Clear all {list.length} from the log?</span>
                <button type="button" className="btn sm danger" onClick={() => (session.clearExpeditions(), setClearing(false))}>
                  Clear the log
                </button>
                <button type="button" className="btn sm ghost" onClick={() => setClearing(false)}>
                  Keep it
                </button>
              </>
            ) : (
              <button type="button" className="btn sm ghost" onClick={() => setClearing(true)}>
                Clear the log…
              </button>
            )}
          </div>
        </>
      )}
      <p className="small hx-said" role="status">
        {said}
      </p>
      {list.length ? (
        <p className="small muted hx-how">
          Logged when you say "I extracted" or "I died" (add where: "I died at the mill"), or press Got out or Died on the Map tab or the Quests tab. The haul, the raid timer and the quests you tick go with it. Nothing is read from the game for it.
        </p>
      ) : null}
      {!state.expeditionsKept ? <Notice level="info">"Remember my games" is off (Settings → Memory): the expedition log is not saved, and lasts until you close the app.</Notice> : null}
    </section>
  )
}

function Tile({ value, label, sub }: { value: string; label: string; sub: string | null }) {
  return (
    <div className="hx-stat" role="listitem">
      <span className="hx-stat-value">{value}</span>
      <span className="hx-stat-label small">{label}</span>
      {sub ? <span className="hx-stat-sub small muted">{sub}</span> : null}
    </div>
  )
}

function Row(props: { e: Expedition; place: string | null; now: number; editing: string | null; onEdit: (note: string | null) => void; onSave: (note: string) => void; onFlip: () => void; onRemove: () => void }) {
  const { e, place, now, editing } = props
  const n = itemCount(e)
  const top = Object.entries(e.haul)
    .sort((a, b) => b[1] - a[1])
    .slice(0, 4)
  const mins = raidMinutes(e)
  const quests = questNames(e)
  const died = e.outcome === 'died'
  return (
    <li className={`hx-row ${died ? 'died' : 'out'}`}>
      <span className="hx-mark" style={{ background: END_COLOURS[e.outcome] }} aria-hidden="true">
        {died ? '✖' : '⇧'}
      </span>
      <div className="hx-body">
        <div className="hx-title">
          <b>{died ? 'Died' : 'Got out'}</b> on {whereName(e)}
          {place && !(e.level && place === levelOf(e.level)?.name) ? ` near ${place}` : ''}
          <span className="muted"> · {agoText(e.endedAt, now)}</span>
          <span className="muted"> · {new Date(e.endedAt).toLocaleString('en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</span>
        </div>
        <div className="small hx-what">
          {n ? (
            <>
              {n} {n === 1 ? 'item' : 'items'} {died ? 'lost' : 'brought out'}: {top.map(([k, c]) => `${k} ×${c}`).join(', ')}
              {Object.keys(e.haul).length > top.length ? ', …' : ''}
            </>
          ) : (
            <span className="muted">Nothing noted in the haul</span>
          )}
          {quests.length ? <> · ticked {quests.join(', ')}</> : null}
          {mins !== null ? <> · {Math.round(mins)} min</> : null}
          {e.party ? <> · {PARTY[e.party]}</> : null}
        </div>
        {editing !== null ? (
          <form
            className="hx-note-form"
            onSubmit={(ev) => {
              ev.preventDefault()
              props.onSave(editing)
            }}
          >
            <input className="sm" value={editing} maxLength={MAX_NOTE} onChange={(ev) => props.onEdit(ev.target.value)} aria-label="Expedition note" placeholder="What happened (a trio at the mill, out of ammo…)" autoFocus />
            <button type="submit" className="btn sm primary">
              Save
            </button>
            <button type="button" className="btn sm ghost" onClick={() => props.onEdit(null)}>
              Cancel
            </button>
          </form>
        ) : e.note ? (
          <div className="small hx-note">“{e.note}”</div>
        ) : null}
      </div>
      <div className="hx-actions">
        <button type="button" className="link-btn small" onClick={() => props.onEdit(e.note ?? '')} aria-label={`Note on the expedition ${died ? 'died' : 'got out'} ${agoText(e.endedAt, now)}`}>
          Note
        </button>
        <button type="button" className="link-btn small" onClick={props.onFlip} title={died ? 'Logged as a death by mistake: make it got out' : 'Logged as got out by mistake: make it a death'}>
          {died ? 'Mark as got out' : 'Mark as died'}
        </button>
        <button type="button" className="link-btn small" onClick={props.onRemove} aria-label={`Remove the expedition ${died ? 'died' : 'got out'} ${agoText(e.endedAt, now)} from the log`}>
          Remove
        </button>
      </div>
    </li>
  )
}
