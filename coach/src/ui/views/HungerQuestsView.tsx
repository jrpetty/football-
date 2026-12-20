// HUNGER: the Quests & stash tab. Every quest by giver: where to go, what it needs against what you have
// (your stash and this raid's haul), "I'm on it" and "Done", and Show on map. What to bring next raid, what
// to keep and what can go, and your stash and haul to edit. All kept on this PC; saying it updates it too.

import '../hungerQuests.css'
import { useMemo, useState, type KeyboardEvent } from 'react'
import type { CoachSettings } from '../../core/settings.ts'
import { ItemIcon, ItemPicturesPanel } from '../components/ItemIcon.tsx'
import { StashScan } from '../components/StashScan.tsx'
import { CraftPanel } from '../components/CraftPanel.tsx'
import { GIVERS, addToHaul, addToStash, markActive, questPlaces, setCount, stashPlan, stepLine, type Quest, type QuestState, type StashBook } from '../../core/hunger/quests.ts'
import { FILTER_WORDS, STATE_WORDS, filterCounts, itemFacts, itemNeeds, itemSearch, mapName, missingRequires, questGroups, questSummary, typeWords, type ItemNeed, type QuestFilter } from '../../core/hunger/questView.ts'
import type { CoachSession, SessionState } from '../session.ts'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly settings: CoachSettings
  readonly capturing: boolean
  /** Open the Map tab (after "Show on map"). */
  readonly onOpenMap: () => void
}

const FILTERS: readonly QuestFilter[] = ['all', 'active', 'open', 'soon', 'done']
const STATE_BADGE: Readonly<Record<QuestState, string>> = { done: 'neutral', active: 'ok', open: 'moderate', soon: 'warn', locked: 'insufficient' }
type PlanTab = 'now' | 'soon' | 'keep' | 'spare'
type MapNote = { readonly text: string; readonly needsAtlas: string | null }

const slug = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, '-')

