package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Settlers;
import com.jrpetty.mcassistant.entity.TownLod;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.FoundingPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * [ages7] The ages on real ground: a town founded with nothing but its packs, the works done by hand, the crops at the
 * game's own pace and the road open (settlers, households drawn by the work), run day after day at speed, and what its age
 * is waiting on logged every morning ("[AS]" lines): the age, the roll, homes, tents and beds, the stores, and every want
 * the age still has with how far short it is. Three towns, each on its own ground: twenty on rolling turf over stone and
 * ore with woods and water (the econ soak's ground), ten in hilly woods, and a big party of thirty-two.
 *
 * <p>It fails if a town is not out of the Wood Age by {@link #STONE_BY}, or an age want stands unmet for more than
 * {@link #STUCK_DAYS} mornings with no headway on it. Long (a dozen game days each): optional, not in the usual batteries.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class AgeSoakGameTests {

    private static final int Z = 98000;
    /** Mornings each soak runs. */
    static final int DAYS = 12;
    /** The morning by which a town should be out of the Wood Age. */
    static final int STONE_BY = 7;
    /** Mornings a want may stand unmet with no headway before it counts as stuck. */
    static final int STUCK_DAYS = 5;

    /** [ages7] The storehouse guard: standing, its store formed, by this morning, and sited within so many blocks of the heart. */
    static final int SHED_BY = 3, SHED_NEAR = 40;

    /** The lie of the land: how much it rolls by the heart, how far out the woods start, how many woods and trees. */
    record Terrain(String name, double roll, int woods, int perWood, int scatter, int clear, int woodsFrom, double tilt, int lake) {}

    static final Terrain ROLLING = new Terrain("rolling", 1.0, 7, 25, 160, 50, 70, 0, 0);
    static final Terrain FOREST = new Terrain("forest hills", 2.6, 12, 40, 420, 28, 34, 0, 0);
    /** [ages7] A hillside: the ground rising a block in every six across the town, rolling as well. */
    static final Terrain SLOPE = new Terrain("hillside", 1.4, 7, 25, 160, 50, 70, 1.7, 0);
    /** [ages7] By water: a lake fourteen across, its near shore thirty blocks from the heart. */
    static final Terrain WATER = new Terrain("lakeside", 1.0, 7, 25, 160, 50, 70, 0, 38);

    @GameTest(template = "empty", timeoutTicks = 24000 * (DAYS + 3), batch = "as01_rolling_twenty", required = false)
    public static void as01_rolling_twenty(GameTestHelper helper) {
        run(helper, "rolling20", 17_500_000, 20, ROLLING, 6301);
    }

    @GameTest(template = "empty", timeoutTicks = 24000 * (DAYS + 3), batch = "as02_forest_ten", required = false)
    public static void as02_forest_ten(GameTestHelper helper) {
        run(helper, "forest10", 18_100_000, 10, FOREST, 7702);
    }

    @GameTest(template = "empty", timeoutTicks = 24000 * (DAYS + 3), batch = "as03_big_party", required = false)
    public static void as03_big_party(GameTestHelper helper) {
        run(helper, "big32", 18_700_000, 32, ROLLING, 8803);
    }

    /**
     * [ages7] The storehouse guard: a town of twenty founded with its packs on the rolling ground, three mornings at speed. Its
     * storehouse must be begun by the first morning, standing with its store formed (the twenty-seven units joined) by the
     * third, and sited by the heart: on r5 a real-ground town's list read "house, storage, shelter, well" on its first day
     * (every party come for the work asked for a house, and the house went first) and its storehouse stood on its sixth.
     */
    @GameTest(template = "empty", timeoutTicks = 24000 * (SHED_BY + 2), batch = "as04_storehouse_rolling")
    public static void as04_storehouse_rolling(GameTestHelper helper) {
        Soak s = run(helper, "shed20", 19_300_000, 20, ROLLING, 6301);
        s.days = SHED_BY;
        s.shedOnly = true;
    }

    /** [ages7] The storehouse guard on a hillside, in hilly woods (a thinned wood near the heart), and by a lake: optional. */
    @GameTest(template = "empty", timeoutTicks = 24000 * (SHED_BY + 2), batch = "as05_storehouse_hillside", required = false)
    public static void as05_storehouse_hillside(GameTestHelper helper) {
        Soak s = run(helper, "shedslope", 19_900_000, 20, SLOPE, 9104);
        s.days = SHED_BY;
        s.shedOnly = true;
    }

    @GameTest(template = "empty", timeoutTicks = 24000 * (SHED_BY + 2), batch = "as06_storehouse_forest", required = false)
    public static void as06_storehouse_forest(GameTestHelper helper) {
        Soak s = run(helper, "shedwood", 20_500_000, 12, FOREST, 9205);
        s.days = SHED_BY;
        s.shedOnly = true;
    }

    @GameTest(template = "empty", timeoutTicks = 24000 * (SHED_BY + 2), batch = "as07_storehouse_lakeside", required = false)
    public static void as07_storehouse_lakeside(GameTestHelper helper) {
        Soak s = run(helper, "shedlake", 21_100_000, 20, WATER, 9306);
        s.days = SHED_BY;
        s.shedOnly = true;
    }

    /** [tents] The tents guard: the most of the town that may sleep in tents at the edge on mornings {@link #TENTS_FROM} to the end. */
    static final double TENTS_MOST = 0.30;
    static final int TENTS_FROM = 8, TENTS_DAYS = 10;

    /**
     * [tents] The tents guard: the econ soak's town of twenty on its rolling ground, ten mornings with the road open. From
     * the eighth morning no more than three in ten of its folk may sleep in tents at the edge, and it must still grow (more
     * folk on the tenth morning than on the second) and build homes. On 0.372 the econ soak's town had forty of its
     * eighty-four in tents on its tenth morning and a hundred and thirty-seven of its hundred and eighty-five on its
     * eighteenth, with seven houses: households kept coming to a town with nowhere to put them, and its builders raised a
     * café, a tavern and a school instead of houses. Long (ten game days): optional, not in the usual batteries.
     */
    @GameTest(template = "empty", timeoutTicks = 24000 * (TENTS_DAYS + 3), batch = "as08_tents_rolling", required = false)
    public static void as08_tents_rolling(GameTestHelper helper) {
        Soak s = run(helper, "tents20", 21_700_000, 20, ROLLING, 6301);
        s.days = TENTS_DAYS;
        s.tentsGuard = true;
    }

    static Soak run(GameTestHelper helper, String name, int cx, int folk, Terrain t, long seed) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        EconSoakGameTests.live(level, true);
        int r = 176;
        int outer = FoundingPlan.coreRadius(folk) + FoundingPlan.BAND_MAX + 16;
        Kit.hold(level, cx, Z, Math.max(outer, r + 8));
        Kit.prepare(level, cx, Z, Math.max(outer, r + 8));
        ground(level, cx, Z, r, seed, t);
        BlockPos heart = Kit.surface(level, cx, Z);
        level.setDayTime(1000);
        Kit.log("[AS] " + name + " ground (" + t.name() + "): " + Kit.census(level, cx, Z, 60));
        Kit.log("[AS] " + name + " found " + folk + ": " + Kit.command(level, "village found " + folk + " " + cx + " " + Z));
        TownLod.forceForTests(level.getServer(), TownLod.Lod.FULL);
        level.getServer().tickRateManager().setTickRate(10000.0F);
        Soak s = new Soak(helper, level, heart, name);
        helper.onEachTick(() -> {
            try {
                s.tick();
            } catch (RuntimeException ex) {
                Kit.log("[AS] " + name + " threw " + ex);
                for (StackTraceElement el : ex.getStackTrace()) { Kit.log("[AS]    at " + el); if (el.getClassName().contains("gametest")) break; }
                end(helper, level, "threw " + ex);
            }
        });
        return s;
    }

    // ------------------------------------------------------------------ the ground

    /**
     * The econ soak's ground (turf over earth over twenty of stone with coal, iron, copper and a little gold, a stream and
     * ponds, woods of wild oak and birch, grass, cattle and sheep), with how much it rolls and how wooded it is set by the
     * terrain: rolling turf with its woods from seventy out, or hills by the heart in woods from thirty out.
     */
    static void ground(ServerLevel level, int cx, int cz, int r, long seed, Terrain t) {
        TerraformGameTests.Land l = new TerraformGameTests.Land(level);
        int base = level.getMinBuildHeight() + 1, b = base + 22;
        RandomSource rnd = RandomSource.create(seed);
        double p1 = rnd.nextDouble() * 6, p2 = rnd.nextDouble() * 6, p3 = rnd.nextDouble() * 6;
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(),
            water = Blocks.WATER.defaultBlockState(), sand = Blocks.SAND.defaultBlockState(), gravel = Blocks.GRAVEL.defaultBlockState();
        int[][] hs = new int[2 * r + 1][2 * r + 1];
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                double roll = t.roll() * (1.6 * Math.sin(dx / 15.0 + p1) * Math.cos(dz / 19.0 + p2) + 0.8 * Math.sin((dx - dz) / 9.0 + p3));
                double far = Math.max(0, d - 70) / 106.0;
                double knolls = far * (5 + 5 * Math.sin(dx / 23.0 + p2) * Math.sin(dz / 21.0 + p1));
                int h = b + (int) Math.round(roll + knolls + t.tilt() * dx / 10.0);
                hs[dx + r][dz + r] = h;
                int sx = dz - 110 - (int) Math.round(9 * Math.sin(dx / 17.0));
                boolean stream = Math.abs(sx) <= 1 && dx > -r + 4;
                BlockState top = knolls > 6.5 ? stone : grass;
                if (stream) {
                    TerraformGameTests.column(l, cx + dx, cz + dz, base, b - 2, gravel, dirt, stone);
                    l.put(cx + dx, b - 1, cz + dz, water);
                    hs[dx + r][dz + r] = b - 2;
                    continue;
                }
                if (Math.abs(sx) == 2) top = sand;
                TerraformGameTests.column(l, cx + dx, cz + dz, base, h, top, top == stone ? stone : dirt, stone);
                for (int y = base + 1; y < h - 3; y++) {
                    int roll2 = rnd.nextInt(1000);
                    Block ore = roll2 < 14 ? Blocks.COAL_ORE : roll2 < 22 ? Blocks.IRON_ORE : roll2 < 27 ? Blocks.COPPER_ORE : roll2 < 28 ? Blocks.GOLD_ORE
                        : roll2 < 29 && y < base + 8 ? Blocks.DIAMOND_ORE : null;
                    if (ore != null) l.put(cx + dx, y, cz + dz, ore.defaultBlockState());
                }
            }
        }
        int[][] ponds = t.lake() > 0 ? new int[][]{ { 64, -58 }, { -82, 30 }, { 20, 92 }, { -40, -120 }, { t.lake(), 0 } }
            : new int[][]{ { 64, -58 }, { -82, 30 }, { 20, 92 }, { -40, -120 } };
        for (int[] p : ponds) {
            int pr = t.lake() > 0 && p[0] == t.lake() && p[1] == 0 ? 8 : 5;          // the lake by the heart, the rest ponds
            for (int dx = -pr; dx <= pr; dx++) for (int dz = -pr; dz <= pr; dz++) {
                if (dx * dx + dz * dz > pr * pr - 3) continue;
                int x = p[0] + dx, z = p[1] + dz;
                if (Math.abs(x) > r || Math.abs(z) > r) continue;
                int h = hs[x + r][z + r];
                for (int y = h - 1; y <= h + 6; y++) l.put(cx + x, y, cz + z, y <= h - 1 ? water : Blocks.AIR.defaultBlockState());
                l.put(cx + x, h - 2, cz + z, dirt);
                hs[x + r][z + r] = h - 2;
            }
        }
        List<int[]> trees = new ArrayList<>();
        for (int i = 0; i < t.woods(); i++) {
            double a = i * Math.PI * 2 / t.woods() + 0.4;
            int dist = t.woodsFrom() + rnd.nextInt(80);
            int wx = (int) Math.round(Math.cos(a) * dist), wz = (int) Math.round(Math.sin(a) * dist);
            int n = t.perWood() + rnd.nextInt(16);
            for (int k = 0; k < n; k++) trees.add(new int[]{ wx - 14 + rnd.nextInt(29), wz - 14 + rnd.nextInt(29) });
        }
        for (int k = 0; k < t.scatter(); k++) {
            int tx = -r + 6 + rnd.nextInt(2 * r - 12), tz = -r + 6 + rnd.nextInt(2 * r - 12);
            if (tx * tx + tz * tz < t.clear() * t.clear()) continue;
            trees.add(new int[]{ tx, tz });
        }
        Set<Long> taken = new HashSet<>();
        int planted = 0;
        for (int[] tr : trees) {
            int tx = tr[0], tz = tr[1];
            if (Math.abs(tx) > r - 4 || Math.abs(tz) > r - 4 || tx * tx + tz * tz < t.clear() * t.clear()) continue;
            if (!taken.add(((long) (tx >> 2) << 32) ^ (tz >> 2 & 0xffffffffL))) continue;
            int h = hs[tx + r][tz + r];
            if (!l.get(cx + tx, h, cz + tz).is(Blocks.GRASS_BLOCK)) continue;
            boolean birch = rnd.nextInt(4) == 0;
            TerraformGameTests.wildTree(l, cx + tx, h + 1, cz + tz, 4 + rnd.nextInt(3), 2, birch ? Blocks.BIRCH_LOG : Blocks.OAK_LOG,
                birch ? Blocks.BIRCH_LEAVES : Blocks.OAK_LEAVES, false, false);
            planted++;
        }
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int h = hs[dx + r][dz + r];
                BlockState under = l.get(cx + dx, h, cz + dz);
                if (!l.get(cx + dx, h + 1, cz + dz).isAir()) continue;
                if (under.is(Blocks.SAND) && rnd.nextInt(6) == 0) {
                    l.put(cx + dx, h + 1, cz + dz, Blocks.SUGAR_CANE.defaultBlockState());
                    l.put(cx + dx, h + 2, cz + dz, Blocks.SUGAR_CANE.defaultBlockState());
                    continue;
                }
                if (!under.is(Blocks.GRASS_BLOCK)) continue;
                int roll = rnd.nextInt(100);
                BlockState st = roll < 18 ? Blocks.SHORT_GRASS.defaultBlockState() : roll < 20 ? Blocks.DANDELION.defaultBlockState()
                    : roll < 21 ? Blocks.POPPY.defaultBlockState() : null;
                if (st != null) l.put(cx + dx, h + 1, cz + dz, st);
            }
        }
        l.done();
        for (int x = (cx - r) >> 4; x <= (cx + r) >> 4; x++)
            for (int z = (cz - r) >> 4; z <= (cz + r) >> 4; z++) level.getChunkSource().getLightEngine().retainData(new net.minecraft.world.level.ChunkPos(x, z), true);
        Kit.cows(level, cx - 70, cz + 50, 6);
        Kit.cows(level, cx + 75, cz + 40, 6);
        Kit.cows(level, cx + 20, cz - 80, 5);
        for (int i = 0; i < 6; i++) {
            var sheep = net.minecraft.world.entity.EntityType.SHEEP.create(level);
            if (sheep == null) continue;
            BlockPos p = Kit.surface(level, cx - 60 + i * 2, cz - 70);
            sheep.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
            level.addFreshEntity(sheep);
        }
        Kit.log("[AS] laid the ground (" + t.name() + "): " + planted + " wild trees, " + ponds.length + " ponds, a stream, stone and ore under all of it");
    }

    // ------------------------------------------------------------------ the soak

    static final class Soak {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos heart;
        final String name;
        UUID id;
        int day0;
        long lastDay = -1, midLogged = -1;
        /** The morning each age was reached (the Wood Age on day 0). */
        final Map<Villages.Age, Integer> reached = new LinkedHashMap<>();
        /** Each want unmet: how far along it has been at best (in thousandths), and the morning it last got further (or was first seen). */
        final Map<String, int[]> held = new TreeMap<>();
        /** The worst stretch any want stood with no headway, and which. */
        int worstStuck;
        String worstWant = "";
        /** [ages7] The morning the storehouse was first seen begun, built, and its store formed (-1: not yet); how far out. */
        int shedBegun = -1, shedBuilt = -1, shedFormed = -1, shedDist = -1;
        /** The mornings the soak runs (its own, or DAYS). */
        int days = DAYS;
        /** [ages7] Fail on the storehouse alone (the storehouse guard), not the ages. */
        boolean shedOnly;
        /** [tents] Fail on the tents alone (the tents guard): their share from TENTS_FROM, growth and homes. */
        boolean tentsGuard;
        /** [tents] The worst share of the town in tents from TENTS_FROM, the morning it was, and the headcount by morning. */
        double worstTents = -1;
        int worstTentsDay = -1;
        final Map<Integer, Integer> pops = new TreeMap<>();
        final Map<Integer, Long> homesBy = new TreeMap<>();
        final List<String> curve = new ArrayList<>();

        Soak(GameTestHelper helper, ServerLevel level, BlockPos heart, String name) {
            this.helper = helper;
            this.level = level;
            this.heart = heart;
            this.name = name;
            EconSoakGameTests.listen();
        }

        void tick() {
            if (id == null) {
                if (Founding.near(level, heart, 8)) return;
                Villages.Village v = Villages.nearest(level, heart, 96);
                if (v == null) { if (helper.getTick() > 8000) end(helper, level, "no village founded"); return; }
                id = v.id();
                day0 = (int) (level.getDayTime() / 24000L);
                reached.put(Villages.ageOf(id), 0);
                Kit.log("[AS] " + name + " founded " + Villages.name(id) + " with " + Villages.headcount(id) + " on day " + day0);
                return;
            }
            Villages.Village town = Villages.get(id);
            if (town == null) { end(helper, level, "the town is gone"); return; }
            long day = level.getDayTime() / 24000L, t = level.getDayTime() % 24000L;
            Villages.Age age = Villages.ageOf(id);
            if (!reached.containsKey(age)) {
                reached.put(age, (int) (day - day0));
                Kit.log("[AS] " + name + " came into " + age.label + " on day " + (day - day0) + " with " + Villages.headcount(id) + " folk");
                held.clear();
            }
            if (t >= 5000 && t < 9000 && day != midLogged) {
                midLogged = day;
                EconSoakGameTests.safe("builders", () -> name + " day " + (day - day0) + " " + builders());
                if (shedOnly) Kit.log("[AS] " + name + " day " + (day - day0) + " midday " + storehouseLine(level, id));
            }
            // [tents] The guard keeps the road open: a town whose character closes its borders (its laws, by chance) would pass
            // it without the tents ever having been tested.
            if (tentsGuard && com.jrpetty.mcassistant.entity.LawBook.bordersClosed(id))
                com.jrpetty.mcassistant.entity.LawBook.setForTests(id, com.jrpetty.mcassistant.entity.LawBook.Law.BORDERS, 0);
            if (t >= 1200 && day != lastDay) {
                lastDay = day;
                int d = (int) (day - day0);
                morning(town, d);
                if (d >= days) finish(d);
            }
        }

        void morning(Villages.Village town, int d) {
            int heads = Villages.headcount(id), noBed = 0, kids = 0;
            for (AssistantEntity a : Villages.folkOf(id)) {
                if (!(a instanceof VillageFolkEntity f)) continue;
                if (f.isBaby()) { kids++; continue; }
                if (f.bedPos() == null) noBed++;
            }
            Villages.recountBeds(id);
            int houseBeds = Villages.bedsMadeUp(level, id);
            int room = Villages.housing(id);
            int tents = Settlers.tents(level, id);
            int radius = Villages.storesRadius(id);
            int food = Villages.stock(level, town.centre(), Villages.Task.FOOD, radius), logs = Villages.stock(level, town.centre(), Villages.Task.LOGS, radius),
                stone = Villages.stock(level, town.centre(), Villages.Task.STONE, radius), coal = Villages.stock(level, town.centre(), Villages.Task.COAL, radius),
                iron = Villages.stock(level, town.centre(), Villages.Task.IRON, radius);
            List<String> built = Villages.builtList(id);
            long houses = built.stream().filter(s -> s.equals("house")).count();
            long homes = built.stream().filter(EconSoakGameTests::home).count();
            Villages.Age age = Villages.ageOf(id);
            List<Villages.Need> needs = Villages.needs(level, id);
            StringBuilder ws = new StringBuilder();
            for (Villages.Need n : needs) {
                ws.append(ws.length() == 0 ? "" : "; ").append(n.what()).append(n.task() == Villages.Task.BUILD ? "" : " " + n.amount() + " short");
            }
            // [ages7] Every want of the age, met or not (Villages.ageTrack); a want unmet counts as stuck while it makes no headway.
            com.jrpetty.mcassistant.village.AgeTrack.Track track = Villages.ageTrack(level, id);
            StringBuilder tr = new StringBuilder();
            Set<String> now = new HashSet<>();
            for (com.jrpetty.mcassistant.village.AgeTrack.Row r : track.rows()) {
                tr.append(tr.length() == 0 ? "" : ", ").append(r.label()).append(r.met() ? " \u2714 " : " \u2718 ").append(r.amounts());
                if (r.met()) continue;
                now.add(r.label());
                int pct = Math.round(r.progress() * 1000);
                int[] h = held.get(r.label());
                if (h == null) held.put(r.label(), new int[]{ pct, d });
                else if (pct > h[0]) { h[0] = pct; h[1] = d; }
            }
            held.keySet().retainAll(now);
            for (Map.Entry<String, int[]> e : held.entrySet()) {
                int stuck = d - e.getValue()[1];
                if (stuck > worstStuck) { worstStuck = stuck; worstWant = e.getKey() + " (" + age.label + ", no headway from day " + e.getValue()[1] + " to " + d + ")"; }
            }
            Kit.log("[AS] " + name + " day " + d + " " + age.label + " -> " + track.goal() + " (" + track.metCount() + " of " + track.rows().size() + "): " + tr
                + " | " + track.waitingLine(0));
            double share = heads <= 0 ? 0 : tents / (double) heads;
            pops.put(d, heads);
            homesBy.put(d, homes);
            if (d >= TENTS_FROM && share > worstTents) { worstTents = share; worstTentsDay = d; }
            String line = String.format(Locale.ROOT, "D%d %s pop %d kids %d | houses %d homes %d going %d tents %d (%d%%) | room %d houseBeds %d noBed %d | food %d logs %d stone %d coal %d iron %d | next %s | wants: %s",
                d, age.name(), heads, kids, houses, homes, Villages.sitesOf(id).size(), tents, Math.round(share * 100), room, houseBeds, noBed, food, logs, stone, coal, iron,
                Villages.nextProject(id), ws.length() == 0 ? "none" : ws);
            curve.add(line);
            Kit.log("[AS] " + name + " " + line);
            Kit.log("[AS] " + name + " day " + d + " built " + built + "; going up " + Villages.sitesOf(id).keySet() + "; list " + Villages.projectsWanted(id)
                + "; crews " + Villages.crewsReport(id, level.getGameTime()));
            EconSoakGameTests.safe("growth", () -> name + " day " + d + " growth: " + Villages.growthNote(level, id) + "; " + Settlers.drawLine(level, town));
            EconSoakGameTests.safe("materials", () -> name + " day " + d + " " + materials(level, id));
            EconSoakGameTests.safe("picks", () -> name + " day " + d + " " + picksLine(id));   // [irontools] the miners' picks
            Kit.log("[AS] " + name + " day " + d + " " + storehouseLine(level, id));
            trackStorehouse(d);
        }

        /** [irontools] The miners and their best picks: "miners 12: none 1, stone 8, iron 3, diamond 0". */
        static String picksLine(java.util.UUID id) {
            int[] by = new int[5];
            int miners = 0;
            for (AssistantEntity a : Villages.folkOf(id)) {
                if (a.isBaby() || a.stationTask() != com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.MINE) continue;
                miners++;
                by[Math.max(0, Math.min(4, a.pickTierCarried()))]++;
            }
            return "picks: miners " + miners + ": none " + by[0] + ", wood/gold " + by[1] + ", stone " + by[2] + ", iron " + by[3] + ", diamond " + by[4];
        }

        /** [ages7] When the storehouse was begun, built and its store formed, by the morning. */
        void trackStorehouse(int d) {
            BlockPos at = Villages.builtAt(id, "storage");
            Villages.Site site = Villages.sitesOf(id).get("storage");
            BlockPos where = at != null ? at : site != null ? site.anchor() : null;
            if (where != null) {
                Villages.Village v = Villages.get(id);
                shedDist = (int) Math.round(Math.sqrt(Math.pow(where.getX() - v.centre().getX(), 2) + Math.pow(where.getZ() - v.centre().getZ(), 2)));
                if (shedBegun < 0) shedBegun = d;
            }
            if (Villages.hasBuilt(id, "storage") && shedBuilt < 0) shedBuilt = d;
            if (com.jrpetty.mcassistant.entity.Storehouses.storeFor(level, id) != null && shedFormed < 0) shedFormed = d;
        }

        /**
         * [tents] Where the town's building blocks are: in its stores, and in its folk's packs by trade (a builder's load for
         * the building it leads counted apart), so a soak shows whether the houses wait on stone and timber nobody has, or
         * on stone and timber somebody is carrying.
         */
        static String materials(ServerLevel level, UUID id) {
            Map<String, int[]> byTrade = new TreeMap<>();
            int[] lead = new int[3];
            java.util.function.Predicate<net.minecraft.world.item.ItemStack> cob = st -> st.is(net.minecraft.world.item.Items.COBBLESTONE)
                || st.is(net.minecraft.world.item.Items.COBBLED_DEEPSLATE) || st.is(net.minecraft.world.item.Items.STONE);
            java.util.function.Predicate<net.minecraft.world.item.ItemStack> logsP = st -> st.is(net.minecraft.tags.ItemTags.LOGS);
            java.util.function.Predicate<net.minecraft.world.item.ItemStack> planksP = st -> st.is(net.minecraft.tags.ItemTags.PLANKS);
            for (AssistantEntity a : Villages.folkOf(id)) {
                if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
                int c = 0, l = 0, p = 0;
                for (net.minecraft.world.item.ItemStack st : f.getInventoryItems()) {
                    if (cob.test(st)) c += st.getCount();
                    else if (logsP.test(st)) l += st.getCount();
                    else if (planksP.test(st)) p += st.getCount();
                }
                if (c + l + p == 0) continue;
                boolean leads = Villages.raising(f);
                int[] row = leads ? lead : byTrade.computeIfAbsent(f.stationTask().name().toLowerCase(Locale.ROOT), k -> new int[3]);
                row[0] += c;
                row[1] += l;
                row[2] += p;
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, int[]> e : byTrade.entrySet()) {
                int[] r = e.getValue();
                if (r[0] + r[1] + r[2] < 16) continue;
                sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(" ").append(r[0]).append("/").append(r[1]).append("/").append(r[2]);
            }
            int sc = Market.stock(level, id, cob), sl = Market.stock(level, id, logsP), sp = Market.stock(level, id, planksP);
            return "materials (stone/logs/planks): stores " + sc + "/" + sl + "/" + sp + "; builders at a build " + lead[0] + "/" + lead[1] + "/" + lead[2]
                + "; packs by trade {" + sb + "}; crews allowed " + Villages.crewsAllowed(id) + ", homes first " + Villages.homesFirst(id);
        }

        /** Who leads the build and why the rest do not. */
        String builders() {
            Map<String, Integer> notes = new TreeMap<>();
            for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isBaby()) {
                String n = f.brainNoteForBooks();
                if (n == null || !n.startsWith("build")) continue;
                n = n.replaceAll("[0-9-]+, ?[0-9-]+, ?[0-9-]+", "#");
                notes.merge(n.length() > 70 ? n.substring(0, 70) : n, 1, Integer::sum);
            }
            return "builders' notes " + notes;
        }

        void finish(int d) {
            Kit.log("[AS] " + name + " CURVE");
            for (String c : curve) Kit.log("[AS] " + name + " | " + c);
            StringBuilder ages = new StringBuilder();
            for (Map.Entry<Villages.Age, Integer> e : reached.entrySet()) ages.append(ages.length() == 0 ? "" : ", ").append(e.getKey().label).append(" day ").append(e.getValue());
            Kit.log("[AS] " + name + " AGES " + ages + "; worst want with no headway: " + worstStuck + " mornings, " + worstWant);
            Kit.log("[AS] " + name + " STOREHOUSE begun on morning " + shedBegun + ", built " + shedBuilt + ", store formed " + shedFormed + ", "
                + shedDist + " blocks from the heart");
            Kit.Expect e = new Kit.Expect();
            if (shedOnly) {
                e.that(shedBegun >= 0 && shedBegun <= 1, "the storehouse begun by the first morning: " + (shedBegun < 0 ? "never" : "morning " + shedBegun));
                e.that(shedBuilt >= 0 && shedBuilt <= SHED_BY, "the storehouse standing by morning " + SHED_BY + ": " + (shedBuilt < 0 ? "never" : "morning " + shedBuilt));
                e.that(shedFormed >= 0 && shedFormed <= SHED_BY, "its store formed by morning " + SHED_BY + ": " + (shedFormed < 0 ? "never" : "morning " + shedFormed));
                e.that(shedDist >= 0 && shedDist <= SHED_NEAR, "sited by the heart (" + SHED_NEAR + " blocks at most): " + shedDist);
                end(helper, level, e.clean() ? null : e.summary());
                return;
            }
            if (tentsGuard) {
                Kit.log("[AS] " + name + " TENTS worst share from morning " + TENTS_FROM + ": " + Math.round(worstTents * 100) + "% on morning "
                    + worstTentsDay + "; folk by morning " + pops + "; homes by morning " + homesBy);
                int p2 = pops.getOrDefault(2, 0), pEnd = pops.getOrDefault(d, 0);
                long h4 = homesBy.getOrDefault(4, 0L), hEnd = homesBy.getOrDefault(d, 0L);
                e.that(worstTents >= 0 && worstTents <= TENTS_MOST, "no more than " + Math.round(TENTS_MOST * 100) + "% in tents from morning " + TENTS_FROM
                    + ": " + Math.round(worstTents * 100) + "% on morning " + worstTentsDay);
                e.that(pEnd > p2, "the town still grows: " + p2 + " on morning 2, " + pEnd + " on morning " + d);
                e.that(hEnd >= h4 + 2, "and builds homes: " + h4 + " on morning 4, " + hEnd + " on morning " + d);
                end(helper, level, e.clean() ? null : e.summary());
                return;
            }
            Integer stone = reached.get(Villages.Age.STONE);
            e.that(stone != null && stone <= STONE_BY, "out of the Wood Age by day " + STONE_BY + ": " + (stone == null ? "never" : "day " + stone));
            e.that(worstStuck <= STUCK_DAYS, "no want stuck more than " + STUCK_DAYS + " mornings: " + worstStuck + ", " + worstWant);
            end(helper, level, e.clean() ? null : e.summary());
        }
    }

    /** [ages7] The storehouse as it stands: begun, going up or built, how far from the heart, and whether its store has formed. */
    static String storehouseLine(ServerLevel level, UUID id) {
        Villages.Village v = Villages.get(id);
        if (v == null) return "storehouse: no town";
        BlockPos at = Villages.builtAt(id, "storage");
        Villages.Site site = Villages.sitesOf(id).get("storage");
        String state = Villages.hasBuilt(id, "storage") ? "built" : site != null ? "going up" : "not begun";
        BlockPos where = at != null ? at : site != null ? site.anchor() : null;
        int dist = where == null ? -1 : (int) Math.round(Math.sqrt(Math.pow(where.getX() - v.centre().getX(), 2) + Math.pow(where.getZ() - v.centre().getZ(), 2)));
        boolean formed = com.jrpetty.mcassistant.entity.Storehouses.storeFor(level, id) != null;
        // [ages7] While it has no lot, why (each lot passed over, by reason) and how the plain's levelling stands.
        String why = site == null && at == null ? "; its last look: " + com.jrpetty.mcassistant.entity.SiteWhy.last(id, "storage")
            + "; " + com.jrpetty.mcassistant.entity.TownPlain.status(id) : "";
        String aside = Villages.setAsideWhy(id, "storage");
        return "storehouse " + state + (dist >= 0 ? " " + dist + " blocks from the heart" : "") + ", store " + (formed ? "formed" : "not formed")
            + ", units " + EconSoakGameTests.units(level, id) + (state.equals("built") ? "" : "; last set aside: " + aside) + why;
    }

    /** [ages7] A soak's morning line on the town's age: the age, every want of it met or not with its figures, and what it waits on. */
    static void logAges(String tag, ServerLevel level, UUID id, int d) {
        try {
            Kit.log(tag + " day " + d + " " + storehouseLine(level, id));
            com.jrpetty.mcassistant.village.AgeTrack.Track track = Villages.ageTrack(level, id);
            StringBuilder tr = new StringBuilder();
            for (com.jrpetty.mcassistant.village.AgeTrack.Row r : track.rows())
                tr.append(tr.length() == 0 ? "" : ", ").append(r.label()).append(r.met() ? " \u2714 " : " \u2718 ").append(r.amounts());
            Kit.log(tag + " day " + d + " age: " + Villages.ageOf(id).label + " (" + track.metCount() + " of " + track.rows().size() + " met): " + tr
                + " | " + track.waitingLine(0));
        } catch (RuntimeException ex) {
            Kit.log(tag + " day " + d + " age: (threw " + ex + ")");
        }
    }

    private static void end(GameTestHelper helper, ServerLevel level, String why) {
        EconSoakGameTests.live(level, false);
        level.getServer().tickRateManager().setTickRate(20.0F);
        TownLod.forceForTests(level.getServer(), null);
        if (why == null) helper.succeed(); else helper.fail(why);
    }
}
