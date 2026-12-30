// HUNGER: the quick questions the moment a raid is logged, one at a time, each with Skip: how many players you
// (and each squadmate) killed, what killed you and where (when you died), and the guns you took in when none are
// noted. Every answer is one tap; nothing here is required. Answers go on the raid just logged.

import { useState } from 'react'
import { mapName } from '../../core/hunger/expeditions.ts'
import { killerChoices } from '../../core/hunger/raidStats.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { Modal } from './common.tsx'
import { GunPicker } from './GunPicker.tsx'
import { RecapMap } from './RaidRecap.tsx'
import '../raidRecap.css'

type Step = { kind: 'kills'; who: string } | { kind: 'name' } | { kind: 'killer' } | { kind: 'where' } | { kind: 'guns' } | { kind: 'challenge' }
const COUNTS = [0, 1, 2, 3, 4, 5, 6]

export function RaidQuestions({ state, session }: { state: SessionState; session: CoachSession }) {
  const e = state.expeditions.find((x) => x.id === state.askAbout)
  const [i, setI] = useState(0)
  const [typed, setTyped] = useState('')
  const [more, setMore] = useState(false)
  if (!e) return null
  const died = e.outcome === 'died'
  const names = session.squadNames()
  const mates = Math.max(0, (e.party ?? 1) - 1)
  // The questions, worked out once from the raid as it was logged (answers do not change which come next).
  const steps: Step[] = [
    { kind: 'kills', who: 'You' },
    ...names.slice(0, mates).map((who) => ({ kind: 'kills' as const, who })),
    ...(mates > names.length ? [{ kind: 'name' as const }] : []),
    ...(died ? [{ kind: 'killer' as const }, ...(e.at || e.level ? [] : [{ kind: 'where' as const }])] : []),
    ...(e.kit?.length ? [] : [{ kind: 'guns' as const }]),
    ...(e.challenge ? [{ kind: 'challenge' as const }] : []),
  ]
  const step = steps[Math.min(i, steps.length - 1)]
  const next = () => (i + 1 >= steps.length ? session.closeAsk() : setI(i + 1))
  const title = `${died ? 'Died' : 'Got out'} · ${mapName(e.map)}`

  let body: JSX.Element
  if (step.kind === 'kills') {
    const n = e.kills?.[step.who]
    body = (
      <>
        <h3>{step.who === 'You' ? 'How many players did you kill?' : `How many did ${step.who} get?`}</h3>
        <div className="rq-choices" role="group" aria-label={step.who === 'You' ? 'Your kills' : `${step.who}’s kills`}>
          {COUNTS.map((c) => (
            <button key={c} type="button" className={`btn rq-n${n === c ? ' primary' : ''}`} onClick={() => (session.setExpeditionKills(e.id, step.who, c), next())}>
              {c === 6 ? '6+' : c}
            </button>
          ))}
        </div>
      </>
    )
  } else if (step.kind === 'name') {
    body = (
      <>
        <h3>Who were you with?</h3>
        <p className="small muted">Their name, once: it is kept for next time, and their kills are asked too.</p>
        <form
          className="gun-add"
          onSubmit={(ev) => {
            ev.preventDefault()
            const t = typed.trim()
            if (!t) return
            session.setSquadNames([...names, t])
            setTyped('')
            // Their kills next, then on.
            setMore(true)
          }}
        >
          <input type="text" value={typed} onChange={(ev) => setTyped(ev.target.value)} placeholder="Squadmate’s name" aria-label="Squadmate’s name" maxLength={30} autoFocus />
          <button type="submit" className="btn sm primary" disabled={!typed.trim()}>
            Add
          </button>
        </form>
        {more ? <SquadKills session={session} id={e.id} names={session.squadNames().slice(0, mates)} kills={e.kills ?? {}} /> : null}
      </>
    )
  } else if (step.kind === 'killer') {
    body = (
      <>
        <h3>What killed you?</h3>
        <div className="chips" role="group" aria-label="What killed you?">
          {killerChoices().map((k) => (
            <button key={k} type="button" className="chip" aria-pressed={e.killedBy === k} onClick={() => (session.setExpeditionDetails(e.id, { killedBy: k }), next())}>
              {k}
            </button>
          ))}
        </div>
      </>
    )
  } else if (step.kind === 'where') {
    body = (
      <>
        <h3>Where did you die?</h3>
        <p className="small muted">Tap the map.</p>
        <RecapMap session={session} e={e} pick onPick={(p) => (session.setExpeditionSpot(e.id, e.map, p), next())} />
      </>
    )
  } else if (step.kind === 'challenge') {
    body = (
      <>
        <h3>{e.challenge?.done === undefined ? `Did you beat the challenge, ${e.challenge?.title}?` : `${e.challenge.title}: ${e.challenge.done ? 'beaten' : 'not beaten'}, by your count${e.challenge.score !== undefined ? ` (${e.challenge.score})` : ''}. Right?`}</h3>
        <div className="rq-choices" role="group" aria-label="Did you beat the challenge?">
          <button type="button" className={`btn${e.challenge?.done === true ? ' primary' : ''}`} onClick={() => (session.setExpeditionChallenge(e.id, true), next())}>
            Yes, beat it
          </button>
          <button type="button" className={`btn${e.challenge?.done === false ? ' primary' : ''}`} onClick={() => (session.setExpeditionChallenge(e.id, false), next())}>
            No
          </button>
        </div>
      </>
    )
  } else {
    body = (
      <>
        <h3>Which guns did you take in?</h3>
        <GunPicker guns={session.raidKit()} label="Guns you took in" onChange={(g) => (session.setRaidKit(g), session.setExpeditionDetails(e.id, { kit: g }))} />
        <button type="button" className="btn sm primary" onClick={next}>
          Done
        </button>
      </>
    )
  }

  return (
    <Modal title="Quick questions" onClose={() => session.closeAsk()}>
      <div className="rq">
        <div className="scan-head">
          <div>
            <span className="eyebrow">
              Quick questions · {Math.min(i, steps.length - 1) + 1} of {steps.length}
            </span>
            <h2>{title}</h2>
          </div>
          <button type="button" className="btn sm ghost" aria-label="Close" onClick={() => session.closeAsk()}>
            ✕
          </button>
        </div>
        <div className="rq-body">{body}</div>
        <div className="btn-row rq-foot">
          <button type="button" className="btn sm ghost" onClick={next}>
            {i + 1 >= steps.length ? 'Finish' : 'Skip'}
          </button>
          <label className="small muted rq-off">
            <input type="checkbox" checked={!session.askAfterOn()} onChange={(ev) => session.setAskAfter(!ev.target.checked)} /> Don’t ask after raids
          </label>
        </div>
      </div>
    </Modal>
  )
}

/** Kills for squadmates just named (on the "Who were you with?" step). */
function SquadKills({ session, id, names, kills }: { session: CoachSession; id: string; names: readonly string[]; kills: Readonly<Record<string, number>> }) {
  return (
    <>
      {names.map((who) => (
        <div key={who} className="rq-squad">
          <b className="small">{who}’s kills</b>
          <div className="rq-choices" role="group" aria-label={`${who}’s kills`}>
            {COUNTS.map((c) => (
              <button key={c} type="button" className={`btn sm rq-n${kills[who] === c ? ' primary' : ''}`} onClick={() => session.setExpeditionKills(id, who, c)}>
                {c === 6 ? '6+' : c}
              </button>
            ))}
          </div>
        </div>
      ))}
    </>
  )
}
