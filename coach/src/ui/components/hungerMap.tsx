// HUNGER: what the coach draws on your map. The places you switch on (from the
// fan atlas, fetched only when you ask), the last answer (a quest's spots, a
// route or loot run with numbered stops and its legs), you, and the damage
// rings of the gun in your hands. All in atlas fractions, put on your picture
// by its line-up (or on the plain map, which is drawn from the atlas itself).

import { useId } from 'react'
import { keysNote, keyTier, toPicture, type AtlasCat, type AtlasSpot, type HPath, type HSpot } from '../../core/hunger/atlas.ts'
import type { CheckFilter, CheckMark } from '../../core/hunger/checks.ts'
import type { MapShow } from '../../core/hunger/mapAsk.ts'
import { ringPixels } from '../../core/range.ts'
import type { MapSurface } from '../session.ts'

/** The atlas layers the Map tab can switch on. */
export type LayerId = 'location' | 'extract' | 'quest' | 'key' | 'boss' | 'door' | 'dungeon' | 'trap' | 'resource' | 'spawn'

export const LAYERS: readonly { readonly id: LayerId; readonly label: string; readonly hint: string }[] = [
  { id: 'location', label: 'Places', hint: 'Named places: forts, mills, villages, towers' },
  { id: 'extract', label: 'Balloons', hint: 'Every balloon (extraction) spot; only some are up each raid' },
  { id: 'quest', label: 'Quest spots', hint: 'Quest objectives the atlas marks' },
  { id: 'key', label: 'Key spawns', hint: 'Spots that can hold a dungeon key (from the game\'s loot tables): the must-checks' },
  { id: 'boss', label: 'Bosses', hint: 'Miniboss spawn spots' },
  { id: 'door', label: 'Locked doors', hint: 'Bronze, Silver, Gold and Pit key doors' },
  { id: 'dungeon', label: 'Dungeons', hint: 'Dungeon entrances' },
  { id: 'trap', label: 'Traps', hint: 'Ground bleed, explosive and other traps' },
  { id: 'resource', label: 'Resources', hint: 'Plants, ore and other things to gather' },
  { id: 'spawn', label: 'Player spawns', hint: 'Where expeditions start' },
]

interface Pt {
  readonly x: number
  readonly y: number
}

export interface DrawProps {
  readonly surface: MapSurface
  /** The picture's size in pixels (the SVG's units). */
  readonly size: { readonly w: number; readonly h: number }
  /** Zoom: screen pixels per picture pixel (labels and lines keep their size on screen). */
  readonly k: number
  readonly show: MapShow | null
  readonly layers?: ReadonlySet<LayerId>
  /** You, on the surface (picture fractions). */
  readonly me?: Pt | null
  /** Rings round you, in metres. */
  readonly rings?: readonly { readonly m: number; readonly label: string }[]
  /** Balloons marked up this raid (keys "x,y" to 3 places), drawn brighter. */
  readonly balloonsUp?: readonly string[]
  /** The check list kept on the map (the kinds the player switched on), following them. */
  readonly checks?: readonly CheckMark[]
  /** Labels on layer places (the answer's spots are labelled anyway when there are few). */
  readonly labels?: boolean
  /** A drawn spot was clicked (spots of the answer and of the layers). */
  readonly onSpot?: (s: { readonly label: string; readonly x: number; readonly y: number }) => void
}

const keyOf = (p: Pt) => `${p.x.toFixed(3)},${p.y.toFixed(3)}`

const DOOR_FILL: Readonly<Record<string, string>> = { bronze: '#c8834a', silver: '#c9d1d9', gold: '#f2c94c', pit: '#a374ff' }

