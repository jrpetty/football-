package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Crafts;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.InputWants;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.Purchases;
import com.jrpetty.mcassistant.entity.ShopKit;
import com.jrpetty.mcassistant.entity.StockKeeper;
import com.jrpetty.mcassistant.entity.Stockroom;
import com.jrpetty.mcassistant.entity.Values;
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
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [irontools] Shops and the kit folk move up with (ShopKit).
 * <ul>
 * <li>it01: a folk's general store buys the iron picks the miners want of the stores: its till down, the market (or the
 *     treasury) up by the same, the market's own picks in the stores down by what it bought.</li>
 * <li>it02: a Stone Age miner with a stone pick and coin buys an iron pick at the store: its purse down, the store's till up,
 *     the pick in its hand, its stone one handed in, and the iron one worn by the work.</li>
 * <li>it03: the town's own counter (a shop in the town's hands) draws the pick from the stores at no cost, and its sale is the
 *     town's: the purse down, the treasury and the market up by the same, nothing in the shop's till nor bought on its books.</li>
 * <li>it04: no iron picks in the stores: nothing comes from nowhere, the store asks for them, the smith makes them of the
 *     stores' iron, and the store buys one on a later morning.</li>
 * <li>it05: the Diamond Age: a miner needs a diamond pick; with none in the stores the store asks for one; with the smith's
 *     diamond picks in the stores it stocks one and the miner buys it.</li>
 * </ul>
 * Each on its own ground, x 9,800,000 to 9,808,000, z 90,000, in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class IronToolsGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 90000;

    // ============================================================ the ground

    /** A town of so many folk at their trades, every purse set to {@code purse}; the market at work, the shop open. */
    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int purse, Villages.Age age, StationTask... trades) {
        Kit.reset(level);
        ShopKit.resetForTests();
        MarketMaker.liveForTests(true);
        Enterprise.resetForTests();
        Enterprise.autoForTests(false);
        level.setDayTime(8 * 24000L + 7000L);
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < trades.length; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 6 + (i % 6) * 2, Z - 4 + (i / 6) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setJob(trades[i]);
            f.spend(f.purse());
            f.earn(purse);
            Values.setForTests(f, Values.Value.TRADITION, 100);
            Values.setForTests(f, Values.Value.WEALTH, 0);
            Values.setForTests(f, Values.Value.PROGRESS, 0);
            folk.add(f);
        }
        UUID id = folk.get(0).ownerId();
        Villages.ageForTests(id, age);
        Ledger.addCoins(id, 300);
        MarketMaker.openForTests(level, Villages.get(id));
        Purchases.openForTests(id, true);
        return folk;
    }

    /** A chest of the town's stores by its heart, holding these; every other chest of the stores emptied. */
    private static Container stores(ServerLevel level, UUID village, int x, ItemStack... goods) {
        for (BlockPos p : Villages.storeChests(level, village)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                c.clearContent();
                c.setChanged();
            }
        }
        BlockPos at = Kit.surface(level, x + 8, Z + 8);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        ZoneChests.mark(level, at);
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < c.getContainerSize(); i++) c.setItem(i, i < goods.length ? goods[i].copy() : ItemStack.EMPTY);
        c.setChanged();
        Villages.forgetStores(village);
        Villages.forgetStock();
        return c;
    }

    private static int stock(ServerLevel level, UUID village, Predicate<ItemStack> what) {
        Villages.forgetStock();
        return Market.stock(level, village, what);
    }

    private static ItemStack[] picks(Item it, int n) {
        ItemStack[] out = new ItemStack[n];
        for (int i = 0; i < n; i++) out[i] = new ItemStack(it);
        return out;
    }

    private static ItemStack[] concat(ItemStack[] a, ItemStack... b) {
        ItemStack[] out = new ItemStack[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /** Its tools taken off it and this one put in its hand. */
    private static void holding(VillageFolkEntity f, Item it) {
        f.removeMatching(s -> s.getItem() instanceof net.minecraft.world.item.TieredItem, 64);
        f.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(it));
    }

    /** The town's coin, the treasury and the market's cash, in pennies. */
    private static long townPence(UUID id) {
        return Businesses.treasuryPence(id) + MarketMaker.cash(id);
    }

    private static long held(Business b, Item it) {
        Business.Lot l = b.stock.get(Stockroom.key(new ItemStack(it)));
        return l == null ? 0 : l.qty;
    }

    // ============================================================ it01 a shop buys of the stores

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "it01_shop_buys_iron_tools")
    public static void it01_shop_buys_iron_tools(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9800000;
        List<VillageFolkEntity> folk = town(helper, level, x, 200, Villages.Age.IRON, StationTask.SHOP, StationTask.MINE, StationTask.MINE, StationTask.MINE,
            StationTask.MINE, StationTask.MINE, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            stores(level, id, x, new ItemStack(Items.OAK_PLANKS, 16));
            Business store = Enterprise.foundForTests(level, v, "generalstore", folk.get(0));   // opened on bare shelves: nothing bought yet
            helper.assertTrue(store != null, "a general store opened");
            stores(level, id, x, picks(Items.IRON_PICKAXE, 8));
            int miners = 0;
            for (VillageFolkEntity f : folk) if (f.stationTask() == StationTask.MINE) { holding(f, Items.STONE_PICKAXE); miners++; }   // (one may be the store's hand now)
            Businesses.fundForTests(id, store, 8000);
            Map<String, Integer> wants = ShopKit.wantsForTests(level, id);
            long till0 = store.till, town0 = townPence(id), own0 = ShopKit.marketOwnForTests(level, id, Items.IRON_PICKAXE), lot0 = held(store, Items.IRON_PICKAXE);
            long bought0 = store.allTime.bought;
            double each = Businesses.storesEach(level, id, new ItemStack(Items.IRON_PICKAXE));
            Enterprise.stockUpForTests(level, id, store);
            long till1 = store.till, town1 = townPence(id), own1 = ShopKit.marketOwnForTests(level, id, Items.IRON_PICKAXE), lot1 = held(store, Items.IRON_PICKAXE);
            long k = lot1 - lot0, paid = till0 - till1;
            Kit.log(String.format(java.util.Locale.ROOT, "it01 wants %s; the store's iron picks %d -> %d, till %d -> %d, the town's coin %d -> %d, the market's own picks %d -> %d, at %.2fc each; targets %s",
                wants, lot0, lot1, till0, till1, town0, town1, own0, own1, each, Enterprise.recordForTests(id, store).getCompound("targets")));
            ok.that(miners >= 2 && wants.getOrDefault("minecraft:iron_pickaxe", 0) == miners, "every stone-pick miner wants an iron pick and can pay: " + miners + " miners, " + wants);
            ok.that(k >= 1, "the store bought iron picks of the stores: " + lot0 + " -> " + lot1);
            ok.that(paid > 0 && store.allTime.bought - bought0 == paid, "paid out of its till, booked as bought: " + paid + "p (books " + (store.allTime.bought - bought0) + "p)");
            ok.that(town1 - town0 == paid, "the town's coin up by what the till paid: " + (town1 - town0) + "p against " + paid + "p");
            ok.that(own0 - own1 == k, "the market's own picks down by what was bought: " + own0 + " -> " + own1);
            ok.that(paid >= Math.round(each * 100 * k * 0.85) && paid <= Math.round(each * 100 * k) + 1, "at the stores' going price, less any bulk discount: " + paid + "p for " + k);
            ok.that(stock(level, id, s -> s.is(Items.IRON_PICKAXE)) == 8, "nothing conjured nor carried off: the picks are on the stores' shelves, bonded to it");
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ it02 a miner buys an iron pick at the store

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "it02_miner_buys_iron_pick")
    public static void it02_miner_buys_iron_pick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9802000;
        List<VillageFolkEntity> folk = town(helper, level, x, 200, Villages.Age.STONE, StationTask.SHOP, StationTask.MINE, StationTask.FARM, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        VillageFolkEntity miner = folk.get(1);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            stores(level, id, x, picks(Items.IRON_PICKAXE, 2));
            holding(miner, Items.STONE_PICKAXE);
            Business store = Enterprise.foundForTests(level, v, "generalstore", folk.get(0));
            helper.assertTrue(store != null, "a general store opened");
            store.stock.remove(Stockroom.key(new ItemStack(Items.IRON_PICKAXE)));
            Enterprise.stockForTests(store, new ItemStack(Items.IRON_PICKAXE), 2, 600);    // the two on the shelf are the store's, bought earlier
            ok.that(ShopKit.needForTests(level, id, StationTask.MINE) == 3, "a Stone Age miner's work wants an iron pick");
            int purse0 = miner.purse();
            long till0 = store.till + store.account, rev0 = store.allTime.revenue, lot0 = held(store, Items.IRON_PICKAXE);
            ItemStack got = ShopKit.buyUpForTests(level, miner);
            int purse1 = miner.purse();
            long till1 = store.till + store.account, rev1 = store.allTime.revenue, lot1 = held(store, Items.IRON_PICKAXE);
            Kit.log("it02 bought " + got + "; purse " + purse0 + " -> " + purse1 + ", the store's till " + till0 + " -> " + till1 + ", revenue " + rev0 + " -> " + rev1
                + ", its picks " + lot0 + " -> " + lot1 + "; in hand " + miner.getMainHandItem() + "; stone picks in the stores " + stock(level, id, s -> s.is(Items.STONE_PICKAXE)));
            ok.that(got.is(Items.IRON_PICKAXE), "it bought an iron pick: " + got);
            ok.that(purse1 < purse0, "its purse paid: " + purse0 + " -> " + purse1);
            ok.that(till1 > till0 && rev1 > rev0, "the store's sale, into its till: " + till0 + " -> " + till1);
            ok.that(lot1 == lot0 - 1, "off the store's shelf: " + lot0 + " -> " + lot1);
            ok.that(miner.getMainHandItem().is(Items.IRON_PICKAXE), "the iron pick in its hand: " + miner.getMainHandItem());
            ok.that(miner.countCarried(s -> s.is(Items.STONE_PICKAXE)) == 0 && stock(level, id, s -> s.is(Items.STONE_PICKAXE)) == 1, "its stone pick handed in for the rack");
            ok.that(miner.getMainHandItem().isCorrectToolForDrops(Blocks.GOLD_ORE.defaultBlockState()), "and it breaks gold ore, which the stone one did not");
            for (int i = 0; i < 30 && miner.getMainHandItem().getDamageValue() == 0; i++) miner.damageHeldTool();
            ok.that(miner.getMainHandItem().is(Items.IRON_PICKAXE) && miner.getMainHandItem().getDamageValue() > 0, "worn by the work: " + miner.getMainHandItem().getDamageValue());
            ItemStack again = ShopKit.buyUpForTests(level, miner);
            ok.that(again.isEmpty(), "with an iron pick it buys no other: " + again);
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ it03 the town's own counter

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "it03_state_shop_draws_free")
    public static void it03_state_shop_draws_free(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9804000;
        List<VillageFolkEntity> folk = town(helper, level, x, 200, Villages.Age.IRON, StationTask.SHOP, StationTask.MINE, StationTask.FARM, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        VillageFolkEntity miner = folk.get(1);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            stores(level, id, x, picks(Items.IRON_PICKAXE, 6));
            holding(miner, Items.STONE_PICKAXE);
            Business shop = Businesses.openForTests(level, id, Business.Type.SHOP, Kit.surface(level, x + 4, Z));
            shop.owners.clear();
            shop.owners.add(new Business.Stake(Business.Holder.TOWN, null, "the town", Business.WHOLE));   // in the town's hands
            ok.that(shop.town(), "the shop is the town's own");
            long town0 = townPence(id), shopTill0 = shop.till, shopBought0 = shop.allTime.bought;
            List<String> placed = StockKeeper.takeStock(level, v, true);
            long town1 = townPence(id);
            Kit.log("it03 the stock keeper's orders: " + placed + "; the town's coin " + town0 + " -> " + town1);
            boolean pickOrdered = false;
            for (String o : placed) if (o.contains("iron pickaxe") && o.contains("storehouse")) pickOrdered = true;
            ok.that(pickOrdered, "the town's shop draws the iron pick the miner wants from the storehouse: " + placed);
            ok.that(town1 == town0 && shop.till == shopTill0 && shop.allTime.bought == shopBought0, "drawn on the town's account: no coin moved, nothing bought");
            int purse0 = miner.purse();
            long rev0 = shop.allTime.revenue;
            int stores0 = stock(level, id, s -> s.is(Items.IRON_PICKAXE));
            ItemStack got = ShopKit.buyUpForTests(level, miner);
            int purse1 = miner.purse();
            long town2 = townPence(id);
            Kit.log("it03 bought " + got + " at the town's counter: purse " + purse0 + " -> " + purse1 + ", the town's coin " + town1 + " -> " + town2
                + ", the shop's till " + shopTill0 + " -> " + shop.till + ", its revenue " + rev0 + " -> " + shop.allTime.revenue);
            ok.that(got.is(Items.IRON_PICKAXE), "the miner bought an iron pick at the town's counter: " + got);
            ok.that(purse1 < purse0, "its purse paid: " + purse0 + " -> " + purse1);
            ok.that(town2 - town1 == (purse0 - purse1) * 100L, "the sale is the town's: its coin up by what the purse paid, " + (town2 - town1) + "p");
            ok.that(shop.till == shopTill0 && shop.allTime.bought == shopBought0, "nothing into a till of the shop's own, nothing bought on its books");
            ok.that(shop.allTime.revenue > rev0, "the sale booked as the town shop's takings: " + rev0 + " -> " + shop.allTime.revenue);
            ok.that(stock(level, id, s -> s.is(Items.IRON_PICKAXE)) == stores0 - 1, "out of the stores' own picks");
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ it04 none in the stores: asked for, made, bought

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "it04_none_asks_smith")
    public static void it04_none_asks_smith(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9806000;
        List<VillageFolkEntity> folk = town(helper, level, x, 200, Villages.Age.IRON, StationTask.SHOP, StationTask.MINE, StationTask.MINE, StationTask.SMITH);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        VillageFolkEntity smith = folk.get(3);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            stores(level, id, x, new ItemStack(Items.OAK_PLANKS, 32));
            holding(folk.get(1), Items.STONE_PICKAXE);
            holding(folk.get(2), Items.STONE_PICKAXE);
            Business store = Enterprise.foundForTests(level, v, "generalstore", folk.get(0));
            helper.assertTrue(store != null, "a general store opened");
            Businesses.fundForTests(id, store, 8000);
            long till0 = store.till;
            Enterprise.stockUpForTests(level, id, store);
            int asked = ShopKit.asked(id, Items.IRON_PICKAXE);
            Kit.log("it04 no picks in the stores: the store's picks " + held(store, Items.IRON_PICKAXE) + ", till " + till0 + " -> " + store.till + ", asked " + asked
                + " by " + ShopKit.askedBy(id, Items.IRON_PICKAXE) + ", wanted " + InputWants.line(id) + "; short: " + Enterprise.recordForTests(id, store).getString("short"));
            ok.that(held(store, Items.IRON_PICKAXE) == 0 && store.till == till0, "nothing bought, nothing paid: none to be had");
            ok.that(stock(level, id, s -> s.is(Items.IRON_PICKAXE)) == 0, "nothing conjured: no iron pick anywhere in the stores");
            ok.that(asked >= 1 && store.name.equals(ShopKit.askedBy(id, Items.IRON_PICKAXE)), "the store asked for them: " + asked);
            ok.that(InputWants.wanted(id, Items.IRON_PICKAXE) >= 1, "and the word is down as wanted: " + InputWants.line(id));
            // The smith, with the stores' iron, makes them up out of real bars.
            stores(level, id, x, new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.STICK, 32),
                new ItemStack(Items.BOW), new ItemStack(Items.BOW), new ItemStack(Items.BOW), new ItemStack(Items.BOW));
            smith.tradeXpForTests(StationTask.SMITH, 20000);
            int iron0 = stock(level, id, s -> s.is(Items.IRON_INGOT));
            List<String> made = new ArrayList<>();
            for (int i = 0; i < 12 && ShopKit.asked(id, Items.IRON_PICKAXE) > 0
                && com.jrpetty.mcassistant.entity.Budget.spare(level, id, new ItemStack(Items.IRON_PICKAXE)) < ShopKit.asked(id, Items.IRON_PICKAXE); i++) {
                made.add(String.valueOf(Crafts.smithForTests(level, v, smith)));
            }
            int picksMade = stock(level, id, s -> s.is(Items.IRON_PICKAXE)), iron1 = stock(level, id, s -> s.is(Items.IRON_INGOT));
            Kit.log("it04 the smith " + made + "; iron picks in the stores " + picksMade + ", iron " + iron0 + " -> " + iron1);
            ok.that(picksMade >= 1, "the smith made iron picks: " + picksMade);
            ok.that(iron0 - iron1 >= 3 * picksMade, "of the stores' own iron, three bars a pick: " + iron0 + " -> " + iron1);
            long till1 = store.till;
            Enterprise.stockUpForTests(level, id, store);
            Kit.log("it04 the next morning: the store's picks " + held(store, Items.IRON_PICKAXE) + ", till " + till1 + " -> " + store.till + ", still asked " + ShopKit.asked(id, Items.IRON_PICKAXE));
            ok.that(held(store, Items.IRON_PICKAXE) >= 1 && store.till < till1, "the store bought what the smith made: " + held(store, Items.IRON_PICKAXE));
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ it05 the diamond pick

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "it05_diamond_pick")
    public static void it05_diamond_pick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9808000;
        List<VillageFolkEntity> folk = town(helper, level, x, 900, Villages.Age.DIAMOND, StationTask.SHOP, StationTask.MINE, StationTask.FARM, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        VillageFolkEntity miner = folk.get(1);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            stores(level, id, x, new ItemStack(Items.OAK_PLANKS, 32));
            holding(miner, Items.IRON_PICKAXE);
            ok.that(ShopKit.needForTests(level, id, StationTask.MINE) == 4, "a Diamond Age miner's work wants a diamond pick (the gate's obsidian)");
            Business store = Enterprise.foundForTests(level, v, "generalstore", folk.get(0));
            helper.assertTrue(store != null, "a general store opened");
            Businesses.fundForTests(id, store, 25000);
            Map<String, Integer> wants = ShopKit.wantsForTests(level, id);
            Enterprise.stockUpForTests(level, id, store);
            int asked = ShopKit.asked(id, Items.DIAMOND_PICKAXE);
            Kit.log("it05 wants " + wants + "; none in the stores: the store's diamond picks " + held(store, Items.DIAMOND_PICKAXE) + ", asked " + asked);
            ok.that(wants.getOrDefault("minecraft:diamond_pickaxe", 0) >= 1, "the miner wants a diamond pick and can pay: " + wants);
            ok.that(held(store, Items.DIAMOND_PICKAXE) == 0 && asked >= 1, "none to be had: the store asks for one, " + asked);
            ok.that(stock(level, id, s -> s.is(Items.DIAMOND_PICKAXE)) == 0, "nothing conjured");
            // The smith's diamond picks in the stores (two, past the rack's spare). At a price it could never sell them on at (over
            // what the counter asks and the most a firm may ask over it), the store leaves them on the stores' shelves.
            stores(level, id, x, concat(picks(Items.DIAMOND_PICKAXE, 3), new ItemStack(Items.OAK_PLANKS, 32)));
            ItemStack dp = new ItemStack(Items.DIAMOND_PICKAXE);
            double going = Math.min(Market.askEach(level, id, dp), Purchases.priceEach(level, id, dp, null));
            Businesses.storesPriceForTests(dp, going * 2.0);
            long tillDear = store.till;
            Enterprise.stockUpForTests(level, id, store);
            Kit.log(String.format(java.util.Locale.ROOT, "it05 the stores asking %.2fc for a diamond pick the counter sells at %.2fc: the store's %d, till %d -> %d",
                going * 2.0, going, held(store, Items.DIAMOND_PICKAXE), tillDear, store.till));
            ok.that(held(store, Items.DIAMOND_PICKAXE) == 0 && store.till == tillDear, "too dear to sell on at a profit: not bought");
            // At the stores' going price, it stocks them.
            Businesses.storesPriceForTests(dp, going * 0.9);
            long till0 = store.till;
            Enterprise.stockUpForTests(level, id, store);
            long lot = held(store, Items.DIAMOND_PICKAXE);
            Kit.log("it05 with the smith's diamond picks in the stores: the store's " + lot + ", till " + till0 + " -> " + store.till + ", still asked " + ShopKit.asked(id, Items.DIAMOND_PICKAXE));
            if (lot < 1) Kit.log("it05 why not: the stores can spare " + com.jrpetty.mcassistant.entity.Budget.spare(level, id, new ItemStack(Items.DIAMOND_PICKAXE))
                + "; targets " + Enterprise.recordForTests(id, store).getCompound("targets") + "; an order of one: "
                + Businesses.order(level, id, store, new ItemStack(Items.DIAMOND_PICKAXE), 1, true).words() + "; held " + held(store, Items.DIAMOND_PICKAXE));
            ok.that(lot >= 1 && store.till < till0, "the store bought a diamond pick of the stores: " + lot);
            ok.that(ShopKit.asked(id, Items.DIAMOND_PICKAXE) == 0, "its ask met");
            // The rest of the stores' own picks sold to the store too, so the miner's choice is the store's (as it would be once
            // the rack's spare goes out).
            int own = (int) ShopKit.marketOwnForTests(level, id, Items.DIAMOND_PICKAXE);
            if (own > 0) Enterprise.stockForTests(store, new ItemStack(Items.DIAMOND_PICKAXE), own, 4000);
            int purse0 = miner.purse();
            long sTill0 = store.till + store.account, lot0 = held(store, Items.DIAMOND_PICKAXE);
            ItemStack got = ShopKit.buyUpForTests(level, miner);
            Kit.log("it05 bought " + got + ": purse " + purse0 + " -> " + miner.purse() + ", the store's till " + sTill0 + " -> " + (store.till + store.account)
                + ", its picks " + lot0 + " -> " + held(store, Items.DIAMOND_PICKAXE) + "; in hand " + miner.getMainHandItem());
            ok.that(got.is(Items.DIAMOND_PICKAXE) && miner.getMainHandItem().is(Items.DIAMOND_PICKAXE), "the miner bought the diamond pick and works with it: " + got);
            ok.that(miner.purse() < purse0 && store.till + store.account > sTill0, "its purse to the store's till: " + purse0 + " -> " + miner.purse());
            ok.that(held(store, Items.DIAMOND_PICKAXE) == lot0 - 1, "off the store's shelf");
            ok.that(miner.countCarried(s -> s.is(Items.IRON_PICKAXE)) == 0, "its iron pick handed in for the rack");
            Businesses.storesPriceForTests(dp, null);
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }
}
