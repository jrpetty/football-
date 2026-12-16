// The share card: tonight's session as a picture, to copy or save and post to the squad. Made on this PC from the
// player's own expedition log; nothing is sent anywhere.

import { useEffect, useRef, useState } from 'react'
import { sessionCard, sessionCardText } from '../../core/hunger/shareCard.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { canvasPng, copyCanvas, drawShareCard } from '../shareCard.ts'

export function ShareCard({ state, session }: { state: SessionState; session: CoachSession }) {
  const [open, setOpen] = useState(false)
  const [said, setSaid] = useState('')
  const ref = useRef<HTMLCanvasElement>(null)
  const card = sessionCard(state.expeditions, Date.now())
  const who = session.myName()
  useEffect(() => {
    if (open && card && ref.current) drawShareCard(ref.current, card, who)
  })
  if (!card) return null
  return (
    <div className="share" aria-label="Share card">
      <div className="ri-head">
        <span className="qn-label">📸 Share card</span>
        <button type="button" className="btn sm" aria-expanded={open} onClick={() => (setOpen(!open), setSaid(''))}>
          {open ? 'Hide' : `Tonight's session: ${card.raids} raid${card.raids === 1 ? '' : 's'}, out of ${card.out}`}
        </button>
      </div>
      {open ? (
        <>
          <canvas ref={ref} className="share-canvas" role="img" aria-label={sessionCardText(card, who)} />
          <div className="btn-row">
            <button type="button" className="btn sm primary" onClick={() => void (ref.current ? copyCanvas(ref.current) : Promise.resolve(false)).then((ok) => setSaid(ok ? 'Picture copied. Paste it in Discord.' : 'Could not copy the picture here: save it instead.'))}>
              Copy picture
            </button>
            <button
              type="button"
              className="btn sm"
              onClick={() =>
                void (async () => {
                  const png = ref.current ? await canvasPng(ref.current) : null
                  if (!png) return setSaid('Could not make the picture.')
                  const r = await session.saveMapImage(png, `hunger-session-${new Date(card.to).toISOString().slice(0, 10)}`)
                  setSaid(r.ok ? `Saved${r.name ? ` as ${r.name}` : ''}.` : r.error ? 'Could not save the picture. Copy it instead, or try another folder.' : 'Not saved: you closed the save box.')
                })()
              }
            >
              Save as PNG
            </button>
            <button type="button" className="btn sm ghost" onClick={() => void (navigator.clipboard?.writeText(sessionCardText(card, who)) ?? Promise.reject(new Error('no clipboard'))).then(() => setSaid('Text copied.'), () => setSaid(sessionCardText(card, who)))}>
              Copy as text
            </button>
            <label className="ch-name small">
              Name
              <input defaultValue={who} placeholder="Me" maxLength={30} onChange={(e) => session.setMyName(e.target.value)} aria-label="Your name on the card" />
            </label>
          </div>
          {said ? (
            <p className="small muted" role="status">
              {said}
            </p>
          ) : null}
          <p className="small muted">Made on this PC from your own notes. A session is your latest run of raids with no gap over three hours.</p>
        </>
      ) : null}
    </div>
  )
}
