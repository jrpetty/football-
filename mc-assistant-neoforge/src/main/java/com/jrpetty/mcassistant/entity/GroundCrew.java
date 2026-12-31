package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [convert] The ground made ready for one of the town's pieces (the board, the stores, the bell) or a building's lot, by a
 * hand of the town, a block at a time: the trees in the way felled whole, the high ground dug down and the low ground
 * filled, the pad left flush and its edge feathered out to the land round it a block at a time, every top dressed in the
 * land's own soil (grass, sand, podzol, snow), and a few tufts of grass and a flower let back round the edge.
 *
 * <p>The work is planned once (what each column is to come to) and done by a folk the town can spare (TownJobs, the
 * "groundworks"): it walks to the plot and digs or lays a block a swing, with the sound and the dust of it. The piece goes
 * up when the plot is ready. [ground3] Nothing of it is done at once, seen or unseen, however long a hand is in coming
 * (only the tests' works are instant): a plot waits for its hand, as the builder waits for it.
 *
 * <p>Only what the world put there is ever moved: earth, rock, sand, what grows, water in a shallow hole. A column with
 * anything built in or beside it (a house, a fence, a field, a path, a street, a player's block, the villagers' own) is
 * left exactly as it is.
 *
 * <p>[organic] Nothing laid out of nothing: the earth cut off the high ground is the plot's spoil heap, and every block of
 * fill is a block of it, else a block of earth or rubble out of the town's stores, else a spit of earth borrowed off the
 * land just outside the plot (dug, as anybody digs it). With none of those a fill is left undone (the builder's footing
 * fills it). The tufts let back round the edge are the ones cleared off it, and the sapling set again is one the felled
 * tree's own leaves let fall (the rest of them, and their sticks, go to the stores).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class GroundCrew {

    private GroundCrew() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The town's works name (TownJobs). */
    public static final String WORKS = "groundworks";
    /** A block worked a swing, this many ticks apart. */
    static final int SWING = 8;
    /** No hand come to it, or none at it, for this long: done quickly. */
    static final long WAIT = 2400L;
    /** The most a column of the feathered edge is cut down or built up. */
    static final int MOST = 4;

    /** Blocks worked by a folk's hand, and done at once (unseen or unstaffed), since the start: for the tests and the log. */
    public static volatile long byHand, quickly;
    /** Trees felled whole, and saplings set again. */
    public static volatile long felled, replanted;
    /** [organic] Fill laid out of the spoil, the stores and earth borrowed off the land, and fill left undone for want of any. */
    public static volatile long fromSpoil, fromStores, borrowed, unfilled;

    /** [organic] What the stores give for a block of fill: earth, sand, gravel, rubble. */
    public static final java.util.function.Predicate<net.minecraft.world.item.ItemStack> FILL_STUFF = s -> s.isComponentsPatchEmpty()
        && (s.is(net.minecraft.world.item.Items.DIRT) || s.is(net.minecraft.world.item.Items.COARSE_DIRT)
        || s.is(net.minecraft.world.item.Items.COBBLESTONE) || s.is(net.minecraft.world.item.Items.COBBLED_DEEPSLATE)
        || s.is(net.minecraft.world.item.Items.GRAVEL) || s.is(net.minecraft.world.item.Items.SAND)
        || s.is(net.minecraft.world.item.Items.RED_SAND) || s.is(net.minecraft.world.item.Items.ANDESITE)
        || s.is(net.minecraft.world.item.Items.DIORITE) || s.is(net.minecraft.world.item.Items.GRANITE)
        || s.is(net.minecraft.world.item.Items.TUFF));

    enum Kind { FELL, CLEAR, CUT, FILL, DRESS, SNOW, PLANT }

    record Op(Kind kind, BlockPos pos, BlockState state) {}

    /** One plot's work. */
    public static final class Job {
        final UUID village;
        public final String key, what;
        final List<Op> ops;
        final BlockPos centre;
        final Set<Long> pad;
        public final int top;
        int next;
        final long made;
        long lastWork;
        public int byFolk, atOnce;
        /** [organic] Earth cut and not yet laid again (the plot's spoil heap), and plants cleared that may be let back. */
        int spoil, plantsCleared;
        public boolean done;
        /** [homes79] Which of the town's ground crews has it (its hand's works key): a plot to a hand, three plots at once at most. */
        int lane;
        /** [0.381.0] Hands running that had their whole turn and never got to it. */
        int missed;
        /** [0.383.0] The other hands' places in the work (a big plot has more than one), by hand; and is the lead builder at it? */
        final int[] at = new int[MATES];
        boolean leadAtIt;
        /** [0.383.0] Where outside the plot its last borrowed earth came from (ring, place on it), and when there was last none to be had. */
        int ring = -1, along;
        long noEarth = Long.MIN_VALUE / 2;
        /** [0.383.0] Times it has gone back over the holes it had no earth for. */
        int again;
        @Nullable Runnable then;

        Job(@Nullable UUID village, String key, String what, List<Op> ops, BlockPos centre, Set<Long> pad, int top, long now) {
            this.village = village;
            this.key = key;
            this.what = what;
            this.ops = ops;
            this.centre = centre;
            this.pad = pad;
            this.top = top;
            this.made = now;
            this.lastWork = now;
        }

        public int size() {
            return ops.size();
        }
    }

    private static final Map<String, Job> JOBS = new ConcurrentHashMap<>();

    /** [trees3] Tests: a tree felled whole by the crew, as it fells one in its way. */
    public static boolean fellForTests(ServerLevel level, @Nullable Villages.Village v, BlockPos foot) {
        return fell(level, v, foot, false);
    }

    /** Tests: this town's plots under way, and how much of each is left. */
    public static String statusForTests(UUID village) {
        StringBuilder sb = new StringBuilder();
        for (Job j : JOBS.values()) {
            if (!j.done && village.equals(j.village)) sb.append(sb.isEmpty() ? "" : "; ").append(j.what).append(' ').append(j.ops.size() - j.next).append(" of ")
                .append(j.ops.size()).append(" left, wants ").append(1 + mates(j));
        }
        return sb.toString();
    }

    public static void resetForTests() {
        JOBS.clear();
        byHand = 0;
        quickly = 0;
        felled = 0;
        replanted = 0;
        fromSpoil = fromStores = borrowed = unfilled = 0;
    }

    /** The plot's work under this key, or null. */
    @Nullable
    public static Job job(String key) {
        return JOBS.get(key);
    }

    /** Is there no work waiting under this key (none planned, or done)? */
    public static boolean ready(String key) {
        Job j = JOBS.get(key);
        return j == null || j.done;
    }

    /** Forget a key's work (done with: the piece is up). */
    public static void forget(String key) {
        JOBS.remove(key);
    }

    /** Is a plot's work waiting or under way anywhere near here (a second plan on top of it would fight it)? */
    public static boolean busyNear(BlockPos p, int r) {
        for (Job j : JOBS.values()) if (!j.done && j.centre.distManhattan(p) <= r) return true;
        return false;
    }

    // ------------------------------------------------------------------ the plan

    /**
     * Plan the work to bring a pad (its columns, as BlockPos.asLong(x, 0, z)) to the level {@code top} (the top of the
     * earth, the block stood on), its edge feathered out {@code ring} blocks, and start it: done at once if nobody can
     * see the plot or the town's works are instant (the tests); else waiting for a hand. {@code then} runs when the plot is
     * ready (now, if it is done at once). Returns the job (done, if there was nothing to do).
     */
    public static Job start(ServerLevel level, @Nullable Villages.Village v, String key, String what, Set<Long> pad, int top,
                            int ring, @Nullable Runnable then) {
        Job have = JOBS.get(key);
        if (have != null && !have.done) {
            if (then != null) have.then = then;
            return have;
        }
        Job j = plan(level, v, key, what, pad, top, ring);
        j.then = then;
        j.lane = lane(v == null ? null : v.id());
        JOBS.put(key, j);
        if (j.ops.isEmpty()) {
            finish(level, j);
            return j;
        }
        // [ground3] Never done at once because nobody is there to see it, nor because no hand came: a hand does it, or it waits.
        if (TownJobs.instantNow() || v == null) {
            allAtOnce(level, j, "at once");
        } else {
            LOG.info("[MCA-GROUND] {}: {} blocks of groundwork for {} at {}, waiting for a hand", v == null ? "-" : Villages.name(v.id()),
                j.ops.size(), what, j.centre.toShortString());
        }
        return j;
    }

    /** [homes79] How many plots a town digs at once, a hand to each. */
    static final int LANES = 3;

    /** The least busy of the town's ground crews: one hand did every plot in turn, walking between a house's and a hall's a block at a time. */
    private static int lane(@Nullable UUID village) {
        int[] n = new int[LANES];
        for (Job j : JOBS.values()) if (!j.done && java.util.Objects.equals(j.village, village)) n[j.lane]++;
        int best = 0;
        for (int i = 1; i < LANES; i++) if (n[i] < n[best]) best = i;
        return best;
    }

    /** [0.383.0] The most hands a plot has beside its first, and the blocks still to work that want another. */
    static final int MATES = 3, A_HAND = 150;
    /** [0.383.0] The least left of a layer that another hand is any use at. */
    static final int LAYER_LEAST = 12;

    /**
     * [0.383.0] The hands this plot can use beside its first: one for every hundred and fifty blocks still to work, and the builder
     * waiting on it. One hand did the ground for a block of flats, near six hundred blocks, in a day and a half of turns, with the
     * block's builder stood by it the while with the first load in its pack.
     */
    static int mates(Job j) {
        int left = j.ops.size() - j.next;
        return Math.min(MATES, Math.max(left / A_HAND, j.leadAtIt && left >= LAYER_LEAST ? 1 : 0));
    }

    /** [0.383.0] The works key of a plot's other hands (from nought). */
    static String works(Job j, int mate) {
        return works(j) + "+" + (mate + 1);
    }

    /** [0.383.0] Are these the works of a plot's second hand or a later one? */
    static boolean mateWorks(String works) {
        return works.startsWith(WORKS) && works.indexOf('+') > 0;
    }

    /** [0.383.0] One layer of the work: blocks that may be done in any order. */
    private static boolean sameLayer(Op a, Op b) {
        return a.kind() == b.kind() && (a.kind() != Kind.CUT && a.kind() != Kind.FILL || a.pos().getY() == b.pos().getY());
    }

    /**
     * [0.383.0] The block another hand is at: in the layer the first hand is at (never the next one down before this is off, nor the
     * earth over an unfilled hole), its share of what is left of it, and on from there. Minus one: the layer is as good as done.
     */
    static int mateAt(ServerLevel level, Job j, int mate, int mates) {
        if (j.next >= j.ops.size()) return -1;
        Op first = j.ops.get(j.next);
        int end = j.next + 1;
        while (end < j.ops.size() && sameLayer(first, j.ops.get(end))) end++;
        if (end - j.next < LAYER_LEAST) return -1;
        int i = j.at[mate];
        if (i <= j.next || i >= end) i = j.next + Math.max(1, (end - j.next) * (mate + 1) / (mates + 1));
        for (; i < end; i++) if (wanted(level, j.ops.get(i)) && !others(j, mate, i)) return j.at[mate] = i;
        // Its share is done: back over the layer from the far side of the first hand's.
        for (i = end - 1; i > j.next + 2; i--) if (wanted(level, j.ops.get(i)) && !others(j, mate, i)) return j.at[mate] = i;
        return -1;
    }

    private static boolean others(Job j, int mate, int i) {
        for (int m = 0; m < MATES; m++) if (m != mate && j.at[m] == i) return true;
        return false;
    }

    /** A plot's works key (TownJobs). */
    static String works(Job j) {
        return j.lane == 0 ? WORKS : WORKS + "/" + j.lane;
    }

    /** The work planned for a pad, not yet begun (see {@link #start}). */
    static Job plan(ServerLevel level, @Nullable Villages.Village v, String key, String what, Set<Long> pad, int top, int ring) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long c : pad) {
            int x = BlockPos.getX(c), z = BlockPos.getZ(c);
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z);
        }
        BlockPos centre = new BlockPos((x0 + x1) / 2, top + 1, (z0 + z1) / 2);
        // The columns read: the pad, its ring, and a band beyond for the land's soil.
        Map<Long, Col> cols = new LinkedHashMap<>();
        for (int x = x0 - ring - 4; x <= x1 + ring + 4; x++) {
            for (int z = z0 - ring - 4; z <= z1 + ring + 4; z++) cols.put(BlockPos.asLong(x, 0, z), read(level, v, x, z, top));
        }
        Block surface = landSurface(cols, pad, x0, z0, x1, z1, ring);
        boolean snowy = snowy(cols, pad, x0, z0, x1, z1, ring);
        // What each column is to come to: the pad to the level; the ring a block nearer the land at each step out.
        Map<Long, Integer> target = new HashMap<>();
        for (long c : pad) target.put(c, top);
        for (int d = 1; d <= ring; d++) {
            for (int x = x0 - d; x <= x1 + d; x++) {
                for (int z = z0 - d; z <= z1 + d; z++) {
                    if (Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1)) != d) continue;
                    long k = BlockPos.asLong(x, 0, z);
                    Col col = cols.get(k);
                    if (col == null || !col.workable) { if (col != null) target.put(k, col.ground); continue; }
                    int lo = Integer.MIN_VALUE, hi = Integer.MAX_VALUE;
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                        Integer t = target.get(BlockPos.asLong(x + dx, 0, z + dz));
                        int nd = Math.max(Math.max(x0 - (x + dx), (x + dx) - x1), Math.max(z0 - (z + dz), (z + dz) - z1));
                        if (t == null || nd >= d) continue;
                        lo = Math.max(lo, t - 1);
                        hi = Math.min(hi, t + 1);
                    }
                    if (lo == Integer.MIN_VALUE) { target.put(k, col.ground); continue; }
                    if (lo > hi) { int m = (lo + hi) / 2; lo = m; hi = m; }
                    int t = Math.max(lo, Math.min(hi, col.ground));
                    t = Math.max(col.ground - MOST, Math.min(col.ground + MOST, t));
                    target.put(k, t);
                }
            }
        }
        List<Op> fells = new ArrayList<>(), work = new ArrayList<>(), finish = new ArrayList<>();
        Set<Long> treesSeen = new HashSet<>();
        for (Map.Entry<Long, Integer> e : target.entrySet()) {
            long k = e.getKey();
            Col col = cols.get(k);
            if (col == null || !col.workable) continue;
            int x = BlockPos.getX(k), z = BlockPos.getZ(k), t = e.getValue();
            boolean onPad = pad.contains(k);
            for (BlockPos log : col.logs) {
                BlockPos foot = treeFoot(level, log);
                if (treesSeen.add(foot.asLong())) fells.add(new Op(Kind.FELL, foot, Blocks.AIR.defaultBlockState()));
            }
            Block own = col.soil != null ? col.soil : surface;
            BlockState top0 = own.defaultBlockState();
            if (col.plants) work.add(new Op(Kind.CLEAR, new BlockPos(x, col.ground + 1, z), Blocks.AIR.defaultBlockState()));
            if (onPad && t > col.ground + 3) t = col.ground + 3;            // deeper than that, the builder's footing fills it
            if (t < col.ground - 6) continue;                                // a hillside, not a hump: left to the plan
            if (t < col.ground) {
                for (int y = col.ground; y > t; y--) work.add(new Op(Kind.CUT, new BlockPos(x, y, z), Blocks.AIR.defaultBlockState()));
                work.add(new Op(Kind.DRESS, new BlockPos(x, t, z), top0));
            } else if (t > col.ground) {
                int from = col.wetFloor != Integer.MIN_VALUE ? col.wetFloor + 1 : col.ground + 1;
                for (int y = from; y < t; y++) work.add(new Op(Kind.FILL, new BlockPos(x, y, z), Terraform.under(surface, t - y)));
                work.add(new Op(Kind.FILL, new BlockPos(x, t, z), top0));
            } else if (col.wetFloor != Integer.MIN_VALUE) {
                for (int y = col.wetFloor + 1; y < t; y++) work.add(new Op(Kind.FILL, new BlockPos(x, y, z), Terraform.under(surface, t - y)));
                work.add(new Op(Kind.FILL, new BlockPos(x, t, z), top0));
            } else if (col.scar) {
                work.add(new Op(Kind.DRESS, new BlockPos(x, t, z), top0));
            }
            if (snowy) finish.add(new Op(Kind.SNOW, new BlockPos(x, t + 1, z), Blocks.SNOW.defaultBlockState()));
            if (!onPad && !snowy && own == Blocks.GRASS_BLOCK) {
                int h = Math.floorMod(x * 734287 + z * 912931 + top, 29);
                int dist = Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1));
                if (dist >= 2 && h < 4) finish.add(new Op(Kind.PLANT, new BlockPos(x, t + 1, z), Blocks.SHORT_GRASS.defaultBlockState()));
                else if (dist >= 2 && h == 5) finish.add(new Op(Kind.PLANT, new BlockPos(x, t + 1, z),
                    (Math.floorMod(x + z, 2) == 0 ? Blocks.DANDELION : Blocks.POPPY).defaultBlockState()));
            }
        }
        // Felled first, then the cuts and fills column by column (high ground off before low ground filled, so a
        // hand at work is never stood in a hole), the tops dressed, the snow and the grass let back last.
        work.sort((a, b) -> {
            int ka = a.kind() == Kind.CLEAR ? 0 : a.kind() == Kind.CUT ? 1 : a.kind() == Kind.FILL ? 2 : 3;
            int kb = b.kind() == Kind.CLEAR ? 0 : b.kind() == Kind.CUT ? 1 : b.kind() == Kind.FILL ? 2 : 3;
            if (ka != kb) return Integer.compare(ka, kb);
            if (ka == 1 && a.pos().getY() != b.pos().getY()) return Integer.compare(b.pos().getY(), a.pos().getY());
            if (ka == 2 && a.pos().getY() != b.pos().getY()) return Integer.compare(a.pos().getY(), b.pos().getY());
            return Long.compare(BlockPos.asLong(a.pos().getX(), 0, a.pos().getZ()), BlockPos.asLong(b.pos().getX(), 0, b.pos().getZ()));
        });
        List<Op> all = new ArrayList<>(fells);
        all.addAll(work);
        all.addAll(finish);
        return new Job(v == null ? null : v.id(), key, what, all, centre, pad, top, level.getGameTime());
    }

    /** One column, as read for the plan. */
    static final class Col {
        int ground;
        int wetFloor = Integer.MIN_VALUE;
        boolean workable, plants, scar, snowCap;
        @Nullable Block soil;
        final List<BlockPos> logs = new ArrayList<>();
    }

    private static Col read(ServerLevel level, @Nullable Villages.Village v, int x, int z, int top) {
        Col c = new Col();
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) { c.ground = top; return c; }
        int g = Terraform.groundY(level, x, z);
        c.ground = g;
        BlockState at = level.getBlockState(new BlockPos(x, g, z));
        if (!at.getFluidState().isEmpty()) {
            // A shallow hole of water (or lava): its floor, filled up from (deep water is left as it is).
            int f = g - 1;
            while (f > g - 4 && !level.getFluidState(new BlockPos(x, f, z)).isEmpty()) f--;
            if (!level.getFluidState(new BlockPos(x, f, z)).isEmpty()) return c;
            c.wetFloor = f;
            c.ground = f;
        }
        BlockState onTop = level.getBlockState(new BlockPos(x, g + 1, z));
        // A path, a field, a gravelled street: left as they are.
        if (onTop.is(Blocks.DIRT_PATH) || onTop.is(Blocks.FARMLAND) || at.is(Blocks.GRAVEL)) return c;
        c.snowCap = onTop.is(Blocks.SNOW);
        if (PlayerBlocks.placed(level, new BlockPos(x, g, z))) return c;
        if (v != null && CivicSites.theirs(level, v, new BlockPos(x, g, z), at)) return c;
        // Nothing built in the column from a little under its top to well over it, nor right beside it.
        for (int y = g - 1; y <= g + 8; y++) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(p);
            if (s.isAir()) continue;
            if (y > g && tree(level, p, s)) {
                if (s.is(BlockTags.LOGS)) c.logs.add(p.immutable());
                else { BlockPos log = logOf(level, p); if (log != null) c.logs.add(log); }   // a tree's crown over it
                continue;
            }
            if (y > g && (s.is(BlockTags.LEAVES))) continue;
            if (!Terraform.natural(s) || PlayerBlocks.placed(level, p)) return c;
            if (y > g && Terraform.growth(s)) c.plants = true;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int y = g - 1; y <= g + 3; y++) {
                BlockPos p = new BlockPos(x, y, z).relative(d);
                if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;
                BlockState s = level.getBlockState(p);
                if (!s.getFluidState().isEmpty()) return c;              // never opened to water or lava beside it
                if (s.isAir() || Terraform.natural(s) || s.is(BlockTags.LEAVES) || s.is(Blocks.DIRT_PATH)) continue;
                if (s.is(BlockTags.LOGS) && tree(level, p, s)) continue;
                return c;
            }
        }
        byte t = Terraform.topOf(at);
        Block topBlock = at.getBlock();
        if (t != 0 && t != Terraform.ROCK && at.getFluidState().isEmpty()) c.soil = Terraform.top(t);
        if (topBlock == Blocks.SNOW_BLOCK) c.soil = Blocks.SNOW_BLOCK;
        c.scar = topBlock == Blocks.DIRT || topBlock == Blocks.ROOTED_DIRT;
        if (c.scar) c.soil = null;
        c.workable = true;
        return c;
    }

    /** A tree's log or leaf (what the world grew: a log with nothing built beside it, leaves not set by anybody). */
    static boolean tree(ServerLevel level, BlockPos p, BlockState s) {
        if (s.is(BlockTags.LEAVES)) return !s.hasProperty(LeavesBlock.PERSISTENT) || !s.getValue(LeavesBlock.PERSISTENT);
        if (!s.is(BlockTags.LOGS) || !Terraform.growth(s) || PlayerBlocks.placed(level, p)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = level.getBlockState(p.relative(d));
            if (!n.isAir() && !Terraform.natural(n) && !n.is(BlockTags.LEAVES)) return false;
        }
        return true;
    }

    /** The nearest log of the tree a leaf belongs to (through its leaves, within their reach), or null. */
    @Nullable
    private static BlockPos logOf(ServerLevel level, BlockPos leaf) {
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        Map<BlockPos, Integer> d = new HashMap<>();
        q.add(leaf);
        d.put(leaf, 0);
        while (!q.isEmpty()) {
            BlockPos p = q.poll();
            int k = d.get(p);
            if (k >= 6) continue;
            for (Direction dir : Direction.values()) {
                BlockPos n = p.relative(dir);
                if (d.containsKey(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.is(BlockTags.LOGS) && tree(level, n, s)) return n.immutable();
                if (!s.is(BlockTags.LEAVES) || !tree(level, n, s)) continue;
                d.put(n.immutable(), k + 1);
                q.add(n.immutable());
            }
        }
        return null;
    }

    /** The lowest log of the trunk this log is part of. */
    static BlockPos treeFoot(ServerLevel level, BlockPos log) {
        BlockPos p = log;
        while (level.getBlockState(p.below()).is(BlockTags.LOGS)) p = p.below();
        return p.immutable();
    }

    /** The soil the land round the plot is topped with, most of it (grass, sand, podzol, snow...). */
    private static Block landSurface(Map<Long, Col> cols, Set<Long> pad, int x0, int z0, int x1, int z1, int ring) {
        Map<Block, Integer> n = new HashMap<>();
        for (Map.Entry<Long, Col> e : cols.entrySet()) {
            Col c = e.getValue();
            if (c.soil == null) continue;
            n.merge(c.soil, 1, Integer::sum);
        }
        Block best = Blocks.GRASS_BLOCK;
        int most = 0;
        for (Map.Entry<Block, Integer> e : n.entrySet()) if (e.getValue() > most) { most = e.getValue(); best = e.getKey(); }
        return best;
    }

    /** Is the land round about lying under snow (so the worked ground is left snowed over too)? */
    private static boolean snowy(Map<Long, Col> cols, Set<Long> pad, int x0, int z0, int x1, int z1, int ring) {
        int snow = 0, all = 0;
        for (Map.Entry<Long, Col> e : cols.entrySet()) {
            Col c = e.getValue();
            if (!c.workable) continue;
            all++;
            if (c.soil == Blocks.SNOW_BLOCK || c.snowCap) snow++;
        }
        return all > 0 && snow * 2 > all;
    }

    // ------------------------------------------------------------------ the work

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (JOBS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        // [0.382.0] By the world's age, as the swings are (Turns): by the server's own ticks the two never met in a world loaded on an
        // odd tick, and no ground was dug in it till it was loaded again. A real town built no house for three days.
        if (server.overworld().getGameTime() % 2 != 0) return;
        com.jrpetty.mcassistant.Guard.run("groundworks", () -> {
            for (Job j : new ArrayList<>(JOBS.values())) {
                if (j.done) continue;
                ServerLevel level = server.overworld();
                for (ServerLevel l : server.getAllLevels()) {
                    Villages.Village v = j.village == null ? null : Villages.get(j.village);
                    if (v != null && v.dim().equals(l.dimension())) level = l;
                }
                work(level, j);
            }
        });
    }

    /** One look at a plot's work: a block by a hand that is there, or the lot at once if nobody can see or nobody comes. */
    static void work(ServerLevel level, Job j) {
        long now = level.getGameTime();
        Villages.Village v = j.village == null ? null : Villages.get(j.village);
        if (v == null) { JOBS.remove(j.key); return; }
        if (!Arrived.at(level, j.centre)) return;
        if (TownJobs.instantNow()) { allAtOnce(level, j, "at once"); return; }   // the tests' works done at once
        if (now % SWING != 0) return;
        // Skip what needs no doing (somebody laid it since), so a hand is never sent to stand at nothing.
        while (j.next < j.ops.size() && !wanted(level, j.ops.get(j.next))) j.next++;
        if (j.next >= j.ops.size() && !again(level, j)) { finish(level, j); return; }
        for (int m = 0, mates = mates(j); m < mates; m++) {                      // [0.383.0] a big plot's other hands
            int i = mateAt(level, j, m, mates);
            if (i < 0) continue;
            Op its = j.ops.get(i);
            if (!TownJobs.atWork(level, v, works(j, m), its.pos(), "making the ground ready for " + j.what)) continue;
            dig(level, v, j, its, TownJobs.handAt(level, v.id(), works(j, m)), now);
            j.at[m] = i + 1;
        }
        Op op = j.ops.get(j.next);
        if (!TownJobs.atWork(level, v, works(j), op.pos(), "making the ground ready for " + j.what)) return;
        dig(level, v, j, op, TownJobs.handAt(level, v.id(), works(j)), now);
        j.next++;
        j.missed = 0;
        if (j.next >= j.ops.size() && !again(level, j)) finish(level, j);
    }

    /**
     * [0.383.0] The plot gone over, but for holes there was no earth for: gone back to, twice at most, and their tops dressed after
     * (its spoil is all cut by then, and the stores and the land round it have had time). True if there is more to do.
     */
    private static boolean again(ServerLevel level, Job j) {
        if (j.again >= 2) return false;
        j.again++;
        Set<Long> holes = new HashSet<>();
        List<Op> more = new ArrayList<>();
        for (Op o : j.ops) {
            if (o.kind() != Kind.FILL || !Arrived.at(level, o.pos()) || !wanted(level, o)) continue;
            holes.add(BlockPos.asLong(o.pos().getX(), 0, o.pos().getZ()));
            more.add(o);
        }
        // [camp419] And the tops that came out bare: grass laid with a block still over it for a while goes back to dirt, and was left so.
        for (Op o : List.copyOf(j.ops)) {
            if (o.kind() != Kind.DRESS && o.kind() != Kind.FILL || !o.state().is(Blocks.GRASS_BLOCK) || !Arrived.at(level, o.pos())) continue;
            if (level.getBlockState(o.pos()).is(Blocks.DIRT) && !level.getBlockState(o.pos().above()).isSolidRender(level, o.pos().above())
                    && !holes.contains(BlockPos.asLong(o.pos().getX(), 0, o.pos().getZ()))) more.add(new Op(Kind.DRESS, o.pos(), o.state()));
        }
        if (more.isEmpty()) return false;
        for (Op o : j.ops) {
            if ((o.kind() == Kind.DRESS || o.kind() == Kind.SNOW) && holes.contains(BlockPos.asLong(o.pos().getX(), 0, o.pos().getZ()))) more.add(o);
        }
        LOG.info("[MCA-GROUND] back over {} holes there was no earth for and {} pieces in all, for {} at {}", holes.size(), more.size(), j.what, j.centre.toShortString());
        j.ops.clear();
        j.ops.addAll(more);
        j.next = 0;
        java.util.Arrays.fill(j.at, 0);
        j.noEarth = Long.MIN_VALUE / 2;
        return true;
    }

    /** A block of the plot worked by a hand that is there. */
    private static void dig(ServerLevel level, Villages.Village v, Job j, Op op, @Nullable VillageFolkEntity hand, long now) {
        if (hand != null && HomeBuilders.is(hand)) Villages.leadProgress(v.id(), hand.getUUID(), now);   // [homes79] its building begun
        if (apply(level, v, j, op, true)) {
            j.byFolk++;
            byHand++;
        }
        if (hand != null) {
            hand.getLookControl().setLookAt(op.pos().getX() + 0.5, op.pos().getY() + 0.5, op.pos().getZ() + 0.5);
            hand.brain("digging and filling the ground for " + j.what);
        }
        j.lastWork = now;
    }

    /** The rest of a plot's work, done in one go. */
    static void allAtOnce(ServerLevel level, Job j, String why) {
        Villages.Village v = j.village == null ? null : Villages.get(j.village);
        int n = 0;
        do {
            for (; j.next < j.ops.size(); j.next++) if (apply(level, v, j, j.ops.get(j.next), false)) n++;
        } while (again(level, j));                                               // [0.383.0]
        j.atOnce += n;
        quickly += n;
        if (n > 0) LOG.info("[MCA-GROUND] {}: the ground for {} at {} made ready at once ({}): {} blocks",
            v == null ? "-" : Villages.name(v.id()), j.what, j.centre.toShortString(), why, n);
        finish(level, j);
    }

    private static void finish(ServerLevel level, Job j) {
        if (j.done) return;
        j.done = true;
        Villages.Village v = j.village == null ? null : Villages.get(j.village);
        if (v != null && j.byFolk + j.atOnce > 0) {
            // [news429] Not for a home's plot: the house going up on it is the news, and the ground of every one of them was told as well.
            if (!j.what.startsWith("a new house")) Villages.tell(v.id(), level.getDayTime() / 24000L, "a plot was cleared and levelled for " + j.what
                + (j.byFolk > 0 ? ", dug by hand" : ""));
            LOG.info("[MCA-GROUND] {}: the ground for {} is ready ({} blocks by hand, {} at once)", Villages.name(v.id()), j.what,
                j.byFolk, j.atOnce);
        }
        Runnable then = j.then;
        j.then = null;
        if (then != null) com.jrpetty.mcassistant.Guard.run("groundworks done", then);
    }

    /** Does this block of the work still want doing (and may it be done: nothing built there since)? */
    private static boolean wanted(ServerLevel level, Op op) {
        BlockState s = level.getBlockState(op.pos());
        return switch (op.kind()) {
            case FELL -> s.is(BlockTags.LOGS) && tree(level, op.pos(), s);
            case CLEAR -> plantAt(level, op.pos()) != null;
            case CUT -> !s.isAir() && Terraform.natural(s) && !PlayerBlocks.placed(level, op.pos());
            case FILL -> (s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty()) && !s.equals(op.state());
            case DRESS -> !s.equals(op.state()) && Terraform.natural(s) && !s.isAir() && s.getFluidState().isEmpty();
            case SNOW, PLANT -> s.isAir() && level.getBlockState(op.pos().below()).isFaceSturdy(level, op.pos().below(), Direction.UP);
        };
    }

    /** Work one block. True if anything was changed. */
    static boolean apply(ServerLevel level, @Nullable Villages.Village v, Op op, boolean seen) {
        return apply(level, v, null, op, seen);
    }

    /** As apply, keeping the job's spoil heap ([organic]: the fill paid out of what was cut, the stores, or borrowed earth). */
    static boolean apply(ServerLevel level, @Nullable Villages.Village v, @Nullable Job j, Op op, boolean seen) {
        if (!Arrived.at(level, op.pos()) || !wanted(level, op)) return false;
        if (op.kind() == Kind.FILL && !payFill(level, v, j, op.pos())) {
            unfilled++;
            return false;
        }
        if (op.kind() == Kind.PLANT) {
            // [organic] Only the tufts and flowers cleared off this plot are let back, never grown out of nothing.
            if (j == null || j.plantsCleared <= 0) return false;
            j.plantsCleared--;
        }
        BlockPos p = op.pos();
        BlockState was = level.getBlockState(p);
        int quiet = Block.UPDATE_CLIENTS;
        switch (op.kind()) {
            case FELL -> { return fell(level, v, p, seen); }
            case CLEAR -> {
                BlockPos q = plantAt(level, p);
                if (q == null) return false;
                BlockState plant = level.getBlockState(q);
                if (plant.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                    BlockPos other = plant.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? q.above() : q.below();
                    if (level.getBlockState(other).is(plant.getBlock())) level.setBlock(other, Blocks.AIR.defaultBlockState(), quiet);
                }
                level.setBlock(q, Blocks.AIR.defaultBlockState(), quiet);
                if (seen) level.levelEvent(2001, q, Block.getId(plant));
                if (j != null) j.plantsCleared++;                                 // [organic] kept to set back round the edge
            }
            case CUT -> {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                if (seen) level.levelEvent(2001, p, Block.getId(was));
                if (j != null && Terraform.earth(was)) j.spoil++;                 // [organic] onto the plot's spoil heap
                else if (v != null && was.getBlock().asItem() != net.minecraft.world.item.Items.AIR && was.getFluidState().isEmpty()) {
                    TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new net.minecraft.world.item.ItemStack(dug(was))));
                }
            }
            case FILL -> {
                Mint.placed("GroundCrew fill", true);                              // [organic] paid (payFill)
                level.setBlock(p, op.state(), Block.UPDATE_ALL);
                if (seen) {
                    level.playSound(null, p, op.state().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
                    level.levelEvent(2001, p, Block.getId(op.state()));
                }
            }
            case DRESS -> {
                level.setBlock(p, op.state(), Block.UPDATE_ALL);
                if (seen) level.playSound(null, p, op.state().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6F, 1.0F);
            }
            case SNOW, PLANT -> level.setBlock(p, op.state(), Block.UPDATE_ALL);
        }
        return true;
    }

    /** [organic] What a block cut out of the ground gives (stone its cobble, grass its dirt), as a pick or a spade gets it. */
    private static net.minecraft.world.item.Item dug(BlockState was) {
        if (was.is(Blocks.STONE)) return net.minecraft.world.item.Items.COBBLESTONE;
        if (was.is(Blocks.DEEPSLATE)) return net.minecraft.world.item.Items.COBBLED_DEEPSLATE;
        if (was.is(Blocks.GRASS_BLOCK) || was.is(Blocks.MYCELIUM) || was.is(Blocks.PODZOL) || was.is(Blocks.DIRT_PATH)
            || was.is(Blocks.FARMLAND)) return net.minecraft.world.item.Items.DIRT;
        return was.getBlock().asItem();
    }

    /**
     * [organic] A block of fill paid for: out of the plot's spoil heap, else a block of earth or rubble out of the town's
     * stores, else a spit of earth dug off the land just outside the plot (borrowed). False if there was none to be had.
     */
    static boolean payFill(ServerLevel level, @Nullable Villages.Village v, @Nullable Job j, BlockPos at) {
        if (j != null && j.spoil > 0) {
            j.spoil--;
            fromSpoil++;
            return true;
        }
        if (v != null && TownWork.take(level, v, FILL_STUFF, 1)) {
            fromStores++;
            return true;
        }
        if (borrow(level, j, at)) {
            borrowed++;
            return true;
        }
        return false;
    }

    /** [organic] One block of earth dug off the land a little way outside the plot (its top dressed back as it was): the
     *  natural ground's top block taken, the soil under it laid over as its new top. False if there was nowhere to dig. */
    private static boolean borrow(ServerLevel level, @Nullable Job j, BlockPos near) {
        BlockPos c = j == null ? near : j.centre;
        int r0 = 8;
        if (j != null) {
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
            for (long k : j.pad) {
                x0 = Math.min(x0, BlockPos.getX(k)); x1 = Math.max(x1, BlockPos.getX(k));
                z0 = Math.min(z0, BlockPos.getZ(k)); z1 = Math.max(z1, BlockPos.getZ(k));
            }
            r0 = Math.max(x1 - x0, z1 - z0) / 2 + 8;
        }
        // [0.383.0] On from where the last came from, and only a column no lower than those beside it: the land goes down evenly, a
        // spit at a time, over the whole of the ground round about. (It began again at the same corner for every block, and dug a pit
        // there as deep as the earth went; and with the six rings nearest used up or the town's own, the rest of the plot's holes
        // were left as they were.)
        long now = level.getGameTime();
        if (j != null && now - j.noEarth >= 0 && now - j.noEarth < NO_EARTH) return false;
        int first = j == null || j.ring < r0 ? r0 : j.ring, from = j == null || j.ring < r0 ? 0 : j.along;
        for (int lap = 0; lap < 2; lap++) {
            for (int r = lap == 0 ? first : r0; r <= (lap == 0 ? r0 + WIDE : first); r++) {
                for (int i = lap == 0 && r == first ? from : 0; i < 8 * r; i++) {
                    if (!spit(level, j, c, r, i)) continue;
                    if (j != null) { j.ring = r; j.along = i + 1; }
                    return true;
                }
            }
            if (first == r0 && from == 0) break;
        }
        if (j != null) j.noEarth = now;
        return false;
    }

    /** [0.383.0] How far out over the plot's own margin earth is borrowed from, and how long none to be had is taken for the answer. */
    private static final int WIDE = 24;
    private static final long NO_EARTH = 400L;

    /** A spit of earth taken at this place on this ring round the plot, if it may be. */
    private static boolean spit(ServerLevel level, @Nullable Job j, BlockPos c, int r, int i) {
        int dx, dz, s = i % (2 * r), side = i / (2 * r);
        switch (side) {
            case 0 -> { dx = -r + s; dz = -r; }
            case 1 -> { dx = r; dz = -r + s; }
            case 2 -> { dx = r - s; dz = r; }
            default -> { dx = -r; dz = r - s; }
        }
        int x = c.getX() + dx, z = c.getZ() + dz;
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
        int g = Terraform.groundY(level, x, z);
        if (Math.abs(g - c.getY()) > 6) return false;
        BlockPos top = new BlockPos(x, g, z), under = top.below();
        BlockState ts = level.getBlockState(top), us = level.getBlockState(under);
        if (!Terraform.earth(ts) || !Terraform.natural(ts) || PlayerBlocks.placed(level, top)) return false;
        if (!Terraform.earth(us) || !Terraform.natural(us)) return false;
        if (!level.getBlockState(top.above()).isAir() && !Terraform.growth(level.getBlockState(top.above()))) return false;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            int nx = x + d.getStepX(), nz = z + d.getStepZ();
            if (level.getChunkSource().getChunkNow(nx >> 4, nz >> 4) == null || Terraform.groundY(level, nx, nz) > g) return false;
            if (!level.getFluidState(new BlockPos(nx, g, nz)).isEmpty()) return false;             // (nor let a pond out)
        }
        if (busyNear(new BlockPos(x, c.getY(), z), 3) && (j == null || !j.centre.equals(c))) return false;
        Villages.Village town = TownBlocks.townAt(level, top);
        if (town != null && TownBlocks.zone(level, town, top) != TownBlocks.Zone.OPEN) return false;
        if (!level.getBlockState(top.above()).isAir()) level.setBlock(top.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(under, ts, Block.UPDATE_ALL);                          // the top dressed back over the soil under it
        return true;
    }

    /** A plant on the ground at or a block or two over this spot, or null. */
    @Nullable
    private static BlockPos plantAt(ServerLevel level, BlockPos p) {
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos q = p.above(dy);
            BlockState s = level.getBlockState(q);
            if (s.isAir() || !s.getFluidState().isEmpty()) continue;
            if (Terraform.growth(s) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES)) return q;
        }
        return null;
    }

    /**
     * A tree felled whole: every log of its trunk and branches and every leaf it grew (none left hanging), the logs into
     * the town's stores, and a sapling of it set again nearby where one fits. True if it was felled.
     */
    static boolean fell(ServerLevel level, @Nullable Villages.Village v, BlockPos foot, boolean seen) {
        Set<BlockPos> logs = new HashSet<>(), leaves = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(foot);
        logs.add(foot);
        while (!q.isEmpty() && logs.size() < 160) {
            BlockPos p = q.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = p.offset(dx, dy, dz);
                if (logs.contains(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.is(BlockTags.LOGS) && tree(level, n, s)) { logs.add(n.immutable()); q.add(n.immutable()); }
            }
        }
        // The leaves it grew: those reached through leaves from its logs, within the leaves' own reach of a log.
        ArrayDeque<BlockPos> lq = new ArrayDeque<>();
        Map<BlockPos, Integer> dist = new HashMap<>();
        for (BlockPos l : logs) { lq.add(l); dist.put(l, 0); }
        while (!lq.isEmpty() && leaves.size() < 900) {
            BlockPos p = lq.poll();
            int d = dist.get(p);
            if (d >= 6) continue;
            for (Direction dir : Direction.values()) {
                BlockPos n = p.relative(dir);
                if (dist.containsKey(n)) continue;
                BlockState s = level.getBlockState(n);
                if (!s.is(BlockTags.LEAVES) || !tree(level, n, s)) continue;
                dist.put(n.immutable(), d + 1);
                leaves.add(n.immutable());
                lq.add(n.immutable());
            }
        }
        Block logBlock = level.getBlockState(foot).getBlock();
        // [organic] What the leaves let fall as they come down, as they would rotting: [trees3] each leaf's own loot (the
        // game's table: a sapling of its kind now and then, a stick or two, off an oak an apple). The sapling set again is
        // one of these, never out of nothing.
        List<ItemStack> fall = new ArrayList<>();
        for (BlockPos l : leaves) fall.addAll(Block.getDrops(level.getBlockState(l), level, l, null));
        for (BlockPos l : leaves) level.setBlock(l, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        int i = 0;
        for (BlockPos l : logs) {
            if (seen && i++ % 3 == 0) level.levelEvent(2001, l, Block.getId(level.getBlockState(l)));
            level.setBlock(l, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // Leaves of its neighbours that hung on through it, now cut off from any log: taken down too (they would only rot
        // where they hang, and never fall).
        int orphans = 0;
        for (BlockPos q2 : BlockPos.betweenClosed(foot.offset(-8, -2, -8), foot.offset(8, 12, 8))) {
            BlockState s2 = level.getBlockState(q2);
            if (!s2.is(BlockTags.LEAVES) || !tree(level, q2, s2) || logOf(level, q2) != null) continue;
            level.setBlock(q2, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            orphans++;
        }
        if (v != null && logBlock.asItem() != net.minecraft.world.item.Items.AIR) {
            for (int left = logs.size(); left > 0; left -= 64) {
                TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(logBlock.asItem(), Math.min(64, left))));
            }
        }
        felled++;
        Block kind = saplingFor(logBlock);
        ItemStack seedling = ItemStack.EMPTY;                                  // the sapling to set again: its own kind first
        for (ItemStack d : fall) if (!d.isEmpty() && d.is(ItemTags.SAPLINGS) && (seedling.isEmpty() || kind != null && d.is(kind.asItem()))) seedling = d;
        Block sapling = seedling.isEmpty() ? null : Block.byItem(seedling.getItem());
        if (v != null) TownTrees.credit(v.id(), TownTrees.saplings(fall));
        if (sapling != null && sapling != Blocks.AIR) {
            // Set again a few blocks off, where it has grass under it, room over it and nothing near it.
            outer:
            for (int r = 5; r <= 9; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r || Math.floorMod(dx * 7 + dz * 3, 4) != 0) continue;
                        int x = foot.getX() + dx, z = foot.getZ() + dz;
                        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || busyNear(new BlockPos(x, foot.getY(), z), 6)) continue;
                        int g = Terraform.groundY(level, x, z);
                        BlockPos at = new BlockPos(x, g + 1, z);
                        BlockState under = level.getBlockState(at.below());
                        if (!(under.is(Blocks.GRASS_BLOCK) || under.is(Blocks.DIRT) || under.is(Blocks.PODZOL) || under.is(Blocks.COARSE_DIRT))) continue;
                        if (!level.getBlockState(at).isAir() && !level.getBlockState(at).canBeReplaced()) continue;
                        // [tidy6] Never in the town or a street of its plan: a tree felled off the plain came back as a sapling in
                        // tomorrow's street or on a lot. Then the sapling goes into the stores with the rest of the fall.
                        if (Woods.noStumpHere(level, at)) continue;
                        boolean clear = true;
                        for (BlockPos c : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 5, 2))) {
                            BlockState s = level.getBlockState(c);
                            if (!s.isAir() && !Terraform.natural(s)) { clear = false; break; }
                        }
                        if (!clear) continue;
                        level.setBlock(at, sapling.defaultBlockState(), Block.UPDATE_ALL);
                        replanted++;
                        seedling.shrink(1);                                    // [organic] one the leaves let fall
                        break outer;
                    }
                }
            }
        }
        if (v != null) {                                                      // [organic] the rest of the fall, to the stores
            for (ItemStack d : fall) if (!d.isEmpty()) TownWork.give(level, v, Mint.make(Mint.Reason.DROP, d));
        }
        return true;
    }

    @Nullable
    private static Block saplingFor(Block log) {
        String name = BuiltInRegistries.BLOCK.getKey(log).getPath();
        if (name.startsWith("oak")) return Blocks.OAK_SAPLING;
        if (name.startsWith("spruce")) return Blocks.SPRUCE_SAPLING;
        if (name.startsWith("birch")) return Blocks.BIRCH_SAPLING;
        if (name.startsWith("jungle")) return Blocks.JUNGLE_SAPLING;
        if (name.startsWith("acacia")) return Blocks.ACACIA_SAPLING;
        if (name.startsWith("dark_oak")) return Blocks.DARK_OAK_SAPLING;
        if (name.startsWith("cherry")) return Blocks.CHERRY_SAPLING;
        return null;
    }

    // ------------------------------------------------------------------ operators' staging

    /**
     * Operators only, for staging and the pictures: {@code /village groundworks} lists the plots being made ready;
     * {@code /village groundworks lot <project>} has the nearest town choose its lot for a building and make it ready (as
     * its builder would before raising it).
     */
    @SubscribeEvent
    public static void onRegisterCommands(net.neoforged.neoforge.event.RegisterCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("village").then(
            net.minecraft.commands.Commands.literal("groundworks").requires(src -> src.hasPermission(2))
                .executes(ctx -> {
                    for (Job j : JOBS.values()) {
                        String line = j.key + " (" + j.what + ") at " + j.centre.toShortString() + ": " + j.next + "/" + j.ops.size()
                            + (j.done ? " done" : "") + ", " + j.byFolk + " by hand, " + j.atOnce + " at once";
                        ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
                    }
                    return JOBS.size();
                })
                .then(net.minecraft.commands.Commands.literal("lot").then(
                    net.minecraft.commands.Commands.argument("project", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(ctx -> {
                            String project = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "project");
                            ServerLevel level = ctx.getSource().getLevel();
                            Villages.Village v = Villages.nearest(level, BlockPos.containing(ctx.getSource().getPosition()));
                            if (v == null) { ctx.getSource().sendFailure(net.minecraft.network.chat.Component.literal("No town near.")); return 0; }
                            Villages.Site site = Villages.siteFor(level, v.id(), project);
                            if (site == null) { ctx.getSource().sendFailure(net.minecraft.network.chat.Component.literal("No lot for the " + project + " yet.")); return 0; }
                            boolean ready = lotReady(level, v, project, site);
                            String line = "The " + project + "'s lot at " + site.anchor().toShortString() + " facing " + site.facing()
                                + (ready ? ": ready." : ": its ground being made ready.");
                            ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
                            return 1;
                        })))));
    }

    // ------------------------------------------------------------------ a building's lot

    private static String lotKey(Villages.Village v, String project, Villages.Site site) {
        return "lot:" + v.id() + ":" + project + ":" + site.anchor().asLong();
    }

    /** [0.381.0] The ground for this building's lot is wanted no more: its digging called off. */
    static void callOff(UUID village, String project) {
        String mine = "lot:" + village + ":" + project + ":";
        JOBS.keySet().removeIf(k -> k.startsWith(mine));
    }

    /**
     * [0.381.0] A hand called to these works has had its whole turn and never got there (TownJobs). Three running for one building's
     * lot, and the lot is given up for another (Villages.rejectSite).
     */
    static void neverGotThere(ServerLevel level, UUID village, String works, BlockPos at) {
        for (Job j : new ArrayList<>(JOBS.values())) {
            if (j.done || !village.equals(j.village) || !works.equals(works(j)) || j.next >= j.ops.size() || !j.ops.get(j.next).pos().equals(at)) continue;
            if (++j.missed < 3 || !j.key.startsWith("lot:")) return;
            String[] k = j.key.split(":");
            LOG.info("[MCA-GROUND] {}: nobody gets to the ground for {} at {}: another lot", Villages.name(village), j.what, j.centre.toShortString());
            JOBS.remove(j.key);
            if (k.length >= 4) Villages.rejectSite(village, k[2], level.getGameTime());
            return;
        }
    }

    /** [0.381.0] The hand raising this building sees to its lot's ground itself, if nobody is at it (TownJobs.takeUp): true once it is on it. */
    static boolean leadDigs(ServerLevel level, Villages.Village v, String project, Villages.Site site, VillageFolkEntity f) {
        Job j = v == null ? null : JOBS.get(lotKey(v, project, site));
        if (j == null || j.done) return false;
        while (j.next < j.ops.size() && !wanted(level, j.ops.get(j.next))) j.next++;
        if (j.next >= j.ops.size()) return false;                          // (finished at its next look)
        // A lane of its own, if its own is at another plot.
        for (int i = 0; i < LANES && laneTaken(j, j.lane); i++) if (!laneTaken(j, i)) j.lane = i;
        if (laneTaken(j, j.lane)) return false;
        String what = "making the ground ready for " + j.what;
        if (TownJobs.takeUp(level, v, works(j), j.ops.get(j.next).pos(), what, f)) return true;
        // [0.383.0] Somebody is at it: beside them, then, and not stood by it with a pack of planks till they are done.
        j.leadAtIt = true;
        for (int m = 0, mates = mates(j); m < mates; m++) {
            int i = mateAt(level, j, m, mates);
            if (i >= 0 && TownJobs.takeUp(level, v, works(j, m), j.ops.get(i).pos(), what, f)) return true;
        }
        return false;
    }

    /** Is another plot of the same town's dug by this lane's hand? */
    private static boolean laneTaken(Job mine, int lane) {
        for (Job j : JOBS.values()) if (j != mine && !j.done && j.lane == lane && java.util.Objects.equals(j.village, mine.village)) return true;
        return false;
    }

    /**
     * Is a building's lot ready for its builder: its ground under the footprint at the floor's level (the earth's top a
     * block under it), and its edge feathered out to the land round it? The work is planned the first time it is asked,
     * and done by a hand (or at once, unseen); until it is done the builder waits. A town on terraces is left to its
     * terraces, and the wall needs no lot.
     */
    public static boolean lotReady(ServerLevel level, Villages.Village v, String project, Villages.Site site) {
        if (site.radius() > 0 || project.equals("fortify") || TerraceWalls.terraced(v.id())) return true;
        {   // [ground3] On the town's plain: its patch levelled first, by the plain's hands (and asked for next).
            int[] b = com.jrpetty.mcassistant.entity.goal.BuildGoal.box(project, site.anchor(), site.facing(), false);
            if (TownPlain.waits(v.id(), b[0] - 1, b[2] - 1, b[1] + 1, b[3] + 1)) return false;
        }
        String key = lotKey(v, project, site);
        Job j = JOBS.get(key);
        if (j != null) return j.done;
        int[] box = com.jrpetty.mcassistant.entity.goal.BuildGoal.box(project, site.anchor(), site.facing(), false);
        Set<Long> pad = new HashSet<>();
        for (int x = box[0]; x <= box[1]; x++) for (int z = box[2]; z <= box[3]; z++) pad.add(BlockPos.asLong(x, 0, z));
        if (pad.isEmpty() || pad.size() > 60 * 60) return true;
        j = start(level, v, key, Villages.spoken(project), pad, site.anchor().getY() - 1, 2, null);
        return j.done;
    }
}
