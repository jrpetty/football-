package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Armies;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Barrages;
import com.jrpetty.mcassistant.entity.BattleHud;
import com.jrpetty.mcassistant.entity.Battles;
import com.jrpetty.mcassistant.entity.Blink;
import com.jrpetty.mcassistant.entity.BodyEntity;
import com.jrpetty.mcassistant.entity.Bodies;
import com.jrpetty.mcassistant.entity.Blockades;
import com.jrpetty.mcassistant.entity.Campaigns;
import com.jrpetty.mcassistant.entity.CastleWall;
import com.jrpetty.mcassistant.entity.Companies;
import com.jrpetty.mcassistant.entity.Envoys;
import com.jrpetty.mcassistant.entity.FireBrigade;
import com.jrpetty.mcassistant.entity.MarchTrain;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.PastWars;
import com.jrpetty.mcassistant.entity.SiegeWorks;
import com.jrpetty.mcassistant.entity.Treaties;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WarAndPeace;
import com.jrpetty.mcassistant.entity.WarCommand;
import com.jrpetty.mcassistant.entity.WarDamage;
import com.jrpetty.mcassistant.entity.WarSafety;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.entity.Inventions;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeRegistry;
import com.jrpetty.mcassistant.village.InventionTree.Invention;
import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * [battle] Armies in companies, and what they do: the march (no folk seen to jump), a company keeping its shape on the
 * move, an archer volley coming down on its mark over a wall, fire arrows setting a roof alight and the brigade turning out,
 * the siege tower and a scaling ladder reaching the wall's top and the men going up, a sapper's mine bringing the wall
 * down (and the mending), a blockade starving a town into surrender (and the war's record written up), a treaty's
 * clauses applied, a company routing, a player's orders obeyed, and the war HUD shown near the fight and not far off,
 * its counts the battle's own.
 *
 * <p>Its own x band: 10,800,000 to 10,900,000, z 66000; two towns 260 blocks apart.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WarBattleGameTests {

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

    private static void between(ServerLevel level, int x) {
        for (int dx = 48; dx <= APART - 48; dx += 48) {
            Kit.hold(level, x + dx, Z, 48);
            Kit.prepare(level, x + dx, Z, 48);
        }
    }

    private static void start(ServerLevel level, boolean hurry) {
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
        BattleHud.resetForTests();
        SiegeWorks.resetForTests(level);
        Campaigns.hurryForTests(hurry);
        Battles.deathsForTests(0);
        WarCommand.captainsForTests(false);
        Companies.watchForTests(true);
        level.setDayTime(40L * 24000L + 1200L);
    }

    private static List<VillageFolkEntity> folk(UUID v) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v)) if (a instanceof VillageFolkEntity f) { f.ensurePersona(); out.add(f); }
        return out;
    }

    /** So many of the town's grown folk set to the watch and armed: a blade and iron; a shield, or (every third) a bow and arrows. */
    private static List<VillageFolkEntity> guards(UUID v, int n) {
        List<VillageFolkEntity> out = new ArrayList<>();
        UUID e = Villages.elder(v);
        int k = 0;
        for (VillageFolkEntity f : folk(v)) {
            if (out.size() >= n) break;
            if (f.getUUID().equals(e) || f.isBaby()) continue;
            f.setJob(AssistantEntity.StationTask.GUARD);
            f.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            f.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            if (k++ % 3 == 2) {
                f.insertGiven(new ItemStack(Items.BOW));
                f.insertGiven(new ItemStack(Items.ARROW, 48));
            } else f.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            out.add(f);
        }
        return out;
    }

    private static void war(ServerLevel level, Villages.Village a, Villages.Village b) {
        long day = level.getDayTime() / 24000L;
        Ledger.relate(a.id(), b.id(), -70 - Ledger.relation(a.id(), b.id()));
        WarAndPeace.declare(level, a.id(), b.id(), day, WarAndPeace.Goal.TRIBUTE, 20, "twenty coins in tribute");
        WarAndPeace.backdateForTests(a.id(), b.id(), 3);
    }

    /** Both towns' armies mustered on their squares and told off into companies; the campaign held there. */
    private static Campaigns.Campaign mustered(ServerLevel level, Villages.Village a, Villages.Village b, int x) {
        between(level, x);
        guards(a.id(), 12);
        guards(b.id(), 9);
        war(level, a, b);
        Campaigns.watchForTests(true);
        Campaigns.Campaign c = Campaigns.beginForTests(level, a, b, false, false);
        Campaigns.nextForTests(level, c);                                 // the muster
        Campaigns.holdForTests(c, true);
        return c;
    }

    private static Companies.Company kind(UUID town, Companies.Kind k) {
        for (Companies.Company c : Companies.of(town)) if (c.kind() == k) return c;
        return null;
    }

    private static Companies.Company anyLine(UUID town) {
        for (Companies.Kind k : new Companies.Kind[]{ Companies.Kind.SHIELDS, Companies.Kind.MILITIA, Companies.Kind.PIKES }) {
            Companies.Company c = kind(town, k);
            if (c != null && c.men().size() >= 2) return c;
        }
        return null;
    }

    private static int ground(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /**
     * A town wall for the siege: three thick and four high along z (its outer face to the west, at x0), a walk on its top,
     * merlons on even z along its outer edge. The ground cleared round it.
     */
    private static int wall(ServerLevel level, int x0, int z0, int half) {
        int g = ground(level, x0 - 10, z0);
        for (int x = x0 - 30; x <= x0 + 8; x++) for (int z = z0 - half - 4; z <= z0 + half + 4; z++) {
            level.setBlock(new BlockPos(x, g - 1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            for (int y = g; y < g + 10; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        for (int z = z0 - half; z <= z0 + half; z++) {
            for (int dx = 0; dx < 3; dx++) for (int y = g; y < g + 4; y++) level.setBlock(new BlockPos(x0 + dx, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            if (Math.floorMod(z, 2) == 0) level.setBlock(new BlockPos(x0, g + 4, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        }
        return g;
    }

    private static int topAt(ServerLevel level, int x, int z) {
        return ground(level, x, z) - 1;
    }

    // ------------------------------------------------------------------ wb01

    /**
     * The march: an army mustered in companies (each of two or more under its banner on a pole) marches out along the road
     * toward the enemy with its scouts out ahead and the carter's wagon behind; with a player watching the column the whole
     * way, no folk is seen to jump, and the column's head and its men get well on toward the enemy town.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1500, batch = "wbt01_march")
    public static void wbt01_march(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10800000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        helper.assertTrue(a != null && b != null && !a.id().equals(b.id()), "two towns");
        AtomicReference<Campaigns.Campaign> camp = new AtomicReference<>();
        AtomicReference<ServerPlayer> eye = new AtomicReference<>();
        double[] startX = { 0 };
        helper.runAtTickTime(20, () -> {
            Campaigns.Campaign c = mustered(level, a, b, x);
            Campaigns.holdForTests(c, false);
            Campaigns.nextForTests(level, c);                             // the march
            camp.set(c);
            ServerPlayer p = BlinkGameTests.watcher(helper, level, x + 0.5, Kit.surface(level, x, Z).getY() + 12, Z + 6.5);
            eye.set(p);
            Blink.reset();
            Blink.setOn(true);
            double sx = 0;
            int n = 0;
            for (Armies.Fighter f : c.army(0).fighters()) if (level.getEntity(f.id()) instanceof VillageFolkEntity e) { sx += e.getX(); n++; }
            startX[0] = n == 0 ? x : sx / n;
        });
        helper.onEachTick(() -> {
            Campaigns.Campaign c = camp.get();
            ServerPlayer p = eye.get();
            if (c == null || p == null || c.army(0) == null) return;
            // The watcher keeps pace with the column, a little above it.
            double sx = 0, sz = 0;
            int n = 0;
            for (Armies.Fighter f : c.army(0).fighters()) if (level.getEntity(f.id()) instanceof VillageFolkEntity e) { sx += e.getX(); sz += e.getZ(); n++; }
            if (n > 0 && helper.getTick() % 20 == 0) p.teleportTo(level, sx / n, Kit.surface(level, (int) (sx / n), (int) (sz / n)).getY() + 10, sz / n + 8, 0, 40);
        });
        helper.runAtTickTime(1400, () -> {
            Campaigns.Campaign c = camp.get();
            List<Companies.Company> cos = Companies.of(a.id());
            int bannered = 0, sized = 0;
            for (Companies.Company co : cos) {
                if (co.men().size() < 2) continue;
                sized++;
                if (co.bearer() != null && level.getEntity(co.bearer()) instanceof VillageFolkEntity e
                    && (e.getOffhandItem().getItem() instanceof BannerItem || e.getMainHandItem().getItem() instanceof BannerItem)) bannered++;
            }
            double sx = 0;
            int n = 0;
            for (Armies.Fighter f : c.army(0).fighters()) if (level.getEntity(f.id()) instanceof VillageFolkEntity e) { sx += e.getX(); n++; }
            double moved = (n == 0 ? 0 : sx / n) - startX[0];
            int[] train = MarchTrain.trainForTests(a.id());
            Kit.log("wbt01 stage " + c.stage() + ", companies " + cos.size() + " (" + bannered + "/" + sized + " under a banner), moved " + (int) moved
                + ", wagons " + train[0] + ", scouts " + train[1] + ", seen jumps " + Blink.seenJumps());
            for (String l : Blink.seenLines()) Kit.log("wbt01 seen: " + l);
            BlinkGameTests.letGo(level, eye.get());
            helper.assertTrue(cos.size() >= 2, "the army in companies: " + cos.size());
            helper.assertTrue(sized > 0 && bannered == sized, "every company of two or more under its banner: " + bannered + "/" + sized);
            helper.assertTrue(moved >= 25, "the army marched on toward the enemy: " + (int) moved + " blocks");
            helper.assertTrue(train[0] >= 1 && train[1] >= 1, "a wagon behind and scouts ahead: " + train[0] + ", " + train[1]);
            helper.assertTrue(Blink.seenJumps() == 0, "no folk seen to jump: " + Blink.seenJumps());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb02

    /**
     * A formation holds while it moves: a line company ordered thirty blocks on walks there in its shape (each man near his
     * place in it all the way: the mark waits for stragglers), and stands there in it at the end, its shields up.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "wbt02_formation")
    public static void wbt02_formation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10804000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<Companies.Company> co = new AtomicReference<>();
        List<double[]> spreads = new ArrayList<>();
        BlockPos[] goal = new BlockPos[1];
        helper.runAtTickTime(20, () -> {
            mustered(level, a, b, x);
            Companies.Company c = anyLine(a.id());
            helper.assertTrue(c != null, "a line company");
            co.set(c);
        });
        helper.runAtTickTime(160, () -> {
            Companies.Company c = co.get();
            goal[0] = BlockPos.containing(c.x() + 30, 0, c.z() + 4);
            Kit.log("wbt02 " + c.name() + " " + c.men().size() + " men " + c.shape().words + " from " + (int) c.x() + "," + (int) c.z() + " to " + goal[0].toShortString());
            Companies.order(level, c, Companies.Order.MOVE, goal[0], null, "test");
        });
        helper.onEachTick(() -> {
            Companies.Company c = co.get();
            if (c == null || goal[0] == null || helper.getTick() % 40 != 0 || helper.getTick() < 260) return;
            if (c.order() == Companies.Order.MOVE) spreads.add(Companies.spread(level, c));
        });
        helper.runAtTickTime(1100, () -> {
            Companies.Company c = co.get();
            double dx = c.x() - (goal[0].getX() + 0.5), dz = c.z() - (goal[0].getZ() + 0.5);
            double[] end = Companies.spread(level, c);
            double avg = 0, worst = 0;
            for (double[] s : spreads) { avg = Math.max(avg, s[1]); worst = Math.max(worst, s[0]); }
            Kit.log("wbt02 at " + (int) c.x() + "," + (int) c.z() + " (" + String.format("%.1f", Math.sqrt(dx * dx + dz * dz)) + " off), order " + c.order()
                + ", on the move worst " + String.format("%.1f", worst) + " avg-max " + String.format("%.1f", avg) + " over " + spreads.size() + " looks; at the end "
                + String.format("%.1f/%.1f", end[0], end[1]));
            helper.assertTrue(Math.sqrt(dx * dx + dz * dz) < 3.0, "the company got there");
            helper.assertTrue(spreads.size() >= 3, "it was seen on the move: " + spreads.size());
            helper.assertTrue(avg < 3.0, "its men kept near their places on the move: " + avg);
            helper.assertTrue(end[1] < 2.0, "it stands in its shape at the end: " + end[1]);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb03

    /**
     * A volley over a wall: an archer company ordered to loose at a spot behind a wall six high draws together and looses
     * together; its arrows come down there (most within eight blocks), over the wall.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "wbt03_volley")
    public static void wbt03_volley(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10808000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<Companies.Company> co = new AtomicReference<>();
        BlockPos[] mark = new BlockPos[1];
        int[] arrowsBefore = { 0 };
        helper.runAtTickTime(20, () -> {
            mustered(level, a, b, x);
            Companies.Company c = kind(a.id(), Companies.Kind.ARCHERS);
            helper.assertTrue(c != null, "an archer company");
            co.set(c);
        });
        helper.runAtTickTime(140, () -> {
            Companies.Company c = co.get();
            int wx = (int) c.x() + 18, g = ground(level, wx, (int) c.z());
            for (int dz = -10; dz <= 10; dz++) for (int y = g; y < g + 6; y++) level.setBlock(new BlockPos(wx, y, (int) c.z() + dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            mark[0] = new BlockPos(wx + 10, ground(level, wx + 10, (int) c.z()), (int) c.z());
            for (java.util.UUID m : c.men()) if (level.getEntity(m) instanceof VillageFolkEntity e) arrowsBefore[0] += e.countMatching(s -> s.is(Items.ARROW));
            Companies.order(level, c, Companies.Order.VOLLEY, mark[0], null, "test");
        });
        helper.runAtTickTime(560, () -> {
            Companies.Company c = co.get();
            int left = 0;
            for (java.util.UUID m : c.men()) if (level.getEntity(m) instanceof VillageFolkEntity e) left += e.countMatching(s -> s.is(Items.ARROW));
            int loosed = arrowsBefore[0] - left, near = Barrages.landedNear(mark[0].getX() + 0.5, mark[0].getZ() + 0.5, 8), beyond = 0;
            for (int i = 0; i < 1; i++) beyond = Barrages.landedNear(mark[0].getX() + 0.5, mark[0].getZ() + 0.5, 9);
            Kit.log("wbt03 " + c.name() + ": volleys " + c.volleys() + ", loosed " + loosed + ", landed " + Barrages.landed() + ", within 8 of the mark " + near);
            helper.assertTrue(c.volleys() >= 3, "several volleys: " + c.volleys());
            helper.assertTrue(loosed >= 6, "arrows out of the quivers: " + loosed);
            helper.assertTrue(near * 10 >= Math.max(1, Barrages.landed()) * 6, "most came down on the mark, over the wall: " + near + " of " + Barrages.landed());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb04

    /** Fire arrows on a roof: the volley lit, the planks catch, and the town's fire brigade turns out to it. */
    @GameTest(template = EMPTY, timeoutTicks = 1400, batch = "wbt04_fire")
    public static void wbt04_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        WarSafety.damageForTests(true);
        int x = 10812000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<Companies.Company> co = new AtomicReference<>();
        BlockPos[] roof = new BlockPos[1];
        helper.runAtTickTime(20, () -> {
            mustered(level, a, b, x);
            Companies.Company c = kind(a.id(), Companies.Kind.ARCHERS);
            helper.assertTrue(c != null, "an archer company");
            co.set(c);
            // A hut of planks in the other town, a dozen blocks from its heart: its roof the mark.
            BlockPos h = b.centre().offset(-12, 0, 6);
            int g = ground(level, h.getX(), h.getZ());
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                for (int y = g; y < g + 3; y++) if (Math.abs(dx) == 2 || Math.abs(dz) == 2) level.setBlock(new BlockPos(h.getX() + dx, y, h.getZ() + dz), Blocks.OAK_PLANKS.defaultBlockState(), 2);
                level.setBlock(new BlockPos(h.getX() + dx, g + 3, h.getZ() + dz), Blocks.OAK_PLANKS.defaultBlockState(), 2);
            }
            roof[0] = new BlockPos(h.getX(), g + 4, h.getZ());
            FireBrigade.watchForTests(level, b.id());
            // The archers brought up within bowshot of it (nobody watching: set down there for the test).
            double ax = h.getX() - 40, az = h.getZ();
            for (UUID m : c.men()) if (level.getEntity(m) instanceof VillageFolkEntity e) e.moveTo(ax, ground(level, (int) ax, (int) az), az);
            Companies.markForTests(c, ax, az, 1, 0);
            String said = Companies.order(level, c, Companies.Order.VOLLEY, roof[0], null, "test");
            Companies.beatForTests(level, c);
            c.fireArrows(true);
            Kit.log("wbt04 " + said);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(roof[0] != null && helper.getTick() > 100, "waiting");
            int fires = 0;
            for (BlockPos p : BlockPos.betweenClosed(roof[0].offset(-4, -5, -4), roof[0].offset(4, 3, 4))) if (level.getBlockState(p).getBlock() instanceof BaseFireBlock) fires++;
            int alarm = FireBrigade.alarmForTests(b.id());
            int onIt = 0;
            for (VillageFolkEntity f : folk(b.id())) if (FireBrigade.onIt(f)) onIt++;
            if (helper.getTick() % 100 == 0) Kit.log("wbt04 @" + helper.getTick() + ": lit " + Barrages.lit() + ", fires " + fires + ", alarm " + alarm + ", on it " + onIt
                + ", volleys " + co.get().volleys() + ", landed " + Barrages.landedNear(roof[0].getX(), roof[0].getZ(), 6) + " of " + Barrages.landed()
                + ", last " + Barrages.lastLandedForTests() + ", roof " + roof[0].toShortString() + ", mark " + (int) co.get().x() + "," + (int) co.get().z()
                + ", an archer at " + archerAt(level, co.get()));
            helper.assertTrue(Barrages.lit() >= 1, "a fire arrow caught: " + Barrages.lit());
            helper.assertTrue(alarm > 0 || onIt > 0, "the fire brigade turned out (alarm " + alarm + ", on it " + onIt + ")");
        });
    }

    private static String archerAt(ServerLevel level, Companies.Company c) {
        for (UUID m : c.men()) if (level.getEntity(m) instanceof VillageFolkEntity e) return (int) e.getX() + "," + (int) e.getY() + "," + (int) e.getZ() + " " + e.getMainHandItem();
        return "none";
    }

    // ------------------------------------------------------------------ wb05

    /**
     * The siege tower and a scaling ladder: the tower rolled up to the wall drops its bridge onto the crenel; the ladder is
     * swung up against the wall; both reach the walk; a company sent up the works climbs, and men stand on the wall's top.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "wbt05_climb")
    public static void wbt05_climb(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, true);
        int x = 10816000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<SiegeWorks.Siege> siege = new AtomicReference<>();
        AtomicReference<Companies.Company> co = new AtomicReference<>();
        int[] g = { 0 };
        int wx = x + 30;
        helper.runAtTickTime(20, () -> {
            mustered(level, a, b, x);
            g[0] = wall(level, wx, Z, 14);
            SiegeWorks.Face tf = SiegeWorks.findFace(level, new BlockPos(wx - 25, g[0], Z + 7), new BlockPos(wx + 20, g[0], Z + 7));
            SiegeWorks.Face lf = SiegeWorks.findFace(level, new BlockPos(wx - 25, g[0], Z - 7), new BlockPos(wx + 20, g[0], Z - 7));
            helper.assertTrue(tf != null && lf != null, "the wall's faces found");
            Kit.log("wbt05 tower face " + tf + "; ladder face " + lf);
            siege.set(SiegeWorks.worksForTests(level, a.id(), b.id(), tf, lf, null));
            SiegeWorks.raiseForTests(level, siege.get());
            co.set(anyLine(a.id()));
        });
        helper.runAtTickTime(900, () -> {
            SiegeWorks.Siege s = siege.get();
            Kit.log("wbt05 tower " + String.format("%.1f", s.tower().distance()) + " out, bridge " + s.tower().bridgeDown() + "; ladder up " + s.ladders().get(0).up()
                + "; climbs " + SiegeWorks.climbs(s).size());
            int sent = SiegeWorks.assault(level, s, co.get());
            Kit.log("wbt05 sent up " + sent + " of " + co.get().name());
        });
        helper.succeedWhen(() -> {
            SiegeWorks.Siege s = siege.get();
            helper.assertTrue(s != null && helper.getTick() > 900, "waiting");
            helper.assertTrue(s.tower().docked() && s.tower().bridgeDown(), "the tower at the wall, its bridge down");
            helper.assertTrue(s.ladders().get(0).up(), "the ladder up");
            BlockPos rung = s.ladders().get(0).face().out(1).atY(s.ladders().get(0).face().walk() - 1);
            helper.assertTrue(level.getBlockState(rung).is(Blocks.LADDER), "the ladder reaches the walk: " + level.getBlockState(rung));
            int up = SiegeWorks.onTheWall(level, s, co.get());
            if (helper.getTick() % 100 == 0) Kit.log("wbt05 @" + helper.getTick() + " on the wall " + up + " " + SiegeWorks.climbersForTests(level));
            helper.assertTrue(up >= 1, "men up on the wall: " + up);
        });
    }

    // ------------------------------------------------------------------ wb06

    /** A sappers' mine: dug in under the wall and fired, the stretch over it comes down (a breach); mended after, it stands again. */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "wbt06_mine")
    public static void wbt06_mine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        WarSafety.damageForTests(true);
        int x = 10820000;
        Villages.Village a = town(level, x, 8), b = town(level, x + APART, 8);
        AtomicReference<SiegeWorks.Siege> siege = new AtomicReference<>();
        int wx = x + 40;
        int[] before = { 0 };
        helper.runAtTickTime(20, () -> {
            Kit.hold(level, wx, Z, 48);
            int g = wall(level, wx, Z, 10);
            SiegeWorks.Face mf = SiegeWorks.findFace(level, new BlockPos(wx - 25, g, Z), new BlockPos(wx + 20, g, Z));
            helper.assertTrue(mf != null, "the wall's face found");
            before[0] = topAt(level, wx + 1, mf.column().getZ());
            siege.set(SiegeWorks.worksForTests(level, a.id(), b.id(), null, null, mf));
            for (int i = 0; i < 12 && !siege.get().mine().fired(); i++) SiegeWorks.digForTests(level, siege.get());
        });
        helper.runAtTickTime(200, () -> {
            SiegeWorks.Siege s = siege.get();
            int z = s.mine().face().column().getZ();
            int after = topAt(level, wx + 1, z);
            Kit.log("wbt06 fired " + s.mine().fired() + ", breach " + s.breach() + "%, the wall's top " + before[0] + " -> " + after + ", waiting to mend " + WarDamage.waiting(b.id()));
            helper.assertTrue(s.mine().fired(), "the mine fired");
            helper.assertTrue(after <= before[0] - 2, "the wall came down over it: " + before[0] + " -> " + after);
            helper.assertTrue(WarDamage.waiting(b.id()) > 0, "the damage written down");
            int mended = WarDamage.mendForTests(level, b.id());
            int again = topAt(level, wx + 1, z);
            Kit.log("wbt06 mended " + mended + ", the top again " + again);
            helper.assertTrue(again >= before[0], "mended, the wall stands again: " + again);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb07

    /**
     * A blockade: the town shut in eats out of its stores, meal by meal, till it is down to its last day's food; then it
     * yields under a white flag. The war is over, and both towns' war records have it: the besieged's a defeat.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "wbt07_blockade")
    public static void wbt07_blockade(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10824000;
        Villages.Village a = town(level, x, 10), b = town(level, x + APART, 8);
        int[] food = { 0, 0 };
        helper.runAtTickTime(20, () -> {
            war(level, a, b);
            List<BlockPos> stores = Villages.storeChests(level, b.id());
            helper.assertTrue(!stores.isEmpty(), "the besieged town has stores");
            Container chest = (Container) level.getBlockEntity(stores.get(0));
            for (int i = 0; i < chest.getContainerSize(); i++) if (chest.getItem(i).has(DataComponents.FOOD)) chest.setItem(i, ItemStack.EMPTY);
            for (int i = 0; i < 3; i++) chest.setItem(i, new ItemStack(Items.BREAD, 64));
            chest.setChanged();
            food[0] = Market.stock(level, b.id(), s -> s.has(DataComponents.FOOD));
            Blockades.mealForTests(10L);
            Blockades.start(level, a.id(), b.id());
            helper.assertTrue(Wars.atWar(a.id(), b.id()), "at war");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 40, "waiting");
            food[1] = Market.stock(level, b.id(), s -> s.has(DataComponents.FOOD));
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "the town yielded (food " + food[0] + " -> " + food[1] + ")");
            helper.assertTrue(food[1] < food[0], "it ate its stores: " + food[0] + " -> " + food[1]);
            helper.assertTrue(PastWars.countForTests(b.id()) >= 1 && PastWars.countForTests(a.id()) >= 1, "the war on both towns' records");
            CompoundTag rb = PastWars.recordForTests(b.id(), PastWars.countForTests(b.id()) - 1);
            CompoundTag ra = PastWars.recordForTests(a.id(), PastWars.countForTests(a.id()) - 1);
            Kit.log("wbt07 food " + food[0] + " -> " + food[1] + "; b's record " + rb);
            helper.assertTrue(rb != null && rb.getString("outcome").equals("DEFEAT"), "a defeat for the besieged: " + (rb == null ? "none" : rb.getString("outcome")));
            helper.assertTrue(ra != null && ra.getString("outcome").equals("VICTORY"), "a victory for the besiegers");
            helper.assertTrue(rb.getString("enemyName").equals(Villages.name(a.id())) && rb.getLong("ended") >= rb.getLong("began"), "the enemy and the days");
            helper.assertTrue(ra.getInt("received") == rb.getInt("paid"), "the coin each way agrees: " + ra.getInt("received") + " / " + rb.getInt("paid"));
            helper.assertTrue(rb.getString("timeline").contains("white flag") || rb.toString().contains("white flag"), "the surrender on its timeline");
        });
    }

    // ------------------------------------------------------------------ wb08

    /** A treaty's clauses, applied: reparations paid over, a weekly tribute, a trade pact and an alliance; the record has the coin. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wbt08_treaty")
    public static void wbt08_treaty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10828000;
        Villages.Village a = town(level, x, 8), b = town(level, x + APART, 8);
        helper.runAtTickTime(20, () -> {
            war(level, a, b);
            Ledger.addCoins(b.id(), 200);
            int ca = Ledger.coins(a.id()), cb = Ledger.coins(b.id());
            long day = level.getDayTime() / 24000L;
            Treaties.Treaty t = new Treaties.Treaty(a.id(), b.id(), List.of(new Treaties.Term(Treaties.Clause.REPARATIONS, 40, 0),
                new Treaties.Term(Treaties.Clause.TRIBUTE, 5, 2), new Treaties.Term(Treaties.Clause.TRADE, 0, 4), new Treaties.Term(Treaties.Clause.ALLIANCE, 0, 0)), false);
            String words = Treaties.sign(level, t, day, "on the field");
            Kit.log("wbt08 signed: " + words);
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "peace");
            helper.assertTrue(Ledger.coins(a.id()) >= ca + 40 && Ledger.coins(b.id()) <= cb - 40, "the reparations paid over: " + ca + "->" + Ledger.coins(a.id()));
            helper.assertTrue(Envoys.allied(a.id(), b.id()), "an alliance sworn");
            helper.assertTrue(Envoys.pact(a.id(), b.id()), "a trade pact");
            helper.assertTrue(Treaties.tollFree(b.id(), a.id(), day + 1), "the victor's trade free of tolls");
            int before = Ledger.coins(b.id());
            int paid = Treaties.tribute(level, day + 7);
            helper.assertTrue(paid == 5 && Ledger.coins(b.id()) == before - 5, "a week's tribute paid: " + paid);
            CompoundTag ra = PastWars.recordForTests(a.id(), PastWars.countForTests(a.id()) - 1);
            helper.assertTrue(ra != null && ra.getInt("received") >= 45, "the war's record has the coin received: " + (ra == null ? "none" : ra.getInt("received")));
            helper.assertTrue(ra.getString("terms").startsWith("the treaty: ") && ra.getString("terms").contains("reparations"), "the record has the treaty as signed: " + ra.getString("terms"));
            helper.assertTrue(ra.getString("outcome").equals("VICTORY"), "a victory: " + ra.getString("outcome"));
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb09

    /** Morale breaks: a company with a third of its men beaten down and its nerve gone routs, its men running for home. */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "wbt09_rout")
    public static void wbt09_rout(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10832000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<Companies.Company> co = new AtomicReference<>();
        double[] at = new double[2];
        helper.runAtTickTime(20, () -> {
            mustered(level, a, b, x);
            Companies.Company c = anyLine(a.id());
            helper.assertTrue(c != null && c.men().size() >= 3, "a line company of three or more");
            co.set(c);
        });
        helper.runAtTickTime(120, () -> {
            Companies.Company c = co.get();
            Companies.order(level, c, Companies.Order.HOLD, null, null, "test");
            int hit = Companies.woundForTests(level, c, Math.max(1, (c.men().size() + 2) / 3));
            Companies.moraleForTests(c, 20);
            Companies.beatForTests(level, c);
            at[0] = c.x();
            at[1] = c.z();
            Kit.log("wbt09 " + c.name() + ": " + hit + " beaten down, morale " + c.morale() + ", " + c.spirit());
        });
        helper.runAtTickTime(500, () -> {
            Companies.Company c = co.get();
            int running = 0;
            double far = 0;
            for (UUID m : c.men()) {
                Armies.Fighter f = Armies.fighter(m);
                if (f != null && f.order() == Armies.Order.ROUT) running++;
                if (level.getEntity(m) instanceof VillageFolkEntity e && f != null && !f.down()) far = Math.max(far, Math.hypot(e.getX() - at[0], e.getZ() - at[1]));
            }
            Kit.log("wbt09 spirit " + c.spirit() + ", running " + running + ", the farthest " + (int) far + " blocks off");
            helper.assertTrue(c.spirit() == Companies.Spirit.ROUTED, "the company routed: " + c.spirit());
            helper.assertTrue(running >= 1, "its men running: " + running);
            helper.assertTrue(far >= 8, "and they ran: " + (int) far);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb10

    /**
     * A player's orders: a citizen joins its town's archer company and orders it to move, then to volley; it obeys (its mark
     * gets there, its arrows come down on the mark). An order to a company that is not the player's is refused, saying why.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1400, batch = "wbt10_orders")
    public static void wbt10_orders(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10836000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<Companies.Company> co = new AtomicReference<>();
        AtomicReference<ServerPlayer> you = new AtomicReference<>();
        BlockPos[] to = new BlockPos[2];
        helper.runAtTickTime(20, () -> {
            mustered(level, a, b, x);
            co.set(kind(a.id(), Companies.Kind.ARCHERS));
            helper.assertTrue(co.get() != null, "an archer company");
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(p.connection.getConnection());
            p.teleportTo(level, co.get().x(), Kit.surface(level, (int) co.get().x(), (int) co.get().z()).getY(), co.get().z() - 6, 0, 0);
            Ledger.addCitizen(a.id(), p.getUUID(), p.getGameProfile().getName());
            you.set(p);
            String joined = WarCommand.join(p, co.get().id());
            Kit.log("wbt10 " + joined);
            Companies.Company other = anyLine(a.id());
            String refused = other == null ? "Not yours" : WarCommand.order(p, other.id(), Companies.Order.HOLD, null, false);
            Kit.log("wbt10 to another: " + refused);
            helper.assertTrue(refused.startsWith("Not yours"), "another company's orders refused: " + refused);
            to[0] = BlockPos.containing(co.get().x() + 16, 0, co.get().z() + 6);
            String said = WarCommand.order(p, co.get().id(), Companies.Order.MOVE, to[0], false);
            Kit.log("wbt10 " + said);
            helper.assertTrue(!said.startsWith("Not yours") && !said.startsWith("No "), "the move order taken: " + said);
        });
        helper.runAtTickTime(600, () -> {
            Companies.Company c = co.get();
            double d = Math.hypot(c.x() - to[0].getX() - 0.5, c.z() - to[0].getZ() - 0.5);
            Kit.log("wbt10 moved to within " + String.format("%.1f", d));
            helper.assertTrue(d < 3.0, "the company moved where it was told: " + d);
            to[1] = new BlockPos((int) c.x() + 28, ground(level, (int) c.x() + 28, (int) c.z()), (int) c.z());
            String said = WarCommand.order(you.get(), c.id(), Companies.Order.VOLLEY, to[1], false);
            Kit.log("wbt10 " + said);
        });
        helper.runAtTickTime(1100, () -> {
            Companies.Company c = co.get();
            int near = Barrages.landedNear(to[1].getX() + 0.5, to[1].getZ() + 0.5, 8);
            Kit.log("wbt10 volleys " + c.volleys() + ", landed near the mark " + near + " of " + Barrages.landed());
            level.getServer().getPlayerList().remove(you.get());
            helper.assertTrue(c.volleys() >= 2 && near >= 4, "the volley came down where it was told: " + near);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb11

    /**
     * The war HUD: near the mustered armies it is shown, both sides with their counts; far off it is not. Its killed,
     * wounded and taken are the fighters' own: two beaten down on one side show as two wounded there, two fewer standing.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "wbt11_hud")
    public static void wbt11_hud(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10840000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<Campaigns.Campaign> camp = new AtomicReference<>();
        helper.runAtTickTime(20, () -> camp.set(mustered(level, a, b, x)));
        helper.runAtTickTime(80, () -> {
            CompoundTag near = BattleHud.atForTests(level, a.centre()), far = BattleHud.atForTests(level, a.centre().offset(-600, 0, 0));
            helper.assertTrue(!near.isEmpty() && near.getList("sides", 10).size() == 2, "the HUD near the armies: " + near.getAllKeys());
            helper.assertTrue(far.isEmpty(), "and none far off");
            CompoundTag s0 = near.getList("sides", 10).getCompound(0);
            int alive = s0.getInt("alive"), wounded = s0.getInt("wounded");
            Companies.Company c = anyLine(a.id());
            int hit = Companies.woundForTests(level, c, 2);
            CompoundTag after = BattleHud.atForTests(level, a.centre()).getList("sides", 10).getCompound(0);
            int truth = 0;
            for (Armies.Fighter f : camp.get().army(0).fighters()) if (f.order() == Armies.Order.YIELDED) truth++;
            Kit.log("wbt11 " + near.getString("objective") + "; side 0 alive " + alive + " -> " + after.getInt("alive") + ", wounded " + wounded + " -> "
                + after.getInt("wounded") + " (the fighters say " + truth + "), worth " + after.getInt("worth") + ", morale " + after.getInt("morale") + " " + after.getString("spirit"));
            helper.assertTrue(after.getInt("wounded") == truth && truth == wounded + hit, "the wounded the fighters' own: " + after.getInt("wounded") + " / " + truth);
            helper.assertTrue(after.getInt("alive") == alive - hit, "two fewer standing");
            helper.assertTrue(after.getInt("mustered") >= after.getInt("alive") + after.getInt("wounded"), "mustered holds them all");
            helper.assertTrue(after.getInt("worth") > 0 && !near.getString("objective").isEmpty(), "a worth and an objective");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb12

    /**
     * The siege train: a town at war that knows Siege Engines, a trebuchet and a ram in its stores and stones for them, lays
     * siege; its camp brings both up before the enemy's gate (SiegeApi.siegeTrain), crewed out of its own army's line (never
     * its captain or its archers). The trebuchet's stones land, and the war's news has them; the ram is set on the gate.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "wbt12_siege_train")
    public static void wbt12_siege_train(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        WarSafety.damageForTests(true);
        int x = 10848000;
        Villages.Village a = town(level, x, 26), b = town(level, x + APART, 10);
        AtomicReference<List<SiegeEngineEntity>> train = new AtomicReference<>();
        AtomicReference<SiegeWorks.Siege> siege = new AtomicReference<>();
        AtomicInteger landed = new AtomicInteger();
        int gx = x + 150;
        BlockPos[] gate = { null };
        helper.runAtTickTime(20, () -> {
            guards(a.id(), 22);                                            // a big enough army to man a trebuchet and a ram
            Campaigns.Campaign c = mustered(level, a, b, x);
            int g = wall(level, gx, Z, 10);
            for (int dx = 0; dx < 3; dx++) for (int y = g; y < g + 3; y++) level.setBlock(new BlockPos(gx + dx, y, Z), Blocks.AIR.defaultBlockState(), 2);
            for (int y = g; y < g + 2; y++) level.setBlock(new BlockPos(gx, y, Z), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.WEST), 2);
            gate[0] = new BlockPos(gx, g, Z);
            Inventions.grant(level, a.id(), Invention.SIEGE_ENGINES);
            List<BlockPos> chests = Villages.storeChests(level, a.id());
            helper.assertTrue(!chests.isEmpty(), "the stores");
            Container box = (Container) level.getBlockEntity(chests.get(0));
            box.setItem(0, new ItemStack(SiegeRegistry.engineItem(SiegeSpec.Engine.TREBUCHET)));
            box.setItem(1, new ItemStack(SiegeRegistry.engineItem(SiegeSpec.Engine.RAM)));
            box.setItem(2, new ItemStack(SiegeRegistry.ammoItem(SiegeSpec.Ammo.STONE), 24));
            box.setChanged();
            SiegeApi.onImpact(i -> { if (a.id().equals(i.town())) landed.incrementAndGet(); });
            SiegeWorks.Siege s = SiegeWorks.begin(a.id(), b.id());
            siege.set(s);
            train.set(SiegeWorks.trainForTests(level, s, c.army(0), Kit.surface(level, x + 40, Z), gate[0], Direction.WEST));
            List<String> kinds = new ArrayList<>();
            for (SiegeEngineEntity e : train.get()) kinds.add(e.kind().name() + " crew " + SiegeApi.crewOf(e).size() + " at " + e.blockPosition().toShortString());
            Kit.log("wbt12 the train: " + kinds + "; last refusal: " + SiegeApi.why() + "; hands left " + SiegeWorks.trainHandsForTests(level, c.army(0)) + "; live " + SiegeWorks.engines(level, s).size());
            helper.assertTrue(train.get().size() == 2, "the trebuchet and the ram brought up: " + kinds);
            for (SiegeEngineEntity e : train.get()) {
                helper.assertTrue(!SiegeApi.crewOf(e).isEmpty(), "crewed: " + kinds);
                for (UUID m : SiegeApi.crewOf(e)) {
                    Armies.Fighter f = Armies.fighter(m);
                    helper.assertTrue(f != null && f.rank() == Armies.Rank.NONE, "crewed out of the line, not its officers");
                    for (Companies.Company co : Companies.of(a.id())) {
                        helper.assertTrue(!(co.kind() == Companies.Kind.ARCHERS && co.men().contains(m)), "no archer taken off the line");
                    }
                }
            }
            for (SiegeEngineEntity e : train.get()) helper.assertTrue(SiegeApi.ammo(e) >= 1 || e.kind() == SiegeSpec.Engine.RAM, "shot carried up: " + SiegeApi.ammo(e));
            net.minecraft.nbt.ListTag works = WarCommand.worksForTests(level, x + 80, Z, 48, a.id());
            int onMap = 0;
            for (int i = 0; i < works.size(); i++) if (works.getCompound(i).getString("type").equals("engine") && works.getCompound(i).getBoolean("ours")) onMap++;
            helper.assertTrue(onMap == train.get().size(), "the engines on the War Banner's map: " + works);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(train.get() != null && helper.getTick() > 40, "waiting");
            if (helper.getTick() % 200 == 0) {
                StringBuilder sb = new StringBuilder();
                for (SiegeEngineEntity e : train.get()) sb.append(e.kind().name()).append(": ").append(SiegeApi.status(e)).append("; ");
                Kit.log("wbt12 @" + helper.getTick() + " landed " + landed.get() + " | " + sb);
            }
            helper.assertTrue(landed.get() >= 1, "a stone from the trebuchet landed: " + landed.get());
            helper.assertTrue(WarCommand.news(a.id()).stream().anyMatch(n -> n.text().contains("siege train")), "the war's news has the train");
            Kit.log("wbt12 landed " + landed.get() + "; ram gave the gate " + SiegeWorks.ramGaveGate(a.id()) + "; ram at work " + SiegeWorks.ramAtWork(level, a.id()));
            helper.assertTrue(SiegeWorks.ramGaveGate(a.id()) || SiegeWorks.ramAtWork(level, a.id()), "the ram on the gate");
        });
    }

    // ------------------------------------------------------------------ wb13

    /**
     * The fallen by war: two wars between the same towns on the same day, a man lost in the first only. The first war's
     * record names him (and counts him in its lives); the second's names nobody and counts nobody, though it began the
     * same day against the same enemy.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "wbt13_fallen_by_war")
    public static void wbt13_fallen_by_war(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10852000;
        Villages.Village a = town(level, x, 6), b = town(level, x + APART, 6);
        helper.runAtTickTime(20, () -> {
            long day = level.getDayTime() / 24000L;
            war(level, a, b);
            WarAndPeace.fallenForTests(a.id(), b.id(), "Ansel Thorne", day);
            WarAndPeace.makePeace(level, a.id(), b.id(), day, WarAndPeace.terms(level, a.id(), b.id()), "by the test", null);
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "the first peace");
            Wars.begin(a.id(), b.id(), day);
            WarAndPeace.makePeace(level, a.id(), b.id(), day, WarAndPeace.terms(level, a.id(), b.id()), "by the test", null);
            int n = PastWars.countForTests(a.id());
            helper.assertTrue(n >= 2, "two wars on the record: " + n);
            CompoundTag first = PastWars.recordForTests(a.id(), n - 2), second = PastWars.recordForTests(a.id(), n - 1);
            String f1 = first.getList("fallen", 8).toString(), f2 = second.getList("fallen", 8).toString();
            Kit.log("wbt13 first: fallen " + f1 + " killed " + first.getInt("killed") + "; second: fallen " + f2 + " killed " + second.getInt("killed"));
            helper.assertTrue(f1.contains("Ansel Thorne") && first.getInt("killed") >= 1, "the first war names its dead and counts him: " + f1);
            helper.assertTrue(second.getList("fallen", 8).isEmpty() && second.getInt("killed") == 0, "the second names and counts nobody: " + f2);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ wb14

    /** A soldier killed in the war leaves a soldier's body where he fell (counted on the battlefield's cap), its cause the war's. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "wbt14_soldier_body")
    public static void wbt14_soldier_body(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, false);
        int x = 10856000;
        Villages.Village a = town(level, x, 12), b = town(level, x + APART, 8);
        AtomicReference<BlockPos> where = new AtomicReference<>();
        AtomicReference<String> who = new AtomicReference<>();
        helper.runAtTickTime(20, () -> {
            Campaigns.Campaign c = mustered(level, a, b, x);
            for (Armies.Fighter f : c.army(0).fighters()) {
                if (f.rank() != Armies.Rank.NONE || !(level.getEntity(f.id()) instanceof VillageFolkEntity e)) continue;
                where.set(e.blockPosition());
                who.set(e.getUUID().toString());
                e.hurt(level.damageSources().generic(), Float.MAX_VALUE);
                break;
            }
            helper.assertTrue(where.get() != null, "a soldier to fall");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(where.get() != null, "waiting");
            List<BodyEntity> near = Bodies.near(level, where.get(), 4);
            StringBuilder sb = new StringBuilder();
            for (BodyEntity body : near) sb.append(body.kind()).append(": ").append(body.cause()).append("; ");
            helper.assertTrue(!near.isEmpty(), "a body where he fell");
            helper.assertTrue(near.size() == 1, "one body, not two: " + sb);
            BodyEntity body = near.get(0);
            Kit.log("wbt14 " + sb);
            helper.assertTrue(body.kind().equals("soldier"), "a soldier's body (the battlefield's cap): " + sb);
            helper.assertTrue(body.cause().contains("in the war with " + Villages.name(b.id())), "the war in its cause: " + sb);
        });
    }

    // ------------------------------------------------------------------ wb15

    /**
     * A breach: a column of the wall knocked down to the ground (as the engines' stones do) is written down as a breach, shows
     * on the War Banner's map, is a way in for the assault, and a company sent at it goes through it into the town.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "wbt15_breach")
    public static void wbt15_breach(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, true);
        int x = 10844000;
        Villages.Village a = town(level, x, 14), b = town(level, x + APART, 10);
        AtomicReference<SiegeWorks.Siege> siege = new AtomicReference<>();
        AtomicReference<Companies.Company> co = new AtomicReference<>();
        int wx = x + 30;
        helper.runAtTickTime(20, () -> {
            mustered(level, a, b, x);
            int g = wall(level, wx, Z, 14);
            for (int dx = 0; dx < 3; dx++) for (int y = g; y < g + 6; y++) for (int dz = 0; dz < 2; dz++) {
                level.setBlock(new BlockPos(wx + dx, y, Z + 4 + dz), Blocks.AIR.defaultBlockState(), 2);    // the stones' work: a gap two wide
            }
            SiegeWorks.Siege s = SiegeWorks.begin(a.id(), b.id());
            siege.set(s);
            SiegeWorks.breachForTests(level, s, new BlockPos(wx, g, Z + 4), new BlockPos(wx, g, Z), Direction.WEST);
            Kit.log("wbt15 breaches " + s.breaches().size() + "; climbs " + SiegeWorks.climbs(s).size());
            helper.assertTrue(s.breaches().size() == 1, "the breach written down: " + s.breaches().size());
            helper.assertTrue(SiegeWorks.climbs(s).size() == 1, "a way in");
            SiegeWorks.breachForTests(level, s, new BlockPos(wx, g, Z + 5), new BlockPos(wx, g, Z), Direction.WEST);
            helper.assertTrue(s.breaches().size() == 1, "the same breach not written twice");
            SiegeWorks.breachForTests(level, s, new BlockPos(wx, g, Z - 8), new BlockPos(wx, g, Z), Direction.WEST);
            helper.assertTrue(s.breaches().size() == 1, "standing wall is no breach");
            net.minecraft.nbt.ListTag works = WarCommand.worksForTests(level, wx, Z, 48, a.id());
            boolean shown = false;
            for (int i = 0; i < works.size(); i++) shown |= works.getCompound(i).getString("type").equals("breach");
            helper.assertTrue(shown, "the breach on the War Banner's map: " + works);
            helper.assertTrue(WarCommand.news(b.id()).stream().anyMatch(n -> n.text().contains("breached")), "the defenders hear of it");
            co.set(anyLine(a.id()));
            int sent = SiegeWorks.assault(level, s, co.get());
            Kit.log("wbt15 sent " + sent + " of " + co.get().name() + " at the breach");
            helper.assertTrue(sent >= 1, "men sent at the breach");
            BlockPos far = new BlockPos(wx - 2, g, Z - 10), in = new BlockPos(wx + 3, g, Z - 10);
            helper.assertTrue(SiegeWorks.breachedWay(level, a.id(), far, in), "the siege side's breach (SiegeApi.onBreach) taken as a way in");
            helper.assertTrue(!SiegeWorks.breachedWay(level, a.id(), far, in) && s.breaches().size() == 2, "and not twice: " + s.breaches().size());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(co.get() != null, "waiting");
            int in = 0;
            for (UUID m : co.get().men()) if (level.getEntity(m) instanceof VillageFolkEntity e && e.getX() > wx + 3) in++;
            if (helper.getTick() % 100 == 0) Kit.log("wbt15 @" + helper.getTick() + " through " + in + " " + SiegeWorks.climbersForTests(level));
            helper.assertTrue(in >= 1, "men through the breach: " + in);
        });
    }

    // ------------------------------------------------------------------ wb16

    /**
     * The whole war, by the ordinary way of things (no staging, no stage pushed on by hand): a strong town declares war on a
     * walled small one; at the next day of the war its council takes the field (WarAndPeace's day, Campaigns.warDay); the
     * army musters and marches, camps before the gate, brings its siege train up out of its stores, and the HUD shows the
     * fight to anybody near; the town is taken, the peace is a treaty, and both towns' Past wars have the war, the treaty's
     * terms on it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 16000, batch = "wbt16_full_war")
    public static void wbt16_full_war(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level, true);
        WarSafety.damageForTests(true);
        Battles.deathsForTests(0);
        Campaigns.watchForTests(true);
        int x = 10860000;
        Villages.Village a = town(level, x, 26), b = town(level, x + APART, 8);
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        AtomicInteger engines = new AtomicInteger();
        helper.runAtTickTime(20, () -> {
            between(level, x);
            Kit.hold(level, x + APART, Z, 80);
            CastleWall.readyForTests(true);
            int laid = CastleWall.buildNow(level, b, true);
            Kit.log("wbt16 the wall: " + laid + " blocks, standing " + CastleWall.stands(b.id()));
            helper.assertTrue(CastleWall.stands(b.id()), "the small town walled");
            guards(a.id(), 22);
            guards(b.id(), 3);
            Inventions.grant(level, a.id(), Invention.SIEGE_ENGINES);
            List<BlockPos> chests = Villages.storeChests(level, a.id());
            helper.assertTrue(!chests.isEmpty(), "the stores");
            Container box = (Container) level.getBlockEntity(chests.get(0));
            box.setItem(0, new ItemStack(SiegeRegistry.engineItem(SiegeSpec.Engine.TREBUCHET)));
            box.setItem(1, new ItemStack(SiegeRegistry.engineItem(SiegeSpec.Engine.RAM)));
            box.setItem(2, new ItemStack(SiegeRegistry.ammoItem(SiegeSpec.Ammo.STONE), 24));
            box.setChanged();
            Ledger.addCoins(b.id(), 200);
            long day = level.getDayTime() / 24000L;
            Ledger.relate(a.id(), b.id(), -70 - Ledger.relation(a.id(), b.id()));
            helper.assertTrue(WarAndPeace.declare(level, a.id(), b.id(), day, WarAndPeace.Goal.TRIBUTE, 20, "twenty coins in tribute"), "war declared");
            WarAndPeace.backdateForTests(a.id(), b.id(), 1);              // the next day of the war: too soon for anybody to sue
            // Each side's scouts have been out (the ordinary course of a war): the small town knows what is coming, and stays
            // behind its wall rather than march out to a field it would lose (an elder going on rumour alone may not).
            com.jrpetty.mcassistant.entity.Intel.file(b.id(), com.jrpetty.mcassistant.entity.Intel.exact(level, a.id(), day));
            com.jrpetty.mcassistant.entity.Intel.file(a.id(), com.jrpetty.mcassistant.entity.Intel.exact(level, b.id(), day));
            WarAndPeace.dailyForTests(level, a, b, day);                    // the war's day: does a side take the field?
            Campaigns.Campaign c = Campaigns.of(a.id(), b.id());
            helper.assertTrue(c != null, "the council took the field: " + WarAndPeace.courseForTests(a.id(), b.id()));
            Kit.log("wbt16 campaign: " + c.stage() + "; " + WarAndPeace.courseForTests(a.id(), b.id()));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 40, "waiting");
            Campaigns.Campaign c = Campaigns.of(a.id(), b.id());
            if (c != null) {
                seen.add(c.stage().name());
                SiegeWorks.Siege s = SiegeWorks.of(a.id());
                if (s != null) engines.set(Math.max(engines.get(), s.engines().size()));
                for (int i = 0; i < 2; i++) {
                    if (c.army(i) == null) continue;
                    for (Armies.Fighter f : c.army(i).fighters()) {
                        if (!(level.getEntity(f.id()) instanceof VillageFolkEntity e)) continue;
                        if (!BattleHud.atForTests(level, e.blockPosition()).isEmpty()) seen.add("HUD");
                        break;
                    }
                }
            }
            if (helper.getTick() % 400 == 0) Kit.log("wbt16 @" + helper.getTick() + " " + (c == null ? "no campaign" : c.stage()) + "; seen " + seen
                + "; engines " + engines.get() + "; at war " + Wars.atWar(a.id(), b.id()));
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "the war over: " + (c == null ? "-" : c.stage()) + ", seen " + seen);
            Kit.log("wbt16 over; seen " + seen + "; engines " + engines.get());
            helper.assertTrue(seen.contains("MUSTER") && (seen.contains("MARCH") || seen.contains("SIEGE_MARCH")), "the army mustered and marched: " + seen);
            helper.assertTrue(seen.contains("SIEGE_CAMP"), "a siege camp before the gate: " + seen);
            helper.assertTrue(engines.get() >= 1, "the siege train came: " + engines.get());
            helper.assertTrue(seen.contains("HUD"), "the war HUD for anybody near: " + seen);
            for (UUID t : new UUID[]{ a.id(), b.id() }) {
                int n = PastWars.countForTests(t);
                helper.assertTrue(n >= 1, "the war on " + Villages.name(t) + "'s Past wars");
                CompoundTag r = PastWars.recordForTests(t, n - 1);
                Kit.log("wbt16 " + Villages.name(t) + ": " + r.getString("outcome") + "; " + r.getString("terms"));
                helper.assertTrue(r.getString("terms").startsWith("the treaty: "), "the peace a treaty: " + r.getString("terms"));
            }
        });
    }
}
