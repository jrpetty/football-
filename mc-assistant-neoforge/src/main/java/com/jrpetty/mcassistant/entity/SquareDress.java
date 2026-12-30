package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.VillageBoardBlock;
import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * [life28] The square as a square: one even pavement inside the wall, nothing loose left standing on it, and the wall
 * round it one wall.
 *
 * <p>A grown town's square, filmed from the air at dusk, read as a ruin: its floor a patchwork of cobble, gravel and
 * andesite with squares of turf and holes in it, a tree grown up inside it, two crafting tables stacked by a chest that
 * hands had set down to craft at, odd stray blocks; its wall in gaps of every height, with spires of stone where the
 * builders had stood their footholds and stray red bricks in it; the notice board left hanging in the air over ground
 * levelled from under its posts. Made good (with SquareMend, once a town; the stray things swept again now and then):
 * <ul>
 * <li><b>The floor</b>: every column inside the wall that is the square's (no building's) laid at the square's level in
 *     one pattern: a border of stone bricks round the inside of the wall, a chequer of stone bricks and polished andesite
 *     over the rest, and chiselled stone at the heart. What grew on it (turf, flowers, a tree that seeded itself) is
 *     cleared; the stalls, the lamps, the benches, the well and whatever else the town put there on purpose are left.</li>
 * <li><b>Loose things</b>: a crafting table, a furnace, a chest or a barrel standing loose on the square (no building's,
 *     no stall's), or a stray block of stone, earth or planks on it, taken up into the stores, a chest's goods with it.
 *     (Nobody sets a table down there now: CraftGoal crafts at the stores' bench on the town's open ground, TownGround.)</li>
 * <li><b>The wall</b>: taken down to the ground and laid again whole, to its one drawing (BuildGoal's "fortify": three
 *     courses and a coping, a squat tower at each corner, a pillar and a lantern each side of the four gates on the
 *     avenues), all of stone bricks, on the level ground; where the ground outside stands higher (a hillside town) the
 *     wall is the terrace's retaining wall and the gate steps up to the street in stone stairs.</li>
 * <li><b>The board</b>: taken down and put up again on its posts on the square's edge.</li>
 * </ul>
 * [organic] Nothing laid out of nothing: the wall's old courses and the strays taken down are kept to be laid again
 * ({@link Pay}), and every block more (the pavement, the fill under it, the wall's new stones, the terrace's face) comes
 * out of the town's stores block for block; a block the stores cannot give is left unlaid (the floor unpaved there, the
 * wall short a stone) for the town's own mending to finish (Restore, the street works). What is left over goes back
 * into the stores.
 */
public final class SquareDress {

    private SquareDress() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    static final int INSIDE = TownPlan.PLAZA - 1, WALL = TownPlan.PLAZA;

    /** [organic] One dressing's purse: the blocks it took down, to be laid again before anything is taken from the stores. */
    static final class Pay {
        final java.util.Map<net.minecraft.world.item.Item, Integer> up = new java.util.HashMap<>();
        int fromUp, fromStores, unpaid;

        /** A block of building stuff taken down, kept to lay again. */
        void down(BlockState s) {
            if (s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock      // [health380] a door is one door, not one a half
                && s.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) return;
            net.minecraft.world.item.Item it = s.getBlock().asItem();
            if (it != net.minecraft.world.item.Items.AIR) up.merge(it, 1, Integer::sum);
        }

        /** Pay for one block of this: out of what came down, else the stores. False (laid nothing) if neither has it. */
        boolean pay(ServerLevel level, Villages.Village v, BlockState st) {
            boolean ok = take(level, v, st);
            if (ok) Mint.placed("SquareDress", true);
            else unpaid++;
            return ok;
        }

