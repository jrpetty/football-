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
import com.jrpetty.mcassistant.entity.PriceIndex;
import com.jrpetty.mcassistant.entity.TownMint;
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

    /** [econ7-mint] Ten at the trades a town needs for coin, a smith to make the press and a smelter to work it. */
    private static final StationTask[] MINTERS = { StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH, StationTask.RANCH,
        StationTask.SMELT, StationTask.SMITH, StationTask.FARM, StationTask.WOOD, StationTask.COOK };

    /** A press set down by the heart (a player's), the town's books told it is its press. */
    private static BlockPos press(ServerLevel level, Town t) {
        BlockPos at = t.heart().north(5).west(4);
        level.setBlock(at, McAssistantMod.COIN_PRESS.get().defaultBlockState(), 3);
        CoinPress.registerForTests(t.village(), at);
        return at;
    }

    private static int held(ServerLevel level, Town t, Item it) {
        return Market.stock(level, t.village(), s -> s.is(it));
    }

    private static boolean chronicled(UUID village, String words) {
        for (com.jrpetty.mcassistant.village.Chronicle.Entry e : com.jrpetty.mcassistant.village.Chronicle.of(village)) {
            if (e.text().toLowerCase(java.util.Locale.ROOT).contains(words)) return true;
        }
        return false;
    }

    /** The coin the town's first ticks (a plain test town before the test set its era) may have come by, taken back: staging. */
    private static void noCoin(Town t) {
        Ledger.takeCoins(t.village(), Ledger.coins(t.village()));
        for (VillageFolkEntity f : t.folk()) if (f.purse() > 0) f.spend(f.purse());
    }

    private static int coinsOn(net.minecraft.world.entity.player.Player p) {
        return p.getInventory().countItem(McAssistantMod.VILLAGE_COIN.get());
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
                long[] bills = Payroll.billsForTests(id, false), again = Payroll.billsForTests(id, true);       // [chores101]
                ok.that(bills[1] > 0 && bills[0] == again[0] && bills[1] == again[1], "its wage bills known after the world is closed and opened: "
                    + bills[0] + " and " + bills[1] + ", then " + again[0] + " and " + again[1]);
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
        Town t = town(helper, 1_424_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                int want = EconomyEra.goldWanted(id);
                MineDemand.forgetForTests(id);                              // (reckoned once a minute: a miner may have asked before the age was set)
                int need = MineDemand.wants(level, id).get(MineDemand.Ore.GOLD).need();
                Kit.log("we03 barter: gold wanted " + want + " (the reserve's mark " + TownMint.target(id) + "), the mine's want of gold " + need);
                ok.that(want > 0 && need >= want, "a barter town sends its mine for its reserve's gold: " + want + ", " + need);
                stock(t, Items.BREAD, 192);
                stock(t, Items.OAK_LOG, 96);
                stock(t, Items.GOLD_INGOT, 6);
                press(level, t);
                CoinCensus.morning(level, t.v(), day);
                long before = CoinCensus.count(id);
                TownMint.morningForTests(level, t.v(), day);
                TownMint.strikeForTests(level, t.v(), day);
                long first = CoinPress.struckInAll(id);
                ok.that(EconomyEra.market(id) && first > 0 && first % Market.COINS_PER_GOLD == 0, "Coin Day, the reserve struck at fifty a bar: "
                    + EconomyEra.label(id) + ", " + first);
                // A market town short of coin, gold in its stores again: the minter strikes it into the treasury.
                ok.that(EconomyEra.goldWanted(id) > 0, "a town under its mint's mark wants gold: " + EconomyEra.goldWanted(id) + " (coin about " + TownMint.circulating(id) + ")");
                int gold0 = EconomyEra.gold(level, id);
                int treasury = Ledger.coins(id);
                int minted = TownMint.strikeForTests(level, t.v(), day + 1);
                long all = CoinPress.struckInAll(id);
                int bars = gold0 - EconomyEra.gold(level, id);
                Kit.log("we03 the mint: struck " + minted + " of " + bars + " bars (in all " + all + "); treasury " + treasury + " -> " + Ledger.coins(id)
                    + "; census " + CoinCensus.line(id));
                ok.that(minted > 0 && minted == bars * Market.COINS_PER_GOLD && all == first + minted, "bars struck at the press, tallied: " + minted + ", " + all);
                ok.that(Ledger.coins(id) == treasury + minted, "into the treasury, exactly fifty a bar: " + treasury + " -> " + Ledger.coins(id));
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
        // [fix80] In the commons from its first tick: put there only at the tenth, it was a town with coin till then, and its
        // farmers had bought their buckets already.
        Kit.era(id, Stage.COMMONS, null);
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

    // ============================================================ we06: the government's press, the sealed reserve, Coin Day

    /**
     * [econ7-mint] A barter town of ten: the council has a coin press put to it with its cost, funds it the morning after,
     * and its smith makes it of the stores (five cobblestone, three planks and a furnace gone, the iron untouched); a minter
     * is appointed. With no gold nothing is struck. Gold a
     * bar short of the reserve's mark is struck into the sealed reserve: still barter, no treasury coin, no purse, no wage,
     * nobody takes coin, the census counting the reserve and nothing else, no drift. The last bar fills it and Coin Day comes
     * the same moment: purses and treasury together are the reserve, and the next count finds no drift.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we06_mint_reserve_launch")
    public static void we06_mint_reserve_launch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_428_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                stock(t, Items.BREAD, 192);
                stock(t, Items.OAK_LOG, 64);
                stock(t, Items.IRON_INGOT, 40);
                stock(t, Items.COBBLESTONE, 40);
                stock(t, Items.OAK_PLANKS, 8);
                stock(t, Items.FURNACE, 1);
                stock(t, Items.CRAFTING_TABLE, 1);
                CoinCensus.morning(level, t.v(), day);
                int iron0 = held(level, t, Items.IRON_INGOT), cobble0 = held(level, t, Items.COBBLESTONE), planks0 = held(level, t, Items.OAK_PLANKS);
                TownMint.morningForTests(level, t.v(), day);
                String prop = TownMint.proposal(id);
                ok.that(prop != null && prop.contains("cobblestone") && prop.contains("planks") && !prop.contains("iron") && !CoinPress.stands(level, id),
                    "the council has a press put to it, with its cost: " + prop);
                // [econ8] Its makings put by out of the stores the morning it is proposed, so nothing else takes them first.
                ok.that(held(level, t, Items.COBBLESTONE) == cobble0 - 5 && held(level, t, Items.OAK_PLANKS) == planks0 - 3 && held(level, t, Items.FURNACE) == 0
                    && held(level, t, Items.IRON_INGOT) == iron0 && TownMint.heldAllForTests(id), "the press's makings put by the morning it is proposed: "
                    + TownMint.heldForTests(id) + "; cobblestone " + cobble0 + " -> " + held(level, t, Items.COBBLESTONE));
                TownMint.morningForTests(level, t.v(), day + 1);
                int iron1 = held(level, t, Items.IRON_INGOT), cobble1 = held(level, t, Items.COBBLESTONE), planks1 = held(level, t, Items.OAK_PLANKS);
                Kit.log("we06 funded: press " + CoinPress.stands(level, id) + " at " + CoinPress.at(id) + "; cobblestone " + cobble0 + " -> " + cobble1
                    + "; planks " + planks0 + " -> " + planks1 + "; iron " + iron0 + " -> " + iron1 + "; minter " + TownMint.minterName(id) + "; mark " + TownMint.target(id));
                ok.that(CoinPress.stands(level, id) && cobble0 - cobble1 == 5 && planks0 - planks1 == 3 && held(level, t, Items.FURNACE) == 0 && iron1 == iron0,
                    "funded the morning after, made of the stores' stone and timber, the iron untouched: cobblestone " + (cobble0 - cobble1) + ", planks "
                    + (planks0 - planks1) + ", iron " + (iron0 - iron1));
                ok.that(TownMint.minterId(id) != null, "a minter appointed to the press: " + TownMint.minterName(id));
                ok.that(chronicled(id, "has a mint"), "the chronicle has the press");
                ok.that(TownMint.strikeForTests(level, t.v(), day + 1) == 0 && TownMint.reserve(id) == 0 && EconomyEra.barter(id), "no gold, no coin");
                int mark = TownMint.target(id);
                int bars = (mark + Market.COINS_PER_GOLD - 1) / Market.COINS_PER_GOLD;
                if (bars > 1) stock(t, Items.GOLD_INGOT, bars - 1);
                int struck1 = TownMint.strikeForTests(level, t.v(), day + 2);
                Kit.log("we06 a bar short: struck " + struck1 + "; reserve " + TownMint.reserve(id) + " of " + mark + "; treasury " + Ledger.coins(id)
                    + "; purses " + purses(t) + "; census " + CoinCensus.count(id) + "p");
                ok.that(struck1 == (bars - 1) * Market.COINS_PER_GOLD && TownMint.reserve(id) == struck1, "struck into the sealed reserve: " + struck1);
                ok.that(EconomyEra.barter(id) && Ledger.coins(id) == 0 && purses(t) == 0, "still barter: no treasury coin, no purse");
                ok.that(Market.payWages(level, t.v()) == 0 && EconomyEra.refusesCoin(id) != null, "no wages, and nobody takes coin");
                ok.that(CoinCensus.count(id) == TownMint.reserve(id) * 100L, "the census counts the reserve as struck and held: " + CoinCensus.count(id));
                CoinCensus.morning(level, t.v(), day + 2);
                ok.that(CoinCensus.lastDrift(id) == 0, "no drift while sealed: " + CoinCensus.line(id));
                stock(t, Items.GOLD_INGOT, 1);
                int struck2 = TownMint.strikeForTests(level, t.v(), day + 3);
                long all = struck1 + struck2;
                Kit.log("we06 Coin Day: struck " + struck2 + "; " + EconomyEra.label(id) + "; reserve " + TownMint.reserve(id) + "; treasury " + Ledger.coins(id)
                    + " + purses " + purses(t) + " = " + (Ledger.coins(id) + purses(t)) + " of " + all);
                ok.that(EconomyEra.market(id) && TownMint.reserve(id) == 0, "Coin Day the moment the mark was met: " + EconomyEra.label(id));
                ok.that(struck1 < mark && all >= mark && struck2 == Market.COINS_PER_GOLD, "launched exactly when the reserve met its mark: " + struck1 + " < " + mark + " <= " + all);
                ok.that(Ledger.coins(id) + purses(t) == all, "purses and treasury are the reserve: " + (Ledger.coins(id) + purses(t)) + " of " + all);
                ok.that(purses(t) > 0 && purses(t) <= all / 2, "the folk a share, the treasury the rest: " + purses(t));
                CoinCensus.morning(level, t.v(), day + 3);
                ok.that(CoinCensus.lastDrift(id) == 0, "no drift on Coin Day: " + CoinCensus.line(id));
                ok.that(chronicled(id, "coin day") && EconomyEra.banner(id).contains("became a market town on day"), "told: " + EconomyEra.banner(id));
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we12: the press's makings put by, the mint's gold kept

    /**
     * [econ8] The council's press proposed with two cobblestone in the stores: the two put by at once, the rest as it comes in, and
     * the press made the morning they are all in; meanwhile the town's gold is the mint's (a craft's draw of it refused) until
     * the reserve meets its mark, and the minter's own draw is not.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we12_press_makings_held")
    public static void we12_press_makings_held(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_442_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                stock(t, Items.BREAD, 192);
                stock(t, Items.COBBLESTONE, 2);
                stock(t, Items.FURNACE, 1);
                stock(t, Items.SPRUCE_PLANKS, 8);
                stock(t, Items.CRAFTING_TABLE, 1);
                stock(t, Items.GOLD_INGOT, 1);
                ok.that(!TownMint.keepsGold(id), "no press proposed: the gold is the town's");
                TownMint.morningForTests(level, t.v(), day);
                ok.that(held(level, t, Items.COBBLESTONE) == 0 && !TownMint.heldAllForTests(id), "the two cobblestone put by for the press, three waited on: "
                    + held(level, t, Items.COBBLESTONE) + "; put by " + TownMint.heldForTests(id));
                ok.that(TownMint.keepsGold(id) && !com.jrpetty.mcassistant.entity.TownWork.takeFromTown(level, id, s -> s.is(Items.GOLD_INGOT), 1)
                    && held(level, t, Items.GOLD_INGOT) == 1, "the press proposed: a craft's draw of the gold refused");
                TownMint.morningForTests(level, t.v(), day + 1);
                ok.that(!CoinPress.stands(level, id), "no press with two cobblestone of five");
                stock(t, Items.COBBLESTONE, 3);
                TownMint.morningForTests(level, t.v(), day + 2);
                Kit.log("we12 press " + CoinPress.stands(level, id) + "; cobblestone in the stores " + held(level, t, Items.COBBLESTONE) + "; planks "
                    + held(level, t, Items.SPRUCE_PLANKS) + "; gold " + held(level, t, Items.GOLD_INGOT));
                ok.that(CoinPress.stands(level, id) && held(level, t, Items.COBBLESTONE) == 0 && held(level, t, Items.SPRUCE_PLANKS) == 5
                    && held(level, t, Items.FURNACE) == 0 && !TownMint.heldAllForTests(id), "made the morning the cobblestone was all in, of what was put by: cobblestone "
                    + held(level, t, Items.COBBLESTONE) + ", planks " + held(level, t, Items.SPRUCE_PLANKS));
                int struck = TownMint.strikeForTests(level, t.v(), day + 3);
                ok.that(struck == Market.COINS_PER_GOLD, "the minter's draw of the gold is not refused: " + struck);
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we11: the press's furnace and planks made of what the stores hold

    /**
     * [econ7-mint] A barter town whose stores hold iron, cobblestone, logs and coal but no planks and no furnace: [press] the
     * council puts by eight cobblestone for the furnace and a log for the planks, and the smith makes the press of them, the
     * log's spare plank back in the stores and the iron untouched; and the press goes on the ground, not on a wall.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we11_press_fired")
    public static void we11_press_fired(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_438_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                stock(t, Items.BREAD, 192);
                stock(t, Items.IRON_INGOT, 40);
                stock(t, Items.COBBLESTONE, 192);
                stock(t, Items.OAK_LOG, 16);
                stock(t, Items.COAL, 32);
                stock(t, Items.CRAFTING_TABLE, 1);
                // [econ7] A wall three high built where the press would have gone, and along from it: the press goes on the ground.
                BlockPos first = CoinPress.spotForTests(level, t.v());
                ok.that(first != null, "somewhere to put a press: " + first);
                if (first != null) {
                    for (int k = -4; k <= 4; k++) for (int dy = 0; dy < 3; dy++) level.setBlock(first.offset(k, dy, 0), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                }
                TownMint.morningForTests(level, t.v(), day);
                TownMint.morningForTests(level, t.v(), day + 1);
                BlockPos at = CoinPress.at(id);
                Kit.log("we11 first spot " + first + "; the press at " + at + " (heart " + t.heart() + ")");
                ok.that(at != null && first != null && at.getY() <= first.getY() + 1 && !level.getBlockState(at.below()).is(Blocks.STONE_BRICKS),
                    "the press on the ground, not on the wall: " + at);
                Kit.log("we11 press " + CoinPress.stands(level, id) + "; cobble " + held(level, t, Items.COBBLESTONE) + "; logs " + held(level, t, Items.OAK_LOG)
                    + "; planks " + held(level, t, Items.OAK_PLANKS) + "; furnaces " + held(level, t, Items.FURNACE) + "; iron " + held(level, t, Items.IRON_INGOT)
                    + "; coal " + held(level, t, Items.COAL));
                ok.that(CoinPress.stands(level, id), "the press made of the stores' cobblestone and a log");
                ok.that(held(level, t, Items.COBBLESTONE) == 192 - 13 && held(level, t, Items.OAK_LOG) == 15 && held(level, t, Items.OAK_PLANKS) == 1
                    && held(level, t, Items.FURNACE) == 0 && held(level, t, Items.IRON_INGOT) == 40,
                    "five cobblestone and eight for its furnace, a log sawn and its spare plank kept, the iron untouched: cobble "
                    + held(level, t, Items.COBBLESTONE) + ", logs " + held(level, t, Items.OAK_LOG) + ", planks " + held(level, t, Items.OAK_PLANKS));
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we13: a stone-and-timber press, no iron at all

    /**
     * [press] A barter town whose stores hold only cobblestone, planks of three woods and a furnace (no iron, no logs, no ore):
     * the council has the press put to it, puts its makings by, and the morning after the smith makes it and sets it out by
     * the hall and a minter is appointed to it. Five cobblestone, three planks and the furnace are gone from the stores and
     * nothing else; no iron anywhere.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we13_press_stone_and_timber")
    public static void we13_press_stone_and_timber(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_444_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                stock(t, Items.BREAD, 64);
                stock(t, Items.COBBLESTONE, 16);
                stock(t, Items.BIRCH_PLANKS, 1);
                stock(t, Items.SPRUCE_PLANKS, 1);
                stock(t, Items.OAK_PLANKS, 4);
                stock(t, Items.FURNACE, 1);
                java.util.function.IntSupplier planks = () -> Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.PLANKS));
                ok.that(held(level, t, Items.IRON_INGOT) == 0 && held(level, t, Items.RAW_IRON) == 0, "no iron in the stores at all");
                TownMint.morningForTests(level, t.v(), day);
                String prop = TownMint.proposal(id);
                ok.that(prop != null && prop.contains("cobblestone") && !prop.contains("iron"), "the council has the press put to it: " + prop);
                ok.that(TownMint.heldAllForTests(id) && held(level, t, Items.COBBLESTONE) == 11 && planks.getAsInt() == 3 && held(level, t, Items.FURNACE) == 0,
                    "its makings put by: " + TownMint.heldForTests(id));
                TownMint.morningForTests(level, t.v(), day + 1);
                BlockPos at = CoinPress.at(id);
                Kit.log("we13 press " + CoinPress.stands(level, id) + " at " + at + "; minter " + TownMint.minterName(id) + "; cobblestone "
                    + held(level, t, Items.COBBLESTONE) + "; planks " + planks.getAsInt() + "; furnaces " + held(level, t, Items.FURNACE));
                ok.that(CoinPress.stands(level, id) && at != null && level.getBlockState(at).is(McAssistantMod.COIN_PRESS.get()),
                    "the press made and set out by the hall: " + at);
                ok.that(TownMint.minterId(id) != null, "a minter appointed to it: " + TownMint.minterName(id));
                ok.that(held(level, t, Items.COBBLESTONE) == 11 && planks.getAsInt() == 3 && held(level, t, Items.FURNACE) == 0 && !TownMint.heldAllForTests(id),
                    "five cobblestone, three planks and the furnace gone, and nothing more: cobblestone " + held(level, t, Items.COBBLESTONE) + ", planks " + planks.getAsInt());
                ok.that(held(level, t, Items.IRON_INGOT) == 0 && chronicled(id, "has a mint"), "no iron, and the chronicle has the press");
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we14: the makings given back just as they were taken

    /**
     * [press] An older save's town with the old makings put by (five iron, three smooth stone, a furnace, under mint.held) and
     * the old cost on its proposal: they go back into the stores as they were, the proposal is told over in stone and
     * timber, and the new makings are put by (cobbled deepslate, two spruce planks and a birch one, a furnace). A player's
     * press set down then, the council's makings go back exactly: the deepslate as deepslate, the spruce as spruce, the
     * birch as birch, no oak, and the stores are as they were before any of it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we14_press_makings_back")
    public static void we14_press_makings_back(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_446_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                stock(t, Items.BREAD, 64);
                stock(t, Items.COBBLED_DEEPSLATE, 5);
                stock(t, Items.SPRUCE_PLANKS, 2);
                stock(t, Items.BIRCH_PLANKS, 1);
                stock(t, Items.FURNACE, 1);
                // The old save: its makings already out of the stores and in the books, its proposal at the old cost, sitting tomorrow.
                Ledger.note(id, "mint.held", "5|3|0|1");
                Ledger.note(id, "mint.proposed", day + "|five iron, a furnace and three smooth stone out of the stores, and the smith's keep for the making (4 meals)");
                TownMint.morningForTests(level, t.v(), day);
                String prop = TownMint.proposal(id);
                Kit.log("we14 old save: iron " + held(level, t, Items.IRON_INGOT) + ", smooth stone " + held(level, t, Items.SMOOTH_STONE) + ", furnaces "
                    + held(level, t, Items.FURNACE) + "; put by now " + TownMint.heldForTests(id) + "; " + prop);
                ok.that(held(level, t, Items.IRON_INGOT) == 5 && held(level, t, Items.SMOOTH_STONE) == 3 && Ledger.note(id, "mint.held") == null,
                    "the old makings back in the stores as they were: iron " + held(level, t, Items.IRON_INGOT) + ", smooth stone " + held(level, t, Items.SMOOTH_STONE));
                ok.that(prop != null && prop.contains("cobblestone") && !prop.contains("iron"), "the proposal told over in stone and timber: " + prop);
                ok.that(TownMint.heldAllForTests(id) && held(level, t, Items.COBBLED_DEEPSLATE) == 0 && held(level, t, Items.SPRUCE_PLANKS) == 0
                    && held(level, t, Items.BIRCH_PLANKS) == 0 && held(level, t, Items.FURNACE) == 1, "the new makings put by: " + TownMint.heldForTests(id));
                ok.that(!CoinPress.stands(level, id), "no press yet: the council sits tomorrow");
                press(level, t);
                TownMint.morningForTests(level, t.v(), day + 1);
                Kit.log("we14 given back: deepslate " + held(level, t, Items.COBBLED_DEEPSLATE) + ", spruce " + held(level, t, Items.SPRUCE_PLANKS) + ", birch "
                    + held(level, t, Items.BIRCH_PLANKS) + ", oak " + held(level, t, Items.OAK_PLANKS) + ", cobble " + held(level, t, Items.COBBLESTONE)
                    + ", furnaces " + held(level, t, Items.FURNACE) + ", iron " + held(level, t, Items.IRON_INGOT) + ", smooth stone " + held(level, t, Items.SMOOTH_STONE));
                ok.that(held(level, t, Items.COBBLED_DEEPSLATE) == 5 && held(level, t, Items.SPRUCE_PLANKS) == 2 && held(level, t, Items.BIRCH_PLANKS) == 1
                    && held(level, t, Items.OAK_PLANKS) == 0 && held(level, t, Items.COBBLESTONE) == 0 && held(level, t, Items.FURNACE) == 2
                    && held(level, t, Items.IRON_INGOT) == 5 && held(level, t, Items.SMOOTH_STONE) == 3 && !TownMint.heldAllForTests(id),
                    "a player's press set down: the council's makings back just as they were taken, nothing lost and nothing made");
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we07: no gold, no Coin Day

    /** [econ7-mint] A barter town with a press and a minter but no gold stays in barter, morning after morning, sending its mine for gold. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we07_no_gold_no_launch")
    public static void we07_no_gold_no_launch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_430_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                stock(t, Items.BREAD, 192);
                press(level, t);
                for (int d = 0; d < 5; d++) {
                    TownMint.morningForTests(level, t.v(), day + d);
                    TownMint.strikeForTests(level, t.v(), day + d);
                }
                MineDemand.forgetForTests(id);                              // (reckoned once a minute: a miner may have asked before the age was set)
                int need = MineDemand.wants(level, id).get(MineDemand.Ore.GOLD).need();
                Kit.log("we07 five mornings, no gold: " + EconomyEra.label(id) + "; reserve " + TownMint.reserve(id) + "; minter " + TownMint.minterName(id)
                    + "; gold wanted " + EconomyEra.goldWanted(id) + ", the mine's want " + need);
                ok.that(EconomyEra.barter(id) && TownMint.reserve(id) == 0 && Ledger.coins(id) == 0, "still barter, nothing struck: " + EconomyEra.label(id));
                ok.that(TownMint.minterId(id) != null, "a minter at an idle press");
                ok.that(EconomyEra.goldWanted(id) > 0 && need >= EconomyEra.goldWanted(id), "the mine sent for gold: " + EconomyEra.goldWanted(id) + ", " + need);
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we08: a player's gold at the press

    /**
     * [econ7-mint] Before Coin Day a player's bar struck for it is forty-nine coins to it and one to the reserve; bars given
     * to the reserve count toward its mark whole, and the gift that fills it brings Coin Day. After it a player's bar is
     * forty-nine coins again, the treasury keeping one. Every coin booked: no drift.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we08_player_gold")
    public static void we08_player_gold(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_432_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.BARTER, null);
                noCoin(t);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
                stock(t, Items.BREAD, 192);
                press(level, t);
                TownMint.morningForTests(level, t.v(), day);
                CoinCensus.morning(level, t.v(), day);
                net.minecraft.server.level.ServerPlayer you = (net.minecraft.server.level.ServerPlayer) helper.makeMockServerPlayerInLevel();
                you.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 1));
                String said = TownMint.playerGold(level, t.v(), you, false);
                Kit.log("we08 a bar struck before Coin Day: \"" + said + "\"; coins " + coinsOn(you) + "; reserve " + TownMint.reserve(id));
                ok.that(coinsOn(you) == 49 && TownMint.reserve(id) == 1 && EconomyEra.barter(id), "forty-nine to the player, one to the reserve: " + coinsOn(you));
                int mark = TownMint.target(id);
                int give = (int) ((mark - TownMint.reserve(id) + Market.COINS_PER_GOLD - 1) / Market.COINS_PER_GOLD);
                you.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, give));
                long before = TownMint.reserve(id) + (long) give * Market.COINS_PER_GOLD;
                said = TownMint.playerGold(level, t.v(), you, true);
                Kit.log("we08 " + give + " bars given to the reserve (mark " + mark + "): \"" + said + "\"; " + EconomyEra.label(id) + "; treasury "
                    + Ledger.coins(id) + " + purses " + purses(t));
                ok.that(EconomyEra.market(id) && Ledger.coins(id) + purses(t) == before, "the gift counted toward the mark, and filled it: Coin Day, "
                    + (Ledger.coins(id) + purses(t)) + " of " + before);
                CoinCensus.morning(level, t.v(), day + 1);
                ok.that(CoinCensus.lastDrift(id) == 0, "no drift: " + CoinCensus.line(id));
                int treasury = Ledger.coins(id), coins0 = coinsOn(you);
                you.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 2));
                said = TownMint.playerGold(level, t.v(), you, false);
                Kit.log("we08 two bars struck after Coin Day: \"" + said + "\"; coins " + coins0 + " -> " + coinsOn(you) + "; treasury " + treasury + " -> " + Ledger.coins(id));
                ok.that(coinsOn(you) - coins0 == 98 && Ledger.coins(id) - treasury == 2, "forty-nine a bar to the player, one to the treasury");
                CoinCensus.morning(level, t.v(), day + 2);
                ok.that(CoinCensus.lastDrift(id) == 0, "no drift: " + CoinCensus.line(id));
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we09: no press, minter or striking before its time

    /**
     * [econ7-mint] In the commons a press standing and gold in the stores strike nothing, and the council has no press put
     * to it; in barter the minter strikes into the reserve, never the treasury, and the old door (Mint.strike) strikes
     * nothing; after Coin Day the minter strikes into the treasury, exactly fifty a bar, and the lever stopped strikes none.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we09_mint_era_gating")
    public static void we09_mint_era_gating(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_434_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.COMMONS, null);
                noCoin(t);
                stock(t, Items.BREAD, 192);
                stock(t, Items.GOLD_INGOT, 12);
                press(level, t);
                TownMint.morningForTests(level, t.v(), day);
                int c = TownMint.strikeForTests(level, t.v(), day);
                int m = com.jrpetty.mcassistant.entity.Mint.strike(level, id, Items.GOLD_INGOT, 1);
                ok.that(c == 0 && m == 0 && TownMint.reserve(id) == 0 && Ledger.coins(id) == 0 && TownMint.proposal(id) == null && TownMint.minterId(id) == null,
                    "the commons: no proposal, no minter, nothing struck: " + c + ", " + m);
                Kit.era(id, Stage.BARTER, null);
                Ledger.note(id, "era.on.BARTER", Long.toString(day - 1));       // too early in barter for Coin Day
                TownMint.morningForTests(level, t.v(), day);
                int b = TownMint.strikeForTests(level, t.v(), day);
                int m2 = com.jrpetty.mcassistant.entity.Mint.strike(level, id, Items.GOLD_INGOT, 1);
                ok.that(b > 0 && TownMint.reserve(id) == b && Ledger.coins(id) == 0 && m2 == 0 && EconomyEra.barter(id),
                    "barter: into the sealed reserve, never the treasury: " + b + ", the old door " + m2);
                Kit.era(id, Stage.COIN, Route.MARKET);
                TownMint.reserveForTests(id, 0);
                CoinCensus.morning(level, t.v(), day + 1);
                int gold0 = EconomyEra.gold(level, id), treasury = Ledger.coins(id);
                int struck = TownMint.strikeForTests(level, t.v(), day + 1);
                int bars = gold0 - EconomyEra.gold(level, id);
                Kit.log("we09 coin: struck " + struck + " of " + bars + " bars; treasury " + treasury + " -> " + Ledger.coins(id));
                ok.that(struck > 0 && struck == bars * Market.COINS_PER_GOLD && Ledger.coins(id) - treasury == struck, "after Coin Day into the treasury, exactly fifty a bar");
                CoinCensus.morning(level, t.v(), day + 2);
                ok.that(CoinCensus.lastDrift(id) == 0, "no drift: " + CoinCensus.line(id));
                TownMint.setLevel(level, t.v(), 0, "the test");
                ok.that(TownMint.strikeForTests(level, t.v(), day + 2) == 0, "the lever stopped: nothing struck");
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ we10: coin past need, dearer prices

    /** [econ7-mint] A market town with three times the coin a head it needs: each morning prices climb a little; under it they ease back. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "we10_mint_prices")
    public static void we10_mint_prices(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1_436_000, MINTERS);
        UUID id = t.village();
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Kit.era(id, Stage.COIN, Route.MARKET);
                stock(t, Items.BREAD, 64);
                press(level, t);
                double bread0 = PriceIndex.each(level, id, new ItemStack(Items.BREAD));
                Ledger.addCoins(id, 36 * t.folk().size());                     // staging: three times the dozen a head
                for (int d = 0; d < 5; d++) TownMint.morningForTests(level, t.v(), day + d);
                double f = TownMint.priceFactor(id), bread1 = PriceIndex.each(level, id, new ItemStack(Items.BREAD));
                double gold = PriceIndex.each(level, id, new ItemStack(Items.GOLD_INGOT));
                Kit.log("we10 coin " + TownMint.circulating(id) + " for " + t.folk().size() + " folk: price factor " + f + "; bread " + bread0 + " -> " + bread1
                    + "; gold " + gold + "; " + TownMint.estimate(level, id, 4));
                ok.that(f > 1.0 && bread1 > bread0 * 1.01, "coin past need: prices up: " + f + ", bread " + bread0 + " -> " + bread1);
                ok.that(TownMint.estimate(level, id, 4).contains("prices up"), "the lever's flooding step warns of it: " + TownMint.estimate(level, id, 4));
                Ledger.takeCoins(id, Ledger.coins(id));
                for (int d = 5; d < 10; d++) TownMint.morningForTests(level, t.v(), day + d);
                ok.that(TownMint.priceFactor(id) < f, "under need: easing back: " + TownMint.priceFactor(id));
            } finally {
                EconomyEra.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }
}
