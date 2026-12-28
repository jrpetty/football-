#!/usr/bin/env python3
"""
The trades' small premises, drawn afresh by code (tools/premises_kit.py) into data/mc_assistant/blueprints/<trade>.txt.

    base_design.py [names...]     write the drawings (all of them, or the named ones), check them, print their parts

Each keeps the ground it stood on (its footing, its lot: BlueprintSoundnessTest.FOOTPRINTS) and holds at least what it
held before (counters, stock, tables and chairs, ovens, beds, desks...), and less than its own _large (BigPremisesTest),
so the town's lots, its businesses' counts and their growth are as they were. What changed is the look: each its own
roof (a front gable with awnings, crow steps, a hip with a gable to the street, a glass front under a cloth, a
gable-end chimney, a jetty, a malt kiln, a forge's hood, a hoist and loft door, a pediment on columns, a bell turret,
a monitor roof, a log cabin's lean-to, a market lantern), the trade's own sign of itself at its front, and the materials
of the family its larger tiers belong to: a stone plinth, timber framing, brick for the ovens and the forge, dressed
stone for the bank.

A business standing in a town from before these drawings keeps the drawing it was built to ("<trade>_old":
entity/BigPremises.keepOldBases), so nothing standing is pulled down or rebuilt to the new look.

The six that the Iron Age puts a storey on (Ages.TALL: shop, cafe, tavern, workshop, brewery, smithy) keep one storey
under their eaves and nothing roof-like under their ceiling, so Blueprints.raised raises them cleanly.
"""
import os
import sys

from premises_kit import Building, auto_lamps, check_tags, dark_cells, guard_holes, load, put_rails, stair, sym, walk

HERE = os.path.dirname(os.path.abspath(__file__))
SOUNDNESS = os.path.join(HERE, "..", "src", "test", "java", "com", "jrpetty", "mcassistant", "village",
                         "BlueprintSoundnessTest.java")

DESIGNS = {}


def design(fn):
    DESIGNS[fn.__name__] = fn
    return fn


def awning(b, y, z, xs, cloth=True):
    """A canopy over a shop window: a run of roof slabs at layer y, a block out from the front wall at depth z, with
    a cloth over it (a rug on the slabs) where nothing is over them."""
    for x in xs:
        b.set(x, y, z, "_")
        if cloth and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")


# ============================================================================ the shop

@design
def shop():
    """A timber shop with its gable to the street: a tall display window either side of the door under a cloth
    awning, a flower box under each, the shop's lantern on a bracket over the door, a loft window in the gable."""
    b = Building("shop", 4, 4)
    b.header = [
        "The shop: a timber-framed shop on a rough stone plinth with its gable to the street, a tall ground storey for",
        "its display windows. A window either side of the door with a cloth awning over it and a flower box under it;",
        "a fanlight over the door, the shop's lantern hung from a beam end over the step, the loft window in the",
        "gable. Inside, a rug from the door to the counter of casks across the room (the day's goods laid out on it, a",
        "gap in the middle to get behind), a cask either side of the door with more goods on it, and behind the counter",
        "the shelves: a cask on a cask, a chest either side of the hands' bench (Workshop) with a lamp on it.",
        "Every chest can be opened and every cask got at.",
        "Footprint: 9 x 9 (walls 7 x 7, the eaves, the awnings and the flower boxes round them); one storey and the",
        "roof, 10 layers.",
        "Needs: rough stone (the plinth), logs and planks, glass, a little earth and wool (the boxes, the awnings).",
    ]
    b.footing(-3, 3, -3, 3)
    b.plan(0, """
        LwwwwwL
        wQCTC.w
        w.....w
        wQQ.QQw
        w..X..w
        wQ.X.Qw
        LwwDwwL
    """, x0=-3, z1=3)
    b.plan(1, """
        LwwwwwL
        wQ.l..w
        w.....w
        L.....L
        w.....w
        w.....w
        LwwDwwL
    """, x0=-3, z1=3)
    b.set(0, 1, -3, ".")
    b.plan(2, """
        LWWGWWL
        W.....W
        G.....G
        L.....L
        G.....G
        W.....W
        LGGGGGL
    """, x0=-3, z1=3)
    b.plan(3, """
        L--L--L
        |.....|
        G.....G
        L.....L
        G.....G
        |.....|
        LGG-GGL
    """, x0=-3, z1=3)
    b.set(-2, 3, 1, "j")                                          # (and over the storey the Iron Age puts on)
    b.floor(4, -3, 3, -3, 3)
    # the roof along the street, a gable over the door; its eaves over the windows a cloth awning
    b.roof([("x", -3, 3, -3, 3, 4, 1), ("z", -1, 1, -3, 0, 5, 1, 4)], windows={(0, 6, -3), (-3, 6, 0), (3, 6, 0)})
    b.set(0, 4, -4, "|")
    b.set(0, 3, -4, "j")
    awning(b, 4, -4, (-4, -3, -2, 2, 3, 4))
    for x in (-2, -1, 1, 2):
        b.set(x, 1, -4, "d")
        b.set(x, 2, -4, "*")
    auto_lamps(b)
    return b



def stepped_gable(b, z, x0, x1, eaves, steps, cap="s", wall="S"):
    """A stepped gable wall at z over x0..x1 from the eaves up, standing proud of the roof behind it: `steps` is
    [(half-width from the middle, top layer)...]; each step's top capped with a slab."""
    mid = (x0 + x1) // 2
    for x in range(x0, x1 + 1):
        d = abs(x - mid)
        top = max(t for w, t in steps if d <= w)
        for y in range(eaves, top + 1):
            b.set(x, y, z, wall)
        b.set(x, top + 1, z, cap)


# ============================================================================ the store

