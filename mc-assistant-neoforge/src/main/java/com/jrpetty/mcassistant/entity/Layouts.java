package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownLayout;
import com.jrpetty.mcassistant.village.TownPlan;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [layout409] Which streets each town has (village/TownLayout), and the walk over the ground they are drawn from.
 *
 * <p>Before the first founder comes, the ground is surveyed as far as the town can ever grow, two hundred and forty blocks
 * out every way: where the water is, where a cliff is, how it lies ({@link Survey}; ground nobody has been to is judged from
 * how the world would make it, without waking it). A dozen layouts are drawn against it, off the server's own thread, and
 * the one that gives the most good lots and keeps its streets the driest is the town's for good, written in its books. Its
 * streets then sweep round the pond and stop short of the river, and no two towns are laid out alike.
 *
 * <p>A town from before keeps the streets it has. When it next lays out a ring, its ground is surveyed the same way and the
 * new rings bend; the old ones stay as they are, as an old town's middle does.
 */
public final class Layouts {

    private Layouts() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** The layout's numbers in the town's books: the seed, the first ring that bends, the bad ground. */
    public static final String NOTE = "plan.bend";
    /** What the survey found, in words, in the town's books. */
    public static final String WORDS = "plan.survey";
    /** How many layouts are tried against the ground. */
    static final int TRIES = 12;
    /** Ground this far above or below the square is up a cliff or down a gorge for a street, and a block more for every so many out. */
    private static final int RISE = 12, GRADE = 14;
    /** The most a square of eight may fall across and still take a house. */
    private static final int FALL = 6;

    private static final Map<UUID, TownLayout> HAVE = new ConcurrentHashMap<>();
    /** Towns whose next ring waits on its survey. */
    private static final Map<UUID, Survey> WAITING = new ConcurrentHashMap<>();

    /** In tests of other things every town keeps the old grid, so that what they measure is where it was (-Dmca.bent=true: not so). */
    private static final boolean ALWAYS = Boolean.getBoolean("mca.bent");
    @Nullable
    private static volatile Boolean forTests;

    public static void liveForTests(@Nullable Boolean on) { forTests = on; }

    static boolean live(ServerLevel level) {
        if (forTests != null) return forTests || ALWAYS;
        return ALWAYS || !(level.getServer() instanceof net.minecraft.gametest.framework.GameTestServer);
    }

    public static void reset() {
        HAVE.clear();
        WAITING.clear();
    }

    static void forget(UUID village) {
        HAVE.remove(village);
        WAITING.remove(village);
    }

    // ------------------------------------------------------------------ asking

    /** This town's layout: its own, or the old grid. */
    public static TownLayout of(@Nullable UUID village) {
        if (village == null) return TownLayout.grid();
        TownLayout l = HAVE.get(village);
        if (l != null) return l;
        l = TownLayout.read(Ledger.note(village, NOTE));
        if (l.bent() || Villages.get(village) != null) HAVE.put(village, l);
        return l;
    }

    public static TownLayout of(Villages.Village v) { return of(v.id()); }

    /** The layout of the town whose heart this is (the old grid if it is nobody's). */
    public static TownLayout at(BlockPos heart) {
        for (Villages.Village v : Villages.every()) {
            if (v.centre().getX() == heart.getX() && v.centre().getZ() == heart.getZ()) return of(v.id());
        }
        return TownLayout.grid();
    }

    /** Is this offset from the town's heart on one of its streets (or a door's path to one)? */
    public static boolean street(@Nullable UUID village, int dx, int dz) { return of(village).isStreet(dx, dz); }

    public static boolean street(Villages.Village v, int dx, int dz) { return of(v.id()).isStreet(dx, dz); }

    /** On one of its streets, or on the square? */
    public static boolean way(@Nullable UUID village, int dx, int dz) {
        return TownPlan.isSquare(dx, dz) || of(village).isStreet(dx, dz);
    }

    public static boolean way(Villages.Village v, int dx, int dz) { return way(v.id(), dx, dz); }

    /** Every lot of this town's plan, nearest the heart first. */
    public static List<TownPlan.Lot> lots(@Nullable UUID village) { return of(village).lots(); }

    /** Give a town its layout. */
    public static void set(UUID village, TownLayout l) {
        Ledger.note(village, NOTE, l.note());
        HAVE.put(village, l);
        CityPlan.forget(village);
        TownLife.renamed(village);
    }

    // ------------------------------------------------------------------ the walk over the ground

