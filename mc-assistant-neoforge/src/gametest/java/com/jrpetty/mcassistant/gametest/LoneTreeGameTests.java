package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.LoneTrees;
import com.jrpetty.mcassistant.entity.PlayerBlocks;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkHours;
import com.jrpetty.mcassistant.entity.WorkZone;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.jrpetty.mcassistant.entity.Market;
import java.util.ArrayList;
import java.util.List;

/**
 * [lone111] A woodcutter with no wood: the trees that stand by themselves.
 * <ul>
 * <li><b>lt01</b>: ten trees a long way apart, a cutter with a bare plot, a town short of timber: it goes from one to the next, and home with
 *     a load and not with each; a tree the player planted is left.</li>
 * <li><b>lt02</b>: a savanna's acacias, which lean and fork: each it takes on comes down to the last log, no crown left hanging in the air.</li>
 * </ul>
 * x 6,060,000, z 98000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class LoneTreeGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    @GameTest(template = EMPTY, timeoutTicks = 12000, batch = "lt01_tree_to_tree")
    public static void lt01_tree_to_tree(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6060000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 60);
        Kit.hold(level, x, Z, 152);
        Kit.prepare(level, x, Z, 152);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        List<BlockPos> trees = new ArrayList<>();
        for (int row = 0; row < 2; row++) for (int k = -2; k <= 2; k++) {
            int tx = x + 88 + 26 * row, tz = Z + 26 * k;
            Kit.wildTree(level, tx, tz);
            trees.add(Kit.surface(level, tx, tz));
        }
        for (int i = 0; i < trees.size(); i++) trees.set(i, foot(level, trees.get(i)));
        Kit.wildTree(level, x + 88, Z + 84);
        BlockPos theirs = foot(level, new BlockPos(x + 88, t.heart().getY(), Z + 84));
        PlayerBlocks.markForTests(level, theirs, true);                           // where they set the sapling down
        VillageFolkEntity f = t.folk().get(1);
        final int[] st = { 0, 0, 0 };                                             // begun, times home, most logs in hand
        final boolean[] home = { true };
        helper.onEachTick(() -> {
            Villages.timberShortForTests(t.id(), true);
            long now = helper.getTick();
            if (now == 700) {                                                     // (the ground walked over, once it is all in)
                for (VillageFolkEntity o : t.folk()) if (o != f) o.setJob(o == t.folk().get(0) ? StationTask.STORE : StationTask.GUARD);   // (a farmer with nothing to do goes for the trees too)
                f.setJob(StationTask.WOOD);
                f.assignPlot(WorkZone.around(new BlockPos(x + 101, t.heart().getY(), Z + 13), 6, WorkZone.DEFAULT_DEPTH), "wood");
                f.insertItem(new ItemStack(Items.IRON_AXE));
                f.insertItem(new ItemStack(Items.BREAD, 12));
                f.teleportTo(x + 101.5, t.heart().getY(), Z + 13.5);
                st[0] = 1;
            }
            if (st[0] == 0) return;
            int logs = f.countCarried(s -> s.is(ItemTags.LOGS));
            st[2] = Math.max(st[2], logs);
            boolean near = f.blockPosition().closerThan(t.heart(), 40);
            if (near && !home[0]) st[1]++;
            home[0] = near;
            if (now % 1000 == 0) Kit.log("[VT] lt01 @" + now + " down " + LoneTrees.felledForTests() + ", " + logs + " logs in hand, home " + st[1] + " times, at " + f.blockPosition().offset(-x, 0, -Z).toShortString()
                + "; " + f.debugLine());
        });
        helper.succeedWhen(() -> {
            int down = 0;
            for (BlockPos p : trees) if (!level.getBlockState(p).is(Blocks.OAK_LOG)) down++;
            helper.assertTrue(down >= 7, "round the odd trees: " + down + " of " + trees.size() + " down, home " + st[1] + " times, the most in hand " + st[2]);
            helper.assertTrue(st[2] >= 20, "with a load, not a tree: the most in hand " + st[2]);
            helper.assertTrue(st[1] <= 3, "and not home with each: " + st[1] + " times");
            helper.assertTrue(level.getBlockState(theirs).is(Blocks.OAK_LOG), "the player's tree left");
            Kit.log("[VT] lt01 " + down + " down by tick " + helper.getTick() + ", the most in hand " + st[2] + ", home " + st[1] + " times");
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 8000, batch = "lt02_acacias")
    public static void lt02_acacias(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6064000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 60);
        Kit.hold(level, x, Z, 152);
        Kit.prepare(level, x, Z, 152);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        List<BlockPos> feet = new ArrayList<>();
        var acacia = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE)
            .getOrThrow(net.minecraft.data.worldgen.features.TreeFeatures.ACACIA);
        for (int k = 0; k < 6; k++) {
            BlockPos at = Kit.surface(level, x + 86 + 22 * (k / 3), Z - 24 + 24 * (k % 3));
            for (int i = 0; i < 4 && at.getY() > level.getMinBuildHeight() && level.getBlockState(at.below()).isAir(); i++) at = at.below();
            for (int i = 0; i < 6; i++) if (acacia.place(level, level.getChunkSource().getGenerator(), net.minecraft.util.RandomSource.create(77L + k * 13L + i), at)) break;
            feet.add(at.immutable());
        }
        int stood = logs(level, feet);
        VillageFolkEntity f = t.folk().get(1);
        final boolean[] on = { false };
        helper.onEachTick(() -> {
            Villages.timberShortForTests(t.id(), true);
            long now = helper.getTick();
            if (now == 700) {
                for (VillageFolkEntity o : t.folk()) if (o != f) o.setJob(o == t.folk().get(0) ? StationTask.STORE : StationTask.GUARD);
                f.setJob(StationTask.WOOD);
                f.assignPlot(WorkZone.around(new BlockPos(x + 97, t.heart().getY(), Z + 12), 5, WorkZone.DEFAULT_DEPTH), "wood");
                f.insertItem(new ItemStack(Items.IRON_AXE));
                f.insertItem(new ItemStack(Items.BREAD, 12));
                f.insertItem(new ItemStack(Items.DIRT, 24));
                f.teleportTo(x + 97.5, t.heart().getY(), Z + 12.5);
                on[0] = true;
            }
            if (on[0] && now % 1000 == 0) Kit.log("[VT] lt02 @" + now + " " + logs(level, feet) + " of " + stood + " logs still up, " + left(level, feet) + "; " + f.debugLine());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stood >= 30, "six acacias grown: " + stood + " logs");
            int down = 0, hanging = 0;
            for (BlockPos p : feet) {
                if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS)) continue;
                down++;
                hanging += logs(level, List.of(p));
            }
            helper.assertTrue(down >= 5, "the acacias down: " + down + " of 6, " + logs(level, feet) + " of " + stood + " logs still up");
            helper.assertTrue(hanging == 0, "nothing left hanging where one stood: " + hanging + " logs, " + left(level, feet));
            Kit.log("[VT] lt02 all down by tick " + helper.getTick());
        });
    }

    /** The logs still standing within seven blocks of these feet. */
    private static int logs(ServerLevel level, List<BlockPos> feet) {
        int n = 0;
        for (BlockPos p : feet) for (BlockPos q : BlockPos.betweenClosed(p.offset(-7, 0, -7), p.offset(7, 14, 7))) if (level.getBlockState(q).is(net.minecraft.tags.BlockTags.LOGS)) n++;
        return n;
    }

    private static String left(ServerLevel level, List<BlockPos> feet) {
        StringBuilder sb = new StringBuilder();
        for (BlockPos p : feet) {
            sb.append(level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS) ? "[up " : "[felled ");
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-7, 0, -7), p.offset(7, 14, 7))) if (level.getBlockState(q).is(net.minecraft.tags.BlockTags.LOGS)) sb.append(q.subtract(p).toShortString()).append(" / ");
            sb.append("] ");
        }
        return sb.toString();
    }

    private static BlockPos foot(ServerLevel level, BlockPos about) {
        BlockPos p = new BlockPos(about.getX(), about.getY() + 12, about.getZ());
        for (int i = 0; i < 40 && !level.getBlockState(p).is(Blocks.OAK_LOG); i++) p = p.below();
        while (level.getBlockState(p.below()).is(Blocks.OAK_LOG)) p = p.below();
        return p;
    }

    /** [walls429] A house under a tree's leaves: its bark blocks, its stripped posts and the post its planks are nailed to are nobody's timber.
     *  The tree itself, a step off, is. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "lt03_no_house_for_a_tree")
    public static void lt03_no_house_for_a_tree(GameTestHelper helper) {
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        net.minecraft.core.BlockPos at = Kit.surface(level, 6152000, 98000), tree = at.offset(6, 0, 0);
        net.minecraft.world.level.block.state.BlockState log = net.minecraft.world.level.block.Blocks.ACACIA_LOG.defaultBlockState(),
            bark = net.minecraft.world.level.block.Blocks.ACACIA_WOOD.defaultBlockState(), bare = net.minecraft.world.level.block.Blocks.STRIPPED_ACACIA_LOG.defaultBlockState(),
            planks = net.minecraft.world.level.block.Blocks.ACACIA_PLANKS.defaultBlockState(), leaves = net.minecraft.world.level.block.Blocks.ACACIA_LEAVES.defaultBlockState();
        for (int y = 0; y < 4; y++) {
            level.setBlock(tree.above(y), log, 2 | 16);
            level.setBlock(at.above(y), log, 2 | 16);                          // the house's corner post, a plank wall on one side of it
            level.setBlock(at.offset(0, y, 1), planks, 2 | 16);
            level.setBlock(at.offset(0, y, 4), bare, 2 | 16);
        }
        for (int z = 0; z <= 4; z++) level.setBlock(at.offset(0, 4, z), bark, 2 | 16);
        for (net.minecraft.core.BlockPos p : net.minecraft.core.BlockPos.betweenClosed(tree.offset(-6, 4, -3), tree.offset(3, 6, 5))) {
            if (level.getBlockState(p).isAir()) level.setBlock(p.immutable(), leaves, 2 | 16);
        }
        for (int y = 0; y < 4; y++) {
            helper.assertTrue(com.jrpetty.mcassistant.entity.goal.GatherGoal.tree(level, tree.above(y)), "the tree is a tree, " + y + " up");
            helper.assertFalse(com.jrpetty.mcassistant.entity.goal.GatherGoal.tree(level, at.above(y)), "the house's post is not, " + y + " up");
            helper.assertFalse(com.jrpetty.mcassistant.entity.goal.GatherGoal.tree(level, at.offset(0, y, 4)), "nor its stripped post, " + y + " up");
        }
        for (int z = 0; z <= 4; z++) helper.assertFalse(com.jrpetty.mcassistant.entity.goal.GatherGoal.tree(level, at.offset(0, 4, z)), "nor the bark along its roof, " + z);
        helper.succeed();
    }

    /** [dusk429] The bell goes with a woodcutter at the trees, an order for logs in hand and ninety of them in its pack: they go into the stores
     *  that evening, not home to bed with it. */
    @GameTest(template = EMPTY, timeoutTicks = 7000, batch = "lt04_logs_in_by_night")
    public static void lt04_logs_in_by_night(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6160000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 60);
        Kit.hold(level, x, Z, 152);
        Kit.prepare(level, x, Z, 152);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 11000);
        BlockPos wood = new BlockPos(x + 110, t.heart().getY(), Z);
        VillageFolkEntity f = t.folk().get(1);
        helper.onEachTick(() -> {
            Market.hungryForTests(t.id(), false);
            long now = helper.getTick();
            if (now == 700) {
                for (VillageFolkEntity o : t.folk()) if (o != f) o.setJob(o == t.folk().get(0) ? StationTask.STORE : StationTask.GUARD);
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) Kit.wildTree(level, wood.getX() + 7 * dx, wood.getZ() + 7 * dz);
                f.setJob(StationTask.WOOD);
                f.assignPlot(WorkZone.around(wood, 14, WorkZone.DEFAULT_DEPTH), "wood");
                f.insertItem(new ItemStack(Items.IRON_AXE));
                f.insertItem(new ItemStack(Items.BREAD, 12));
                f.insertItem(new ItemStack(Items.OAK_LOG, 64));
                f.insertItem(new ItemStack(Items.OAK_LOG, 26));
                f.clearQueue();
                f.teleportTo(wood.getX() + 3.5, wood.getY(), wood.getZ() + 3.5);
                f.requestGather(com.jrpetty.mcassistant.entity.goal.GatherGoal.Kind.LOGS, 64);
            }
            if (now > 700 && now % 500 == 0) Kit.log("[VT] lt04 @" + now + " (" + level.getDayTime() % 24000L + ") " + f.countCarried(s -> s.is(ItemTags.LOGS)) + " logs in hand; " + f.debugLine());
        });
        helper.succeedWhen(() -> {
            int left = f.countCarried(s -> s.is(ItemTags.LOGS));
            helper.assertTrue(helper.getTick() > 1000 && left < 16, "its day's timber put away the same evening: " + left + " logs in hand at " + level.getDayTime() % 24000L);
        });
    }
}