        /**
         * [organic] Pay for one block of the drawing's stone, or, short of it, of the plainer stone it may be laid in: the
         * pavement's polished andesite and chiselled bricks in stone bricks, stone bricks in cobblestone, the coping's
         * brick slab (or one cut from a brick) in a cobblestone slab (or a block of cobble), the gate's brick stairs in cobblestone stairs, and the
         * pillars' lanterns in torches: a town's stores mostly hold cobble, and the old wall that came down was mostly
         * cobble. What was laid, or null (nothing laid) if none of them is to be had.
         */
        @javax.annotation.Nullable
        BlockState lay(ServerLevel level, Villages.Village v, BlockState st) {
            for (BlockState c : plainer(st)) {
                if (!take(level, v, c)) continue;
                Mint.placed("SquareDress", true);
                return c;
            }
            unpaid++;
            return null;
        }

        private boolean take(ServerLevel level, Villages.Village v, BlockState st) {
            net.minecraft.world.item.Item it = st.getBlock().asItem();
            if (it == net.minecraft.world.item.Items.AIR) return false;
            if (up.getOrDefault(it, 0) > 0) {
                up.merge(it, -1, Integer::sum);
                fromUp++;
                return true;
            }
            if (TownWork.take(level, v, s -> s.is(it) && s.isComponentsPatchEmpty(), 1)) {
                fromStores++;
                return true;
            }
            // A slab cut from a block of its stone (one block, two slabs): the other half kept to lay, or back to the stores.
            Block whole = st.is(Blocks.STONE_BRICK_SLAB) ? Blocks.STONE_BRICKS : st.is(Blocks.COBBLESTONE_SLAB) ? Blocks.COBBLESTONE : null;
            if (whole != null && take(level, v, whole.defaultBlockState())) {
                up.merge(it, 1, Integer::sum);
                return true;
            }
            return false;
        }

        /** Pay for a block of fill under the floor: earth or rubble out of what came down, else the stores. */
        boolean fill(ServerLevel level, Villages.Village v) {
            for (java.util.Map.Entry<net.minecraft.world.item.Item, Integer> e : up.entrySet()) {
                if (e.getValue() > 0 && GroundCrew.FILL_STUFF.test(new ItemStack(e.getKey()))) {
                    e.setValue(e.getValue() - 1);
                    fromUp++;
                    Mint.placed("SquareDress fill", true);
                    return true;
                }
            }
            if (TownWork.take(level, v, GroundCrew.FILL_STUFF, 1)) {
                fromStores++;
                Mint.placed("SquareDress fill", true);
                return true;
            }
            unpaid++;
            return false;
        }

        /** What came down and was not laid again, back into the stores. */
        void settle(ServerLevel level, Villages.Village v) {
            for (java.util.Map.Entry<net.minecraft.world.item.Item, Integer> e : up.entrySet()) {
                for (int left = e.getValue(); left > 0; left -= 64) {
                    TownWork.give(level, v, new ItemStack(e.getKey(), Math.min(64, left)));
                }
            }
            up.clear();
        }
    }

    /** [organic] This block, then the plainer ones it may be laid in instead (Pay.lay), best first. */
    static java.util.List<BlockState> plainer(BlockState st) {
        Block b = st.getBlock();
        BlockState bricks = Blocks.STONE_BRICKS.defaultBlockState(), cobble = Blocks.COBBLESTONE.defaultBlockState();
        if (b == Blocks.POLISHED_ANDESITE || b == Blocks.CHISELED_STONE_BRICKS) return java.util.List.of(st, bricks, cobble);
        if (b == Blocks.STONE_BRICKS) return java.util.List.of(st, cobble);
        if (b == Blocks.STONE_BRICK_SLAB) return java.util.List.of(st, Blocks.COBBLESTONE_SLAB.withPropertiesOf(st), cobble);
        if (b == Blocks.STONE_BRICK_STAIRS) return java.util.List.of(st, Blocks.COBBLESTONE_STAIRS.withPropertiesOf(st));
        if (b == Blocks.LANTERN) return java.util.List.of(st, Blocks.TORCH.defaultBlockState());
        return java.util.List.of(st);
    }

    /** The pavement's pattern at this offset from the heart. */
    static Block paving(int dx, int dz) {
        int d = Math.max(Math.abs(dx), Math.abs(dz));
        if (d <= 1) return Blocks.CHISELED_STONE_BRICKS;
        if (d == INSIDE) return Blocks.STONE_BRICKS;
        return (Math.abs(dx) + Math.abs(dz)) % 2 == 0 ? Blocks.STONE_BRICKS : Blocks.POLISHED_ANDESITE;
    }