@design
def store():
    """The town store: two storeys of timber on a stone footing with a crow-stepped stone gable to the street, a
    shop front of glass between posts under a cloth canopy, window boxes over it."""
    b = Building("store", 6, 10)
    b.header = [
        "The town store: a big store of two storeys for a town that has outgrown the little shop. Its gable to the",
        "street is dressed stone, stepped up to the ridge with a slab on every step, a loft window up the middle; under",
        "it the timber storey with its windows and window boxes, and the shop front: glass between posts either side of",
        "the door, under a cloth canopy the width of the store. The shop floor at the front: two counters of casks",
        "across the floor facing the door, the assistants' places behind them, and a counter at either end of the far",
        "wall (each counter gets its frame and its price tag). Behind the shop floor, through a partition: the stockroom",
        "on the left (chests along the back, casks two high down the outer wall, chests down the wall to the workshop) and",
        "the crafters' workshop on the right (the bench, the furnace, the loom and the grindstone along the back wall,",
        "the anvil by the outer wall, and a cask by the door for the finished work). A stair up the left wall of the shop",
        "floor to the loft: the stockroom's overflow at the back, and the stock keeper's office (its desk with a lamp on",
        "it, the stock book on its lectern, a shelf of books). The furnace's stack up the back wall. (entity/Store,",
        "ShopStock, StockKeeper.)",
        "Footprint: 13 x 21 (walls 11 x 17, the steps and boxes before them, the eaves); two storeys and the roof, 18",
        "layers.",
        "Needs: rough and dressed stone, logs and planks, glass, a little earth and wool (the boxes, the canopy).",
    ]
    b.footing(-5, 5, -8, 8)
    for x, c in zip(range(-4, 5), "dddkkkddd"):
        b.set(x, -1, -9, c)
    b.plan(0, """
        LwwwwLwwwwL
        wCCCCWTUNVw
        w....W....w
        wQ..(W....w
        LQ..(W...aL
        wQ..(W....w
        wQ..(W...Qw
        w....W...Qw
        LW.WWWWW.WL
        w.........w
        w........Qw
        w..QQ.QQ..w
        L.........L
        w.........w
        w........Qw
        w^........w
        LwwwLDLwwwL
        .***...***.
    """, x0=-5, z1=8)
    b.plan(1, """
        LwGwwLwwGwL
        w....W....w
        G....W....G
        wQ...W....w
        LQ...W....L
        wQ...W....w
        GQ...W....G
        w....W....w
        LW.WWWWW.WL
        w.........w
        G.........G
        w.........w
        L.........L
        w.........w
        G^........G
        w.........w
        LGGGL.LGGGL
    """, x0=-5, z1=8)
    b.plan(2, """
        LWGWWLWWGWL
        W....W....W
        G....W....G
        W....W....W
        L....W....L
        W....W....W
        G....W....G
        W....W....W
        LWWWWWWWWWL
        W.........W
        G.........G
        W.........W
        L.........L
        W^........W
        G.........G
        W.........W
        LGGGLGLGGGL
    """, x0=-5, z1=8)
    b.plan(3, """
        LWWWWLWWWWL
        W....W....W
        W....W....W
        W....W....W
        L....W....L
        W....W....W
        W....W....W
        W....W....W
        LWWWWWWWWWL
        W.........W
        W.........W
        W.........W
        L^........L
        W.........W
        W.........W
        W.........W
        L---------L
    """, x0=-5, z1=8)
    b.plan(4, """
        L----L----L
        |fffffffff|
        |fffffffff|
        |fffffffff|
        LfffffffffL
        |fffffffff|
        |fffffffff|
        |fffffffff|
        LfffffffffL
        |fffffffff|
        |fffffffff|
        |^ffffffff|
        L.ffffffffL
        |.ffffffff|
        |.ffffffff|
        |fffffffff|
        L---------L
    """, x0=-5, z1=8)
    b.plan(5, """
        LWGWWLWWGWL
        WCCCC...KKW
        G.........G
        WQ......rQW
        LQ........L
        WQ........W
        G.........G
        W.........W
        L.........L
        W.........W
        G.........G
        W.........W
        L.P.......L
        W.P.......W
        G.P.......G
        WP........W
        LWGGWLWGGWL
    """, x0=-5, z1=8)
    b.plan(6, """
        LWGWWLWWGWL
        W.........W
        G.........G
        W........lW
        L.........L
        W.........W
        G.........G
        W.........W
        L.........L
        W.........W
        G.........G
        W.........W
        L.........L
        W.........W
        G.........G
        W.........W
        LWGGWLWGGWL
    """, x0=-5, z1=8)
    b.plan(7, """
        LWWWWLWWWWL
        W.........W
        W.........W
        W.........W
        L.........L
        W.........W
        W.........W
        W.........W
        L.........L
        W.........W
        W.........W
        W.........W
        L.........L
        W.........W
        W.........W
        W.........W
        L---------L
    """, x0=-5, z1=8)
    b.floor(8, -5, 5, -8, 8)
    for z in (3, -3):
        for x in range(-4, 5):
            b.set(x, 8, z, "-")
    b.roof([("z", -5, 5, -8, 8, 8, 1)], open_cells={(x, -9) for x in range(-6, 7)}, windows={(0, 9, 8), (0, 10, 8)})
    stepped_gable(b, -8, -5, 5, 8, [(5, 9), (3, 11), (1, 13), (0, 15)])
    for y in (9, 10, 11):                                         # the loft window up the gable
        b.set(0, y, -8, "G")
    # the canopy over the shop front, the window boxes over it, the lamp at the door
    awning(b, 3, -9, range(-5, 6))
    for x in (-3, -2, 2, 3):
        b.set(x, 5, -9, "d")
        b.set(x, 6, -9, "*")
    b.set(5, -1, 9, ".")
    b.chimney(4, 4, 9, 9, 0, 13) if False else None
    auto_lamps(b)
    return b


# ============================================================================ the restaurant

@design
def restaurant():
    """A dining room under a hipped roof with a gable over the door, a cloth canopy along its windows, the kitchen's
    brick stack up the back."""
    b = Building("restaurant", 5, 5)
    b.header = [
        "[dining] The restaurant: a timber dining room on a stone plinth under a hipped roof, a gable over the door with",
        "its window, a cloth canopy along the front windows and flowers in boxes either side of the step; the kitchen's",
        "brick stack up the back wall from its hearth. The kitchen across the back behind the pass: the hearth under the",
        "stack, a smoker and an oven for the roasts and the fish, the bench for the cold plates, a brewing stand for the",
        "tea, the sink (a cauldron) where the plates are washed, and the shelf (a chest) where the clean ones stand. The",
        "pass is a counter of casks with a gap for the waiters (the service counter goes in beside it), under a lantern.",
        "The dining room has six tables with white cloths, each with its own chair, in pairs along the windows like",
        "booths, lanterns hung low over them.",
        "Footprint: 11 x 11 (walls 9 x 9, the step, the boxes and the eaves round them); one storey and the roof, 11",
        "layers.",
        "Needs: rough stone (the plinth), brick (the stack), logs and planks, glass, wool (the canopy, the cloths).",
    ]
    b.footing(-4, 4, -4, 4)
    b.set(0, -1, 5, "F")
    for x, c in ((-3, "d"), (0, "k"), (3, "d")):
        b.set(x, -1, -5, c)
    b.plan(0, """
        LwwZhZwwL
        wCMU.TI&w
        w.......w
        wQQQ.QQQw
        w<P...P>w
        w<P...P>w
        w.......w
        w<P...P>w
        LwwwDwwwL
        .*.....*.
    """, x0=-4, z1=4)
    b.plan(1, """
        LwwZZZwwL
        w.......w
        G.......G
        w.......w
        G.X...X.G
        w.X...X.w
        G.......G
        w.X...X.w
        LGGw.wGGL
    """, x0=-4, z1=4)
    b.plan(2, """
        LWWZZZWWL
        W.......W
        G.......G
        L.......L
        G.......G
        W.......W
        G.......G
        W.......W
        LGGWLWGGL
    """, x0=-4, z1=4)
    b.plan(3, """
        LWWZZZWWL
        W.......W
        W.......W
        L.......L
        W.......W
        W.......W
        W.......W
        W.......W
        LWWW-WWWL
    """, x0=-4, z1=4)
    b.floor(4, -4, 4, -4, 4)
    b.roof([("hip", -4, 4, -4, 4, 4, 1), ("z", -1, 1, -4, 0, 5, 1, 4)], windows={(0, 6, -4), (0, 7, -4)})
    b.chimney(0, 0, 4, 4, 4, 9)                                   # [life28] three over the roof it comes out of, no more
    # the canopy along the front windows, either side of the gable
    awning(b, 4, -5, (-4, -3, -2, 2, 3, 4))
    auto_lamps(b)
    return b


