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

export interface WeaponRange {
  readonly name: string
  readonly cls: string
  /** Full damage out to this many metres (community measurements). */
  readonly fullM: number | null
  /** No damage falloff reported. */
  readonly noFalloff: boolean
  /** The text as researched. */
  readonly note: string
}

/** A weapon's range from its researched text ("Full damage to about 50 m", "About 40 m", "30 to 40 m"). */
export function rangeOf(name: string, cls: string, text: string | null): WeaponRange {
  const t = text ?? ''
  const full = t.match(/full[- ]damage (?:range )?(?:to |of )?(?:about )?(\d{2,3})\s*m/i) ?? t.match(/(\d{2,3})\s*m\s+full[- ]damage/i)
  const plain = t.match(/^(?:about |one site gives )?(\d{2,3})(?:\s*to\s*(\d{2,3}))?\s*m\b/i)
  const fullM = full ? Number(full[1]) : plain ? Number(plain[2] ?? plain[1]) : null
  return { name, cls, fullM, noFalloff: /no damage falloff/i.test(t), note: t }
}

/** Whether a weapon reaches a distance, in words. */
export function reachLine(r: WeaponRange, m: number): string {
  if (r.noFalloff) return `${r.name}: no damage falloff reported${r.fullM ? ` (one guide gives ${r.fullM} m full damage)` : ''}; aim is the limit.`
  if (r.fullM === null) return `${r.name}: no published range.`
  if (m <= r.fullM) return `In ${r.name} full-damage range (about ${r.fullM} m).`
  if (m <= r.fullM * 2) return `Past ${r.name} full-damage range (about ${r.fullM} m): expect less damage.`
  return `Well past ${r.name} full-damage range (about ${r.fullM} m): a long shot for little damage.`
}