    /** Is this a block the pavement may be laid over / in place of (earth, turf, paving, a path)? */
    static boolean floor(Level level, BlockPos p, BlockState s) {
        return Terraform.earth(s) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND) || SiteWork.townPaving(level, p, s)
            || s.is(Blocks.POLISHED_ANDESITE) || s.is(Blocks.CHISELED_STONE_BRICKS) || s.is(Blocks.ANDESITE);
    }

    /** A loose fixture on the open ground: a workstation, a chest, a barrel. */
    static boolean fixture(BlockState s) {
        Block b = s.getBlock();
        return b == Blocks.CRAFTING_TABLE || b == Blocks.FURNACE || b == Blocks.BLAST_FURNACE || b == Blocks.SMOKER
            || b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST || b == Blocks.BARREL || b == Blocks.FLETCHING_TABLE
            || b == Blocks.SMITHING_TABLE || b == Blocks.CARTOGRAPHY_TABLE || b == Blocks.LOOM || b == Blocks.STONECUTTER
            || b == Blocks.GRINDSTONE || b == Blocks.COMPOSTER;
    }

    /** What grows on it (turf, flowers, saplings, leaves; not a log: see treeLog). */
    static boolean plant(BlockState s) {
        return s.is(BlockTags.LEAVES) || !s.is(BlockTags.LOGS) && Terraform.growth(s);
    }

    /** The town's furniture on the square, kept where it stands (the floor laid under it): a lamp, a bench, a sign... */
    static boolean furniture(BlockState s) {
        return s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.is(BlockTags.FENCE_GATES) || s.is(Blocks.LANTERN)
            || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(BlockTags.STAIRS) || s.is(BlockTags.SLABS)
            || s.is(BlockTags.ALL_SIGNS) || s.is(BlockTags.BANNERS) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.BELL)
            || s.is(Blocks.CHAIN) || s.is(BlockTags.FLOWER_POTS) || s.is(BlockTags.WOOL_CARPETS) || s.is(BlockTags.BEDS)
            || s.getBlock() instanceof com.jrpetty.mcassistant.block.VillageBoardBlock;
    }

    /** A log of a tree that grew there: leaves over it or round its top. */
    static boolean treeLog(Level level, BlockPos p) {
        for (int k = 1; k <= 8; k++) {
            BlockPos q = p.above(k);
            BlockState s = level.getBlockState(q);
            if (s.is(BlockTags.LEAVES)) return true;
            for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(q.relative(d)).is(BlockTags.LEAVES)) return true;
            if (!s.is(BlockTags.LOGS)) return false;
        }
        return false;
    }

    /** A stray block of building stuff or earth standing on the open ground (a foothold left, a block dropped). */
    static boolean stray(BlockState s) {
        return Terraform.earth(s) || s.is(Blocks.COBBLESTONE)
            || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(BlockTags.STONE_BRICKS) || s.is(Blocks.BRICKS) || s.is(Blocks.GRAVEL)
            || s.is(Blocks.SAND) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.POLISHED_GRANITE) || s.is(Blocks.GRANITE)
            || s.is(Blocks.SMOOTH_STONE) || s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.DEEPSLATE_BRICKS);
    }

    /** A block standing by itself (a foothold's pillar, a block dropped): not two of its sides against more of the same. */
    static boolean lone(Level level, BlockPos p) {
        int by = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = level.getBlockState(p.relative(d));
            if (!n.isAir() && !n.canBeReplaced() && !Terraform.growth(n)) by++;
        }
        return by <= 1;
    }

    /** By a stall of the square's market (TownLife's), kept as it stands. */
    static boolean stall(int dx, int dz) {
        return Math.abs(Math.abs(dx) - 8) <= 2 && Math.abs(Math.abs(dz) - 8) <= 2;
    }

    /**
     * [fix78] Is this column of the wall's line left as it stands: one of the town's machines set in the wall (the piston
     * gate, its pistons, its lever), or a block a player put there? The rest of the wall is laid again round it.
     */
    static boolean kept(ServerLevel level, it.unimi.dsi.fastutil.longs.LongSet machines, int x, int z, int lv) {
        if (machines.contains(net.minecraft.world.level.ChunkPos.asLong(x, z))) return true;
        for (int y = lv - 3; y <= lv + 12; y++) if (PlayerBlocks.placed(level, new BlockPos(x, y, z))) return true;
        return false;
    }

    /** The square dressed whole now, at its level {@code lv} (the top of its ground). What was done, by count. */
    static Map<String, Integer> dress(ServerLevel level, Villages.Village v, int lv) {
        Map<String, Integer> did = new LinkedHashMap<>();
        Pay pay = new Pay();                                                     // [organic]
        BlockPos heart = v.centre();
        BlockPos board = VillageBoards.boardOf(v.id());
        boolean boardHere = board != null && level.getBlockState(board).getBlock() instanceof VillageBoardBlock
            && Math.max(Math.abs(board.getX() - heart.getX()), Math.abs(board.getZ() - heart.getZ())) <= WALL + 3;
        if (boardHere) {
            takeDownBoard(level, board);
            did.merge("board", 1, Integer::sum);
        }
        // The wall: down, and laid again whole.
        // (Only a town that has its wall, or has it going up: the wall is the fortify's, built when the town wants it.)
        // [organic] The wall first: its stones out of the stores' brick, and what came down of the old wall kept to pave the floor.
        if (Villages.hasBuilt(v.id(), "fortify") || Villages.sitesOf(v.id()).containsKey("fortify")) did.put("wall", wall(level, v, lv, pay));
        // The floor and what stands loose on it.
        it.unimi.dsi.fastutil.longs.LongSet machines = Engineers.columns(level, v);
        for (int dx = -INSIDE; dx <= INSIDE; dx++) {
            for (int dz = -INSIDE; dz <= INSIDE; dz++) {
                int x = heart.getX() + dx, z = heart.getZ() + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                BlockPos ground = new BlockPos(x, lv, z);
                if (machines.contains(net.minecraft.world.level.ChunkPos.asLong(x, z))) continue;   // [fix78] a machine's (its wiring under the floor too)
                if (TownBlocks.buildingAt(level, v, ground.above()) != null || TownBlocks.buildingAt(level, v, ground) != null) continue;
                boolean stallHere = stall(dx, dz);                                   // a market stall: left standing, paved under
                // [life28] Looked over first: anything on the column that is somebody's work (a room's wall, a counter, a
                // mine's headframe, a player's own block) leaves the whole column as it is. What grows, a tree, the town's
                // own furniture (a lamp, a bench, a sign), and a loose table, chest or stray block are all it may hold.
                boolean foreign = false;
                for (int y = lv + 1; y <= lv + 16 && !foreign && !stallHere; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || plant(s) || furniture(s)) continue;
                    if (PlayerBlocks.placed(level, p)) { foreign = true; continue; }
                    if (s.is(BlockTags.LOGS) && treeLog(level, p)) continue;
                    if (y <= lv + 6 && lone(level, p) && (fixture(s) && takeable(v, s) || stray(s))) continue;
                    foreign = true;
                }
                if (foreign) { did.merge("left", 1, Integer::sum); continue; }
                for (int y = lv + 1; y <= lv + 16 && !stallHere; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || furniture(s)) continue;
                    if (plant(s) || s.is(BlockTags.LOGS)) {
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                        did.merge("growth", 1, Integer::sum);
                    } else if (fixture(s)) {
                        takeUp(level, v, p, s);
                        did.merge("fixtures", 1, Integer::sum);
                    } else if (stray(s)) {
                        takeUp(level, v, p, s);
                        did.merge("strays", 1, Integer::sum);
                    }
                }
                // The ground made solid to the level, and paved. [organic] The fill and the paving paid for, block for block.
                for (int y = lv - 3; y < lv; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (!s.isAir() && !s.canBeReplaced() && s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty()
                        && !PlayerBlocks.placed(level, p)) {
                        if (plant(s)) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                        else takeUp(level, v, p, s);                                  // [0.381.0] a torch down there kept a hole under the paving
                        s = level.getBlockState(p);
                    }
                    if ((s.isAir() || s.canBeReplaced()) && pay.fill(level, v)) level.setBlock(p, Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                BlockState top = level.getBlockState(ground);
                Block want = paving(dx, dz);
                // [organic] Earth or a hole paved in the drawing's stone or a plainer one (Pay.lay); paving already down
                // relaid only in the drawing's own stone (never cobble up for cobble).
                boolean paved = !top.isAir() && !top.canBeReplaced() && SiteWork.townPaving(level, ground, top);
                BlockState laid = (top.isAir() || top.canBeReplaced() || floor(level, ground, top)) && !top.is(want)
                    ? paved ? (pay.pay(level, v, want.defaultBlockState()) ? want.defaultBlockState() : null) : pay.lay(level, v, want.defaultBlockState())
                    : null;
                if (laid != null) {
                    if (paved) pay.down(top);                                                                       // the old paving up
                    else if (Terraform.earth(top)) pay.up.merge(net.minecraft.world.item.Items.DIRT, 1, Integer::sum);   // the turf cut
                    level.setBlock(ground, laid, 2 | 16);
                    did.merge("paved", 1, Integer::sum);
                }
                BlockState over = level.getBlockState(ground.above());
                if (over.canBeReplaced() && !over.isAir() && over.getFluidState().isEmpty()) level.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        pay.settle(level, v);                                                    // [organic] what came down and was not laid, to the stores
        did.put("laid of what came down", pay.fromUp);
        did.put("laid out of the stores", pay.fromStores);
        did.put("unlaid, nothing to lay", pay.unpaid);
        if (boardHere) {
            BlockPos up = VillageBoards.raiseFor(level, v);
            did.put("board up", up == null ? 0 : 1);
        }
        // Lit as it was lit: a lamp each side of the heart's paving if it has none (the torches in the turf went with it).
        LOG.info("[MCA-FOUND] [life28] {}: the square dressed at y={}: {}", Villages.name(v.id()), lv, did);
        return did;
    }

    /** The wall round the square taken down and laid again to its drawing on the level ground; blocks laid. */
    static int wall(ServerLevel level, Villages.Village v, int lv) {
        Pay pay = new Pay();
        int n = wall(level, v, lv, pay);
        pay.settle(level, v);
        return n;
    }

    static int wall(ServerLevel level, Villages.Village v, int lv, Pay pay) {
        BlockPos heart = v.centre();
        it.unimi.dsi.fastutil.longs.LongSet machines = Engineers.columns(level, v), kept = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        // [health380] The gates the watch hung in its gaps are lifted off whole and hung again on the level: laid without them
        // the town's wall stood open to the night, its doors in the stores.
        it.unimi.dsi.fastutil.longs.Long2IntMap gates = Watch.gateColumns(level, heart, lv);
        Map<Long, java.util.List<BlockState>> hung = new LinkedHashMap<>();
        for (int dx = -WALL; dx <= WALL; dx++) {
            for (int dz = -WALL; dz <= WALL; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != WALL) continue;
                int x = heart.getX() + dx, z = heart.getZ() + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                if (kept(level, machines, x, z, lv)) { kept.add(net.minecraft.world.level.ChunkPos.asLong(x, z)); continue; }   // [fix78]
                BlockPos foot = new BlockPos(x, lv, z);
                com.jrpetty.mcassistant.village.Ledger.Building b = TownBlocks.buildingAt(level, v, foot.above());
                if (b != null && !b.structure().equals("fortify")) continue;                   // somebody's building on the line
                long column = net.minecraft.world.level.ChunkPos.asLong(x, z);
                if (gates.containsKey(column)) {
                    java.util.List<BlockState> gate = new java.util.ArrayList<>();
                    for (int h = 0; h < Watch.GATE_HIGH; h++) {
                        BlockPos p = new BlockPos(x, gates.get(column) + h, z);
                        gate.add(level.getBlockState(p));
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                    }
                    hung.put(column, gate);
                }
                // Whatever stood on the line, down: the old courses, the spires, a stray brick, a foothold.
                for (int y = lv + 1; y <= lv + 12; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || s.getBlock() instanceof VillageBoardBlock) continue;
                    if (s.hasBlockEntity() && !(s.is(BlockTags.BANNERS))) { takeUp(level, v, p, s); continue; }
                    if (!plant(s) && !(s.is(BlockTags.LOGS) && treeLog(level, p))) pay.down(s);   // [organic] kept to lay again
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
                // Its ground: solid to the level, and the outside's height known (a hillside's terrace behind it).
                for (int y = lv - 3; y <= lv; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    boolean hole = s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty();
                    BlockState laid = hole || y == lv && !floor(level, p, s) ? pay.lay(level, v, Blocks.STONE_BRICKS.defaultBlockState()) : null;
                    if (laid != null) {
                        if (!hole) pay.down(s);
                        level.setBlock(p, laid, 2 | 16);
                    }
                }
            }
        }
        // [organic] Each of the drawing's stones paid for (what came down first, then the stores); one not paid for is left out.
        int laid = BuildGoal.stamp(level, "fortify", new BlockPos(heart.getX(), lv + 1, heart.getZ()), Direction.NORTH, TownPlan.PLAZA,
            q -> {
                if (kept.contains(net.minecraft.world.level.ChunkPos.asLong(q.pos().getX(), q.pos().getZ()))) return null;   // [fix78] left as it stands
                BlockState st = paint(q);
                return st == null ? null : pay.lay(level, v, st);
            });
        laid += terrace(level, v, heart, lv, pay, machines);
        // The gates back in their gaps; where the terrace's steps go up through one, there is no hanging it: to the stores.
        for (Map.Entry<Long, java.util.List<BlockState>> e : hung.entrySet()) {
            BlockPos foot = new BlockPos(net.minecraft.world.level.ChunkPos.getX(e.getKey()), lv + 1, net.minecraft.world.level.ChunkPos.getZ(e.getKey()));
            boolean room = true;
            for (int h = 0; h < Watch.GATE_HIGH; h++) room &= e.getValue().get(h).isAir() || level.getBlockState(foot.above(h)).canBeReplaced();
            for (int h = 0; h < Watch.GATE_HIGH; h++) {
                BlockState s = e.getValue().get(h);
                if (s.isAir()) continue;
                if (room) level.setBlock(foot.above(h), s, 2 | 16);
                else pay.down(s);
            }
        }
        if (!hung.isEmpty()) Watch.keep(level, v, false);                        // where its doors hang now
        // A wall still going up is up now: its builders' plan (laid to the broken ground) put away, the wall the town's built.
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            Job j = a.peekJob();
            if (j != null && j.type() == Job.Type.BUILD && j.arg() != null && j.arg().startsWith("fortify")) a.clearQueue();
        }
        if (!Villages.hasBuilt(v.id(), "fortify") && Villages.sitesOf(v.id()).containsKey("fortify")) Villages.noteProject(v.id(), "fortify", level.getGameTime());
        return laid;
    }

    /** The wall's one look: stone bricks, its coping of their slabs, its lanterns. */
    static BlockState paint(BuildGoal.Placement p) {
        if (p.part() == BuildGoal.Part.LANTERN) return Blocks.LANTERN.defaultBlockState();
        if (p.part() == BuildGoal.Part.TORCH) return Blocks.TORCH.defaultBlockState();
        if (p.style() == Blueprints.Style.STONE_SLAB) return Blocks.STONE_BRICK_SLAB.defaultBlockState();
        return Blocks.STONE_BRICKS.defaultBlockState();
    }

    /**
     * A hillside square: where the ground outside the wall stands over the square, the wall is the terrace's face, built
     * up solid to it (and its courses on top), and each gate climbs to the street in stone stairs. Blocks laid.
     */
    static int terrace(ServerLevel level, Villages.Village v, BlockPos heart, int lv, Pay pay, it.unimi.dsi.fastutil.longs.LongSet machines) {
        int laid = 0;
        for (Direction out : Direction.Plane.HORIZONTAL) {
            Direction along = out.getClockWise();
            for (int a = -WALL; a <= WALL; a++) {
                BlockPos col = heart.relative(out, WALL).relative(along, a);
                if (kept(level, machines, col.getX(), col.getZ(), lv)) continue;   // [fix78]
                BlockPos beyond = col.relative(out);
                int outside = SquareMend.top(level, beyond.getX(), beyond.getZ());
                if (outside == Integer.MIN_VALUE || outside <= lv + 1) continue;
                int rise = Math.min(outside - lv, 8);
                boolean gate = Math.abs(a) <= TownPlan.AVENUE;
                if (gate) {
                    // Steps up from the square's floor through the gate to the street: one a block, outwards.
                    for (int i = 0; i < rise; i++) {
                        BlockPos step = col.relative(out, i).atY(lv + 1 + i);
                        for (int y = lv + 1; y < step.getY(); y++) {
                            BlockState fill = pay.lay(level, v, Blocks.STONE_BRICKS.defaultBlockState());
                            if (fill != null) level.setBlock(step.atY(y), fill, 2 | 16);
                        }
                        BlockState stair = pay.lay(level, v, Blocks.STONE_BRICK_STAIRS.defaultBlockState());
                        if (stair != null) {
                            level.setBlock(step, stair.setValue(StairBlock.FACING, out).setValue(StairBlock.HALF, Half.BOTTOM), 2 | 16);
                        }
                        for (int y = step.getY() + 1; y <= step.getY() + 3; y++) {
                            BlockPos p = step.atY(y);
                            BlockState o = level.getBlockState(p);
                            if (!o.isAir() && !o.is(Blocks.STONE_BRICKS) && !o.is(Blocks.STONE_BRICK_SLAB) && !o.is(Blocks.COBBLESTONE) && !o.is(Blocks.COBBLESTONE_SLAB)) {
                                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                            }
                        }
                        laid++;
                    }
                } else {
                    // The terrace's face: the wall built up solid to the ground behind it.
                    for (int y = lv + 1; y <= lv + rise; y++) {
                        BlockState s = level.getBlockState(col.atY(y));
                        BlockState face = s.isAir() || s.canBeReplaced() ? pay.lay(level, v, Blocks.STONE_BRICKS.defaultBlockState()) : null;
                        if (face != null) {
                            level.setBlock(col.atY(y), face, 2 | 16);
                            laid++;
                        }
                    }
                }
            }
        }
        return laid;
    }

    /** A loose thing taken up into the stores (a chest's goods with it). */
    static void takeUp(ServerLevel level, Villages.Village v, BlockPos p, BlockState s) {
        java.util.List<ItemStack> goods = new java.util.ArrayList<>();
        if (level.getBlockEntity(p) instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) goods.add(c.getItem(i).copy());
            c.clearContent();
        }
        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        goods.add(new ItemStack(s.getBlock().asItem()));
        for (ItemStack g : goods) {
            if (g.isEmpty()) continue;
            ItemStack left = Market.intoStores(level, v.id(), g);
            if (!left.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, left);
        }
    }

    /** May a loose chest on the square be taken up: the town has a storehouse to keep its goods in. */
    static boolean storesElsewhere(Villages.Village v) {
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(v.id())) {
            if (b.structure().equals("storehouse") || b.structure().equals("storage")) return true;
        }
        return false;
    }

    static boolean takeable(Villages.Village v, BlockState s) {
        boolean chest = s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST) || s.is(Blocks.BARREL);
        return !chest || storesElsewhere(v);
    }

    /** The board on the square's edge taken down, its posts with it (put up again by VillageBoards.raiseFor). */
    static void takeDownBoard(ServerLevel level, BlockPos board) {
        Direction facing = level.getBlockState(board).getValue(VillageBoardBlock.FACING);
        Direction right = VillageBoardBlock.right(facing);
        for (int r = VillageBoardBlock.HIGH - 1; r >= 0; r--) {
            for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
                BlockPos p = VillageBoardBlock.cell(board, facing, c, r);
                if (level.getBlockState(p).getBlock() instanceof VillageBoardBlock) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            BlockPos foot = board.relative(right, c);
            for (int y = foot.getY() - 1; y >= foot.getY() - 16; y--) {
                BlockPos p = foot.atY(y);
                if (!level.getBlockState(p).is(Blocks.DARK_OAK_LOG)) break;
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        VillageBoards.gone(level, board);
        VillageBoards.preferSide(new BlockPos(board.getX(), board.getY(), board.getZ()), facing.getOpposite());
    }

    /** The loose things on the square swept up again (now and then: from SquareMend's round). How many. */
    static int sweep(ServerLevel level, Villages.Village v, int lv) {
        BlockPos heart = v.centre();
        int n = 0;
        for (int dx = -INSIDE; dx <= INSIDE; dx++) {
            for (int dz = -INSIDE; dz <= INSIDE; dz++) {
                boolean stallHere = stall(dx, dz);                                   // a market stall: left standing, paved under
                int x = heart.getX() + dx, z = heart.getZ() + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                for (int y = lv + 1; y <= lv + 3; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || !(fixture(s) && takeable(v, s) || stray(s) && y <= lv + 2 && lone(level, p))) continue;
                    if (PlayerBlocks.placed(level, p)) continue;
                    if (TownBlocks.buildingAt(level, v, p) != null) continue;
                    takeUp(level, v, p, s);
                    n++;
                }
            }
        }
        if (n > 0) LOG.info("[MCA-FOUND] [life28] {}: {} loose things on the square taken up into the stores", Villages.name(v.id()), n);
        return n;
    }

    /** The audit (the tests): the square's floor, what stands loose on it, the wall. Counts by fault. */
    public static Map<String, Integer> audit(ServerLevel level, Villages.Village v, int lv) {
        Map<String, Integer> c = new LinkedHashMap<>();
        for (String k : new String[]{ "columns", "notPaving", "holes", "loose", "wallGaps", "wallTops" }) c.put(k, 0);
        BlockPos heart = v.centre();
        java.util.Set<Integer> tops = new java.util.TreeSet<>();
        for (int dx = -WALL; dx <= WALL; dx++) {
            for (int dz = -WALL; dz <= WALL; dz++) {
                int x = heart.getX() + dx, z = heart.getZ() + dz;
                int d = Math.max(Math.abs(dx), Math.abs(dz));
                if (d < WALL) {
                    BlockPos g = new BlockPos(x, lv, z);
                    if (TownBlocks.buildingAt(level, v, g.above()) != null || TownBlocks.buildingAt(level, v, g) != null) continue;
                    c.merge("columns", 1, Integer::sum);
                    BlockState top = level.getBlockState(g);
                    if (top.isAir() || level.getBlockState(g.below()).isAir()) c.merge("holes", 1, Integer::sum);
                    else if (!SiteWork.townPaving(level, g, top) && !top.is(Blocks.POLISHED_ANDESITE) && !top.is(Blocks.CHISELED_STONE_BRICKS)) c.merge("notPaving", 1, Integer::sum);
                    if (!stall(dx, dz)) for (int y = lv + 1; y <= lv + 3; y++) {
                        BlockState s = level.getBlockState(g.atY(y));
                        if (fixture(s) || stray(s)) c.merge("loose", 1, Integer::sum);
                    }
                    continue;
                }
                int along = Math.abs(dx) == WALL ? dz : dx;
                if (Math.abs(along) <= TownPlan.AVENUE && d == WALL && !(Math.abs(dx) == WALL && Math.abs(dz) == WALL)) continue;   // a gate
                if (level.getBlockState(new BlockPos(x, lv + 1, z)).getBlock() instanceof VillageBoardBlock
                    || level.getBlockState(new BlockPos(x, lv + 2, z)).getBlock() instanceof VillageBoardBlock) continue;
                int h = 0;
                for (int y = lv + 1; y <= lv + 8; y++) if (!level.getBlockState(new BlockPos(x, y, z)).isAir()) h = y - lv;
                if (h < 2) c.merge("wallGaps", 1, Integer::sum);
                else tops.add(h);
            }
        }
        c.put("wallTops", tops.size());                       // the wall's heights round it (3 and 4 coped, 5 and 6 the towers)
        return c;
    }
}
