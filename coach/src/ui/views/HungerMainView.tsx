// HUNGER: the Main screen. The map, the Companion and the quests you are on together, with the raid timer, the end
// of the raid and your party size along the top: a raid on one screen. Each part is the same as on its own tab and
// shares its state, so a question asked here is drawn on the map here, and a quest ticked here is ticked everywhere.

import '../hungerMain.css'
import { useEffect, useRef, useState } from 'react'
import type { CloudStatus } from '../../../shared/cloud.ts'
import type { GameProfile } from '../../core/profile/schema.ts'
import type { CoachSettings } from '../../core/settings.ts'
import type { UsageSummary } from '../../core/usage.ts'
import { MAPS } from '../../core/hunger/data.ts'
import { isAtlasMap } from '../../core/hunger/atlas.ts'
import { expeditionStats, hotspotLine } from '../../core/hunger/expeditions.ts'
import { minutesLeft, partyFrom, PARTY_NAMES, RAID_WARN_AT, type Party } from '../../core/hunger/raid.ts'
import { NextUp } from '../components/NextUp.tsx'
import { Noticing } from '../components/Noticing.tsx'
import { QuestsNow } from '../components/QuestsNow.tsx'
import { StartHere } from '../components/StartHere.tsx'
import type { Tab } from '../App.tsx'
import type { CoachSession, SessionState } from '../session.ts'
import { CompanionView } from './CompanionView.tsx'
import { HungerMapView } from './HungerMapView.tsx'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly profile: GameProfile
  readonly settings: CoachSettings
  readonly capturing: boolean
  readonly cloud: CloudStatus
  readonly usage: UsageSummary | null
  readonly onSettings: (patch: Partial<CoachSettings>) => void
  readonly onTab: (tab: Tab) => void
}

const clockText = (left: number) => `${Math.floor(left)}:${String(Math.floor((left % 1) * 60)).padStart(2, '0')}`

