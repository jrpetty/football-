package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Accounts;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.Crafts;
import com.jrpetty.mcassistant.entity.Economy;
import com.jrpetty.mcassistant.entity.LaidDown;
import com.jrpetty.mcassistant.entity.EconomyEra;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.Pails;
import com.jrpetty.mcassistant.entity.Payroll;
import com.jrpetty.mcassistant.entity.Privatisation;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [chores101] The businesses nobody works any more closed and their coin back in folk's hands (LaidDown); the market's cash paid
 * on, the town's wages first and then everybody it owes a share (MarketMaker); the town's own beds unpicked on nobody's bill.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class LaidDownGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 70000;

    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int purse, StationTask... trades) {
        Kit.reset(level);
        MarketMaker.liveForTests(true);
        level.setDayTime(8 * 24000L + 7000L);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < trades.length; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 3 + (i % 4) * 2, Z - 2 + (i / 4) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setJob(trades[i]);
            f.spend(f.purse());
            f.earn(purse);
            folk.add(f);
        }
        return folk;
    }

    private static Business firm(UUID id, String type, VillageFolkEntity f) {
        return Businesses.of(id, type + ":" + f.getUUID());
    }

    private static void books(Business b, long till, long day) {
        b.till = till;
        b.opened = day;
        b.days.clear();
        b.today(day).revenue = 500;
    }

    /**
     * A miner turned farmer, a farmer turned miner, a miner at it still. A week on, the two dead businesses are closed: what each was
     * owed and owed set off, its till paying the rest, the coin left in its owner's purse; the working mine untouched; not a
     * penny made or lost. Before the week is out, neither is one of the two a folk may have.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ld01_closed")
    public static void ld01_closed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 14210000;
        List<VillageFolkEntity> folk = town(helper, level, x, 0, StationTask.MINE, StationTask.FARM, StationTask.MINE, StationTask.WOOD);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.addCoins(id, 300);
        MarketMaker.openForTests(level, v);
        long day = level.getDayTime() / 24000L;
        VillageFolkEntity a = folk.get(0), b = folk.get(1), c = folk.get(2);
        Business mineA = firm(id, "mine", a), farmB = firm(id, "farm", b), mineC = firm(id, "mine", c);
        helper.assertTrue(mineA != null && farmB != null && mineC != null && mineA.ownedBy(a.getUUID()) && farmB.ownedBy(b.getUUID()), "each hand its own business");
        long gave = mineA.till + farmB.till + mineC.till;
        books(mineA, 1234, day);
        books(farmB, 700, day);
        books(mineC, 900, day);
        MarketMaker.cashIn(id, Math.max(0, gave));                        // (what the tests took out of the tills or put in, evened below)
        Accounts.Account fa = Accounts.Account.firm(mineA), fb = Accounts.Account.firm(farmB);
        MarketMaker.oweForTests(id, fa, 5000);                             // the stores owe A's mine fifty coins
        Accounts.oweForTests(id, fb, 2000, "seed corn");                    // B's field owes them twenty
        a.setJob(StationTask.FARM);
        b.setJob(StationTask.MINE);
        long census = CoinCensus.count(id);
        Kit.Expect ok = new Kit.Expect();
        ok.that(LaidDown.morningForTests(level, v, day + 3) == 0, "nothing closed after three days");
        ok.that(Privatisation.ownsForTests(id, a) == 0, "the mine it left is not one of its two: " + Privatisation.ownsForTests(id, a));
        int pa = a.purse(), pb = b.purse();
        int n = LaidDown.morningForTests(level, v, day + 8);
        ok.that(n == 2, "two closed: " + n);
        ok.that(firm(id, "mine", a) == null && firm(id, "farm", b) == null, "gone from the books");
        ok.that(firm(id, "mine", c) == mineC && mineC.till == 900, "the one still worked untouched");
        ok.that(a.purse() - pa == 12, "its till in its owner's purse: " + (a.purse() - pa));
        ok.that(Accounts.changeForTests(id, a) == 34, "the odd pennies kept for it: " + Accounts.changeForTests(id, a));
        ok.that(MarketMaker.creditForTests(id, Accounts.Account.folk(a)) == 5000 && MarketMaker.creditForTests(id, fa) == 0, "what the stores owed the mine, owed to its owner");
        ok.that(b.purse() == pb && Accounts.owed(id, fb) == 0, "B's till went on what it owed, and the rest is written off: " + (b.purse() - pb) + ", " + Accounts.owed(id, fb));
        ok.that(CoinCensus.count(id) == census, "not a penny made or lost: " + census + " -> " + CoinCensus.count(id));
        Kit.log("[chores101] ld01 closed " + n + ", A " + (a.purse() - pa) + "c, B " + (b.purse() - pb) + "c, census " + census + " -> " + CoinCensus.count(id));
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /**
     * The market's cash of a morning: with its watch unpaid and producers owed, half of what it has over its day's float goes to the
     * treasury for the wages that come first; the rest to everybody it owes, a share each, the small bills cleared.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ld02_wages_first")
    public static void ld02_wages_first(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 14214000;
        List<VillageFolkEntity> folk = town(helper, level, x, 0, StationTask.MINE, StationTask.FARM, StationTask.MINE, StationTask.WOOD);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Kit.era(id, EconomyEra.Stage.COIN, EconomyEra.Route.MARKET);          // a coin town: it pays its hands by its budget
        Ledger.addCoins(id, 200);
        MarketMaker.openForTests(level, v);
        long day = level.getDayTime() / 24000L;
        long had = Businesses.treasuryPence(id);
        Businesses.fromTreasuryForTests(id, had);
        MarketMaker.cashIn(id, had);
        long cash = MarketMaker.cash(id);
        Accounts.debtForTests(id, "public works", 90_000, day, "stone");   // the town's IOUs to it: it is worth more than it owes
        Kit.Expect ok = new Kit.Expect();
        Accounts.Account f0 = Accounts.Account.firm(firm(id, "mine", folk.get(0))), f1 = Accounts.Account.firm(firm(id, "farm", folk.get(1))),
            f2 = Accounts.Account.firm(firm(id, "mine", folk.get(2)));
        MarketMaker.oweForTests(id, f0, 40_000);
        MarketMaker.oweForTests(id, f1, 300);
        MarketMaker.oweForTests(id, f2, 40_000);
        long[] fl = MarketMaker.floatForTests(id);
        long census = CoinCensus.count(id);
        Payroll.firstForTests(id, 30);
        MarketMaker.wagesFirstForTests(id);
        long spare = cash - fl[1], wages = Businesses.treasuryPence(id);
        ok.that(fl[1] == 1000, "its float ten coins while it has bought nothing: " + fl[1]);
        ok.that(wages == Math.min(3000, spare / 2 / 100 * 100), "the wages that come first out of its takings: " + wages + " of " + spare);
        MarketMaker.payCreditForTests(level, id);
        long c0 = 40_000 - MarketMaker.creditForTests(id, f0), c2 = 40_000 - MarketMaker.creditForTests(id, f2);
        ok.that(MarketMaker.creditForTests(id, f1) == 0, "the small bill paid off");
        ok.that(Math.abs(c0 - c2) <= 1 && c0 > 0, "the two large ones a share each: " + c0 + ", " + c2);
        ok.that(MarketMaker.cash(id) == 1000, "down to its float: " + MarketMaker.cash(id));
        ok.that(CoinCensus.count(id) == census, "not a penny made or lost: " + census + " -> " + CoinCensus.count(id));
        Kit.log("[chores101] ld02 cash " + cash + ", wages " + wages + ", shares " + c0 + " and " + c2 + ", worth " + fl[3]);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /** The town's own spare beds unpicked by its tailor: the tailor's business is not billed for them, nor paid for the wool. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ld03_unpicked")
    public static void ld03_unpicked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 14218000;
        List<VillageFolkEntity> folk = town(helper, level, x, 5, StationTask.TAILOR, StationTask.FARM, StationTask.MINE, StationTask.WOOD);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        for (int k = 0; k < 3; k++) {
            BlockPos at = Kit.surface(level, x + 6 + 2 * k, Z + 6);
            level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
            ZoneChests.mark(level, at);
            Container c = (Container) level.getBlockEntity(at);
            if (k < 2) for (int i = 0; i < c.getContainerSize(); i++) c.setItem(i, new ItemStack(Items.RED_BED));
            c.setChanged();
        }
        Villages.forgetStores(id);
        Ledger.addCoins(id, 200);
        MarketMaker.openForTests(level, v);
        Villages.builtAtForTests(id, "workshop", Kit.surface(level, x + 14, Z));
        Businesses.ensure(level, id);
        Business shop = Businesses.of(id, "tailor");
        helper.assertTrue(shop != null, "the tailor's a business");
        long till = shop.till, account = shop.account;
        Economy.openCraft(id, StationTask.TAILOR);
        String did = Crafts.unpickForTests(level, v);
        Economy.closeCraft();
        Kit.Expect ok = new Kit.Expect();
        ok.that(did != null, "beds unpicked: " + did);
        ok.that(Market.stock(level, id, s -> s.is(ItemTags.WOOL)) >= 12, "the wool in the stores");
        ok.that(shop.till == till && shop.account == account, "the tailor neither billed nor paid: till " + till + " -> " + shop.till + ", account " + account + " -> " + shop.account);
        Kit.log("[chores101] ld03 " + did + "; till " + till + " -> " + shop.till + ", account " + account + " -> " + shop.account);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /** The stores' full buckets emptied but for a few, on nobody's bill; one with a household's mark left as it is. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ld04_pails")
    public static void ld04_pails(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 14222000;
        List<VillageFolkEntity> folk = town(helper, level, x, 5, StationTask.STORE, StationTask.RANCH, StationTask.MINE, StationTask.WOOD);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        for (int k = 0; k < 2; k++) {
            BlockPos at = Kit.surface(level, x + 6 + 2 * k, Z + 6);
            level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
            ZoneChests.mark(level, at);
            Container c = (Container) level.getBlockEntity(at);
            if (k == 0) {
                for (int i = 0; i < 20; i++) c.setItem(i, new ItemStack(Items.WATER_BUCKET));
                ItemStack named = new ItemStack(Items.WATER_BUCKET);
                named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("the parson's"));
                c.setItem(20, named);
            }
            c.setChanged();
        }
        Villages.forgetStores(id);
        Ledger.addCoins(id, 200);
        MarketMaker.openForTests(level, v);
        long census = CoinCensus.count(id), treasury = Businesses.treasuryPence(id), debts = Accounts.debts(id);
        int n = Pails.empty(level, id), again = Pails.empty(level, id);
        int full = Market.stock(level, id, s -> s.is(Items.WATER_BUCKET)), empty = Market.stock(level, id, s -> s.is(Items.BUCKET));
        Kit.Expect ok = new Kit.Expect();
        ok.that(n == 20 - Pails.FULL && again == 0, "the spare ones tipped out, once: " + n + ", then " + again);
        ok.that(full == Pails.FULL + 1 && empty == n, "a few kept full and the one with a name, and every bucket still there: " + full + " full, " + empty + " empty");
        ok.that(CoinCensus.count(id) == census && Businesses.treasuryPence(id) == treasury && Accounts.debts(id) == debts, "nobody billed: treasury "
            + treasury + " -> " + Businesses.treasuryPence(id) + ", IOUs " + debts + " -> " + Accounts.debts(id));
        Kit.log("[pails] ld04 emptied " + n + "; " + full + " full, " + empty + " empty");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /**
     * [credit436] A miner renting its house, its mine owed a hundred and fifty coins by a market with none to pay it, and the town owing
     * that market two hundred: the house is its own, for what it had put by and what it was owed. Both debts are down by as much, and not
     * a penny made or lost. The next one along, owed too little, goes on renting.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ld05_home_for_what_its_owed")
    public static void ld05_home_for_what_its_owed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6216000;
        List<VillageFolkEntity> folk = town(helper, level, x, 0, StationTask.MINE, StationTask.MINE, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Ledger.addCoins(id, 300);
        MarketMaker.openForTests(level, v);
        long day = level.getDayTime() / 24000L;
        VillageFolkEntity a = folk.get(0), b = folk.get(1);
        Business mineA = firm(id, "mine", a), mineB = firm(id, "mine", b);
        helper.assertTrue(mineA != null && mineB != null, "each its own mine");
        long gave = mineA.till + mineB.till;
        books(mineA, 1000, day);
        books(mineB, 1000, day);
        MarketMaker.cashIn(id, Math.max(0, gave));
        BlockPos west = v.centre().offset(-14, 0, 0), east = v.centre().offset(14, 0, 0);
        Ledger.built(id, "house", west, net.minecraft.core.Direction.NORTH);
        Ledger.built(id, "house", east, net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.Homes.liveForTests(id, west, List.of(a), com.jrpetty.mcassistant.entity.Homes.Tenure.RENTED, null, "");
        com.jrpetty.mcassistant.entity.Homes.liveForTests(id, east, List.of(b), com.jrpetty.mcassistant.entity.Homes.Tenure.RENTED, null, "");
        Accounts.Account fa = Accounts.Account.firm(mineA), fb = Accounts.Account.firm(mineB);
        MarketMaker.oweForTests(id, fa, 15_000);
        MarketMaker.oweForTests(id, fb, 4_000);
        Accounts.debtForTests(id, "the works", 20_000, day, "stone");
        long census = CoinCensus.count(id), treasury = Businesses.treasuryPence(id);
        boolean sold = com.jrpetty.mcassistant.entity.Homes.buysOnCreditForTests(level, v, west, 120, 20);
        long after = CoinCensus.count(id);
        boolean other = com.jrpetty.mcassistant.entity.Homes.buysOnCreditForTests(level, v, east, 120, 0);
        Kit.Expect ok = new Kit.Expect();
        ok.that(sold && "OWNED".equals(com.jrpetty.mcassistant.entity.Homes.tenureForTests(id, west)), "its house is its own");
        ok.that(MarketMaker.creditForTests(id, fa) == 5_000, "a hundred coins of what its mine was owed went on it: " + MarketMaker.creditForTests(id, fa) + " left");
        ok.that(Accounts.debts(id) == 10_000, "and the town owes its market a hundred less: " + Accounts.debts(id));
        ok.that(Businesses.treasuryPence(id) - treasury == 2_000, "the twenty it had put by in the treasury: " + (Businesses.treasuryPence(id) - treasury));
        ok.that(!other && "RENTED".equals(com.jrpetty.mcassistant.entity.Homes.tenureForTests(id, east)) && MarketMaker.creditForTests(id, fb) == 4_000,
            "the next, owed forty for a house of a hundred and twenty, rents on and is owed it still");
        Kit.log("[credit436] ld05 sold " + sold + "; the mine is owed " + MarketMaker.creditForTests(id, fa) + ", the town owes " + Accounts.debts(id)
            + ", census " + census + " -> " + after + ", the other " + other);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /** [bind436] A guard's bandages stay in its pack when it puts its day's work away; a farmer's three go into the stores. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ld06_bandages_kept")
    public static void ld06_bandages_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 6220000, 0, StationTask.GUARD, StationTask.FARM, StationTask.GUARD);
        VillageFolkEntity guard = folk.get(0), farmer = folk.get(1), relief = folk.get(2);
        ItemStack three = new ItemStack(com.jrpetty.mcassistant.item.KitchenItems.BANDAGE.get(), 3);
        int g0 = guard.stashable(), f0 = farmer.stashable();
        guard.insertGiven(three.copy());
        farmer.insertGiven(three.copy());
        int g3 = guard.stashable() - g0, f3 = farmer.stashable() - f0;
        guard.insertGiven(three.copy());
        int g6 = guard.stashable() - g0;
        Kit.Expect ok = new Kit.Expect();
        ok.that(g3 == 0, "the guard keeps its three: " + g3 + " to put away");
        ok.that(g6 == 3, "and no more than three: " + g6);
        ok.that(f3 == 3, "the farmer's go into the stores: " + f3);
        // The change of the watch: what it picked up goes to its relief, its bandages and its arrows stay on it.
        com.jrpetty.mcassistant.entity.WorkZone beat = com.jrpetty.mcassistant.entity.WorkZone.around(guard.blockPosition(), 6, 8);
        guard.assignPlot(beat, "the gate");
        relief.assignPlot(beat, "the gate");
        guard.insertItem(new ItemStack(Items.ARROW, 20));
        guard.insertItem(new ItemStack(Items.LEATHER, 5));
        java.util.function.ToIntFunction<VillageFolkEntity> bound = f -> f.countMatching(s -> s.is(three.getItem()));
        int r0 = bound.applyAsInt(relief);
        guard.handOverForTests();
        int kept = bound.applyAsInt(guard), over = bound.applyAsInt(relief) - r0, arrows = guard.countMatching(s -> s.is(Items.ARROW));
        int hides = relief.countMatching(s -> s.is(Items.LEATHER));
        ok.that(kept == 3 && over == 3, "three stay on it and the three too many go on: " + kept + " and " + over);
        ok.that(arrows >= 20, "its arrows stay on it: " + arrows);
        ok.that(hides == 5, "the hides it picked up go to its relief: " + hides);
        Kit.log("[bind436] ld06 guard " + g3 + " then " + g6 + ", farmer " + f3 + "; at the change of the watch it keeps " + kept + " and hands on " + over
            + ", " + arrows + " arrows kept, " + hides + " hides handed on");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }
}
