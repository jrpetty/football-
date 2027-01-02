package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.Job;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkZone;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A day's work: what kept a town's folk from getting much done in one.
 *
 * <ul>
 * <li><b>dw01</b>: a farmer at one end of its field, one row ripe at the other and a hedge to go round, walks there and cuts it
 *     (it counted the ticks of the whole walk, and wrote a row off as out of reach while it was on its way to it).</li>
 * <li><b>dw02</b>: of two empty houses alike, a household is given the one nearer its work, whichever end of town that is.</li>
 * <li><b>dw03</b>: a smelter whose furnace has no way to it is put beside it, as a folk is at a chest it cannot get to.</li>
 * <li><b>dw04</b>: a guard of twenty levels hits harder than a recruit, and gives it up with the trade.</li>
 * <li><b>dw05</b>: a folk shut in a hole it can't get out of gets a hand up.</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class DaysWorkGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 104000, X0 = 25400000;

    /** Flat ground held round here, and so many folk of a town of their own on it. */
    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int n, StationTask trade) {
        Kit.reset(level);
        level.setDayTime(24000L * 8 + 1500);
        Kit.hold(level, x, Z, 72);
        Kit.prepare(level, x, Z, 72);
        List<VillageFolkEntity> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 4 + i * 2, Z - 4), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised at " + x);
            f.ensurePersona();
            f.setJob(trade);
            f.keepTradeForTests();
            out.add(f);
        }
        return out;
    }

    @GameTest(template = EMPTY, timeoutTicks = 1400, batch = "dw01_far_row")
    public static void dw01_far_row(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = town(helper, level, X0, 1, StationTask.FARM).get(0);
        // One ripe wheat at the far corner of the field, a wall of a hedge across the straight way to it, and the farmer at the near corner.
        BlockPos ripe = Kit.surface(level, X0 + 11, Z + 31);
        level.setBlock(ripe.below(), Blocks.FARMLAND.defaultBlockState(), 3);
        level.setBlock(ripe, ((CropBlock) Blocks.WHEAT).getStateForAge(7), 3);
        for (int dx = -9; dx <= 14; dx++) {
            BlockPos h = Kit.surface(level, X0 + dx, Z + 20);
            level.setBlock(h, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 3);
            level.setBlock(h.above(), Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 3);
        }
        f.assignPlot(WorkZone.around(Kit.surface(level, X0, Z + 20), 13, WorkZone.DEFAULT_DEPTH), "The Long Field");
        BlockPos from = Kit.surface(level, X0 + 11, Z + 17);
        f.moveTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, 90.0F, 0.0F);
        f.removeMatching(s -> !s.is(Items.WOODEN_HOE) && !s.is(Items.BREAD), 999);
        f.clearQueue();
        f.enqueue(Job.farm());
        final int[] t = { 0 };
        MineSiteGameTests.each(helper, () -> {
            t[0]++;
            boolean cut = !(level.getBlockState(ripe).getBlock() instanceof CropBlock c && c.isMaxAge(level.getBlockState(ripe)));
            boolean off = f.isUnreachable(ripe);
            if (t[0] % 40 == 0) Kit.log("[VT] dw01 " + t[0] + ": " + Math.round(Math.sqrt(f.distanceToSqr(ripe.getCenter()))) + " off, written off " + off + "; " + f.debugLine());
            if (!cut && !off && t[0] < 1200) return false;
            Kit.log("[VT] dw01 done at " + t[0] + ": cut " + cut + ", written off " + off);
            helper.assertTrue(cut, "the row at the far end is cut, the way round to it walked (written off as out of reach: " + off + ")");
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /** [stand477] A new field whose middle is hollow under the turf and would not hold water: the bucket is taken elsewhere or kept, and the field is sown. */
    @GameTest(template = EMPTY, timeoutTicks = 2000, batch = "dw22_ground_that_wont_hold")
    public static void dw22_ground_that_wont_hold(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 126000;
        VillageFolkEntity f = town(helper, level, x, 1, StationTask.FARM).get(0);
        BlockPos mid = Kit.surface(level, x, Z + 24);
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) level.setBlock(mid.offset(dx, -3, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
        level.setBlock(mid.below(2), Blocks.AIR.defaultBlockState(), 2 | 16);
        f.assignPlot(WorkZone.around(mid, 4, WorkZone.DEFAULT_DEPTH), "The New Field");
        f.moveTo(mid.getX() + 1.5, mid.getY(), mid.getZ() + 1.5, 90.0F, 0.0F);
        f.removeMatching(s -> !s.is(Items.WOODEN_HOE) && !s.is(Items.BREAD), 999);
        f.insertItem(new ItemStack(Items.WATER_BUCKET));
        f.insertItem(new ItemStack(Items.WHEAT_SEEDS, 24));
        f.clearQueue();
        f.enqueue(Job.farm());
        final int[] t = { 0 };
        MineSiteGameTests.each(helper, () -> {
            t[0]++;
            int sown = 0;
            for (BlockPos q : BlockPos.betweenClosed(mid.offset(-4, -1, -4), mid.offset(4, 1, 4))) if (level.getBlockState(q).getBlock() instanceof CropBlock) sown++;
            if (t[0] % 200 == 0) Kit.log("[VT] dw22 " + t[0] + ": " + sown + " squares sown; " + f.debugLine());
            if (sown < 6 && t[0] < 1700) return false;
            Kit.log("[VT] dw22 done at " + t[0] + ": " + sown + " squares sown");
            helper.assertTrue(sown >= 6, "the field is sown round ground that would not hold the water: " + sown);
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 2000, batch = "dw03_shut_in_furnace")
    public static void dw03_shut_in_furnace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 12000;
        VillageFolkEntity f = town(helper, level, x, 1, StationTask.SMELT).get(0);
        // A forge with no way in: four walls round the furnace and the floor before it.
        BlockPos furnace = Kit.surface(level, x + 8, Z + 20);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 3; dy++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) == 2 || dy == 3) level.setBlock(furnace.offset(dx, dy, dz), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        level.setBlock(furnace, Blocks.FURNACE.defaultBlockState(), 3);
        level.setBlock(furnace.offset(2, 0, 0), Blocks.IRON_DOOR.defaultBlockState(), 3);
        ZoneChests.mark(level, furnace);
        f.assignPlot(WorkZone.around(furnace, 12, WorkZone.DEFAULT_DEPTH), "The Forge");
        f.removeMatching(s -> AssistantEntity.SMELT_FUEL.test(s) || AssistantEntity.SMELTABLE_ORE.test(s), 999);
        f.insertItem(new ItemStack(Items.RAW_IRON, 8));
        f.insertItem(new ItemStack(Items.COAL, 8));
        BlockPos from = Kit.surface(level, x - 4, Z + 20);
        f.moveTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, 90.0F, 0.0F);
        f.clearQueue();
        f.enqueue(Job.smelt("iron", 4));
        final int[] t = { 0 };
        MineSiteGameTests.each(helper, () -> {
            t[0]++;
            if (f.peekJob() == null && f.countCarried(s -> s.is(Items.RAW_IRON)) > 0) f.enqueue(Job.smelt("iron", 4));
            if (t[0] % 100 == 0) Kit.log("[VT] dw03 " + t[0] + ": " + f.debugLine());
            boolean lit = level.getBlockEntity(furnace) instanceof Container c && !(c.getItem(0).isEmpty() && c.getItem(2).isEmpty());
            if (!lit && t[0] < 1800) return false;
            Kit.log("[VT] dw03 done at " + t[0] + ": lit " + lit + "; " + f.debugLine());
            helper.assertTrue(lit, "a smelter who can find no way to its furnace is put beside it, as at a chest");
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    private static BlockPos house(ServerLevel level, UUID id, int x, int z) {
        BlockPos at = Kit.surface(level, x, z);
        BuildGoal.stamp(level, "house", at, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
        Ledger.built(id, "house", at, Direction.NORTH);
        Homes.enrolForTests(id);
        return at;
    }

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw02_home_near_work")
    public static void dw02_home_near_work(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 6000;
        List<VillageFolkEntity> folk = town(helper, level, x, 2, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.ageForTests(id, Villages.Age.STONE);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            BlockPos west = house(level, id, x - 40, Z + 20), east = house(level, id, x + 40, Z + 20);
            List<VillageFolkEntity> one = List.of(folk.get(0));
            folk.get(0).assignPlot(WorkZone.around(Kit.surface(level, x + 60, Z), 6, WorkZone.DEFAULT_DEPTH), "East Field");
            BlockPos a = Homes.vacancyForTests(level, id, one);
            folk.get(0).assignPlot(WorkZone.around(Kit.surface(level, x - 60, Z), 6, WorkZone.DEFAULT_DEPTH), "West Field");
            BlockPos b = Homes.vacancyForTests(level, id, one);
            Kit.log("[VT] dw02 houses " + west.toShortString() + " / " + east.toShortString() + "; working east: " + a + ", working west: " + b);
            ok.that(east.equals(a), "working at the east end, the house at the east end: " + a);
            ok.that(west.equals(b), "working at the west end, the house at the west end: " + b);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "dw04_veteran_blow")
    public static void dw04_veteran_blow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, X0 + 18000, 2, StationTask.GUARD);
        VillageFolkEntity old = folk.get(0), recruit = folk.get(1);
        old.tradeXpForTests(StationTask.GUARD, AssistantEntity.xpForLevel(20));
        helper.runAtTickTime(20, () -> {
            double a = old.getAttributeValue(Attributes.ATTACK_DAMAGE), b = recruit.getAttributeValue(Attributes.ATTACK_DAMAGE);
            Kit.log("[VT] dw04 level " + old.veteranLevel() + " hits for " + a + ", level " + recruit.veteranLevel() + " for " + b);
            helper.assertTrue(old.veteranLevel() >= 20 && a >= b + 1.8, "twenty years on the watch in its blows: " + a + " against " + b);
            old.setJob(StationTask.FARM);
            double c = old.getAttributeValue(Attributes.ATTACK_DAMAGE);
            helper.assertTrue(c <= b + 0.01, "and not behind the plough: " + c);
            helper.succeed();
        });
    }

    /** [hands102] An envoy in the middle of a working day: heard by the council and whoever has the time, the rest left at their work. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "dw08_envoy_audience")
    public static void dw08_envoy_audience(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, X0 + 48000, 20, StationTask.FARM);
        VillageFolkEntity free = folk.get(19), away = folk.get(18);
        free.setJob(StationTask.NONE);
        away.setJob(StationTask.NONE);
        level.setDayTime(24000L * 8 + 4000);
        helper.runAtTickTime(20, () -> {
            UUID id = folk.get(0).ownerId();
            BlockPos heart = folk.get(0).villageCentre();
            free.clearQueue();
            away.clearQueue();
            away.moveTo(heart.getX() + 60.5, heart.getY(), heart.getZ() + 0.5, 0.0F, 0.0F);
            java.util.Set<UUID> council = new java.util.HashSet<>(), at;
            for (VillageFolkEntity m : com.jrpetty.mcassistant.entity.Council.members(id)) council.add(m.getUUID());
            at = com.jrpetty.mcassistant.entity.Assemblies.audienceForTests(id, heart);
            int called = 0;
            StringBuilder who = new StringBuilder();
            for (VillageFolkEntity f : folk) {
                if (f == free || f == away || council.contains(f.getUUID()) || !at.contains(f.getUUID())) continue;
                if (f.offWorkWhy().isEmpty()) { called++; who.append(' ').append(f.debugLine(), 0, 60); }
            }
            Kit.log("[VT] dw08 " + at.size() + " of " + folk.size() + " hear it, " + council.size() + " of them the council; at their work and called in: " + called + who);
            helper.assertTrue(called == 0, "nobody called in from their work: " + called);
            helper.assertTrue(at.containsAll(council), "the council hears it");
            helper.assertTrue(at.contains(free.getUUID()), "one with the time to stands by and listens");
            helper.assertTrue(council.contains(away.getUUID()) || !at.contains(away.getUUID()), "and one sixty blocks off isn't fetched");
            helper.succeed();
        });
    }

    /** [work97] Shut in under seven blocks of earth, sent up time and again and never out: a hand up onto the grass. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw05_hand_up")
    public static void dw05_hand_up(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, X0 + 24000, 2, StationTask.MINE);
        VillageFolkEntity f = folk.get(0);
        BlockPos at = Kit.surface(level, f.villageCentre().getX() + 48, f.villageCentre().getZ() + 4);   // (clear of the town's own ground)
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 6, 3))) level.setBlock(p, Blocks.DIRT.defaultBlockState(), 2);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 2);
        helper.runAtTickTime(5, () -> {
            f.setNoAi(true);
            f.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            BlockPos heart = f.villageCentre();
            var way = f.getNavigation().createPath(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, heart), 3);
            StringBuilder built = new StringBuilder();
            for (int[] r : com.jrpetty.mcassistant.entity.TownMine.builtGround(f.ownerId(), heart, level.getGameTime())) built.append(java.util.Arrays.toString(r));
            Kit.log("[VT] dw05 the hole at " + at.toShortString() + ", the heart " + heart.toShortString() + "; built ground " + built + "; a way home "
                + (way == null ? "none" : way.getNodeCount() + " steps, " + way.canReach()) + ", over its feet " + level.getBlockState(at.above(2)) + ", beside "
                + level.getBlockState(at.east()) + level.getBlockState(at.east().above()));
            int out = -1;
            for (int i = 1; i <= 30 && out < 0; i++) {
                while (f.peekJob() != null) f.pollJob();                  // the climb tried, and come to nothing
                com.jrpetty.mcassistant.entity.MineStairs.lookForAWayUp(f, level);
                if (i <= 4 || i % 6 == 0) Kit.log("[VT] dw05 look " + i + ": under ground " + com.jrpetty.mcassistant.entity.MineStairs.underground(level, f.blockPosition()) + ", " + f.debugLine());
                if (f.getY() > at.getY() + 3) out = i;
            }
            Kit.log("[VT] dw05 from " + at.toShortString() + " out after " + out + " looks, at " + f.position());
            helper.assertTrue(out >= 12, "sent up its own way first: " + out);
            helper.assertTrue(level.canSeeSky(f.blockPosition().above()) && !level.getBlockState(f.blockPosition().below()).isAir(), "stood on the open ground: " + f.position());
            helper.succeed();
        });
    }

    // ============================================================ the herd [work97]

    private static net.minecraft.world.entity.animal.Sheep sheep(ServerLevel level, BlockPos at, boolean ours) {
        net.minecraft.world.entity.animal.Sheep s = net.minecraft.world.entity.EntityType.SHEEP.create(level);
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        if (ours) s.addTag("mca_herd");
        level.addFreshEntity(s);
        return s;
    }

    private static void noBeasts(ServerLevel level, BlockPos round) {
        for (net.minecraft.world.entity.animal.Animal a : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
            new net.minecraft.world.phys.AABB(round).inflate(72, 40, 72))) a.discard();
    }

    private static double off(net.minecraft.world.entity.Entity e, BlockPos from) {
        return Math.hypot(e.getX() - from.getX() - 0.5, e.getZ() - from.getZ() - 0.5);
    }

    /** dw06: a herd on an open pasture grazes there, its young with it, and one that has strayed a little way walks back; a wild one is let be. */
    @GameTest(template = EMPTY, timeoutTicks = 2600, batch = "dw06_herd_keeps")
    public static void dw06_herd_keeps(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = town(helper, level, X0 + 30000, 1, StationTask.RANCH).get(0);
        BlockPos pasture = Kit.surface(level, X0 + 30000 + 22, Z + 6);
        noBeasts(level, pasture);
        f.assignPlot(WorkZone.around(pasture, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        f.setNoAi(true);                                                  // (its keeper's hand is not wanted here: only what the herd does)
        List<net.minecraft.world.entity.animal.Sheep> herd = new ArrayList<>();
        for (int i = 0; i < 3; i++) herd.add(sheep(level, pasture.offset(i - 1, 0, 1), true));
        herd.add(sheep(level, pasture.offset(14, 0, 0), true));
        net.minecraft.world.entity.animal.Sheep lamb = sheep(level, pasture.offset(0, 0, 2), false);
        lamb.setAge(-24000);
        com.jrpetty.mcassistant.entity.Drover.consider(f, level);
        helper.assertTrue(lamb.getTags().contains("mca_herd"), "the lamb born on the ground is the town's");
        herd.add(lamb);
        double[] most = { 0 };
        helper.onEachTick(() -> {
            if (helper.getTick() % 200 == 0) com.jrpetty.mcassistant.entity.Drover.consider(f, level);      // (its look round, as it takes it at work)
            if (helper.getTick() > 1400 && helper.getTick() % 20 == 0) for (var s : herd) most[0] = Math.max(most[0], off(s, pasture));
        });
        helper.runAtTickTime(2500, () -> {
            StringBuilder at = new StringBuilder();
            for (var s : herd) at.append(' ').append(Math.round(off(s, pasture)));
            Kit.log("[VT] dw06 the herd after two minutes, blocks from the middle of its pasture:" + at + "; the farthest any was in the last minute " + Math.round(most[0]));
            helper.assertTrue(most[0] < 9.0, "the herd keeps to its ground: " + most[0]);
            helper.succeed();
        });
    }

    /** dw07: a town has no more ranchers than it has herds, and two more getting one together. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw07_ranchers_for_herds")
    public static void dw07_ranchers_for_herds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, X0 + 36000, 44, StationTask.FARM);
        UUID id = folk.get(0).ownerId();
        Villages.ageForTests(id, Villages.Age.IRON);
        for (int i = 0; i < 6; i++) {
            folk.get(i).setJob(StationTask.RANCH);
            com.jrpetty.mcassistant.entity.Drover.keptForTests(folk.get(i).getUUID(), true);
        }
        double over = Villages.share(id, StationTask.RANCH);
        int room = com.jrpetty.mcassistant.entity.Drover.room(id);
        for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.Drover.keptForTests(folk.get(i).getUUID(), false);
        double bare = Villages.share(id, StationTask.RANCH);
        int least = com.jrpetty.mcassistant.entity.Drover.room(id);
        Kit.log("[VT] dw07 six ranchers of 44, each with a herd: " + over + " over the share, room for " + room + "; none with one: " + bare + " over, room for " + least);
        helper.assertTrue(room == 8 && least == 2, "room for those with herds and two more: " + room + ", " + least);
        helper.assertTrue(bare > over && bare >= 4 - 1.0e-6, "with no herds the rest are to spare for other work: " + over + " to " + bare);
        helper.succeed();
    }

    /**
     * dw08: a sheep up on a pillar with no way to it is given up in half a minute or so, and the next one is fetched home, by the
     * rancher's own day; all the while its day reads what it is at, and not "on a break".
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600, batch = "dw08_the_next_sheep")
    public static void dw08_the_next_sheep(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = town(helper, level, X0 + 42000, 1, StationTask.RANCH).get(0);
        BlockPos pasture = Kit.surface(level, X0 + 42000 + 16, Z + 6);
        noBeasts(level, pasture);
        f.assignPlot(WorkZone.around(pasture, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        f.insertItem(new ItemStack(Items.WHEAT, 8));
        BlockPos pillar = pasture.offset(0, 0, -15);
        for (int h = 0; h < 9; h++) level.setBlock(pillar.above(h), Blocks.STONE.defaultBlockState(), 3);
        var up = sheep(level, pillar.above(9), false);
        up.setNoAi(true);
        var there = sheep(level, pasture.offset(0, 0, 26), false);
        final long[] first = { -1 }, second = { -1 };
        final String[] said = { "", "" };
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (t < 5) return false;
            if (t == 5) helper.assertTrue(com.jrpetty.mcassistant.entity.Drover.busy(f) || com.jrpetty.mcassistant.entity.Drover.consider(f, level),
                "off after the sheep (or gone of its own accord already)");
            boolean out = com.jrpetty.mcassistant.entity.Drover.busy(f);
            if (out && t == 60) {
                said[0] = f.offWorkWhy();
                said[1] = com.jrpetty.mcassistant.entity.FolkSchedule.now(f).name();
            }
            if (!out && first[0] < 0) first[0] = t;
            if (first[0] >= 0 && out && second[0] < 0) second[0] = t;
            boolean home = there.getTags().contains("mca_herd");
            if (!home && t < 3500) return false;
            Kit.log("[VT] dw08 at " + t + ": let the one on the pillar go at " + first[0] + ", off again at " + second[0] + ", the other home " + home + ", " + Math.round(off(there, pasture))
                + " from the pasture; while out it was '" + said[0] + "' (" + said[1] + "); now " + f.debugLine());
            helper.assertTrue(first[0] > 0 && first[0] < 1300, "one there is no way to is given up: " + first[0]);
            helper.assertTrue(home && off(there, pasture) < 9.0, "the next one home");
            helper.assertTrue(said[0].contains("sheep") && said[1].equals("WORK"), "at its work, and not on a break: " + said[0] + ", " + said[1]);
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /**
     * dw15: a town with folk who have no bed of their own, a pig twenty blocks from the pasture and the only sheep eighty off: the sheep is
     * what its rancher goes for, all that way, and brings home; the pig is let be till then.
     */
    @GameTest(template = EMPTY, timeoutTicks = 5200, batch = "dw15_sheep_from_afar")
    public static void dw15_sheep_from_afar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = town(helper, level, X0 + 84000, 1, StationTask.RANCH).get(0);
        Kit.hold(level, X0 + 84000, Z + 40, 120);
        Kit.prepare(level, X0 + 84000, Z + 40, 120);
        BlockPos pasture = Kit.surface(level, X0 + 84000 + 16, Z + 6);
        for (net.minecraft.world.entity.animal.Animal a : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
            new net.minecraft.world.phys.AABB(pasture).inflate(130, 60, 130))) a.discard();
        f.assignPlot(WorkZone.around(pasture, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        f.insertItem(new ItemStack(Items.WHEAT, 8));
        f.insertItem(new ItemStack(Items.CARROT, 8));
        com.jrpetty.mcassistant.entity.Villages.tentedForTests(f.ownerId(), 5);
        net.minecraft.world.entity.animal.Pig pig = net.minecraft.world.entity.EntityType.PIG.create(level);
        pig.moveTo(pasture.getX() + 0.5, pasture.getY(), pasture.getZ() - 19.5, 0.0F, 0.0F);
        pig.setNoAi(true);
        level.addFreshEntity(pig);
        var there = sheep(level, Kit.surface(level, pasture.getX(), pasture.getZ() + 80), false);
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (t < 5) return false;
            if (t % 100 == 0) com.jrpetty.mcassistant.entity.Villages.tentedForTests(f.ownerId(), 5);
            if (t == 5) helper.assertTrue(com.jrpetty.mcassistant.entity.Drover.busy(f) || com.jrpetty.mcassistant.entity.Drover.consider(f, level),
                "off after the sheep (or gone of its own accord already)");
            boolean home = there.getTags().contains("mca_herd");
            if (!home && t < 5000) return false;
            Kit.log("[VT] dw15 at " + t + ": the sheep home " + home + ", " + Math.round(off(there, pasture)) + " from the pasture; the pig taken "
                + pig.getTags().contains("mca_herd") + "; now " + f.debugLine());
            helper.assertTrue(home && off(there, pasture) < 9.0, "the sheep eighty blocks off brought home");
            helper.assertTrue(!pig.getTags().contains("mca_herd"), "and the pig not first");
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /**
     * dw16: the pasture is by the town and not out in the country: four ranchers looking on four bearings of their own all find ground
     * just past the line the fields keep to.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw16_pasture_by_the_town")
    public static void dw16_pasture_by_the_town(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 96000;
        List<VillageFolkEntity> folk = town(helper, level, x, 4, StationTask.RANCH);
        Kit.hold(level, x, Z, 170);
        Kit.prepare(level, x, Z, 170);
        BlockPos heart = com.jrpetty.mcassistant.entity.Villages.get(folk.get(0).ownerId()).centre();
        int line = com.jrpetty.mcassistant.entity.LandUse.fieldLine(folk.get(0).ownerId());
        helper.runAtTickTime(20, () -> {
            for (net.minecraft.world.entity.animal.Animal a : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
                new net.minecraft.world.phys.AABB(heart).inflate(170, 60, 170))) a.discard();
            for (VillageFolkEntity f : folk) {
                BlockPos at = f.pastureForTests();
                int out = at == null ? -1 : Math.max(Math.abs(at.getX() - heart.getX()), Math.abs(at.getZ() - heart.getZ()));
                Kit.log("[VT] dw16 " + f.displayNameCap() + "'s pasture " + at + ", " + out + " out; the line " + line);
                helper.assertTrue(at != null && out > line && out <= line + 30, "by the town: " + out + " out, the line " + line);
            }
            helper.succeed();
        });
    }

    /**
     * dw19: hunters and beekeepers have their grounds by the town, wherever the bearing they are looking on points, and none over a lake
     * there is no way round; one staked on the far side of it is found grounds on this side.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw19_grounds_this_side")
    public static void dw19_grounds_this_side(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 3_240_000;
        List<VillageFolkEntity> folk = town(helper, level, x, 5, StationTask.HUNT);
        folk.get(3).setJob(StationTask.BEEKEEP);
        folk.get(4).setJob(StationTask.BEEKEEP);
        Kit.hold(level, x, Z, 170);
        Kit.prepare(level, x, Z, 170);
        java.util.UUID id = folk.get(0).ownerId();
        BlockPos heart = com.jrpetty.mcassistant.entity.Villages.get(id).centre();
        // A lake right across, from thirty-six blocks east of the square to forty-six, deeper than a folk wades.
        for (int dz = -168; dz <= 168; dz++) {
            for (int dx = 36; dx <= 46; dx++) {
                BlockPos top = Kit.surface(level, heart.getX() + dx, heart.getZ() + dz).below();
                for (int h = 0; h < 3; h++) level.setBlock(top.below(h), Blocks.WATER.defaultBlockState(), 2);
            }
        }
        helper.runAtTickTime(20, () -> {
            com.jrpetty.mcassistant.entity.Reach.reset();
            int line = com.jrpetty.mcassistant.entity.LandUse.growthReach(id);
            for (VillageFolkEntity f : folk) {
                BlockPos at = f.groundsForTests(f.stationTask());
                int out = at == null ? -1 : Math.max(Math.abs(at.getX() - heart.getX()), Math.abs(at.getZ() - heart.getZ()));
                Kit.log("[VT] dw19 " + f.displayNameCap() + " (" + f.stationTask() + "): " + (at == null ? "no ground" : at.subtract(heart).toShortString()) + ", " + out + " out; the town's line " + line);
                helper.assertTrue(at != null && at.getX() < heart.getX() + 36, "on this side of the water: " + at);
                helper.assertTrue(out <= line + 60, "by the town: " + out + " out, the line " + line);
            }
            VillageFolkEntity h = folk.get(0);
            BlockPos over = Kit.surface(level, heart.getX() + 90, heart.getZ() + 10);
            h.assignPlot(WorkZone.around(over, 20, WorkZone.DEFAULT_DEPTH), "Hunting Grounds");
            boolean moved = h.nearerGroundsForTests();
            BlockPos now = h.workZone().center();
            Kit.log("[VT] dw19 staked over the water, moved " + moved + " to " + now.subtract(heart).toShortString());
            helper.assertTrue(moved && now.getX() < heart.getX() + 36, "found grounds on this side");
            helper.assertTrue(!h.nearerGroundsForTests(), "and it keeps those");
            // [bees451] And a beekeeper whose meadow was pegged out a long way off: one nearer home.
            VillageFolkEntity k = folk.get(3);
            k.assignPlot(WorkZone.around(heart.offset(-340, 0, 0), 6, WorkZone.DEFAULT_DEPTH), "The Meadow");
            boolean came = k.nearerMeadowForTests();
            BlockPos meadow = k.workZone().center();
            Kit.log("[VT] dw19 keeper's meadow, moved " + came + " to " + meadow.subtract(heart).toShortString() + ", " + k.patchName());
            helper.assertTrue(came && Math.abs(meadow.getX() - heart.getX()) <= line + 60 && k.stationTask() == StationTask.BEEKEEP, "a meadow nearer home");
            helper.assertTrue(!k.nearerMeadowForTests(), "and it keeps that");
            helper.succeed();
        });
    }

    /**
     * dw17: a woodcutter with nothing left to do but look round its own wood puts what it gets in its own work chest there, not in the stores;
     * and a hand with nothing to do is sent to a wood with a tree in it, never to a bare one, and not two hundred blocks for logs nobody is short of.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw17_own_chest")
    public static void dw17_own_chest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 102000;
        List<VillageFolkEntity> folk = town(helper, level, x, 3, StationTask.WOOD);
        java.util.UUID id = folk.get(0).ownerId();
        com.jrpetty.mcassistant.entity.Villages.timberShortForTests(id, false);
        VillageFolkEntity near = folk.get(0), far = folk.get(1), hand = folk.get(2);
        hand.setJob(StationTask.FARM);
        near.assignPlot(WorkZone.around(Kit.surface(level, x + 44, Z), 8, WorkZone.DEFAULT_DEPTH), "the bare wood");
        far.assignPlot(WorkZone.around(Kit.surface(level, x - 58, Z), 8, WorkZone.DEFAULT_DEPTH), "the wood");
        BlockPos stump = Kit.surface(level, x - 58, Z + 3);
        for (int h = 0; h < 5; h++) level.setBlock(stump.above(h), Blocks.OAK_LOG.defaultBlockState(), 2);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int h = 3; h <= 5; h++) {
            BlockPos leaf = stump.offset(dx, h, dz);
            if (level.getBlockState(leaf).isAir()) level.setBlock(leaf, Blocks.OAK_LEAVES.defaultBlockState(), 2);
        }
        helper.runAtTickTime(20, () -> {
            WorkZone sent = hand.groundForTests(com.jrpetty.mcassistant.entity.goal.GatherGoal.Kind.LOGS);
            far.insertItem(new ItemStack(Items.CHEST));
            far.moveTo(x - 57.5, Kit.surface(level, x - 58, Z).getY(), Z + 0.5);
            BlockPos chest = far.productionChestForTests();
            String into = far.lentDepositForTests(far.workZone());
            Kit.log("[VT] dw17 the hand is sent to " + (sent == null ? "nowhere" : sent.center().toShortString()) + "; the cutter's chest " + chest + ", its logs go into " + into);
            helper.assertTrue(sent != null && sent.center().equals(far.workZone().center()), "to the wood with the tree in it, though the bare one is nearer");
            helper.assertTrue(chest != null && (chest.getX() + " " + chest.getY() + " " + chest.getZ()).equals(into), "its own chest: " + chest + ", " + into);
            for (int h = 0; h < 5; h++) level.setBlock(stump.above(h), Blocks.AIR.defaultBlockState(), 2);
            helper.succeed();
        });
    }

    /** dw18: a cutter with its wood four hundred blocks out sets off in the morning, and not again after its dinner; one near by goes back. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw18_too_far_today")
    public static void dw18_too_far_today(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 108000;
        List<VillageFolkEntity> folk = town(helper, level, x, 2, StationTask.WOOD);
        VillageFolkEntity far = folk.get(0), near = folk.get(1);
        BlockPos g = Kit.surface(level, x, Z);
        far.assignPlot(WorkZone.around(g.offset(400, 0, 0), 12, WorkZone.DEFAULT_DEPTH), "the far wood");
        near.assignPlot(WorkZone.around(g.offset(60, 0, 0), 12, WorkZone.DEFAULT_DEPTH), "the near wood");
        level.setDayTime(24000L * 8 + 1500);
        boolean dawn = far.tooFarForTests();
        level.setDayTime(24000L * 8 + 7600);
        boolean noon = far.tooFarForTests(), by = near.tooFarForTests();
        String says = far.stationForTests();
        Kit.log("[VT] dw18 the far one: in the morning " + dawn + ", after dinner " + noon + " (" + says + "); the near one " + by);
        helper.assertTrue(!dawn && noon && !by, "out in the morning, not again after dinner; the near one goes: " + dawn + " " + noon + " " + by);
        level.setDayTime(24000L * 8 + 1500);
        helper.succeed();
    }

    /** dw09: a sheep the far side of a long cliff with an elbow in it, forty blocks off, led home round the end of it. */
    @GameTest(template = EMPTY, timeoutTicks = 5200, batch = "dw09_round_the_cliff")
    public static void dw09_round_the_cliff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = town(helper, level, X0 + 48000, 1, StationTask.RANCH).get(0);
        BlockPos pasture = Kit.surface(level, X0 + 48000 + 16, Z + 6);
        noBeasts(level, pasture);
        f.assignPlot(WorkZone.around(pasture, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        f.insertItem(new ItemStack(Items.WHEAT, 8));
        // A cliff eight high across the way, twenty out: fifty-odd blocks long, with an elbow at each end turned toward the sheep.
        for (int dx = -28; dx <= 24; dx++) for (int h = 0; h < 8; h++) level.setBlock(pasture.offset(dx, h, 20), Blocks.STONE.defaultBlockState(), 2);
        for (int dz = 20; dz <= 32; dz++) for (int h = 0; h < 8; h++) {
            level.setBlock(pasture.offset(-28, h, dz), Blocks.STONE.defaultBlockState(), 2);
            level.setBlock(pasture.offset(24, h, dz), Blocks.STONE.defaultBlockState(), 2);
        }
        var sheep = sheep(level, pasture.offset(0, 0, 40), false);
        final double[] nearest = { 99 };
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (t < 5) return false;
            if (t == 5) helper.assertTrue(com.jrpetty.mcassistant.entity.Drover.busy(f) || com.jrpetty.mcassistant.entity.Drover.consider(f, level),
                "off after the sheep (or gone of its own accord already)");
            nearest[0] = Math.min(nearest[0], Math.sqrt(f.distanceToSqr(sheep)));
            boolean home = sheep.getTags().contains("mca_herd");
            if (t % 400 == 0) Kit.log("[VT] dw09 t" + t + ": the folk at " + f.blockPosition().subtract(pasture).toShortString() + ", the sheep at "
                + sheep.blockPosition().subtract(pasture).toShortString() + " from the pasture; out " + com.jrpetty.mcassistant.entity.Drover.busy(f));
            if (!home && t < 5100) return false;
            Kit.log("[VT] dw09 at " + t + ": home " + home + ", " + Math.round(off(sheep, pasture)) + " from the pasture; the folk came within " + Math.round(nearest[0]));
            helper.assertTrue(home && off(sheep, pasture) < 9.0, "led home round the cliff");
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /** dw10: a rancher whose pasture is a hundred and ten blocks out, and its break: taken by the pasture, not on the road to town and back. */
    @GameTest(template = EMPTY, timeoutTicks = 4200, batch = "dw10_break_out_there")
    public static void dw10_break_out_there(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 56000;
        VillageFolkEntity f = town(helper, level, x, 1, StationTask.RANCH).get(0);
        Kit.hold(level, x + 110, Z, 40);
        Kit.prepare(level, x + 110, Z, 40);
        BlockPos pasture = Kit.surface(level, x + 110, Z);
        noBeasts(level, pasture);
        for (int i = 0; i < 2; i++) sheep(level, pasture.offset(i * 2 - 1, 0, 2), true);
        f.assignPlot(WorkZone.around(pasture, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        f.insertItem(new ItemStack(Items.BREAD, 4));
        f.moveTo(pasture.getX() + 0.5, pasture.getY(), pasture.getZ() + 0.5, 0.0F, 0.0F);
        f.clearQueue();
        long start = f.breakStart(), length = f.breakLength();
        level.setDayTime(24000L * 8 + (start >= 24000L ? 6000L : start) + 5);
        final double[] farthest = { 0 };
        final int[] rested = { 0 };
        final String[] doing = { "" };
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (f.offWorkWhy().equals("on a break")) {
                double off = Math.sqrt(f.distanceToSqr(pasture.getCenter()));      // (its break: what it does after is its own)
                if ((int) (off / 10.0) > (int) (farthest[0] / 10.0)) Kit.log("[VT] dw10 @" + t + " " + Math.round(off) + " off its pasture: " + f.hobbyNow() + "; on shift " + f.onShift() + ", out " + com.jrpetty.mcassistant.entity.Outings.now(f) + ", trip " + com.jrpetty.mcassistant.entity.ShoppingTrips.stageForTests(f)
                    + ", " + Math.round(Math.sqrt(f.blockPosition().distSqr(f.villageCentre()))) + " from the heart, the plot at " + (f.workZone() == null ? null : f.workZone().center().toShortString()) + "; " + f.brainNoteForBooks() + "; " + f.goalNow() + "; at " + f.blockPosition().toShortString());
                farthest[0] = Math.max(farthest[0], off);
                rested[0]++;
                if (doing[0].isEmpty() && String.valueOf(f.hobbyNow()).startsWith("having a break")) doing[0] = f.hobbyNow();
            }
            if (t < length + 200) return false;
            Kit.log("[VT] dw10 a break of " + length + " ticks from " + start + ", " + rested[0] + " of them on it; the farthest it went from its pasture "
                + Math.round(farthest[0]) + "; " + doing[0] + "; its status now " + f.offWorkWhy());
            helper.assertTrue(rested[0] > length / 2, "it had its break: " + rested[0] + " of " + length);
            helper.assertTrue(farthest[0] < 40.0, "by its pasture: " + farthest[0]);
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /** dw14: a town with no stores, and a chest in every pack: one of them takes one to the heart, and the town has one, not eight side by side. */
    @GameTest(template = EMPTY, timeoutTicks = 5200, batch = "dw14_one_first_chest")
    public static void dw14_one_first_chest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 72000;
        List<VillageFolkEntity> folk = town(helper, level, x, 8, StationTask.FARM);
        // The chest the spawner set down for them taken up again, and each of them sent to a field of its own, well out from the heart.
        BlockPos middle = folk.get(0).villageCentre();
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-20, -3, -20), middle.offset(20, 4, 20))) {
            if (level.getBlockState(p).is(Blocks.CHEST)) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        com.jrpetty.mcassistant.entity.Villages.forgetStores(folk.get(0).ownerId());
        for (int i = 0; i < folk.size(); i++) {
            VillageFolkEntity f = folk.get(i);
            f.assignPlot(WorkZone.around(Kit.surface(level, x + (i % 2 == 0 ? -40 : 40), Z - 40 + i * 11), 4, WorkZone.DEFAULT_DEPTH), "a field");
            f.removeMatching(s -> s.is(Items.CHEST), 64);
            f.insertItem(new ItemStack(Items.CHEST));
        }
        final long[] first = { -1 };
        final int[] most = { 0 };
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (t % 20 != 0) return false;
            int chests = 0;
            BlockPos heart = folk.get(0).villageCentre();
            if (heart == null) return false;
            for (BlockPos p : BlockPos.betweenClosed(heart.offset(-14, -3, -14), heart.offset(14, 4, 14))) if (level.getBlockState(p).is(Blocks.CHEST)) chests++;
            most[0] = Math.max(most[0], chests);
            if (chests > 0 && first[0] < 0) first[0] = t;
            if (first[0] < 0 ? t < 5000 : t < Math.min(5100, first[0] + 900)) return false;
            Kit.log("[VT] dw14 the first chest down at " + first[0] + "; " + most[0] + " at the heart by " + t);
            helper.assertTrue(first[0] >= 0, "a chest taken to the heart");
            helper.assertTrue(most[0] == 1, "one of them, not one each: " + most[0]);
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /** dw11: a sheep fetched home with nobody looking on: folk out of sight travel their walks (FolkLod), and the sheep comes along. */
    @GameTest(template = EMPTY, timeoutTicks = 3700, batch = "dw11_out_of_sight")
    public static void dw11_out_of_sight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = town(helper, level, X0 + 64000, 1, StationTask.RANCH).get(0);
        BlockPos pasture = Kit.surface(level, X0 + 64000 + 16, Z + 6);
        noBeasts(level, pasture);
        f.assignPlot(WorkZone.around(pasture, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        f.insertItem(new ItemStack(Items.WHEAT, 8));
        var sheep = sheep(level, pasture.offset(4, 0, 40), false);
        com.jrpetty.mcassistant.entity.FolkLod.liveForTests(true);
        final int[] travelled = { 0 };
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (t < 5) return false;
            if (t == 5) helper.assertTrue(com.jrpetty.mcassistant.entity.Drover.busy(f) || com.jrpetty.mcassistant.entity.Drover.consider(f, level),
                "off after the sheep (or gone of its own accord already)");
            if (f.getNavigation() instanceof com.jrpetty.mcassistant.entity.FolkNavigation n && n.travelling()) travelled[0]++;
            boolean home = sheep.getTags().contains("mca_herd");
            if (!home && t < 3600) return false;
            com.jrpetty.mcassistant.entity.FolkLod.liveForTests(false);
            Kit.log("[VT] dw11 at " + t + ": home " + home + ", " + Math.round(off(sheep, pasture)) + " from the pasture; " + travelled[0]
                + " ticks travelled out of sight; the folk " + Math.round(Math.sqrt(f.distanceToSqr(sheep))) + " from it");
            helper.assertTrue(travelled[0] > 100, "its walks travelled, not walked: " + travelled[0]);
            helper.assertTrue(home && off(sheep, pasture) < 9.0, "led home with nobody looking");
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /** dw12: a town has no more smelters than there is smelting for, by the best of the last few days' work at its furnaces, and two more; a weekend off loses it none. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw12_smelters_for_the_ore")
    public static void dw12_smelters_for_the_ore(GameTestHelper helper) {
        java.util.UUID id = new java.util.UUID(98, 12);
        com.jrpetty.mcassistant.entity.Smelteries.worked(id, 10, 90);          // the day it was begun in: part of one
        int part = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 10), after = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 11);
        com.jrpetty.mcassistant.entity.Smelteries.worked(id, 11, 1500);
        int counting = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 11), counted = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 12);
        com.jrpetty.mcassistant.entity.Smelteries.worked(id, 12, 100);
        int slack = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 12), next = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 13);
        int monday = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 15), later = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 16),
            idle = com.jrpetty.mcassistant.entity.Smelteries.roomForTests(id, 17);
        Kit.log("[VT] dw12 room for smelters: the first day " + part + ", " + after + "; 1500 seconds' work counted " + counting + " then " + counted
            + "; a slack day " + slack + " then " + next + "; after two days off " + monday + ", then " + later + "; days of nothing " + idle);
        helper.assertTrue(part == Integer.MAX_VALUE && after == Integer.MAX_VALUE && counting == Integer.MAX_VALUE, "no limit till a whole day is counted");
        helper.assertTrue(counted == 10 && slack == 10 && next == 10 && monday == 10 && later == 3 && idle == 2, "a hand for every half a shift's work, and two: "
            + counted + ", " + slack + ", " + next + ", " + monday + ", " + later + ", " + idle);
        helper.succeed();
    }

    /** dw13: a folk on a way made by hand, before it has ever asked for one of its own, can still ask for one. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "dw13_hand_made_way")
    public static void dw13_hand_made_way(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 159200, z = 90000;
        Kit.hold(level, x, z, 32);
        net.minecraft.core.BlockPos at = Kit.surface(level, x, z);
        VillageFolkEntity f = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, at, 0.0F);
        helper.assertTrue(f != null, "a folk");
        f.setOnGround(true);                                                // just raised: it plans nothing till it has landed
        java.util.List<net.minecraft.world.level.pathfinder.Node> cells = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) cells.add(new net.minecraft.world.level.pathfinder.Node(at.getX() + i, at.getY(), at.getZ()));
        f.getNavigation().moveTo(new net.minecraft.world.level.pathfinder.Path(cells, at.east(5), true), 1.0);
        helper.assertTrue(!f.getNavigation().isDone() && f.getNavigation().getTargetPos() == null, "on its way by hand, with no walk asked for");
        helper.assertTrue(f.getNavigation().createPath(at.south(6), 0) != null, "and it finds its own way too");   // it threw here
        helper.succeed();
    }

    /**
     * dw20: [flock465] a flock of seven on one pasture, two pigs and no sheep on the next, nothing wild for miles and the town short of beds: the
     * second rancher walks a pair over from the first's, and no more than the pair; and with wool wanted none of the flock is mutton.
     */
    @GameTest(template = EMPTY, timeoutTicks = 9200, batch = "dw20_a_flock_shared")
    public static void dw20_a_flock_shared(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 114000;
        List<VillageFolkEntity> folk = town(helper, level, x, 2, StationTask.RANCH);
        VillageFolkEntity a = folk.get(0), b = folk.get(1);
        java.util.UUID id = a.ownerId();
        BlockPos flock = Kit.surface(level, x + 26, Z + 8), bare = Kit.surface(level, x - 22, Z + 8);
        for (net.minecraft.world.entity.animal.Animal w : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
            new net.minecraft.world.phys.AABB(flock).inflate(130, 60, 130))) w.discard();
        a.assignPlot(WorkZone.around(flock, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        b.assignPlot(WorkZone.around(bare, 6, WorkZone.DEFAULT_DEPTH), "the other pasture");
        b.insertItem(new ItemStack(Items.WHEAT, 8));
        com.jrpetty.mcassistant.entity.Market.bedsShortForTests(id, 12);
        for (int i = 0; i < 7; i++) sheep(level, flock.offset(i % 3 - 1, 0, i / 3 - 1), true).setPersistenceRequired();
        for (int i = 0; i < 2; i++) {
            net.minecraft.world.entity.animal.Pig pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.moveTo(bare.getX() + 0.5 + 2 * i, bare.getY(), bare.getZ() + 1.5, 0.0F, 0.0F);
            pig.addTag("mca_herd");
            pig.setPersistenceRequired();
            level.addFreshEntity(pig);
        }
        long[] since = { -1 };
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (t < 5) return false;
            com.jrpetty.mcassistant.entity.Market.bedsShortForTests(id, 12);       // (its own count of a morning says none)
            com.jrpetty.mcassistant.entity.Market.hungryForTests(id, false);        // (a hungry town eats its mutton)
            if (t == 5) helper.assertTrue(!a.cullForTests(), "no mutton while the town has beds to make");
            int there = flockAt(level, flock), here = flockAt(level, bare);
            if (here >= 2 && since[0] < 0) since[0] = t;
            if (t < 9000 && (since[0] < 0 || t < since[0] + 300)) return false;
            Kit.log("[VT] dw20 at " + t + " (a pair of its own at " + since[0] + "): " + there + " on the first pasture, " + here + " on the second; now " + b.debugLine());
            helper.assertTrue(since[0] > 0 && here == 2 && there == 5, "a pair walked over, and no more: " + there + " and " + here);
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    /**
     * dw21: [goods469] a town short of beds with a rancher, no sheep, nothing wild about, no coin left, and timber to spare; the next town with thirteen on a
     * pasture a hundred and forty blocks off: the rancher walks over, leads three home after its sheaf ([flock472] in the one trip), and the next town has timber for them. Its
     * wool, too, is paid for in timber.
     */
    @GameTest(template = EMPTY, timeoutTicks = 15000, batch = "dw21_a_flock_bought")
    public static void dw21_a_flock_bought(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 120000;
        VillageFolkEntity b = town(helper, level, x, 1, StationTask.RANCH).get(0);
        Kit.hold(level, x + 95, Z, 190);
        Kit.prepare(level, x + 190, Z, 72);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x + 190, Z), 0.0F);
        helper.assertTrue(a != null && a.ownerId() != null && !a.ownerId().equals(b.ownerId()), "a town of its own over there");
        a.ensurePersona();
        a.setJob(StationTask.RANCH);
        a.keepTradeForTests();
        java.util.UUID poor = b.ownerId(), rich = a.ownerId();
        BlockPos flock = Kit.surface(level, x + 164, Z + 8), bare = Kit.surface(level, x + 26, Z + 8);
        for (net.minecraft.world.entity.animal.Animal w : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
            new net.minecraft.world.phys.AABB(flock).inflate(260, 60, 130))) w.discard();
        a.assignPlot(WorkZone.around(flock, 6, WorkZone.DEFAULT_DEPTH), "the pasture");
        b.assignPlot(WorkZone.around(bare, 6, WorkZone.DEFAULT_DEPTH), "the bare pasture");
        b.insertItem(new ItemStack(Items.WHEAT, 8));
        for (int i = 0; i < 13; i++) sheep(level, flock.offset(i % 4 - 1, 0, i / 4 - 1), true).setPersistenceRequired();
        com.jrpetty.mcassistant.entity.EconomyEra.setForTests(poor, com.jrpetty.mcassistant.entity.EconomyEra.Stage.COIN, com.jrpetty.mcassistant.entity.EconomyEra.Route.MARKET);
        com.jrpetty.mcassistant.entity.EconomyEra.setForTests(rich, com.jrpetty.mcassistant.entity.EconomyEra.Stage.COIN, com.jrpetty.mcassistant.entity.EconomyEra.Route.MARKET);
        com.jrpetty.mcassistant.village.Ledger.takeCoins(poor, com.jrpetty.mcassistant.village.Ledger.coins(poor));
        for (int i = 0; i < 14; i++) com.jrpetty.mcassistant.entity.Market.intoStores(level, poor, new ItemStack(Items.OAK_LOG, 64));
        com.jrpetty.mcassistant.entity.Market.intoStores(level, rich, new ItemStack(Items.WHITE_WOOL, 64));
        java.util.function.Predicate<ItemStack> wool = s -> s.is(Items.WHITE_WOOL), logs = s -> s.is(Items.OAK_LOG);
        int woolThen = com.jrpetty.mcassistant.entity.Market.stock(level, poor, wool), logsThen = com.jrpetty.mcassistant.entity.Market.stock(level, rich, logs);
        int had = com.jrpetty.mcassistant.entity.Market.stock(level, poor, logs);
        var bought = com.jrpetty.mcassistant.entity.TownImports.buy(level, com.jrpetty.mcassistant.entity.Villages.get(poor), Items.WHITE_WOOL, 8, 4, 1, true);
        int logsPaid = com.jrpetty.mcassistant.entity.Market.stock(level, rich, logs) - logsThen;
        Kit.log("[VT] dw21 wool for goods: " + bought + "; the buyer's logs " + had + " -> " + com.jrpetty.mcassistant.entity.Market.stock(level, poor, logs) + ", the seller's " + logsPaid + " more");
        helper.assertTrue(bought.items() == 8 && bought.coins() == 0 && com.jrpetty.mcassistant.entity.Market.stock(level, poor, wool) - woolThen == 8 && logsPaid > 0,
            "eight wool for timber: " + bought + ", " + logsPaid + " logs");
        // [colours471] Wool of any colour does for a bed: grey, when grey is what the next town has.
        com.jrpetty.mcassistant.entity.Market.intoStores(level, rich, new ItemStack(Items.LIGHT_GRAY_WOOL, 64));
        var grey = com.jrpetty.mcassistant.entity.TownImports.buyAny(level, com.jrpetty.mcassistant.entity.Villages.get(poor), net.minecraft.tags.ItemTags.WOOL, 8, 4, 2, true);
        int greyHere = com.jrpetty.mcassistant.entity.Market.stock(level, poor, s -> s.is(Items.LIGHT_GRAY_WOOL));
        Kit.log("[VT] dw21 wool of any colour: " + grey + ", grey in the buyer's stores " + greyHere);
        helper.assertTrue(grey.items() == 16 && greyHere == 16, "sixteen of the grey: " + grey + ", " + greyHere);
        long[] since = { -1 };
        MineSiteGameTests.each(helper, () -> {
            long t = helper.getTick();
            if (t < 5) return false;
            com.jrpetty.mcassistant.entity.Market.bedsShortForTests(poor, 12);
            com.jrpetty.mcassistant.entity.Market.bedsShortForTests(rich, 0);
            com.jrpetty.mcassistant.entity.Market.hungryForTests(poor, false);
            com.jrpetty.mcassistant.entity.Market.hungryForTests(rich, false);
            if (Math.floorMod(level.getDayTime(), 24000L) > 6500L) level.setDayTime(24000L * 8 + 1500);       // (a morning as long as it takes)
            // (Nothing wild, and none that the ground brought with it after the sweep.)
            if (t % 10 == 5) for (net.minecraft.world.entity.animal.Animal w : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
                new net.minecraft.world.phys.AABB(flock).inflate(260, 60, 130), w -> !w.getTags().contains("mca_herd") || t < 20 && w.distanceToSqr(bare.getCenter()) < 60.0 * 60.0)) w.discard();
            if (t % 200 == 0) com.jrpetty.mcassistant.entity.Drover.consider(b, level);
            int there = flockAt(level, flock), here = flockAt(level, bare);
            if (t > 20 && here >= 2 && since[0] < 0) since[0] = t;
            if (t % 1000 == 0) Kit.log("[VT] dw21 at " + t + ": " + there + " there, " + here + " here; " + b.debugLine());
            if (t < 14800 && (since[0] < 0 || t < since[0] + 300)) return false;
            long sold = com.jrpetty.mcassistant.entity.Villages.news(rich).stream().filter(n -> n.text().contains("sold three sheep to") && n.text().contains(" for ")).count();
            // (Every sheep near either pasture: one that has strayed a few steps off the middle of it is no less there.)
            int about = near(level, flock, 30), home = near(level, bare, 30);
            Kit.log("[VT] dw21 at " + t + " (a pair of its own at " + since[0] + "): " + there + " on the next town's pasture, " + about + " round it, " + here + " on its own, " + home
                + " round that; the next town sold " + sold);
            helper.assertTrue(since[0] > 0 && home == 3 && about == 10, "three walked home together: " + there + " and " + here);
            helper.assertTrue(sold == 1, "and all three paid for, in coin or goods: " + sold);
            helper.runAfterDelay(1, helper::succeed);
            return true;
        });
    }

    private static int near(ServerLevel level, BlockPos at, int r) {
        return level.getEntitiesOfClass(net.minecraft.world.entity.animal.Sheep.class, new net.minecraft.world.phys.AABB(at).inflate(r, 12, r), s -> s.isAlive() && !s.isBaby()).size();
    }

    private static int flockAt(ServerLevel level, BlockPos at) {
        return level.getEntitiesOfClass(net.minecraft.world.entity.animal.Sheep.class, new net.minecraft.world.phys.AABB(at).inflate(9, 6, 9), s -> s.isAlive() && !s.isBaby()).size();
    }

    /** [swap486] A young town with no coin yet: the wool for its beds and the glass for its windows swapped for its lapis with the next town, which keeps what its own houses want; and nothing of a town at war with it. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dw23_swaps")
    public static void dw23_swaps_with_the_next_town(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X0 + 134000;
        VillageFolkEntity b = town(helper, level, x, 1, StationTask.RANCH).get(0);
        Kit.hold(level, x + 95, Z, 190);
        Kit.prepare(level, x + 190, Z, 72);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x + 190, Z), 0.0F);
        helper.assertTrue(a != null && a.ownerId() != null && !a.ownerId().equals(b.ownerId()), "a town of its own over there");
        java.util.UUID poor = b.ownerId(), rich = a.ownerId();
        var v = com.jrpetty.mcassistant.entity.Villages.get(poor);
        com.jrpetty.mcassistant.entity.EconomyEra.setForTests(poor, com.jrpetty.mcassistant.entity.EconomyEra.Stage.COMMONS, com.jrpetty.mcassistant.entity.EconomyEra.Route.MARKET);
        com.jrpetty.mcassistant.entity.Market.intoStores(level, poor, new ItemStack(Items.LAPIS_LAZULI, 64));
        com.jrpetty.mcassistant.entity.Market.intoStores(level, poor, new ItemStack(Items.LAPIS_LAZULI, 64));
        com.jrpetty.mcassistant.entity.Market.intoStores(level, poor, new ItemStack(Items.LAPIS_LAZULI, 64));
        for (int i = 0; i < 2; i++) com.jrpetty.mcassistant.entity.Market.intoStores(level, rich, new ItemStack(Items.WHITE_WOOL, 64));
        com.jrpetty.mcassistant.entity.Market.intoStores(level, rich, new ItemStack(Items.GLASS, 64));
        com.jrpetty.mcassistant.entity.Market.bedsShortForTests(rich, 32);
        com.jrpetty.mcassistant.entity.Restore.emptyWindowsForTests(rich, 32);
        com.jrpetty.mcassistant.entity.Restore.emptyWindowsForTests(poor, 64);
        // Two houses of four, and not a bed made up in either.
        com.jrpetty.mcassistant.village.Ledger.built(poor, "house", v.centre().offset(24, 0, 0), net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.village.Ledger.built(poor, "house", v.centre().offset(-24, 0, 0), net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.Villages.upForTests(poor, "house");
        com.jrpetty.mcassistant.entity.Villages.upForTests(poor, "house");
        com.jrpetty.mcassistant.entity.Villages.bedsForTests(poor, level.getGameTime(), 0);
        com.jrpetty.mcassistant.entity.Villages.forgetStock();
        java.util.function.Predicate<ItemStack> wool = s -> s.is(Items.WHITE_WOOL), glass = s -> s.is(Items.GLASS), blue = s -> s.is(Items.LAPIS_LAZULI);
        long day = level.getDayTime() / 24000L;
        com.jrpetty.mcassistant.village.Ledger.note(poor, "war/" + rich, String.valueOf(day));
        com.jrpetty.mcassistant.entity.Market.buyGlass(level, v, day);
        int atWar = com.jrpetty.mcassistant.entity.Market.stock(level, poor, glass);
        com.jrpetty.mcassistant.village.Ledger.note(poor, "war/" + rich, "");
        com.jrpetty.mcassistant.entity.Market.buyWool(level, v, day);
        com.jrpetty.mcassistant.entity.Market.buyGlass(level, v, day);
        int gotWool = com.jrpetty.mcassistant.entity.Market.stock(level, poor, wool), gotGlass = com.jrpetty.mcassistant.entity.Market.stock(level, poor, glass);
        int keptWool = com.jrpetty.mcassistant.entity.Market.stock(level, rich, wool), keptGlass = com.jrpetty.mcassistant.entity.Market.stock(level, rich, glass);
        int paid = com.jrpetty.mcassistant.entity.Market.stock(level, rich, blue);
        Kit.log("[VT] dw23 beds short " + com.jrpetty.mcassistant.entity.Market.bedsShort(poor) + "; at war " + atWar + " glass; then " + gotWool + " wool and " + gotGlass
            + " glass for " + paid + " lapis; the other town keeps " + keptWool + " and " + keptGlass);
        helper.assertTrue(atWar == 0, "nothing of a town at war with it: " + atWar);
        helper.assertTrue(gotWool >= 8 && gotGlass >= 8 && paid > 0, "wool " + gotWool + " and glass " + gotGlass + " for lapis " + paid);
        helper.assertTrue(keptWool >= 96 && keptGlass >= 12 + 16, "the seller's own beds' and windows' kept: " + keptWool + ", " + keptGlass);
        helper.succeed();
    }
}