export function HungerQuestsView({ state, session, onOpenMap }: Props) {
  const book = state.stash
  const [filter, setFilter] = useState<QuestFilter>(() => (state.stash.active.length ? 'active' : 'all'))
  const [search, setSearch] = useState('')
  const [scan, setScan] = useState(false)
  const [giver, setGiver] = useState<string | null>(null)
  const [raidNote, setRaidNote] = useState<string | null>(null)
  const [mapNotes, setMapNotes] = useState<Readonly<Record<string, MapNote>>>({})
  const [allNote, setAllNote] = useState<MapNote | null>(null)
  // One live region, on the page from the start: screen readers miss a status that appears with its text.
  const [said, setSaid] = useState('')

  // Every change starts from the latest book (two quick clicks must not lose one).
  const update = (f: (b: StashBook) => StashBook) => session.setStash(f(session.getState().stash))
  // Done takes the quest's items out of the stash; unticking it puts them back (while the app is open).
  const toggleDone = (id: string, isDone: boolean) => {
    const text = isDone ? session.unfinishQuest(id) : session.finishQuest(id).text
    setMapNotes((m) => ({ ...m, [id]: { text, needsAtlas: null } }))
    setSaid(text)
  }

  const groups = useMemo(() => questGroups(book, filter, search, giver), [book, filter, search, giver])
  const counts = useMemo(() => filterCounts(book), [book])
  const summary = useMemo(() => questSummary(book), [book])
  const plan = useMemo(() => stashPlan(book), [book])

  // What a drawing said, under its quest (key: the quest's id) or under the list (every quest you are on: key null).
  const showOnMap = (r: { text: string; shown: boolean; needsAtlas: string | null }, key: string | null) => {
    const note = { text: r.text, needsAtlas: r.needsAtlas }
    if (key) setMapNotes((m) => ({ ...m, [key]: note }))
    else setAllNote(note)
    setSaid(r.text)
    if (r.shown) onOpenMap()
  }
  const endRaid = (extracted: boolean) => {
    const text = session.endHaul(extracted)
    setRaidNote(text)
    setSaid(text)
  }

  return (
    <div className="page hunger-quests">
      <p className="sr-only" role="status">
        {said}
      </p>
      <div>
        <h1>Quests &amp; stash</h1>
        <p className="lede">Where to go for each quest, what it needs against what you have, what to bring next raid and what you can sell.</p>
      </div>

      <section className="panel hq-summary" aria-label="At a glance">
        <div className="hq-stats">
          <Stat value={String(summary.active)} label={summary.active === 1 ? 'quest on' : 'quests on'} sub={summary.active ? null : 'Press “I’m on it” on a quest'} />
          <Stat value={String(summary.shortCount)} label={summary.forActive ? 'items short for them' : 'items short (open story quests)'} sub={summary.shortTop.length ? summary.shortTop.join(', ') : 'Nothing short'} tone={summary.shortCount ? 'warn' : 'ok'} />
          <Stat value={String(summary.haul)} label="in this raid’s haul" sub={summary.haul ? 'Goes into your stash when you extract' : 'Say “I found 3 flour”'} />
          <Stat value={`${summary.done}/${summary.total}`} label="quests done" sub={null} />
        </div>
        <div className="hq-raid btn-row">
          <span className="small">Expedition over?</span>
          <button type="button" className="btn sm primary" onClick={() => endRaid(true)}>
            I extracted
          </button>
          <button type="button" className="btn sm" onClick={() => endRaid(false)}>
            I died
          </button>
          {raidNote ? <span className="small">{raidNote}</span> : null}
        </div>
        <p className="small muted hq-voice">Kept on this PC. Say “I found 3 flour”, “I have 12 rye in my stash”, “I’m on the watchtowers quest” or “done the watchtowers quest” and it updates here.</p>
      </section>

      <div className="hq-layout">
        <section className="panel hq-quests" aria-labelledby="hq-q-h">
          <div className="panel-head">
            <h2 id="hq-q-h">Quests</h2>
            {summary.active ? (
              <button type="button" className="btn sm" onClick={() => showOnMap(session.plotMyQuests(), null)}>
                Show my quests on the map
              </button>
            ) : null}
          </div>
          {allNote ? <MapNoteLine note={allNote} onOpenMap={onOpenMap} /> : null}
          <div className="hq-filters">
            <span className="segmented sm" role="radiogroup" aria-label="Which quests">
              {FILTERS.map((f) => (
                <button key={f} type="button" role="radio" aria-checked={filter === f} onClick={() => setFilter(f)}>
                  {FILTER_WORDS[f]} <span className="hq-count">{counts[f]}</span>
                </button>
              ))}
            </span>
            <input type="search" className="hq-search" placeholder="Search quests, givers, items, places" aria-label="Search quests" value={search} onChange={(e) => setSearch(e.target.value)} />
          </div>
          <div className="filters hq-givers" role="group" aria-label="Quest giver">
            <button type="button" className="chip" aria-pressed={giver === null} onClick={() => setGiver(null)}>
              All givers
            </button>
            {GIVERS.map((g) => (
              <button key={g.name} type="button" className="chip" aria-pressed={giver === g.name} title={g.where} onClick={() => setGiver(giver === g.name ? null : g.name)}>
                {g.name}
              </button>
            ))}
          </div>

          {groups.length ? (
            groups.map((g) => (
              <section key={g.giver.name} className="hq-group" aria-labelledby={`hq-g-${slug(g.giver.name)}`}>
                <div className="hq-group-head">
                  <h3 id={`hq-g-${slug(g.giver.name)}`}>{g.giver.name}</h3>
                  <span className="small muted">{g.giver.where}</span>
                </div>
                <ul className="hq-cards">
                  {g.rows.map((r) => (
                    <QuestCard
                      key={r.quest.id}
                      quest={r.quest}
                      state={r.state}
                      book={book}
                      note={mapNotes[r.quest.id] ?? null}
                      onActive={() => update((b) => markActive(b, r.quest.id, r.state !== 'active'))}
                      onDone={() => toggleDone(r.quest.id, r.state === 'done')}
                      onItem={(item, n) => update((b) => addToStash(b, item, n))}
                      onShow={() => showOnMap(session.showQuests([r.quest.id]), r.quest.id)}
                      onOpenMap={onOpenMap}
                    />
                  ))}
                </ul>
              </section>
            ))
          ) : (
            <p className="empty">{emptyText(filter, search, giver)}</p>
          )}
        </section>

        <div className="hq-side">
          <PlanPanel plan={plan} forActive={summary.forActive} />
          <button type="button" className="btn primary scan-open" onClick={() => setScan(true)}>
            ⌗ Scan my stash from the screen
          </button>
          <StashPanel book={book} plan={plan} update={update} onSaid={setSaid} />
          <CraftPanel book={book} />
        </div>
        {scan ? <StashScan session={session} state={state} onClose={() => setScan(false)} /> : null}
      </div>
    </div>
  )
}

