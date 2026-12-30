// Where the player's raids ended, drawn on the Map tab from their expedition log: a soft patch for each
// (where several overlap the patch deepens, so the spots you keep ending at stand out), and a mark on
// top: a cross for a death, an arrow for getting out. The marks can be clicked to see that raid.

import { useId } from 'react'

export interface EndMark {
  readonly id: string
  /** On the map's surface, in fractions of the picture. */
  readonly x: number
  readonly y: number
  readonly outcome: 'extracted' | 'died'
  /** The raid in words, for the pointer's tooltip. */
  readonly title: string
}

/** The two colours, with a shape each: a cross (died) and an arrow (got out), so neither rests on colour alone. */
export const END_COLOURS = { died: '#e5484d', extracted: '#12a594' } as const

export function RaidEnds({ ends, size, k, widthM, selected, onPick }: { ends: readonly EndMark[]; size: { w: number; h: number }; k: number; widthM: number | null; selected: string | null; onPick?: (id: string) => void }) {
  const uid = useId().replace(/:/g, '')
  if (!ends.length) return null
  const px = 1 / k
  // A patch about 100 m across where the map's size is known, else a twentieth of the map's width; never under 20 screen pixels.
  const r = Math.max(20 * px, widthM ? (50 / widthM) * size.w : size.w / 40)
  const stop = (e: { stopPropagation: () => void }) => e.stopPropagation()
  return (
    <svg className="hz-overlay re-overlay" viewBox={`0 0 ${size.w} ${size.h}`} preserveAspectRatio="none" aria-hidden="true">
      <defs>
        {(['died', 'extracted'] as const).map((o) => (
          <radialGradient key={o} id={`re-${o}-${uid}`}>
            <stop offset="0%" stopColor={END_COLOURS[o]} stopOpacity={0.6} />
            <stop offset="65%" stopColor={END_COLOURS[o]} stopOpacity={0.22} />
            <stop offset="100%" stopColor={END_COLOURS[o]} stopOpacity={0} />
          </radialGradient>
        ))}
      </defs>
      <g className="re-heat">
        {ends.map((e) => (
          <circle key={`h-${e.id}`} cx={e.x * size.w} cy={e.y * size.h} r={r} fill={`url(#re-${e.outcome}-${uid})`} />
        ))}
      </g>
      {ends.map((e) => (
        <g
          key={e.id}
          className={`re-mark re-${e.outcome}${selected === e.id ? ' on' : ''}`}
          transform={`translate(${e.x * size.w} ${e.y * size.h}) scale(${px})`}
          data-end={e.outcome}
          {...(onPick
            ? {
                onPointerDown: stop,
                onPointerUp: stop,
                onClick: (ev: { stopPropagation: () => void }) => {
                  ev.stopPropagation()
                  onPick(e.id)
                },
                style: { cursor: 'pointer', pointerEvents: 'auto' as const },
              }
            : {})}
        >
          <title>{e.title}</title>
          <circle r={selected === e.id ? 11 : 9} fill={END_COLOURS[e.outcome]} />
          {e.outcome === 'died' ? <path d="M-3.8,-3.8 L3.8,3.8 M3.8,-3.8 L-3.8,3.8" className="re-glyph-line" /> : <path d="M0,-5.5 L5,0.5 L1.9,0.5 L1.9,5 L-1.9,5 L-1.9,0.5 L-5,0.5 Z" className="re-glyph-fill" />}
        </g>
      ))}
    </svg>
  )
}
