package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Confidence;
import com.jrpetty.mcassistant.entity.CycleModel;
import com.jrpetty.mcassistant.entity.EconCycle;
import com.jrpetty.mcassistant.entity.EconIndex;
import com.jrpetty.mcassistant.entity.EconReport;
import com.jrpetty.mcassistant.entity.Economy;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.LabourMarket;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.PriceIndex;
import com.jrpetty.mcassistant.entity.SeasonalTrade;
import com.jrpetty.mcassistant.entity.ShiftRole;
import com.jrpetty.mcassistant.entity.TaxBook;
import com.jrpetty.mcassistant.entity.Values;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [wpb] The times, felt, and the year in the town's trade: hands laid off, the households' confidence falling, their
 * spending at the counters falling with it and the times turning to a slump on the figures (the chronicle saying so, with
 * them, and never that firms cut hands when none did; the council leaning against it); the hands taken back and the town
 * recovering the same way round; the season moving prices (coal dearer in winter, roots cheaper after the harvest); harvest
 * hands taken on in late summer and let go when the harvest is in, and the fields taking nobody on in winter.
 *
 * <p>Each on its own ground, x 6800000 to 6899999 (each test 6000 apart; a test's own towns 600 apart), z 90000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class TimesGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 90000;

    // ============================================================ the ground

    /** A town at x of folk at these trades (NONE: out of work), every purse at {@code purse}, its treasury so many coins, its
     *  stores chest holding these; the market open. Kit.reset is the caller's. */
    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int purse, int treasury, StationTask[] trades,
                                                ItemStack... goods) {
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < trades.length; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 6 + (i % 6) * 2, Z - 4 + (i / 6) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised at " + x);
            f.ensurePersona();
            f.setJob(trades[i]);
            if (trades[i] == StationTask.NONE) f.setWorkZone(null);
            f.keepTradeForTests();
            f.spend(f.purse());
            f.earn(purse);
            Values.setForTests(f, Values.Value.TRADITION, 100);
            folk.add(f);
        }
        UUID id = folk.get(0).ownerId();
        helper.assertTrue(id != null, "a town at " + x);
        BlockPos at = Kit.surface(level, x + 6, Z + 6);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        ZoneChests.mark(level, at);
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length && i < c.getContainerSize(); i++) c.setItem(i, goods[i].copy());
        c.setChanged();
        Villages.forgetStores(id);
        Ledger.addCoins(id, treasury);
        MarketMaker.openForTests(level, Villages.get(id));
        return folk;
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static StationTask[] farms(int n) {
        StationTask[] out = new StationTask[n];
        java.util.Arrays.fill(out, StationTask.FARM);
        return out;
    }

    /** A town's whole day in the harness: the morning (yesterday's books closed, the figures, the cycle), then each folk's
     *  wage out of the treasury if it is at work, and its spending: the café, the tavern, something for the house (each
     *  held back or not by its nerve). Returns what the households spent. */
    private static int aDay(ServerLevel level, Villages.Village v, List<VillageFolkEntity> folk, long today) {
        UUID id = v.id();
        level.setDayTime(today * 24000L + 7000L);
        Economy.closeTheDay(level, v, today);
        EconIndex.record(level, v, today);
        EconCycle.stepForTests(level, v, today);
        int spent = 0;
        for (VillageFolkEntity f : folk) {
            if (f.stationTask() != StationTask.NONE && Ledger.coins(id) >= 6) {
                Ledger.addCoins(id, -6);
                f.earn(6);
            }
            spent += Confidence.spendForTests(level, f, 2, Confidence.Spend.CAFE);
            spent += Confidence.spendForTests(level, f, 1, Confidence.Spend.TAVERN);
            spent += Confidence.spendForTests(level, f, 2, Confidence.Spend.LUXURY);
        }
        return spent;
    }

    private static double meanConf(List<VillageFolkEntity> folk) {
        double s = 0;
        for (VillageFolkEntity f : folk) s += Confidence.of(f);
        return s / Math.max(1, folk.size());
    }

    private static double meanSpend(UUID id, int lastDays) {
        long[] s = EconIndex.series(id, "spend");
        double sum = 0;
        int n = 0;
        for (int i = Math.max(0, s.length - lastDays); i < s.length; i++) { sum += s[i]; n++; }
        return n == 0 ? 0 : sum / n;
    }

    private static boolean told(UUID id, String... all) {
        for (com.jrpetty.mcassistant.village.Chronicle.Entry e : com.jrpetty.mcassistant.village.Chronicle.of(id)) {
            boolean ok = true;
            for (String s : all) ok &= e.text().contains(s);
            if (ok) return true;
        }
        return false;
    }

    private static String toldLine(UUID id, String has) {
        String last = "";
        for (com.jrpetty.mcassistant.village.Chronicle.Entry e : com.jrpetty.mcassistant.village.Chronicle.of(id)) if (e.text().contains(has)) last = e.text();
        return last;
    }

    /** The slump both tests start from: eight farm hands, a week of good days, half of them laid off,
     *  nine hard days (the nerve takes a few days to go, and the purse follows it).
     *  Returns {spent a day before, confidence before, the day after the slump week}. */
    private static double[] slump(GameTestHelper helper, ServerLevel level, Villages.Village v, List<VillageFolkEntity> folk, long day0,
                                  Kit.Expect ok, List<CycleModel.Phase> runs) {
        UUID id = v.id();
        long d = day0;
        for (int k = 0; k < 8; k++, d++) {
            aDay(level, v, folk, d);
            CycleModel.Phase p = EconCycle.phase(id);
            if (runs.isEmpty() || runs.get(runs.size() - 1) != p) runs.add(p);
        }
        double spentBefore = meanSpend(id, 5), confBefore = meanConf(folk);
        Kit.log(String.format(Locale.ROOT, "[VT] times: before, spent %.1f a day, confidence %.1f, %s", spentBefore, confBefore, EconCycle.phase(id)));
        // Half the hands laid off by the town's fields (the morning's own lay-off).
        level.setDayTime(d * 24000L + 7000L);
        for (int i = 0; i < 4; i++) LabourMarket.layOffForTests(level, folk.get(i), "the fields have more hands than the town needs");
        for (int k = 0; k < 9; k++, d++) {
            aDay(level, v, folk, d);
            CycleModel.Phase p = EconCycle.phase(id);
            if (runs.isEmpty() || runs.get(runs.size() - 1) != p) runs.add(p);
            if (k == 3) {                                                // within the week, the dashboard names the lay-offs
                String why = EconReport.report(level, id).getList("why", 8).toString();
                ok.that(why.contains("four hands go"), "the week's reasons have the lay-offs: " + why);
            }
            Kit.log(String.format(Locale.ROOT, "[VT] times: day %d %s, confidence %.1f (laid off %.1f), spent %d, reading %s", k, p, meanConf(folk),
                (Confidence.of(folk.get(0)) + Confidence.of(folk.get(1))) / 2.0, EconIndex.last(id, "spend", 0),
                java.util.Arrays.toString(EconCycle.readingForTests(id))));
        }
        return new double[]{ spentBefore, confBefore, d };
    }

    // ============================================================ et01 lay-offs to a slump

    /**
     * Eight farm hands at work, a week of good days (wages, the café, the tavern, a luxury now and then): the times a boom.
     * Half laid off: their confidence falls hard and the others' with it (the lay-offs the chronicle told, then the hard
     * times called); they hold back, the households' spending at the counters falls, and with the hands out of work the
     * times turn to a slump, on the figures. The chronicle's line has the lay-offs in it and no firm (none cut hands); the
     * dashboard's reasons say households are holding back; the council leans against it (its works borrowing more, a tax eased).
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "et01_slump")
    public static void et01_slump(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        MarketMaker.liveForTests(true);
        EconCycle.liveForTests(true);
        Enterprise.autoForTests(false);
        level.setDayTime(8 * 24000L + 7000L);
        List<VillageFolkEntity> folk = town(helper, level, 6800000, 30, 2000, farms(8), new ItemStack(Items.BREAD, 64));
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        TaxBook.setForTests(id, TaxBook.Lever.HEAD, 2);
        Kit.Expect ok = new Kit.Expect();
        List<CycleModel.Phase> runs = new ArrayList<>();
        double[] r = slump(helper, level, v, folk, day(level), ok, runs);
        double spentAfter = meanSpend(id, 3), confAfter = meanConf(folk);
        double laidConf = 0, keptConf = 0;
        for (int i = 0; i < 4; i++) laidConf += Confidence.of(folk.get(i)) / 4.0;
        for (int i = 4; i < 8; i++) keptConf += Confidence.of(folk.get(i)) / 4.0;
        ok.that(runs.get(0) == CycleModel.Phase.BOOM, "a boom on the good week's figures: " + runs);
        ok.that(confAfter < r[1] - 8 && laidConf < 42 && laidConf < keptConf, String.format(Locale.ROOT,
            "confidence fell: %.1f -> %.1f (the laid off %.1f, the rest %.1f)", r[1], confAfter, laidConf, keptConf));
        ok.that(spentAfter < r[0] * 0.85, String.format(Locale.ROOT, "spending at the counters fell: %.1f -> %.1f a day", r[0], spentAfter));
        ok.that(EconCycle.phase(id) == CycleModel.Phase.SLUMP, "the times turned to a slump: " + runs);
        String line = toldLine(id, "hard times in");
        ok.that(line.contains("laid off this week") && !line.contains("firm"), "the chronicle has the lay-offs, and no firm: '" + line + "'");
        CompoundTag t = EconReport.report(level, id);
        String why = t.getList("why", 8).toString();
        ok.that(why.contains("holding back"), "the reasons: " + why + " | headline '" + t.getString("headline") + "'");
        ok.that(t.getList("drivers", 10).size() == 4 && t.getCompound("season").contains("season"), "the dashboard's drivers and season");
        ok.that(EconCycle.spendFactor(id) > 1.0 && EconCycle.taxLean(id) < 0, "the council leans against it: works " + EconCycle.spendFactor(id) + ", taxes " + EconCycle.taxLean(id));
        String motion = TaxBook.motionForTests(level, v);
        ok.that(motion.contains("lowered"), "in the slump the council moves to ease a tax: '" + motion + "'");
        ok.that(!Confidence.cardLine(folk.get(0)).isEmpty(), "a laid-off folk's card: '" + Confidence.cardLine(folk.get(0)) + "'");
        Kit.log("[VT] et01 " + ok.summary() + "; " + String.join(" | ", EconReport.words(level, id, false)));
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ et02 the recovery

    /**
     * From the slump of et01, half the laid-off hands taken back: the hands at work rising, the households' nerve and their
     * spending coming back, the times called recovering; the rest taken back, and a boom again. Same chain, the other way.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "et02_recovery")
    public static void et02_recovery(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        MarketMaker.liveForTests(true);
        EconCycle.liveForTests(true);
        Enterprise.autoForTests(false);
        level.setDayTime(8 * 24000L + 7000L);
        List<VillageFolkEntity> folk = town(helper, level, 6806000, 30, 2000, farms(8), new ItemStack(Items.BREAD, 64));
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Kit.Expect ok = new Kit.Expect();
        List<CycleModel.Phase> runs = new ArrayList<>();
        double[] r = slump(helper, level, v, folk, day(level), ok, runs);
        long d = (long) r[2];
        double slumpConf = meanConf(folk), slumpSpend = meanSpend(id, 3);
        ok.that(EconCycle.phase(id) == CycleModel.Phase.SLUMP, "a slump to start from: " + runs);
        for (int i = 0; i < 2; i++) folk.get(i).setJob(StationTask.FARM);
        int recoveringAt = -1;
        for (int k = 0; k < 8; k++, d++) {
            aDay(level, v, folk, d);
            CycleModel.Phase p = EconCycle.phase(id);
            if (runs.get(runs.size() - 1) != p) runs.add(p);
            if (p == CycleModel.Phase.RECOVERING && recoveringAt < 0) recoveringAt = k;
            Kit.log(String.format(Locale.ROOT, "[VT] et02 back day %d %s, confidence %.1f, spent %d, reading %s", k, p, meanConf(folk),
                EconIndex.last(id, "spend", 0), java.util.Arrays.toString(EconCycle.readingForTests(id))));
        }
        for (int i = 2; i < 4; i++) folk.get(i).setJob(StationTask.FARM);
        for (int k = 0; k < 10; k++, d++) {
            aDay(level, v, folk, d);
            CycleModel.Phase p = EconCycle.phase(id);
            if (runs.get(runs.size() - 1) != p) runs.add(p);
        }
        double confNow = meanConf(folk), spendNow = meanSpend(id, 3);
        ok.that(recoveringAt >= 0, "recovering, with half the hands back: " + runs);
        ok.that(confNow > slumpConf + 8, String.format(Locale.ROOT, "confidence came back: %.1f -> %.1f", slumpConf, confNow));
        ok.that(spendNow > slumpSpend * 1.1, String.format(Locale.ROOT, "and the spending: %.1f -> %.1f a day", slumpSpend, spendNow));
        ok.that(EconCycle.phase(id) == CycleModel.Phase.BOOM, "all back, and a boom again: " + runs);
        ok.that(told(id, "picking up again"), "the chronicle has it picking up: '" + toldLine(id, "picking up") + "'");
        Kit.log("[VT] et02 " + ok.summary() + "; runs " + runs);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ et03 the season in the prices

    /**
     * Three towns alike, the stores holding the same coal and carrots, their calendars at winter, summer and the week after
     * the harvest: five mornings of prices each. Coal is dearer in winter than in summer, by the season's want; carrots
     * scarce in winter and cheap after the harvest; the price's reason names the season.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "et03_season_prices")
    public static void et03_season_prices(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        MarketMaker.liveForTests(true);
        level.setDayTime(8 * 24000L + 7000L);
        int[] dayOfYear = { 23, 9, 16 };                                   // winter's third, summer's third, autumn's third
        UUID[] ids = new UUID[3];
        for (int i = 0; i < 3; i++) {
            List<VillageFolkEntity> folk = town(helper, level, 6812000 + i * 600, 10, 100, farms(4), new ItemStack(Items.COAL, 32), new ItemStack(Items.CARROT, 32));
            ids[i] = folk.get(0).ownerId();
            SeasonalTrade.dayOfYearForTests(ids[i], dayOfYear[i]);
        }
        long d0 = day(level);
        for (int k = 0; k < 5; k++) {
            level.setDayTime((d0 + k) * 24000L + 7000L);
            for (UUID id : ids) PriceIndex.reckonNow(level, Villages.get(id));
        }
        ItemStack coal = new ItemStack(Items.COAL), carrot = new ItemStack(Items.CARROT);
        double coalW = PriceIndex.factor(ids[0], coal), coalS = PriceIndex.factor(ids[1], coal);
        double carW = PriceIndex.factor(ids[0], carrot), carA = PriceIndex.factor(ids[2], carrot);
        Kit.Expect ok = new Kit.Expect();
        ok.that(coalW > coalS * 1.15, String.format(Locale.ROOT, "coal dearer in winter than summer: %.3f against %.3f", coalW, coalS));
        ok.that(carW > carA * 1.2, String.format(Locale.ROOT, "carrots scarce in winter, cheap after the harvest: %.3f against %.3f", carW, carA));
        ok.that(SeasonalTrade.weight(ids[0], d0, "g:Coal") > 1.1 && SeasonalTrade.weight(ids[2], d0, "g:Carrots") < 0.9
            && SeasonalTrade.weight(ids[1], d0, "g:Cobblestone") == 1.0, "the season's want: on fuel and produce, not on stone");
        String hint = PriceIndex.whyForTests(ids[0], coal), hint2 = PriceIndex.whyForTests(ids[2], carrot);
        ok.that(hint.contains("winter"), "the price's reason names the season: '" + hint + "' (the carrots: '" + hint2 + "')");
        Kit.log("[VT] et03 " + ok.summary());
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ et04 harvest hands

    /**
     * A town of four farm hands and three out of work, its calendar at summer's fifth day: the fields post harvest openings
     * over their usual, the hands out of work are taken on, and marked harvest hands; the player's farm shift pays the
     * harvest rate. Autumn's fifth day: the harvest is in, every harvest hand let go (the regulars kept), the chronicle told.
     * Winter: the fields post no openings.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "et04_harvest")
    public static void et04_harvest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        MarketMaker.liveForTests(true);
        Enterprise.resetForTests();
        Enterprise.autoForTests(false);
        LabourMarket.onPaperForTests(true);
        level.setDayTime(8 * 24000L + 7000L);
        StationTask[] trades = { StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.GUARD,
            StationTask.NONE, StationTask.NONE, StationTask.NONE };
        List<VillageFolkEntity> folk = town(helper, level, 6818000, 30, 300, trades, new ItemStack(Items.BREAD, 64));
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.STONE);
        for (int i = 5; i < 8; i++) folk.get(i).tradeXpForTests(StationTask.FARM, 2000);
        Kit.Expect ok = new Kit.Expect();
        SeasonalTrade.dayOfYearForTests(id, 10);                           // summer's fourth: before the harvest
        LabourMarket.morningNow(level, v);
        int farmBefore = farmOpenings(id);
        level.setDayTime((day(level) + 1) * 24000L + 7000L);
        SeasonalTrade.dayOfYearForTests(id, 11);                           // summer's fifth: the harvest on
        LabourMarket.morningNow(level, v);
        // [fix80] The places it offered that morning: those still open, and those the hands out of work had taken by the end of it
        // (posted, applied for and given in the one morning now there is ground to set them on).
        int taken = 0;
        for (int i = 5; i < 8; i++) if (folk.get(i).stationTask() == StationTask.FARM) taken++;
        int farmOn = farmOpenings(id) + taken;
        Kit.log("[VT] et04 farm openings before " + farmBefore + ", on " + farmOn + " (" + taken + " taken the same morning)");
        // The hands out of work apply (the harness's ground has no field to set them on, so they are taken on as the morning's
        // decision would: on the town's terms at the fields).
        for (int i = 5; i < 8; i++) {
            folk.get(i).setJob(StationTask.FARM);
            LabourMarket.termsForTests(folk.get(i), 1.0, false, day(level));
        }
        for (int k = 0; k < 3; k++) {
            level.setDayTime((day(level) + 1) * 24000L + 7000L);
            SeasonalTrade.dayOfYearForTests(id, 12 + k);
            LabourMarket.morningNow(level, v);
        }
        int[] c = SeasonalTrade.countsForTests(id);
        List<VillageFolkEntity> hands = new ArrayList<>();
        for (int i = 5; i < 8; i++) if (folk.get(i).stationTask() == StationTask.FARM) hands.add(folk.get(i));
        ok.that(farmOn > farmBefore, "harvest openings over the fields' usual: " + farmBefore + " -> " + farmOn);
        ok.that(c[0] >= 1 && c[2] == hands.size() && !hands.isEmpty(), "harvest hands taken on and marked: " + java.util.Arrays.toString(c) + ", at the fields " + hands.size());
        double shift = ShiftRole.FARM.wageIn(id), plain = ShiftRole.FARM.wage;
        ok.that(Math.abs(shift - plain * SeasonalTrade.HARVEST_RATE) < 1e-9, "the farm shift at the harvest rate: " + shift + " against " + plain);
        level.setDayTime((day(level) + 1) * 24000L + 7000L);
        SeasonalTrade.dayOfYearForTests(id, 18);                           // autumn's fifth: the harvest in
        LabourMarket.morningNow(level, v);
        int still = 0, regulars = 0;
        for (VillageFolkEntity h : hands) if (h.stationTask() == StationTask.FARM) still++;
        for (int i = 0; i < 4; i++) if (folk.get(i).stationTask() == StationTask.FARM) regulars++;
        int[] after = SeasonalTrade.countsForTests(id);
        ok.that(still == 0 && after[1] == hands.size(), "the harvest hands let go: " + still + " still at it, " + after[1] + " let go");
        ok.that(regulars == 4, "the regular hands kept: " + regulars);
        ok.that(told(id, "the harvest is in"), "the chronicle: '" + toldLine(id, "harvest is in") + "'");
        ok.that(ShiftRole.FARM.wageIn(id) == plain, "the farm shift back to its usual rate");
        level.setDayTime((day(level) + 1) * 24000L + 7000L);
        SeasonalTrade.dayOfYearForTests(id, 23);                           // winter
        LabourMarket.morningNow(level, v);
        ok.that(farmOpenings(id) == 0, "winter: the fields take nobody on: " + farmOpenings(id));
        // [harvest440] The next harvest, the stores full of the last one: no more hands for it than the fields' usual.
        level.setDayTime((day(level) + 1) * 24000L + 7000L);
        SeasonalTrade.dayOfYearForTests(id, 11);
        Villages.glutForTests(level, id, StationTask.FARM, 0.35);
        LabourMarket.morningNow(level, v);
        ok.that(farmOpenings(id) == 0, "the harvest on and the stores full: nobody taken on for it: " + farmOpenings(id));
        Kit.log("[VT] et04 " + ok.summary());
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    private static int farmOpenings(UUID id) {
        int n = 0;
        for (Object[] o : LabourMarket.openingsForTests(id)) {
            if ("FARM".equals(o[2]) && "OPEN".equals(o[6])) n += (Integer) o[3];
        }
        return n;
    }
}