# ============================================================================ the cafe

@design
def cafe():
    """A bright little cafe: glass across its front under a cloth awning, two tables out on the pavement under it, the
    stove's stack up the back corner."""
    b = Building("cafe", 4, 4)
    b.header = [
        "The cafe: a bright timber room on a stone plinth with its front all glass, a cloth awning the width of it and",
        "two little tables out on the pavement under the awning, a chair to each; inside a counter of casks across the",
        "room where the cook serves (a gap in the middle to get behind it), and behind it the way along to the smoker,",
        "the bench and the chests against the back wall; little tables with cloths in the window either side of the",
        "door, a chair at each, lanterns overhead; the smoker's stack up the back corner and out through the roof.",
        "Footprint: 9 x 9 (walls 7 x 7, the tables out front and the eaves round them); one storey and the roof, 10",
        "layers.",
        "Needs: rough stone (the plinth), stone (the stack), logs and planks, glass in quantity, wool (the awning, the",
        "cloths).",
    ]
    b.footing(-3, 3, -3, 3)
    b.set(4, -1, 2, "F")
    b.plan(0, """
        LwwwwwL
        wM.TCCw
        w.....w
        wQQ.QQw
        w.....w
        wP>.<Pw
        LwwDwwL
    """, x0=-3, z1=3)
    b.plan(1, """
        LwwwwwL
        wS....w
        G.....G
        G.....G
        G.....G
        wX...Xw
        LGG.GGL
    """, x0=-3, z1=3)
    b.plan(0, "<P>.<P>", x0=-3, z1=-4)                            # the tables out on the pavement
    b.plan(1, ".X...X.", x0=-3, z1=-4)
    b.plan(2, """
        LWWWWWL
        WS....W
        W.....W
        L.....L
        W.....W
        G.....G
        LGGLGGL
    """, x0=-3, z1=3)
    b.floor(3, -3, 3, -3, 3)
    b.roof([("x", -3, 3, -3, 3, 3, 1)], windows={(-3, 5, 0), (3, 5, 0)})
    for y in range(3, 9):
        b.set(-2, y, 2, "S")
    awning(b, 3, -4, range(-4, 5))
    auto_lamps(b)
    return b


# ============================================================================ the tavern

def jerkin(b, x0, x1, z0, z1, eaves, over, clip, wall="W", windows=()):
    """A half-hipped roof whose ridge runs along x: its gable ends walled up to `clip` layers over the eaves, the roof
    hipped back from there to the ridge (each end's gable clipped)."""
    X0, X1, Z0, Z1 = x0 - over, x1 + over, z0 - over, z1 + over
    h, how = {}, {}
    UP = {"B": "^", "F": "v", "L": "<", "R": ">"}
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            dz0, dz1, dx0, dx1 = z - Z0, Z1 - z, x - X0, X1 - x
            g = eaves + min(dz0, dz1)
            hip = eaves + clip + min(dx0, dx1)
            if g <= hip:
                h[(x, z)], how[(x, z)] = g, ("B" if dz0 < dz1 else "F" if dz1 < dz0 else None)
            else:
                h[(x, z)], how[(x, z)] = hip, ("R" if dx0 < dx1 else "L")
    for (x, z), hh in h.items():
        w = how[(x, z)]
        b.set(x, hh, z, "_" if w is None else UP[w])
    b.wall_roof_space([("x", x0, x1, z0, z1, eaves, over)], h, how, wall, windows)
    return h


@design
def tavern():
    """A broad timber tavern under a half-hipped roof, its great stone hearth stack up the back, a bench either side
    of the door and the tavern's lantern on a bracket over the step."""
    b = Building("tavern", 5, 5)
    b.header = [
        "The tavern: a broad timber house on a stone plinth under a half-hipped roof (its gables clipped back), the",
        "great stone stack of its hearth rising up the back wall and out of the roof. A bench either side of the door",
        "for the evening and the tavern's lantern on a bracket over the step; tall windows down the sides. Inside, the",
        "big stone hearth at the back with its fire, a bar of casks down one side with the barrels behind it, tables",
        "with cloths and benches for the evening, a corner for the music with its note blocks, lanterns hung low, and",
        "a lamp either side of the door.",
        "Footprint: 11 x 11 (walls 9 x 9, the step, the benches and the eaves round them); one storey and the roof, 11",
        "layers.",
        "Needs: rough and dressed stone (the plinth, the hearth and its stack), logs and planks, glass, wool (the cloths).",
    ]
    b.footing(-4, 4, -4, 4)
    b.set(0, -1, 5, "F")
    b.set(0, -1, -5, "k")
    b.plan(0, """
        LwwShSwwL
        wQ.k.kmmw
        wCQ.....w
        w.Q..<P>w
        L.Q.....L
        w.Q.....w
        w....<P>w
        w.......w
        LwwwDwwwL
        ..^...^..
    """, x0=-4, z1=4)
    b.plan(1, """
        LwwSSSwwL
        wQ......w
        G.......G
        w.....X.w
        L.......L
        G.......G
        w.....X.w
        w.......w
        LGGw.wGGL
    """, x0=-4, z1=4)
    b.plan(2, """
        LWWSSSWWL
        W.......W
        G.......G
        W.......W
        L.......L
        G.......G
        W.......W
        G.......G
        LGGWLWGGL
    """, x0=-4, z1=4)
    b.plan(3, """
        L--SSS--L
        |.......|
        |.......|
        |.......|
        L.......L
        |.......|
        |.......|
        |.......|
        L---L---L
    """, x0=-4, z1=4)
    b.floor(4, -4, 4, -4, 4)
    jerkin(b, -4, 4, -4, 4, 4, 1, 3, windows={(-4, 6, 0), (4, 6, 0)})
    for y in range(4, 10):                                        # [life28] three over the roof it comes out of, no more
        for x in (-1, 0, 1):
            if y <= 8 or x == 0:
                b.set(x, y, 4, "S")
    b.set(0, 3, -5, "|")
    b.set(0, 2, -5, "j")
    b.set(-1, 3, 3, "j")
    auto_lamps(b)
    return b


