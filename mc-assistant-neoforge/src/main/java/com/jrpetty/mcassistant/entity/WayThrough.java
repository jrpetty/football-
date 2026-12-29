package com.jrpetty.mcassistant.entity;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/**
 * [open98] A way walked block by block, and what stands in it taken out.
 *
 * <p>The look at the way to the mine (MineWay) goes over the tops of the ground: it cannot see a stair that runs under the
 * square, and it knows a way only as open or shut. Foxford's river had been bridged four times and one-and-twenty stairs cut up
 * the far bank, and nobody could walk to the mine: a lamp post stood in the middle of the one lane of the deck, a platform
 * lay across it at head height, and an old bridge's wall shut the far end. Every start of the server the town found "no way on
 * foot", drew more stairs, was told each would run into the ball court or the stair beside it, and gave it up.
 *
 * <p>So, where a way has been built and still cannot be walked: the ground gone over as a folk walks it, cell by cell (feet
 * and head clear, something to stand on, a step up or down, so that it is walked both ways), where what a hand could shift
 * in a minute may be walked through at a price: clutter on a bridge or a stair of the town's, a stray block, a bank's earth,
 * a hole to be filled. The cheapest such way is the one; what stands in it is cleared by a hand sent out for it, back into the
 * stores. Never a player's block, a building's, anything with something in it, a tree, or the paving of the square.
 *
 * <p>Looked for a few thousand cells at a time (a second's worth each second): the ground between a town and its mine is
 * sixty thousand cells, and the server has other things to do.
 */
final class WayThrough {

    private WayThrough() {}

    /** One thing to do in the way: the block here taken out, or ({@code lay}) one laid to stand on. */
    record Edit(BlockPos pos, boolean lay) {}

    /** What a step costs, and what a thing in the way costs on top (a step is one: so far round it is worth going instead). */
    static final int STEP = 2, HOP = 3, LEAVES = 6, CLUTTER = 14, EARTH = 24, LAY = 30, FIELD = 12;
    /** The most a way may want doing: more than this is no clearing, it is a road to build. */
    static final int MOST_EDITS = 220;
    /** Cells looked at a go, and in all before it is given up. */
    static final int A_GO = 3000, MOST_CELLS = 260_000;
    /** How deep under the open ground a bank may be cut, unless its face is in the open beside. */
    static final int CUT = 4;

    /** What a cell is to a walker: its room (clear, or a price to clear, or never), and whether it can be stood on. */
    private static final byte UNKNOWN = 0, CLEAR = 1, LEAF = 2, SHIFT = 3, DIG = 4, NEVER = 5;
    private static final byte NO_FLOOR = 1, GOOD_FLOOR = 2, FILLABLE = 3, CROP_FLOOR = 4;

    /** One search on its way. */
    static final class Search {
        final BlockPos from, to;
        final int x0, z0, x1, z1, near;
        final PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        final Long2IntOpenHashMap cost = new Long2IntOpenHashMap();
        final Long2LongOpenHashMap prev = new Long2LongOpenHashMap();
        final Long2ByteOpenHashMap room = new Long2ByteOpenHashMap(), floor = new Long2ByteOpenHashMap();
        int looked;
        boolean over;
        /** The way found, heart first, and what is to be done in it (empty: it is open as it stands); null till found. */
        @Nullable List<BlockPos> path;
        final List<Edit> edits = new ArrayList<>();

        Search(BlockPos from, BlockPos to, int margin, int near) {
            this.from = from;
            this.to = to;
            this.near = near;
            x0 = Math.min(from.getX(), to.getX()) - margin;
            x1 = Math.max(from.getX(), to.getX()) + margin;
            z0 = Math.min(from.getZ(), to.getZ()) - margin;
            z1 = Math.max(from.getZ(), to.getZ()) + margin;
            cost.defaultReturnValue(Integer.MAX_VALUE);
            prev.defaultReturnValue(Long.MIN_VALUE);
        }

        int left(int x, int z) {
            return STEP * Math.max(0, Math.max(Math.abs(x - to.getX()), Math.abs(z - to.getZ())) - near);
        }
    }

