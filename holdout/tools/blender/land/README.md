# The land, made in Blender

Everything the game shows of the ground, trees, plants and rocks is modelled
here with Blender's Python module (`pip install bpy numpy scipy pillow`) and
rendered flat with Cycles. No outside pictures or models are used.

    export LAND_OUT=/some/folder LAND_THREADS=4
    python ground.py                 # dirt mud turf gravel forest bark rock
    python ground.py dirt --size 1024
    python plants.py                 # leaf needle grass
    python trees.py                  # trees.bin rocks.bin

Copy `land_X.webp` to `src/art/land/X.webp` (without the `land_`), and the two
`.bin` files as they are. The game has no use for `grassN`. Keep the whole
folder under 2.6 MB.

| File | What it makes |
| --- | --- |
| `kit.py` | noise that tiles, scattering with wrap-round, stones, leaves, tubes, the flat render, saving |
| `ground.py` | seamless ground and surface pictures |
| `plants.py` | leaf sprays, fir boughs, and the 4 x 2 sheet of grasses and weeds |
| `trees.py` | grown trees and bushes as limbs and spray places, and sculpted stones |

## What the game expects

- `X.webp` is colour with the shade of its own hollows in it. `XN.webp` is
  packed: red and green are the normal's x and y, blue is height. The shaders
  work z out again (`unpackNormal` in `materials.js`, `layN` in `terrain.js`).
  `leafN` and `needleN` are ordinary normal maps.
- Size of one tile in metres: dirt 5, mud 4, turf 4, gravel 2.5, forest 4,
  bark 1.4, rock 2. `terrain.js` and `materials.js` use the same numbers.
- `leaf`: 2 x 2 sprays, `needle`: 2 boughs side by side, stalk at the bottom
  middle of each. `grass`: lush, broad, seeding and dry grass on top; dock,
  nettle, clover and litter (seen from above) below.
- `trees.bin`: a JSON index, then 16-bit numbers. `openBlob` in `nature.js`
  reads it. The sprays that matter most come first, because the far copy of a
  tree keeps only the head of the list.
