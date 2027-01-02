package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tree-lined avenues [batchE]. The four avenues run out from the square's gates five blocks wide, and from
 * the Iron Age a lamp post stands on their edge every six blocks (TownWork). Midway between each pair of
 * posts, on the verge just off the avenue, the town plants a tree: a sapling out of the stores (the
 * woodcutters keep them coming: Woods), by a hand at the town's works, the woodcutter for choice, and only one its own
 * leaves let fall [trees3] (TownTrees.spare: never the founders' stock, so never a tree on the first morning; none to
 * spare and the spot waits, the want on the board). The species is whatever the stores hold. Never on
 * the avenue itself, nor where a street crosses it, nor within a block of a lamp post or a street sign, nor
 * within two of anybody's door, nor hard against a wall, nor out on the farmland, and only as far out as the
 * town has come.
 *
 * <p>A grown tree's crown spreads two blocks each way, over the avenue as much as the lot behind it, and its
 * lowest leaves hang at head height. So the same hand trims them: any leaf over the avenue lower than three
 * blocks above the road comes off, and what it drops (a sapling, a stick, now and then an apple) goes into
 * the stores. A tree is never felled for it.
 */
public final class Avenues {

    private Avenues() {}

    /** Lamps stand every six blocks (TownWork.LAMP_EVERY); a tree midway between two of them. */
    static final int EVERY = 6, MIDWAY = 3;
    /** The verge: the first block off the avenue's edge. */
    static final int VERGE = TownPlan.AVENUE + 1;
    /** Leaves lower than this over the road come off (a folk is two blocks tall, a player under two). */
    static final int HEADROOM = 3;
    /** The saplings the stores keep for a household's garden and the park's corners (Families, Park). */
    static final int SAPLINGS_KEPT = 2;

    private static final Map<String, Integer> CURSOR = new ConcurrentHashMap<>();
    private static final Map<Integer, List<int[]>> SPOTS = new ConcurrentHashMap<>();

    static void resetForTests() {
        CURSOR.clear();
        TODO.clear();
        GOING.clear();
    }

    /** [trees3] Is this offset from the heart a tree's spot on an avenue's verge (or a block either side of it)? */
    static boolean verge(int dx, int dz) {
        int ax = Math.abs(dx), az = Math.abs(dz);
        int along = Math.abs(ax - VERGE) <= 1 ? az : Math.abs(az - VERGE) <= 1 ? ax : -1;
        if (along < TownPlan.RING + TownPlan.STREET) return false;
        int m = Math.floorMod(along, EVERY);
        return Math.abs(m - MIDWAY) <= 1;
    }

    /** Is this distance out on, or a block either side of, a street that crosses the avenue? */
    static boolean nearCrossing(int d) {
        for (int k = -1; k <= 1; k++) {
            int u = Math.abs(d + k);
            if (u >= TownPlan.RING && (u - TownPlan.RING) % TownPlan.PERIOD < TownPlan.STREET) return true;
            if (u < TownPlan.RING + TownPlan.STREET) return true;              // the ring street and the square
        }
        return false;
    }

    /** Every spot on the avenues' verges a tree may go, as offsets from the heart, nearest the square first. */
    static List<int[]> spots(int reach) {
        return SPOTS.computeIfAbsent(reach, r -> {
            List<int[]> out = new ArrayList<>();
            for (int d = TownPlan.RING + TownPlan.STREET; d <= r; d++) {
                if (Math.floorMod(d, EVERY) != MIDWAY || nearCrossing(d)) continue;
                for (int s : new int[]{ 1, -1 }) {
                    for (int across : new int[]{ VERGE, -VERGE }) {
                        out.add(new int[]{ s * d, across });                  // the east and west avenues
                        out.add(new int[]{ across, s * d });                  // the north and south
                    }
                }
            }
            out.sort(Comparator.comparingInt(c -> Math.max(Math.abs(c[0]), Math.abs(c[1]))));
            return List.copyOf(out);
        });
    }

    /**
     * [trees427] As spots, for this town: along its bent streets too, where it has them. The avenues alone had trees, so a town of
     * curved lanes was bare but for four lines of them. One every nine blocks along a lane, a crescent or a street round the town,
     * on one side and then the other, on the first ground off it, and only on ground the plan keeps green: never on a lot, where the
     * next house would have it down again, nor on a park's green, whose trees are its own (TownGreens).
     */
    static List<int[]> spots(UUID village, int reach) {
        return spots(Layouts.of(village), reach);
    }