/** A spot's look: a small shape per kind (sizes in screen pixels). */
function Glyph({ cat, x, y, px, name, up, big }: { cat: AtlasCat | 'pin' | 'you' | 'key'; x: number; y: number; px: number; name?: string; up?: boolean; big?: boolean }) {
  const s = (big ? 1.45 : 1) * px
  switch (cat) {
    case 'location':
      return <circle cx={x} cy={y} r={4 * s} className="hz-loc" strokeWidth={1.2 * px} />
    case 'extract':
      return (
        <g className={`hz-balloon${up ? ' up' : ''}`}>
          {up ? <circle cx={x} cy={y - 3 * s} r={11 * s} className="hz-balloon-glow" /> : null}
          <line x1={x} y1={y - 1 * s} x2={x} y2={y + 6 * s} strokeWidth={1.4 * px} />
          <ellipse cx={x} cy={y - 5 * s} rx={5.5 * s} ry={6.5 * s} strokeWidth={1.4 * px} />
        </g>
      )
    case 'quest': {
      const r1 = 7.5 * s
      const r2 = 3.2 * s
      const pts = Array.from({ length: 10 }, (_, i) => {
        const a = (Math.PI / 5) * i - Math.PI / 2
        const r = i % 2 ? r2 : r1
        return `${x + Math.cos(a) * r},${y + Math.sin(a) * r}`
      }).join(' ')
      return <polygon points={pts} className="hz-quest" strokeWidth={1.2 * px} />
    }
    case 'boss':
      return (
        <g className="hz-boss">
          <circle cx={x} cy={y} r={6.5 * s} strokeWidth={1.4 * px} />
          <text x={x} y={y + 3.4 * s} fontSize={9.5 * s} textAnchor="middle">
            !
          </text>
        </g>
      )
    case 'door': {
      const metal = (name ?? '').toLowerCase().match(/bronze|silver|gold|pit/)?.[0] ?? 'bronze'
      return <rect x={x - 4.5 * s} y={y - 4.5 * s} width={9 * s} height={9 * s} rx={2 * s} fill={DOOR_FILL[metal]} className="hz-door" strokeWidth={1.2 * px} />
    }
    case 'dungeon':
      return <polygon points={`${x},${y - 7 * s} ${x + 6.5 * s},${y + 5 * s} ${x - 6.5 * s},${y + 5 * s}`} className="hz-dungeon" strokeWidth={1.2 * px} />
    case 'trap':
      return (
        <g className="hz-trap" strokeWidth={2 * px}>
          <line x1={x - 4 * s} y1={y - 4 * s} x2={x + 4 * s} y2={y + 4 * s} />
          <line x1={x - 4 * s} y1={y + 4 * s} x2={x + 4 * s} y2={y - 4 * s} />
        </g>
      )
    case 'resource':
      return <circle cx={x} cy={y} r={2.8 * s} className="hz-res" strokeWidth={0.8 * px} />
    case 'spawn':
      return <circle cx={x} cy={y} r={3.5 * s} className="hz-spawn" strokeWidth={1.4 * px} />
    case 'container':
      return <rect x={x - 3.5 * s} y={y - 3.5 * s} width={7 * s} height={7 * s} className="hz-box" strokeWidth={1 * px} />
    case 'key':
      // A key spawn: a gold diamond with a keyhole.
      return (
        <g className="hz-keyspot">
          <polygon points={`${x},${y - 7.5 * s} ${x + 6.5 * s},${y} ${x},${y + 7.5 * s} ${x - 6.5 * s},${y}`} strokeWidth={1.4 * px} />
          <circle cx={x} cy={y - 1.2 * s} r={1.7 * s} className="hz-keyspot-hole" />
          <rect x={x - 0.8 * s} y={y - 0.4 * s} width={1.6 * s} height={3.6 * s} className="hz-keyspot-hole" />
        </g>
      )
    case 'you':
      return null
    default:
      return <circle cx={x} cy={y} r={4 * s} className="hz-loc" strokeWidth={1.2 * px} />
  }
}

/** A check's look on the map, by the toggle it belongs to. */
function CheckGlyph({ kind, x, y, px, name }: { kind: CheckFilter; x: number; y: number; px: number; name: string }) {
  const s = 1.2 * px
  switch (kind) {
    case 'key':
      return <Glyph cat="key" x={x} y={y} px={px} big />
    case 'maybe':
      // A small-chance key spot: the key diamond, hollow.
      return <polygon points={`${x},${y - 6 * s} ${x + 5 * s},${y} ${x},${y + 6 * s} ${x - 5 * s},${y}`} className="hz-check-maybe" strokeWidth={1.8 * px} />
    case 'vault':
      // A vault: a strongbox with a keyhole.
      return (
        <g className="hz-check-vault">
          <rect x={x - 6 * s} y={y - 5 * s} width={12 * s} height={10 * s} rx={1.6 * s} strokeWidth={1.4 * px} />
          <circle cx={x} cy={y - 0.8 * s} r={1.6 * s} className="hz-keyspot-hole" />
          <rect x={x - 0.7 * s} y={y} width={1.4 * s} height={2.8 * s} className="hz-keyspot-hole" />
        </g>
      )
    case 'door':
      return <Glyph cat="door" x={x} y={y} px={px} name={name} big />
    case 'quest':
      return <Glyph cat="quest" x={x} y={y} px={px} />
    default:
      return <Glyph cat="container" x={x} y={y} px={px} big />
  }
}

