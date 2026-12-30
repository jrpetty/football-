// A range finder on a player's own map picture: your spot and a target, the
// distance in metres (once the picture's scale is set), the compass direction,
// and whether a weapon reaches: rings at its full-damage range. The scale is
// the picture's full width in metres, set by the player once per map (two
// points and the distance between them, or the width if they know it).

/** A point on the picture, as fractions of its width and height. */
export interface PicPoint {
  readonly x: number
  readonly y: number
}

/** The picture's size in pixels (distances are measured in pixels, then scaled). */
export interface PicSize {
  readonly w: number
  readonly h: number
}

const COMPASS = ['north', 'north-east', 'east', 'south-east', 'south', 'south-west', 'west', 'north-west']

/** Distance between two points in picture pixels. */
export function pixels(a: PicPoint, b: PicPoint, size: PicSize): number {
  return Math.hypot((b.x - a.x) * size.w, (b.y - a.y) * size.h)
}

/** Metres between two points, given the picture's width in metres. */
export function metres(a: PicPoint, b: PicPoint, size: PicSize, widthM: number): number {
  return (pixels(a, b, size) * widthM) / size.w
}

/** The picture's width in metres from two points the player knows the distance between. */
export function widthFrom(a: PicPoint, b: PicPoint, size: PicSize, knownM: number): number | null {
  const px = pixels(a, b, size)
  if (px < 4 || !(knownM > 0)) return null
  return (knownM * size.w) / px
}

/** Pixels on the picture for a distance in metres (for drawing range rings). */
export const ringPixels = (m: number, size: PicSize, widthM: number) => (m * size.w) / widthM

/** Compass direction from a to b, with the top of the picture as north. */
export function direction(a: PicPoint, b: PicPoint, size: PicSize): string {
  const deg = (Math.atan2((b.x - a.x) * size.w, -(b.y - a.y) * size.h) * 180) / Math.PI
  return COMPASS[Math.round(((deg + 360) % 360) / 45) % 8]
}

/** "about 74 m", "about 1.2 km". */
export function metresText(m: number): string {
  if (m < 1000) return `about ${m < 20 ? Math.round(m) : Math.round(m / 5) * 5} m`
  return `about ${(m / 1000).toFixed(1)} km`
}

/** A round length for a map's scale bar: 1, 2 or 5 times a power of ten metres, no longer than `maxM` (null when there is none). */
export function scaleBarM(maxM: number): number | null {
  if (!Number.isFinite(maxM) || maxM < 1) return null
  const p = 10 ** Math.floor(Math.log10(maxM))
  return ([5, 2, 1].find((f) => f * p <= maxM) ?? 1) * p
}

/** A scale bar's label: "50 m", "200 m", "1 km". */
export const scaleBarText = (m: number) => (m >= 1000 ? `${m / 1000} km` : `${m} m`)

export interface WeaponRange {
  readonly name: string
  readonly cls: string
  /** Full damage out to this many metres (community measurements). */
  readonly fullM: number | null
  /** No damage falloff reported. */
  readonly noFalloff: boolean
  /** The text as researched. */
  readonly note: string
  /** Damage per shot (per pellet for a spread), and on a headshot without a helmet, when published. */
  readonly damage?: number | null
  readonly headshot?: number | null
  readonly perPellet?: boolean
  /** A published point further out: damage multiplied by `mult` at `m` metres. */
  readonly farPoint?: { readonly m: number; readonly mult: number } | null
}

/** A weapon's range from its researched text ("Full damage to about 50 m", "About 40 m", "30 to 40 m"). */
export function rangeOf(name: string, cls: string, text: string | null, damageText: string | null = null): WeaponRange {
  const t = text ?? ''
  const d = damageText ?? ''
  const dmg = d.match(/^(\d{1,3}(?:\.\d)?)\s*(?:per (?:shot|pellet))?/i)
  const head = d.match(/about (\d{2,3}) on a headshot|(\d{2,3}) on a headshot/i)
  const mult = t.match(/x\s*(0?\.\d+)\s*by\s*(\d{2,3})\s*m/i)
  const at = t.match(/(\d{1,3}(?:\.\d)?)\s*to\s*(\d{2,3})\s*m,\s*(\d{1,3}(?:\.\d)?)\s*at\s*(\d{2,3})\s*m/i)
  const damage = dmg ? Number(dmg[1]) : null
  const farPoint = mult ? { m: Number(mult[2]), mult: Number(mult[1]) } : at && Number(at[1]) > 0 ? { m: Number(at[4]), mult: Number(at[3]) / Number(at[1]) } : null
  const full = t.match(/full[- ]damage (?:range )?(?:to |of )?(?:about )?(\d{2,3})\s*m/i) ?? t.match(/(\d{2,3})\s*m\s+full[- ]damage/i)
  const plain = t.match(/^(?:about |one site gives )?(\d{2,3})(?:\s*to\s*(\d{2,3}))?\s*m\b/i)
  const fullM = full ? Number(full[1]) : plain ? Number(plain[2] ?? plain[1]) : null
  const fullFromTable = at ? Number(at[2]) : null
  return { name, cls, fullM: fullM ?? fullFromTable, noFalloff: /no damage falloff/i.test(t), note: t, damage, headshot: head ? Number(head[1] ?? head[2]) : null, perPellet: /per pellet/i.test(d), farPoint }
}

