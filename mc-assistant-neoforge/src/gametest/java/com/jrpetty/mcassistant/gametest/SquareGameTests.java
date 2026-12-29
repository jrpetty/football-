package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AdminTools;
import com.jrpetty.mcassistant.entity.Busywork;
import com.jrpetty.mcassistant.entity.Calendar;
import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.IdleCensus;
import com.jrpetty.mcassistant.entity.MarketPlace;
import com.jrpetty.mcassistant.entity.SquareCensus;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * [square6] The square busy only when something is on.
 *
 * <ul>
 * <li><b>sq01</b>: a grown town of thirty through an ordinary weekday, dawn to bedtime, counted every twenty seconds
 *     (SquareCensus): with nothing on, few of its grown folk within twelve blocks of the heart on average, nobody there
 *     an in-game hour on end, and no crowd at dawn (no morning gathering: straight from home to work).</li>
 * <li><b>sq02</b>: the same town on market day, its market place built: folk at the market place in market hours (and
 *     few standing about the square), and gone from it after the market closes.</li>
 * <li><b>sq03</b>: newcomers to a town with houses lay their bedding at the edge of town, not at the camp by the heart,
 *     and by day are not standing about the square.</li>
 * <li><b>sq04</b>: every market place layout, row to hall, built whole on its own ground off the square: every block of
 *     the drawing there, nothing of it on the square or a building's plot, its aisles clear, every stall with its counter,
 *     till, stock shown and sign; each moved up to the next cleanly, nothing of the old left standing.</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SquareGameTests {

    private static final String EMPTY = "empty";
    /** This class's x band (7.473M). */
    private static final int X = 7_473_000, Z = 40_000;
    private static final int FOLK = 30;
    private static final long FROM = 0L, TO = 15000L, EVERY = 400L;

    /** The first day from this one that is neither market day nor the day of rest. */
    static long weekday(long day) {
        while (Calendar.isMarketDay(day) || Calendar.isRestDay(day)) day++;
        return day;
    }

    /** A town of FOLK founded, aged, built up and stocked; null until it stands. */
    static Villages.Village grown(ServerLevel level, BlockPos heart, String label) {
        if (Founding.near(level, heart, 8)) return null;
        Villages.Village v = Villages.nearest(level, heart, 96);
        if (v == null) return null;
        Villages.ageForTests(v.id(), Villages.Age.IRON);
        Kit.stockForGrowth(level, v);
        int built = 0;
        for (int i = 0; i < 24; i++) {
            String p = AdminTools.nextProject(v.id());
            if (p == null) break;
            if (AdminTools.buildProject(level, v, p, false).ok()) built++;
        }
        Kit.stockForGrowth(level, v);
        Kit.log("[VT] " + label + " founded " + Villages.name(v.id()) + " with " + Villages.headcount(v.id()) + " folk; " + built
            + " buildings put up: " + Ledger.buildings(v.id()).size() + " in its register");
        return v;
    }

    // ============================================================ sq01: an ordinary day

    @GameTest(template = EMPTY, timeoutTicks = 30000, batch = "sq01_quiet_square")
    public static void sq01_quiet_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        Busywork.resetForTests();
        IdleCensus.resetForTests();
        SquareCensus.resetForTests();
        com.jrpetty.mcassistant.entity.Square.resetForTests();
        TownJobs.instantForTests(false);
        level.setDayTime(22000L);
        int cx = X, cz = Z;
        BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.MEADOW, cx, cz, TownPlan.reach() + 16, 2901);
        BlockPos heart = Kit.surface(level, cx, cz);
        Kit.log("[VT] sq01 found " + FOLK + ": " + Kit.command(level, "village found " + FOLK + " " + cx + " " + cz));
        UUID[] id = { null };
        List<Double> quiet = new ArrayList<>();
        long[] longest = { 0 }, nextCount = { -1 };
        String[] longWho = { "" };
        int[] dawnMost = { 0 };
        String[] dawnOn = { "" };
        Map<String, Integer> whyAll = new TreeMap<>();
        Map<Integer, double[]> byHour = new TreeMap<>();
        helper.onEachTick(() -> {
            if (id[0] == null) {
                Villages.Village v = grown(level, heart, "sq01");
                if (v == null) {
                    if (helper.getTick() > 6000) { TownJobs.instantForTests(true); helper.fail("no town"); }
                    return;
                }
                id[0] = v.id();
                long day = weekday(level.getDayTime() / 24000L + 1);
                level.setDayTime(day * 24000L);
                return;
            }
            long t = level.getDayTime() % 24000L;
            if (t >= TO) {
                double mean = quiet.stream().mapToDouble(Double::doubleValue).average().orElse(1.0);
                StringBuilder hours = new StringBuilder();
                for (Map.Entry<Integer, double[]> e : byHour.entrySet())
                    hours.append(String.format(" %02d:%.1f", e.getKey(), e.getValue()[0] / Math.max(1, e.getValue()[1])));
                Kit.log("[VT] sq01 SUMMARY in the square with nothing on: mean " + Math.round(mean * 1000) / 10.0 + "% over " + quiet.size()
                    + " counts; longest there " + longest[0] / 20 + "s (" + longWho[0] + "); most at dawn " + dawnMost[0]
                    + "; by why " + whyAll + "; standing about by hour" + hours);
                Kit.Expect expect = new Kit.Expect();
                expect.that(quiet.size() >= 20, "counted through the day: " + quiet.size());
                expect.that(mean <= 0.15, "at most 15% about the heart with nothing on: " + Math.round(mean * 1000) / 10.0 + "%");
                expect.that(longest[0] <= 1000, "nobody there an hour on end: " + longest[0] / 20 + "s (" + longWho[0] + ")");
                expect.that(dawnMost[0] <= 5, "no crowd at dawn: " + dawnMost[0]);
                expect.that(dawnOn[0].isEmpty(), "no gathering at dawn: " + dawnOn[0]);
                TownJobs.instantForTests(true);
                if (expect.clean()) helper.succeed();
                else helper.fail(expect.summary());
                return;
            }
            if (t < FROM || level.getGameTime() < nextCount[0]) return;
            nextCount[0] = level.getGameTime() + EVERY;
            SquareCensus.Count c = SquareCensus.count(level, id[0]);
            if (c.folk() < 10) return;
            if (!c.event()) {
                quiet.add(c.share());
                if (c.longest() > longest[0]) { longest[0] = c.longest(); longWho[0] = c.longestWho(); }
            }
            if (t >= 300 && t < 1500) {
                dawnMost[0] = Math.max(dawnMost[0], c.idle());
                if (c.event()) dawnOn[0] = c.eventWhy();
            }
            int hour = (int) ((t / 1000 + 6) % 24);
            double[] h = byHour.computeIfAbsent(hour, k -> new double[2]);
            h[0] += c.idle();
            h[1]++;
            for (Map.Entry<String, Integer> e : c.why().entrySet()) whyAll.merge(e.getKey(), e.getValue(), Integer::sum);
            Kit.log("[VT] sq01 " + String.format("%02d:%02d", hour, t % 1000 * 60 / 1000) + " " + c.line());
            for (String l : c.lines()) Kit.log("[VT] sq01   at: " + l);
        });
    }

    // ============================================================ sq02: market day

    @GameTest(template = EMPTY, timeoutTicks = 32000, batch = "sq02_market_day")
    public static void sq02_market_day(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        Busywork.resetForTests();
        SquareCensus.resetForTests();
        com.jrpetty.mcassistant.entity.Square.resetForTests();
        TownJobs.instantForTests(true);
        level.setDayTime(22000L);
        int cx = X + 6000, cz = Z;
        BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.MEADOW, cx, cz, TownPlan.reach() + 16, 2902);
        BlockPos heart = Kit.surface(level, cx, cz);
        Kit.log("[VT] sq02 found " + FOLK + ": " + Kit.command(level, "village found " + FOLK + " " + cx + " " + cz));
        UUID[] id = { null };
        long[] nextCount = { -1 };
        int[] most = { 0 }, after = { 0 }, squareMost = { 0 }, afterCounts = { 0 };
        helper.onEachTick(() -> {
            if (id[0] == null) {
                Villages.Village v = grown(level, heart, "sq02");
                if (v == null) {
                    if (helper.getTick() > 6000) { TownJobs.instantForTests(true); helper.fail("no town"); }
                    return;
                }
                id[0] = v.id();
                MarketPlace.chooseForTests(v.id(), "SQUARE");
                MarketPlace.anySizeForTests = true;
                bigStores(level, v);
                for (int i = 0; i < 40 && !standing(v.id()); i++) { stockFor(level, v, MarketPlace.Layout.SQUARE); MarketPlace.tickForTests(level, v); }
                MarketPlace.anySizeForTests = false;
                Kit.log("[VT] sq02 the market place: " + MarketPlace.line(v.id()) + "; held " + MarketPlace.heldLine(v.id()));
                if (!standing(v.id())) { helper.fail("the market place not built: " + MarketPlace.line(v.id())); return; }
                TownJobs.instantForTests(false);
                long day = level.getDayTime() / 24000L + 1;
                while (!Calendar.isMarketDay(day)) day++;
                level.setDayTime(day * 24000L + 1500L);
                return;
            }
            long t = level.getDayTime() % 24000L;
            if (level.getGameTime() < nextCount[0]) return;
            nextCount[0] = level.getGameTime() + EVERY;
            int at = 0, standingThere = 0;
            for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(id[0])) {
                if (!(a instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity f) || f.isBaby() || !MarketPlace.within(id[0], f.blockPosition())) continue;
                at++;
                if (IdleCensus.idle(f) && com.jrpetty.mcassistant.entity.Stalls.at(id[0], f.getUUID()) == null) standingThere++;
            }
            SquareCensus.Count c = SquareCensus.count(level, id[0]);
            boolean open = com.jrpetty.mcassistant.entity.Square.marketOpen(level, id[0]);
            Kit.log("[VT] sq02 " + String.format("%02d:%02d", (t / 1000 + 6) % 24, t % 1000 * 60 / 1000) + (open ? " OPEN " : " shut ")
                + at + " at the market place (" + standingThere + " standing about there); square: " + c.line());
            if (open) { most[0] = Math.max(most[0], at); squareMost[0] = Math.max(squareMost[0], c.idle()); }
            else if (t > 11500L + 1000) { after[0] = Math.max(after[0], standingThere); afterCounts[0]++; }
            if (t >= 11500L + 3000) {
                Kit.Expect expect = new Kit.Expect();
                expect.that(most[0] >= 4, "folk at the market place in market hours: " + most[0]);
                expect.that(squareMost[0] <= 6, "not standing about the square meanwhile: " + squareMost[0]);
                expect.that(afterCounts[0] >= 3 && after[0] <= 2, "nobody standing about it after it closes (its sellers apart): " + after[0] + " over " + afterCounts[0] + " counts");
                TownJobs.instantForTests(true);
                if (expect.clean()) helper.succeed();
                else helper.fail(expect.summary());
            }
        });
    }

    static boolean standing(UUID village) {
        MarketPlace.Site s = MarketPlace.site(village);
        return s != null && MarketPlace.stalls(village).size() == s.layout().stalls && MarketPlace.line(village).contains("standing");
    }

    /** What a layout's whole bill comes to, put into the town's stores (a test's town has no masons to make it). */
    static void stockFor(ServerLevel level, Villages.Village v, MarketPlace.Layout l) {
        for (java.util.Map.Entry<net.minecraft.world.item.Item, Integer> e : MarketPlace.billForTests(level, v, l).entrySet()) {
            net.minecraft.world.item.Item it = e.getKey();
            int need = e.getValue() - com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), x -> x.is(it));
            while (need > 0) {
                int k = Math.min(need, it.getDefaultMaxStackSize());
                com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(it, k));
                need -= k;
            }
        }
    }

    /** What of a layout's bill the stores hold less of than it asks. */
    static String shortOf(ServerLevel level, Villages.Village v, MarketPlace.Layout l) {
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<net.minecraft.world.item.Item, Integer> e : MarketPlace.billForTests(level, v, l).entrySet()) {
            net.minecraft.world.item.Item it = e.getKey();
            int have = com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), x -> x.is(it));
            if (have < e.getValue()) sb.append(it).append(' ').append(have).append('/').append(e.getValue()).append(", ");
        }
        return sb.toString();
    }

    // ============================================================ sq03: newcomers camp at the edge

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "sq03_newcomers_camp")
    public static void sq03_newcomers_camp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        com.jrpetty.mcassistant.entity.Square.resetForTests();
        level.setDayTime(1000);
        int cx = X + 12000;
        Kit.hold(level, cx, Z, 150);
        Kit.prepare(level, cx, Z, 150);
        BlockPos heart = Kit.surface(level, cx, Z);
        int stood = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raiseParty(level, heart, 0F, 34);
        Villages.Village v = Villages.nearest(level, heart, 64);
        helper.assertTrue(v != null && stood == 34, "a town of thirty-four: " + stood);
        UUID id = v.id();
        Kit.stockForGrowth(level, v);
        Villages.ageForTests(id, Villages.Age.IRON);
        int houses = 0;
        for (int i = 0; i < 3; i++) if (AdminTools.buildProject(level, v, "house", false).ok()) houses++;
        com.jrpetty.mcassistant.entity.Settlers.liveForTests(true, -1);
        String pid;
        try {
            pid = com.jrpetty.mcassistant.entity.Settlers.drawnForTests(level, v, 4);
            helper.assertTrue(pid != null, "a household sets out");
            com.jrpetty.mcassistant.entity.Newcomers.arriveForTests(level, pid);
        } finally {
            com.jrpetty.mcassistant.entity.Settlers.liveForTests(false, -1);
        }
        List<com.jrpetty.mcassistant.entity.VillageFolkEntity> them = com.jrpetty.mcassistant.entity.Newcomers.membersForTests(level, pid);
        int inSquare = 0, beds = 0;
        for (com.jrpetty.mcassistant.entity.VillageFolkEntity f : them) {
            if (f.bedPos() == null) continue;
            beds++;
            if (com.jrpetty.mcassistant.entity.Square.within(f.bedPos(), heart, com.jrpetty.mcassistant.entity.Square.NEAR)) inSquare++;
        }
        Kit.log("[VT] sq03 " + houses + " houses; the newcomers: " + them.size() + ", " + beds + " with a bed, " + inSquare + " of them by the heart");
        int fin = inSquare, bedsF = beds;
        // [open98] A bed each of their own; never the town's shortfall besides (thirty-four folk and three houses).
        int brought = com.jrpetty.mcassistant.entity.Settlers.broughtForTests();
        Kit.log("[VT] sq03 beds they brought: " + brought + " for " + them.size() + "; the town has " + Villages.housing(id) + " for " + Villages.headcount(id));
        helper.assertTrue(brought <= them.size(), "a bed each of their own and no more: " + brought + " for " + them.size());
        helper.runAtTickTime(1600, () -> {
            int standing = 0;
            for (com.jrpetty.mcassistant.entity.VillageFolkEntity f : them) {
                if (com.jrpetty.mcassistant.entity.Square.in(f) && com.jrpetty.mcassistant.entity.IdleCensus.idle(f)) standing++;
                Kit.log("[VT] sq03   " + f.debugLine());
            }
            Kit.Expect expect = new Kit.Expect();
            expect.that(bedsF >= 3, "their bedding laid: " + bedsF);
            expect.that(fin == 0, "none of it in the square: " + fin);
            expect.that(standing <= 1, "not standing about the square by day: " + standing);
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }

    /**
     * The blocks of a market place and a few round it, one "x y z block[props]" a line, for a picture of it (where the
     * scratch folder named by -Dmca.shots is set; nowhere else).
     */
    static void dump(ServerLevel level, Villages.Village v, MarketPlace.Site s, String name) {
        String dir = System.getProperty("mca.shots", System.getenv("MCA_SHOTS"));
        if (dir == null || dir.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(s.layout()).append(' ').append(s.front()).append(" heart ").append(v.centre().toShortString()).append('\n');
        for (int x = s.x0() - 4; x <= s.x1() + 4; x++) {
            for (int z = s.z0() - 4; z <= s.z1() + 4; z++) {
                for (int y = s.y() - 1; y <= s.y() + 7; y++) {
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(new BlockPos(x, y, z));
                    if (st.isAir()) continue;
                    sb.append(x - s.x0()).append(' ').append(y - s.y()).append(' ').append(z - s.z0()).append(' ')
                        .append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath());
                    if (st.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING))
                        sb.append(':').append(st.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING).getName());
                    sb.append('\n');
                }
            }
        }
        try {
            java.nio.file.Files.writeString(java.nio.file.Path.of(dir, name + ".txt"), sb.toString());
        } catch (java.io.IOException e) {
            Kit.log("[VT] sq04 could not write " + name + ": " + e);
        }
    }

    /** Room in the stores for a market hall's makings: a row of chests by the heart (a test's town keeps one or two). */
    static void bigStores(ServerLevel level, Villages.Village v) {
        for (int dz : new int[]{ -5, 5 }) {
            for (int dx = -4; dx <= 4; dx++) {
                BlockPos at = Kit.surface(level, v.centre().getX() + dx, v.centre().getZ() + dz);
                if (at == null || !level.getBlockState(at).isAir()) continue;
                level.setBlock(at, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
                com.jrpetty.mcassistant.entity.ZoneChests.mark(level, at);           // the town's stores' name on it
            }
        }
    }

    /** The old corner stalls as an old world has them, half built: posts, a barrel or two, half an awning, at each corner. */
    static void halfStalls(ServerLevel level, Villages.Village v) {
        for (int[] c : new int[][]{ { 8, 8 }, { -8, 8 }, { 8, -8 }, { -8, -8 } }) {
            BlockPos g = Kit.surface(level, v.centre().getX() + c[0], v.centre().getZ() + c[1]);
            if (g == null) continue;
            for (int[] p : new int[][]{ { -1, -2 }, { 1, -2 }, { -1, 2 } }) {
                for (int h = 0; h <= 2; h++) put(level, g.offset(p[0], h, p[1]), net.minecraft.world.level.block.Blocks.SPRUCE_FENCE);
            }
            put(level, g.offset(-1, 0, 0), net.minecraft.world.level.block.Blocks.BARREL);
            put(level, g.offset(-1, 0, -1), net.minecraft.world.level.block.Blocks.BARREL);
            for (int a = -2; a <= 0; a++) put(level, g.offset(0, 3, a), (a & 1) == 0 ? net.minecraft.world.level.block.Blocks.RED_WOOL : net.minecraft.world.level.block.Blocks.WHITE_WOOL);
        }
    }

    private static void put(ServerLevel level, BlockPos at, net.minecraft.world.level.block.Block b) {
        if (level.getBlockState(at).isAir() || level.getBlockState(at).canBeReplaced()) level.setBlock(at, b.defaultBlockState(), 3);
    }

    /** Barrels, wool and fence posts at the square's four corners (where the old stalls stood). */
    static int oldStallBlocks(ServerLevel level, Villages.Village v) {
        int n = 0;
        for (int[] c : new int[][]{ { 8, 8 }, { -8, 8 }, { 8, -8 }, { -8, -8 } }) {
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int up = -1; up <= 5; up++) {
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(v.centre().offset(c[0] + dx, up, c[1] + dz));
                if (st.is(net.minecraft.world.level.block.Blocks.BARREL) || st.is(net.minecraft.tags.BlockTags.WOOL)
                    || st.is(net.minecraft.world.level.block.Blocks.SPRUCE_FENCE)) n++;
            }
        }
        return n;
    }

    // ============================================================ sq04: every layout, whole, and moving up

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "sq04_market_layouts")
    public static void sq04_market_layouts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        TownJobs.instantForTests(true);
        level.setDayTime(2000);
        int cx = X + 18000, cz = Z;
        BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.MEADOW, cx, cz, 90, 2904);
        boolean was = com.jrpetty.mcassistant.VillageCommands.SPAWNAT_LEVELS;
        com.jrpetty.mcassistant.VillageCommands.SPAWNAT_LEVELS = false;
        Kit.command(level, "village spawnat " + cx + " " + cz + " 16");
        com.jrpetty.mcassistant.VillageCommands.SPAWNAT_LEVELS = was;
        Villages.Village v = Villages.nearest(level, new BlockPos(cx, 0, cz), 96);
        helper.assertTrue(v != null, "a town");
        Villages.ageForTests(v.id(), Villages.Age.IRON);
        helper.runAtTickTime(40, () -> {
            bigStores(level, v);
            Kit.log("[VT] sq04 the stores: " + Villages.storeChests(level, v.id()).size() + " chests");
            Kit.Expect expect = new Kit.Expect();
            // The old way first, for the comparison: the four corner stalls on the square (as an old world has them).
            halfStalls(level, v);
            MarketPlace.Site sq = new MarketPlace.Site(MarketPlace.Layout.ROW, v.centre().getX() - 13, v.centre().getZ() - 13,
                v.centre().getX() + 13, v.centre().getZ() + 13, net.minecraft.core.Direction.NORTH, v.centre().getY());
            int oldBefore = oldStallBlocks(level, v);
            dump(level, v, sq, "sq04-square-before");
            MarketPlace.anySizeForTests = true;
            java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> before = null;
            MarketPlace.Site was0 = null;
            try {
                for (MarketPlace.Layout l : MarketPlace.Layout.values()) {
                    MarketPlace.chooseForTests(v.id(), l.name());
                    int ticks = 0;
                    for (; ticks < 60 && !standing(v.id()) || ticks < 60 && MarketPlace.site(v.id()) != null && MarketPlace.site(v.id()).layout() != l; ticks++) {
                        stockFor(level, v, l);
                        MarketPlace.tickForTests(level, v);
                    }
                    if (!standing(v.id())) Kit.log("[VT] sq04 short: " + shortOf(level, v, l));
                    MarketPlace.Site s = MarketPlace.site(v.id());
                    Kit.log("[VT] sq04 " + l + ": " + MarketPlace.line(v.id()) + " after " + ticks + " visits; held " + MarketPlace.heldLine(v.id())
                        + "; " + MarketPlace.costLine(level, v, l) + "; ground refused: " + MarketPlace.whyNotForTests());
                    expect.that(s != null && s.layout() == l && standing(v.id()), l + " built whole: " + MarketPlace.line(v.id()));
                    if (s == null) continue;
                    String bad = MarketPlace.auditForTests(level, v);
                    expect.that(bad.isEmpty(), l + " sound: " + bad);
                    dump(level, v, s, "sq04-" + l.name().toLowerCase(java.util.Locale.ROOT));
                    // The old place, moved up from: nothing of it left standing off the new one.
                    if (before != null) {
                        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> now = MarketPlace.drawingForTests(level, v);
                        int debris = 0;
                        for (java.util.Map.Entry<BlockPos, net.minecraft.world.level.block.state.BlockState> e : before.entrySet()) {
                            if (now.containsKey(e.getKey()) || e.getKey().getY() < was0.y()) continue;
                            if (level.getBlockState(e.getKey()).getBlock() == e.getValue().getBlock()) debris++;
                        }
                        expect.that(debris == 0, l + ": nothing of the old " + was0.layout() + " left standing: " + debris);
                    }
                    before = MarketPlace.drawingForTests(level, v);
                    was0 = s;
                }
            } finally {
                MarketPlace.anySizeForTests = false;
                TownJobs.instantForTests(true);
            }
            int oldAfter = oldStallBlocks(level, v);
            dump(level, v, sq, "sq04-square-after");
            Kit.log("[VT] sq04 the old corner stalls on the square: " + oldBefore + " blocks before, " + oldAfter + " after");
            expect.that(oldBefore > 0 && oldAfter == 0, "the old corner stalls cleared off the square: " + oldBefore + " -> " + oldAfter);
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }
}
