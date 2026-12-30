// HUNGER map quiz on the Map tab (its Quiz tab), to learn a map between raids. "Find it": a place is named
// and you click where it is. "Name it": a spot is marked and you pick its name. While a round runs the map
// hides its names, pins and drawings (they would give the answers away), and the hover line is off.

import { useEffect, useMemo, useState } from 'react'
import type { Align, Atlas } from '../../core/hunger/atlas.ts'
import { toPicture } from '../../core/hunger/atlas.ts'
import { findLine, knownCount, nameChoices, pickQuestions, QUIZ_KINDS, quizPool, roundLine, scoreFind, type QuizBook, type QuizItem, type QuizKind, type QuizMode } from '../../core/hunger/quiz.ts'
import type { CoachSession } from '../session.ts'
import '../mapQuiz.css'

const ROUND = 10

interface Answer {
  readonly key: string
  readonly name: string
  readonly ok: boolean
  readonly metres?: number
  readonly picked?: string
}

interface Pick {
  readonly ok: boolean
  readonly line: string
  /** In atlas fractions: the click (Find it) and the right spot. */
  readonly guess?: { readonly x: number; readonly y: number }
  readonly at: { readonly x: number; readonly y: number }
  readonly picked?: string
  readonly metres?: number
}

export interface QuizRound {
  readonly mode: QuizMode
  readonly items: readonly QuizItem[]
  readonly i: number
  readonly answers: readonly Answer[]
  readonly choices: readonly string[]
  readonly pick: Pick | null
}

export type MapQuiz = ReturnType<typeof useMapQuiz>

/** The quiz's state for one map: the kinds asked about, the way, the round under way. */
export function useMapQuiz({ session, map, atlas, book }: { session: CoachSession; map: string; atlas: Atlas | null; book: QuizBook }) {
  const [kinds, setKinds] = useState<ReadonlySet<QuizKind>>(() => new Set<QuizKind>(['location', 'extract']))
  const [mode, setMode] = useState<QuizMode>('find')
  const [round, setRound] = useState<QuizRound | null>(null)
  const pool = useMemo(() => (atlas ? quizPool(atlas, kinds) : []), [atlas, kinds])
  // Another map ends the round.
  useEffect(() => setRound(null), [map])
  const item = round && round.i < round.items.length ? round.items[round.i] : null
  const done = !!round && round.i >= round.items.length
  const start = (items?: readonly QuizItem[]) => {
    const list = items?.length ? [...items] : pickQuestions(pool, book, map, ROUND)
    if (!list.length) return
    setRound({ mode, items: list, i: 0, answers: [], choices: mode === 'name' ? nameChoices(list[0], pool) : [], pick: null })
  }
  const answerFind = (guess: { x: number; y: number }) => {
    if (!round || !item || round.pick || round.mode !== 'find' || !atlas) return
    const r = scoreFind(item, guess, atlas)
    session.recordQuiz(map, item.key, r.ok)
    setRound({ ...round, pick: { ok: r.ok, line: findLine(item, r, guess), guess, at: r.at, metres: r.metres }, answers: [...round.answers, { key: item.key, name: item.name, ok: r.ok, metres: r.metres }] })
  }
  const answerName = (name: string) => {
    if (!round || !item || round.pick || round.mode !== 'name') return
    const ok = name === item.name
    session.recordQuiz(map, item.key, ok)
    const cap = item.name.charAt(0).toUpperCase() + item.name.slice(1)
    setRound({ ...round, pick: { ok, line: ok ? `Right: ${item.name}.` : `That is ${item.name} (you picked ${name}).`, at: item.spots[0], picked: name }, answers: [...round.answers, { key: item.key, name: cap, ok, picked: name }] })
  }
  const next = () => {
    if (!round) return
    const i = round.i + 1
    setRound({ ...round, i, pick: null, choices: round.mode === 'name' && i < round.items.length ? nameChoices(round.items[i], pool) : [] })
  }
  return { kinds, setKinds, mode, setMode, round, item, pool, done, start, answerFind, answerName, next, stop: () => setRound(null), active: !!round && !done, known: knownCount(book, map, pool) }
}

