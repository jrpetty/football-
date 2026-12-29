// HUNGER: "Next up" on the Main screen: what to do now. Before a raid: which map has the quests you are on (one click
// to switch), what to take in, what is still to find. During one: how the time stands (with the way out when it is
// short), what to look out for, what you carry and about what it is worth, with +1 and − to count as you go. After
// one: what it brought out or lost, quests that now have what they need, what is spare, where to go next. Counts
// go in this raid's haul while a raid timer is set, else the stash.

import { useEffect, useMemo, useState } from 'react'
import { MAPS } from '../../core/hunger/data.ts'
import { myQuests } from '../../core/hunger/quests.ts'
import { ItemIcon } from './ItemIcon.tsx'
import { StashScan } from './StashScan.tsx'
import { RaidRecap } from './RaidRecap.tsx'
import { GunPicker } from './GunPicker.tsx'
import { ShareCard } from './ShareCard.tsx'
import { ChallengeCard, ChallengeRules } from './ChallengeCard.tsx'
import { DeathReviewLine, MapBriefingCard, QuestRaidsCard } from './RaidInsights.tsx'
import { verdicts, type ItemVerdict } from '../../core/hunger/inventory.ts'
import { countOf, questsByMap, questsReady, raidPhase, spare, stillShort, takeIn, timeAdvice, worthOf, worthText, type MapQuests } from '../../core/hunger/raidFlow.ts'
import { CHECK_REACH, KEY_CAUTION, type Check } from '../../core/hunger/checks.ts'
import { wayWords } from '../../core/hunger/opener.ts'
import { rateWords } from '../../core/hunger/keyLog.ts'
import { keyLogLine, keyStats } from '../../core/hunger/keyLogView.ts'
import { isAtlasMap } from '../../core/hunger/atlas.ts'
import { CheckToggles } from './CheckToggles.tsx'
import { roundM } from '../../core/hunger/atlas.ts'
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
  const [scan, setScan] = useState(false)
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
      {phase === 'during' ? <During state={state} session={session} map={map} now={now} short={short} hasQuests={mine.length > 0} count={count} ask={ask} /> : null}
      {phase === 'before' ? <Before state={state} session={session} map={map} mine={mine.length} byMap={byMap} carry={takeIn(mine, book, map)} short={short} count={count} pick={pick} ask={ask} /> : null}
      {phase === 'after' ? <After state={state} session={session} say={setSaid} map={map} byMap={byMap} pick={pick} ask={ask} /> : null}
      <Seen state={state} now={now} />
      {phase !== 'during' ? <StashCheck state={state} now={now} onScan={() => setScan(true)} /> : null}
      {scan ? <StashScan session={session} state={state} onClose={() => setScan(false)} /> : null}
      <p className="small nu-said" role="status" title={said || undefined}>
        {said}
      </p>
    </section>
  )
}

/** What the screen just showed: an item grid judged item by item, or an item being picked up (live help only). */
function Seen({ state, now }: { state: SessionState; now: number }) {
  const read = state.itemsRead && now - state.itemsRead.at < 120_000 ? state.itemsRead : null
  const pick = state.pickupNote && now - state.pickupNote.at < 30_000 ? state.pickupNote : null
  if (!read && !pick) return null
  return (
    <>
      {read ? (
        <p className="small nu-line nu-seen">
          <span className="qn-label">{read.view === 'stash' ? 'Your stash on screen' : read.view === 'backpack' ? 'Your bag on screen' : 'On screen'}</span> {read.line}
          {read.slots ? (
            <span className="muted">
              {' '}
              Read {read.slots.filled} slots on this PC{read.slots.unsure ? `, ${read.slots.unsure} not sure of (Scan my stash shows them)` : ''}.
            </span>
          ) : null}
          {read.unknown.length ? <span className="muted"> Not recognised: {read.unknown.slice(0, 4).join(', ')}.</span> : null}
        </p>
      ) : null}
      {pick ? (
        <p className="small nu-line nu-seen">
          <span className="qn-label">{pick.item}</span> {pick.text}
        </p>
      ) : null}
    </>
  )
}

