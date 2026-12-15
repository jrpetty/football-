// The companion's screen: whatever the last answer pulled up, at a glance. A
// map (a route, a place, pins where an item spawns), a place card, a gun card
// with its bullet drop, an item's spawns, a step-by-step plan, advice, the
// kit, a comparison or a list.

import { ItemIcon } from './ItemIcon.tsx'
import { catalogueItem } from '../../core/hunger/catalogue.ts'
import { useMemo, useState } from 'react'
import type { Card } from '../../core/dayz/companion.ts'
import { HELP_EXAMPLES } from '../../core/dayz/companion.ts'
import { KIT } from '../../core/dayz/assistant.ts'
import { DAYZ_MAPS, type DayzMapId } from '../../core/dayz/places.ts'
import type { Travel } from '../../core/dayz/terrain.ts'
import { distance } from '../../core/dayz/places.ts'
import { groundTime, TIME_NOTE, tripTime } from '../../core/dayz/travel.ts'
import { climbWords } from '../../core/dayz/heights.ts'
import { DayzMapCanvas, type Pos } from './dayzMap.tsx'
import { useFollowGround } from './dayzGround.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { isAtlasMap } from '../../core/hunger/atlas.ts'
import { HungerMiniMap } from './hungerMap.tsx'

interface Props {
  /** Which game's welcome to show. */
  readonly game?: 'dayz' | 'hunger'
  readonly card: Card | null
  readonly state: SessionState
  readonly session: CoachSession
  readonly onAsk: (q: string) => void
  readonly onOpenMap: (q: string) => void
  /** The question the card answered (to open it on the big map). */
  readonly question: string | null
}