/** Damage at a distance: full to the full-damage range, then (only where a further point is published) a straight line down to it; null where nobody has published it. */
export function damageAt(r: WeaponRange, m: number): { body: number; head: number | null; estimated: boolean } | null {
  if (!r.damage) return null
  const k = r.headshot && r.damage ? r.headshot / r.damage : null
  const at = (mult: number, estimated: boolean) => ({ body: Math.round(r.damage! * mult), head: k ? Math.round(r.damage! * k * mult) : null, estimated })
  if (r.noFalloff || (r.fullM !== null && m <= r.fullM)) return at(1, false)
  if (r.fullM === null) return null
  const f = r.farPoint
  if (!f || f.m <= r.fullM) return null
  if (m >= f.m) return at(f.mult, m > f.m)
  return at(1 - ((1 - f.mult) * (m - r.fullM)) / (f.m - r.fullM), true)
}

/**
 * Rings for the damage map round you: full damage out to the full-damage range, then the published
 * point further out and one estimated between them. Labels say "up to 67 (134 head) to 50 m".
 */
export function damageRings(r: WeaponRange): { m: number; label: string }[] {
  if (!r.damage) return r.fullM ? [{ m: r.fullM, label: `${r.name}: full damage to ${r.fullM} m` }] : []
  const dmg = (d: { body: number; head: number | null }) => `${d.body}${r.perPellet ? ' a pellet' : ''}${d.head ? ` (${d.head} head)` : ''}`
  if (r.noFalloff) return [{ m: r.fullM ?? 100, label: `${dmg({ body: r.damage, head: r.headshot ?? null })} at any range (no falloff reported)` }]
  if (!r.fullM) return []
  const out = [{ m: r.fullM, label: `up to ${dmg({ body: r.damage, head: r.headshot ?? null })} to ${r.fullM} m` }]
  const f = r.farPoint
  if (f && f.m > r.fullM) {
    const mid = Math.round((r.fullM + f.m) / 2)
    out.push({ m: mid, label: `about ${dmg(damageAt(r, mid)!)} at ${mid} m (estimated)` })
    out.push({ m: f.m, label: `about ${dmg(damageAt(r, f.m)!)} at ${f.m} m` })
  } else out.push({ m: r.fullM * 2, label: `less past ${r.fullM} m (falloff not published)` })
  return out
}

/** Whether a weapon reaches a distance, in words. */
export function reachLine(r: WeaponRange, m: number): string {
  const d = damageAt(r, m)
  if (d) return `${r.name} at ${Math.round(m)} m: ${d.estimated ? 'about ' : ''}${d.body}${r.perPellet ? ' a pellet' : ''}${d.head ? ` (${d.head} on a headshot without a helmet)` : ''}${d.estimated ? ' (estimated)' : ''}${r.fullM && m > r.fullM && !r.noFalloff ? `, past its full-damage range (${r.fullM} m)` : ''}.`
  if (r.noFalloff) return `${r.name}: no damage falloff reported${r.fullM ? ` (one guide gives ${r.fullM} m full damage)` : ''}; aim is the limit.`
  if (r.fullM === null) return `${r.name}: no published range.`
  if (m <= r.fullM) return `In ${r.name} full-damage range (about ${r.fullM} m).`
  if (m <= r.fullM * 2) return `Past ${r.name} full-damage range (about ${r.fullM} m): expect less damage.`
  return `Well past ${r.name} full-damage range (about ${r.fullM} m): a long shot for little damage.`
}