/** The Quiz tab's panel: the way and the kinds, the question, the answer, the round's score. */
export function QuizPanel({ quiz, mapName, ready, onReset }: { quiz: MapQuiz; mapName: string; ready: boolean; onReset: () => void }) {
  const { round, item } = quiz
  if (!ready) return <p className="small">The quiz needs the map's place positions lined up with the picture (the Setup tab), or the plain map.</p>
  if (round && item) {
    return (
      <div className="mq" aria-live="polite">
        <p className="small muted mq-count">
          Question {round.i + 1} of {round.items.length} · {round.answers.filter((a) => a.ok).length} right so far
        </p>
        {round.mode === 'find' ? (
          <p className="mq-ask">
            Click where <b>{item.name}</b> is.
          </p>
        ) : (
          <>
            <p className="mq-ask">What is at the marked spot?</p>
            <div className="mq-choices" role="group" aria-label="Choose its name">
              {round.choices.map((c) => {
                const state = round.pick ? (c === item.name ? ' right' : c === round.pick.picked ? ' wrong' : '') : ''
                return (
                  <button key={c} type="button" className={`btn sm mq-choice${state}`} disabled={!!round.pick} onClick={() => quiz.answerName(c)}>
                    {c.charAt(0).toUpperCase() + c.slice(1)}
                  </button>
                )
              })}
            </div>
          </>
        )}
        {round.pick ? (
          <>
            <p className={`small mq-said ${round.pick.ok ? 'ok' : 'miss'}`}>
              <span aria-hidden="true">{round.pick.ok ? '✔' : '✖'}</span> {round.pick.line}
            </p>
            <div className="btn-row">
              <button type="button" className="btn sm primary" onClick={quiz.next} autoFocus>
                {round.i + 1 < round.items.length ? 'Next' : 'See the score'}
              </button>
            </div>
          </>
        ) : null}
        <button type="button" className="link-btn small" onClick={quiz.stop}>
          Stop the round
        </button>
      </div>
    )
  }
  if (round && quiz.done) {
    const right = round.answers.filter((a) => a.ok).length
    const missed = round.answers.filter((a) => !a.ok)
    return (
      <div className="mq" aria-live="polite">
        <p className="mq-score">
          <b>{roundLine(right, round.answers.length)}</b>
        </p>
        {missed.length ? (
          <>
            <p className="small muted">Missed:</p>
            <ul className="small mq-missed">
              {missed.map((a) => (
                <li key={a.key}>
                  {a.name.charAt(0).toUpperCase() + a.name.slice(1)}
                  {a.metres !== undefined ? <span className="muted"> · {a.metres >= 1000 ? `${(a.metres / 1000).toFixed(1)} km` : `${a.metres} m`} off</span> : a.picked ? <span className="muted"> · you said {a.picked}</span> : null}
                </li>
              ))}
            </ul>
          </>
        ) : null}
        <div className="btn-row">
          {missed.length ? (
            <button type="button" className="btn sm primary" onClick={() => quiz.start(round.items.filter((it) => missed.some((m) => m.key === it.key)))}>
              Again with the ones missed
            </button>
          ) : null}
          <button type="button" className={`btn sm${missed.length ? '' : ' primary'}`} onClick={() => quiz.start()}>
            New round
          </button>
          <button type="button" className="btn sm ghost" onClick={quiz.stop}>
            Done
          </button>
        </div>
      </div>
    )
  }
  return (
    <div className="mq">
      <p className="small">Learn {mapName} between raids. A round is {ROUND} questions; the ones you miss come up more often next time.</p>
      <div className="segmented sm" role="radiogroup" aria-label="Quiz">
        <button type="button" role="radio" aria-checked={quiz.mode === 'find'} onClick={() => quiz.setMode('find')}>
          Find it
        </button>
        <button type="button" role="radio" aria-checked={quiz.mode === 'name'} onClick={() => quiz.setMode('name')}>
          Name it
        </button>
      </div>
      <p className="small muted">{quiz.mode === 'find' ? 'A place is named: click where it is on the map. Within 75 m is spot on, within 200 m close.' : 'A spot is marked on the map: pick its name from four.'}</p>
      <fieldset className="mq-kinds small">
        <legend className="sr-only">Ask about</legend>
        {QUIZ_KINDS.map((k) => (
          <label key={k.id}>
            <input
              type="checkbox"
              checked={quiz.kinds.has(k.id)}
              onChange={(e) => {
                const next = new Set(quiz.kinds)
                if (e.target.checked) next.add(k.id)
                else next.delete(k.id)
                quiz.setKinds(next)
              }}
            />{' '}
            {k.label}
          </label>
        ))}
      </fieldset>
      <div className="btn-row">
        <button type="button" className="btn sm primary" disabled={!quiz.pool.length} onClick={() => quiz.start()}>
          Start a round
        </button>
      </div>
      <p className="small muted">
        {quiz.pool.length ? `You know ${quiz.known} of the ${quiz.pool.length} asked about on ${mapName} (your last answer for each was right).` : 'Tick something to ask about.'}{' '}
        {quiz.known ? (
          <button type="button" className="link-btn" onClick={onReset}>
            Start again from nothing
          </button>
        ) : null}
      </p>
    </div>
  )
}

/** On the map during a round: the spot to name, then the answer (and your click, with a line to it). */
export function QuizOverlay({ round, item, align, aspect, size, k }: { round: QuizRound; item: QuizItem | null; align: Align; aspect: number; size: { w: number; h: number }; k: number }) {
  if (!item) return null
  const px = 1 / k
  const P = (p: { x: number; y: number }) => {
    const q = toPicture(align, aspect, p)
    return { x: q.x * size.w, y: q.y * size.h }
  }
  const pick = round.pick
  const target = round.mode === 'name' ? P(item.spots[0]) : null
  const at = pick ? P(pick.at) : null
  const guess = pick?.guess ? P(pick.guess) : null
  return (
    <svg className="hz-overlay mq-overlay" viewBox={`0 0 ${size.w} ${size.h}`} preserveAspectRatio="none" aria-hidden="true">
      {target && !pick ? (
        <g className="mq-target" transform={`translate(${target.x} ${target.y}) scale(${px})`}>
          <circle r={16} className="mq-target-ring" />
          <circle r={5} className="mq-target-dot" />
        </g>
      ) : null}
      {guess && at ? <line x1={guess.x} y1={guess.y} x2={at.x} y2={at.y} className={`mq-line ${pick?.ok ? 'ok' : 'miss'}`} strokeWidth={2 * px} strokeDasharray={`${6 * px} ${4 * px}`} /> : null}
      {guess ? (
        <g transform={`translate(${guess.x} ${guess.y}) scale(${px})`} className="mq-guess">
          <circle r={6} />
        </g>
      ) : null}
      {at ? (
        <g transform={`translate(${at.x} ${at.y}) scale(${px})`} className={`mq-answer ${pick?.ok ? 'ok' : 'miss'}`}>
          <circle r={11} />
          <circle r={3.5} className="mq-answer-dot" />
          <text x={15} y={5} className="hz-label mq-label" fontSize={14} strokeWidth={3.4}>
            {item.name.charAt(0).toUpperCase() + item.name.slice(1)}
          </text>
        </g>
      ) : null}
    </svg>
  )
}
