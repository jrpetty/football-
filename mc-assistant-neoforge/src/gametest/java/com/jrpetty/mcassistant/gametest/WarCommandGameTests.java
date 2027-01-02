package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Armies;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Battles;
import com.jrpetty.mcassistant.entity.Campaigns;
import com.jrpetty.mcassistant.entity.Companies;
import com.jrpetty.mcassistant.entity.Envoys;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Plunder;
import com.jrpetty.mcassistant.entity.SiegeWorks;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WarAndPeace;
import com.jrpetty.mcassistant.entity.WarBar;
import com.jrpetty.mcassistant.entity.Treaties;
import com.jrpetty.mcassistant.entity.PastWars;
import com.jrpetty.mcassistant.entity.WarChest;
import com.jrpetty.mcassistant.entity.WarCommand;
import com.jrpetty.mcassistant.entity.WarCrimes;
import com.jrpetty.mcassistant.entity.WarOrders;
import com.jrpetty.mcassistant.entity.WarSafety;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.village.BattleModel;
import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [warcommand] What an army costs and what it is told: the day's pay out of the war chest and the treasury, desertion and
 * mutiny when it is not paid, the levy kitted out of the armoury else bought at the going price, the bill before the muster
 * matching what was paid, the formation changed, a stretch of wall chosen for the sappers, the countryside and the stores
 * raided into the carts and home as real goods, soldiers turned on townsfolk and what it costs the town, quarter and the
 * sack at the taking, a shaken company refusing, two companies under two orders, and two towns no player leads paying the
 * same way.
 *
 * <p>Its own x band: 13,700,000 to 13,760,000, z 66000; towns 260 blocks apart.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WarCommandGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 66000;
    private static final int APART = 260;

    private static Villages.Village town(ServerLevel level, int x, int n) {
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkSpawnerBlock.raiseParty(level, heart, 0.0F, n);
        return Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
    }

    private static void start(ServerLevel level) {
        Kit.reset(level);
        WarAndPeace.resetForTests();
        Campaigns.resetForTests();
        Companies.resetForTests();
        WarCommand.resetForTests();
        SiegeWorks.resetForTests(level);
        Campaigns.hurryForTests(true);
        Campaigns.watchForTests(false);
        Battles.deathsForTests(0);
        Battles.parleyForTests(false);
        WarCommand.captainsForTests(false);
        WarChest.autoForTests(false);
        level.setDayTime(40L * 24000L + 1200L);
    }

    private static void war(ServerLevel level, Villages.Village a, Villages.Village b) {
        long day = level.getDayTime() / 24000L;
        Ledger.relate(a.id(), b.id(), -70 - Ledger.relation(a.id(), b.id()));
        WarAndPeace.declare(level, a.id(), b.id(), day, WarAndPeace.Goal.TRIBUTE, 20, "twenty coins in tribute");
        WarAndPeace.backdateForTests(a.id(), b.id(), 3);
    }

    /** So many grown folk to the watch; {@code armed}: a sword, iron and a shield, else nothing at all in hand or on. */
    private static List<VillageFolkEntity> guards(UUID v, int n, boolean armed) {
        List<VillageFolkEntity> out = new ArrayList<>();
        UUID elder = Villages.elder(v);
        for (AssistantEntity a : Villages.folkOf(v)) {
            if (out.size() >= n || !(a instanceof VillageFolkEntity f) || f.isBaby() || f.getUUID().equals(elder)) continue;
            f.ensurePersona();
            f.setJob(AssistantEntity.StationTask.GUARD);
            f.setItemSlot(EquipmentSlot.MAINHAND, armed ? new ItemStack(Items.IRON_SWORD) : ItemStack.EMPTY);
            f.setItemSlot(EquipmentSlot.CHEST, armed ? new ItemStack(Items.IRON_CHESTPLATE) : ItemStack.EMPTY);
            f.setItemSlot(EquipmentSlot.OFFHAND, armed ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY);
            if (!armed) for (ItemStack s : f.getInventoryItems()) {
                if (s.getItem() instanceof net.minecraft.world.item.SwordItem || s.getItem() instanceof net.minecraft.world.item.AxeItem
                    || s.getItem() instanceof net.minecraft.world.item.ArmorItem || s.getItem() instanceof net.minecraft.world.item.ShieldItem) s.setCount(0);
            }
            out.add(f);
        }
        return out;
    }

    /** The treasury set to so many coins (the rest out, or more in), the war chest empty. */
    private static void treasury(UUID v, int coins) {
        Ledger.takeCoins(v, Ledger.coins(v));
        if (coins > 0) Ledger.addCoins(v, coins);
        WarChest.fund(v, -1_000_000);
    }

    /** The first store chest's first empty slots filled with these. */
    private static void stock(ServerLevel level, Villages.Village v, ItemStack... what) {
        List<BlockPos> stores = Villages.storeChests(level, v.id());
        if (stores.isEmpty()) return;
        Container c = (Container) level.getBlockEntity(stores.get(0));
        int k = 0;
        for (ItemStack s : what) {
            while (k < c.getContainerSize() && !c.getItem(k).isEmpty()) k++;
            if (k >= c.getContainerSize()) break;
            c.setItem(k++, s.copy());
        }
        c.setChanged();
    }

    /** Every plain stack of these out of the town's stores. */
    private static void clearStores(ServerLevel level, Villages.Village v, java.util.function.Predicate<ItemStack> what) {
        for (BlockPos p : Villages.storeChests(level, v.id())) {
            if (!(level.getBlockEntity(p) instanceof Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) if (what.test(c.getItem(i))) c.setItem(i, ItemStack.EMPTY);
            c.setChanged();
        }
    }

    private static int count(ServerLevel level, UUID v, Item it) {
        return Market.stock(level, v, s -> s.is(it));
    }

    /** The two towns at war and their armies mustered, the campaign held at the muster. */
    private static Campaigns.Campaign mustered(ServerLevel level, Villages.Village a, Villages.Village b, boolean siege) {
        war(level, a, b);
        Campaigns.Campaign c = Campaigns.beginForTests(level, a, b, false, siege);
        Campaigns.nextForTests(level, c);
        Campaigns.holdForTests(c, true);
        return c;
    }

    private static void spirits(UUID town, int m) {
        for (Companies.Company co : Companies.of(town)) Companies.moraleForTests(co, m);
    }

    // ------------------------------------------------------------------ wcm01

    /**
     * The day's pay: the army's day of wages comes out of the war chest first, then the treasury, every coin of it into the
     * soldiers' own purses (the Captain three soldiers' worth), and it is written up as the war's spending. Sellswords cost
     * more a head than the town's own.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm01_wages")
    public static void wcm01_wages(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13700000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 6, true);
            treasury(a.id(), 4000);
            int chest = WarChest.fund(a.id(), 300);
            helper.assertTrue(chest == 300, "300 set aside in the war chest: " + chest);
            Campaigns.Campaign c = mustered(level, a, b, false);
            Armies.Army army = c.army(0);
            helper.assertTrue(army != null && army.size() > 0, "a's army mustered");
            int due = WarChest.dailyWages(army), base = WarChest.base(a.id());
            Armies.Fighter cap = army.officer(Armies.Rank.CAPTAIN);
            helper.assertTrue(cap != null && WarChest.wage(army, cap) >= base * 3, "the Captain draws three soldiers' pay: " + (cap == null ? "none" : WarChest.wage(army, cap)) + " vs " + base);
            int purse0 = cap != null && level.getEntity(cap.id()) instanceof VillageFolkEntity e ? e.purse() : 0;
            int coins0 = Ledger.coins(a.id()), chest0 = WarChest.chest(a.id()), wages0 = WarChest.spentOn(a.id(), "wages"), food0 = WarChest.spentOn(a.id(), "rations");
            WarChest.Day d = WarChest.payDay(level, c, 0);
            int coins1 = Ledger.coins(a.id()), chest1 = WarChest.chest(a.id());
            int purse1 = cap != null && level.getEntity(cap.id()) instanceof VillageFolkEntity e ? e.purse() : 0;
            Kit.log("wcm01 due " + due + " (base " + base + "), day " + d + "; treasury " + coins0 + " -> " + coins1 + ", chest " + chest0 + " -> " + chest1
                + ", the Captain's purse " + purse0 + " -> " + purse1);
            helper.assertTrue(d.due() == due && d.paid() == due, "the day's pay paid in full: " + d.paid() + " of " + d.due() + " (wanted " + due + ")");
            int bread = WarChest.spentOn(a.id(), "rations") - food0;
            helper.assertTrue(coins0 - coins1 == d.paid() + bread, "the treasury down by the day's pay (and any bread bought): " + (coins0 - coins1) + " vs " + d.paid() + "+" + bread);
            helper.assertTrue(chest0 - chest1 == Math.min(chest0, d.paid() + bread), "the war chest drawn first: " + chest0 + " -> " + chest1);
            helper.assertTrue(WarChest.spentOn(a.id(), "wages") - wages0 == d.paid(), "written up as the war's wages");
            helper.assertTrue(purse1 - purse0 == WarChest.wage(army, cap), "the Captain's pay into its own purse: " + (purse1 - purse0));
            helper.assertTrue(WarChest.mercWage(a.id()) > base, "a sellsword dearer than a soldier: " + WarChest.mercWage(a.id()) + " vs " + base);
            CompoundTag page = WarChest.page(level, a.id(), null);
            helper.assertTrue(page.getInt("burn") >= due && page.getList("forecast", 3).size() == 11, "the pay chest page: the burn and a ten-day forecast: " + page.getInt("burn"));
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm02

    /**
     * Unpaid: an empty treasury pays nobody; the soldiers grumble and lose heart, owed two days they desert (out of the army
     * and home), owed four with most unpaid the army mutinies and marches itself home. Sent without kit, the levy is down as
     * unarmed and weaker in the line.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm02_desert")
    public static void wcm02_desert(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13704000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, false);
            guards(b.id(), 6, true);
            treasury(a.id(), 0);
            clearStores(level, a, s -> s.getItem() instanceof net.minecraft.world.item.SwordItem || s.getItem() instanceof net.minecraft.world.item.ArmorItem
                || s.getItem() instanceof net.minecraft.world.item.ShieldItem || s.is(Items.IRON_INGOT) || s.is(Items.COBBLESTONE) || s.is(Items.LEATHER));
            Campaigns.Campaign c = mustered(level, a, b, false);
            Armies.Army army = c.army(0);
            helper.assertTrue(army != null, "a's army mustered");
            int unarmed = WarChest.unarmed(a.id());
            helper.assertTrue(unarmed > 0, "with no kit and no coin, the levy goes unarmed: " + unarmed);
            int weak = 0;
            for (Armies.Fighter f : army.fighters()) if (f.power() <= BattleModel.power(BattleModel.NO_BLADE, 0, false, false, true)) weak++;
            helper.assertTrue(weak > 0, "unarmed levies are weak in the line");
            int size0 = army.fighters().size(), morale0 = army.morale();
            WarChest.deserterForTests(true);
            WarChest.Day d1 = WarChest.payDay(level, c, 0);
            helper.assertTrue(d1.paid() == 0 && d1.due() > 0 && d1.deserted() == 0, "day one: nothing paid, nobody gone yet: " + d1);
            helper.assertTrue(army.morale() < morale0, "the unpaid army loses heart: " + morale0 + " -> " + army.morale());
            WarChest.Day d2 = WarChest.payDay(level, c, 0);
            Kit.log("wcm02 size " + size0 + ", day 1 " + d1 + ", day 2 " + d2 + ", morale " + morale0 + " -> " + army.morale());
            helper.assertTrue(d2.deserted() > 0 && army.fighters().size() < size0, "owed two days, they desert: " + d2.deserted());
            for (Armies.Fighter f : army.fighters()) helper.assertTrue(f.rank() == Armies.Rank.CAPTAIN || f.role() == BattleModel.Role.MEDIC || !f.town().equals(a.id())
                || WarChest.owedDays(a.id(), f.id()) < 2, "nobody owed two days stays, but the Captain");
            WarChest.payDay(level, c, 0);
            WarChest.Day d4 = WarChest.payDay(level, c, 0);
            Kit.log("wcm02 day 4 " + d4 + ", stage " + c.stage());
            helper.assertTrue(d4.mutiny() && c.stage() == Campaigns.Stage.HOME, "owed four days, the army mutinies and goes home: " + d4 + " " + c.stage());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm03

    /**
     * Kit, and the bill: swords and armour out of the armoury where it has them, the rest bought of a neutral town at its
     * price (the coin into its treasury, the pieces out of its stores); and what the bill said before the muster is what was
     * paid: the kit to the coin, the bread a day to the coin, the wages within the odd officer.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm03_equip_bill")
    public static void wcm03_equip_bill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13708000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8), n = town(level, x - APART, 8);
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(n != null && !n.id().equals(a.id()) && !n.id().equals(b.id()), "a neutral town");
            guards(a.id(), 8, false);
            guards(b.id(), 6, true);
            treasury(a.id(), 5000);
            java.util.function.Predicate<ItemStack> kit = s -> s.getItem() instanceof net.minecraft.world.item.SwordItem || s.getItem() instanceof net.minecraft.world.item.ArmorItem
                || s.getItem() instanceof net.minecraft.world.item.ShieldItem;
            clearStores(level, a, kit);
            clearStores(level, n, kit);
            stock(level, a, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_CHESTPLATE));
            stock(level, n, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD),
                new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD),
                new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_CHESTPLATE),
                new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_CHESTPLATE),
                new ItemStack(Items.SHIELD, 1), new ItemStack(Items.SHIELD, 1), new ItemStack(Items.SHIELD, 1), new ItemStack(Items.SHIELD, 1),
                new ItemStack(Items.SHIELD, 1), new ItemStack(Items.SHIELD, 1), new ItemStack(Items.SHIELD, 1), new ItemStack(Items.SHIELD, 1));
            war(level, a, b);
            WarChest.Bill bill = WarChest.bill(level, a, 0);
            int nSwords0 = count(level, n.id(), Items.IRON_SWORD), nCoins0 = Ledger.coins(n.id());
            Campaigns.Campaign c = Campaigns.beginForTests(level, a, b, false, false);
            Campaigns.nextForTests(level, c);
            Campaigns.holdForTests(c, true);
            Armies.Army army = c.army(0);
            helper.assertTrue(army != null, "a's army mustered");
            int kitPaid = WarChest.spentOn(a.id(), "kit");
            int nSwords1 = count(level, n.id(), Items.IRON_SWORD), nCoins1 = Ledger.coins(n.id());
            int foodDay = WarChest.mouths(army) * WarChest.RATIONS * WarChest.rationPrice();
            Kit.log("wcm03 bill: " + bill.line() + " | from stores " + bill.fromStores() + "; paid " + kitPaid + "; neutral swords " + nSwords0 + " -> " + nSwords1
                + ", its treasury " + nCoins0 + " -> " + nCoins1 + "; army " + army.size() + " wages " + WarChest.dailyWages(army) + " food " + foodDay
                + "; a's swords left " + count(level, a.id(), Items.IRON_SWORD));
            helper.assertTrue(bill.swords() > 0 && bill.armour() > 0, "the bill counts the soldiers wanting swords and armour: " + bill.line());
            helper.assertTrue(bill.fromStores() >= 3, "three pieces out of the armoury first: " + bill.fromStores());
            helper.assertTrue(count(level, a.id(), Items.IRON_SWORD) == 0 && count(level, a.id(), Items.IRON_CHESTPLATE) == 0, "the armoury's own taken first");
            helper.assertTrue(nSwords1 < nSwords0, "the rest bought of the neutral town's stores: " + nSwords0 + " -> " + nSwords1);
            helper.assertTrue(kitPaid > 0 && nCoins1 - nCoins0 >= kitPaid * 9 / 10, "paid at full price into the seller's treasury: " + kitPaid + " / " + (nCoins1 - nCoins0));
            helper.assertTrue(kitPaid == bill.kitCoins(), "the bill's kit is what was paid: " + bill.kitCoins() + " vs " + kitPaid);
            helper.assertTrue(bill.soldiers() == army.size(), "the bill's soldiers are the army: " + bill.soldiers() + " vs " + army.size());
            helper.assertTrue(bill.foodDay() == foodDay, "the bill's bread a day is the army's: " + bill.foodDay() + " vs " + foodDay);
            int wages = WarChest.dailyWages(army);
            helper.assertTrue(Math.abs(bill.wagesDay() - wages) * 5 <= Math.max(5, wages), "the bill's wages within a fifth of the army's: " + bill.wagesDay() + " vs " + wages);
            int armed = 0;
            for (Armies.Fighter f : army.fighters()) if (level.getEntity(f.id()) instanceof VillageFolkEntity e && !e.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) armed++;
            helper.assertTrue(armed >= Math.min(army.fighters().size(), 8), "the levy wears what was bought: " + armed + " of " + army.fighters().size());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm04

    /**
     * The formation: every one of the battle model's shapes and the new ones (a column, a shield roof) on the page with what
     * they let through and how fast they go; the army told to re-form does, the shape kept for its next battle; a column is
     * quicker on the road than a line, a shield roof takes arrows on its shields.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm04_formation")
    public static void wcm04_formation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13712000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 6, true);
            treasury(a.id(), 3000);
            Campaigns.Campaign c = mustered(level, a, b, false);
            Armies.Army army = c.army(0);
            CompoundTag page = WarOrders.page(level, a.id());
            List<String> ids = new ArrayList<>();
            for (int i = 0; i < page.getList("formations", 10).size(); i++) ids.add(page.getList("formations", 10).getCompound(i).getString("id"));
            for (BattleModel.Formation f : BattleModel.Formation.values()) helper.assertTrue(ids.contains(f.name()), "the page offers " + f);
            helper.assertTrue(ids.contains("COLUMN") && ids.contains("TESTUDO") && ids.contains("CRESCENT") && ids.contains("SKIRMISH"), "column, shield roof, crescent, skirmish line");
            String said = WarOrders.formation(level, a.id(), BattleModel.Formation.TESTUDO, "the test");
            helper.assertTrue(army.formation() == BattleModel.Formation.TESTUDO, "re-formed in a shield roof: " + said);
            helper.assertTrue(BattleModel.underArrows(BattleModel.Formation.TESTUDO) < BattleModel.underArrows(BattleModel.Formation.SHIELD_WALL), "a shield roof lets fewer arrows through");
            double slow = WarChest.paceOf(army);
            WarOrders.formation(level, a.id(), BattleModel.Formation.COLUMN, "the test");
            double quick = WarChest.paceOf(army);
            helper.assertTrue(army.formation() == BattleModel.Formation.COLUMN && quick > slow, "a column quicker on the road: " + slow + " -> " + quick);
            helper.assertTrue("COLUMN".equals(Ledger.note(a.id(), "war.prefers")), "the shape kept for the next battle");
            WarOrders.formation(level, a.id(), BattleModel.Formation.CRESCENT, "the test");
            Kit.log("wcm04 " + said + "; pace " + slow + " / " + quick + "; now " + army.formation());
            helper.assertTrue(army.formation() == BattleModel.Formation.CRESCENT, "and again: a crescent");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm05

    /**
     * The wall: before the siege, "bring down the wall" on the stretch left of the gate sets the sappers' mine under that
     * stretch; told the right instead (the mine not begun), it moves there. Man the engines, with none in the field, says so.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm05_walls")
    public static void wcm05_walls(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarSafety.damageForTests(true);
        int x = 13716000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8);
        int wx = x + 60;
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 6, true);
            treasury(a.id(), 3000);
            Kit.hold(level, wx, Z, 48);
            int g = wall(level, wx, Z, 22);
            Campaigns.Campaign c = mustered(level, a, b, true);
            WarOrders.stageForTests(c, Campaigns.Stage.SIEGE_CAMP);
            SiegeWorks.Siege s = WarOrders.gateForTests(a.id(), b.id(), new BlockPos(wx, g, Z), Direction.WEST);
            spirits(a.id(), 90);
            WarOrders.Given bomb = WarOrders.give(level, a.id(), WarOrders.Order.BOMBARD, null, WarOrders.Section.LEFT, null, "the test", true);
            helper.assertTrue(!bomb.done() && bomb.words().contains("engines"), "no engines: says so: " + bomb.words());
            WarOrders.Given left = WarOrders.give(level, a.id(), WarOrders.Order.DESTROY_WALLS, null, WarOrders.Section.LEFT, null, "the test", true);
            helper.assertTrue(left.done() && s.mine() != null, "the mine begun: " + left.words());
            int zl = s.mine().face().column().getZ();
            BlockPos markL = WarOrders.mark(level, c, 0, WarOrders.Section.LEFT);
            WarOrders.Given right = WarOrders.give(level, a.id(), WarOrders.Order.DESTROY_WALLS, null, WarOrders.Section.RIGHT, null, "the test", true);
            int zr = s.mine().face().column().getZ();
            Kit.log("wcm05 left: " + left.words() + " (mine z " + (zl - Z) + ", mark " + (markL == null ? "none" : markL.getX() - wx + "," + (markL.getZ() - Z)) + "); right: "
                + right.words() + " (mine z " + (zr - Z) + ")");
            // The gate's outside is the west; left of it, looking out, is north (z less).
            helper.assertTrue(Math.abs(zl - (Z - WarOrders.Section.LEFT.along)) <= 1, "the mine under the stretch left of the gate: z " + (zl - Z));
            helper.assertTrue(Math.abs(zr - (Z - WarOrders.Section.RIGHT.along)) <= 1, "moved under the stretch right of the gate: z " + (zr - Z));
            helper.assertTrue(markL != null && Math.abs(markL.getX() - wx) <= 1, "the mark on the wall's outer face: " + markL);
            helper.assertTrue(WarOrders.of(a.id()).siege() == WarOrders.Order.DESTROY_WALLS && WarOrders.of(a.id()).section() == WarOrders.Section.RIGHT, "the standing siege order and its stretch");
            helper.succeed();
        });
    }

    /** A wall along z, its outer face to the west at x0: three thick, four high; the ground round it cleared. */
    private static int wall(ServerLevel level, int x0, int z0, int half) {
        int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 - 10, z0);
        for (int x = x0 - 30; x <= x0 + 8; x++) for (int z = z0 - half - 4; z <= z0 + half + 4; z++) {
            level.setBlock(new BlockPos(x, g - 1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            for (int y = g; y < g + 10; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        for (int z = z0 - half; z <= z0 + half; z++) for (int dx = 0; dx < 3; dx++) for (int y = g; y < g + 4; y++)
            level.setBlock(new BlockPos(x0 + dx, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        return g;
    }

    // ------------------------------------------------------------------ wcm06

    /**
     * The raid: the ripe fields round the enemy town reaped into the carts (the plants trampled back), its beasts driven
     * off on the army's leads, a share of its stores carried off (what it lost is what the carts hold); home, every bit of
     * it into the town's own stores, the leads too.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm06_raid")
    public static void wcm06_raid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarSafety.damageForTests(true);
        int x = 13720000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8);
        List<BlockPos> crops = new ArrayList<>();
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 6, true);
            treasury(a.id(), 3000);
            Campaigns.Campaign c = mustered(level, a, b, true);
            WarOrders.stageForTests(c, Campaigns.Stage.SIEGE_CAMP);
            spirits(a.id(), 90);
            Armies.Army army = c.army(0);
            BlockPos heart = b.centre();
            for (int dx = 20; dx < 24; dx++) for (int dz = 20; dz < 24; dz++) {
                BlockPos top = Kit.surface(level, heart.getX() + dx, heart.getZ() + dz);
                level.setBlock(top.below(), Blocks.FARMLAND.defaultBlockState(), 2);
                level.setBlock(top, ((CropBlock) Blocks.WHEAT).getStateForAge(7), 2);
                crops.add(top);
            }
            for (int k = 0; k < 2; k++) {
                Cow cow = EntityType.COW.create(level);
                BlockPos at = Kit.surface(level, heart.getX() + 26 + k, heart.getZ() + 18);
                cow.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                level.addFreshEntity(cow);
            }
            // The army out in their country: its soldiers by the farms.
            for (Armies.Fighter f : army.fighters()) {
                if (level.getEntity(f.id()) instanceof VillageFolkEntity e) {
                    BlockPos at = Kit.surface(level, heart.getX() + 24, heart.getZ() + 16);
                    e.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                }
            }
            WarOrders.supplyForTests(army, Items.LEAD, 3);
            stock(level, b, new ItemStack(Items.BREAD, 36), new ItemStack(Items.IRON_INGOT, 12));
            int wheat0 = WarOrders.carriedForTests(army, Items.WHEAT);
            WarOrders.Given raid = WarOrders.give(level, a.id(), WarOrders.Order.RAID_COUNTRY, null, null, null, "the test", true);
            int wheat1 = WarOrders.carriedForTests(army, Items.WHEAT);
            int bare = 0;
            for (BlockPos p : crops) if (level.getBlockState(p).getBlock() instanceof CropBlock cb && cb.getAge(level.getBlockState(p)) == 0) bare++;
            List<UUID> driven = Plunder.drivenForTests(a.id());
            Kit.log("wcm06 raid: " + raid.words() + "; wheat in the carts " + wheat0 + " -> " + wheat1 + ", " + bare + " of " + crops.size() + " trampled, driven " + driven);
            helper.assertTrue(raid.done(), "the raid ordered: " + raid.words());
            helper.assertTrue(wheat1 - wheat0 >= crops.size(), "the ripe wheat reaped into the carts: " + (wheat1 - wheat0));
            helper.assertTrue(bare == crops.size(), "the fields stripped back to shoots: " + bare);
            helper.assertTrue(driven != null && !driven.isEmpty(), "the beasts driven off on the army's leads");
            helper.assertTrue(WarCrimes.infamy(a.id()) > 0, "a raid is remembered against it, if lightly: " + WarCrimes.infamy(a.id()));
            // The town's stores, once there is a way in.
            WarOrders.stageForTests(c, Campaigns.Stage.ASSAULT);
            int bBread0 = count(level, b.id(), Items.BREAD), carts0 = WarOrders.carriedForTests(army, Items.BREAD);
            WarOrders.Given loot = WarOrders.give(level, a.id(), WarOrders.Order.RAID_TOWN, null, null, null, "the test", true);
            int bBread1 = count(level, b.id(), Items.BREAD), carts1 = WarOrders.carriedForTests(army, Items.BREAD);
            Kit.log("wcm06 loot: " + loot.words() + "; their bread " + bBread0 + " -> " + bBread1 + ", the carts " + carts0 + " -> " + carts1);
            helper.assertTrue(loot.done() && bBread1 < bBread0 && carts1 - carts0 == bBread0 - bBread1, "their stores' loss is the carts' gain: " + (bBread0 - bBread1) + " / " + (carts1 - carts0));
            // Home: into the stores.
            int aWheat0 = count(level, a.id(), Items.WHEAT), aBread0 = count(level, a.id(), Items.BREAD);
            int carriedWheat = WarOrders.carriedForTests(army, Items.WHEAT), carriedBread = WarOrders.carriedForTests(army, Items.BREAD);
            WarOrders.homeForTests(level, army);
            int aWheat1 = count(level, a.id(), Items.WHEAT), aBread1 = count(level, a.id(), Items.BREAD);
            Kit.log("wcm06 home: wheat " + aWheat0 + " -> " + aWheat1 + " (carried " + carriedWheat + "), bread " + aBread0 + " -> " + aBread1 + " (carried " + carriedBread + ")");
            helper.assertTrue(aWheat1 - aWheat0 == carriedWheat && aBread1 - aBread0 == carriedBread, "the plunder home as real goods in the stores");
            helper.assertTrue(WarChest.spentOn(a.id(), "plunder") > 0, "the plunder's worth written up with the war");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm07

    /**
     * Soldiers turned on townsfolk: a company in hard spirits obeys and goes at the nearest grown townsfolk (never a child),
     * and the town pays for it: infamy, the victim's lasting hatred, every other town the colder, its own folk ashamed at
     * home, its soldiers disheartened, the peace terms against it, and (its name bad enough) a coalition declared on it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm07_civilians")
    public static void wcm07_civilians(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13724000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 10), n = town(level, x - APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 4, true);
            treasury(a.id(), 3000);
            Campaigns.Campaign c = mustered(level, a, b, true);
            WarOrders.stageForTests(c, Campaigns.Stage.ASSAULT);
            spirits(a.id(), 100);
            Armies.Army army = c.army(0);
            // Its name already poor; the neutral town no friend of it and a friend of the victim's.
            Ledger.note(a.id(), "war.infamy", "40");
            Ledger.relate(n.id(), a.id(), -60 - Ledger.relation(n.id(), a.id()));
            Ledger.relate(n.id(), b.id(), 40 - Ledger.relation(n.id(), b.id()));
            Ledger.relate(n.id(), a.id(), 0);
            BlockPos heart = b.centre();
            for (Armies.Fighter f : army.fighters()) {
                if (level.getEntity(f.id()) instanceof VillageFolkEntity e) e.teleportTo(heart.getX() + 4.5, Kit.surface(level, heart.getX() + 4, heart.getZ()).getY(), heart.getZ() + 0.5);
            }
            int relB0 = Ledger.relation(b.id(), a.id()), relN0 = Ledger.relation(n.id(), a.id()), morale0 = army.morale();
            double edge0 = WarCrimes.termsEdge(a.id(), b.id());
            WarOrders.Given g = WarOrders.give(level, a.id(), WarOrders.Order.KILL_CIVILIANS, null, null, null, "the test", true);
            int marked = 0, children = 0;
            for (Armies.Fighter f : army.fighters()) {
                UUID foe = WarOrders.foeForTests(f);
                if (foe == null || !(level.getEntity(foe) instanceof VillageFolkEntity t) || !b.id().equals(t.ownerId())) continue;
                marked++;
                if (t.isBaby()) children++;
                helper.assertTrue(!Armies.inLine(t), "a townsfolk, not a soldier");
            }
            VillageFolkEntity someone = null;
            for (AssistantEntity e : Villages.folkOf(a.id())) if (e instanceof VillageFolkEntity f && !f.isBaby() && !Armies.inLine(f)) { someone = f; break; }
            List<Object[]> why = new ArrayList<>();
            int mood = someone == null ? 50 : WarCrimes.mood(someone, level.getDayTime() / 24000L, 50, why);
            Kit.log("wcm07 " + g.words() + "; marked " + marked + "; infamy " + WarCrimes.infamy(a.id()) + " (" + WarCrimes.name(a.id()) + "); b's relation " + relB0 + " -> "
                + Ledger.relation(b.id(), a.id()) + ", n's " + relN0 + " -> " + Ledger.relation(n.id(), a.id()) + "; morale " + morale0 + " -> " + army.morale()
                + "; mood at home 50 -> " + mood + "; terms edge " + edge0 + " -> " + WarCrimes.termsEdge(a.id(), b.id()) + "; n at war with a " + Wars.atWar(n.id(), a.id()));
            helper.assertTrue(g.done(), "a company in hard spirits obeys: " + g.words());
            helper.assertTrue(marked > 0 && children == 0, "the soldiers go at grown townsfolk, never a child: " + marked);
            helper.assertTrue(WarOrders.of(a.id()).conduct() == WarOrders.Conduct.SLAUGHTER, "it stands as the army's conduct");
            helper.assertTrue(WarCrimes.infamy(a.id()) >= 40 + WarCrimes.Kind.SLAUGHTER.infamy, "infamy: " + WarCrimes.infamy(a.id()));
            helper.assertTrue(Ledger.relation(b.id(), a.id()) <= relB0 - 25, "the victim hates it the more");
            helper.assertTrue(Ledger.relation(n.id(), a.id()) < relN0, "every other town the colder");
            helper.assertTrue(army.morale() < morale0, "its own soldiers disheartened");
            helper.assertTrue(mood < 50 && !why.isEmpty() && "warshame".equals(why.get(0)[0]), "its folk at home ashamed");
            helper.assertTrue(WarCrimes.termsEdge(a.id(), b.id()) < edge0, "the peace terms against it");
            helper.assertTrue(Wars.atWar(n.id(), a.id()), "a coalition: the neutral town takes up arms over it");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm08

    /**
     * The town taken: under "spare the townsfolk" quarter is given, nothing is sacked, and every town thinks the better of
     * the victor; a sack under the next takes a third of the treasury and a share of the purses into the victor's.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm08_quarter_sack")
    public static void wcm08_quarter_sack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13728000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8), n = town(level, x - APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 4, true);
            treasury(a.id(), 3000);
            treasury(b.id(), 900);
            Campaigns.Campaign c = mustered(level, a, b, true);
            WarOrders.stageForTests(c, Campaigns.Stage.ASSAULT);
            spirits(a.id(), 80);
            int relB0 = Ledger.relation(b.id(), a.id()), relN0 = Ledger.relation(n.id(), a.id());
            WarOrders.Given spare = WarOrders.give(level, a.id(), WarOrders.Order.SPARE, null, null, null, "the test", true);
            boolean sacked = WarOrders.takenForTests(level, c);
            Kit.log("wcm08 spare: " + spare.words() + "; sacked " + sacked + "; mercy " + WarCrimes.mercy(a.id()) + "; b " + relB0 + " -> " + Ledger.relation(b.id(), a.id())
                + ", n " + relN0 + " -> " + Ledger.relation(n.id(), a.id()));
            helper.assertTrue(spare.done() && !sacked, "quarter given: no sack");
            helper.assertTrue(WarCrimes.mercy(a.id()) > 0 && Ledger.relation(b.id(), a.id()) > relB0 && Ledger.relation(n.id(), a.id()) > relN0, "remembered kindly, here and abroad");
            WarOrders.Given sack = WarOrders.give(level, a.id(), WarOrders.Order.SACK, null, null, null, "the test", true);
            int aCoins0 = Ledger.coins(a.id()), bCoins0 = Ledger.coins(b.id());
            boolean again = WarOrders.takenForTests(level, c);
            int aCoins1 = Ledger.coins(a.id()), bCoins1 = Ledger.coins(b.id());
            Kit.log("wcm08 sack: " + sack.words() + "; a " + aCoins0 + " -> " + aCoins1 + ", b " + bCoins0 + " -> " + bCoins1 + "; infamy " + WarCrimes.infamy(a.id()));
            helper.assertTrue(again, "a sack: the stores go too");
            helper.assertTrue(bCoins0 - bCoins1 >= bCoins0 / 3 - 1 && aCoins1 - aCoins0 >= bCoins0 - bCoins1, "a third of their treasury into ours: " + (bCoins0 - bCoins1) + " / " + (aCoins1 - aCoins0));
            helper.assertTrue(WarCrimes.infamy(a.id()) >= WarCrimes.Kind.SACK.infamy - 3, "and infamy for it");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm09

    /**
     * Obedience: a shaken company will not charge, and one in low spirits will not turn on townsfolk; each says why, and no
     * order is set on it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm09_refusal")
    public static void wcm09_refusal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13732000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 6, true);
            treasury(a.id(), 3000);
            Campaigns.Campaign c = mustered(level, a, b, true);
            WarOrders.stageForTests(c, Campaigns.Stage.ASSAULT);
            List<Companies.Company> cos = Companies.of(a.id());
            helper.assertTrue(!cos.isEmpty(), "a's army told off into companies");
            Companies.Company co = cos.get(0);
            Companies.moraleForTests(co, 8);
            WarOrders.Given charge = WarOrders.give(level, a.id(), WarOrders.Order.CHARGE, co.id(), null, null, "the test", true);
            Kit.log("wcm09 charge at morale 8: " + charge.words());
            helper.assertTrue(!charge.done() && !charge.refused().isEmpty() && charge.words().contains("shaken"), "too shaken to charge: " + charge.words());
            helper.assertTrue(WarOrders.of(a.id()).duty().get(co.id()) == null && WarOrders.of(a.id()).refused().contains(co.id()), "no duty set; marked as having refused");
            Companies.moraleForTests(co, 40);
            WarOrders.Given kill = WarOrders.give(level, a.id(), WarOrders.Order.KILL_CIVILIANS, co.id(), null, null, "the test", true);
            Kit.log("wcm09 put to the sword at morale 40: " + kill.words());
            helper.assertTrue(!kill.done() && kill.words().contains("townsfolk"), "its men will not turn on townsfolk: " + kill.words());
            helper.assertTrue(WarCrimes.infamy(a.id()) == 0, "nothing done, nothing held against it");
            Companies.moraleForTests(co, 80);
            WarOrders.Given ok = WarOrders.give(level, a.id(), WarOrders.Order.CHARGE, co.id(), null, null, "the test", true);
            helper.assertTrue(ok.done() && !WarOrders.of(a.id()).refused().contains(co.id()), "in good heart, it goes: " + ok.words());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm10

    /** Companies under their own orders: one told to hold, another to charge, each does its own, the army's order untouched. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm10_companies")
    public static void wcm10_companies(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13736000;
        Villages.Village a = town(level, x, 16), b = town(level, x + APART, 10);
        helper.runAtTickTime(20, () -> {
            List<VillageFolkEntity> ga = guards(a.id(), 14, true);
            for (int k = 0; k < ga.size(); k += 3) {                          // every third an archer: a company of bows beside the shields
                ga.get(k).setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
                ga.get(k).insertGiven(new ItemStack(Items.BOW));
                ga.get(k).insertGiven(new ItemStack(Items.ARROW, 48));
            }
            guards(b.id(), 8, true);
            treasury(a.id(), 5000);
            Campaigns.Campaign c = mustered(level, a, b, false);
            List<Companies.Company> cos = Companies.of(a.id());
            helper.assertTrue(cos.size() >= 2 && !Companies.of(b.id()).isEmpty(), "two companies of ours, and theirs in the field: " + cos.size());
            spirits(a.id(), 85);
            Companies.Company one = cos.get(0), two = cos.get(1);
            WarOrders.Given g1 = WarOrders.give(level, a.id(), WarOrders.Order.HOLD, one.id(), null, null, "the test", true);
            WarOrders.Given g2 = WarOrders.give(level, a.id(), WarOrders.Order.CHARGE, two.id(), null, null, "the test", true);
            WarOrders.beatForTests(level, a.id());
            Kit.log("wcm10 " + g1.words() + " | " + g2.words() + "; " + one.name() + " " + one.order() + ", " + two.name() + " " + two.order()
                + "; the army's order " + WarOrders.battle(a.id()));
            helper.assertTrue(g1.done() && g2.done(), "both obeyed");
            helper.assertTrue(WarOrders.of(a.id()).duty().get(one.id()) == WarOrders.Order.HOLD && WarOrders.of(a.id()).duty().get(two.id()) == WarOrders.Order.CHARGE, "each its own duty");
            helper.assertTrue(one.order() == Companies.Order.HOLD, one.name() + " holds: " + one.order());
            helper.assertTrue(two.order() == Companies.Order.CHARGE, two.name() + " charges: " + two.order());
            helper.assertTrue(WarOrders.battle(a.id()) == WarOrders.Order.ATTACK, "the army's own order untouched");
            WarOrders.Given all = WarOrders.give(level, a.id(), WarOrders.Order.HOLD, null, null, null, "the test", true);
            helper.assertTrue(all.done() && WarOrders.battle(a.id()) == WarOrders.Order.HOLD, "and the army as a whole told to hold: " + all.words());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm11

    /**
     * Two towns no player leads, at war: both kit out and pay their armies out of their own treasuries the same way, their
     * Captains settle their conduct by their towns' tempers (a kindly town spares, a prickly one sacks), the cost written
     * up on both sides; home, the veterans are kept on as a standing army that costs a day's upkeep.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm11_ai_economy")
    public static void wcm11_ai_economy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 13740000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 12);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, false);
            guards(b.id(), 8, false);
            treasury(a.id(), 2500);
            treasury(b.id(), 2500);
            Campaigns.Campaign c = mustered(level, a, b, false);
            helper.assertTrue(c.army(0) != null && c.army(1) != null, "both armies mustered");
            int[] before = { Ledger.coins(a.id()), Ledger.coins(b.id()) };
            WarChest.Day da = WarChest.payDay(level, c, 0), db = WarChest.payDay(level, c, 1);
            WarOrders.beatForTests(level, a.id());
            WarOrders.beatForTests(level, b.id());
            Kit.log("wcm11 a: kit " + WarChest.spentOn(a.id(), "kit") + ", " + da + ", treasury " + before[0] + " -> " + Ledger.coins(a.id()) + ", conduct "
                + WarOrders.of(a.id()).conduct() + " (" + Envoys.temper(a.id()) + "); b: kit " + WarChest.spentOn(b.id(), "kit") + ", " + db + ", treasury " + before[1]
                + " -> " + Ledger.coins(b.id()) + ", conduct " + WarOrders.of(b.id()).conduct() + " (" + Envoys.temper(b.id()) + ")");
            for (int i = 0; i < 2; i++) {
                UUID t = i == 0 ? a.id() : b.id();
                WarChest.Day d = i == 0 ? da : db;
                helper.assertTrue(d.due() > 0 && d.paid() == d.due(), "army " + i + " paid in full out of its own treasury: " + d);
                helper.assertTrue(Ledger.coins(t) < before[i], "its treasury the poorer");
                helper.assertTrue(WarChest.spentOn(t, "wages") == d.paid(), "its wages written up");
                helper.assertTrue(WarChest.spentOn(t, "kit") > 0 || WarChest.unarmed(t) > 0, "kitted out at a cost, or sent unarmed");
                helper.assertTrue(WarOrders.of(t).by().equals("the Captain"), "its Captain's own orders");
                WarOrders.Conduct want = WarOrders.conductFor(Envoys.temper(t), false, false, false);
                helper.assertTrue(WarOrders.of(t).conduct() == want || WarOrders.of(t).conduct() == WarOrders.Conduct.SACK || WarOrders.of(t).conduct() == WarOrders.Conduct.SLAUGHTER,
                    "its conduct by its town's temper: " + WarOrders.of(t).conduct() + " (" + want + ")");
            }
            helper.assertTrue(WarOrders.conductFor(Envoys.Temper.WARM, true, true, true) == WarOrders.Conduct.SPARE, "a kindly town spares");
            helper.assertTrue(WarOrders.conductFor(Envoys.Temper.PRICKLY, false, false, false) == WarOrders.Conduct.SACK, "a prickly one sacks");
            helper.assertTrue(WarOrders.conductFor(Envoys.Temper.PRICKLY, true, true, true) == WarOrders.Conduct.SLAUGHTER, "a prickly, martial, vengeful, reckless one is the worst");
            // Home: the veterans kept on, at a cost a day.
            WarOrders.homeForTests(level, c.army(0));
            int vets = WarChest.veterans(a.id());
            String kept = WarChest.veteransDecided(level, a.id(), true);
            Kit.log("wcm11 home: " + vets + " veterans; " + kept);
            helper.assertTrue(vets > 0 && WarChest.standing(a.id()) == vets && WarChest.standingUpkeep(a.id()) > 0, "kept on as a standing army at a day's upkeep: " + kept);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm12

    /**
     * Surrender: a battle given up lays the line's arms down there and then (the battle over, the enemy's the field, the war
     * going on); the war given up is signed on the victor's terms, every clause carried out: the reparations out of the loser's
     * treasury into the victor's, the war closed in both towns' records, the loser marked as having yielded.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "wcm12_surrender")
    public static void wcm12_surrender(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarBar.aiForTests(false);
        Campaigns.watchForTests(true);
        int x = 13744000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 12);
        helper.runAtTickTime(20, () -> {
            for (int dx = 48; dx <= APART - 48; dx += 48) { Kit.hold(level, x + dx, Z, 48); Kit.prepare(level, x + dx, Z, 48); }
            guards(a.id(), 6, true);
            guards(b.id(), 9, true);
            treasury(a.id(), 800);
            treasury(b.id(), 800);
            Campaigns.Campaign c = mustered(level, a, b, false);
            Campaigns.holdForTests(c, false);
            for (int k = 0; k < 6 && c.battle() == null && c.stage() != Campaigns.Stage.AFTER; k++) {
                if (c.stage() == Campaigns.Stage.MARCH) Campaigns.arriveForTests(c);
                Campaigns.nextForTests(level, c);
            }
            Campaigns.holdForTests(c, true);
            Kit.log("wcm12 stage " + c.stage() + ", battle " + (c.battle() != null));
            if (c.battle() != null && !c.battle().over()) {
                String said = WarBar.act(level, a.id(), "surrender_battle", "", "the test");
                Kit.log("wcm12 battle: " + said + "; over " + c.battle().over() + ", outcome " + c.battle().outcome() + ", winner " + c.battle().winner());
                helper.assertTrue(c.battle().outcome() == BattleModel.Outcome.SURRENDER && c.battle().winner() == 1, "the battle given up: the field theirs");
                helper.assertTrue(Wars.atWar(a.id(), b.id()), "the war goes on after a battle given up");
            }
            Treaties.Treaty terms = WarBar.TALKS.terms(level, b.id(), a.id(), false);
            int rep = 0;
            for (Treaties.Term t : terms.terms()) if (t.clause() == Treaties.Clause.REPARATIONS) rep += t.amount();
            int a0 = Ledger.coins(a.id()), b0 = Ledger.coins(b.id());
            String said = WarBar.act(level, a.id(), "surrender_war", "", "the test");
            int a1 = Ledger.coins(a.id()), b1 = Ledger.coins(b.id());
            Kit.log("wcm12 war: " + said + "; terms " + terms.words() + "; a " + a0 + " -> " + a1 + ", b " + b0 + " -> " + b1);
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "the war over");
            helper.assertTrue(rep > 0 && a0 - a1 >= rep && b1 - b0 >= rep, "the reparations paid over: " + rep + " (" + (a0 - a1) + " / " + (b1 - b0) + ")");
            helper.assertTrue(Ledger.note(a.id(), "war.yielded") != null, "the loser marked as having yielded");
            helper.assertTrue(PastWars.countForTests(a.id()) >= 1 && PastWars.countForTests(b.id()) >= 1, "the war closed in both records");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm12b

    /**
     * [health380] The war given up with the lines still at each other: the battle ends there with the field the other side's,
     * and it is in both towns' chronicles and records as lost and won, not dropped as if it had never been fought.
     */
    @GameTest(template = EMPTY, timeoutTicks = 4200, batch = "wcm12b_yielded_midfight")
    public static void wcm12b_yielded_midfight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarBar.aiForTests(false);
        Campaigns.watchForTests(true);
        int x = 13776000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 12);
        Campaigns.Campaign[] camp = { null };
        helper.runAtTickTime(20, () -> {
            for (int dx = 48; dx <= APART - 48; dx += 48) { Kit.hold(level, x + dx, Z, 48); Kit.prepare(level, x + dx, Z, 48); }
            guards(a.id(), 6, true);
            guards(b.id(), 6, true);
            treasury(a.id(), 800);
            treasury(b.id(), 800);
            Campaigns.Campaign c = mustered(level, a, b, false);
            Campaigns.holdForTests(c, false);
            for (int k = 0; k < 6 && c.battle() == null && c.stage() != Campaigns.Stage.AFTER; k++) {
                if (c.stage() == Campaigns.Stage.MARCH) Campaigns.arriveForTests(c);
                Campaigns.nextForTests(level, c);
            }
            helper.assertTrue(c.battle() != null && c.battle().detailed(), "the battle fought in full: " + c.stage());
            camp[0] = c;
        });
        helper.onEachTick(() -> {
            Campaigns.Campaign c = camp[0];
            if (c == null) return;
            helper.assertTrue(c.battle() != null && c.battle().outcome() == null, "the battle still undecided when the war is given up");
            if (c.battle().phase() != BattleModel.Phase.CLASH) return;
            camp[0] = null;
            String said = WarBar.act(level, a.id(), "surrender_war", "", "the test");
            CompoundTag war = PastWars.recordForTests(a.id(), 0);
            Kit.log("wcm12b " + said + "; battle " + c.battle() + ", won " + c.won() + "; the record " + war);
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "the war over");
            helper.assertTrue(c.battle() == null && c.won() == 1, "the battle over, the field theirs: " + c.won());
            for (UUID t : new UUID[]{ a.id(), b.id() }) {
                String told = "";
                for (Chronicle.Entry e : Chronicle.of(t)) if (e.text().contains("Battle of")) told = e.text();
                helper.assertTrue(told.contains(t.equals(a.id()) ? "we laid down our arms" : "we held the field"), "the battle in " + Villages.name(t) + "'s chronicle: " + told);
            }
            helper.assertTrue(war != null && war.toString().contains("result:\"lost\""), "and in the war's own record, as lost: " + war);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm13

    /** A town nobody leads, weak but unbeaten, fights on; beaten in the war's tally with a fraction of the other's army, it offers to yield, and the other takes it. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm13_ai_yields")
    public static void wcm13_ai_yields(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarBar.aiForTests(false);
        int x = 13748000;
        Villages.Village a = town(level, x, 16), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 14, true);
            guards(b.id(), 2, false);
            treasury(a.id(), 3000);
            treasury(b.id(), 600);
            Campaigns.Campaign c = mustered(level, a, b, false);
            int pa = WarBar.strength(level, a.id()), pb = WarBar.strength(level, b.id());
            helper.assertTrue(!WarBar.beaten(level, c, 1), "weak, but not beaten before a blow is struck");
            Ledger.note(b.id(), "war.offered/" + a.id(), "");                  // the day's offer not spent by the look above
            Ledger.note(b.id(), "wp.score/" + a.id(), "-3");                     // two battles lost and more
            Ledger.note(a.id(), "wp.score/" + b.id(), "3");
            boolean stillA = WarBar.beaten(level, c, 0);
            boolean offered = WarBar.beaten(level, c, 1);
            Kit.log("wcm13 strength " + pa + " vs " + pb + "; a offered " + stillA + ", b offered " + offered + "; at war " + Wars.atWar(a.id(), b.id()));
            helper.assertTrue(!stillA, "the stronger side does not offer to yield");
            helper.assertTrue(offered && !Wars.atWar(a.id(), b.id()), "beaten, it yields and the peace is made: " + pa + " vs " + pb);
            helper.assertTrue(Ledger.note(b.id(), "war.yielded") != null, "chronicled as having yielded");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wcm14

    /** A ceasefire agreed: the battle broken off, the campaign waiting, and a blow between the two armies lands on nobody. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm14_ceasefire")
    public static void wcm14_ceasefire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarBar.aiForTests(false);
        int x = 13752000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 12);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 8, true);
            guards(b.id(), 6, true);
            treasury(a.id(), 3000);
            Campaigns.Campaign c = mustered(level, a, b, false);
            String said = WarBar.act(level, a.id(), "ceasefire", "", "the test");
            long now = level.getGameTime();
            Kit.log("wcm14 " + said + "; ceasefire " + WarBar.ceasefire(a.id(), b.id(), now) + " " + WarBar.ceasefireLeft(a.id(), b.id(), now));
            helper.assertTrue(WarBar.ceasefire(a.id(), b.id(), now), "the ceasefire agreed: " + said);
            VillageFolkEntity hitter = null, target = null;
            for (Armies.Fighter f : c.army(0).fighters()) if (level.getEntity(f.id()) instanceof VillageFolkEntity e && !f.down()) { hitter = e; break; }
            for (Armies.Fighter f : c.army(1).fighters()) if (level.getEntity(f.id()) instanceof VillageFolkEntity e && !f.down()) { target = e; break; }
            helper.assertTrue(hitter != null && target != null, "a fighter on each side");
            float hp0 = target.getHealth();
            target.hurt(level.damageSources().mobAttack(hitter), 4.0F);
            Kit.log("wcm14 the blow: " + hp0 + " -> " + target.getHealth());
            helper.assertTrue(target.getHealth() >= hp0, "no blow lands in a ceasefire: " + hp0 + " -> " + target.getHealth());
            helper.assertTrue(Wars.atWar(a.id(), b.id()), "still at war: a ceasefire is not a peace");
            WarBar.cease(level, a.id(), b.id(), 1, false, "the test");
            helper.runAfterDelay(5, () -> {
                helper.assertTrue(!WarBar.ceasefire(a.id(), b.id(), level.getGameTime()), "the ceasefire runs out");
                helper.succeed();
            });
        });
    }

    // ------------------------------------------------------------------ wcm15

    /** The ultimatum: it stands with its timer and nothing happens before it runs out; run out, the beaten town yields. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wcm15_ultimatum")
    public static void wcm15_ultimatum(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarBar.aiForTests(false);
        int x = 13756000;
        Villages.Village a = town(level, x, 16), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 14, true);
            guards(b.id(), 2, false);
            treasury(a.id(), 3000);
            treasury(b.id(), 600);
            mustered(level, a, b, false);
            String said = WarBar.act(level, a.id(), "ultimatum", "", "the test");
            WarBar.Ultimatum u = WarBar.ultimatum(a.id(), b.id());
            long now = level.getGameTime();
            helper.assertTrue(u != null && u.until() - now >= WarBar.ULTIMATUM - 5, "the ultimatum stands with its timer: " + said);
            WarBar.beat(level);
            helper.assertTrue(Wars.atWar(a.id(), b.id()) && WarBar.ultimatum(a.id(), b.id()) != null, "nothing before it runs out");
            WarBar.ultimatumForTests(a.id(), b.id(), now - 1);
            WarBar.beat(level);
            Kit.log("wcm15 " + said + "; after the timer: at war " + Wars.atWar(a.id(), b.id()) + ", ultimatum " + WarBar.ultimatum(a.id(), b.id()));
            helper.assertTrue(WarBar.ultimatum(a.id(), b.id()) == null, "the ultimatum resolved when it ran out");
            helper.assertTrue(!Wars.atWar(a.id(), b.id()) && Ledger.note(b.id(), "war.yielded") != null, "beaten, it yielded to the ultimatum");
            helper.succeed();
        });
    }
}
