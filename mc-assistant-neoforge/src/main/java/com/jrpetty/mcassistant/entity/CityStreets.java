package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Comparator;
import java.util.List;

/**
 * [city9] The streets laid in the order a town lays them, and in what the age lays them in.
 *
 * <p><b>The order.</b> The streets' work (TownWork) went over its cells nearest the heart first, every cell of a ring at
 * the same distance one after another, so its one hand was sent from one side of the town to the other and back for
 * each block and laid one or two a visit: a town of ninety had not a yard of street after four days. Now the cells go
 * in walking order, so the hand lays a run of them where it stands before it moves on: each avenue from the gate
 * outward, the ring street round, the square round and round, then the side streets one after another along their length,
 * the nearest first (and each only once the town has come to it: CityPlan.served).
 *
 * <p><b>The grades.</b> Bare earth is worn to a path; from the Stone Age the avenues and the ring street are gravelled;
 * from the Iron Age they are cobbled and the lanes gravelled; from the Diamond Age the avenues and the ring street are
 * laid in stone bricks. The square is cobbled from the Stone Age and in stone bricks from the Iron Age, as before. A
 * cell already laid is laid again only in something better, what came up going back into the stores. The stone comes
 * out of the stores only while they keep a builder's load ({@link #KEEP}) besides, so the streets never hold up a
 * building; short of it, the next best thing, and at worst a path.
 */
public final class CityStreets {

    private CityStreets() {}

    /** The stores keep this much of a paving besides, for the builders. */
    static final int KEEP = 64;

    /** How good a street's surface is: earth 0, path 1, gravel 2, cobblestone 3, stone bricks 4; -1 for anything else. */
    static int grade(BlockState st) {
        if (TownWork.earth(st)) return 0;
        if (st.is(Blocks.DIRT_PATH)) return 1;
        if (st.is(Blocks.GRAVEL)) return 2;
        if (st.is(Blocks.COBBLESTONE)) return 3;
        if (st.is(Blocks.STONE_BRICKS)) return 4;
        return -1;
    }

    /**
     * [seen415] The world's own rock lying bare where the ground was cut level through a hill: ground to pave like any other.
     * It was "anything else" and left for good, and half a town's square was raw stone with copper ore showing in it.
     */
    static boolean rock(BlockState st) {
        return st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || st.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
            || st.is(Blocks.CALCITE) || st.is(Blocks.SMOOTH_BASALT) || st.is(Blocks.CLAY) || st.is(Blocks.SANDSTONE);
    }

    /** [seen415] What a pick gets out of a block of rock (the ore's own yield; cobble out of stone), for the stores. */
    static void rockUp(ServerLevel level, Villages.Village v, BlockPos at, BlockState was) {
        for (ItemStack drop : Block.getDrops(was, level, at, null, null, new ItemStack(Items.IRON_PICKAXE))) TownWork.give(level, v, drop);
    }

    /**
     * [seen415] The square's floor: cobbles in the Stone Age; from the Iron Age its frame in dressed stone (a border along the
     * wall, the two roads across it, the middle) with cobbled corners between; stone bricks all over from the Diamond Age.
     */
    static int squareDue(int dx, int dz, Villages.Age age) {
        int all = due(true, false, age);
        if (all < 4 || age.ordinal() >= Villages.Age.DIAMOND.ordinal()) return all;
        int ax = Math.abs(dx), az = Math.abs(dz), u = Math.max(ax, az);
        return u == TownPlan.PLAZA - 1 || ax <= TownPlan.AVENUE || az <= TownPlan.AVENUE || u <= 4 ? 4 : 3;
    }

    /** The surface a cell is due, by its kind and the town's age. */
    static int due(boolean square, boolean avenue, Villages.Age age) {
        int a = age.ordinal();
        boolean stone = a >= Villages.Age.STONE.ordinal(), iron = a >= Villages.Age.IRON.ordinal(), diamond = a >= Villages.Age.DIAMOND.ordinal();
        if (square) return iron ? 4 : stone ? 3 : 1;
        if (avenue) return diamond ? 4 : iron ? 3 : stone ? 2 : 1;
        return iron ? 2 : 1;
    }

    private static final Block[] SURFACE = { null, Blocks.DIRT_PATH, Blocks.GRAVEL, Blocks.COBBLESTONE, Blocks.STONE_BRICKS };
    private static final Item[] PAID = { null, null, Items.GRAVEL, Items.COBBLESTONE, Items.STONE_BRICKS };

