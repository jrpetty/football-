package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every building grows up with its village, not only the houses (Grow does their gardens, brick
 * and second storeys): so a village that has come through the ages looks it, street by street.
 * <ul>
 * <li><b>The Stone Age:</b> the timber walls of the village's buildings are rebuilt in stone — the
 *     land's own (sandstone, terracotta, andesite) where the stores have it — and lamp posts go up
 *     either side of every door.</li>
 * <li><b>The Iron Age:</b> slate roofs (deepslate tiles) in place of the wooden ones, and dressed
 *     stone footings in place of the rough cobble.</li>
 * <li><b>The Diamond Age:</b> the great buildings of the place — the hall, the chapel, the library,
 *     the granary, the tavern, the guest house, the market, the towers — are roofed in copper,
 *     which goes green with the years; and moss gets into the old footings.</li>
 * </ul>
 * Done by the village's builders as town work, a few blocks a visit, and out of its stores, at
 * what each block really costs (Masonry): a block of stone bricks the masons cut for a stone wall,
 * a block of brick (or four fired bricks) for brick, slate dressed from the deep stone the miners
 * brought up, cut copper at nine ingots a block, moss only where the woodcutters brought vines, and
 * for a lamp post two planks and its light, a lantern if the smith has made one and a torch if
 * not. Where the stores cannot pay for what the age wants, the next best thing they can (a roof of
 * stone bricks for want of slate or copper), or the block is left as it is till they can. What
 * comes off goes back into the stores. Iron never goes on a roof.
 */
public final class Ages {

    private Ages() {}

    /** No walls or roof of their own to make over: they keep the look they were built with. */
    static final Set<String> AS_BUILT = Set.of("well", "gateway", "monument", "graveyard", "fortify", "pen", "platform",
        "wall", "column", "room", "fountain", "court", "park", "garden",
        "pitch", "range");                                                    // [batchC] a field and the butts: as built

    /** The village's great buildings: copper roofs in the Diamond Age. */
    static final Set<String> GREAT = Set.of("hall", "chapel", "library", "granary", "tavern", "guesthouse", "market",
        "watchtower", "lighthouse", "barracks", "belltower", "manor", "townhall",
        "restaurant");                                                        // [dining] as the themes have it (their @great)

    /** The buildings that go up a storey in the Iron Age: the meeting hall becomes a town hall, the tavern
     *  an inn with rooms over the bar, the library and the shops a floor of their own above. */
    public static final Set<String> TALL = Set.of("hall", "tavern", "library", "guesthouse", "shop", "cafe", "workshop",
        "brewery", "smithy", "granary");

    /** The look of a storey put on a building in the Iron Age: dressed stone under slate. */
    static final com.jrpetty.mcassistant.Showcase.Palette CIVIC = new com.jrpetty.mcassistant.Showcase.Palette(
        Blocks.STONE_BRICKS, Blocks.DARK_OAK_LOG, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES,
        Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_DOOR, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_FENCE_GATE, Blocks.RED_BED, Blocks.RED_CARPET);

    /** Each building's age once it has been made over for it (by its anchor), so it is not looked at again. */
    private static final Map<Long, Integer> DONE = new ConcurrentHashMap<>();

    public static void resetForTests() {
        DONE.clear();
    }

    /** [styles] A building's make-over to be looked at again (renovated to a new design: Renovation). */
    static void forget(BlockPos anchor) {
        DONE.remove(anchor.asLong());
    }

    /** The drawing standing at this building now (a grown house is a house2; a bigger or an older business's own:
     *  BigPremises.standing, so its renovation stamp is the building that stands, "bakery_large" or "shop_old"). */
    static String drawing(UUID village, Ledger.Building b) {
        // [styles] The town's theme's own drawing of it, if its theme has one (Themes.design).
        if (b.structure().equals("house") && Ledger.grown(village, b.anchor())) return Themes.design(village, "house2");
        if (Grow.tall(village, b.anchor())) return BigPremises.standing(Themes.design(village, b.structure() + Blueprints.TALL), b.anchor());
        return BigPremises.standing(Themes.design(village, b.structure()), b.anchor());   // [basedesign]
    }

    // ------------------------------------------------------------------ the looks of the ages

    /**
     * What a block of this style should be in this age, given what stands there now; null to leave it. [styles] The
     * theme's "ages" rules (the medieval theme's: stone walls in the Stone Age, slate roofs and dressed footings in the
     * Iron Age, copper on the great roofs and moss in the old footings in the Diamond Age, quartz under the great ones
     * in the Nether Age), the thatch re-roofed first.
     */
    @Nullable
    static BlockState look(@Nullable UUID village, Villages.Age age, String drawing, Blueprints.Style style, BlockState now, BlockPos pos,
                           @Nullable Block landStone) {
        return Themes.ageLook(village, Themes.of(village), age, drawing, style, now, pos, landStone);   // [build-world] the town's own
    }

