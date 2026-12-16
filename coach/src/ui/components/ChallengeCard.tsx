// HUNGER challenge mode in Next up. Off until turned on. Then: Fun, Hard or Either, Roll, the kit for each of you
// (from what you own), the house rules, Take it on, Re-roll, and the stops on the map when it has any.
// During the raid, only the rules you took on (your own plan, so it shows whatever the live help setting).

import { useState } from 'react'
import { challengeStats, GAME_MODE_LIST, type ChallengeMode } from '../../core/hunger/challenge.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { ItemIcon } from './ItemIcon.tsx'

const MODES: readonly [ChallengeMode, string][] = [
  ['fun', 'Fun'],
  ['hard', 'Hard'],
  ['any', 'Either'],
  ['game', 'Game modes'],
]

export function ChallengeCard({ state, session }: { state: SessionState; session: CoachSession }) {
  const [mode, setMode] = useState<ChallengeMode>('fun')
  const [said, setSaid] = useState('')
  if (!session.challengesOn())
    return (
      <div className="ch ch-off">
        <button type="button" className="btn sm ghost" onClick={() => session.setChallengesOn(true)} title="A random kit from what you own, and house rules for the raid. Off until you turn it on.">
          🎲 Challenge mode
        </button>
      </div>
    )
  const ch = state.challenge
  const st = challengeStats(state.expeditions)
  return (
    <div className={`ch${ch?.taken ? ' ch-taken' : ''}`} aria-label="Challenge mode">
      <div className="ri-head">
        <span className="qn-label">🎲 Challenge mode</span>
        <button type="button" className="link-btn small" onClick={() => session.setChallengesOn(false)}>
          Turn off
        </button>
      </div>
      {!ch?.taken ? (
        <div className="btn-row">
          <div className="chips" role="group" aria-label="Kind of challenge">
            {MODES.map(([m, label]) => (
              <button key={m} type="button" className="chip" aria-pressed={mode === m} onClick={() => setMode(m)}>
                {label}
              </button>
            ))}
          </div>
          <button type="button" className="btn sm primary" onClick={() => (mode === 'game' ? session.playGameMode() : session.rollChallenge(mode), setSaid(''))}>
            {mode === 'game' ? 'Random mode' : ch ? 'Re-roll' : 'Roll'}
          </button>
        </div>
      ) : null}
      {!ch?.taken && mode === 'game' ? (
        <div className="chips ch-modes" role="group" aria-label="Game modes">
          {GAME_MODE_LIST.filter((g) => !g.squad || session.squadSize() > 1).map((g) => (
            <button key={g.id} type="button" className="chip" aria-pressed={ch?.c.id === g.id} onClick={() => (session.playGameMode(g.id), setSaid(''))}>
              {g.title}
              {g.hard ? ' ·hard' : ''}
            </button>
          ))}
        </div>
      ) : null}
      {ch ? (
        <div className="ch-card">
          <div className="ch-title">
            <b>{ch.c.title}</b>
            {ch.c.game ? <span className="ch-tag ch-game">Game mode</span> : null}
            <span className={`ch-tag ${ch.c.hard ? 'ch-hard' : 'ch-fun'}`}>{ch.c.hard ? 'Hard' : 'Fun'}</span>
            {ch.taken ? <span className="ch-tag ch-on">Taken on</span> : null}
          </div>
          <p className="small">{ch.c.blurb}</p>
          {ch.c.kit.length ? (
            <ul className="ch-kit small" aria-label="Kit">
              {ch.c.kit.map((k) => (
                <li key={k.who}>
                  <span className="ch-who">{k.who}</span>
                  {k.take.map((t, i) => (
                    <span key={`${t}-${i}`} className="ch-item">
                      <ItemIcon name={t} size={22} />
                      {t}
                    </span>
                  ))}
                </li>
              ))}
            </ul>
          ) : null}
          <ul className="ch-rules small">
            {ch.c.rules.map((r) => (
              <li key={r}>{r}</li>
            ))}
          </ul>
          {!ch.c.fromStash ? <p className="small muted">Rolled from every weapon in the game: scan your stash or tell me what you have to roll from yours.</p> : null}
          <div className="btn-row">
            {!ch.taken ? (
              <button type="button" className="btn sm primary" onClick={() => session.takeChallenge()}>
                Take it on
              </button>
            ) : (
              <button type="button" className="btn sm ghost" onClick={() => session.dropChallenge()}>
                Drop it
              </button>
            )}
            {ch.c.stops.length || ch.c.out ? (
              <button type="button" className="btn sm" onClick={() => setSaid(session.showChallenge())}>
                Show on map
              </button>
            ) : null}
            {said ? (
              <span className="small muted" role="status">
                {said}
              </span>
            ) : null}
          </div>
        </div>
      ) : (
        <p className="small muted">Roll for a random kit from what you own, with house rules: knife-only runs, no shooting, go here then there, dry feet…</p>
      )}
      {st.tried ? (
        <p className="small muted">
          Beaten {st.beaten} of {st.tried} challenges.
        </p>
      ) : null}
    </div>
  )
}

/** During the raid: the rules you took on, small, and how a game mode stands (with +1 for a tally). */
export function ChallengeRules({ state, session }: { state: SessionState; session: CoachSession }) {
  const ch = state.challenge
  if (!ch?.taken) return null
  const g = session.goalNow()
  return (
    <div className="ch ch-during small" aria-label="Your challenge">
      <div>
        <span className="qn-label">🎲 {ch.c.title}</span> {ch.c.rules.join(' ')}
      </div>
      {g?.line ? (
        <div className="ch-goal">
          <b>{g.line}</b>
          {ch.c.goal?.kind === 'count' ? (
            <>
              <button type="button" className="nu-minus" onClick={() => session.tallyMode(1)} aria-label={`One more: ${ch.c.goal.what}`}>
                +1
              </button>
              <button type="button" className="nu-minus" onClick={() => session.tallyMode(-1)} aria-label={`One fewer: ${ch.c.goal.what}`}>
                −
              </button>
            </>
          ) : null}
        </div>
      ) : null}
    </div>
  )
}
