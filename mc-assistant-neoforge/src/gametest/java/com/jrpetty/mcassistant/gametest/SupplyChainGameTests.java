package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.MineGround;
import com.jrpetty.mcassistant.entity.MineLevels;
import com.jrpetty.mcassistant.entity.MineSites;
import com.jrpetty.mcassistant.entity.MineWorks;
import com.jrpetty.mcassistant.entity.SmelterFuel;
import com.jrpetty.mcassistant.entity.StoreRoom;
import com.jrpetty.mcassistant.entity.SupplyLean;
import com.jrpetty.mcassistant.entity.ToolTrade;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.TownMine;
import com.jrpetty.mcassistant.entity.TradeBook;
import com.jrpetty.mcassistant.entity.TradeTalks;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Cafe;
import com.jrpetty.mcassistant.entity.Crafts;
import com.jrpetty.mcassistant.entity.CropPlan;
import com.jrpetty.mcassistant.entity.Drover;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.FirmTrades;
import com.jrpetty.mcassistant.entity.InputWants;
import com.jrpetty.mcassistant.entity.Job;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.PriceIndex;
import com.jrpetty.mcassistant.entity.Purchases;
import com.jrpetty.mcassistant.entity.Stockroom;
import com.jrpetty.mcassistant.entity.Values;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkZone;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [supply] The town's supply chains: the fields sown by what pays, the makings a firm wants reaching the producers who can
 * get them (honeycomb, string, hides), and the town's own makers stepping back from a trade a firm of its folk has taken
 * up; and a household that tires of roots and buys a loaf.
 *
 * <p>Each on its own ground, x 3100000 to 3199999 (2000 apart), z 90000, in a batch of its own.
 *
 * <p>[econ32] And the chains from source to use (sc01 to sc06, x 6,600,000 to 6,620,000): a smelter with ore and no fuel
 * fetches the stores' logs and smelts (SmelterFuel); a town whose picks are gone and that has no iron buys iron tools from a
 * town whose smith made some to sell (ToolTrade); a mine worked out to the eighth ring of its ground opens a new mine
 * (MineSites); a level gone barren is worked out (MineLevels.barren); a hungry town wants more farmers; stores filling up get
 * another chest before they are full (StoreRoom).
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SupplyChainGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 90000;

    // ============================================================ the ground

    /** A town of so many folk at their trades, every purse set to {@code purse}; the market at work and open, the Stone Age. */
    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int purse, StationTask... trades) {
        Kit.reset(level);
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
        Villages.ageForTests(id, Villages.Age.STONE);
        Ledger.addCoins(id, 300);
        MarketMaker.openForTests(level, Villages.get(id));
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

    // ============================================================ sc2_01 the fields follow the price

    /**
     * A farmer's fields, three in four of them potatoes, cut and sown back harvest after harvest: with wheat dear (a bakery's
     * call has run it to two and a half times its usual) and potatoes in a glut, the town's plan gives wheat the most ground,
     * and the field turns over to wheat a harvest at a time; with the prices the other way round, it turns back. Never a crop
     * lost for good: each keeps a tenth of the ground in the plan.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_01_crops_follow_price")
    public static void sc2_01_crops_follow_price(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3102000;
        List<VillageFolkEntity> folk = town(helper, level, x, 10, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity farmer = folk.get(0);
        UUID id = farmer.ownerId();
        Kit.Expect ok = new Kit.Expect();
        java.util.function.BiFunction<Double, Double, Double> run = (wheat, roots) -> {
            CropPlan.resetForTests();
            PriceIndex.setForTests(id, new ItemStack(Items.WHEAT), wheat);
            for (Item it : new Item[]{ Items.POTATO, Items.CARROT, Items.BEETROOT }) PriceIndex.setForTests(id, new ItemStack(it), roots);
            Map<Item, Double> plan = CropPlan.plan(level, id);
            Kit.log("sc2_01 wheat x" + wheat + ", roots x" + roots + ": the plan " + CropPlan.line(level, id));
            // A field of forty: thirty potatoes, ten wheat; four hundred harvests, a block at a time.
            List<Item> field = new ArrayList<>();
            for (int i = 0; i < 40; i++) field.add(i < 30 ? Items.POTATO : Items.WHEAT_SEEDS);
            Random r = new Random(7);
            for (int h = 0; h < 400; h++) {
                int i = r.nextInt(field.size());
                field.set(i, CropPlan.sowBack(farmer, field.get(i), it -> true, it -> true));
            }
            int wheatNow = 0;
            for (Item it : field) if (it == Items.WHEAT_SEEDS) wheatNow++;
            Kit.log("sc2_01 the field after 400 harvests: wheat " + wheatNow + " of 40; plan wheat " + Math.round(plan.getOrDefault(Items.WHEAT_SEEDS, 0.0) * 100) + "%");
            for (Map.Entry<Item, Double> e : plan.entrySet()) ok.that(e.getValue() >= 0.099, "every crop keeps a tenth of the ground: " + e);
            return wheatNow / 40.0;
        };
        double dear = run.apply(2.5, 0.5);
        ok.that(dear >= 0.45, "wheat dear and roots in a glut: the field turned over to wheat (" + Math.round(dear * 100) + "%, from 25%)");
        double cheap = run.apply(0.5, 2.0);
        ok.that(cheap <= 0.2, "wheat cheap and roots dear: the field went to roots (" + Math.round(cheap * 100) + "% wheat)");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ sc2_25 a city's bread

    /**
     * [bread441] The same bakery, with the same four loaves, in a town of a hundred: one firm cannot feed it, so the town's cook bakes as
     * well, in bigger batches, and means to keep twice what a village's would.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_25_city_bread")
    public static void sc2_25_city_bread(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3878000;
        List<VillageFolkEntity> folk = town(helper, level, x, 20, StationTask.COOK, StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity cook = folk.get(0);
        UUID id = cook.ownerId();
        Villages.Village v = Villages.get(id);
        stores(level, id, x, new ItemStack(Items.WHEAT, 64), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.BREAD, 4));
        Kit.Expect ok = new Kit.Expect();
        Business bakery = Enterprise.foundForTests(level, v, "baker", folk.get(1));
        helper.assertTrue(bakery != null, "a bakery opened");
        Business.Lot lot = new Business.Lot();
        lot.qty = 4;
        lot.cost = 400;
        bakery.stock.put("minecraft:bread", lot);
        FirmTrades.offForTests(false);
        ok.that(FirmTrades.leftTo(level, id, "minecraft:bread"), "a village leaves its bread to the bakery");
        int village = com.jrpetty.mcassistant.entity.Stockroom.target(level, id, new ItemStack(Items.BREAD));
        while (Villages.headcount(id) < 100) Villages.recordBirth(id);
        FirmTrades.offForTests(false);
        ok.that(!FirmTrades.leftTo(level, id, "minecraft:bread"), "a town of a hundred with four loaves does not");
        int city = com.jrpetty.mcassistant.entity.Stockroom.target(level, id, new ItemStack(Items.BREAD));
        int before = stock(level, id, s -> s.is(Items.BREAD));
        List<String> made = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String m = Cafe.cook(level, v, cook);
            if (m != null) made.add(m);
        }
        int after = stock(level, id, s -> s.is(Items.BREAD));
        Kit.log("sc2_25 bread kept by: a village's cook " + village + ", a town of a hundred's " + city + "; made " + made + "; bread " + before + " -> " + after);
        ok.that(city == 2 * village, "twice as much kept by: " + village + " -> " + city);
        ok.that(after >= before + 4, "and the cook bakes: " + before + " -> " + after);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ sc2_26 one count of the stores

    /**
     * [lag442] A stretch of work paid for on one count of the stores: what it takes, makes and puts back is right in the count all the way
     * through, and at the end the chests say the same; a thing gone from the chests behind its back is not paid for.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_26_one_count")
    public static void sc2_26_one_count(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3886000;
        List<VillageFolkEntity> folk = town(helper, level, x, 20, StationTask.FARM, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.IRON);                            // (in the Stone Age its plain stone is kept back for the next)
        stores(level, id, x, new ItemStack(Items.STONE_BRICKS, 3), new ItemStack(Items.STONE, 64), new ItemStack(Items.COBBLESTONE, 64),
            new ItemStack(Items.OAK_PLANKS, 6), new ItemStack(Items.BIRCH_FENCE, 3));
        Kit.Expect ok = new Kit.Expect();
        int[] paid = new int[3];
        Item[] kinds = { Items.STONE_BRICKS, Items.STONE, Items.COBBLESTONE, Items.OAK_PLANKS, Items.BIRCH_FENCE };
        com.jrpetty.mcassistant.entity.Market.countingForTests(() -> {
            for (int i = 0; i < 9; i++) if (com.jrpetty.mcassistant.entity.Masonry.take(level, v, net.minecraft.world.level.block.Blocks.STONE_BRICKS)) paid[0]++;
            for (int i = 0; i < 4; i++) {
                if (com.jrpetty.mcassistant.entity.TownWood.pay(level, v, net.minecraft.world.level.block.Blocks.SPRUCE_FENCE.defaultBlockState(), "a test") != null) paid[1]++;
            }
            for (Item it : kinds) {
                int kept = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, it), there = stock(level, id, s -> s.is(it));
                ok.that(kept == there, "the count of " + it + ": " + kept + ", and in the chests " + there);
            }
            for (BlockPos at : Villages.storeChests(level, id)) {                     // somebody else takes the planks out by hand
                if (!(level.getBlockEntity(at) instanceof net.minecraft.world.Container c)) continue;
                for (int i = 0; i < c.getContainerSize(); i++) if (com.jrpetty.mcassistant.entity.TownWood.of(c.getItem(i).getItem()) != null) c.setItem(i, ItemStack.EMPTY);
            }
            if (com.jrpetty.mcassistant.entity.Masonry.take(level, v, net.minecraft.world.level.block.Blocks.OAK_PLANKS)) paid[2]++;
            return null;
        });
        Kit.log("sc2_26 on one count: " + paid[0] + " stone bricks of 9, " + paid[1] + " fences of 4; the wood gone, " + paid[2] + " planks");
        ok.that(paid[0] == 9 && paid[1] == 3, "each paid for that there was: " + paid[0] + " bricks, " + paid[1] + " fences");
        ok.that(paid[2] == 0, "and nothing paid for with what is not there");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ sc2_02 the town leaves the baking to the bakery

    /**
     * The café's cook, with wheat in the stores, bakes the town's bread; once a bakery of the town's own folk is baking (bread
     * on its shelf), the cook bakes none for the counter and the wheat is left for the bakery to buy; the idle hands' baking
     * stands down too. A bakery that has let its trade go (none held and none made for two days) and the cook bakes again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_02_steps_back_bread")
    public static void sc2_02_steps_back_bread(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3104000;
        List<VillageFolkEntity> folk = town(helper, level, x, 20, StationTask.COOK, StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity cook = folk.get(0);
        UUID id = cook.ownerId();
        Villages.Village v = Villages.get(id);
        stores(level, id, x, new ItemStack(Items.WHEAT, 30), new ItemStack(Items.CRAFTING_TABLE));
        Kit.Expect ok = new Kit.Expect();
        String first = Cafe.cook(level, v, cook);
        int bread = stock(level, id, s -> s.is(Items.BREAD));
        Kit.log("sc2_02 no bakery: the cook " + first + "; bread " + bread);
        ok.that(bread >= 1, "with no bakery the town's cook bakes the bread: " + bread);
        Business bakery = Enterprise.foundForTests(level, v, "baker", folk.get(1));
        helper.assertTrue(bakery != null, "a bakery opened");
        Business.Lot lot = new Business.Lot();
        lot.qty = 4;
        lot.cost = 400;
        bakery.stock.put("minecraft:bread", lot);
        FirmTrades.offForTests(false);                                          // (the look at the firms' trades afresh)
        ok.that(FirmTrades.leftTo(level, id, "minecraft:bread"), "bread is the bakery's trade now");
        int wheatBefore = stock(level, id, s -> s.is(Items.WHEAT));
        List<String> made = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String m = Cafe.cook(level, v, cook);
            if (m != null) made.add(m);
        }
        int breadAfter = stock(level, id, s -> s.is(Items.BREAD));
        int wheatAfter = stock(level, id, s -> s.is(Items.WHEAT));
        Kit.log("sc2_02 with the bakery baking: the cook " + made + "; bread " + bread + " -> " + breadAfter + ", wheat " + wheatBefore + " -> " + wheatAfter);
        ok.that(breadAfter == bread && wheatAfter == wheatBefore, "the cook baked none for the counter: bread " + bread + " -> " + breadAfter
            + ", wheat " + wheatBefore + " -> " + wheatAfter);
        bakery.stock.remove("minecraft:bread");
        bakery.days.clear();
        FirmTrades.offForTests(false);
        ok.that(!FirmTrades.leftTo(level, id, "minecraft:bread"), "a bakery with no bread and none made: the trade is the town's again");
        Cafe.cook(level, v, cook);
        int breadLast = stock(level, id, s -> s.is(Items.BREAD));
        ok.that(breadLast > breadAfter, "and the cook bakes again: " + breadAfter + " -> " + breadLast);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ sc2_03 comb when the chandler wants it

    /**
     * A beekeeper at a full hive, shears and bottles to hand, comb in the stores and honey dear: it bottles the honey. The
     * town's trades short of honeycomb (a chandler with no comb for its candles): at the next full hive it takes the comb.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "sc2_03_comb_on_demand")
    public static void sc2_03_comb_on_demand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3106000;
        List<VillageFolkEntity> folk = town(helper, level, x, 20, StationTask.BEEKEEP, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity k = folk.get(0);
        UUID id = k.ownerId();
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(5, () -> {
            stores(level, id, x, new ItemStack(Items.GLASS_BOTTLE, 8), new ItemStack(Items.HONEYCOMB, 5));
            k.insertItem(new ItemStack(Items.SHEARS));
            PriceIndex.setForTests(id, new ItemStack(Items.HONEY_BOTTLE), 3.0);   // the café's honey dear,
            PriceIndex.setForTests(id, new ItemStack(Items.HONEYCOMB), 0.5);      // the comb cheap
            BlockPos meadow = Kit.surface(level, x + 16, Z - 16);
            k.assignPlot(WorkZone.around(meadow, 6, WorkZone.DEFAULT_DEPTH), "Meadow");
            BlockPos hive = meadow.offset(2, 0, 2);
            level.setBlock(hive, Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL, BeehiveBlock.MAX_HONEY_LEVELS), 3);
            for (int i = 0; i < 2; i++) {
                Bee b = EntityType.BEE.create(level);
                if (b == null) continue;
                b.moveTo(meadow.getX() + 0.5, meadow.getY() + 2, meadow.getZ() + 0.5, 0, 0);
                b.setPersistenceRequired();
                level.addFreshEntity(b);
            }
            Kit.Expect ok = new Kit.Expect();
            int honey0 = stock(level, id, s -> s.is(Items.HONEY_BOTTLE)), comb0 = stock(level, id, s -> s.is(Items.HONEYCOMB));
            String a = Crafts.beekeepForTests(level, v, k);
            int honey1 = stock(level, id, s -> s.is(Items.HONEY_BOTTLE)), comb1 = stock(level, id, s -> s.is(Items.HONEYCOMB));
            Kit.log("sc2_03 nobody wanting comb: '" + a + "'; honey " + honey0 + " -> " + honey1 + ", comb " + comb0 + " -> " + comb1);
            ok.that(honey1 == honey0 + 1 && comb1 == comb0, "with honey dear and nobody short of comb, the honey bottled");
            InputWants.wantForTests(id, Items.HONEYCOMB, 12);
            level.setBlock(hive, level.getBlockState(hive).setValue(BeehiveBlock.HONEY_LEVEL, BeehiveBlock.MAX_HONEY_LEVELS), 3);
            String b = Crafts.beekeepForTests(level, v, k);
            int honey2 = stock(level, id, s -> s.is(Items.HONEY_BOTTLE)), comb2 = stock(level, id, s -> s.is(Items.HONEYCOMB));
            Kit.log("sc2_03 the chandler short of comb (" + InputWants.line(id) + "): '" + b + "'; honey " + honey1 + " -> " + honey2 + ", comb " + comb1 + " -> " + comb2);
            ok.that(comb2 == comb1 + 3 && honey2 == honey1, "the town short of comb: the comb taken (" + comb1 + " -> " + comb2 + ")");
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ sc2_04 string when it is wanted

    /**
     * A tailor with wool in the stores and six string (as much as the smith's bows want) spins none; with the town's trades
     * short of string (a chandler's wicks), it spins a lock of wool into four.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_04_string_on_demand")
    public static void sc2_04_string_on_demand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3108000;
        List<VillageFolkEntity> folk = town(helper, level, x, 20, StationTask.TAILOR, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity t = folk.get(0);
        UUID id = t.ownerId();
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(5, () -> {
            stores(level, id, x, new ItemStack(Items.WHITE_WOOL, 16), new ItemStack(Items.STRING, 6), new ItemStack(Items.WHITE_BED), new ItemStack(Items.WHITE_BED),
                new ItemStack(Items.WHITE_BED), new ItemStack(Items.WHITE_BED), new ItemStack(Items.LOOM));
            Kit.Expect ok = new Kit.Expect();
            int s0 = stock(level, id, s -> s.is(Items.STRING));
            String a = Crafts.tailorForTests(level, v, t);
            int s1 = stock(level, id, s -> s.is(Items.STRING));
            Kit.log("sc2_04 nobody short of string: '" + a + "'; string " + s0 + " -> " + s1);
            ok.that(s1 <= s0, "six string in the stores and nobody short: none spun (" + s0 + " -> " + s1 + ")");
            InputWants.wantForTests(id, Items.STRING, 8);
            String b = Crafts.tailorForTests(level, v, t);
            int s2 = stock(level, id, s -> s.is(Items.STRING));
            Kit.log("sc2_04 the town short of string (" + InputWants.line(id) + "): '" + b + "'; string " + s1 + " -> " + s2);
            ok.that(s2 == s1 + 4, "the town short of string: a lock of wool spun into four (" + s1 + " -> " + s2 + ")");
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ sc2_05 hides when they are wanted

    /**
     * A rancher's pen of three cows (within the herd it keeps) culls none; with the town's trades short of leather (a
     * clothier with nothing to cut), it culls a cow past a breeding pair for its hide, and never below the pair.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_05_hides_on_demand")
    public static void sc2_05_hides_on_demand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3110000;
        List<VillageFolkEntity> folk = town(helper, level, x, 20, StationTask.RANCH, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity rancher = folk.get(0);
        UUID id = rancher.ownerId();
        BlockPos pen = Kit.surface(level, x + 14, Z + 14);
        helper.runAtTickTime(5, () -> {
            stores(level, id, x, new ItemStack(Items.WHEAT, 16));
            rancher.assignPlot(WorkZone.around(pen, 6, WorkZone.DEFAULT_DEPTH), "the pen");
            rancher.setJob(StationTask.RANCH);
            rancher.insertItem(new ItemStack(Items.IRON_SWORD));
            rancher.moveTo(pen.getX() + 0.5, pen.getY(), pen.getZ() + 0.5, 0.0F, 0.0F);
            for (int i = 0; i < 3; i++) {
                Animal a = EntityType.COW.create(level);
                if (a == null) continue;
                a.moveTo(pen.getX() + 0.5 + i - 1, pen.getY(), pen.getZ() + 1.5, 0.0F, 0.0F);
                a.setPersistenceRequired();
                a.addTag(Drover.HERD);
                level.addFreshEntity(a);
            }
        });
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            boolean a = rancher.cullForTests();
            Kit.log("sc2_05 nobody short of leather: cull " + a + ", job " + rancher.peekJob());
            ok.that(!a, "three cows, within the herd, nobody short of leather: none culled");
            rancher.clearQueue();
            InputWants.wantForTests(id, Items.LEATHER, 4);
            boolean b = rancher.cullForTests();
            Job j = rancher.peekJob();
            Kit.log("sc2_05 the town short of leather (" + InputWants.line(id) + "): cull " + b + ", job " + j);
            ok.that(b && j != null && j.type() == Job.Type.HUNT && "cow".equals(j.arg()), "the town short of leather: a cow culled for its hide (" + j + ")");
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ sc2_06 the smith leaves the tools to the toolshop

    /**
     * The town's smith, iron in the stores and no picks, forges the miners' iron pick; with a toolshop of the town's own folk
     * selling iron picks, it forges none (and turns to the rest of its work), and a miner's pick is the toolshop's to sell.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_06_steps_back_tools")
    public static void sc2_06_steps_back_tools(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3112000;
        List<VillageFolkEntity> folk = town(helper, level, x, 30, StationTask.SMITH, StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM,
            StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity smith = folk.get(0);
        UUID id = smith.ownerId();
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(5, () -> {
            Villages.ageForTests(id, Villages.Age.IRON);
            smith.tradeXpForTests(StationTask.SMITH, 20000);
            Predicate<ItemStack> pick = s -> s.is(Items.IRON_PICKAXE);
            Kit.Expect ok = new Kit.Expect();
            stores(level, id, x, new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.STICK, 32),   // [econ32] the age's iron in hand: no iron pick while it saves (Picks.ironFor)
                new ItemStack(Items.BOW), new ItemStack(Items.BOW), new ItemStack(Items.BOW), new ItemStack(Items.BOW));
            List<String> made = new ArrayList<>();
            for (int i = 0; i < 6 && stock(level, id, pick) == 0; i++) made.add(String.valueOf(Crafts.smithForTests(level, v, smith)));
            int picks = stock(level, id, pick);
            Kit.log("sc2_06 no toolshop: the smith " + made + "; iron picks " + picks);
            ok.that(picks >= 1, "with no toolshop, the town's smith forges the iron pick: " + picks);
            // A toolshop of the town's own folk, iron picks on its shelf.
            stores(level, id, x, new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.STICK, 32),   // [econ32] the age's iron in hand: no iron pick while it saves (Picks.ironFor)
                new ItemStack(Items.BOW), new ItemStack(Items.BOW), new ItemStack(Items.BOW), new ItemStack(Items.BOW));
            int picksBefore = stock(level, id, pick);
            // [econ32c] The founder with a smith's hand of its own. A founder without the skill must take the town's smith
            // on as its hand (Enterprise.skilledHand), and after some tests (Growth24's trade on credit ran just before it
            // each time it failed) the smith was not free to be taken on: no toolshop, one run in three. What this test is
            // about is the smith stepping back for a toolshop, not who can be hired into one.
            folk.get(1).tradeXpForTests(StationTask.SMITH, 20000);
            Business shop = Enterprise.foundForTests(level, v, "toolsmith", folk.get(1));
            if (shop == null) Kit.log("[VT] sc2_06 no toolshop opened: elder " + Villages.elder(id) + "; the founder " + folk.get(1).debugLine() + " | the smith " + smith.debugLine());
            helper.assertTrue(shop != null, "a toolshop opened");
            Business.Lot lot = new Business.Lot();
            lot.qty = 2;
            lot.cost = 1200;
            shop.stock.put(Stockroom.key(new ItemStack(Items.IRON_PICKAXE)), lot);
            FirmTrades.offForTests(false);
            ok.that(FirmTrades.leftTo(level, id, "minecraft:iron_pickaxe"), "the iron pick is the toolshop's trade");
            List<String> then = new ArrayList<>();
            for (int i = 0; i < 6; i++) then.add(String.valueOf(Crafts.smithForTests(level, v, smith)));
            int picksThen = stock(level, id, pick);
            Kit.log("sc2_06 with the toolshop selling picks: the smith " + then + "; iron picks in the stores " + picksBefore + " -> " + picksThen);
            ok.that(picksThen <= picksBefore, "the town's smith forged no iron pick for the counter: " + picksBefore + " -> " + picksThen);
            helper.assertTrue(ok.clean(), ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ sc2_07 a basket that tires of roots

    /**
     * A poor household choosing its meals from potatoes, baked potatoes and carrots at a glut's prices and the baker's bread at
     * twice the baked potato's: as the roots pall (raw, baked or carrot, they are all roots to it), it buys a loaf now and
     * then, though the bread costs more for the same bellyful.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_07_basket_tires_of_roots")
    public static void sc2_07_basket_tires_of_roots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3114000;
        List<VillageFolkEntity> folk = town(helper, level, x, 1, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        VillageFolkEntity poor = folk.get(0);
        UUID id = poor.ownerId();
        stores(level, id, x, new ItemStack(Items.POTATO, 64), new ItemStack(Items.BAKED_POTATO, 64), new ItemStack(Items.CARROT, 64), new ItemStack(Items.BREAD, 32));
        for (Item it : new Item[]{ Items.POTATO, Items.CARROT }) PriceIndex.setForTests(id, new ItemStack(it), 0.6);
        PriceIndex.setForTests(id, new ItemStack(Items.BREAD), 1.4);
        List<ItemStack> offer = List.of(new ItemStack(Items.POTATO), new ItemStack(Items.BAKED_POTATO), new ItemStack(Items.CARROT), new ItemStack(Items.BREAD));
        double breadP = Purchases.priceEach(level, id, new ItemStack(Items.BREAD), poor), bakedP = Purchases.priceEach(level, id, new ItemStack(Items.BAKED_POTATO), poor);
        StringBuilder picks = new StringBuilder();
        int bread = 0;
        for (int i = 0; i < 16; i++) {
            ItemStack a = Purchases.chooseFoodForTests(level, poor, offer);
            if (a.is(Items.BREAD)) bread++;
            picks.append(Stockroom.key(a).replace("minecraft:", "")).append(' ');
        }
        Kit.log(String.format(java.util.Locale.ROOT, "sc2_07 picks: %s| bread %.2fc, baked potato %.2fc, potato %.2fc, carrot %.2fc", picks, breadP, bakedP,
            Purchases.priceEach(level, id, new ItemStack(Items.POTATO), poor), Purchases.priceEach(level, id, new ItemStack(Items.CARROT), poor)));
        Kit.Expect ok = new Kit.Expect();
        ok.that(breadP > bakedP * 1.5, String.format(java.util.Locale.ROOT, "the bread dearer for the same bellyful: %.2fc against %.2fc", breadP, bakedP));
        ok.that(bread >= 2 && bread <= 10, "a loaf now and then among sixteen meals, the roots the most: " + bread + " loaves");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ sc2_08 a firm's loaves are its own

    /**
     * A bakery's four loaves on the town's shelves, bonded in its name: a folk helping itself to two at the stores buys them
     * of the bakery, at the bakery's price, into its till (it had been charged the market's ask, and the market kept the
     * money for the bakery's bread). Loaves of the market's own beside them, and a take of two is the market's.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sc2_08_bonded_loaves")
    public static void sc2_08_bonded_loaves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 3116000;
        List<VillageFolkEntity> folk = town(helper, level, x, 20, StationTask.COOK, StationTask.FARM, StationTask.FARM, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        stores(level, id, x, new ItemStack(Items.BREAD, 4));
        Business bakery = Enterprise.foundForTests(level, v, "baker", folk.get(0));
        helper.assertTrue(bakery != null, "a bakery opened");
        Business.Lot lot = new Business.Lot();
        lot.qty = 4;
        lot.cost = 400;
        bakery.stock.put("minecraft:bread", lot);
        VillageFolkEntity buyer = folk.get(2);
        Kit.Expect ok = new Kit.Expect();
        long till0 = bakery.till + bakery.account, rev0 = bakery.allTime.revenue;
        MarketMaker.takeForTests(level, v, buyer, null, com.jrpetty.mcassistant.entity.Accounts.Purpose.FOOD, s -> s.is(Items.BREAD), 2);
        long till1 = bakery.till + bakery.account, rev1 = bakery.allTime.revenue;
        Kit.log("sc2_08 two of the bakery's loaves taken: its lot " + lot.qty + ", its till and credit " + till0 + " -> " + till1 + ", revenue " + rev0 + " -> " + rev1
            + ", bread in the stores " + stock(level, id, s -> s.is(Items.BREAD)));
        ok.that(lot.qty == 2, "the two loaves were the bakery's: its lot 4 -> " + lot.qty);
        ok.that(rev1 > rev0 && till1 > till0, "the bakery's sale, into its till: revenue " + rev0 + " -> " + rev1 + ", till " + till0 + " -> " + till1);
        Crafts.storeForTests(level, v, new ItemStack(Items.BREAD, 3));            // three of the market's own beside them
        MarketMaker.takeForTests(level, v, buyer, null, com.jrpetty.mcassistant.entity.Accounts.Purpose.FOOD, s -> s.is(Items.BREAD), 2);
        Kit.log("sc2_08 two more taken with three of the market's own on the shelf: the bakery's lot " + lot.qty + ", revenue " + bakery.allTime.revenue);
        ok.that(lot.qty == 2 && bakery.allTime.revenue == rev1, "the market's own loaves were the market's to sell: the bakery's lot " + lot.qty);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ [econ32] the chains from source to use

    private static void clearStores(ServerLevel level, UUID v) {
        for (BlockPos p : Villages.storeChests(level, v)) {
            if (level.getBlockEntity(p) instanceof Container c) { c.clearContent(); c.setChanged(); }
        }
        Villages.forgetStock();
    }

    /**
     * A smelter with iron ore and nothing to burn, in an Iron Age town whose stores hold logs and no coal: it fetches logs
     * from the stores itself, and smelts its iron at the furnace beside it. The woodcutters' share leans up while the
     * town's fuel is low and its timber short.
     */
    @GameTest(template = "empty", timeoutTicks = 4000, batch = "sc01_smelter_fuel")
    public static void sc01_smelter_fuel(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SmelterFuel.resetForTests();
        SupplyLean.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6600000, 40, 4, StationTask.FARM);
        helper.assertTrue(folk.size() == 4, "the town");
        UUID v = folk.get(0).ownerId();
        VillageFolkEntity smelter = folk.get(0);
        smelter.setJob(StationTask.SMELT);
        Villages.ageForTests(v, Villages.Age.IRON);
        clearStores(level, v);
        for (int i = 0; i < 3; i++) Market.intoStoresForTests(level, v, new ItemStack(Items.OAK_LOG, 64));
        Villages.forgetStock();
        smelter.removeMatching(s -> AssistantEntity.SMELT_FUEL.test(s) || AssistantEntity.SMELTABLE_ORE.test(s), 999);
        smelter.insertItem(new ItemStack(Items.RAW_IRON, 4));
        helper.assertTrue(SmelterFuel.cold(smelter), "the smelter has its ore and nothing to burn");
        boolean fetched = SmelterFuel.fetch(smelter);
        int logs = smelter.countCarried(s -> s.is(net.minecraft.tags.ItemTags.LOGS));
        Kit.log("[VT] sc01 fetched " + fetched + ", logs in hand " + logs + ", tally " + java.util.Arrays.toString(SmelterFuel.tally(v)));
        helper.assertTrue(fetched && logs > 0, "logs fetched from the stores for the furnaces: " + logs);
        // Its forge: a furnace, its plot round it, and the smelt.
        BlockPos furnace = Kit.surface(level, 6600000 - 6, Z);
        level.setBlock(furnace, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(furnace, Blocks.FURNACE.defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, furnace);
        smelter.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(furnace, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "The Forge");
        smelter.moveTo(furnace.getX() + 1.5, furnace.getY(), furnace.getZ() + 0.5, 0.0F, 0.0F);
        smelter.clearQueue();
        smelter.enqueue(Job.smelt("iron", 4));
        // The shares: fuel low (no coal) and timber under the builders' keep once the logs are gone.
        clearStores(level, v);
        SupplyLean.weigh(level, v, true);
        double lean = SupplyLean.lean(v, StationTask.WOOD);
        Kit.log("[VT] sc01 the woodcutters' lean with no logs and no coal: " + lean + " (" + SupplyLean.why(v) + ")");
        helper.assertTrue(lean >= 2.0, "twice the woodcutters with no logs and the fuel low: " + lean);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            if (level.getDayTime() % 24000L > 9000L) level.setDayTime(1000);
            if (smelter.peekJob() == null && smelter.countCarried(SmelterFuel.IRON_ORE) > 0) smelter.enqueue(Job.smelt("iron", 4));
            if (smelter.distanceToSqr(furnace.getX() + 0.5, furnace.getY(), furnace.getZ() + 0.5) > 64)
                smelter.moveTo(furnace.getX() + 1.5, furnace.getY(), furnace.getZ() + 0.5, 0.0F, 0.0F);   // its forge's work, not the town's
            int bars = smelter.countCarried(s -> s.is(Items.IRON_INGOT));
            if (level.getBlockEntity(furnace) instanceof Container c) bars += c.getItem(2).is(Items.IRON_INGOT) ? c.getItem(2).getCount() : 0;
            if (bars < 1 && tick[0] < 3600) return false;
            Kit.log("[VT] sc01 after " + tick[0] + " ticks: " + bars + " iron bars; " + smelter.debugLine());
            helper.assertTrue(bars >= 1, "the iron smelted on the logs: " + bars);
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /**
     * [hot] A smelter with no ore and three hundred raw potatoes in the stores: left to its own round it fetches potatoes and
     * charcoal and bakes them, and the baked ones are the stores' in the end; bread and a baked potato give a better day's work
     * than a raw one; and a hand sent rations is sent the cooked food first.
     */
    @GameTest(template = "empty", timeoutTicks = 14500, batch = "hot01_potatoes_baked")
    public static void hot01_potatoes_baked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SmelterFuel.resetForTests();
        com.jrpetty.mcassistant.entity.HotFood.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 14224000, 40, 4, StationTask.FARM);
        helper.assertTrue(folk.size() == 4, "the town");
        level.setDayTime(24000L * 7 + 2100);
        UUID v = folk.get(0).ownerId();
        VillageFolkEntity smelter = folk.get(0);
        smelter.setJob(StationTask.SMELT);
        Villages.ageForTests(v, Villages.Age.IRON);
        clearStores(level, v);
        for (int i = 0; i < 5; i++) Market.intoStoresForTests(level, v, new ItemStack(Items.POTATO, 64));
        Market.intoStoresForTests(level, v, new ItemStack(Items.CHARCOAL, 64));
        Villages.forgetStock();
        int raw = AssistantEntity.foodQuality(new ItemStack(Items.POTATO)), baked = AssistantEntity.foodQuality(new ItemStack(Items.BAKED_POTATO));
        helper.assertTrue(baked >= 85 && AssistantEntity.foodQuality(new ItemStack(Items.BREAD)) == baked && raw < 60, "a cooked meal's pace: " + baked + " against " + raw);
        int waiting = com.jrpetty.mcassistant.entity.HotFood.waiting(level, v);
        helper.assertTrue(waiting > 8, "potatoes waiting to be baked: " + waiting);
        smelter.removeMatching(s -> true, 9999);
        BlockPos furnace = Kit.surface(level, 14224000 - 6, Z);
        level.setBlock(furnace, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(furnace, Blocks.FURNACE.defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, furnace);
        smelter.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(furnace, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "The Forge");
        smelter.moveTo(furnace.getX() + 1.5, furnace.getY(), furnace.getZ() + 0.5, 0.0F, 0.0F);
        smelter.clearQueue();
        final int[] tick = { 0 };
        final String[] last = { "" };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            if (level.getDayTime() % 24000L > 9000L) level.setDayTime(24000L * 7 + 2100);
            String now = smelter.peekJob() == null ? "-" : smelter.peekJob().type() + ":" + smelter.peekJob().arg();
            if (!now.equals(last[0])) Kit.log("[VT] [hot] hot01 at " + tick[0] + ": " + now + "; " + smelter.debugLine());
            last[0] = now;
            int hot = smelter.countCarried(s -> s.is(Items.BAKED_POTATO)), put = stock(level, v, s -> s.is(Items.BAKED_POTATO));
            if (put < 8 && tick[0] < 14000) return false;                          // (one whose break fell as the last were done had them in its pack at 10,500)
            Kit.log("[VT] [hot] hot01 after " + tick[0] + " ticks: " + put + " baked in the stores, " + hot + " in the smelter's pack, "
                + stock(level, v, s -> s.is(Items.POTATO)) + " raw left, charcoal " + stock(level, v, s -> s.is(Items.CHARCOAL)));
            helper.assertTrue(put >= 8, "the town's potatoes baked and put in its stores: " + put + " (" + hot + " in the pack)");
            VillageFolkEntity hand = folk.get(1);
            hand.removeMatching(s -> true, 9999);
            int got = com.jrpetty.mcassistant.entity.HotFood.rations(hand, hand.villageCentre(), s -> s.has(net.minecraft.core.component.DataComponents.FOOD), 6, 48);
            helper.assertTrue(got == 6 && hand.countCarried(s -> s.is(Items.BAKED_POTATO)) == 6, "rations of the cooked food: " + got);
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /**
     * [bank419] A smelter new to the trade and a row of three furnaces: thirty-two potatoes go on in two of them at once and are done in
     * half the time one takes; and with coal for half of the next load only, what is cooked comes out, and what is not comes back raw.
     */
    @GameTest(template = "empty", timeoutTicks = 9000, batch = "hot03_two_furnaces")
    public static void hot03_two_furnaces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        final int x = 14232000;
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, x, 40, 3, StationTask.HAUL);
        level.setDayTime(24000L * 7 + 2100);
        VillageFolkEntity f = folk.get(0);
        BlockPos at = Kit.surface(level, x - 6, Z);
        List<BlockPos> row = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            BlockPos p = Kit.surface(level, x - 6, Z - 1 + i);
            level.setBlock(p, Blocks.FURNACE.defaultBlockState(), 3);
            com.jrpetty.mcassistant.entity.ZoneChests.mark(level, p);
            row.add(p);
        }
        f.setJob(StationTask.SMELT);
        f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(at, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "The Forge");
        f.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        java.util.function.IntConsumer give = coal -> {
            f.clearQueue();
            f.removeMatching(s -> true, 9999);
            f.insertItem(new ItemStack(Items.POTATO, 32));
            f.insertItem(new ItemStack(Items.COAL, coal));
            f.insertItem(new ItemStack(Items.BREAD, 8));                         // (with none of its own it ate one of them raw, and one was missing)
            f.enqueue(com.jrpetty.mcassistant.entity.Job.smelt("potato", 32));
        };
        give.accept(4);
        final int[] at0 = { -1 }, lit = { 0 }, first = { -1 };
        MineSiteGameTests.each(helper, () -> {
            int t = (int) helper.getTick();
            if (level.getDayTime() % 24000L > 3400L) level.setDayTime(24000L * 7 + 2100);      // (before anybody's break: from 3500)
            int now = 0, inside = 0;
            for (BlockPos p : row) {
                if (level.getBlockState(p).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) now++;
                if (level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity e) inside += e.getItem(0).getCount() + e.getItem(2).getCount();
            }
            lit[0] = Math.max(lit[0], now);
            if (t % 400 == 0 && first[0] < 0) {
                StringBuilder in = new StringBuilder();
                for (BlockPos p : row) if (level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity e) in.append(e.getItem(0)).append('/').append(e.getItem(1)).append('/').append(e.getItem(2)).append(' ');
                Kit.log("[VT] hot03 at " + t + ": " + now + " lit; " + in + "; " + f.debugLine());
            }
            boolean done = f.peekJob() == null || f.peekJob().type() != com.jrpetty.mcassistant.entity.Job.Type.SMELT;
            if (done && first[0] < 0 && t < 200) {                                   // called off it as it began (once, on GitHub): set to it again, and why is said
                Kit.log("[VT] hot03 off its load at " + t + ": " + f.debugLine());
                if (f.stationTask() != StationTask.SMELT) f.setJob(StationTask.SMELT);
                f.clearQueue();
                f.enqueue(com.jrpetty.mcassistant.entity.Job.smelt("potato", Math.max(1, f.countCarried(s -> s.is(Items.POTATO)))));
                return false;
            }
            if (!done && t < 8600) return false;
            int hot = f.countCarried(s -> s.is(Items.BAKED_POTATO)), raw = f.countCarried(s -> s.is(Items.POTATO));
            if (first[0] < 0) {
                first[0] = t;
                Kit.log("[VT] hot03 the first load done at " + t + ": " + hot + " baked, " + raw + " raw, " + inside + " in the furnaces, at most " + lit[0] + " lit at once");
                helper.assertTrue(lit[0] == 2, "two furnaces at once, new to the trade: " + lit[0]);
                helper.assertTrue(hot == 32 && raw == 0 && inside == 0 && t < 4200, "all of it baked in half the time: " + hot + " by " + t);
                give.accept(2);
                at0[0] = t;
                return false;
            }
            Kit.log("[VT] hot03 the second, short of coal, over in " + (t - at0[0]) + ": " + hot + " baked, " + raw + " raw, " + inside + " in the furnaces, " + f.countCarried(b -> b.is(Items.BREAD)) + " of its 8 bread left");
            // (A courier by may have relieved it of some already: in the stores or on the courier's back is not lost.)
            int away = Market.stock(level, f.ownerId(), s -> s.is(Items.POTATO) || s.is(Items.BAKED_POTATO));
            for (VillageFolkEntity o : folk) if (o != f) away += o.countCarried(s -> s.is(Items.POTATO) || s.is(Items.BAKED_POTATO));
            helper.assertTrue(hot + away >= 16 && hot + raw <= 32 && hot + raw + away >= 32 && inside == 0, "what there was coal for baked, the rest back in its pack: " + hot + " and " + raw
                + ", " + away + " gone to the stores, " + inside + " left behind; " + f.debugLine());
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /**
     * [hot] A town short of coal, with three hundred raw potatoes and logs to spare, and a forge of six furnaces: its smelters
     * box one or two of the furnaces in with logs for smokers, saw their fuel into planks, and there is dinner in the stores
     * within the day, the charcoal made besides. Its first three furnaces stay as they are, for the ore.
     */
    @GameTest(template = "empty", timeoutTicks = 11000, batch = "hot02_forge_smokers")
    public static void hot02_forge_smokers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SmelterFuel.resetForTests();
        com.jrpetty.mcassistant.entity.HotFood.resetForTests();
        com.jrpetty.mcassistant.entity.Smelteries.resetForTests();
        final int x = 14228000;
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, x, 40, 12, StationTask.FARM);
        helper.assertTrue(folk.size() == 12, "the town");
        level.setDayTime(24000L * 7 + 2100);
        UUID v = folk.get(0).ownerId();
        Villages.ageForTests(v, Villages.Age.IRON);
        clearStores(level, v);
        for (int i = 0; i < 12; i++) Market.intoStoresForTests(level, v, new ItemStack(Items.POTATO, 64));
        for (int i = 0; i < 6; i++) Market.intoStoresForTests(level, v, new ItemStack(Items.OAK_LOG, 64));
        Villages.forgetStock();
        BlockPos at = Kit.surface(level, x - 6, Z);
        for (int i = 0; i < 6; i++) {
            BlockPos p = Kit.surface(level, x - 6, Z - 3 + i);
            level.setBlock(p, Blocks.FURNACE.defaultBlockState(), 3);
            com.jrpetty.mcassistant.entity.ZoneChests.mark(level, p);
        }
        final List<VillageFolkEntity> smelters = folk.subList(0, 2);
        Villages.crewForTests(v, folk.get(9).getUUID(), "storage", level.getGameTime());        // (a farmer has the storehouse to raise: one of the smelters led it for two parts in three of the day, some runs)
        for (VillageFolkEntity f : smelters) {
            f.setJob(StationTask.SMELT);
            f.removeMatching(s -> true, 9999);
            f.insertItem(new ItemStack(Items.BREAD, 8));
            f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(at, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "The Forge");
            f.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
            f.clearQueue();
        }
        final int[] tick = { 0 }, most = { 0 }, had = { 0 }, cooked = { 0 };   // (what is put in the stores is soon eaten: counted as it comes)
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            if (level.getDayTime() % 24000L > 9000L) level.setDayTime(24000L * 7 + 2100);
            int put = stock(level, v, s -> s.is(Items.BAKED_POTATO));
            cooked[0] += Math.max(0, put - had[0]);
            had[0] = put;
            if (tick[0] % 200 == 0 || cooked[0] >= 32) {
                int smokers = 0, plain = 0;
                for (int i = 0; i < 6; i++) {
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(Kit.surface(level, x - 6, Z - 3 + i).below());
                    if (st.is(Blocks.SMOKER)) smokers++;
                    if (st.is(Blocks.FURNACE)) plain++;
                }
                most[0] = smokers;
                helper.assertTrue(smokers + plain == 6 && plain >= 3, "the forge's furnaces: " + plain + " and " + smokers + " smokers");
            }
            if (tick[0] % 1000 == 0) {
                Kit.log("[VT] [hot] hot02 at " + tick[0] + ": " + cooked[0] + " baked for the stores, " + put + " there now, " + most[0] + " smokers, charcoal "
                    + stock(level, v, s -> s.is(Items.CHARCOAL)) + ", logs " + stock(level, v, s -> s.is(Items.OAK_LOG)) + "; " + smelters.get(0).debugLine()
                    + " | " + smelters.get(1).debugLine());
            }
            if ((cooked[0] < 32 || most[0] < 1) && tick[0] < 10500) return false;
            Kit.log("[VT] [hot] hot02 after " + tick[0] + " ticks: " + cooked[0] + " baked for the stores, " + most[0] + " smokers, "
                + stock(level, v, s -> s.is(Items.POTATO)) + " raw left, charcoal " + stock(level, v, s -> s.is(Items.CHARCOAL))
                + ", logs " + stock(level, v, s -> s.is(Items.OAK_LOG)));
            helper.assertTrue(most[0] >= 1, "a smoker in the forge");
            helper.assertTrue(cooked[0] >= 32, "dinner in the stores with no coal in the town: " + cooked[0]);
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /**
     * Tools between towns: a town with iron to spare, its age asking none, has its smith make iron picks and axes past its
     * rack's spares; a town of miners whose picks are all gone, with no iron and no stone in its stores, is short of tools;
     * the envoys strike a deal for the iron town's picks or axes.
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc02_tools_traded")
    public static void sc02_tools_traded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        ToolTrade.resetForTests();
        com.jrpetty.mcassistant.entity.TradeDeals.resetForTests();
        TradeBook.resetForTests();
        level.setDayTime(24000L * 6 + 3000);
        Villages.Village[] t = new Villages.Village[2];
        for (int i = 0; i < 2; i++) {
            int cx = 6602000 + i * 300;
            Kit.hold(level, cx, Z, 40);
            Kit.prepare(level, cx, Z, 40);
            BlockPos heart = Kit.surface(level, cx, Z);
            VillageFolkSpawnerBlock.raiseParty(level, heart, 0.0F, 5);
            t[i] = Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
            helper.assertTrue(t[i] != null, "a town at " + cx);
            for (AssistantEntity a : Villages.folkOf(t[i].id())) if (a instanceof VillageFolkEntity f) f.ensurePersona();
            clearStores(level, t[i].id());
            Villages.chooseElder(t[i].id(), level.getDayTime() / 24000L);
            TradeTalks.temperForTests(t[i].id(), com.jrpetty.mcassistant.entity.Envoys.Temper.STEADY);
        }
        UUID a = t[0].id(), b = t[1].id();
        helper.assertTrue(!a.equals(b), "two towns");
        Ledger.relate(a, b, 25);
        // The iron town: its smith, iron past its age's ask (the Iron Age's iron in hand), timber for the handles.
        Villages.ageForTests(a, Villages.Age.IRON);
        List<VillageFolkEntity> af = new ArrayList<>();
        for (AssistantEntity x : Villages.folkOf(a)) if (x instanceof VillageFolkEntity f && !f.isBaby()) af.add(f);
        VillageFolkEntity smith = af.get(0);
        smith.setJob(StationTask.SMITH);
        for (int i = 0; i < 6; i++) Market.intoStoresForTests(level, a, new ItemStack(Items.IRON_INGOT, 64));
        Market.intoStoresForTests(level, a, new ItemStack(Items.OAK_LOG, 64));
        Villages.forgetStock();
        int made = 0;
        for (int i = 0; i < 12; i++) {
            ToolTrade.resetForTests();
            if (ToolTrade.forge(smith, level) != null) made++;
        }
        Kit.log("[VT] sc02 the iron town's smith made " + made + " tools to sell");
        helper.assertTrue(made >= 2, "the smith made iron tools to sell: " + made);
        // Its bars gone again (sold on, built with): only the tools are to spare.
        clearStoresBut(level, a, s -> s.is(Items.IRON_PICKAXE) || s.is(Items.IRON_AXE));
        // The town short of picks: miners with none, no iron, no stone, no timber; coin to pay.
        Villages.ageForTests(b, Villages.Age.STONE);
        for (AssistantEntity x : Villages.folkOf(b)) {
            if (!(x instanceof VillageFolkEntity f) || f.isBaby()) continue;
            f.setJob(StationTask.MINE);
            f.removeMatching(s -> s.is(net.minecraft.tags.ItemTags.PICKAXES), 64);
            if (f.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) f.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            f.recheckKit();
        }
        Ledger.addCoins(b, 400);
        Villages.forgetStock();
        TradeBook.forget(a);
        TradeBook.forget(b);
        TradeBook.Entry sells = TradeBook.of(level, a).get(TradeBook.Ware.TOOLS), buys = TradeBook.of(level, b).get(TradeBook.Ware.TOOLS);
        Kit.log("[VT] sc02 the iron town's tools: " + TradeBook.line(sells) + " | the other's: " + TradeBook.line(buys));
        helper.assertTrue(sells.status() == TradeBook.Status.SURPLUS, "the iron town has tools to spare: " + TradeBook.line(sells));
        helper.assertTrue(buys.status() == TradeBook.Status.SHORT, "the miners' town is short of tools: " + TradeBook.line(buys));
        TradeTalks.Talk k = TradeTalks.negotiate(level, b, a);
        Kit.log("[VT] sc02 talks: " + k.end() + " — " + (k.deal() ? TradeTalks.terms(k) : k.why()));
        helper.assertTrue(k.deal() && k.table() != null && k.table().seller().equals(a)
            && (k.table().x() == Items.IRON_PICKAXE || k.table().x() == Items.IRON_AXE), "a deal for the iron town's tools: " + k.end() + " " + k.why());
        helper.succeed();
    }

    private static void clearStoresBut(ServerLevel level, UUID v, java.util.function.Predicate<ItemStack> keep) {
        for (BlockPos p : Villages.storeChests(level, v)) {
            if (!(level.getBlockEntity(p) instanceof Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty() && !keep.test(c.getItem(i))) c.setItem(i, ItemStack.EMPTY);
            c.setChanged();
        }
        Villages.forgetStock();
    }

    /**
     * [again452] The iron levels not worked out in their order: the last of them found worked out is the second, with the third long done. No level
     * that is worked out itself is given as the next. The first, left poor with a drift still open in it, is taken up again; left again, the deep
     * works go further out from the shaft as long as there is anything to drive on; and when there is not, a new mine is asked for.
     */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sc28_more_of_it")
    public static void sc28_more_of_it(GameTestHelper helper) {
        MineSites.resetForTests();
        com.jrpetty.mcassistant.entity.DeepGround.resetForTests();
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 5482000, 2);
        ServerLevel level = r.level();
        UUID v = r.v();
        Villages.ageForTests(v, Villages.Age.IRON);
        BlockPos site = TownMine.siteOf(v);
        List<int[]> add = new ArrayList<>();
        for (int i = -8; i <= 8; i++) for (int j = -8; j <= 8; j++)
            if (Math.max(Math.abs(i), Math.abs(j)) > 4 && !MineGround.faceReserved(v, i, j)) add.add(new int[]{ i, j });
        MineGround.addFaces(v, site, add);
        int iron = MineWorks.IRON, further = MineLevels.placesForTests(level, v, iron).size();
        helper.assertTrue(further >= 2, "three iron levels at the least: " + further);
        MineLevels.halfCutForTests(level, v, iron, 30);
        for (int k = 0; k <= further; k++) if (k != 1) MineLevels.spendForTests(level, v, iron + 5 * k);
        MineLevels.markSpentForTests(level, v, iron + 5);
        boolean back = !MineLevels.spentForTests(level, v, iron);
        Kit.log("[VT] sc28 the second iron level of " + (further + 1) + " worked out, the third long done: back on the first " + back + ", wanted "
            + MineSites.pending(v) + "; news " + Villages.news(v).stream().map(Villages.News::text).filter(s -> s.contains("iron level")).toList());
        helper.assertTrue(back && MineSites.pending(v) == null, "back on the level left half cut, and no new mine yet");
        int looks = 0;
        while (MineSites.pending(v) == null && looks < 8) {
            looks++;
            MineLevels.spendForTests(level, v, iron);
            MineLevels.lookForTests(level, v);
            Kit.log("[VT] sc28 look " + looks + ": the first level worked out " + MineLevels.spentForTests(level, v, iron) + ", wanted " + MineSites.pending(v));
        }
        helper.assertTrue("iron".equals(MineSites.pending(v)) && looks <= 6, "a new mine asked for when there is no more to be had: " + MineSites.pending(v) + " after " + looks);
        helper.succeed();
    }

    /**
     * [plug483] A town short of coal whose coal level has one drift left to cut: more coal is looked for while that one is cut, not after it
     * (ten miners of a city were sent to the last face of its coal, and the furnaces went cold). Not while there is plenty left to cut.
     */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sc28b_the_last_of_the_coal")
    public static void sc28b_the_last_of_the_coal(GameTestHelper helper) {
        MineSites.resetForTests();
        com.jrpetty.mcassistant.entity.DeepGround.resetForTests();
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 5602000, 2);
        ServerLevel level = r.level();
        UUID v = r.v();
        Villages.ageForTests(v, Villages.Age.IRON);
        int coal = MineWorks.COAL;
        MineWorks.roomForTests(level, v, coal);
        MineWorks.caveDriftForTests(level, v, coal, net.minecraft.core.Direction.NORTH, 12);
        MineLevels.halfCutForTests(level, v, coal, 30);
        int was = openOn(level, v, coal);
        // The stores full: nothing looked for. Then not a coal in them.
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, MineWorksGameTests.plenty());
        MineLevels.lookForTests(level, v);
        int full = openOn(level, v, coal);
        java.util.Map<com.jrpetty.mcassistant.entity.MineDemand.Ore, Integer> none = MineWorksGameTests.plenty();
        none.put(com.jrpetty.mcassistant.entity.MineDemand.Ore.COAL, 0);
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, none);
        MineLevels.lookForTests(level, v);
        int now = openOn(level, v, coal);
        Kit.log("[VT] sc28b one coal drift left to cut: open " + was + ", with the stores full " + full + ", without a coal " + now + "; news "
            + Villages.news(v).stream().map(Villages.News::text).filter(x -> x.contains("coal")).toList());
        boolean spent = MineLevels.spentForTests(level, v, coal);
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, null);
        helper.assertTrue(was == 1 && full == 1, "one drift left, and no more looked for while the stores are full: " + was + ", " + full);
        helper.assertTrue(now > was, "more coal looked for with one drift left: " + was + " then " + now);
        helper.assertTrue(!spent, "the last drift still cut");
        helper.succeed();
    }

    private static int openOn(ServerLevel level, UUID v, int id) {
        int n = 0;
        for (int[] d : MineWorks.driftsForTests(level, v)) if (d[1] == id && d[7] == '-') n++;
        return n;
    }

    /**
     * A mine worked out to the eighth ring: its ground widened as far as it may go, every iron level worked out; the last
     * found worked out by its miner, the town wants a new mine, and opens one clear of the old ground (kept set aside), the
     * miners moved out to the new pithead, the works begun afresh there.
     */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sc03_new_mine")
    public static void sc03_new_mine(GameTestHelper helper) {
        MineSites.resetForTests();
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6606000, 2);
        ServerLevel level = r.level();
        UUID v = r.v();
        Villages.ageForTests(v, Villages.Age.IRON);
        BlockPos oldSite = TownMine.siteOf(v);
        // The ground widened out to the eighth ring.
        List<int[]> add = new ArrayList<>();
        for (int i = -8; i <= 8; i++) for (int j = -8; j <= 8; j++)
            if (Math.max(Math.abs(i), Math.abs(j)) > 4 && !MineGround.faceReserved(v, i, j)) add.add(new int[]{ i, j });
        MineGround.addFaces(v, oldSite, add);
        helper.assertTrue(MineGround.ring(v) == 8, "the ground out to the eighth ring: " + MineGround.ring(v));
        // Every iron level worked out but the last; the last found worked out now.
        int further = MineLevels.placesForTests(level, v, MineWorks.IRON).size();
        for (int k = 0; k < further; k++) MineLevels.spendForTests(level, v, MineWorks.IRON + 5 * k);
        MineLevels.markSpentForTests(level, v, MineWorks.IRON + 5 * further);
        Kit.log("[VT] sc03 " + further + " further iron levels; wanted: " + MineSites.pending(v) + "; plan " + MineWorks.planForTests(level, v));
        helper.assertTrue("iron".equals(MineSites.pending(v)), "a new mine wanted for the iron: " + MineSites.pending(v));
        boolean opened = MineSites.open(level, Villages.get(v), "iron");
        BlockPos site = TownMine.siteOf(v);
        Kit.log("[VT] sc03 opened " + opened + ": old " + oldSite + " new " + site + "; faces " + MineGround.faceCount(v) + "; news "
            + Villages.news(v).stream().map(Villages.News::text).filter(s -> s.contains("mine")).toList());
        helper.assertTrue(opened && site != null && !site.equals(oldSite), "a new mine opened: " + site);
        helper.assertTrue(MineGround.reserved(v, oldSite.getX(), oldSite.getZ()), "the old mine's ground still set aside");
        helper.assertTrue(MineGround.faceReserved(v, 0, 0) && MineGround.ring(v) <= 4, "the new ground set aside round the new site");
        helper.assertTrue(MineSites.oldMines(v) == 1 && MineSites.pending(v) == null, "the old mine kept in the books");
        int[] works = MineWorks.shaftForTests(level, v);
        helper.assertTrue(works[2] == site.getX() && works[3] == site.getZ() && works[0] == 0, "the works begun afresh at the new site: "
            + java.util.Arrays.toString(works));
        for (VillageFolkEntity m : r.miners()) {
            BlockPos c = m.workZone() == null ? null : m.workZone().center();
            helper.assertTrue(c != null && Math.abs(c.getX() - site.getX()) <= 1 && Math.abs(c.getZ() - site.getZ()) <= 1,
                "the miner at the new pithead: " + c);
        }
        MineWorksGameTests.done(helper);
    }

    /**
     * A level gone barren: the iron level with hundreds of blocks of drift cut on it this week and no ore out of them; its
     * miner's next look finds it worked out, and the second iron level is planned off the shaft.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "sc06_barren_level")
    public static void sc06_barren_level(GameTestHelper helper) {
        MineLevels.forgetCutForTests();
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6618000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity m = r.miners().get(0);
        Villages.ageForTests(v, Villages.Age.IRON);
        java.util.Map<com.jrpetty.mcassistant.entity.MineDemand.Ore, Integer> stock = MineWorksGameTests.plenty();
        stock.put(com.jrpetty.mcassistant.entity.MineDemand.Ore.IRON, 0);
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, stock);
        MineWorksGameTests.kit(m, Items.IRON_PICKAXE);
        MineWorksGameTests.zone(r, m, 16);
        int y1 = MineWorks.levelY(level, v, MineWorks.IRON);
        MineWorksGameTests.tower(r, y1 - 3);
        MineWorksGameTests.bed(r, y1, 30, Blocks.STONE, 0, 3232L);              // room for its drifts: bare rock
        MineWorks.sinkForTests(level, v, 4 * ((MineWorksGameTests.TOP - y1) / 3) + 1, m);
        MineWorks.roomForTests(level, v, MineWorks.IRON);
        // A first look, then a while's work: a few hundred blocks of drift, no ore.
        com.jrpetty.mcassistant.entity.MineWorks.Task first = MineWorks.next(level, m);
        if (first != null) MineWorks.release(v, first, m.getUUID());
        MineLevels.cutForTests(level, v, MineWorks.IRON, 300);
        com.jrpetty.mcassistant.entity.MineWorks.Task t0 = MineWorks.next(level, m);
        if (t0 != null) MineWorks.release(v, t0, m.getUUID());
        boolean early = MineLevels.spentForTests(level, v, MineWorks.IRON);
        MineLevels.cutForTests(level, v, MineWorks.IRON, 200);
        com.jrpetty.mcassistant.entity.MineWorks.Task t = MineWorks.next(level, m);
        if (t != null) MineWorks.release(v, t, m.getUUID());
        boolean spent = MineLevels.spentForTests(level, v, MineWorks.IRON);
        List<String> plan = MineWorks.planForTests(level, v);
        Kit.log("[VT] sc06 iron level at Y" + y1 + ": after 300 bare blocks spent " + early + ", after 500 spent " + spent + "; next task "
            + (t == null ? "-" : t.words()) + "; plan " + plan);
        helper.assertTrue(!early, "three hundred blocks are not yet barren");
        helper.assertTrue(spent, "five hundred bare blocks in a week: the iron level worked out");
        helper.assertTrue(plan.stream().anyMatch(x -> x.startsWith((MineWorks.IRON + 5) + ":the second iron level")), "the second iron level planned: " + plan);
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, null);
        MineWorksGameTests.done(helper);
    }

    /**
     * The age's own building finds room: a Diamond Age town of a dozen with few buildings, no lot for its lighthouse on the three
     * rings of its plan (three looks in a row), lays out a fourth; for a building the age does not ask for (an auction house) it
     * waits for the forty-five buildings a new ring wants.
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "sc07_ring_for_the_age")
    public static void sc07_ring_for_the_age(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        com.jrpetty.mcassistant.entity.CityGrowth.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6620000, 40, 12, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        UUID v = folk.get(0).ownerId();
        Villages.Village vv = Villages.get(v);
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        Villages.forgetStock();
        boolean asks = false;
        for (Villages.Need n : Villages.needs(level, v)) if (n.what().contains("lighthouse")) asks = true;
        helper.assertTrue(asks, "the Diamond Age asks for a lighthouse");
        int before = com.jrpetty.mcassistant.entity.CityGrowth.rings(v);
        for (int i = 0; i < 3; i++) com.jrpetty.mcassistant.entity.CityGrowth.looked(level, vv, "auctionhouse", false, false);
        int afterOther = com.jrpetty.mcassistant.entity.CityGrowth.rings(v);
        for (int i = 0; i < 3; i++) com.jrpetty.mcassistant.entity.CityGrowth.looked(level, vv, "lighthouse", false, false);
        int afterAge = com.jrpetty.mcassistant.entity.CityGrowth.rings(v);
        Kit.log("[VT] sc07 rings " + before + "; after three misses for an auction house " + afterOther + "; for the lighthouse " + afterAge);
        helper.assertTrue(afterOther == before, "no new ring for a building the age does not ask for: " + afterOther);
        helper.assertTrue(afterAge == before + 1, "a new ring for the age's lighthouse: " + afterAge);
        com.jrpetty.mcassistant.entity.CityGrowth.setRings(v, before);
        helper.succeed();
    }

    /**
     * [econ32b] A further level is laid out before it is ever worked out: the deep level marked worked out, the second deep
     * level planned over it, the town's plan laid out to its last ring over the mine; its landing cut, its miner's next look
     * starts a drift on it all the same (the mine's ground is set aside for good), and it is not called worked out
     * with no drift on it (the long run's second and third deep levels and third and fourth copper levels were "worked out
     * (0 drifts)" the moment they opened).
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "sc08_new_level_laid_out")
    public static void sc08_new_level_laid_out(GameTestHelper helper) {
        MineLevels.forgetCutForTests();
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6624000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity m = r.miners().get(0);
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        java.util.Map<com.jrpetty.mcassistant.entity.MineDemand.Ore, Integer> stock = MineWorksGameTests.plenty();
        stock.put(com.jrpetty.mcassistant.entity.MineDemand.Ore.DIAMOND, 0);
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, stock);
        MineWorksGameTests.kit(m, Items.IRON_PICKAXE);
        MineWorksGameTests.zone(r, m, -50);
        int second = MineWorks.DEEP + 5;
        List<Integer> further = MineLevels.placesForTests(level, v, MineWorks.DEEP);
        helper.assertTrue(!further.isEmpty(), "further deep levels planned: " + further);
        int y2 = further.get(0);
        int y1 = MineWorks.levelY(level, v, MineWorks.DEEP);
        MineWorksGameTests.tower(r, Math.min(y1, y2) - 3);
        MineWorksGameTests.bed(r, y2, 30, Blocks.DEEPSLATE, 0, 3233L);
        MineLevels.spendForTests(level, v, MineWorks.DEEP);
        MineWorks.sinkForTests(level, v, 4 * ((MineWorksGameTests.TOP - Math.min(y1, y2)) / 3) + 1, m);
        MineWorks.roomForTests(level, v, second);
        // The town's plan laid out to its last ring, out over the mine's ground (as a grown town's is: CityGrowth).
        int rings = com.jrpetty.mcassistant.entity.CityGrowth.rings(v);
        com.jrpetty.mcassistant.entity.CityGrowth.setRings(v, com.jrpetty.mcassistant.village.TownPlan.MAX_RINGS);
        com.jrpetty.mcassistant.entity.MineWorks.Task t = MineWorks.next(level, m);
        com.jrpetty.mcassistant.entity.CityGrowth.setRings(v, rings);
        if (t != null) MineWorks.release(v, t, m.getUUID());
        int drifts = 0;
        for (int[] d : MineWorks.driftsForTests(level, v)) if (d[1] == second) drifts++;
        boolean spent = MineLevels.spentForTests(level, v, second);
        Kit.log("[VT] sc08 the second deep level at Y" + y2 + ": next task " + (t == null ? "-" : t.words()) + "; drifts on it " + drifts
            + "; worked out " + spent + "; plan " + MineWorks.planForTests(level, v));
        helper.assertTrue(!spent, "a level just opened is not worked out");
        helper.assertTrue(drifts >= 1, "a drift started on it: " + drifts);
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, null);
        MineWorksGameTests.done(helper);
    }

    /**
     * [econ32b] The barren count survives a restart: three hundred bare blocks cut on the iron level, the works forgotten and
     * read again from the town's notes (as after a restart), the count still three hundred; with ore out of the level, it
     * starts again.
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "sc09_barren_kept")
    public static void sc09_barren_kept(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6628000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        MineLevels.cutForTests(level, v, MineWorks.IRON, 300);
        int before = MineLevels.sinceOreForTests(level, v, MineWorks.IRON);
        MineWorks.forgetCache();
        int after = MineLevels.sinceOreForTests(level, v, MineWorks.IRON);
        Kit.log("[VT] sc09 the iron level's bare blocks: " + before + " before, " + after + " after the works were read again");
        helper.assertTrue(before == 300 && after == 300, "the count kept with the works: " + before + " -> " + after);
        MineWorksGameTests.done(helper);
    }

    /**
     * [econ32b] Every building an age asks for finds a lot in a town of a dozen, on its ground of three kinds: flat ground
     * raised four blocks over the heart's kept height after the founding (a square paved over it: the walk of the town's
     * streets used to begin in the earth under it and reach nothing), a hillside, and a shore (the lighthouse by the water).
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc10_age_lots_flat")
    public static void sc10_age_lots_flat(GameTestHelper helper) {
        ageLots(helper, 6632000, "flat");
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc11_age_lots_hill")
    public static void sc11_age_lots_hill(GameTestHelper helper) {
        ageLots(helper, 6636000, "hill");
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc12_age_lots_shore")
    public static void sc12_age_lots_shore(GameTestHelper helper) {
        ageLots(helper, 6640000, "shore");
    }

    private static void ageLots(GameTestHelper helper, int x, String ground) {
        ServerLevel level = helper.getLevel();
        com.jrpetty.mcassistant.entity.SiteWhy.resetForTests();
        com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, x, 150, 12, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        UUID v = folk.get(0).ownerId();
        BlockPos heart = folk.get(0).villageCentre();
        int R = 110;
        net.minecraft.world.level.block.state.BlockState dirt = Blocks.DIRT.defaultBlockState(), grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        if (ground.equals("flat")) {
            // Four blocks of ground laid over the town after its founding: the heart's kept height lies under them.
            for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
                for (int y = 0; y < 4; y++) level.setBlock(p.set(heart.getX() + dx, heart.getY() + y, heart.getZ() + dz), y == 3 ? grass : dirt, 2);
            }
            for (VillageFolkEntity f : folk) f.teleportTo(f.getX(), heart.getY() + 4, f.getZ());
        } else if (ground.equals("hill")) {
            Kit.hill(level, heart.getX() + 70, heart.getZ(), 55, 12, 3241L);
        } else {
            // The sea along the east of the town: from forty blocks out, two deep.
            for (int dx = 40; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
                for (int y = -2; y < 0; y++) level.setBlock(p.set(heart.getX() + dx, heart.getY() + y, heart.getZ() + dz), Blocks.WATER.defaultBlockState(), 2);
            }
        }
        com.jrpetty.mcassistant.entity.CityPlan.forget(v);
        Villages.forgetStock();
        List<String> missing = new ArrayList<>();
        StringBuilder found = new StringBuilder();
        for (String b : com.jrpetty.mcassistant.entity.AgeSites.ASKED) {
            Villages.Site site = Villages.siteFor(level, v, b);
            if (site == null) missing.add(b + " (" + com.jrpetty.mcassistant.entity.SiteWhy.last(v, b) + ")");
            else found.append(' ').append(b).append('@').append(site.anchor().getX() - heart.getX()).append(',').append(site.anchor().getZ() - heart.getZ());
        }
        Kit.log("[VT] " + ground + " ground: lots" + found + "; none for " + missing);
        helper.assertTrue(missing.isEmpty(), "every building an age asks for has a lot on " + ground + " ground; none for " + missing);
        if (ground.equals("shore")) {
            Villages.Site light = Villages.sitesOf(v).get("lighthouse");
            helper.assertTrue(light != null && light.anchor().getX() - heart.getX() >= 20, "the lighthouse by the water: "
                + (light == null ? "none" : (light.anchor().getX() - heart.getX()) + " east"));
        }
        helper.succeed();
    }

    /**
     * [econ32b] A smelter at its furnaces indoors (a smeltery of the town's, walled and roofed round it) is not "lost
     * underground", nor "below in the works" though it stands under the pithead's height: no way up is sent for it. (The
     * long run's smelters were sent up out of the smeltery twenty-two times a day.)
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc13_indoors_not_lost")
    public static void sc13_indoors_not_lost(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6644000, 2);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity f = r.miners().get(1);
        f.setJob(StationTask.SMELT);
        // Seventy-six from the shaft, off the mine's ground, eight under the pithead's height (on a stone floor raised there).
        BlockPos spot = new BlockPos(r.heart().getX() + 60, MineWorksGameTests.TOP - 8, r.heart().getZ());
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) level.setBlock(spot.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
        com.jrpetty.mcassistant.village.Ledger.built(v, "smeltery", spot, net.minecraft.core.Direction.NORTH);
        TownMine.redraw(v);
        // A shut room of stone round it, roofed.
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = 0; dy <= 4; dy++) {
            boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3 || dy == 4;
            level.setBlock(spot.offset(dx, dy, dz), wall ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) if (Math.abs(dx) > 3 || Math.abs(dz) > 3)
            for (int dy = 0; dy <= 8; dy++) level.setBlock(spot.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), 2);
        f.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        f.clearQueue();
        boolean below = MineWorks.below(f);
        for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.MineStairs.lookForAWayUp(f, level);
        Job j = f.peekJob();
        Kit.log("[VT] sc13 the smelter indoors: below in the works " + below + "; job after six looks " + (j == null ? "-" : j.type() + ":" + j.arg()));
        helper.assertTrue(!below, "not below in the works");
        helper.assertTrue(j == null || j.type() != Job.Type.MINE, "no way up sent for it: " + (j == null ? "-" : j.type() + ":" + j.arg()));
        MineWorksGameTests.done(helper);
    }

    /**
     * [econ32b] The watch's armour comes back: an Iron Age town putting its iron by, a guard with no armour; the smith forges
     * a piece for it (the town's mark on it), the guard is fitted, and when it leaves the watch for the fields the piece goes
     * back into the stores with the mark still on it, so the next guard is fitted with it and the smith forges no other. (A
     * long run's town of fifty had fourteen iron helmets on folk who had left its watch, and forged the new guards'.)
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "sc14_watch_kit_back")
    public static void sc14_watch_kit_back(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6648000, 40, 6, StationTask.FARM);
        helper.assertTrue(folk.size() == 6, "the town");
        UUID v = folk.get(0).ownerId();
        Villages.Village vv = Villages.get(v);
        VillageFolkEntity smith = folk.get(0), guard = folk.get(1), next = folk.get(2);
        smith.setJob(StationTask.SMITH);
        smith.tradeXpForTests(StationTask.SMITH, 20000);
        guard.setJob(StationTask.GUARD);
        for (net.minecraft.world.entity.EquipmentSlot sl : new net.minecraft.world.entity.EquipmentSlot[]{ net.minecraft.world.entity.EquipmentSlot.HEAD,
                net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET }) {
            guard.setItemSlot(sl, ItemStack.EMPTY);
            next.setItemSlot(sl, ItemStack.EMPTY);
        }
        Villages.ageForTests(v, Villages.Age.IRON);
        clearStores(level, v);
        Market.intoStoresForTests(level, v, new ItemStack(Items.IRON_INGOT, 40));
        Market.intoStoresForTests(level, v, new ItemStack(Items.OAK_PLANKS, 64));
        Market.intoStoresForTests(level, v, new ItemStack(Items.STICK, 32));
        Villages.forgetStock();
        List<String> made = new ArrayList<>();
        for (int i = 0; i < 6; i++) { String m = Crafts.smithForTests(level, vv, smith); if (m != null) made.add(m); Villages.forgetStock(); }
        int marked = 0;
        for (BlockPos p : Villages.storeChests(level, v)) if (level.getBlockEntity(p) instanceof Container c)
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).getItem() instanceof net.minecraft.world.item.ArmorItem && com.jrpetty.mcassistant.entity.WatchKit.issued(c.getItem(i))) marked++;
        List<ItemStack> fitted = com.jrpetty.mcassistant.entity.WatchKit.fit(level, vv, guard);
        int ironBefore = Market.stock(level, v, st -> st.is(Items.IRON_INGOT));
        guard.setJob(StationTask.FARM);                                          // off the watch
        int worn = 0;
        for (net.minecraft.world.entity.EquipmentSlot sl : net.minecraft.world.entity.EquipmentSlot.values()) if (guard.getItemBySlot(sl).getItem() instanceof net.minecraft.world.item.ArmorItem) worn++;
        next.setJob(StationTask.GUARD);
        List<ItemStack> refit = com.jrpetty.mcassistant.entity.WatchKit.fit(level, vv, next);
        for (int i = 0; i < 6; i++) { Crafts.smithForTests(level, vv, smith); Villages.forgetStock(); }
        int ironAfter = Market.stock(level, v, st -> st.is(Items.IRON_INGOT));
        Kit.log("[VT] sc14 forged " + made + " (" + marked + " marked in the stores); fitted " + fitted.size() + "; the old guard wears " + worn
            + " pieces after leaving the watch; the next guard fitted " + refit.size() + "; iron " + ironBefore + " -> " + ironAfter);
        helper.assertTrue(marked >= 1, "the watch's armour carries the town's mark: " + marked);
        helper.assertTrue(!fitted.isEmpty(), "the guard is fitted");
        helper.assertTrue(worn == 0, "the old guard hands its armour back: " + worn + " pieces kept");
        helper.assertTrue(refit.size() >= fitted.size() - 1, "the next guard fitted with it: " + refit.size() + " of " + fitted.size());
        helper.assertTrue(ironAfter >= ironBefore - 5, "no new suit forged for the next guard: iron " + ironBefore + " -> " + ironAfter);
        helper.succeed();
    }

    /** A hungry town wants more farmers: its farms short of hands the morning its larder is low. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "sc04_hungry_farms")
    public static void sc04_hungry_farms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6610000, 40, 12, StationTask.MINE);
        helper.assertTrue(folk.size() == 12, "the town");
        UUID v = folk.get(0).ownerId();
        for (int i = 0; i < 3; i++) folk.get(i).setJob(StationTask.FARM);
        Market.hungryForTests(v, false);
        double fed = Villages.share(v, StationTask.FARM);
        Market.hungryForTests(v, true);
        double hungry = Villages.share(v, StationTask.FARM);
        Kit.log("[VT] sc04 the farms' hands over (+) or under (-) their share: fed " + fed + ", hungry " + hungry);
        helper.assertTrue(hungry < fed - 0.9, "the farms want a hand or more when the town is hungry: " + fed + " -> " + hungry);
        helper.assertTrue(hungry < 0, "the farms are short of hands: " + hungry);
        Market.hungryForTests(v, false);
        helper.succeed();
    }

    /** Stores filling up: with under a tenth of their places free, another chest is set down at once, not after they are full. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "sc05_store_room")
    public static void sc05_store_room(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StoreRoom.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6614000, 40, 6, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        UUID v = folk.get(0).ownerId();
        TownJobs.instantForTests(true);
        try {
            clearStores(level, v);
            List<BlockPos> chests = Villages.storeChests(level, v);
            if (chests.isEmpty()) {
                BlockPos c = Kit.surface(level, 6614000, Z).offset(3, 0, 3);
                level.setBlock(c, Blocks.CHEST.defaultBlockState(), 3);
                com.jrpetty.mcassistant.entity.ZoneChests.mark(level, c);
                chests = Villages.storeChests(level, v);
            }
            helper.assertTrue(!chests.isEmpty(), "the town's stores");
            // Filled but for a handful of places, the planks for a chest among what is there.
            Market.intoStoresForTests(level, v, new ItemStack(Items.OAK_PLANKS, 64));
            int free = 0, all = 0;
            net.minecraft.world.item.Item[] fill = { Items.COBBLESTONE, Items.DIRT, Items.WHEAT_SEEDS, Items.BONE, Items.FLINT, Items.STICK };
            int k = 0;
            for (BlockPos p : chests) {
                if (!(level.getBlockEntity(p) instanceof Container c)) continue;
                for (int i = 0; i < c.getContainerSize(); i++) {
                    all++;
                    if (c.getItem(i).isEmpty()) c.setItem(i, new ItemStack(fill[k++ % fill.length], 1));
                }
                c.setChanged();
            }
            // Free a few places again: under a tenth.
            outer:
            for (BlockPos p : chests) {
                if (!(level.getBlockEntity(p) instanceof Container c)) continue;
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (free >= 3) break outer;
                    if (!c.getItem(i).is(Items.OAK_PLANKS)) { c.setItem(i, ItemStack.EMPTY); free++; }
                }
            }
            int before = Villages.storeChests(level, v).size();
            StoreRoom.ahead(level, v);
            int after = Villages.storeChests(level, v).size();
            Kit.log("[VT] sc05 stores " + all + " places, " + free + " free: chests " + before + " -> " + after + " " + java.util.Arrays.toString(StoreRoom.last(v)));
            helper.assertTrue(after > before, "another chest set down before the stores were full: " + before + " -> " + after);
        } finally {
            TownJobs.instantForTests(false);
        }
        helper.succeed();
    }

    // ============================================================ sc15 [econ32b] past the Diamond Age

    /**
     * [econ32b] The age after the Diamond Age: a Diamond Age town with the diamonds, twice the Iron Age's iron, food put by
     * and its lighthouse and chapel built comes into the Nether Age, which asks for the gateway: ten obsidian, twice the
     * Diamond Age's diamonds (the pick that cuts the obsidian comes out of them), the gateway itself and food. The works
     * share their miners out to the age's ore first (AgeOres): in the Diamond Age short of iron, the iron goes first.
     * [beds78] The age asks for a bed for seven in ten besides. [ahead80] With nothing else to wait on, the town does not
     * stand at its forge till the last bed is made up: it is still the Diamond Age, and its miners are sent for the obsidian
     * and the diamonds the gateway will ask for (Villages.aheadOfTheAge).
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "sc15_past_diamond")
    public static void sc15_past_diamond(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6652000, 40, 6, StationTask.FARM);
        helper.assertTrue(folk.size() == 6, "the town");
        UUID v = folk.get(0).ownerId();
        Villages.Village vv = Villages.get(v);
        Kit.Expect ok = new Kit.Expect();
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        clearStores(level, v);
        int iron = 2 * com.jrpetty.mcassistant.village.VillageMath.ironWanted(6);
        int diamonds = com.jrpetty.mcassistant.village.VillageMath.diamondsWanted(6);
        int food = com.jrpetty.mcassistant.village.VillageMath.foodWanted(6);
        // Short of iron: the age asks for it, and the works count what the age still wants.
        Market.intoStoresForTests(level, v, new ItemStack(Items.DIAMOND, diamonds));
        Market.intoStoresForTests(level, v, new ItemStack(Items.IRON_INGOT, 10));
        for (int left = food + 64; left > 0; left -= 64) Market.intoStoresForTests(level, v, new ItemStack(Items.BREAD, Math.min(64, left)));
        BlockPos h = vv.centre();
        com.jrpetty.mcassistant.village.Ledger.built(v, "lighthouse", h.offset(30, 0, 0), net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.village.Ledger.built(v, "chapel", h.offset(-30, 0, 0), net.minecraft.core.Direction.NORTH);
        Villages.noteProject(v, "lighthouse", level.getGameTime());
        Villages.noteProject(v, "chapel", level.getGameTime());
        Villages.forgetStock();
        List<Villages.Need> short1 = Villages.needs(level, v);
        Kit.log("sc15 Diamond Age short of iron: " + short1);
        ok.that(Villages.ageOf(v) == Villages.Age.DIAMOND, "still the Diamond Age while short of iron");
        ok.that(short1.stream().anyMatch(n -> n.task() == Villages.Task.IRON), "the age asks for iron: " + short1);
        com.jrpetty.mcassistant.entity.MineDemand.reshare(v);
        java.util.Map<com.jrpetty.mcassistant.entity.MineDemand.Ore, com.jrpetty.mcassistant.entity.MineDemand.Want> w =
            com.jrpetty.mcassistant.entity.MineDemand.wants(level, v);
        com.jrpetty.mcassistant.entity.MineDemand.Want wi = w.get(com.jrpetty.mcassistant.entity.MineDemand.Ore.IRON);
        Kit.log("sc15 the works' iron want: " + wi + "; the age's ores " + com.jrpetty.mcassistant.entity.AgeOres.of(v));
        ok.that(wi.need() >= iron, "the works want the age's whole iron (" + iron + "): " + wi);
        ok.that(com.jrpetty.mcassistant.entity.AgeOres.of(v).contains(com.jrpetty.mcassistant.entity.MineDemand.Ore.IRON), "iron is the age's ore");
        // The iron in: the age is done, and the next one's list.
        Market.intoStoresForTests(level, v, new ItemStack(Items.IRON_INGOT, 64));
        Market.intoStoresForTests(level, v, new ItemStack(Items.IRON_INGOT, Math.max(1, iron - 74 + 4)));
        Villages.forgetStock();
        Villages.bedsForTests(v, level.getGameTime(), 0);
        List<Villages.Need> bedless = Villages.needs(level, v);
        Kit.log("sc15 with the iron in and nobody in a bed: age " + Villages.ageOf(v) + "; wants " + bedless);
        ok.that(Villages.ageOf(v) == Villages.Age.DIAMOND, "still the Diamond Age while its folk have no beds");
        ok.that(!bedless.isEmpty() && bedless.get(0).task() == Villages.Task.BUILD && bedless.get(0).what().contains("houses"), "the houses first: " + bedless);
        ok.that(bedless.stream().anyMatch(n -> n.task() == Villages.Task.OBSIDIAN && n.amount() == com.jrpetty.mcassistant.village.VillageMath.obsidianWanted(6))
            && bedless.stream().anyMatch(n -> n.task() == Villages.Task.DIAMOND && n.amount() == diamonds),
            "and meanwhile the gateway's obsidian and diamonds: " + bedless);
        ok.that(Villages.ageTrack(level, v).rows().stream().noneMatch(r -> r.what().contains("obsidian")), "the age's own list asks for no obsidian");
        com.jrpetty.mcassistant.entity.MineDemand.reshare(v);
        com.jrpetty.mcassistant.entity.MineDemand.Want wd = com.jrpetty.mcassistant.entity.MineDemand.wants(level, v)
            .get(com.jrpetty.mcassistant.entity.MineDemand.Ore.DIAMOND);
        ok.that(wd.short_() && wd.need() >= 2 * diamonds, "the works dig for them: " + wd);
        Villages.bedsForTests(v, level.getGameTime(), 6);
        List<Villages.Need> done = Villages.needs(level, v);
        Kit.log("sc15 with the iron in and a bed each: age " + Villages.ageOf(v) + "; wants " + done);
        ok.that(Villages.ageOf(v) == Villages.Age.NETHER, "into the Nether Age: " + Villages.ageOf(v));
        Villages.forgetStock();
        List<Villages.Need> nether = Villages.needs(level, v);
        Kit.log("sc15 the Nether Age asks for " + nether);
        java.util.Map<Villages.Task, Integer> by = new java.util.EnumMap<>(Villages.Task.class);
        for (Villages.Need n : nether) by.merge(n.task(), n.amount(), Integer::sum);
        ok.that(by.getOrDefault(Villages.Task.OBSIDIAN, 0) == com.jrpetty.mcassistant.village.VillageMath.obsidianWanted(6), "ten obsidian: " + by);
        ok.that(by.getOrDefault(Villages.Task.DIAMOND, 0) == diamonds, "twice the diamonds, the first half in hand: " + by);
        ok.that(nether.stream().anyMatch(n -> n.task() == Villages.Task.BUILD && n.what().contains("gateway")), "the gateway: " + nether);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ sc16 [econ32b] the climb home kept

    /**
     * [econ32b] A miner deep in a cave a hundred and thirty blocks off the shaft is still below in the works (its way up is
     * the works' to give it); and at bedtime its climb out is not put down as "work left for the morning", while a shift it
     * is still on down there is put down for a climb. (The long run's miners, their climbs cleared at bedtime, spent the night
     * in the drifts, sent up and put down again a dozen times a night: 307 "lost underground" in two days.)
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc16_climb_kept")
    public static void sc16_climb_kept(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6656000, 2);
        ServerLevel level = r.level();
        VillageFolkEntity f = r.miners().get(0);
        // A pocket in the rock, roofed, far out from the shaft and forty under the pithead.
        BlockPos spot = new BlockPos(r.sx() + 130, MineWorksGameTests.TOP - 40, r.sz());
        Kit.hold(level, spot.getX(), spot.getZ(), 16);
        helper.runAtTickTime(20, () -> {
        level.getChunk(spot.getX() >> 4, spot.getZ() >> 4);
        MineWorksGameTests.stone(level, spot.getX() - 3, spot.getY() - 1, spot.getZ() - 3, spot.getX() + 3, spot.getY() + 5, spot.getZ() + 3);
        for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) level.setBlock(spot.offset(dx, dy, 0), Blocks.AIR.defaultBlockState(), 2);
        f.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        });
        helper.runAtTickTime(120, () -> {                       // the sky's light gone from the pocket (the light is worked out over a few ticks)
        Kit.Expect ok = new Kit.Expect();
        f.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        boolean below = MineWorks.below(f);
        Kit.log("[VT] sc16 a hundred and thirty out, forty down: below in the works " + below + " at " + f.blockPosition().toShortString()
            + ", sky " + level.canSeeSky(f.blockPosition()) + ", shaft " + r.sx() + "," + r.sz());
        ok.that(below, "deep under the rock it is below in the works, however far out");
        try {
            java.lang.reflect.Method leave = VillageFolkEntity.class.getDeclaredMethod("leaveWorkForTheMorning");
            leave.setAccessible(true);
            level.setDayTime(8 * 24000L + 22000L);
            f.clearQueue();
            f.interject(Job.mine(spot.getY(), com.jrpetty.mcassistant.entity.MineStairs.OUT));
            leave.invoke(f);
            Job j = f.peekJob();
            Kit.log("[VT] sc16 at bedtime, climbing: job " + (j == null ? "-" : j.type() + ":" + j.arg()));
            ok.that(j != null && j.type() == Job.Type.MINE && com.jrpetty.mcassistant.entity.MineStairs.OUT.equals(j.arg()), "the climb is kept at bedtime");
            f.clearQueue();
            f.interject(Job.mine(spot.getY(), MineWorks.ARG));
            leave.invoke(f);
            j = f.peekJob();
            Kit.log("[VT] sc16 at bedtime, on a shift below: job " + (j == null ? "-" : j.type() + ":" + j.arg()));
            ok.that(j != null && j.type() == Job.Type.MINE && com.jrpetty.mcassistant.entity.MineStairs.OUT.equals(j.arg()), "a shift below is put down for a climb");
        } catch (ReflectiveOperationException e) {
            helper.fail("leaveWorkForTheMorning: " + e);
        }
        helper.assertTrue(ok.clean(), ok.summary());
        MineWorksGameTests.done(helper);
        });
    }

    // ============================================================ [econ32c] the cage

    /** [econ32c] A rig's works sunk to the copper level (51 blocks down), its landings cut, and the works' round run: the cage hung. */
    static MineWorksGameTests.Rig liftRig(GameTestHelper helper, int x, int miners) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, x, miners);
        ServerLevel level = r.level();
        com.jrpetty.mcassistant.entity.MineLift.forgetForTests(r.v());
        int copper = MineWorks.levelY(level, r.v(), MineWorks.COPPER);
        MineWorksGameTests.tower(r, copper - 3);
        MineWorks.sinkForTests(level, r.v(), 4 * ((MineWorksGameTests.TOP - copper) / 3) + 1, null);
        MineWorks.roomForTests(level, r.v(), MineWorks.COAL);
        MineWorks.roomForTests(level, r.v(), MineWorks.COPPER);
        MineWorks.tick(level, Villages.get(r.v()));
        return r;
    }

    private static boolean atStop(net.minecraft.world.entity.Entity e, com.jrpetty.mcassistant.entity.MineLift.Stop s) {
        return e.blockPosition().equals(s.board());
    }

    /**
     * [econ32c] The cage: hung in a works fifty-one blocks deep (a well down the pillar, its top capped under the headframe,
     * water at its foot, a window of bars and a lever at each stop); a miner rides it from the pithead to the copper level
     * and back up, each run a few seconds, unhurt; and a miner sent to the copper level for a shift takes the cage, not the
     * stair.
     */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "sc17_lift_ride")
    public static void sc17_lift_ride(GameTestHelper helper) {
        MineWorksGameTests.Rig r = liftRig(helper, 6660000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity m = r.miners().get(0);
        Kit.Expect ok = new Kit.Expect();
        List<com.jrpetty.mcassistant.entity.MineLift.Stop> stops = com.jrpetty.mcassistant.entity.MineLift.stops(v);
        Kit.log("[VT] sc17 the cage: " + com.jrpetty.mcassistant.entity.MineLift.report(v) + " stops " + stops);
        helper.assertTrue(stops.size() == 3, "three stops (the pithead, the coal and the copper levels): " + stops);
        com.jrpetty.mcassistant.entity.MineLift.Stop top = stops.get(0), deep = stops.get(2);
        int air = 0, rock = 0;
        for (int y = deep.y() + 1; y < MineWorksGameTests.TOP - 1; y++) if (level.getBlockState(new BlockPos(r.sx(), y, r.sz())).isAir()) air++; else rock++;
        boolean cap = level.getBlockState(new BlockPos(r.sx(), MineWorksGameTests.TOP - 1, r.sz())).getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock;
        // [tp47] The pool a block under the deepest stop's floor (a sump), the stop itself clear: riders at the deepest stop
        // stood in it getting in and out of the cage.
        boolean water = level.getBlockState(new BlockPos(r.sx(), deep.y() - 1, r.sz())).is(Blocks.WATER)
            && level.getBlockState(new BlockPos(r.sx(), deep.y(), r.sz())).isAir();
        boolean lever = level.getBlockState(deep.lever()).is(Blocks.LEVER);
        int bars = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (level.getBlockState(new BlockPos(r.sx() + dx, deep.y() + 1, r.sz() + dz)).is(Blocks.IRON_BARS)) bars++;
        // [tp48] At the deepest stop one of the window's three cells is the doorway over the pool, open three high for good.
        BlockPos door = com.jrpetty.mcassistant.entity.MineLift.doorwayForTests(v);
        boolean doorway = door != null && door.getY() == deep.y() && level.getBlockState(door).isAir() && level.getBlockState(door.above()).isAir()
            && level.getBlockState(door.above(2)).isAir();
        Kit.log("[VT] sc17 the well: " + air + " open, " + rock + " not; cap " + cap + ", water at its foot " + water + ", lever " + lever + ", bars at the copper stop " + bars
            + ", the doorway open " + doorway);
        ok.that(rock == 0 && cap && water && lever && bars == 2 && doorway, "the well open, capped, water at its foot, a lever, a window and the doorway at the stop");
        // Down and up.
        m.teleportTo(top.board().getX() + 0.5, top.board().getY(), top.board().getZ() + 0.5);
        float hp = m.getHealth();
        ok.that(com.jrpetty.mcassistant.entity.MineLift.ask(m, v, top.index(), deep.index()), "a ride asked for");
        int down = 0;
        while (com.jrpetty.mcassistant.entity.MineLift.state(m.getUUID()) != com.jrpetty.mcassistant.entity.MineLift.State.ARRIVED && down < 400) {
            com.jrpetty.mcassistant.entity.MineLift.runForTests(level, v, 1);
            down++;
        }
        boolean there = atStop(m, deep);
        com.jrpetty.mcassistant.entity.MineLift.done(m.getUUID());
        ok.that(com.jrpetty.mcassistant.entity.MineLift.ask(m, v, deep.index(), top.index()), "the ride up asked for");
        int up = 0;
        while (com.jrpetty.mcassistant.entity.MineLift.state(m.getUUID()) != com.jrpetty.mcassistant.entity.MineLift.State.ARRIVED && up < 400) {
            com.jrpetty.mcassistant.entity.MineLift.runForTests(level, v, 1);
            up++;
        }
        boolean back = atStop(m, top);
        com.jrpetty.mcassistant.entity.MineLift.done(m.getUUID());
        Kit.log("[VT] sc17 down in " + down + " ticks (at the copper stop " + there + "), up in " + up + " ticks (at the pithead " + back + "); health " + hp + " -> " + m.getHealth());
        ok.that(there && back, "carried down to the copper level and back up");
        ok.that(down < 100 && up < 100, "each run a few seconds: " + down + ", " + up + " ticks");
        ok.that(m.getHealth() >= hp, "unhurt");
        // A shift on the copper level: by the cage.
        com.jrpetty.mcassistant.entity.MineDemand.stockForTests(v, MineWorksGameTests.plenty());
        MineWorksGameTests.kit(m, Items.IRON_PICKAXE);
        MineWorksGameTests.zone(r, m, deep.y());
        com.jrpetty.mcassistant.entity.goal.WorksGoal.resetCountsForTests();
        MineWorksGameTests.fast(level);
        helper.assertTrue(ok.clean(), ok.summary());
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            MineWorksGameTests.keepAtIt(r, m);
            boolean deepNow = m.getY() <= deep.y() + 2;
            if ((!deepNow || com.jrpetty.mcassistant.entity.goal.WorksGoal.RIDES < 1) && tick[0] < 2400) {
                if (tick[0] % 400 == 0) Kit.log("[VT] sc17 @" + tick[0] + " at " + m.blockPosition().toShortString() + ": " + com.jrpetty.mcassistant.entity.goal.WorksGoal.stateForTests(m));
                return false;
            }
            Kit.log("[VT] sc17 on a shift after " + tick[0] + " ticks: at " + m.blockPosition().toShortString() + ", rides " + com.jrpetty.mcassistant.entity.goal.WorksGoal.RIDES
                + "; " + com.jrpetty.mcassistant.entity.goal.WorksGoal.timeLine());
            helper.assertTrue(deepNow && com.jrpetty.mcassistant.entity.goal.WorksGoal.RIDES >= 1, "down to the copper level for its shift by the cage");
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /**
     * [econ32c] A server stopped mid-ride: the cage forgotten with its rider halfway down the well. The rider falls into the
     * water at the well's foot, unhurt, and when the lift is next looked at it is put out at the nearest stop's landing.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "sc18_lift_restart")
    public static void sc18_lift_restart(GameTestHelper helper) {
        MineWorksGameTests.Rig r = liftRig(helper, 6664000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity m = r.miners().get(0);
        List<com.jrpetty.mcassistant.entity.MineLift.Stop> stops = com.jrpetty.mcassistant.entity.MineLift.stops(v);
        helper.assertTrue(stops.size() == 3, "the cage");
        com.jrpetty.mcassistant.entity.MineLift.Stop top = stops.get(0), deep = stops.get(2);
        m.teleportTo(top.board().getX() + 0.5, top.board().getY(), top.board().getZ() + 0.5);
        float hp = m.getHealth();
        com.jrpetty.mcassistant.entity.MineLift.ask(m, v, top.index(), deep.index());
        for (int i = 0; i < 200 && com.jrpetty.mcassistant.entity.MineLift.cageYForTests(v) > (top.y() + deep.y()) / 2.0; i++)
            com.jrpetty.mcassistant.entity.MineLift.runForTests(level, v, 1);
        double midway = m.getY();
        com.jrpetty.mcassistant.entity.MineLift.forgetForTests(v);          // the server stopped
        Kit.log("[VT] sc18 the cage forgotten with its rider at Y" + (int) midway + " in the well");
        helper.runAtTickTime(300, () -> {
            double fell = m.getY();
            MineWorks.tick(level, Villages.get(v));                         // the works looked at again
            com.jrpetty.mcassistant.entity.MineLift.watchForTests(level, v);
            com.jrpetty.mcassistant.entity.MineLift.Stop near = null;
            // [tp43] On the stop's landing: put out at its corner, it may have stepped to its place in the cage's queue since.
            for (com.jrpetty.mcassistant.entity.MineLift.Stop s : stops)
                if (m.blockPosition().getY() == s.y() && m.blockPosition().distManhattan(s.board()) <= 4) near = s;
            Kit.log("[VT] sc18 after: fell to Y" + (int) fell + ", then at " + m.blockPosition().toShortString() + " (a stop " + (near == null ? "none" : near.name())
                + "); health " + hp + " -> " + m.getHealth());
            helper.assertTrue(m.isAlive() && m.getHealth() >= hp - 0.01F, "unhurt: " + m.getHealth());
            helper.assertTrue(near != null, "put out at a stop's landing: " + m.blockPosition().toShortString());
            MineWorksGameTests.done(helper);
        });
    }

    /**
     * [econ32c] A player rides the cage by its levers and buttons: the pithead's lever takes it down to the next stop, and the
     * button by the coal level's lever takes it back up to the pithead. No command.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "sc19_lift_player")
    public static void sc19_lift_player(GameTestHelper helper) {
        MineWorksGameTests.Rig r = liftRig(helper, 6668000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        List<com.jrpetty.mcassistant.entity.MineLift.Stop> stops = com.jrpetty.mcassistant.entity.MineLift.stops(v);
        helper.assertTrue(stops.size() == 3, "the cage");
        com.jrpetty.mcassistant.entity.MineLift.Stop top = stops.get(0), coal = stops.get(1);
        net.minecraft.server.level.ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.teleportTo(level, top.board().getX() + 0.5, top.board().getY(), top.board().getZ() + 0.5, 0, 0);
        Kit.Expect ok = new Kit.Expect();
        ok.that(com.jrpetty.mcassistant.entity.MineLift.pull(level, p, top.lever()), "the pithead's lever is the cage's");
        p.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        p.getAbilities().mayfly = false;
        p.getAbilities().flying = false;
        Kit.log("[VT] sc19 the player's mode " + p.gameMode.getGameModeForPlayer() + ", creative " + p.isCreative() + ", may fly " + p.getAbilities().mayfly);
        int t = 0;
        boolean flew = false;
        while (com.jrpetty.mcassistant.entity.MineLift.state(p.getUUID()) != com.jrpetty.mcassistant.entity.MineLift.State.ARRIVED && t < 300) {
            com.jrpetty.mcassistant.entity.MineLift.runForTests(level, v, 1);
            if (com.jrpetty.mcassistant.entity.MineLift.state(p.getUUID()) == com.jrpetty.mcassistant.entity.MineLift.State.RIDING) flew |= p.getAbilities().mayfly;
            t++;
        }
        boolean down = atStop(p, coal);
        ok.that(flew && !p.getAbilities().mayfly, "let fly in the cage (not kicked for floating), and not after: " + flew + ", " + p.getAbilities().mayfly);
        boolean button = level.getBlockState(coal.button()).getBlock() instanceof net.minecraft.world.level.block.ButtonBlock;
        ok.that(button, "a button by the coal level's lever");
        ok.that(com.jrpetty.mcassistant.entity.MineLift.pull(level, p, coal.button()), "the coal level's button is the cage's");
        int u = 0;
        while (com.jrpetty.mcassistant.entity.MineLift.state(p.getUUID()) != com.jrpetty.mcassistant.entity.MineLift.State.ARRIVED && u < 300) {
            com.jrpetty.mcassistant.entity.MineLift.runForTests(level, v, 1);
            u++;
        }
        boolean up = atStop(p, top);
        Kit.log("[VT] sc19 the player: down to the coal level " + down + " (" + t + " ticks), up to the pithead " + up + " (" + u + " ticks) at " + p.blockPosition().toShortString());
        ok.that(down && up, "down by the lever, up by the button");
        helper.assertTrue(ok.clean(), ok.summary());
        MineWorksGameTests.done(helper);
    }

    /**
     * [econ32c] A mine dug before the cage: its works deep and its landings cut, nothing in the pillar; once the server has
     * the works loaded, the cage is hung in it within ten seconds, without the works' half-minute round.
     */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "sc20_lift_retrofit")
    public static void sc20_lift_retrofit(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6672000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        com.jrpetty.mcassistant.entity.MineLift.forgetForTests(v);
        int copper = MineWorks.levelY(level, v, MineWorks.COPPER);
        MineWorksGameTests.tower(r, copper - 3);
        MineWorks.sinkForTests(level, v, 4 * ((MineWorksGameTests.TOP - copper) / 3) + 1, null);
        MineWorks.roomForTests(level, v, MineWorks.COAL);
        MineWorks.roomForTests(level, v, MineWorks.COPPER);
        MineWorks.headForTests(level, v);
        boolean before = com.jrpetty.mcassistant.entity.MineLift.has(v) || level.getBlockState(new BlockPos(r.sx(), copper + 5, r.sz())).isAir();
        Kit.log("[VT] sc20 the old mine: a cage " + before);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            if (!com.jrpetty.mcassistant.entity.MineLift.has(v) && tick[0] < 600) return false;
            boolean well = level.getBlockState(new BlockPos(r.sx(), copper + 5, r.sz())).isAir();
            Kit.log("[VT] sc20 after " + tick[0] + " ticks: " + com.jrpetty.mcassistant.entity.MineLift.report(v) + "; the well open " + well);
            helper.assertTrue(!before && com.jrpetty.mcassistant.entity.MineLift.has(v) && well, "the cage hung in the old mine");
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /**
     * [lift457] The pool at the foot of the cage's well, one of its sides gone: with no stone in the stores to close it, it is let out, and not a
     * drop of it left in the works; with stone to be had, closed and filled again.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "sc29_lift_pool")
    public static void sc29_lift_pool(GameTestHelper helper) {
        MineWorksGameTests.Rig r = liftRig(helper, 6698000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        List<com.jrpetty.mcassistant.entity.MineLift.Stop> stops = com.jrpetty.mcassistant.entity.MineLift.stops(v);
        helper.assertTrue(stops.size() == 3, "the cage");
        BlockPos pool = new BlockPos(r.sx(), stops.get(2).y() - 1, r.sz());
        boolean full = level.getBlockState(pool).is(Blocks.WATER);
        for (BlockPos p : Villages.storeChests(level, v)) if (level.getBlockEntity(p) instanceof net.minecraft.world.Container c) c.clearContent();
        r.miners().get(0).removeMatching(st -> true, 9999);
        Villages.forgetStock();
        level.setBlock(pool.east(), Blocks.AIR.defaultBlockState(), 3);               // a side of it dug away
        helper.runAfterDelay(40, () -> {
            int out = wet(level, pool);
            MineWorks.tick(level, Villages.get(v));
            helper.runAfterDelay(80, () -> {
                int left = wet(level, pool);
                Market.intoStoresForTests(level, v, new ItemStack(Items.STONE_BRICKS, 32));
                Villages.forgetStock();
                MineWorks.tick(level, Villages.get(v));
                helper.runAfterDelay(40, () -> {
                    int again = wet(level, pool);
                    Kit.log("[VT] sc29 the pool full " + full + "; a side gone: " + out + " cells wet; looked at with no stone: " + left
                        + "; with stone: " + again + ", its side " + level.getBlockState(pool.east()));
                    helper.assertTrue(full, "the pool there");                 // (the works' own round may have let it out already)
                    helper.assertTrue(left == 0, "let out with nothing to close it: " + left + " cells wet");
                    helper.assertTrue(again == 1 && level.getBlockState(pool).is(Blocks.WATER), "closed and filled again: " + again);
                    MineWorksGameTests.done(helper);
                });
            });
        });
    }

    /** How many cells are wet within a dozen blocks of here. */
    private static int wet(ServerLevel level, BlockPos at) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-12, -8, -12), at.offset(12, 4, 12))) if (!level.getFluidState(p).isEmpty()) n++;
        return n;
    }

    /**
     * [econ32c] The landings' cache: with the cage and a hauler, the chests of the coal and copper landings are topped up
     * from the stores (twelve meals, sixteen torches each at the least), and a miner at the copper landing takes its breather's share.
     */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sc21_landing_cache")
    public static void sc21_landing_cache(GameTestHelper helper) {
        MineWorksGameTests.Rig r = liftRig(helper, 6676000, 5);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity m = r.miners().get(0), hauler = r.miners().get(1);
        hauler.setJob(StationTask.HAUL);
        com.jrpetty.mcassistant.entity.MineCache.resetForTests();
        Market.intoStoresForTests(level, v, new ItemStack(Items.BREAD, 64));
        Market.intoStoresForTests(level, v, new ItemStack(Items.TORCH, 64));
        Villages.forgetStock();
        List<com.jrpetty.mcassistant.entity.MineLift.Stop> stops = com.jrpetty.mcassistant.entity.MineLift.stops(v);
        helper.assertTrue(stops.size() == 3, "the cage");
        com.jrpetty.mcassistant.entity.MineLift.Stop coal = stops.get(1), deep = stops.get(2);
        com.jrpetty.mcassistant.entity.MineCache.restockForTests(level, v);
        int cf = com.jrpetty.mcassistant.entity.MineCache.countForTests(level, v, coal, true), ct = com.jrpetty.mcassistant.entity.MineCache.countForTests(level, v, coal, false);
        int df = com.jrpetty.mcassistant.entity.MineCache.countForTests(level, v, deep, true), dt = com.jrpetty.mcassistant.entity.MineCache.countForTests(level, v, deep, false);
        Kit.log("[VT] sc21 sent down: the coal landing " + cf + " meals, " + ct + " torches; the copper landing " + df + " meals, " + dt + " torches");
        Kit.Expect ok = new Kit.Expect();
        ok.that(cf == 12 && ct == 16 && df == 12 && dt == 16, "each landing's chest topped up: 12 meals, 16 torches");
        m.removeMatching(st -> st.is(Items.BREAD) || st.is(Items.TORCH), 999);
        java.util.function.Predicate<ItemStack> meal = st -> st.is(Items.BREAD) || st.is(Items.BAKED_POTATO) || st.is(Items.CARROT) || st.is(Items.APPLE)
            || st.is(Items.COOKED_BEEF) || st.is(Items.COOKED_PORKCHOP) || st.is(Items.COOKED_MUTTON) || st.is(Items.COOKED_CHICKEN)
            || st.is(Items.COOKED_COD) || st.is(Items.COOKED_SALMON) || st.is(Items.COOKED_RABBIT);
        int mealsBefore = m.countCarried(meal);
        m.teleportTo(deep.board().getX() + 0.5, deep.board().getY(), deep.board().getZ() + 0.5);
        com.jrpetty.mcassistant.entity.MineLift.Stop near = com.jrpetty.mcassistant.entity.MineCache.near(level, m);
        String took = near == null ? "-" : com.jrpetty.mcassistant.entity.MineCache.take(level, m, near);
        int bread = m.countCarried(meal), torches = m.countCarried(st -> st.is(Items.TORCH));
        Kit.log("[VT] sc21 the miner at the copper landing: cache " + (near == null ? "none" : near.name()) + "; took " + took + "; carries " + bread + " bread, " + torches + " torches");
        ok.that(near != null && near.index() == deep.index(), "the copper landing's cache by it");
        int fromChest = 12 - com.jrpetty.mcassistant.entity.MineCache.countForTests(level, v, deep, true);
        ok.that(bread >= 4 && torches == 16, "a breather's share taken: meals " + mealsBefore + " -> " + bread + ", " + torches + " torches");
        ok.that(fromChest == Math.max(0, 4 - mealsBefore), "the chest the less for it: " + fromChest + " meals out of it");
        // [cache438] Four of them at work on that level: the chest is kept by the head, out of no more than half the stores at a time; and one going by
        // the chest short of torches takes some without stopping for a breather.
        Market.intoStoresForTests(level, v, new ItemStack(Items.TORCH, 64));
        Market.intoStoresForTests(level, v, new ItemStack(Items.TORCH, 64));
        Villages.forgetStock();
        for (VillageFolkEntity f : r.miners()) if (f != hauler) com.jrpetty.mcassistant.entity.MineCache.at(v, f.getUUID(), com.jrpetty.mcassistant.entity.MineWorks.COPPER);
        com.jrpetty.mcassistant.entity.MineCache.restockForTests(level, v);
        int crewed = com.jrpetty.mcassistant.entity.MineCache.countForTests(level, v, deep, false);
        m.removeMatching(st -> st.is(Items.TORCH), 999);
        boolean by = com.jrpetty.mcassistant.entity.MineCache.passing(level, m), again = com.jrpetty.mcassistant.entity.MineCache.passing(level, m);
        int picked = m.countCarried(st -> st.is(Items.TORCH));
        Kit.log("[VT] sc21 with four at work there: " + crewed + " torches at the copper landing; one going by without any takes " + picked + (again ? ", and more a moment after" : ""));
        ok.that(crewed == 48, "torches by the head: " + crewed + " for four");
        ok.that(by && picked == 16 && !again, "and picked up on the way by: " + picked);
        helper.assertTrue(ok.clean(), ok.summary());
        MineWorksGameTests.done(helper);
    }

    /**
     * [econ32c] The chapel's ground kept over a restart: a Diamond Age town sets the chapel out; the server stops (the sites
     * of the buildings going up forgotten); the town's next look for the chapel's ground comes back to the same lot, not a
     * new one, so the half-raised chapel is finished where it stands; and once it is up the age asks for it no more.
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc22_chapel_kept")
    public static void sc22_chapel_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6680000, 150, 12, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        UUID v = folk.get(0).ownerId();
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        Villages.Site first = Villages.siteFor(level, v, "chapel");
        helper.assertTrue(first != null, "the chapel set out");
        // Half of it raised.
        BlockPos at = first.anchor();
        final int[] n = { 0 };
        int laid = com.jrpetty.mcassistant.entity.goal.BuildGoal.stampOnly(level, "chapel", at, first.facing(), 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK), pl -> (n[0]++ % 2) == 0);
        Villages.forgetSitesForTests(v);                                            // the server stopped and started
        Villages.Site again = Villages.siteFor(level, v, "chapel");
        Kit.log("[VT] sc22 the chapel set out at " + at.toShortString() + " (" + laid + " blocks laid); after a restart its ground "
            + (again == null ? "none" : again.anchor().toShortString()));
        Kit.Expect ok = new Kit.Expect();
        ok.that(again != null && again.anchor().equals(at) && again.facing() == first.facing(), "its own ground again after a restart");
        // A builder that could not get to it: the half-raised chapel keeps its ground; a hall with nothing laid gives its lot up.
        Villages.rejectSite(v, "chapel", level.getGameTime());
        Villages.Site still1 = Villages.siteFor(level, v, "chapel");
        Villages.Site hall = Villages.siteFor(level, v, "hall");
        Villages.rejectSite(v, "hall", level.getGameTime());
        boolean hallNote = com.jrpetty.mcassistant.village.Ledger.note(v, "age.site.hall") != null;
        Kit.log("[VT] sc22 a builder could not get to them: the chapel's ground " + (still1 == null ? "none" : still1.anchor().toShortString())
            + "; the hall (nothing laid) at " + (hall == null ? "none" : hall.anchor().toShortString()) + ", its note kept " + hallNote);
        ok.that(still1 != null && still1.anchor().equals(at), "the half-raised chapel keeps its ground");
        ok.that(hall != null && !hallNote, "a hall with nothing laid gives its lot up");
        boolean asked = Villages.needs(level, v).stream().anyMatch(x -> x.what().contains("chapel"));
        Villages.noteProject(v, "chapel", level.getGameTime());
        boolean still = Villages.needs(level, v).stream().anyMatch(x -> x.what().contains("chapel"));
        Villages.forgetSitesForTests(v);
        boolean note = com.jrpetty.mcassistant.village.Ledger.note(v, "age.site.chapel") != null;
        Kit.log("[VT] sc22 the age asks for a chapel: " + asked + " before, " + still + " once it is up; its ground's note kept " + note);
        ok.that(asked && !still && !note, "up: asked for no more, its note let go");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ [econ32d] the age's iron

    /**
     * [econ32d] The age's iron: a Diamond Age town of forty asks twice the Iron Age's iron of a town of twenty-four, not of
     * forty (128 bars, not 160), however it grows. And its iron level, worked a few days for five ore while the age waits
     * on iron, is left for the next iron level without waiting to be cut out; the mine's report says why. A rich week does
     * not move it on.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "sc23_iron_pace")
    public static void sc23_iron_pace(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 6684000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity m = r.miners().get(0);
        Kit.Expect ok = new Kit.Expect();
        // The target capped.
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        clearStores(level, v);
        Villages.forgetStock();
        int cap = 2 * com.jrpetty.mcassistant.village.VillageMath.ironWanted(Villages.AGE_FOLK);
        int iron = 0;
        for (Villages.Need n : Villages.needs(level, v)) if (n.task() == Villages.Task.IRON) iron = n.amount();
        Kit.log("[VT] sc23 the Diamond Age asks " + iron + " iron (the cap " + cap + ", a town of " + Villages.headcount(v) + ")");
        ok.that(iron > 0 && iron <= cap, "the age's iron within the cap: " + iron + " of " + cap);
        // The iron levels' pace.
        int y = MineWorks.levelY(level, v, MineWorks.IRON);
        MineWorksGameTests.tower(r, y - 3);
        MineWorks.sinkForTests(level, v, 4 * ((MineWorksGameTests.TOP - y) / 3) + 1, null);
        MineWorks.roomForTests(level, v, MineWorks.IRON);
        MineWorks.oreForTests(level, v, MineWorks.IRON, 60);
        long today = level.getDayTime() / 24000L;
        com.jrpetty.mcassistant.entity.IronPace.daysForTests(v, (today - 2) + ":30;" + (today - 1) + ":30");
        com.jrpetty.mcassistant.entity.IronPace.sinceForTests(v, today - 3);
        boolean richMoved = com.jrpetty.mcassistant.entity.IronPace.tickForTests(level, v);
        com.jrpetty.mcassistant.entity.IronPace.daysForTests(v, (today - 2) + ":3;" + (today - 1) + ":2");
        com.jrpetty.mcassistant.entity.IronPace.sinceForTests(v, today - 3);
        boolean poorMoved = com.jrpetty.mcassistant.entity.IronPace.tickForTests(level, v);
        boolean spent = MineLevels.spentForTests(level, v, MineWorks.IRON);
        List<String> plan = MineWorks.planForTests(level, v);
        List<String> report = MineWorks.report(level, v);
        String line = report.stream().filter(x -> x.startsWith("Iron from the iron levels")).findFirst().orElse("-");
        Kit.log("[VT] sc23 a rich week (60 ore in 3 days): moved on " + richMoved + "; a poor one (5): moved on " + poorMoved + ", the iron level worked out " + spent
            + "; plan " + plan + "; report: " + line);
        ok.that(!richMoved, "a rich week stays");
        ok.that(poorMoved && spent, "a poor week moves on to the next iron level");
        ok.that(plan.stream().anyMatch(x -> x.contains("second iron")), "the second iron level planned: " + plan);
        ok.that(line.contains("left for the next iron level"), "the report says why: " + line);
        helper.assertTrue(ok.clean(), ok.summary());
        MineWorksGameTests.done(helper);
    }

    // ============================================================ [econ32d] the age's building at the town's edge

    /**
     * [econ32d] An age's building no lot of the plan will take goes up at the town's edge once it has missed six looks:
     * past the town's buildings, its door to the town, off the fields; never before.
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc24_chapel_edge")
    public static void sc24_chapel_edge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6688000, 150, 12, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        UUID v = folk.get(0).ownerId();
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        Villages.Village vil = Villages.get(v);
        Villages.Site early = com.jrpetty.mcassistant.entity.AgeSites.edgeForTests(level, vil, "chapel");
        com.jrpetty.mcassistant.entity.AgeSites.bareForTests(v, "chapel", 5);
        Villages.Site at = com.jrpetty.mcassistant.entity.AgeSites.edgeForTests(level, vil, "chapel");
        Kit.Expect ok = new Kit.Expect();
        ok.that(early == null, "not at the first look with no lot");
        ok.that(at != null, "at the town's edge after six looks with no lot");
        if (at != null) {
            BlockPos c = vil.centre();
            int dx = at.anchor().getX() - c.getX(), dz = at.anchor().getZ() - c.getZ();
            int far = 0;
            for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(v))
                if (!b.structure().equals("fortify")) far = Math.max(far, (int) Math.sqrt(b.anchor().distSqr(new BlockPos(c.getX(), b.anchor().getY(), c.getZ()))));
            net.minecraft.core.Direction out = Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST)
                : (dz > 0 ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH);
            Kit.log("[VT] sc24 the chapel at the town's edge: " + at.anchor().toShortString() + " (" + dx + ", " + dz + " from the heart, the furthest building "
                + far + " out), its back " + at.facing() + ", on the fields " + Villages.onFarmland(v, dx, dz, 5, 11));
            ok.that(Math.sqrt(dx * dx + dz * dz) > far, "past the town's buildings");
            ok.that(at.facing() == out, "its back to the wilds, its door to the town: " + at.facing() + " vs " + out);
            ok.that(!Villages.onFarmland(v, dx, dz, 5, 11), "off the fields");
            // [begun484] A corner terrace half up there when the world was closed, and nobody back at it yet: the chapel goes somewhere else.
            BlockPos a = at.anchor();
            com.jrpetty.mcassistant.village.Ledger.note(v, "terrace/site/terrace4", a.getX() + "," + a.getY() + "," + a.getZ() + "," + at.facing().get3DDataValue() + ",13,1");
            com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
            com.jrpetty.mcassistant.entity.AgeSites.bareForTests(v, "chapel", 5);
            Villages.Site then = com.jrpetty.mcassistant.entity.AgeSites.edgeForTests(level, vil, "chapel");
            int[] t4 = com.jrpetty.mcassistant.entity.goal.BuildGoal.box("terrace4", a, at.facing(), false);
            int[] ch = then == null ? null : com.jrpetty.mcassistant.entity.goal.BuildGoal.box("chapel", then.anchor(), then.facing(), false);
            Kit.log("[VT] sc24 a terrace begun at " + a.toShortString() + " " + java.util.Arrays.toString(t4) + ": the chapel at "
                + (then == null ? null : then.anchor().toShortString()) + " " + java.util.Arrays.toString(ch));
            ok.that(ch != null && (ch[0] > t4[1] || ch[1] < t4[0] || ch[2] > t4[3] || ch[3] < t4[2]), "the chapel clear of the begun terrace");
        }
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /**
     * [near435] A city with houses out past two hundred blocks: its chapel goes up in a gap among them, not past the last one (a city of three
     * hundred had to walk two hundred and seventy blocks to it), and off its streets.
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc24b_chapel_in_a_gap")
    public static void sc24b_chapel_in_a_gap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6212000, 150, 12, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        UUID v = folk.get(0).ownerId();
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        Villages.Village vil = Villages.get(v);
        BlockPos c = vil.centre();
        for (int i = 0; i < 44; i++) {                                                  // two rings of houses, and one a long way out
            double ang = Math.PI * 2 * (i % 22) / 22, r = i < 22 ? 46 : 62;
            com.jrpetty.mcassistant.village.Ledger.built(v, "house", c.offset((int) Math.round(Math.cos(ang) * r), 0, (int) Math.round(Math.sin(ang) * r)),
                net.minecraft.core.Direction.NORTH);
        }
        com.jrpetty.mcassistant.village.Ledger.built(v, "house", c.offset(220, 0, 0), net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.AgeSites.bareForTests(v, "chapel", 5);
        Villages.Site at = com.jrpetty.mcassistant.entity.AgeSites.edgeForTests(level, vil, "chapel");
        helper.assertTrue(at != null, "a place for it");
        double off = Math.sqrt(at.anchor().distSqr(c));
        double nearest = Double.MAX_VALUE;
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(v))
            if (b.structure().equals("house")) nearest = Math.min(nearest, Math.sqrt(b.anchor().distSqr(at.anchor())));
        Kit.log("[VT] sc24b the city's chapel " + (int) off + " blocks from the square, at " + at.anchor().toShortString() + "; the nearest house " + (int) nearest + " off");
        helper.assertTrue(off < 130, "among the houses, not past the last of them: " + (int) off);
        helper.assertTrue(nearest > 8, "and clear of them: " + (int) nearest);
        // [flats436] And its block of flats, when no lot of the plan will take it.
        com.jrpetty.mcassistant.entity.AgeSites.bareForTests(v, "flats", 5);
        Villages.Site flats = com.jrpetty.mcassistant.entity.AgeSites.edgeForTests(level, vil, "flats");
        Kit.log("[VT] sc24b its flats at " + (flats == null ? "none" : flats.anchor().toShortString()));
        helper.assertTrue(flats != null && Math.sqrt(flats.anchor().distSqr(c)) < 130, "ground for its flats among the houses too");
        com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
        helper.succeed();
    }

    /** [strait483] Ground past the edge of a town's walking map: joined to it over dry land it will do, and with a river between it will not. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc24c_over_the_strait")
    public static void sc24c_over_the_strait(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6240000, 160, 8, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        Villages.Village vil = Villages.get(folk.get(0).ownerId());
        BlockPos c = vil.centre();
        int x = c.getX() + 148, z = c.getZ() + 6;
        boolean dry = com.jrpetty.mcassistant.entity.AgeSites.overlandForTests(level, vil, x, z);
        for (int dx = 130; dx <= 140; dx++) for (int dz = -12; dz <= 24; dz++) {
            BlockPos top = Kit.surface(level, c.getX() + dx, c.getZ() + dz).below();
            level.setBlock(top, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        }
        boolean across = com.jrpetty.mcassistant.entity.AgeSites.overlandForTests(level, vil, x, z);
        Kit.log("[VT] sc24c " + (x - c.getX()) + " out over dry land: " + dry + "; with a river between: " + across);
        com.jrpetty.mcassistant.entity.AgeSites.resetForTests();
        helper.assertTrue(dry && !across, "dry land will do (" + dry + "), the far shore will not (" + across + ")");
        helper.succeed();
    }

    /**
     * [econ32d] While the age waits on the mine, a fifth of the town is kept at it (at most sixteen): the miners are not the
     * trade with hands to spare for the infirmary, the diving or the kitchens. Not once the age asks nothing of the mine.
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "sc25_miners_share")
    public static void sc25_miners_share(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        com.jrpetty.mcassistant.entity.MineHands.forgetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6692000, 60, 10, StationTask.FARM);
        helper.assertTrue(!folk.isEmpty(), "the town");
        UUID v = folk.get(0).ownerId();
        Villages.ageForTests(v, Villages.Age.DIAMOND);
        boolean kept = com.jrpetty.mcassistant.entity.MineHands.kept(level, v);
        double at60 = com.jrpetty.mcassistant.entity.MineHands.share(v, 60), at200 = com.jrpetty.mcassistant.entity.MineHands.share(v, 200);
        for (int i = 0; i < folk.size(); i++) folk.get(i).setJob(i < 1 ? StationTask.MINE : StationTask.FARM);
        double short1 = Villages.share(v, StationTask.MINE);
        com.jrpetty.mcassistant.entity.MineHands.forgetForTests();
        Villages.ageForTests(v, Villages.Age.WOOD);
        boolean keptWood = com.jrpetty.mcassistant.entity.MineHands.kept(level, v);
        double wood = com.jrpetty.mcassistant.entity.MineHands.share(v, 60);
        Kit.log("[VT] sc25 the Diamond Age waits on the mine " + kept + ": the miners' share of 60 folk " + at60 + ", of 200 " + at200
            + "; one miner of " + folk.size() + ": " + short1 + " over its share; the Wood Age kept " + keptWood + ", share " + wood);
        Kit.Expect ok = new Kit.Expect();
        ok.that(kept && at60 == 12 && at200 == 16, "a fifth of the town at the mine, sixteen at most");
        ok.that(short1 <= -0.5, "one miner is short of the mine's share: " + short1);
        ok.that(!keptWood && wood == 0, "nothing kept once the age asks nothing of the mine");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /**
     * [econ32d] The morning's traders leave the diamonds the next age asks for in the stores: a Diamond Age town with its
     * own eight diamonds and eight more, and an empty treasury, sells none of them (the market's check compared the good's
     * test with the diamond item, never true, and sold eight a morning down to the age's own count).
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "sc26_diamonds_kept")
    public static void sc26_diamonds_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(7000);
        final int x = 6696000;
        Kit.hold(level, x, Z, 24);
        Kit.prepare(level, x, Z, 24);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkSpawnerBlock.raiseParty(level, heart, 0.0F, 8);
        Villages.Village v = Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
        helper.assertTrue(v != null, "a village");
        UUID id = v.id();
        Villages.ageForTests(id, Villages.Age.DIAMOND);
        List<BlockPos> stores = Villages.storeChests(level, id);
        helper.assertTrue(!stores.isEmpty(), "the village has its stores");
        net.minecraft.world.Container box = (net.minecraft.world.Container) level.getBlockEntity(stores.get(0));
        int slot = -1;
        for (int i = 0; i < box.getContainerSize() && slot < 0; i++) if (box.getItem(i).isEmpty()) slot = i;
        helper.assertTrue(slot >= 0, "room in the stores");
        box.setItem(slot, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 16));
        Villages.forgetStock();
        com.jrpetty.mcassistant.village.Ledger.takeCoins(id, com.jrpetty.mcassistant.village.Ledger.coins(id));
        int kept = com.jrpetty.mcassistant.entity.AgeOres.diamondsKept(id);
        int in = com.jrpetty.mcassistant.entity.Market.trade(level, v);
        int left = com.jrpetty.mcassistant.entity.Market.stock(level, id, st -> st.is(net.minecraft.world.item.Items.DIAMOND));
        Kit.log("[VT] sc26 the traders paid " + in + " coin; diamonds kept for the next age " + kept + ", left " + left + " of 16");
        helper.assertTrue(kept >= 16 && left == 16, "the next age's diamonds stay in the stores: " + left + " of 16 (kept " + kept + ")");
        helper.succeed();
    }

    // ============================================================ [econ32d] nobody on the headframe

    /** Ground a folk stands on, a block or so from the pithead's floor, off the headframe, with a way to the works' way in. */
    private static String ground(MineWorksGameTests.Rig r, VillageFolkEntity m, BlockPos p) {
        ServerLevel level = r.level();
        if (com.jrpetty.mcassistant.entity.MineRoof.onHeadframeForTests(level, r.v(), p)) return "on the headframe";
        if (p.getY() > MineWorksGameTests.TOP + 1) return "above the pithead's floor (Y" + p.getY() + ")";
        net.minecraft.world.level.block.state.BlockState under = level.getBlockState(p.below());
        // [stairs44] A landing's riser (a stair laid as its floor, its lower half) is ground as the flat of the landing is.
        boolean riser = under.getBlock() instanceof net.minecraft.world.level.block.StairBlock
            && under.getValue(net.minecraft.world.level.block.StairBlock.HALF) == net.minecraft.world.level.block.state.properties.Half.BOTTOM;
        if (under.is(net.minecraft.tags.BlockTags.LOGS) || under.is(net.minecraft.tags.BlockTags.LEAVES) || under.is(net.minecraft.tags.BlockTags.FENCES)
            || !riser && !under.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) return "not on ground (" + under.getBlock() + ")";
        // A way from it to the works' way in, the walk to the town (the rig's pithead stands on a tower over the flat).
        BlockPos in = com.jrpetty.mcassistant.entity.MineRoof.cellsForTests(level, r.v())[3];
        m.teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        m.setOnGround(true);                                    // (as its next tick would find it: a path is only made from the ground)
        net.minecraft.world.level.pathfinder.Path way = m.getNavigation().createPath(in, 1);
        if (!p.equals(in) && (way == null || !way.canReach())) return "no way to the works' way in at " + in.toShortString();
        return null;
    }

    /**
     * [econ32d] The headframe: the miners' plot is the pithead's floor, not the top of the headframe's beams (where the
     * heightmap put it); a miner put on the beams is put down on the pithead's floor within ten seconds by its own ticks; a
     * miner found in the well is put out on ground; and with every cell round the pithead's stop blocked, a rider still
     * steps out on ground further round, never on the headframe. Every cell a block or so from the floor, with a way to the
     * works' way in (the walk to the town).
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "sc27_off_the_headframe")
    public static void sc27_off_the_headframe(GameTestHelper helper) {
        MineWorksGameTests.Rig r = liftRig(helper, 6700000, 1);
        ServerLevel level = r.level();
        UUID v = r.v();
        VillageFolkEntity m = r.miners().get(0);
        com.jrpetty.mcassistant.entity.MineRoof.resetForTests();
        Kit.Expect ok = new Kit.Expect();
        BlockPos[] cells = com.jrpetty.mcassistant.entity.MineRoof.cellsForTests(level, v);
        helper.assertTrue(cells != null, "the works");
        int beams = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, r.sx(), r.sz());
        BlockPos plot = MineWorks.pithead(level, v, new BlockPos(r.sx(), 0, r.sz()));
        String floorWhy = ground(r, m, cells[0]), downWhy = ground(r, m, cells[1]);
        Kit.log("[VT] sc27 the headframe's top at Y" + beams + "; the miners' plot " + (plot == null ? "none" : plot.toShortString()) + ", the pithead's floor "
            + cells[0].toShortString() + " (" + (floorWhy == null ? "ground" : floorWhy) + "), put down at " + cells[1].toShortString() + " (" + (downWhy == null ? "ground" : downWhy) + ")");
        ok.that(beams >= MineWorksGameTests.TOP + 3, "a headframe over the shaft: its top at Y" + beams);
        ok.that(plot != null && plot.equals(cells[0]) && Math.abs(plot.getX() - r.sx()) <= 1 && Math.abs(plot.getZ() - r.sz()) <= 1, "the miners' plot is the pithead's floor: " + plot);
        ok.that(floorWhy == null, "the pithead's floor is ground: " + floorWhy);
        ok.that(downWhy == null, "the put-down cell is ground: " + downWhy);
        // In the well, not riding: put out at the pithead, on ground.
        com.jrpetty.mcassistant.entity.MineLift.done(m.getUUID());
        m.teleportTo(r.sx() + 0.5, MineWorksGameTests.TOP - 3, r.sz() + 0.5);
        com.jrpetty.mcassistant.entity.MineLift.watchForTests(level, v);
        BlockPos out = m.blockPosition();
        String outWhy = ground(r, m, out);
        // Every cell round the pithead's stop fenced off: still out on ground further round.
        com.jrpetty.mcassistant.entity.MineLift.Stop top = com.jrpetty.mcassistant.entity.MineLift.stops(v).get(0);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = 0; dy <= 1; dy++) {
            BlockPos p = top.board().offset(dx, dy, dz);
            if (Math.max(Math.abs(p.getX() - r.sx()), Math.abs(p.getZ() - r.sz())) <= 1) continue;
            if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.OAK_FENCE.defaultBlockState(), 2);
        }
        m.teleportTo(r.sx() + 0.5, MineWorksGameTests.TOP - 3, r.sz() + 0.5);
        com.jrpetty.mcassistant.entity.MineLift.watchForTests(level, v);
        BlockPos out2 = m.blockPosition();
        boolean out2Head = com.jrpetty.mcassistant.entity.MineRoof.onHeadframeForTests(level, v, out2);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = 0; dy <= 1; dy++) {
            BlockPos p = top.board().offset(dx, dy, dz);
            if (level.getBlockState(p).is(Blocks.OAK_FENCE)) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        }
        String out2Why = out2Head ? "on the headframe" : ground(r, m, out2);    // (its way checked with the fences taken down again)
        Kit.log("[VT] sc27 found in the well: put out at " + out.toShortString() + " (" + (outWhy == null ? "ground" : outWhy) + "); with the pithead fenced round, at "
            + out2.toShortString() + " (" + (out2Why == null ? "ground" : out2Why) + ")");
        ok.that(outWhy == null, "out of the well on ground: " + outWhy);
        ok.that(out2Why == null, "out of the well on ground with the pithead's cells taken: " + out2Why);
        // Stuck on the beams (its legs not its own): the guard's looks, a second apart, put it down on the third.
        m.teleportTo(r.sx() + 0.5, beams, r.sz() + 0.5);
        boolean first = false, second = false;
        com.jrpetty.mcassistant.entity.MineRoof.checkForTests(m, level);
        first = com.jrpetty.mcassistant.entity.MineRoof.onHeadframeForTests(level, v, m.blockPosition());
        com.jrpetty.mcassistant.entity.MineRoof.checkForTests(m, level);
        second = com.jrpetty.mcassistant.entity.MineRoof.onHeadframeForTests(level, v, m.blockPosition());
        com.jrpetty.mcassistant.entity.MineRoof.checkForTests(m, level);
        BlockPos put = m.blockPosition();
        String putWhy = ground(r, m, put);
        Kit.log("[VT] sc27 held on the beams: still up after one look " + first + ", two " + second + "; after three at " + put.toShortString()
            + " (" + (putWhy == null ? "ground" : putWhy) + "), put down " + com.jrpetty.mcassistant.entity.MineRoof.DOWNS);
        ok.that(first && second && com.jrpetty.mcassistant.entity.MineRoof.DOWNS == 1, "put down on the third look, not before");
        ok.that(putWhy == null, "put down on ground: " + putWhy);
        helper.assertTrue(ok.clean(), ok.summary());
        // On the beams: down within ten seconds, by its own ticks.
        m.teleportTo(r.sx() + 0.5, beams, r.sz() + 0.5);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            boolean up = com.jrpetty.mcassistant.entity.MineRoof.onHeadframeForTests(level, v, m.blockPosition())
                || m.getBlockY() > MineWorksGameTests.TOP + 1 || !m.onGround();
            if (up && tick[0] < 200) return false;
            String why = up ? "still on the headframe" : ground(r, m, m.blockPosition());
            Kit.log("[VT] sc27 put on the beams at Y" + beams + ": after " + tick[0] + " ticks at " + m.blockPosition().toShortString() + " ("
                + (why == null ? "ground" : why) + "), put down " + com.jrpetty.mcassistant.entity.MineRoof.DOWNS);
            helper.assertTrue(!up && tick[0] <= 200, "down off the headframe onto the pithead's ground within ten seconds: " + tick[0] + " ticks");
            helper.assertTrue(why == null, "down on ground: " + why);
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /**
     * [fuel459] A town past the ages that wait on iron, with one bar in its stores and timber short of what its houses want: its smelter with raw iron
     * in hand still gets a few logs to fire it with. Not with bars enough, nor out of the last of the timber. [second459] And with more smelters than
     * one smeltery has furnaces for, a second one is wanted, and not a third.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "sc30_iron_out")
    public static void sc30_iron_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SmelterFuel.resetForTests();
        SupplyLean.resetForTests();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6704000, 40, 30, StationTask.FARM);
        helper.assertTrue(folk.size() == 30, "the town");
        UUID v = folk.get(0).ownerId();
        VillageFolkEntity smelter = folk.get(0);
        smelter.setJob(StationTask.SMELT);
        Villages.ageForTests(v, Villages.Age.STONE);
        boolean kept = com.jrpetty.mcassistant.entity.MineHands.kept(level, v);
        String got = "";
        int[] logs = new int[3];
        for (int k = 0; k < 3; k++) {                                       // one bar and timber; bars enough; one bar and the last of the timber
            SmelterFuel.resetForTests();
            clearStores(level, v);
            Market.intoStoresForTests(level, v, new ItemStack(Items.IRON_INGOT, k == 1 ? 40 : 1));
            Market.intoStoresForTests(level, v, new ItemStack(Items.OAK_LOG, k == 2 ? 40 : 64));
            if (k != 2) Market.intoStoresForTests(level, v, new ItemStack(Items.OAK_LOG, 64));
            Villages.forgetStock();
            smelter.removeMatching(s -> AssistantEntity.SMELT_FUEL.test(s) || AssistantEntity.SMELTABLE_ORE.test(s), 999);
            smelter.insertItem(new ItemStack(Items.RAW_IRON, 16));
            SmelterFuel.fetch(smelter);
            logs[k] = smelter.countCarried(s -> s.is(net.minecraft.tags.ItemTags.LOGS));
            got += " " + logs[k];
        }
        com.jrpetty.mcassistant.village.Ledger.built(v, "smeltery", folk.get(0).villageCentre().offset(20, 0, 20), net.minecraft.core.Direction.SOUTH);
        boolean one = com.jrpetty.mcassistant.entity.Smelteries.anotherWantedForTests(v);
        for (VillageFolkEntity f : folk.subList(0, 14)) f.setJob(StationTask.SMELT);
        boolean many = com.jrpetty.mcassistant.entity.Smelteries.anotherWantedForTests(v);
        com.jrpetty.mcassistant.village.Ledger.built(v, "smeltery", folk.get(0).villageCentre().offset(-20, 0, 20), net.minecraft.core.Direction.SOUTH);
        boolean third = com.jrpetty.mcassistant.entity.Smelteries.anotherWantedForTests(v);
        Kit.log("[VT] sc30 kept for the age: " + kept + "; logs to the smelter:" + got + "; another smeltery for one hand " + one + ", for fourteen " + many
            + ", with two up " + third);
        helper.assertTrue(logs[0] > 0, "a few logs for its iron with the stores out of bars:" + got);
        helper.assertTrue(logs[2] == 0 || kept, "never the last of the timber:" + got);
        helper.assertTrue(logs[1] == 0 || kept, "nor with bars enough:" + got);
        helper.assertTrue(!one && many && !third, "a second smeltery for more hands than one has room for: " + one + ", " + many + ", " + third);
        helper.succeed();
    }

    /**
     * [fuel462] Short of coal and with bars of copper lying about, the smelters leave the copper be and take the iron; with coal in, or with next to no
     * copper, they fire it as they always did.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "sc31_last_of_the_charcoal")
    public static void sc31_last_of_the_charcoal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 6712000, 40, 4, StationTask.FARM);
        helper.assertTrue(folk.size() == 4, "the town");
        UUID v = folk.get(0).ownerId();
        VillageFolkEntity smelter = folk.get(0);
        smelter.setJob(StationTask.SMELT);
        Villages.ageForTests(v, Villages.Age.IRON);
        String got = "";
        boolean[] left = new boolean[3];
        int[] iron = new int[3], copper = new int[3];
        for (int k = 0; k < 3; k++) {                                       // no coal and copper in plenty; coal in; no coal and next to no copper
            clearStores(level, v);
            for (int i = 0; i < (k == 2 ? 0 : 4); i++) Market.intoStoresForTests(level, v, new ItemStack(Items.COPPER_INGOT, 64));
            for (int i = 0; i < (k == 1 ? 6 : 0); i++) Market.intoStoresForTests(level, v, new ItemStack(Items.COAL, 64));
            Market.intoStoresForTests(level, v, new ItemStack(Items.RAW_COPPER, 64));
            Market.intoStoresForTests(level, v, new ItemStack(Items.RAW_IRON, 12));
            Villages.forgetStock();
            com.jrpetty.mcassistant.entity.MineDemand.forgetForTests(v);
            com.jrpetty.mcassistant.entity.OreTrade.forgetForTests();
            left[k] = com.jrpetty.mcassistant.entity.OreTrade.leaves(level, v, new ItemStack(Items.RAW_COPPER));
            smelter.removeMatching(s -> AssistantEntity.SMELT_FUEL.test(s) || AssistantEntity.SMELTABLE_ORE.test(s), 999);
            com.jrpetty.mcassistant.entity.Links.ore(smelter, level);
            iron[k] = smelter.countCarried(s -> s.is(Items.RAW_IRON));
            copper[k] = smelter.countCarried(s -> s.is(Items.RAW_COPPER));
            got += " " + left[k] + "/" + iron[k] + "/" + copper[k];
            helper.assertTrue(!com.jrpetty.mcassistant.entity.OreTrade.leaves(level, v, new ItemStack(Items.RAW_IRON)), "iron is never left");
        }
        Kit.log("[VT] sc31 copper left, iron and copper taken to the furnace:" + got);
        helper.assertTrue(left[0] && !left[1] && !left[2], "copper left only with no coal and bars in plenty:" + got);
        helper.assertTrue(iron[0] == 12 && copper[0] == 0, "the iron taken and the copper not:" + got);
        helper.assertTrue(copper[1] > 0 && copper[2] > 0, "and fired as ever otherwise:" + got);
        helper.succeed();
    }
}
