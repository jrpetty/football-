// A map picture the player supplied (a screenshot of the in-game map, or one
// held from the screen for this session) with their pins on it: drag to move,
// wheel or the buttons to zoom, click to place a pin when placing, click a pin
// to see it. Positions are fractions of the picture, so pins fit any picture
// of the same map framed the same way.

import { useEffect, useRef, useState, type PointerEvent, type ReactNode, type WheelEvent } from 'react'
import { PIN_INFO, pinAgo, pinFaded, type Pin } from '../../core/pins.ts'
import { metres, metresText, ringPixels, type PicPoint, type PicSize } from '../../core/range.ts'

interface Props {
  readonly src: string
  readonly pins: readonly Pin[]
  /** Placing a pin: the next click puts it there. */
  readonly placing: string | null
  readonly onPlace: (x: number, y: number) => void
  readonly onSelect?: (p: Pin) => void
  readonly selected?: string | null
  /** A pin to fly to when it changes. */
  readonly focus?: { readonly id: string; readonly nonce: number } | null
  /** The range finder: your spot, the target, rings (metres) round you, and the picture's width in metres. */
  readonly range?: { readonly you: PicPoint | null; readonly target: PicPoint | null; readonly rings: readonly { readonly m: number; readonly label: string }[]; readonly widthM: number | null; readonly calib?: readonly PicPoint[] } | null
  /** A click on the map when not placing a pin (range finder, scale). */
  readonly onMapClick?: (x: number, y: number, shift: boolean) => void
  /** The picture's size in pixels, once loaded. */
  readonly onSize?: (s: PicSize) => void
  /** More drawn over the picture (in its pixels; k is the zoom), under the pins. */
  readonly overlay?: (size: PicSize, k: number) => ReactNode
  /** A part of the picture (fractions) to fly to when the nonce changes. */
  readonly frame?: { readonly box: { readonly x0: number; readonly y0: number; readonly x1: number; readonly y1: number }; readonly nonce: number } | null
  /** Taller map (the HUNGER Map tab). */
  readonly tall?: boolean
}

