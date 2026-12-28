# Baking the people

These scripts make `src/models/humandata.js`: the bodies and faces every
survivor, zombie and pair of first-person hands is built from. The game does
not need them to run or build. They are here so the shapes can be changed.

The base mesh, the shape targets and the skin weights come from MakeHuman's
data files, which their makers released as CC0 (public domain). None of
MakeHuman's program code is used.

You need Python with numpy, Node, and a checkout of
https://github.com/makehumancommunity/makehuman (only its `makehuman/data`
folder is read). Then, in this folder:

```bash
npm install
export MH_DATA=/path/to/makehuman/makehuman/data
python3 bake.py     # poses the bodies, collects the shapes    -> bake.pkl, simp.bin
node simp.mjs       # two levels of detail                     -> levels.json
python3 ao.py       # the mesh for the shading pass            -> ao.bin
node ao.mjs         # soft shadows in the folds and sockets    -> ao.u8
python3 pack.py     # packs it all into src/models/humandata.js
```
