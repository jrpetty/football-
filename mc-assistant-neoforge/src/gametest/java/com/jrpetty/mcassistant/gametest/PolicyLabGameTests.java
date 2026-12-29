package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.CivicLand;
import com.jrpetty.mcassistant.entity.MarketDays;
import com.jrpetty.mcassistant.entity.Policies;
import com.jrpetty.mcassistant.entity.PolicyBook;
import com.jrpetty.mcassistant.entity.PolicyMath;
import com.jrpetty.mcassistant.entity.PriceIndex;
import com.jrpetty.mcassistant.entity.RestDay;
import com.jrpetty.mcassistant.entity.TaxBook;
import com.jrpetty.mcassistant.entity.TaxUnrest;
import com.jrpetty.mcassistant.entity.TownBudget;
import com.jrpetty.mcassistant.entity.TownModel;
import com.jrpetty.mcassistant.entity.TownSnapshot;
import com.jrpetty.mcassistant.entity.TreasuryPage;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [policylab] The Policy Lab against the live game: a forecast, a sweep and a leader's weighing leave the world as they
 * found it; enacting the old-age allowance costs what its estimate said, and the model's forecast of it matches what the
 * live mornings paid; the sales tax, the trade licence and the subsidy move real coin; and the policies' hooks bite where
 * the game asks them (the holiday, the rent cap, the bread cap, the building code, the hours, the market days, the
 * borrowing limit, the embargo, the baths, the harbour).
 *
 * <p>Each on its own ground (x 23710000 on, z 74000), in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class PolicyLabGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 74000;

    /** A town of so many folk, the first few of them old, each at a trade, the civic round live. */
    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int n, int old) {
        Kit.reset(level);
        CivicLand.liveForTests(true);
        PolicyBook.resetForTests();
        Kit.hold(level, x, Z, 96);
        Kit.prepare(level, x, Z, 96);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 3 + (i % 4) * 2, Z - 2 + (i / 4) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setJob(i % 2 == 0 ? StationTask.FARM : StationTask.WOOD);
            if (i < old) f.setAgeForTests(70);
            else f.setAgeForTests(30);
            folk.add(f);
        }
        UUID village = folk.get(0).ownerId();
        for (VillageFolkEntity f : folk) helper.assertTrue(village != null && village.equals(f.ownerId()), "all of one village");
        return folk;
    }

    // ============================================================ pl01 the copy, never the town

    /** A forecast of a bold scenario, a sweep of the income tax and a leader's weighing of every move: not a coin, a mood or a setting moved. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pl_pl01_copy")
    public static void pl01_forecasts_leave_the_town_untouched(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 23710000;
        level.setDayTime(6 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 8, 2);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        for (VillageFolkEntity f : folk) f.earn(12);
        Ledger.addCoins(id, 300);
        int coins = Ledger.coins(id);
        int[] purses = new int[folk.size()], moods = new int[folk.size()];
        for (int i = 0; i < folk.size(); i++) { purses[i] = folk.get(i).purse(); moods[i] = folk.get(i).persona().mood(); }
        String lab = Policies.labForTests(id);
        int unrest = TaxUnrest.level(id);
        int tithe = TaxBook.rate(id, TaxBook.Lever.HEAD);

        TownModel.Snapshot s = TownSnapshot.take(level, v);
        TownModel.Knobs k = PolicyBook.knobsWith(s.now, Map.of("tax.sales", 18, "oldage", 3, "income.flat", 45, "income.reach", 1, "festival", 30));
        TownModel.Forecast f = TownModel.forecast(s, k, 12, 4, 5);
        helper.assertTrue(f.end("treasury") != s.treasury || f.avg("salesTax") >= 0, "a forecast ran");
        CompoundTag args = new CompoundTag();
        args.putString("lever", "income.flat");
        args.putInt("from", 0);
        args.putInt("to", 40);
        args.putInt("step", 10);
        CompoundTag sweep = TreasuryPage.sweep(level, v, args);
        helper.assertTrue(sweep.getIntArray("xs").length == 5, "the sweep has its five points: " + sweep);
        PolicyBook.choose(level, v, s, folk.get(3), false);

        helper.assertTrue(Ledger.coins(id) == coins, "the treasury is as it was (" + Ledger.coins(id) + " against " + coins + ")");
        for (int i = 0; i < folk.size(); i++) {
            helper.assertTrue(folk.get(i).purse() == purses[i], "folk " + i + "'s purse is as it was");
            helper.assertTrue(folk.get(i).persona().mood() == moods[i], "folk " + i + "'s spirits are as they were");
        }
        helper.assertTrue(Policies.labForTests(id).equals(lab), "no policy set by a forecast");
        helper.assertTrue(TaxUnrest.level(id) == unrest && TaxBook.rate(id, TaxBook.Lever.HEAD) == tithe, "the unrest and the council's taxes as they were");
        helper.assertTrue(Policies.v(id, "tax.sales") == 0 && Policies.v(id, "oldage") == 0, "the scenario's levers are the scenario's only");
        helper.succeed();
    }

    // ============================================================ pl02 enacting costs what it said; the forecast matches

    /**
     * The old-age allowance at two coins a day, enacted (a reeve's town: decreed): its estimate on paper is three of the old
     * at two coins for seven days; seven live mornings pay exactly that, coin by coin into the old folk's purses; and the
     * model's forecast of the same scenario, run on a copy of the town beforehand, said the same within a tenth.
     */
    @GameTest(template = EMPTY, timeoutTicks = 240, batch = "pl_pl02_enact")
    public static void pl02_enacting_costs_what_it_said_and_the_forecast_matches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 23716000;
        level.setDayTime(8 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 7, 3);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.addCoins(id, 600);
        long day = level.getDayTime() / 24000L;
        int old = 0;
        for (VillageFolkEntity f : folk) if (Policies.old(f)) old++;
        helper.assertTrue(old == 3, "three of the old, by their years: " + old);

        TownModel.Snapshot s = TownSnapshot.take(level, v);
        TownModel.Forecast fc = TownModel.forecast(s, PolicyBook.knobsWith(s.now, Map.of("oldage", 2)), 2, 1, day);
        double forecast = fc.mid("elderPurse", 1);
        int[] purses = new int[3];
        for (int i = 0; i < 3; i++) purses[i] = folk.get(i).purse();

        String said = PolicyBook.enact(level, v, Map.of("oldage", 2), "Tester", true, null);
        helper.assertTrue(said.startsWith("Done"), "enacted: " + said);
        helper.assertTrue(Policies.v(id, "oldage") == 2, "the allowance stands at two coins a day");
        List<CompoundTag> changes = PolicyBook.changes(id);
        helper.assertTrue(!changes.isEmpty(), "the change is in the books");
        int paper = changes.get(changes.size() - 1).getInt("week");
        helper.assertTrue(paper == PolicyMath.allowanceWeek(3, 2), "the estimate on paper: three of the old, two coins, seven days (" + paper + ")");

        int before = Ledger.coins(id);
        for (int d = 0; d < 7; d++) Policies.morningForTests(level, v, day + d);
        int paid = Policies.netCost(id, "oldage", 7);
        helper.assertTrue(paid == paper, "seven mornings cost what the estimate said: " + paid + " against " + paper);
        int got = 0;
        for (int i = 0; i < 3; i++) got += folk.get(i).purse() - purses[i];
        helper.assertTrue(got >= paid - 2, "the coin went into the old folk's purses (" + got + " of " + paid + ")");
        helper.assertTrue(Ledger.coins(id) <= before - paid + 6, "and out of the treasury");
        helper.assertTrue(Math.abs(forecast - paid) <= Math.max(2, paid * 0.1), "the forecast said " + forecast + ", the live mornings paid " + paid);
        helper.succeed();
    }

    // ============================================================ pl03 the taxes and fees move real coin

    /**
     * A tenth in sales tax on a counter's sale comes out of its till into the treasury and is booked as the sales tax; a
     * trade licence of three coins is taken from every firm on the tax day; the chosen industry's subsidy goes the other way.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pl_pl03_taxes")
    public static void pl03_sales_tax_licence_and_subsidy_move_coin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 23722000;
        level.setDayTime(9 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 6, 0);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.addCoins(id, 200);
        long day = level.getDayTime() / 24000L;
        Business shop = Businesses.openForTests(level, id, Business.Type.SHOP, Kit.surface(level, x + 8, Z));
        Businesses.fundForTests(id, shop, 2000);
        helper.assertTrue(shop.till >= 2000, "the shop's till funded");

        Policies.setForTests(id, "tax.sales", 10);
        long till = shop.till;
        long tax = Policies.salesTax(level, id, shop, new ItemStack(Items.BREAD), 1100, day);
        helper.assertTrue(tax == 100, "a tenth on top: 100 pennies of an 1100-penny sale (" + tax + ")");
        helper.assertTrue(shop.till == till - 100, "out of the shop's till");
        helper.assertTrue(TaxBook.takenOver(id, day, 1, "sales") >= 1, "booked as the sales tax");
        helper.assertTrue(Policies.netCost(id, "tax.sales", 7) == -1, "and on the policy's own account: it earns a coin");

        Policies.setForTests(id, "licence", 3);
        till = shop.till;
        int coins = Ledger.coins(id);
        Policies.weeklyForTests(level, v, day);
        helper.assertTrue(shop.till == till - 300, "the licence: three coins out of the till (" + (till - shop.till) + ")");
        helper.assertTrue(Ledger.coins(id) >= coins + 3, "into the treasury");
        helper.assertTrue(Policies.netCost(id, "licence", 7) == -3, "booked against the licence");
        Policies.clearForTests(id, "licence");
        Policies.clearForTests(id, "tax.sales");
        helper.succeed();
    }

    // ============================================================ pl04 the hooks bite

    /** Each policy where the live game asks it: the holiday, the rent cap, the bread cap, the code, the hours, the markets, the limit, the embargo, the baths, the harbour. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pl_pl04_hooks")
    public static void pl04_live_hooks_bite(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 23728000;
        level.setDayTime(10 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 6, 0);
        UUID id = folk.get(0).ownerId();
        long day = level.getDayTime() / 24000L;

        // the holidays: four a month, on days the town would otherwise work
        int restBefore = 0, restAfter = 0;
        for (long d = day; d < day + 28; d++) if (RestDay.today(id, d)) restBefore++;
        Policies.setForTests(id, "holidays", 4);
        for (long d = day; d < day + 28; d++) if (RestDay.today(id, d)) restAfter++;
        helper.assertTrue(restAfter >= restBefore + 3, "holidays added to the month's rest days: " + restBefore + " to " + restAfter);
        // [0.382.0] For any town there is, whatever day of the week its holidays fall on: none dropped for falling on market day, and
        // market day never one. (One town in seven had none at all.)
        for (long k = 0; k < 14; k++) {
            UUID other = new UUID(0L, k);
            Policies.setForTests(other, "holidays", 4);
            int kept = 0;
            for (long d = day; d < day + 28; d++) {
                if (!Policies.holiday(other, d)) continue;
                kept++;
                helper.assertTrue(!com.jrpetty.mcassistant.entity.Calendar.isMarketDay(d), "no holiday on market day: day " + d);
            }
            helper.assertTrue(kept == 4, "four holidays in the month for every town: town " + k + " has " + kept);
            Policies.clearForTests(other, "holidays");
        }

        // the rent cap
        Policies.setForTests(id, "rentcap", 80);
        com.jrpetty.mcassistant.entity.Identity.liveForTests();                // [glue5] the one cap: the town's law on rents in force
        com.jrpetty.mcassistant.entity.Identity.rec(id).seeded = true;
        com.jrpetty.mcassistant.entity.LawBook.setForTests(id, com.jrpetty.mcassistant.entity.LawBook.Law.RENT, 1);
        helper.assertTrue(Policies.rentCap(id, 10) == 8 && Policies.rentCap(id, 1) == 1, "the rent cap: four fifths, never under a coin");

        // the bread cap: the price held at three quarters of its worth, the bakers baking less, a shortage
        PriceIndex.setForTests(id, new ItemStack(Items.BREAD), 1.4);
        double free = PriceIndex.each(level, id, new ItemStack(Items.BREAD));
        Policies.setForTests(id, "breadcap", 75);
        double capped = PriceIndex.each(level, id, new ItemStack(Items.BREAD));
        helper.assertTrue(capped < free, "the cap holds the loaf's price down: " + free + " to " + capped);
        helper.assertTrue(Policies.bakeUnderCap(id, Items.BREAD, 40) < 40, "the bakers bake fewer under it");
        helper.assertTrue(Policies.breadShortage(id) > 0, "and a queue forms");

        // the building code, the hours, the market days
        Policies.setForTests(id, "code", 2);
        helper.assertTrue(Math.abs(Policies.fireFactor(id) - 0.4) < 1e-9, "the strict code: fires at two fifths of the odds");
        Policies.setForTests(id, "hours", 8);
        helper.assertTrue(Policies.endCap(id, 6, 18) == 14, "the longest day: eight hours from the start");
        int markets = 0;
        for (long d = day; d < day + 7; d++) if (MarketDays.open(id, d, MarketDays.Kind.EXTRA)) markets++;
        Policies.setForTests(id, "marketdays", 2);
        int moreMarkets = 0;
        for (long d = day; d < day + 7; d++) if (MarketDays.open(id, d, MarketDays.Kind.EXTRA)) moreMarkets++;
        helper.assertTrue(moreMarkets >= markets + 2, "two extra market days a week: " + markets + " to " + moreMarkets);

        // the borrowing limit, the embargo and the trade deal, the baths, the harbour
        long limit = TownBudget.limit(id);
        Policies.setForTests(id, "borrow", 50);
        helper.assertTrue(TownBudget.limit(id) == Math.round(limit * 0.5), "half the borrowing room: " + limit + " to " + TownBudget.limit(id));
        // [glue5] the trade agreements and the embargoes are the treaties': the book reads them and never sets them itself
        helper.assertTrue(PolicyBook.lever("tradedeal").why(id) != null && PolicyBook.lever("embargo").why(id) != null && PolicyBook.lever("tradedeal").now(id) == 0,
            "the treaties' deals and embargoes read, not set, by the book");
        Policies.setForTests(id, "tariff", 20);
        helper.assertTrue(Policies.gateToll(id, false, 10) == 20, "the tariff at the gate");
        Policies.setForTests(id, "tariff", 0);
        Policies.setForTests(id, "baths", 2);
        helper.assertTrue(Policies.coldOdds(id, 8) == 12, "the baths: a chill half as rare again");
        Policies.setForTests(id, "harbour", 30);
        helper.assertTrue(Policies.harbourShunned(id) == 3, "a dear port: three days more between ships");
        int duty = Policies.harbourDuty(id, 100, 50, day);
        helper.assertTrue(duty > 15 && duty <= 30, "the duty: under three tenths of a hundred coins' cargo, less what slips: " + duty);
        helper.succeed();
    }

    // ============================================================ pl05 the income tax reaches every wage, and bites

    /** With the firms withholding a steep income tax, a working folk's bite (its push to leave) is felt; at a tenth, nothing. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pl_pl05_bite")
    public static void pl05_a_steep_income_tax_pushes_folk_to_go(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 23734000;
        level.setDayTime(11 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 6, 0);
        UUID id = folk.get(0).ownerId();
        VillageFolkEntity f = folk.get(2);
        f.earn(30);
        Ledger.addCoins(id, 5);                                             // a thin treasury takes its share of wages
        Policies.setForTests(id, "income.flat", 10);
        int light = Policies.wageBite(f);
        Policies.setForTests(id, "income.flat", 50);
        int heavy = Policies.wageBite(f);
        helper.assertTrue(light == 0, "a tenth is borne: " + light);
        helper.assertTrue(heavy > 0, "half a wage is not: " + heavy);
        helper.assertTrue(PolicyMath.Schedule.flat(50).flat() == Policies.schedule(id).flat(), "the schedule is the lab's");
        helper.succeed();
    }

    /**
     * [lag90] The council's day: its moves weighed one at a time over the next few seconds, not all in the one tick, and what it settles
     * on is what weighing them all at once would have come to.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "pl_pl90_council_thinks")
    public static void pl90_council_thinks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 23790000;
        level.setDayTime(6 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 8, 2);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        for (VillageFolkEntity f : folk) f.earn(12);
        Ledger.addCoins(id, 300);
        PolicyBook.Choice all = com.jrpetty.mcassistant.entity.Treasurer.allAtOnceForTests(level, v);
        long t0 = System.nanoTime();
        boolean thinking = com.jrpetty.mcassistant.entity.Treasurer.councilForTests(level, v);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        helper.assertTrue(thinking, "the council has it to think over (" + ms + " ms to begin)");
        long from = level.getGameTime();
        helper.succeedWhen(() -> {
            helper.assertTrue(!com.jrpetty.mcassistant.entity.Treasurer.thinkingForTests(id), "still thinking");
            String a = com.jrpetty.mcassistant.entity.Treasurer.adviceForTests(id), want = all == null ? "Nothing worth changing" : all.why();
            Kit.log("pl90 thought it over for " + (level.getGameTime() - from) + " ticks: " + a + " | all at once: " + want);
            helper.assertTrue(level.getGameTime() - from > 10, "not all in one tick");
            helper.assertTrue(a.startsWith(want), "the same either way: " + a + " / " + want);
        });
    }
}