# ============================================================================ the inn

@design
def inn():
    """A long timber inn of two storeys by the road, its upper storey jettied over the street, its gable over the door;
    the common room, its bar and its hearth below, the guest rooms upstairs."""
    b = Building("inn", 4, 5)
    b.header = [
        "The inn: a house of two storeys by the road into town, for whoever is passing through. A stone ground storey,",
        "the timber storey over it jettied out over the street on its beam ends, a gable to the road over the door with",
        "the lantern hung under the jetty; the hearth's stack up the back wall. Downstairs the common room: a bar of",
        "casks by the side wall with the casks behind it, the guest book on its lectern, two tables by the fire with a",
        "chair each, the hearth; a stair up the side wall. Upstairs the guest rooms: four beds with their heads to the",
        "back wall and a chest between each pair, two more along the side wall with a chest between them, a rail round",
        "the stair's well and lamps hung from the beams. Its sign goes up by the door once there is an innkeeper to let",
        "the rooms (entity/Inn).",
        "Footprint: 9 x 11 (walls 9 x 9, the jetty a block over the street); two storeys and the roof, 15 layers.",
        "Needs: rough and dressed stone (the ground storey, the stack), logs and planks, glass.",
    ]
    b.footing(-4, 4, -4, 4)
    b.plan(0, """
        LSSShSSSL
        wC....QQw
        w..<P...w
        w.......w
        w....<P.w
        w.......w
        w....QQrw
        w.......w
        LSSSDSSSL
    """, x0=-4, z1=4)
    b.plan(1, """
        LSSSSSSSL
        w.......w
        G.......G
        w.......w
        G.......G
        w.......w
        G.......G
        w.......w
        LGGS.SGGL
    """, x0=-4, z1=4)
    b.plan(2, """
        LSSSSSSSL
        S.......S
        G.......G
        S.......S
        G.......G
        S.......S
        G.......G
        S.......S
        LGGSSSGGL
    """, x0=-4, z1=4)
    b.plan(3, """
        LSSSSSSSL
        S.......S
        S.......S
        S.......S
        S.......S
        S.......S
        S.......S
        S.......S
        LSSSSSSSL
    """, x0=-4, z1=4)
    for x in (-1, 1):                                             # the tables' cloths
        pass
    b.set(0, 1, 2, "X")
    b.set(2, 1, 0, "X")
    holes = stair(b, -3, -3, 0, "B", 5, rail=False)
    b.floor(4, -4, 4, -5, 4, holes=set(holes))
    for x in range(-4, 5):                                        # the jetty's beam ends over the street
        b.set(x, 4, -5, "|" if x in (-4, 0, 4) else "-")
    b.set(0, 3, -5, "j")
    b.plan(5, """
        LWWWSWWWL
        W.C...C.W
        WB.B.B.BW
        W.......W
        L.......L
        W.....].W
        W......(W
        W.....].W
        W.......W
        LWGGWGGWL
    """, x0=-4, z1=4)
    b.plan(6, """
        LWWWSWWWL
        W.......W
        G.......G
        W.......W
        L.......L
        G.......G
        W.......W
        W.......W
        W.......W
        LWGGWGGWL
    """, x0=-4, z1=4)
    b.plan(7, """
        LWWWSWWWL
        W.......W
        W.......W
        W.......W
        L.......L
        W.......W
        W.......W
        W.......W
        W.......W
        L-------L
    """, x0=-4, z1=4)
    b.floor(8, -4, 4, -5, 4)
    b.roof([("x", -4, 4, -5, 4, 8, 0), ("z", -1, 1, -5, -1, 9, 0, 8)], windows={(0, 10, -5), (0, 9, -5)})
    for y in range(4, 14):
        b.set(0, y, 4, "S")
    guard_holes(b, keep={(-3, 5, 1)})
    auto_lamps(b)
    return b


# ============================================================================ the bakery

@design
def bakery():
    """A brick bakehouse on a stone plinth with its gable to the street and the ovens' stack up in the side wall and
    out of the roof; big windows on the street and a lantern over the door."""
    b = Building("bakery", 4, 4)
    b.header = [
        "The bakery: a brick bakehouse on a dressed stone plinth with its gable to the street, the gable timber-framed",
        "over the brick with a loft window; the ovens' brick stack up in the side wall from the back of the ovens and a",
        "little way out of the roof, a cask of meal by the wall there. At the back, two ovens (furnaces), the baker's table, a",
        "barrel of flour and a chest; across the middle a counter of casks with a gap to come through; at the front the",
        "shop, big windows on the street, lanterns overhead and one over the door. What it bakes, and from what, is the",
        "baker's business (entity/Bakery): bread, cookies, pumpkin pie and cake, by the game's own recipes.",
        "Footprint: 9 x 9 (walls 7 x 7, the cask by the wall and the eaves round them); one storey and the roof, 11 layers.",
        "Needs: brick in quantity, dressed stone, logs and planks, glass.",
    ]
    b.footing(-3, 3, -3, 3)
    b.set(4, -1, 2, "F")
    b.set(4, 0, 2, "Q")
    b.plan(0, """
        SSSSSSS
        SCQTUUS
        S.....S
        SQQ.QQS
        S.....S
        S.....S
        SSSDSSS
    """, x0=-3, z1=3)
    b.plan(1, """
        SZZZZZS
        Z.....Z
        G.....G
        Z.....Z
        G.....G
        Z.....Z
        SGG.GGS
    """, x0=-3, z1=3)
    b.plan(2, """
        SZZZZZS
        Z.....Z
        G.....G
        Z.....Z
        G.....G
        Z.....Z
        SGGZGGS
    """, x0=-3, z1=3)
    b.plan(3, """
        SZZZZZS
        Z.....Z
        Z.....Z
        Z.....Z
        Z.....Z
        Z.....Z
        SZZZZZS
    """, x0=-3, z1=3)
    b.floor(4, -3, 3, -3, 3)
    b.roof([("z", -3, 3, -3, 3, 4, 1)], windows={(0, 5, -3), (0, 6, -3)})
    for z in (-3, 3):                                             # the gable ends' timber
        for y in range(5, 9):
            for x in range(-3, 4):
                if b.get(x, y, z) == "W" and x in (-2, 2):
                    b.set(x, y, z, "L")
    # [life28] A chimney is a short stack out of the roof, in its walls: not a post of brick stood off the eaves.
    for y in range(4, 10):
        b.set(3, y, 2, "Z" if y < 9 else "S")
    b.set(0, 3, -4, "|")
    b.set(0, 2, -4, "j")
    auto_lamps(b)
    return b