    /** The ground round a heart, read a little at a time, and the layouts tried against it. */
    public static final class Survey {
        BlockPos heart;
        final int from, first, last;
        /** A town already standing: what it has beyond its streets is kept clear of the new ones. */
        @Nullable final UUID town;
        private final List<int[]> built = new ArrayList<>();
        final long seed;
        private final int[] height = new int[TownLayout.Land.SIDE * TownLayout.Land.SIDE];
        private final BitSet wet = new BitSet(), rough = new BitSet(), far = new BitSet();
        private int cursor;
        /** The squares whose ground is not loaded: their heights are worked out from the world's own making of them, off the server's thread. */
        private final List<Integer> away = new ArrayList<>();
        @Nullable private CompletableFuture<BitSet> reading;
        @Nullable private CompletableFuture<TownLayout> trying;
        private long began;

        Survey(BlockPos heart, int from, long seed, @Nullable UUID town) {
            this.heart = heart.immutable();
            this.town = town;
            if (town != null) for (Ledger.Building b : Ledger.buildings(town)) built.add(com.jrpetty.mcassistant.entity.goal.BuildGoal.box(b.structure(), b.anchor(), b.facing(), false));
            this.from = from;
            this.seed = seed;
            this.first = from;
            this.last = Math.min(TownPlan.MAX_RINGS - 1, from + 3);
        }

        /** The height the square is to stand at, known once its own ground has been looked over. */
        Survey square(int y) {
            heart = new BlockPos(heart.getX(), y, heart.getZ());
            return this;
        }

        /** A little more of the walk, till this time. True once all of it has been walked. */
        boolean walk(ServerLevel level, long deadline) {
            if (began == 0) began = level.getGameTime();
            while (cursor < height.length) {
                read(level, cursor++);
                if ((cursor & 3) == 0 && System.nanoTime() > deadline) break;
            }
            if (cursor < height.length) return false;
            if (reading == null) {
                var one = CompletableFuture.supplyAsync(() -> unseen(level, 0), net.minecraft.Util.backgroundExecutor());
                var two = CompletableFuture.supplyAsync(() -> unseen(level, 1), net.minecraft.Util.backgroundExecutor());
                reading = one.thenCombine(two, (a, b) -> { a.or(b); return a; });
            }
            return reading.isDone();
        }