/** Every item in the stash: need next, save, or you don't need (and about what the spare ones sell for). */
function StashCheck({ state, now, onScan }: { state: SessionState; now: number; onScan: () => void }) {
  const all = useMemo(() => verdicts(state.stash), [state.stash])
  const read = state.itemsRead?.view === 'stash' ? state.itemsRead.at : null
  const scanBtn = (
    <button type="button" className="btn sm nu-scan" onClick={onScan}>
      ⌗ Scan my stash
    </button>
  )
  if (!all.length)
    return (
      <div className="nu-line nu-empty-stash">
        <p className="small muted">Open your stash in the Chateau while Sightline watches and it counts every item and tells you what to keep. With the item pictures downloaded it does this on this PC, no AI needed.</p>
        {scanBtn}
      </div>
    )
  const next = all.filter((v) => v.verdict === 'next')
  const save = all.filter((v) => v.verdict === 'save')
  const spare = all.filter((v) => v.spare > 0)
  const copper = spare.reduce((s, v) => s + v.spareCopper, 0)
  return (
    <details className="nu-stash">
      <summary>
        <span className="qn-label">Your stash</span> {next.length} needed next · {save.length} to save · {spare.length} you don’t need
        {read ? <span className="muted"> · read {Math.max(0, Math.round((now - read) / 60_000))} min ago</span> : null}
      </summary>
      <div className="nu-stash-tools">{scanBtn}</div>
      <VerdictList title="Need next" rows={next} show={(v) => `${v.keep} of ${v.have}`} />
      <VerdictList title="Save" rows={save} show={(v) => `${v.keep}`} />
      <VerdictList title={`You don’t need${copper ? ` (about ${worthText({ copper, priced: 1, unpriced: 0 }).replace(/^about /, '')} to sell)` : ''}`} rows={spare} show={(v) => `${v.spare}`} why={(v) => (v.verdict === 'spare' ? v.why : 'more than your quests need')} />
    </details>
  )
}

