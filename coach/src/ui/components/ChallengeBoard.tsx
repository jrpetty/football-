// The challenge board: eight challenges on each of the three maps, the same for everyone. Pick a square to load it;
// beating it in a raid ticks it. Progress is one number kept in Coach settings.

import { useState } from 'react'
import { ATLAS_MAPS } from '../../core/hunger/atlas.ts'
import { BOARD, boardProgress, isBeaten } from '../../core/hunger/board.ts'
import type { CoachSession, SessionState } from '../session.ts'

export function ChallengeBoard({ state, session, onPicked }: { state: SessionState; session: CoachSession; onPicked?: () => void }) {
  const [said, setSaid] = useState('')
  const [armed, setArmed] = useState(false)
  const mask = session.boardMask()
  const p = boardProgress(mask, session.hungerMap())
  const now = session.boardNow()
  const taken = !!state.challenge?.taken
  const pick = (n: number) => {
    if (taken) return setSaid(`You have taken on "${state.challenge!.c.title}". Drop it first to load another square.`)
    const r = session.playBoard(n)
    setSaid(r ? `Loaded: ${r.c.title}. ${r.note} Take it on below, then start your raid.`.replace(/\s+/g, ' ') : 'That square could not be loaded.')
    if (r) onPicked?.()
  }
  return (
    <section className="board" aria-label="Challenge board">
      <header className="board-head">
        <div>
          <h2>Challenge board</h2>
          <p className="small muted">Eight challenges on each map, the same for everyone. Pick a square, take it on, beat it in a raid.</p>
        </div>
        <div className="board-score" aria-label={`${p.done} of ${p.total} beaten. Rank: ${p.rank}`}>
          <span className="board-n">
            {p.done}
            <small>/{p.total}</small>
          </span>
          <span className="board-rank">{p.rank}</span>
        </div>
      </header>
      <div className="board-bar" role="progressbar" aria-valuemin={0} aria-valuemax={p.total} aria-valuenow={p.done} aria-label="Board progress">
        <span style={{ width: `${(p.done / p.total) * 100}%` }} />
      </div>
      <p className="small muted">{p.nextRank ? `${p.toNext} more for ${p.nextRank}.` : 'Every square beaten.'}</p>
      <div className="board-maps">
        {ATLAS_MAPS.map((map) => {
          const m = p.maps.find((x) => x.map === map)!
          return (
            <div key={map} className={`board-map${m.cleared ? ' cleared' : ''}`}>
              <h3>
                {session.hungerMapName(map)}
                <span className="board-count">{m.cleared ? '★ cleared' : `${m.done}/${m.total}`}</span>
              </h3>
              <ol>
                {BOARD.filter((s) => s.map === map).map((s, i) => {
                  const beaten = isBeaten(mask, s.n)
                  return (
                    <li key={s.n}>
                      <button
                        type="button"
                        className={`board-sq${beaten ? ' beaten' : ''}${now?.n === s.n ? ' now' : ''}${p.next?.n === s.n && !beaten ? ' next' : ''}`}
                        aria-pressed={now?.n === s.n}
                        aria-label={`${session.hungerMapName(map)} ${i + 1}: ${s.title}${s.hard ? ', hard' : ''}${beaten ? ', beaten' : ''}`}
                        onClick={() => pick(s.n)}
                      >
                        <span className="board-i">{beaten ? '✓' : i + 1}</span>
                        <span className="board-t">{s.title}</span>
                        {s.hard ? <span className="board-hard">hard</span> : null}
                      </button>
                    </li>
                  )
                })}
              </ol>
            </div>
          )
        })}
      </div>
      <div className="btn-row">
        {p.next ? (
          <button type="button" className="btn sm primary" disabled={taken} onClick={() => pick(p.next!.n)}>
            Play the next one: {p.next.title}
          </button>
        ) : null}
        <button
          type="button"
          className="btn sm"
          onClick={() => {
            const line = session.boardLine()
            void (navigator.clipboard?.writeText(line) ?? Promise.reject(new Error('no clipboard'))).then(
              () => setSaid('Progress copied. Paste it to your squad.'),
              () => setSaid(line),
            )
          }}
        >
          Copy my progress
        </button>
        {now ? (
          <button type="button" className="btn sm ghost" onClick={() => (session.setBoardSquare(now.n, !isBeaten(mask, now.n)), setSaid(isBeaten(mask, now.n) ? `"${now.title}" is open again.` : `"${now.title}" marked as beaten.`))}>
            {isBeaten(mask, now.n) ? 'Mark this one not beaten' : 'Mark this one beaten'}
          </button>
        ) : null}
        <button type="button" className="btn sm ghost" disabled={!p.done} onBlur={() => setArmed(false)} onClick={() => (armed ? (session.resetBoard(), setArmed(false), setSaid('Board reset.')) : setArmed(true))}>
          {armed ? 'Sure? Click again' : 'Reset board'}
        </button>
      </div>
      {said ? (
        <p className="small" role="status">
          {said}
        </p>
      ) : null}
    </section>
  )
}
