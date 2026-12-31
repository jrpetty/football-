package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Stranded;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [idle417] Folk who stood about all day, and what had them at it.
 * <ul>
 * <li><b>if01</b>: one stopped past the edge of the land that is kept going: the ground round it woken within a few seconds.</li>
 * <li><b>if02</b>: one called to a job the stores have nothing for: let go within a minute, and nobody called to it again for a while;
 *     one whose job has its goods is left at it.</li>
 * <li><b>if03</b>: one called time and again to a job nothing ever comes of: let go too; one whose wall goes up block by block kept at it.</li>
 * <li><b>if04</b>: a golem keeper with no golem to see to lends a hand.</li>
 * </ul>
 * x 6,100,000, z 98000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class IdleFolkGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    private static UUID town(GameTestHelper helper, ServerLevel level, int x, int n) {
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        VillageFolkEntity first = null;
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 6 + (i % 7) * 2, Z - 2 + (i / 7) * 4), 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(StationTask.HAUL);
            if (first == null) first = f;
        }
        UUID id = first.ownerId();
        Villages.ageForTests(id, Villages.Age.STONE);
        return id;
    }

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "if01_woken")
    public static void if01_woken(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6100000;
        UUID id = town(helper, level, x, 3);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        BlockPos out = new BlockPos(x + 320, level.getMinBuildHeight() + 4, Z);
        ChunkPos c = new ChunkPos(out);
        int[] before = { -1 };
        long[] since = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t == 20) {
                level.getChunkSource().addRegionTicket(TicketType.PORTAL, c, 0, out);        // there, but not going
                level.getChunk(c.x, c.z);
            }
            if (t == 40) {
                helper.assertTrue(!level.isPositionEntityTicking(out), "the ground out there stands still");
                before[0] = Stranded.wokenForTests();
                f.teleportTo(out.getX() + 0.5, Kit.surface(level, out.getX(), out.getZ()).getY(), out.getZ() + 0.5);
                since[0] = f.tickCount;
            }
            if (t < 60) return;
            if (f.tickCount - since[0] > 20) {
                Kit.log("[VT] if01 going again by tick " + t + ", " + (Stranded.wokenForTests() - before[0]) + " woken");
                helper.assertTrue(Stranded.wokenForTests() > before[0], "woken by the look for such");
                helper.succeed();
            } else if (t > 400) {
                helper.fail("still stood there after " + (t - 40) + " ticks: " + f.debugLine());
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if02_nothing_for_it")
    public static void if02_nothing_for_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6104000;
        UUID id = town(helper, level, x, 20);
        TownJobs.instantForTests(false);
        BlockPos lamp = Kit.surface(level, x + 12, Z), bench = Kit.surface(level, x - 12, Z + 6);
        long[] there = { -1, -1, -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 20 != 0) return;
            Villages.Village v = Villages.get(id);
            if (there[2] < 0) {
                if (TownJobs.atWork(level, v, "if02 lamp", lamp, "putting up a street lamp")) {
                    TownJobs.askedForTests(level, id, false);
                    if (there[0] < 0) there[0] = t;
                } else if (there[0] >= 0 && TownJobs.lackingForTests(level, id, "if02 lamp")) there[2] = t;
            }
            if (TownJobs.atWork(level, v, "if02 bench", bench, "mending a bench")) {
                TownJobs.askedForTests(level, id, false);                              // no stairs to be had,
                TownJobs.askedForTests(level, id, true);                               // but planks
                if (there[1] < 0) there[1] = t;
            }
            helper.assertTrue(!TownJobs.lackingForTests(level, id, "if02 bench"), "the job with its goods is not left");
            if (there[2] < 0 || there[1] < 0 || t - there[1] < 900 || t - there[2] < 200) return;
            Kit.log("[VT] if02 at the lamp from " + there[0] + ", let go at " + there[2] + "; at the bench from " + there[1] + " to " + t);
            helper.assertTrue(there[2] - there[0] <= 800, "let go inside a minute: " + (there[2] - there[0]));
            helper.assertTrue(TownJobs.handAt(level, id, "if02 lamp") == null, "nobody stood at the lamp");
            TownJobs.instantForTests(true);
            helper.succeed();
        });
    }

    /** [broke428] A town with no money for its small works today: nobody is called out to a bench or a lamp, and the trees that cost it nothing
     *  have their hand all the same. With money again the bench has one too. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if07_no_money_no_errand")
    public static void if07_no_money_no_errand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6148000;
        UUID id = town(helper, level, x, 20);
        TownJobs.instantForTests(false);
        com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, true);
        BlockPos bench = Kit.surface(level, x + 12, Z), tree = Kit.surface(level, x - 12, Z + 6);
        long[] there = { -1, -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 20 != 0) return;
            Villages.Village v = Villages.get(id);
            boolean broke = t < 600;
            if (t == 600) com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, false);
            boolean at = TownJobs.atWork(level, v, "furniture", bench, "putting a bench out on the corner");
            if (broke) helper.assertTrue(!at && TownJobs.handAt(level, id, "furniture") == null, "nobody called to a bench there is no money for");
            else if (at && there[0] < 0) there[0] = t;
            if (TownJobs.atWork(level, v, "greens", tree, "planting a tree on the green") && there[1] < 0) there[1] = t;
            if (t > 2800) helper.fail("at the bench from " + there[0] + ", at the tree from " + there[1]);
            if (there[0] < 0 || there[1] < 0) return;
            Kit.log("[VT] if07 at the tree from " + there[1] + ", at the bench from " + there[0] + " (money from 600)");
            helper.assertTrue(there[1] < 600, "the tree's hand called for all that: " + there[1]);
            com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, null);
            TownJobs.instantForTests(true);
            helper.succeed();
        });
    }

    /** [idle418] A job a round comes to every fifteen seconds and nothing ever comes of: let go; one that lays a block each time: kept on with. */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "if03_nothing_comes_of_it")
    public static void if03_nothing_comes_of_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6108000;
        UUID id = town(helper, level, x, 20);
        TownJobs.instantForTests(false);
        BlockPos tree = Kit.surface(level, x + 14, Z), wall = Kit.surface(level, x - 14, Z + 6);
        long[] there = { -1, -1, -1 };
        int[] laid = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 150 != 0) return;
            Villages.Village v = Villages.get(id);
            if (there[2] < 0) {
                if (TownJobs.atWork(level, v, "if03 tree", tree, "planting a tree")) {
                    if (there[0] < 0) there[0] = t;
                } else if (there[0] >= 0 && TownJobs.lackingForTests(level, id, "if03 tree")) there[2] = t;
            }
            if (TownJobs.atWork(level, v, "if03 wall", wall, "laying a low wall")) {
                level.setBlockAndUpdate(wall.offset(laid[0] % 5, 0, laid[0] / 5), net.minecraft.world.level.block.Blocks.COBBLESTONE_WALL.defaultBlockState());
                laid[0]++;
                if (there[1] < 0) there[1] = t;
            }
            helper.assertTrue(!TownJobs.lackingForTests(level, id, "if03 wall"), "the wall that goes up is not left");
            if (t > 3600) helper.fail("at the tree from " + there[0] + ", let go " + there[2] + "; at the wall from " + there[1] + ", " + laid[0] + " laid");
            if (there[2] < 0 || laid[0] < 10) return;
            Kit.log("[VT] if03 at the tree from " + there[0] + ", let go at " + there[2] + "; " + laid[0] + " blocks of wall laid by " + t);
            helper.assertTrue(there[2] - there[0] <= 1200, "let go inside a minute: " + (there[2] - there[0]));
            TownJobs.instantForTests(true);
            helper.succeed();
        });
    }

    /** [idle419] A golem keeper with not a golem to see to, and off its few blocks of plot: free to lend a hand, and seen doing something for it. */
    @GameTest(template = EMPTY, timeoutTicks = 5200, batch = "if04_golem_keeper")
    public static void if04_golem_keeper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 2000);
        int x = 6112000;
        UUID id = town(helper, level, x, 8);
        VillageFolkEntity k = (VillageFolkEntity) Villages.folkOf(id).get(3);
        k.setJob(StationTask.GOLEMS);
        ((VillageFolkEntity) Villages.folkOf(id).get(5)).setStation(Kit.surface(level, x + 30, Z), StationTask.WOOD);    // the woodcutter's ground
        List<BlockPos> wood = new java.util.ArrayList<>();                      // a stand of trees a little way off
        VillageFolkEntity cutter = (VillageFolkEntity) Villages.folkOf(id).get(5);
        Runnable grown = () -> {                                                // on the cutter's own plot, and never felled out: nobody is sent to a wood of stumps (0.425.0)
            if (cutter.workZone() == null) return;
            if (wood.isEmpty()) for (int i = 0; i < 6; i++) {
                wood.add(Kit.surface(level, cutter.workZone().center().getX() - 8 + (i % 3) * 4, cutter.workZone().center().getZ() - 9 + (i / 3) * 5));
            }
            for (BlockPos foot : wood) {
                if (level.getBlockState(foot).is(net.minecraft.tags.BlockTags.LOGS)) continue;
                for (int y = 0; y < 4; y++) level.setBlockAndUpdate(foot.above(y), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
                for (BlockPos p : BlockPos.betweenClosed(foot.offset(-1, 3, -1), foot.offset(1, 5, 1))) {
                    if (level.getBlockState(p).isAir()) level.setBlockAndUpdate(p.immutable(), net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState());
                }
            }
        };
        long[] free = { -1, -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            level.setDayTime(24000L * 2 + 2000 + t % 3000);
            if (t % 200 == 1) grown.run();
            if (k.stationTask() != StationTask.GOLEMS) k.setJob(StationTask.GOLEMS);
            if (free[0] < 0 && k.workedOut()) free[0] = t;
            if (free[1] < 0 && k.lendingForTests()) free[1] = t;
            if (free[1] < 0 && t < 5000) return;
            Kit.log("[VT] if04 nothing to do from " + free[0] + ", lending a hand from " + free[1] + ": " + k.debugLine());
            helper.assertTrue(free[0] >= 0 && free[1] >= 0, "the golem keeper lends a hand: " + free[0] + ", " + free[1]);
            helper.succeed();
        });
    }

    /** [shore429] A lake under the town's bank, and a ledge the far side of it nobody can climb home from; a pond further off, level with the
     *  grass. The fishing club meets at the pond. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if08_a_shore_to_walk_home_from")
    public static void if08_a_shore_to_walk_home_from(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6156000;
        UUID id = town(helper, level, x, 8);
        Villages.Village v = Villages.get(id);
        Kit.hold(level, v.centre().getX(), v.centre().getZ(), 72);
        int cx = v.centre().getX(), cz = v.centre().getZ();
        helper.runAfterDelay(40, () -> {
            int g = Kit.surface(level, cx + 30, cz).getY();                       // where feet stand on the grass
            net.minecraft.world.level.block.state.BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
            for (int dx = 18; dx <= 27; dx++) for (int dz = -60; dz <= 60; dz++) {
                for (int y = g - 1; y >= g - 2; y--) level.setBlock(new BlockPos(cx + dx, y, cz + dz), air, 2);
                if (dx < 27) level.setBlock(new BlockPos(cx + dx, g - 3, cz + dz), water, 2);       // (the last row a ledge at the water's edge)
            }
            for (int dx = -44; dx <= -38; dx++) for (int dz = -4; dz <= 4; dz++) level.setBlock(new BlockPos(cx + dx, g - 1, cz + dz), water, 2);
            com.jrpetty.mcassistant.entity.Clubs.resetForTests();
            BlockPos at = com.jrpetty.mcassistant.entity.Clubs.place(level, v, com.jrpetty.mcassistant.entity.Clubs.Club.FISHING);
            Kit.log("[VT] if08 the club meets at " + (at == null ? null : at.toShortString()) + ", the heart " + v.centre().toShortString() + ", grass at " + g);
            helper.assertTrue(at != null, "a place to fish");
            helper.assertTrue(at.getX() < cx && at.getY() == g, "at the pond, not the ledge under the bank: " + at.toShortString());
            helper.succeed();
        });
    }
}
