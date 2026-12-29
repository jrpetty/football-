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
}
