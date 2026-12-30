# Art made in Blender

Nothing here is needed to build the game: the finished pictures and meshes are
in `src/art/`, and `build.mjs` packs them into the page. These scripts make
them again. They use Blender as a Python module (`pip install bpy numpy scipy
pillow OpenEXR`, Python 3.13) and render with Cycles on the CPU.

| Folder | What it makes |
| --- | --- |
| [`land/`](land) | ground, bark, rock, leaves, grass, the shapes of trees and stones |
| `people/` | skin, wounds, hair, folds and dirt in clothes, wear on weapons |
| `title/` | the picture behind the loading and title screens |

## people

`WORK` is a folder with the outputs of [`tools/human`](../human) in `human/`,
and in `blend/` the compiled `raster.so` (`gcc -O3 -shared -fPIC raster.c -o
raster.so`) and the unpacked body mesh in `blend/out/` (`node game.mjs DIR`).

| Script | What it makes |
| --- | --- |
| `cloth.py` | a shirt and trousers simulated on the body while it lowers its arms |
| `folds.py` | `foldS`, `foldH`, `dirtM`, `folds.bin` from that |
| `skin.py`, `gore.py` | skin, living and dead, and what is inside the wounds |
| `strands.py` | `hairA`, the locks of hair every hairstyle is made of |
| `groom.py` | `hair.bin`, `hair.json`: ten hairstyles and three beards as cards |
| `wear.py`, `pores.py` | `wearM`, `pores`: rubbed edges on weapons, hands up close |

Everything is painted in the body's own texture layout, so one picture fits
every person whatever their build. The shaders are in `render/bodymats.js`
and `render/gunmats.js`, the hair is fitted in `models/hair.js`.

## title

    PLAYWRIGHT=/path/to/playwright node export.cjs CASTDIR
    python scene.py CASTDIR OUTDIR front 1920 56
    python scene.py CASTDIR OUTDIR back 1920 40
    python grade.py OUTDIR ../../../src/art/title preview.jpg

`export.cjs` runs the game's own model code and saves posed people, the dead,
cars and trees. `scene.py` puts them on and in front of the wall and renders
two layers. `grade.py` adds fog, clouds, light shafts, glow and colour.
`ui/keyart.js` slides the layers over each other in the game.
