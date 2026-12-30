// HUNGER: the quests you are on, for the Main screen. Each says where to go and what you are still short of, with
// Show (on the map beside it) and Done. "Plot on map" draws them all; quests already done are never drawn, and one
// ticked done comes off the map by itself. With none picked, the open story quests are offered.

import { useMemo, useState } from 'react'
import { currentQuests, markActive, myQuests, questPlaces, type Quest, type StashBook } from '../../core/hunger/quests.ts'
import { itemNeeds, mapName, questSummary } from '../../core/hunger/questView.ts'
import type { CoachSession, SessionState } from '../session.ts'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  /** Open the Quests & stash tab (every quest, the stash). */
  readonly onQuests: () => void
  /** Bring the map into view (something was just drawn on it). */
  readonly onMap: () => void
}

type Result = { readonly text: string; readonly shown: boolean; readonly needsAtlas: string | null }

export function QuestsNow({ state, session, onQuests, onMap }: Props) {
  const book = state.stash
  const mine = useMemo(() => myQuests(book), [book])
  const open = useMemo(() => (mine.length ? [] : currentQuests(book).slice(0, 4)), [book, mine.length])
  const summary = useMemo(() => questSummary(book), [book])
  const needItems = useMemo(() => mine.some((q) => itemNeeds(q, book).length > 0), [book, mine])
  // One live region, on the page from the start: screen readers miss a status that appears with its text.
  const [said, setSaidText] = useState('')
  // Undo for the quest just ticked done (its items back in the stash); gone with the next thing said.
  const [undo, setUndo] = useState<(() => string) | null>(null)
  const setSaid = (text: string, then: (() => string) | null = null) => {
    setSaidText(text)
    setUndo(() => then)
  }
  // Every change starts from the latest book (two quick clicks must not lose one).
  const update = (f: (b: StashBook) => StashBook) => session.setStash(f(session.getState().stash))
  const drawn = new Set(state.mapShow?.quests ?? [])
  const plotted = !!state.mapShow?.mine
  const shown = (r: Result) => {
    setSaid(r.text)
    if (r.shown) onMap()
  }
  const plot = () => {
    if (!plotted) return shown(session.plotMyQuests())
    session.showOnMap(null)
    setSaid('Your quests are off the map.')
  }
  // Done: ticked, off the map, and its items out of the stash (handed in, or left where it said).
  const done = (q: Quest) => {
    const f = session.finishQuest(q.id)
    setSaid(f.text, f.undo)
  }

  return (
    <section className="panel qn" aria-labelledby="qn-h">
      <div className="qn-head">
        <h2 id="qn-h">
          Your quests{mine.length ? <span className="qn-n">{mine.length}</span> : null}
        </h2>
        {mine.length ? (
          <button type="button" className={`btn sm${plotted ? '' : ' primary'}`} aria-pressed={plotted} onClick={plot} title={plotted ? 'Take your quests off the map' : 'Draw every quest you are on (done ones are left out)'}>
            Plot on map{plotted ? <span aria-hidden="true"> ✓</span> : null}
          </button>
        ) : null}
      </div>

      {mine.length ? (
        <ul className="qn-list" aria-label="Quests you are on">
          {mine.map((q) => (
            <QuestRow key={q.id} q={q} book={book} onMap={drawn.has(q.id)} onShow={() => shown(session.showQuests([q.id]))} onDone={() => done(q)} />
          ))}
        </ul>
      ) : (
        <div className="qn-none">
          <p className="small muted">You are not on any quests yet{open.length ? '. Open now:' : '.'}</p>
          {open.length ? (
            <ul className="qn-list" aria-label="Open quests">
              {open.map((q) => (
                <li key={q.id} className="qn-q">
                  <div className="qn-q-head">
                    <b className="qn-name">{q.name}</b>
                    <span className="small muted">{q.giver}</span>
                  </div>
                  <div className="btn-row">
                    <button type="button" className="btn sm" onClick={() => update((b) => markActive(b, q.id))}>
                      I’m on it
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          ) : null}
        </div>
      )}

      <p className="small qn-foot">
        {summary.shortCount ? (
          <>
            <span className="qn-label">Bring back</span> {summary.shortTop.join(', ')}
            {summary.shortItems > summary.shortTop.length ? ' and more' : ''}.{' '}
          </>
        ) : needItems ? (
          <>You have every item they need. </>
        ) : null}
        {summary.haul ? <>{summary.haul} in this raid’s haul. </> : null}
        <button type="button" className="link-btn" onClick={onQuests}>
          All quests and your stash
        </button>
      </p>
      <div className="qn-said-row">
        <p className="small qn-said" role="status" title={said || undefined}>
          {said}
        </p>
        {undo ? (
          <button type="button" className="link-btn small" onClick={() => setSaid(undo())}>
            Undo
          </button>
        ) : null}
      </div>
    </section>
  )
}

function QuestRow({ q, book, onMap, onShow, onDone }: { q: Quest; book: StashBook; onMap: boolean; onShow: () => void; onDone: () => void }) {
  const places = questPlaces(q)
  const needs = itemNeeds(q, book)
  const short = needs.filter((n) => !n.enough)
  const mappable = places.length > 0 || !!q.gameId
  return (
    <li className={`qn-q${onMap ? ' on-map' : ''}`}>
      <div className="qn-q-head">
        <b className="qn-name">{q.name}</b>
        <span className="small muted">{q.giver}</span>
        {onMap ? <span className="badge info qn-on">On the map</span> : null}
      </div>
      {places.length ? (
        <p className="small qn-where">
          <span className="qn-label">Where</span> {places.map((p) => (p.place ? `${p.place} (${mapName(p.map)})` : mapName(p.map))).join(' · ')}
        </p>
      ) : null}
      {short.length ? (
        <p className="small qn-short">
          <span className="qn-label">Short</span> {short.map((n) => `${Math.max(1, n.need - n.stash - n.haul)} ${n.item}`).join(', ')}
        </p>
      ) : needs.length ? (
        <p className="small qn-have">You have what it needs.</p>
      ) : null}
      <div className="btn-row qn-actions">
        <button type="button" className="btn sm ghost" disabled={!mappable} onClick={onShow} title={mappable ? `Show only ${q.name} on the map` : 'Done in the Chateau: no place on a map'}>
          Show
        </button>
        <button type="button" className="btn sm" onClick={onDone} title="Tick it off: off your list and off the map">
          Done
        </button>
      </div>
    </li>
  )
}
