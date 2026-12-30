// HUNGER: show the app your own marker once. A picture of the open in-game map (the current screen while
// capturing, or a screenshot you pick) is cropped to the map area; you click your marker; the app keeps a
// small print of it (colours, size, rings; never the picture) and from then on finds you on this PC.

import { useEffect, useState, type MouseEvent } from 'react'
import type { Rgba } from '../../core/hunger/youMarker.ts'
import type { CoachSession } from '../session.ts'
import { Modal } from './common.tsx'

export function TeachMarker({ session, capturing, onClose, onSaid }: { session: CoachSession; capturing: boolean; onClose: () => void; onSaid: (t: string) => void }) {
  const [shot, setShot] = useState<{ url: string; rgba: Rgba } | null>(null)
  const [state, setState] = useState<'loading' | 'ready' | 'none'>(capturing ? 'loading' : 'none')
  const [said, setSaid] = useState<{ ok: boolean; text: string } | null>(null)
  const [found, setFound] = useState<{ x: number; y: number; sure: boolean } | null>(null)

  const use = async (picture: Blob | null) => {
    if (!picture) return setState('none')
    const area = await session.mapAreaOf(picture)
    if (!area) return setState('none')
    setShot((old) => {
      if (old) URL.revokeObjectURL(old.url)
      return area
    })
    setSaid(null)
    setFound(null)
    setState('ready')
  }

  useEffect(() => {
    if (capturing) void session.screenFrame().then(use)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  useEffect(() => () => void (shot && URL.revokeObjectURL(shot.url)), [shot])

  const click = (e: MouseEvent<HTMLImageElement>) => {
    if (!shot) return
    const r = e.currentTarget.getBoundingClientRect()
    const fx = (e.clientX - r.left) / r.width
    const fy = (e.clientY - r.top) / r.height
    const res = session.teachMarker(shot.rgba, fx, fy)
    setSaid(res)
    setFound(res.found ?? null)
    if (res.ok) onSaid(res.text)
  }

  return (
    <Modal title="Teach my marker" onClose={onClose}>
      <div className="teach">
        <div className="scan-head">
          <div>
            <span className="eyebrow">Your position</span>
            <h2>Show the app your marker</h2>
            <p className="small muted">Open the in-game map, then click right on your own marker below. The app keeps a few numbers about it (its colours and size), never the picture, and finds you on this PC from then on.</p>
          </div>
          <button type="button" className="btn sm ghost" aria-label="Close" onClick={onClose}>
            ✕
          </button>
        </div>
        <div className="btn-row">
          {capturing ? (
            <button type="button" className="btn sm" onClick={() => (setState('loading'), void session.screenFrame().then(use))}>
              Use the screen now
            </button>
          ) : null}
          <label className="btn sm">
            Pick a screenshot…
            <input type="file" accept="image/*" hidden onChange={(e) => void use(e.target.files?.[0] ?? null)} />
          </label>
        </div>
        {state === 'loading' ? <p className="small muted">Taking a look at the screen…</p> : null}
        {state === 'none' ? <p className="small muted">{capturing ? 'No picture yet. Open the in-game map and press Use the screen now, or pick a screenshot.' : 'Pick a screenshot of the open in-game map (or start capture first).'}</p> : null}
        {shot && state === 'ready' ? (
          <div className="teach-shot">
            <img src={shot.url} alt="The map area of your screen" onClick={click} draggable={false} />
            {found ? <span className={`teach-ring${found.sure ? ' sure' : ''}`} style={{ left: `${found.x * 100}%`, top: `${found.y * 100}%` }} aria-hidden="true" /> : null}
          </div>
        ) : null}
        {said ? (
          <p className={`small ${said.ok ? 'teach-ok' : 'warn-text'}`} role="status">
            {said.text}
          </p>
        ) : null}
        <p className="small muted">Only the part of the screen inside your map area is shown (Set map area changes it). Nothing here is sent anywhere.</p>
      </div>
    </Modal>
  )
}
