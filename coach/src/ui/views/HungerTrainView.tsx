// HUNGER: "Train it". Three things you can teach the app, all kept on this PC:
//  Places: what the game view looks like at spots on the map, so it can place you from the view alone.
//  Map notes: what you and your squad noticed, tapped onto the map and shared by a code.
//  Sound: the game's sound heard on this PC (shots, explosions, a sound you teach it), with no direction.

import '../train.css'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { ATLAS_MAPS } from '../../core/hunger/atlas.ts'
import { mapName } from '../../core/hunger/questView.ts'
import { NOTE_KINDS, noteKind, type NoteKind } from '../../core/hunger/trainBook.ts'
import { BAND_WORDS, metresSaid, refsNote, soundLine } from '../../core/sound/detector.ts'
import { CLIP_LABELS, clipQuestion, distanceQuestion, MAX_CLIPS } from '../../core/sound/soundBook.ts'
import type { CoachSession, SessionState } from '../session.ts'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly capturing: boolean
  readonly onOpenMap: () => void
}

type Part = 'places' | 'notes' | 'sound'
type Pt = { x: number; y: number }

function TrainMap({ session, map, onPick, hint, children }: { session: CoachSession; map: string; onPick: ((p: Pt) => void) | null; hint: string; children?: (h: number) => ReactNode }) {
  const surface = session.surfaceFor(map)
  if (!surface) return <p className="small muted">No picture of {mapName(map)} yet: get the map pictures on the Map tab first.</p>
  const h = 100 * surface.aspect
  return (
    <div className={`tr-map${onPick ? ' picking' : ''}`}>
      <img src={surface.url} alt={mapName(map) ?? map} draggable={false} />
      <svg viewBox={`0 0 100 ${h}`} preserveAspectRatio="none" aria-hidden>
        {children?.(h)}
      </svg>
      {onPick ? (
        <button
          type="button"
          className="tr-tap"
          aria-label={hint}
          title={hint}
          onClick={(ev) => {
            const r = ev.currentTarget.getBoundingClientRect()
            if (r.width && r.height) onPick({ x: Math.min(1, Math.max(0, (ev.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (ev.clientY - r.top) / r.height)) })
          }}
        />
      ) : null}
    </div>
  )
}

function Switch({ on, set, label, hint }: { on: boolean; set: (v: boolean) => void; label: string; hint: string }) {
  return (
    <label className="tr-switch" title={hint}>
      <input type="checkbox" checked={on} onChange={(e) => set(e.target.checked)} />
      <span>
        <b>{label}</b>
        <span className="small muted"> {hint}</span>
      </span>
    </label>
  )
}

export function HungerTrainView({ state, session, capturing, onOpenMap }: Props) {
  const [part, setPart] = useState<Part>('places')
  const map = session.hungerMap()
  return (
    <section className="train" aria-label="Train it">
      <header className="tr-head">
        <h2>Train it</h2>
        <p className="small muted">Teach the app your game. Everything here stays on this PC, and you can forget any of it.</p>
        <div className="chips" role="tablist" aria-label="What to train">
          {(
            [
              ['places', '📍 Places', state.scenes.scenes.length],
              ['notes', '🗺 Map notes', state.train.notes.length],
              ['sound', '🔊 Sound', state.sounds.templates.length + state.sounds.clips.length],
            ] as const
          ).map(([id, label, n]) => (
            <button key={id} type="button" role="tab" className="chip" aria-selected={part === id} aria-pressed={part === id} onClick={() => setPart(id)}>
              {label}
              {n ? ` · ${n}` : ''}
            </button>
          ))}
        </div>
        {part !== 'sound' ? (
          <div className="chips" role="group" aria-label="Map">
            {ATLAS_MAPS.map((m) => (
              <button key={m} type="button" className="chip" aria-pressed={map === m} onClick={() => session.setHungerMap(m)}>
                {mapName(m)}
              </button>
            ))}
          </div>
        ) : null}
      </header>
      {part === 'places' ? <Places state={state} session={session} map={map} capturing={capturing} /> : null}
      {part === 'notes' ? <Notes state={state} session={session} map={map} onOpenMap={onOpenMap} /> : null}
      {part === 'sound' ? <Sound state={state} session={session} /> : null}
    </section>
  )
}

// --- Places --------------------------------------------------------------------------------------

type PlaceMode = 'none' | 'teach' | 'forget'

/** A button that asks once more before doing what cannot be undone. */
function Sure({ className, disabled, onYes, children }: { className: string; disabled?: boolean; onYes: () => void; children: ReactNode }) {
  const [armed, setArmed] = useState(false)
  useEffect(() => {
    if (!armed) return
    const id = setTimeout(() => setArmed(false), 4000)
    return () => clearTimeout(id)
  }, [armed])
  return (
    <button type="button" className={className} disabled={disabled} onBlur={() => setArmed(false)} onClick={() => (armed ? (setArmed(false), onYes()) : setArmed(true))}>
      {armed ? 'Sure? Click again' : children}
    </button>
  )
}

function Places({ state, session, map, capturing }: { state: SessionState; session: CoachSession; map: string; capturing: boolean }) {
  const t = session.train
  const [mode, setMode] = useState<PlaceMode>('none')
  const [shot, setShot] = useState<Blob | null>(null)
  const [said, setSaid] = useState('')
  const [found, setFound] = useState<{ at: Pt | null; r: number; sure: boolean; top: { x: number; y: number; score: number }[] } | null>(null)
  const file = useRef<HTMLInputElement>(null)
  // In an expedition with live help off, new dots would show where you have just been: they wait for the end.
  const held = session.gameHeld()
  const cov = t.coverage(map)
  const dots = held ? [] : t.sceneDots(map)
  const surface = session.surfaceFor(map)
  const seen = !held && state.sceneSeen && state.sceneSeen.map === map && !state.sceneSeen.held ? state.sceneSeen : null
  const seenAt = seen ? session.onSurface(map, seen.space === 'a' ? { x: seen.x, y: seen.y, space: 'atlas' } : { x: seen.x, y: seen.y }) : null
  const ringR = (m: number) => (surface?.widthM ? Math.max(1.2, (m / surface.widthM) * 100) : 2.5)
  // A screenshot pasted anywhere on this page.
  useEffect(() => {
    const onPaste = (e: ClipboardEvent) => {
      const f = [...(e.clipboardData?.files ?? [])].find((x) => x.type.startsWith('image/'))
      if (f) (setShot(f), setSaid('Screenshot ready: press "Where is this?", or "Teach" and click where it was taken.'))
    }
    window.addEventListener('paste', onPaste)
    return () => window.removeEventListener('paste', onPaste)
  }, [])
  const pick = async (p: Pt) => {
    if (mode === 'teach') {
      const r = await t.teach(map, p, shot)
      setSaid(r.text)
      if (r.ok && shot) setShot(null)
    } else if (mode === 'forget') {
      const n = t.forgetScenes(map, p, 60)
      setSaid(n ? `Forgot ${n} view${n === 1 ? '' : 's'} within 60 m of there.` : 'No learnt views within 60 m of there.')
    }
    setFound(null)
  }
  return (
    <div className="tr-cols">
      <div className="tr-side">
        <div className="tr-card">
          <h3>Recognise where I am</h3>
          <p className="small">
            The app learns what the game looks like at spots on the map, as a few hundred numbers a view (never a picture). When it sees a view it knows, it puts <b>you</b> on the map without the in-game map being open. It only ever places you.
          </p>
          <Switch on={t.learnOn()} set={(v) => (t.setLearn(v), setSaid(v ? 'Learning while you play. Open the in-game map now and then: each reading of your marker teaches it the views around that moment.' : 'Stopped learning.'))} label="Learn places while I play" hint="Each time your marker is read off the in-game map, the views just before and after are learnt there; views between two readings are learnt along the line between them." />
          <Switch on={t.seeOn()} set={(v) => t.setSee(v)} label="Place me from the view" hint="When a few looks in a row agree. During an expedition it waits until the end unless live help is your choice." />
          <p className="small muted">
            {capturing ? 'Capture is on.' : 'Start capture (top bar) for it to see the game.'} {session.markerPrint() ? 'Your marker is taught.' : 'Teach your marker on the Map tab first: that is how it knows where a view was.'}
          </p>
        </div>
        <div className="tr-card">
          <h3>{mapName(map)}</h3>
          {held ? (
            <p className="small muted">In an expedition: what it learns, and where, shows when the expedition ends (Coach settings: live is your choice).</p>
          ) : (
            <div className="tr-stats">
              <span>
                <b>{cov.views}</b> views
              </span>
              <span>
                <b>{cov.percent}%</b> of the map
              </span>
              <span>
                <b>{cov.taught}</b> taught
              </span>
              <span>
                <b>{cov.fixes}</b> from marker
              </span>
              <span>
                <b>{cov.paths}</b> between
              </span>
            </div>
          )}
          {cov.common && !held ? <p className="small muted">{cov.common} look the same all over the map (menus, plain trees): they are never used to place you.</p> : null}
          <div className="btn-row">
            <button type="button" className="btn sm primary" aria-pressed={mode === 'teach'} onClick={() => (setMode(mode === 'teach' ? 'none' : 'teach'), setSaid(mode === 'teach' ? '' : shot ? 'Click the map where the screenshot was taken.' : 'Stand still in the game, then click the map where you are.'))}>
              📍 Teach: I am here
            </button>
            <button type="button" className="btn sm" onClick={() => file.current?.click()}>
              Use a screenshot…
            </button>
            <input ref={file} type="file" accept="image/*" hidden onChange={(e) => (setShot(e.target.files?.[0] ?? null), setSaid(e.target.files?.[0] ? 'Screenshot ready: press "Where is this?", or "Teach" and click where it was taken.' : ''), (e.target.value = ''))} />
            <button
              type="button"
              className="btn sm"
              onClick={() =>
                void t.whereIs(map, shot).then((r) => {
                  setSaid(r.text)
                  setFound(r.match ? { at: r.at ?? null, r: r.match.r, sure: r.match.sure, top: r.top ?? [] } : null)
                })
              }
            >
              🔎 Where is this?
            </button>
          </div>
          {shot ? (
            <p className="small">
              Using a screenshot ({Math.round(shot.size / 1024)} KB, in memory only).{' '}
              <button type="button" className="link-btn small" onClick={() => setShot(null)}>
                Use the live view instead
              </button>
            </p>
          ) : null}
          <div className="btn-row">
            <button type="button" className="btn sm ghost" aria-pressed={mode === 'forget'} onClick={() => (setMode(mode === 'forget' ? 'none' : 'forget'), setSaid(mode === 'forget' ? '' : 'Click the map: views learnt within 60 m of there are forgotten.'))}>
              Forget near a click
            </button>
            <Sure className="btn sm ghost" disabled={!cov.views} onYes={() => setSaid(`Forgot ${t.forgetScenes(map)} views on ${mapName(map)}.`)}>
              Forget this map
            </Sure>
            <Sure className="btn sm ghost" disabled={!state.scenes.scenes.length} onYes={() => setSaid(`Forgot all ${t.forgetScenes(null)} learnt views.`)}>
              Forget all
            </Sure>
          </div>
          <p className="small tr-said" role="status">
            {said || state.sceneNote || ''}
          </p>
          {seen ? (
            <p className="small muted">
              Last look: {seen.why} ({Math.round(seen.score * 100)}% alike, {seen.agree} agreeing)
            </p>
          ) : null}
        </div>
        <details className="tr-card">
          <summary>How well does this work?</summary>
          <ul className="small">
            <li>It needs views to compare against. A spot is known once it has two or three views from there; turning to face another way is a new view.</li>
            <li>Open ground with buildings, roads or a skyline is told apart well. Deep forest and fog look alike everywhere, so it stays quiet there rather than guess.</li>
            <li>It places you only when several looks agree and the spot is one you could have reached. A wrong place is worse than none.</li>
            <li>Night, weather and a different field of view change the picture: teach it again in those, or let it learn as you play.</li>
            <li>It has not been tried on your game yet: the numbers above tell you how much it has to go on.</li>
          </ul>
        </details>
      </div>
      <div className="tr-main">
        <TrainMap session={session} map={map} onPick={mode === 'none' ? null : (p) => void pick(p)} hint={mode === 'teach' ? 'Click where this view is' : 'Click where to forget views'}>
          {(h) => (
            <>
              {dots.map((d, i) => (
                <circle key={i} cx={d.x * 100} cy={d.y * h} r={d.src === 'taught' ? 0.9 : 0.6} className={`tr-dot tr-${d.common ? 'common' : d.src}`} />
              ))}
              {found?.top.map((c, i) => <circle key={`c${i}`} cx={c.x * 100} cy={c.y * h} r={1.4} className="tr-cand" opacity={0.3 + c.score * 0.5} />)}
              {found?.at ? <circle cx={found.at.x * 100} cy={found.at.y * h} r={ringR(found.r)} className={`tr-ring${found.sure ? ' sure' : ''}`} /> : null}
              {seenAt && seen ? <circle cx={seenAt.x * 100} cy={seenAt.y * h} r={ringR(seen.r)} className={`tr-ring live${seen.placed ? ' sure' : ''}`} /> : null}
            </>
          )}
        </TrainMap>
        <p className="small muted tr-legend">
          <span className="tr-key tr-taught" /> taught by you <span className="tr-key tr-fix" /> from your marker <span className="tr-key tr-path" /> between readings <span className="tr-key tr-common" /> looks the same everywhere
        </p>
      </div>
    </div>
  )
}

// --- Map notes -----------------------------------------------------------------------------------

function Notes({ session, map, onOpenMap }: { state: SessionState; session: CoachSession; map: string; onOpenMap: () => void }) {
  const t = session.train
  const [kind, setKind] = useState<NoteKind>('loot')
  const [text, setText] = useState('')
  const [code, setCode] = useState('')
  const [said, setSaid] = useState('')
  const notes = t.notes(map)
  const k = noteKind(kind)
  const line = session.notesLine(map)
  return (
    <div className="tr-cols">
      <div className="tr-side">
        <div className="tr-card">
          <h3>Put what you know on the map</h3>
          <p className="small">Pick a kind, then click the map. Clicking the same spot again counts up, so the places you note most stand out. Notes go into the map briefing and can be drawn on the Map tab.</p>
          <div className="chips" role="group" aria-label="Kind of note">
            {NOTE_KINDS.map((n) => (
              <button key={n.id} type="button" className="chip" aria-pressed={kind === n.id} onClick={() => setKind(n.id)} style={{ borderColor: kind === n.id ? n.colour : undefined }}>
                <span style={{ color: n.colour }}>{n.glyph}</span> {n.name}
              </button>
            ))}
          </div>
          <input value={text} onChange={(e) => setText(e.target.value)} maxLength={80} placeholder="A few words (optional): “blue chest upstairs”" aria-label="Words for the note" />
          <p className="small tr-said" role="status">
            {said}
          </p>
        </div>
        <div className="tr-card">
          <h3>
            {mapName(map)}: {notes.length} note{notes.length === 1 ? '' : 's'}
          </h3>
          {line ? <p className="small">{line}</p> : <p className="small muted">Nothing noted here yet.</p>}
          <ul className="tr-notes small">
            {notes
              .slice()
              .sort((a, b) => b.note.n - a.note.n || b.note.at - a.note.at)
              .slice(0, 40)
              .map(({ note }) => {
                const nk = noteKind(note.kind)
                return (
                  <li key={note.id}>
                    <span style={{ color: nk.colour }}>{nk.glyph}</span> {nk.name}
                    {note.n > 1 ? ` ×${note.n}` : ''}
                    {note.text ? <span className="muted">: {note.text}</span> : null}
                    {note.from ? <span className="muted"> (squad)</span> : null}
                    <button type="button" className="link-btn small" onClick={() => t.removeNote(note.id)} aria-label={`Remove note: ${nk.name}`}>
                      Remove
                    </button>
                  </li>
                )
              })}
          </ul>
          <div className="btn-row">
            <button
              type="button"
              className="btn sm"
              disabled={!notes.some((n) => n.note.s === 'a')}
              title={notes.length && !notes.some((n) => n.note.s === 'a') ? 'These notes are on your own map picture, which is not lined up with the place map yet: they show here, and on the Map tab once it is lined up.' : undefined}
              onClick={() => (setSaid(session.showNotes(map)), onOpenMap())}
            >
              Show on the Map tab
            </button>
            <button
              type="button"
              className="btn sm"
              disabled={!notes.length}
              onClick={() => {
                const c = t.notesCode(map)
                if (c) void (navigator.clipboard?.writeText(c) ?? Promise.reject(new Error('no clipboard'))).then(() => setSaid('Code copied. Your squad pastes it below on their PC.'), () => (setCode(c), setSaid('Could not copy: the code is in the box below.')))
              }}
            >
              Copy squad code
            </button>
            <Sure className="btn sm ghost" disabled={!notes.length} onYes={() => (t.clearNotes(map), setSaid('Notes on this map cleared.'))}>
              Clear this map
            </Sure>
          </div>
          <form
            className="tr-form"
            onSubmit={(e) => {
              e.preventDefault()
              const r = t.useNotesCode(code)
              setSaid(r)
              // A code that did not read stays in the box to be fixed.
              if (r.startsWith('Added')) setCode('')
            }}
          >
            <input className="tr-mono" value={code} onChange={(e) => setCode(e.target.value)} placeholder="Squad notes code: HN1.…" aria-label="Squad notes code" spellCheck={false} />
            <button type="submit" className="btn sm" disabled={!code.trim()}>
              Add their notes
            </button>
          </form>
        </div>
      </div>
      <div className="tr-main">
        <TrainMap
          session={session}
          map={map}
          hint={`Click to note: ${k.name}`}
          onPick={(p) => {
            const r = t.addNote(map, p, kind, text)
            setSaid(`${k.name}: ${r.text}`)
            if (r.ok) setText('')
          }}
        >
          {(h) =>
            notes.map(({ note, at }) =>
              at ? (
                <g key={note.id}>
                  <circle cx={at.x * 100} cy={at.y * h} r={0.9 + Math.min(1.6, Math.log2(note.n) * 0.5)} fill={noteKind(note.kind).colour} className="tr-note" />
                  <title>{`${noteKind(note.kind).name}${note.n > 1 ? ` ×${note.n}` : ''}${note.text ? `: ${note.text}` : ''}`}</title>
                </g>
              ) : null,
            )
          }
        </TrainMap>
        <p className="small muted tr-legend">These are your own notes about past raids. Nothing here is read from the game.</p>
      </div>
    </div>
  )
}

// --- Sound ---------------------------------------------------------------------------------------

/**
 * A reference shot's distance measured on the map, not typed: click where you stood and where your squadmate fired
 * from. Both points are yours to give; nothing here says where anyone else is.
 */
function Measure({ state, session, map, use }: { state: SessionState; session: CoachSession; map: string; use: (metres: number) => void }) {
  const [open, setOpen] = useState(false)
  const [a, setA] = useState<Pt | null>(null)
  const [b, setB] = useState<Pt | null>(null)
  const surface = session.surfaceFor(map)
  // Where the app has you (shown only when your position is not being held back for the raid).
  const me = !session.gameHeld() && state.myPos[map] ? session.onSurface(map, state.myPos[map]!) : null
  const from = a ?? me
  const metres = from && b && surface?.widthM ? Math.round(Math.hypot((b.x - from.x) * surface.widthM, (b.y - from.y) * surface.widthM * surface.aspect)) : null
  if (!open)
    return (
      <div className="btn-row">
        <button type="button" className="btn sm" onClick={() => setOpen(true)} title="Click where you stood and where your squadmate fired from, and the distance is worked out for you.">
          📏 Measure it on the map
        </button>
      </div>
    )
  return (
    <div className="tr-measure">
      <p className="small">
        {!from ? 'Click where you were standing.' : !b ? `${a ? 'You' : 'You are on the map already'}: now click where the shot was fired from.` : metres !== null ? `${metres} m between the two.` : 'This map has no scale yet: line it up on the Map tab first.'}
      </p>
      <TrainMap session={session} map={map} hint={!from ? 'Click where you were' : 'Click where the shot was fired from'} onPick={(p) => (!from ? setA(p) : setB(p))}>
        {(h) => (
          <>
            {from && b ? <line x1={from.x * 100} y1={from.y * h} x2={b.x * 100} y2={b.y * h} className="tr-rule" /> : null}
            {from ? <circle cx={from.x * 100} cy={from.y * h} r={1.1} className="tr-rule-a" /> : null}
            {b ? <circle cx={b.x * 100} cy={b.y * h} r={1.1} className="tr-rule-b" /> : null}
          </>
        )}
      </TrainMap>
      <div className="btn-row">
        <button type="button" className="btn sm primary" disabled={metres === null || metres < 5 || metres > 3000} onClick={() => (use(metres!), setA(null), setB(null), setOpen(false))}>
          {metres !== null ? `Use ${metres} m for the latest shot` : 'Use for the latest shot'}
        </button>
        <button type="button" className="btn sm ghost" onClick={() => (setA(null), setB(null))}>
          Start again
        </button>
        <button type="button" className="btn sm ghost" onClick={() => (setA(null), setB(null), setOpen(false))}>
          Close
        </button>
      </div>
    </div>
  )
}


function Meter({ session, on }: { session: CoachSession; on: boolean }) {
  const [level, setLevel] = useState(-100)
  useEffect(() => {
    if (!on) return setLevel(-100)
    const id = setInterval(() => setLevel(session.train.level), 150)
    return () => clearInterval(id)
  }, [on, session])
  const pct = Math.max(0, Math.min(100, ((level + 70) / 70) * 100))
  return (
    <div className="tr-meter" role="meter" aria-label="Sound level" aria-valuemin={-70} aria-valuemax={0} aria-valuenow={Math.round(Math.max(-70, level))}>
      <div style={{ width: `${pct}%` }} />
    </div>
  )
}

function Sound({ state, session }: { state: SessionState; session: CoachSession }) {
  const t = session.train
  const [said, setSaid] = useState('')
  const [name, setName] = useState('')
  const [label, setLabel] = useState<string>(CLIP_LABELS[0])
  const [quiz, setQuiz] = useState<{ id: string; right: string; choices: readonly string[]; picked: string | null; far?: true; m?: number } | null>(null)
  const [score, setScore] = useState({ right: 0, asked: 0 })
  const [dist, setDist] = useState<Record<number, string>>({})
  const [clipM, setClipM] = useState('')
  const refs = state.sounds.tuning.refs ?? []
  const note = refsNote(state.sounds.tuning)
  const withM = state.sounds.clips.filter((c) => c.m !== undefined).length
  const on = t.soundOn()
  const hidden = session.gameHeld()
  const kinds = new Set(state.sounds.clips.map((c) => c.label)).size
  const ask = (not?: string) => {
    const q = clipQuestion(state.sounds, Math.random, not)
    if (!q) return setSaid('The quiz needs at least two clips with different labels.')
    setQuiz({ id: q.clip.id, right: q.clip.label, choices: q.choices, picked: null })
    t.playClip(q.clip.id)
  }
  const askFar = (not?: string) => {
    const q = distanceQuestion(state.sounds, Math.random, not)
    if (!q) return setSaid('The distance quiz needs at least two clips saved with a distance.')
    setQuiz({ id: q.clip.id, right: q.answer, choices: q.choices, picked: null, far: true, ...(q.clip.m !== undefined ? { m: q.clip.m } : {}) })
    t.playClip(q.clip.id)
  }
  return (
    <div className="tr-cols">
      <div className="tr-side">
        <div className="tr-card">
          <h3>Listen to the game</h3>
          <p className="small">
            The app can hear what your PC is playing and tell you what you could tell yourself: a shot or an explosion, about how near (near, mid or far, from how loud and how dull it is), how many, and a sound you teach it. It does <b>not</b> work out direction or where anyone is.
          </p>
          <Switch on={on} set={(v) => (t.setSoundOn(v), setSaid(v ? 'Game sound is on. Press Listen.' : 'Game sound is off.'))} label="Game sound" hint="Off until you turn it on. Heard on this PC, in memory: nothing is recorded or sent, and words are never listened to." />
          <div className="btn-row">
            {!state.listening ? (
              <button type="button" className="btn sm primary" disabled={!on} onClick={() => void t.listen().then(setSaid)}>
                ▶ Listen
              </button>
            ) : (
              <button type="button" className="btn sm" onClick={() => (t.stopListening(), setSaid('Stopped.'))}>
                ■ Stop listening
              </button>
            )}
            <Meter session={session} on={state.listening && !hidden} />
          </div>
          <p className="small tr-said" role="status">
            {said || state.soundNote || ''}
          </p>
          <p className="small muted">Windows only for now. It hears everything the PC plays, so music or a video will set it off: tell it “Not a shot” and it learns. During an expedition what it hears is counted and shown at the end, unless live help is your choice.</p>
        </div>
        <div className="tr-card">
          <h3>Teach it a sound</h3>
          <p className="small">Play the sound in the game, then press within four seconds. It keeps the sound’s shape as numbers, not the audio.</p>
          <div className="btn-row">
            <button type="button" className="btn sm" disabled={!state.listening} onClick={() => setSaid(t.teachSound('Last balloon', 'balloon'))} title="The call that says the last balloon is coming. When it is heard in a raid, the clock goes to ten minutes.">
              🎈 That was the last-balloon call
            </button>
          </div>
          <form
            className="tr-form"
            onSubmit={(e) => {
              e.preventDefault()
              const r = t.teachSound(name, 'note')
              setSaid(r)
              if (r.startsWith('Learnt')) setName('')
            }}
          >
            <input value={name} onChange={(e) => setName(e.target.value)} maxLength={40} placeholder="Another sound: “boss roar”" aria-label="Name of the sound" />
            <button type="submit" className="btn sm" disabled={!state.listening || !name.trim()}>
              Teach
            </button>
          </form>
          <ul className="tr-notes small">
            {state.sounds.templates.map((x) => (
              <li key={x.id}>
                {x.does === 'balloon' ? '🎈' : '🔔'} {x.name} <span className="muted">({(x.steps * 0.05).toFixed(1)} s)</span>
                <button type="button" className="link-btn small" onClick={() => t.forgetSound(x.id)}>
                  Forget
                </button>
              </li>
            ))}
          </ul>
          <p className="small muted">
            {state.sounds.tuning.ref !== null ? 'Your own shot is taught: it is the yardstick for “near”. ' : 'Fire a shot and press “My gun” on it: that becomes the yardstick for “near”. '}
            {state.sounds.tuning.rejects.length ? `${state.sounds.tuning.rejects.length} kinds of sound are left out. ` : ''}
            <button type="button" className="link-btn small" onClick={() => (t.resetTuning(), setSaid('Tuning reset.'))}>
              Reset tuning
            </button>
          </p>
        </div>
      </div>
      <div className="tr-main">
        <div className="tr-card">
          <h3>Heard</h3>
          {hidden ? (
            <p className="small muted">In an expedition: it is counting, and shows what it heard when the expedition ends (Coach settings: live is your choice).</p>
          ) : (
            <>
              <p className="small">{state.raidClock || state.raidSounds.shots ? `This raid: ${soundLine(state.raidSounds)}` : 'Nothing counted yet.'}</p>
              <ul className="tr-heard small" aria-label="Heard lately">
                {state.heard.map((h) => (
                  <li key={h.n}>
                    <span className={`tr-hk tr-${h.kind}`}>{h.kind === 'shot' ? (h.yours ? 'Your shot' : 'Shot') : h.kind === 'explosion' ? 'Explosion' : h.kind === 'fight' ? `Fight (${h.shots} shots)` : h.name}</span>
                    {h.kind === 'shot' || h.kind === 'explosion' ? <span className="tr-near">{h.near}</span> : null}
                    <span className="muted">
                      {new Date(h.at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })} · {Math.round(h.level)} dB
                    </span>
                    {h.kind === 'shot' || h.kind === 'explosion' ? (
                      <span className="tr-tell">
                        <button type="button" className="link-btn small" onClick={() => setSaid(t.tell(h.n, 'not'))}>
                          Not a shot
                        </button>
                        {h.kind === 'shot' ? (
                          <button type="button" className="link-btn small" onClick={() => setSaid(t.tell(h.n, 'mine'))}>
                            My gun
                          </button>
                        ) : null}
                        {(['near', 'mid', 'far'] as const)
                          .filter((n) => n !== h.near)
                          .map((n) => (
                            <button key={n} type="button" className="link-btn small" onClick={() => setSaid(t.tell(h.n, n))}>
                              Was {n}
                            </button>
                          ))}
                        <form
                          className="tr-dist"
                          onSubmit={(e) => {
                            e.preventDefault()
                            const m = metresSaid(dist[h.n] ?? '')
                            setSaid(m === null ? 'Give a distance between 5 and 3000 metres.' : t.tellDistance(h.n, m))
                            if (m !== null) setDist({ ...dist, [h.n]: '' })
                          }}
                        >
                          <input value={dist[h.n] ?? ''} onChange={(e) => setDist({ ...dist, [h.n]: e.target.value })} placeholder="m" inputMode="numeric" maxLength={5} aria-label="How far away that shot was, in metres" />
                          <button type="submit" className="link-btn small" disabled={!(dist[h.n] ?? '').trim()} title="You know how far that shot was (a squadmate fired it, or you measured it on the map): keep it as a reference.">
                            It was this far
                          </button>
                        </form>
                      </span>
                    ) : null}
                  </li>
                ))}
              </ul>
              {!state.heard.length ? <p className="small muted">{state.listening ? 'Listening… shots and explosions show here as they happen.' : 'Press Listen, then play.'}</p> : null}
            </>
          )}
        </div>
        <div className="tr-card">
          <h3>Reference shots</h3>
          <p className="small">
            Show it how far shots are. Have a squadmate fire from a distance you know, then type the metres next to that shot above (or say "that shot was 300 metres"). With references, near means {BAND_WORDS.near.toLowerCase()}, mid {BAND_WORDS.mid.toLowerCase()} and far {BAND_WORDS.far.toLowerCase()}. It still says only near, mid or far: no metres to a shooter, and no direction.
          </p>
          <Measure state={state} session={session} map={session.hungerMap()} use={(m) => {
            const n = t.latestShot(Date.now(), 5 * 60_000)
            setSaid(n === null ? 'It has not heard a shot in the last five minutes. Have the shot fired while it listens, then measure.' : t.tellDistance(n, m))
          }} />
          {refs.length ? <p className={`small${note.odd !== null ? ' tr-warn' : ' muted'}`}>{note.text}</p> : null}
          {refs.length ? (
            <ul className="tr-notes small" aria-label="Reference shots">
              {refs.map((r, i) => (
                <li key={`${i}-${r.m}-${r.level}`} className={note.odd === i ? 'tr-odd' : undefined}>
                  {r.m} m <span className="muted">{Math.round(r.level)} dB{r.dull ? ', dull' : ''}</span>
                  <button type="button" className="link-btn small" onClick={() => t.dropRef(i)}>
                    Remove
                  </button>
                </li>
              ))}
            </ul>
          ) : (
            <p className="small muted">None yet. Two or three at different distances (say 50 m, 150 m and 400 m) work best. A louder gun reads as nearer than a quiet one at the same distance.</p>
          )}
        </div>
        <div className="tr-card">
          <h3>Sound trainer</h3>
          <p className="small">Save short clips of sounds you want to learn to tell apart, then quiz yourself. A clip is the last four seconds, kept on this PC at telephone quality.</p>
          <p className="small tr-warn">A clip keeps whatever was playing, voice chat included. Save only what you are happy to keep; delete any clip below.</p>
          <div className="btn-row">
            <select value={label} onChange={(e) => setLabel(e.target.value)} aria-label="What the clip is">
              {CLIP_LABELS.map((l) => (
                <option key={l}>{l}</option>
              ))}
            </select>
            <input className="tr-m" value={clipM} onChange={(e) => setClipM(e.target.value)} placeholder="How far (m), if known" inputMode="numeric" maxLength={5} aria-label="How far away it was, in metres (optional)" />
            <button type="button" className="btn sm" disabled={!state.listening || state.sounds.clips.length >= MAX_CLIPS} onClick={() => {
                const m = clipM.trim() ? metresSaid(clipM) : undefined
                if (m === null) return setSaid('Give a distance between 5 and 3000 metres, or leave it empty.')
                setSaid(t.saveClip(label, m))
                setClipM('')
              }}
            >
              Save the last 4 s
            </button>
            <button type="button" className="btn sm primary" disabled={kinds < 2} onClick={() => ask()} title={kinds < 2 ? 'Needs clips of at least two different kinds.' : undefined}>
              Quiz me
            </button>
            <button type="button" className="btn sm" disabled={withM < 2} onClick={() => askFar()} title="Hear a clip you saved with a distance and say how far it was. Needs two clips saved with a distance.">
              Distance quiz
            </button>
            {score.asked ? (
              <span className="small muted">
                {score.right} of {score.asked} right
              </span>
            ) : null}
          </div>
          {quiz ? (
            <div className="tr-quiz" aria-label="Sound quiz">
              <p className="small">
                {quiz.far ? 'How far was that?' : 'What was that?'}{' '}
                <button type="button" className="link-btn small" onClick={() => t.playClip(quiz.id)}>
                  Play again
                </button>
              </p>
              <div className="chips">
                {quiz.choices.map((c) => (
                  <button
                    key={c}
                    type="button"
                    className={`chip${quiz.picked ? (c === quiz.right ? ' tr-right' : c === quiz.picked ? ' tr-wrong' : '') : ''}`}
                    disabled={!!quiz.picked}
                    onClick={() => (setQuiz({ ...quiz, picked: c }), setScore({ right: score.right + (c === quiz.right ? 1 : 0), asked: score.asked + 1 }))}
                  >
                    {c}
                  </button>
                ))}
              </div>
              {quiz.picked ? (
                <p className="small">
                  {quiz.picked === quiz.right ? 'Right.' : `It was: ${quiz.right}.`}
                  {quiz.far && quiz.m !== undefined ? ` You saved it at ${quiz.m} m.` : ''}{' '}
                  <button type="button" className="link-btn small" onClick={() => (quiz.far ? askFar(quiz.id) : ask(quiz.id))}>
                    Next
                  </button>
                </p>
              ) : null}
            </div>
          ) : null}
          <ul className="tr-notes small" aria-label="Saved clips">
            {state.sounds.clips.map((c) => (
              <li key={c.id}>
                {c.label}
                {c.m !== undefined ? ` · ${c.m} m` : ''} <span className="muted">{new Date(c.at).toLocaleDateString()}</span>
                <button type="button" className="link-btn small" onClick={() => t.playClip(c.id)}>
                  Play
                </button>
                <button type="button" className="link-btn small" onClick={() => t.removeClip(c.id)}>
                  Delete
                </button>
              </li>
            ))}
          </ul>
          <Sure className="link-btn small" onYes={() => (t.forgetSounds(), setQuiz(null), setSaid('Forgot everything taught about sound.'))}>
            Forget all taught sounds, tuning and clips
          </Sure>
        </div>
      </div>
    </div>
  )
}
