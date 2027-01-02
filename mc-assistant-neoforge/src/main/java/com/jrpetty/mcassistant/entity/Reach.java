package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The ground a village can walk to from its heart: every column out to {@link #R} blocks that
 * can be got to on foot, a step of one block up or down at a time — the way the folk's own
 * pathfinder goes — round the trees, the houses and the cliffs.
 *
 * <p>A field is walked to and from every day, and the pathfinder will not plan a route longer
 * than its search: on a mountain map the village's farmland was marked out over a ridge and
 * across a pond, a hundred and more blocks off, and its farmers spent the whole of every day
 * "walking back to the plot", swimming in the pond below the heart. A field goes where this
 * says the farmer can walk. Read from the chunks' own height maps — a few milliseconds — and
 * kept for five minutes a village; ground not loaded yet is ground not known.
 */
public final class Reach {

    /** How far out the survey goes, in blocks, each way (a town grown past it, further: {@link #outFor}). */
    public static final int R = 128;
    /** [land100] The furthest a survey goes. */
    static final int MOST = 200;
    /** How long a survey is good for, in game ticks. */
    private static final long FRESH = 6000;
    /** Fewer walkable columns than this and the survey says nothing (a heart on a rooftop). */
    private static final int TOO_FEW = 400;

    private static final Map<UUID, Reach> SURVEYS = new HashMap<>();

    private final BlockPos heart;
    /** How far out this one goes, and how many columns across it is. */
    private final int out, wide;
    private final long made;
    /** Steps from the heart's ground on foot, plus one; 0 where it cannot be walked to. */
    private final char[] dist;
    /** The standing height of each column. */
    private final short[] feet;
    private final int count;
    /** [map447] The chunks this survey, or one before it, was able to look at; and when it was last asked whether there are more of them now. */
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet known;
    private long asked;
    /** [dry461] The columns under a block of water (or [low461] under leaves too low to walk beneath): gone through where there is no other way, and gone round where there is. */
    private final java.util.BitSet wet;

    private Reach(BlockPos heart, int out, long made, char[] dist, short[] feet, int count, it.unimi.dsi.fastutil.longs.LongOpenHashSet known, java.util.BitSet wet) {
        this.known = known;
        this.wet = wet;
        this.asked = made;
        this.heart = heart;
        this.out = out;
        this.wide = 2 * out + 1;
        this.made = made;
        this.dist = dist;
        this.feet = feet;
        this.count = count;
    }

    /**
     * [land100] How far out this town's ground is looked over: two rows of full-grown fields past the line its fields keep to. At a
     * hundred and twenty-eight blocks whatever its size, a town whose fields had to go further out than that had not a square
     * anybody could be shown to walk to, and thirty farmers stood about with no field.
     */
    static int fieldsOut(@Nullable UUID village) {
        return Math.max(R, Math.min(MOST, LandUse.growthReach(village) + 2 * VillageFolkEntity.FIELD_MOST + 8));
    }

    /** [map447] The furthest a survey goes for the sake of what the town has built out there, and how far past the last of it. */
    private static final int BUILT_MOST = 272, PAST_IT = 32;

    /**
     * [map447] How far out this town's ground is looked over: as far as its fields go, and past the last thing it has built. Willowplain's tavern
     * stood two hundred blocks from its square and its newer rows of houses a hundred and fifty to a hundred and ninety, on a map that stopped at
     * a hundred and twenty-eight: eighty-four folk in one night had "no way" home that a folk could walk in two minutes, and were put by their beds.
     */
    static int outFor(@Nullable UUID village) {
        int out = fieldsOut(village);
        Villages.Village v = village == null ? null : Villages.get(village);
        if (v == null) return out;
        BlockPos c = v.centre();
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(village)) {
            int far = Math.max(Math.abs(b.anchor().getX() - c.getX()), Math.abs(b.anchor().getZ() - c.getZ())) + PAST_IT;
            if (far > out) out = Math.min(BUILT_MOST, far);
        }
        return out;
    }

    /** The furthest column this survey was asked about (the report line). */
    public int out() { return out; }

    /** The village's walkable ground, surveyed afresh when the last survey is old; null when
     *  there is too little of it known to go by (its chunks still coming in). */
    @Nullable
    public static Reach of(ServerLevel level, UUID village, BlockPos heart) {
        long now = level.getGameTime();
        Reach r = SURVEYS.get(village);
        if (r == null || !r.heart.equals(heart) || now - r.made >= FRESH || now < r.made || r.moreToSee(level, now)) {
            // Old surveys nobody has asked for in a while are let go (a world of many villages).
            SURVEYS.values().removeIf(o -> now - o.made > 4 * FRESH || now < o.made);
            r = survey(level, heart, outFor(village), now, r == null || !r.heart.equals(heart) || now < r.made ? null : r);
            SURVEYS.put(village, r);
        }
        return r.count < TOO_FEW ? null : r;
    }

    /**
     * [timber78] The survey made again if it is more than half a minute old: for whoever found nothing by it. A new town's is made
     * the minute it is founded, over what little ground is in by then, and for five minutes after everything past that was
     * ground nobody could walk to, the nearest wood with it. The same survey back if it is newer than that.
     */
    @Nullable
    static Reach again(ServerLevel level, UUID village, BlockPos heart) {
        Reach r = SURVEYS.get(village);
        if (r != null && level.getGameTime() - r.made >= 600) {
            long now = level.getGameTime();
            SURVEYS.put(village, survey(level, heart, outFor(village), now, r.heart.equals(heart) ? r : null));
        }
        return of(level, village, heart);
    }

    /** [map447] How long a survey stands at the least, and how many chunks nobody had seen before have it made again. */
    private static final long SOON = 600L;
    private static final int MORE = 6;

    /** [map447] Is there ground in the world now that no survey of this town has seen yet? (For five minutes after a world was opened the map was
     *  of the little there had been in its first second, and the town's folk were told there was no way home.) */
    private boolean moreToSee(ServerLevel level, long now) {
        if (now - asked < SOON) return false;
        asked = now;
        int more = 0;
        for (int cx = heart.getX() - out >> 4; cx <= heart.getX() + out >> 4; cx++) {
            for (int cz = heart.getZ() - out >> 4; cz <= heart.getZ() + out >> 4; cz++) {
                if (!known.contains(net.minecraft.world.level.ChunkPos.asLong(cx, cz)) && chunk(level, cx, cz) != null && ++more >= MORE) return true;
            }
        }
        return false;
    }

    /** [dry461] Was this column under a block of water? */
    private boolean wetAt(int x, int z) {
        int cx = x - heart.getX() + out, cz = z - heart.getZ() + out;
        return cx >= 0 && cz >= 0 && cx < wide && cz < wide && wet.get(cx * wide + cz);
    }

    /** [dry461] Into the water from dry ground, on the way to somewhere dry? */
    private boolean wades(int i, int a, int b) {
        return wet.get(i) && !wet.get(a) && !wet.get(b);
    }

    /** The height the town walked this column at, or {@link #NOT_WALKED}. */
    private int walkedAt(int x, int z) {
        int ix = x - heart.getX() + out, iz = z - heart.getZ() + out;
        if (ix < 0 || iz < 0 || ix >= wide || iz >= wide || dist[ix * wide + iz] == 0) return NOT_WALKED;
        return feet[ix * wide + iz];
    }

    private static final int NOT_WALKED = Integer.MIN_VALUE, AWAY = Integer.MIN_VALUE + 1;

    /** Tests: chunks to take for not being in the world at all. */
    @Nullable
    private static java.util.function.LongPredicate away;
    public static void awayForTests(@Nullable java.util.function.LongPredicate which) { away = which; }

    @Nullable
    private static LevelChunk chunk(ServerLevel level, int cx, int cz) {
        return away != null && away.test(net.minecraft.world.level.ChunkPos.asLong(cx, cz)) ? null : level.getChunkSource().getChunkNow(cx, cz);
    }

    public static Reach againForTests(ServerLevel level, UUID village, BlockPos heart) { return again(level, village, heart); }

    /** The village's last survey, if it has one, without making a new one (the report line). */
    @Nullable
    public static Reach last(UUID village) {
        Reach r = SURVEYS.get(village);
        return r == null || r.count < TOO_FEW ? null : r;
    }

    /** Forget every survey (a world closing or opening, a test). */
    public static void reset() {
        SURVEYS.clear();
    }

    /** How many columns can be walked to. */
    public int count() {
        return count;
    }

    /** Can the folk walk to this column, or to one within {@code slack} blocks of it? */
    public boolean reaches(int x, int z, int slack) {
        int cx = x - heart.getX() + out, cz = z - heart.getZ() + out;
        for (int dx = -slack; dx <= slack; dx += 2) {
            for (int dz = -slack; dz <= slack; dz += 2) {
                int ix = cx + dx, iz = cz + dz;
                if (ix < 0 || iz < 0 || ix >= wide || iz >= wide) continue;
                if (dist[ix * wide + iz] != 0) return true;
            }
        }
        return false;
    }

    public boolean reaches(BlockPos p, int slack) {
        return reaches(p.getX(), p.getZ(), slack);
    }

    /** [fixes14] Does the survey go out as far as this column? */
    public boolean covers(int x, int z) {
        return Math.abs(x - heart.getX()) < out && Math.abs(z - heart.getZ()) < out;
    }

    /** [fixes14] How much of the square round this column (every other column of it) can be walked to, from 0 to 1. */
    public double share(int x, int z, int r) {
        int cx = x - heart.getX() + out, cz = z - heart.getZ() + out;
        int all = 0, walked = 0;
        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                int ix = cx + dx, iz = cz + dz;
                all++;
                if (ix < 0 || iz < 0 || ix >= wide || iz >= wide) continue;
                if (dist[ix * wide + iz] != 0) walked++;
            }
        }
        return all == 0 ? 0 : walked / (double) all;
    }

    /**
     * [fixes14] A field's square the farmer can work: its middle walked to (or a step or two from it), and most of the
     * square with it. The middle within six of the walk let in a field whose every furrow lay up a cliff from the town: on
     * a mountain the farmland went out on a tableland seven blocks up a sheer face, and nobody ever tilled it.
     */
    public boolean fieldReaches(BlockPos p, int half) {
        return reaches(p.getX(), p.getZ(), 2) && share(p.getX(), p.getZ(), half) >= 0.6;
    }

    /** [lone111] How many steps the walk there from the heart is, to it or to within {@code slack} blocks of it; -1 if there is none known. */
    public int steps(BlockPos p, int slack) {
        int i = nearestWalked(p, slack);
        return i < 0 ? -1 : dist[i];
    }

    /**
     * The walked column nearest this spot, within {@code slack} blocks; -1 if none. [way430] Its height counts, a block of it for a block and a
     * half across: the ground nearest a house at the top of a bank was as often as not the foot of the bank, the way there led to the foot,
     * and half a hundred folk stood under their own homes of a Sunday morning.
     */
    private int nearestWalked(BlockPos p, int slack) {
        int cx = p.getX() - heart.getX() + out, cz = p.getZ() - heart.getZ() + out;
        int best = -1;
        double cost = Double.MAX_VALUE;
        for (int r = 0; r <= slack && r < cost; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz += Math.abs(dx) == r || r == 0 ? 1 : 2 * r) {
                    int ix = cx + dx, iz = cz + dz;
                    if (ix < 0 || iz < 0 || ix >= wide || iz >= wide) continue;
                    int i = ix * wide + iz;
                    if (dist[i] == 0) continue;
                    double c = r + 1.5 * Math.max(0, Math.abs(feet[i] - p.getY()) - 1);
                    if (c < cost) { cost = c; best = i; }
                }
            }
        }
        return best;
    }

    /** [home431] Is this very stand on the ground the town walks, or a step from it (a block up or down at the most)? */
    boolean stands(BlockPos p) {
        int cx = p.getX() - heart.getX() + out, cz = p.getZ() - heart.getZ() + out;
        for (int[] c : new int[][]{ { cx, cz }, { cx + 1, cz }, { cx - 1, cz }, { cx, cz + 1 }, { cx, cz - 1 } }) {
            if (c[0] < 0 || c[1] < 0 || c[0] >= wide || c[1] >= wide) return true;             // past what was looked over: not known
            int i = c[0] * wide + c[1];
            if (dist[i] != 0 && Math.abs(feet[i] - p.getY()) <= 1) return true;
        }
        return false;
    }

    /** [0.381.0] Is this spot on the ground the town walks (a step off it at the most, and as high)? */
    public boolean on(BlockPos p) {
        int cx = p.getX() - heart.getX() + out, cz = p.getZ() - heart.getZ() + out;
        for (int ix = Math.max(0, cx - 1); ix <= Math.min(wide - 1, cx + 1); ix++)
            for (int iz = Math.max(0, cz - 1); iz <= Math.min(wide - 1, cz + 1); iz++)
                if (dist[ix * wide + iz] != 0 && Math.abs(feet[ix * wide + iz] - p.getY()) <= 2) return true;
        return false;
    }

    /** [0.381.0] The nearest of the town's walked ground to this spot, no nearer than {@code least} and no further than {@code most}; or null. */
    @Nullable
    public BlockPos nearest(BlockPos p, int least, int most) {
        int cx = p.getX() - heart.getX() + out, cz = p.getZ() - heart.getZ() + out;
        for (int r = least; r <= most; r++) {
            for (int k = 0; k <= 2 * r; k++) {
                int o = (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2);              // out from the middle of each side
                int[][] four = { { cx + r, cz + o }, { cx - r, cz + o }, { cx + o, cz + r }, { cx + o, cz - r } };
                for (int[] c : four) {
                    if (c[0] < 0 || c[1] < 0 || c[0] >= wide || c[1] >= wide) continue;
                    if (dist[c[0] * wide + c[1]] != 0) return at(c[0] * wide + c[1]);
                }
            }
        }
        return null;
    }

    /** One step nearer the heart: a neighbouring column one step less from it; -1 at the heart. [way430] And a step's height from this one: along
     *  the lip of a bank the ground at the foot of it is as often as not one step less from the heart too, and the way went off the edge. */
    private int down(int i) {
        int d = dist[i];
        if (d <= 1) return -1;
        int ix = i / wide, iz = i % wide;
        for (int water = 0; water < 2; water++) {                        // [dry461] (by the dry one, of two as near)
            if (ix + 1 < wide && nearer(i, i + wide, water)) return i + wide;
            if (ix > 0 && nearer(i, i - wide, water)) return i - wide;
            if (iz + 1 < wide && nearer(i, i + 1, water)) return i + 1;
            if (iz > 0 && nearer(i, i - 1, water)) return i - 1;
        }
        return -1;
    }

    private boolean nearer(int i, int to, int water) {
        return dist[to] == dist[i] - 1 && Math.abs(feet[to] - feet[i]) <= 1 && wet.get(to) == (water == 1);
    }

    private BlockPos at(int i) {
        return new BlockPos(heart.getX() - out + i / wide, feet[i], heart.getZ() - out + i % wide);
    }

    /**
     * The next stop on the walkable way from one place to another, about {@code steps} blocks
     * along it: on toward the heart from where it stands until the way meets the way out to the
     * destination, then out along that. A stop that near, on ground the survey walked, is one the
     * pathfinder always finds — where asked for the whole of a long walk round a pond or a ridge
     * at once, it gave up part way and planned a route that ended in the water. Null when either
     * end is off the walkable ground.
     */
    @Nullable
    public BlockPos waypoint(BlockPos from, BlockPos to, int steps) {
        // A mine in a hillside or a wood on a slope is not on walkable ground itself: the way goes
        // to the walkable ground nearest it, and the last few blocks are the pathfinder's.
        int f = nearestWalked(from, 6), t = nearestWalked(to, 20);
        if (f < 0 || t < 0) return null;
        int[] straight = nearWay(f, t, true);                                    // [near460]
        if (straight != null) {
            int join = beside(f, straight);
            return at(straight[Math.max(0, join - Math.max(0, steps - apart(f, straight[join])))]);
        }
        // The way from the destination in to the heart, a column at a time.
        int[] way = new int[dist[t]];
        int n = 0;
        for (int c = t; c >= 0 && n < way.length; c = down(c)) way[n++] = c;
        // In toward the heart until that way is beside it...
        int c = f, taken = 0;
        while (true) {
            // [0.381.0] Beside it, over open ground, and not only on it: the two ways in from one side of a town are lanes a few
            // blocks apart that meet at the heart alone. Hands sent out to a far plot were led back in along the one, out along the
            // other, and in again, by turns, for as long as they were asked.
            int join = -1;
            for (int k = 0; k < n && join < 0; k++) if (apart(c, way[k]) <= LANES && open(c, way[k])) join = k;
            if (join >= 0) {
                taken += apart(c, way[join]);
                return at(way[Math.max(0, join - Math.max(0, steps - taken))]);
            }
            if (taken >= steps) return at(c);
            int next = down(c);
            if (next < 0) {
                // [0.381.0] In at the heart's own square, and the other way comes into it at another side: across it to there. (The
                // two never met, there was no way, and anybody within thirty blocks of the heart had only the straight way.)
                taken += apart(c, way[n - 1]);
                return at(way[Math.max(0, n - 1 - Math.max(0, steps - taken))]);
            }
            c = next;
            taken++;
        }
    }

    /** The furthest two places on a way in are joined straight, its corners between them cut (and the step down it looks for a nearer one by). */
    private static final int CUT = 72, CUT_STEP = 6;

    /**
     * [worn450] The corners of the way in from this spot to the heart as feet make it: the way the town walks, cut straight across wherever the
     * ground between is open and no step too high. Empty when the spot is off the walked ground.
     */
    public List<BlockPos> lane(BlockPos from, int slack) {
        int i = nearestWalked(from, slack);
        if (i < 0) return List.of();
        int[] way = new int[dist[i]];
        int n = 0;
        for (int c = i; c >= 0 && n < way.length; c = down(c)) way[n++] = c;
        List<BlockPos> out = new ArrayList<>();
        int k = 0;
        out.add(at(way[0]));
        while (k < n - 1) {
            int j = Math.min(n - 1, k + CUT);
            while (j > k + 1 && !straight(way[k], way[j])) j = Math.max(k + 1, j - CUT_STEP);
            k = j;
            out.add(at(way[k]));
        }
        return out;
    }

    /** [worn450] Can a folk walk straight across from one of these places to the other? */
    boolean across(BlockPos a, BlockPos b) {
        int i = column(a), j = column(b);
        return i >= 0 && j >= 0 && dist[i] != 0 && dist[j] != 0 && straight(i, j);
    }

    private int column(BlockPos p) {
        int cx = p.getX() - heart.getX() + out, cz = p.getZ() - heart.getZ() + out;
        return cx < 0 || cz < 0 || cx >= wide || cz >= wide ? -1 : cx * wide + cz;
    }

    /** Is every place on the straight line between two columns walked, a step up or down at a time (the same line as Trodden.line)? */
    private boolean straight(int a, int b) {
        int x = a / wide, z = a % wide, dx = Math.abs(b / wide - x), dz = Math.abs(b % wide - z);
        int sx = Integer.signum(b / wide - x), sz = Integer.signum(b % wide - z), y = feet[a];
        for (int k = 1, ix = 0, iz = 0; k <= dx + dz; k++) {
            if (iz >= dz || ix < dx && (1L + 2 * ix) * dz < (1L + 2 * iz) * dx) { x += sx; ix++; } else { z += sz; iz++; }
            int i = x * wide + z;
            if (dist[i] == 0 || Math.abs(feet[i] - y) > 1 || wades(i, a, b)) return false;
            y = feet[i];
        }
        return true;
    }

    /** [way430] How many steps from one place to another by the way {@link #waypoint} goes; -1 when either is off the walked ground. */
    public int left(BlockPos from, BlockPos to) {
        int f = nearestWalked(from, 6), t = nearestWalked(to, 20);
        if (f < 0 || t < 0) return -1;
        int[] straight = nearWay(f, t, false);
        if (straight != null) {
            int join = beside(f, straight);
            return join + apart(f, straight[join]);
        }
        return byTheHeart(f, t);
    }

    /** How many steps from one column to another, in toward the heart and out again. */
    private int byTheHeart(int f, int t) {
        // Both ways in to the heart, and what they share at the end of them left off.
        Map<Integer, Integer> way = new HashMap<>();
        int n = 0;
        for (int c = t; c >= 0; c = down(c)) way.put(c, n++);
        int taken = 0;
        for (int c = f; c >= 0; c = down(c)) {
            Integer at = way.get(c);
            if (at != null) return taken + at;
            taken++;
        }
        return taken + n;
    }

    /**
     * [near460] The short ways across, from one side street to the next: {destination: the ways to it found so far}, each as a list of columns from
     * the destination back. Every long walk went in toward the heart and out again, and where two lanes met at the square alone a hand with fifty
     * blocks to go went two hundred in and two hundred out. It is looked for where the way by the heart is a good deal longer than it need be and
     * the place is not the other end of the parish; once found, whoever stands beside it goes on along it, so nobody is turned back half way.
     */
    private final java.util.LinkedHashMap<Integer, List<int[]>> across = new java.util.LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, List<int[]>> e) { return size() > WAYS_KEPT; }
    };
    private static final int WAYS_KEPT = 240, NEAR = 170, LOOKED_AT = 30000;
    /** Where no such way was found, and the tick till which it is not looked for again. */
    private final Map<Integer, Long> noneTo = new HashMap<>();
    private static int lookedOn = -1;
    private static int[] came = new int[0];

    /** The short way this column stands beside, or one found now (one search a tick at the most, over the whole world); null: by the heart. */
    @Nullable
    private int[] nearWay(int f, int t, boolean search) {
        if (f == t) return null;
        List<int[]> had = across.get(t);
        if (had != null) for (int[] w : had) if (beside(f, w) >= 0) return w;
        if (!search) return null;
        int off = apart(f, t);
        if (off > NEAR || byTheHeart(f, t) <= off * 4 / 3 + 24) return null;
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        int tick = server == null ? 0 : server.getTickCount();
        if (tick == lookedOn || noneTo.getOrDefault(t, Long.MIN_VALUE) > tick) return null;
        lookedOn = tick;
        int[] w = shortest(f, t);
        if (w == null) {
            if (noneTo.size() > 400) noneTo.clear();
            noneTo.put(t, tick + 600L);
            return null;
        }
        List<int[]> all = across.computeIfAbsent(t, k -> new ArrayList<>());
        if (all.size() >= 4) all.remove(0);
        all.add(w);
        return w;
    }

    /** How far along a way (from its far end) this column is beside it, over open ground; -1 if nowhere. */
    private int beside(int c, int[] way) {
        for (int k = 0; k < way.length; k++) if (apart(c, way[k]) <= LANES && open(c, way[k])) return k;
        return -1;
    }

    /** The shortest way between two columns over the ground the town walks, a step up or down at a time, from the far one back; null if there is none near. */
    @Nullable
    private int[] shortest(int f, int t) {
        if (came.length < dist.length) came = new int[dist.length];
        else java.util.Arrays.fill(came, 0, dist.length, 0);
        // Every step is toward it or away from it, so there are two heaps and no more: the ones as good as the best yet, and the ones two steps worse.
        it.unimi.dsi.fastutil.longs.LongArrayList now = new it.unimi.dsi.fastutil.longs.LongArrayList(), later = new it.unimi.dsi.fastutil.longs.LongArrayList();
        now.add((long) f << 32 | f);
        int looked = 0;
        while (true) {
            if (now.isEmpty()) {
                if (later.isEmpty()) return null;
                it.unimi.dsi.fastutil.longs.LongArrayList swap = now;
                now = later;
                later = swap;
            }
            long e = now.removeLong(now.size() - 1);
            int i = (int) (e >>> 32);
            if (came[i] != 0) continue;
            came[i] = (int) e + 1;
            if (i == t) break;
            if (++looked > LOOKED_AT) return null;
            int ix = i / wide, iz = i % wide, left = apart(i, t);
            for (int k = 0; k < 4; k++) {
                int nx = ix + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = iz + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= wide || nz >= wide) continue;
                int n = nx * wide + nz;
                if (dist[n] == 0 || came[n] != 0 || Math.abs(feet[n] - feet[i]) > 1 || wades(n, i, t)) continue;
                (apart(n, t) < left ? now : later).add((long) n << 32 | i);
            }
        }
        it.unimi.dsi.fastutil.ints.IntArrayList way = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (int c = t; ; c = came[c] - 1) {
            way.add(c);
            if (c == f) return way.toIntArray();
        }
    }

    /** This near one another, two lanes over open ground are one way. */
    private static final int LANES = 10;

    private int apart(int a, int b) {
        return Math.abs(a / wide - b / wide) + Math.abs(a % wide - b % wide);
    }

    /** Is the ground between two columns walked all the way, a step up or down at a time (round the one corner or the other)? */
    private boolean open(int a, int b) {
        return a == b || along(a, b, true) || along(a, b, false);
    }

    private boolean along(int a, int b, boolean xFirst) {
        int x = a / wide, z = a % wide, tx = b / wide, tz = b % wide, y = feet[a];
        while (x != tx || z != tz) {
            if (xFirst ? x != tx : z == tz) x += Integer.signum(tx - x);
            else z += Integer.signum(tz - z);
            int i = x * wide + z;
            if (dist[i] == 0 || Math.abs(feet[i] - y) > 1 || wades(i, a, b)) return false;
            y = feet[i];
        }
        return true;
    }

    /**
     * How much ground can be walked to from this spot within {@code r} blocks — the measure of a
     * place to found a village on (VillageSpawner.campSite). Only ground already loaded counts.
     */
    public static int walkableAround(ServerLevel level, BlockPos at, int r) {
        int size = 2 * r + 1;
        int[] h = new int[size * size];
        for (int ix = 0; ix < size; ix++) {
            for (int iz = 0; iz < size; iz++) {
                int x = at.getX() - r + ix, z = at.getZ() - r + iz;
                LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) { h[ix * size + iz] = Integer.MIN_VALUE; continue; }
                int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
                int floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
                h[ix * size + iz] = top - floor >= 2 ? Integer.MIN_VALUE : top;
            }
        }
        int start = r * size + r;
        if (h[start] == Integer.MIN_VALUE) return 0;
        boolean[] seen = new boolean[size * size];
        int[] queue = new int[size * size];
        int head = 0, tail = 0;
        seen[start] = true;
        queue[tail++] = start;
        while (head < tail) {
            int i = queue[head++];
            int ix = i / size, iz = i % size, hi = h[i];
            for (int k = 0; k < 4; k++) {
                int nx = ix + (k == 0 ? 1 : k == 1 ? -1 : 0);
                int nz = iz + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                int n = nx * size + nz;
                if (seen[n] || h[n] == Integer.MIN_VALUE || Math.abs(h[n] - hi) > 1) continue;
                seen[n] = true;
                queue[tail++] = n;
            }
        }
        return tail;
    }

    /** [low461] Leaves here, in the way of somebody walking? */
    private static boolean leaves(LevelChunk chunk, BlockPos.MutableBlockPos m, int lx, int y, int lz) {
        return chunk.getBlockState(m.set(lx, y, lz)).getBlock() instanceof net.minecraft.world.level.block.LeavesBlock;
    }

    /** Looked over from the heart out. [map447] Ground that is not in the world just now (the outer town unloads once its folk are home) is as it was
     *  when a survey last saw it: with a strip of it gone between the tavern and the town, half a hundred folk had no way home of a night. */
    private static Reach survey(ServerLevel level, BlockPos heart, int out, long now, @Nullable Reach before) {
        int wide = 2 * out + 1;
        var known = before == null ? new it.unimi.dsi.fastutil.longs.LongOpenHashSet() : new it.unimi.dsi.fastutil.longs.LongOpenHashSet(before.known);
        int[] h = new int[wide * wide];
        java.util.Arrays.fill(h, AWAY);
        java.util.BitSet wet = new java.util.BitSet(wide * wide);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int x0 = heart.getX() - out, z0 = heart.getZ() - out;
        for (int cx = x0 >> 4; cx <= (heart.getX() + out) >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= (heart.getZ() + out) >> 4; cz++) {
                LevelChunk chunk = chunk(level, cx, cz);
                if (chunk == null) continue;
                known.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
                for (int lx = 0; lx < 16; lx++) {
                    int ix = (cx << 4) + lx - x0;
                    if (ix < 0 || ix >= wide) continue;
                    for (int lz = 0; lz < 16; lz++) {
                        int iz = (cz << 4) + lz - z0;
                        if (iz < 0 || iz >= wide) continue;
                        int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz);
                        int floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, lx, lz);
                        // Water deeper than a wade is not walked: the pathfinder swims a folk across a
                        // pond and it cannot climb out up the far bank (the mountain map's farmers).
                        h[ix * wide + iz] = top - floor >= 2 ? Integer.MIN_VALUE : top;
                        if (top - floor == 1) wet.set(ix * wide + iz);
                        // [low461] And under a tree whose leaves hang to the ground, or to a yard off it, as through water: last, where there is no
                        // other way. (Nobody walks through leaves. The map was of the ground and saw none: two folk three hundred blocks from
                        // home were sent in under the same low oak, and stood by it till they were fetched.)
                        else if (chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, lx, lz) > top && (leaves(chunk, m, lx, top + 1, lz) || leaves(chunk, m, lx, top + 2, lz)))
                            wet.set(ix * wide + iz);
                    }
                }
            }
        }
        char[] dist = new char[wide * wide];
        short[] feet = new short[wide * wide];
        int[] queue = new int[wide * wide];
        int head = 0, tail = 0;
        // Out from the heart's own ground: the square round it at the heart's own level — not the
        // foot of the cliff beside it, which a folk can jump down to and never climb back from.
        for (int pass = 0; pass < 2 && tail == 0; pass++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    int i = (out + dx) * wide + (out + dz);
                    if (h[i] == Integer.MIN_VALUE || h[i] == AWAY || dist[i] != 0) continue;
                    if (pass == 0 && Math.abs(h[i] + 1 - heart.getY()) > 2) continue;
                    dist[i] = 1;
                    queue[tail++] = i;
                }
            }
        }
        for (int k = 0; k < tail; k++) feet[queue[k]] = (short) (h[queue[k]] + 1);
        // [way430] First over the open ground, then in and through what stands over it: a gate in the town's wall, a doorway, an arch, a way under a
        // deck. (After, and only where the open ground had not been: a column is known at one height, and a bridge is for walking over.)
        // [dry461] And last, where neither leads, through the shallows. (A lake a block deep over sand, forty across, was ground like any other: the way
        // home went straight over it, and nobody asked to walk a lake does; they stood on its bank in the dark till they were fetched.)
        for (int pass = 0; pass < 3; pass++) {
            head = 0;
            int tried = pass == 2 ? tail : 0;                            // (these have been through their dry neighbours already)
            while (head < tail) {
                int i = queue[head++];
                int ix = i / wide, iz = i % wide, at = feet[i];
                char next = (char) Math.min(Character.MAX_VALUE, dist[i] + 1);
                for (int k = 0; k < 4; k++) {
                    int nx = ix + (k == 0 ? 1 : k == 1 ? -1 : 0);
                    int nz = iz + (k == 2 ? 1 : k == 3 ? -1 : 0);
                    if (nx < 0 || nz < 0 || nx >= wide || nz >= wide) continue;
                    int n = nx * wide + nz;
                    if (dist[n] != 0 || h[n] == Integer.MIN_VALUE) continue;
                    if (h[n] == AWAY && before != null && before.wetAt(x0 + nx, z0 + nz)) wet.set(n);
                    if (pass < 2 ? wet.get(n) : head <= tried && !wet.get(n)) continue;
                    if (h[n] == AWAY) {
                        int was = before == null ? NOT_WALKED : before.walkedAt(x0 + nx, z0 + nz);
                        if (was == NOT_WALKED || Math.abs(was - at) > 1) continue;
                        dist[n] = next;
                        feet[n] = (short) was;
                        queue[tail++] = n;
                        continue;
                    }
                    int to = h[n] + 1;
                    if (to == at + 1) {                                  // a step up, or a fence, which is a block and a half, or the gate in it
                        net.minecraft.world.level.block.state.BlockState top = level.getBlockState(m.set(x0 + nx, h[n], z0 + nz));
                        if (top.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock) to = at;
                        else if (top.is(net.minecraft.tags.BlockTags.FENCES) || top.is(net.minecraft.tags.BlockTags.WALLS)) continue;
                    }
                    if (Math.abs(to - at) > 1) {
                        if (pass == 0 || to < at) continue;
                        to = MineWay.through(level, m, x0 + nx, z0 + nz, at);
                        if (to == MineWay.NO_WAY) continue;
                    }
                    dist[n] = next;
                    feet[n] = (short) to;
                    queue[tail++] = n;
                }
            }
        }
        return new Reach(heart.immutable(), out, now, dist, feet, tail, known, wet);
    }
}