export function PinMapCanvas({ src, pins, placing, onPlace, onSelect, selected, focus, range, onMapClick, onSize, overlay, frame, tall }: Props) {
  const box = useRef<HTMLDivElement>(null)
  const [view, setView] = useState({ k: 1, x: 0, y: 0 })
  const [size, setSize] = useState({ w: 1, h: 1 })
  const drag = useRef<{ x: number; y: number; vx: number; vy: number; moved: boolean } | null>(null)
  const now = Date.now()

  // Fit the picture into the box when it loads.
  const fit = (w: number, h: number) => {
    const el = box.current
    if (!el) return
    const k = Math.min(el.clientWidth / w, el.clientHeight / h)
    setView({ k, x: (el.clientWidth - w * k) / 2, y: (el.clientHeight - h * k) / 2 })
  }
  useEffect(() => {
    const img = new Image()
    img.onload = () => {
      setSize({ w: img.naturalWidth, h: img.naturalHeight })
      onSize?.({ w: img.naturalWidth, h: img.naturalHeight })
      fit(img.naturalWidth, img.naturalHeight)
    }
    img.src = src
  }, [src])
  useEffect(() => {
    if (!focus) return
    const p = pins.find((x) => x.id === focus.id)
    const el = box.current
    if (!p || !el) return
    const k = Math.max(view.k, Math.min(el.clientWidth / size.w, el.clientHeight / size.h) * 2.5)
    setView({ k, x: el.clientWidth / 2 - p.x * size.w * k, y: el.clientHeight / 2 - p.y * size.h * k })
  }, [focus?.nonce])

  // Fly to a part of the picture (an answer's drawing), with a margin; never closer than 4 times the whole-map fit.
  useEffect(() => {
    const el = box.current
    if (!frame || !el || size.w <= 1) return
    const { x0, y0, x1, y1 } = frame.box
    const whole = Math.min(el.clientWidth / size.w, el.clientHeight / size.h)
    const bw = Math.max(0.04, x1 - x0) * size.w
    const bh = Math.max(0.04, y1 - y0) * size.h
    const k = Math.min(whole * 4, Math.max(whole, Math.min(el.clientWidth / (bw * 1.35), el.clientHeight / (bh * 1.35))))
    const cx = ((x0 + x1) / 2) * size.w
    const cy = ((y0 + y1) / 2) * size.h
    setView({ k, x: el.clientWidth / 2 - cx * k, y: el.clientHeight / 2 - cy * k })
  }, [frame?.nonce, size.w, size.h])

  const zoomAt = (cx: number, cy: number, f: number) =>
    setView((v) => {
      const k = Math.min(Math.max(v.k * f, 0.05), 20)
      return { k, x: cx - ((cx - v.x) * k) / v.k, y: cy - ((cy - v.y) * k) / v.k }
    })
  const local = (e: { clientX: number; clientY: number }) => {
    const r = box.current!.getBoundingClientRect()
    return { cx: e.clientX - r.left, cy: e.clientY - r.top }
  }
  const onWheel = (e: WheelEvent) => {
    const { cx, cy } = local(e)
    zoomAt(cx, cy, e.deltaY < 0 ? 1.2 : 1 / 1.2)
  }
  const onDown = (e: PointerEvent) => {
    drag.current = { x: e.clientX, y: e.clientY, vx: view.x, vy: view.y, moved: false }
    ;(e.target as Element).setPointerCapture?.(e.pointerId)
  }
  const onMove = (e: PointerEvent) => {
    const d = drag.current
    if (!d) return
    const dx = e.clientX - d.x
    const dy = e.clientY - d.y
    if (Math.abs(dx) + Math.abs(dy) > 4) d.moved = true
    if (d.moved) setView((v) => ({ ...v, x: d.vx + dx, y: d.vy + dy }))
  }
  const onUp = (e: PointerEvent) => {
    const d = drag.current
    drag.current = null
    if (!d || d.moved || (!placing && !onMapClick)) return
    const { cx, cy } = local(e)
    const x = (cx - view.x) / (view.k * size.w)
    const y = (cy - view.y) / (view.k * size.h)
    if (x < 0 || x > 1 || y < 0 || y > 1) return
    if (placing) onPlace(x, y)
    else onMapClick?.(x, y, e.shiftKey)
  }

  return (
    <div className="pin-map-wrap">
      <div ref={box} className={`pin-map${placing || onMapClick ? ' placing' : ''}${tall ? ' tall' : ''}`} onWheel={onWheel} onPointerDown={onDown} onPointerMove={onMove} onPointerUp={onUp} role="application" aria-label="Your map: drag to move, wheel to zoom">
        <div className="pin-layer" style={{ transform: `translate(${view.x}px, ${view.y}px)`, width: size.w * view.k, height: size.h * view.k }}>
          <img src={src} alt="Your map picture" draggable={false} style={{ width: '100%', height: '100%' }} />
          {overlay && size.w > 1 ? overlay(size, view.k) : null}
          {range ? <RangeOverlay range={range} size={size} k={view.k} /> : null}
          {pins.map((p) => (
            <button
              key={p.id}
              type="button"
              className={`pin pin-${p.kind}${pinFaded(p, now) ? ' faded' : ''}${selected === p.id ? ' on' : ''}`}
              style={{ left: `${p.x * 100}%`, top: `${p.y * 100}%` }}
              title={`${p.label}${p.note ? ` · ${p.note}` : ''}${PIN_INFO[p.kind].sighting ? ` · ${pinAgo(p.at, now)}` : ''}${p.loot?.length ? ` · found: ${p.loot.join(', ')}` : ''}`}
              onPointerDown={(e) => e.stopPropagation()}
              onPointerUp={(e) => e.stopPropagation()}
              onClick={(e) => {
                e.stopPropagation()
                onSelect?.(p)
              }}
            >
              <span className="pin-glyph">{PIN_INFO[p.kind].glyph}</span>
              {view.k * size.w > 900 ? <span className="pin-label">{p.label}</span> : null}
            </button>
          ))}
        </div>
      </div>
      <div className="pin-map-tools">
        <button type="button" className="btn sm" onClick={() => box.current && zoomAt(box.current.clientWidth / 2, box.current.clientHeight / 2, 1.3)} aria-label="Zoom in">
          +
        </button>
        <button type="button" className="btn sm" onClick={() => box.current && zoomAt(box.current.clientWidth / 2, box.current.clientHeight / 2, 1 / 1.3)} aria-label="Zoom out">
          −
        </button>
        <button type="button" className="btn sm ghost" onClick={() => fit(size.w, size.h)}>
          Whole map
        </button>
        {placing ? <span className="small dz-placing">Click the map to place: {placing}.</span> : <span className="small muted">Drag to move, wheel to zoom.</span>}
      </div>
    </div>
  )
}

/**
 * Crop a screenshot to the map: drag a box over the map part of the picture, then use it.
 * Gives back a PNG of the box.
 */