    /** {@code to}, set the way {@code from} is set (a stair's facing and half, a slab's type). */
    static BlockState like(BlockState from, Block to) {
        BlockState s = to.defaultBlockState();
        for (Property<?> p : from.getProperties()) if (s.hasProperty(p)) s = copy(s, from, p);
        return s;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState s, BlockState from, Property<T> p) {
        return s.setValue(p, from.getValue(p));
    }

    /** Could the stores pay for a block of the new look (nothing taken)? Asked once a block a visit. */
    private static boolean canPay(ServerLevel level, Villages.Village v, BlockState want, @Nullable Homeland.Stone local,
                                  Map<Block, Boolean> known) {
        Block b = want.getBlock();
        Boolean k = known.get(b);
        if (k != null) return k;
        boolean can;
        if (local != null && b == local.block()) can = Masonry.canLand(level, v, local, 1);
        else can = Masonry.can(level, v, b);
        known.put(b, can);
        return can;
    }

    /** Pay for a block of the new look out of the stores, at what it really costs (Masonry); false if they cannot. */
    private static boolean pay(ServerLevel level, Villages.Village v, BlockState want, @Nullable Homeland.Stone local) {
        Block b = want.getBlock();
        if (local != null && b == local.block()) return Masonry.payLand(level, v, local);
        return Masonry.take(level, v, b);
    }

    /**
     * What a block of the new look will be, as far as the stores can pay: what the age wants, or the
     * next best thing (a roof in stone bricks for want of slate or copper; stone bricks for want of
     * brick), or null to leave it as it stands till they can. Moss is a nicety: no vines, no moss.
     * Nothing precious ever goes on a roof.
     */
    @Nullable
    static BlockState affordable(ServerLevel level, Villages.Village v, BlockState want, BlockState now,
                                 @Nullable Homeland.Stone local, Map<Block, Boolean> known) {
        if (Thatch.isThatch(now)) return Thatch.affordable(level, v, want, now);   // [workitems] tiles, or stone bricks for want of them
        Block b = want.getBlock();
        if (!Masonry.fitForARoof(b) && (b instanceof net.minecraft.world.level.block.StairBlock
                || b instanceof net.minecraft.world.level.block.SlabBlock)) return null;
        if (canPay(level, v, want, local, known)) return want;
        if (b == Blocks.MOSSY_STONE_BRICKS || b == Blocks.MOSSY_COBBLESTONE) {
            // No moss to be had: the Iron Age's dressed footing, if it is still rough cobble.
            BlockState dressed = Blocks.STONE_BRICKS.defaultBlockState();
            return now.is(Blocks.COBBLESTONE) && canPay(level, v, dressed, local, known) ? dressed : null;
        }
        if (b == Blocks.BRICKS || b == Blocks.POLISHED_DIORITE) {          // [build-world] a whitewash short of diorite too
            BlockState dressed = Blocks.STONE_BRICKS.defaultBlockState();
            return !now.is(Blocks.STONE_BRICKS) && canPay(level, v, dressed, local, known) ? dressed : null;
        }
        boolean copper = b == Blocks.CUT_COPPER || b == Blocks.CUT_COPPER_STAIRS || b == Blocks.CUT_COPPER_SLAB;
        boolean slate = b == Blocks.DEEPSLATE_TILES || b == Blocks.DEEPSLATE_TILE_STAIRS || b == Blocks.DEEPSLATE_TILE_SLAB;
        boolean wooden = now.is(BlockTags.WOODEN_STAIRS) || now.is(BlockTags.WOODEN_SLABS) || now.is(BlockTags.PLANKS);
        if (copper && !wooden) return null;                         // slated or stone already: it waits for copper
        if (copper) {
            // A wooden roof the stores cannot copper: slate it, as the Iron Age would have.
            Block tile = b == Blocks.CUT_COPPER_STAIRS ? Blocks.DEEPSLATE_TILE_STAIRS
                : b == Blocks.CUT_COPPER_SLAB ? Blocks.DEEPSLATE_TILE_SLAB : Blocks.DEEPSLATE_TILES;
            BlockState slated = tile == Blocks.DEEPSLATE_TILES ? tile.defaultBlockState() : like(now, tile);
            if (canPay(level, v, slated, local, known)) return slated;
            b = tile;
            slate = true;
        }
        if (slate) {
            // No slate (the mines never went deep enough): stone bricks, cut by the masons.
            Block stone = b == Blocks.DEEPSLATE_TILE_STAIRS ? Blocks.STONE_BRICK_STAIRS
                : b == Blocks.DEEPSLATE_TILE_SLAB ? Blocks.STONE_BRICK_SLAB : Blocks.STONE_BRICKS;
            BlockState instead = stone == Blocks.STONE_BRICKS ? stone.defaultBlockState() : like(now, stone);
            return canPay(level, v, instead, local, known) ? instead : null;
        }
        return null;
    }

