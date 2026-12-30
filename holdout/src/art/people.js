// Blender art for people and the dead, made by tools/blender/people
import skinC from './people/skinC.webp'
import skinN from './people/skinN.webp'
import skinM from './people/skinM.webp'
import goreC from './people/goreC.webp'
import goreN from './people/goreN.webp'
import foldS from './people/foldS.webp'
import foldH from './people/foldH.webp'
import dirtM from './people/dirtM.webp'
import hairA from './people/hairA.webp'
import pores from './people/pores.webp'
import wearM from './people/wearM.webp'
import hair from './people/hair.bin'
import folds from './people/folds.bin'

export const images = {
  skinC: { url: skinC, aniso: 8 },
  skinN: { url: skinN, aniso: 8 },
  skinM: { url: skinM },
  goreC: { url: goreC, srgb: true },
  goreN: { url: goreN },
  foldS: { url: foldS, aniso: 8 },
  foldH: { url: foldH, aniso: 8 },
  dirtM: { url: dirtM },
  hairA: { url: hairA, aniso: 8 },
  pores: { url: pores, wrap: true, aniso: 8 },
  wearM: { url: wearM, wrap: true, aniso: 8 },
}
export const blobs = { folds, hair }