    /** Public for the tests. */
    public static List<int[]> spots(com.jrpetty.mcassistant.village.TownLayout plan, int reach) {
        List<int[]> straight = spots(reach);
        if (!plan.bent()) return straight;
        @SuppressWarnings("unchecked")
        List<int[]> all = (List<int[]>) plan.kept.computeIfAbsent("streettrees/" + reach, k -> {
            List<int[]> out = new ArrayList<>(straight);
            for (com.jrpetty.mcassistant.village.TownLayout.Street s : plan.streets()) {
                if (s.way() == com.jrpetty.mcassistant.village.TownLayout.Way.AVENUE) continue;
                List<int[]> line = s.line();
                int side = 1, since = ALONG / 2;
                for (int i = 2; i < line.size() - 2; i++) {
                    if (++since < ALONG) continue;
                    int[] was = line.get(i - 2), is = line.get(i), to = line.get(i + 2);
                    int tx = to[0] - was[0], tz = to[1] - was[1];                     // the way the street runs here; its side is across that
                    boolean acrossX = Math.abs(tz) >= Math.abs(tx);
                    for (int turn = 0; turn < 2; turn++, side = -side) {
                        int[] c = off(plan, is, acrossX, side);
                        if (c == null || Math.max(Math.abs(c[0]), Math.abs(c[1])) > reach || !plan.isGreen(c[0], c[1]) || plan.isPark(c[0], c[1])
                            || plan.old(c[0], c[1])) continue;
                        boolean close = false;
                        for (int[] o : out) if (Math.abs(o[0] - c[0]) < 5 && Math.abs(o[1] - c[1]) < 5) { close = true; break; }
                        if (close) continue;
                        out.add(c);
                        since = 0;
                        side = -side;
                        break;
                    }
                }
            }
            out.sort(Comparator.comparingInt(c -> Math.max(Math.abs(c[0]), Math.abs(c[1]))));
            return List.copyOf(out);
        });
        return all;
    }

    /** How far apart the trees stand along a bent street. */
    static final int ALONG = 9;

    /** The first ground off the street from its middle here, to this side, or null (a crossing, another street hard by). */
    private static int[] off(com.jrpetty.mcassistant.village.TownLayout plan, int[] from, boolean acrossX, int side) {
        for (int k = 2; k <= 3; k++) {
            int x = from[0] + (acrossX ? k * side : 0), z = from[1] + (acrossX ? 0 : k * side);
            if (!plan.isStreet(x, z)) return new int[]{ x, z };
        }
        return null;
    }

    /** [trees427] Is this offset a street tree's spot in this town, or a block either side of one? */
    static boolean verge(UUID village, int dx, int dz) {
        if (verge(dx, dz)) return true;
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(village);
        if (!plan.bent()) return false;
        for (int[] c : spots(village, Villages.townReach(village))) if (Math.abs(c[0] - dx) <= 1 && Math.abs(c[1] - dz) <= 1) return true;
        return false;
    }

    /** The world's spot for a tree at this offset (the first free block over the ground there). */
    static BlockPos at(ServerLevel level, Villages.Village v, int[] c) {
        int x = v.centre().getX() + c[0], z = v.centre().getZ() + c[1];
        // [wait461] Not loaded: at the heart's height, and never waited for (everybody who asks looks next whether the ground is there).
        if (!Arrived.here(level, x >> 4, z >> 4)) return new BlockPos(x, v.centre().getY(), z);
        return TownLook.ground(level, x, z);
    }

    /** Is there a tree (a sapling, or a trunk grown from one) standing on this spot? */
    static boolean planted(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        return st.getBlock() instanceof SaplingBlock || st.is(BlockTags.LOGS) || level.getBlockState(p.below()).is(BlockTags.LOGS);
    }

    /** Could a tree be planted here: earth under it, room to grow, and in nobody's way? */
    static boolean fit(ServerLevel level, Villages.Village v, int[] c, BlockPos p) {
        return unfit(level, v, c, p) == null;
    }

