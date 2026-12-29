// HUNGER: reads the Chateau stash by itself while it is open on the shared screen: finds the grid, waits until it
// stands still, then names each slot and its stack count, a few slots per frame so nothing stalls. Later only slots
// that changed are read again. All on this PC, no AI, nothing kept but the item names and numbers.
//
// What it is not sure of it does not claim: an item with any doubtful slot is left out, and when something covers a
// slot (a tooltip, the cursor) `covered` says so, so that no count is lowered on that look.

import type { Frame } from '../types.ts'
import { cellMark, itemIn, readCell, type CellRead, type Grid, type IconPrint } from './iconMatch.ts'
import { readCount } from './stackCount.ts'
import { findGrid } from './stashGrid.ts'

export interface StashSeen {
  /** Goes up by one each time a new reading is ready. */
  readonly n: number
  /** Items every slot of which was clear, with their stacks added up. */
  readonly items: readonly { readonly item: string; readonly count: number }[]
  /** Slots holding something. */
  readonly filled: number
  /** Slots it could not name or count for certain. */
  readonly unsure: number
  /** Slots something seemed to be over. */
  readonly covered: number
}

/** The stash fills the left half of the screen, ten slots across. */
const MIN_COLS = 8
const MIN_ROWS = 3
const LEFT = 0.3
/** Between looks: for the stash to open, and while it is open. */
const LOOK_MS = 1_900
const OPEN_MS = 900
const PER_FRAME = 8
const SAME = 4

interface Slot {
  readonly mark: Float32Array
  readonly cell: CellRead
  readonly count: number
  readonly sure: boolean
}

export class StashEye {
  private prints: readonly IconPrint[] = []
  private on = false
  private lastLook = -Infinity
  private grid: Grid | null = null
  private marks: Float32Array[] = []
  private slots: (Slot | null)[] = []
  private job: { frame: Frame; grid: Grid; marks: Float32Array[]; todo: number[] } | null = null
  private seen: StashSeen | null = null
  private n = 0

  /** Reading on or off (off during an expedition), and the item pictures to compare with when they changed. */
  configure(on: boolean, prints?: readonly IconPrint[] | null): void {
    if (prints) {
      this.prints = prints
      this.close()
    }
    if (on !== this.on) this.close()
    this.on = on
  }

  private close(): void {
    this.grid = null
    this.marks = []
    this.slots = []
    this.job = null
    this.seen = null
  }

  /** What the open stash holds, or null when it is not open (or not read yet). */
  status(): StashSeen | null {
    return this.seen
  }

  /** One frame. True when there is something new in `status()`. */
  read(frame: Frame): boolean {
    if (!this.on || !this.prints.length) return false
    if (this.job) return this.work()
    if (frame.timestamp - this.lastLook < (this.grid ? OPEN_MS : LOOK_MS)) return false
    this.lastLook = frame.timestamp
    const found = findGrid(frame, { minCols: MIN_COLS, minRows: MIN_ROWS })
    if (!found || found.x > frame.width * LEFT) {
      const had = this.seen !== null
      this.close()
      return had
    }
    const same = this.grid !== null && sameGrid(this.grid, found)
    const grid = same ? this.grid! : found
    const marks = Array.from({ length: grid.rows * grid.cols }, (_, i) => cellMark(frame, grid, Math.floor(i / grid.cols), i % grid.cols))
    if (!same) {
      this.close()
      this.grid = grid
      this.marks = marks
      return false
    }
    // Slots that look the same as a moment ago, but not as when they were last read.
    const still = marks.map((m, i) => away(m, this.marks[i]) < SAME)
    this.marks = marks
    const todo = marks.flatMap((m, i) => (still[i] && (!this.slots[i] || away(m, this.slots[i]!.mark) >= SAME) ? [i] : []))
    // Mostly moving (opening, scrolling): wait for it to settle.
    if (!todo.length || still.filter(Boolean).length < still.length * 0.6) return false
    this.job = { frame, grid, marks, todo }
    return this.work()
  }

  private work(): boolean {
    const job = this.job!
    for (const i of job.todo.splice(0, PER_FRAME)) {
      const [row, col] = [Math.floor(i / job.grid.cols), i % job.grid.cols]
      const cell = readCell(job.frame, job.grid, row, col, this.prints)
      const count = cell.empty ? { count: 0, sure: true } : readCount(job.frame, job.grid, row, col)
      this.slots[i] = { mark: job.marks[i], cell, count: count.count, sure: count.sure }
    }
    if (job.todo.length) return false
    this.job = null
    this.seen = this.sum()
    return true
  }

  private sum(): StashSeen {
    const totals = new Map<string, number>()
    const doubtful = new Set<string>()
    let filled = 0
    let unsure = 0
    let covered = 0
    for (const s of this.slots) {
      if (!s) continue
      if (s.cell.covered) covered++
      if (s.cell.empty) continue
      filled++
      const item = itemIn(s.cell)
      if (item && s.sure) {
        totals.set(item, (totals.get(item) ?? 0) + s.count)
        continue
      }
      unsure++
      if (item) doubtful.add(item)
      else {
        for (const b of s.cell.best) for (const i of b.items) doubtful.add(i)
        // Nothing like any picture: it could be anything, so it counts as covered too.
        if ((s.cell.best[0]?.score ?? 0) < 0.5) covered++
      }
    }
    const items = [...totals].filter(([i]) => !doubtful.has(i)).map(([item, count]) => ({ item, count }))
    items.sort((a, b) => a.item.localeCompare(b.item))
    return { n: ++this.n, items, filled, unsure, covered }
  }
}

function sameGrid(a: Grid, b: Grid): boolean {
  const near = (p: number, q: number, by: number) => Math.abs(p - q) <= by
  return a.cols === b.cols && a.rows === b.rows && near(a.x, b.x, 3) && near(a.y, b.y, 3) && near(a.w, b.w, 6) && near(a.h, b.h, 6)
}

/** The mean difference between two slots' looks (0..255). */
function away(a: Float32Array, b: Float32Array | undefined): number {
  if (!b || a.length !== b.length) return 255
  let s = 0
  for (let i = 0; i < a.length; i++) s += Math.abs(a[i] - b[i])
  return s / a.length
}

/**
 * The counts to take from a look, given what the stash is known to hold: the items seen, but with something over a
 * slot nothing is lowered (the missing stack may be the one that is covered).
 */
export function takeFrom(seen: StashSeen, have: Readonly<Record<string, number>>): { item: string; count: number }[] {
  return seen.items.filter((i) => !seen.covered || i.count > (have[i.item] ?? 0))
}