/** Halfway along a line (by length), and which way it runs there, for its label. */
function midOf(pts: readonly Pt[]): Pt | null {
  if (pts.length < 2) return null
  const seg = pts.slice(1).map((p, i) => Math.hypot(p.x - pts[i].x, p.y - pts[i].y))
  let half = seg.reduce((a, b) => a + b, 0) / 2
  for (let i = 0; i < seg.length; i++) {
    if (half <= seg[i] || i === seg.length - 1) {
      const t = seg[i] ? Math.min(1, half / seg[i]) : 0
      return { x: pts[i].x + (pts[i + 1].x - pts[i].x) * t, y: pts[i].y + (pts[i + 1].y - pts[i].y) * t }
    }
    half -= seg[i]
  }
  return null
}

/** Everything drawn over the picture, as one SVG in the picture's pixels. */
export function HungerDrawing({ surface, size, k, show, layers, checks, me, rings, balloonsUp, labels = true, onSpot }: DrawProps) {
  const uid = useId().replace(/:/g, '')
  const px = 1 / k
  const al = surface.align
  // Atlas fractions → picture pixels (null when the picture is not lined up with the atlas at all).
  const P = (p: Pt): Pt | null => {
    if (!al) return null
    const q = toPicture(al, surface.aspect, p)
    return { x: q.x * size.w, y: q.y * size.h }
  }
  const atlas = surface.atlas
  const zoomed = k * size.w > 1300
  const up = new Set(balloonsUp ?? [])
  const layerSpots: { s: AtlasSpot; p: Pt; key?: true }[] = []
  if (atlas && layers?.size)
    for (const s of atlas.spots) {
      // Key spawns are containers with a keys table: their own layer, drawn as keys.
      const key = s.c === 'container' && layers.has('key') && keyTier(s) === 'must'
      if (!key && (s.c === 'container' || !layers.has(s.c as LayerId) || (s.c === 'extract' && s.u))) continue
      const p = P(s)
      if (p) layerSpots.push({ s, p, ...(key ? { key: true as const } : {}) })
    }
  const spots = (show?.spots ?? []).map((s) => ({ s, p: s.cat === 'you' ? null : P(s) })).filter((x): x is { s: HSpot; p: Pt } => !!x.p)
  const many = spots.length > 14
  // A place the answer marks is labelled once, by the answer.
  const marked = (p: Pt) => spots.some((x) => Math.hypot(x.p.x - p.x, x.p.y - p.y) < 14 * px)
  // The check list kept on the map; a spot the answer already marks is drawn once, by the answer.
  const checkPts = (checks ?? []).map((c) => ({ c, p: P(c) })).filter((x): x is { c: CheckMark; p: Pt } => !!x.p && !spots.some((a) => Math.hypot(a.p.x - x.p!.x, a.p.y - x.p!.y) < 3 * px))
  const fewChecks = checkPts.length <= 12
  const paths = (show?.paths ?? []).map((path) => ({ path, pts: path.pts.map(P).filter((p): p is Pt => !!p) })).filter((x) => x.pts.length >= 2)
  const youP = me ? { x: me.x * size.w, y: me.y * size.h } : null
  const youInShow = show?.spots.find((s) => s.cat === 'you')
  const youShown = youP ?? (youInShow ? P(youInShow) : null)
  const widthM = surface.widthM
  const click = (label: string, x: number, y: number) =>
    onSpot
      ? {
          onPointerDown: (e: { stopPropagation: () => void }) => e.stopPropagation(),
          onPointerUp: (e: { stopPropagation: () => void }) => e.stopPropagation(),
          onClick: (e: { stopPropagation: () => void }) => {
            e.stopPropagation()
            onSpot({ label, x, y })
          },
          style: { cursor: 'pointer', pointerEvents: 'auto' as const },
        }
      : {}
  return (
    <svg className="hz-overlay" viewBox={`0 0 ${size.w} ${size.h}`} preserveAspectRatio="none" aria-hidden="true">
      <defs>
        {(['run', 'extract', 'alt'] as const).map((kind) => (
          <marker key={kind} id={`hz-arrow-${kind}-${uid}`} viewBox="0 0 10 10" refX="5" refY="5" markerWidth="3.2" markerHeight="3.2" orient="auto-start-reverse">
            <path d="M0,0 L10,5 L0,10 z" className={`hz-arrow hz-arrow-${kind}`} />
          </marker>
        ))}
      </defs>

      {/* Damage rings round you. */}
      {youP && widthM && rings?.length
        ? rings.map((r, i) => {
            const rp = ringPixels(r.m, size, widthM)
            return (
              <g key={`${r.m}-${i}`} className={`hz-ring hz-ring-${Math.min(i, 3)}`}>
                <circle cx={youP.x} cy={youP.y} r={rp} strokeWidth={2 * px} strokeDasharray={`${7 * px} ${5 * px}`} />
                <text x={youP.x + rp * 0.71 + 4 * px} y={youP.y - rp * 0.71} fontSize={12 * px} strokeWidth={3.2 * px} className="hz-label hz-ring-label">
                  {r.label}
                </text>
              </g>
            )
          })
        : null}

      {/* Layers. */}
      {layerSpots.map(({ s, p, key }, i) => (
        <g key={`l${i}`} className="hz-layer" {...click(key ? 'Key spawn' : s.n, s.x, s.y)}>
          <title>{key ? `Key spawn: ${keysNote(s)}${s.u ? ' (below ground)' : ''}` : s.n}</title>
          <Glyph cat={key ? 'key' : s.c} x={p.x} y={p.y} px={px} name={s.n} up={s.c === 'extract' && up.has(keyOf(s))} />
          {labels && !key && !marked(p) && (s.c === 'location' ? zoomed || k * size.w > 700 : zoomed && s.c !== 'resource' && s.c !== 'trap') ? (
            <text x={p.x + 7 * px} y={p.y + 4 * px} fontSize={(s.c === 'location' ? 12 : 10.5) * px} strokeWidth={3.2 * px} className={`hz-label${s.c === 'location' ? ' hz-label-place' : ''}`}>
              {s.n.replace(/\s*\(quest objective\)\s*$/i, '')}
            </text>
          ) : null}
        </g>
      ))}

      {/* The check list, when it is kept on the map. */}
      {checkPts.map(({ c, p }) => (
        <g key={`c${c.id}`} className={`hz-check hz-check-k-${c.kind}${c.done ? ' done' : ''}`} {...click(c.label, c.x, c.y)}>
          <title>{`${c.label}${c.u ? ' (below ground)' : ''} · ${c.note}${c.done ? ' · ticked' : ''}`}</title>
          <CheckGlyph kind={c.kind} x={p.x} y={p.y} px={px} name={c.label} />
          {c.done ? <polyline points={`${p.x - 4 * px},${p.y} ${p.x - 1 * px},${p.y + 3.5 * px} ${p.x + 5 * px},${p.y - 4 * px}`} className="hz-check-tick" strokeWidth={2.4 * px} /> : null}
          {c.step ? (
            <g className="hz-step hz-check-step">
              <circle cx={p.x + 10 * px} cy={p.y - 10 * px} r={8.5 * px} strokeWidth={1.6 * px} />
              <text x={p.x + 10 * px} y={p.y - 6.6 * px} fontSize={10.5 * px} textAnchor="middle">
                {c.step}
              </text>
            </g>
          ) : null}
          {labels && !c.done && !c.quiet && (fewChecks || zoomed || c.step) ? (
            <text x={p.x + 11 * px} y={p.y + (c.step ? 12 : 4) * px} fontSize={11.5 * px} strokeWidth={3.2 * px} className="hz-label hz-label-check">
              {c.label}
            </text>
          ) : null}
        </g>
      ))}

      {/* The answer: its route legs, then its spots. */}
      {paths.map(({ path, pts }, i) => (
        <PathLine key={`p${i}`} path={path} pts={pts} px={px} marker={`url(#hz-arrow-${path.kind}-${uid})`} />
      ))}
      {spots.map(({ s, p }, i) => (
        <g key={`s${i}`} className="hz-answer" {...click(s.label, s.x, s.y)}>
          <title>{`${s.label}${s.note ? ` · ${s.note}` : ''}`}</title>
          <circle cx={p.x} cy={p.y} r={13 * px} className="hz-halo" />
          <Glyph cat={s.cat} x={p.x} y={p.y} px={px} name={s.label} big up={s.cat === 'extract' && up.has(keyOf(s))} />
          {s.step ? (
            <g className="hz-step">
              <circle cx={p.x + 10 * px} cy={p.y - 10 * px} r={8.5 * px} strokeWidth={1.6 * px} />
              <text x={p.x + 10 * px} y={p.y - 6.6 * px} fontSize={10.5 * px} textAnchor="middle">
                {s.step}
              </text>
            </g>
          ) : null}
          {!many || s.step || zoomed ? (
            <text x={p.x + 12 * px} y={p.y + (s.step ? 12 : 4) * px} fontSize={12.5 * px} strokeWidth={3.2 * px} className="hz-label hz-label-answer">
              {s.label}
            </text>
          ) : null}
        </g>
      ))}

      {/* You. */}
      {youShown ? (
        <g className="hz-you">
          <circle cx={youShown.x} cy={youShown.y} r={16 * px} className="hz-you-pulse" strokeWidth={2 * px} />
          <circle cx={youShown.x} cy={youShown.y} r={7 * px} className="hz-you-dot" strokeWidth={2.2 * px} />
          <text x={youShown.x} y={youShown.y - 12 * px} fontSize={11 * px} textAnchor="middle" strokeWidth={3.2 * px} className="hz-label">
            You
          </text>
        </g>
      ) : null}
    </svg>
  )
}

