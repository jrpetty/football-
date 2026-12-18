// An item's picture (downloaded to this PC from Hunger Codex), or, without one, a tile in the item's rarity
// colour with its initials. Used wherever HUNGER items are listed.

import { catalogueItem } from '../../core/hunger/catalogue.ts'
import { itemPictures, usePictures } from '../itemPictures.ts'

const RARITY: Record<string, string> = { common: 'common', uncommon: 'uncommon', rare: 'rare', epic: 'epic', legendary: 'legendary', unique: 'legendary', mythic: 'legendary' }

export function rarityClass(name: string): string {
  const r = catalogueItem(name)?.rarity?.toLowerCase() ?? ''
  return RARITY[r] ?? 'common'
}

export function ItemIcon({ name, size = 28, count }: { name: string; size?: number; count?: number }) {
  usePictures()
  const url = itemPictures.url(name)
  const initials = name
    .replace(/[^A-Za-z0-9 ]/g, '')
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0]!.toUpperCase())
    .join('')
  return (
    <span className={`item-icon rarity-${rarityClass(name)}${url ? '' : ' no-pic'}`} style={{ width: size, height: size }} title={name}>
      {url ? <img src={url} alt="" draggable={false} /> : <span className="item-icon-initials" data-initials={initials} aria-hidden="true" style={{ fontSize: Math.max(9, size * 0.36) }} />}
      {count !== undefined && count > 1 ? <span className="item-icon-count" data-count={count > 999 ? '999+' : String(count)} aria-hidden="true" /> : null}
    </span>
  )
}

/** Download, refresh or delete the item pictures; with the credit to the site they come from. */
export function ItemPicturesPanel({ compact = false }: { compact?: boolean }) {
  const p = usePictures()
  const busy = p.status === 'fetching'
  return (
    <div className={`item-pics${compact ? ' compact' : ''}`}>
      <div className="item-pics-row">
        <span className="item-pics-strip" aria-hidden="true">
          {['Flour', 'Grey Ham', 'Bezoar', 'Brown Betty', 'Ambrosia'].map((n) => (
            <ItemIcon key={n} name={n} size={compact ? 22 : 28} />
          ))}
        </span>
        <span className="small">
          {p.status === 'ready' ? (
            <>
              <b>{p.items} item pictures</b> on this PC{p.madeAt ? ` (downloaded ${new Date(p.madeAt).toLocaleDateString()})` : ''}.
            </>
          ) : busy ? (
            <b>Downloading about 460 item pictures… a minute or two.</b>
          ) : (
            <>Item pictures make every list easier to read, and let Scan my stash recognise items on your screen on this PC.</>
          )}
        </span>
        <span className="btn-row">
          <button type="button" className="btn sm primary" disabled={busy} onClick={() => void itemPictures.download()}>
            {busy ? 'Downloading…' : p.status === 'ready' ? 'Update pictures' : 'Download item pictures'}
          </button>
          {p.status === 'ready' && !compact ? (
            <button type="button" className="btn sm ghost danger" onClick={() => void itemPictures.remove()}>
              Delete
            </button>
          ) : null}
        </span>
      </div>
      {p.error ? <p className="small error-text">{p.error}</p> : null}
      {!compact ? <p className="muted small">From Hunger Codex (hunger-codex.com), a fan wiki; the pictures are the game’s, © Good Fun Corporation. Kept on this PC only, never shared.</p> : null}
    </div>
  )
}