    /** [square479] Why a cell is left as it is: as it should be, no ground to pave, something on it, its level first, a building's, a site's, no paving to spare. */
    static final int FINE = 0, NO_GROUND = -1, STANDS_ON = -2, LEVEL_FIRST = -3, BUILDING = -4, SITE = -5, NONE_TO_LAY = -6;

    /** The surface to lay here now (1 to 4), the best the stores can spare; or why none ({@link #FINE} and below). */
    private static int dueHere(ServerLevel level, Villages.Village v, BlockPos top, BlockState ground, BlockState above,
                               boolean square, boolean avenue, Villages.Age age) {
        boolean rock = rock(ground) && !PlayerBlocks.placed(level, top);
        boolean sand = square && (ground.is(Blocks.SAND) || ground.is(Blocks.RED_SAND)) && !PlayerBlocks.placed(level, top);
        int have = rock || sand ? 0 : grade(ground);
        if (have < 0) return NO_GROUND;
        int want = square ? squareDue(top.getX() - v.centre().getX(), top.getZ() - v.centre().getZ(), age) : due(false, avenue, age);
        if (have >= want) return FINE;
        boolean flower = square && want >= 3 && above.is(net.minecraft.tags.BlockTags.SMALL_FLOWERS) && !PlayerBlocks.placed(level, top.above());
        if (!flower && !above.isAir() && !(above.canBeReplaced() && above.getFluidState().isEmpty())) return STANDS_ON;
        if (TownPlain.offLevel(v.id(), top)) return LEVEL_FIRST;                                // [square78] its ground made level first
        if (!TownBlocks.mayPlace(level, v, top, TownBlocks.Why.ROAD)) return BUILDING;         // [integrity] not a building's floor
        if (bySite(v, top)) return SITE;           // a building going up beside it: its builders ease the ground round it first
        // The best the stores can spare, down to the next grade up from what lies there.
        for (int g = want; g > have; g--) {
            if (square && g == 2) continue;                                                     // [seen415] no gravel on a square: worn earth till there is stone
            if (PAID[g] == null) return sand ? NONE_TO_LAY : g;
            Item it = PAID[g];
            // [steps90] What the town may not have today is as good as none: the next grade down, or its hand is sent out with nothing to lay.
            if (STOCK.computeIfAbsent(it, k -> TownBudget.mayTake(level, v.id(), new ItemStack(k), 1) < 1 ? 0
                : Market.stock(level, v.id(), s -> s.is(k))) > KEEP) return g;
            if (square && spare(level, v, g)) return g;
        }
        return NONE_TO_LAY;
    }

    /**
     * [square479] Is there stone to spare for the square in this, whatever the town's works have left to spend today (TownBudget: two hundred a day out of a
     * heap nobody buys)? A city in debt with twenty thousand cobbles in its stores had its paver tread paths into its square, and never lay one.
     */
    private static boolean spare(ServerLevel level, Villages.Village v, int grade) {
        return grade >= 3 && SPARE.computeIfAbsent(grade, k -> k == 3 ? TownBudget.cobbleToSpare(level, v.id()) : TownBudget.stoneToSpare(level, v.id()));
    }

    /** [square479] One of it, out of the stores (a plain stone is dressed into a brick). */
    private static boolean takeSpare(ServerLevel level, Villages.Village v, int grade) {
        if (spare(level, v, grade) && (grade == 3 ? TownBudget.takeSpareCobble(level, v) : TownBudget.takeSpareStone(level, v))) return true;
        SPARE.put(grade, false);
        return false;
    }

    private static final java.util.Map<Integer, Boolean> SPARE = new java.util.HashMap<>();

    /** [square479] The square's cells now: how many could be laid better with what there is, and why the rest are left ({@link #FINE} first). */
    static int[] squareNow(ServerLevel level, Villages.Village v) {
        int[] n = new int[8];
        Villages.Age age = Villages.ageOf(v.id());
        for (int dx = -TownPlan.PLAZA + 1; dx < TownPlan.PLAZA; dx++) for (int dz = -TownPlan.PLAZA + 1; dz < TownPlan.PLAZA; dz++) {
            if (!TownPlan.isSquare(dx, dz) || CityGreen.bed(dx, dz)) continue;
            int x = v.centre().getX() + dx, z = v.centre().getZ() + dz;
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            BlockPos top = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
            int due = dueHere(level, v, top, level.getBlockState(top), level.getBlockState(top.above()), true, false, age);
            n[due > 0 ? 7 : -due]++;
        }
        return n;
    }

