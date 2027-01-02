package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A way in at every door. A building is laid out at one height and the ground in front of its door
 * is whatever the world made, so now and then a door opened onto a bank of earth a block high, or
 * onto a drop two blocks down that nobody could step up out of, and the house stood empty with its
 * folk outside it. On its rounds of the streets (TownWork) the town looks at its buildings' doors one
 * by one, and where the way in is not one a folk can walk, a hand comes and makes it so: earth in
 * the doorway dug out, a doorstep laid level with the door, and from there a step at a time (cut
 * into a bank, or built up out of a hollow) until the way meets the ground. Only the ground the
 * world made is dug, never anything built and nothing under a roof (a porch is the building's own);
 * every block laid comes out of the stores, and what is dug goes into them.
 */
public final class DoorWays {

    private DoorWays() {}

    /** How far out from a door the way is made, at most. */
    public static final int MOST_STEPS = 6;
    /** How deep a hollow is built up under a step, at most. */
    public static final int MOST_FILL = 4;
    /** Buildings looked at in one visit. */
    private static final int LOOK = 6;
    /** Cells mended at one door in one visit. */
    private static final int BUDGET = 8;

    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();

    /** A door's lower half, and the way out of it. */
    public record Door(BlockPos pos, Direction out) {}

    /** One thing to do for a door's way: dig out a cell, or lay a block in one. No place: the way runs
     *  into something built, and is not the town's to make. */
    public record Fix(@Nullable BlockPos pos, boolean dig, boolean top) {
        public Fix(@Nullable BlockPos pos, boolean dig) {
            this(pos, dig, false);
        }
    }

    static final Fix BLOCKED = new Fix(null, true);

    /** One visit (TownWork.tick): the next doors whose way in is not walkable, mended by a hand at them. */
    public static void tick(ServerLevel level, Villages.Village v) {
        List<Ledger.Building> all = Ledger.buildings(v.id());
        if (all.isEmpty()) return;
        int cursor = CURSOR.getOrDefault(v.id(), 0);
        for (int looked = 0; looked < Math.min(LOOK, all.size()); looked++) {
            Ledger.Building b = all.get(Math.floorMod(cursor, all.size()));
            for (Door d : doorsOf(level, b)) {
                if (mend(level, v, d, BUDGET) != 0) {      // work done here, or a hand on its way: back next visit
                    CURSOR.put(v.id(), cursor);
                    return;
                }
                StepKit.door(level, v, d);                 // [bridges18] a block up or down the way in: a stair, not a block
                if (approach(level, v, d, BUDGET) != 0) {  // [paths] then the path from it to the street, paved and lit
                    CURSOR.put(v.id(), cursor);
                    return;
                }
            }
            cursor++;
        }
        CURSOR.put(v.id(), cursor);
    }

    /**
     * Mend the way in at one door, up to so many cells: 1 if something was done, 0 if the way is
     * walkable already (or cannot be made so without breaking what somebody built), -1 if it waits
     * for a hand to come to it.
     */
    public static int mend(ServerLevel level, Villages.Village v, Door d, int budget) {
        return mend(level, v, d, budget, "streets");
    }

    private static int mend(ServerLevel level, Villages.Village v, Door d, int budget, String works) {
        int done = 0;
        int baled = bale(level, v, d, works);                                    // [doors474] a field's water on the doorstep, before anything
        if (baled != 0) return baled;
        for (int i = 0; i < budget; i++) {
            Fix fix = next(level, d);
            if (fix == null || fix.pos() == null) return done > 0 ? 1 : 0;
            if (!TownJobs.atWork(level, v, works, fix.pos(), "clearing the way to a door")) return done > 0 ? 1 : -1;
            if (fix.dig()) {
                // [inn481] A field's water hole behind the earth to be dug: filled first. (Dug through, it ran down to the door; the next hand stopped the
                // gap, the next cut the steps through it again, and an inn's folk had two hands at their door every day and a wet floor for it.)
                BlockPos wet = holeBehind(level, fix.pos());
                if (wet != null) {
                    BlockState fill = takeFill(level, v, false);
                    if (fill == null) return done > 0 ? 1 : 0;
                    level.setBlockAndUpdate(wet, fill);
                    done++;
                    continue;
                }
                BlockState there = level.getBlockState(fix.pos());
                for (ItemStack drop : Block.getDrops(there, level, fix.pos(), null)) TownWork.give(level, v, drop);
                level.destroyBlock(fix.pos(), false);
            } else {
                // [paths] The top of a step (the block a folk treads on) in cobblestone, like the doorstep: a step of
                // bare earth is a scar the rain and the sweepers argue over. Earth only under it, out of sight.
                BlockState lay = takeFill(level, v, fix.pos().getY() == d.pos().getY() - 1 || fix.top());
                if (lay == null) return done > 0 ? 1 : 0;         // nothing in the stores to lay: another day
                level.setBlockAndUpdate(fix.pos(), lay);
            }
            done++;
        }
        return 1;
    }

    /**
     * [doors474] A field's water hole on a doorstep, or the step before it, or beside either: filled with earth. One such hole flooded an inn's floor
     * from wall to wall, and the way in counted as open, water being no wall. Only a hole by itself with ploughland by it: never a pond, a canal or
     * the sea at somebody's door, nor water a player put there. 1 if one was filled, 0 if there is none, -1 if it waits for a hand.
     */
    static int bale(ServerLevel level, Villages.Village v, Door d, String works) {
        BlockPos q = holeAt(level, d);
        if (q == null) return 0;
        if (!TownJobs.atWork(level, v, works, q, "filling a water hole at a door")) return -1;
        BlockState lay = takeFill(level, v, false);
        if (lay == null) return 0;
        level.setBlockAndUpdate(q, lay);
        return 1;
    }

    /** [doors474] The first such hole at this door, the highest first; null with none. */
    @Nullable
    private static BlockPos holeAt(ServerLevel level, Door d) {
        Direction side = d.out().getClockWise();
        for (int k = 1; k <= 2; k++) {
            for (int a = -1; a <= 1; a++) {
                for (int dy = 2; dy >= -1; dy--) {
                    BlockPos q = d.pos().relative(d.out(), k).relative(side, a).above(dy);
                    if (Arrived.at(level, q) && hole(level, q)) return q;
                }
            }
        }
        for (int dy = 1; dy >= 0; dy--) {
            BlockPos q = d.pos().relative(d.out()).above(dy), gap = Arrived.at(level, q) ? whereItRuns(level, q) : null;
            if (gap != null) return gap;
        }
        return null;
    }

    /** [inn481] A field's water hole beside this cell or over it, that would run out through it; null with none. */
    @Nullable
    private static BlockPos holeBehind(ServerLevel level, BlockPos cell) {
        for (Direction n : Direction.values()) {
            BlockPos q = cell.relative(n);
            if (n != Direction.DOWN && Arrived.at(level, q) && hole(level, q)) return q;
        }
        return null;
    }

    /** [shut478] How many steps of a stream are followed up from a door. */
    private static final int UP_IT = 14;

    /**
     * [shut478] Water running by here out of a field's hole further up, with a side of it gone: where it leaves the hole, to be stopped there, the field
     * keeping its water. Null for a brook or a pond's. (An inn's door stood in a stream from a field's hole four blocks up the slope.)
     */
    @Nullable
    private static BlockPos whereItRuns(ServerLevel level, BlockPos from) {
        BlockPos q = from;
        for (int i = 0; i < UP_IT; i++) {
            net.minecraft.world.level.material.FluidState here = level.getFluidState(q);
            if (!here.is(net.minecraft.tags.FluidTags.WATER) || here.isSource() || !level.getBlockState(q).is(Blocks.WATER)) return null;
            BlockPos up = null;
            int best = here.getAmount();
            if (level.getFluidState(q.above()).is(net.minecraft.tags.FluidTags.WATER)) up = q.above();
            else for (Direction n : Direction.Plane.HORIZONTAL) {
                BlockPos p = q.relative(n);
                net.minecraft.world.level.material.FluidState f = Arrived.at(level, p) ? level.getFluidState(p) : net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState();
                if (!f.is(net.minecraft.tags.FluidTags.WATER) || f.getAmount() <= best && !f.isSource()) continue;
                best = f.isSource() ? 9 : f.getAmount();
                up = p;
            }
            if (up == null) return null;
            if (level.getFluidState(up).isSource()) return hole(level, up) ? q : null;
            q = up;
        }
        return null;
    }

    /** [shut478] The works of the hand that sees to the doors nobody can get in at. */
    private static final String SHUT = "shut doors";
    /** [shut478] Buildings looked at a visit for a door that is shut, and how long a hand is waited for at one of them, in ticks. */
    private static final int A_ROUND = 24;
    private static final long WAITED_FOR = 1800L;
    private static final Map<UUID, Integer> ROUND_AT = new ConcurrentHashMap<>();
    private static final Map<UUID, java.util.ArrayDeque<Door>> TO_OPEN = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ASKED_SINCE = new ConcurrentHashMap<>();
    private static final Map<UUID, BlockPos> LAST_DOOR = new ConcurrentHashMap<>();

    /**
     * [shut478] The doors nobody can get in at, or with a field's water at them, on a round of their own and with a hand of their own. (They were come
     * to one by one with every other door's path and lamp: a town of three hundred doors had not got to its inn in days, the floor of it under water,
     * nor to a cafe with an old bit of street in front of its door and a house with a tree grown across.)
     */
    static void openUp(ServerLevel level, Villages.Village v, long now) {
        java.util.ArrayDeque<Door> todo = TO_OPEN.computeIfAbsent(v.id(), k -> new java.util.ArrayDeque<>());
        List<Ledger.Building> all = Ledger.buildings(v.id());
        int at = ROUND_AT.getOrDefault(v.id(), 0);
        if (todo.isEmpty() && at >= all.size()) at = 0;                          // round again
        // [near481] The round goes on while the hand walks, and the next door is the nearest to it of all that want opening: they were taken in the
        // order the buildings went up, and one hand crossed a city of a hundred and twelve of them from end to end for every door.
        if (at < all.size()) {
            for (int i = 0; i < A_ROUND && at < all.size(); i++) {
                Ledger.Building b = all.get(at++);
                if (!Arrived.at(level, b.anchor()) || Ledger.raising(v.id(), b.anchor())) continue;
                for (Door d : doorsOf(level, b)) {
                    Fix fix = holeAt(level, d) != null ? BLOCKED : next(level, d);
                    if (fix != null && (fix.pos() != null || holeAt(level, d) != null) && !todo.contains(d)) todo.add(d);
                }
            }
            ROUND_AT.put(v.id(), at);
        }
        if (todo.size() > 1 && !ASKED_SINCE.containsKey(v.id())) {
            VillageFolkEntity hand = TownJobs.handAt(level, v.id(), SHUT);
            BlockPos from = hand != null ? hand.blockPosition() : LAST_DOOR.getOrDefault(v.id(), v.centre());
            Door near = null;
            for (Door d : todo) if (near == null || d.pos().distSqr(from) < near.pos().distSqr(from)) near = d;
            todo.remove(near);
            todo.addFirst(near);
        }
        Door d = todo.peek();
        if (d == null) return;
        int did = mend(level, v, d, BUDGET, SHUT);
        long since = ASKED_SINCE.computeIfAbsent(v.id(), k -> now);
        if (did > 0) ASKED_SINCE.put(v.id(), now);
        if (did == 0 || did < 0 && now - since > WAITED_FOR) {                    // open, or nobody gets to it: the next
            LAST_DOOR.put(v.id(), todo.poll().pos());
            ASKED_SINCE.remove(v.id());
        }
    }

    /** [shut478] Tests: so many visits of it, begun afresh. */
    public static void openUpForTests(ServerLevel level, Villages.Village v, int visits) {
        TO_OPEN.remove(v.id());
        ROUND_AT.remove(v.id());
        for (int i = 0; i < visits; i++) openUp(level, v, level.getGameTime() + i);
    }

    /** A field's hole: one source of still water, no other beside it, ploughland within two of it. */
    private static boolean hole(ServerLevel level, BlockPos q) {
        if (!level.getBlockState(q).is(Blocks.WATER) || !level.getFluidState(q).isSource() || PlayerBlocks.placed(level, q)) return false;
        for (Direction n : Direction.values()) if (level.getFluidState(q.relative(n)).isSource()) return false;
        for (BlockPos p : BlockPos.betweenClosed(q.offset(-2, -1, -2), q.offset(2, 1, 2))) if (level.getBlockState(p).is(Blocks.FARMLAND)) return true;
        return false;
    }

    /** A block out of the stores to lay under a step: cobblestone for the doorstep, earth or stone below. */
    @Nullable
    static BlockState takeFill(ServerLevel level, Villages.Village v, boolean doorstep) {
        if (doorstep && TownWork.take(level, v, s -> s.is(Items.COBBLESTONE), 1)) return Blocks.COBBLESTONE.defaultBlockState();
        if (TownWork.take(level, v, s -> s.is(Items.DIRT), 1)) return Blocks.DIRT.defaultBlockState();
        if (TownWork.take(level, v, s -> s.is(Items.COBBLESTONE), 1)) return Blocks.COBBLESTONE.defaultBlockState();
        if (TownWork.take(level, v, s -> s.is(Items.COBBLED_DEEPSLATE), 1)) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        return null;
    }

    /** Every door of a building, each with its side away from the middle of the building. */
    public static List<Door> doorsOf(Level level, Ledger.Building b) {
        List<Door> out = new ArrayList<>();
        int half;
        Map<Long, Direction> drawn = Map.of();
        int[] box = null;
        try {
            String d = BigPremises.drawingOf(b);                                   // [biggrow] a bigger building's doors too
            if (Blueprints.has(d)) {
                drawn = sides(d, b);
                box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), true);
            }
            int[] h = Blueprints.has(d) ? Blueprints.fullHalf(d) : BuildGoal.footprint(d);
            half = Math.max(h[0], h[1]) + 1;
        } catch (RuntimeException e) {
            half = 6;
        }
        BlockPos a = b.anchor();
        if (!Arrived.here(level, a.getX() >> 4, a.getZ() >> 4)) return out;
        for (BlockPos p : BlockPos.betweenClosed(a.offset(-half, -2, -half), a.offset(half, 14, half))) {
            BlockState st = level.getBlockState(p);
            if (!(st.getBlock() instanceof DoorBlock) || st.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            if (box != null && (p.getX() < box[0] || p.getX() > box[1] || p.getZ() < box[2] || p.getZ() > box[3])) continue;   // [doors492] the house next door's
            Direction f = st.getValue(DoorBlock.FACING);
            Direction to = drawn.get(p.asLong());
            Direction side = to != null && to.getAxis() == f.getAxis() ? to : flat(p.relative(f), a) >= flat(p.relative(f.getOpposite()), a) ? f : f.getOpposite();
            out.add(new Door(p.immutable(), side));
        }
        return out;
    }

    /** [doors492] Which way is out of each door of a building's drawing (TownBlocks.outOf), worked out once. */
    private static final Map<String, Map<Long, Direction>> SIDES = new ConcurrentHashMap<>();

    private static Map<Long, Direction> sides(String drawing, Ledger.Building b) {
        return SIDES.computeIfAbsent(drawing + "@" + b.anchor().asLong() + "/" + b.facing().get2DDataValue(), k -> {
            List<BuildGoal.Placement> plan = BuildGoal.plan(drawing, b.anchor(), b.facing(), 13);
            java.util.Set<Long> mine = new java.util.HashSet<>();
            for (BuildGoal.Placement p : plan) if (p.part() != BuildGoal.Part.CLEAR) mine.add(p.pos().asLong());
            Map<Long, Direction> to = new java.util.HashMap<>();
            for (BuildGoal.Placement p : plan) {
                if (p.part() != BuildGoal.Part.DOOR) continue;
                Direction d = TownBlocks.outOf(p.pos(), b.anchor(), mine);
                if (d != null) to.put(p.pos().asLong(), d);
            }
            return Map.copyOf(to);
        });
    }

    /** [doors492] Tests: each door of a drawing (from its anchor, facing north), the way out of it, and "was" the side farther from the middle where that differs. */
    public static List<String> sidesForTests(String drawing) {
        Ledger.Building b = new Ledger.Building(drawing, new BlockPos(0, 64, 0), Direction.NORTH);
        List<String> out = new ArrayList<>();
        sides(drawing, b).forEach((at, to) -> {
            BlockPos p = BlockPos.of(at);
            boolean far = flat(p.relative(to), b.anchor()) < flat(p.relative(to.getOpposite()), b.anchor());
            out.add(p.getX() + "," + (p.getY() - 64) + "," + p.getZ() + " " + to + (far ? " (was " + to.getOpposite() + ")" : ""));
        });
        return out;
    }

    private static double flat(BlockPos p, BlockPos a) {
        double dx = p.getX() - a.getX(), dz = p.getZ() - a.getZ();
        return dx * dx + dz * dz;
    }

    /**
     * The first thing to do to make the way in at this door walkable: null when it is walkable, BLOCKED
     * when it runs into something built. Walked out from the door: the doorstep level with the door, its
     * floor under it and two blocks of room over it; then a step at a time toward the ground's own
     * height, never more than one up or down, until it meets the ground.
     */
    @Nullable
    public static Fix next(Level level, Door d) {
        Direction turn = TurnedFlights.side(level, d);                   // [growth22] a long flight turned along the wall
        if (turn != null) return TurnedFlights.next(level, d, turn);
        // [doors474] And out of a pit, where there is a bank to cut: what is walled in by something built is as it was meant to be.
        Fix f = way(level, d, true);
        return f == BLOCKED ? way(level, d, false) : f;
    }

    /** How far about a doorstep its ground must go for it to be out in the open. */
    private static final int ABOUT = 7;
    /** The longest way out of a pit: its floor crossed, and the steps up after. */
    private static final int MOST_WAY = 12;

    /**
     * [doors474] Is this ground the floor of a pit: nowhere further than {@link #ABOUT} to be walked to from it, and no edge of it a drop? A villa set
     * down inside a hill had its porch dug out in front of it, level and five wide with a bank three high all round, and its door counted as open.
     */
    static boolean pit(Level level, Door d, BlockPos from) {
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        todo.add(from);
        seen.add(BlockPos.asLong(from.getX(), 0, from.getZ()));
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (Direction n : Direction.Plane.HORIZONTAL) {
                BlockPos q = p.relative(n);
                if (Math.max(Math.abs(q.getX() - from.getX()), Math.abs(q.getZ() - from.getZ())) > ABOUT || !Arrived.here(level, q.getX() >> 4, q.getZ() >> 4)) return false;
                if (q.getX() == d.pos().getX() && q.getZ() == d.pos().getZ() || seen.contains(BlockPos.asLong(q.getX(), 0, q.getZ()))) continue;
                BlockState in = level.getBlockState(q);
                if (in.getBlock() instanceof DoorBlock || in.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock || !in.getFluidState().isEmpty()) return false;
                int y = p.getY() + 1;
                if (!passable(level, p.above(2))) y--;                   // no headroom to step up from here
                while (y > p.getY() - 4 && !(solid(level, q.atY(y - 1)) && room(level, q.atY(y)))) {
                    if (y <= p.getY() && !passable(level, q.atY(y))) { y = Integer.MIN_VALUE; break; }
                    y--;
                }
                if (y == Integer.MIN_VALUE) continue;                    // a bank, or a wall
                if (y <= p.getY() - 4) {
                    if (passable(level, q) && passable(level, q.above())) return false;            // a drop: out in the open
                    continue;
                }
                seen.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
                todo.add(q.atY(y));
            }
        }
        return true;
    }

    @Nullable
    private static Fix way(Level level, Door d, boolean pits) {
        int most = MOST_STEPS;
        BlockPos door = d.pos();
        Direction out = d.out();
        int walk = door.getY();
        BlockPos prev = door;
        for (int k = 1; k <= most; k++) {
            BlockPos col = door.relative(out, k);
            if (!Arrived.here(level, col.getX() >> 4, col.getZ() >> 4)) return null;
            int want;
            if (k == 1) {
                want = walk;
            } else {
                int ground = standNear(level, col, walk);
                // Met: the ground here is a step from the last one at most, with room to stand on it.
                if (Math.abs(ground - walk) <= 1 && (ground <= walk || passable(level, prev.atY(walk + 2)))) {
                    // [bridges18] Not on a step the town laid itself with the way dropping on past it (a drop of two left
                    // halfway down a flight): that is no ground, and the way goes on from it.
                    boolean pit = pits && most < MOST_WAY && pit(level, d, col.atY(ground));
                    if (pit) most++;
                    else {
                        if (k == most || !laidStep(level.getBlockState(col.atY(ground - 1)))) return null;
                        int beyond = standNear(level, door.relative(out, k + 1), ground);
                        if (Math.abs(beyond - ground) <= 1) return null;
                    }
                    want = ground;
                } else {
                    want = ground > walk ? walk + 1 : walk - 1;
                }
                // [build-world] No headroom to step up from the last step (a lamp hung over the doorstep, a porch's eaves):
                // the bank is cut down level instead, a way into it. Stepped up, the way was "something built" and never
                // made, and the inn's door opened onto a bank of earth two high.
                if (want > walk) {
                    BlockPos over = prev.atY(walk + 2);
                    if (!passable(level, over) && !diggable(level, over, level.getBlockState(over))) want = walk;
                }
            }
            BlockPos feet = col.atY(want);
            boolean roofed = roofed(level, col, want);
            // Room to rise onto it from the last step.
            if (want > walk) {
                Fix f = clear(level, prev.atY(walk + 2), roofed(level, prev, walk));
                if (f != null) return f;
            }
            // Room to stand on it: two blocks clear, top down. [build-world] The doorstep's own earth is dug out even
            // under the eaves: it is the lot's ground at the door, no porch's floor, and left there it shut the door of
            // every building whose roof overhangs its step on a hummock.
            for (BlockPos cell : new BlockPos[] { feet.above(), feet }) {
                Fix f = clear(level, cell, roofed && k > 1);
                if (f != null) return f;
            }
            // [doors492] A bridge's railing for a doorstep: nobody steps up onto it.
            if (k <= 2 && level instanceof ServerLevel sl && BridgeKit.parapet(sl, feet.below())) return new Fix(feet.below(), true);
            // Something under it to stand on: a hollow built up from its bottom.
            if (!solid(level, feet.below())) {
                // [doors492] A step down from the door under the eaves, to something laid there: walked as it is.
                if (roofed && k == 1 && passable(level, feet.below()) && solid(level, feet.below(2))) {
                    walk = want - 1;
                    prev = col;
                    continue;
                }
                if (roofed && !hollow(level, feet)) return BLOCKED;
                int bottom = feet.getY() - 1;
                while (bottom > feet.getY() - 1 - MOST_FILL && !solid(level, feet.atY(bottom - 1))) bottom--;
                if (!solid(level, feet.atY(bottom - 1))) return BLOCKED;      // too deep a hole to build up
                BlockState there = level.getBlockState(feet.atY(bottom));
                // [doors492] A field's row at the foot of it gives way: a shop's door stood three over a strip of wheat, and nothing was laid on wheat.
                if (growing(level, feet.atY(bottom), there)) return new Fix(feet.atY(bottom), true);
                if (!there.canBeReplaced() || there.getFluidState().is(FluidTags.LAVA)) return BLOCKED;
                return new Fix(feet.atY(bottom), false, bottom == feet.getY() - 1);   // [paths] the top of the fill: trodden on
            }
            walk = want;
            prev = col;
        }
        return null;
    }

    /**
     * [doors493] Under the eaves, but nothing laid there to step down to: two and more of air, and the world's own ground or a field at the bottom. That is
     * built up like any other hollow. (Rowanleigh's shop stood with its door three over a strip of wheat; its roof came out over the doorstep, and a
     * porch's floor is never touched, so nobody had got in for a week.)
     */
    private static boolean hollow(Level level, BlockPos feet) {
        for (int down = 1; down <= MOST_FILL + 1; down++) {
            BlockPos p = feet.below(down);
            if (!solid(level, p)) continue;
            BlockState st = level.getBlockState(p);
            return down > 2 && (MineStairs.ground(st) || st.is(Blocks.FARMLAND) || st.is(Blocks.DIRT_PATH));
        }
        return false;
    }

    /** [doors492] A crop, or another plant that is not simply built over, and no player's: taken up where a step is to be laid. */
    static boolean growing(Level level, BlockPos pos, BlockState st) {
        return st.getBlock() instanceof net.minecraft.world.level.block.BushBlock && !st.canBeReplaced()
            && level instanceof ServerLevel sl && !PlayerBlocks.placed(sl, pos);
    }

    /** [bridges18] A step the town laid on a way in (its cobbles, its stairs, the earth it built up), not the world's own ground. */
    private static boolean laidStep(BlockState st) {
        return st.is(Blocks.COBBLESTONE) || st.getBlock() instanceof net.minecraft.world.level.block.StairBlock || st.is(Blocks.COBBLED_DEEPSLATE)
            || st.is(Blocks.DIRT) || st.is(Blocks.STONE_BRICKS);
    }

    /**
     * The height a folk would stand at in this column, near this one: the highest place three up to six
     * down with something under it and two blocks of room over it. Well above when the column is solid
     * that high (a bank to cut steps into), well below when there is nothing to stand on (a drop).
     */
    static int standNear(Level level, BlockPos col, int walk) {
        for (int y = walk + 3; y >= walk - 6; y--) {
            if (solid(level, col.atY(y - 1)) && room(level, col.atY(y))) return y;
        }
        return solid(level, col.atY(walk)) ? walk + 10 : walk - 10;
    }

    /** A roof over this spot (a porch's, an arcade's, a room's): something built within eight over it. */
    static boolean roofed(Level level, BlockPos col, int walk) {
        for (int y = walk + 2; y <= walk + 9; y++) {
            BlockPos p = col.atY(y);
            BlockState st = level.getBlockState(p);
            if (!spans(st.getCollisionShape(level, p)) || diggable(level, p, st)) continue;
            return true;
        }
        return false;
    }

    /** [build-world] Does this shape cover its cell from side to side, as a roof does (a block, a slab, a stair)? A lamp
     *  hung over a doorstep is no roof, and the earth in the doorway under it was left there for good. */
    private static boolean spans(net.minecraft.world.phys.shapes.VoxelShape shape) {
        if (shape.isEmpty()) return false;
        var box = shape.bounds();
        return box.getXsize() >= 0.99 && box.getZsize() >= 0.99;
    }

    /** What is in this cell that must come out for a folk to walk through it: null when it is clear;
     *  BLOCKED when it is something built, or anything under a roof. */
    @Nullable
    static Fix clear(Level level, BlockPos cell, boolean roofed) {
        if (passable(level, cell)) return null;
        if (!roofed && diggable(level, cell, level.getBlockState(cell))) return new Fix(cell, true);
        // [doors474] Ploughland across the way in to a door: the field gives way, one furrow of it. (Kept to everywhere else: "never a field".)
        if (!roofed && level.getBlockState(cell).is(Blocks.FARMLAND) && level instanceof ServerLevel sl && !PlayerBlocks.placed(sl, cell)) return new Fix(cell, true);
        // [fix78] A crafting table a hand set down there to work at (the storehouse's door was shut by one): back to the
        // stores. A player's own stays where it is.
        if (!roofed && level.getBlockState(cell).is(Blocks.CRAFTING_TABLE)
            && level instanceof ServerLevel sl && !PlayerBlocks.placed(sl, cell)) return new Fix(cell, true);
        // [doors492] A bridge's railing, or its light, across a door; and an empty barrel the town stood before one.
        if (level instanceof ServerLevel sl && BridgeKit.parapet(sl, cell)) return new Fix(cell, true);
        if (!roofed && level.getBlockState(cell).is(Blocks.BARREL) && level instanceof ServerLevel sl && !PlayerBlocks.placed(sl, cell)
            && (!(level.getBlockEntity(cell) instanceof net.minecraft.world.Container c) || c.isEmpty())
            && TownBlocks.atADoor(level, cell)) return new Fix(cell, true);
        return BLOCKED;
    }

    /** Ground the world made, a tree's leaves or trunk, snow, a worn path: what the town may dig out of a
     *  doorway. Never a field, nor the cobblestone somebody laid. */
    static boolean diggable(Level level, BlockPos pos, BlockState st) {
        if (st.hasBlockEntity() || st.is(Blocks.FARMLAND)) return false;
        if (st.is(Blocks.DIRT_PATH)) return true;
        if (st.is(BlockTags.LEAVES)) return true;
        if (st.is(BlockTags.LOGS)) return BuildGoal.isTreeLog(level, pos);
        if (st.is(Blocks.SNOW_BLOCK) || st.is(Blocks.SNOW)) return true;
        return MineStairs.ground(st) && !st.is(Blocks.COBBLESTONE) && !st.is(Blocks.COBBLED_DEEPSLATE)
            && !st.is(Blocks.MOSSY_COBBLESTONE);
    }

    static boolean passable(Level level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        return st.getCollisionShape(level, p).isEmpty() && !st.getFluidState().is(FluidTags.LAVA);
    }

    private static boolean room(Level level, BlockPos feet) {
        return passable(level, feet) && passable(level, feet.above());
    }

    static boolean solid(Level level, BlockPos p) {
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    // ------------------------------------------------------------------ [paths] the path to the street

    /** How far out of a door the street may be for a path to be laid to it. */
    public static final int MOST_PATH = 8;

    /**
     * [paths] The path from a door to its street, once the way in is walkable (mend): straight out of the door to the first
     * block of a street or the square, laid in what that street is laid in (a worn path, or the stones of a paved one), the
     * grass and flowers off it, a stray block in the two places before the door taken away, and a lamp by it where it
     * meets the street if the way is dark (the town's post and lantern from the Iron Age, a torch on a post before). One
     * piece of work at a time, by hand (TownJobs), out of the stores: 1 if something was done, 0 if there is nothing to do
     * (or nothing the town can do: a door with no street straight out of it), -1 if it waits for a hand.
     */
    public static int approach(ServerLevel level, Villages.Village v, Door d, int budget) {
        if (!Footways.live()) return 0;
        if (TurnedFlights.side(level, d) != null) return 0;             // [growth22] its flight comes down along the wall to the ground
        List<BlockPos> way = pathTo(v, d);
        if (way == null) return 0;
        int done = 0;
        BlockPos street = d.pos().relative(d.out(), way.size() + 1);
        BlockState streetTop = streetTop(level, street);
        for (int k = 0; k < way.size() && done < budget; k++) {
            BlockPos col = way.get(k);
            BlockPos feet = Footways.standNear(level, col.atY(d.pos().getY()), 1, MOST_STEPS);
            if (feet == null) return done > 0 ? 1 : 0;
            // The two places before the door: a stray block in them taken away.
            if (k < 2) {
                for (BlockPos c : new BlockPos[]{ feet, feet.above() }) {
                    BlockState st = level.getBlockState(c);
                    if (Footways.passable(level, c) || !Footways.stray(level, v, c, st)) continue;
                    if (!TownBlocks.mayBreak(level, v, c, TownBlocks.Why.DOORWAY)) continue;
                    if (!TownJobs.atWork(level, v, "streets", c, "clearing the way to a door")) return done > 0 ? 1 : -1;
                    for (ItemStack drop : Block.getDrops(st, level, c, null)) TownWork.give(level, v, drop);
                    level.destroyBlock(c, false);
                    TownBlocks.traced(v, c, TownBlocks.Why.DOORWAY);
                    done++;
                }
            }
            // The grass and flowers off the path, and the earth under it worn or paved.
            BlockState plant = level.getBlockState(feet);
            BlockPos floor = feet.below();
            BlockState ground = level.getBlockState(floor);
            if (!TownWork.earth(ground) || !TownBlocks.mayPlace(level, v, floor, TownBlocks.Why.DOORWAY)) continue;
            BlockState lay = Blocks.DIRT_PATH.defaultBlockState();
            if (streetTop != null && !streetTop.is(Blocks.DIRT_PATH) && TownWork.take(level, v, s -> s.is(streetTop.getBlock().asItem()), 1)) lay = streetTop;
            if (!TownJobs.atWork(level, v, "streets", floor, "laying the path to a door")) {
                if (!lay.is(Blocks.DIRT_PATH)) TownWork.give(level, v, new ItemStack(lay.getBlock().asItem()));
                return done > 0 ? 1 : -1;
            }
            if (!plant.isAir() && plant.canBeReplaced() && plant.getFluidState().isEmpty()) level.removeBlock(feet, false);
            level.setBlockAndUpdate(floor, lay);
            TownBlocks.traced(v, floor, TownBlocks.Why.DOORWAY);
            done++;
        }
        if (done > 0) return 1;
        return light(level, v, d, way);
    }

    /** The places straight out of a door up to its street (the street's own first block not among them); null if no street
     *  begins within MOST_PATH, or another building stands in the way. */
    @Nullable
    static List<BlockPos> pathTo(Villages.Village v, Door d) {
        List<BlockPos> way = new ArrayList<>();
        for (int k = 1; k <= MOST_PATH; k++) {
            BlockPos p = d.pos().relative(d.out(), k);
            if (Footways.street(v, p.getX(), p.getZ()) || Footways.square(v, p.getX(), p.getZ())) return way;
            way.add(p);
        }
        return null;
    }

    /** What the street at this place is laid in: its top block (a worn path, cobbles, bricks); null if it is not laid. */
    @Nullable
    private static BlockState streetTop(Level level, BlockPos street) {
        BlockPos feet = Footways.standNear(level, street, 3, 6);
        if (feet == null) return null;
        BlockState top = level.getBlockState(feet.below());
        if (top.is(Blocks.DIRT_PATH) || top.is(Blocks.COBBLESTONE) || top.is(Blocks.STONE_BRICKS) || top.is(Blocks.GRAVEL)
            || top.is(Blocks.MOSSY_COBBLESTONE) || top.is(Blocks.POLISHED_ANDESITE) || top.is(Blocks.BRICKS)) return top;
        return null;
    }

    /** The light a path wants, in the dark of night: as much as a torch gives a few blocks off. */
    public static final int LIT = 8;

    /** Is this path lit: its doorstep and its end both in the light of a lamp? */
    public static boolean lit(Level level, Door d, List<BlockPos> way) {
        BlockPos first = d.pos().relative(d.out()), last = way.isEmpty() ? first : way.get(way.size() - 1);
        for (BlockPos p : new BlockPos[]{ first, last }) {
            BlockPos feet = Footways.standNear(level, p.atY(d.pos().getY()), 1, MOST_STEPS);
            if (feet == null) feet = p.atY(d.pos().getY());
            if (level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, feet) < LIT) return false;
        }
        return true;
    }

    /** A lamp beside a dark path, by the street end of it on the lot's own ground: 1 if one went up, -1 waiting for a hand. */
    private static int light(ServerLevel level, Villages.Village v, Door d, List<BlockPos> way) {
        if (lit(level, d, way)) return 0;
        Direction right = d.out().getClockWise();
        List<BlockPos> spots = new ArrayList<>();
        for (int k = way.size() - 1; k >= 0; k--) {
            spots.add(way.get(k).relative(right));
            spots.add(way.get(k).relative(right.getOpposite()));
        }
        for (BlockPos col : spots) {
            if (Footways.builtOn(v, col.getX(), col.getZ()) || Footways.street(v, col.getX(), col.getZ())
                || Footways.square(v, col.getX(), col.getZ())) continue;
            BlockPos feet = Footways.standNear(level, col.atY(d.pos().getY()), 1, MOST_STEPS);
            if (feet == null || !level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()
                || !level.getBlockState(feet.above(2)).isAir()) continue;
            BlockState under = level.getBlockState(feet.below());
            if (!under.isFaceSturdy(level, feet.below(), Direction.UP) || under.is(Blocks.FARMLAND)) continue;
            if (!TownBlocks.mayAll(level, v, TownBlocks.Why.LAMP, feet, feet.above(), feet.above(2))) continue;
            boolean iron = Villages.ageOf(v.id()).ordinal() >= Villages.Age.IRON.ordinal();
            if (iron && !Masonry.canLight(level, v)) iron = false;
            if (!iron && Market.stock(level, v.id(), s -> s.is(Items.TORCH)) == 0) return 0;
            if (!TownJobs.atWork(level, v, "streets", feet, "putting up a lamp by a door")) return -1;
            Block lamp = iron ? Masonry.light(level, v) : null;
            if (lamp == null && !TownWork.take(level, v, s -> s.is(Items.TORCH), 1)) return 0;
            if (!TownWork.take(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS), 1)
                    && !TownWork.take(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS), 1)) {
                if (lamp != null) Masonry.unlight(level, v, lamp); else TownWork.give(level, v, new ItemStack(Items.TORCH));
                return 0;
            }
            Block post = HouseSigns.fenceOf(v.id());
            level.setBlockAndUpdate(feet, post.defaultBlockState());
            if (lamp != null) {
                level.setBlockAndUpdate(feet.above(), post.defaultBlockState());
                level.setBlockAndUpdate(feet.above(2), lamp.defaultBlockState());
            } else {
                level.setBlockAndUpdate(feet.above(), Blocks.TORCH.defaultBlockState());
            }
            TownBlocks.traced(v, feet, TownBlocks.Why.LAMP);
            return 1;
        }
        return 0;
    }

    /** Is the way in at this door one a folk can walk? */
    public static boolean walkable(Level level, Door d) {
        return next(level, d) == null;
    }

    /** Tests: the way straight out of a door to its street. */
    @Nullable
    public static List<BlockPos> pathToForTests(Villages.Village v, Door d) {
        return pathTo(v, d);
    }

    /** [build-world] Tests: the way in at a door made now, as mend makes it, of cobblestone and earth from nowhere
     *  (no town, no stores, no hand). How many cells it took; -1 if the way runs into something built. */
    public static int mendForTests(Level level, Door d) {
        for (int n = 0; n < 64; n++) {
            Fix fix = next(level, d);
            if (fix == null) return n;
            if (fix.pos() == null) return -1;
            if (fix.dig()) level.destroyBlock(fix.pos(), false);
            else level.setBlockAndUpdate(fix.pos(), (fix.pos().getY() == d.pos().getY() - 1 || fix.top()
                ? Blocks.COBBLESTONE : Blocks.DIRT).defaultBlockState());
        }
        return 64;
    }

    /** Tests: is this bare earth, not a path? */
    public static boolean earthForTests(BlockState st) {
        return TownWork.earth(st);
    }

    public static void resetForTests() {
        CURSOR.clear();
        ROUND_AT.clear();
        TO_OPEN.clear();
        ASKED_SINCE.clear();
        LAST_DOOR.clear();
    }
}
