// HUNGER: the item pictures on this PC as prints to compare a stash slot with (made once per set of pictures).

import { iconPrint, type IconPrint } from '../core/hunger/iconMatch.ts'
import { itemPictures } from './itemPictures.ts'

let printCache: { version: number; prints: IconPrint[] } | null = null
export async function printsFor(version: number): Promise<IconPrint[]> {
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