    /** [trees427] Why no tree can be planted here, in a word or two for the town's report; null where one can. */
    @javax.annotation.Nullable
    static String unfit(ServerLevel level, Villages.Village v, int[] c, BlockPos p) {
        return unfit(level, v, c, p, false);
    }

    /** [greens428] The same, for a green: its ground is the town's to plant however far up or down the hill it lies. */
    @javax.annotation.Nullable
    static String unfit(ServerLevel level, Villages.Village v, int[] c, BlockPos p, boolean green) {
        if (!Arrived.round(level, p, 1)) return "not come yet";                  // [open462]
        if (Villages.onFarmland(v.id(), c[0], c[1], 1, 1)) return "a field";
        if (Layouts.street(v, c[0], c[1]) || TownPlan.isSquare(c[0], c[1])) return "on a street";
        if (!green && Math.abs(p.getY() - v.centre().getY()) > 10 && !byStreet(level, v, c, p)) return "up or down a bank";
        if (!level.getBlockState(p.below()).is(BlockTags.DIRT)) return "no earth: " + level.getBlockState(p.below()).getBlock().getName().getString().toLowerCase(java.util.Locale.ROOT);
        for (int h = 0; h <= 5; h++) if (!TownLook.open(level.getBlockState(p.above(h)))) return "no room over it";
        // Not hard against anything built: a wall, a post, a stall beside the trunk.
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 2, 1))) {
            if (q.equals(p) || q.equals(p.above()) || q.equals(p.above(2))) continue;
            BlockState by = level.getBlockState(q);
            // [trees427] The slope beside it is no wall: a step of the ground at its foot. (A hill town had four in ten of its spots turned down for it.)
            // [trees430] Nor is a terrace of two, nor the path along the top of it; nor a poppy.
            if (by.is(BlockTags.FLOWERS) || strayTorch(level, q, by)) continue;
            if (q.getY() <= p.getY() + 1 && (by.is(BlockTags.DIRT) || by.is(BlockTags.BASE_STONE_OVERWORLD) || by.is(BlockTags.SAND) || by.is(net.minecraft.world.level.block.Blocks.DIRT_PATH)
                || by.is(net.minecraft.world.level.block.Blocks.GRAVEL)) && !PlayerBlocks.placed(level, q)) continue;
            if (!TownLook.open(by)) return "hard against " + by.getBlock().getName().getString().toLowerCase(java.util.Locale.ROOT);
        }
        return TownLook.doorNear(level, p, 2) ? "by a door" : TownLook.postNear(level, p, true) ? "by a post" : null;
    }

    /** [torch443] A torch somebody of the town's stood in the ground, no player's: taken up when the tree goes in beside it (plant). (One spot in
     *  ten along a city's streets stood empty for one, and two in ten on its greens.) */
    static boolean strayTorch(ServerLevel level, BlockPos q, BlockState by) {
        return by.is(Blocks.TORCH) && !PlayerBlocks.placed(level, q);
    }

    /** [trees427] However far above or below the square, level with the street it stands beside (a hill town's streets climb past the ten). */
    private static boolean byStreet(ServerLevel level, Villages.Village v, int[] c, BlockPos p) {
        for (int k = 1; k <= 3; k++) for (int[] d : new int[][]{ { k, 0 }, { -k, 0 }, { 0, k }, { 0, -k } }) {
            if (!Layouts.street(v, c[0] + d[0], c[1] + d[1]) || !Arrived.here(level, p.offset(d[0], 0, d[1]))) continue;
            if (Math.abs(at(level, v, new int[]{ c[0] + d[0], c[1] + d[1] }).getY() - p.getY()) <= 2) return true;
        }
        return false;
    }

    /**
     * One visit's work along the avenues: a tree's low leaves trimmed off the road, else a tree planted on
     * the next free spot. True if anything was done.
     */
    static boolean tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Villages.headcount(id) < TownJobs.SETTLED) return false;
        List<int[]> spots = spots(id, Villages.townReach(id));
        if (spots.isEmpty()) return false;
        // [gangs439] A hand more for every hundred and twenty folk, each with its own part of the town, three at most. (One hand planted some
        // twenty trees a day for a city of three hundred: a hundred and fifty spots stood empty with seven hundred saplings in its stores.)
        int gangs = Math.min(GANGS.length, 1 + Villages.headcount(id) / 120);
        boolean any = false;
        for (int g = 0; g < gangs; g++) any |= gang(level, v, GANGS[g], spots.subList(spots.size() * g / gangs, spots.size() * (g + 1) / gangs));
        return any;
    }

    /** The works of each hand at the avenues (TownJobs keeps one hand to each). */
    static final String[] GANGS = { "avenues", "avenues2", "avenues3" };

    /** [round458] So many spots, the nearest the square first, are seen to on one round of the town. */
    private static final int A_ROUND = 48;
    private static final Map<String, List<int[]>> ROUNDS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * [round458] A gang's spots in the order it walks them: still from the square out, but each {@link #A_ROUND} of them one after another round the
     * town, out along one side of an avenue and back along the other. (By their distance alone the next was as often as not at the far end of the
     * town, and its hand spent its turn crossing it.) Public for the tests.
     */
    public static List<int[]> round(List<int[]> spots) {
        List<int[]> out = new ArrayList<>(spots.size());
        for (int i = 0; i < spots.size(); i += A_ROUND) {
            List<int[]> some = new ArrayList<>(spots.subList(i, Math.min(spots.size(), i + A_ROUND)));
            some.sort(Comparator.comparingDouble(c -> Math.atan2(c[1], c[0])));
            out.addAll(some);
        }
        return out;
    }

    private static List<int[]> round(String key, List<int[]> spots) {
        int sum = spots.size();
        for (int[] c : spots) sum = sum * 31 + c[0] * 1009 + c[1];
        String k = key + "/" + sum;
        List<int[]> have = ROUNDS.get(k);
        if (have != null) return have;
        ROUNDS.keySet().removeIf(o -> o.startsWith(key + "/"));
        have = List.copyOf(round(spots));
        ROUNDS.put(k, have);
        return have;
    }

    private static boolean gang(ServerLevel level, Villages.Village v, String works, List<int[]> byDistance) {
        if (byDistance.isEmpty()) return false;
        UUID id = v.id();
        String key = id + "/" + works;
        List<int[]> spots = round(key, byDistance);
        int cursor = CURSOR.getOrDefault(key, 0);
        boolean saplings = Market.stock(level, id, TownLook::plantable) > SAPLINGS_KEPT && TownTrees.mayShow(id);   // [trees3] gathered, not founders'
        // [near475] A few dozen spots looked over a visit, and those with something to do there kept in mind; its hand goes to the nearest to it. (The
        // next one round was as often as not two hundred blocks on, most of the spots between having their tree: one tree seen to in half a day.)
        java.util.LinkedHashMap<Long, int[]> todo = TODO.computeIfAbsent(key, k -> new java.util.LinkedHashMap<>());
        boolean wanted = false;
        for (int looked = 0; looked < 24 && todo.size() < IN_MIND; looked++) {
            int[] c = spots.get(Math.floorMod(cursor, spots.size()));
            cursor++;
            if (todo.containsKey(BlockPos.asLong(c[0], 0, c[1]))) continue;
            BlockPos p = at(level, v, c);
            if (!Arrived.at(level, p) || TownJobs.outOfTheWay(id, works, p, level.getGameTime())) continue;   // [round458] (nor where hand after hand never got to)
            Want w = want(level, v, c, p, saplings);
            if (w == Want.SAPLING && !wanted) { TownTrees.want(id); wanted = true; }                            // [trees3] the spot waits; the want on the board
            if (w == Want.TRIM || w == Want.PLANT) todo.put(BlockPos.asLong(c[0], 0, c[1]), c);
        }
        CURSOR.put(key, Math.floorMod(cursor, spots.size()));
        for (int tries = 0; tries < 8 && !todo.isEmpty(); tries++) {
            int[] c = nearest(level, v, id, works, key, todo);
            long k = BlockPos.asLong(c[0], 0, c[1]);
            BlockPos p = at(level, v, c);
            Want w = !Arrived.at(level, p) || TownJobs.outOfTheWay(id, works, p, level.getGameTime()) ? Want.NOTHING : want(level, v, c, p, saplings);
            if (w == Want.TRIM) {
                int off = trim(level, v, c, trunk(level, p), works);
                if (off < 0) return false;                                       // its hand is on its way: this tree next, and no other meanwhile
                todo.remove(k);
                GOING.remove(key);
                if (off > 0) return true;
                continue;
            }
            if (w == Want.PLANT) {
                if (!TownJobs.atWork(level, v, works, p, "planting a tree along the avenue", AssistantEntity.StationTask.WOOD)) return false;
                todo.remove(k);
                GOING.remove(key);
                if (plant(level, v, p)) {
                    if (trees(level, id) == 1) Villages.tell(id, level.getDayTime() / 24000L, "the first tree was planted along the avenues");
                    return true;
                }
                continue;
            }
            todo.remove(k);
            GOING.remove(key);
        }
        return false;
    }

    /** [near475] What there is to do at a spot on the verge. */
    private enum Want { NOTHING, TRIM, PLANT, SAPLING }

    /** [near475] The most spots with something to do there a gang keeps in mind, and the spot each one's hand is on its way to. */
    private static final int IN_MIND = 24;
    private static final Map<String, java.util.LinkedHashMap<Long, int[]>> TODO = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Long> GOING = new java.util.concurrent.ConcurrentHashMap<>();

    private static Want want(ServerLevel level, Villages.Village v, int[] c, BlockPos p, boolean saplings) {
        if (planted(level, p) || level.getBlockState(trunk(level, p)).is(BlockTags.LOGS)) return lowLeaves(level, v, c, trunk(level, p)).isEmpty() ? Want.NOTHING : Want.TRIM;
        if (!fit(level, v, c, p)) return Want.NOTHING;
        return saplings ? Want.PLANT : Want.SAPLING;
    }

    /** [near475] The spot its hand is on its way to already; else the nearest of them to it; else, with nobody called yet, the first thought of. */
    private static int[] nearest(ServerLevel level, Villages.Village v, UUID id, String works, String key, java.util.LinkedHashMap<Long, int[]> todo) {
        Long going = GOING.get(key);
        if (going != null && todo.containsKey(going)) return todo.get(going);
        VillageFolkEntity f = TownJobs.handAt(level, id, works);
        int[] best = null;
        double near = Double.MAX_VALUE;
        for (int[] c : todo.values()) {
            double dx = f == null ? 0 : f.getX() - v.centre().getX() - c[0], dz = f == null ? 0 : f.getZ() - v.centre().getZ() - c[1], far = dx * dx + dz * dz;
            if (far < near) { near = far; best = c; }
        }
        GOING.put(key, BlockPos.asLong(best[0], 0, best[1]));
        return best;
    }

    /** The foot of the trunk standing at or just under this spot (the heightmap counts a trunk as ground). */
    static BlockPos trunk(ServerLevel level, BlockPos p) {
        BlockPos q = p;
        for (int i = 0; i < 8 && level.getBlockState(q.below()).is(BlockTags.LOGS); i++) q = q.below();
        return q;
    }

    /** A sapling out of the stores into the ground here. */
    static boolean plant(ServerLevel level, Villages.Village v, BlockPos p) {
        ItemStack one = Crafts.takeOne(level, v, TownLook::plantable);
        if (one.isEmpty()) return false;
        Block grows = Block.byItem(one.getItem());
        if (grows == Blocks.AIR || !grows.defaultBlockState().canSurvive(level, p)) {
            Crafts.store(level, v, one);
            return false;
        }
        if (!TownBlocks.mayPlace(level, v, p, TownBlocks.Why.NATURE)) {                  // [integrity]
            Crafts.store(level, v, one);
            return false;
        }
        if (!level.getBlockState(p).isAir()) level.destroyBlock(p, false);
        level.setBlock(p, grows.defaultBlockState(), 3);
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 2, 1))) {
            if (strayTorch(level, q, level.getBlockState(q))) TidyFixes.takeUp(level, v, q.immutable());      // [torch443] into the stores
        }
        TownTrees.set(v.id(), p, true);                                                  // [trees3] booked, and spent off the gathered
        level.playSound(null, p, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
        return true;
    }

    /**
     * The leaves of the tree at this spot that hang over the avenue lower than HEADROOM above the road,
     * taken off by a hand at these works, their drops into the stores. Returns how many came off, and -1 while its hand is on its way.
     */
    static int trim(ServerLevel level, Villages.Village v, int[] c, BlockPos foot, String works) {
        List<BlockPos> low = lowLeaves(level, v, c, foot);
        if (low.isEmpty()) return 0;
        if (!TownJobs.atWork(level, v, works, low.get(0), "trimming the avenue trees", AssistantEntity.StationTask.WOOD)) return -1;
        int n = 0;
        for (BlockPos q : low) {
            BlockState st = level.getBlockState(q);
            if (!(st.getBlock() instanceof LeavesBlock)) continue;
            List<ItemStack> drops = Block.getDrops(st, level, q, null);
            TownTrees.credit(v.id(), TownTrees.saplings(drops));                        // [trees3] a leaf's sapling, gathered
            for (ItemStack drop : drops) Crafts.store(level, v, drop);
            level.removeBlock(q, false);
            n++;
        }
        if (n > 0) level.playSound(null, low.get(0), SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.6F, 1.0F);
        return n;
    }

    /** The leaves within the crown's reach of this trunk that are over the avenue (or a street) and too low. */
    static List<BlockPos> lowLeaves(ServerLevel level, Villages.Village v, int[] c, BlockPos foot) {
        List<BlockPos> out = new ArrayList<>();
        int hx = v.centre().getX(), hz = v.centre().getZ();
        for (int ox = -3; ox <= 3; ox++) {
            for (int oz = -3; oz <= 3; oz++) {
                int dx = c[0] + ox, dz = c[1] + oz;
                if (!Layouts.street(v, dx, dz)) continue;
                if (!Arrived.here(level, hx + dx >> 4, hz + dz >> 4)) continue;     // [wait461]
                BlockPos road = TownLook.ground(level, hx + dx, hz + dz);
                if (Math.abs(road.getY() - foot.getY()) > 3) continue;
                for (int h = 0; h < HEADROOM; h++) {
                    BlockPos q = road.above(h);
                    if (level.getBlockState(q).getBlock() instanceof LeavesBlock) out.add(q.immutable());
                }
            }
        }
        return out;
    }

    /** How many trees (saplings and grown) stand along the village's avenues. */
    static int trees(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v == null || !Arrived.at(level, v.centre())) return 0;
        int n = 0;
        for (int[] c : spots(village, Villages.townReach(village))) {
            BlockPos p = at(level, v, c);
            if (Arrived.at(level, p) && (planted(level, p) || level.getBlockState(trunk(level, p)).is(BlockTags.LOGS))) n++;
        }
        return n;
    }

    static String line(ServerLevel level, Villages.Village v) {
        List<int[]> all = spots(v.id(), Villages.townReach(v.id()));
        int spots = all.size(), trees = trees(level, v.id());
        Map<String, Integer> why = new java.util.TreeMap<>();                  // [trees427] the empty spots, and what keeps them so
        for (int[] c : all) {
            BlockPos p = at(level, v, c);
            if (!Arrived.at(level, p)) { why.merge("not loaded", 1, Integer::sum); continue; }
            if (planted(level, p) || level.getBlockState(trunk(level, p)).is(BlockTags.LOGS)) continue;
            String no = unfit(level, v, c, p);
            why.merge(no == null ? "free" : no, 1, Integer::sum);
        }
        return trees + " of " + spots + " spots on the verges planted " + why + "; " + Market.stock(level, v.id(), TownLook::plantable) + " saplings in the stores, "
            + TownTrees.spare(v.id()) + " of them gathered off the town's own leaves to plant";
    }

    // ------------------------------------------------------------------ tests

    /** Tests: every spot on the verges, in the world, nearest first. */
    public static List<BlockPos> spotsForTests(ServerLevel level, Villages.Village v) {
        List<BlockPos> out = new ArrayList<>();
        for (int[] c : spots(v.id(), Villages.townReach(v.id()))) out.add(at(level, v, c));
        return out;
    }

    /** Tests: the town's rounds along the avenues, so many times over. Returns how many did something. */
    public static int roundsForTests(ServerLevel level, Villages.Village v, int rounds) {
        int n = 0;
        for (int i = 0; i < rounds; i++) if (tick(level, v)) n++;
        return n;
    }

}
