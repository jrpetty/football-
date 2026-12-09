package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * [bridges18] How a crossing or a flight of steps the folk built looks and walks, counted: the way a folk walks from one
 * end to the other (the cheapest walk, swimming only where it must), and along it what makes a bridge or a stair look
 * scattered rather than built.
 * <ul>
 * <li><b>mixed</b>: materials beyond the first among the made blocks in the box (spruce planks and spruce logs are one
 *     timber; stone bricks and their stairs one stone; lights not counted);</li>
 * <li><b>gaps</b>: places the walk has to swim;</li>
 * <li><b>rails</b>: places on the walk over a drop of more than a block with no railing on that side;</li>
 * <li><b>uneven</b>: changes of height along the walk over the water;</li>
 * <li><b>fullSteps</b>: a block up or down the walk onto a full block (no stair or slab to take it);</li>
 * <li><b>drops</b>: two blocks or more down at once on the walk (a step missing altogether);</li>
 * <li><b>wrongStairs</b>: a stair on the walk that does not face the way up;</li>
 * <li><b>landings</b>: flights of more than six steps with no level place;</li>
 * <li><b>unlit</b>: places on the walk over the water more than seven blocks from a light.</li>
 * </ul>
 * [bridgefix] And, for a bridge as a player meets it on real ground ({@link #bridge}):
 * <ul>
 * <li><b>incomplete</b>: cells of the deck (or pieces of the bridge as drawn) that do not stand;</li>
 * <li><b>endGaps</b>: an end that does not meet the ground: walking out from the deck's end along the bridge, a step of two
 *     blocks or more up or down, a hole or water before the bank is reached;</li>
 * <li><b>noStairs</b>: a full block to climb at an end (the bank higher or lower than the deck, and no stair or slab to take
 *     the step);</li>
 * <li><b>unreachable</b>: a bank from which a walk on foot (a block up at a time, never swimming) never gets onto the deck.</li>
 * </ul>
 */
public final class BridgeStairAudit {

    private BridgeStairAudit() {}

    public static final class Counts {
        public int mixed, gaps, rails, uneven, fullSteps, drops, wrongStairs, landings, unlit, walk, overWater;
        /** [bridgefix] The bridge as a player meets it: cells not standing, ends not meeting the ground, full-block steps at an
         *  end, banks the deck cannot be walked onto from. */
        public int incomplete, endGaps, noStairs, unreachable;
        public boolean walked;
        public final List<String> families = new ArrayList<>();
        /** Where the first few faults are, to find them by. */
        public final List<String> where = new ArrayList<>();

        /** [bridgefix] Where the ends' faults are (what the user saw), kept apart from the rest. */
        public final List<String> endsWhere = new ArrayList<>();

        void at(String what, BlockPos p) {
            if (where.size() < 6) where.add(what + "@" + p.toShortString());
        }

        void atEnd(String what, BlockPos p) {
            if (endsWhere.size() < 8) endsWhere.add(what + "@" + p.toShortString());
        }

        public int faults() { return mixed + gaps + rails + uneven + fullSteps + drops + wrongStairs + landings + unlit + ends(); }

        /** [bridgefix] What the user saw: half built, not meeting the bank, no steps up, no way on. */
        public int ends() { return incomplete + endGaps + noStairs + unreachable; }

        public void add(Counts o) {
            mixed += o.mixed; drops += o.drops; gaps += o.gaps; rails += o.rails; uneven += o.uneven; fullSteps += o.fullSteps;
            wrongStairs += o.wrongStairs; landings += o.landings; unlit += o.unlit; walk += o.walk; overWater += o.overWater;
            incomplete += o.incomplete; endGaps += o.endGaps; noStairs += o.noStairs; unreachable += o.unreachable;
            walked &= o.walked;
        }

        @Override
        public String toString() {
            return "mixed " + mixed + " " + families + ", gaps " + gaps + ", rails " + rails + ", uneven " + uneven + ", fullSteps " + fullSteps + ", drops " + drops
                + ", wrongStairs " + wrongStairs + ", landings " + landings + ", unlit " + unlit
                + ", incomplete " + incomplete + ", endGaps " + endGaps + ", noStairs " + noStairs + ", unreachable " + unreachable
                + " (walk " + walk + ", over water " + overWater + ", dry " + walked + ")" + (endsWhere.isEmpty() ? "" : " ends " + endsWhere)
                + (where.isEmpty() ? "" : " " + where);
        }
    }

    /** The material a made block is of, by its name: "spruce", "stone_brick", "cobblestone"; null for a light or the world's own. */
    static String family(BlockState st) {
        if (st.isAir() || st.getBlock() instanceof LanternBlock || st.is(Blocks.TORCH) || st.is(Blocks.WALL_TORCH)) return null;
        if (!BridgeKit.made(st)) return null;
        String n = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        n = n.replace("stripped_", "");
        for (String end : new String[]{ "_planks", "_log", "_wood", "_fence_gate", "_fence", "_stairs", "_slab", "_wall" }) {
            if (n.endsWith(end)) { n = n.substring(0, n.length() - end.length()); break; }
        }
        if (n.endsWith("bricks")) n = n.substring(0, n.length() - 1);
        return n;
    }

    private static boolean passable(ServerLevel level, BlockPos p) {
        return Footways.passable(level, p);
    }

    private static boolean wet(ServerLevel level, BlockPos p) {
        return level.getFluidState(p).is(FluidTags.WATER);
    }

    /** Can a folk stand here dry: room, and a floor under it. */
    private static boolean stand(ServerLevel level, BlockPos feet) {
        return passable(level, feet) && passable(level, feet.above()) && !wet(level, feet) && Footways.floor(level, feet.below());
    }

    private static boolean overWater(ServerLevel level, BlockPos feet) {
        for (int d = 1; d <= 6; d++) {
            BlockPos q = feet.below(d);
            if (wet(level, q)) return true;
            BlockState st = level.getBlockState(q);
            if (BridgeKit.earth(st)) return false;
        }
        return false;
    }

    private static boolean railing(BlockState st) {
        return st.is(BlockTags.FENCES) || st.is(BlockTags.WALLS) || st.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock
            || st.is(BlockTags.LOGS) || st.is(BlockTags.PLANKS) || st.is(BlockTags.STONE_BRICKS) || st.is(Blocks.COBBLESTONE);
    }

    /** The cheapest walk from one place to another inside the box: a step costs one, a place in the water twenty. */
    static List<BlockPos> walk(ServerLevel level, BlockPos from, BlockPos to, int x0, int x1, int z0, int z1) {
        BlockPos start = Footways.standNear(level, from, 4, 6), goal = Footways.standNear(level, to, 4, 6);
        if (start == null || goal == null) return List.of();
        Map<BlockPos, Integer> cost = new HashMap<>();
        Map<BlockPos, BlockPos> came = new HashMap<>();
        PriorityQueue<long[]> q = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        cost.put(start, 0);
        q.add(new long[]{ 0, start.asLong() });
        int seen = 0;
        while (!q.isEmpty() && seen < 60000) {
            long[] top = q.poll();
            BlockPos at = BlockPos.of(top[1]);
            if (top[0] > cost.getOrDefault(at, Integer.MAX_VALUE)) continue;
            seen++;
            if (at.equals(goal)) break;
            boolean head = passable(level, at.above(2));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = at.relative(d);
                if (n.getX() < x0 || n.getX() > x1 || n.getZ() < z0 || n.getZ() > z1) continue;
                List<BlockPos> next = new ArrayList<>();
                if (head && (stand(level, n.above()) || wet(level, n.above()) && passable(level, n.above(2)))) next.add(n.above());
                if (passable(level, n) && passable(level, n.above())) {
                    for (int dy = 0; dy <= 3; dy++) {
                        BlockPos m = n.below(dy);
                        if (!passable(level, m)) break;
                        if (stand(level, m) || wet(level, m)) { next.add(m); break; }
                    }
                }
                for (BlockPos m : next) {
                    int c = (int) top[0] + (wet(level, m) ? 20 : 1);
                    if (c < cost.getOrDefault(m, Integer.MAX_VALUE)) {
                        cost.put(m, c);
                        came.put(m, at);
                        q.add(new long[]{ c, m.asLong() });
                    }
                }
            }
        }
        if (!cost.containsKey(goal)) return List.of();
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p = goal; p != null; p = came.get(p)) out.add(p);
        Collections.reverse(out);
        return out;
    }

    /** A crossing or a flight audited: the walk from one end to the other inside the box, and the made blocks in it. */
    public static Counts audit(ServerLevel level, BlockPos from, BlockPos to, int x0, int x1, int y0, int y1, int z0, int z1) {
        return audit(level, from, to, x0, x1, y0, y1, z0, z1, null, null);
    }

    /**
     * As above; [bridgefix] on the world's own ground, {@code foot}: the bridge's own columns (x, z as BlockPos.asLong(x, 0, z)),
     * the only places the walk's steps, drops, railings and landings are counted (a full block up the grass of the bank a
     * dozen blocks off is the land's, not the bridge's); {@code made}: the bridge's own blocks, the only ones its materials are
     * counted from (a tree on the bank is no second timber).
     */
    public static Counts audit(ServerLevel level, BlockPos from, BlockPos to, int x0, int x1, int y0, int y1, int z0, int z1,
                               @javax.annotation.Nullable Set<Long> foot, @javax.annotation.Nullable Set<Long> made) {
        Counts c = new Counts();
        // The materials.
        Map<String, Integer> fams = new HashMap<>();
        List<BlockPos> lights = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            BlockState st = level.getBlockState(p);
            if (st.getBlock() instanceof LanternBlock || st.is(Blocks.TORCH) || st.is(Blocks.WALL_TORCH)) lights.add(p.immutable());
            if (made != null && !made.contains(p.asLong())) continue;
            String f = family(st);
            if (f != null) fams.merge(f, 1, Integer::sum);
        }
        // A handful of a material is trim (a door's frame, a signpost): a material is counted from four blocks.
        for (Map.Entry<String, Integer> e : fams.entrySet()) if (e.getValue() >= 4) c.families.add(e.getKey() + "=" + e.getValue());
        c.mixed = Math.max(0, c.families.size() - 1);
        // The walk.
        List<BlockPos> w = walk(level, from, to, x0, x1, z0, z1);
        c.walk = w.size();
        c.walked = !w.isEmpty();
        int run = 0;
        for (int i = 0; i < w.size(); i++) {
            BlockPos p = w.get(i);
            if (foot != null && !foot.contains(BlockPos.asLong(p.getX(), 0, p.getZ()))) {
                if (wet(level, p)) c.walked = false;                      // a swim off the bridge: not walked dry, but no gap in it
                run = 0;
                continue;
            }
            if (wet(level, p)) { c.gaps++; c.walked = false; c.at("gap", p); continue; }
            boolean water = overWater(level, p);
            if (water) {
                c.overWater++;
                boolean lit = false;
                for (BlockPos l : lights) if (Math.abs(l.getX() - p.getX()) + Math.abs(l.getZ() - p.getZ()) <= 7 && Math.abs(l.getY() - p.getY()) <= 4) { lit = true; break; }
                if (!lit) { c.unlit++; c.at("dark", p); }
            }
            if (i == 0) continue;
            BlockPos prev = w.get(i - 1);
            int dy = p.getY() - prev.getY();
            Direction d = Direction.getNearest(p.getX() - prev.getX(), 0, p.getZ() - prev.getZ());
            if (dy != 0 && water && overWater(level, prev)) { c.uneven++; c.at("uneven", p); }
            if (Math.abs(dy) >= 2) { c.drops++; c.at("drop " + dy, p); }       // a jump of two or more on the way: no step there at all
            if (dy != 0) {
                run++;
                if (run == 7) { c.landings++; c.at("landing", p); }
                if (Math.abs(dy) == 1) {
                    BlockPos hiFloor = (dy > 0 ? p : prev).below();
                    Direction up = dy > 0 ? d : d.getOpposite();
                    BlockState f = level.getBlockState(hiFloor);
                    if (f.getBlock() instanceof StairBlock) {
                        if (f.getValue(StairBlock.HALF) != net.minecraft.world.level.block.state.properties.Half.BOTTOM || f.getValue(StairBlock.FACING) != up) { c.wrongStairs++; c.at("facing", hiFloor); }
                    } else {
                        boolean eased = f.getBlock() instanceof SlabBlock && f.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
                        BlockState lo = level.getBlockState((dy > 0 ? prev : p).below());
                        if (lo.getBlock() instanceof SlabBlock && lo.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) eased = true;
                        if (!eased) { c.fullSteps++; c.at("step " + f.getBlock().getDescriptionId().replace("block.minecraft.", ""), hiFloor); }
                    }
                }
            } else {
                run = 0;
            }
            // A drop beside the walk with no railing (where the walk goes straight on).
            if (dy == 0 && i + 1 < w.size()) {
                for (Direction side : new Direction[]{ d.getClockWise(), d.getCounterClockWise() }) {
                    BlockPos s = p.relative(side);
                    if (stand(level, s) || stand(level, s.below()) || stand(level, s.above())) continue;
                    if (!passable(level, s) && !wet(level, s)) continue;                 // a wall or a railing there
                    boolean drop = passable(level, s.below()) || wet(level, s.below());
                    if (!drop) continue;
                    if (railing(level.getBlockState(s)) || railing(level.getBlockState(s.above()))) continue;
                    c.rails++;
                    c.at("rail", s);
                }
            }
        }
        return c;
    }

    // ------------------------------------------------------------------ [bridgefix] a bridge as a player meets it

    /**
     * [bridgefix] A bridge audited as a player meets it on real ground: the walk from the road on one bank to the road on the
     * other inside the box ({@link #audit}); every cell of the deck standing ({@code deck}: its floor blocks); each end met by
     * the ground (walked out from the deck's last block on its middle line, {@code endA} going {@code outA}, till the bank is
     * reached: no step of two, no hole, no water, no full block to climb); and the deck walked onto from each bank's road.
     */
    public static Counts bridge(ServerLevel level, BlockPos roadA, BlockPos roadB, List<BlockPos> deck, BlockPos endA, Direction outA,
                                BlockPos endB, Direction outB, int x0, int x1, int y0, int y1, int z0, int z1) {
        return bridge(level, roadA, roadB, deck, endA, outA, endB, outB, x0, x1, y0, y1, z0, z1, null, null);
    }

    /** As above, the walk's faults counted on the bridge's own columns, its materials from its own blocks (see audit). */
    public static Counts bridge(ServerLevel level, BlockPos roadA, BlockPos roadB, List<BlockPos> deck, BlockPos endA, Direction outA,
                                BlockPos endB, Direction outB, int x0, int x1, int y0, int y1, int z0, int z1,
                                @javax.annotation.Nullable Set<Long> foot, @javax.annotation.Nullable Set<Long> made) {
        Counts c = audit(level, roadA, roadB, x0, x1, y0, y1, z0, z1, foot, made);
        for (BlockPos p : deck) {
            if (!Footways.floor(level, p) || wet(level, p)) { c.incomplete++; c.atEnd("hole", p); }
        }
        end(level, endA, outA, c);
        end(level, endB, outB, c);
        java.util.Set<Long> on = new HashSet<>();
        for (BlockPos p : deck) on.add(p.above().asLong());
        if (!reaches(level, roadA, on, x0, x1, y0, y1, z0, z1)) { c.unreachable++; c.atEnd("no way on", roadA); }
        if (!reaches(level, roadB, on, x0, x1, y0, y1, z0, z1)) { c.unreachable++; c.atEnd("no way on", roadB); }
        return c;
    }

    /** Most columns walked out from a deck's end looking for the bank. */
    static final int END_PROBE = 32;

    /**
     * [bridgefix] One end of a bridge walked out along its middle line from the deck's last block: each column the nearest
     * place to stand to the last (level first, then a block up, a block down, then further), till three level places off the
     * bridge in a row (the bank, or the road on it). A column with nowhere to stand within two up or three down (a wall of
     * earth, a hole, the water), a step of two or more, or no bank within reach: the end does not meet the ground. A block up
     * or down onto a full block: a step with no stair.
     */
    static void end(ServerLevel level, BlockPos last, Direction out, Counts c) {
        bankAt(level, last, out, c);
    }

    /** [bridgefix] Where walking out from a deck's end along its line first meets the bank (the feet's place), or null if it
     *  never does (counted in {@code c} as end() counts). */
    @javax.annotation.Nullable
    public static BlockPos bank(ServerLevel level, BlockPos last, Direction out) {
        return bankAt(level, last, out, new Counts());
    }

    @javax.annotation.Nullable
    private static BlockPos bankAt(ServerLevel level, BlockPos last, Direction out, Counts c) {
        BlockPos at = last.above();
        if (!stand(level, at)) {
            // The deck's own end has no room on it (a bank's earth over it): stood on what is there, if anything.
            BlockPos up = standUp(level, at);
            if (up == null) { c.endGaps++; c.atEnd("end shut", at); return null; }
            if (up.getY() - at.getY() >= 2) { c.endGaps++; c.atEnd("end shut " + (up.getY() - at.getY()), up); return null; }
            at = up;
        }
        int flat = 0;
        for (int k = 1; k <= END_PROBE; k++) {
            BlockPos col = at.relative(out);
            BlockPos next = null;
            for (int dy : new int[]{ 0, 1, -1, 2, -2, -3 }) {
                BlockPos q = col.above(dy);
                if (stand(level, q)) { next = q; break; }
            }
            if (next == null) {
                boolean water = wet(level, col) || wet(level, col.below()) || wet(level, col.below(2));
                c.endGaps++;
                c.atEnd(water ? "end in water" : "end gap", col);
                return null;
            }
            int dy = next.getY() - at.getY();
            if (Math.abs(dy) >= 2) { c.endGaps++; c.atEnd("end step " + dy, next); return null; }
            if (dy != 0) {
                BlockPos hi = (dy > 0 ? next : at).below(), lo = (dy > 0 ? at : next).below();
                if (!eased(level.getBlockState(hi)) && !lowSlab(level.getBlockState(lo))) { c.noStairs++; c.atEnd("end full step", hi); }
                flat = 0;
            } else {
                BlockState f = level.getBlockState(next.below());
                boolean bridge = f.getBlock() instanceof StairBlock || f.getBlock() instanceof SlabBlock || overWater(level, next);
                flat = bridge ? 0 : flat + 1;
                if (flat >= 3) return next;
            }
            // The world's own ground underfoot (the bank, or a road of earth or gravel on it): the end meets it.
            if (BridgeKit.earth(level.getBlockState(next.below())) && !overWater(level, next)) return next;
            at = next;
        }
        c.endGaps++;
        c.atEnd("no bank", at);
        return null;
    }

    /** The place to stand nearest above a shut place (up to three). */
    private static BlockPos standUp(ServerLevel level, BlockPos at) {
        for (int dy = 1; dy <= 3; dy++) if (stand(level, at.above(dy))) return at.above(dy);
        return null;
    }

    private static boolean eased(BlockState st) {
        return st.getBlock() instanceof StairBlock || st.getBlock() instanceof SlabBlock && st.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    private static boolean lowSlab(BlockState st) {
        return st.getBlock() instanceof SlabBlock && st.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    /**
     * [bridgefix] Can a walk on foot from this place (a block up at a time with room to jump, down three at most, never into
     * the water) get onto any of these places, inside the box?
     */
    static boolean reaches(ServerLevel level, BlockPos from, java.util.Set<Long> goal, int x0, int x1, int y0, int y1, int z0, int z1) {
        BlockPos start = Footways.standNear(level, from, 4, 6);
        if (start == null || wet(level, start)) return false;
        java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        q.add(start);
        seen.add(start.asLong());
        while (!q.isEmpty() && seen.size() < 80000) {
            BlockPos at = q.poll();
            if (goal.contains(at.asLong())) return true;
            boolean jump = passable(level, at.above(2));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = at.relative(d);
                if (n.getX() < x0 || n.getX() > x1 || n.getZ() < z0 || n.getZ() > z1 || n.getY() < y0 - 4 || n.getY() > y1 + 4) continue;
                if (jump && stand(level, n.above()) && seen.add(n.above().asLong())) q.add(n.above());
                if (!passable(level, n) || !passable(level, n.above())) continue;
                for (int dy = 0; dy <= Footways.DROP; dy++) {
                    BlockPos m = n.below(dy);
                    if (!passable(level, m) || wet(level, m)) break;
                    if (stand(level, m)) {
                        if (seen.add(m.asLong())) q.add(m);
                        break;
                    }
                }
            }
        }
        return false;
    }
}