function emptyText(filter: QuestFilter, search: string, giver: string | null): string {
  if (search.trim()) return `No quest matches “${search.trim()}”${giver ? ` from ${giver}` : ''}.`
  if (filter === 'active') return 'You are not on any quest yet. Press “I’m on it” on a quest, or say “I’m on the … quest”.'
  if (filter === 'done') return 'No quests ticked off yet.'
  if (filter === 'soon') return 'Nothing opens next: finish an open quest first.'
  return 'No quests here.'
}

function Stat({ value, label, sub, tone }: { value: string; label: string; sub: string | null; tone?: 'warn' | 'ok' }) {
  return (
    <div className={`hq-stat${tone ? ` ${tone}` : ''}`}>
      <span className="hq-stat-value">{value}</span>
      <span className="hq-stat-label small">{label}</span>
      {sub ? <span className="hq-stat-sub small muted">{sub}</span> : null}
    </div>
  )
}

function MapNoteLine({ note, onOpenMap }: { note: MapNote; onOpenMap: () => void }) {
  // The answer may already name the Map tab's "Get place positions" button; then add only the way there.
  const hinted = /get place positions/i.test(note.text)
  return (
    <p className="small hq-mapnote">
      {note.text}
      {note.needsAtlas || hinted ? (
        <>
          {' '}
          <button type="button" className="link-btn" onClick={onOpenMap}>
            Open the Map tab
          </button>
          {note.needsAtlas && !hinted ? <> and press “Get place positions” for {mapName(note.needsAtlas)}.</> : null}
        </>
      ) : null}
    </p>
  )
}

// --- One quest -----------------------------------------------------------------------------------------

interface CardProps {
  readonly quest: Quest
  readonly state: QuestState
  readonly book: StashBook
  readonly note: MapNote | null
  readonly onActive: () => void
  readonly onDone: () => void
  readonly onItem: (item: string, n: number) => void
  readonly onShow: () => void
  readonly onOpenMap: () => void
}

