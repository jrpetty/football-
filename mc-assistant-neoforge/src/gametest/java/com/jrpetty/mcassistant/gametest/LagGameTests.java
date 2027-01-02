package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.FolkNavigation;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * [lag79] What a town costs the server: a folk that cannot get where it is going does not search the country for a way every
 * tick, and sets off within a few seconds of the way being opened.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class LagGameTests {

    private static final String EMPTY = "empty";

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "lgt01_no_way_through")
    public static void lgt01_no_way_through(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 562000, z = 60000;
        Kit.hold(level, x, z, 40);
        Kit.prepare(level, x, z, 40);
        BlockPos at = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
        helper.assertTrue(f != null, "a folk");
        // A cell of its own, bedrock three high all round it: no way out to a spot twenty away.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy < 4; dy++) {
            boolean wall = Math.max(Math.abs(dx), Math.abs(dz)) == 2 || dy == 3;
            level.setBlockAndUpdate(at.offset(dx, dy, dz), (wall ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState());
        }
        f.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        f.setNoAi(false);
        BlockPos out = Kit.surface(level, x + 20, z), stop = Kit.surface(level, x, z + 20);
        final long spared0 = FolkNavigation.sparedInAll();
        final int[] t = { 0, 0 };
        helper.onEachTick(() -> {
            t[0]++;
            if (t[0] < 20) return;
            if (t[0] < 140) {
                f.clearQueue();
                f.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);   // it stands where it stood (one in a corner has the far wall to walk to)
                BlockPos to = t[0] % 2 == 0 ? out : stop;        // turn about, as a long walk asks for a stop on the way and then its end
                f.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0);
                f.getNavigation().stop();                        // as one whose walk ends where it stands: it asks again next tick
                return;
            }
            if (t[0] == 140) {
                long spared = FolkNavigation.sparedInAll() - spared0;
                Kit.log("lgt01 a hundred and twenty asks with no way out: " + spared + " searches not made again");
                helper.assertTrue(spared >= 100, "nearly all of them answered without a search: " + spared);
                for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy < 3; dy++) level.setBlockAndUpdate(at.offset(2, dy, dz), Blocks.AIR.defaultBlockState());
                return;
            }
            f.clearQueue();
            boolean off = f.getNavigation().moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5, 1.0);
            net.minecraft.world.level.pathfinder.Path p = f.getNavigation().getPath();
            if (off && p != null && p.canReach()) {
                Kit.log("lgt01 the way opened: on its way " + (t[0] - 140) + " ticks later");
                helper.assertTrue(t[0] - 140 <= 62, "within three seconds of the way being opened: " + (t[0] - 140));
                helper.succeed();
            }
        });
    }
}
