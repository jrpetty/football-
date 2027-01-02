package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.VillageSpawner;
import com.jrpetty.mcassistant.village.FoundingPlan;
import com.jrpetty.mcassistant.village.TownPlan;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [ground3] The town's plain: its ground brought to one level by its own folk, a block at a time, as a party of settlers
 * on a fresh world would do it.
 *
 * <p>A founding used to shape its whole ground in the first minute, four thousand blocks a tick, nobody's hand on any of
 * it: a hillside came out as stepped terraces behind stone retaining walls, the square on a pad with bare cliffs of earth
 * round it, and wherever the fill ran short a grid of borrow pits stamped into the plain round the town. Now the founding
 * only walks the ground and plans it (FoundingPlan, as one plain: no terraces, its edge graded back into the land a block
 * in two and a half, never a wall or a cliff), and the founders come and do the work:
 * <ul>
 * <li><b>Heart first.</b> The columns are worked from the heart outward. The camp's ground first: the founders' bedding,
 *     their stores and their board are set down on it once it is level (not on the raw hillside, to stand on pillars of
 *     earth or in pits once the rest is cut round them).</li>
 * <li><b>By hand.</b> Hands the town can spare (TownJobs, "plain/0".."plain/11", up to a third of the grown folk while it is
 *     young) walk to a column and cut or lay one block a swing. A tree on the plain is felled whole (GroundCrew.fell: its
 *     logs into the stores, a sapling of it set again). Nothing is done where nobody stands, nor at night.</li>
 * <li><b>Nothing out of nothing.</b> The turf is lifted off each column first and laid back on its new top, so the plain
 *     and its graded edge come out green, never bare earth. Stone cut out goes into the stores as cobble; earth cut out
 *     into the stores as dirt (once they stand; the spoil heap beside the work meanwhile). Every block of fill is a block
 *     of that heap or of the stores' earth; with neither, the hand goes and cuts high ground elsewhere on the plain first,
 *     and only when none is left digs one borrow pit outside the town (a shallow scrape stepped in a block a layer, its
 *     ground claimed: SiteClaims).</li>
 * <li><b>Building waits.</b> A lot on the plain waits for its patch to be level, and asks for it next; a lot on the graded
 *     edge is never taken (Villages, GroundCrew.lotReady).</li>
 * </ul>
 * Kept with the world (the plan as each column's height, the columns done, the heap and the pit), so the work carries on
 * after a restart from where it was.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class TownPlain extends com.jrpetty.mcassistant.SavedBook {

    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "mc_assistant_town_plains";

    /** The town's works names (TownJobs): one crew of one each, "plain/0" up. */
    public static final String WORKS = "plain";
    /** A block a swing, this many ticks apart. */
    static final int SWING = 8;
    /** The most hands at the plain at once. */
    public static final int MOST_HANDS = 24;
    /** [camp419] ...and at the rest of the plain, once the camp is up (the camp's own ground has half the grown folk: a dozen had
     *  sixty founders' beds down on the second morning, and they spent the first night on the bare hill). */
    private static final int A_CREW = 12;
    /** A column not worked (outside, kept water, somebody's). */
    static final byte NONE = Byte.MIN_VALUE;
    /** How far round the heart the camp's ground reaches (its beds, its stores, its board on the square's edge). */
    public static final int CAMP = VillageSpawner.CAMP_REACH + 2;
    /** [fix78] The earth a hand sent to cut for the fill leaves on the heap before it goes back to laying: a stack. */
    static final int LOAD = 64;
    /** [fix78] How far round the column it has done a hand looks for its next, before it is sent across the plain. */
    static final int BESIDE = 6;
    /** The earth kept on the spoil heap for fill before the rest goes into the stores. */
    static final int KEEP_SPOIL = 256;
    /** The borrow pit: how deep (a block in each layer), the widest it is let out (half), and how many are opened. */
    static final int PIT_DEEP = 3, PIT_MOST = 10, MOST_PITS = 3;
    /** Blocks worked a tick with the works done at once (TownJobs.instantForTests): the tests. */
    static final int AT_ONCE = 4096;

    /** Blocks worked since the start (the tests and the log): by a hand, and at once with the works instant (tests). */
    public static volatile long byHand, atOnce;

    // ------------------------------------------------------------------ one town's plain

    public static final class Plan {
        UUID village;
        ResourceKey<Level> dim;
        int hx, hz, outer, radius, level;
        Block surface = Blocks.GRASS_BLOCK;
        /** [sand454] Its sand looked over at the end (in memory: looked over again after a restart). */
        boolean sanded;
        /** Each column's height to be, as an offset from the level ({@link #NONE}: not worked). */
        byte[] want;
        /** The columns met (or left for somebody's building); the columns of the graded edge the plan changes. */
        BitSet done = new BitSet(), slope = new BitSet();
        int camp;
        boolean board, finished;
        /** [square78] Done once, and taken up again to put columns of the square right (recheck): it ends without a word. */
        boolean mending;
        /** A standing town's camp, packed up till its ground is level (FoundingCamp), or null. */
        @Nullable CompoundTag struck;
        long spoil;
        int turf;
        /** The turf lifted, by kind (grass, sand, snow...): each laid back as it came off, the land's own top. */
        final Map<Block, Integer> turfs = new java.util.LinkedHashMap<>();
        /** Not kept: what each column being worked had lifted off it, to be laid back on it. */
        final Map<Integer, Block> lifted = new java.util.HashMap<>();
        int pitX, pitZ, pitY = Integer.MIN_VALUE, pitHalf = 2, pits;
        long cut, laid, borrowed, held, felled;
        /** Not kept: how many columns left for somebody's have been named in the log. */
        int named;
        long started;
        // Not kept: the order, how far along it, the hands' columns, what lots asked for.
        int[] order;
        int cursor, workable, doneCount, campLeft;
        final int[] at = filled(), cutFor = filled(), last = filled();
        final ArrayDeque<Integer> wanted = new ArrayDeque<>();
        final BitSet asked = new BitSet();
        long noCutUntil = -1;
        final BitSet heldSet = new BitSet();
        boolean retried;
        /** [middle85] Blocks each hand has dug at the borrow pit since it went out to it (a load, before it goes back). */
        final int[] dug = new int[MOST_HANDS];
        /** [middle85] Until when the stores will not part with their earth. */
        long unsold;
        /** When the log last had how the work stands. */
        long saidAt;
        /** [middle85] Said once why the middle of its square is left off the level. */
        boolean told;
        int crewCap = MOST_HANDS;
        long capUntil = -1;
        String why = "";

        private static int[] filled() {
            int[] a = new int[MOST_HANDS];
            java.util.Arrays.fill(a, -1);
            return a;
        }

        int side() { return 2 * outer + 1; }
        int dx(int i) { return i % side() - outer; }
        int dz(int i) { return i / side() - outer; }
        int x(int i) { return hx + dx(i); }
        int z(int i) { return hz + dz(i); }
        int target(int i) { return level + want[i]; }
        int index(int x, int z) {
            int dx = x - hx, dz = z - hz;
            if (Math.abs(dx) > outer || Math.abs(dz) > outer) return -1;
            return (dz + outer) * side() + dx + outer;
        }
        /** Well inside the plain (a lot may stand here once it is level). */
        boolean core(int i) { return FoundingPlan.reach(dx(i), dz(i)) <= radius - 2; }

        /** The order (heart first), the counts: worked out from the plan as kept. */
        void index() {
            int n = want.length;
            long[] keys = new long[n];
            int m = 0;
            workable = 0;
            doneCount = 0;
            campLeft = 0;
            for (int i = 0; i < n; i++) {
                if (want[i] == NONE) continue;
                workable++;
                double r = FoundingPlan.reach(dx(i), dz(i));
                if (done.get(i)) doneCount++;
                else if (r <= CAMP) campLeft++;
                keys[m++] = ((long) (r * 1024.0) << 24) | i;
            }
            keys = java.util.Arrays.copyOf(keys, m);
            java.util.Arrays.sort(keys);
            order = new int[m];
            for (int j = 0; j < m; j++) order[j] = (int) (keys[j] & 0xFFFFFF);
            cursor = 0;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Village", village);
            t.putString("Dim", dim.location().toString());
            t.putInt("Hx", hx); t.putInt("Hz", hz); t.putInt("Outer", outer); t.putInt("Radius", radius); t.putInt("Level", level);
            t.putString("Surface", Terraform.name(surface));
            t.putByteArray("Want", want);
            t.putLongArray("Done", done.toLongArray());
            t.putLongArray("Slope", slope.toLongArray());
            t.putInt("Camp", camp);
            if (struck != null) t.put("Struck", struck);
            t.putBoolean("Board", board);
            t.putBoolean("Finished", finished);
            t.putBoolean("Mending", mending);
            t.putLong("Spoil", spoil);
            t.putInt("Turf", turf);
            CompoundTag tk = new CompoundTag();
            for (Map.Entry<Block, Integer> e : turfs.entrySet()) if (e.getValue() > 0) tk.putInt(Terraform.name(e.getKey()), e.getValue());
            t.put("Turfs", tk);
            t.putInt("PitX", pitX); t.putInt("PitZ", pitZ); t.putInt("PitY", pitY); t.putInt("PitHalf", pitHalf); t.putInt("Pits", pits);
            t.putLong("Cut", cut); t.putLong("Laid", laid); t.putLong("Borrowed", borrowed); t.putLong("Held", held); t.putLong("Felled", felled);
            t.putLong("Started", started);
            return t;
        }

        static Plan load(CompoundTag t) {
            Plan p = new Plan();
            p.village = t.getUUID("Village");
            p.dim = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.getString("Dim")));
            p.hx = t.getInt("Hx"); p.hz = t.getInt("Hz"); p.outer = t.getInt("Outer"); p.radius = t.getInt("Radius"); p.level = t.getInt("Level");
            p.surface = Terraform.byName(t.getString("Surface"), Blocks.GRASS_BLOCK);
            p.want = t.getByteArray("Want");
            p.done = BitSet.valueOf(t.getLongArray("Done"));
            p.slope = BitSet.valueOf(t.getLongArray("Slope"));
            p.camp = t.getInt("Camp");
            if (t.contains("Struck")) p.struck = t.getCompound("Struck");
            p.board = t.getBoolean("Board");
            p.finished = t.getBoolean("Finished");
            p.mending = t.getBoolean("Mending");
            p.spoil = t.getLong("Spoil");
            p.turf = t.getInt("Turf");
            CompoundTag tk = t.getCompound("Turfs");
            for (String k : tk.getAllKeys()) p.turfs.put(Terraform.byName(k, Blocks.GRASS_BLOCK), tk.getInt(k));
            if (tk.isEmpty() && p.turf > 0) p.turfs.put(p.surface, p.turf);
            p.pitX = t.getInt("PitX"); p.pitZ = t.getInt("PitZ"); p.pitY = t.getInt("PitY"); p.pitHalf = t.getInt("PitHalf"); p.pits = t.getInt("Pits");
            p.cut = t.getLong("Cut"); p.laid = t.getLong("Laid"); p.borrowed = t.getLong("Borrowed"); p.held = t.getLong("Held"); p.felled = t.getLong("Felled");
            p.started = t.getLong("Started");
            if (p.want.length != p.side() * p.side()) p.want = new byte[0];
            p.index();
            return p;
        }
    }

    // ------------------------------------------------------------------ kept with the world

    final Map<UUID, Plan> plans = new ConcurrentHashMap<>();
    @Nullable private static volatile TownPlain current;

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Plan p : plans.values()) list.add(p.save());
        tag.put("Plains", list);
        return tag;
    }

    private static TownPlain load(CompoundTag tag, HolderLookup.Provider registries) {
        TownPlain f = new TownPlain();
        ListTag list = tag.getList("Plains", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            try {
                Plan p = Plan.load(list.getCompound(i));
                if (p.want.length > 0) f.plans.put(p.village, p);
            } catch (RuntimeException e) {
                LOG.warn("[MCA-PLAIN] a plain could not be read back: {}", e.toString());
            }
        }
        return f;
    }

    @Nullable
    private static TownPlain of(@Nullable MinecraftServer server) {
        if (server == null) return current;
        TownPlain t = server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TownPlain::new, TownPlain::load, null), ID);
        current = t;
        return t;
    }

    @Nullable
    static Plan plan(@Nullable UUID village) {
        TownPlain t = current;
        return t == null || village == null ? null : t.plans.get(village);
    }

    /** Forget every plain (the tests, each on ground of its own). */
    public static void resetForTests(MinecraftServer server) {
        TownPlain t = of(server);
        if (t != null) { t.plans.clear(); t.setDirty(); }
        HOLD_BOARD = false;
        byHand = 0;
        atOnce = 0;
    }

    // ------------------------------------------------------------------ the founding's part

    /** [ground3] While the founding stands its first folk up: the board waits for its ground (VillageBoards.raiseAtFounding). */
    static volatile boolean HOLD_BOARD;

    /** [colony485] A daughter town's party standing up (Colonies): its board waits for its level square too. */
    public static void holdBoard(boolean on) {
        HOLD_BOARD = on;
    }

    public static boolean holdingBoard() {
        return HOLD_BOARD;
    }

    /**
     * The plan of a founding's ground, made the town's plain to be worked by its folk: {@code g} as FoundingPlan made it
     * (one level, its edge graded), the plain {@code radius} round the heart at {@code level}. {@code campFolk} founders
     * whose camp and stores are set down once the camp's ground is level (none: a town already standing); {@code board}
     * whether the town's board waits for it too.
     */
    public static Plan bind(ServerLevel level, UUID village, BlockPos heart, FoundingPlan.Ground g, int radius, int lv, Block surface,
                            int campFolk, boolean board) {
        return bind(level, village, heart, g, radius, lv, surface, campFolk, board, null);
    }

    /** The same, a town already standing's camp ({@code struck}: FoundingCamp.strike, its bedding packed up) pitched again
     *  once the camp's ground is levelled. */
    public static Plan bind(ServerLevel level, UUID village, BlockPos heart, FoundingPlan.Ground g, int radius, int lv, Block surface,
                            int campFolk, boolean board, @Nullable CompoundTag struck) {
        Plan p = new Plan();
        p.village = village;
        p.dim = level.dimension();
        p.hx = heart.getX();
        p.hz = heart.getZ();
        p.outer = g.outer;
        p.radius = radius;
        p.level = lv;
        p.surface = surface;
        p.want = new byte[g.side * g.side];
        p.camp = campFolk;
        p.board = board;
        p.struck = struck;
        p.started = level.getGameTime();
        for (int i = 0; i < p.want.length; i++) {
            byte k = g.kind[i];
            p.want[i] = NONE;
            if (k != FoundingPlan.LAND && k != FoundingPlan.FILL && k != FoundingPlan.BOARD) continue;
            double r = FoundingPlan.reach(g.dx(i), g.dz(i));
            if (r > g.outer || g.target == null) continue;
            int was = k == FoundingPlan.FILL ? g.fluid[i] : g.ground[i];
            boolean square = r <= radius + 2;
            if (!square && g.target[i] == was) continue;                       // the land as it is, past the edge's grade
            p.want[i] = (byte) Math.max(-127, Math.min(127, g.target[i] - lv));
            if (r > radius - 2 && g.target[i] != was) p.slope.set(i);
        }
        p.index();
        TownPlain t = of(level.getServer());
        if (t != null) {
            t.plans.put(village, p);
            t.setDirty();
        }
        LOG.info("[MCA-PLAIN] {}: the plain planned at y={}, {} across ({} worked out to {}), {} columns to work, {} of them the camp's",
            Villages.name(village), lv, 2 * radius + 1, p.workable, p.outer, p.workable, p.campLeft);
        if (p.campLeft == 0) pitchCamp(level, p);
        // The tests' works done at once (TownJobs.instantForTests): the whole plain worked through now, still a column and
        // a block at a time through the same work, so a founding under test stands on its plain as it finishes.
        Villages.Village v = Villages.get(village);
        if (TownJobs.instantNow() && v != null) {
            for (int n = 0; n < 4_000_000 && !p.finished; n++) if (!step(level, v, p, 0, true)) break;
        }
        return p;
    }

    // ------------------------------------------------------------------ what the town asks

    /** Has this town a plain (being levelled or done)? */
    public static boolean has(@Nullable UUID village) {
        return plan(village) != null;
    }

    /** Is this town's plain done (or has it none)? */
    public static boolean finished(@Nullable UUID village) {
        Plan p = plan(village);
        return p == null || p.finished;
    }

    /** How much of the plain is level, a percentage (100 with none). */
    public static int percent(@Nullable UUID village) {
        Plan p = plan(village);
        if (p == null || p.finished || p.workable == 0) return 100;
        return (int) Math.min(99, 100L * p.doneCount / p.workable);
    }

    /** The plain's level (its top block's y), or MIN_VALUE with none. */
    public static int level(@Nullable UUID village) {
        Plan p = plan(village);
        return p == null ? Integer.MIN_VALUE : p.level;
    }

    /** How wide the plain is. */
    public static int across(@Nullable UUID village) {
        Plan p = plan(village);
        return p == null ? 0 : 2 * p.radius + 1;
    }

    /** Is the founders' camp still waiting for its ground? */
    public static boolean campWaits(@Nullable UUID village) {
        Plan p = plan(village);
        return p != null && p.camp > 0;
    }

    /** The plain as words: "on level ground 61 blocks across", or "levelling the ground by hand: 40%". */
    public static String line(@Nullable UUID village) {
        Plan p = plan(village);
        if (p == null) return "";
        return p.finished ? "on level ground " + (2 * p.radius + 1) + " blocks across" : "levelling the ground by hand: " + percent(village) + "%";
    }

    /** Does this box (inclusive) lie on the plain's graded edge (no building goes there)? */
    public static boolean onEdge(@Nullable UUID village, int x0, int z0, int x1, int z1) {
        Plan p = plan(village);
        if (p == null) return false;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int i = p.index(x, z);
            if (i >= 0 && p.slope.get(i)) return true;
        }
        return false;
    }

    /**
     * [edge92] Does this box (inclusive) lie on ground that slopes away from the plain (no building goes there)? The rim of
     * the plain itself, two blocks of it dead level, counted as the slope wherever the founders had levelled it: every plot
     * that fronts the square reaches out over that rim, so they stood empty for good and the shops went up out by the wall.
     */
    public static boolean onSlope(@Nullable UUID village, int x0, int z0, int x1, int z1) {
        Plan p = plan(village);
        if (p == null) return false;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int i = p.index(x, z);
            if (i >= 0 && p.slope.get(i) && p.want[i] != 0) return true;
        }
        return false;
    }

    /**
     * Must a building on this box (inclusive) wait for the plain: any column of it still to be levelled? Those columns are
     * asked for next. False once they are level, or where the plain does not reach.
     */
    public static boolean waits(@Nullable UUID village, int x0, int z0, int x1, int z1) {
        return waits(village, x0, z0, x1, z1, true);
    }

    /** The same, {@code ask} false only looking (a lot weighed, not chosen: the plain goes on from the heart out). */
    public static boolean waits(@Nullable UUID village, int x0, int z0, int x1, int z1, boolean ask) {
        Plan p = plan(village);
        if (p == null || p.finished) return false;
        boolean wait = false;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int i = p.index(x, z);
            if (i < 0 || p.want[i] == NONE || p.done.get(i)) continue;
            wait = true;
            if (!ask) return true;
            if (!p.asked.get(i)) { p.asked.set(i); p.wanted.add(i); }
        }
        return wait;
    }

    /** For the log, the tests and the operators: how the plain stands. */
    public static String status(@Nullable UUID village) {
        Plan p = plan(village);
        if (p == null) return "no plain";
        return "plain y=" + p.level + " " + (2 * p.radius + 1) + " across: " + p.doneCount + "/" + p.workable + " columns ("
            + percent(village) + "%)" + (p.finished ? " done" : "") + (p.camp > 0 ? ", the camp waiting (" + p.campLeft + " columns)" : "")
            + "; cut " + p.cut + ", laid " + p.laid + ", " + p.borrowed + " from " + p.pits + " borrow pit(s), " + p.felled
            + " trees felled, " + p.held + " columns left for somebody's; heap " + p.spoil + ", turf " + p.turf
            + (p.why.isEmpty() || p.finished ? "" : "; last held up: " + p.why);
    }

    /** The plain's target height at a column, or MIN_VALUE where it does not work the ground (the tests). */
    public static int targetAt(@Nullable UUID village, int x, int z) {
        Plan p = plan(village);
        if (p == null) return Integer.MIN_VALUE;
        int i = p.index(x, z);
        return i < 0 || p.want[i] == NONE ? Integer.MIN_VALUE : p.target(i);
    }

    /** Is this column one of the plain's graded edge, and well inside it (the tests)? */
    public static boolean slopeAt(@Nullable UUID village, int x, int z) {
        Plan p = plan(village);
        int i = p == null ? -1 : p.index(x, z);
        return i >= 0 && p.slope.get(i);
    }

    public static boolean coreAt(@Nullable UUID village, int x, int z) {
        Plan p = plan(village);
        int i = p == null ? -1 : p.index(x, z);
        return i >= 0 && p.want[i] != NONE && p.core(i);
    }

    // ------------------------------------------------------------------ the work

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        TownPlain t = of(server);
        if (t == null || t.plans.isEmpty()) return;
        com.jrpetty.mcassistant.Guard.run("town plain", () -> {
            boolean instant = TownJobs.instantNow();
            if (!instant && server.getTickCount() % SWING != 0) return;
            for (Plan p : t.plans.values()) {
                if (p.want.length > 0 && Math.floorMod(server.getTickCount() / SWING + p.village.hashCode(), RECHECK / SWING) == 0) {   // [square78]
                    ServerLevel at = server.getLevel(p.dim);
                    if (at != null && Arrived.at(at, new BlockPos(p.hx, p.level, p.hz)) && recheck(at, p) > 0) t.setDirty();
                }
                if (p.want.length > 0 && Math.floorMod(server.getTickCount() / SWING + p.village.hashCode(), 200 / SWING) == 0) heart(p);   // [heart78]
                if (p.finished || p.want.length == 0) continue;
                ServerLevel level = server.getLevel(p.dim);
                if (level == null || !Arrived.at(level, new BlockPos(p.hx, p.level, p.hz))) continue;
                Villages.Village v = Villages.get(p.village);
                if (v == null) continue;                                        // not back on the map yet
                if (instant) {
                    for (int h = 1; h < MOST_HANDS; h++) { p.at[h] = -1; p.cutFor[h] = -1; }   // one hand does it all, at once
                    for (int n = 0; n < AT_ONCE && !p.finished; n++) if (!step(level, v, p, 0, true)) break;
                } else {
                    // The crew grown a hand at a time: a hand more called only while every one called has come; when the
                    // town has none to spare, no more are asked for a while (the town's work is never left calling for
                    // hands it cannot give).
                    long now = level.getGameTime();
                    // [camp419] Till the camp is pitched nobody has anywhere to lie down: half of them at it, and the full crew whatever
                    // the timber (four hands of a founding party of sixty had a seventh of the ground done by dark, and all sixty slept
                    // on the bare hillside).
                    boolean camp = p.camp > 0 && p.campLeft > 0;
                    boolean homes = !camp && !p.mending && SiteWhy.homesWaitOnGround(v.id());      // [home420] no lot for a house till there is level ground for one
                    int hands = Math.min(homes ? forHomes(v) : hands(v, camp), now < p.capUntil ? p.crewCap : MOST_HANDS);
                    // [middle85] A few columns put right are a few hands' work: a dozen were called off their trades to the one hollow,
                    // each waiting for the next to be done with its column.
                    // [gang112] Homes that have their ground and wait on logs: a few keep at the levelling, the rest are wanted elsewhere.
                    // [home420] Not when it is the ground the homes wait on: the whole crew to it.
                    if (!camp && !homes && Villages.timberForHomes(v.id())) hands = Math.min(hands, 4);
                    if (p.mending) hands = Math.min(hands, Math.max(1, Math.min(4, (p.workable - p.doneCount) / 30 + 1)));
                    // [camp419] Whoever is off the crew lets go of the columns they were at: a crew cut from twelve to four left fifteen
                    // of the camp's spoken for by nobody there, the founders' beds waited on them for good, and the square kept its pits.
                    letGo(p, hands);
                    if (now - p.saidAt >= 2400 || now < p.saidAt) {
                        if (p.saidAt != 0) LOG.info("[MCA-PLAIN] {}: {} hands; {}", Villages.name(p.village), hands, status(p.village));
                        p.saidAt = now;
                    }
                    for (int k = 0; k < hands && !p.finished; k++) {
                        step(level, v, p, k, false);
                        if (k > 0 && (p.at[k] >= 0 || p.cutFor[k] >= 0) && TownJobs.handAt(level, v.id(), WORKS + "/" + k) == null) {
                            // [plain86] Only when there was nobody to call: a hand's turn done, night, a storm or the bell left its place
                            // empty the moment, and the whole crew was one hand for the next two hours (twelve, one, twelve, one).
                            if (!TownJobs.nobodyFor(v.id(), WORKS + "/" + k, now)) break;
                            p.crewCap = k;
                            p.capUntil = now + 1200;
                            p.at[k] = -1;
                            p.cutFor[k] = -1;
                            break;
                        }
                    }
                }
                t.setDirty();
            }
        });
    }

    /** Hands at the plain: a third of the grown folk, a dozen at most (the town's other works and trades keep the rest); half of them for the camp's ground. */
    static int hands(Villages.Village v) {
        return hands(v, false);
    }

    /** [home420] While the homes wait on the ground: a full third of the grown folk, past the dozen a big town's plain has otherwise; the dozen only, short of food. */
    private static int forHomes(Villages.Village v) {
        int adults = 0;
        for (AssistantEntity a : Villages.folkOf(v.id())) if (!a.isBaby()) adults++;
        return Math.max(1, Math.min(Market.hungry(v.id()) ? A_CREW : MOST_HANDS, adults / 3));
    }

    static int hands(Villages.Village v, boolean camp) {
        int adults = 0;
        for (AssistantEntity a : Villages.folkOf(v.id())) if (!a.isBaby()) adults++;
        return Math.max(1, camp ? Math.min(MOST_HANDS, adults / 2) : Math.min(A_CREW, adults / 3));
    }

    private record Op(char kind, BlockPos pos) {}

    /**
     * [square78] Is this the top of a column of the plain not at its height (still to be cut or filled)? Nothing is laid on it
     * till it is: the streets' hands paved the square ahead of the levelling, wherever the ground happened to lie, and a
     * paved column was then somebody's work and left as it was. A town's square of day fifty-one was cobbled round a dozen
     * pits, each neatly paved at the bottom.
     */
    public static boolean offLevel(@Nullable UUID village, BlockPos top) {
        Plan p = plan(village);
        if (p == null || p.want.length == 0) return false;
        int i = p.index(top.getX(), top.getZ());
        return i >= 0 && p.want[i] != NONE && top.getY() != p.target(i);
    }

    /**
     * [seen415] Where the ground is under a column of the wall round a town's square, if the town made it level: the first
     * cell over it. MIN_VALUE: no such town, or its ground there is gone. (A wall patched in plain stone was taken for the
     * hill it stood on, and the next one was built on top of it.)
     */
    static int ringGround(Level level, int x, int z) {
        TownPlain t = current;
        if (t == null || !(level instanceof ServerLevel)) return Integer.MIN_VALUE;
        for (Plan p : t.plans.values()) {
            if (Math.max(Math.abs(x - p.hx), Math.abs(z - p.hz)) != TownPlan.PLAZA || !level.dimension().equals(p.dim)) continue;
            int i = p.index(x, z);
            if (!dressed(p, i)) continue;
            BlockPos top = new BlockPos(x, p.target(i), z);
            BlockState st = level.getBlockState(top);
            if (Terraform.earth(st) || SiteWork.townPaving(level, top, st) || SiteWork.wallStuff(st)) return top.getY() + 1;
        }
        return Integer.MIN_VALUE;
    }

    /** [seen415] Is this column of the plain one the town made level, and done with? */
    static boolean dressed(Plan p, int i) {
        return i >= 0 && i < p.want.length && p.want[i] != NONE && p.done.get(i);
    }

    /** [square78] How often a town's square is looked over for columns off the level (ticks). */
    static final int RECHECK = 2400;

    /**
     * [square78] The square looked over: a column of it off the plain's level that a hand could put right (paved in a dip,
     * dug since, or held once for a bed or a chest since carried off) is the crew's again. Columns looked over: the square's
     * own, inside its wall. A tree on the square's greens is left be. How many were put back on the crew's list.
     */
    static int recheck(ServerLevel level, Plan p) {
        int again = 0;
        boolean planned = level(level, p);                                    // [middle85]
        for (int dx = -TownPlan.PLAZA + 1; dx < TownPlan.PLAZA; dx++) {
            for (int dz = -TownPlan.PLAZA + 1; dz < TownPlan.PLAZA; dz++) {
                int i = p.index(p.hx + dx, p.hz + dz);
                if (i < 0 || p.want[i] == NONE || !p.done.get(i)) continue;
                if (level.getChunkSource().getChunkNow(p.x(i) >> 4, p.z(i) >> 4) == null) continue;
                boolean met = top(level, p, i) == p.target(i);
                if (met && !(green(p) && sand(level.getBlockState(new BlockPos(p.x(i), p.target(i), p.z(i)))))) continue;     // [sand454]
                Op op = opFor(level, p, i);
                if (op == DONE || op == HELD || op == WAIT || op.kind() == 'F') continue;
                p.done.clear(i);
                again++;
            }
        }
        if (again == 0 && !planned) return 0;
        if (p.finished) { p.finished = false; p.mending = true; }
        p.retried = true;                                                     // what is held was looked at just now
        p.index();
        LOG.info("[MCA-PLAIN] {}: {} columns of the square off its level, to be put right", Villages.name(p.village), again);
        return Math.max(1, again);
    }

    /**
     * [middle85] The square planned level all over. A town given its plain when it already stood had its founders' chest down on the
     * raw hillside at its heart, read as somebody's building: the ground two blocks round it left, and the whole square graded down
     * to it a block a step, so the town's stores stood at the bottom of a hole six deep in the middle of its paving. Every
     * column of the square is to be at the plain's level, but one of a building, of a player's, or by water that is kept (and
     * the grade down to those). [pond92] Water a few blocks deep is not kept in the square: a town by the sea had a corner of its
     * square under two blocks of it, inside the wall, and all that half of its paving stepped down to the water's edge.
     */
    private static boolean level(ServerLevel level, Plan p) {
        Villages.Village v = Villages.get(p.village);
        if (v == null || v.centre().getX() != p.hx || v.centre().getZ() != p.hz) return false;
        int r = TownPlan.PLAZA - 1;
        java.util.Set<Integer> pools = pools(level, v, p, r);
        java.util.List<int[]> theirs = new java.util.ArrayList<>(), off = new java.util.ArrayList<>();
        java.util.List<String> why = new java.util.ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int i = p.index(p.hx + dx, p.hz + dz);
                if (i < 0 || p.want[i] == 0) continue;
                if (level.getChunkSource().getChunkNow(p.x(i) >> 4, p.z(i) >> 4) == null) return false;
                String whose = p.want[i] == NONE && !pools.contains(i) ? whose(level, v, p, i) : "";
                if (!whose.isEmpty()) {
                    theirs.add(new int[]{ dx, dz });
                    if (why.size() < 4) why.add(p.x(i) + "," + p.z(i) + " " + whose);
                }
                else off.add(new int[]{ dx, dz, i });
            }
        }
        int made = 0;
        for (int[] c : off) {
            int least = Integer.MAX_VALUE;
            for (int[] t : theirs) least = Math.min(least, Math.max(Math.abs(t[0] - c[0]), Math.abs(t[1] - c[1])));
            if (least <= (p.want[c[2]] == NONE ? 1 : Math.abs(p.want[c[2]]) + 1)) continue;     // the grade down to what is left
            p.want[c[2]] = 0;
            p.slope.clear(c[2]);
            p.done.clear(c[2]);
            made++;
        }
        if (made == 0) {
            if (!off.isEmpty() && !p.told) LOG.info("[MCA-PLAIN] {}: {} columns of the square off the level, left for {}", Villages.name(p.village), off.size(), why);
            p.told = true;
            return false;
        }
        LOG.info("[MCA-PLAIN] {}: {} columns of the square planned off the level: the square is to be level all over", Villages.name(p.village), made);
        return true;
    }

    /**
     * [pool482] The columns of every pool lying wholly in the town's level ground and reaching into its square, however deep: a sinkhole into a flooded
     * cave, ten blocks down from the paving to the water, stood open in the middle of a new town's square for good, a footbridge over it. Not one that
     * runs out of the level ground (a river, the sea), nor one somebody made or built in.
     */
    private static java.util.Set<Integer> pools(ServerLevel level, Villages.Village v, Plan p, int r) {
        java.util.Set<Integer> out = new java.util.HashSet<>(), seen = new java.util.HashSet<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int from = p.index(p.hx + dx, p.hz + dz);
                if (from < 0 || p.want[from] != NONE || seen.contains(from) || !pool(level, p, from)) continue;
                java.util.List<Integer> cells = new java.util.ArrayList<>();
                java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>();
                boolean shut = true;
                todo.add(from);
                seen.add(from);
                while (!todo.isEmpty()) {
                    int i = todo.poll();
                    cells.add(i);
                    BlockPos top = new BlockPos(p.x(i), Terraform.groundY(level, p.x(i), p.z(i)), p.z(i));
                    if (!p.core(i) || cells.size() > FoundingPlan.SQUARE_POOL || PlayerBlocks.placed(level, top) || TownBlocks.buildingAt(level, v, top) != null) { shut = false; break; }
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        int j = p.index(top.getX() + d.getStepX(), top.getZ() + d.getStepZ());
                        if (j < 0 || level.getChunkSource().getChunkNow(p.x(j) >> 4, p.z(j) >> 4) == null) { shut = false; break; }
                        if (seen.contains(j)) continue;
                        if (pool(level, p, j)) { seen.add(j); todo.add(j); }
                        else if (pile(level, v, p, j)) { seen.add(j); cells.add(j); }
                    }
                    if (!shut) break;
                }
                if (shut) out.addAll(cells);
            }
        }
        return out;
    }

    /** [pool482] Is the top of this column water, no higher than the plain and not out of its reach? */
    private static boolean pool(ServerLevel level, Plan p, int i) {
        int g = Terraform.groundY(level, p.x(i), p.z(i));
        return g != Integer.MIN_VALUE && g <= p.level && p.level - g <= 40 && level.getFluidState(new BlockPos(p.x(i), g, p.z(i))).is(net.minecraft.tags.FluidTags.WATER);
    }

    /** [pool482] Does something of the town's own stand in the water of this column, up out of it (a footbridge's post)? */
    private static boolean pile(ServerLevel level, @Nullable Villages.Village v, Plan p, int i) {
        if (v == null || !p.core(i)) return false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = p.level; y > p.level - 40; y--) {
            BlockState s = level.getBlockState(m.set(p.x(i), y, p.z(i)));
            if (s.isAir()) continue;
            if (Terraform.natural(s) || PlayerBlocks.placed(level, m) || TownBlocks.buildingAt(level, v, m) != null) return false;
            int wet = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(m.relative(d)).is(net.minecraft.tags.FluidTags.WATER)) wet++;
            if (wet >= 2) return true;
        }
        return false;
    }

    /** For game tests: this column given up, as one a plan left for what stood there. */
    public static void leftForTests(UUID village, int x, int z) {
        Plan p = plan(village);
        int i = p == null ? -1 : p.index(x, z);
        if (i >= 0) p.want[i] = NONE;
    }

    /** [pool482] Deeper than this, water on the level ground is not filled from its floor but built over. */
    static final int DEEP = 6;

    /**
     * [pool482] The first block of the roof over a deep pool: a block under the level, out from its rim a column at a time (the next one goes on it like
     * any other). What stands there of the town's (a footbridge's pile) is taken up first. BANK where nothing stands beside it yet to lay it against.
     */
    private static Op roof(ServerLevel level, Plan p, int i, int g, int t) {
        if (!p.core(i)) return HELD;
        BlockPos at = new BlockPos(p.x(i), Math.min(t, Math.max(g + 1, t - 1)), p.z(i));
        BlockState s = level.getBlockState(at), under = level.getBlockState(at.below());
        Villages.Village v = Villages.get(p.village);
        if (!under.isAir() && under.getFluidState().isEmpty() && !Terraform.natural(under)) {        // (a post's head under it too: the next block is laid on earth)
            at = at.below();
            s = under;
        }
        if (!s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced()) {
            return v == null || PlayerBlocks.placed(level, at) || TownBlocks.buildingAt(level, v, at) != null || keepsGoods(level, at, s) || s.getBlock().asItem() == Items.AIR
                ? HELD : new Op('T', at);
        }
        for (Direction d : Direction.Plane.HORIZONTAL) if (Terraform.earth(level.getBlockState(at.relative(d)))) return new Op('P', at);
        return BANK;
    }

    /** [pool482] The nearest column over the same pool that the roof can be carried on to, and nobody is at: -1 for none. */
    private static int bank(ServerLevel level, Plan p, int from, int k) {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>();
        todo.add(from);
        seen.add(from);
        while (!todo.isEmpty() && seen.size() < 2 * FoundingPlan.SQUARE_POOL) {
            int i = todo.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int j = p.index(p.x(i) + d.getStepX(), p.z(i) + d.getStepZ());
                if (j < 0 || p.want[j] == NONE || p.done.get(j) || !seen.add(j)) continue;
                Op op = opFor(level, p, j);
                if (op == BANK) { todo.add(j); continue; }
                if (op.kind() == 'P' && !claimed(p, j, k)) return j;
            }
        }
        return -1;
    }

    /** [pool482] Will this be the town's level ground, whatever is there now? (Water here wants no bridge.) */
    static boolean toBeLevel(Level level, int x, int z) {
        TownPlain t = current;
        if (t == null) return false;
        for (Plan p : t.plans.values()) {
            if (!level.dimension().equals(p.dim)) continue;
            int i = p.index(x, z);
            if (i >= 0 && p.want[i] != NONE && p.core(i) && !p.heldSet.get(i)) return true;
        }
        return false;
    }

    /** [pond92] The deepest water in the square that is filled. */
    static final int POND = 4;

    /** [pond92] Water (never lava) with its bed within a few blocks of its top. */
    private static boolean shallow(ServerLevel level, int x, int top, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int d = 0; d <= POND; d++) {
            net.minecraft.world.level.material.FluidState f = level.getBlockState(m.set(x, top - d, z)).getFluidState();
            if (f.isEmpty()) return d > 0;
            if (!f.is(net.minecraft.tags.FluidTags.WATER)) return false;
        }
        return false;
    }

    /** [middle85] Whose a column the plan left alone is, in a word: "" for the town's to work (dry ground, no building on it and
     *  nothing of a player's). */
    private static String whose(ServerLevel level, Villages.Village v, Plan p, int i) {
        int x = p.x(i), z = p.z(i), g = Terraform.groundY(level, x, z);
        if (g == Integer.MIN_VALUE || Math.abs(g - p.level) > 12) return "too far off";
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = Math.min(g, p.level) - 1; y <= Math.max(g, p.level) + 4; y++) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (!s.getFluidState().isEmpty()) {
                if (g <= p.level && shallow(level, x, g, z)) continue;           // [pond92] filled with the rest
                return "water";
            }
            if (s.getBlock() instanceof net.minecraft.world.level.block.BedBlock) return "a bed";
            if (PlayerBlocks.placed(level, m)) return "a player's " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath() + " at y=" + y;
            if (TownBlocks.buildingAt(level, v, m) != null) return "a building at y=" + y;
        }
        return "";
    }

    /**
     * [middle85] What stands on a column of the square off its level, out of the way first: a post, a sign, a banner or a light into
     * the stores (their makers put them up again on the level); a chest, a furnace or a shop's shelf, with what is in it,
     * raised (or let down) a block with the ground under it. Null if there is nothing of the kind.
     */
    @Nullable
    private static Op furniture(ServerLevel level, Plan p, int i, int g, int t) {
        if (Math.abs(p.dx(i)) >= TownPlan.PLAZA || Math.abs(p.dz(i)) >= TownPlan.PLAZA) return null;
        Villages.Village v = Villages.get(p.village);
        if (v == null) return null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = g + 1; y <= Math.max(g, t) + 4; y++) {
            BlockState s = level.getBlockState(m.set(p.x(i), y, p.z(i)));
            if (s.isAir() || !s.getFluidState().isEmpty() || Terraform.natural(s)) continue;
            if (PlayerBlocks.placed(level, m) || s.getBlock() instanceof net.minecraft.world.level.block.BedBlock
                || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || TownBlocks.buildingAt(level, v, m) != null) return null;
            if (!keepsGoods(level, m, s)) {
                if (s.getBlock().asItem() == Items.AIR) return null;
                return new Op('T', m.immutable());
            }
            BlockPos top = new BlockPos(p.x(i), g, p.z(i));
            if (g > t) return new Op('K', top);
            return Terraform.natural(level.getBlockState(top)) ? new Op('J', top.above()) : new Op('D', top);
        }
        return null;
    }

    private static boolean keepsGoods(ServerLevel level, BlockPos pos, BlockState s) {
        return s.getBlock() instanceof com.jrpetty.mcassistant.block.FittingBlock || level.getBlockEntity(pos) instanceof net.minecraft.world.Container;
    }

    /** [middle85] What stands from here up moved a block, up or down, with all that is in it. False if there is no room for it. */
    private static boolean shift(ServerLevel level, BlockPos from, int by) {
        int n = 0;
        while (n < 6 && !level.getBlockState(from.above(n)).isAir()) n++;
        if (n == 0) return true;
        if (by > 0 && !level.getBlockState(from.above(n)).isAir()) return false;
        for (int k = 0; k < n; k++) {
            BlockPos a = from.above(by > 0 ? n - 1 - k : k), b = a.above(by);
            BlockState s = level.getBlockState(a);
            net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(a);
            CompoundTag in = be == null ? null : be.saveWithoutMetadata(level.registryAccess());
            if (be != null) {
                net.minecraft.world.Clearable.tryClear(be);
                level.removeBlockEntity(a);
            }
            level.setBlock(a, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            level.setBlock(b, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            net.minecraft.world.level.block.entity.BlockEntity now = level.getBlockEntity(b);
            if (in != null && now != null) {
                now.loadWithComponents(in, level.registryAccess());
                now.setChanged();
                level.sendBlockUpdated(b, s, s, 3);
            }
        }
        Villages.forgetStock();
        return true;
    }

    /** [seen415] Tests: this town stands on a plain it made, so far round, level and done with. */
    public static void madeForTests(ServerLevel level, Villages.Village v, int radius) {
        Plan p = new Plan();
        p.village = v.id();
        p.dim = level.dimension();
        p.hx = v.centre().getX();
        p.hz = v.centre().getZ();
        p.outer = p.radius = radius;
        p.level = v.centre().getY() - 1;
        p.want = new byte[p.side() * p.side()];
        p.done.set(0, p.want.length);
        p.finished = true;
        p.index();
        current.plans.put(v.id(), p);
    }

    /** [camp419] Tests: how many of the plain's columns are spoken for by a hand, and (a cap over -1) the crew cut to so many. */
    public static int spokenForTests(ServerLevel level, UUID village, int cap) {
        Plan p = plan(village);
        if (p == null) return -1;
        if (cap >= 0) {
            p.crewCap = cap;
            p.capUntil = level.getGameTime() + 100000L;
        }
        int n = 0;
        for (int h = 0; h < MOST_HANDS; h++) n += (p.at[h] >= 0 ? 1 : 0) + (p.cutFor[h] >= 0 ? 1 : 0);
        return n;
    }

    /** [home420] Tests: the camp not waited for. */
    public static void noCampForTests(UUID village) {
        Plan p = plan(village);
        if (p != null) p.camp = 0;
    }

    /** [home420] Tests: how many columns a lot has asked for that no hand has got to yet. */
    public static int wantedForTests(UUID village) {
        Plan p = plan(village);
        return p == null ? 0 : p.wanted.size();
    }

    /** [square78] Tests: the square looked over now. */
    public static int recheckForTests(ServerLevel level, UUID village) {
        Plan p = plan(village);
        return p == null ? -1 : recheck(level, p);
    }

    /** [square78] A column's top: its ground (Terraform.groundY), and the town's own paving on it. */
    private static int top(ServerLevel level, Plan p, int i) {
        int g = Terraform.groundY(level, p.x(i), p.z(i));
        if (g == Integer.MIN_VALUE) return g;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 8 && ours(level, p, i, m.set(p.x(i), g + 1, p.z(i)), level.getBlockState(m)); k++) g++;
        return g;
    }

    /** [square78] Is this the town's own paving on a cell of its square or streets (nobody's floor, nor a player's block)? */
    private static boolean ours(ServerLevel level, Plan p, int i, BlockPos pos, BlockState s) {
        if (s.isAir() || !SiteWork.townPaving(level, pos, s)) return false;
        if (!TownPlan.isSquare(p.dx(i), p.dz(i)) && !Layouts.street(p.village, p.dx(i), p.dz(i))) return false;
        Villages.Village v = Villages.get(p.village);
        return v != null && TownBlocks.buildingAt(level, v, pos) == null && TownBlocks.buildingAt(level, v, pos.above()) == null;
    }

    private static final Op DONE = new Op('.', BlockPos.ZERO), HELD = new Op('h', BlockPos.ZERO), WAIT = new Op('w', BlockPos.ZERO), BANK = new Op('b', BlockPos.ZERO);

    /** One swing of hand {@code k}: its column's next block, by its hand (the columns found met on the way counted, at no
     *  swing). False if nothing was done or found. */
    static boolean step(ServerLevel level, Villages.Village v, Plan p, int k, boolean instant) {
        boolean any = false;
        for (int checks = 0; checks < 64 && !p.finished; checks++) {
            int i = p.cutFor[k] >= 0 ? p.cutFor[k] : p.at[k];
            if (i >= 0 && p.done.get(i)) {
                leave(level, p, k, i, p.cutFor[k] == i);
                continue;
            }
            if (i < 0) {
                i = next(level, p, k);
                if (i < 0) {
                    boolean idle = true;
                    for (int h = 0; h < MOST_HANDS; h++) if (p.at[h] >= 0 || p.cutFor[h] >= 0) idle = false;
                    if (idle && p.doneCount >= p.workable && !p.heldSet.isEmpty() && !p.retried) {
                        // Those left for somebody's looked at once more (a bed or a chest since carried off).
                        p.retried = true;
                        for (int h = p.heldSet.nextSetBit(0); h >= 0; h = p.heldSet.nextSetBit(h + 1)) { p.done.clear(h); p.doneCount--; }
                        p.heldSet.clear();
                        p.cursor = 0;
                        continue;
                    }
                    // [sand454] Last of all, the sand there was no earth to put in the place of: out with it, and a pit dug for the earth.
                    if (idle && p.doneCount >= p.workable && !p.sanded && green(p)) {
                        p.sanded = true;
                        int again = 0;
                        for (int q = 0; q < p.want.length; q++) {
                            if (p.want[q] == NONE || !p.done.get(q) || !p.core(q) || p.slope.get(q) || p.heldSet.get(q)) continue;
                            net.minecraft.world.level.chunk.LevelChunk c = level.getChunkSource().getChunkNow(p.x(q) >> 4, p.z(q) >> 4);
                            if (c == null || !sand(c.getBlockState(new BlockPos(p.x(q), p.target(q), p.z(q)))) || opFor(level, p, q).kind() != 'D') continue;
                            p.done.clear(q);
                            p.doneCount--;
                            again++;
                        }
                        if (again > 0) { p.cursor = 0; continue; }
                    }
                    if (idle && p.doneCount >= p.workable) finish(level, v, p);
                    p.why = "no column to take (" + p.doneCount + "/" + p.workable + ", cursor " + p.cursor + ")";
                    return any;
                }
                p.at[k] = i;
            }
            Op op = opFor(level, p, i);
            if (op == WAIT) { p.why = "waiting for the ground at " + p.x(i) + "," + p.z(i) + " to load"; return any; }
            if (op == BANK) {                                                 // [pool482] out over a deep pool: from its rim
                int j = bank(level, p, i, k);
                if (j < 0) { p.why = "the roof over the pool at " + p.x(i) + "," + p.z(i) + " in others' hands"; return any; }
                p.at[k] = j;
                continue;
            }
            if (op == DONE || op == HELD) {
                if (op == HELD) { p.held++; p.heldSet.set(i); }
                boolean cut = p.cutFor[k] == i;
                met(level, v, p, i);
                leave(level, p, k, i, cut);
                any = true;
                continue;
            }
            if ((op.kind() == 'P' && !(op.pos().getY() == p.target(i) && turfFor(p, i)) || op.kind() == 'J') && (p.dug[k] > 0 || !payable(level, v, p))) {
                // No earth to lay: cut high ground elsewhere on the plain first, or dig the borrow pit.
                if (p.cutFor[k] < 0 && p.dug[k] == 0) {
                    int c = findCut(level, p, k);
                    if (c >= 0) { p.cutFor[k] = c; continue; }
                }
                BlockPos pit = pitCell(level, v, p);
                if (pit == null) { p.dug[k] = 0; p.why = "no earth to fill with, and no borrow pit"; return any; }   // nowhere left to dig: the fill waits
                op = new Op('B', pit);
            }
            if (!instant && !TownJobs.atWork(level, v, WORKS + "/" + k, op.pos(), "levelling the town's ground")) return any;
            boolean did = apply(level, v, p, i, op, !instant);
            if (!did) p.why = "could not " + op.kind() + " at " + op.pos().toShortString() + " (" + level.getBlockState(op.pos()).getBlock() + ")";
            if (did) { if (instant) atOnce++; else byHand++; }
            // [middle85] A load of it at a go: a hand walked the hundred and thirty blocks out to the pit for each block, and back with it.
            if (op.kind() == 'B') p.dug[k] = did && ++p.dug[k] < LOAD ? p.dug[k] : 0;
            if (!instant) {
                VillageFolkEntity hand = TownJobs.handAt(level, v.id(), WORKS + "/" + k);
                if (hand != null) hand.brain(op.kind() == 'B' ? "digging the borrow pit for the town's ground" : "levelling the town's ground");
            }
            return did || any;
        }
        return any;
    }

    /**
     * [fix78] Hand {@code k} is done with this column. One {@code cut} for its earth: on to the next standing over its height
     * till there is a load of it on the heap, before it goes back to its fill. (It walked across the plain and back for each
     * two or three blocks, and a town on hills had not its camp's ground level in four days.)
     */
    private static void leave(ServerLevel level, Plan p, int k, int i, boolean cut) {
        p.last[k] = i;
        if (cut) p.cutFor[k] = p.spoil < LOAD ? findCut(level, p, k) : -1;
        else p.at[k] = -1;
    }

    /** [fix78] The nearest column to the one this hand was last at, within BESIDE of it, that is still to do and nobody's: no
     *  further from the heart than {@code most}, and (for earth) standing over its height. -1 for none. */
    private static int beside(ServerLevel level, Plan p, int k, double most, boolean high) {
        int from = p.last[k], best = -1, near = Integer.MAX_VALUE;
        if (from < 0) return -1;
        int dx = p.dx(from), dz = p.dz(from);
        for (int ox = -BESIDE; ox <= BESIDE; ox++) {
            for (int oz = -BESIDE; oz <= BESIDE; oz++) {
                int d = ox * ox + oz * oz, i = d >= near ? -1 : p.index(p.hx + dx + ox, p.hz + dz + oz);
                if (i < 0 || p.want[i] == NONE || p.done.get(i) || claimed(p, i, k) || FoundingPlan.reach(dx + ox, dz + oz) > most) continue;
                if (high) {
                    int x = p.x(i), z = p.z(i);
                    if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || Terraform.groundY(level, x, z) <= p.target(i)) continue;
                }
                near = d;
                best = i;
            }
        }
        return best;
    }

    /** The next column for hand {@code k}: one a lot is waiting on, else the nearest the heart not yet met ([fix78] beside its
     *  last, of those as near the heart as any or nearly: they lie in rings round it, and it crossed the town from one to the
     *  next). -1 for none. */
    private static int next(ServerLevel level, Plan p, int k) {
        while (!p.wanted.isEmpty()) {
            int i = p.wanted.poll();
            if (!p.done.get(i) && !claimed(p, i, k)) return i;
        }
        while (p.cursor < p.order.length && p.done.get(p.order[p.cursor])) p.cursor++;
        if (p.cursor < p.order.length) {
            int front = p.order[p.cursor], i = beside(level, p, k, FoundingPlan.reach(p.dx(front), p.dz(front)) + BESIDE, false);
            if (i >= 0) return i;
        }
        for (int j = p.cursor; j < p.order.length; j++) {
            int i = p.order[j];
            if (!p.done.get(i) && !claimed(p, i, k)) return i;
        }
        return -1;
    }

    /** The columns of every hand from this one on let go of. */
    private static void letGo(Plan p, int from) {
        for (int h = Math.max(0, from); h < MOST_HANDS; h++) {
            p.at[h] = -1;
            p.cutFor[h] = -1;
            p.dug[h] = 0;
        }
    }

    private static boolean claimed(Plan p, int i, int k) {
        for (int h = 0; h < MOST_HANDS; h++) if (h != k && (p.at[h] == i || p.cutFor[h] == i)) return true;
        return false;
    }

    /** A column still standing over its height, for earth to fill with: -1 if none is left near enough the work. */
    private static int findCut(ServerLevel level, Plan p, int k) {
        long now = level.getGameTime();
        if (now < p.noCutUntil) return -1;
        int by = beside(level, p, k, Double.MAX_VALUE, true);                   // [fix78]
        if (by >= 0) return by;
        for (int j = p.cursor, n = 0; j < p.order.length && n < 6000; j++, n++) {
            int i = p.order[j];
            if (p.done.get(i) || claimed(p, i, k)) continue;
            int x = p.x(i), z = p.z(i);
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            if (Terraform.groundY(level, x, z) > p.target(i)) return i;
        }
        p.noCutUntil = now + 600;
        return -1;
    }

    /** The column is met (or left as somebody's): counted, and the camp pitched once its ground is all level. */
    private static void met(ServerLevel level, Villages.Village v, Plan p, int i) {
        if (p.done.get(i)) return;
        p.done.set(i);
        p.doneCount++;
        p.lifted.remove(i);
        for (int h = 0; h < MOST_HANDS; h++) {
            if (p.at[h] == i) p.at[h] = -1;
            if (p.cutFor[h] == i) p.cutFor[h] = -1;
        }
        if (FoundingPlan.reach(p.dx(i), p.dz(i)) <= CAMP && --p.campLeft <= 0 && (p.camp > 0 || p.struck != null)) pitchCamp(level, p);
    }

    /** Turf: the top a column is dressed in (the land's own), lifted and laid again. */
    private static boolean turfy(Plan p, int i, BlockState s) {
        if (sand(s) && noSand(p, i)) return false;                            // [sand454]
        return s.is(p.surface) || sod(s) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.MUD)
            || s.is(Blocks.MOSS_BLOCK);
    }

    private static boolean sand(BlockState s) { return s.is(Blocks.SAND) || s.is(Blocks.RED_SAND); }

    /**
     * [sand454] A town on grassland. The beach at its edge is dug as earth is, not lifted as turf: laid back wherever the sods ran
     * out, it had left a new town by a lake with two hundred and eighty-seven squares of sand scattered over its green.
     */
    private static boolean green(Plan p) { return sod(p.surface.defaultBlockState()); }

    /** [sand454] The town's own ground, as against the graded edge, where a beach is a beach still. */
    private static boolean noSand(Plan p, int i) { return green(p) && !p.slope.get(i); }

    /** [sand454] Is there turf to lay on this column? */
    private static boolean turfFor(Plan p, int i) {
        return p.turf > (noSand(p, i) ? p.turfs.getOrDefault(Blocks.SAND, 0) + p.turfs.getOrDefault(Blocks.RED_SAND, 0) : 0);
    }

    /** Sod: a top that is earth with its turf on it (lifted, the earth under it shows). */
    private static boolean sod(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM);
    }

    /** A column's top lifted, kept to lay back. */
    private static void lift(Plan p, int i, Block b) {
        p.turfs.merge(b, 1, Integer::sum);
        p.turf++;
        p.lifted.put(i, b);
    }

    /** The turf to lay on a column: what came off it, else the most there is of (the land's own first); null if none. */
    @Nullable
    private static Block layTurf(Plan p, int i) {
        Block b = p.lifted.remove(i);
        boolean no = noSand(p, i);
        if (b == null || p.turfs.getOrDefault(b, 0) <= 0 || no && sand(b.defaultBlockState())) {
            b = p.turfs.getOrDefault(p.surface, 0) > 0 ? p.surface : null;
            for (Map.Entry<Block, Integer> e : p.turfs.entrySet())
                if (b == null && e.getValue() > 0 && !(no && sand(e.getKey().defaultBlockState()))) b = e.getKey();
        }
        if (b == null) return null;
        p.turfs.merge(b, -1, Integer::sum);
        p.turf--;
        return b;
    }

    /** A top that shows bare: earth or rock where the turf was taken off. */
    private static boolean bare(BlockState s) {
        return s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD)
            || s.is(Blocks.GRAVEL);
    }

    /** What a column wants done next: a block to work, or DONE (met), HELD (somebody's, left), WAIT (not loaded). */
    /** [pool482] Deep water at the top of this column. */
    private static boolean deep(ServerLevel level, int x, int g, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = g; y >= g - DEEP; y--) if (!level.getFluidState(m.set(x, y, z)).is(net.minecraft.tags.FluidTags.WATER)) return false;
        return true;
    }

    private static Op opFor(ServerLevel level, Plan p, int i) {
        Op op = groundwork(level, p, i);
        return op != DONE && op != HELD && op != WAIT && built(level, p, i) ? DONE : op;
    }

    /**
     * [footing484] A column of the square that a building of the town's stands on: its ground is the building's, whatever height that is at. A bell
     * tower set two blocks down by the square had its stone footing dug out for earth by the levelling crew as often as its builders laid it.
     */
    private static boolean built(ServerLevel level, Plan p, int i) {
        if (!TownPlan.isSquare(p.dx(i), p.dz(i))) return false;
        Villages.Village v = Villages.get(p.village);
        if (v == null) return false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = p.target(i) - 3; y <= p.target(i) + 3; y++) {
            com.jrpetty.mcassistant.village.Ledger.Building b = TownBlocks.buildingAt(level, v, m.set(p.x(i), y, p.z(i)));
            if (b != null && !Footways.skip(b.structure()) && com.jrpetty.mcassistant.village.Ledger.buildings(v.id()).contains(b)) return true;
        }
        return false;
    }

    private static Op groundwork(ServerLevel level, Plan p, int i) {
        int x = p.x(i), z = p.z(i), t = p.target(i);
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return WAIT;
        int g = top(level, p, i);                                             // [square78] the town's paving on it too
        if (g != Integer.MIN_VALUE && g < t - DEEP && !deep(level, x, g, z) && pile(level, Villages.get(p.village), p, i)) return roof(level, p, i, g, t);
        if (g == Integer.MIN_VALUE || Math.abs(g - t) > 40) return HELD;
        if (g != t && !deep(level, x, g, z)) {                                 // [middle85]
            Op o = furniture(level, p, i, g, t);
            if (o != null) return o;
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState at = level.getBlockState(m.set(x, g, z));
        if (!at.getFluidState().isEmpty()) {
            // A pond to fill: from its floor (water standing over the level, or lava, is left; [pool482] deep water is built over).
            int f = g;
            while (f > g - DEEP && !level.getBlockState(m.set(x, f, z)).getFluidState().isEmpty()) f--;
            if (g > t) return HELD;
            if (!level.getBlockState(m.set(x, f, z)).getFluidState().isEmpty()) return at.getFluidState().is(net.minecraft.tags.FluidTags.WATER) ? roof(level, p, i, g, t) : HELD;
            g = f;
            at = level.getBlockState(m.set(x, g, z));
        }
        for (int y = Math.min(g, t) - 1; y <= Math.max(g, t) + 4; y++) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (s.isAir() || !s.getFluidState().isEmpty() && Terraform.wet(s)) continue;
            if (y > g && GroundCrew.tree(level, m, s)) continue;
            // A torch stuck in the ground (the camp's, the town's night lights): picked up into the stores, set again after.
            if (y > g && (s.is(Blocks.TORCH) || s.is(Blocks.SOUL_TORCH))) return new Op('T', m.immutable());
            // [square78] The town's own paving on its square and streets, no building's floor: taken up and laid again on the level.
            if (y <= g && ours(level, p, i, m, s)) continue;
            if (PlayerBlocks.placed(level, m) || !Terraform.natural(s) && Terraform.madeBy(chunk, m.immutable(), s) != FoundingPlan.MADE_WORLD) {
                if (p.heldSet.cardinality() < 3 && p.named++ < 3) LOG.info("[MCA-PLAIN] {}: {},{},{} left for somebody's: {}", Villages.name(p.village), x, y, z,
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath());
                return HELD;                                                  // somebody's: left exactly as it is
            }
        }
        // The world's own solid on the top (raw ore, cobble of lava and water): the ground, dug or built over as it is.
        for (int up = 0; up < 40; up++) {
            BlockState s = level.getBlockState(m.set(x, g + 1, z));
            if (s.isAir() || !s.getFluidState().isEmpty() || Terraform.growth(s) || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) break;
            g++;
            at = s;
        }
        if (p.core(i) || g != t) {                                            // a tree on it, felled whole
            for (int y = g + 1; y <= g + 16; y++) {
                BlockPos q = new BlockPos(x, y, z);
                BlockState s = level.getBlockState(q);
                if (s.is(BlockTags.LOGS) && GroundCrew.tree(level, q, s)) return new Op('F', GroundCrew.treeFoot(level, q));
                if (!s.isAir() && !s.is(BlockTags.LEAVES) && !Terraform.growth(s)) break;
            }
        }
        BlockPos top = new BlockPos(x, g, z), over = top.above();
        if (g < t && !Terraform.natural(at)) return new Op('D', top);         // [square78] the paving up first, back into the stores
        BlockState on = level.getBlockState(over);
        boolean plant = !on.isAir() && on.getFluidState().isEmpty() && Terraform.growth(on) && !on.is(BlockTags.LOGS) && !on.is(BlockTags.LEAVES);
        if (g > t) {
            if (plant) return new Op('C', over);
            for (Direction d : Direction.Plane.HORIZONTAL) {                  // never opened to water standing over its new top
                for (int y = t + 1; y <= g; y++) if (!level.getFluidState(top.relative(d).atY(y)).isEmpty()) return HELD;
            }
            return new Op(turfy(p, i, at) && !p.lifted.containsKey(i) ? 'L' : 'D', top);
        }
        if (g < t) {
            if (plant) return new Op('C', over);
            // Its top lifted first, to be laid back on it: sod in place (the earth under it shows), sand or snow taken up.
            if (turfy(p, i, at) && !p.lifted.containsKey(i) && at.getFluidState().isEmpty()) return new Op(sod(at) ? 'S' : 'L', top);
            return new Op('P', over);
        }
        // The turf laid back on a top left bare (earth anywhere; rock or gravel on the graded edge only, its own top not turf).
        boolean bared = at.is(Blocks.DIRT) || at.is(Blocks.ROOTED_DIRT) || p.slope.get(i) && bare(at);
        if (bared && !plant && turfFor(p, i)) return new Op('R', top);
        // [sand454] Sand on a green town's own ground: dug out, and earth put down in its place. Not by water, which would be in first.
        Villages.Village v = p.core(i) && sand(at) && noSand(p, i) && on.isAir() ? Villages.get(p.village) : null;
        if (v != null && (turfFor(p, i) || payable(level, v, p) || p.sanded && (p.pitY != Integer.MIN_VALUE || openPit(level, v, p)))) {
            for (Direction d : Direction.Plane.HORIZONTAL) if (!level.getFluidState(top.relative(d)).isEmpty()) return DONE;
            return new Op('D', top);
        }
        return DONE;
    }

    /** Is there a block of earth to lay: the heap, or the stores' earth? */
    private static boolean payable(ServerLevel level, Villages.Village v, Plan p) {
        return p.spoil > 0 || level.getGameTime() >= p.unsold && Market.stock(level, v.id(), EARTH) > 0;
    }

    private static final java.util.function.Predicate<ItemStack> EARTH = s -> s.isComponentsPatchEmpty()
        && (s.is(Items.DIRT) || s.is(Items.COARSE_DIRT));

    /** One block of the work. True if anything changed. */
    private static boolean apply(ServerLevel level, Villages.Village v, Plan p, int i, Op op, boolean seen) {
        BlockPos pos = op.pos();
        BlockState was = level.getBlockState(pos);
        int all = Block.UPDATE_ALL;
        switch (op.kind()) {
            case 'F' -> {
                if (!GroundCrew.fell(level, v, pos, seen)) return false;
                p.felled++;
            }
            case 'C' -> {
                if (was.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                    BlockPos o = was.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? pos.above() : pos.below();
                    if (level.getBlockState(o).is(was.getBlock())) level.setBlock(o, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), all);
                if (seen) level.levelEvent(2001, pos, Block.getId(was));
            }
            case 'L' -> {                                                     // the turf lifted, to be laid again
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), all);
                lift(p, i, was.getBlock());
                p.cut++;
                if (seen) level.levelEvent(2001, pos, Block.getId(was));
            }
            case 'S' -> {                                                     // the turf lifted off ground to be built up
                level.setBlock(pos, Blocks.DIRT.defaultBlockState(), all);
                lift(p, i, was.getBlock());
                if (seen) level.levelEvent(2001, pos, Block.getId(was));
            }
            case 'D', 'B' -> {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), all);
                if (seen) level.levelEvent(2001, pos, Block.getId(was));
                if (op.kind() == 'B') { p.borrowed++; p.spoil++; }            // the pit's earth is the fill's
                else { p.cut++; spoil(level, v, p, was); }
            }
            case 'P' -> {
                BlockState put;
                Block turf = pos.getY() == p.target(i) && turfFor(p, i) ? layTurf(p, i) : null;
                if (turf != null) {
                    put = turf.defaultBlockState();
                } else if (p.spoil > 0) {
                    p.spoil--;
                    // The heap's earth: on sand (a desert, a beach) its own sand; else earth, the turf to come over it.
                    boolean sandy = p.surface == Blocks.SAND || p.surface == Blocks.RED_SAND;
                    put = (sandy && pos.getY() == p.target(i) ? p.surface : Blocks.DIRT).defaultBlockState();
                } else {
                    if (!TownWork.take(level, v, EARTH, 1)) {
                        // [middle85] Earth in the stores the town cannot have (its works' allowance spent, a deal's load): to the pit for it.
                        // Every hand on the plain stood by its hole asking the stores again, all day, and the town never was level.
                        p.unsold = level.getGameTime() + 2400L;
                        return false;
                    }
                    put = Blocks.DIRT.defaultBlockState();
                }
                up(level, pos);
                Mint.placed("TownPlain fill", true);                          // paid: the heap, the stores, or the turf lifted
                level.setBlock(pos, put, all);
                p.laid++;
                if (seen) level.playSound(null, pos, put.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
            }
            case 'J' -> {                                                     // [middle85] a chest up a block, and earth laid under it
                if (!payable(level, v, p) || !shift(level, pos, 1)) return false;
                if (p.spoil > 0) p.spoil--;
                else if (!TownWork.take(level, v, EARTH, 1)) { shift(level, pos.above(), -1); p.unsold = level.getGameTime() + 2400L; return false; }
                up(level, pos);
                Mint.placed("TownPlain fill", true);
                level.setBlock(pos, Blocks.DIRT.defaultBlockState(), all);
                p.laid++;
                if (seen) level.playSound(null, pos, Blocks.DIRT.defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
            }
            case 'K' -> {                                                     // [middle85] the ground out from under it, and it down a block
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (seen) level.levelEvent(2001, pos, Block.getId(was));
                p.cut++;
                spoil(level, v, p, was);
                shift(level, pos.above(), -1);
            }
            case 'R' -> {                                                     // the turf laid back on the bare top
                Block turf = layTurf(p, i);
                if (turf == null) return false;
                level.setBlock(pos, turf.defaultBlockState(), all);
                spoil(level, v, p, was);
                if (seen) level.playSound(null, pos, turf.defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6F, 1.0F);
            }
            case 'T' -> {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), all);
                ItemStack left = TownLod.away(v.id()) ? new ItemStack(was.getBlock().asItem()) : Market.intoStores(level, v.id(), new ItemStack(was.getBlock().asItem()));
                if (!left.isEmpty()) level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, left));
            }
            default -> { return false; }
        }
        return true;
    }

    /** [middle85] Whoever stands where a block is going, up a hop and the block under them. (Earth laid over a folk's feet buried it, and
     *  it dug itself out down through the new ground: a shaft in the middle of a level square.) */
    private static void up(ServerLevel level, BlockPos pos) {
        for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(pos)))
            if (e.getY() < pos.getY() + 1) e.teleportTo(e.getX(), pos.getY() + 1, e.getZ());
    }

    /** What a block cut gives: stone into the stores as cobble (the heap if they are full); earth onto the heap, past a few
     *  stacks into the stores as dirt. */
    private static void spoil(ServerLevel level, Villages.Village v, Plan p, BlockState was) {
        Item it = dug(was);
        if (it == Items.AIR) return;
        boolean sand = (it == Items.SAND || it == Items.RED_SAND) && green(p);   // [sand454] into the stores, for glass
        boolean earth = !sand && (it == Items.DIRT || it == Items.SAND || it == Items.RED_SAND || it == Items.GRAVEL || it == Items.CLAY_BALL);
        if (earth && p.spoil < KEEP_SPOIL) { p.spoil++; return; }
        if (TownLod.away(v.id()) || p.camp > 0) { p.spoil++; return; }        // no stores set down yet: on the heap
        ItemStack left = Market.intoStores(level, v.id(), Mint.make(Mint.Reason.HARVEST, new ItemStack(it)));
        if (!left.isEmpty()) p.spoil++;
    }

    private static Item dug(BlockState was) {
        if (was.is(Blocks.STONE)) return Items.COBBLESTONE;
        if (was.is(Blocks.DEEPSLATE)) return Items.COBBLED_DEEPSLATE;
        if (was.is(Blocks.GRASS_BLOCK) || was.is(Blocks.MYCELIUM) || was.is(Blocks.PODZOL) || was.is(Blocks.ROOTED_DIRT)
            || was.is(Blocks.COARSE_DIRT) || was.is(Blocks.FARMLAND) || was.is(Blocks.DIRT_PATH)) return Items.DIRT;
        if (was.is(Blocks.CLAY)) return Items.CLAY_BALL;
        return was.getBlock().asItem();
    }

    // ------------------------------------------------------------------ the borrow pit

    /** The next block of the borrow pit to dig (a pit opened outside the town if there is none): null if nowhere. */
    @Nullable
    private static BlockPos pitCell(ServerLevel level, Villages.Village v, Plan p) {
        for (int tries = 0; tries < PIT_MOST + 2; tries++) {
            if (p.pitY == Integer.MIN_VALUE && !openPit(level, v, p)) return null;
            for (int d = 1; d <= PIT_DEEP; d++) {
                int h = p.pitHalf - (d - 1), y = p.pitY - d + 1;
                for (int dx = -h; dx <= h; dx++) for (int dz = -h; dz <= h; dz++) {
                    BlockPos q = new BlockPos(p.pitX + dx, y, p.pitZ + dz);
                    if (!Arrived.at(level, q)) return null;
                    if (pitDiggable(level, q)) return q;
                }
            }
            if (p.pitHalf < PIT_MOST) { p.pitHalf++; continue; }
            p.pitY = Integer.MIN_VALUE;                                       // spent: another, if the town may have one
            if (p.pits >= MOST_PITS) return null;
        }
        return null;
    }

    private static boolean pitDiggable(ServerLevel level, BlockPos q) {
        BlockState s = level.getBlockState(q);
        if (!Terraform.earth(s) || !Terraform.natural(s) || s.is(Blocks.BEDROCK) || PlayerBlocks.placed(level, q)) return false;
        BlockState up = level.getBlockState(q.above());
        if (!up.isAir() && !(Terraform.growth(up) && !up.is(BlockTags.LOGS) && !up.is(BlockTags.LEAVES))) return false;
        for (Direction d : Direction.values()) if (!level.getFluidState(q.relative(d)).isEmpty()) return false;
        return true;
    }

    /** A borrow pit opened on high, dry, open ground just outside the town's worked ground, its ground claimed. */
    private static boolean openPit(ServerLevel level, Villages.Village v, Plan p) {
        int dist = p.outer + PIT_MOST + 6;
        BlockPos best = null;
        int bestY = Integer.MIN_VALUE;
        for (int ring = dist; ring <= dist + 24 && best == null; ring += 8) {
            for (int b = 0; b < 24; b++) {
                double a = b * Math.PI / 12.0 + p.pits;
                int x = p.hx + (int) Math.round(Math.cos(a) * ring), z = p.hz + (int) Math.round(Math.sin(a) * ring);
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                if (SiteClaims.meets(null, x - PIT_MOST, z - PIT_MOST, x + PIT_MOST, z + PIT_MOST, 3) != null) continue;
                if (VanillaVillages.within(level, x, z, VanillaVillages.MARGIN + PIT_MOST)) continue;
                int g = Terraform.groundY(level, x, z);
                if (g == Integer.MIN_VALUE) continue;
                BlockState top = level.getBlockState(new BlockPos(x, g, z));
                if (!Terraform.earth(top) || !top.getFluidState().isEmpty()) continue;
                boolean wet = false;
                for (int[] c : new int[][]{ {-PIT_MOST, -PIT_MOST}, {PIT_MOST, -PIT_MOST}, {-PIT_MOST, PIT_MOST}, {PIT_MOST, PIT_MOST}, {0, 0} }) {
                    int gy = Terraform.groundY(level, x + c[0], z + c[1]);
                    if (gy == Integer.MIN_VALUE || !level.getFluidState(new BlockPos(x + c[0], gy, z + c[1])).isEmpty() || Math.abs(gy - g) > 4) wet = true;
                }
                if (wet) continue;
                if (g > bestY) { bestY = g; best = new BlockPos(x, g, z); }
            }
        }
        if (best == null) return false;
        p.pitX = best.getX();
        p.pitZ = best.getZ();
        p.pitY = best.getY();
        p.pitHalf = 2;
        p.pits++;
        SiteClaims.claim(v.id(), "borrow pit", p.pitX - PIT_MOST, p.pitZ - PIT_MOST, p.pitX + PIT_MOST, p.pitZ + PIT_MOST);
        Terraform.PITS.add(best);
        Villages.tell(v.id(), level.getDayTime() / 24000L, "a borrow pit was opened outside the town for earth to make up its ground");
        LOG.info("[MCA-PLAIN] {}: a borrow pit opened at {} (the plain's cut all used)", Villages.name(v.id()), best.toShortString());
        return true;
    }

    // ------------------------------------------------------------------ the camp, and the end

    /** [heart78] The square level, or the plain done: the town's heart at the plain's height (Villages.heartAt). */
    private static void heart(Plan p) {
        if (!p.finished && p.campLeft > 0) return;
        Villages.Village v = Villages.get(p.village);
        if (v == null || v.centre().getX() != p.hx || v.centre().getZ() != p.hz) return;
        int was = v.centre().getY();
        if (Villages.heartAt(p.village, p.level + 1)) {
            LOG.info("[MCA-PLAIN] {}: the heart stands at {} now, on the level square (it was {})", Villages.name(p.village), p.level + 1, was);
        }
    }

    /** The camp's ground is level: the founders lay out their bedding, set their stores down and put their board up on it. */
    private static void pitchCamp(ServerLevel level, Plan p) {
        heart(p);
        if (p.struck != null) {                                               // a standing town's camp, pitched again on the level
            CompoundTag c = p.struck;
            p.struck = null;
            FoundingCamp.pitch(level, p.village, new BlockPos(p.hx, p.level + 1, p.hz), c);
            FoundingCamp.relight(level, p.village, c);
        }
        int folk = p.camp;
        p.camp = 0;
        Villages.Village v = Villages.get(p.village);
        if (v != null && folk <= 0 && p.board) {                              // [colony485] a daughter town's: its stores came with it
            p.board = false;
            if (VillageBoards.boardOf(p.village) == null) VillageBoards.raiseAtFounding(level, v);
        }
        if (v == null || folk <= 0) return;
        BlockPos centre = new BlockPos(p.hx, p.level + 1, p.hz);
        VillageSpawner.supplyChest(level, centre);
        int camped = VillageSpawner.pitchCamp(level, centre, folk + VillageSpawner.spareBedding(folk));
        VillageSpawner.foundingStores(level, centre, folk, camped);
        Mint.founders(level, p.village, VillageSpawner.brought());           // [organic] once, in the books
        if (p.board) {
            p.board = false;
            VillageBoards.raiseAtFounding(level, v);
        }
        // What lay on the heap waiting for the stores goes into them.
        Villages.tell(p.village, level.getDayTime() / 24000L, "the camp's ground was levelled by hand, and the founders' bedding and stores were set down on it");
        LOG.info("[MCA-PLAIN] {}: the camp's ground is level; {} beds laid and the stores set down at {}", Villages.name(p.village), camped, centre.toShortString());
    }

    /** All of it met: the heap into the stores, the town told. */
    private static void finish(ServerLevel level, Villages.Village v, Plan p) {
        if (p.finished) return;
        p.finished = true;
        if (p.camp > 0 || p.struck != null) pitchCamp(level, p);
        long left = p.spoil, stored = 0;
        while (p.spoil > 0) {
            ItemStack s = new ItemStack(Items.DIRT, (int) Math.min(64, p.spoil));
            ItemStack back = Market.intoStores(level, v.id(), Mint.make(Mint.Reason.HARVEST, s));
            int in = s.getCount() - back.getCount();
            stored += in;
            p.spoil -= in;
            if (in == 0) break;
        }
        p.spoil = 0;                                                          // past the stores' room: spread over the land
        if (p.mending) {                                                      // [square78] a few columns put right: nothing to announce
            p.mending = false;
            LOG.info("[MCA-PLAIN] {}: the square put right", Villages.name(p.village));
            return;
        }
        long day = level.getDayTime() / 24000L;
        Villages.tell(v.id(), day, "the ground of " + Villages.name(v.id()) + " was levelled by hand, " + (2 * p.radius + 1)
            + " blocks across: " + p.cut + " blocks cut and " + p.laid + " laid" + (p.borrowed > 0 ? ", " + p.borrowed + " dug from a borrow pit" : ""));
        LOG.info("[MCA-PLAIN] {}: the plain is level after {} ticks; {}; {} of the heap into the stores (of {})", Villages.name(v.id()),
            level.getGameTime() - p.started, status(v.id()), stored, left);
        for (net.minecraft.server.level.ServerPlayer pl : level.players()) {
            if (pl.blockPosition().distSqr(new BlockPos(p.hx, pl.getBlockY(), p.hz)) <= 160.0 * 160.0) {
                pl.displayClientMessage(net.minecraft.network.chat.Component.literal(Villages.name(v.id()) + " stands on level ground now, "
                    + (2 * p.radius + 1) + " blocks across, levelled by its own folk."), true);
            }
        }
    }
}
