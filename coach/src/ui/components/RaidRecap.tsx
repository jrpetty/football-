// HUNGER: the raid recap card, shown after each raid on the Main screen. Where you went (the places you were put
// on the map), where it ended (tap the map when it is not known), what killed you (one tap), the guns you took in
// and were seen using, what you brought out or lost and about what it was worth, quests ticked, and one tip from
// your own records. Everything is kept in your raid records when "Keep my raid records" is on.

import { soundLine } from '../../core/sound/detector.ts'
import { useId, useMemo, useState } from 'react'
import { ItemIcon } from './ItemIcon.tsx'
import { GunPicker } from './GunPicker.tsx'
import { RaidReplay } from './RaidReplay.tsx'
import { spotAt } from '../../core/hunger/replay.ts'
import { itemCount, mapName, questNames, raidMinutes } from '../../core/hunger/expeditions.ts'
import { killerChoices, raidTip } from '../../core/hunger/raidStats.ts'
import { watchLine } from '../../core/hunger/watch.ts'
import { worthText } from '../../core/hunger/raidFlow.ts'
import type { Expedition } from '../../core/hunger/expeditions.ts'
import type { CoachSession, SessionState } from '../session.ts'
import '../raidRecap.css'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly e: Expedition
  readonly say: (text: string) => void
}

export function RaidRecap({ state, session, e, say }: Props) {
  const died = e.outcome === 'died'
  const mins = raidMinutes(e)
  const n = itemCount(e)
  const worth = e.worth ? worthText({ copper: e.worth, priced: 1, unpriced: 0 }) : ''
  const tip = useMemo(() => raidTip(state.expeditions, e), [state.expeditions, e])
  const quests = questNames(e)
  // What the coach saw on your HUD over the raid (with how long, for the raid just ended).
  const seen = state.watch.debrief?.id === e.id ? state.watch.debrief.text : e.watch ? watchLine(e.watch, e.outcome) : ''
  const [moving, setMoving] = useState(false)
  /** Where the replay is, in seconds (null: not moved along yet). */
  const [t, setT] = useState<number | null>(null)
  const needSpot = died && !e.at && !e.level
  const haul = Object.entries(e.haul).filter(([, k]) => k > 0)
  const hid = useId()

  return (
    <article className={`recap recap-${e.outcome}`} aria-labelledby={hid}>
      <header className="recap-head">
        <h3 id={hid}>
          {died ? 'Died' : 'Got out'} · {mapName(e.map)}
        </h3>
        <span className="small muted">
          {mins !== null ? `${Math.max(1, Math.round(mins))} min` : ''}
          {mins !== null && e.place ? ' · ' : ''}
          {e.place ? `near ${e.place}` : ''}
        </span>
      </header>

      {seen ? (
        <p className="small recap-row recap-seen">
          <span className="qn-label">What I saw</span> {seen}
        </p>
      ) : null}
      <QuickQuestions session={session} e={e} say={say} />
      {e.sounds ? <p className="small muted">Heard: {soundLine({ ...e.sounds, yours: 0 })}</p> : null}

      <RecapMap session={session} e={e} pick={needSpot || moving} here={e.replay && t !== null ? spotAt(e.replay, t) : null} onPick={(p) => {
        session.setExpeditionSpot(e.id, e.map, p)
        setMoving(false)
        const near = session.getState().expeditions.find((x) => x.id === e.id)?.place
        say(`Saved where you ${died ? 'died' : 'got out'}${near ? `, near ${near}` : ''}.`)
      }} />
      {needSpot ? (
        <p className="recap-ask">
          <b>Where did you die?</b> Tap the map above.
        </p>
      ) : e.at ? (
        <p className="small muted recap-moveline">
          {moving ? 'Tap the right spot on the map.' : null}{' '}
          <button type="button" className="link-btn" onClick={() => setMoving(!moving)}>
            {moving ? 'Cancel' : 'Wrong spot? Move it'}
          </button>
        </p>
      ) : null}

      {e.replay ? <RaidReplay r={e.replay} outcome={e.outcome} t={t} onTime={setT} /> : null}

      {died ? (
        <div className="recap-row">
          <span className="qn-label">What killed you?</span>
          <div className="chips" role="group" aria-label="What killed you?">
            {killerChoices().map((k) => (
              <button key={k} type="button" className={`chip${e.killedBy === k ? ' on' : ''}`} aria-pressed={e.killedBy === k} onClick={() => (session.setExpeditionDetails(e.id, { killedBy: e.killedBy === k ? null : k }), say(e.killedBy === k ? 'Cleared.' : `Saved: ${k}.`))}>
                {k}
              </button>
            ))}
          </div>
        </div>
      ) : null}

      <div className="recap-row">
        <span className="qn-label">Guns taken in</span>
        <GunPicker guns={e.kit ?? []} label="Guns taken in" onChange={(kit) => session.setExpeditionDetails(e.id, { kit })} />
        {e.gunsUsed?.length ? <p className="small muted">Seen in your hands: {e.gunsUsed.join(', ')}.</p> : null}
      </div>

      <div className="recap-row">
        <span className="qn-label">{died ? 'Lost' : 'Brought out'}</span>
        {haul.length ? (
          <ul className="recap-haul" aria-label={died ? 'Lost' : 'Brought out'}>
            {haul.map(([item, k]) => (
              <li key={item} className="small">
                <ItemIcon name={item} size={22} /> {k} {item}
              </li>
            ))}
          </ul>
        ) : (
          <span className="small muted">Nothing noted.</span>
        )}
        {n ? <span className="small muted">{`${n} ${n === 1 ? 'item' : 'items'}${worth ? `, ${worth}` : ''}.`}</span> : null}
      </div>

      {quests.length ? (
        <p className="small recap-row">
          <span className="qn-label">Quests ticked</span> {quests.join(', ')}
        </p>
      ) : null}

      {tip ? (
        <p className="recap-tip">
          <span aria-hidden>💡</span> {tip}
        </p>
      ) : null}

      {!state.expeditionsKept ? (
        <div className="recap-keep">
          <p className="small">Your raid records are only kept until you close the app.</p>
          <button type="button" className="btn sm primary" onClick={() => (session.keepRecords(), say('Your raid records are now kept on this PC.'))}>
            Keep my raid records on this PC
          </button>
        </div>
      ) : null}
    </article>
  )
}

