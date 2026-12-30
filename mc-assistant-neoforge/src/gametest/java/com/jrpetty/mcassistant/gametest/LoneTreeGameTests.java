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
}
