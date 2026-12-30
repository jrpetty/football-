// HUNGER item pictures in the window: loaded once from this PC (downloaded on the player's click), each made a
// blob URL and found by the item's name as the app spells it. Shared by every item list and by the stash scan.

import { useSyncExternalStore } from 'react'
import type { SightlineBridge } from '../../shared/bridge.ts'
import { itemNamed } from '../core/hunger/quests.ts'

export interface PictureState {
  readonly status: 'none' | 'loading' | 'ready' | 'fetching' | 'error'
  /** How many items have a picture. */
  readonly items: number
  readonly madeAt: string | null
  readonly error: string | null
  /** Bumped when the pictures change, so lists redraw. */
  readonly version: number
}

/** One picture for the scan: the item it shows (every item that uses it) and its URL. */
export interface PictureRef {
  readonly file: string
  readonly url: string
  readonly items: readonly string[]
}

class Pictures {
  private bridge: SightlineBridge | null = null
  private urls = new Map<string, string>()
  private refs: PictureRef[] = []
  private state: PictureState = { status: 'none', items: 0, madeAt: null, error: null, version: 0 }
  private readonly listeners = new Set<() => void>()

  init(bridge: SightlineBridge): void {
    if (this.bridge) return
    this.bridge = bridge
    void this.load()
  }

  get = () => this.state
  subscribe = (f: () => void) => {
    this.listeners.add(f)
    return () => this.listeners.delete(f)
  }

  private set(patch: Partial<PictureState>): void {
    this.state = { ...this.state, ...patch }
    for (const f of this.listeners) f()
  }

  /** The picture of an item (any spelling the app knows), or null. */
  url(name: string): string | null {
    const key = (itemNamed(name) ?? name).toLowerCase()
    return this.urls.get(key) ?? this.urls.get(name.toLowerCase()) ?? null
  }

  /** Every distinct picture, with the items that use it (for matching a screen against). */
  pictures(): readonly PictureRef[] {
    return this.refs
  }

  async load(): Promise<void> {
    if (!this.bridge) return
    this.set({ status: 'loading', error: null })
    const got = await this.bridge.loadItemPictures().catch(() => null)
    for (const u of new Set(this.urls.values())) URL.revokeObjectURL(u)
    this.urls = new Map()
    this.refs = []
    if (!got) {
      this.set({ status: 'none', items: 0, madeAt: null, version: this.state.version + 1 })
      return
    }
    const byFile = new Map<string, string>()
    for (const [file, bytes] of Object.entries(got.files)) byFile.set(file, URL.createObjectURL(new Blob([bytes as Uint8Array<ArrayBuffer>], { type: 'image/png' })))
    const users = new Map<string, string[]>()
    for (const e of got.index.items) {
      const url = byFile.get(e.file)
      if (!url) continue
      const name = itemNamed(e.name) ?? e.name
      if (!this.urls.has(name.toLowerCase())) this.urls.set(name.toLowerCase(), url)
      this.urls.set(e.name.toLowerCase(), this.urls.get(e.name.toLowerCase()) ?? url)
      users.set(e.file, [...(users.get(e.file) ?? []), name])
    }
    this.refs = [...users].map(([file, items]) => ({ file, url: byFile.get(file)!, items: [...new Set(items)] }))
    this.set({ status: 'ready', items: got.index.items.length, madeAt: got.index.madeAt, version: this.state.version + 1 })
  }

  async download(): Promise<void> {
    if (!this.bridge || this.state.status === 'fetching') return
    this.set({ status: 'fetching', error: null })
    const r = await this.bridge.fetchItemPictures().catch((e: unknown) => ({ ok: false as const, error: e instanceof Error ? e.message : String(e) }))
    if (!r.ok) {
      this.set({ status: this.urls.size ? 'ready' : 'error', error: r.error })
      return
    }
    await this.load()
  }

  async remove(): Promise<void> {
    if (!this.bridge) return
    await this.bridge.deleteItemPictures()
    await this.load()
  }
}

export const itemPictures = new Pictures()

export function usePictures(): PictureState {
  return useSyncExternalStore(itemPictures.subscribe, itemPictures.get)
}
