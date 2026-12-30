// HUNGER challenge mode in Next up. Off until turned on. Then: Fun, Hard or Either, Roll, the kit for each of you
// (from what you own), the house rules, Take it on, Re-roll, and the stops on the map when it has any.
// During the raid, only the rules you took on (your own plan, so it shows whatever the live help setting).

import { useState } from 'react'
import { challengeStats, GAME_MODE_LIST, GUN_ONLY_LIST, rankResults, readResults, type ChallengeMode } from '../../core/hunger/challenge.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { ItemIcon } from './ItemIcon.tsx'

const MODES: readonly [ChallengeMode, string][] = [
  ['fun', 'Fun'],
  ['hard', 'Hard'],
  ['any', 'Either'],
  ['guns', 'Gun only'],
  ['game', 'Game modes'],
]

export function ChallengeCard({ state, session }: { state: SessionState; session: CoachSession }) {
  const [mode, setMode] = useState<ChallengeMode>('fun')
  const [said, setSaid] = useState('')
  const [codeIn, setCodeIn] = useState('')
  const [codeSaid, setCodeSaid] = useState('')
  const copy = (text: string, ok: string) => void (navigator.clipboard?.writeText(text) ?? Promise.reject(new Error('no clipboard'))).then(
    () => setCodeSaid(ok),
    () => setCodeSaid(text),
  )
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
      {!ch?.taken && mode === 'guns' ? (
        <div className="chips ch-modes" role="group" aria-label="Gun-only challenges">
          {GUN_ONLY_LIST.map((g) => (
            <button key={g.id} type="button" className="chip" aria-pressed={ch?.c.id === g.id} onClick={() => (session.rollChallenge('guns', undefined, g.id), setSaid(''))}>
              {g.title}
              {g.hard ? ' ·hard' : ''}
            </button>
          ))}
        </div>
      ) : null}
      {!ch?.taken ? (
        <div className="ch-codes small">
          <button type="button" className="btn sm" onClick={() => (setCodeSaid(`This week\u2019s challenge: the same for everyone until Monday. ${session.weeklyChallenge().note}`.trim()), setSaid(''))} title="One game mode and map for everyone this week. Play it and compare results.">
            📅 This week: {session.weeklyTitle()}
          </button>
          <form
            className="ch-codein"
            onSubmit={(e) => {
              e.preventDefault()
              const got = session.useChallengeCode(codeIn)
              setCodeSaid(got ? `Code read: ${got.title}. ${got.note}`.trim() : 'That is not a challenge code. They look like HG-ABCD-EFGH-JKLM-N.')
              if (got) setCodeIn('')
              setSaid('')
            }}
          >
            <input value={codeIn} onChange={(e) => setCodeIn(e.target.value)} placeholder="Squad code: HG-…" aria-label="Challenge code from your squad" maxLength={40} spellCheck={false} />
            <button type="submit" className="btn sm" disabled={!codeIn.trim()}>
              Use code
            </button>
          </form>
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
          <p className="small ch-code">
            Code <code>{ch.code}</code>
            <button type="button" className="link-btn small" onClick={() => copy(ch.code, 'Code copied. Send it to your squad: they get the same challenge.')}>
              Copy code
            </button>
            {ch.weekly ? <span className="ch-tag ch-game">This week</span> : null}
          </p>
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
      {codeSaid ? (
        <p className="small muted" role="status">
          {codeSaid}
        </p>
      ) : null}
      {st.tried ? (
        <p className="small muted">
          Beaten {st.beaten} of {st.tried} challenges.
        </p>
      ) : null}
      <SquadResults state={state} session={session} />
    </div>
  )
}

/** Your result line for the last coded challenge, and a box to paste the squad's lines into for a ranked table. */
export function SquadResults({ state, session }: { state: SessionState; session: CoachSession }) {
  const [open, setOpen] = useState(false)
  const [text, setText] = useState('')
  const [said, setSaid] = useState('')
  // The newest raid played with a code (the log is kept oldest first).
  const last = state.expeditions.reduce<(typeof state.expeditions)[number] | null>((best, e) => (e.challenge?.code && (!best || e.endedAt > best.endedAt) ? e : best), null)
  if (!last) return null
  const mine = session.resultFor(last.id)
  const rows = rankResults(readResults(`${mine ?? ''}\n${text}`).filter((r) => r.code === last.challenge!.code))
  const others = readResults(text).filter((r) => r.code !== last.challenge!.code).length
  return (
    <div className="ch-results small" aria-label="Squad results">
      <div className="btn-row">
        <button type="button" className="link-btn small" aria-expanded={open} onClick={() => setOpen(!open)}>
          {open ? 'Hide squad results' : `Compare with your squad: ${last.challenge!.title}`}
        </button>
      </div>
      {open ? (
        <>
          <label className="ch-name">
            Your name on results
            <input defaultValue={session.myName()} placeholder="Me" maxLength={30} onChange={(e) => session.setMyName(e.target.value)} aria-label="Your name on results" />
          </label>
          {mine ? (
            <p>
              <code>{mine}</code>{' '}
              <button
                type="button"
                className="link-btn small"
                onClick={() =>
                  void (navigator.clipboard?.writeText(mine) ?? Promise.reject(new Error('no clipboard'))).then(
                    () => setSaid('Result copied. Paste it in your squad chat.'),
                    () => setSaid('Could not copy: select the line above.'),
                  )
                }
              >
                Copy my result
              </button>
            </p>
          ) : null}
          <textarea value={text} onChange={(e) => setText(e.target.value)} rows={3} placeholder="Paste your squad's result lines here, one per line" aria-label="Squad result lines" maxLength={4000} spellCheck={false} />
          {rows.length ? (
            <table className="ch-table">
              <thead>
                <tr>
                  <th>#</th>
                  <th>Who</th>
                  <th>Result</th>
                  <th>Score</th>
                  <th>Raid</th>
                  <th>Kills</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r, i) => (
                  <tr key={`${r.who}-${i}`}>
                    <td>{i + 1}</td>
                    <td>{r.who}</td>
                    <td>{r.done === null ? 'not scored' : r.done ? 'beaten' : 'not beaten'}</td>
                    <td>{r.score ?? '·'}</td>
                    <td>{r.out ? 'got out' : 'died'}</td>
                    <td>{r.kills}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : null}
          {others ? <p className="muted">{others} pasted line{others === 1 ? ' is' : 's are'} for a different code, left out.</p> : null}
          {said ? (
            <p className="muted" role="status">
              {said}
            </p>
          ) : null}
        </>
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
              {ch.c.goal.n >= 10 ? (
                <button type="button" className="nu-minus" onClick={() => session.tallyMode(5)} aria-label={`Five more: ${ch.c.goal.what}`}>
                  +5
                </button>
              ) : null}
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
