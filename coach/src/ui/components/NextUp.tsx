// HUNGER: "Next up" on the Main screen: what to do now. Before a raid: which map has the quests you are on (one click
// to switch), what to take in, what is still to find. During one: how the time stands (with the way out when it is
// short), what to look out for, what you carry and about what it is worth, with +1 and − to count as you go. After
// one: what it brought out or lost, quests that now have what they need, what is spare, where to go next. Counts
// go in this raid's haul while a raid timer is set, else the stash.

import { useEffect, useMemo, useState } from 'react'
import { MAPS } from '../../core/hunger/data.ts'
import { myQuests } from '../../core/hunger/quests.ts'
import { countOf, questsByMap, questsReady, raidPhase, spare, stillShort, takeIn, timeAdvice, worthOf, worthText, type MapQuests } from '../../core/hunger/raidFlow.ts'
import type { CoachSession, SessionState } from '../session.ts'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  /** The map being played. */
  readonly map: string
  readonly now: number
  /** Ask the Companion beside it (the answer and its drawing show there and on the map). */
  readonly ask: (question: string) => void
}

const PHASE_WORDS = { before: 'Before the raid', during: 'In the raid', after: 'After the raid' } as const
const mapName = (id: string) => MAPS.find((m) => m.id === id)?.name ?? id
const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`

interface Row {
  readonly item: string
  readonly have: number
  readonly need: number
  readonly note: string
}

export function NextUp({ state, session, map, now, ask }: Props) {
  const book = state.stash
  const phase = raidPhase(state.raidClock, state.lastExpedition?.at ?? null, now)
  const mine = useMemo(() => myQuests(book), [book])
  const byMap = useMemo(() => questsByMap(mine), [mine])
  const short = useMemo(() => stillShort(book), [book])
  // One live region, on the page from the start: screen readers miss a status that appears with its text.
  const [said, setSaid] = useState('')
  // A new phase starts with a clean line (what was counted in the raid is old news after it).
  useEffect(() => setSaid(''), [phase])
  const count = (item: string, d: number) => setSaid(session.countItem(item, d))
  const pick = (id: string) => {
    session.setHungerMap(id)
    const m = byMap.maps.find((x) => x.map === id)
    setSaid(`${mapName(id)}${m?.quests.length ? `: ${m.quests.join(', ')}` : ': none of your quests are here'}.`)
  }

  return (
    <section className={`panel nu nu-${phase}`} aria-labelledby="nu-h">
      <div className="nu-head">
        <h2 id="nu-h">Next up</h2>
        <span className="badge neutral nu-phase">{PHASE_WORDS[phase]}</span>
      </div>
      {phase === 'during' ? <During state={state} map={map} now={now} short={short} hasQuests={mine.length > 0} count={count} ask={ask} /> : null}
      {phase === 'before' ? <Before map={map} mine={mine.length} byMap={byMap} carry={takeIn(mine, book, map)} short={short} count={count} pick={pick} ask={ask} /> : null}
      {phase === 'after' ? <After state={state} map={map} byMap={byMap} pick={pick} ask={ask} /> : null}
      <p className="small nu-said" role="status" title={said || undefined}>
        {said}
      </p>
    </section>
  )
}

/** The maps with how many of your quests each has; the one being played is pressed. */
function MapPick({ map, byMap, pick }: { map: string; byMap: ReturnType<typeof questsByMap>; pick: (id: string) => void }) {
  return (
    <div className="nu-maps" role="group" aria-label="Your quests by map">
      {byMap.maps.map((m) => (
        <button key={m.map} type="button" className={`nu-map${m.map === byMap.best ? ' best' : ''}`} aria-pressed={m.map === map} onClick={() => pick(m.map)} title={m.quests.length ? m.quests.join(', ') : 'None of your quests'}>
          {m.name} <b>{m.quests.length}</b>
        </button>
      ))}
    </div>
  )
}

/** Where your quests are, said in a line: this map, and the best one when it is another. */
function whereLine(map: string, byMap: ReturnType<typeof questsByMap>, mine: number): string {
  if (!mine) return 'Press “I’m on it” on the quests you take (below), and this says where to go and what to take.'
  const here: MapQuests | undefined = byMap.maps.find((m) => m.map === map)
  const best = byMap.best && byMap.best !== map ? byMap.maps.find((m) => m.map === byMap.best) : undefined
  const any = byMap.anywhere.length ? ` ${plural(byMap.anywhere.length, 'quest')} can be done on any map.` : ''
  if (here?.quests.length) return `${here.quests.length} of your quests ${here.quests.length === 1 ? 'is' : 'are'} on ${here.name}${best && best.quests.length > here.quests.length ? `; ${best.name} has ${best.quests.length}` : ''}.${any}`
  if (best) return `None of your quests are on ${mapName(map)}: ${best.name} has ${best.quests.length}.${any}`
  return `Your quests have no place on a map.${any}`
}

/** Items with how many you have of how many, each with +1 (and what it is for). */
function Items({ label, rows, count, inRaid }: { label: string; rows: readonly Row[]; count: (item: string, d: number) => void; inRaid: boolean }) {
  return (
    <div className="nu-items">
      <span className="qn-label">{label}</span>
      <ul aria-label={label}>
        {rows.map((r) => (
          <li key={r.item} className={r.have >= r.need ? 'nu-enough' : 'nu-short'}>
            <span className="nu-item" title={r.note}>
              {r.item}
            </span>
            <span className="nu-count">
              {r.have}/{r.need}
            </span>
            <button type="button" className="btn sm ghost nu-plus" onClick={() => count(r.item, 1)} aria-label={`${inRaid ? 'Picked up' : 'Add'} one ${r.item}`} title={inRaid ? 'Picked one up: into this raid’s haul' : 'Add one to your stash'}>
              +1
            </button>
          </li>
        ))}
      </ul>
    </div>
  )
}

function Before({ map, mine, byMap, carry, short, count, pick, ask }: { map: string; mine: number; byMap: ReturnType<typeof questsByMap>; carry: ReturnType<typeof takeIn>; short: ReturnType<typeof stillShort>; count: (item: string, d: number) => void; pick: (id: string) => void; ask: (q: string) => void }) {
  const carried = new Set(carry.map((c) => c.item))
  const find = short.filter((n) => !carried.has(n.item))
  return (
    <>
      {mine ? <MapPick map={map} byMap={byMap} pick={pick} /> : null}
      <p className="small nu-line">{whereLine(map, byMap, mine)}</p>
      {carry.length ? <Items label="Take in" rows={carry.map((c) => ({ item: c.item, have: c.have, need: c.need, note: `${c.quests.join(', ')}: left on ${mapName(map)}` }))} count={count} inRaid={false} /> : null}
      {carry.some((c) => c.have < c.need) ? <p className="small warn-text nu-line">Get these before you go: the quest leaves them on the map.</p> : null}
      {find.length ? <Items label="Still to find" rows={find.slice(0, 6).map((n) => ({ item: n.item, have: n.have, need: n.need, note: n.quests.join(', ') }))} count={count} inRaid={false} /> : null}
      {mine ? (
        <div className="btn-row nu-actions">
          <button type="button" className="btn sm" onClick={() => ask('Plan my raid')} title="One route through your quests that fits the raid time, drawn on the map">
            Plan my raid
          </button>
          <button type="button" className="btn sm ghost" onClick={() => ask('What should I take?')}>
            What to take
          </button>
        </div>
      ) : null}
    </>
  )
}

function During({ state, map, now, short, hasQuests, count, ask }: { state: SessionState; map: string; now: number; short: ReturnType<typeof stillShort>; hasQuests: boolean; count: (item: string, d: number) => void; ask: (q: string) => void }) {
  const t = timeAdvice(state.raidClock!, now)
  const carrying = Object.entries(state.stash.haul).filter(([, n]) => n > 0)
  const worth = worthText(worthOf(state.stash.haul))
  const up = (state.raidMap.active[map] ?? []).length
  return (
    <>
      <p className={`nu-time nu-t-${t.level}`}>{t.text}</p>
      {t.level === 'head' || t.level === 'go' ? (
        <div className="btn-row nu-actions">
          <button type="button" className={`btn sm${t.level === 'go' ? ' primary' : ''}`} onClick={() => ask('Safest way out')}>
            Safest way out
          </button>
          <span className="small muted">{up ? `${plural(up, 'balloon')} marked up.` : 'Mark the balloons you see up (Raid, under the map) and the way out uses them.'}</span>
        </div>
      ) : null}
      {short.length ? (
        <Items label="Look out for" rows={short.slice(0, 6).map((n) => ({ item: n.item, have: n.have, need: n.need, note: n.quests.join(', ') }))} count={count} inRaid />
      ) : hasQuests ? (
        <p className="small qn-have nu-line">Your quests have every item they need.</p>
      ) : null}
      <div className="nu-carry">
        <span className="qn-label">Carrying</span>
        {carrying.length ? (
          <ul aria-label="Carrying">
            {carrying.map(([item, n]) => (
              <li key={item}>
                {n} {item}
                <button type="button" className="nu-minus" onClick={() => count(item, -1)} aria-label={`One ${item} fewer`} title="One fewer (dropped, used, or counted by mistake)">
                  −
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <span className="small muted">Nothing noted yet. Press +1 as you pick up what your quests need, or say “picked up 2 flour”.</span>
        )}
        {worth ? <span className="small muted nu-worth">{plural(countOf(state.stash.haul), 'item')}, {worth}.</span> : null}
      </div>
    </>
  )
}

function After({ state, map, byMap, pick, ask }: { state: SessionState; map: string; byMap: ReturnType<typeof questsByMap>; pick: (id: string) => void; ask: (q: string) => void }) {
  const last = state.expeditions.find((e) => e.id === state.lastExpedition?.id)
  const ready = questsReady(state.stash)
  const sp = spare(state.stash)
  const n = last ? countOf(last.haul) : 0
  const worth = last ? worthText(worthOf(last.haul)) : ''
  const best = byMap.best ? byMap.maps.find((m) => m.map === byMap.best) : undefined
  return (
    <>
      {last ? (
        <p className="small nu-line">
          {last.outcome === 'extracted' ? `Got out of ${mapName(last.map)}` : `Died on ${mapName(last.map)}`}
          {n ? (last.outcome === 'extracted' ? `: ${plural(n, 'item')} into your stash` : `: ${plural(n, 'item')} lost`) : ''}
          {worth ? ` (${worth})` : ''}.
        </p>
      ) : null}
      {ready.length ? (
        <p className="small nu-line">
          <span className="qn-label">Ready</span> {ready.map((q) => q.name).join(', ')}: you have what {ready.length === 1 ? 'it needs' : 'they need'}. Press Done when {ready.length === 1 ? 'it is' : 'they are'} finished.
        </p>
      ) : null}
      {sp.items ? (
        <p className="small nu-line">
          <span className="qn-label">Spare</span> {plural(sp.items, 'item')} no quest still needs{worthText(sp.worth) ? `, ${worthText(sp.worth)}` : ''}.{' '}
          <button type="button" className="link-btn" onClick={() => ask('What can I sell?')}>
            Which?
          </button>
        </p>
      ) : null}
      {best ? (
        <>
          <p className="small nu-line">
            <span className="qn-label">Next raid</span> {best.name} has {best.quests.length} of your quests{best.map === map ? ' (the map you have picked)' : ''}.
          </p>
          <MapPick map={map} byMap={byMap} pick={pick} />
        </>
      ) : null}
      <div className="btn-row nu-actions">
        <button type="button" className="btn sm ghost" onClick={() => ask('How am I doing?')}>
          How am I doing?
        </button>
      </div>
    </>
  )
}