# ============================================================================ the brewery

@design
def brewery():
    """A timber still-house with its malt kiln: a square brick-capped tower over the back corner under a pyramid roof,
    the kiln's stack smoking out of its top; a cask of the brew by the side wall."""
    b = Building("brewery", 4, 4)
    b.header = [
        "The brewery: a timber still-house on a stone plinth, and over its back corner the malt kiln, a square tower",
        "under a pyramid roof with the kiln's brick stack smoking out of its top. Two brewing stands on a stone bench,",
        "cauldrons of water, casks along the wall, a chest of finished brews, a glass window to the street, a cask of",
        "the brew out by the side wall, lanterns hung low over the work.",
        "Footprint: 9 x 9 (walls 7 x 7, the cask by the wall and the eaves round them); one storey, the kiln and the",
        "roof, 12 layers.",
        "Needs: rough and dressed stone, brick (the kiln's stack), logs and planks, glass.",
    ]
    b.footing(-3, 3, -3, 3)
    b.set(4, -1, 1, "F")
    b.set(4, 0, 1, "Q")
    b.plan(0, """
        LwwwwwL
        w.S&S&w
        wQ....w
        wQ...Cw
        wQ....w
        w....Tw
        LwwDwwL
    """, x0=-3, z1=3)
    b.plan(1, """
        LwwwwwL
        w.I.I.w
        G.....G
        wQ....L
        G.....G
        w.....w
        LGw.wGL
    """, x0=-3, z1=3)
    b.plan(2, """
        LWWWWWL
        W.....W
        G.....G
        W.....L
        G.....G
        W.....W
        LWWLWWL
    """, x0=-3, z1=3)
    b.floor(3, -3, 3, -3, 3)
    b.roof([("x", -3, 3, -3, 3, 3, 1), ("hip", 1, 3, 1, 3, 7, 1, 3)], windows={(3, 5, 2), (2, 5, 1)})
    for y in range(4, 11):
        b.set(2, y, 2, "Z" if y < 10 else "S")
    b.set(0, 3, -4, "|")
    b.set(0, 2, -4, "j")
    b.set(0, 2, 2, "j")
    auto_lamps(b)
    return b


# ============================================================================ the smithy

@design
def smithy():
    """A stone forge open to the street and down its side between log posts under a steep gable to the street, two
    furnaces under a brick hood whose stack stands high over the ridge; the anvil, the grindstone and the quenching
    tub in sight of the road."""
    b = Building("smithy", 4, 4)
    b.header = [
        "The smithy: a stone forge under a steep gable to the street, open to the street and down its right side between",
        "log posts so the anvil, the grindstone and the quenching tub are in sight of the road. At the back two furnaces",
        "under a brick hood whose stack climbs through the roof and stands high over the ridge, smoking while the smith",
        "works; the anvil before them, a grindstone, a quenching tub (a cauldron), the smith's bench and its chest of",
        "finished tools.",
        "Footprint: 9 x 9 (walls 7 x 7, the eaves round them); one storey and the roof, 13 layers.",
        "Needs: dressed stone, brick (the hood and its stack), logs and planks.",
    ]
    b.footing(-3, 3, -3, 3)
    for x in range(-2, 3):
        for z in range(-2, 3):
            b.set(x, -1, z, "S")
    b.plan(0, """
        LSSSSSL
        S.UZU.S
        S....&S
        S).a...
        ST...VL
        S......
        L.....L
    """, x0=-3, z1=3)
    b.plan(1, """
        LSSSSSL
        S.ZZZ.S
        S.....S
        S......
        St....L
        S......
        L.....L
    """, x0=-3, z1=3)
    b.plan(2, """
        LWWWWWL
        W.ZZZ.W
        G.....W
        W......
        W.....L
        G......
        L.....L
    """, x0=-3, z1=3)
    b.plan(3, """
        L-ZZZ-L
        |.....|
        |.....|
        |.....|
        |.....L
        |.....|
        L-----L
    """, x0=-3, z1=3)
    b.roof([("z", -3, 3, -3, 3, 3, 1)], windows={(0, 5, -3)})
    for y in range(4, 12):
        for x in (-1, 0, 1):
            if y < 9 or x == 0:
                b.set(x, y, 2, "Z")
    auto_lamps(b)
    return b


# ============================================================================ the workshop

def gambrel(b, x0, x1, z0, z1, eaves, over, wall="W", windows=()):
    """A barn's roof whose ridge runs along z (its gables front and back): a steep lower pitch, two courses to a step,
    then the upper pitch at the usual slope to the ridge."""
    X0, X1, Z0, Z1 = x0 - over, x1 + over, z0 - over, z1 + over
    h, how = {}, {}
    UP = {"L": "<", "R": ">"}
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            dx0, dx1 = x - X0, X1 - x
            d = min(dx0, dx1)
            hh = eaves + 2 * d if d <= 1 else eaves + 2 + (d - 1)
            way = "R" if dx0 < dx1 else "L" if dx1 < dx0 else None
            h[(x, z)], how[(x, z)] = hh, way
            b.set(x, hh, z, "_" if way is None else UP[way])
            if d == 1:
                b.set(x, hh - 1, z, "R")                          # the steep pitch: a course under the step
    b.wall_roof_space([("z", x0, x1, z0, z1, eaves, over)], h, how, wall, windows)
    return h


