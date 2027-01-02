package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Appropriations;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Settlers;
import com.jrpetty.mcassistant.entity.TownLod;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Wealth;
import com.jrpetty.mcassistant.village.FoundingPlan;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * [soak6] The town and its money together, on ground a world would give it: rolling turf over a deep bed of stone with
 * coal, iron, copper and a little gold in it, woods of wild trees all round, a stream and ponds, stony rises, grass. A town
 * of twenty founded with nothing but its packs, the works done by hand, the crops growing at the game's own pace, every
 * system a played world has at work (the cycle, confidence, the market maker, the taxes, the watch), and logged each
 * morning ("[ES]" lines): its roll against the folk alive (and every one gone, how), houses built and going up and tents,
 * food and work, the coin counted against its flows (drift flagged), the treasury, departments and taxes, purses (the
 * spread), firms, prices and wages, net worth (the folk's and the town's), rents and the cycle. x 16,300,000, z 94000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class EconSoakGameTests {

    private static final int X = 16_300_000, Z = 94000, R = 176;
    static final int DAYS = Integer.getInteger("es.days", 18);                // [econ7] eighteen: the eras take their time

    /** [econ7] Days past {@link #DAYS} the soak runs on, at most, while the town has had coin for under five. */
    static final int COIN_DAYS_MORE = 4;
    /** [econ8] Days of barter the soak watches a town for its Coin Day (its press, its gold, its reserve), up to the thirtieth. */
    static final int BARTER_RUN = 8, LAST_DAY = 30;

    /** [barter] The day a town on this ground must have come to barter by (the soak's days: day 0 the founding). */
    static final int BARTER_BY = 14;

    @GameTest(template = "empty", timeoutTicks = 24000 * (30 + 3), batch = "es01_town_soak")
    public static void es01_town_soak(GameTestHelper helper) {
        soak(helper, false);
    }

    /**
     * [barter] The barter guard: a town founded on the soak's ground, its twenty founders with nothing but their packs, comes
     * to barter by day {@link #BARTER_BY} (its food and its timber and stone to spare judged over the mornings, the stone in
     * its folk's packs and what its builders have drawn counted with the stores'). Ends the morning it takes to barter.
     */
    @GameTest(template = "empty", timeoutTicks = 24000 * (BARTER_BY + 3), batch = "es02_barter_guard")
    public static void es02_barter_guard(GameTestHelper helper) {
        soak(helper, true);
    }

    static void soak(GameTestHelper helper, boolean barterGuard) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        live(level, true);
        int cx = X, folk = 20;
        int outer = FoundingPlan.coreRadius(folk) + FoundingPlan.BAND_MAX + 16;
        Kit.hold(level, cx, Z, Math.max(outer, R + 8));
        Kit.prepare(level, cx, Z, Math.max(outer, R + 8));
        ground(level, cx, Z, R, 6301);
        BlockPos heart = Kit.surface(level, cx, Z);
        level.setDayTime(1000);
        Kit.log("[ES] ground: " + Kit.census(level, cx, Z, 60));
        Kit.log("[ES] found " + folk + ": " + Kit.command(level, "village found " + folk + " " + cx + " " + Z));
        TownLod.forceForTests(level.getServer(), TownLod.Lod.FULL);
        level.getServer().tickRateManager().setTickRate(10000.0F);
        Soak s = new Soak(helper, level, heart);
        s.barterGuard = barterGuard;
        helper.onEachTick(() -> {
            try {
                s.tick();
            } catch (RuntimeException ex) {
                Kit.log("[ES] threw " + ex);
                for (StackTraceElement el : ex.getStackTrace()) { Kit.log("[ES]    at " + el); if (el.getClassName().contains("gametest")) break; }
                end(helper, level, "threw " + ex);
            }
        });
    }

    // ------------------------------------------------------------------ the ground

    /**
     * Ground as a world gives it, round {@code cx, cz} out to {@code r}: turf over three of earth over stone twenty blocks
     * deep (coal, iron, copper, a little gold in it), gently rolling by the heart and rising to stony knolls further out,
     * a stream across one side and ponds, woods of wild oak and birch, scattered trees, grass and flowers, cattle and sheep.
     */
    static void ground(ServerLevel level, int cx, int cz, int r, long seed) {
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
                double roll = 1.6 * Math.sin(dx / 15.0 + p1) * Math.cos(dz / 19.0 + p2) + 0.8 * Math.sin((dx - dz) / 9.0 + p3);
                double far = Math.max(0, d - 70) / 106.0;                       // 0 by the town, 1 at the edge
                double knolls = far * (5 + 5 * Math.sin(dx / 23.0 + p2) * Math.sin(dz / 21.0 + p1));
                int h = b + (int) Math.round(roll + knolls);
                hs[dx + r][dz + r] = h;
                // A stream across the south-east, two to three wide, a block under the banks.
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
                // Ore in the stone under the earth: coal and iron common, copper, gold rare (a little more of it in the deepest
                // ten blocks, as the deep stone of a world has it: [econ7]).
                for (int y = base + 1; y < h - 3; y++) {
                    int roll2 = rnd.nextInt(1000);
                    int gold = y < base + 11 ? 31 : 28;
                    Block ore = roll2 < 14 ? Blocks.COAL_ORE : roll2 < 22 ? Blocks.IRON_ORE : roll2 < 27 ? Blocks.COPPER_ORE : roll2 < gold ? Blocks.GOLD_ORE : null;
                    if (ore != null) l.put(cx + dx, y, cz + dz, ore.defaultBlockState());
                }
            }
        }
        // Ponds: four, out past the first rings.
        int[][] ponds = { { 64, -58 }, { -82, 30 }, { 20, 92 }, { -40, -120 } };
        for (int[] p : ponds) {
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
                if (dx * dx + dz * dz > 22) continue;
                int x = p[0] + dx, z = p[1] + dz;
                if (Math.abs(x) > r || Math.abs(z) > r) continue;
                int h = hs[x + r][z + r];
                for (int y = h - 1; y <= h + 6; y++) l.put(cx + x, y, cz + z, y <= h - 1 ? water : Blocks.AIR.defaultBlockState());
                l.put(cx + x, h - 2, cz + z, dirt);
                hs[x + r][z + r] = h - 2;
            }
        }
        // Woods: seven, of twenty-five to forty wild trees each, from sixty to a hundred and sixty out; and trees scattered
        // over the open ground (none by the heart).
        List<int[]> trees = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            double a = i * Math.PI * 2 / 7 + 0.4;
            int dist = 70 + rnd.nextInt(80);
            int wx = (int) Math.round(Math.cos(a) * dist), wz = (int) Math.round(Math.sin(a) * dist);
            int n = 25 + rnd.nextInt(16);
            for (int k = 0; k < n; k++) trees.add(new int[]{ wx - 14 + rnd.nextInt(29), wz - 14 + rnd.nextInt(29) });
        }
        for (int k = 0; k < 160; k++) {
            int tx = -r + 6 + rnd.nextInt(2 * r - 12), tz = -r + 6 + rnd.nextInt(2 * r - 12);
            if (tx * tx + tz * tz < 50 * 50) continue;
            trees.add(new int[]{ tx, tz });
        }
        Set<Long> taken = new HashSet<>();
        int planted = 0;
        for (int[] t : trees) {
            int tx = t[0], tz = t[1];
            if (Math.abs(tx) > r - 4 || Math.abs(tz) > r - 4) continue;
            if (!taken.add(((long) (tx >> 2) << 32) ^ (tz >> 2 & 0xffffffffL))) continue;      // no two in one four-block cell
            int h = hs[tx + r][tz + r];
            if (!l.get(cx + tx, h, cz + tz).is(Blocks.GRASS_BLOCK)) continue;
            boolean birch = rnd.nextInt(4) == 0;
            TerraformGameTests.wildTree(l, cx + tx, h + 1, cz + tz, 4 + rnd.nextInt(3), 2, birch ? Blocks.BIRCH_LOG : Blocks.OAK_LOG,
                birch ? Blocks.BIRCH_LEAVES : Blocks.OAK_LEAVES, false, false);
            planted++;
        }
        // Grass and flowers on the turf; sugar cane by the stream.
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
        // Light worked out again over what was laid (the crops want it).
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
        Kit.log("[ES] laid the ground: " + planted + " wild trees, " + ponds.length + " ponds, a stream, stone and ore under all of it");
    }

    // ------------------------------------------------------------------ the soak

    /** What it knew of a folk when last seen: to say how it went when it is gone. */
    record Seen(VillageFolkEntity f, String name, String last) { }

    static final Map<UUID, String> DIED = new HashMap<>();
    static boolean listening;

    /** Every folk's death heard, with what took it (the soaks' "gone" lines say how each went). */
    static void listen() {
        DIED.clear();
        if (listening) return;
        listening = true;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (!(e.getEntity() instanceof VillageFolkEntity f)) return;
            var src = e.getSource();
            Entity by = src.getEntity();
            String line = src.getMsgId() + (by == null ? "" : " by " + by.getType().toShortString()) + " at "
                + f.blockPosition().toShortString() + " (hp " + Math.round(f.getHealth()) + ", aged " + f.ageYears() + ", food carried " + f.countFood() + ")";
            DIED.put(f.getUUID(), line);
            Kit.log("[DEATH] " + f.getAssistantName() + " of " + (f.ownerId() == null ? "nowhere" : Villages.name(f.ownerId())) + ": " + line);
        });
    }

    static final class Soak {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos heart;
        UUID id;
        int day0;
        long lastDay = -1, midLogged = -1;
        final Set<UUID> known = new HashSet<>();
        final Map<UUID, Seen> seen = new HashMap<>();
        int births, arrivals, leavings, deaths, vanished, colonised;
        final Map<String, Integer> gone = new TreeMap<>();
        final List<String> curve = new ArrayList<>();
        final List<String> table = new ArrayList<>();                        // [econ7] the summary's columns, a row a morning
        final List<String> shortDays = new ArrayList<>();                    // [econ7] mornings the treasury's hands were paid short
        long coinDay = -1, barterDay = -1, struckAtEnd;
        boolean barterGuard;                                                 // [barter] es02: ends at barter, or failed at BARTER_BY
        final double[] basket0 = new double[1];
        int worstHungry, worstNoBed, earlyHungry;
        /** Whose pack had no food in it yesterday morning. */
        java.util.Set<UUID> emptyYesterday = new java.util.HashSet<>();
        long sumDrift;
        final List<String> conjuredDays = new ArrayList<>();
        final long[] worthParts = new long[3];
        final Map<String, Long> channels = new TreeMap<>();
        final List<String> drifts = new ArrayList<>();

        Soak(GameTestHelper helper, ServerLevel level, BlockPos heart) {
            this.helper = helper;
            this.level = level;
            this.heart = heart;
            listen();
        }

        void tick() {
            if (id == null) {
                if (Founding.near(level, heart, 8)) return;
                Villages.Village v = Villages.nearest(level, heart, 96);
                if (v == null) { if (helper.getTick() > 8000) end(helper, level, "no village founded"); return; }
                id = v.id();
                day0 = (int) (level.getDayTime() / 24000L);
                for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f) { known.add(f.getUUID()); seen.put(f.getUUID(), seen(f)); }
                Kit.log("[ES] founded " + Villages.name(id) + " with " + Villages.headcount(id) + " on day " + day0);
                return;
            }
            Villages.Village town = Villages.get(id);
            if (town == null) { end(helper, level, "the town is gone"); return; }
            if (helper.getTick() % 20 == 0) roll();
            long day = level.getDayTime() / 24000L, t = level.getDayTime() % 24000L;
            if (t >= 5000 && t < 9000 && day != midLogged) {
                midLogged = day;
                safe("idle", () -> "day " + (day - day0) + " morning: " + com.jrpetty.mcassistant.entity.IdleCensus.count(level, id).line());
                safe("builders", this::builders);
                for (AssistantEntity a : Villages.folkOf(id)) {                   // [econ7] why the near farmland is or is not farmed
                    if (a instanceof VillageFolkEntity f && !f.isBaby() && f.stationTask() == AssistantEntity.StationTask.FARM) {
                        safe("squares", () -> "day " + (day - day0) + " farmland squares: " + f.fieldSquaresReport(8));
                        break;
                    }
                }
                int k = 0;
                for (AssistantEntity a : Villages.folkOf(id)) {
                    if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.stationTask() != AssistantEntity.StationTask.FARM || k++ >= 6) continue;
                    final VillageFolkEntity ff = f;
                    safe("farmer", () -> "  farmer " + ff.getAssistantName() + " at " + ff.blockPosition().toShortString() + " plot "
                        + (ff.workZone() == null ? "none" : ff.workZone().center().toShortString()) + " ripe " + ff.ripePercentNow() + "%, food " + ff.countFood()
                        + ", missing " + ff.missingEssentials() + ": " + ff.brainNoteForBooks() + " | goal " + ff.goalNow());
                }
            }
            if (t >= 1200 && day != lastDay) {
                lastDay = day;
                int d = (int) (day - day0);
                morning(town, d);
                if (barterGuard) {                                               // [barter] es02
                    if (barterDay >= 0 || d >= BARTER_BY) {
                        Kit.log("[ES] barter guard: barter from day " + barterDay + " (by day " + BARTER_BY + " wanted), the soak to day " + d);
                        end(helper, level, barterDay >= 0 && barterDay <= BARTER_BY ? null
                            : "no barter by day " + BARTER_BY + ": " + com.jrpetty.mcassistant.entity.EconomyEra.commonsLine(level, id));
                    }
                    return;
                }
                // [econ7] A town come to coin late runs on a few days, so the curves have coin days to show.
                // [econ7-mint] Coin waits on the mint's reserve, and the reserve on gold: a town still in barter runs on to the
                // twenty-second day; one that let its coin out, five days past it (to the twenty-fourth at most).
                // [econ8] A town in barter is watched BARTER_RUN days for its Coin Day, to the thirtieth at most; a late Coin Day
                // two days on at the least.
                boolean watching = barterDay >= 0 && d < barterDay + BARTER_RUN;
                if (d >= LAST_DAY || d >= DAYS && (coinDay < 0 ? d >= DAYS + COIN_DAYS_MORE && !watching
                        : d - coinDay >= 5 || d >= DAYS + COIN_DAYS_MORE + 2 && d - coinDay >= 2)) finish(d);
            }
        }

        Seen seen(VillageFolkEntity f) {
            return new Seen(f, f.getAssistantName(), (f.isBaby() ? "child" : f.stationTask().name().toLowerCase(Locale.ROOT)) + " at "
                + f.blockPosition().toShortString() + ", hp " + Math.round(f.getHealth()) + ", food " + f.countFood() + ", purse " + f.purse()
                + (com.jrpetty.mcassistant.entity.Grippe.has(f) ? ", grippe" : ""));
        }

        /** Who came and went since the last look: born, moved in, moved away, died, or gone without a word. */
        void roll() {
            Set<UUID> now = new HashSet<>();
            for (AssistantEntity a : Villages.folkOf(id)) {
                if (!(a instanceof VillageFolkEntity f)) continue;
                now.add(f.getUUID());
                if (known.add(f.getUUID())) {
                    if (f.isBaby() && !com.jrpetty.mcassistant.entity.Newcomers.is(f)) births++;
                    else arrivals++;
                }
                if (helper.getTick() % 400 == 0 || !seen.containsKey(f.getUUID())) seen.put(f.getUUID(), seen(f));
            }
            for (UUID u : new HashSet<>(known)) {
                if (now.contains(u)) continue;
                known.remove(u);
                Seen s = seen.remove(u);                                       // [econ7] let the gone go (the soak held every folk it ever saw)
                VillageFolkEntity f = s == null ? null : s.f();
                String how;
                if (DIED.containsKey(u)) { deaths++; how = "died: " + DIED.get(u); }
                else if (f != null && f.isDeadOrDying()) { deaths++; how = "died (no death heard)"; }
                else if (f != null && f.isAlive() && !f.isRemoved() && f.ownerId() == null) { leavings++; how = "left the town"; }
                else if (f != null && f.isAlive() && !f.isRemoved() && f.ownerId() != null) { colonised++; how = "now of " + Villages.name(f.ownerId()); }
                else if (f != null && f.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK) {
                    how = "out past the ground this test keeps loaded";      // a hunter after its game: kept with its chunk, not gone
                }
                else if (f != null && f.isRemoved()) { vanished++; how = "removed (" + f.getRemovalReason() + ")"; }
                else { vanished++; how = "not seen"; }
                String k = how.startsWith("died") ? "died" : how;
                gone.merge(k.length() > 40 ? k.substring(0, 40) : k, 1, Integer::sum);
                Kit.log("[ES] gone: " + (s == null ? u : s.name()) + " — " + how + "; last seen " + (s == null ? "?" : s.last()));
            }
        }

        void morning(Villages.Village town, int d) {
            List<VillageFolkEntity> all = new ArrayList<>();
            for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f) all.add(f);
            int heads = Villages.headcount(id);
            long alive = level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(VillageFolkEntity.class), f -> id.equals(f.ownerId()) && f.isAlive()).size();
            int kids = 0, hungry = 0, noBed = 0, idleTrade = 0, grippe = 0, unfed = 0;
            java.util.Set<UUID> empty = new java.util.HashSet<>();
            TreeMap<String, Integer> trades = new TreeMap<>();
            List<Integer> purses = new ArrayList<>(), worths = new ArrayList<>();
            long wageSum = 0;
            int wageN = 0, carried = 0;
            for (VillageFolkEntity f : all) {
                if (com.jrpetty.mcassistant.entity.Grippe.has(f)) grippe++;
                if (f.isBaby()) { kids++; continue; }
                carried += f.countFood();
                trades.merge(f.stationTask().name().toLowerCase(Locale.ROOT), 1, Integer::sum);
                if (f.countFood() == 0) {
                    hungry++;
                    empty.add(f.getUUID());
                    if (emptyYesterday.contains(f.getUUID())) unfed++;
                }
                if (f.bedPos() == null) noBed++;
                if (f.stationTask() == AssistantEntity.StationTask.NONE) idleTrade++;
                purses.add(f.purse());
                try { worths.add(Wealth.total(Wealth.sheet(f))); } catch (RuntimeException ex) { worths.add(f.purse()); }
                try { int w = Wealth.wage(f); if (w > 0) { wageSum += w; wageN++; } } catch (RuntimeException ignored) { }
            }
            Collections.sort(purses);
            Collections.sort(worths);
            Villages.recountBeds(id);
            int food = Villages.stock(level, town.centre(), Villages.Task.FOOD, Villages.storesRadius(id));
            List<String> built = Villages.builtList(id);
            long houses = built.stream().filter(EconSoakGameTests::home).count();
            int tents = Settlers.tents(level, id);
            int going = Villages.sitesOf(id).size();
            // [econ7] Hunger counted from the first harvests (day five): a town founded on its packs alone is hungry the day or two
            // before its first crops come in, as any party starting out is; after that, a hungry town is a failing one.
            if (d >= 2) worstNoBed = Math.max(worstNoBed, noBed);
            if (d >= 2 && d < 5) earlyHungry = Math.max(earlyHungry, hungry);
            // Unfed: nothing in the pack two mornings running. (A pack empty one morning is a child grown up that night, or a
            // newcomer: it has its rations from the stores that day. Eleven came of age at once with 1,011 food in the stores.)
            if (d >= 5) worstHungry = Math.max(worstHungry, unfed);
            emptyYesterday = empty;
            // The money.
            long coin = CoinCensus.count(id);
            long drift = CoinCensus.lastDrift(id);
            if (d >= 2) { sumDrift += drift; if (drift != 0) drifts.add("d" + d + ":" + Businesses.pence(drift)); }
            int treasury = Ledger.coins(id);
            StringBuilder depts = new StringBuilder();
            int deptWeek = 0;
            for (Appropriations.Dept dp : Appropriations.Dept.values()) {
                int sp = 0;
                try { sp = Appropriations.spentWeek(id, dp); } catch (RuntimeException ignored) { }
                deptWeek += sp;
                depts.append(depts.length() == 0 ? "" : ", ").append(dp.name().toLowerCase(Locale.ROOT)).append(' ').append(sp)
                    .append(" (").append(Appropriations.pctOfNeed(id, dp)).append("%)");
            }
            int taxDay = 0, taxWeek = 0;
            try { long gd = level.getDayTime() / 24000L; taxDay = com.jrpetty.mcassistant.entity.TaxBook.takenOver(id, gd, 1, null); taxWeek = com.jrpetty.mcassistant.entity.TaxBook.takenOver(id, gd, 7, null); } catch (RuntimeException ignored) { }
            List<Business> firms = Businesses.all(id);
            int open = 0, folkFirms = 0;
            long net7 = 0, worthFirms = 0, tills = 0;
            long gday = Businesses.todayForTests(level);
            for (Business b : firms) {
                if (b.mirror()) continue;
                if (b.open) open++;
                if (com.jrpetty.mcassistant.entity.Enterprise.isFirm(b)) folkFirms++;
                tills += b.till;
                try { net7 += b.last(gday - 1, 7).net(); worthFirms += Businesses.worth(level, id, b); } catch (RuntimeException ignored) { }
            }
            // Prices: bread, planks, an iron pick, cobblestone; the basket against the first day's.
            double bread = price(Items.BREAD), planks = price(Items.OAK_PLANKS), pick = price(Items.IRON_PICKAXE), cobble = price(Items.COBBLESTONE),
                ingot = price(Items.IRON_INGOT), wool = price(Items.WHITE_WOOL);
            double basket = bread * 10 + planks * 10 + pick + cobble * 10 + ingot * 2 + wool * 2;
            if (basket0[0] <= 0 && basket > 0) basket0[0] = basket;
            double pindex = basket0[0] > 0 ? basket / basket0[0] : 1.0;
            double wage = wageN == 0 ? 0 : wageSum / (double) wageN;
            long folkWorth = 0;
            for (int w : worths) folkWorth += w;
            // The town's own: its stores at today's prices, and its homes at their price (the folk's own house is in their
            // sheet already; the rest are the town's to let).
            double storesWorth = 0;
            List<net.minecraft.world.Container> boxes = new ArrayList<>();
            for (BlockPos c : Villages.storeChests(level, id)) if (level.getBlockEntity(c) instanceof net.minecraft.world.Container box) boxes.add(box);
            var store = com.jrpetty.mcassistant.entity.Storehouses.storeFor(level, id);       // the storehouse itself
            if (store != null && !boxes.contains(store)) boxes.add(store);
            for (net.minecraft.world.Container box : boxes) {
                for (int i = 0; i < box.getContainerSize(); i++) {
                    net.minecraft.world.item.ItemStack st = box.getItem(i);
                    if (st.isEmpty() || Market.isCoin(st)) continue;
                    try { storesWorth += Math.max(0, com.jrpetty.mcassistant.entity.PriceIndex.each(level, id, st)) * st.getCount(); } catch (RuntimeException ignored) { }
                }
            }
            long homesWorth = 0;
            Set<BlockPos> homes = new HashSet<>();
            for (VillageFolkEntity f : all) {
                BlockPos h = com.jrpetty.mcassistant.entity.Homes.homeOf(f);
                if (h != null && homes.add(h) && !com.jrpetty.mcassistant.entity.Homes.ownsItsHouse(f)) homesWorth += com.jrpetty.mcassistant.entity.Homes.priceFor(f);
            }
            long townWorth = folkWorth + treasury + worthFirms / 100 + Math.round(storesWorth) + homesWorth;
            worthParts[0] = Math.round(storesWorth); worthParts[1] = homesWorth; worthParts[2] = folkWorth;
            String cycle = "";
            try { cycle = com.jrpetty.mcassistant.entity.EconCycle.phase(id).words + ", confidence " + Math.round(com.jrpetty.mcassistant.entity.Confidence.town(id)); } catch (RuntimeException ignored) { }
            int[] hc = new int[15];
            try { hc = com.jrpetty.mcassistant.entity.Homes.counts(level, id); } catch (RuntimeException ignored) { }
            String line = String.format(Locale.ROOT,
                "D%d pop %d (alive %d, kids %d) born %d in %d left %d died %d colonised %d vanished %d | houses %d going %d tents %d noBed %d | food %d carried %d hungry %d | "
                    + "coin %s drift %s treasury %d taxes %d/day %d/wk depts %d/wk | purse p10 %d med %d p90 %d max %d | worth med %d p90 %d townWorth %d | "
                    + "firms %d (folk %d) net7 %s tills %s | bread %.2f planks %.2f pick %.2f cobble %.2f ingot %.2f idx %.2f wage %.1f real %.1f | %s | grippe %d",
                d, heads, alive, kids, births, arrivals, leavings, deaths, colonised, vanished, houses, going, tents, noBed, food, carried, hungry,
                Businesses.pence(coin), Businesses.pence(drift), treasury, taxDay, taxWeek, deptWeek,
                pct(purses, 10), pct(purses, 50), pct(purses, 90), purses.isEmpty() ? 0 : purses.get(purses.size() - 1),
                pct(worths, 50), pct(worths, 90), townWorth, open, folkFirms, Businesses.pence(net7), Businesses.pence(tills),
                bread, planks, pick, cobble, ingot, pindex, wage, pindex > 0 ? wage / pindex : wage, cycle, grippe);
            curve.add(line);
            Kit.log("[ES] " + line);
            // [econ7] The money's own line: the era, the gold and the press, the payday by payer, the market's cash.
            final int fd = d;
            final long fcoin = coin, ftown = townWorth;
            final int ftreas = treasury, fheads = heads, ftents = tents;
            final long fhouses = houses;
            final double fidx = pindex, fwage = wage;
            final List<Integer> fp = purses, fw = worths;
            safe("money", () -> {
                var era = com.jrpetty.mcassistant.entity.EconomyEra.label(id);
                int gold = com.jrpetty.mcassistant.entity.EconomyEra.gold(level, id);
                long struck = com.jrpetty.mcassistant.entity.CoinPress.struckInAll(id);
                boolean press = com.jrpetty.mcassistant.entity.CoinPress.stands(level, id);
                var pd = com.jrpetty.mcassistant.entity.Payroll.latest(id);
                long[] o = pd == null ? new long[3] : pd.owed, pa = pd == null ? new long[3] : pd.paid, h = pd == null ? new long[3] : pd.hands;
                // [econ7-mint] coin: about the town (the census less the mint's sealed reserve); rsv/mark: the reserve and its mark
                long rsv = com.jrpetty.mcassistant.entity.TownMint.reserve(id);
                int mark = com.jrpetty.mcassistant.entity.EconomyEra.barter(id) ? com.jrpetty.mcassistant.entity.TownMint.target(id) : 0;
                String row = String.format(Locale.ROOT, "%3d %4d %3d %4d  %-16s %7.0f %5d/%-5d %6d %4d %6d %5d/%-5d %4d/%-4d %4d/%-4d %4d %4d %4d %5d %5d %5d %6d %5.2f %4.1f",
                    fd, fheads, fhouses, ftents, era, fcoin / 100.0 - rsv, rsv, mark, struck, gold, ftreas, pa[0], o[0], pa[1], o[1], pa[2], o[2], h[0], h[1],
                    pct(fp, 50), pct(fp, 90), pct(fw, 50), pct(fw, 90), ftown, fidx, fwage);
                table.add(row);
                Kit.log("[ES] ROW " + row);
                if (pd != null && pd.day == level.getDayTime() / 24000L && pa[0] < o[0]) shortDays.add("d" + fd + ":" + pa[0] + "/" + o[0]);
                if (coinDay < 0 && com.jrpetty.mcassistant.entity.EconomyEra.coin(id)) {
                    coinDay = fd;
                    CoinCensus.probeForTests(id);                              // [idle419] coin that comes or goes unbooked is named in the log as it happens
                }
                if (barterDay < 0 && !com.jrpetty.mcassistant.entity.EconomyEra.commons(id)) barterDay = fd;   // [econ8]
                struckAtEnd = struck;
                return "day " + fd + " money: era " + era + " (" + com.jrpetty.mcassistant.entity.EconomyEra.daysLine(id) + "); gold stored " + gold + ", struck in all " + struck
                    + ", press " + press + ", reserve " + rsv + (mark > 0 ? " of " + mark : "") + ", minter " + com.jrpetty.mcassistant.entity.TownMint.minterName(id)
                    + ", mint " + com.jrpetty.mcassistant.entity.TownMint.LEVELS[com.jrpetty.mcassistant.entity.TownMint.level(id)]
                    + ", price factor " + String.format(Locale.ROOT, "%.3f", com.jrpetty.mcassistant.entity.TownMint.priceFactor(id))
                    + (com.jrpetty.mcassistant.entity.TownMint.proposal(id) != null && !press ? ", the press " + com.jrpetty.mcassistant.entity.TownMint.proposal(id) : "")
                    + "; payday treasury " + pa[0] + "/" + o[0] + " (" + h[0] + " hands), firms " + pa[1] + "/" + o[1] + " (" + h[1] + "), market "
                    + pa[2] + "/" + o[2] + " (" + h[2] + "); share " + Market.lastShare(id) + "%; nominal bill " + Market.wageBill(id)
                    + "; market cash " + Businesses.pence(com.jrpetty.mcassistant.entity.MarketMaker.cash(id)) + ", store credit " + Businesses.pence(com.jrpetty.mcassistant.entity.MarketMaker.storeCredit(id))
                    + "; next " + com.jrpetty.mcassistant.entity.EconomyEra.next(level, id).stream().map(w -> w.line()).toList();
            });
            if (com.jrpetty.mcassistant.entity.EconomyEra.commons(id))                  // [barter] what the surplus is judged on
                safe("surplus", () -> "day " + d + " surplus: " + com.jrpetty.mcassistant.entity.EconomyEra.commonsLine(level, id));
            Kit.log("[ES] day " + d + " worth: the folk's " + worthParts[2] + ", the stores' " + worthParts[0] + ", the town's homes " + worthParts[1]
                + ", the treasury " + treasury + ", the firms' " + worthFirms / 100 + "; purses p10/med/p90 " + pct(purses, 10) + "/" + pct(purses, 50) + "/" + pct(purses, 90)
                + ", worth p10/med/p90 " + pct(worths, 10) + "/" + pct(worths, 50) + "/" + pct(worths, 90));
            Kit.log("[ES] day " + d + " roll: headcount " + heads + ", folkOf " + all.size() + ", alive in the world " + alive + "; gone " + gone);
            Kit.log("[ES] day " + d + " trades " + trades + "; no trade " + idleTrade + "; built " + built + "; going up " + Villages.sitesOf(id).keySet()
                + "; next " + Villages.nextProject(id) + "; crews " + Villages.crewsReport(id, level.getGameTime()) + "; lots " + Villages.lotReport(id));
            AgeSoakGameTests.logAges("[ES]", level, id, d);                  // [ages7] the age, and every want of it with its figures
            safe("appeal", () -> {                                            // [social6] how the town draws and breeds
                var r = com.jrpetty.mcassistant.entity.Attractiveness.of(id);
                return "day " + d + " attractiveness: " + (r == null ? "not read yet" : r.score() + " (" + com.jrpetty.mcassistant.entity.Attractiveness.word(r.score()) + ")") + "; draw x" + String.format(Locale.ROOT, "%.2f", com.jrpetty.mcassistant.entity.Attractiveness.drawScale(id))
                    + ", births x" + String.format(Locale.ROOT, "%.2f", com.jrpetty.mcassistant.entity.Attractiveness.birthScale(id));
            });
            safe("growth", () -> "day " + d + " growth: " + Villages.growthNote(level, id) + "; " + Settlers.drawLine(level, town) + "; room for " + Villages.housing(id)
                + ", house beds " + Villages.bedsMadeUp(level, id));
            safe("homes", () -> "day " + d + " homes: households " + "housed " + hc0(level, id) + "; " + com.jrpetty.mcassistant.entity.Homes.line(level, id));
            final int[] hcf = hc;
            safe("rents", () -> "day " + d + " tenure: given " + hcf[2] + " owned " + hcf[3] + " rented " + hcf[4] + " let " + hcf[5] + " empty " + hcf[6]
                + " saving " + hcf[8] + " rent yesterday " + hcf[9] + " saved " + hcf[10] + " owed " + hcf[11] + " sold " + hcf[12] + " lodging " + hcf[14]
                + "; landlords let " + com.jrpetty.mcassistant.entity.Landlords.letCount(id) + "; land value at the heart " + com.jrpetty.mcassistant.entity.LandValue.percent(id, town.centre()) + "%");
            safe("market", () -> {
                int keepers = 0;
                for (VillageFolkEntity f : all) if (!f.isBaby() && f.stationTask() == AssistantEntity.StationTask.STORE) keepers++;
                return "day " + d + " market: opened day " + com.jrpetty.mcassistant.entity.MarketMaker.openedDay(id) + ", storehouse "
                    + (com.jrpetty.mcassistant.entity.Storehouses.storeFor(level, id) != null ? "standing" : "none") + " (door "
                    + com.jrpetty.mcassistant.entity.Storehouses.doorFor(level, id) + "), keepers " + keepers + "; tax day today "
                    + com.jrpetty.mcassistant.entity.TaxBook.taxDay(id, level.getDayTime() / 24000L) + ", next " + com.jrpetty.mcassistant.entity.TaxBook.nextTaxDay(id, level.getDayTime() / 24000L)
                    + "; civic land live " + com.jrpetty.mcassistant.entity.CivicLand.live() + "; storehouse units " + units(level, id);
            });
            safe("coin", () -> "day " + d + " census: " + CoinCensus.line(id));
            // The ways in and out, day by day: the mint (metal struck), the inflows booked, the sinks; coin out of nothing
            // ("the world's pay", the old takings) is a failure.
            String census = CoinCensus.line(id);
            if (census.contains("world's pay")) conjuredDays.add("d" + d);
            for (String part : census.split(", ")) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^([+-])(\\d+) (.*)$").matcher(part.replaceFirst("^.*since the last count; ", "").trim());
                if (m.find()) channels.merge(m.group(1) + " " + m.group(3).replaceAll(";.*", ""), Long.parseLong(m.group(2)), Long::sum);
            }
            safe("holders", () -> {
                StringBuilder sb = new StringBuilder("day " + d + " holders:");
                for (Map.Entry<String, Long> e : CoinCensus.holders(id).entrySet()) if (e.getValue() != 0) sb.append(' ').append(e.getKey()).append('=').append(Businesses.pence(e.getValue())).append(';');
                return sb.toString();
            });
            safe("depts", () -> "day " + d + " departments (spent this week, level of need): " + depts + "; taxes " + com.jrpetty.mcassistant.entity.TaxBook.summary(id));
            safe("cycle", () -> "day " + d + " cycle: " + com.jrpetty.mcassistant.entity.EconCycle.line(id) + " | prices " + com.jrpetty.mcassistant.entity.PriceIndex.boardLine(id));
            safe("firms", () -> {
                StringBuilder sb = new StringBuilder("day " + d + " firms:");
                for (Business b : firms) if (!b.mirror()) sb.append(' ').append(b.id).append(b.open ? "" : "(shut)").append(" till ").append(Businesses.pence(b.till))
                    .append(" net7 ").append(Businesses.pence(b.last(gday - 1, 7).net())).append(';');
                return sb.toString();
            });
            safe("fields", () -> "day " + d + " fields " + GrowthSoakGameTests.fields(level, town.centre(), 150));
            safe("food", () -> "day " + d + " food stores " + food + "; the books " + books(id) + "; stores " + Kit.chestContents(level, town.centre().getX(), town.centre().getZ(), 150));
            safe("commissions", () -> "day " + d + " commissions " + com.jrpetty.mcassistant.entity.Commissions.jobs(id).size() + "; bank cash " + com.jrpetty.mcassistant.entity.Bank.cash(id)
                + ", deposits " + com.jrpetty.mcassistant.entity.Bank.deposits(id) + "; grippe sick " + com.jrpetty.mcassistant.entity.Grippe.sickNow(id));
            safe("packs", () -> {
                Map<String, Integer> packs = new TreeMap<>();
                for (VillageFolkEntity f : all) for (net.minecraft.world.item.ItemStack st : f.getInventoryItems())
                    if (!st.isEmpty()) packs.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath(), st.getCount(), Integer::sum);
                return "day " + d + " packs " + packs;
            });
        }

        String hc0(ServerLevel level, UUID id) {
            int[] c = com.jrpetty.mcassistant.entity.Homes.counts(level, id);
            return c[0] + ", waiting " + c[1];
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

        double price(Item it) {
            try { return com.jrpetty.mcassistant.entity.PriceIndex.each(level, id, it); } catch (RuntimeException ex) { return -1; }
        }

        void finish(int d) {
            CoinCensus.probeForTests(null);
            Kit.log("[ES] CURVE");
            for (String c : curve) Kit.log("[ES] | " + c);
            Kit.log("[ES] TABLE day  pop hse tent  era                 coin  rsv/mark  minted gold  treas paidT/owedT paidF/owedF paidM/owedM hT  hF  pmed  p90  wmed  wp90  townW   idx wage");
            for (String r : table) Kit.log("[ES] TABLE " + r);
            Kit.log("[ES] coin channels over the soak: " + channels + "; coin out of nothing on " + conjuredDays);
            Kit.log("[ES] drift days " + drifts + "; summed " + Businesses.pence(sumDrift) + "; gone " + gone + "; worst hungry " + worstHungry
                + " (days 2-4: " + earlyHungry + "), worst without a bed " + worstNoBed);
            int heads = Villages.headcount(id);
            Kit.Expect e = new Kit.Expect();
            e.that(heads >= 60, "past sixty by day " + d + ": " + heads);
            e.that(vanished == 0, "nobody gone without a word: " + vanished);
            e.that(drifts.isEmpty(), "every coin accounted for, every morning: drift on " + drifts);
            e.that(conjuredDays.isEmpty(), "no coin out of nothing: the old takings on " + conjuredDays);
            e.that(worstHungry <= Math.max(4, heads / 8), "no starving after the first harvests: worst " + worstHungry + " (before them " + earlyHungry + ")");
            long starved = DIED.values().stream().filter(w -> w.startsWith("starve")).count();
            e.that(starved == 0, "nobody starved to death: " + starved);
            // [econ7] The money: the treasury's hands paid in full every morning; a town come to coin struck it at its press.
            Kit.log("[ES] coin from day " + coinDay + ", struck in all " + struckAtEnd + "; the treasury's hands paid short on " + shortDays);
            e.that(shortDays.isEmpty(), "the treasury's hands paid in full every morning: short on " + shortDays);
            e.that(coinDay < 0 || struckAtEnd > 0, "a coin town's coin struck at its press: " + struckAtEnd);
            // [econ8] A town in barter comes to coin within BARTER_RUN days of it: its press funded the morning
            // after it is proposed, its gold kept for the mint, and a first reserve a young town's mine can fill.
            // [barter] And barter itself comes on its surplus, judged over the mornings, by BARTER_BY.
            e.that(barterDay >= 0 && barterDay <= BARTER_BY, "barter by day " + BARTER_BY + ": barter from day " + barterDay);
            e.that(barterDay < 0 || d - barterDay < BARTER_RUN || coinDay >= 0, "Coin Day within " + BARTER_RUN + " days of barter (barter from day "
                + barterDay + ", the soak to day " + d + "): coin from day " + coinDay);
            end(helper, level, e.clean() ? null : e.summary());
        }
    }

    /** The storehouse units about the storage shed: loose and joined (a cube of twenty-seven joins into the store). */
    static String units(ServerLevel level, UUID id) {
        int loose = 0, joined = 0;
        for (Ledger.Building b : Ledger.buildings(id)) {
            if (!b.structure().equals("storage")) continue;
            for (BlockPos p : BlockPos.betweenClosed(b.anchor().offset(-8, -3, -8), b.anchor().offset(8, 6, 8))) {
                BlockState st = level.getBlockState(p);
                if (!(st.getBlock() instanceof com.jrpetty.mcassistant.block.StorehouseBlock)) continue;
                if (st.getValue(com.jrpetty.mcassistant.block.StorehouseBlock.FORMED)) joined++; else loose++;
            }
        }
        return loose + " loose, " + joined + " joined";
    }

    static boolean home(String s) {
        return s.equals("house") || s.equals("shelter") || s.startsWith("terrace") || s.equals("flats") || s.startsWith("cottage") || s.equals("manor");
    }

    static int pct(List<Integer> sorted, int p) {
        if (sorted.isEmpty()) return 0;
        return sorted.get(Math.min(sorted.size() - 1, sorted.size() * p / 100));
    }

    static void safe(String what, Supplier<String> line) {
        try {
            Kit.log("[ES] " + line.get());
        } catch (RuntimeException ex) {
            Kit.log("[ES] (" + what + " threw " + ex + ")");
        }
    }

    private static String books(UUID v) {
        com.jrpetty.mcassistant.entity.Leader.Books b = com.jrpetty.mcassistant.entity.Leader.books(v);
        return b == null ? "none" : String.format(Locale.ROOT, "in %.0f/day, eaten %.0f/day, %s", b.inAvg(), b.useAvg(), b.plan());
    }

    private static final int[] TICKING_WAS = { 0 };

    /** Every system a played world has, at work (or back as the other tests have them). */
    static void live(ServerLevel level, boolean on) {
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(!on);          // built by hand, as in a game
        com.jrpetty.mcassistant.entity.Quarry.standDownForTests(!on);
        Settlers.liveForTests(on, -1);                                         // the road open
        com.jrpetty.mcassistant.entity.EconCycle.liveForTests(on);
        com.jrpetty.mcassistant.entity.Confidence.liveForTests(on);
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(on);
        com.jrpetty.mcassistant.entity.EconomyEra.liveForTests(on);           // [econ7] the eras, as a world being played has them
        com.jrpetty.mcassistant.entity.EconRegion.liveForTests(on);
        com.jrpetty.mcassistant.entity.CivicLand.liveForTests(on);             // the taxes
        com.jrpetty.mcassistant.entity.Perks.liveForTests(on);
        com.jrpetty.mcassistant.entity.Interviews.liveForTests(on);
        com.jrpetty.mcassistant.entity.Restore.standDownForTests(!on);
        com.jrpetty.mcassistant.entity.Police.standDownForTests(!on);
        com.jrpetty.mcassistant.entity.Detective.standDownForTests(!on);
        if (on) com.jrpetty.mcassistant.entity.Identity.liveForTests();
        var ticking = level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING);
        if (on) { TICKING_WAS[0] = ticking.get(); ticking.set(3, level.getServer()); }
        else ticking.set(TICKING_WAS[0], level.getServer());
    }

    private static void end(GameTestHelper helper, ServerLevel level, String why) {
        live(level, false);
        level.getServer().tickRateManager().setTickRate(20.0F);
        TownLod.forceForTests(level.getServer(), null);
        if (why == null) helper.succeed(); else helper.fail(why);
    }
}
