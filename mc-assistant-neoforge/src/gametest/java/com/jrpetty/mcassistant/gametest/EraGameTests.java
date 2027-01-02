package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Barter;
import com.jrpetty.mcassistant.entity.Basketball;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.CoinPress;
import com.jrpetty.mcassistant.entity.Collective;
import com.jrpetty.mcassistant.entity.EconomyEra;
import com.jrpetty.mcassistant.entity.EconomyEra.Route;
import com.jrpetty.mcassistant.entity.EconomyEra.Stage;
import com.jrpetty.mcassistant.entity.Economy;
import com.jrpetty.mcassistant.entity.FullPitch;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.MarketPlace;
import com.jrpetty.mcassistant.entity.Persona;
import com.jrpetty.mcassistant.entity.ShopStock;
import com.jrpetty.mcassistant.entity.SportVenues;
import com.jrpetty.mcassistant.entity.Stalls;
import com.jrpetty.mcassistant.entity.TaxBook;
import com.jrpetty.mcassistant.entity.TownMint;
import com.jrpetty.mcassistant.entity.Values;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Wealth;
import com.jrpetty.mcassistant.entity.WeekendLifeTestHooks;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * [eras] The town's economy growing up (EconomyEra): a new town in the commons with no coin, no wages and no taxes;
 * barter once the stores run ahead; coin struck of real gold at the press (every coin in the census), wages on; capital
 * once a bank stands; the collective road taken by a town of that mind, run on rations and work points, and reformed to
 * markets by its council; old saves put straight into coin or capital; every coin system inert or in kind in the commons
 * (the sweep); the board's Economy section; a player's barter at the stall; folk swapping.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class EraGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 71000;
    private static final long DAY = 24000L * 20;

    private record Town(UUID village, Villages.Village v, BlockPos heart, List<Container> stores, List<VillageFolkEntity> folk) {}

    /** Flat grass about the heart, clear air above it. */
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

    /** A town of so many folk at these trades, its stores four empty chests by the heart, the clock in the morning. */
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
        return new Town(id, Villages.get(id), heart, stores, folk);
    }

    private static void stock(Town t, ItemStack... goods) {
        int g = 0;
        for (Container c : t.stores()) {
            for (int i = 0; i < c.getContainerSize() && g < goods.length; i++) {
                if (!c.getItem(i).isEmpty()) continue;
                c.setItem(i, goods[g++].copy());
            }
            c.setChanged();
        }
        if (g < goods.length) throw new IllegalStateException("the test's stores are full: " + (goods.length - g) + " over");
        Villages.forgetStock();
        com.jrpetty.mcassistant.entity.Budget.forget(t.village());
    }

    private static ItemStack[] many(Item it, int n) {
        List<ItemStack> out = new ArrayList<>();
        while (n > 0) {
            int k = Math.min(n, it.getDefaultMaxStackSize());
            out.add(new ItemStack(it, k));
            n -= k;
        }
        return out.toArray(new ItemStack[0]);
    }

    private static ItemStack[] join(ItemStack[]... parts) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack[] p : parts) out.addAll(List.of(p));
        return out.toArray(new ItemStack[0]);
    }

    private static int held(ServerLevel level, Town t, Item it) {
        return Market.stock(level, t.village(), s -> s.is(it));
    }

    private static boolean chronicled(UUID village, String words) {
        for (Chronicle.Entry e : Chronicle.of(village)) if (e.text().toLowerCase(Locale.ROOT).contains(words)) return true;
        return false;
    }

    private static int purses(Town t) {
        int n = 0;
        for (VillageFolkEntity f : t.folk()) n += f.purse();
        return n;
    }

    /** The clock to this day's morning. */
    private static long morning(ServerLevel level, long day) {
        level.setDayTime(day * 24000L + 1000L);
        Villages.forgetStock();
        return day;
    }

    /** A press set down by the heart, and the town's books told it is its press. */
    private static BlockPos press(ServerLevel level, Town t) {
        BlockPos at = t.heart().north(5).west(4);
        level.setBlock(at, McAssistantMod.COIN_PRESS.get().defaultBlockState(), 3);
        CoinPress.registerForTests(t.village(), at);
        return at;
    }

    private static final StationTask[] TEN = { StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH, StationTask.RANCH,
        StationTask.SMELT, StationTask.SMITH, StationTask.FARM, StationTask.WOOD, StationTask.COOK };

    // ============================================================ er01: a new town, the commons

    /**
     * A town nobody has struck coin for (eras at work, as in a world being played; no treasury yet) is in the commons at
     * its first look. Its morning opens no treasury, pays no wages, takes no tax, mints nothing and earns no coin out of
     * nothing: the census counts nothing. Its shop does not sell; a player's coin is refused; its folk are as well off as
     * its stores, not poor for want of a purse; and it is "everybody fed and kept from the stores" for contentment.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er01_new_town_commons")
    public static void er01_new_town_commons(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1400000, StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        EconomyEra.liveForTests(true);
        try {
            stock(t, join(many(Items.BREAD, 192), many(Items.OAK_LOG, 128), many(Items.COBBLESTONE, 128), many(Items.GOLD_INGOT, 4)));
            Stage s = EconomyEra.stage(id);
            ok.that(s == Stage.COMMONS && EconomyEra.how(id).equals("founded"), "a new town is in the commons: " + s + ", " + EconomyEra.how(id));
            long day = morning(level, DAY / 24000L);
            Market.tick(level, t.v());
            ok.that(Ledger.paidOn(id) == day, "its morning ran: " + Ledger.paidOn(id));
            ok.that(!Ledger.hasTreasury(id) && Ledger.coins(id) == 0, "no treasury opened, no founders' coin: " + Ledger.coins(id));
            ok.that(CoinCensus.count(id) == 0 && purses(t) == 0, "no coin anywhere in the town: " + CoinCensus.count(id) + "p, purses " + purses(t));
            ok.that(Market.lastShare(id) < 0, "no payday: " + Market.lastShare(id));
            ok.that(held(level, t, Items.GOLD_INGOT) == 4, "the stores' gold not minted: " + held(level, t, Items.GOLD_INGOT));
            ok.that(TaxBook.rate(id, TaxBook.Lever.HEAD) == 0 && TaxBook.rate(id, TaxBook.Lever.PROFITS) == 0, "no taxes");
            ok.that(!ShopStock.open(id) && !MarketMaker.live(id), "no shop selling, no market");
            ok.that(EconomyEra.refusesCoin(id) != null, "a player's coin is refused: " + EconomyEra.refusesCoin(id));
            Economy.closeTheDay(level, t.v(), day);                               // the stores' worth counted
            Wealth.Tier tier = Wealth.tier(t.folk().get(0));
            ok.that(tier != Wealth.Tier.POOR, "a folk with an empty purse and a full larder behind it is not poor: " + tier
                + " (its share " + EconomyEra.fairShare(id) + ")");
            com.jrpetty.mcassistant.entity.Contentment.resetForTests();          // the town's view as it is now, not as its folk first saw it
            var view = com.jrpetty.mcassistant.entity.Contentment.of(level, id);
            ok.that(view.good().contains("everybody fed and kept from the stores"), "contentment: the stores' shares, not the wages: " + view.good() + " / " + view.bad());
            Kit.log("er01 " + Villages.name(id) + ": " + EconomyEra.label(id) + "; " + EconomyEra.banner(id) + "; census " + CoinCensus.line(id));
        } finally {
            EconomyEra.liveForTests(false);
        }
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er02: commons to barter

    /**
     * The commons comes to barter on the third morning in a row its stores hold five days' food a head and timber to
     * spare, with its folk at three trades and more: the chronicle has it, and the day is kept. Not before: two mornings of
     * surplus, then a lean one, start the count again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er02_commons_to_barter")
    public static void er02_commons_to_barter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1402000, StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH, StationTask.RANCH);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.COMMONS, null);
        long day = DAY / 24000L;
        // Lean first: a little food, no timber.
        stock(t, many(Items.BREAD, 20));
        for (int i = 0; i < 3; i++) EconomyEra.morning(level, t.v(), morning(level, day + i));
        ok.that(EconomyEra.stage(id) == Stage.COMMONS, "a lean town stays in the commons: " + EconomyEra.stage(id));
        // Plenty: fifteen loaves a head and more, timber over the woodpile's want.
        stock(t, join(many(Items.BREAD, 128), many(Items.OAK_LOG, 64)));
        EconomyEra.morning(level, t.v(), morning(level, day + 3));
        EconomyEra.morning(level, t.v(), morning(level, day + 4));
        ok.that(EconomyEra.stage(id) == Stage.COMMONS, "two mornings of surplus are not yet steady: " + EconomyEra.stage(id));
        EconomyEra.morning(level, t.v(), morning(level, day + 5));
        ok.that(EconomyEra.stage(id) == Stage.BARTER, "the third morning in a row: barter: " + EconomyEra.stage(id));
        ok.that(EconomyEra.on(id, Stage.BARTER) == day + 5, "its day kept: " + EconomyEra.on(id, Stage.BARTER));
        ok.that(chronicled(id, "took to barter"), "the chronicle has it");
        ok.that(!EconomyEra.coin(id) && Ledger.coins(id) == 0, "still no coin in barter");
        Kit.log("er02 " + EconomyEra.daysLine(id) + "; " + EconomyEra.banner(id));
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er15: the surplus judged over the mornings

    /**
     * [barter] The timber and stone to spare are judged over the last four mornings, with what the folk carry and what the
     * builders have drawn for their buildings, not one morning's look at the stores. A town with food to spare: on the first
     * morning a woodpile in the stores; on the second the builders have drawn it all for a house (the stores empty, the logs
     * in a builder's pack, earmarked) and a miner carries a stack and more of cobblestone; on the third the stores and the
     * packs are empty (it all went into the house), and the mornings before still carry it: barter that third morning, the
     * board saying where the materials were. A town whose stores were full on one morning out of four only is not in surplus.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er15_surplus_mornings")
    public static void er15_surplus_mornings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1428000, StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH, StationTask.RANCH);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.COMMONS, null);
        long day = DAY / 24000L;
        VillageFolkEntity builder = t.folk().get(1), miner = t.folk().get(2);
        int need = EconomyEra.TIMBER_BASE + EconomyEra.TIMBER_A_HEAD * Math.min(6, Villages.headcount(id));
        // The first morning: food to spare and a woodpile in the stores.
        stock(t, join(many(Items.BREAD, 192), many(Items.OAK_LOG, 96)));
        EconomyEra.morning(level, t.v(), morning(level, day));
        EconomyEra.Spare s1 = EconomyEra.spare(level, t.v());
        ok.that(s1.stores() >= 96 && EconomyEra.stage(id) == Stage.COMMONS, "a woodpile, one morning: " + s1);
        // The second: the builder has drawn the logs for its house; the miner has a stack and more of cobblestone.
        for (Container c : t.stores()) {
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.OAK_LOG)) c.setItem(i, ItemStack.EMPTY);
            c.setChanged();
        }
        builder.drewForBuildForTests();
        for (ItemStack st : many(Items.OAK_LOG, 96)) builder.insertItem(st);
        for (ItemStack st : many(Items.COBBLESTONE, 192)) miner.insertItem(st);
        EconomyEra.morning(level, t.v(), morning(level, day + 1));
        EconomyEra.Spare s2 = EconomyEra.spare(level, t.v());
        String why2 = EconomyEra.commonsLine(level, id);
        ok.that(s2.stores() < need && s2.builders() >= 96 && s2.carried() >= 192 / 4 - 8 && s2.judged() >= need,
            "the stores look empty, the builders' logs and the miner's stone still count: " + s2);
        ok.that(why2 != null && why2.contains("drawn by the builders") && why2.contains("packs"), "the board says where they are: " + why2);
        ok.that(EconomyEra.stage(id) == Stage.COMMONS, "two mornings: not yet: " + EconomyEra.stage(id));
        // The third: all of it went into the house; the mornings before carry the surplus.
        builder.getInventoryItems().replaceAll(st -> st.is(Items.OAK_LOG) ? ItemStack.EMPTY : st);
        miner.getInventoryItems().replaceAll(st -> st.is(Items.COBBLESTONE) ? ItemStack.EMPTY : st);
        morning(level, day + 2);
        EconomyEra.Spare s3 = EconomyEra.spare(level, t.v());
        ok.that(s3.now() < need && s3.judged() >= need && s3.mornings() == 3, "nothing to spare this morning, but over three: " + s3);
        EconomyEra.morning(level, t.v(), day + 2);
        ok.that(EconomyEra.stage(id) == Stage.BARTER, "the third morning in a row, judged over the mornings: barter: " + EconomyEra.stage(id));

        // A town whose stores held the woodpile one morning in four, and nothing in any pack, is not in surplus.
        Kit.era(id, Stage.COMMONS, null);
        stock(t, many(Items.OAK_LOG, 64));
        EconomyEra.morning(level, t.v(), morning(level, day + 3));
        for (Container c : t.stores()) {
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.OAK_LOG)) c.setItem(i, ItemStack.EMPTY);
            c.setChanged();
        }
        for (int i = 4; i <= 6; i++) EconomyEra.morning(level, t.v(), morning(level, day + i));
        EconomyEra.Spare s4 = EconomyEra.spare(level, t.v());
        ok.that(s4.judged() < need && EconomyEra.stage(id) == Stage.COMMONS, "one full morning in four: still the commons: " + s4);
        Kit.log("er15 " + s2 + " / " + s3 + " / " + s4 + "; " + why2);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er03: the first coin, struck of the stores' gold

    /**
     * A barter town of ten at seven trades, three days into barter, with four gold ingots in its stores, makes no coin until
     * its press stands (the council has one put to it); with it, its minter strikes the bars its reserve's mark wants, fifty
     * coins each, and Coin Day lets the reserve out: the treasury and the folk's purses holding exactly what was struck,
     * booked as struck, and the next count finds no drift. The town is a market town from today, its banner says so, and
     * its wages are paid. [econ7-mint]
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "er03_first_coin")
    public static void er03_first_coin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1404000, TEN);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.BARTER, null);
        long day = DAY / 24000L;
        Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
        stock(t, join(many(Items.BREAD, 192), many(Items.OAK_LOG, 96), many(Items.GOLD_INGOT, 4)));
        CoinCensus.morning(level, t.v(), morning(level, day));                 // the count before: nothing
        long before = CoinCensus.count(id);
        int logs0 = Market.stock(level, id, s -> s.is(Items.OAK_LOG));
        EconomyEra.morning(level, t.v(), day);
        ok.that(EconomyEra.stage(id) == Stage.BARTER && Ledger.coins(id) == 0, "no press, no coin: " + EconomyEra.stage(id));
        String prop = TownMint.proposal(id);
        ok.that(prop != null && prop.contains("cobblestone") && prop.contains("planks") && !prop.contains("iron"),
            "the council has a press put to it, of stone and timber: " + prop);
        press(level, t);
        EconomyEra.morning(level, t.v(), day);
        // [press] A press set down by hand: what the council had put by for its own (a log for its planks) back in the stores.
        ok.that(Market.stock(level, id, s -> s.is(Items.OAK_LOG)) == logs0 && TownMint.heldForTests(id).equals("nothing"),
            "the council's makings back in the stores once a press stands: logs " + logs0 + " -> " + Market.stock(level, id, s -> s.is(Items.OAK_LOG))
            + "; put by " + TownMint.heldForTests(id));
        int mark = TownMint.target(id);
        TownMint.strikeForTests(level, t.v(), day);
        long struck = CoinPress.struckInAll(id);
        ok.that(EconomyEra.stage(id) == Stage.COIN && EconomyEra.route(id) == Route.MARKET && EconomyEra.market(id),
            "the press up and the reserve full: coin, on the market road: " + EconomyEra.label(id));
        int bars = (mark + Market.COINS_PER_GOLD - 1) / Market.COINS_PER_GOLD;
        ok.that(struck == (long) bars * Market.COINS_PER_GOLD && held(level, t, Items.GOLD_INGOT) == 4 - bars,
            "the bars the reserve's mark of " + mark + " wanted struck, fifty coins each: " + struck + ", gold left " + held(level, t, Items.GOLD_INGOT));
        long now = CoinCensus.count(id);
        ok.that(now - before == struck * 100L && Ledger.coins(id) + purses(t) == struck,
            "the treasury and the purses hold exactly what was struck: " + Ledger.coins(id) + " + " + purses(t) + " of " + struck);
        boolean everyone = true;
        for (VillageFolkEntity f : t.folk()) if (!f.isBaby() && f.purse() <= 0) everyone = false;
        ok.that(everyone, "every grown folk had a purse for its share of the commons");
        CoinCensus.morning(level, t.v(), day + 1);
        ok.that(CoinCensus.lastDrift(id) == 0, "the next count: every coin accounted for: drift " + CoinCensus.lastDrift(id) + "; " + CoinCensus.line(id));
        Ledger.addCoins(id, 300);                                               // staging: a treasury with a fortnight's wages in it
        ok.that(chronicled(id, "became a market town") && chronicled(id, "coin day"), "the chronicle has the first coin");
        ok.that(EconomyEra.banner(id).contains("became a market town on day " + (day + 1)), "the banner: " + EconomyEra.banner(id));
        int purse0 = purses(t);
        int paid = Market.payWages(level, t.v());
        ok.that(paid > 0 && purses(t) > purse0, "wages are paid now: " + paid);
        ok.that(EconomyEra.refusesCoin(id) == null, "a player's coin is good here now");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er04: capital, once a bank stands

    /** A market town a week into coin comes to capital the morning its bank stands, and not before. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er04_capital")
    public static void er04_capital(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1406000, StationTask.FARM, StationTask.WOOD, StationTask.MINE);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.COIN, Route.MARKET);
        long day = DAY / 24000L;
        Ledger.note(id, "era.on.COIN", Long.toString(day - 8));
        EconomyEra.morning(level, t.v(), morning(level, day));
        ok.that(EconomyEra.stage(id) == Stage.COIN && !EconomyEra.capital(id), "no bank, no capital: " + EconomyEra.stage(id));
        ok.that(EconomyEra.wantsBank(id), "a market town wants its bank among its extras");
        Ledger.built(id, "bank", t.heart().east(10), Direction.NORTH);
        EconomyEra.morning(level, t.v(), morning(level, day + 1));
        ok.that(EconomyEra.stage(id) == Stage.CAPITAL && EconomyEra.capital(id), "the bank up: capital: " + EconomyEra.stage(id));
        ok.that(chronicled(id, "came to capital"), "the chronicle has it");
        Kit.era(id, Stage.BARTER, null);
        ok.that(!EconomyEra.wantsBank(id), "a barter town wants no bank");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er05: the collective road

    /**
     * A barter town ready for coin whose folk value the larder and the hearth, and whose leader puts the stores held in
     * common to the council, takes the collective road at the switch: the press strikes the gold for the treasury alone (no
     * purses), no wages are paid, no tax is levied, the market stays the commons. A farmer's day's work earns it work points
     * the next morning, the plan's targets go up, and an extra is drawn on the points.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "er05_collective")
    public static void er05_collective(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1408000, TEN);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.BARTER, null);
        long day = DAY / 24000L;
        Ledger.note(id, "era.on.BARTER", Long.toString(day - 5));
        stock(t, join(many(Items.BREAD, 192), many(Items.OAK_LOG, 96), many(Items.GOLD_INGOT, 4), many(Items.COOKIE, 16), many(Items.APPLE, 16)));
        for (VillageFolkEntity f : t.folk()) Values.setForTests(f, Values.Value.FOOD, 100);
        Collective.propose(id, 1, "the test's leader");
        press(level, t);
        int lean = Collective.lean(id);
        EconomyEra.morning(level, t.v(), morning(level, day));
        TownMint.strikeForTests(level, t.v(), day);                            // [econ7-mint] the reserve struck, and Coin Day
        ok.that(EconomyEra.stage(id) == Stage.COIN && EconomyEra.collective(id), "the collective road at the switch (lean " + lean + "): " + EconomyEra.label(id));
        ok.that(purses(t) == 0 && Ledger.coins(id) == CoinPress.struckInAll(id) && Ledger.coins(id) > 0,
            "the coin the treasury's alone, for trade with other towns: " + Ledger.coins(id) + ", purses " + purses(t));
        ok.that(Market.payWages(level, t.v()) == 0 && purses(t) == 0, "no wages");
        ok.that(TaxBook.rate(id, TaxBook.Lever.HEAD) == 0 && !MarketMaker.live(id) && EconomyEra.inKind(id), "no taxes, no market: the stores in common");
        // A day's work, booked, and the morning after it.
        VillageFolkEntity farmer = t.folk().get(0);
        Economy.produced(farmer, new ItemStack(Items.WHEAT, 48));
        Economy.closeTheDay(level, t.v(), day);
        EconomyEra.morning(level, t.v(), morning(level, day + 1));
        int pts = Collective.points(id, farmer.getUUID());
        String board = String.valueOf(Collective.boardLine(level, id));
        ok.that(pts > 0 || farmer.countCarried(s -> s.is(Items.COOKIE) || s.is(Items.APPLE)) > 0,
            "the farmer's day earned it work points (or an extra drawn on them): " + pts);
        ok.that(board.contains("The plan:") && board.contains("%"), "the plan's targets and how it did: " + board);
        ok.that(!Collective.targets(level, id).isEmpty(), "targets for every line: " + Collective.targets(level, id));
        ok.that(com.jrpetty.mcassistant.entity.Regimes.businessBarred(id) != null, "no private business chartered in a collective");
        Kit.log("er05 " + EconomyEra.banner(id) + " | " + board);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er06: a collective votes itself markets

    /**
     * A collective of merchants at heart, its leader proposing markets, is past the reform line at two weekly sittings in a
     * row: its council votes to reform to markets, and from then wages and the market are on.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er06_reform")
    public static void er06_reform(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1410000, StationTask.FARM, StationTask.WOOD, StationTask.MINE, StationTask.FISH);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.COIN, Route.COLLECTIVE);
        for (VillageFolkEntity f : t.folk()) Values.setForTests(f, Values.Value.WEALTH, 100);
        Collective.propose(id, -1, "the test's leader");
        long day = (DAY / 24000L / 7) * 7 + 3;                                   // a council day
        EconomyEra.morning(level, t.v(), morning(level, day));
        ok.that(EconomyEra.collective(id), "one sitting past the line is not yet a reform (lean " + Collective.lean(id) + ")");
        EconomyEra.morning(level, t.v(), morning(level, day + 7));
        ok.that(EconomyEra.route(id) == Route.MARKET && EconomyEra.market(id), "the second: reformed to markets: " + EconomyEra.label(id));
        ok.that(chronicled(id, "reformed to markets"), "the chronicle has the vote");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er07: old saves

    /**
     * Towns from before the eras were kept, looked at for the first time in a world being played: one with a treasury is
     * put straight into coin on the market road, "before the books"; one with its bank standing into capital; one under a
     * planned state into the collective; one with no coin about it at all into the commons.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er07_old_saves")
    public static void er07_old_saves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1412000, StationTask.FARM, StationTask.WOOD, StationTask.MINE);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        EconomyEra.liveForTests(true);
        try {
            Ledger.addCoins(id, 50);
            EconomyEra.forgetForTests(id);
            ok.that(EconomyEra.stage(id) == Stage.COIN && EconomyEra.route(id) == Route.MARKET && EconomyEra.how(id).equals("converted"),
                "a treasury: coin, the market road, converted: " + EconomyEra.label(id) + ", " + EconomyEra.how(id));
            ok.that(EconomyEra.on(id, Stage.COIN) == -2 && EconomyEra.banner(id).contains("before the books"), "its day: before the books: " + EconomyEra.banner(id));
            ok.that(Ledger.coins(id) == 50, "nothing in it changed: " + Ledger.coins(id));
            Ledger.built(id, "bank", t.heart().east(10), Direction.NORTH);
            EconomyEra.forgetForTests(id);
            ok.that(EconomyEra.stage(id) == Stage.CAPITAL && EconomyEra.capital(id), "its bank standing: capital: " + EconomyEra.label(id));
            com.jrpetty.mcassistant.entity.Identity.liveForTests();
            com.jrpetty.mcassistant.entity.Government.setForTests(level, t.v(), com.jrpetty.mcassistant.entity.Government.Form.PLANNED);
            EconomyEra.forgetForTests(id);
            ok.that(EconomyEra.collective(id) && !MarketMaker.live(id), "a planned state: the collective road: " + EconomyEra.label(id));
            Ledger.takeCoins(id, Ledger.coins(id));
            Town fresh = town(helper, 1413000, StationTask.FARM, StationTask.WOOD);
            EconomyEra.liveForTests(true);
            EconomyEra.forgetForTests(fresh.village());
            ok.that(EconomyEra.stage(fresh.village()) == Stage.COMMONS, "no coin about it: the commons: " + EconomyEra.label(fresh.village()));
        } finally {
            EconomyEra.liveForTests(false);
        }
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er08: the sweep

    /**
     * Every coin system's day, run in a town in the commons (with a bank on its books for good measure, and a market town
     * by it to trade with): nothing throws, no coin appears anywhere in the town, nothing is owed, and what the commons buys
     * of its neighbour it pays for in goods.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "er08_sweep")
    public static void er08_sweep(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1414000, TEN);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.COMMONS, null);
        stock(t, join(many(Items.BREAD, 320), many(Items.OAK_LOG, 384), many(Items.COBBLESTONE, 512), many(Items.GOLD_INGOT, 4), many(Items.IRON_INGOT, 16)));
        Ledger.built(id, "bank", t.heart().east(12), Direction.NORTH);
        long day = morning(level, DAY / 24000L);
        Villages.Village v = t.v();
        List<String> threw = new ArrayList<>();
        java.util.function.BiConsumer<String, Runnable> run = (name, r) -> {
            try {
                r.run();
            } catch (RuntimeException e) {
                threw.add(name + ": " + e);
                Kit.log("er08 " + name + " threw " + e);
            }
        };
        run.accept("Market.tick", () -> Market.tick(level, v));
        run.accept("Market.payWages", () -> Market.payWages(level, v));
        run.accept("Market.tithe", () -> Market.tithe(level, v, day));
        run.accept("Market.upkeep", () -> Market.upkeep(level, v, day));
        run.accept("Market.sellSurplus", () -> Market.sellSurplus(level, v, day));
        run.accept("Market.trade", () -> Market.trade(level, v));
        run.accept("Market.takings", () -> Market.takings(level, v, 0));
        run.accept("Market.mint", () -> Market.mint(level, v));
        run.accept("Market.buyWool", () -> Market.buyWool(level, v, day));
        run.accept("MarketMaker.morning", () -> MarketMaker.morning(level, v, day));
        run.accept("Businesses.morning", () -> com.jrpetty.mcassistant.entity.Businesses.morningForTests(level, v));
        run.accept("Appropriations.morning", () -> com.jrpetty.mcassistant.entity.Appropriations.morningForTests(level, v, day));
        run.accept("Bank.beforeRent", () -> com.jrpetty.mcassistant.entity.Bank.beforeRent(level, v, day));
        run.accept("Bank.morning", () -> com.jrpetty.mcassistant.entity.Bank.morning(level, v, day));
        run.accept("HousingMarket.payday", () -> com.jrpetty.mcassistant.entity.HousingMarket.payday(level, v, day));
        run.accept("PropertyMarket.morning", () -> com.jrpetty.mcassistant.entity.PropertyMarket.morning(level, v, day));
        run.accept("PropertyDay.morning", () -> com.jrpetty.mcassistant.entity.PropertyDay.morning(level, v, day));
        run.accept("CapitalBook.beforeWages", () -> com.jrpetty.mcassistant.entity.CapitalBook.beforeWages(level, v, day));
        run.accept("CapitalBook.morning", () -> com.jrpetty.mcassistant.entity.CapitalBook.morning(level, v, day));
        run.accept("EconCycle.morning", () -> com.jrpetty.mcassistant.entity.EconCycle.morning(level, v, day));
        run.accept("Insurance.morning", () -> com.jrpetty.mcassistant.entity.Insurance.morningForTests(level, v, day));
        run.accept("Landlords.morning", () -> com.jrpetty.mcassistant.entity.Landlords.morningForTests(level, v, day));
        run.accept("Bourse.morning", () -> com.jrpetty.mcassistant.entity.Bourse.morningForTests(level, v, day));
        run.accept("LabourMarket.morning", () -> com.jrpetty.mcassistant.entity.LabourMarket.morningNow(level, v));
        run.accept("Store.tick", () -> com.jrpetty.mcassistant.entity.Store.tick(level, v));
        run.accept("Auctions.tick", () -> com.jrpetty.mcassistant.entity.Auctions.tick(level, id));
        run.accept("Fleet.tick", () -> com.jrpetty.mcassistant.entity.Fleet.tick(level, id));
        run.accept("Commissions.tick", () -> com.jrpetty.mcassistant.entity.Commissions.tick(level, v));
        level.setDayTime(day * 24000L + 7000L);
        run.accept("Commerce.daily", () -> com.jrpetty.mcassistant.entity.Commerce.daily(level, v));
        run.accept("Barter.traders", () -> Barter.traders(level, v, day));
        // A market town by it, with wool to spare: the commons buys its beds' wool in goods.
        Town other = null;
        try {
            int ox = t.heart().getX() + 220;
            Kit.hold(level, ox, Z, 16);
            BlockPos at = Kit.surface(level, ox, Z);
            VillageFolkEntity o = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            if (o != null && o.ownerId() != null && !o.ownerId().equals(id)) {
                Villages.Village ov = Villages.get(o.ownerId());
                BlockPos chest = Kit.surface(level, ox + 4, Z);
                level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
                ZoneChests.mark(level, chest);
                Villages.forgetStores(ov.id());
                ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.WHITE_WOOL, 64));
                Villages.forgetStock();
                int woolBefore = held(level, t, Items.WHITE_WOOL);
                var bought = com.jrpetty.mcassistant.entity.TownImports.buy(level, v, Items.WHITE_WOOL, 8, 4, 2, true);
                int woolAfter = held(level, t, Items.WHITE_WOOL);
                ok.that(bought.lots() > 0 && woolAfter > woolBefore && bought.coins() == 0 && Ledger.coins(ov.id()) == 0,
                    "the commons bought wool of its neighbour in goods, no coin moving: " + bought + ", wool " + woolBefore + " -> " + woolAfter);
            }
        } catch (RuntimeException e) {
            threw.add("TownImports.buy: " + e);
        }
        ok.that(threw.isEmpty(), "nothing threw: " + threw);
        ok.that(CoinCensus.count(id) == 0 && purses(t) == 0 && Ledger.coins(id) == 0, "no coin appeared anywhere in the town: "
            + CoinCensus.count(id) + "p; purses " + purses(t) + "; treasury " + Ledger.coins(id));
        ok.that(com.jrpetty.mcassistant.entity.Accounts.debts(id) == 0, "nothing owed on IOUs: " + com.jrpetty.mcassistant.entity.Accounts.debts(id));
        ok.that(Market.lastShare(id) < 0, "no payday at all: " + Market.lastShare(id));
        ok.that(EconomyEra.stage(id) == Stage.COMMONS, "still the commons");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er09: the board

    /**
     * The board says where the economy is: in the commons an Economy section under its heading, the commons' banner and
     * what barter wants as bars, and "Commons" on its top line; a market town's banner says the day it became one; the
     * town's books carry the era for the town screen.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er09_board")
    public static void er09_board(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1416000, StationTask.FARM, StationTask.WOOD, StationTask.MINE);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.COMMONS, null);
        List<String> lines = VillageBoards.compose(level, id);
        String all = String.join("\n", lines);
        ok.that(lines.contains("RH|Our economy: Commons"), "the Economy heading: " + all.substring(0, Math.min(400, all.length())));
        ok.that(all.contains("RQ|The commons: everything shared"), "the commons' banner");
        ok.that(all.contains("To come to barter:") && all.contains("food in store") && all.contains("□"), "barter's wants, as bars");
        ok.that(lines.stream().anyMatch(l -> l.startsWith("SM|") && l.contains("Commons")), "Commons on its top line");
        Kit.era(id, Stage.COIN, Route.MARKET);
        long since = EconomyEra.marketTownSince(id);
        String coin = String.join("\n", VillageBoards.compose(level, id));
        ok.that(coin.contains("RE|" + Villages.name(id) + " became a market town on day " + (since + 1)), "the market town's banner: "
            + coin.lines().filter(l -> l.startsWith("RE|")).findFirst().orElse("none"));
        CompoundTag books = com.jrpetty.mcassistant.entity.Annals.snapshot(level, t.v());
        ok.that(books.getCompound("era").getString("stage").equals("COIN") && books.getCompound("era").getString("route").equals("MARKET"),
            "the books carry the era: " + books.getCompound("era"));
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er10: the player at the stall

    /**
     * In a barter town a player's wheat at a stall's counter is swapped for the counter's bread at what each is worth,
     * the town keeping a tenth; coin in hand is refused. In the commons, goods brought are a contribution to the stores,
     * and drawn on.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er10_player_barter")
    public static void er10_player_barter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1418000, StationTask.FARM, StationTask.WOOD, StationTask.MINE);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.BARTER, null);
        stock(t, many(Items.BREAD, 576));
        Player you = helper.makeMockServerPlayerInLevel();
        you.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT, 30));
        ItemStack bread = new ItemStack(Items.BREAD);
        int b0 = held(level, t, Items.BREAD), w0 = held(level, t, Items.WHEAT);
        String said = Market.deal(level, t.v(), you, bread);
        int got = you.getInventory().countItem(Items.BREAD), paid = 30 - you.getInventory().countItem(Items.WHEAT);
        double gave = paid * Barter.worth(new ItemStack(Items.WHEAT)), took = got * Barter.worth(bread);
        ok.that(got > 0 && paid > 0 && held(level, t, Items.WHEAT) - w0 == paid && b0 - held(level, t, Items.BREAD) == got,
            "a swap at the counter: " + said);
        ok.that(took <= gave + 0.001 && took >= gave * 0.7, "goods for goods at their worth, the town's tenth kept: " + gave + " for " + took);
        you.getInventory().clearContent();
        you.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(McAssistantMod.VILLAGE_COIN.get(), 10));
        String coin = Market.deal(level, t.v(), you, bread);
        ok.that(coin.toLowerCase(Locale.ROOT).contains("coin") && you.getMainHandItem().getCount() == 10, "coin refused: " + coin);
        Kit.era(id, Stage.COMMONS, null);
        you.getInventory().clearContent();
        you.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_LOG, 32));
        String gift = Market.deal(level, t.v(), you, ItemStack.EMPTY);
        double given = Barter.given(id, you.getUUID());
        ok.that(given > 0 && you.getMainHandItem().isEmpty(), "the commons: a contribution to the stores: " + gift);
        String draw = Market.deal(level, t.v(), you, bread);
        ok.that(you.getInventory().countItem(Items.BREAD) > 0 && Barter.given(id, you.getUUID()) < given, "and drawn on: " + draw);
        you.discard();
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er11: folk swap

    /**
     * Two folk of a barter town: one with no food in its pack and wool it can spare, one with bread over that loves wool.
     * The morning's swaps pair them: the bread goes one way and the wool the other, at what each is worth, and the swap is
     * counted.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er11_swaps")
    public static void er11_swaps(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1420000, StationTask.RANCH, StationTask.FARM);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.BARTER, null);
        VillageFolkEntity a = t.folk().get(0), b = t.folk().get(1);
        a.getInventoryItems().clear();
        b.getInventoryItems().clear();
        Barter.lovesForTests(a, Persona.Gift.BOOKS);
        Barter.lovesForTests(b, Persona.Gift.WOOL);
        a.insertItem(new ItemStack(Items.WHITE_WOOL, 4));
        b.insertItem(new ItemStack(Items.BREAD, 12));
        Barter.morningForTests(level, t.v(), morning(level, DAY / 24000L));
        long[] tally = Barter.tallyForTests(id);
        ok.that(tally[0] >= 1, "a swap was struck: " + tally[0] + " (" + tally[1] + " missed)");
        ok.that(a.countFood() > 0 && b.countCarried(s -> s.is(Items.WHITE_WOOL)) > 0, "bread one way, wool the other: " + a.countFood()
            + " bread, " + b.countCarried(s -> s.is(Items.WHITE_WOOL)) + " wool");
        ok.that(String.valueOf(Barter.boardLine(id)).contains("swap"), "the board's line: " + Barter.boardLine(id));
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er12: the market place and market day

    /**
     * The market place's bill is in goods in the commons and on the collective road, in coin in a market town. Market day at
     * the stalls: a barter town's buyer swaps its wheat for the stall's apples, no purse touched; a collective's draws bread
     * on its work points, the points going to the maker; a commons folk's market day is its share out of the stores.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er12_market_place")
    public static void er12_market_place(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1422000, StationTask.FARM, StationTask.RANCH, StationTask.WOOD);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        long day = level.getDayTime() / 24000L;
        Kit.era(id, Stage.COMMONS, null);
        String commons = MarketPlace.costLine(level, t.v(), MarketPlace.Layout.ROW);
        ok.that(commons.contains("in goods") && !commons.contains("coins"), "the commons costs its market place in goods: " + commons);
        Kit.era(id, Stage.COIN, Route.COLLECTIVE);
        String plan = MarketPlace.costLine(level, t.v(), MarketPlace.Layout.SQUARE);
        ok.that(plan.contains("in goods") && !plan.contains("coins"), "and the collective: " + plan);
        Kit.era(id, Stage.COIN, Route.MARKET);
        String coin = MarketPlace.costLine(level, t.v(), MarketPlace.Layout.ROW);
        ok.that(coin.contains("coins"), "a market town in coin: " + coin);

        Kit.era(id, Stage.BARTER, null);
        VillageFolkEntity seller = t.folk().get(0), buyer = t.folk().get(1);
        seller.getInventoryItems().clear();
        buyer.getInventoryItems().clear();
        buyer.insertItem(new ItemStack(Items.WHEAT, 32));
        BlockPos at = Stalls.raiseForTests(level, t.v(), seller, List.of(new ItemStack(Items.APPLE, 3)));
        ok.that(at != null, "a stall up");
        String listed = String.join("; ", Stalls.lines(id));
        ok.that(listed.contains("to swap") && !listed.contains("c)"), "the stall's lot to swap, not priced: " + listed);
        int bp = buyer.purse(), sp = seller.purse();
        String swapped = WeekendLifeTestHooks.buyAtStalls(level, t.v(), buyer, day);
        ok.that(swapped != null && buyer.countCarried(s -> s.is(Items.APPLE)) == 3 && seller.countCarried(s -> s.is(Items.WHEAT)) > 0
            && buyer.purse() == bp && seller.purse() == sp, "barter at the stall, goods for goods: " + swapped);

        Kit.era(id, Stage.COIN, Route.COLLECTIVE);
        Stalls.raiseForTests(level, t.v(), seller, List.of(new ItemStack(Items.BREAD, 2)));
        Ledger.note(id, "plan.pts/" + buyer.getUUID(), "40");
        int sellerPts = Collective.points(id, seller.getUUID());
        String ration = WeekendLifeTestHooks.buyAtStalls(level, t.v(), buyer, day);
        ok.that(ration != null && buyer.countCarried(s -> s.is(Items.BREAD)) == 2 && Collective.points(id, buyer.getUUID()) < 40
            && Collective.points(id, seller.getUUID()) > sellerPts && buyer.purse() == bp, "a ration on the work points: " + ration);

        Kit.era(id, Stage.COMMONS, null);
        stock(t, many(Items.BREAD, 576));
        VillageFolkEntity third = t.folk().get(2);
        third.getInventoryItems().clear();
        int c0 = held(level, t, Items.BREAD), tp = third.purse();
        String share = Market.folkBuys(level, t.v(), third);
        ok.that(share != null && third.countCarried(s -> s.is(Items.BREAD)) == 1 && held(level, t, Items.BREAD) == c0 - 1 && third.purse() == tp,
            "the commons' market day, a share out of the stores: " + share + " (bread held " + c0 + ", spare "
            + com.jrpetty.mcassistant.entity.Budget.spare(level, id, new ItemStack(Items.BREAD)) + ", likes " + third.persona().food() + ", "
            + EconomyEra.stage(id) + ")");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er13: the sports grounds

    /**
     * A ground a market town wants coin put by for (the court, the full pitch, the golf course) is met in goods where coin is
     * not the measure: a barter town's stores to spare meet the court's mark and not the golf course's; the collective's
     * common stores count and its treasury's coin (for trade abroad) does not; a market town's coin counts and its goods do not.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er13_grounds")
    public static void er13_grounds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1424000, StationTask.FARM, StationTask.WOOD, StationTask.MINE);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        Kit.era(id, Stage.BARTER, null);
        Ledger.note(id, "worth.stores", "400");
        ok.that(Ledger.coins(id) == 0 && EconomyEra.means(id, SportVenues.COURT_COINS), "a barter town's goods to spare meet the court's mark: "
            + EconomyEra.storesSpare(id));
        ok.that(!EconomyEra.means(id, SportVenues.GOLF_COINS), "not the golf course's: " + EconomyEra.storesSpare(id));
        String court = Basketball.status(level, id), pitch = FullPitch.status(level, id);
        ok.that(court.contains("goods to spare") && !court.contains("coins") && pitch.contains("goods to spare"), "the books say goods: " + court + " | " + pitch);
        Kit.era(id, Stage.COIN, Route.COLLECTIVE);
        ok.that(EconomyEra.means(id, SportVenues.COURT_COINS), "the collective's common stores count");
        Ledger.note(id, "worth.stores", "0");
        Ledger.addCoins(id, 500);
        ok.that(!EconomyEra.means(id, SportVenues.COURT_COINS), "and not its treasury's coin, kept for trade abroad");
        Kit.era(id, Stage.COIN, Route.MARKET);
        ok.that(EconomyEra.means(id, SportVenues.COURT_COINS) && Basketball.status(level, id).contains("coins put by"), "a market town's coin counts");
        Ledger.takeCoins(id, Ledger.coins(id));
        Ledger.note(id, "worth.stores", "5000");
        ok.that(!EconomyEra.means(id, SportVenues.COURT_COINS), "and its goods do not");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ er14: outings' treats, the streets, the draw

    /**
     * A treat out with no coin (Outings' drink, café bite, shop window): in barter paid for with the folk's own goods into
     * the stores; in the commons shared, one a day; on the collective road drawn on the work points, refused with none. The
     * café's bite in the commons comes off the counter with no purse touched. The town's means for its street furniture
     * count its goods where there is no coin, and the habitat's reckoning gives a commons town no less than the same town
     * on the market.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "er14_treats")
    public static void er14_treats(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1426000, StationTask.COOK, StationTask.FARM, StationTask.WOOD);
        UUID id = t.village();
        Kit.Expect ok = new Kit.Expect();
        VillageFolkEntity f = t.folk().get(1);
        f.getInventoryItems().clear();
        f.insertItem(new ItemStack(Items.WHEAT, 32));
        Kit.era(id, Stage.BARTER, null);
        int w0 = held(level, t, Items.WHEAT), p0 = f.purse();
        String swapped = Barter.payTreat(level, t.v(), f, new ItemStack(Items.COOKIE));
        ok.that(swapped != null && swapped.contains("wheat") && held(level, t, Items.WHEAT) > w0 && f.countCarried(s -> s.is(Items.WHEAT)) < 32
            && f.purse() == p0, "barter: a cookie for wheat into the stores: " + swapped);
        Kit.era(id, Stage.COMMONS, null);
        String shared = Barter.payTreat(level, t.v(), f, new ItemStack(Items.COOKIE));
        String again = Barter.payTreat(level, t.v(), f, new ItemStack(Items.COOKIE));
        ok.that("shared".equals(shared) && again == null, "the commons: shared, one a day: " + shared + " / " + again);
        Kit.era(id, Stage.COIN, Route.COLLECTIVE);
        Ledger.note(id, "plan.pts/" + f.getUUID(), "0");
        String none = Barter.payTreat(level, t.v(), f, new ItemStack(Items.COOKIE));
        Ledger.note(id, "plan.pts/" + f.getUUID(), "10");
        String rationed = Barter.payTreat(level, t.v(), f, new ItemStack(Items.COOKIE));
        ok.that(none == null && rationed != null && rationed.contains("points") && Collective.points(id, f.getUUID()) < 10,
            "the collective: on the points, none without: " + none + " / " + rationed);

        Kit.era(id, Stage.COMMONS, null);
        stock(t, many(Items.BREAD, 576));
        VillageFolkEntity g = t.folk().get(2);
        int b0 = held(level, t, Items.BREAD), g0 = g.purse();
        String bite = com.jrpetty.mcassistant.entity.Cafe.folkHasInKind(level, t.v(), g);
        Villages.forgetStock();
        ok.that(bite != null && bite.contains("shared") && held(level, t, Items.BREAD) == b0 - 1 && g.purse() == g0, "a bite at the café, shared: " + bite);

        Ledger.note(id, "worth.stores", "1000");
        ok.that(EconomyEra.meansCoins(id) >= 400, "the commons' means for its streets, in goods: " + EconomyEra.meansCoins(id));
        Kit.era(id, Stage.CAPITAL, Route.MARKET);
        ok.that(EconomyEra.meansCoins(id) == Ledger.coins(id), "a market town's, its coin: " + EconomyEra.meansCoins(id));
        int market = com.jrpetty.mcassistant.entity.Attractiveness.read(level, t.v()).score();
        Kit.era(id, Stage.COMMONS, null);
        int commons = com.jrpetty.mcassistant.entity.Attractiveness.read(level, t.v()).score();
        ok.that(commons >= market, "no worse a place to live for having no coin: commons " + commons + ", market " + market);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }
}
