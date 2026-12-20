// HUNGER: Scan my stash on this PC. On a still of the shared screen (or a screenshot the player picks), the
// player drags a box over the stash's item grid and says how many columns and rows it has; each cell is compared
// with every item picture on this PC (src/core/hunger/iconMatch.ts). Sure cells are taken; unsure ones show the
// closest pictures to pick from. Counts come from the latest screen reading when it named the item, else one per
// stack, and can be changed. Several pages can be scanned before saving. The picture is never kept.

import { useEffect, useMemo, useRef, useState, type PointerEvent } from 'react'
import { iconPrint, readCell, stacksOf, sure, type CellRead, type Grid, type IconPrint } from '../../core/hunger/iconMatch.ts'
import { stashFromSeen } from '../../core/hunger/inventory.ts'
import { itemPictures, usePictures } from '../itemPictures.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { Modal } from './common.tsx'
import { ItemIcon, ItemPicturesPanel } from './ItemIcon.tsx'

const GRID_KEY = 'sightline.hunger.stashGrid'

interface SavedGrid {
  /** Fractions of the picture. */
  readonly x: number
  readonly y: number
  readonly w: number
  readonly h: number
  readonly cols: number
  readonly rows: number
}

function loadGrid(): SavedGrid | null {
  try {
    const v = JSON.parse(localStorage.getItem(GRID_KEY) ?? 'null') as SavedGrid | null
    return v && [v.x, v.y, v.w, v.h].every((n) => typeof n === 'number' && n >= 0 && n <= 1) && v.cols >= 1 && v.rows >= 1 ? v : null
  } catch {
    return null
  }
}

function saveGrid(g: SavedGrid): void {
  try {
    localStorage.setItem(GRID_KEY, JSON.stringify(g))
  } catch {
    /* kept for this time only */
  }
}

/** The item pictures as prints, made once per set of pictures. */
let printCache: { version: number; prints: IconPrint[] } | null = null
async function printsFor(version: number): Promise<IconPrint[]> {
  if (printCache?.version === version) return printCache.prints
  const c = document.createElement('canvas')
  c.width = 64
  c.height = 64
  const ctx = c.getContext('2d', { willReadFrequently: true })!
  const prints: IconPrint[] = []
  for (const ref of itemPictures.pictures()) {
    try {
      const img = new Image()
      img.src = ref.url
      await img.decode()
      ctx.clearRect(0, 0, 64, 64)
      ctx.drawImage(img, 0, 0, 64, 64)
      prints.push(iconPrint(ctx.getImageData(0, 0, 64, 64), ref.items))
    } catch {
      /* a picture that will not draw is left out */
    }
  }
  printCache = { version, prints }
  return prints
}

interface Pick {
  /** The item chosen for the cell (null: none of these / skip). */
  readonly item: string | null
}