    /** A search from the open ground at {@code from} to within {@code near} of {@code to}; null if there is nowhere to start. */
    @Nullable
    static Search begin(ServerLevel level, Villages.Village v, BlockPos from, BlockPos to, int margin, int near) {
        Search s = new Search(from, to, margin, near);
        for (int r = 0; r <= 6; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int x = from.getX() + dx, z = from.getZ() + dz;
                if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (room(level, v, s, p) != CLEAR || room(level, v, s, p.above()) != CLEAR || floor(level, v, s, p.below()) != GOOD_FLOOR) continue;
                s.cost.put(p.asLong(), 0);
                s.open.add(new long[]{ s.left(x, z), p.asLong() });
                return s;
            }
        }
        return null;
    }

    /** A go at it: true once it is over (found or not). */
    static boolean go(ServerLevel level, Villages.Village v, Search s, int cells) {
        for (int n = 0; n < cells && !s.over; n++) {
            long[] e = s.open.poll();
            if (e == null || s.looked++ > MOST_CELLS) { s.over = true; break; }
            BlockPos p = BlockPos.of(e[1]);
            int c = s.cost.get(e[1]);
            if (e[0] > (long) c + s.left(p.getX(), p.getZ())) continue;       // come to more cheaply since
            if (Math.max(Math.abs(p.getX() - s.to.getX()), Math.abs(p.getZ() - s.to.getZ())) <= s.near
                    && p.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - CUT) {
                found(level, v, s, p);
                break;
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int x = p.getX() + d.getStepX(), z = p.getZ() + d.getStepZ();
                if (x < s.x0 || x > s.x1 || z < s.z0 || z > s.z1) continue;
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos q = new BlockPos(x, p.getY() + dy, z);
                    int add = step(level, v, s, p, q, null);
                    if (add < 0) continue;
                    long k = q.asLong();
                    if (c + add >= s.cost.get(k)) continue;
                    s.cost.put(k, c + add);
                    s.prev.put(k, e[1]);
                    s.open.add(new long[]{ (long) c + add + s.left(x, z), k });
                }
            }
        }
        return s.over;
    }

    /** What the step from one stand to the next costs, or -1 if it cannot be made; what it wants doing into {@code out}. */
    private static int step(ServerLevel level, Villages.Village v, Search s, BlockPos p, BlockPos q, @Nullable List<Edit> out) {
        byte under = floor(level, v, s, q.below());
        if (under == NO_FLOOR) return -1;
        int c = q.getY() == p.getY() ? STEP : HOP;
        if (under == FILLABLE) { c += LAY; if (out != null) out.add(new Edit(q.below(), true)); }
        else if (under == CROP_FLOOR) c += FIELD;
        // Room for its feet and its head there; and over the lower of the two stands, for the hop up (or down, coming home).
        BlockPos[] want = q.getY() > p.getY() ? new BlockPos[]{ p.above(2), q.above(), q }
            : q.getY() < p.getY() ? new BlockPos[]{ q.above(2), q.above(), q } : new BlockPos[]{ q.above(), q };
        for (BlockPos w : want) {
            byte r = room(level, v, s, w);
            if (r == NEVER) return -1;
            if (r == CLEAR) continue;
            c += r == LEAF ? LEAVES : r == SHIFT ? CLUTTER : EARTH;
            if (out != null) out.add(new Edit(w, false));
        }
        return c;
    }

    private static void found(ServerLevel level, Villages.Village v, Search s, BlockPos end) {
        s.over = true;
        List<BlockPos> path = new ArrayList<>();
        for (long k = end.asLong(); k != Long.MIN_VALUE; k = s.prev.get(k)) path.add(BlockPos.of(k));
        java.util.Collections.reverse(path);
        java.util.Set<BlockPos> stood = new java.util.HashSet<>();
        for (BlockPos p : path) stood.add(p.below());
        java.util.LinkedHashSet<Edit> all = new java.util.LinkedHashSet<>();
        for (int i = 1; i < path.size(); i++) {
            List<Edit> now = new ArrayList<>();
            step(level, v, s, path.get(i - 1), path.get(i), now);
            for (Edit e : now) if (e.lay() || !stood.contains(e.pos())) all.add(e);     // (never the ground from under another step of it)
        }
        if (all.size() > MOST_EDITS) return;
        s.edits.addAll(all);
        s.path = path;
    }

    // ------------------------------------------------------------------ what a cell is

    private static byte room(ServerLevel level, Villages.Village v, Search s, BlockPos p) {
        byte b = s.room.get(p.asLong());
        if (b != UNKNOWN) return b;
        b = roomOf(level, v, p);
        s.room.put(p.asLong(), b);
        return b;
    }

    private static byte floor(ServerLevel level, Villages.Village v, Search s, BlockPos p) {
        byte b = s.floor.get(p.asLong());
        if (b != UNKNOWN) return b;
        b = floorOf(level, v, p);
        s.floor.put(p.asLong(), b);
        return b;
    }

    private static byte roomOf(ServerLevel level, Villages.Village v, BlockPos p) {
        if (!Arrived.at(level, p)) return NEVER;
        BlockState st = level.getBlockState(p);
        if (!st.getFluidState().isEmpty()) return NEVER;
        if (Footways.passable(level, p)) return st.is(Blocks.FIRE) || st.is(Blocks.COBWEB) || st.is(Blocks.SWEET_BERRY_BUSH) ? NEVER : CLEAR;
        if (st.hasBlockEntity() || st.is(BlockTags.LOGS) && !BridgeBook.byBridge(level, p) || st.getDestroySpeed(level, p) < 0) return NEVER;
        if (PlayerBlocks.placed(level, p)) return NEVER;
        if (st.is(BlockTags.LEAVES)) return st.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
            && st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) ? NEVER : LEAF;
        if (BridgeKit.earth(st)) return bank(level, v, p, st) ? DIG : NEVER;
        // Something made: on a bridge or a stair of the town's, or a stray block; never a building's.
        if (BridgeBook.byBridge(level, p)) return indoors(level, v, p) ? NEVER : SHIFT;
        return Footways.stray(level, v, p, st) && TownBlocks.allows(level, v, p, TownBlocks.Why.ROAD) ? SHIFT : NEVER;
    }

    /** A building's own cell, or its door's, or its way in. */
    private static boolean indoors(ServerLevel level, Villages.Village v, BlockPos p) {
        return TownBlocks.buildingAt(level, v, p) != null;
    }

    /** The world's own earth or stone that may be cut: near the open ground, or in the face of a bank, no water behind it. */
    private static boolean bank(ServerLevel level, Villages.Village v, BlockPos p, BlockState st) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
        boolean face = false;
        for (Direction d : Direction.values()) {
            BlockPos q = p.relative(d);
            if (!Arrived.at(level, q)) return false;
            BlockState n = level.getBlockState(q);
            if (!n.getFluidState().isEmpty()) return false;
            if (d == Direction.UP && n.getBlock() instanceof FallingBlock) return false;
            if (d.getAxis().isHorizontal() && n.isAir()) face = true;
        }
        if (top - p.getY() > CUT && !face) return false;
        if (TownMine.inMine(v.id(), p)) return false;                          // the mine's own rock is its miners'
        if (Villages.onFarmland(v.id(), p.getX() - v.centre().getX(), p.getZ() - v.centre().getZ(), 0, 0)) return false;
        TownBlocks.Zone z = TownBlocks.zone(level, v, p);
        return z == TownBlocks.Zone.OPEN || z == TownBlocks.Zone.APPROACH && BridgeBook.byBridge(level, p);
    }

    private static byte floorOf(ServerLevel level, Villages.Village v, BlockPos p) {
        if (!Arrived.at(level, p)) return NO_FLOOR;
        BlockState st = level.getBlockState(p);
        if (st.is(Blocks.FARMLAND)) return CROP_FLOOR;
        if (st.is(Blocks.MAGMA_BLOCK) || st.is(Blocks.CACTUS) || st.is(Blocks.CAMPFIRE)) return NO_FLOOR;
        if (Footways.floor(level, p)) return st.is(BlockTags.LEAVES) ? NO_FLOOR : GOOD_FLOOR;
        // A hole a block deep, dry: something laid in it.
        if (st.canBeReplaced() && st.getFluidState().isEmpty() && Arrived.at(level, p.below()) && !PlayerBlocks.placed(level, p)
            && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
            && TownBlocks.allows(level, v, p, TownBlocks.Why.ROAD)) return FILLABLE;
        return NO_FLOOR;
    }

    // ------------------------------------------------------------------ the way as it stands

    /** Can this way still be walked from end to end? Null if some of it is on ground that is not in. */
    @Nullable
    static Boolean open(ServerLevel level, List<BlockPos> path) {
        for (BlockPos p : path) {
            if (!Arrived.at(level, p) || !Arrived.at(level, p.below())) return null;
            if (!Footways.passable(level, p) || !Footways.passable(level, p.above()) || !Footways.floor(level, p.below())
                || level.getFluidState(p).is(FluidTags.WATER)) return false;
        }
        return true;
    }

    /** Is this still to be done? */
    static boolean wanted(ServerLevel level, Edit e) {
        BlockState st = level.getBlockState(e.pos());
        return e.lay() ? !Footways.floor(level, e.pos()) : !Footways.passable(level, e.pos());
    }

    /** A piece of it done: true, or false if it is not to be (somebody has built there since) or the stores have nothing to lay. */
    static boolean done(ServerLevel level, Villages.Village v, Edit e) {
        BlockPos p = e.pos();
        BlockState st = level.getBlockState(p);
        if (e.lay()) {
            if (floorOf(level, v, p) != FILLABLE) return false;
            BlockState lay = DoorWays.takeFill(level, v, true);
            if (lay == null) return false;
            level.setBlock(p, lay, 3);
            return true;
        }
        byte r = roomOf(level, v, p);
        if (r == NEVER || r == CLEAR) return false;
        Item up = st.is(BlockTags.LEAVES) ? Items.AIR : BridgeKit.back(st);
        level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        if (up != Items.AIR) Crafts.giveBack(level, v, up, 1);
        return true;
    }
}