@design
def workshop():
    """A timber workshop under a barn's gambrel roof with its gable to the street: wide open doors under a beam, the
    hayloft's door in the gable over them and the hoist beam out over the street with its lantern."""
    b = Building("workshop", 4, 4)
    b.header = [
        "The workshop: a long timber workroom on a stone plinth under a barn's roof (steep below, easier above) with its",
        "gable to the street, the gable's timbers showing; the wide doorway open under a beam, and over it in the gable",
        "the hayloft's door with the hoist beam out over the street and a lantern under it. Inside, the bench and the",
        "tailor's loom, a furnace, the stores of the trade (a chest, barrels), a cauldron, a bale, and the ladder up the",
        "back wall to the hayloft and its bales.",
        "Footprint: 9 x 9 (walls 7 x 7, the hoist and the eaves round them); one storey, the loft and the roof, 10",
        "layers.",
        "Needs: rough stone (the plinth), logs and planks, glass, hay.",
    ]
    b.footing(-3, 3, -3, 3)
    b.plan(0, """
        LwwwwwL
        wTNH.Uw
        w.....w
        w)...Qw
        L....QL
        wy...&w
        Lw...wL
    """, x0=-3, z1=3)
    b.plan(1, """
        LGwwwGL
        w..H..w
        G.....G
        w.....w
        L.....L
        G.....G
        Lw...wL
    """, x0=-3, z1=3)
    b.plan(2, """
        LWWWWWL
        W..H..W
        G.....G
        W.....W
        L.....L
        G.....G
        LW---WL
    """, x0=-3, z1=3)
    b.floor(3, -3, 3, -3, 3)
    b.set(0, 3, 2, "H")
    gambrel(b, -3, 3, -3, 3, 3, 1, windows={(0, 5, 3), (0, 6, 3)})
    for z in (-3, 3):                                             # the gables' timbers
        for x in (-2, 2):
            for y in range(4, 7):
                if b.get(x, y, z) == "W":
                    b.set(x, y, z, "L")
    b.set(0, 4, -3, "g")                                         # the hayloft's door in the gable
    b.set(0, 5, -3, "W")
    b.set(0, 6, -3, "-")
    b.set(0, 7, -4, "|")                                         # the hoist beam, its lantern under it
    b.set(0, 6, -4, "j")
    b.set(-1, 4, 2, "y")
    b.set(1, 4, 2, "y")
    b.set(-2, 4, -2, "y")
    auto_lamps(b)
    return b


# ============================================================================ the bank

@design
def bank():
    """A bank of dressed stone: four tall columns carrying a stone ledge and a pediment with a round window over the
    portico, a rough stone plinth, a hipped roof behind; the vault at the back behind its bars."""
    b = Building("bank", 4, 5)
    b.header = [
        "The bank: a house of business in dressed stone on a rough stone plinth, a storey of tall rooms. Its front",
        "stands a row back behind a portico of four tall stone columns carrying a stone ledge and over it the pediment,",
        "a round window in its middle; the roof is hipped back from it. The lamp hangs from the portico's ceiling over",
        "the door. A counter across the room with a lantern on its far end, the banker behind it; the lectern before the",
        "counter's end, where the bank's ledger lies open for anybody to read, turned to the room; and at the back the",
        "vault, walled in dressed stone, its strongboxes along the back wall. The vault's front is left open in the",
        "middle and over the counter side: the banker sets iron bars there, made of the village's own iron (Bank), so",
        "the gate and the grille are bars, and the coin can be seen and not touched. The hanging lanterns hang flush",
        "under the ceiling: never over a walkway, never at head height.",
        "Footprint: 9 x 11 (walls 7 x 7 behind the portico, the ledge and the eaves round them); one storey and the roof,",
        "10 layers.",
        "Needs: dressed stone in quantity, rough stone, logs and planks, glass.",
    ]
    for x in range(-3, 4):
        for z in range(-4, 5):
            b.set(x, -1, z, "F" if x in (-3, 3) or z in (-4, 4) else "f")
    b.plan(0, """
        wwwwwww
        wQQ.QQw
        w.....w
        SSS.SSS
        w.....w
        w.SSSSw
        w....5w
        wwwDwww
        S.S.S.S
    """, x0=-3, z1=4)
    b.plan(1, """
        SSSSSSS
        S.....S
        S.....S
        SS...SS
        G.....G
        S....lS
        G.....G
        SGG.GGS
        S.S.S.S
    """, x0=-3, z1=4)
    b.plan(2, """
        SSSSSSS
        S.....S
        S.....S
        SSSSSSS
        G.....G
        S.....S
        G.....G
        SGGSGGS
        S.S.S.S
    """, x0=-3, z1=4)
    b.plan(3, """
        SSSSSSS
        S.j...S
        S.....S
        SSSSSSS
        S.....S
        S..j..S
        S.....S
        SSSSSSS
        S.SjS.S
    """, x0=-3, z1=4)
    b.floor(4, -3, 3, -4, 4, corner="S", along_x="S", along_z="S")
    b.roof([("hip", -3, 3, -4, 4, 4, 1), ("z", -3, 3, -4, -2, 4, 1)], wall="S")
    b.set(0, 6, -4, "O")                                          # the round window in the pediment
    for x in range(-3, 4):                                        # the stone ledge along the front under it
        if b.get(x, 4, -5) == ".":
            b.set(x, 4, -5, "k")
    auto_lamps(b)
    return b


# ============================================================================ the post office

@design
def postoffice():
    """A small timber office on a stone footing with its gable to the street, a clock turret of stone on the gable's
    peak and a flagpole at the back; the letter cask by the door and a tall post lamp at the corner."""
    b = Building("postoffice", 4, 4)
    b.header = [
        "The post office (the Stone Age): a small timber office on a stone footing under a steep roof, its gable over",
        "the door, and on the gable's peak a little stone turret with the clock's glass face in it (lit at night), a",
        "flagpole on the back gable. Inside, a counter across the room with a way through the middle, the clerk's lectern",
        "behind it, and the pigeonholes (a row of barrels) along the back wall, where the letters wait for the round or",
        "for a carrier going their way. A lantern stands at each end of the counter and one hangs over the room. Its name",
        "goes on the sign by the door (TownLife), and a player posts a letter there (Post). The letter cask by the door,",
        "where the post is left, and a tall post lamp at the corner.",
        "Footprint: 9 x 9 (walls 7 x 7, the step, the cask, the lamp and the eaves round them); one storey and the roof,",
        "13 layers.",
        "Needs: rough and dressed stone, logs and planks, glass.",
    ]
    for x in range(-3, 4):
        for z in range(-3, 4):
            b.set(x, -1, z, "F")
    b.set(0, -1, -4, "k")
    b.plan(0, """
        LwwwwwL
        wQQKQQw
        w..r..w
        w==.==w
        w.....w
        w.....w
        LwwDwwL
        P....Q.
    """, x0=-3, z1=3)
    b.plan(1, """
        LwwGwwL
        w.....w
        G.....G
        wl...lw
        G.....G
        w.....w
        LGw.wGL
        P......
    """, x0=-3, z1=3)
    b.plan(2, """
        LWWWWWL
        W.....W
        G.....G
        L.....L
        G.....G
        W.....W
        LWWLWWL
        P......
    """, x0=-3, z1=3)
    b.floor(3, -3, 3, -3, 3)
    b.set(-3, 3, -4, "l")
    b.roof([("z", -3, 3, -3, 3, 3, 1)], windows={(0, 4, -3), (0, 5, -3)})
    # the clock turret on the front gable's peak: stone, its glass face to the street, a little roof over it
    for z in (-3, -2):
        for x in (-1, 0, 1):
            for y in (7, 8, 9):
                b.set(x, y, z, "S")
        b.set(-1, 10, z, ">")
        b.set(1, 10, z, "<")
        b.set(0, 10, z, "S")
        b.set(0, 11, z, "_")
    b.set(0, 8, -3, "O")
    for y in (8, 9, 10):                                          # the flagpole on the back gable
        b.set(0, y, 3, "P")
    b.set(0, 3, -4, "|")
    b.set(0, 2, -4, "j")
    auto_lamps(b)
    return b