function QuestCard({ quest: q, state, book, note, onActive, onDone, onItem, onShow, onOpenMap }: CardProps) {
  const needs = itemNeeds(q, book)
  const places = questPlaces(q)
  const waits = state === 'locked' || state === 'soon' ? missingRequires(q, book) : []
  const onMap = places.length > 0 || !!q.gameId
  return (
    <li className={`hq-card hq-${state}`}>
      <div className="hq-card-head">
        <span className={`badge ${STATE_BADGE[state]}`}>{STATE_WORDS[state]}</span>
        <h4 className="hq-name">{q.name}</h4>
      </div>
      <span className="small muted">
        {typeWords(q)}
        {q.difficulty ? ` · ${q.difficulty}` : ''}
      </span>
      {waits.length ? (
        <p className="small hq-waits">
          <span className="hq-label">Opens after</span> {waits.map((w) => `${w.name}${w.giver !== q.giver ? ` (${w.giver})` : ''}`).join(' and ')}
        </p>
      ) : null}
      {places.length ? (
        <p className="small hq-where">
          <span className="hq-label">Where</span> {places.map((p) => (p.place ? `${p.place} (${mapName(p.map)})` : mapName(p.map))).join(' · ')}
        </p>
      ) : null}
      {needs.length ? (
        <ul className="hq-needs" aria-label={`What ${q.name} needs`}>
          {needs.map((n) => (
            <NeedRow key={n.item} n={n} onAdd={(d) => onItem(n.item, d)} />
          ))}
        </ul>
      ) : null}
      <details className="hq-steps">
        <summary>
          Steps ({q.steps.length}){q.rewards.length ? ' and rewards' : ''}
        </summary>
        <ol className="small">
          {q.steps.map((s, i) => (
            <li key={i}>{stepLine(s)}</li>
          ))}
        </ol>
        {q.tips.length ? (
          <ul className="small muted hq-tips">
            {q.tips.map((t) => (
              <li key={t}>{t}</li>
            ))}
          </ul>
        ) : null}
        {q.rewards.length ? (
          <p className="small muted">
            <span className="hq-label">Rewards</span> {q.rewards.slice(0, 6).join(', ')}
            {q.rewards.length > 6 ? `, and ${q.rewards.length - 6} more` : ''}
          </p>
        ) : null}
      </details>
      <div className="btn-row hq-actions">
        {state !== 'done' ? (
          <button type="button" className="btn sm hq-on" aria-pressed={state === 'active'} onClick={onActive}>
            I’m on it{state === 'active' ? <span aria-hidden="true"> ✓</span> : null}
          </button>
        ) : null}
        <button type="button" className="btn sm hq-done" aria-pressed={state === 'done'} onClick={onDone} title={state === 'done' ? 'Untick (repeatable quests: to do it again)' : 'Tick it off'}>
          Done{state === 'done' ? <span aria-hidden="true"> ✓</span> : null}
        </button>
        <button type="button" className="btn sm ghost" disabled={!onMap} onClick={onShow} title={onMap ? 'Show where it is on the Map tab' : 'Done in the Chateau: no place on a map'}>
          Show on map
        </button>
      </div>
      {note ? <MapNoteLine note={note} onOpenMap={onOpenMap} /> : null}
    </li>
  )
}

function NeedRow({ n, onAdd }: { n: ItemNeed; onAdd: (d: number) => void }) {
  const facts = itemFacts(n.item)
  const got = n.stash + n.haul
  const pct = Math.min(100, Math.round((got / Math.max(1, n.need)) * 100))
  return (
    <li className={`hq-need${n.enough ? ' ok' : ''}`}>
      <ItemIcon name={n.item} size={26} />
      <span className="hq-need-name" title={facts.worth ? `Worth ${facts.worth} each` : undefined}>
        {n.item}
      </span>
      <span className="hq-need-count small" aria-label={`You have ${got} of ${n.need}`}>
        <b>{got}</b>/{n.need}
        {n.haul ? <span className="muted"> ({n.haul} on you)</span> : null}
      </span>
      <span className="hq-pms">
        <button type="button" className="btn sm ghost hq-pm" aria-label={`One fewer ${n.item} in your stash`} disabled={!n.stash} onClick={() => onAdd(-1)}>
          −
        </button>
        <button type="button" className="btn sm ghost hq-pm" aria-label={`One more ${n.item} in your stash`} onClick={() => onAdd(1)}>
          +
        </button>
      </span>
      <span className="hq-bar" aria-hidden="true">
        <span style={{ width: `${pct}%` }} />
      </span>
      {facts.look ? <span className="hq-look small muted">Looks like: {facts.look}</span> : null}
    </li>
  )
}

// --- Bring, keep, sell -----------------------------------------------------------------------------------

