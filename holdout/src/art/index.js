// Every piece of Blender art in the game. Made by tools/blender.
//   images: name -> { url, srgb, wrap, aniso, data }
//   blobs: name -> Uint8Array
import * as people from './people.js'
import * as land from './land.js'

export const IMAGES = { ...people.images, ...land.images }
export const BLOBS = { ...people.blobs, ...land.blobs }