    public static String squareForTests(ServerLevel level, Villages.Village v) {
        return squareLine(level, v);
    }

    /** For the reports. */
    static String squareLine(ServerLevel level, Villages.Village v) {
        beginRound();
        int[] n;
        try (Accounts.Scope works = Accounts.as(Accounts.Dept.WORKS, Accounts.Purpose.WORK)) {             // (with what its works may have today)
            n = squareNow(level, v);
        }
        beginRound();
        return n[0] + " laid as they should be, " + n[7] + " to lay now, " + n[6] + " waiting for paving, " + n[1] + " no ground to pave, " + n[2] + " with something on them, "
            + n[3] + " to level, " + n[4] + " under a building, " + n[5] + " by a site";
    }

    /**
     * Wear or pave one cell of a street or the square (its top block {@code top}, what stands over it {@code above}).
     * 1 if it changed, 0 if nothing to do, -1 if it waits for a hand.
     */
    static int pave(ServerLevel level, Villages.Village v, BlockPos top, BlockState ground, BlockState above,
                    boolean square, boolean avenue, Villages.Age age) {
        int lay = dueHere(level, v, top, ground, above, square, avenue, age);
        if (lay <= 0) return 0;
        boolean rock = rock(ground) && !PlayerBlocks.placed(level, top);                       // [seen415]
        // [pool477] A beach under the square is paved over like the rest of it (the sand to the stores), once there is stone to pave it with.
        boolean sand = square && (ground.is(Blocks.SAND) || ground.is(Blocks.RED_SAND)) && !PlayerBlocks.placed(level, top);
        rock |= sand;
        int have = rock ? 0 : grade(ground);
        if (have < 0) return 0;
        // [square78] A wild flower on the paved square is picked for the stores (not one a player set down): each kept its tuft of turf.
        boolean flower = square && above.is(net.minecraft.tags.BlockTags.SMALL_FLOWERS) && !PlayerBlocks.placed(level, top.above());
        // Its own hand ("paving"): the doors' ways and lamps keep theirs ("streets"), and the one no longer waits on the other.
        if (!TownJobs.atWork(level, v, "paving", top, lay == 1 ? "laying the streets" : "paving the streets")) {
            WAITED.put(v.id(), top.immutable());
            return -1;
        }
        if (rock && PAID[lay] == null && !TownWork.take(level, v, s -> s.is(Items.DIRT), 1)) return 0;   // [seen415] a path is worn in earth
        if (PAID[lay] != null) {
            Item it = PAID[lay];
            if (STOCK.getOrDefault(it, 0) > KEEP && TownWork.take(level, v, s -> s.is(it), 1)) STOCK.merge(it, -1, Integer::sum);
            else {
                STOCK.put(it, 0);
                if (!square || !takeSpare(level, v, lay)) return 0;
            }
        }
        LAID.merge(v.id(), 1, Integer::sum);
        if (!above.isAir()) level.removeBlock(top.above(), false);       // the grass and flowers in the way
        if (flower) TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(above.getBlock())));   // [square78] picked, and put by
        Item up = have >= 2 ? PAID[have] : null;
        if (rock) rockUp(level, v, top, ground);
        // [seen415] The earth dug out for the stone to lie in, into the stores: it was thrown away, hundreds of it under a square.
        else if (PAID[lay] != null && up == null && (ground.is(net.minecraft.tags.BlockTags.DIRT) || ground.is(Blocks.DIRT_PATH))) {
            TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(Items.DIRT)));
        }
        level.setBlockAndUpdate(top, SURFACE[lay].defaultBlockState());
        if (up != null) TownWork.give(level, v, new ItemStack(up));        // what came up, back into the stores
        return 1;
    }

    /** Each town's paving: the cell it waits on (its place in the round) and since when. */
    private record Wait(int cursor, long since) {}

    private static final java.util.Map<java.util.UUID, Wait> WAITING = new java.util.concurrent.ConcurrentHashMap<>();
    /** How long the paving waits on one cell for a hand before it passes it over (ticks). */
    static final long PATIENCE = 1200;
    private static final java.util.Map<java.util.UUID, Integer> PASSED = new java.util.concurrent.ConcurrentHashMap<>();

    /** The paving waits on the cell at this place in its round: has it waited long enough to pass it over? */
    static boolean givenUp(java.util.UUID village, int cursor, long now) {
        Wait w = WAITING.get(village);
        if (w == null || w.cursor() != cursor || now < w.since()) {
            WAITING.put(village, new Wait(cursor, now));
            return false;
        }
        if (now - w.since() < PATIENCE) return false;
        WAITING.remove(village);
        PASSED.merge(village, 1, Integer::sum);
        return true;
    }

    /** A cell seen to (or nothing to do there): the wait is over. */
    static void reached(java.util.UUID village) {
        WAITING.remove(village);
    }

    /** Tests and the books: how many cells the paving has passed over for want of a hand getting there. */
    public static int passedOver(java.util.UUID village) {
        return PASSED.getOrDefault(village, 0);
    }

    public static void resetForTests() {
        WAITING.clear();
        PASSED.clear();
        WAITED.clear();
        LAID.clear();
    }

    private static final java.util.Map<java.util.UUID, BlockPos> WAITED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<java.util.UUID, Integer> LAID = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests and the books: the cell the paving last waited on for a hand, and how many cells it has laid. */
    public static String state(java.util.UUID village) {
        BlockPos w = WAITED.get(village);
        return "laid " + LAID.getOrDefault(village, 0) + ", passed over " + passedOver(village) + ", last waited at " + (w == null ? "-" : w.toShortString());
    }

    /** The stores' paving counted once a round (the round's own takings off it), not once a cell. */
    private static final java.util.Map<Item, Integer> STOCK = new java.util.HashMap<>();

    static void beginRound() {
        STOCK.clear();
        SPARE.clear();
        SITES.clear();
        SITES_READ = false;
    }

    /** The sites going up (anchor x, z and reach), read once a round. */
    private static final List<int[]> SITES = new java.util.ArrayList<>();
    private static boolean SITES_READ;

    /** Is this cell within three blocks of a building going up? (A park's ground is cut and banked round it in steps,
     *  and a street laid there first was a built thing in the way of the spade.) */
    static boolean bySite(Villages.Village v, BlockPos at) {
        sites(v);
        for (int[] s : SITES) if (Math.abs(at.getX() - s[0]) <= s[2] && Math.abs(at.getZ() - s[1]) <= s[2]) return true;
        return false;
    }

    /** [steps90] Is anything of the town's going up just now (its wall aside)? */
    static boolean sites(Villages.Village v) {
        if (!SITES_READ) {
            SITES_READ = true;
            for (java.util.Map.Entry<String, Villages.Site> e : Villages.sitesOf(v.id()).entrySet()) {
                if (e.getKey().equals("fortify")) continue;
                int[] g = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(e.getKey());
                SITES.add(new int[]{ e.getValue().anchor().getX(), e.getValue().anchor().getZ(), Math.max(g[0], g[1]) + 3 });
            }
        }
        return !SITES.isEmpty();
    }

    /** The cells (offsets from the heart) in walking order: the avenues outward, the ring, the square, the side streets. */
    static void order(List<int[]> cells) {
        cells.sort(Comparator.comparingLong(CityStreets::key));
    }

    private static long key(int[] c) {
        int x = c[0], z = c[1], ax = Math.abs(x), az = Math.abs(z);
        int u = Math.max(ax, az);
        double angle = Math.atan2(z, x) + Math.PI;                         // 0 .. 2 pi round the heart
        int turn = (int) (angle / (2 * Math.PI) * 4000);
        if (TownPlan.isSquare(x, z)) return key(2, u, turn, 0);
        if (ax <= TownPlan.AVENUE || az <= TownPlan.AVENUE) {
            int which = ax <= TownPlan.AVENUE ? (z < 0 ? 0 : 2) : (x > 0 ? 1 : 3);
            int out = ax <= TownPlan.AVENUE ? az : ax, across = ax <= TownPlan.AVENUE ? x : z;
            return key(0, which, out, across + 8);
        }
        if (u < TownPlan.RING + TownPlan.STREET) return key(1, 0, turn, u);
        boolean onX = ax >= TownPlan.RING && (ax - TownPlan.RING) % TownPlan.PERIOD < TownPlan.STREET;
        int line = onX ? (ax - TownPlan.RING) / TownPlan.PERIOD : (az - TownPlan.RING) / TownPlan.PERIOD;
        int side = onX ? (x > 0 ? 0 : 1) : (z > 0 ? 2 : 3);
        int along = (onX ? z : x) + 4096;
        return key(3 + line, side, along, onX ? ax : az);
    }

    private static long key(int cat, int line, int along, int across) {
        return ((long) cat << 48) | ((long) (line & 0xfff) << 36) | ((long) (along & 0xfffff) << 12) | (across & 0xfff);
    }
}