function PlanPanel({ plan, forActive }: { plan: ReturnType<typeof stashPlan>; forActive: boolean }) {
  const shortNow = plan.now.filter((n) => n.short > 0).length
  const shortSoon = plan.soon.filter((n) => n.short > 0).length
  // Follows the most useful list until the player picks one themselves.
  const [picked, setTab] = useState<PlanTab | null>(null)
  const tab: PlanTab = picked ?? (shortNow ? 'now' : shortSoon ? 'soon' : 'keep')
  const tabs: readonly [PlanTab, string, number][] = [
    ['now', 'Bring', shortNow],
    ['soon', 'Next up', shortSoon],
    ['keep', 'Keep', plan.keep.length],
    ['spare', 'Spare', plan.spare.length],
  ]
  const lede: Readonly<Record<PlanTab, string>> = {
    now: forActive ? 'Short for the quests you are on: collect these next expedition.' : 'Short for the open story quests (tell me which you are on to narrow it).',
    soon: 'For the quests that open next: worth picking up when you see them.',
    keep: 'Hold on to these: a quest still to do, your kit or crafting wants them.',
    spare: 'No quest still to do needs these: sell them or put them to use.',
  }
  return (
    <section className="panel hq-plan" aria-labelledby="hq-p-h">
      <div className="panel-head">
        <h2 id="hq-p-h">Bring, keep, sell</h2>
      </div>
      <span className="segmented sm" role="radiogroup" aria-label="Which list">
        {tabs.map(([id, label, n]) => (
          <button key={id} type="button" role="radio" aria-checked={tab === id} onClick={() => setTab(id)}>
            {label} <span className="hq-count">{n}</span>
          </button>
        ))}
      </span>
      <p className="small muted hq-plan-lede">{lede[tab]}</p>
      {tab === 'now' || tab === 'soon' ? (
        <NeedList needs={tab === 'now' ? plan.now : plan.soon} empty={tab === 'now' ? 'Nothing to collect: your stash covers these quests.' : 'Nothing extra for the quests that open next.'} />
      ) : tab === 'keep' ? (
        plan.keep.length ? (
          <ul className="hq-list">
            {plan.keep.map((k) => (
              <ItemLine key={k.item} item={k.item} right={`keep ${k.keep} of ${k.have}`} why={k.why} tone="ok" />
            ))}
          </ul>
        ) : (
          <p className="small muted">Nothing in your stash yet. Add items below, or say “I have 12 rye in my stash”.</p>
        )
      ) : plan.spare.length ? (
        <ul className="hq-list">
          {plan.spare.map((s) => (
            <ItemLine key={s.item} item={s.item} right={`${s.spare} spare`} why={`${s.why}${s.value ? ` · worth ${s.value} each` : ''}`} tone="neutral" />
          ))}
        </ul>
      ) : (
        <p className="small muted">Nothing spare: everything you told me about is wanted.</p>
      )}
    </section>
  )
}

function NeedList({ needs, empty }: { needs: ReturnType<typeof stashPlan>['now']; empty: string }) {
  const sorted = [...needs].sort((a, b) => b.short - a.short || a.item.localeCompare(b.item))
  if (!sorted.length) return <p className="small muted">{empty}</p>
  return (
    <ul className="hq-list">
      {sorted.map((n) => (
        <ItemLine key={n.item} item={n.item} right={n.short ? `${n.short} short` : 'enough'} why={`have ${n.have} of ${n.need} · ${n.quests.join(', ')}`} tone={n.short ? 'warn' : 'ok'} />
      ))}
    </ul>
  )
}

function ItemLine({ item, right, why, tone }: { item: string; right: string; why: string; tone: 'warn' | 'ok' | 'neutral' }) {
  const facts = itemFacts(item)
  return (
    <li className="hq-line">
      <span className="hq-line-name">{item}</span>
      <span className={`badge ${tone}`}>{right}</span>
      <span className="hq-line-why small muted">{why}</span>
      {facts.look ? <span className="hq-look small muted">Looks like: {facts.look}</span> : null}
    </li>
  )
}

// --- Your stash and this raid's haul ---------------------------------------------------------------------

const LIST_CAP = 150

