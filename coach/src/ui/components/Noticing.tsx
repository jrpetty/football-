// HUNGER: "What I'm noticing" on the Main screen: your own HUD as the coach reads it, what it noticed lately, the raid
// it logged for you (to put right or take back), and how much it says. When it cannot notice much (not watching,
// looking only when asked, or live help held), it says which and what to press.

import { visionReady, type CloudStatus } from '../../../shared/cloud.ts'
import type { GameProfile } from '../../core/profile/schema.ts'
import { playEstimate } from '../../core/estimate.ts'
import { visionPrefsFor, type CoachSettings } from '../../core/settings.ts'
import { usdRange } from '../format.ts'
import type { UsageSummary } from '../../core/usage.ts'
import { TALK_LEVELS } from '../hungerWatch.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { RefreshControl } from './RefreshControl.tsx'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly profile: GameProfile
  readonly settings: CoachSettings
  readonly capturing: boolean
  readonly cloud: CloudStatus
  readonly usage: UsageSummary | null
  readonly now: number
  readonly onSettings: (patch: Partial<CoachSettings>) => void
  readonly onCoach: () => void
  readonly onAi: () => void
  readonly say: (text: string) => void
}

const ago = (ms: number) => (ms < 5000 ? 'now' : ms < 60_000 ? `${Math.round(ms / 1000)} s ago` : `${Math.round(ms / 60_000)} min ago`)

export function Noticing({ state, session, profile, settings, capturing, cloud, usage, now, onSettings, onCoach, onAi, say }: Props) {
  const w = state.watch
  const reads = visionReady(cloud)
  const asked = visionPrefsFor(profile, settings).onDemand
  const live = session.liveChosen()
  const watching = capturing && reads && !asked
  const talk = session.watcher.talk()
  const auto = w.auto && now - w.auto.at < 10 * 60_000 ? w.auto : null
  // What looking all the time costs: nothing with an AI on this PC, else about so much an hour.
  const est = asked && cloud.settings.visionProvider === 'claude' ? playEstimate(profile, settings, cloud.settings, usage) : null
  const cost = cloud.settings.visionProvider === 'local' ? 'Free with your own AI.' : est ? `About ${usdRange(est.perHour.low, est.perHour.high)} an hour with your Claude API key.` : 'It uses your AI account the whole time.'
  const ended = (extracted: boolean) => say(session.endHaul(extracted))

  return (
    <section className="panel no" aria-labelledby="no-h">
      <div className="nu-head">
        <h2 id="no-h">What I’m noticing</h2>
        <span className={`badge ${watching ? 'ok' : 'neutral'}`}>{watching ? 'Watching' : capturing && reads ? 'When you ask' : 'Not watching'}</span>
      </div>

      {auto ? (
        <div className="no-ask" role="status">
          <p className="small">
            Logged for you: <b>{auto.outcome === 'died' ? 'died' : 'got out'}</b>.
          </p>
          <div className="btn-row">
            <button type="button" className="btn sm" onClick={() => ended(auto.outcome === 'died')}>
              {auto.outcome === 'died' ? 'I got out' : 'I died'}
            </button>
            <button type="button" className="btn sm ghost" onClick={() => say(session.undoAutoRaid())} title="Takes the raid off the log and puts the haul back in hand">
              Undo
            </button>
          </div>
        </div>
      ) : w.overAt ? (
        <div className="no-ask" role="status">
          <p className="small">That raid looks over. How did it end?</p>
          <div className="btn-row">
            <button type="button" className="btn sm" onClick={() => ended(true)}>
              I got out
            </button>
            <button type="button" className="btn sm" onClick={() => ended(false)}>
              I died
            </button>
          </div>
        </div>
      ) : null}

      {!reads ? (
        <p className="small nu-line">
          To notice things it needs an AI that can read your screen.{' '}
          <button type="button" className="link-btn" onClick={onAi}>
            Set one up
          </button>
        </p>
      ) : !capturing ? (
        <p className="small nu-line">
          Start watching your screen and it keeps an eye on your health, bleeding, armour, shots, the balloon timer and where you are.{' '}
          <button type="button" className="link-btn" onClick={onCoach}>
            Start watching
          </button>
        </p>
      ) : asked ? (
        <div className="no-keep">
          <p className="small nu-line">It looks only when you ask, so it cannot notice things by itself.</p>
          <button type="button" className="btn sm primary" onClick={() => session.setWatchMap(true)}>
            Keep watching
          </button>
          <span className="small muted">{cost}</span>
        </div>
      ) : null}

      {w.hud.length ? (
        <ul className="no-hud" aria-label={`Your HUD, read ${w.hudAt ? ago(now - w.hudAt) : ''}`}>
          {w.hud.map((r) => (
            <li key={r.key} className={r.tone ? `no-${r.tone}` : undefined}>
              <span>{r.label}</span> <b>{r.value}</b>
            </li>
          ))}
        </ul>
      ) : null}
      {w.notices.length ? (
        <ul className="no-list" aria-label="Noticed this raid">
          {w.notices.map((n) => (
            <li key={n.n} className={`small${n.urgency === 'urgent' ? ' no-urgent' : ''}`}>
              {n.text} <span className="muted">{ago(now - n.at)}</span>
            </li>
          ))}
        </ul>
      ) : watching && live ? (
        <p className="small muted nu-line">Nothing to say yet.</p>
      ) : null}

      {watching && !live ? (
        <p className="small nu-line muted">
          Live help is off, so it keeps quiet during a raid and tells you how it went at the end. HUNGER’s EULA bars third-party software aligned with the game: turning live help on is your decision and risk.{' '}
          <button type="button" className="link-btn" onClick={() => session.setLiveHelp(true)}>
            Turn live help on
          </button>
        </p>
      ) : null}

      <details className="no-more">
        <summary className="small">How it watches</summary>
        <div className="no-set">
          <label className="small no-check">
            <input type="checkbox" checked={session.watcher.handsFree()} onChange={(e) => session.setHandsFree(e.target.checked)} /> Start and log raids for me
          </label>
          <label className="small no-check">
            <input type="checkbox" checked={live} onChange={(e) => session.setLiveHelp(e.target.checked)} /> Live help during raids (my decision)
          </label>
          <div className="no-talk">
            <span className="small">Say out loud</span>
            <span className="segmented sm" role="radiogroup" aria-label="Say out loud">
              {TALK_LEVELS.map((t) => (
                <button key={t} type="button" role="radio" aria-checked={talk === t} onClick={() => session.setWatchTalk(t)}>
                  {t}
                </button>
              ))}
            </span>
          </div>
          {reads ? <RefreshControl profile={profile} settings={settings} onSettings={onSettings} cloud={cloud} usage={usage} /> : null}
        </div>
      </details>
    </section>
  )
}