/** The map the raid was on, with where you went (a line) and where it ended (a dot); taps place the end when asked. */
export function RecapMap({ session, e, pick, here = null, onPick }: { session: CoachSession; e: Expedition; pick: boolean; here?: number | null; onPick: (p: { x: number; y: number }) => void }) {
  const surface = e.level ? null : session.surfaceFor(e.map)
  if (!surface) return pick ? <p className="small muted">No picture of {mapName(e.map)} yet: get the map pictures on the Map tab, then tap where it ended.</p> : null
  const pts = (e.path ?? []).map((p) => session.onSurface(e.map, p, surface)).filter((p): p is { x: number; y: number } => !!p)
  const end = e.at ? session.onSurface(e.map, e.at, surface) : null
  const now = here !== null && e.path?.[here] ? session.onSurface(e.map, e.path[here], surface) : null
  const h = 100 * surface.aspect
  return (
    <div className={`recap-map${pick ? ' picking' : ''}`}>
      <img src={surface.url} alt={`${mapName(e.map)}${pick ? ': tap where it ended' : ''}`} draggable={false} />
      <svg viewBox={`0 0 100 ${h}`} preserveAspectRatio="none" aria-hidden>
        {pts.length >= 2 ? <polyline points={pts.map((p) => `${p.x * 100},${p.y * h}`).join(' ')} className="recap-path" /> : null}
        {pts[0] ? <circle cx={pts[0].x * 100} cy={pts[0].y * h} r={1.2} className="recap-start" /> : null}
        {end ? <circle cx={end.x * 100} cy={end.y * h} r={2} className={`recap-end recap-end-${e.outcome}`} /> : null}
        {now ? <circle cx={now.x * 100} cy={now.y * h} r={2.2} className="recap-here" /> : null}
      </svg>
      {pick ? (
        <button
          type="button"
          className="recap-tap"
          aria-label={`Tap where the raid ended on ${mapName(e.map)}`}
          onClick={(ev) => {
            const r = ev.currentTarget.getBoundingClientRect()
            if (!r.width || !r.height) return
            onPick({ x: Math.min(1, Math.max(0, (ev.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (ev.clientY - r.top) / r.height)) })
          }}
        />
      ) : null}
    </div>
  )
}

/** After a raid: how many players each of you killed. You, then your squadmates by name (as many as the party). */
function QuickQuestions({ session, e, say }: { session: CoachSession; e: Expedition; say: (t: string) => void }) {
  const names = session.squadNames()
  const mates = Math.max(0, (e.party ?? 1) - 1)
  const people = ['You', ...names.slice(0, mates)]
  const missing = mates - Math.min(mates, names.length)
  const [typed, setTyped] = useState('')
  const kills = e.kills ?? {}
  const told = people.filter((p) => kills[p] !== undefined).length
  const died = e.outcome === 'died'
  const asked = people.length + (died ? 2 : 0)
  const done = told + (died ? (e.at || e.level ? 1 : 0) + (e.killedBy ? 1 : 0) : 0)
  const set = (who: string, n: number) => {
    session.setExpeditionKills(e.id, who, n)
    say(`${who === 'You' ? 'You' : who}: ${n} ${n === 1 ? 'kill' : 'kills'}.`)
  }
  return (
    <div className="recap-row recap-qq">
      <span className="qn-label">
        Quick questions <span className="muted">· {done} of {asked}</span>
      </span>
      <b className="small">Player kills this raid</b>
      <ul className="recap-kills" aria-label="Player kills this raid">
        {people.map((p) => {
          const n = kills[p]
          return (
            <li key={p}>
              <span className="recap-who">{p}</span>
              <button type="button" className="btn sm ghost" aria-label={`${p}: one kill fewer`} disabled={!n} onClick={() => set(p, (n ?? 0) - 1)}>
                −
              </button>
              <span className="recap-n" aria-label={`${p} kills`}>
                {n ?? '?'}
              </span>
              <button type="button" className="btn sm ghost" aria-label={`${p}: one more kill`} onClick={() => set(p, (n ?? 0) + 1)}>
                +
              </button>
              {n === undefined ? (
                <button type="button" className="link-btn small" onClick={() => set(p, 0)}>
                  None
                </button>
              ) : null}
            </li>
          )
        })}
      </ul>
      {mates === 0 ? <p className="small muted">Played with friends? Pick Duo or Trio along the top and their kills are asked too.</p> : null}
      {missing > 0 ? (
        <form
          className="gun-add"
          onSubmit={(ev) => {
            ev.preventDefault()
            const t = typed.trim()
            if (!t) return
            session.setSquadNames([...names, t])
            setTyped('')
          }}
        >
          <input type="text" value={typed} onChange={(ev) => setTyped(ev.target.value)} placeholder="Squadmate’s name (kept for next time)" aria-label="Squadmate’s name" maxLength={30} />
          <button type="submit" className="btn sm" disabled={!typed.trim()}>
            Add
          </button>
        </form>
      ) : null}
    </div>
  )
}
