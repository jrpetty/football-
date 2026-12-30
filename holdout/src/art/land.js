// The land, made in Blender by tools/blender/land: ground sets, bark and
// stone, leaf, needle and grass sheets, tree skeletons and sculpted rocks.
// A picture named xN holds normals; for the seamless sets its blue is height.
import dirt from './land/dirt.webp'
import dirtN from './land/dirtN.webp'
import mud from './land/mud.webp'
import mudN from './land/mudN.webp'
import turf from './land/turf.webp'
import turfN from './land/turfN.webp'
import gravel from './land/gravel.webp'
import gravelN from './land/gravelN.webp'
import forest from './land/forest.webp'
import forestN from './land/forestN.webp'
import bark from './land/bark.webp'
import barkN from './land/barkN.webp'
import rock from './land/rock.webp'
import rockN from './land/rockN.webp'
import leaf from './land/leaf.webp'
import leafN from './land/leafN.webp'
import needle from './land/needle.webp'
import needleN from './land/needleN.webp'
import grass from './land/grass.webp'
import trees from './land/trees.bin'
import rocks from './land/rocks.bin'

const C = (url) => ({ url, srgb: true, wrap: true, aniso: 8 })
const N = (url) => ({ url, wrap: true, aniso: 4 })
export const images = {
  landDirt: C(dirt),
  landDirtN: N(dirtN),
  landMud: C(mud),
  landMudN: N(mudN),
  landTurf: C(turf),
  landTurfN: N(turfN),
  landGravel: C(gravel),
  landGravelN: N(gravelN),
  landForest: C(forest),
  landForestN: N(forestN),
  landBark: C(bark),
  landBarkN: N(barkN),
  landRock: C(rock),
  landRockN: N(rockN),
  landLeaf: { url: leaf, srgb: true, aniso: 4 },
  landLeafN: { url: leafN, aniso: 2 },
  landNeedle: { url: needle, srgb: true, aniso: 4 },
  landNeedleN: { url: needleN, aniso: 2 },
  landGrass: { url: grass, srgb: true, aniso: 4 },
}
export const blobs = { landTrees: trees, landRocks: rocks }