export function MapCropper({ src, onDone, onCancel, onBox, prompt }: { src: string; onDone?: (png: Blob) => void; onCancel: () => void; onBox?: (b: { x: number; y: number; w: number; h: number }) => void; prompt?: string }) {
  const ref = useRef<HTMLDivElement>(null)
  const img = useRef<HTMLImageElement>(null)
  const [box, setBox] = useState<{ x0: number; y0: number; x1: number; y1: number } | null>(null)
  const start = useRef<{ x: number; y: number } | null>(null)
  const at = (e: { clientX: number; clientY: number }) => {
    const r = ref.current!.getBoundingClientRect()
    return { x: Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (e.clientY - r.top) / r.height)) }
  }
  const use = async () => {
    const el = img.current
    if (!el) return
    // The picture may still be loading when the button is pressed.
    await el.decode().catch(() => undefined)
    if (!el.naturalWidth || !el.naturalHeight) return
    const b = box && Math.abs(box.x1 - box.x0) > 0.05 && Math.abs(box.y1 - box.y0) > 0.05 ? box : { x0: 0, y0: 0, x1: 1, y1: 1 }
    if (onBox) {
      onBox({ x: Math.min(b.x0, b.x1), y: Math.min(b.y0, b.y1), w: Math.abs(b.x1 - b.x0), h: Math.abs(b.y1 - b.y0) })
      return
    }
    const sx = Math.min(b.x0, b.x1) * el.naturalWidth
    const sy = Math.min(b.y0, b.y1) * el.naturalHeight
    const sw = Math.abs(b.x1 - b.x0) * el.naturalWidth
    const sh = Math.abs(b.y1 - b.y0) * el.naturalHeight
    const scale = Math.min(1, 4096 / Math.max(sw, sh))
    const c = document.createElement('canvas')
    c.width = Math.round(sw * scale)
    c.height = Math.round(sh * scale)
    c.getContext('2d')!.drawImage(el, sx, sy, sw, sh, 0, 0, c.width, c.height)
    c.toBlob((blob) => blob && onDone?.(blob), 'image/png')
  }
  return (
    <div className="map-cropper">
      <p className="small">{prompt ?? "Drag a box round the map (leave out the game's menus), then use it. Or use the whole picture."}</p>
      <div
        ref={ref}
        className="crop-area"
        onPointerDown={(e) => {
          const p = at(e)
          start.current = p
          setBox({ x0: p.x, y0: p.y, x1: p.x, y1: p.y })
          ;(e.target as Element).setPointerCapture?.(e.pointerId)
        }}
        onPointerMove={(e) => {
          if (!start.current) return
          const p = at(e)
          setBox({ x0: start.current.x, y0: start.current.y, x1: p.x, y1: p.y })
        }}
        onPointerUp={() => (start.current = null)}
      >
        <img ref={img} src={src} alt="Screenshot to crop" draggable={false} />
        {box ? <div className="crop-box" style={{ left: `${Math.min(box.x0, box.x1) * 100}%`, top: `${Math.min(box.y0, box.y1) * 100}%`, width: `${Math.abs(box.x1 - box.x0) * 100}%`, height: `${Math.abs(box.y1 - box.y0) * 100}%` }} /> : null}
      </div>
      <div className="btn-row">
        <button type="button" className="btn primary sm" onClick={() => void use()}>
          {box && Math.abs(box.x1 - box.x0) > 0.05 ? 'Use this part' : 'Use the whole picture'}
        </button>
        <button type="button" className="btn sm ghost" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </div>
  )
}

/** The range finder drawn over the picture: rings round you, the line to the target and its distance. */
function RangeOverlay({ range, size, k }: { range: NonNullable<Props['range']>; size: PicSize; k: number }) {
  const px = 1 / k
  const { you, target, rings, widthM, calib } = range
  const P = (p: PicPoint) => ({ x: p.x * size.w, y: p.y * size.h })
  const d = you && target && widthM ? metres(you, target, size, widthM) : null
  return (
    <svg className="range-overlay" viewBox={`0 0 ${size.w} ${size.h}`} preserveAspectRatio="none" aria-hidden="true">
      {you && widthM
        ? rings.map((r, i) => (
            <g key={r.label}>
              <circle cx={P(you).x} cy={P(you).y} r={ringPixels(r.m, size, widthM)} className={`range-ring ring-${i}`} strokeWidth={2 * px} />
              <text x={P(you).x + ringPixels(r.m, size, widthM) * 0.71 + 4 * px} y={P(you).y - ringPixels(r.m, size, widthM) * 0.71} fontSize={12 * px} className="range-ring-label">
                {r.label}
              </text>
            </g>
          ))
        : null}
      {you && target ? <line x1={P(you).x} y1={P(you).y} x2={P(target).x} y2={P(target).y} className="range-line" strokeWidth={2.5 * px} /> : null}
      {you ? <circle cx={P(you).x} cy={P(you).y} r={7 * px} className="range-you" strokeWidth={2 * px} /> : null}
      {target ? (
        <g>
          <circle cx={P(target).x} cy={P(target).y} r={7 * px} className="range-target" strokeWidth={2 * px} />
          {d !== null ? (
            <text x={(P(you!).x + P(target).x) / 2 + 6 * px} y={(P(you!).y + P(target).y) / 2 - 6 * px} fontSize={14 * px} className="range-label">
              {metresText(d)}
            </text>
          ) : null}
        </g>
      ) : null}
      {calib?.map((c, i) => (
        <circle key={i} cx={P(c).x} cy={P(c).y} r={6 * px} className="range-calib" strokeWidth={2 * px} />
      ))}
      {calib && calib.length === 2 ? <line x1={P(calib[0]).x} y1={P(calib[0]).y} x2={P(calib[1]).x} y2={P(calib[1]).y} className="range-calib-line" strokeWidth={2 * px} /> : null}
    </svg>
  )
}