    // ------------------------------------------------------------------ the work

    /** Up to so many blocks of work on the village's buildings for its age. Returns the blocks changed. */
    public static int work(ServerLevel level, Villages.Village v, int budget) {
        UUID id = v.id();
        Villages.Age age = Villages.ageOf(id);
        if (age.ordinal() < Villages.Age.STONE.ordinal() || budget <= 0) return 0;
        int done = 0;
        // The Iron Age's second storeys first, one building at a time, oldest first: the new storey
        // then gets the age's make-over with the rest.
        if (age.ordinal() >= Villages.Age.IRON.ordinal()) {
            for (Ledger.Building b : Ledger.buildings(id)) {
                if (!TALL.contains(b.structure()) || Grow.tall(id, b.anchor()) || !Land.areaLoaded(level, b.anchor(), 9)) continue;
                if (!Blueprints.has(b.structure() + Blueprints.TALL)) continue;
                done += Grow.raise(level, v, b, b.structure(), b.structure() + Blueprints.TALL, budget, Themes.palette(id, "civic", CIVIC), false);   // [styles]
                if (Grow.raisingNow(id, b.anchor()) || done >= budget) return done;
                // Not begun: the stores could not pay for it yet. The make-overs go on meanwhile.
                break;
            }
        }
        for (Ledger.Building b : Ledger.buildings(id)) {
            if (AS_BUILT.contains(b.structure()) || !Land.areaLoaded(level, b.anchor(), 9)) continue;
            if (HousingMarket.isPrivate(id, b.anchor())) continue;     // [econ-housing] a folk's own house keeps the look it paid for
            if (Beliefs.untouchable(id, b)) continue;                    // [culture2] the founders' first house, as they left it
            if (DONE.getOrDefault(b.anchor().asLong(), -1) >= age.ordinal()) continue;
            if (Grow.raisingNow(id, b.anchor())) continue;
            // A house waiting on (or raising) its second storey is Grow's first: its old roof is coming off.
            if (b.structure().equals("house") && age.ordinal() >= Villages.Age.IRON.ordinal()
                    && (!Ledger.grown(id, b.anchor()) || Ledger.raising(id, b.anchor()))) continue;
            int n = Laid.each(level, id, null, b.anchor(), budget - done, 300L, k -> makeOver(level, v, b, age, k, false));   // [laid418]
            done += n;
            if (n > 0) break;                                             // one building at a time
            // Nothing done: finished (not looked at again this age), or waiting on the stores (the
            // next building is looked at instead of standing about).
            if (fullyDone(level, v, b, age)) DONE.put(b.anchor().asLong(), age.ordinal());
        }
        return done;
    }

    /** Is there nothing left to make over on this building for its age? */
    static boolean fullyDone(ServerLevel level, Villages.Village v, Ledger.Building b, Villages.Age age) {
        String plan = drawing(v.id(), b);
        if (!Blueprints.has(plan)) return true;
        Homeland.Stone local = Homeland.walls(v.id());
        Block land = local != null && Masonry.canLand(level, v, local, 16) ? local.block() : null;
        for (BuildGoal.Placement p : BuildGoal.plan(plan, b.anchor(), b.facing(), 13)) {
            if (p.part() != BuildGoal.Part.BLOCK) continue;
            BlockState want = look(v.id(), age, plan, p.style(), level.getBlockState(p.pos()), p.pos(), land);
            if (want != null && !Architecture.ageMayChange(v.id(), b, p.style(), level.getBlockState(p.pos()))) want = null;   // [culture2] a shingle roof kept
            // Moss is a nicety: a footing waiting on vines that never come is not work left undone.
            if (want != null && !want.is(Blocks.MOSSY_COBBLESTONE) && !want.is(Blocks.MOSSY_STONE_BRICKS)) return false;
        }
        return lampsDone(level, v, b, plan);
    }

