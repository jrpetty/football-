package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownLayout;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [layout409] The greens of a town whose streets bend (village/TownLayout): the half moon a crescent of houses looks onto, the
 * tree in the middle of a small square, the corners the streets leave over, and the common.
 *
 * <p>Nobody builds on them. The wild trees that stand on them are let stand (TownTrees); where there are none the town's hands
 * plant some, a sapling at a time out of the stores and only one the town's own leaves let fall, no two greens alike: a great
 * tree by itself with flowers round its foot, a ring of them, a copse, a row. A bench goes on each where it meets its street
 * (StreetFurniture). The common waits for the central park and has its trees round the edge till then (GreatParks).
 */
public final class TownGreens {

    private TownGreens() {}

    /** One thing to plant: an offset from the heart; a tree, or a flower. */
    record Spot(int x, int z, boolean tree, int green) {}

    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();

    static void resetForTests() {
        CURSOR.clear();
    }

    // ------------------------------------------------------------------ what goes where

    /** Everything to plant on the greens of the first so many rings, a green at a time, the nearest the square first. */
    @SuppressWarnings("unchecked")
    static List<Spot> spots(TownLayout plan, int rings) {
        if (!plan.bent()) return List.of();
        return (List<Spot>) plan.kept.computeIfAbsent("greens" + rings, k -> {
            List<Spot> out = new ArrayList<>();
            List<TownLayout.Green> greens = plan.greens();
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < greens.size(); i++) if (greens.get(i).ring() < rings) order.add(i);
            order.sort(Comparator.comparingInt((Integer i) -> Math.max(Math.abs(greens.get(i).x()), Math.abs(greens.get(i).z()))).thenComparingInt(i -> i));
            for (int i : order) plant(plan, greens.get(i), i, out);
            return List.copyOf(out);
        });
    }

    private static void plant(TownLayout plan, TownLayout.Green g, int n, List<Spot> out) {
        java.util.Random r = new java.util.Random(plan.seed * 31 + g.x() * 7919L + g.z());
        int x = g.x(), z = g.z(), a = g.across();
        switch (g.kind()) {
            case "place" -> {
                add(plan, out, x, z, true, n, 0);
                for (int[] c : new int[][]{ { -1, -1 }, { 1, 1 }, { 1, -1 }, { -1, 1 } }) add(plan, out, x + c[0], z + c[1], false, n, 0);
            }
            case "common" -> {
                int h = a / 2 - 2;
                for (int k = -h; k <= h; k += 6 + r.nextInt(3)) {
                    add(plan, out, x + k, z - h, true, n, 2);
                    add(plan, out, x + h, z + k, true, n, 2);
                    add(plan, out, x - k, z + h, true, n, 2);
                    add(plan, out, x - h, z - k, true, n, 2);
                }
            }
            case "crescent" -> {
                // Along the half moon, as much of it as the green is wide there.
                int trees = 2 + r.nextInt(3);
                for (int k = 0; k < trees; k++) {
                    int o = Math.round((k + 0.5F) / trees * 2 * (a - 5)) - (a - 5);
                    boolean ns = plan.isGreen(x + a / 2, z) && plan.isGreen(x - a / 2, z);
                    add(plan, out, ns ? x + o : x + r.nextInt(3) - 1, ns ? z + r.nextInt(3) - 1 : z + o, true, n, 2);
                }
                for (int k = 0; k < 6; k++) add(plan, out, x + r.nextInt(9) - 4, z + r.nextInt(9) - 4, false, n, 1);
            }
            default -> {
                int h = a / 2 - 2;
                switch (r.nextInt(4)) {
                    case 0 -> {                                             // one great tree, flowers round its foot
                        add(plan, out, x, z, true, n, 2);
                        for (int[] c : new int[][]{ { -1, -1 }, { 1, 1 }, { 1, -1 }, { -1, 1 }, { 0, 2 }, { 2, 0 }, { 0, -2 }, { -2, 0 } }) {
                            if (r.nextInt(4) > 0) add(plan, out, x + c[0], z + c[1], false, n, 0);
                        }
                    }
                    case 1 -> {                                             // a ring of them, the middle open
                        for (int[] c : new int[][]{ { -h, -h }, { h, -h }, { h, h }, { -h, h } }) add(plan, out, x + c[0], z + c[1], true, n, 2);
                        if (h > 4) for (int[] c : new int[][]{ { 0, -h }, { h, 0 }, { 0, h }, { -h, 0 } }) add(plan, out, x + c[0], z + c[1], true, n, 2);
                    }
                    case 2 -> {                                             // a copse, anyhow
                        for (int k = 0; k < 2 + a / 3; k++) add(plan, out, x + r.nextInt(2 * h + 1) - h, z + r.nextInt(2 * h + 1) - h, true, n, 2);
                        for (int k = 0; k < 3; k++) add(plan, out, x + r.nextInt(2 * h + 1) - h, z + r.nextInt(2 * h + 1) - h, false, n, 1);
                    }
                    default -> {                                            // a row, and a flower bed before it
                        boolean ns = r.nextBoolean();
                        for (int k = -h; k <= h; k += 4) add(plan, out, ns ? x : x + k, ns ? z + k : z, true, n, 2);
                        for (int k = -1; k <= 1; k++) add(plan, out, ns ? x + 2 : x + k, ns ? z + k : z + 2, false, n, 1);
                    }
                }
            }
        }
    }

    /** A spot, if it and the ground for so many blocks round it are the green's, and no tree is hard by. */
    private static void add(TownLayout plan, List<Spot> out, int x, int z, boolean tree, int n, int by) {
        for (int dx = -by; dx <= by; dx++) for (int dz = -by; dz <= by; dz++) if (!plan.isGreen(x + dx, z + dz)) return;
        for (Spot s : out) {
            if (Math.abs(s.x - x) > 3 || Math.abs(s.z - z) > 3) continue;
            if (s.tree && tree || s.x == x && s.z == z) return;
        }
        out.add(new Spot(x, z, tree, n));
    }

    /** A bench on each green big enough for one, on its edge by a street with its back to the green; four on the common. */
    @SuppressWarnings("unchecked")
    static List<StreetFurniture.Seat> seats(TownLayout plan, int reach) {
        if (!plan.bent()) return List.of();
        return (List<StreetFurniture.Seat>) plan.kept.computeIfAbsent("greenseats" + reach, k -> {
            List<StreetFurniture.Seat> out = new ArrayList<>();
            for (TownLayout.Green g : plan.greens()) {
                if (Math.max(Math.abs(g.x()), Math.abs(g.z())) > reach || g.kind().equals("place") || g.across() < 7) continue;
                int want = g.kind().equals("common") ? 4 : 1, far = g.kind().equals("green") ? g.across() / 2 + 1 : g.across() / 2 + 3;
                List<StreetFurniture.Seat> may = new ArrayList<>();
                for (int dx = -far; dx <= far; dx++) for (int dz = -far; dz <= far; dz++) {
                    int x = g.x() + dx, z = g.z() + dz;
                    if (!plan.isGreen(x, z)) continue;
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        int sx = d.getStepX(), sz = d.getStepZ();
                        if (!plan.isStreet(x + sx, z + sz) || plan.isPath(x + sx, z + sz) || !plan.isGreen(x - sx, z - sz)) continue;
                        may.add(new StreetFurniture.Seat(x, z, d.getOpposite()));
                        break;
                    }
                }
                may.sort(Comparator.comparingInt((StreetFurniture.Seat s) -> Math.max(Math.abs(s.dx() - g.x()), Math.abs(s.dz() - g.z())))
                    .thenComparingInt(StreetFurniture.Seat::dx).thenComparingInt(StreetFurniture.Seat::dz));
                List<StreetFurniture.Seat> has = new ArrayList<>();
                for (StreetFurniture.Seat s : may) {
                    if (has.size() >= want) break;
                    boolean near = false;
                    for (StreetFurniture.Seat o : has) if (Math.abs(o.dx() - s.dx()) + Math.abs(o.dz() - s.dz()) < 9) near = true;
                    if (!near) has.add(s);
                }
                out.addAll(has);
            }
            return List.copyOf(out);
        });
    }

    // ------------------------------------------------------------------ the town's rounds

    /** One visit's work on the greens: low leaves off a street, a tree or a flower planted. True if anything was done. */
    static boolean tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Villages.headcount(id) < TownJobs.SETTLED) return false;
        TownLayout plan = Layouts.of(id);
        List<Spot> spots = spots(plan, CityGrowth.rings(id));
        if (spots.isEmpty()) return false;
        int cursor = CURSOR.getOrDefault(id, 0);
        boolean saplings = Market.stock(level, id, TownLook::plantable) > Avenues.SAPLINGS_KEPT && TownTrees.mayShow(id);
        boolean flowers = Market.stock(level, id, s -> s.is(ItemTags.SMALL_FLOWERS)) > 4;
        boolean wanted = false;
        for (int looked = 0; looked < 24; looked++) {
            Spot s = spots.get(Math.floorMod(cursor, spots.size()));
            cursor++;
            int[] c = { s.x, s.z };
            BlockPos p = Avenues.at(level, v, c);
            if (!Arrived.at(level, p) || SiteClaims.meets(id, p.getX(), p.getZ(), p.getX(), p.getZ(), 1) != null) continue;
            if (s.tree) {
                BlockPos foot = Avenues.trunk(level, p);
                if (Avenues.planted(level, p) || level.getBlockState(foot).is(BlockTags.LOGS)) {
                    // [trip459] By the greens' own hand, and no other tree while it is on its way to this one. (It was the avenues' hand that was
                    // asked for, to every tree on the greens with a low leaf in turn, and then back to its avenue: it walked to and fro all day.)
                    int off = TownJobs.outOfTheWay(id, "greens", foot, level.getGameTime()) ? 0 : Avenues.trim(level, v, c, foot, "greens");
                    if (off != 0) {
                        CURSOR.put(id, off > 0 ? cursor : cursor - 1);
                        return off > 0;
                    }
                    continue;
                }
                if (unfit(level, v, s, p) != null) continue;
                if (TownJobs.outOfTheWay(id, "greens", p, level.getGameTime())) continue;       // [trip459] nobody gets to it today: the next
                if (!saplings) {
                    if (!wanted) TownTrees.want(id);
                    wanted = true;
                    continue;
                }
                if (!TownJobs.atWork(level, v, "greens", p, "planting a tree on the green", AssistantEntity.StationTask.WOOD)) {
                    CURSOR.put(id, cursor - 1);
                    return false;
                }
                if (Avenues.plant(level, v, p)) {
                    CURSOR.put(id, cursor);
                    if (firstOn(level, v, spots, s)) told(level, v, plan, s);
                    return true;
                }
                continue;
            }
            BlockState here = level.getBlockState(p);
            if (!flowers || here.is(BlockTags.SMALL_FLOWERS) || !here.isAir() && !here.canBeReplaced() || !here.getFluidState().isEmpty()
                || !level.getBlockState(p.below()).is(BlockTags.DIRT) || Villages.builtOver(id, s.x, s.z, 0, 0)) continue;
            if (!TownBlocks.mayPlace(level, v, p, TownBlocks.Why.NATURE)) continue;
            if (!TownJobs.atWork(level, v, "greens", p, "planting flowers on the green")) {
                CURSOR.put(id, cursor - 1);
                return false;
            }
            ItemStack one = Crafts.takeOne(level, v, i -> i.is(ItemTags.SMALL_FLOWERS));
            if (one.isEmpty()) continue;
            Block flower = Block.byItem(one.getItem());
            if (!flower.defaultBlockState().canSurvive(level, p)) {
                Crafts.store(level, v, one);
                continue;
            }
            if (!here.isAir()) level.removeBlock(p, false);
            level.setBlock(p, flower.defaultBlockState(), 3);
            CURSOR.put(id, cursor);
            return true;
        }
        CURSOR.put(id, cursor);
        return false;
    }

    /** [greens428] Why no tree can be planted at this spot of a green, in a word or two; null where one can. */
    @javax.annotation.Nullable
    private static String unfit(ServerLevel level, Villages.Village v, Spot s, BlockPos p) {
        if (Villages.builtOver(v.id(), s.x, s.z, 1, 1)) return "built over";
        if (treeBy(level, p)) return "a tree by it";
        return Avenues.unfit(level, v, new int[]{ s.x, s.z }, p, true);
    }

    /** [greens428] The empty spots on the greens, and what keeps them so: for the town's report. */
    static Map<String, Integer> why(ServerLevel level, Villages.Village v) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        for (Spot s : spots(Layouts.of(v.id()), CityGrowth.rings(v.id()))) {
            if (!s.tree) continue;
            BlockPos p = Avenues.at(level, v, new int[]{ s.x, s.z });
            if (!Arrived.at(level, p)) { out.merge("not loaded", 1, Integer::sum); continue; }
            if (Avenues.planted(level, p) || level.getBlockState(Avenues.trunk(level, p)).is(BlockTags.LOGS)) continue;
            String whose = SiteClaims.meets(v.id(), p.getX(), p.getZ(), p.getX(), p.getZ(), 1);
            String no = whose != null ? "kept for: " + whose : unfit(level, v, s, p);
            out.merge(no == null ? "free" : no, 1, Integer::sum);
        }
        return out;
    }

    /** A tree within three blocks already (a wild one let stand): none is wanted here. */
    private static boolean treeBy(ServerLevel level, BlockPos p) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, 0, -3), p.offset(3, 1, 3))) {
            BlockState st = level.getBlockState(q);
            if (st.is(BlockTags.LOGS) || st.is(BlockTags.SAPLINGS)) return true;
        }
        return false;
    }

    private static boolean firstOn(ServerLevel level, Villages.Village v, List<Spot> spots, Spot now) {
        for (Spot s : spots) {
            if (s.green != now.green || !s.tree || s == now) continue;
            BlockPos p = Avenues.at(level, v, new int[]{ s.x, s.z });
            if (Arrived.at(level, p) && Avenues.planted(level, p)) return false;
        }
        return true;
    }

    /** A green has its first tree: a line for the chronicle, now and then. */
    private static void told(ServerLevel level, Villages.Village v, TownLayout plan, Spot s) {
        TownLayout.Green g = plan.greens().get(s.green);
        if (g.kind().equals("green") && g.across() < 10) return;
        String by = null;
        for (int r = 1; r <= 14 && by == null; r++) for (Direction d : Direction.Plane.HORIZONTAL) {
            if (by == null) by = TownLife.nameAt(v.id(), s.x + d.getStepX() * r, s.z + d.getStepZ() * r);
        }
        String what = switch (g.kind()) {
            case "common" -> "the first tree was planted on the common";
            case "place" -> "a tree was planted in the little square" + (by == null ? "" : " on " + by);
            case "crescent" -> "the green before " + (by == null ? "the crescent" : by) + " has its first tree";
            default -> "a tree was planted on the green" + (by == null ? "" : " by " + by);
        };
        Villages.tell(v.id(), level.getDayTime() / 24000L, what);
    }

    /** How many of the greens' trees stand, of how many there are places for ({trees, places}). */
    public static int[] count(ServerLevel level, Villages.Village v) {
        int n = 0, all = 0;
        for (Spot s : spots(Layouts.of(v), CityGrowth.rings(v.id()))) {
            if (!s.tree) continue;
            all++;
            BlockPos p = Avenues.at(level, v, new int[]{ s.x, s.z });
            if (Arrived.at(level, p) && (Avenues.planted(level, p) || level.getBlockState(Avenues.trunk(level, p)).is(BlockTags.LOGS))) n++;
        }
        return new int[]{ n, all };
    }

    /** Tests: the rounds of the greens, so many times over. Returns how many did something. */
    public static int roundsForTests(ServerLevel level, Villages.Village v, int rounds) {
        int n = 0;
        for (int i = 0; i < rounds; i++) if (tick(level, v)) n++;
        return n;
    }
}
