package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.RampWalls;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * [minersdry] Miners kept dry.
 * <ul>
 * <li><b>md01</b> An old great-work bridge, its ramps three wide with nothing either side, a beach pocket of water under one
 *     ramp's sides: the town walls each open side (a cheek of the bridge's stone down to the ground and a length of its wall
 *     on top), every block paid for with a block of cobbled deepslate out of the stores, nothing laid while the stores have
 *     none, and nothing on a side where the bank comes up level with the step.</li>
 * <li><b>md02</b> A miner's straight way crossed by a strip of water a block deep over the ground (a beach pocket, a puddle),
 *     with a dry way round its end: it walks round, never a tick in the water. (Shallow water was waded as no swim by every
 *     folk: a third of the miners' wet ticks in a soak.)</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class MinersDryGameTests {

    private static final String EMPTY = "empty";

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "md01_old_bridge_ramps_walled")
    public static void md01_old_bridge_ramps_walled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x0 = 6_840_000, z0 = 40_000;
        Kit.hold(level, x0 + 20, z0, 48);
        Kit.prepare(level, x0 + 20, z0, 48);
        BlockPos heart = Kit.surface(level, x0, z0);
        VillageFolkEntity f = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        int g = heart.getY();                                              // the first air over the flat ground
        // A river seven wide and three deep across the way east, thirty long; and a beach pocket a block deep beside the
        // near ramp's sides (two to four off its middle, both sides), where the bank is left low.
        for (int x = x0 + 20; x <= x0 + 26; x++) for (int z = z0 - 15; z <= z0 + 15; z++)
            for (int dy = 1; dy <= 3; dy++) level.setBlock(new BlockPos(x, g - dy, z), Blocks.WATER.defaultBlockState(), 2);
        for (int x = x0 + 15; x <= x0 + 18; x++) for (int off = 2; off <= 4; off++) for (int s : new int[]{ -1, 1 })
            level.setBlock(new BlockPos(x, g - 1, z0 + s * off), Blocks.WATER.defaultBlockState(), 2);
        BlockPos site = RampWalls.stageOldBridgeForTests(level, v.id(), x0, z0, Direction.EAST, 20, 26, g - 1);
        List<BlockPos> plan = RampWalls.planForTests(level, site);
        Kit.log("[VT] md01 the old bridge at " + site.toShortString() + ": " + (plan == null ? "none found" : plan.size() + " block(s) to lay: " + plan));
        helper.assertTrue(plan != null && !plan.isEmpty(), "the old bridge found, with open ramp sides to wall: " + plan);
        // The near ramp's two steps, both sides over the pocket: walled; the far ramp's lower step, its bank level with it: not.
        BlockPos nearTop = new BlockPos(x0 + 18, g + 1, z0), nearLow = new BlockPos(x0 + 17, g, z0), farLow = new BlockPos(x0 + 29, g, z0);
        helper.assertTrue(level.getBlockState(nearTop).getBlock() instanceof net.minecraft.world.level.block.StairBlock
            && level.getBlockState(nearLow).getBlock() instanceof net.minecraft.world.level.block.StairBlock, "the near ramp's steps where looked for");
        // The stores without the bridge's stone: nothing laid.
        java.util.function.Predicate<ItemStack> stone = s -> s.is(Items.COBBLED_DEEPSLATE);
        int had = Market.stock(level, v.id(), stone);
        long laid0 = RampWalls.LAID;
        if (had == 0) {
            for (int i = 0; i < 4; i++) RampWalls.tickForTests(level, v);
            helper.assertTrue(RampWalls.LAID == laid0, "nothing laid with no stone in the stores: " + (RampWalls.LAID - laid0));
        }
        Market.intoStoresForTests(level, v.id(), new ItemStack(Items.COBBLED_DEEPSLATE, 64));
        int before = Market.stock(level, v.id(), stone);
        for (int i = 0; i < 20; i++) RampWalls.tickForTests(level, v);
        long laid = RampWalls.LAID - laid0;
        int after = Market.stock(level, v.id(), stone);
        List<BlockPos> left = RampWalls.planForTests(level, site);
        Kit.log("[VT] md01 laid " + laid + ", the stores' cobbled deepslate " + had + " / " + before + " -> " + after + ", left " + left);
        for (BlockPos q : plan) Kit.log("[VT] md01   " + q.toShortString() + " " + level.getBlockState(q));
        helper.assertTrue(left != null && left.isEmpty(), "every open ramp side walled: " + left);
        helper.assertTrue(laid == plan.size(), "the blocks planned laid: " + laid + " of " + plan.size());
        helper.assertTrue(before - after == laid, "a block of the stores' stone for each block laid: " + (before - after) + " for " + laid);
        for (int s : new int[]{ -1, 1 }) {
            helper.assertTrue(level.getBlockState(nearTop.offset(0, 1, 2 * s)).getBlock() instanceof WallBlock, "a wall beside the near ramp's top step, side " + s);
            helper.assertTrue(level.getBlockState(nearLow.offset(0, 1, 2 * s)).getBlock() instanceof WallBlock, "a wall beside the near ramp's lower step, side " + s);
            helper.assertTrue(level.getBlockState(nearLow.offset(0, 0, 2 * s)).is(Blocks.COBBLED_DEEPSLATE), "its cheek, side " + s);
            helper.assertTrue(level.getBlockState(farLow.offset(0, 1, 2 * s)).isAir(), "the far ramp's lower step left open to its bank, side " + s);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "md02_miner_round_a_puddle")
    public static void md02_miner_round_a_puddle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x0 = 6_844_000, z0 = 40_000;
        Kit.hold(level, x0 + 12, z0, 40);
        Kit.prepare(level, x0 + 12, z0, 40);
        BlockPos heart = Kit.surface(level, x0, z0);
        VillageFolkEntity f = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a village");
        int g = heart.getY();
        // A strip of water a block deep over the ground, three wide, from twelve blocks north to six south of the straight way.
        for (int x = x0 + 10; x <= x0 + 12; x++) for (int z = z0 - 12; z <= z0 + 6; z++)
            level.setBlock(new BlockPos(x, g - 1, z), Blocks.WATER.defaultBlockState(), 2);
        f.setJob(AssistantEntity.StationTask.MINE);
        f.clearQueue();
        BlockPos from = new BlockPos(x0 + 4, g, z0), to = new BlockPos(x0 + 20, g, z0);
        f.teleportTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
        int[] t = { 0 }, wet = { 0 };
        helper.onEachTick(() -> {
            if (t[0] < 0) return;
            t[0]++;
            if (f.isInWater()) wet[0]++;
            if (t[0] % 20 == 1 && f.blockPosition().distSqr(to) > 2) f.walkTo(to, 1.0D);
            boolean there = f.blockPosition().distSqr(to) <= 2;
            if (!there && t[0] < 1000) return;
            t[0] = -1;
            Kit.log("[VT] md02 the miner at " + f.blockPosition().toShortString() + (there ? " (there)" : " (not there)") + ", ticks in the water " + wet[0]);
            helper.assertTrue(there, "the miner walked over: at " + f.blockPosition().toShortString());
            helper.assertTrue(wet[0] == 0, "never in the water on the way (round the strip's end): " + wet[0]);
            helper.succeed();
        });
    }
}