        /** Every other square nobody has been to: its height, and (in what comes back) whether water stands on it. */
        private BitSet unseen(ServerLevel level, int half) {
            BitSet out = new BitSet();
            var gen = level.getChunkSource().getGenerator();
            var rs = level.getChunkSource().randomState();
            for (int i = half; i < away.size(); i += 2) {
                int c = away.get(i), x = x(c), z = z(c);
                int top = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, rs) - 1;
                // (No water stands above the sea but a spring's; the bed is only asked for down there.)
                if (top <= gen.getSeaLevel() && top > gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs) - 1) out.set(c);
                height[c] = top;
            }
            return out;
        }

        private int x(int c) { return heart.getX() + (c % TownLayout.Land.SIDE - TownLayout.Land.R) * TownLayout.Land.CELL; }

        private int z(int c) { return heart.getZ() + (c / TownLayout.Land.SIDE - TownLayout.Land.R) * TownLayout.Land.CELL; }

        /** A little more of it, till this time. The layout, once it is chosen; null till then. */
        @Nullable
        TownLayout go(ServerLevel level, long deadline) {
            if (!walk(level, deadline)) return null;
            if (trying == null) {
                try {
                    wet.or(reading.join());
                } catch (RuntimeException e) {
                    LOG.error("[MCA-LAYOUT] the ground out of sight could not be read at {}", heart.toShortString(), e);
                }
                TownLayout.Land land = new TownLayout.Land(bad());
                trying = CompletableFuture.supplyAsync(() -> choose(seed, from, first, last, land), net.minecraft.Util.backgroundExecutor());
            }
            if (!trying.isDone()) return null;
            try {
                return trying.join();
            } catch (RuntimeException e) {
                LOG.error("[MCA-LAYOUT] no layout could be drawn at {}: the old grid it is", heart.toShortString(), e);
                return TownLayout.grid();
            }
        }

        private void read(ServerLevel level, int c) {
            int x = x(c), z = z(c), dx = x - heart.getX(), dz = z - heart.getZ();
            LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk != null) {
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top, z);
                // Under the trees: down to the ground itself.
                while (top > level.getMinBuildHeight() + 1) {
                    var st = chunk.getBlockState(p.setY(top));
                    if (!st.getFluidState().isEmpty()) break;
                    if (!st.isAir() && !st.canBeReplaced() && !st.is(net.minecraft.tags.BlockTags.LEAVES) && !st.is(net.minecraft.tags.BlockTags.LOGS)) break;
                    top--;
                }
                if (!chunk.getBlockState(p.setY(top)).getFluidState().isEmpty()) wet.set(c);
                height[c] = top;
            } else away.add(c);
            if (VanillaVillages.within(level, x, z, VanillaVillages.MARGIN + 4)) far.set(c);
            if (town == null || Math.max(Math.abs(dx), Math.abs(dz)) <= TownPlan.reach(from)) return;
            int h = TownLayout.Land.CELL / 2;
            if (SiteClaims.meets(town, x - h, z - h, x + h - 1, z + h - 1, 2, "plot", "plaza", "wall", "field", "borrow pit") != null) far.set(c);
            for (int[] b : built) if (b[0] <= x + h && b[1] >= x - h && b[2] <= z + h && b[3] >= z - h) far.set(c);
        }

        /** The squares no street wants to be on: water, a cliff, far up or down from the square, somebody else's ground. */
        private BitSet bad() {
            int side = TownLayout.Land.SIDE, r = TownLayout.Land.R, y0 = heart.getY() - 1;
            BitSet out = new BitSet();
            out.or(wet);
            out.or(far);
            for (int c = 0; c < height.length; c++) {
                int i = c % side, j = c / side, d = Math.max(Math.abs(i - r), Math.abs(j - r)) * TownLayout.Land.CELL;
                int[] by = { i > 0 ? c - 1 : -1, i < side - 1 ? c + 1 : -1, j > 0 ? c - side : -1, j < side - 1 ? c + side : -1 };
                int fall = 0;
                for (int b : by) if (b >= 0) fall = Math.max(fall, Math.abs(height[b] - height[c]));
                if (fall > FALL || Math.abs(height[c] - y0) > RISE + d / GRADE) rough.set(c);
            }
            out.or(rough);
            return out;
        }

        /** What it found, as somebody who walked it would say. */
        String words() {
            int side = TownLayout.Land.SIDE, r = TownLayout.Land.R;
            int[] water = new int[4], high = new int[4], low = new int[4], all = new int[4];
            for (int c = 0; c < height.length; c++) {
                int dx = c % side - r, dz = c / side - r;
                if (Math.max(Math.abs(dx), Math.abs(dz)) < 3 || Math.abs(dx) == Math.abs(dz)) continue;
                int s = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? TownPlan.EAST : TownPlan.WEST) : dz > 0 ? TownPlan.SOUTH : TownPlan.NORTH;
                all[s]++;
                if (wet.get(c)) water[s]++;
                else if (height[c] - heart.getY() > RISE) high[s]++;
                else if (heart.getY() - height[c] > RISE) low[s]++;
            }
            List<String> says = new ArrayList<>();
            says.addAll(told(water, all, 14, "water"));
            says.addAll(told(high, all, 22, "high ground"));
            says.addAll(told(low, all, 22, "low ground"));
            return says.isEmpty() ? "open ground on every side" : String.join(", ", says);
        }

        private static List<String> told(int[] n, int[] all, int share, String what) {
            List<String> where = new ArrayList<>();
            for (int s = 0; s < 4; s++) if (all[s] > 0 && n[s] * 100 >= share * all[s]) where.add(side(s));
            return where.isEmpty() ? List.of() : List.of(where.size() == 4 ? what + " all round" : what + " to the " + Merchants.list(where));
        }
    }

    private static String side(int s) {
        return s == TownPlan.NORTH ? "north" : s == TownPlan.EAST ? "east" : s == TownPlan.SOUTH ? "south" : "west";
    }

    /** The best of a dozen layouts on this ground (off the server's thread: only arithmetic). */
    private static TownLayout choose(long seed, int from, int first, int last, TownLayout.Land land) {
        TownLayout best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < TRIES; k++) {
            TownLayout l = TownLayout.trial(seed + k * 7919L, from, land);
            double s = l.suits(first, last);
            if (s > most) { most = s; best = l; }
        }
        return best;
    }

    /** Begin the walk for a new town at this heart. */
    static Survey begin(ServerLevel level, BlockPos heart) {
        return new Survey(heart, 0, level.getRandom().nextLong() & 0xFFFFFFFFFFL, null);
    }

    /** A new town's layout chosen: written in its books, with what the survey found. */
    static void settle(ServerLevel level, UUID village, Survey s, TownLayout l) {
        if (!l.bent()) return;
        WAITING.remove(village);
        set(village, l);
        String found = s.words();
        Ledger.note(village, WORDS, found);
        int home = 0;
        for (TownPlan.Lot t : l.lots()) if (t.kind() == TownPlan.Kind.LOT && TownPlan.ringOf(t) < TownPlan.RINGS) home++;
        LOG.info("[MCA-LAYOUT] {} is laid out ({}): {}; {} lots on its first {} rings, {} bad squares of {}, {} ticks", Villages.name(village),
            l.seed, found, home, TownPlan.RINGS, l.land.bad.cardinality(), TownLayout.Land.SIDE * TownLayout.Land.SIDE, level.getGameTime() - s.began);
        Villages.tell(village, level.getDayTime() / 24000L, (s.from > 0 ? "the ground past the last street was walked: " : "the ground was walked before a peg went in: ")
            + found + "; the " + (s.from > 0 ? "new " : "") + "streets are drawn to follow it");
    }

    // ------------------------------------------------------------------ an old town's next ring

    /**
     * An old town's next ring is wanted: true once its layout is ready for it (at once, if it has one of its own already). The
     * first asking begins the survey; it goes on a little each tick ({@link #tick}).
     */
    static boolean readyFor(ServerLevel level, Villages.Village v, int ring) {
        if (!live(level) || of(v.id()).bent()) return true;
        if (WAITING.containsKey(v.id())) return false;
        WAITING.put(v.id(), new Survey(v.centre(), ring, v.id().getLeastSignificantBits() & 0xFFFFFFFFFFL, v.id()));
        return ALWAYS && atOnce(level, v);
    }

    /** (-Dmca.bent=true: the tests of everything else, on bent streets. They found a town and build in it in the same tick.) */
    private static boolean atOnce(ServerLevel level, Villages.Village v) {
        Survey s = WAITING.get(v.id());
        TownLayout l = null;
        for (int k = 0; k < 2000 && l == null; k++) {
            l = s.go(level, Long.MAX_VALUE);
            if (l == null) java.util.concurrent.locks.LockSupport.parkNanos(5_000_000L);
        }
        WAITING.remove(v.id());
        if (l != null) settle(level, v.id(), s, l);
        return l != null;
    }

    /** A town begun any other way than by the founding board (a party that stopped, a spawner, old villagers who joined): its ground is walked now, before it builds. */
    static void soon(ServerLevel level, Villages.Village v) {
        if (!live(level) || of(v.id()).bent()) return;
        WAITING.put(v.id(), new Survey(v.centre(), 0, level.getRandom().nextLong() & 0xFFFFFFFFFFL, null));
        if (ALWAYS) atOnce(level, v);
    }

    /** Is a new town's ground still being walked? Nobody chooses a lot till it is. */
    static boolean walking(UUID village) {
        Survey s = WAITING.get(village);
        return s != null && s.town == null;
    }

    /** Has this town nothing built, or going up, that these streets would run through or leave without a lot? */
    private static boolean suits(Villages.Village v, TownLayout l) {
        List<int[]> boxes = new ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(v.id())) boxes.add(com.jrpetty.mcassistant.entity.goal.BuildGoal.box(b.structure(), b.anchor(), b.facing(), false));
        for (Map.Entry<String, Villages.Site> s : Villages.sitesOf(v.id()).entrySet()) {
            boxes.add(com.jrpetty.mcassistant.entity.goal.BuildGoal.box(s.getKey(), s.getValue().anchor(), s.getValue().facing(), false));
        }
        for (int[] b : boxes) for (int x = b[0]; x <= b[1]; x++) for (int z = b[2]; z <= b[3]; z++) {
            int dx = x - v.centre().getX(), dz = z - v.centre().getZ();
            if (!TownPlan.isSquare(dx, dz) && l.isStreet(dx, dz) && !TownPlan.isStreet(dx, dz)) return false;
        }
        return true;
    }

    /** A little of the walks under way for old towns, each tick there is one. */
    static void tick(ServerLevel level) {
        if (WAITING.isEmpty()) return;
        long until = System.nanoTime() + 2_000_000L;
        for (Map.Entry<UUID, Survey> e : WAITING.entrySet()) {
            Villages.Village v = Villages.get(e.getKey());
            if (v == null) { WAITING.remove(e.getKey()); continue; }
            if (!v.dim().equals(level.dimension())) continue;
            Survey s = e.getValue();
            TownLayout l = s.go(level, until);
            if (l == null) return;
            WAITING.remove(e.getKey());
            if (s.town == null) {                                            // a new town
                if (suits(v, l)) settle(level, e.getKey(), s, l);
                else LOG.info("[MCA-LAYOUT] {} had begun to build by the time its ground was walked: it keeps the old grid", Villages.name(v.id()));
                return;
            }
            settle(level, e.getKey(), s, l);
            CityGrowth.open(level, v, s.from + 1, "its ground walked");
            return;
        }
    }
}
