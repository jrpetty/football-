package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Accounts;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.EconomyEra;
import com.jrpetty.mcassistant.entity.EconomyEra.Route;
import com.jrpetty.mcassistant.entity.EconomyEra.Stage;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.MineLevels;
import com.jrpetty.mcassistant.entity.MineWorks;
import com.jrpetty.mcassistant.entity.Pedlars;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * [coin96] What a big town showed by its sixty-eighth day: the passing traders carrying off its building stone every morning at
 * its own runaway prices, the prices climbing with the coin they left, and seventy miners sent to one level of the mine.
 * Each on its own ground, x 25200000 on, z 99000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CoinRoomGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 99000, X0 = 25200000;

    private record Town(UUID id, Villages.Village v, List<VillageFolkEntity> folk) {}

    private static Town town(GameTestHelper helper, ServerLevel level, int x, int n, int purse, int coins, ItemStack... goods) {
        Kit.reset(level);
        Enterprise.autoForTests(false);
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        UUID id = null;
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 8 + (i % 8) * 2, Z - 6 + (i / 8) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised at " + x);
            f.ensurePersona();
            f.setJob(StationTask.FARM);
            f.keepTradeForTests();
            f.spend(f.purse());
            if (purse > 0) f.earn(purse);
            id = f.ownerId();
            folk.add(f);
        }
        helper.assertTrue(id != null, "a town at " + x);
        BlockPos at = Kit.surface(level, x + 10, Z + 8);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        ZoneChests.mark(level, at);
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length && i < c.getContainerSize(); i++) c.setItem(i, goods[i].copy());
        c.setChanged();
        Villages.forgetStores(id);
        Ledger.takeCoins(id, Ledger.coins(id));
        if (coins > 0) Ledger.addCoins(id, coins);
        Kit.era(id, Stage.COIN, Route.MARKET);
        MarketMaker.openForTests(level, Villages.get(id));
        return new Town(id, Villages.get(id), folk);
    }

    private static int stock(ServerLevel level, UUID id, Item it) {
        Villages.forgetStock();
        return Market.stock(level, id, s -> s.is(it));
    }

    /** The traders leave the town its building stone and logs, and pay what a thing is worth elsewhere, not the town's dear price. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr96a_traders")
    public static void cn01_traders_leave_the_stone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack stone = new ItemStack(Items.COBBLESTONE, 64), logs = new ItemStack(Items.OAK_LOG, 64);
        Town t = town(helper, level, X0, 24, 0, 0, stone, stone, stone, stone, stone, new ItemStack(Items.COBBLESTONE, 10), logs, logs,
            new ItemStack(Items.LEATHER, 60), new ItemStack(Items.GOLD_INGOT, 12));
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            MarketMaker.liveForTests(true);
            try {
                int stone0 = stock(level, t.id(), Items.COBBLESTONE), logs0 = stock(level, t.id(), Items.OAK_LOG), hide0 = stock(level, t.id(), Items.LEATHER),
                    gold0 = stock(level, t.id(), Items.GOLD_INGOT);
                PriceIndex.setForTests(t.id(), new ItemStack(Items.LEATHER), 4.0);
                double here = PriceIndex.each(level, t.id(), new ItemStack(Items.LEATHER)), away = PriceIndex.usual(new ItemStack(Items.LEATHER));
                int held = Ledger.coins(t.id()), wages = Market.wageBill(t.id());
                Ledger.takeCoins(t.id(), held);                                          // the morning's wages to be found
                int paid;
                try (Accounts.Scope market = Accounts.as(Accounts.Dept.MARKET, Accounts.Purpose.WORK)) { paid = Market.trade(level, t.v()); }   // as Market.tick has it
                int stone1 = stock(level, t.id(), Items.COBBLESTONE), logs1 = stock(level, t.id(), Items.OAK_LOG), hide1 = stock(level, t.id(), Items.LEATHER);
                Kit.log("cn01 the traders paid " + paid + "; cobblestone " + stone0 + " -> " + stone1 + ", logs " + logs0 + " -> " + logs1 + ", leather " + hide0
                    + " -> " + hide1 + " (" + here + " here, " + away + " away); room for " + TownMint.room(t.id()) + " coins; it held " + held + ", wages " + wages);
                ok.that(stone1 == stone0, "the building stone stays: " + stone0 + " -> " + stone1);
                ok.that(logs1 == logs0, "and the logs: " + logs0 + " -> " + logs1);
                ok.that(stock(level, t.id(), Items.GOLD_INGOT) == gold0, "and the mint's gold");
                ok.that(paid > 0 && hide1 < hide0, "but they do buy what there's plenty of: " + paid + " coins, leather " + hide0 + " -> " + hide1);
                ok.that(here > away * 2 && paid <= Math.ceil((hide0 - hide1) * away * 1.2), "at what it's worth elsewhere: " + paid + " for " + (hide0 - hide1));
            } finally {
                EconomyEra.liveForTests(false);
                MarketMaker.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    /** A town with all the coin it has use for sells the traders nothing: more coin would only make things dearer. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr96b_flush")
    public static void cn02_flush_sells_nothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 6000, 8, 60, 0, new ItemStack(Items.LEATHER, 60), new ItemStack(Items.COPPER_INGOT, 64), new ItemStack(Items.COPPER_INGOT, 64));
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            MarketMaker.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                int hide = stock(level, t.id(), Items.LEATHER);
                int paid = Market.trade(level, t.v()), sold = Market.sellSurplus(level, t.v(), day);
                Kit.log("cn02 " + TownMint.circulating(t.id()) + " coins about, room for " + TownMint.room(t.id()) + ": the traders paid " + paid + ", market day " + sold);
                ok.that(TownMint.room(t.id()) == 0 && paid == 0 && sold == 0, "sixty a head already: nothing sold: " + paid + ", " + sold);
                ok.that(stock(level, t.id(), Items.LEATHER) == hide, "the goods kept");
                for (VillageFolkEntity f : t.folk()) f.spend(f.purse());
                Ledger.takeCoins(t.id(), Ledger.coins(t.id()));
                int again = Market.trade(level, t.v());
                ok.that(TownMint.room(t.id()) > 0 && again > 0, "its coin gone, it sells again: room " + TownMint.room(t.id()) + ", " + again + " coins");
            } finally {
                EconomyEra.liveForTests(false);
                MarketMaker.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    /** Coin past need raises prices so far and no further, and they come down again when there is less of it. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr96c_prices")
    public static void cn03_prices_settle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 12000, 8, 0, 0);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            MarketMaker.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                Ledger.addCoins(t.id(), 50 * t.folk().size());
                for (int d = 0; d < 90; d++) TownMint.morningForTests(level, t.v(), day + d);
                double high = TownMint.priceFactor(t.id());
                ok.that(high > 1.5 && high <= 2.0, "ninety mornings with four times the coin: dearer, twice at the most: " + high);
                Ledger.takeCoins(t.id(), Ledger.coins(t.id()));
                Ledger.addCoins(t.id(), 18 * t.folk().size());
                for (int d = 90; d < 150; d++) TownMint.morningForTests(level, t.v(), day + d);
                double mid = TownMint.priceFactor(t.id());
                double r = TownMint.circulating(t.id()) / (12.0 * t.folk().size());
                Kit.log("cn03 price factor " + high + " -> " + mid + " with " + TownMint.circulating(t.id()) + " coins about");
                ok.that(Math.abs(mid - Math.max(1.0, r / 1.25)) < 0.03, "and down to what that much coin makes of them: " + mid + " at " + r + " times the need");
            } finally {
                EconomyEra.liveForTests(false);
                MarketMaker.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    /** The pedlars take a little of the coin past need, from full purses only, and every coin of it is booked. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "cr96d_pedlars")
    public static void cn04_pedlars(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 18000, 8, 0, 0);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            EconomyEra.liveForTests(true);
            MarketMaker.liveForTests(true);
            try {
                long day = level.getDayTime() / 24000L;
                for (int i = 0; i < 4; i++) t.folk().get(i).earn(500);
                for (int i = 4; i < 8; i++) t.folk().get(i).earn(12);
                CoinCensus.morning(level, t.v(), day + 1);
                int[] thin = new int[8];
                for (int i = 4; i < 8; i++) thin[i] = t.folk().get(i).purse();
                long over = TownMint.excess(t.id()), before = TownMint.circulating(t.id());
                int spent = Pedlars.morning(level, t.v(), day + 1);
                long after = TownMint.circulating(t.id());
                Kit.log("cn04 " + before + " coins about, " + over + " over: " + spent + " spent with the pedlars");
                ok.that(spent > 0 && spent <= over / 20 && before - after == spent, "a twentieth of what's over at the most: " + spent + " of " + over);
                for (int i = 4; i < 8; i++) ok.that(t.folk().get(i).purse() == thin[i], "nobody with a thin purse: " + thin[i] + " -> " + t.folk().get(i).purse());
                CoinCensus.morning(level, t.v(), day + 2);
                ok.that(CoinCensus.lastDrift(t.id()) == 0, "every coin booked: " + CoinCensus.line(t.id()));
                for (VillageFolkEntity f : t.folk()) f.spend(Math.max(0, f.purse() - 8));
                ok.that(Pedlars.morning(level, t.v(), day + 3) == 0, "no more coin than it needs: no pedlars");
            } finally {
                EconomyEra.liveForTests(false);
                MarketMaker.liveForTests(false);
            }
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    /** More miners than the levels have room for: a second iron level beside the first, not only after it; and a small crew has none. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cr96e_levels")
    public static void cn05_crowded_mine(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, X0 + 24000, 2);
        ServerLevel level = r.level();
        UUID v = r.v();
        Villages.ageForTests(v, Villages.Age.IRON);
        MineWorks.roomForTests(level, v, MineWorks.IRON);
        try {
            MineLevels.handsForTests(v, 4);
            List<String> few = MineLevels.liveForTests(level, v);
            MineLevels.handsForTests(v, 73);
            List<String> many = MineLevels.liveForTests(level, v);
            Kit.log("cn05 four miners: " + few + "; seventy-three: " + many);
            String second = (MineWorks.IRON + 5) + "@";
            helper.assertTrue(few.stream().noneMatch(s -> s.startsWith(second)), "a small crew keeps to the first iron level: " + few);
            helper.assertTrue(many.stream().anyMatch(s -> s.startsWith(second)), "a big one opens the next beside it: " + many);
            helper.assertTrue(many.stream().noneMatch(s -> s.startsWith((MineWorks.IRON + 10) + "@")), "one at a time: " + many);
        } finally {
            MineLevels.handsForTests(v, null);
        }
        helper.succeed();
    }

    /** A crew shared out over the levels, not all sent to one. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cr96f_spread")
    public static void cn06_miners_spread(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, X0 + 30000, 24);
        ServerLevel level = r.level();
        UUID v = r.v();
        Villages.ageForTests(v, Villages.Age.IRON);
        for (VillageFolkEntity m : r.miners()) m.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        Villages.forgetStock();
        Map<Integer, Integer> on = new TreeMap<>();
        for (VillageFolkEntity m : r.miners()) on.merge(MineWorks.levelForTests(level, m), 1, Integer::sum);
        Kit.log("cn06 twenty-four miners, by level: " + on + "; plan " + MineWorks.planForTests(level, v));
        int most = on.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        helper.assertTrue(on.size() >= 3 && most <= 12, "spread over the levels, no crowd at one: " + on);
        helper.succeed();
    }
}
