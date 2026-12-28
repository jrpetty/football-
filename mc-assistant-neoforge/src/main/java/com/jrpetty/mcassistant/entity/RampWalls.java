package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [minersdry] The open sides of an old stone bridge's ramps walled up.
 *
 * <p>The town's great-work bridges (WorksPlans.bridge) and the stone bridges that replaced its ferries (Bridges) came down
 * to each bank by a ramp of steps three wide with nothing either side of it: a parapet along the deck, and none down the
 * ramp. Beside the ramp's lower steps the bank is often a strip of beach a few blocks under it with the lake lapping at it,
 * and a folk stepping aside on the ramp (out of another's way, round a knot at the top, after a seat it fancied) went off
 * its side onto the beach, and from there, with no way back up, into the water. In a soak the town's miners spent most of
 * their wet ticks in two such pockets, one under each end of the old bridge on their way to the pithead.
 *
 * <p>So, the bridge open, the town walls each open side of each ramp, as the road bridges' ramps are walled (BridgeKit): a
 * cheek of the bridge's own stone down the side of the step to the ground under it, and a length of the bridge's wall on
 * the cheek, a block of the stores' stone for each block laid, by a hand at the works, a few blocks a visit. Only open
 * ground is built on (air, plants, the water at the foot), never anything that stands there, never a block where a folk
 * stands (it steps aside first: ClearOfWalls), and only a side with a drop or water under it: where the bank comes up level
 * with a step, the bank is a way on and off the ramp and is left so. Looked at again every week (a bank dug away since).
 */
public final class RampWalls {

    private RampWalls() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Blocks laid a visit (TownLife, every ten seconds). */
    static final int PER_VISIT = 8;
    /** The longest ramp looked down, the deepest cheek built under a step, the longest deck walked. */
    static final int MOST_RAMP = 10, MOST_CHEEK = 12, MOST_DECK = 80;
    /** Days between looks at a bridge whose ramps were walled. */
    static final long AGAIN = 7;
    private static final String DONE = "ramps.done/";

    /** A piece to lay: where, and whether it is the wall on top (else the cheek's stone). */
    record Piece(BlockPos pos, boolean wall) {}

    /** The town's visit: the next open side of an old bridge's ramp walled a few blocks more. */
    public static void tick(ServerLevel level, Villages.Village v) {
        long day = level.getDayTime() / 24000L;
        for (BlockPos site : sites(level, v.id())) {
            if (!Arrived.at(level, site)) continue;
            String key = DONE + site.asLong();
            String last = Ledger.note(v.id(), key);
            if (last != null && !last.isEmpty()) {
                try {
                    if (day - Long.parseLong(last) < AGAIN) continue;
                } catch (NumberFormatException ignored) {}
            }
            WorksPlans.Family family = family(level.getBlockState(site));
            if (family == null) { Ledger.note(v.id(), key, Long.toString(day)); continue; }
            List<Piece> todo = plan(level, site);
            if (todo == null) { Ledger.note(v.id(), key, Long.toString(day)); continue; }   // (no bridge there now)
            if (todo.isEmpty()) {
                Ledger.note(v.id(), key, Long.toString(day));
                continue;
            }
            if (TOLD.add(v.id() + "/" + site.asLong()))
                LOG.info("[MCA-RAMPS] {}: the old {} bridge at {} has {} block(s) of wall to lay down its ramps' open sides", Villages.name(v.id()),
                    family.words, site.toShortString(), todo.size());
            build(level, v, family, todo, PER_VISIT, false);
            return;                                                          // one bridge at a time
        }
    }

    /**
     * Up to so many of the pieces laid, each paid for with a block of the family's stone out of the stores ({@code free}: the
     * tests' staging), by a hand at the works. Returns blocks laid; it stops at the first it cannot lay.
     */
    static int build(ServerLevel level, Villages.Village v, WorksPlans.Family family, List<Piece> todo, int steps, boolean free) {
        int laid = 0;
        for (Piece p : todo) {
            if (laid >= steps) break;
            if (!Arrived.at(level, p.pos())) break;
            if (!open(level, p.pos())) continue;
            if (!free && !TownJobs.atWork(level, v, "bridge/ramp", p.pos(), "walling the old bridge's ramp")) break;
            if (ClearOfWalls.standingIn(level, p.pos(), 1)) break;           // a folk there: it steps aside first
            if (!free && !TownWork.take(level, v, family.payment(), 1)) break;   // the stores short: it waits there
            BlockState st = p.wall() ? family.wall.defaultBlockState() : family.block.defaultBlockState();
            level.setBlock(p.pos(), st, 3);
            if (p.wall()) {
                BlockState joined = Block.updateFromNeighbourShapes(level.getBlockState(p.pos()), level, p.pos());
                level.setBlock(p.pos(), joined, 2);
            }
            laid++;
            LAID++;
        }
        if (laid > 0) LOG.debug("[MCA-RAMPS] {}: {} block(s) of the old bridge's ramp walls laid", Villages.name(v.id()), laid);
        return laid;
    }

    /** Bridges told in the log once (this run). */
    private static final java.util.Set<String> TOLD = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Blocks laid so far (the tests, the soak). */
    public static volatile long LAID;

    /** The town's old stone bridges: its great works' bridges, and its ferries' stone bridges, by the middle of the deck. */
    static List<BlockPos> sites(ServerLevel level, UUID village) {
        List<BlockPos> out = new ArrayList<>();
        for (Tag t : CivicRecord.list(CivicRecord.town(village), "worksDone")) {
            if (t instanceof CompoundTag w && BigWorks.Work.BRIDGE.name().equals(w.getString("kind")) && w.contains("site")) out.add(BlockPos.of(w.getLong("site")));
        }
        Ferries.Crossing c = Ferries.crossing(village);
        if (c != null && c.bridge == Bridges.Stage.OPEN && c.bridgeA != null && c.bridgeB != null) {
            out.add(new BlockPos((c.bridgeA.getX() + c.bridgeB.getX()) / 2, c.surface + 2, (c.bridgeA.getZ() + c.bridgeB.getZ()) / 2));
        }
        return out;
    }

    /** The great works' stone this block is of (a bridge's deck), or null. */
    @Nullable
    static WorksPlans.Family family(BlockState st) {
        for (WorksPlans.Family f : WorksPlans.Family.values()) if (st.is(f.block)) return f;
        if (st.is(net.minecraft.world.level.block.Blocks.MOSSY_COBBLESTONE)) return WorksPlans.Family.COBBLESTONE;
        return null;
    }

    /**
     * What is still to lay to wall the ramps of the bridge whose deck's middle is here, in order (each ramp from its top step
     * down, each cheek from the ground up, its wall last); null if no bridge deck with a parapet either side stands here.
     */
    @Nullable
    static List<Piece> plan(ServerLevel level, BlockPos site) {
        WorksPlans.Family family = family(level.getBlockState(site));
        if (family == null) return null;
        Direction along = null;
        for (Direction d : new Direction[]{ Direction.SOUTH, Direction.EAST }) {
            Direction side = d.getClockWise();
            if (wall(level, site.relative(side, 2).above()) && wall(level, site.relative(side, -2).above())) { along = d; break; }
        }
        if (along == null) return null;
        Direction side = along.getClockWise();
        List<Piece> out = new ArrayList<>();
        for (Direction way : new Direction[]{ along, along.getOpposite() }) {
            BlockPos end = site;
            for (int k = 1; k <= MOST_DECK; k++) {
                BlockPos q = site.relative(way, k);
                if (!Arrived.at(level, q) || !deck(level, q, side)) break;
                end = q;
            }
            // Down the ramp from the deck's end: a step of stairs at the middle of each column, a block lower each time.
            int y = end.getY();
            for (int j = 1; j <= MOST_RAMP; j++) {
                BlockPos col = end.relative(way, j);
                BlockPos step = null;
                for (int dy = 0; dy >= -2; dy--) {
                    BlockPos s = col.atY(y + dy);
                    if (Arrived.at(level, s) && stair(level.getBlockState(s))) { step = s; break; }
                }
                if (step == null) break;
                y = step.getY();
                for (int l : new int[]{ -2, 2 }) cheek(level, step.relative(side, l), family, out);
                y--;
            }
        }
        return out;
    }

    /** One open side of a step: the cheek's stone from the ground under it up to the step's height, and the wall on it. */
    private static void cheek(ServerLevel level, BlockPos at, WorksPlans.Family family, List<Piece> out) {
        if (!Arrived.at(level, at) || !open(level, at) && !(level.getBlockState(at).is(family.block) && open(level, at.above()))) return;
        if (!drop(level, at, family)) return;
        if (!open(level, at)) {                                            // the cheek up already: its wall
            out.add(new Piece(at.above(), true));
            return;
        }
        BlockPos ground = at;
        for (int d = 1; d <= MOST_CHEEK; d++) {
            BlockPos q = at.below(d);
            if (!Arrived.at(level, q) || !open(level, q)) break;
            ground = q;
        }
        // From the ground up (a floating cheek where the ground is too far down: the step's own height and the wall only).
        BlockPos under = ground.below();
        boolean grounded = !open(level, under);
        for (BlockPos q = grounded ? ground : at; q.getY() <= at.getY(); q = q.above()) out.add(new Piece(q.immutable(), false));
        if (open(level, at.above()) && level.getFluidState(at.above()).isEmpty()) out.add(new Piece(at.above(), true));
    }

    /** A side worth a wall: water at it or under it, or a drop of two or more off the step (a cheek of the bridge's stone laid
     *  under it already counted as the drop it is walling, so a cheek half built is finished, not taken for a bank). */
    static boolean drop(ServerLevel level, BlockPos at, WorksPlans.Family family) {
        int open = 0;
        for (int d = 0; d <= 3; d++) {
            BlockPos q = at.below(d);
            if (level.getFluidState(q).is(FluidTags.WATER)) return true;
            if (!open(level, q) && !level.getBlockState(q).is(family.block)) break;
            open++;
        }
        return open >= 2;
    }

    /** Open ground that a block may be laid in: air, a plant, a snow layer, or water. */
    static boolean open(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        if (st.isAir()) return true;
        if (!st.getFluidState().isEmpty() && st.getFluidState().is(FluidTags.WATER) && (st.canBeReplaced() || st.is(net.minecraft.world.level.block.Blocks.WATER)
                || st.is(net.minecraft.world.level.block.Blocks.SEAGRASS) || st.is(net.minecraft.world.level.block.Blocks.TALL_SEAGRASS)
                || st.is(net.minecraft.world.level.block.Blocks.KELP) || st.is(net.minecraft.world.level.block.Blocks.KELP_PLANT))) return true;
        return st.canBeReplaced() && st.getFluidState().isEmpty();
    }

    private static boolean wall(ServerLevel level, BlockPos p) {
        return Arrived.at(level, p) && level.getBlockState(p).getBlock() instanceof WallBlock;
    }

    private static boolean deck(ServerLevel level, BlockPos p, Direction side) {
        BlockState st = level.getBlockState(p);
        return !st.isAir() && st.getFluidState().isEmpty() && family(st) != null
            && wall(level, p.relative(side, 2).above()) && wall(level, p.relative(side, -2).above());
    }

    private static boolean stair(BlockState st) {
        return st.getBlock() instanceof StairBlock && st.getValue(StairBlock.HALF) == Half.BOTTOM;
    }

    // ------------------------------------------------------------------ the tests

    /** Tests: what is still to lay at the bridge whose deck's middle is here (null: no bridge). */
    @Nullable
    public static List<BlockPos> planForTests(ServerLevel level, BlockPos site) {
        List<Piece> p = plan(level, site);
        if (p == null) return null;
        List<BlockPos> out = new ArrayList<>();
        for (Piece q : p) out.add(q.pos());
        return out;
    }

    /** Tests: lay up to so many of it, paid for out of the stores (no hand needed when the works are instant). */
    public static int buildForTests(ServerLevel level, Villages.Village v, BlockPos site, int steps) {
        List<Piece> p = plan(level, site);
        WorksPlans.Family f = family(level.getBlockState(site));
        return p == null || f == null ? 0 : build(level, v, f, p, steps, false);
    }

    /**
     * Tests: an old great-work bridge as the town built it before its ramps were walled (WorksPlans.bridge over the crossing
     * from (x, z) out along d, the water from i0 to i1 at surface), stood up at once in cobbled deepslate (staged: its stone
     * was paid for when it was built), and written in the town's books as opened. Returns the deck's middle.
     */
    public static BlockPos stageOldBridgeForTests(ServerLevel level, UUID village, int x, int z, Direction d, int i0, int i1, int surface) {
        WorksPlans.Plan plan = WorksPlans.oldBridge(level, new WorksPlans.Crossing(x, z, d, i0, i1, surface, 1, "over the test river"));   // [bridgefix] the old kind
        WorksPlans.Family f = WorksPlans.Family.DEEPSLATE;
        for (WorksPlans.Piece p : plan.pieces()) {
            BlockState st = switch (p.part()) {
                case STAIRS -> f.stairs.defaultBlockState().setValue(StairBlock.FACING, p.facing()).setValue(StairBlock.HALF, Half.BOTTOM);
                case STAIRS_TOP -> f.stairs.defaultBlockState().setValue(StairBlock.FACING, p.facing()).setValue(StairBlock.HALF, Half.TOP);
                case WALL -> f.wall.defaultBlockState();
                case LANTERN -> net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState();
                default -> f.block.defaultBlockState();
            };
            level.setBlock(p.pos(), st, 3);
        }
        for (WorksPlans.Piece p : plan.pieces()) if (p.part() == WorksPlans.Part.WALL)
            level.setBlock(p.pos(), Block.updateFromNeighbourShapes(level.getBlockState(p.pos()), level, p.pos()), 2);
        CompoundTag done = new CompoundTag();
        done.putString("kind", BigWorks.Work.BRIDGE.name());
        done.putString("title", "the test bridge");
        done.putLong("day", level.getDayTime() / 24000L);
        done.putLong("site", plan.site().asLong());
        CivicRecord.list(CivicRecord.town(village), "worksDone").add(done);
        CivicRecord.changed();
        Ledger.forget(village, DONE + plan.site().asLong());
        return plan.site();
    }

    /** Tests: the town's visit. */
    public static void tickForTests(ServerLevel level, Villages.Village v) {
        tick(level, v);
    }
}