interface StashProps {
  readonly book: StashBook
  readonly plan: ReturnType<typeof stashPlan>
  readonly update: (f: (b: StashBook) => StashBook) => void
  readonly onSaid: (text: string) => void
}

function StashPanel({ book, plan, update, onSaid }: StashProps) {
  const [query, setQuery] = useState('')
  const [qty, setQty] = useState('1')
  const [pick, setPick] = useState<string | null>(null)
  const [added, setAdded] = useState<string | null>(null)
  const hits = useMemo(() => itemSearch(query, 8), [query])
  // The highlighted suggestion: the one clicked or arrowed to, else an exact match, else the best hit.
  const chosen = (pick && hits.includes(pick) ? pick : null) ?? hits.find((h) => h.toLowerCase() === query.trim().toLowerCase()) ?? hits[0] ?? null
  const kinds = Object.keys(book.stash).length
  const total = Object.values(book.stash).reduce((a, b) => a + b, 0)
  const n = Math.max(1, Math.min(100_000, Math.round(Number(qty) || 1)))
  const q = query.trim().toLowerCase()
  const stash = Object.entries(book.stash)
    .filter(([name]) => !q || name.toLowerCase().includes(q))
    .sort((a, b) => a[0].localeCompare(b[0]))
  const haul = Object.entries(book.haul).sort((a, b) => a[0].localeCompare(b[0]))
  const spare = new Map(plan.spare.map((s) => [s.item, s.spare]))
  const keep = new Map(plan.keep.map((k) => [k.item, k.why]))

  const add = (where: 'stash' | 'haul', item = chosen) => {
    if (!item) return
    update((b) => (where === 'stash' ? addToStash(b, item, n) : addToHaul(b, item, n)))
    const text = `Added ${n} ${item} to ${where === 'stash' ? 'your stash' : 'this raid’s haul'}.`
    setAdded(text)
    onSaid(text)
    setQuery('')
    setPick(null)
    setQty('1')
  }
  const onKey = (e: KeyboardEvent<HTMLInputElement>) => {
    if ((e.key === 'ArrowDown' || e.key === 'ArrowUp') && hits.length) {
      e.preventDefault()
      const i = chosen ? hits.indexOf(chosen) : 0
      setPick(hits[(i + (e.key === 'ArrowDown' ? 1 : hits.length - 1)) % hits.length] ?? null)
    }
    if (e.key === 'Enter' && chosen) add('stash')
    if (e.key === 'Escape') (setQuery(''), setPick(null))
  }

  return (
    <section className="panel hq-stash" aria-labelledby="hq-s-h">
      <div className="panel-head">
        <h2 id="hq-s-h">Your stash</h2>
        <span className="small muted">{kinds ? `${kinds} ${kinds === 1 ? 'kind' : 'kinds'}, ${total} ${total === 1 ? 'item' : 'items'}` : 'Empty'}</span>
      </div>
      <ItemPicturesPanel />
      <div className="hq-add">
        <input
          type="search"
          role="combobox"
          className="hq-search"
          placeholder="Find an item, e.g. flour"
          aria-label="Find or add an item"
          aria-autocomplete="list"
          aria-expanded={hits.length > 0}
          aria-controls={hits.length ? 'hq-item-list' : undefined}
          aria-activedescendant={chosen ? `hq-opt-${hits.indexOf(chosen)}` : undefined}
          value={query}
          onChange={(e) => (setQuery(e.target.value), setPick(null), setAdded(null))}
          onKeyDown={onKey}
        />
        <input type="number" className="hq-qty" min={1} value={qty} onChange={(e) => setQty(e.target.value)} aria-label="How many" />
      </div>
      {hits.length ? (
        <ul className="hq-suggest" role="listbox" id="hq-item-list" aria-label="Items">
          {hits.map((h, i) => {
            const f = itemFacts(h)
            return (
              // Arrow keys in the search box move the highlight; a click picks without leaving the box.
              <li key={h} id={`hq-opt-${i}`} role="option" aria-selected={chosen === h} onMouseDown={(e) => e.preventDefault()} onClick={() => setPick(h)}>
                <span className="hq-opt-name">
                  <ItemIcon name={h} size={22} />
                  {h}
                  {book.stash[h] ? <span className="muted small"> · {book.stash[h]} in stash</span> : null}
                </span>
                {f.look ? <span className="muted small">{f.look}</span> : null}
              </li>
            )
          })}
        </ul>
      ) : null}
      {query.trim() && chosen ? (
        <div className="btn-row hq-add-actions">
          <button type="button" className="btn sm primary" onClick={() => add('stash')}>
            Add {n} {chosen} to stash
          </button>
          <button type="button" className="btn sm" onClick={() => add('haul')}>
            Add to this raid’s haul
          </button>
        </div>
      ) : query.trim() ? (
        <p className="small muted hq-add-actions">Nothing in the item list matches “{query.trim()}”.</p>
      ) : null}
      {added ? <p className="small">{added}</p> : null}

      <h3 className="hq-sub">In your stash</h3>
      {stash.length ? (
        <ul className="hq-rows">
          {stash.slice(0, LIST_CAP).map(([name, count]) => (
            <CountRow
              key={name}
              name={name}
              count={count}
              tag={spare.has(name) ? { text: `${spare.get(name)} spare`, tone: 'neutral' } : keep.has(name) ? { text: 'keep', tone: 'ok', title: keep.get(name) } : null}
              onSet={(v) => update((b) => setCount(b, name, v))}
            />
          ))}
        </ul>
      ) : (
        <p className="small muted">{q ? `Nothing called “${query.trim()}” in your stash.` : 'Nothing noted yet. Search above to add items, or say “I have 12 rye in my stash”.'}</p>
      )}
      {stash.length > LIST_CAP ? <p className="small muted">And {stash.length - LIST_CAP} more: search to find them.</p> : null}

      <h3 className="hq-sub">This raid’s haul</h3>
      {haul.length ? (
        <ul className="hq-rows">
          {haul.map(([name, count]) => (
            <CountRow key={name} name={name} count={count} tag={null} onSet={(v) => update((b) => addToHaul(b, name, v - (b.haul[name] ?? 0)))} />
          ))}
        </ul>
      ) : (
        <p className="small muted">Nothing picked up this raid. Say “I found 3 flour” during the expedition; it goes into your stash when you extract.</p>
      )}
    </section>
  )
}

