package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Armies;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Barrages;
import com.jrpetty.mcassistant.entity.BattleHud;
import com.jrpetty.mcassistant.entity.Battles;
import com.jrpetty.mcassistant.entity.Blockades;
import com.jrpetty.mcassistant.entity.Bonds;
import com.jrpetty.mcassistant.entity.Campaigns;
import com.jrpetty.mcassistant.entity.CastleWall;
import com.jrpetty.mcassistant.entity.Companies;
import com.jrpetty.mcassistant.entity.Intel;
import com.jrpetty.mcassistant.entity.Inventions;
import com.jrpetty.mcassistant.entity.MarchTrain;
import com.jrpetty.mcassistant.entity.SiegeTrain;
import com.jrpetty.mcassistant.entity.SiegeWorks;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WarAndPeace;
import com.jrpetty.mcassistant.entity.WarBar;
import com.jrpetty.mcassistant.entity.WarCommand;
import com.jrpetty.mcassistant.entity.WarSafety;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeRegistry;
import com.jrpetty.mcassistant.entity.WarDamage;
import com.jrpetty.mcassistant.village.InventionTree.Invention;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * [siege408] An army's siege train, all the way round: its engines loaded in their parts at the muster, drawn on wagons to the
 * enemy's wall, unpacked there and put together by a crew, used, taken apart again and brought home into the stores. The
 * garrison's own engines; what is left on the field; the train kept over a restart; and the war itself starting from
 * wrongs that stand, and ending when nobody can be sent.
 *
 * <p>Its own x band: 11,300,000 to 11,360,000, z 66000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SiegeTrainGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 66000, X = 11300000, APART = 260;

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
        Barrages.resetForTests();
        Blockades.resetForTests();
        MarchTrain.resetForTests();
        WarDamage.resetForTests();
        WarSafety.resetForTests();
        WarCommand.resetForTests();
        WarBar.resetForTests();
        BattleHud.resetForTests();
        SiegeWorks.resetForTests(level);
        Campaigns.hurryForTests(false);
        Battles.deathsForTests(0);
        WarCommand.captainsForTests(false);
        Companies.watchForTests(true);
        Campaigns.watchForTests(true);
        WarSafety.damageForTests(true);
        level.setDayTime(40L * 24000L + 1200L);
    }

    private static void guards(UUID v, int n) {
        UUID e = Villages.elder(v);
        int k = 0;
        for (AssistantEntity a : Villages.folkOf(v)) {
            if (k >= n) return;
            if (!(a instanceof VillageFolkEntity f) || f.getUUID().equals(e) || f.isBaby()) continue;
            f.ensurePersona();
            f.setJob(AssistantEntity.StationTask.GUARD);
            f.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            f.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            f.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            k++;
        }
    }

    private static int stock(ServerLevel level, UUID town, Item it) {
        int n = 0;
        for (BlockPos p : Villages.storeChests(level, town)) {
            if (!(level.getBlockEntity(p) instanceof Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(it)) n += c.getItem(i).getCount();
        }
        return n;
    }

    private static Container stores(GameTestHelper helper, ServerLevel level, UUID town) {
        List<BlockPos> chests = Villages.storeChests(level, town);
        helper.assertTrue(!chests.isEmpty(), "the stores");
        return (Container) level.getBlockEntity(chests.get(0));
    }

    private static Item engine(Engine k) { return SiegeRegistry.engineItem(k); }

    private static Item shot(Ammo a) { return SiegeRegistry.ammoItem(a); }

    /** A strong town with a trebuchet and a ram in its stores at war with a small walled one; the campaign begun, to take it. */
    private static Campaigns.Campaign siege(GameTestHelper helper, ServerLevel level, Villages.Village a, Villages.Village b, int x) {
        for (int dx = 48; dx <= APART - 48; dx += 48) {
            Kit.hold(level, x + dx, Z, 64);
            Kit.prepare(level, x + dx, Z, 48);
        }
        Kit.hold(level, x + APART, Z, 80);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        CastleWall.buildNow(level, b, true);
        helper.assertTrue(CastleWall.stands(b.id()), "the small town walled");
        guards(a.id(), 24);
        guards(b.id(), 6);
        Inventions.grant(level, a.id(), Invention.SIEGE_ENGINES);
        Container box = stores(helper, level, a.id());
        box.setItem(0, new ItemStack(engine(Engine.TREBUCHET)));
        box.setItem(1, new ItemStack(engine(Engine.RAM)));
        box.setItem(2, new ItemStack(shot(Ammo.STONE), 24));
        box.setItem(3, new ItemStack(Items.OAK_LOG, 64));
        box.setItem(4, new ItemStack(Items.BREAD, 64));
        box.setChanged();
        Container theirs = stores(helper, level, b.id());                   // they will not be starved out before the storm
        for (int i = 0; i < 4; i++) theirs.setItem(i, new ItemStack(Items.BREAD, 64));
        theirs.setChanged();
        long day = level.getDayTime() / 24000L;
        Ledger.relate(a.id(), b.id(), -70 - Ledger.relation(a.id(), b.id()));
        WarAndPeace.declare(level, a.id(), b.id(), day, WarAndPeace.Goal.TRIBUTE, 20, "twenty coins in tribute");
        WarAndPeace.backdateForTests(a.id(), b.id(), 1);
        Intel.file(b.id(), Intel.exact(level, a.id(), day));
        Intel.file(a.id(), Intel.exact(level, b.id(), day));
        Campaigns.Campaign c = Campaigns.beginForTests(level, a, b, true, true);
        helper.assertTrue(c != null, "the campaign");
        return c;
    }

    private static String companies(UUID town) {
        List<String> out = new ArrayList<>();
        for (Companies.Company c : Companies.of(town)) out.add(c.kind().name().toLowerCase(java.util.Locale.ROOT) + " " + c.men().size());
        return out.toString();
    }

    // ------------------------------------------------------------------ st01

    /**
     * All the way round, in the open and at its own pace: the trebuchet and the ram go from the stores onto two wagons at the
     * muster; the wagons are drawn up behind the column to the gate; each engine is laid out in its parts and nothing goes up
     * till its crew are at it; the trebuchet's stones land on the wall and the ram goes to the gate; the siege over, their
     * crews take them apart; and when the army is home both are back in the stores with the shot nobody threw.
     */
    @GameTest(template = EMPTY, timeoutTicks = 30000, batch = "st01_train_all_the_way_round")
    public static void st01_train_all_the_way_round(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = X;
        Villages.Village a = town(level, x, 28), b = town(level, x + APART, 10);
        Set<String> seen = new LinkedHashSet<>();
        AtomicInteger landed = new AtomicInteger(), most = new AtomicInteger();
        int[] shotLeft = { -1 };
        helper.runAtTickTime(20, () -> {
            siege(helper, level, a, b, x);
            WarBar.aiForTests(false);                                    // nobody yields: it goes to the storm
            SiegeApi.onImpact(i -> { if (a.id().equals(i.town())) landed.incrementAndGet(); });
        });
        helper.onEachTick(() -> {
            Campaigns.Campaign c = Campaigns.of(a.id(), b.id());
            if (helper.getTick() < 40 || c == null) return;
            if (c.stage() == Campaigns.Stage.NOTICE && helper.getTick() % 200 == 0) guards(a.id(), 24);   // still under arms at the muster (a town puts its spare guards to other work)
            seen.add(c.stage().name());
            if (c.army(0) != null) {
                List<String> carts = MarchTrain.engineCartsForTests(a.id());
                int loaded = SiegeTrain.loadsForTests(c.army(0)).size();
                if (loaded == 2) seen.add("both loaded");
                if (carts.stream().filter(k -> k.contains(":awake") && !k.startsWith("empty")).count() >= 2) seen.add("both on wagons in the world");
                if (seen.contains("ASSAULT") && c.stage() == Campaigns.Stage.HOME && loaded == 2) seen.add("both loaded for home");
            }
            for (SiegeEngineEntity e : SiegeTrain.fieldedForTests(level, c, a.id())) {
                String k = e.kind().id();
                if (e.state() == SiegeEngineEntity.State.BUILDING) {
                    if (e.build() < 0.01F) seen.add(k + " in its parts");
                    else if (!SiegeApi.crewOf(e).isEmpty()) seen.add(k + " going up");
                    else if (!seen.contains(k + " going up")) seen.add(k + " WENT UP BY ITSELF");
                }
                if (e.state() == SiegeEngineEntity.State.WINDING) seen.add(k + " being loaded");
                if (e.state() == SiegeEngineEntity.State.PACKING) seen.add(k + " packed up");
                most.set(Math.max(most.get(), SiegeApi.crewOf(e).size()));
            }
            if (helper.getTick() % 400 == 0) Kit.log("st01 @" + helper.getTick() + " " + c.stage() + " landed " + landed.get() + " | " + SiegeTrain.statusForTests(level, c)
                + " | wagons " + MarchTrain.engineCartsForTests(a.id()) + " | companies " + companies(a.id()) + " of " + (c.army(0) == null ? 0 : c.army(0).size()) + " | seen " + seen);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 60 && Campaigns.of(a.id(), b.id()) == null, "the campaign over: " + seen);
            int treb = stock(level, a.id(), engine(Engine.TREBUCHET)), ram = stock(level, a.id(), engine(Engine.RAM));
            Kit.log("st01 over @" + helper.getTick() + "; landed " + landed.get() + "; trebuchets home " + treb + ", rams " + ram + ", stones left " + stock(level, a.id(), shot(Ammo.STONE))
                + "; at war " + Wars.atWar(a.id(), b.id()) + "; seen " + seen);
            for (String want : new String[]{ "MUSTER", "both loaded", "SIEGE_MARCH", "both on wagons in the world", "SIEGE_CAMP", "trebuchet in its parts", "trebuchet going up",
                "ram going up", "trebuchet being loaded", "ASSAULT", "PACK", "trebuchet packed up", "ram packed up", "both loaded for home", "HOME" }) {
                helper.assertTrue(seen.contains(want), want + ": " + seen);
            }
            helper.assertTrue(seen.stream().noneMatch(w -> w.endsWith("BY ITSELF")), "nothing put itself together: " + seen);
            helper.assertTrue(landed.get() >= 1, "stones on the wall: " + landed.get());
            helper.assertTrue(treb == 1 && ram == 1, "both home in the stores: " + treb + ", " + ram);
            helper.assertTrue(stock(level, a.id(), shot(Ammo.STONE)) + landed.get() <= 24, "no stone from nothing");
            helper.assertTrue(SiegeApi.engines(level, a.id(), Ledger.pair(a.id(), b.id())).isEmpty(), "none left standing in the field");
        });
    }

    // ------------------------------------------------------------------ st02

    /**
     * What is left on the field: a ram of one town's, standing before another with no army about it (its siege forgotten), is
     * the other's whose ground it is; its folk come, take it to pieces and it goes into their stores. Nobody at home loses or
     * gains anything else.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "st02_left_on_the_field")
    public static void st02_left_on_the_field(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = X + 10000;
        Villages.Village a = town(level, x, 6), b = town(level, x + APART, 10);
        SiegeEngineEntity[] ram = { null };
        helper.runAtTickTime(20, () -> {
            ram[0] = SiegeApi.unpack(level, a.id(), Engine.RAM, 60, Kit.surface(level, x + APART - 26, Z), 90, Ledger.pair(a.id(), b.id()));
            helper.assertTrue(ram[0] != null, "a ram in the field");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 60, "waiting");
            if (helper.getTick() % 200 == 0 && !ram[0].isRemoved()) Kit.log("st02 @" + helper.getTick() + " " + ram[0].state() + " stray " + SiegeApi.stray(ram[0])
                + " crew " + SiegeApi.crewOf(ram[0]).size() + " build " + ram[0].build() + " " + SiegeApi.status(ram[0]));
            helper.assertTrue(ram[0].isRemoved(), "the ram taken to pieces: " + ram[0].state());
            helper.assertTrue(stock(level, b.id(), engine(Engine.RAM)) == 1 && stock(level, a.id(), engine(Engine.RAM)) == 0, "in the stores of whoever's ground it was");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ st03

    /**
     * The train over a restart: an army on the march with a worn trebuchet and a ram on its wagons, its campaign written out
     * and read back, still has both, each as worn as it was, and its shot; and called home, they go back into the stores.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "st03_train_kept_over_a_restart")
    public static void st03_train_kept_over_a_restart(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = X + 20000;
        Villages.Village a = town(level, x, 28), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            Campaigns.Campaign c = siege(helper, level, a, b, x);
            Container box = stores(helper, level, a.id());
            box.setItem(0, SiegeEngineEntity.asItem(Engine.TREBUCHET, 70));         // it has been in a war before
            box.setChanged();
            Campaigns.nextForTests(level, c);                                     // the muster
            String was = SiegeTrain.supplyForTests(c.army(0));
            Kit.log("st03 loaded: " + was);
            helper.assertTrue(SiegeTrain.loadsForTests(c.army(0)).size() == 2, "both loaded: " + was);
            helper.assertTrue(stock(level, a.id(), engine(Engine.TREBUCHET)) == 0 && stock(level, a.id(), engine(Engine.RAM)) == 0, "out of the stores");
            helper.assertTrue(was.contains("trebuchet*70"), "as worn as it was: " + was);
            Campaigns.Campaign d = Campaigns.reloadForTests(c);
            helper.assertTrue(d != null && d.army(0) != null, "read back");
            String now = SiegeTrain.supplyForTests(d.army(0));
            Kit.log("st03 read back: " + now);
            helper.assertTrue(sorted(was).equals(sorted(now)), "the same train: " + was + " / " + now);
            helper.succeed();
        });
    }

    private static List<String> sorted(String s) {
        List<String> out = new ArrayList<>(List.of(s.split(",")));
        out.sort(null);
        return out;
    }

    // ------------------------------------------------------------------ st05

    /**
     * The garrison's own: a walled town with a mangonel in its stores, besieged, brings it out inside the wall, on ground it can
     * throw from, crewed by its own defenders; they put it together and it looses at the besiegers.
     */
    @GameTest(template = EMPTY, timeoutTicks = 8000, batch = "st05_garrison_answers")
    public static void st05_garrison_answers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        WarBar.aiForTests(false);
        int x = X + 40000;
        Villages.Village a = town(level, x, 28), b = town(level, x + APART, 16);
        AtomicInteger landed = new AtomicInteger();
        Set<String> seen = new LinkedHashSet<>();
        helper.runAtTickTime(20, () -> {
            Campaigns.Campaign c = siege(helper, level, a, b, x);
            guards(b.id(), 12);
            Inventions.grant(level, b.id(), Invention.SIEGE_ENGINES);
            Container box = stores(helper, level, b.id());
            box.setItem(8, new ItemStack(engine(Engine.MANGONEL)));
            box.setItem(9, new ItemStack(shot(Ammo.STONE), 12));
            box.setChanged();
            SiegeApi.onImpact(i -> { if (b.id().equals(i.town())) landed.incrementAndGet(); });
            Campaigns.nextForTests(level, c);                                     // the muster, and the march done with
            for (int i = 0; i < 4 && c.stage() != Campaigns.Stage.SIEGE_CAMP; i++) Campaigns.onForPictures(level, c);
            Kit.log("st05 " + c.stage());
        });
        helper.succeedWhen(() -> {
            Campaigns.Campaign c = Campaigns.of(a.id(), b.id());
            helper.assertTrue(helper.getTick() > 40 && c != null, "waiting");
            for (SiegeEngineEntity e : SiegeTrain.fieldedForTests(level, c, b.id())) {
                seen.add(e.kind().id() + " " + e.state());
                if (helper.getTick() % 200 == 0) Kit.log("st05 @" + helper.getTick() + " " + c.stage() + " " + e.kind().id() + " " + e.state() + " crew " + SiegeApi.crewOf(e).size() + " at "
                    + e.blockPosition().toShortString() + ": " + SiegeApi.status(e) + " | landed " + landed.get());
            }
            helper.assertTrue(landed.get() >= 1, "the garrison's stone came down among them: " + seen + ", " + c.stage());
            helper.assertTrue(stock(level, b.id(), engine(Engine.MANGONEL)) == 0, "it is the one out of the stores");
        });
    }

    // ------------------------------------------------------------------ st04

    /**
     * How a war comes and how it ends. Wrongs that stand between two towns cool them, a little every day; a border agreed
     * settles the quarrels over the land and the cooling stops. And a war with nobody to carry a white flag for days
     * on end is settled by letter, not left standing for ever.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "st04_wrongs_and_letters")
    public static void st04_wrongs_and_letters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = X + 30000;
        Villages.Village a = town(level, x, 6), b = town(level, x + APART, 6);
        helper.runAtTickTime(20, () -> {
            long day = level.getDayTime() / 24000L;
            Ledger.relate(a.id(), b.id(), 40 - Ledger.relation(a.id(), b.id()));
            helper.assertTrue(SiegeTrain.sorenessForTests(a.id(), b.id(), day) == 0, "nothing held: nothing sore");
            for (int i = 0; i < 6; i++) WarAndPeace.wrongForTests(a.id(), b.id(), day - i, WarAndPeace.Wrong.LAND, "their woodcutters over the line, day " + i);
            int sore = SiegeTrain.sorenessForTests(a.id(), b.id(), day);
            helper.assertTrue(sore >= 2, "a month of woodcutters over the line is felt: " + sore);
            Bonds.agreeBorder(a.id(), b.id(), day);
            helper.assertTrue(SiegeTrain.sorenessForTests(a.id(), b.id(), day) == 0, "a border agreed settles it: " + SiegeTrain.sorenessForTests(a.id(), b.id(), day));

            Ledger.relate(a.id(), b.id(), -70 - Ledger.relation(a.id(), b.id()));
            Campaigns.fieldForTests(false);                                          // no armies: only the talking
            WarAndPeace.declare(level, a.id(), b.id(), day, WarAndPeace.Goal.TRIBUTE, 20, "twenty coins in tribute");
            WarAndPeace.backdateForTests(a.id(), b.id(), 20);
            WarAndPeace.costForTests(a.id(), b.id(), 500);
            for (Villages.Village v : List.of(a, b)) for (AssistantEntity f : Villages.folkOf(v.id())) f.discard();   // nobody left to send
            for (int i = 0; i < 6 && Wars.atWar(a.id(), b.id()); i++) WarAndPeace.dailyForTests(level, a, b, day + i);
            Kit.log("st04 " + WarAndPeace.booksForTests(a.id(), b.id()));
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "settled by letter");
            helper.succeed();
        });
    }
}
