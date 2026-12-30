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
}
