
## Landscape and plants (assets/nature)

All from Poly Haven (https://polyhaven.com), licence CC0 1.0 (public domain, no attribution required; named here so that
the sources can be found again). The branches, leaves, grasses and ferns were photographed in Blender from the models
below onto cards; the rocks, stumps and trunks are the scans themselves, thinned. The scripts that do it are in
`zombie/scripts/blender/nature`.

- Trees and undergrowth: fir_tree_01, pine_tree_01, tree_small_02, grass_medium_01, grass_medium_02, nettle_plant, shrub_sorrel_01, weed_plant_02, dandelion_01, celandine_01, fern_02
- Bark: bark_willow_02, pine_bark, japanese_sycamore, tree_bark_03
- Rocks, stumps, fallen trunks: rock_moss_set_01, rock_moss_set_02, tree_stump_01, dead_tree_trunk, dead_tree_trunk_02
- Ground: forrest_ground_01, forest_leaves_04, forest_leaves_02, brown_mud_rocks_01, river_small_rocks, rock_face_03, asphalt_02, rocky_trail, snow_02, aerial_rocks_02

## The works: machines, conveyors, wires (assets/auto)

Models built part by part in Blender by `zombie/scripts/blender/auto/make.py` in the same
folder. Their one shared material is mixed from Poly Haven photographs (https://polyhaven.com), licence CC0 1.0:

- rusty_metal_sheet, rust_coarse_01, green_metal_rust, rough_wood, factory_brick, concrete_wall_006, concrete_wall_007, garage_floor, rock_face_03, gravel_floor

## Sound effects and ambience (assets/sfx)

Cut and layered from real recordings by `zombie/scripts/sfx/recorded.py`; every recording and its author is listed in
`assets/sfx/SOURCES.md`. They come from:

- **earshot** by **Leon Lin** (https://github.com/Leonxlnx/earshot), MIT, licence below; rendered from CC0 recordings,
  a few (the low booms under the guns, small clicks, the chimes) from code.
- **Kenney** (https://kenney.nl), CC0 1.0.
- Authors on **OpenGameArt** (https://opengameart.org) and **Freesound** (https://freesound.org), CC0 1.0.

Still synthesised by scripts in `zombie/scripts/sfx`: the radio's static and sweeps, the television's murmur, the music kit (`m_*`).

```
MIT License

Copyright (c) 2026 Leon Lin

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Voices (assets/voice) and the radio's tunes (assets/music/valley_gold_*)

- Speech was made with Kokoro v1.0 (https://huggingface.co/hexgrad/Kokoro-82M), licence Apache 2.0, run through kokoro-onnx (MIT) by `zombie/scripts/voice/make.py`.
  The lines are ours; no real person's voice was copied. No part of the model is in the game, only the recordings.
- The two tunes of Valley Gold and the radio's static are written and synthesised by `zombie/scripts/sfx/radio_sounds.py`.

## Items (assets/models/items, assets/tex/items, assets/icons/items, the shovel in assets/models/held)

Models, labels and icons are built by the scripts in `zombie/scripts/blender/items`; every brand on them is invented and
drawn there, and the pictures of food on the labels are renders of our own models. What was not made by us:

- Scans and cloth, wood, metal photographs from Poly Haven (https://polyhaven.com), licence CC0 1.0. Scanned things, thinned,
  most of them repainted: food_apple_01, sweet_potato, garden_gloves_01, rubber_boots, metal_jerrycan, handsaw_wood,
  screwdriver, adjustable_wrench, combination_wrench, circuit_board, rock_07, rock_09, stone_01
- Surfaces, baked into our own maps: bark_brown_02, bark_willow, black_walnut_veneer_02, brown_leather, cotton_jersey,
  dark_wood, denim_fabric_03, fabric_leather_02, hessian_230, hessian_380, jogging_melange, oak_veneer_01, plywood,
  polar_fleece, poly_wool_herringbone, ribbed_corduroy, rough_linen, rough_wood, rusty_metal_sheet, scuba_suede,
  terry_cloth, waffle_pique_cotton, wool_boucle
- Lettering on the labels, from Fontsource (only the printed pictures are in the game, no font files). SIL Open Font
  License 1.1: Abril Fatface, Alfa Slab One, Anton, Archivo Black, Archivo Narrow, Bangers, Bebas Neue, Bevan, Black Ops
  One, Bowlby One, Caveat, Chango, Cooper Hewitt, Crete Round, Fredoka, Kaushan Script, Lobster, Oleo Script, Oswald,
  Pacifico, Passion One, Playball, Playfair Display, Righteous, Roboto Condensed, Rye, Stardos Stencil. Apache License
  2.0: Luckiest Guy, Permanent Marker, Special Elite, Ultra, Yellowtail

## Buildings, furniture, vehicles, tools (assets/models, assets/world/town and props, assets/tex/obj)

Modelled and baked in Blender by the scripts in `zombie/scripts/blender/objects`; every name, plate and label on them is
invented. What was not made by us is from Poly Haven (https://polyhaven.com), licence CC0 1.0 (public domain):

- Scanned things, thinned and mostly baked anew: Barrel_02, barrel_03, baseball_bat, bench_vice_01,
  bolt_action_rifle_7_62, cross_pein_hammer, crowbar_01, fire_hydrant, machete, metal_jerrycan, metal_toolbox,
  old_tyre, picke_dirty_01, plastic_jerrycan, propane_tank, service_pistol, sledgehammer_01, trashbag, wooden_axe_02
- Surfaces, tiled or baked into our own maps: bark_brown_02, black_walnut_veneer_02, brick_wall_001, brown_leather,
  brown_planks_09, coated_pine, concrete_block_wall, concrete_wall_006, corrugated_iron_02, cotton_jersey, dark_wood,
  denim_fabric, dirty_carpet, farm_soil, floor_tiles_06, floral_jacquard, gingham_check, hessian_230, hessian_380,
  japanese_cedar_bark, oak_veneer_01, old_planks_02, painted_plaster_wall, plywood, red_brick, ribbed_corduroy,
  rock_face_03, rock_wall_10, rosewood_veneer1, rough_linen, rough_wood, rust_coarse_01, rusty_metal_02,
  rusty_metal_05, rusty_metal_sheet, terry_cloth, weathered_brown_planks, weathered_planks, white_planks_clean,
  wood_floor_worn, wood_planks, wood_planks_grey, wood_table_worn, wool_boucle, worn_corrugated_iron