# ============================================================================ the auction house

@design
def auction():
    """A brick hall on a stone plinth whose roof carries a windowed clerestory along its ridge, a gable to the street
    with a tall window; the lots waiting by the door."""
    b = Building("auction", 4, 5)
    b.header = [
        "The auction house: the market day's auction under a roof, once a town of the Iron Age has held a few on its",
        "square (entity/Auctions). A brick hall on a stone plinth, its roof carrying a timber clerestory along the ridge",
        "with windows down both sides, tall windows down the walls and a tall window over the door; the lots waiting for",
        "the hammer out by the door: casks and a bale. At the back the barrels the lots wait in, a bookshelf of the sales",
        "books either side with a lantern standing on each; before them the auctioneer's rostrum (a lectern), the",
        "auctioneer behind it; open floor where the lot is held up, and three rows of benches either side of the aisle",
        "for the bidders, twelve places in all. A lamp hung flush under the ceiling over the benches by each wall.",
        "Footprint: 9 x 11 (walls 7 x 9, the step and the lots before them, the eaves round them); one storey and the",
        "roof, 12 layers.",
        "Needs: brick, dressed stone, logs and planks, glass, hay.",
    ]
    b.footing(-3, 3, -4, 4)
    for x, c in ((-3, "F"), (-2, "F"), (0, "k"), (2, "F"), (3, "F")):
        b.set(x, -1, -5, c)
    b.plan(0, """
        SSSSSSS
        SKQQQKS
        SK...KS
        S..r..S
        S.....S
        Svv.vvS
        Svv.vvS
        Svv.vvS
        SSSDSSS
        QQ...yQ
    """, x0=-3, z1=4)
    b.plan(1, """
        SZZZZZS
        Zl...lZ
        Z.....Z
        G.....G
        Z.....Z
        G.....G
        Z.....Z
        G.....G
        SGZ.ZGS
    """, x0=-3, z1=4)
    b.plan(2, """
        SZZZZZS
        Z.....Z
        Z.....Z
        G.....G
        Z.....Z
        G.....G
        Z.....Z
        G.....G
        SZZGZZS
    """, x0=-3, z1=4)
    b.plan(3, """
        SZZZZZS
        Z.....Z
        Z.....Z
        Z.....Z
        Z.....Z
        Z.....Z
        Z.....Z
        Z.....Z
        SZZGZZS
    """, x0=-3, z1=4)
    b.floor(4, -3, 3, -4, 4)
    b.roof([("z", -3, 3, -4, 4, 4, 1, None, 7), ("z", -1, 1, -4, 4, 8, 1, 7)], wall="Z",
           windows={(x, 8, z) for x in (-1, 1) for z in (-3, -1, 1, 3)})
    for x in (-1, 1):
        for z in range(-4, 5):
            if b.get(x, 8, z) in ("Z", "G"):
                b.set(x, 8, z, "G" if b.get(x, 8, z) == "G" else "W")
    auto_lamps(b)
    return b


# ============================================================================ the trading post

@design
def tradingpost():
    """The emerald trader's stall as a little log cabin with a false front: a tall square board over the open stall,
    log sides with a window, the counter of barrels across the front, the goods along the back under a log lintel, a
    lantern on a bracket out under the board."""
    b = Building("tradingpost", 3, 3)
    b.header = [
        "[emerald] The Trading Post: the emerald trader's stall (entity/EmeraldTrader), where it sets out for the",
        "villagers' villages in the morning and comes home to with the emeralds. A little log cabin on a stone footing",
        "under a steep roof, a tall square board standing over its front for its sign with a window in it; its sides",
        "laid in logs over a low stone wall with a window in each, its front open over a counter of barrels with a gap",
        "to come in by, and its back open over the goods under a log lintel: the trader's chest between two barrels. The",
        "lectern with the trading book (the villages it knows and what their villagers sell) against the left wall; a",
        "lantern hung from a beam end out under the board.",
        "Footprint: 7 x 7 (walls 5 x 5, the eaves round them); one storey and the roof, 9 layers.",
        "Needs: logs, rough stone, planks, glass.",
    ]
    for x in range(-2, 3):
        for z in range(-2, 3):
            b.set(x, -1, z, "F")
    b.plan(0, """
        LQCQL
        w...w
        6...w
        w...w
        LQ.QL
    """, x0=-2, z1=2)
    b.plan(1, """
        L...L
        |...|
        G...G
        |...|
        L...L
    """, x0=-2, z1=2)
    b.plan(2, """
        L---L
        |...|
        |...|
        |...|
        L---L
    """, x0=-2, z1=2)
    b.plan(3, """
        L---L
        |...|
        |...|
        |...|
        L---L
    """, x0=-2, z1=2)
    b.roof([("z", -2, 2, -2, 2, 3, 1)], windows={(0, 4, 2)}, open_cells={(x, -3) for x in range(-3, 4)})
    # the false front: a tall board over the stall, square-topped above the gable, a slab along its head
    for x in range(-2, 3):
        for y in range(4, 7):
            b.set(x, y, -2, "W")
        b.set(x, 7, -2, "_")
    for y in (4, 5, 6):
        b.set(-2, y, -2, "L")
        b.set(2, y, -2, "L")
    b.set(0, 5, -2, "G")
    b.set(0, 3, -3, "|")
    b.set(0, 2, -3, "j")
    auto_lamps(b)
    return b


# ============================================================================ the market

