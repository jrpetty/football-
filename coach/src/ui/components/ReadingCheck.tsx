// HUNGER: check the map reading works on your screen before you rely on it in a raid. Give it a picture with the
// in-game map open (the screen now, or a screenshot): it shows the map area it reads, looks for your marker, and
// says how well it went, with the fix one click away (set the map area, or click your marker to teach it).
// Nothing is kept: the picture stays in memory, and only the map area and the marker's few numbers are saved.

import { useEffect, useState, type MouseEvent } from 'react'
import type { Rgba } from '../../core/hunger/youMarker.ts'
import type { CoachSession } from '../session.ts'
import { Modal } from './common.tsx'
import { MapCropper } from './pinMap.tsx'

type Result = NonNullable<Awaited<ReturnType<CoachSession['checkMapReading']>>>
const LEVEL_WORD = { good: 'Reads well', unsure: 'Not sure yet', missing: 'Not found', untaught: 'Teach your marker' } as const

export function ReadingCheck({ session, capturing, onClose, onStash }: { session: CoachSession; capturing: boolean; onClose: () => void; onStash?: () => void }) {
  const [pic, setPic] = useState<{ blob: Blob; url: string } | null>(null)
  const [step, setStep] = useState<'pick' | 'loading' | 'area' | 'result'>('pick')
  const [res, setRes] = useState<Result | null>(null)
  const [said, setSaid] = useState('')

  useEffect(() => () => void (pic && URL.revokeObjectURL(pic.url)), [pic])
  useEffect(() => () => void (res && URL.revokeObjectURL(res.url)), [res])

  const check = async (blob: Blob) => {
    setStep('loading')
    const r = await session.checkMapReading(blob)
    if (!r) {
      setSaid('Could not read that picture. Try another screenshot.')
      return setStep('pick')
    }
    setRes(r)
    setStep('result')
  }

  const use = (blob: Blob | null) => {
    if (!blob) return setSaid(capturing ? 'No picture from the screen yet. Try again in a moment, or pick a screenshot.' : 'Pick a screenshot with the in-game map open.')
    setSaid('')
    setPic({ blob, url: URL.createObjectURL(blob) })
    // No map area yet: set it first (once), then check.
    if (!session.hasMapBox()) setStep('area')
    else void check(blob)
  }

  const teach = (e: MouseEvent<HTMLImageElement>) => {
    if (!res || !pic) return
    const r = e.currentTarget.getBoundingClientRect()
    const t = session.teachMarker(res.rgba as Rgba, (e.clientX - r.left) / r.width, (e.clientY - r.top) / r.height)
    setSaid(t.text)
    // Settings are written a moment later: check again with the new print.
    if (t.ok) setTimeout(() => void check(pic.blob), 150)
  }

  return (
    <Modal title="Check my map reading" onClose={onClose}>
      <div className="teach rc">
        <div className="scan-head">
          <div>
            <span className="eyebrow">Before you rely on it</span>
            <h2>Check my map reading</h2>
            <p className="small muted">Open the in-game map, then use the screen now or pick a screenshot of it. It shows what the app reads and whether it finds you.</p>
          </div>
          <button type="button" className="btn sm ghost" aria-label="Close" onClick={onClose}>
            ✕
          </button>
        </div>

        {step === 'area' && pic ? (
          <MapCropper
            src={pic.url}
            prompt="First, drag a box over the in-game map (leave out menus and borders), then use it. This is done once."
            onCancel={() => setStep('pick')}
            onBox={(b) => {
              session.setMapBox(b)
              setTimeout(() => void check(pic.blob), 150)
            }}
          />
        ) : (
          <div className="btn-row">
            {capturing ? (
              <button type="button" className="btn sm primary" onClick={() => (setStep('loading'), void session.screenFrame().then(use))}>
                Use the screen now
              </button>
            ) : null}
            <label className={`btn sm${capturing ? '' : ' primary'}`}>
              {pic ? 'Try another screenshot…' : 'Pick a screenshot…'}
              <input type="file" accept="image/*" hidden onChange={(e) => use(e.target.files?.[0] ?? null)} />
            </label>
            {pic ? (
              <button type="button" className="btn sm ghost" onClick={() => setStep('area')}>
                Change map area
              </button>
            ) : null}
          </div>
        )}

        {step === 'loading' ? <p className="small muted">Reading…</p> : null}
        {step === 'result' && res ? (
          <>
            <p className={`rc-verdict rc-${res.level}`} role="status">
              <b>{LEVEL_WORD[res.level]}.</b> {res.text}
            </p>
            <div className="teach-shot">
              <img src={res.url} alt="The map area the app reads: click your marker to teach it" onClick={teach} draggable={false} />
              {res.found ? <span className={`teach-ring${res.found.sure ? ' sure' : ''}`} style={{ left: `${res.found.x * 100}%`, top: `${res.found.y * 100}%` }} aria-hidden="true" /> : null}
            </div>
            {res.level === 'good' ? (
              <p className="small">
                Not on you? Click your marker on the picture to teach it again.
                {onStash ? (
                  <>
                    {' '}
                    Next:{' '}
                    <button type="button" className="link-btn" onClick={onStash}>
                      check my stash reading
                    </button>
                    .
                  </>
                ) : null}
              </p>
            ) : null}
          </>
        ) : null}
        {said ? <p className="small">{said}</p> : null}
        <p className="small muted">Only the map area is read. Nothing here is saved as a picture or sent anywhere.</p>
      </div>
    </Modal>
  )
}