/** One route leg: a dark casing, the line with an arrow, and its label halfway along. */
function PathLine({ path, pts, px, marker }: { path: HPath; pts: readonly Pt[]; px: number; marker: string }) {
  const d = pts.map((p) => `${p.x},${p.y}`).join(' ')
  const w = path.kind === 'extract' ? 5 : path.kind === 'run' ? 4 : 2.6
  const mid = path.label ? midOf(pts) : null
  return (
    <g className={`hz-path hz-path-${path.kind}`}>
      <polyline points={d} className="hz-path-casing" strokeWidth={(w + 3.5) * px} />
      <polyline points={d} className="hz-path-line" strokeWidth={w * px} strokeDasharray={path.kind === 'alt' ? `${7 * px} ${5 * px}` : undefined} markerEnd={marker} />
      {mid ? (
        <text x={mid.x + 8 * px} y={mid.y - 8 * px} fontSize={12 * px} strokeWidth={3.2 * px} className="hz-label hz-path-label">
          {path.label}
        </text>
      ) : null}
    </g>
  )
}

/** The box (picture fractions) round an answer's drawing, to fly to it; null when nothing can be placed. */
export function showBox(surface: MapSurface, show: MapShow | null, me?: Pt | null): { x0: number; y0: number; x1: number; y1: number } | null {
  if (!show || !surface.align) return null
  const al = surface.align
  const pts: Pt[] = [...show.spots.filter((s) => s.cat !== 'you'), ...(show.paths ?? []).flatMap((p) => p.pts)].map((p) => toPicture(al, surface.aspect, p))
  if (me && show.spots.some((s) => s.cat === 'you')) pts.push(me)
  const inside = pts.filter((p) => p.x > -0.2 && p.x < 1.2 && p.y > -0.2 && p.y < 1.2)
  if (!inside.length) return null
  const xs = inside.map((p) => p.x)
  const ys = inside.map((p) => p.y)
  return { x0: Math.min(...xs), y0: Math.min(...ys), x1: Math.max(...xs), y1: Math.max(...ys) }
}

/** A small fixed map for a Companion card: the picture (or plain map) with the answer drawn on it. */
export function HungerMiniMap({ surface, show, me, onOpen }: { surface: MapSurface; show: MapShow; me?: Pt | null; onOpen?: () => void }) {
  // The mini map shows the whole surface; the SVG's units are a nominal 1000-wide picture.
  const size = { w: 1000, h: 1000 * surface.aspect }
  return (
    <div className="hz-mini" style={{ aspectRatio: `1 / ${surface.aspect}` }}>
      <img src={surface.url} alt={`${surface.atlas?.name ?? 'Map'}${surface.kind === 'plain' ? ' (plain map)' : ''}`} draggable={false} />
      <HungerDrawing surface={surface} size={size} k={0.42} show={show} me={me ?? null} labels={false} />
      {onOpen ? (
        <button type="button" className="btn sm hz-mini-open" onClick={onOpen}>
          Open on the Map tab
        </button>
      ) : null}
    </div>
  )
}