@design
def market():
    """An open market hall on log posts under a broad hipped roof with a lantern cupola at its peak, the stalls' cloth
    awnings out along both sides, the well in its curb in the middle."""
    b = Building("market", 5, 5)
    b.header = [
        "The market: an open hall on log posts under a broad hipped roof, an open lantern on four posts at its peak, and",
        "the stalls' cloth awnings out along both sides under the eaves; the well in its stone curb in the middle of the",
        "hall. Stalls along both sides with their goods out (hay, barrels, the chests of the traders), a bench and a",
        "furnace for whatever needs making on the spot, lanterns hung from the beams.",
        "Footprint: 11 x 11 (the hall 9 x 9 on its posts, the awnings and the eaves round it); one storey and the roof,",
        "13 layers.",
        "Needs: logs and planks, rough and dressed stone (the floor and the curb), wool (the awnings).",
    ]
    for x in range(-4, 5):
        for z in range(-4, 5):
            b.set(x, -1, z, "F" if x in (-4, 4) or z in (-4, 4) else "S")
    b.plan(0, """
        L...L...L
        .Q..U..y.
        .).....T.
        .Q.SSS.y.
        L..S~S..L
        .Q.SSS.y.
        .T.....(.
        .Q.....y.
        L...L...L
    """, x0=-4, z1=4)
    for y in (1, 2, 3):
        for (x, z) in ((-4, -4), (0, -4), (4, -4), (-4, 0), (4, 0), (-4, 4), (0, 4), (4, 4)):
            b.set(x, y, z, "L")
    b.floor(4, -4, 4, -4, 4, inner=".")
    for z in range(-3, 4):
        b.set(0, 4, z, "|")
    for (x, z) in ((-4, 2), (4, 2), (-4, -2), (4, -2)):
        b.set(x, 3, z, "j")
    b.roof([("hip", -4, 4, -4, 4, 4, 1)])
    # the lantern at the peak: four posts on the roof's top, its own little roof over them
    for x in (-1, 1):
        for z in (-1, 1):
            b.set(x, 9, z, "P")
    for x in range(-1, 2):
        for z in range(-1, 2):
            b.set(x, 8, z, "R")
    b.roof([("hip", -1, 1, -1, 1, 10, 0, 9)])
    # the stalls' awnings out along both sides
    for x in (-5, 5):
        for z in (-3, -2, -1, 1, 2, 3):
            b.set(x, 2, z, "_")
            b.set(x, 3, z, "X")
    auto_lamps(b)
    return b


# ============================================================================ the checks

def footprint_lines():
    with open(SOUNDNESS, encoding="utf-8") as f:
        src = f.read()
    out = {}
    import re
    for m in re.finditer(r'"([a-z0-9_]+) (\d+) (\d+) (\d+) (\d+) (\w+)"', src):
        out[m.group(1)] = "%s %s %s %s %s %s" % m.groups()
    return out


# What each trade's premises must keep (no fewer than its old drawing held) and stay under (its _large: BigPremisesTest).
METRICS = {
    "counters": lambda c: c["counter"], "stock": lambda c: c["chest"] + c["cask"], "tables": lambda c: c["table"],
    "seats": lambda c: c["seat"], "kitchen": lambda c: c["oven"] + c["smoker"] + c["brewing"] + c.get("campfire", 0),
    "ovens": lambda c: c["oven"] + c["smoker"], "brewing": lambda c: c["brewing"], "cauldrons": lambda c: c["cauldron"],
    "beds": lambda c: c["bed"], "anvils": lambda c: c["anvil"], "grindstones": lambda c: c["grindstone"],
    "looms": lambda c: c["loom"], "benches": lambda c: c["bench"], "desks": lambda c: c["lectern"],
    "hearths": lambda c: c.get("campfire", 0) + c["oven"] + c["smoker"], "shelves": lambda c: c["shelf"],
}


# What each trade's larger tiers hold more of (BigPremisesTest.GROWS): the base must hold fewer than its _large.
GROWS = {
    "shop": ("counters", "stock"), "restaurant": ("tables", "seats", "kitchen"),
    "cafe": ("tables", "seats", "counters", "kitchen"), "tavern": ("tables", "seats", "counters", "hearths"),
    "bakery": ("ovens", "counters", "stock"), "brewery": ("brewing", "cauldrons", "stock"),
    "inn": ("beds", "tables", "seats"), "smithy": ("ovens", "anvils", "grindstones", "cauldrons"),
    "workshop": ("looms", "benches", "stock", "ovens", "cauldrons"), "store": ("counters", "stock", "benches"),
    "bank": ("counters", "desks", "stock"), "postoffice": ("counters", "desks", "stock"),
    "market": ("counters", "stock", "benches"), "tradingpost": ("counters", "stock", "desks"),
    "auction": ("counters", "desks", "stock"),
}


def counts(b):
    c = b.count()
    c["campfire"] = sum(1 for v in b.g.values() if v == "h")
    return c


def check(b, old):
    """What is wrong with a new drawing against the old one it replaces: its footprint, fewer of a working part, as
    many as its _large, a dark floor, a counter with no room for its tag."""
    faults = []
    fp = footprint_lines().get(b.name)
    gw, gd, fw, fd = b.extent()
    got = "%s %d %d %d %d %s" % (b.name, gw, gd, fw, fd, b.door_side())
    if fp is not None and fp != got:
        faults.append("footprint was %s, now %s" % (fp, got))
    c0, c1 = counts(old), counts(b)
    large = counts(load(b.name + "_large"))
    for m, f in METRICS.items():
        if f(c1) < f(c0):
            faults.append("%s: %d, was %d" % (m, f(c1), f(c0)))
        if m in GROWS.get(b.name, ()) and f(c1) >= f(large):
            faults.append("%s: %d, no fewer than its _large's %d" % (m, f(c1), f(large)))
    dark = dark_cells(b)
    if dark:
        faults.append("dark: %s" % dark[:6])
    if b.name in ("shop", "cafe", "store"):                      # the ones whose counters carry price tags (Cafe)
        for (p, why) in check_tags(b):
            if b.name == "store" and not (p[2] < 0 and p[1] == 0):    # the store's counters: the shop floor's
                continue
            faults.append("counter %s: %s" % (p, why))
    return faults


def main(names):
    bad = 0
    for name in names or sorted(DESIGNS):
        old = load(name + "_old")
        b = DESIGNS[name]()
        b.write()
        w, d, h = b.size()
        c = {k: v for k, v in counts(b).items() if v}
        print("%-12s %2d x %2d x %2d  %s" % (name, w, d, h, c))
        for f in check(b, old):
            print("    FAULT " + f)
            bad += 1
    return bad


if __name__ == "__main__":
    if os.environ.get("PYTHONHASHSEED") != "0":                   # the same drawings every run (the lamps' search
        os.environ["PYTHONHASHSEED"] = "0"                        # breaks ties in set order)
        os.execv(sys.executable, [sys.executable] + sys.argv)
    sys.exit(1 if main(sys.argv[1:]) else 0)