function CountRow({ name, count, tag, onSet }: { name: string; count: number; tag: { text: string; tone: string; title?: string } | null; onSet: (v: number) => void }) {
  const facts = itemFacts(name)
  const commit = (raw: string) => {
    const v = Math.round(Number(raw))
    if (Number.isFinite(v) && v >= 0 && v !== count) onSet(v)
  }
  return (
    <li className="hq-row">
      <ItemIcon name={name} size={30} count={count} />
      <span className="hq-row-name" title={facts.look ?? undefined}>
        {name}
        {tag ? (
          <span className={`badge ${tag.tone}`} title={tag.title}>
            {tag.text}
          </span>
        ) : null}
      </span>
      <span className="hq-pms">
        <button type="button" className="btn sm ghost hq-pm" aria-label={`One fewer ${name}`} onClick={() => onSet(count - 1)}>
          −
        </button>
        <input
          key={`${name}-${count}`}
          type="number"
          className="hq-qty"
          min={0}
          defaultValue={count}
          aria-label={`How many ${name}`}
          onBlur={(e) => commit(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') (e.target as HTMLInputElement).blur()
          }}
        />
        <button type="button" className="btn sm ghost hq-pm" aria-label={`One more ${name}`} onClick={() => onSet(count + 1)}>
          +
        </button>
        <button type="button" className="btn sm ghost hq-pm hq-remove" aria-label={`Remove ${name}`} title="Remove" onClick={() => onSet(0)}>
          ×
        </button>
      </span>
    </li>
  )
}
