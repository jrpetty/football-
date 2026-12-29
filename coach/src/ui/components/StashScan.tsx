// HUNGER: Scan my stash on this PC. On a still of the shared screen (or a screenshot the player picks), the stash's
// item grid is found (src/core/hunger/stashGrid.ts) and read at once: each slot is compared with every item picture
// on this PC (iconMatch.ts) and its stack count read (stackCount.ts). Sure slots are taken; unsure ones show the
// closest pictures to pick from. When the grid is not found the player drags a box over it. Counts can be changed,
// and several pages scanned before saving. The picture is never kept.

import { useEffect, useMemo, useRef, useState, type PointerEvent } from 'react'
import { itemIn, readCell, stacksOf, sure, type CellRead, type Grid } from '../../core/hunger/iconMatch.ts'
import { stashFromSeen } from '../../core/hunger/inventory.ts'
import { readCount } from '../../core/hunger/stackCount.ts'
import { findGrid } from '../../core/hunger/stashGrid.ts'
import { itemPictures, usePictures } from '../itemPictures.ts'
import { printsFor } from '../itemPrints.ts'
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

/** A slot as read, with its stack count (null: not sure of the number). */
interface Slot extends CellRead {
  readonly count: number | null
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
  /** Whether the grid on this picture was found by itself. */
  const [found, setFound] = useState<boolean | null>(null)
  const drag = useRef<{ x: number; y: number } | null>(null)
  const [cells, setCells] = useState<Slot[] | null>(null)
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
    const scale = Math.min(1, 1920 / bitmap.width)
    c.width = Math.round(bitmap.width * scale)
    c.height = Math.round(bitmap.height * scale)
    const ctx = c.getContext('2d', { willReadFrequently: true })!
    ctx.drawImage(bitmap, 0, 0, c.width, c.height)
    bitmap.close()
    pixels.current = ctx.getImageData(0, 0, c.width, c.height)
    setDims({ w: c.width, h: c.height })
    setShot('ready')
    setCells(null)
    setPicks({})
    const g = findGrid(pixels.current)
    setFound(g !== null)
    if (!g) return
    const next: SavedGrid = { x: g.x / c.width, y: g.y / c.height, w: g.w / c.width, h: g.h / c.height, cols: g.cols, rows: g.rows }
    setGrid(next)
    saveGrid(next)
    void scan(next)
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
    setFound(null)
    setCells(null)
  }

  const scan = async (grid: SavedGrid) => {
    const img = pixels.current
    if (!img) return
    setProgress(0)
    setCells(null)
    setPicks({})
    const prints = await printsFor(itemPictures.get().version)
    const g: Grid = { x: grid.x * img.width, y: grid.y * img.height, w: grid.w * img.width, h: grid.h * img.height, cols: grid.cols, rows: grid.rows }
    const out: Slot[] = []
    for (let row = 0; row < g.rows; row++) {
      for (let col = 0; col < g.cols; col++) {
        const c = readCell(img, g, row, col, prints)
        const n = c.empty ? null : readCount(img, g, row, col)
        out.push({ ...c, count: n?.sure ? n.count : null })
      }
      setProgress((row + 1) / g.rows)
      // Let the window draw between rows.
      await new Promise((r) => setTimeout(r, 0))
      // Another picture was taken meanwhile: this reading is of the old one.
      if (pixels.current !== img) return
    }
    setCells(out)
    setProgress(null)
  }

  const key = (c: CellRead) => `${c.row}:${c.col}`
  const itemOf = (c: CellRead): string | null => {
    const p = picks[key(c)]
    if (p) return p.item
    return itemIn(c)
  }
  const unsure = (cells ?? []).filter((c) => !c.empty && !itemIn(c) && !picks[key(c)])

  // This page's items, with the counts read off their slots; for an item with an unread count, the latest screen reading's.
  const read = state.itemsRead?.view === 'stash' ? new Map(state.itemsRead.items.map((i) => [i.item, i.count])) : new Map<string, number>()
  const page = useMemo(() => stacksOf((cells ?? []).map((c) => ({ item: itemOf(c), count: c.count ?? 1 }))), [cells, picks])
  const guessed = useMemo(() => new Set((cells ?? []).flatMap((c) => (!c.empty && c.count === null ? [itemOf(c) ?? ''] : []))), [cells, picks])
  const all = useMemo(() => {
    const m = new Map<string, number>()
    for (const p of [...pages, page]) for (const s of p) m.set(s.item, (m.get(s.item) ?? 0) + s.count)
    return [...m].map(([item, n]) => ({ item, count: Number(counts[item] ?? (guessed.has(item) ? read.get(item) : undefined) ?? n) || n })).sort((a, b) => a.item.localeCompare(b.item))
  }, [pages, page, counts, guessed, state.itemsRead])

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
              <li>It finds the slots and reads the items and counts. If the box is not on the slots, drag it from the first slot’s corner to the last one’s, set the columns and rows, and press <b>Read the slots</b>.</li>
              <li>Check the ones it is unsure of, then <b>Save to my stash</b>. Scroll to the next page and do it again to add more.</li>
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
              <button type="button" className="btn sm primary" disabled={shot !== 'ready' || progress !== null} onClick={() => void scan(grid)}>
                {progress !== null ? `Reading… ${Math.round(progress * 100)}%` : 'Read the slots'}
              </button>
            </div>
            {shot === 'ready' && found !== null ? (
              <p className="small scan-grid-note" role="status">
                {found ? `Found your stash: ${grid.cols} columns, ${grid.rows} rows.` : 'No stash grid found on this picture. Drag a box over the slots.'}
              </p>
            ) : null}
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
                            {sure(c) ? (
                              // Plainly this picture, which several items share (keys, recipes, samples).
                              <label className="small scan-which">
                                <ItemIcon name={c.best[0].items[0]} size={34} />
                                <select aria-label={`Which item is in row ${c.row + 1}, column ${c.col + 1}`} value="" onChange={(e) => setPicks((p) => ({ ...p, [key(c)]: { item: e.target.value } }))}>
                                  <option value="" disabled>
                                    Which one is it?
                                  </option>
                                  {[...new Set(c.best[0].items)].sort().map((i) => (
                                    <option key={i}>{i}</option>
                                  ))}
                                </select>
                              </label>
                            ) : null}
                            {(sure(c) ? [] : c.best).map((b) => (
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
                          {guessed.has(a.item) && counts[a.item] === undefined ? 'check the count' : ''}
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
                  <p className="muted small">Items you have but did not scan are left as they were.</p>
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
  const sureN = filled.filter(sure).length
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