function VerdictList({ title, rows, show, why = (v) => v.why }: { title: string; rows: readonly ItemVerdict[]; show: (v: ItemVerdict) => string; why?: (v: ItemVerdict) => string }) {
  if (!rows.length) return null
  return (
    <div className="nu-verdict">
      <b className="small">{title}</b>
      <ul aria-label={title}>
        {rows.map((v) => (
          <li key={v.item} className="small">
            <ItemIcon name={v.item} size={24} />
            <span className="nu-count">{show(v)}</span> {v.item} <span className="muted">· {why(v)}</span>
          </li>
        ))}
      </ul>
    </div>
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
            <ItemIcon name={r.item} size={26} />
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

function Before({ state, session, map, mine, byMap, carry, short, count, pick, ask }: { state: SessionState; session: CoachSession; map: string; mine: number; byMap: ReturnType<typeof questsByMap>; carry: ReturnType<typeof takeIn>; short: ReturnType<typeof stillShort>; count: (item: string, d: number) => void; pick: (id: string) => void; ask: (q: string) => void }) {
  const carried = new Set(carry.map((c) => c.item))
  const find = short.filter((n) => !carried.has(n.item))
  return (
    <>
      {mine ? <MapPick map={map} byMap={byMap} pick={pick} /> : null}
      <p className="small nu-line">{whereLine(map, byMap, mine)}</p>
      <MapBriefingCard session={session} map={map} />
      <Checks state={state} session={session} map={map} raid={false} />
      {carry.length ? <Items label="Take in" rows={carry.map((c) => ({ item: c.item, have: c.have, need: c.need, note: `${c.quests.join(', ')}: left on ${mapName(map)}` }))} count={count} inRaid={false} /> : null}
      {carry.some((c) => c.have < c.need) ? <p className="small warn-text nu-line">Get these before you go: the quest leaves them on the map.</p> : null}
      <div className="nu-kit">
        <span className="qn-label">Guns you’re taking in</span>
        <GunPicker guns={session.raidKit()} label="Guns you’re taking in" onChange={(g) => session.setRaidKit(g)} />
      </div>
      {find.length ? <Items label="Still to find" rows={find.slice(0, 6).map((n) => ({ item: n.item, have: n.have, need: n.need, note: n.quests.join(', ') }))} count={count} inRaid={false} /> : null}
      <ChallengeCard state={state} session={session} />
      {mine ? (
        <div className="btn-row nu-actions">
          <QuestRaidsCard session={session} pick={pick} />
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

/** "Where did you spawn?": asked for the first minutes of a raid. Your answer is where the place tracker starts from. */
function Spawn({ state, session, map, now }: { state: SessionState; session: CoachSession; map: string; now: number }) {
  const [said, setSaid] = useState('')
  const [open, setOpen] = useState(false)
  const clock = state.raidClock
  const set = state.raidSpawn?.map === map ? state.raidSpawn : null
  const spawns = session.spawns(map)
  if (!clock || !spawns.length) return null
  // Asked for the first five minutes; after that it is one small line you can open.
  const early = now - clock.setAt < 5 * 60_000
  if (set && !open)
    return (
      <p className="small nu-line nu-spawn-set">
        Started {set.label.replace(/^Spawn /, '')}.{' '}
        <button type="button" className="link-btn small" onClick={() => setOpen(true)}>
          Change
        </button>
        {said ? <span className="muted"> {said}</span> : null}
      </p>
    )
  if (!early && !open)
    return (
      <p className="small nu-line">
        <button type="button" className="link-btn small" onClick={() => setOpen(true)}>
          Set where you spawned
        </button>
      </p>
    )
  return (
    <div className="nu-spawn" aria-label="Where you spawned">
      <span className="qn-label">Where did you spawn?</span>
      <div className="chips">
        {spawns.map((s) => (
          <button key={s.key} type="button" className="chip" aria-pressed={set?.key === s.key} onClick={() => (setSaid(session.spawnedAt(s.key, map)), setOpen(false))}>
            {s.label}
          </button>
        ))}
      </div>
      <p className="small muted">Pick it while you are still there. The app then keeps track of you from that spot, and it is the start of this raid's path.</p>
    </div>
  )
}

const CHECK_KIND: Readonly<Record<Check['kind'], string>> = { key: 'Key', vault: 'Vault', door: 'Door', quest: 'Quest', loot: 'Loot' }

/**
 * What is worth checking around you, key spawns first (the must-checks), each with how far and which way, and a
 * tick for the raid. Without a spot for you: the map's key spawns. What can be there, from the game's loot tables.
 */
/** What to open the raid with, from the spawn just picked: the nearest key spawns and the ones on the way to a quest. */
function SpawnOpener({ state, session, map, now }: { state: SessionState; session: CoachSession; map: string; now: number }) {
  const [said, setSaid] = useState('')
  const o = state.spawnOpener
  // For the first five minutes of the raid: after that the check list, which follows you, has taken over.
  if (!o || o.map !== map || !state.raidClock || now - o.at > 5 * 60_000) return null
  const line = (k: { m: number; dir: string; u?: 1 }) => `${roundM(k.m)} m ${k.dir}${k.u ? ', below ground' : ''}`
  return (
    <div className="nu-opener" aria-label="From your spawn">
      <div className="nu-checks-head">
        <span className="qn-label">From your spawn</span>
        <button type="button" className="btn sm" onClick={() => setSaid(session.showOpener())}>
          Show on map
        </button>
        <button type="button" className="link-btn small" aria-label="Close this" onClick={() => session.dismissOpener()}>
          Close
        </button>
      </div>
      <ol>
        {o.keys.map((k) => (
          <li key={k.id}>
            <strong>{k.n > 1 ? `${k.n} key spawns` : 'Key spawn'}</strong> {line(k)}
            {k.n > 1 ? ', side by side' : ''}
            {k.place ? ` · by ${k.place}` : ''}
            <span className="muted nu-check-note">
              {k.note}
              {k.mine ? ` · yours: ${rateWords(k.mine.checks, k.mine.finds)}` : ''}
            </span>
          </li>
        ))}
      </ol>
      {o.more ? <p className="small muted">{o.more} more on the map.</p> : null}
      {o.onWay.map((w) => (
        <p key={w.quest} className="small nu-opener-way">
          On the way to <strong>{w.quest}</strong>
          {w.place ? ` (${w.place}, ${roundM(w.questM)} m ${w.questDir})` : ''}: the key spawn {line(w.key)} {wayWords(w.extraM)}.
        </p>
      ))}
      <p className="small muted">{KEY_CAUTION} Where keys can be, not what is there now.</p>
      {said ? (
        <p className="small" role="status">
          {said}
        </p>
      ) : null}
    </div>
  )
}

function Checks({ state, session, map, raid }: { state: SessionState; session: CoachSession; map: string; raid: boolean }) {
  const [all, setAll] = useState(false)
  // The key spot whose "Found a key" choices are open.
  const [pick, setPick] = useState<string | null>(null)
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const now = useMemo(() => session.checksNow(map), [session, map, state.myPos, state.raidMap.checked, state.checkView, state.keyLog, state.stash, state.atlases, state.raidClock, state.status, state.report, state.mapPictures])
  if (now.held) return raid ? <p className="small muted nu-line nu-checks-held">What to check near you waits for the end of the expedition: live help is off (Coach settings).</p> : null
  const round = now.round
  const set = now.set
  if (!round || !set) return null
  const view = state.checkView
  const mapName = MAPS.find((m) => m.id === map)?.name ?? map
  const tick = (c: Check, on: boolean) => session.setChecked(c.id, on, map)
  const foundHere = (c: Check) => state.raidMap.found.find((f) => f.id === c.id) ?? null
  const atlas = isAtlasMap(map) ? (state.atlases[map] ?? null) : null
  const stats = atlas ? keyStats(state.keyLog, atlas) : null
  // Key spawns side by side share a loot table: say the keys once, not on every row.
  const row = (c: Check, i: number, rows: readonly Check[]) => {
    const prev = rows[i - 1]
    const same = i > 0 && c.kind === 'key' && prev?.kind === 'key' && prev.note === c.note && !!prev.u === !!c.u
    return (
      <li key={c.id} className={`nu-check nu-check-${c.kind}${c.must ? ' must' : ''}${c.done ? ' done' : ''}`}>
        <label>
          <input type="checkbox" checked={c.done} onChange={(e) => tick(c, e.target.checked)} aria-label={`${c.label}${set.located ? `, ${roundM(c.m)} metres ${c.dir}` : ''}: checked`} />
          <span className={`nu-check-kind k-${c.kind}`}>{c.must ? 'Must check' : CHECK_KIND[c.kind]}</span>
          <span className="nu-check-what">
            <span className="nu-check-top">
              <strong>{c.label}</strong>
              {set.located ? (
                <span className="nu-check-where">
                  {roundM(c.m)} m {c.dir}
                </span>
              ) : null}
            </span>
            <span className="muted nu-check-note">
              {c.u ? 'Below ground · ' : ''}
              {same ? 'same keys' : c.note.replace(/; below ground$/, '')}
            </span>
            {c.mine ? <span className="nu-check-mine">Yours: {rateWords(c.mine.checks, c.mine.finds)}</span> : null}
          </span>
        </label>
        {c.kind === 'key' && raid ? (
          <div className="nu-check-found">
            {foundHere(c) ? (
              <>
                <span className="nu-found-on">Found this raid: {foundHere(c)!.key}</span>{' '}
                <button type="button" className="link-btn small" onClick={() => session.unfoundKey(c.id, map)}>
                  Undo
                </button>
              </>
            ) : pick === c.id ? (
              <span className="chips nu-found-pick" role="group" aria-label="Which key did it give?">
                {(c.keys ?? []).map((k) => (
                  <button key={k} type="button" className="chip" onClick={() => (session.foundKey(c.id, k, map), setPick(null))}>
                    {k}
                  </button>
                ))}
                <button type="button" className="chip" onClick={() => (session.foundKey(c.id, null, map), setPick(null))}>
                  Another key
                </button>
                <button type="button" className="link-btn small" onClick={() => setPick(null)}>
                  Cancel
                </button>
              </span>
            ) : (
              <button type="button" className="link-btn small" title="Count a key this spot gave you: it is ticked, and your own hit rate for the spot builds up" onClick={() => ((c.keys ?? []).length === 1 ? session.foundKey(c.id, c.keys![0], map) : setPick(c.id))}>
                Found a key
              </button>
            )}
          </div>
        ) : null}
      </li>
    )
  }
  const reach = CHECK_REACH.find((r) => r.id === set.reach)!
  const within = Number.isFinite(reach.m) ? `within ${reach.m} m` : `on ${mapName}`
  const list = all ? set.checks : set.checks.slice(0, 7)
  const onMap = view.onMap ? session.checkOverlay(map).length : 0
  // With your spot known: the list around you. Without it: the map's key spawns by place, and the toggles for the map.
  return (
    <div className="nu-checks" aria-label={set.located ? 'Worth checking near you' : 'Key spawns on this map'}>
      <div className="nu-checks-head">
        <span className="qn-label">{set.located ? (set.reach === 'map' ? `Check on ${mapName}` : 'Check near you') : `Key spawns on ${mapName}`}</span>
        {raid || set.located ? (
          <span className="small muted">
            Key spawns: {round.done} of {round.spots.length} checked
          </span>
        ) : null}
      </div>
      <CheckToggles session={session} view={view} counts={set.counts} located={set.located} />
      {set.located ? (
        list.length ? (
          <ul>{list.map(row)}</ul>
        ) : (
          <p className="small muted nu-checks-none">
            {view.show.length ? `Nothing of what is switched on ${within}.` : 'Every kind is switched off. Switch one on above.'}
            {set.nextKey && view.show.includes('key') ? ` Nearest key spawn not checked: ${roundM(set.nextKey.m)} m ${set.nextKey.dir}${set.nextKey.u ? ', below ground' : ''}.` : ''}
          </p>
        )
      ) : round.spots.length ? (
        <>
          <p className="small nu-checks-places">
            {round.places.map((p, i) => (
              <span key={p.name}>
                {i ? ' · ' : ''}
                <strong>{p.n}</strong> by {p.name}
                {p.under ? ' (below ground)' : ''}
              </span>
            ))}
          </p>
          <p className="small muted">
            They can hold: {round.keys.slice(0, 5).map(([n, p]) => `${n} (up to ${p >= 10 ? Math.round(p) : p}%)`).join(', ')}. {raid ? 'Pick your spawn above, or say “I’m at” a place, and the list follows you.' : 'In a raid the list follows you, with the key spawns first.'}
          </p>
        </>
      ) : (
        <p className="small muted">The map data shows no key spawns on {mapName}.</p>
      )}
      {set.located && set.checks.length > 7 ? (
        <button type="button" className="link-btn small" onClick={() => setAll(!all)}>
          {all ? 'Fewer' : `All ${set.checks.length}`}
        </button>
      ) : null}
      {set.hidden ? <p className="small muted nu-checks-hidden">{set.hidden === 1 ? '1 more line is' : `${set.hidden} more lines are`} switched off above.</p> : null}
      {set.located && set.boss ? <p className="small nu-check-boss">A miniboss can spawn here.</p> : null}
      <p className="small muted">
        {set.keysLeft || !set.located ? `${KEY_CAUTION} ` : ''}Where things can be, from the game's loot tables: not what is there now.
      </p>
      {stats && atlas && stats.checks ? (
        <details className="nu-keylog">
          <summary>
            Your key log: <strong>{rateWords(stats.checks, stats.finds)}</strong>
          </summary>
          <p className="small">{keyLogLine(atlas, stats)}</p>
          <ul className="small">
            {stats.spots.slice(0, 5).map((x) => (
              <li key={x.id}>
                {x.where}: {rateWords(x.checks, x.finds)}
              </li>
            ))}
          </ul>
          <p className="small muted">
            Your own count: a tick is a check, “Found a key” is a find. {state.expeditionsKept ? 'Kept on this PC with your raid records.' : 'Kept only until the app closes: turn on Remember my games (Settings) to keep it.'}{' '}
            <button type="button" className="link-btn small" onClick={() => session.clearKeyLog()}>
              Clear my key log
            </button>
          </p>
        </details>
      ) : raid && round.spots.length ? (
        <p className="small muted nu-keylog-hint">Press “Found a key” (or say “found a gold key”) when a spot pays out, and your own hit rate for each spot builds up.</p>
      ) : null}
      <p className="small nu-checks-said" role="status">
        {view.onMap ? (onMap ? `On your map: ${onMap} ${onMap === 1 ? 'mark' : 'marks'}${set.located ? ', following you' : ''}.` : 'On your map: nothing to draw with these toggles.') : ''}
      </p>
    </div>
  )
}

function During({ state, session, map, now, short, hasQuests, count, ask }: { state: SessionState; session: CoachSession; map: string; now: number; short: ReturnType<typeof stillShort>; hasQuests: boolean; count: (item: string, d: number) => void; ask: (q: string) => void }) {
  const t = timeAdvice(state.raidClock!, now)
  const carrying = Object.entries(state.stash.haul).filter(([, n]) => n > 0)
  const worth = worthText(worthOf(state.stash.haul))
  const up = (state.raidMap.active[map] ?? []).length
  return (
    <>
      <p className={`nu-time nu-t-${t.level}`}>{t.text}</p>
      <Spawn state={state} session={session} map={map} now={now} />
      <SpawnOpener state={state} session={session} map={map} now={now} />
      <Checks state={state} session={session} map={map} raid />
      <ChallengeRules state={state} session={session} />
      <Kills state={state} session={session} />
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
                <ItemIcon name={item} size={22} />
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

function After({ state, session, say, map, byMap, pick, ask }: { state: SessionState; session: CoachSession; say: (t: string) => void; map: string; byMap: ReturnType<typeof questsByMap>; pick: (id: string) => void; ask: (q: string) => void }) {
  const last = state.expeditions.find((e) => e.id === state.lastExpedition?.id)
  const ready = questsReady(state.stash)
  const sp = spare(state.stash)
  const best = byMap.best ? byMap.maps.find((m) => m.map === byMap.best) : undefined
  return (
    <>
      {last ? <RaidRecap state={state} session={session} e={last} say={say} /> : null}
      {last?.outcome === 'died' ? <DeathReviewLine session={session} map={last.map} /> : null}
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
      <ChallengeCard state={state} session={session} />
      <ShareCard state={state} session={session} />
      <div className="btn-row nu-actions">
        <button type="button" className="btn sm ghost" onClick={() => ask('How am I doing?')}>
          How am I doing?
        </button>
      </div>
    </>
  )
}

/** During a raid: player kills so far, said out loud ("got a kill", "Jon got a kill") or counted with +1. */
function Kills({ state, session }: { state: SessionState; session: CoachSession }) {
  const party = ['You', ...session.squadNames()]
  const who = party.filter((p, i) => i === 0 || state.raidKills[p] !== undefined || i < 3)
  const any = Object.values(state.raidKills).some((n) => n > 0)
  return (
    <div className="nu-kills" aria-label="Kills this raid">
      <span className="qn-label">Kills</span>
      {who.slice(0, 3).map((p) => (
        <span key={p} className="nu-kill">
          {p} <b>{state.raidKills[p] ?? 0}</b>
          <button type="button" className="nu-minus" onClick={() => session.addRaidKill(p, 1)} aria-label={`${p === 'You' ? 'You' : p}: one more kill`}>
            +1
          </button>
        </span>
      ))}
      {!any ? <span className="small muted">Or say “got a kill”.</span> : null}
    </div>
  )
}
