package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Job;
import com.jrpetty.mcassistant.entity.MineStairs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.goal.GatherGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Nobody is left at the bottom of a mine (entity/MineStairs, MineGoal): a folk on stairs somebody broke
 * mends them as it climbs; a folk shut in down there with no stairs at all cuts its own up to the sky;
 * a hand sent for stone never takes a step from under the stairs; and a folk lost underground with
 * nothing to do down there is sent up of its own accord.
 *
 * <p>The test world is flat, three blocks of earth over bedrock, so each test stands a block of rock on
 * it to be underground in.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class MineStairsGameTests {

    private static final String EMPTY = "empty";

    /** A block of rock on the flat world, `half` out each way and `height` high: the y of its top surface. */
    private static int rock(ServerLevel level, int cx, int cz, int half, int height) {
        int base = Kit.surface(level, cx, cz).getY();
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                for (int y = base; y < base + height; y++) {
                    level.setBlock(new BlockPos(cx + dx, y, cz + dz), Blocks.STONE.defaultBlockState(), 2);
                }
            }
        }
        return base + height;
    }

    private static VillageFolkEntity folk(ServerLevel level, BlockPos home, BlockPos at) {
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, home, 0.0F);
        if (f == null) return null;
        f.clearQueue();
        f.getInventoryItems().clear();
        f.insertItem(new ItemStack(Items.STONE_PICKAXE));
        f.insertItem(new ItemStack(Items.COBBLESTONE, 32));
        f.insertItem(new ItemStack(Items.TORCH, 8));
        f.insertItem(new ItemStack(Items.BREAD, 8));
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        return f;
    }

    /** No break, no meal and no bell in the middle of a test of something else. */
    private static void keepAtWork(ServerLevel level, VillageFolkEntity f) {
        if (f.breakNowForTests()) level.setDayTime(level.getDayTime() + 200);
    }

    /**
     * Stairs fourteen steps down into rock, two steps' floors taken out from under them and a block laid
     * across a third: a folk at the bottom, sent up, climbs them, laying the floors again and cutting the
     * block out as it goes, and comes out at the top.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "ms01_mends_stairs")
    public static void ms01_mends_stairs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 510000, z = 60000;
        Kit.hold(level, x, z, 40);
        Kit.prepare(level, x, z, 40);
        int top = rock(level, x, z, 18, 24);
        List<BlockPos> steps = new ArrayList<>();
        for (int k = 0; k <= 14; k++) {
            BlockPos s = new BlockPos(x, top - k, z - k);
            steps.add(s);
            for (int h = 0; h <= 2; h++) level.setBlock(s.above(h), Blocks.AIR.defaultBlockState(), 2);
        }
        MineStairs.record(level, MineStairs.plotKey(new BlockPos(x, 0, z)), steps);
        BlockPos gone5 = steps.get(5).below(), gone6 = steps.get(6).below();
        level.setBlock(gone5, Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(gone6, Blocks.AIR.defaultBlockState(), 2);
        BlockPos laid = steps.get(9);
        level.setBlock(laid, Blocks.GRAVEL.defaultBlockState(), 2);
        BlockPos bottom = steps.get(14);
        VillageFolkEntity f = folk(level, new BlockPos(x + 6, top, z + 6), bottom);
        helper.assertTrue(f != null, "a folk");
        helper.assertTrue(MineStairs.underground(level, bottom), "the bottom of the stairs is underground");
        helper.runAtTickTime(5, () -> f.enqueueFront(Job.mine(bottom.getY(), MineStairs.OUT)));
        helper.onEachTick(() -> {
            keepAtWork(level, f);
            long t = helper.getTick();
            BlockPos at = f.blockPosition();
            if (t % 200 == 0) Kit.log("ms01 @" + t + " at " + at.toShortString() + " — " + f.debugLine());
            if (at.getY() >= top && !MineStairs.underground(level, at)) {
                boolean floors = !level.getBlockState(gone5).isAir() && !level.getBlockState(gone6).isAir();
                boolean clear = level.getBlockState(laid).getCollisionShape(level, laid).isEmpty();
                Kit.log("ms01 out at " + t + " at " + at.toShortString() + "; floors laid again " + floors
                    + " (" + level.getBlockState(gone5).getBlock() + ", " + level.getBlockState(gone6).getBlock() + "), the block across the stairs cut out " + clear);
                helper.assertTrue(floors, "the two steps taken out from under the stairs are laid again");
                helper.assertTrue(clear, "the block laid across the stairs is cut out");
                helper.succeed();
            }
        });
    }

    /** Shut in fourteen down in solid rock, no stairs anywhere: it cuts its own up to the sky, and they are kept. */
    @GameTest(template = EMPTY, timeoutTicks = 3600, batch = "ms02_digs_out")
    public static void ms02_digs_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 514000, z = 60000;
        Kit.hold(level, x, z, 40);
        Kit.prepare(level, x, z, 40);
        int top = rock(level, x, z, 18, 22);
        BlockPos pocket = new BlockPos(x, top - 14, z);
        level.setBlock(pocket, Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(pocket.above(), Blocks.AIR.defaultBlockState(), 2);
        VillageFolkEntity f = folk(level, new BlockPos(x + 4, top, z + 4), pocket);
        helper.assertTrue(f != null, "a folk");
        helper.runAtTickTime(5, () -> f.enqueueFront(Job.mine(pocket.getY(), MineStairs.OUT)));
        final long[] out = { -1 };
        helper.onEachTick(() -> {
            keepAtWork(level, f);
            long t = helper.getTick();
            BlockPos at = f.blockPosition();
            if (t % 300 == 0) Kit.log("ms02 @" + t + " at " + at.toShortString() + " — " + f.debugLine());
            if (out[0] < 0 && t > 5 && MineStairs.open(level, at)) {
                out[0] = t;
                Kit.log("ms02 out at " + t + " at " + at.toShortString() + " (" + (at.getY() - pocket.getY()) + " up)");
                helper.assertTrue(at.getY() - pocket.getY() >= 10, "it climbed out of the rock, not round it: " + at.toShortString());
            }
            if (out[0] < 0) return;
            // Its run ends on its next look round, out in the open: the stairs it cut are kept then.
            int longest = 0;
            for (long key : MineStairs.keysForTests(level)) longest = Math.max(longest, MineStairs.stairsForTests(level, key).size());
            if (longest >= 8) {
                Kit.log("ms02 stairs kept by " + t + ": " + longest + " steps");
                helper.succeed();
            } else if (t - out[0] > 200) {
                helper.fail("the stairs it cut are kept: " + longest + " steps — " + f.debugLine());
            }
        });
    }

    /**
     * A hand sent for stone beside a mine's stairs: the floors of the steps (the nearest stone there is)
     * are not what it goes for; the rock further off is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "ms03_stairs_spared")
    public static void ms03_stairs_spared(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 518000, z = 60000;
        Kit.hold(level, x, z, 32);
        Kit.prepare(level, x, z, 32);
        BlockPos g = Kit.surface(level, x, z);
        // Six steps' floors, stone in the grass, the stairs' head at the folk's feet.
        List<BlockPos> steps = new ArrayList<>();
        List<BlockPos> floors = new ArrayList<>();
        for (int k = 0; k < 6; k++) {
            BlockPos step = g.offset(1 + k, 0, 0);
            steps.add(step);
            floors.add(step.below());
            level.setBlock(step.below(), Blocks.STONE.defaultBlockState(), 2);
        }
        // The rock to take: a row of stone ten blocks off.
        List<BlockPos> rock = new ArrayList<>();
        for (int k = 0; k < 6; k++) {
            BlockPos r = g.offset(-10, -1, -3 + k);
            rock.add(r);
            level.setBlock(r, Blocks.STONE.defaultBlockState(), 2);
        }
        // [mine7] Its town's heart well off (a hand of the town cuts no stone in the town's ground, TownDigs).
        Kit.hold(level, x - 160, z, 16);
        Kit.prepare(level, x - 160, z, 16);
        VillageFolkEntity f = folk(level, Kit.surface(level, x - 160, z), g);
        helper.assertTrue(f != null, "a folk");
        GatherGoal gather = new GatherGoal(f);
        BlockPos before = gather.nearestForTests(GatherGoal.Kind.STONE);
        MineStairs.record(level, MineStairs.plotKey(g), steps);
        BlockPos after = gather.nearestForTests(GatherGoal.Kind.STONE);
        Kit.log("ms03 sent for stone: before the stairs were known it went for " + (before == null ? "nothing" : before.toShortString())
            + "; with them known, " + (after == null ? "nothing" : after.toShortString()));
        helper.assertTrue(before != null && floors.contains(before), "the steps' floors are the nearest stone there is: " + before);
        helper.assertTrue(after != null && rock.contains(after), "with the stairs known it goes for the rock further off: " + after);
        helper.succeed();
    }

    /**
     * A folk lost in a hole in the rock with nothing to do down there and no way up it can walk: it is
     * sent up of its own accord (MineStairs.lookForAWayUp), and comes out.
     */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "ms04_lost_folk")
    public static void ms04_lost_folk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 522000, z = 60000;
        Kit.hold(level, x, z, 40);
        Kit.prepare(level, x, z, 40);
        int top = rock(level, x, z, 18, 18);
        BlockPos pocket = new BlockPos(x, top - 10, z);
        for (int dx = 0; dx <= 2; dx++) {
            level.setBlock(pocket.offset(dx, 0, 0), Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(pocket.offset(dx, 1, 0), Blocks.AIR.defaultBlockState(), 2);
        }
        VillageFolkEntity f = folk(level, new BlockPos(x + 4, top, z + 4), pocket);
        helper.assertTrue(f != null, "a folk");
        final boolean[] sent = { false };
        helper.onEachTick(() -> {
            keepAtWork(level, f);
            long t = helper.getTick();
            BlockPos at = f.blockPosition();
            Job j = f.peekJob();
            if (!sent[0] && j != null && j.type() == Job.Type.MINE && MineStairs.OUT.equals(j.arg())) {
                sent[0] = true;
                Kit.log("ms04 sent up at " + t + " from " + at.toShortString());
            }
            if (t % 400 == 0) Kit.log("ms04 @" + t + " at " + at.toShortString() + " — " + f.debugLine());
            if (t > 20 && MineStairs.open(level, at)) {
                Kit.log("ms04 out at " + t + " at " + at.toShortString() + "; sent up by itself " + sent[0]);
                helper.assertTrue(sent[0], "it was sent up because it was lost, not by the test");
                helper.succeed();
            }
        });
    }

    /**
     * [bank420] A folk under a ledge at the foot of a cliff, its town up on top and no way there it can walk, but open ground before
     * it: not lost, and never sent up out of a mine it was not in (a fisher on the river's bank was, four times in an afternoon).
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "ms05_under_the_bank")
    public static void ms05_under_the_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 526000, z = 60000;
        Kit.hold(level, x, z, 40);
        Kit.prepare(level, x, z, 40);
        int top = rock(level, x, z, 22, 22);
        int foot = top - 9;
        for (int dx = -6; dx <= 6; dx++) for (int dz = 4; dz <= 18; dz++) for (int y = foot; y <= top + 1; y++) {
            level.setBlock(new BlockPos(x + dx, y, z + dz), Blocks.AIR.defaultBlockState(), 2);                       // the open ground below
        }
        BlockPos ledge = new BlockPos(x, foot, z + 2);
        for (int dz = 0; dz <= 2; dz++) for (int h = 0; h < 2; h++) level.setBlock(ledge.offset(0, h, dz - 1), Blocks.AIR.defaultBlockState(), 2);
        VillageFolkEntity f = folk(level, new BlockPos(x, top, z - 10), ledge);
        helper.assertTrue(f != null, "a folk");
        helper.assertTrue(MineStairs.underground(level, ledge), "rock over the ledge");
        final int[] under = { 0 };
        helper.onEachTick(() -> {
            keepAtWork(level, f);
            long t = helper.getTick();
            if (!MineStairs.underground(level, f.blockPosition())) { f.getNavigation().stop(); f.teleportTo(ledge.getX() + 0.5, ledge.getY(), ledge.getZ() + 0.5); }
            else under[0]++;
            Job j = f.peekJob();
            if (j != null && j.type() == Job.Type.MINE && MineStairs.OUT.equals(j.arg())) helper.fail("sent up out of a mine at " + t + ": " + f.debugLine());
            if (t < 800) return;
            Kit.log("[VT] ms05 " + under[0] + " ticks under the ledge, never sent up; " + f.debugLine());
            helper.assertTrue(under[0] > 400, "under the ledge: " + under[0] + " ticks");
            helper.succeed();
        });
    }
}