export function StashScan({ session, state, onClose }: { session: CoachSession; state: SessionState; onClose: () => void }) {
  const pics = usePictures()
  const canvas = useRef<HTMLCanvasElement>(null)
  const pixels = useRef<ImageData | null>(null)
  const [shot, setShot] = useState<'loading' | 'ready' | 'none'>('loading')
  const [dims, setDims] = useState({ w: 960, h: 540 })
  const [grid, setGrid] = useState<SavedGrid>(() => loadGrid() ?? { x: 0.3, y: 0.25, w: 0.4, h: 0.5, cols: 10, rows: 8 })
  const drag = useRef<{ x: number; y: number } | null>(null)
  const [cells, setCells] = useState<CellRead[] | null>(null)
  const [progress, setProgress] = useState<number | null>(null)
  const [picks, setPicks] = useState<Record<string, Pick>>({})
  /** Pages scanned and kept so far: item → count. */
  const [pages, setPages] = useState<{ item: string; count: number }[][]>([])
  const [counts, setCounts] = useState<Record<string, string>>({})
  const [saved, setSaved] = useState<string | null>(null)

  const show = (bitmap: ImageBitmap | null) => {
    const c = canvas.current
    if (!bitmap || !c) {
      bitmap?.close()
      setShot((s) => (s === 'ready' ? s : 'none'))
      return
    }
    // Sharp enough to tell items apart; the stash grid is a large part of the screen.
    const scale = Math.min(1, 1600 / bitmap.width)
    c.width = Math.round(bitmap.width * scale)
    c.height = Math.round(bitmap.height * scale)
    const ctx = c.getContext('2d', { willReadFrequently: true })!
    ctx.drawImage(bitmap, 0, 0, c.width, c.height)
    bitmap.close()
    pixels.current = ctx.getImageData(0, 0, c.width, c.height)
    setDims({ w: c.width, h: c.height })
    setShot('ready')
    setCells(null)
  }

  useEffect(() => {
    let cancelled = false
    void session.still().then((b) => (cancelled ? b?.close() : show(b)))
    return () => {
      cancelled = true
      pixels.current = null
      const c = canvas.current
      if (c) c.width = 0
    }
  }, [session])

  const retake = () => void session.still().then(show)
  const pickFile = async (file: File | undefined) => {
    if (!file) return
    try {
      show(await createImageBitmap(file))
    } catch {
      setShot('none')
    }
  }

  const at = (e: PointerEvent) => {
    const r = (e.currentTarget as HTMLElement).getBoundingClientRect()
    return { x: Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (e.clientY - r.top) / r.height)) }
  }
  const setG = (g: SavedGrid) => {
    setGrid(g)
    saveGrid(g)
    setCells(null)
  }

  const scan = async () => {
    const img = pixels.current
    if (!img) return
    setProgress(0)
    setCells(null)
    setPicks({})
    const prints = await printsFor(pics.version)
    const g: Grid = { x: grid.x * img.width, y: grid.y * img.height, w: grid.w * img.width, h: grid.h * img.height, cols: grid.cols, rows: grid.rows }
    const out: CellRead[] = []
    for (let row = 0; row < g.rows; row++) {
      for (let col = 0; col < g.cols; col++) out.push(readCell(img, g, row, col, prints))
      setProgress((row + 1) / g.rows)
      // Let the window draw between rows.
      await new Promise((r) => setTimeout(r, 0))
    }
    setCells(out)
    setProgress(null)
  }

  const key = (c: CellRead) => `${c.row}:${c.col}`
  const itemOf = (c: CellRead): string | null => {
    const p = picks[key(c)]
    if (p) return p.item
    return !c.empty && sure(c) ? c.best[0].items[0] : null
  }
  const unsure = (cells ?? []).filter((c) => !c.empty && !sure(c) && !picks[key(c)])

  // This page's items, with counts: from the latest screen reading of the stash when it named the item, else one per stack.
  const read = state.itemsRead?.view === 'stash' ? new Map(state.itemsRead.items.map((i) => [i.item, i.count])) : new Map<string, number>()
  const page = useMemo(() => stacksOf((cells ?? []).map((c) => ({ item: itemOf(c), count: 1 }))), [cells, picks])
  const all = useMemo(() => {
    const m = new Map<string, number>()
    for (const p of [...pages, page]) for (const s of p) m.set(s.item, (m.get(s.item) ?? 0) + s.count)
    return [...m].map(([item, stacks]) => ({ item, stacks, count: Number(counts[item] ?? read.get(item) ?? stacks) || stacks })).sort((a, b) => a.item.localeCompare(b.item))
  }, [pages, page, counts, state.itemsRead])

  const save = () => {
    const items = all.map((a) => ({ item: a.item, count: Math.max(1, Math.round(a.count)) }))
    if (!items.length) return
    session.setStash(stashFromSeen(session.getState().stash, items))
    setSaved(`Saved ${items.length} ${items.length === 1 ? 'item' : 'items'} to your stash.`)
  }

  const cw = 100 / grid.cols
  const ch = 100 / grid.rows

  return (
    <Modal title="Scan my stash" onClose={onClose}>
      <div className="scan">
        <div className="scan-head">
          <div>
            <span className="eyebrow">On this PC · nothing sent anywhere</span>
            <h2>Scan my stash</h2>
          </div>
          <button type="button" className="btn ghost" onClick={onClose} aria-label="Close">
            ✕
          </button>
        </div>
        {pics.status !== 'ready' ? (
          <div className="scan-step">
            <p>Scanning compares each slot of your stash with the picture of every item, so it needs the item pictures first.</p>
            <ItemPicturesPanel />
          </div>
        ) : (
          <>
            <ol className="scan-steps small">
              <li>Open your stash in the Chateau with the game on the shared screen, then press <b>Take a new picture</b> (or pick a screenshot).</li>
              <li>Drag a box from the top-left slot’s corner to the bottom-right slot’s corner, and set the columns and rows.</li>
              <li>Press <b>Read the slots</b>. Check the ones it is unsure of, then <b>Save to my stash</b>. Scroll to the next page and do it again to add more.</li>
            </ol>
            <div className="btn-row scan-tools">
              <button type="button" className="btn sm" onClick={retake}>
                Take a new picture
              </button>
              <label className="btn sm ghost">
                Pick a screenshot…
                <input type="file" accept="image/*" hidden onChange={(e) => void pickFile(e.target.files?.[0])} />
              </label>
              <label className="small scan-num">
                Columns
                <input type="number" min={1} max={30} value={grid.cols} onChange={(e) => setG({ ...grid, cols: Math.max(1, Math.min(30, Number(e.target.value) || 1)) })} aria-label="Columns" />
              </label>
              <label className="small scan-num">
                Rows
                <input type="number" min={1} max={30} value={grid.rows} onChange={(e) => setG({ ...grid, rows: Math.max(1, Math.min(30, Number(e.target.value) || 1)) })} aria-label="Rows" />
              </label>
              <button type="button" className="btn sm primary" disabled={shot !== 'ready' || progress !== null} onClick={() => void scan()}>
                {progress !== null ? `Reading… ${Math.round(progress * 100)}%` : 'Read the slots'}
              </button>
            </div>
            {shot === 'none' ? <p className="small muted">No picture of your screen: share the screen the game is on, or pick a screenshot of your stash.</p> : null}
            <div
              className="scan-shot"
              style={{ aspectRatio: `${dims.w} / ${dims.h}`, display: shot === 'ready' ? undefined : 'none' }}
              onPointerDown={(e) => {
                ;(e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId)
                drag.current = at(e)
              }}
              onPointerMove={(e) => {
                if (!drag.current) return
                const p = at(e)
                const d = drag.current
                setGrid((g) => ({ ...g, x: Math.min(d.x, p.x), y: Math.min(d.y, p.y), w: Math.max(0.01, Math.abs(p.x - d.x)), h: Math.max(0.01, Math.abs(p.y - d.y)) }))
              }}
              onPointerUp={() => {
                if (!drag.current) return
                drag.current = null
                setG(grid)
              }}
            >
              <canvas ref={canvas} aria-label="Your screen (kept in this window only)" />
              <div className="scan-grid" style={{ left: `${grid.x * 100}%`, top: `${grid.y * 100}%`, width: `${grid.w * 100}%`, height: `${grid.h * 100}%` }}>
                {Array.from({ length: grid.rows * grid.cols }, (_, i) => {
                  const row = Math.floor(i / grid.cols)
                  const col = i % grid.cols
                  const c = cells?.find((x) => x.row === row && x.col === col)
                  const item = c ? itemOf(c) : null
                  const state = !c ? '' : c.empty ? ' empty' : item ? (picks[`${row}:${col}`] ? ' picked' : ' sure') : ' unsure'
                  return <span key={i} className={`scan-cell${state}`} style={{ left: `${col * cw}%`, top: `${row * ch}%`, width: `${cw}%`, height: `${ch}%` }} title={item ?? undefined} />
                })}
              </div>
            </div>
            {cells ? (
              <div className="scan-results">
                <ScanVerdict cells={cells} />
                {unsure.length ? (
                  <div className="scan-unsure">
                    <h3>Not sure about {unsure.length} {unsure.length === 1 ? 'slot' : 'slots'}</h3>
                    <ul>
                      {unsure.slice(0, 24).map((c) => (
                        <li key={key(c)}>
                          <span className="small muted">
                            Row {c.row + 1}, column {c.col + 1}
                          </span>
                          <span className="scan-choices">
                            {c.best.map((b) => (
                              <button key={b.items[0]} type="button" className="scan-choice" onClick={() => setPicks((p) => ({ ...p, [key(c)]: { item: b.items[0] } }))} title={`${Math.round(b.score * 100)}% alike`}>
                                <ItemIcon name={b.items[0]} size={34} />
                                <span className="small">{b.items[0]}</span>
                              </button>
                            ))}
                            <button type="button" className="btn sm ghost" onClick={() => setPicks((p) => ({ ...p, [key(c)]: { item: null } }))}>
                              None of these
                            </button>
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>
                ) : null}
                <div className="scan-found">
                  <h3>
                    Found {all.length} {all.length === 1 ? 'item' : 'items'}
                    {pages.length ? <span className="muted small"> · {pages.length + 1} pages</span> : null}
                  </h3>
                  <ul className="scan-items">
                    {all.map((a) => (
                      <li key={a.item}>
                        <ItemIcon name={a.item} size={36} count={a.count} />
                        <span className="scan-item-name">{a.item}</span>
                        <span className="muted small">
                          {a.stacks} {a.stacks === 1 ? 'slot' : 'slots'}
                          {read.has(a.item) ? ' · count read from screen' : ''}
                        </span>
                        <input type="number" min={1} className="scan-count" aria-label={`How many ${a.item}`} value={counts[a.item] ?? String(a.count)} onChange={(e) => setCounts((c) => ({ ...c, [a.item]: e.target.value }))} />
                      </li>
                    ))}
                  </ul>
                  <div className="btn-row">
                    <button type="button" className="btn primary" disabled={!all.length} onClick={save}>
                      Save to my stash
                    </button>
                    <button
                      type="button"
                      className="btn"
                      disabled={!page.length}
                      onClick={() => {
                        setPages((p) => [...p, page])
                        setCells(null)
                        setPicks({})
                      }}
                    >
                      Keep this page, scan the next
                    </button>
                  </div>
                  {saved ? <p className="small scan-saved">{saved}</p> : null}
                  <p className="muted small">The counts on the slots are read by the screen reading when it is on; check them here. Items you have but did not scan are left as they were.</p>
                </div>
              </div>
            ) : null}
          </>
        )}
      </div>
    </Modal>
  )
}

/** How well this page read: the share of filled slots it was sure of, and what to fix when it is low. */
function ScanVerdict({ cells }: { cells: readonly CellRead[] }) {
  const filled = cells.filter((c) => !c.empty)
  const sureN = filled.filter((c) => sure(c)).length
  const share = filled.length ? sureN / filled.length : 0
  const level = !filled.length ? 'missing' : share >= 0.85 ? 'good' : share >= 0.5 ? 'unsure' : 'missing'
  const text = !filled.length
    ? 'Every slot looks empty. Is the box over the item grid, with the stash open?'
    : share >= 0.85
      ? `Sure of ${sureN} of ${filled.length} filled slots (${Math.round(share * 100)}%).`
      : `Sure of only ${sureN} of ${filled.length} filled slots (${Math.round(share * 100)}%). Line the box up with the outer edges of the slots, and check the columns and rows match the game.`
  return (
    <p className={`rc-verdict rc-${level} scan-verdict`} role="status">
      <b>{level === 'good' ? 'Reads well.' : level === 'unsure' ? 'Reads partly.' : 'Reads poorly.'}</b> {text}
    </p>
  )
}
