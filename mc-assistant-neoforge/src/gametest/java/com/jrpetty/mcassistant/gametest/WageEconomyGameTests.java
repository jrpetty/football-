package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Accounts;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.CoinPress;
import com.jrpetty.mcassistant.entity.EconomyEra;
import com.jrpetty.mcassistant.entity.EconomyEra.Route;
import com.jrpetty.mcassistant.entity.EconomyEra.Stage;
import com.jrpetty.mcassistant.entity.Ethos;
import com.jrpetty.mcassistant.entity.Identity;
import com.jrpetty.mcassistant.entity.LawBook;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.MineDemand;
import com.jrpetty.mcassistant.entity.Payroll;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [econ7] Wages out of what a town takes in.
 * <ul>
 * <li>we01: a market town with a thin treasury pays as many of its own hands as its budget buys, each in full, the watch
 *     first; the rest are on the commons, and one of them takes its supper at the stores for nothing, owing nothing, with no
 *     coin out of the treasury for it. No coin is made or lost.</li>
 * <li>we02: the same town with coin coming into its treasury day by day (its taxes, its market's surplus) takes on more
 *     paid hands as the takings grow, paid in full every morning, the treasury never emptied.</li>
 * <li>we03: a played town (eras at work) in barter wants gold of its mine for its press; its press strikes the first coin;
 *     a market town short of coin strikes more of the stores' gold at its press, booked as struck, every coin counted.</li>
 * <li>we04: a closed-minded town still short of hands never votes its borders shut, and one founded shut opens them.</li>
 * <li>we05: a town with no coin pays the pedlar for its farmer's buckets in kind, out of its stores' timber.</li>
 * </ul>
 * x 1,420,000-1,426,000, z 73000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WageEconomyGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 73000;
    private static final long DAY = 24000L * 20;

    private record Town(UUID village, Villages.Village v, BlockPos heart, List<Container> stores, List<VillageFolkEntity> folk) {}

    private static BlockPos flat(ServerLevel level, int cx, int cz, int r) {
        BlockPos mid = Kit.surface(level, cx, cz);
        int y = mid.getY();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                for (int dy = -3; dy < 0; dy++) {
                    level.setBlock(new BlockPos(x, y + dy, z), dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                for (int dy = 0; dy < 16; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
        return new BlockPos(cx, y, cz);
    }

    /** A town of so many folk at these trades, purses empty, its treasury empty, its stores four empty chests by the heart. */
    private static Town town(GameTestHelper helper, int x, StationTask... trades) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        level.setDayTime(DAY + 1000);
        level.setWeatherParameters(24000, 0, false, false);
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = flat(level, x, Z, 28);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < trades.length; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, i == 0 ? heart : heart.south(2 + (i % 6)).east(2 * (i / 6)), 0.0F);
            helper.assertTrue(f != null && (folk.isEmpty() || folk.get(0).ownerId().equals(f.ownerId())), "folk " + i + " of the town");
            f.ensurePersona();
            if (trades[i] != StationTask.NONE) f.setJob(trades[i]);
            if (f.purse() > 0) f.spend(f.purse());
            folk.add(f);
        }
        UUID id = folk.get(0).ownerId();
        for (BlockPos p : Villages.storeChests(level, id)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                c.clearContent();
                c.setChanged();
            }
        }
        List<Container> stores = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            BlockPos at = new BlockPos(heart.getX() + 4 + 2 * k, heart.getY(), heart.getZ() - 4);
            level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
            ZoneChests.mark(level, at);
            stores.add((Container) level.getBlockEntity(at));
        }
        Villages.forgetStores(id);
        Villages.forgetStock();
        Ledger.takeCoins(id, Ledger.coins(id));
        Ledger.paid(id, level.getDayTime() / 24000L);                          // the town's own morning done: the test pays
        Payroll.resetForTests();
        return new Town(id, Villages.get(id), heart, stores, folk);
    }

    private static void stock(Town t, Item it, int n) {
        for (Container c : t.stores()) {
            for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
                if (!c.getItem(i).isEmpty()) continue;
                int k = Math.min(n, it.getDefaultMaxStackSize());
                c.setItem(i, new ItemStack(it, k));
                n -= k;
            }
            c.setChanged();
        }
        if (n > 0) throw new IllegalStateException("the test's stores are full");
        Villages.forgetStock();
    }

    /** What the stores hold of what a pedlar takes (hides, wool, timber, stone), at what each is worth in a swap. */
    private static double goodsWorth(ServerLevel level, UUID id) {
        double w = 0;
        for (Item it : new Item[]{ Items.LEATHER, Items.WHITE_WOOL, Items.OAK_LOG, Items.COBBLESTONE, Items.STONE }) {
            w += Market.stock(level, id, s -> s.is(it)) * com.jrpetty.mcassistant.entity.Barter.worth(new ItemStack(it));
        }
        return w;
    }

    private static int purses(Town t) {
        int n = 0;
        for (VillageFolkEntity f : t.folk()) n += f.purse();
        return n;
    }

    private static final StationTask[] TEN = { StationTask.GUARD, StationTask.GUARD, StationTask.SMITH, StationTask.COOK, StationTask.TAILOR,
        StationTask.HAUL, StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH };

    // ============================================================ we01: whole wages within its means, the rest fed in kind

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we01_wages_within_means")
    public static void we01_wages_within_means(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_420_000, TEN);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            MarketMaker.liveForTests(true);
            try {
                Kit.era(id, Stage.COIN, Route.MARKET);
                Payroll.resetForTests();
                Ledger.takeCoins(id, Ledger.coins(id));
                for (VillageFolkEntity f : t.folk()) if (f.purse() > 0) f.spend(f.purse());
                ok.that(Payroll.budgeted(id), "a coin town on the market road pays by its budget");
                Ledger.addCoins(id, 70);                                         // staging: a thin treasury, a week of a few wages
                long before = CoinCensus.count(id);
                int nominal = Market.wageBill(id);
                int treasury0 = Ledger.coins(id);
                Market.payWages(level, t.v());
                Payroll.Day d = Payroll.latest(id);
                long[] posts = Payroll.lastPosts(id), budget = Payroll.lastBudget(id);
                Kit.log("we01 " + Payroll.line(id) + "; owed " + (d == null ? -1 : d.owed[0]) + ", paid " + (d == null ? -1 : d.paid[0])
                    + "; the old bill " + nominal + "; treasury " + treasury0 + " -> " + Ledger.coins(id) + "; share " + Market.lastShare(id));
                ok.that(d != null && posts != null && budget != null, "a payday by the budget");
                if (d != null && posts != null && budget != null) {
                    ok.that(d.owed[0] == d.paid[0], "every post paid in full: owed " + d.owed[0] + ", paid " + d.paid[0]);
                    ok.that(d.paid[0] <= budget[1] && budget[1] <= treasury0, "within the budget, the budget within the treasury: " + d.paid[0] + " of " + budget[1]);
                    ok.that(posts[1] >= 1 && posts[1] < t.folk().size(), "some posts, not every hand: " + posts[1] + " of " + t.folk().size());
                    ok.that(posts[2] >= 1 && Payroll.commonsCount(id) == posts[2], "the rest on the commons: " + posts[2]);
                    ok.that(d.owed[0] < nominal, "it owes what it can pay, not the whole town's wages: " + d.owed[0] + " against " + nominal);
                }
                ok.that(Market.lastShare(id) == 100, "nobody paid short: " + Market.lastShare(id));
                ok.that(Ledger.coins(id) >= 0 && Ledger.coins(id) < treasury0, "the treasury paid, and holds on: " + Ledger.coins(id));
                ok.that(Payroll.posted(id, t.folk().get(0)) || Payroll.posted(id, t.folk().get(1)), "the watch first");
                ok.that(CoinCensus.count(id) == before, "not a coin made or lost: " + before + " -> " + CoinCensus.count(id));
                // A hand on the commons takes its supper at the stores: nothing paid, nothing owed, no coin out of the treasury.
                VillageFolkEntity c = null;
                for (VillageFolkEntity f : t.folk()) if (Payroll.onCommons(id, f) && f.purse() == 0) { c = f; break; }
                ok.that(c != null, "a hand on the commons with an empty purse");
                if (c != null) {
                    int treas = Ledger.coins(id), purse = c.purse();
                    long owed = Accounts.owed(id, Accounts.Account.folk(c));
                    long got = Accounts.debitForTests(level, id, Accounts.Account.folk(c), 120, Accounts.Purpose.FOOD);
                    Kit.log("we01 " + c.displayNameCap() + " (on the commons) drew its supper: paid " + got + ", owed " + Accounts.owed(id, Accounts.Account.folk(c))
                        + ", treasury " + treas + " -> " + Ledger.coins(id));
                    ok.that(got == 0 && c.purse() == purse, "fed in kind: it paid nothing");
                    ok.that(Accounts.owed(id, Accounts.Account.folk(c)) == owed, "and owes nothing for it");
                    ok.that(Ledger.coins(id) == treas, "and the treasury paid no relief for it: " + treas + " -> " + Ledger.coins(id));
                }
                // A morning with nothing to pay anybody: what comes in after is kept for the watch, not lent to the market.
                Ledger.takeCoins(id, Ledger.coins(id));
                Market.payWages(level, t.v());
                long[] none = Payroll.lastPosts(id);
                ok.that(none != null && none[1] == 0, "an empty treasury posts nobody: " + (none == null ? "-" : none[1]));
                Ledger.addCoins(id, 20);                                         // staging: a day's takings
                long lend = Payroll.lendable(id);
                Kit.log("we01 an empty morning's posts " + (none == null ? "-" : none[1]) + "; 20 coins in after, lendable " + lend + "p");
                ok.that(lend < 1000, "the watch's two days kept back from the market's loans: " + lend + "p of 2000p lendable");
            } finally {
                MarketMaker.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we02: more coin coming in, more paid posts

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we02_takings_buy_posts")
    public static void we02_takings_buy_posts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_422_000, TEN);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            MarketMaker.liveForTests(true);
            try {
                Kit.era(id, Stage.COIN, Route.MARKET);
                List<Long> postsByDay = new ArrayList<>();
                long day = level.getDayTime() / 24000L;
                for (int k = 0; k < 7; k++) {
                    level.setDayTime((day + k) * 24000L + 1000L);
                    // Staging: what the treasury took since the last payday (its taxes, rents and its market's surplus), more each day.
                    if (k > 0) Ledger.addCoins(id, 6 * k);
                    int treasury = Ledger.coins(id);
                    Market.payWages(level, t.v());
                    Payroll.Day d = Payroll.latest(id);
                    long[] posts = Payroll.lastPosts(id);
                    long n = posts == null ? 0 : posts[1];
                    postsByDay.add(n);
                    Kit.log("we02 day " + k + ": treasury " + treasury + " -> " + Ledger.coins(id) + "; " + Payroll.line(id) + "; share " + Market.lastShare(id));
                    ok.that(d == null || d.owed[0] == d.paid[0], "day " + k + ": every post paid in full");
                    ok.that(Market.lastShare(id) == 100 || Market.lastShare(id) < 0, "day " + k + ": nobody paid short: " + Market.lastShare(id));
                    ok.that(Ledger.coins(id) >= 0, "day " + k + ": the treasury solvent");
                }
                Kit.log("we02 paid posts by day " + postsByDay);
                ok.that(postsByDay.get(0) == 0, "an empty treasury pays nobody: " + postsByDay.get(0));
                ok.that(postsByDay.get(postsByDay.size() - 1) > postsByDay.get(1), "more coming in, more paid posts: " + postsByDay);
            } finally {
                MarketMaker.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we03: the mint in a played town

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we03_mint_played_town")
    public static void we03_mint_played_town(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_424_000, StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH, StationTask.RANCH,
            StationTask.SMELT, StationTask.SMITH, StationTask.FARM, StationTask.WOOD, StationTask.COOK);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                int want = EconomyEra.goldWanted(id);
                int need = MineDemand.wants(level, id).get(MineDemand.Ore.GOLD).need();
                Kit.log("we03 barter: gold wanted " + want + ", the mine's want of gold " + need);
                ok.that(want > 0 && need >= want, "a barter town with the folk for coin sends its mine for gold: " + want + ", " + need);
                stock(t, Items.BREAD, 192);
                stock(t, Items.OAK_LOG, 96);
                stock(t, Items.GOLD_INGOT, 4);
                BlockPos at = t.heart().north(5).west(4);
                level.setBlock(at, McAssistantMod.COIN_PRESS.get().defaultBlockState(), 3);
                CoinPress.registerForTests(id, at);
                CoinCensus.morning(level, t.v(), day);
                long before = CoinCensus.count(id);
                EconomyEra.morning(level, t.v(), day);
                long first = CoinPress.struckInAll(id);
                ok.that(EconomyEra.market(id) && first == 4L * Market.COINS_PER_GOLD, "the first coin struck: " + EconomyEra.label(id) + ", " + first);
                // A market town short of coin, gold in its stores again: the mint strikes it at the press.
                ok.that(EconomyEra.goldWanted(id) > 0, "a treasury under its mint's mark wants gold: " + EconomyEra.goldWanted(id) + " (treasury " + Ledger.coins(id) + ")");
                stock(t, Items.GOLD_INGOT, 3);
                int treasury = Ledger.coins(id);
                int minted = Market.mint(level, t.v());
                long all = CoinPress.struckInAll(id);
                Kit.log("we03 the mint: struck " + minted + " (in all " + all + "); treasury " + treasury + " -> " + Ledger.coins(id)
                    + "; gold left " + EconomyEra.gold(level, id) + "; census " + CoinCensus.line(id));
                ok.that(minted == 3 * Market.COINS_PER_GOLD && all == first + minted, "three bars struck at the press, tallied: " + minted + ", " + all);
                ok.that(Ledger.coins(id) == treasury + minted && EconomyEra.gold(level, id) == 0, "into the treasury, out of the stores' gold");
                ok.that(CoinCensus.count(id) - before == (first + minted) * 100L, "the coin is what was struck: " + (CoinCensus.count(id) - before));
                CoinCensus.morning(level, t.v(), day + 1);
                ok.that(CoinCensus.lastDrift(id) == 0, "every coin accounted for: drift " + CoinCensus.lastDrift(id) + "; " + CoinCensus.line(id));
                ok.that(purses(t) > 0, "the folk had their share of the first coin");
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we05: the pedlar paid in kind where there is no coin

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we05_pedlar_in_kind")
    public static void we05_pedlar_in_kind(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_428_000, StationTask.FARM, StationTask.FARM, StationTask.WOOD, StationTask.MINE);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                Kit.era(id, Stage.COMMONS, null);
                VillageFolkEntity farmer = t.folk().get(0);
                farmer.removeMatching(s -> s.is(Items.WATER_BUCKET) || s.is(Items.BUCKET), 64);
                long before = CoinCensus.count(id);
                ok.that(!com.jrpetty.mcassistant.entity.Trades.buckets(farmer), "empty stores: nothing to pay the pedlar with");
                stock(t, Items.OAK_LOG, 64);
                int treasury = Ledger.coins(id);
                double worth0 = goodsWorth(level, id);
                boolean got = com.jrpetty.mcassistant.entity.Trades.buckets(farmer);
                int buckets = farmer.countCarried(s -> s.is(Items.WATER_BUCKET));
                double worth1 = goodsWorth(level, id);
                boolean told = false;
                for (com.jrpetty.mcassistant.village.Chronicle.Entry e : com.jrpetty.mcassistant.village.Chronicle.of(id))
                    if (e.text().contains("two buckets") && e.text().contains("out of the stores")) told = true;
                Kit.log("we05 the commons' farmer: buckets " + buckets + "; the stores' hides, wool, timber and stone worth "
                    + String.format(java.util.Locale.ROOT, "%.2f -> %.2f", worth0, worth1) + "; treasury " + treasury + " -> " + Ledger.coins(id));
                ok.that(got && buckets >= 2, "a commons farmer has its two buckets of the pedlar: " + buckets);
                ok.that(worth1 < worth0 && told, "paid for out of the stores' goods, and the chronicle says so: " + worth0 + " -> " + worth1);
                ok.that(EconomyEra.timber(level, t.v())[0] >= EconomyEra.TIMBER_BASE + t.folk().size(), "the woodpile kept");
                ok.that(Ledger.coins(id) == treasury && CoinCensus.count(id) == before, "and not a coin in it");
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we04: the borders stay open while the town wants hands

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we04_borders_short_of_hands")
    public static void we04_borders_short_of_hands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_426_000, TEN);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            Identity.liveForTests();
            Identity.seedForTests(level, t.v());
            Ethos.setForTests(id, Ethos.Axis.DOORS, -80);                         // as closed-minded a town as there is
            LawBook.setForTests(id, LawBook.Law.BORDERS, 0);
            ok.that(LawBook.shortOfHands(id), "a town of ten is short of hands");
            long day = level.getDayTime() / 24000L;
            for (int k = 0; k < 14; k++) LawBook.reviewForTests(level, t.v(), day + k);
            Kit.log("we04 after a fortnight of reviews: " + LawBook.notice(id, 12));
            ok.that(!LawBook.bordersClosed(id), "fourteen reviews, and the borders still open");
            // A town founded shut opens them at its next review while it is short of hands.
            LawBook.setForTests(id, LawBook.Law.BORDERS, 1);
            LawBook.reviewForTests(level, t.v(), day + 15);
            ok.that(!LawBook.bordersClosed(id), "a town shut and short of hands opens its borders at the next review");
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }
}