export function HungerMainView({ state, session, profile, settings, capturing, cloud, usage, onSettings, onTab }: Props) {
  const [minutes, setMinutes] = useState(String(settings.context.hunger?.raidMinutes ?? 25))
  const [note, setNote] = useState('')
  const mapRef = useRef<HTMLDivElement>(null)
  // The raid clock, ticking each second.
  const [, tick] = useState(0)
  useEffect(() => {
    const t = setInterval(() => tick((n) => n + 1), 1000)
    return () => clearInterval(t)
  }, [])
  const now = Date.now()
  const clock = state.raidClock
  const left = clock ? minutesLeft(clock, now) : 0
  const running = !!clock && left > 0
  const party = partyFrom(settings.context.hunger?.party)
  const start = () => {
    session.setRaidClock({ endsAt: Date.now() + Math.min(120, Math.max(1, Number(minutes) || 25)) * 60_000, setAt: Date.now() })
    setNote('Raid timer started.')
  }
  const end = (extracted: boolean) => setNote(session.endHaul(extracted))
  const showMap = () => mapRef.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })

  // This raid at a glance: what you said you saw, and how your raids go on this map.
  const map = session.hungerMap()
  const mapName = MAPS.find((m) => m.id === map)?.name ?? null
  const stats = expeditionStats(state.expeditions)
  const atlasFor = (m: string) => (isAtlasMap(m) ? (state.atlases[m] ?? null) : null)
  const hotspot = hotspotLine(state.expeditions, 'died', atlasFor, map)
  const notes = [...state.raidNotes].reverse().slice(0, 3)

  return (
    <div className="page hunger-main">
      <div className="hmain-bar" role="group" aria-label="This raid">
        <h1 className="hmain-title">Main screen</h1>
        <div className="hmain-clock">
          {running ? (
            <>
              <span className={`hmain-time${left <= 5 ? ' warn-text' : ''}`} title={`Raid timer (warnings at ${RAID_WARN_AT.join(', ')} min)`}>
                <b>{clockText(left)}</b> left
              </span>
              <button type="button" className="btn sm ghost" onClick={() => (session.setRaidClock(null), setNote('Raid timer stopped.'))}>
                Stop
              </button>
            </>
          ) : (
            <>
              {clock ? <span className="small warn-text">Time is up.</span> : null}
              <label className="small hmain-mins">
                <input type="number" min={1} max={120} value={minutes} onChange={(e) => setMinutes(e.target.value)} aria-label="Raid length in minutes" /> min
              </label>
              <button type="button" className="btn sm primary" onClick={start}>
                Start raid
              </button>
            </>
          )}
        </div>
        <div className="btn-row hmain-end" role="group" aria-label="The raid ended">
          <span className="small muted">Raid over?</span>
          <button type="button" className="btn sm" onClick={() => end(true)} title="Your haul goes into the stash and the raid goes in your expedition log">
            Got out
          </button>
          <button type="button" className="btn sm" onClick={() => end(false)} title="This raid's haul is off your list and the raid goes in your expedition log">
            Died
          </button>
        </div>
        <span className="segmented sm" role="radiogroup" aria-label="Party size">
          {([1, 2, 3] as Party[]).map((p) => (
            <button key={p} type="button" role="radio" aria-checked={party === p} onClick={() => session.setParty(p)} title={`${p} player${p > 1 ? 's' : ''}`}>
              {PARTY_NAMES[p]}
            </button>
          ))}
        </span>
        {capturing ? (
          <span className="badge ok hmain-watch">Watching your screen</span>
        ) : (
          <button type="button" className="link-btn small hmain-watch" onClick={() => onTab('coach')} title="Screen watching starts under Coach settings">
            Not watching your screen
          </button>
        )}
      </div>
      <p className="small hmain-note" role="status">
        {note}
      </p>
      <StartHere state={state} session={session} settings={settings} capturing={capturing} onWatch={() => onTab('coach')} say={setNote} />

      <div className="hmain-grid">
        <div className="hmain-map" ref={mapRef}>
          <h2 className="sr-only">Map</h2>
          <HungerMapView state={state} session={session} settings={settings} capturing={capturing} cloud={cloud} onSettings={() => onTab('settings')} compact />
        </div>
        <div className="hmain-side">
          <NextUp state={state} session={session} map={map} now={now} ask={(q) => void session.ask(q, 'text', cloud)} />
          <Noticing state={state} session={session} profile={profile} settings={settings} capturing={capturing} cloud={cloud} usage={usage} now={now} onSettings={onSettings} onCoach={() => onTab('coach')} onAi={() => onTab('settings')} say={setNote} />
          <QuestsNow state={state} session={session} onQuests={() => onTab('quests')} onMap={showMap} />
          <div className="hmain-comp">
            <CompanionView state={state} session={session} profile={profile} settings={settings} cloud={cloud} onOpenMap={showMap} compact />
          </div>
          <section className="panel hmain-glance" aria-labelledby="hmain-glance-h">
            <h2 id="hmain-glance-h">This raid{mapName ? ` on ${mapName}` : ''}</h2>
            {notes.length ? (
              <ul className="small hmain-notes" aria-label="What you said you saw">
                {notes.map((n) => (
                  <li key={n.id}>
                    {n.text} at {n.where} <span className="muted">· {Math.max(0, Math.round((now - n.at) / 60_000))} min ago</span>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="small muted">Say what you see (“player at the farmhouse”, “shots north”) and it is noted here and on the map.</p>
            )}
            <p className="small">
              {stats.raids ? `${stats.raids} raid${stats.raids === 1 ? '' : 's'} logged: ${stats.out} got out, ${stats.died} died.` : 'No raids logged yet: press Got out or Died when one ends.'}
              {hotspot ? ` ${hotspot}` : ''}
            </p>
          </section>
        </div>
      </div>
    </div>
  )
}