export function CompanionScreen({ card, state, session, onAsk, onOpenMap, question, game = 'dayz' }: Props) {
  if (!card) return <Welcome onAsk={onAsk} game={game} />
  switch (card.type) {
    case 'map':
      return (
        <Frame title={card.title} kicker="Map" onOpen={question ? () => onOpenMap(question) : undefined}>
          {card.caption ? <p className="small comp-caption">{card.caption}</p> : null}
          <ScreenMap mapId={card.map} state={state} session={session} route={card.route} focus={card.focus} markers={card.markers} />
        </Frame>
      )
    case 'place':
      return (
        <Frame title={card.title} kicker={card.subtitle} onOpen={() => onOpenMap(card.title)}>
          <Facts rows={card.facts} />
          <ScreenMap mapId={card.map} state={state} session={session} focus={card.focus} markers={card.markers} />
          <p className="small muted">{card.text}</p>
        </Frame>
      )
    case 'gun':
      return (
        <Frame title={card.title} kicker={card.subtitle}>
          {card.look ? <p className="small comp-look">{card.look}</p> : null}
          <Facts rows={card.stats} />
          {card.range.length ? (
            <table className="comp-table small">
              <caption>Where to aim</caption>
              <thead>
                <tr>
                  <th>Range</th>
                  <th>Aim</th>
                  <th>Speed</th>
                </tr>
              </thead>
              <tbody>
                {card.range.map((r) => (
                  <tr key={r.m}>
                    <td>{r.m} m</td>
                    <td>{r.hold}</td>
                    <td>{r.speed}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : null}
          <Facts rows={card.where} title="Where it spawns" />
          {card.tips.length ? (
            <ul className="comp-tips small">
              {card.tips.map((t) => (
                <li key={t}>{t}</li>
              ))}
            </ul>
          ) : null}
        </Frame>
      )
    case 'item':
      return (
        <Frame title={card.title} kicker={card.subtitle}>
          <Facts rows={card.facts} />
          {card.nearest.length ? (
            <table className="comp-table small">
              <caption>{card.from ? `Nearest from ${card.from.label}` : 'Most of those buildings'}</caption>
              <thead>
                <tr>
                  <th>Place</th>
                  {card.from ? <th>Way</th> : null}
                  <th>Buildings</th>
                  <th>Tier</th>
                </tr>
              </thead>
              <tbody>
                {card.nearest.map((n) => (
                  <tr key={n.name}>
                    <td>
                      <button type="button" className="link-btn" onClick={() => onAsk(`take me to ${n.name}`)}>
                        {n.name}
                      </button>
                    </td>
                    {card.from ? <td>{n.where}</td> : null}
                    <td>{n.buildings}</td>
                    <td>{n.tier || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : null}
          <ScreenMap mapId={card.map} state={state} session={session} markers={card.markers} />
          <p className="muted small">Where it can spawn, from Bohemia's loot table: not what is there now.</p>
        </Frame>
      )
    case 'plan':
      return (
        <Frame title={card.title} kicker="Your next steps" onOpen={question ? () => onOpenMap(question) : undefined}>
          <ol className="comp-steps">
            {card.steps.map((s) => (
              <li key={s.n}>
                <b>{s.title}</b>
                <span className="small">{s.line}</span>
              </li>
            ))}
          </ol>
          <ScreenMap mapId={card.map} state={state} session={session} route={card.route} />
          {card.missing.length ? <p className="small muted">Still missing: {card.missing.join(', ').toLowerCase()}. Say “I found …” as you go.</p> : null}
        </Frame>
      )
    case 'advice':
      return (
        <Frame title={card.title} kicker="Survival">
          {card.text ? <p className="small">{card.text}</p> : null}
          {card.fix ? (
            <div className="comp-fix">
              <b>Do this</b>
              <p className="small">{card.fix}</p>
            </div>
          ) : null}
          {card.why ? <p className="small muted">{card.why}</p> : null}
          {card.sources?.length ? <p className="muted small">Sources: {card.sources.map((s) => s.title).join('; ')}</p> : null}
        </Frame>
      )
    case 'kit':
      return (
        <Frame title="Your kit" kicker={`${card.have.length} of ${card.have.length + card.missing.length}`}>
          <div className="comp-kit">
            {KIT.map((k) => (
              <label key={k.id} className={`small${state.kit.includes(k.id) ? ' have' : ''}`}>
                <input type="checkbox" checked={state.kit.includes(k.id)} onChange={(e) => session.setKit(k.id, e.target.checked)} /> {k.label}
              </label>
            ))}
          </div>
          <button type="button" className="btn sm primary" onClick={() => onAsk('what now?')}>
            What now?
          </button>
        </Frame>
      )
    case 'list':
      return (
        <Frame title={card.title} kicker="List">
          <table className="comp-table small">
            <tbody>
              {card.rows.map(([a, b]) => (
                <tr key={a}>
                  <td>
                    <b>{a}</b>
                  </td>
                  <td>{b}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Frame>
      )
    case 'compare':
      return (
        <Frame title={card.title} kicker="Side by side">
          <table className="comp-table small">
            <thead>
              <tr>
                <th />
                <th>{card.columns[0]}</th>
                <th>{card.columns[1]}</th>
              </tr>
            </thead>
            <tbody>
              {card.rows.map(([label, a, b]) => (
                <tr key={label}>
                  <td className="muted">{label}</td>
                  <td>{a}</td>
                  <td>{b}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Frame>
      )
    case 'help':
      return <Welcome onAsk={onAsk} game={game} />
    case 'guide':
      return (
        <Frame title={card.title} kicker="Step by step">
          <ol className="comp-steps">
            {card.steps.map((s) => (
              <li key={`${s.title}${s.line.slice(0, 24)}`}>
                {s.title ? <b>{s.title}</b> : null}
                <span className="small">{s.line}</span>
              </li>
            ))}
          </ol>
          <div className="suggestions">
            {['What does KOS mean?', 'Where do I find a knife?', 'How do I stop bleeding?', 'What now?'].map((q) => (
              <button key={q} type="button" className="chip" onClick={() => onAsk(q)}>
                {q}
              </button>
            ))}
          </div>
        </Frame>
      )
    case 'recipe':
      return (
        <Frame title={card.title} kicker="Crafting">
          {card.recipes.map((r) => (
            <div key={r.name} className="comp-recipe">
              <b className="small">{r.name}</b>
              <div className="comp-recipe-row small">
                {r.ingredients.map((i, n) => (
                  <span key={n} className="comp-ingredient">
                    {i}
                  </span>
                ))}
                {r.result ? <span className="comp-result">→ {r.result}</span> : null}
              </div>
              {r.conditions ? <p className="small muted">{r.conditions}</p> : null}
              {r.notes ? <p className="small muted">{r.notes}</p> : null}
            </div>
          ))}
          <p className="small muted">From Bohemia's game scripts. Drag one item onto the other, or hold both and use the craft action.</p>
        </Frame>
      )
    case 'vehicle':
      return (
        <Frame title={card.title} kicker="Getting it running">
          <div className="comp-start small">
            <b>To start:</b>
            {card.start.map((s) => (
              <span key={s} className="chip">
                {s}
              </span>
            ))}
          </div>
          <Facts rows={card.facts} />
          {card.notes ? <p className="small muted">{card.notes}</p> : null}
        </Frame>
      )
    case 'build':
      return (
        <Frame title={card.title} kicker="Base building">
          {card.kit ? <p className="small comp-caption">{card.kit}</p> : null}
          <table className="comp-table small">
            <thead>
              <tr>
                <th>Stage</th>
                <th>Needs</th>
                <th>Tools</th>
              </tr>
            </thead>
            <tbody>
              {card.stages.map((s) => (
                <tr key={s.name} title={s.notes ?? undefined}>
                  <td>{s.name}</td>
                  <td>{s.needs}</td>
                  <td>{s.tools}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {card.notes ? <p className="small muted">{card.notes}</p> : null}
          <p className="small muted">Counts from the DayZ Wiki; the in-game prompt has the final word. {card.sources.length ? `Sources: ${card.sources.map((s) => s.title).join('; ')}.` : ''}</p>
        </Frame>
      )
    case 'hmap': {
      // HUNGER: the answer drawn on your map picture (or the plain map); the Map tab shows it big.
      const show = isAtlasMap(card.map) ? { map: card.map, title: card.title, ...(card.caption ? { caption: card.caption } : {}), spots: card.spots, ...(card.paths ? { paths: card.paths } : {}) } : null
      const surface = show ? session.surfaceFor(card.map) : null
      const open = show
        ? () => {
            session.showOnMap(show)
            onOpenMap(question ?? card.title)
          }
        : undefined
      const listed = card.spots.filter((s) => s.cat !== 'you')
      return (
        <Frame title={card.title} kicker="Map" onOpen={open}>
          {card.caption ? <p className="small comp-caption">{card.caption}</p> : null}
          {show && surface ? <HungerMiniMap surface={surface} show={show} me={session.meOnSurface(card.map)} /> : <p className="small muted">Get place positions on the Map tab to see this drawn on your map.</p>}
          {listed.length ? (
            <ol className="hz-spots small">
              {listed.slice(0, 12).map((s, i) => (
                <li key={`${s.label}-${i}`}>
                  {s.label}
                  {s.note ? <span className="muted"> · {s.note}</span> : null}
                </li>
              ))}
              {listed.length > 12 ? <li className="muted">and {listed.length - 12} more on the map</li> : null}
            </ol>
          ) : null}
        </Frame>
      )
    }
    case 'pick':
      return (
        <Frame title={card.title} kicker="Mark it on the map">
          <p className="small comp-caption">{state.pendingMark ? 'Click the spot on the map below. Drag to move, scroll to zoom.' : 'Marked. Ask "show my marks" or "take me to my base" any time.'}</p>
          <ScreenMap mapId={card.map} state={state} session={session} />
          {state.pendingMark ? (
            <button type="button" className="btn sm ghost" onClick={() => session.startMark(null)}>
              Cancel
            </button>
          ) : null}
        </Frame>
      )
  }
}

function Frame(props: { title: string; kicker: string; onOpen?: () => void; children: React.ReactNode }) {
  return (
    <div className="comp-frame">
      <div className="comp-head">
        {catalogueItem(props.title) ? <ItemIcon name={props.title} size={56} /> : null}
        <div className="comp-head-text">
          <span className="comp-kicker">{props.kicker}</span>
          <h2>{props.title}</h2>
        </div>
        {props.onOpen ? (
          <button type="button" className="btn sm ghost" onClick={props.onOpen}>
            Open on the big map
          </button>
        ) : null}
      </div>
      {props.children}
    </div>
  )
}

function Facts({ rows, title }: { rows: readonly (readonly [string, string])[]; title?: string }) {
  if (!rows.length) return null
  return (
    <dl className="comp-facts small">
      {title ? <dt className="comp-facts-title">{title}</dt> : null}
      {rows.map(([k, v]) => (
        <div key={k}>
          <dt>{k}</dt>
          <dd>{v}</dd>
        </div>
      ))}
    </dl>
  )
}

function ScreenMap(props: { mapId: DayzMapId; state: SessionState; session: CoachSession; route?: readonly Pos[]; focus?: Pos; markers?: readonly Pos[] }) {
  const map = DAYZ_MAPS.find((m) => m.id === props.mapId)!
  const [travel, setTravel] = useState<Travel | 'straight'>('foot')
  const follow = useFollowGround(map, travel)
  const here = props.state.spot?.map === props.mapId ? { ...props.state.spot, source: 'you' as const } : null
  // How long the route takes: over the ground when it is followed, else from the straight line.
  const timeLine = useMemo(() => {
    const route = props.route
    if (!route || route.length < 2) return null
    if (follow) {
      const r = follow(route)
      const hills = climbWords(r)
      return `${r.travel === 'car' ? 'By car' : 'On foot'}: ${(r.lengthM / 1000).toFixed(1)} km over the ground, ${groundTime(r, r.travel)}${hills ? `; ${hills}` : ''}.`
    }
    const m = route.slice(1).reduce((s, p, i) => s + distance(route[i], p), 0)
    return `${(m / 1000).toFixed(1)} km in a straight line: ${tripTime(m)}.`
  }, [props.route, follow])
  return (
    <div className="comp-map">
      {props.route?.length ? (
        <span className="segmented sm" role="radiogroup" aria-label="Routes">
          {(
            [
              ['foot', 'On foot'],
              ['car', 'By car'],
              ['straight', 'Straight'],
            ] as const
          ).map(([id, label]) => (
            <button key={id} type="button" role="radio" aria-checked={travel === id} onClick={() => setTravel(id)}>
              {label}
            </button>
          ))}
        </span>
      ) : null}
      <DayzMapCanvas
        compact
        map={map}
        here={here}
        focus={props.focus ? { ...props.focus, nonce: props.focus.x + props.focus.y } : null}
        route={props.route ?? null}
        markers={props.markers}
        follow={follow}
        onSetHere={(p) => props.session.setSpot({ ...p, map: props.mapId })}
        marks={props.state.marks}
        placing={props.state.pendingMark?.map === props.mapId ? props.state.pendingMark.label : null}
        onPlace={(p) => props.session.placePendingMark(p, props.mapId)}
        onMarkAt={(p, kind) => props.session.markAt(p, kind, props.mapId)}
      />
      {timeLine ? (
        <p className="small comp-time" title={TIME_NOTE}>
          <b>{timeLine}</b> <span className="muted">Rough times.</span>
        </p>
      ) : null}
    </div>
  )
}

const HUNGER_EXAMPLES = [
  "I'm new, how do I start?",
  'Where are the watchtowers?',
  "What's the safest way out?",
  'Plan a loot run for money',
  'Do I need flour?',
  'How many shots to kill a Brute?',
  'What should I bring to Sombre Forest?',
  'Brown Betty vs Jager',
  'How do I beat Pitchskin?',
  'Best loot on Sarlat Farm',
  'How do I extract?',
  'What do I lose when I die?',
  'How does bleeding work?',
  'Who sells keys?',
  'How do I craft crude ammunition?',
  'Raid started',
  'Two players at Gunline Fort',
  'What does rat mean?',
]

function Welcome({ onAsk, game = 'dayz' }: { onAsk: (q: string) => void; game?: 'dayz' | 'hunger' }) {
  if (game === 'hunger')
    return (
      <div className="comp-frame comp-welcome">
        <span className="comp-kicker">Companion</span>
        <h2>Ask me anything about HUNGER</h2>
        <p className="small muted">Places and quests on your map, the safest or fastest way out, loot runs and where to go next, what you need for your quests and what to keep, damage at a range, shots to kill, enemy health, any item, traders, crafting. Type or say it; the answer is drawn on the Map tab.</p>
        <div className="suggestions">
          {HUNGER_EXAMPLES.map((q) => (
            <button key={q} type="button" className="chip" onClick={() => onAsk(q)}>
              {q}
            </button>
          ))}
        </div>
      </div>
    )
  return (
    <div className="comp-frame comp-welcome">
      <span className="comp-kicker">Companion</span>
      <h2>Ask me anything about surviving Chernarus</h2>
      <p className="small muted">
        Talk to me like a friend who knows the map: where you are, where to go, where things spawn, guns, staying alive. Whatever you ask comes up here: maps, routes, cards and plans. Say “Coach,” first when always listening is on.
      </p>
      <div className="suggestions">
        {HELP_EXAMPLES.map((q) => (
          <button key={q} type="button" className="chip" onClick={() => onAsk(q)}>
            {q}
          </button>
        ))}
      </div>
    </div>
  )
}
