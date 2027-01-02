package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [grades85] A street that can be walked up.
 *
 * <p>The streets were worn and paved at whatever height the ground stood at. On a hill that was a strip of path painted up
 * a cliff: a street climbing eleven blocks in five steps, which no folk and no player could walk, with the houses at the
 * top of it reached by going round. Now a street is given a slope first:
 * <ul>
 * <li><b>The look.</b> The street's ground is read a few hundred columns a visit, and each place given the height it is to
 *     have: never more than a block above or below the place beside it, half way between the highest and the lowest it could
 *     be, so that what is cut off the brow banks up the foot. Level ground and a gentle slope come out as they are. A way in
 *     at a door, a bridge's deck and the square stay at the height they have, and the street comes to them.</li>
 * <li><b>The work.</b> A hand of the town's cuts the high places down and banks the low ones up, a block at a time and a
 *     layer at a time, earth and stone into the stores and earth out of them. A lamp in the way comes down into the stores,
 *     and goes up again where it belongs once the street is made.</li>
 * <li><b>The steps.</b> Where the street climbs a block it gets a stair, as the roads out of the town do (StepKit).</li>
 * <li><b>A cliff.</b> Where it would take a cut or a bank of more than {@link #MOST}, there is no street: nothing is laid,
 *     and a path laid there before goes back to grass.</li>
 * </ul>
 */
final class StreetGrades {

    private StreetGrades() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The deepest cut, and the highest bank. */
    static final int MOST = 4;
    /** Columns read a visit; ticks between one look over the streets and the next; blocks moved a visit. */
    private static final int READ = 900;
    static final long EVERY = 2400L, SOON = 200L;
    private static final int BLOCKS = 3;
    private static final short NONE = Short.MIN_VALUE;
    /** What the stores keep of a stone besides the steps cut from it: half of what the paving leaves them, or a square being
     *  cobbled had the steps' stone for days. */
    private static final int STEP_KEEP = CityStreets.KEEP / 2;
    /** [steps90] And while something is going up: the builders' stone first. */
    private static final int BUILDERS_KEEP = 3 * CityStreets.KEEP;
    /** How far below the top of a column its ground is looked for (a lamp post, a stair). */
    private static final int DOWN = 5;

    private static final byte OUT = 0, FREE = 1, KEPT = 2, BESIDE = 3, STEEP = 4;

    /** What is to be done at a place: 'c' cut down and 'b' banked up to its height, '/' a stair, '-' an old stair up, 'g' back to grass. */
    private record Job(char what, int dx, int dz) {}

    private static final class Survey {
        final BlockPos heart;
        final int reach, side;
        final List<int[]> cells;
        final short[] ground, height;
        final com.jrpetty.mcassistant.village.TownLayout plan;         // [layout409]
        final byte[] kind;
        /** [steps90] The places with a worn path on them. */
        final java.util.BitSet path = new java.util.BitSet();
        int read;
        long done = -1;
        boolean worked;
        /** The place its hand is waited for at, and since when. */
        @Nullable Job waiting;
        long since;
        final ArrayDeque<Job> jobs = new ArrayDeque<>();
        /** [street421] The hands beside the first, each at a patch of its own: the job each is waited for at, and since when. */
        final Job[] beside = new Job[MOST_BESIDE];
        final long[] besideSince = new long[MOST_BESIDE];

        Survey(Villages.Village v, int reach, List<int[]> cells) {
            this.heart = v.centre();
            this.plan = Layouts.of(v);
            this.reach = reach;
            this.cells = cells;
            side = 2 * reach + 1;
            ground = new short[side * side];
            height = new short[side * side];
            kind = new byte[side * side];
            Arrays.fill(ground, NONE);
            Arrays.fill(height, NONE);
        }

        int at(int dx, int dz) {
            return Math.abs(dx) > reach || Math.abs(dz) > reach ? -1 : (dx + reach) * side + dz + reach;
        }
    }

    private static final Map<UUID, Survey> MADE = new ConcurrentHashMap<>(), MAKING = new ConcurrentHashMap<>();
    private static final Map<UUID, int[]> MOVED = new ConcurrentHashMap<>();      // cut, banked, stairs

    static void resetForTests() {
        MADE.clear();
        MAKING.clear();
        MOVED.clear();
        STEPS.clear();
    }

    /** Is this street place still to be cut, banked or left alone (a cliff): nothing laid on it, no lamp set up? */
    static boolean waits(UUID town, int dx, int dz, int ground) {
        Survey s = MADE.get(town);
        if (s == null) return false;
        int i = s.at(dx, dz);
        if (i < 0 || s.kind[i] == OUT || s.kind[i] == KEPT || s.height[i] == NONE) return false;
        if (s.kind[i] == STEEP) return true;
        return s.kind[i] == FREE && ground != s.height[i] && Math.abs(ground - s.height[i]) <= MOST;
    }

    /** The books and the tests: what there is to do, and what has been done. */
    static String state(UUID town) {
        Survey s = MADE.get(town);
        int[] m = MOVED.getOrDefault(town, new int[3]);
        if (s == null) return "not looked over yet";
        int off = 0, cliff = 0;
        for (int i = 0; i < s.kind.length; i++) {
            if (s.kind[i] == STEEP) cliff++;
            else if (s.kind[i] == FREE) off += Math.abs(s.height[i] - s.ground[i]);
        }
        return off + " blocks to move, " + cliff + " places too steep, " + s.jobs.size() + " jobs; " + m[0] + " cut, " + m[1] + " banked, " + m[2] + " stairs" + waitingOn(town, s);
    }

    /** What its next job is, and how far off its hand is. */
    private static String waitingOn(UUID town, Survey s) {
        Job j = s.jobs.peek();
        if (j == null) return "";
        int i = s.at(j.dx(), j.dz());
        BlockPos at = new BlockPos(s.heart.getX() + j.dx(), s.ground[i] + 1, s.heart.getZ() + j.dz());
        VillageFolkEntity f = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() == null ? null
            : TownJobs.handAt(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld(), town, "paving");
        return "; next '" + j.what() + "' at " + at.toShortString() + ", " + (f == null ? "no hand" : f.displayNameCap() + " " + Math.round(Math.sqrt(f.blockPosition().distSqr(at))) + " off");
    }

    /**
     * One visit (TownWork.streets, the stores and the sites read for the round): a little of the look, a little of the work.
     * True while the streets' hand is at the slopes, or on its way: its paving waits.
     */
    static boolean tick(ServerLevel level, Villages.Village v, List<int[]> cells, int reach, long now) {
        lookOver(level, v, cells, reach, now);
        return work(level, v, now);
    }

    /** A little of the work, if there is any. True while its hand is at it, or on its way. */
    static boolean work(ServerLevel level, Villages.Village v, long now) {
        Survey made = MADE.get(v.id());
        return made != null && work(level, v, made, now);
    }

    /** A little of the look. */
    static void lookOver(ServerLevel level, Villages.Village v, List<int[]> cells, int reach, long now) {
        UUID id = v.id();
        Survey made = MADE.get(id), next = MAKING.get(id);
        if (next == null) {
            long since = made == null ? Long.MAX_VALUE : now - made.done;
            if (made == null || !made.heart.equals(v.centre()) || since < 0 || since > EVERY || made.worked && made.jobs.isEmpty() && since > SOON) {
                MAKING.put(id, next = new Survey(v, reach, cells));
            }
        }
        if (next != null) {
            CityPlan.Net net = CityPlan.dryNet(level, v);
            for (int k = 0; k < READ && next.read < next.cells.size(); k++, next.read++) look(level, v, next, next.cells.get(next.read), net, now);
            if (next.read >= next.cells.size()) {
                MAKING.remove(id);
                plan(next, id, made == null ? null : made.jobs.peek());
                next.done = now;
                MADE.put(id, next);
            }
        }
    }

    /** [face90] Is this street place still to be cut or banked to its slope? */
    static boolean toMove(UUID town, int dx, int dz) {
        Survey s = MADE.get(town);
        int i = s == null ? -1 : s.at(dx, dz);
        return i >= 0 && s.kind[i] == FREE && s.height[i] != NONE && s.height[i] != s.ground[i];
    }

    /** Tests: the whole look at once, and so many visits of work. */
    static void nowForTests(ServerLevel level, Villages.Village v, List<int[]> cells, int reach, int visits) {
        Survey s = new Survey(v, reach, cells);
        CityPlan.forget(v.id());
        CityPlan.Net net = CityPlan.dryNet(level, v);
        CityStreets.beginRound();
        for (int[] c : cells) look(level, v, s, c, net, level.getGameTime());
        plan(s, v.id(), null);
        s.done = level.getGameTime();
        MADE.put(v.id(), s);
        for (int k = 0; k < visits && !s.jobs.isEmpty(); k++) work(level, v, s, level.getGameTime());
    }

    // ------------------------------------------------------------------ the steps it has set

    /** The stairs set in each town's streets, kept with the world: no bridge's ramp and no doorstep is taken for one of them. */
    private static final Map<UUID, java.util.Set<Long>> STEPS = new ConcurrentHashMap<>();

    private static java.util.Set<Long> steps(UUID town) {
        return STEPS.computeIfAbsent(town, k -> {
            java.util.Set<Long> set = new java.util.HashSet<>();
            for (long l : Accounts.town(k).getLongArray("streetSteps")) set.add(l);
            return set;
        });
    }

    private static void note(UUID town, BlockPos at, boolean set) {
        java.util.Set<Long> all = steps(town);
        if (!(set ? all.add(at.asLong()) : all.remove(at.asLong()))) return;
        Accounts.town(town).putLongArray("streetSteps", new ArrayList<>(all));
        Accounts.dirty();
    }

    // ------------------------------------------------------------------ the look

    /** The ground of a street column: under a lamp post, a stair or a tuft of grass; NONE if it is none (a wall, a tree, water). */
    private static int groundAt(ServerLevel level, UUID town, int x, int z) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top, z);
        for (int k = 0; k <= DOWN; k++, p.move(Direction.DOWN)) {
            BlockState st = level.getBlockState(p);
            if (!st.getFluidState().isEmpty()) return NONE;
            if (Terraform.outOfPlace(level, p, st)) return NONE;                     // [own86] a village's own well, a snow house's wall
            if (CityStreets.grade(st) >= 0 || Terraform.natural(st) && st.isSolid() && !st.is(BlockTags.LOGS)) return p.getY();
            if (!(st.isAir() || st.canBeReplaced() || lamp(st)
                || st.getBlock() instanceof StairBlock && steps(town).contains(p.asLong()))) return NONE;
            if (!st.isAir() && PlayerBlocks.placed(level, p)) return NONE;
        }
        return NONE;
    }

    private static boolean lamp(BlockState st) {
        return st.getBlock() instanceof FenceBlock || st.getBlock() instanceof TorchBlock || st.getBlock() instanceof LanternBlock
            || st.is(Blocks.GLOWSTONE);
    }

    private static void look(ServerLevel level, Villages.Village v, Survey s, int[] c, CityPlan.Net net, long now) {
        int dx = c[0], dz = c[1], i = s.at(dx, dz);
        int x = s.heart.getX() + dx, z = s.heart.getZ() + dz;
        if (i < 0 || !Arrived.here(level, x >> 4, z >> 4)) return;
        boolean square = TownPlan.isSquare(dx, dz);
        if (square && Math.max(Math.abs(dx), Math.abs(dz)) < TownPlan.PLAZA - 2) return;   // its middle is nothing to the streets
        if (Villages.onFarmland(v.id(), dx, dz, 0, 0) || MineGround.reserved(v.id(), x, z) || LandPlots.at(v.id(), x, z) != null) return;
        if (!square && !TownWork.laidFor(v, dx, dz, now)) return;                    // no street there yet
        if (TownPlain.waits(v.id(), x, z, x, z, false)) return;                      // the town's plain is still being made there
        int y = groundAt(level, v.id(), x, z);
        if (y == NONE) {
            // A bridge's deck or its ramp: the street comes to it.
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            if (!BridgeKit.made(level.getBlockState(new BlockPos(x, top, z)))) return;
            s.ground[i] = (short) top;
            s.kind[i] = KEPT;
            return;
        }
        if (Math.abs(y + 1 - s.heart.getY()) > 10 && !net.has(dx, dz)) {             // up a mountain, down a hole: not the town's
            s.ground[i] = (short) y;                                                 // (but the street's end: no slope up to the foot of it)
            return;
        }
        BlockPos top = new BlockPos(x, y, z);
        if (PlayerBlocks.placed(level, top) || TownMine.inMine(v.id(), top)) return;
        TownBlocks.Zone zone = TownBlocks.zone(level, v, top.above());
        byte kind = switch (zone) {
            case OPEN, ROAD -> FREE;
            case APPROACH, SQUARE -> KEPT;
            default -> OUT;
        };
        if (kind == OUT) return;
        if (square || TownPlain.targetAt(v.id(), x, z) != Integer.MIN_VALUE) kind = KEPT;   // (the plain has its own level, made by its own crew)
        if (kind == FREE) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                TownBlocks.Zone by = TownBlocks.zone(level, v, top.above().relative(d));
                if (by == TownBlocks.Zone.APPROACH || by == TownBlocks.Zone.DOORWAY) { kind = KEPT; break; }
                if (by == TownBlocks.Zone.BUILDING || by == TownBlocks.Zone.STAIRS) kind = BESIDE;
            }
        }
        s.ground[i] = (short) y;
        s.kind[i] = kind;
        s.path.set(i, level.getBlockState(top).is(Blocks.DIRT_PATH));
    }

    // ------------------------------------------------------------------ the heights

    /** Each place's height: the slope, then the jobs that make it so. */
    private static void plan(Survey s, UUID town, @Nullable Job from) {
        short[] first = slope(s, s.ground);
        // Where the street has to be cut or banked it is made level across, not each of its lanes for itself.
        short[] even = s.ground.clone();
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(town);              // [layout409] a bent street, across its own bend
        for (int[] c : s.cells) {
            int i = s.at(c[0], c[1]);
            if (s.kind[i] != FREE && s.kind[i] != BESIDE) continue;
            int[] across = plan.across(c[0], c[1]);
            if (across == null) continue;                                            // a crossing
            boolean onX = across[0] != 0;
            int[] hs = new int[12];
            int n = 0;
            boolean moved = false;
            for (int way = -1; way <= 1; way += 2) {
                for (int k = way < 0 ? 0 : 1; k < 6; k++) {
                    int dx = onX ? c[0] + way * k : c[0], dz = onX ? c[1] : c[1] + way * k;
                    if (!plan.isStreet(dx, dz)) break;
                    int j = s.at(dx, dz);
                    if (j < 0 || s.kind[j] == OUT) continue;
                    hs[n++] = s.ground[j];
                    moved |= first[j] != s.ground[j];
                }
            }
            if (!moved || n == 0) continue;
            Arrays.sort(hs, 0, n);
            even[i] = (short) hs[(n - 1) / 2];
        }
        short[] made = slope(s, even);
        System.arraycopy(made, 0, s.height, 0, made.length);
        cliffs(s);
        // The jobs, a patch of street at a time, the nearest the heart first.
        Map<Long, List<Job>> patches = new HashMap<>();
        for (int[] c : s.cells) {
            int i = s.at(c[0], c[1]);
            if (s.kind[i] != FREE && s.kind[i] != BESIDE && s.kind[i] != STEEP) continue;
            int off = Math.abs(s.height[i] - s.ground[i]);
            if (s.kind[i] == BESIDE && off > 0) continue;                            // against a wall: its footing is left as it is
            char what = s.kind[i] == STEEP ? 'g' : s.ground[i] > s.height[i] ? 'c' : off > 0 ? 'b' : '/';
            if (what == '/' && climb(s, c[0], c[1]) == null) what = '-';
            // [steps90] Only what there is to do: a place with no old step to take up, or no path to turn over, is no job. (Every place of
            // every street was one: Foxford's list was six thousand long, and never came to its end before the next look made it again.)
            if (what == 'g' && !s.path.get(i)) continue;
            if (what == '-' && !steps(town).contains(BlockPos.asLong(s.heart.getX() + c[0], s.ground[i] + 1, s.heart.getZ() + c[1]))) continue;
            patches.computeIfAbsent(((long) Math.floorDiv(c[0], 10) << 32) ^ (Math.floorDiv(c[1], 10) & 0xffffffffL), k -> new ArrayList<>())
                .add(new Job(what, c[0], c[1]));
        }
        List<List<Job>> order = new ArrayList<>(patches.values());
        order.sort(java.util.Comparator.comparingInt(l -> Math.max(Math.abs(l.get(0).dx()), Math.abs(l.get(0).dz()))));
        // [steps90] Each patch whole before the next: its earth (what is cut banks the rest up), then its steps. (The steps of the whole town
        // came after the earth of the whole town, and a growing town on a hill always has some more to move: Foxford set nine steps in
        // sixty days, Kingsmouth none.)
        for (List<Job> l : inTurn(order, from)) for (char kind : new char[]{ 'c', 'b', '-', '/', 'g' }) for (Job j : l) if (j.what() == kind) s.jobs.add(j);
    }

    /** The patches in walking order: each the nearest to the one before it, from the one its hand was at (or the heart). (In rings
     *  round the heart, the hand went from one end of the town to the other and back, a morning's walk to a morning's digging.) */
    private static List<List<Job>> inTurn(List<List<Job>> patches, @Nullable Job from) {
        List<List<Job>> left = new ArrayList<>(patches), out = new ArrayList<>();
        int x = from == null ? 0 : from.dx(), z = from == null ? 0 : from.dz();
        while (!left.isEmpty()) {
            int best = 0;
            long least = Long.MAX_VALUE;
            for (int k = 0; k < left.size(); k++) {
                Job j = left.get(k).get(0);
                long d = (long) (j.dx() - x) * (j.dx() - x) + (long) (j.dz() - z) * (j.dz() - z);
                if (d < least) { least = d; best = k; }
            }
            List<Job> l = left.remove(best);
            x = l.get(0).dx();
            z = l.get(0).dz();
            out.add(l);
        }
        return out;
    }

    /**
     * A bank that cannot be made a slope of within {@link #MOST} is left whole, not nibbled at: every place of it keeps its
     * ground, and those on a step of two or more have no street. (Cut where it could be, the next look would find the rest of
     * it a little nearer, and the cliff would be dug away a bite a day.)
     */
    private static void cliffs(Survey s) {
        boolean[] seen = new boolean[s.kind.length];
        for (int from = 0; from < s.kind.length; from++) {
            if (seen[from] || !banked(s, from)) continue;
            List<Integer> bank = new ArrayList<>();
            boolean steep = false;
            seen[from] = true;
            bank.add(from);
            for (int q = 0; q < bank.size(); q++) {
                int i = bank.get(q);
                steep |= Math.abs(s.height[i] - s.ground[i]) > MOST;
                for (int d = 0; d < 4; d++) {
                    int n = beside(s, i, d);
                    if (n >= 0 && s.kind[n] == OUT && s.ground[n] != NONE && Math.abs(s.ground[n] - s.ground[i]) > 1) steep = true;
                    if (n < 0 || seen[n] || !banked(s, n)) continue;
                    seen[n] = true;
                    bank.add(n);
                }
            }
            if (!steep) continue;
            for (int i : bank) {
                s.height[i] = s.ground[i];
                if (s.kind[i] == KEPT) continue;
                for (int d = 0; d < 4; d++) {
                    int n = beside(s, i, d);
                    if (n >= 0 && s.ground[n] != NONE && Math.abs(s.ground[n] - s.ground[i]) > 1) { s.kind[i] = STEEP; break; }
                }
            }
        }
    }

    /** Is this place part of a bank: to be cut or banked, or on a step of two or more (half way up the slope it may come out
     *  at the height it has)? */
    private static boolean banked(Survey s, int i) {
        if (s.kind[i] == OUT) return false;
        if (s.height[i] != s.ground[i]) return true;
        for (int d = 0; d < 4; d++) {
            int n = beside(s, i, d);
            if (n >= 0 && s.ground[n] != NONE && Math.abs(s.ground[n] - s.ground[i]) > 1) return true;
        }
        return false;
    }

    private static int beside(Survey s, int i, int d) {
        int a = i / s.side + (d == 0 ? 1 : d == 1 ? -1 : 0), b = i % s.side + (d == 2 ? 1 : d == 3 ? -1 : 0);
        return a < 0 || b < 0 || a >= s.side || b >= s.side ? -1 : a * s.side + b;
    }

    /** The heights nearest these with no step of more than one: half way between the least and the most there could be. */
    private static short[] slope(Survey s, short[] from) {
        short[] up = spread(s, from, false, 1), low = spread(s, from, false, -1);
        short[] keptUp = spread(s, from, true, 1), keptLow = spread(s, from, true, -1);
        short[] out = new short[from.length];
        for (int i = 0; i < from.length; i++) {
            if (s.kind[i] == OUT) { out[i] = NONE; continue; }
            int h = Math.floorDiv(up[i] + low[i], 2);
            if (keptLow[i] != NONE) h = Math.min(h, keptLow[i]);
            if (keptUp[i] != NONE) h = Math.max(h, keptUp[i]);
            out[i] = (short) h;
        }
        return out;
    }

    /** {@code way} 1: the least height at each place that every place's own allows, a block down a step; -1 the most, a block up. */
    private static short[] spread(Survey s, short[] from, boolean keptOnly, int way) {
        short[] best = new short[from.length];
        Arrays.fill(best, NONE);
        List<Integer> start = new ArrayList<>();
        for (int i = 0; i < from.length; i++) {
            if (s.kind[i] == OUT || keptOnly && s.kind[i] != KEPT) continue;
            best[i] = from[i];
            start.add(i);
        }
        start.sort((a, b) -> way * Integer.compare(from[b], from[a]));                // the highest first (the lowest, for the most)
        it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue q = new it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue(Math.max(16, start.size()));
        for (int i : start) q.enqueue(i);
        while (!q.isEmpty()) {
            int i = q.dequeueInt(), h = best[i] - way;
            for (int d = 0; d < 4; d++) {
                int n = beside(s, i, d);
                if (n < 0 || s.kind[n] == OUT || best[n] != NONE && (way > 0 ? best[n] >= h : best[n] <= h)) continue;
                best[n] = (short) h;
                q.enqueue(n);
            }
        }
        return best;
    }

    /** The way this place's street climbs a block from it, along the street if it does; null if it is level or goes down. */
    @Nullable
    private static Direction climb(Survey s, int dx, int dz) {
        int i = s.at(dx, dz);
        int[] across = s.plan.across(dx, dz);
        boolean onX = across == null ? TownPlan.onLine(Math.abs(dx)) : across[0] != 0;
        Direction[] ways = onX ? new Direction[]{ Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST }
            : new Direction[]{ Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH };
        for (Direction d : ways) {
            int j = s.at(dx + d.getStepX(), dz + d.getStepZ());
            if (j >= 0 && s.kind[j] != OUT && s.ground[j] == s.ground[i] + 1 && s.height[j] == s.ground[j]) return d;
        }
        return null;
    }

    // ------------------------------------------------------------------ the work

    /** So many blocks of it done, if its hand is there. True while the hand is wanted for it. */
    private static boolean work(ServerLevel level, Villages.Village v, Survey s, long now) {
        int beside = 0, more = TownJobs.instantNow() && besideForTests < 0 ? 0 : handsBeside(v);
        for (int k = 0; k < more; k++) beside += workBeside(level, v, s, k, now);
        return first(level, v, s, now) || beside > 0;
    }

    /** [street421] The most hands beside the first at the streets' slopes. */
    private static final int MOST_BESIDE = 3;

    /**
     * [street421] While houses find no lot because nobody can walk up the street to it, a hand more for each fifteen grown folk, three at most,
     * each at its own patch. (One hand, a block at a time, had a hundred and eighty-seven places to see to on a hillside with sixty
     * folk in tents, and forty lots waited on it.)
     */
    private static int handsBeside(Villages.Village v) {
        if (besideForTests >= 0) return Math.min(MOST_BESIDE, besideForTests);
        if (!SiteWhy.homesWaitOnStreets(v.id()) || Market.hungry(v.id())) return 0;
        int adults = 0;
        for (AssistantEntity a : Villages.folkOf(v.id())) if (!a.isBaby()) adults++;
        return Math.min(MOST_BESIDE, adults / 15);
    }

    /** [street421] Tests: so many hands beside the first, whatever the houses wait on (-1: as the town has it). */
    static volatile int besideForTests = -1;
    /** Blocks moved and steps set by the hands beside the first (the tests). */
    static volatile int movedBeside;

    /** The works a hand is called to just now: the first hand's, or one beside it. */
    private static String crew = "paving";

    /** [street421] One of the hands beside the first: the nearest patch in the queue nobody else is at, a block of it. The blocks it moved. */
    private static int workBeside(ServerLevel level, Villages.Village v, Survey s, int k, long now) {
        Job j = null;
        if (s.beside[k] != null && s.jobs.contains(s.beside[k]) && free(s, k, s.beside[k])) j = s.beside[k];
        if (j == null) for (Job o : s.jobs) if (free(s, k, o)) { j = o; break; }
        if (j == null) { s.beside[k] = null; return 0; }
        int r;
        crew = "paving/" + (k + 2);
        try { r = one(level, v, s, j); } finally { crew = "paving"; }
        if (r == HAND) {
            if (!j.equals(s.beside[k])) {
                if (s.beside[k] == null || !together(s.beside[k], j)) s.besideSince[k] = now;
                s.beside[k] = j;
            }
            if (now - s.besideSince[k] >= CityStreets.PATIENCE) {                     // nobody gets to it: to the back, and another patch
                s.beside[k] = null;
                s.jobs.remove(j);
                s.jobs.addLast(j);
            }
            return 0;
        }
        s.besideSince[k] = now;
        List<Job> all = new ArrayList<>(s.jobs);
        int at = all.indexOf(j);
        all.remove(at);
        Job next = null;
        int end = at;
        while (end < all.size() && together(all.get(end), j)) { if (next == null) next = all.get(end); end++; }
        if (r == MORE) { all.add(end, j); if (next == null) next = j; }               // a layer at a time over the patch
        s.jobs.clear();
        s.jobs.addAll(all);
        s.beside[k] = next;
        if (r > 0) { s.worked = true; movedBeside++; return 1; }
        return 0;
    }

    /** Is nobody else at this job's patch (the first hand, or another beside it)? */
    private static boolean free(Survey s, int k, Job j) {
        Job first = s.jobs.peek();
        if (first != null && near(first, j)) return false;
        for (int o = 0; o < MOST_BESIDE; o++) if (o != k && s.beside[o] != null && near(s.beside[o], j)) return false;
        return true;
    }

    private static boolean near(Job a, Job b) {
        return Math.floorDiv(a.dx(), 10) == Math.floorDiv(b.dx(), 10) && Math.floorDiv(a.dz(), 10) == Math.floorDiv(b.dz(), 10);
    }

    /** A job seen to, if its hand is there. */
    private static int one(ServerLevel level, Villages.Village v, Survey s, Job j) {
        return switch (j.what()) {
            case 'c', 'b' -> move(level, v, s, j);
            case 'g' -> grass(level, v, s, j);
            case '-' -> lift(level, v, s, j);
            default -> stair(level, v, s, j);
        };
    }

    private static boolean first(ServerLevel level, Villages.Village v, Survey s, long now) {
        int moved = 0;
        for (int looked = 0; looked < 60 && moved < BLOCKS && !s.jobs.isEmpty(); looked++) {
            Job j = s.jobs.peek();
            int r = one(level, v, s, j);
            if (r == HAND) {
                if (j != s.waiting) { s.waiting = j; s.since = now; }
                if (now - s.since < CityStreets.PATIENCE) return true;
                // Nobody gets to it: to the back, and the next patch.
                s.waiting = null;
                s.jobs.addLast(s.jobs.poll());
                return true;
            }
            s.waiting = null;
            s.jobs.poll();
            if (r == EARTH) continue;                                                // none in the stores: at the next look
            if (r > 0) { moved++; s.worked = true; }
            if (r == MORE) {
                // A layer at a time over the patch: to the back of its patch's own.
                List<Job> patch = new ArrayList<>();
                while (!s.jobs.isEmpty() && together(s.jobs.peek(), j)) patch.add(s.jobs.poll());
                s.jobs.addFirst(j);
                for (int k = patch.size() - 1; k >= 0; k--) s.jobs.addFirst(patch.get(k));
            }
        }
        if (s.jobs.isEmpty() && s.worked && moved > 0) LOG.info("[MCA-GRADES] {}: {}", Villages.name(v.id()), state(v.id()));
        return moved > 0;
    }

    private static boolean together(Job a, Job b) {
        return a.what() == b.what() && Math.floorDiv(a.dx(), 10) == Math.floorDiv(b.dx(), 10) && Math.floorDiv(a.dz(), 10) == Math.floorDiv(b.dz(), 10);
    }

    /** What came of a job: its hand on its way, no earth for it, nothing to be done, done, a layer done and more to do. */
    private static final int HAND = -1, EARTH = -2, NOTHING = 0, DONE = 1, MORE = 2;

    /** The streets' own hand (its paving's), there or sent for. False where nobody gets to it. */
    private static int hand(ServerLevel level, Villages.Village v, BlockPos at, String what) {
        if (TownJobs.outOfTheWay(v.id(), crew, at, level.getGameTime())) return NOTHING;
        return TownJobs.atWork(level, v, crew, at, what) ? DONE : HAND;
    }

    /** Cut or bank a place by a block. */
    private static int move(ServerLevel level, Villages.Village v, Survey s, Job j) {
        int i = s.at(j.dx(), j.dz()), x = s.heart.getX() + j.dx(), z = s.heart.getZ() + j.dz(), want = s.height[i];
        if (!Arrived.here(level, x >> 4, z >> 4)) return 0;
        int y = groundAt(level, v.id(), x, z);
        if (y == NONE || y == want || Math.abs(y - want) > MOST) return 0;           // the ground is not what it was: the next look
        BlockPos top = new BlockPos(x, y, z);
        boolean cut = y > want;
        BlockState st = level.getBlockState(top);
        if (st.hasBlockEntity() || PlayerBlocks.placed(level, top) || CityStreets.bySite(v, top)) return 0;
        if (!TownBlocks.allows(level, v, top, TownBlocks.Why.ROAD) || !TownBlocks.allows(level, v, top.above(), TownBlocks.Why.ROAD)) return 0;
        if (cut) {
            // Never into a cave, a cellar or a pond.
            BlockState under = level.getBlockState(top.below());
            if (!(Terraform.natural(under) && under.isSolid()) || !TownBlocks.allows(level, v, top.below(), TownBlocks.Why.ROAD)) return 0;
            for (Direction d : Direction.Plane.HORIZONTAL) if (!level.getFluidState(top.relative(d)).isEmpty()) return 0;
        } else {
            if (Market.stock(level, v.id(), it -> it.is(Items.DIRT)) < 2) {
                InputWants.want(v.id(), Items.DIRT, Land.LOAD);                                  // [earth477]
                return EARTH;
            }
            if (!level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, new AABB(top.above()).inflate(0.2)).isEmpty()) return EARTH;   // a player stood there: at the next look
        }
        int here = hand(level, v, top.above(), cut ? "cutting the street down to a slope" : "banking the street up to a slope");
        if (here != DONE) return here;
        if (!clear(level, v, top)) return 0;
        int[] m = MOVED.computeIfAbsent(v.id(), k -> new int[3]);
        if (cut) {
            for (ItemStack d : Block.getDrops(st, level, top, null)) Crafts.store(level, v, d);
            level.setBlock(top, Blocks.AIR.defaultBlockState(), 3);
            m[0]++;
            if (y - 1 == want) soil(level, v, top.below());
            s.ground[i] = (short) (y - 1);
        } else {
            int g = CityStreets.grade(st);
            if (g >= 2) {                                                            // its paving up first, and earth in its place
                if (!Crafts.take(level, v, it -> it.is(Items.DIRT), 1)) return EARTH;
                for (ItemStack d : Block.getDrops(st, level, top, null)) Crafts.store(level, v, d);
            }
            if (!Crafts.take(level, v, it -> it.is(Items.DIRT), 1)) return EARTH;
            // Whoever stands there up a hop first and the earth laid under them, as a player does it. (Its own hand sent to the
            // place stood on it, the place waited for it to be gone, and the street waited on the two of them all morning.)
            for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(top.above()))) {
                if (e.getY() < y + 2) e.teleportTo(e.getX(), y + 2, e.getZ());
            }
            if (CityStreets.grade(st) >= 0) level.setBlock(top, Blocks.DIRT.defaultBlockState(), 3);
            level.setBlock(top.above(), Blocks.DIRT.defaultBlockState(), 3);
            TownBlocks.traced(v, top.above(), TownBlocks.Why.ROAD);
            m[1]++;
            s.ground[i] = (short) (y + 1);
        }
        return s.ground[i] == want ? DONE : MORE;
    }

    /** Bare rock at the bottom of a cut: a turf of the stores' earth laid in its place, for the street to be laid on. */
    private static void soil(ServerLevel level, Villages.Village v, BlockPos at) {
        BlockState st = level.getBlockState(at);
        if (CityStreets.grade(st) >= 0 || st.hasBlockEntity() || !Terraform.natural(st)) return;
        if (!Crafts.take(level, v, it -> it.is(Items.DIRT), 1)) return;
        for (ItemStack d : Block.getDrops(st, level, at, null)) Crafts.store(level, v, d);
        level.setBlock(at, Blocks.DIRT.defaultBlockState(), 3);
    }

    /** What stands on the place taken off it: grass and flowers, the town's lamp and its stair, into the stores. */
    private static boolean clear(ServerLevel level, Villages.Village v, BlockPos top) {
        int n = 0;
        while (n < DOWN && !level.getBlockState(top.above(n + 1)).isAir()) n++;
        for (int k = n; k >= 1; k--) {                                               // from the top: a lantern hangs on its post
            BlockPos p = top.above(k);
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            if (!(st.canBeReplaced() || st.is(BlockTags.FLOWERS) || st.is(BlockTags.SAPLINGS) || lamp(st)
                || st.getBlock() instanceof StairBlock && steps(v.id()).contains(p.asLong()))
                || !st.getFluidState().isEmpty() || PlayerBlocks.placed(level, p)) return false;
            if (lamp(st) || st.getBlock() instanceof StairBlock) {
                for (ItemStack d : Block.getDrops(st, level, p, null)) Crafts.store(level, v, d);
            }
            if (st.getBlock() instanceof StairBlock) note(v.id(), p, false);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        return true;
    }

    /** A path painted up a cliff goes back to bare earth (and the grass beside it grows over it). */
    private static int grass(ServerLevel level, Villages.Village v, Survey s, Job j) {
        int x = s.heart.getX() + j.dx(), z = s.heart.getZ() + j.dz();
        if (!Arrived.here(level, x >> 4, z >> 4)) return 0;
        BlockPos top = new BlockPos(x, s.ground[s.at(j.dx(), j.dz())], z);
        if (!level.getBlockState(top).is(Blocks.DIRT_PATH) || PlayerBlocks.placed(level, top)) return 0;
        level.setBlock(top, Blocks.DIRT.defaultBlockState(), 3);
        return 0;
    }

    /** An old stair where the street does not climb any more. */
    private static int lift(ServerLevel level, Villages.Village v, Survey s, Job j) {
        int x = s.heart.getX() + j.dx(), z = s.heart.getZ() + j.dz();
        if (!Arrived.here(level, x >> 4, z >> 4)) return 0;
        BlockPos at = new BlockPos(x, s.ground[s.at(j.dx(), j.dz())] + 1, z);
        BlockState st = level.getBlockState(at);
        if (!(st.getBlock() instanceof StairBlock) || !steps(v.id()).contains(at.asLong()) || PlayerBlocks.placed(level, at) || !TownBlocks.allows(level, v, at, TownBlocks.Why.ROAD)) return 0;
        int here = hand(level, v, at, "taking up an old step");
        if (here != DONE) return here;
        for (ItemStack d : Block.getDrops(st, level, at, null)) Crafts.store(level, v, d);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        note(v.id(), at, false);
        return 1;
    }

    /** A stair where the street climbs a block. */
    private static int stair(ServerLevel level, Villages.Village v, Survey s, Job j) {
        Direction up = climb(s, j.dx(), j.dz());
        int i = s.at(j.dx(), j.dz()), x = s.heart.getX() + j.dx(), z = s.heart.getZ() + j.dz();
        if (up == null || !Arrived.here(level, x >> 4, z >> 4)) return 0;
        if (Villages.ageOf(v.id()).ordinal() < Villages.Age.STONE.ordinal()) return 0;
        BlockPos top = new BlockPos(x, s.ground[i], z), at = top.above();
        BlockState surface = level.getBlockState(top), there = level.getBlockState(at), next = level.getBlockState(at.relative(up));
        if (CityStreets.grade(surface) < 1 || CityStreets.grade(next) < 1) return 0;     // not laid yet
        Block stair = StepKit.stairFor(CityStreets.grade(next) >= 3 ? next : surface);
        // [steps90] A cobbled step may be cut from the stores' plain stone instead, where they have plenty (Foxford: thirteen hundred of it
        // lying by, two hundred cobbles, and a house going up): and one set of either is left as it is.
        boolean plain = stair == Blocks.COBBLESTONE_STAIRS;
        if (there.getBlock() instanceof StairBlock && there.getValue(StairBlock.FACING) == up
            && (there.getBlock() == stair || plain && there.is(Blocks.STONE_STAIRS))) return 0;
        if (plain && TownBudget.stoneToSpare(level, v.id())) stair = Blocks.STONE_STAIRS;
        if (!(there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty() || there.getBlock() instanceof StairBlock && steps(v.id()).contains(at.asLong()))) return 0;
        if (PlayerBlocks.placed(level, at) || CityStreets.bySite(v, top)) return 0;
        if (!Footways.passable(level, at.above()) || !Footways.passable(level, at.above(2))) return 0;
        if (!TownBlocks.allows(level, v, at, TownBlocks.Why.ROAD)) return 0;
        net.minecraft.world.item.Item it = stair.asItem(), from = StepKit.cutFrom(stair);
        // And only what the town may have today (a town in debt has so much a day for its works): its hand was sent to place after place, a
        // whole morning, and had nothing to set at any of them.
        if (stair != Blocks.STONE_STAIRS && !(Market.stock(level, v.id(), q -> q.is(it)) > 0 && TownBudget.mayTake(level, v.id(), new ItemStack(it), 1) >= 1
            || Market.stock(level, v.id(), q -> q.is(from)) > (CityStreets.sites(v) ? BUILDERS_KEEP : STEP_KEEP)
                && TownBudget.mayTake(level, v.id(), new ItemStack(from), 1) >= 1)) return 0;
        int here = hand(level, v, at, "setting steps in the street");
        if (here != DONE) return here;
        if (!(stair == Blocks.STONE_STAIRS ? TownBudget.takeSpareStone(level, v) : StepKit.pay(level, v, stair))) return 0;
        if (there.getBlock() instanceof StairBlock) for (ItemStack d : Block.getDrops(there, level, at, null)) Crafts.store(level, v, d);
        level.setBlock(at, BridgeKit.stair(stair, up, false), 3);
        TownBlocks.traced(v, at, TownBlocks.Why.ROAD);
        note(v.id(), at, true);
        MOVED.computeIfAbsent(v.id(), k -> new int[3])[2]++;
        return 1;
    }
}