    /**
     * Make a building over for its age, up to so many blocks: its walls, roof and footings, then
     * the lamp posts by its door. Paid out of the stores (unless {@code free}: the showcase, tests);
     * what comes off goes back in. Returns the blocks changed.
     */
    public static int makeOver(ServerLevel level, Villages.Village v, Ledger.Building b, Villages.Age age, int budget,
                               boolean free) {
        // [lag447] On one count of the stores: every block of an old roof had every chest in the town counted for it, four tenths of a second at a go.
        return Market.counting(() -> madeOver(level, v, b, age, budget, free));
    }

    private static int madeOver(ServerLevel level, Villages.Village v, Ledger.Building b, Villages.Age age, int budget, boolean free) {
        String plan = v == null ? b.structure() : drawing(v.id(), b);
        if (!Blueprints.has(plan)) return 0;
        Homeland.Stone local = v == null ? null : Homeland.walls(v.id());
        Block land = local != null && Masonry.canLand(level, v, local, 16) ? local.block() : null;
        java.util.List<BuildGoal.Placement> todo = new java.util.ArrayList<>();
        Map<Block, Boolean> known = new HashMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan(plan, b.anchor(), b.facing(), 13)) {
            if (p.part() != BuildGoal.Part.BLOCK) continue;
            BlockState now = level.getBlockState(p.pos());
            BlockState want = look(v == null ? null : v.id(), age, plan, p.style(), now, p.pos(), land);
            if (want != null && v != null && !Architecture.ageMayChange(v.id(), b, p.style(), now)) want = null;   // [culture2] a shingle roof kept
            // Only what the stores can pay for: a builder is not called out to stand by a wall
            // waiting on stone that is not there.
            if (want != null && !free) want = affordable(level, v, want, now, local, known);
            if (want != null) todo.add(p);
        }
        int n = 0;
        if (!todo.isEmpty()) {
            if (!free && !TownJobs.atWork(level, v, "walls", b.anchor(), workWords(age, plan))) return 0;
            Map<Item, Integer> back = new HashMap<>();
            for (BuildGoal.Placement p : todo) {
                if (n >= budget) break;
                BlockState now = level.getBlockState(p.pos());
                BlockState want = look(v == null ? null : v.id(), age, plan, p.style(), now, p.pos(), land);
                if (want == null) continue;
                if (!free) {
                    want = affordable(level, v, want, now, local, known);
                    if (want == null) continue;
                    if (!pay(level, v, want, local)) {
                        known.put(want.getBlock(), false);                // run out: the next block may be of something else
                        continue;
                    }
                    // What comes out goes back into the stores (and for moss, the block it was worked
                    // into: the stores paid a block and a vine, and get the block back).
                    back.merge(now.getBlock().asItem(), 1, Integer::sum);
                }
                level.setBlock(p.pos(), want, 3);
                n++;
            }
            if (!free) for (Map.Entry<Item, Integer> e : back.entrySet()) Crafts.giveBack(level, v, e.getKey(), e.getValue());
            if (n > 0) return n;
        }
        return n + lamps(level, v, b, plan, free);
    }

    private static String workWords(Villages.Age age, String drawing) {
        String plan = Themes.structure(drawing);                                   // [styles] without its theme or storey
        String what = Villages.spoken(plan);
        if (age.ordinal() >= Villages.Age.DIAMOND.ordinal() && GREAT.contains(plan)) return "roofing " + what + " in copper";
        if (age.ordinal() >= Villages.Age.IRON.ordinal()) return "slating the roof of " + what;
        return "rebuilding " + what + " in stone";
    }

    // ------------------------------------------------------------------ lamp posts

    /** How far out from a door its lamp posts may stand at most (past a porch or the eaves), and how far to either side. */
    private static final int LAMP_MOST_OUT = 4, LAMP_ASIDE = 2;

    /**
     * Where the lamp posts by a building's doors go: either side of each ground-floor door, on the first row out in
     * front that is clear of the building and its eaves (the town's gate keeps a building's own ground, its porch and
     * the ground under its eaves, for the building: a post set a step out from a door under a porch was refused there
     * for ever). A door with no such row within reach has no posts.
     */
    static java.util.List<BlockPos> lampSpots(Ledger.Building b, String plan) {
        java.util.List<BuildGoal.Placement> parts = BuildGoal.plan(plan, b.anchor(), b.facing(), 13);
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (BuildGoal.Placement p : parts) {                     // the building's reach on the ground, eaves and porch included
            if (p.part() == BuildGoal.Part.CLEAR) continue;
            x0 = Math.min(x0, p.pos().getX());
            x1 = Math.max(x1, p.pos().getX());
            z0 = Math.min(z0, p.pos().getZ());
            z1 = Math.max(z1, p.pos().getZ());
        }
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        Direction front = b.facing().getOpposite();
        for (BuildGoal.Placement p : parts) {
            if (p.part() != BuildGoal.Part.DOOR || p.pos().getY() != b.anchor().getY()) continue;
            for (int step = 1; step <= LAMP_MOST_OUT; step++) {
                BlockPos ahead = p.pos().relative(front, step);
                BlockPos left = ahead.relative(front.getClockWise(), LAMP_ASIDE), right = ahead.relative(front.getCounterClockWise(), LAMP_ASIDE);
                if (within(left, x0, x1, z0, z1) || within(right, x0, x1, z0, z1)) continue;
                out.add(left);
                out.add(right);
                break;
            }
        }
        return out;
    }

    private static boolean within(BlockPos q, int x0, int x1, int z0, int z1) {
        return q.getX() >= x0 && q.getX() <= x1 && q.getZ() >= z0 && q.getZ() <= z1;
    }

    /** Is every lamp post this building can have up (a spot out in the street or on the square never has one)? */
    static boolean lampsDone(ServerLevel level, @Nullable Villages.Village v, Ledger.Building b, String plan) {
        for (BlockPos s : lampSpots(b, plan)) if (lampFits(level, s) && !inTheWay(v, s)) return false;
        return true;
    }

    /** Out in the street or on the square: no lamp post there. */
    private static boolean inTheWay(@Nullable Villages.Village v, BlockPos s) {
        if (v == null) return false;
        int dx = s.getX() - v.centre().getX(), dz = s.getZ() - v.centre().getZ();
        return Layouts.street(v, dx, dz) || com.jrpetty.mcassistant.village.TownPlan.isSquare(dx, dz);
    }

    /** Open ground for a post and its lamp: air for two above firm ground, nobody's path or field. */
    private static boolean lampFits(ServerLevel level, BlockPos s) {
        if (level.getBlockState(s).is(BlockTags.FENCES)) return false;
        return level.getBlockState(s).isAir() && level.getBlockState(s.above()).isAir()
            && level.getBlockState(s.below()).isFaceSturdy(level, s.below(), Direction.UP)
            && !level.getBlockState(s.below()).is(Blocks.FARMLAND) && !level.getBlockState(s.below()).is(Blocks.DIRT_PATH);
    }

    /** Lamp posts by the doors (from the Stone Age): a fence post of two planks, and on it a lantern if the
     *  smith has made one (Masonry: a lantern is iron), else a torch. */
    static int lamps(ServerLevel level, @Nullable Villages.Village v, Ledger.Building b, String plan, boolean free) {
        if (v != null && Villages.ageOf(v.id()).ordinal() < Villages.Age.STONE.ordinal() && !free) return 0;
        int n = 0;
        for (BlockPos s : lampSpots(b, plan)) {
            if (!lampFits(level, s) || inTheWay(v, s)) continue;            // never out in the street or on the square
            if (v != null && !TownBlocks.mayAll(level, v, TownBlocks.Why.LAMP, s, s.above())) continue;   // [integrity] nobody's porch or way in
            Block light = Themes.streetLight(v == null ? null : v.id());   // [styles] the theme's light
            if (!free) {
                if (!TownJobs.atWork(level, v, "walls", s, "putting up lamp posts")) return n;
                if (!Masonry.canLight(level, v)) return n;
                if (!Crafts.usePlanks(level, v, 2)) return n;
                light = Masonry.light(level, v);
                if (light == null) {
                    Crafts.store(level, v, new net.minecraft.world.item.ItemStack(TownWood.item(level, v, Items.OAK_PLANKS), 2));
                    return n;
                }
            }
            BlockState post = Themes.streetPost(v == null ? null : v.id()).defaultBlockState();
            // [build-world] Joined to what stands beside it, as a post a player sets is (a fence post by a wall stood apart from it).
            level.setBlock(s, Block.updateFromNeighbourShapes(post, level, s), 3);   // [styles] the theme's post
            level.setBlock(s.above(), light.defaultBlockState(), 3);
            n += 2;
        }
        return n;
    }

    /** A building made over for an age all at once, for nothing (the showcase, tests). */
    public static void now(ServerLevel level, @Nullable Villages.Village v, Ledger.Building b, Villages.Age age) {
        for (int i = 0; i < 8; i++) if (makeOver(level, v, b, age, 10000, true) == 0) break;
    }
}
