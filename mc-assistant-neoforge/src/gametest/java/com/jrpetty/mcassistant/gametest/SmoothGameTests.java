package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.FolkNavigation;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * [smooth113] Ways found by reading each block once a search, and planned again only for what is beside them.
 * <ul>
 * <li><b>sm01</b>: what a search read is not held over to the next: the way out of a pen by its gap, none with the gap walled up, one by a
 *     ladder set against the wall, none with the ladder gone, and one by a gate.</li>
 * <li><b>sm02</b>: a block changed beside the way ahead has it planned again; one well off to the side, or behind, has not.</li>
 * <li><b>sm03</b>: a slow turn of a folk that belongs to no town is written in the log, and never stops the server.</li>
 * <li><b>sm04</b>: a place with no way to it is not looked for afresh at every few steps to and fro at its foot.</li>
 * <li><b>sm05</b>: a walk stopped and asked for again each tick is looked for twice a second, not twenty times.</li>
 * <li><b>sm06</b>: what felled crowns let fall lies in piles where nobody sees it, not one lost.</li>
 * <li><b>sm07</b>: a load is taken to a chest further off than a way is looked for, round a wall.</li>
 * </ul>
 * x 6,090,000, z 98000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SmoothGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    private static boolean way(VillageFolkEntity f, BlockPos to) {
        Path p = f.getNavigation().createPath(to, 0);
        Kit.log("sm01 from " + f.blockPosition().toShortString() + " to " + to.toShortString() + ": " + (p == null ? "none" : p.getNodeCount() + " steps, there " + p.canReach()));
        return p != null && p.canReach();
    }

    private static void wall(ServerLevel level, BlockPos foot, int high, boolean up) {
        for (int y = 0; y < high; y++) level.setBlockAndUpdate(foot.above(y), up ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
    }

    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "sm01_read_afresh")
    public static void sm01_read_afresh(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6090000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 2, 40);
        Kit.hold(level, x, Z, 72);
        VillageFolkEntity f = t.folk().get(1);
        BlockPos in = t.heart().offset(24, 0, 24), out = in.offset(9, 0, 0), gap = in.offset(4, 0, 0);
        for (int d = -4; d <= 4; d++) for (int s = -1; s <= 1; s += 2) {
            wall(level, in.offset(d, 0, 4 * s), 4, true);
            wall(level, in.offset(4 * s, 0, d), 4, true);
        }
        wall(level, gap, 4, false);
        final boolean[] was = new boolean[6];
        helper.onEachTick(() -> {
            long now = helper.getTick();
            f.setJob(StationTask.NONE);
            f.clearQueue();
            f.getNavigation().stop();
            f.setPos(in.getX() + 0.5, in.getY(), in.getZ() + 0.5);
            f.setDeltaMovement(0, -0.08, 0);
            if (now == 40) was[0] = way(f, out);
            if (now == 41) { wall(level, gap, 4, true); was[1] = way(f, out); }
            // (Asked for in vain, it is not looked for again for a few seconds from the same spot: a good while between.)
            if (now == 200) {
                for (int y = 0; y < 4; y++) level.setBlockAndUpdate(gap.offset(-1, y, 0), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
                was[2] = way(f, gap.above(4));
            }
            if (now == 201) { wall(level, gap.offset(-1, 0, 0), 4, false); was[3] = way(f, gap.above(4)); }
            if (now == 360) {
                wall(level, gap, 2, false);
                level.setBlockAndUpdate(gap, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, Direction.EAST));
                was[4] = way(f, out);
            }
            if (now != 380) return;
            helper.assertTrue(was[0], "out by the gap");
            helper.assertTrue(!was[1], "no way out with the gap walled up a tick later");
            helper.assertTrue(was[2], "up the ladder to the top of the wall");
            helper.assertTrue(!was[3], "none with the ladder gone a tick later");
            helper.assertTrue(was[4], "out by the gate");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sm02_beside_the_way")
    public static void sm02_beside_the_way(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6094000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 2, 60);
        Kit.hold(level, x, Z, 88);
        VillageFolkEntity f = t.folk().get(1);
        BlockPos from = t.heart().offset(-30, 0, 30), to = from.offset(60, 0, 0);
        helper.runAtTickTime(20, () -> f.setPos(from.getX() + 0.5, from.getY(), from.getZ() + 0.5));
        helper.runAtTickTime(30, () -> {
            f.setPos(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
            f.setOnGround(true);
            FolkNavigation nav = (FolkNavigation) f.getNavigation();
            Path p = nav.createPath(to, 0);
            helper.assertTrue(p != null && p.canReach() && p.getNodeCount() > 40, "a long way over the flat: " + (p == null ? "none" : p.getNodeCount() + " steps"));
            nav.moveTo(p, 1.0);
            BlockPos mid = p.getNodePos(p.getNodeCount() / 2);
            helper.assertTrue(nav.shouldRecomputePath(mid), "a block on the way ahead");
            helper.assertTrue(nav.shouldRecomputePath(mid.offset(0, 1, 2)), "a block beside the way ahead");
            helper.assertTrue(!nav.shouldRecomputePath(mid.offset(0, 0, 12)), "not one twelve blocks to the side of it");
            helper.assertTrue(!nav.shouldRecomputePath(mid.offset(0, 9, 0)), "nor a leaf high over it");
            p.setNextNodeIndex(p.getNodeCount() / 2 + 8);
            helper.assertTrue(!nav.shouldRecomputePath(mid), "nor one it has gone by");
            helper.succeed();
        });
    }

    /** A slow turn of a folk that belongs to no town (a visitor) is written down like any other, and one that cannot say who it is stops nothing. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "sm03_of_no_town")
    public static void sm03_of_no_town(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        VillageFolkEntity f = com.jrpetty.mcassistant.McAssistantMod.VILLAGE_FOLK.get().create(level);
        helper.assertTrue(f != null && f.ownerId() == null, "a folk of no town");
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        String who = f.whoForTheLog();
        Kit.log("sm03 " + who);
        helper.assertTrue(who.contains("of no town"), "it says so: " + who);
        com.jrpetty.mcassistant.SlowTicks.folk(System.nanoTime() - 40_000_000_000L, f::whoForTheLog);
        com.jrpetty.mcassistant.SlowTicks.folk(System.nanoTime() - 50_000_000_000L, () -> { throw new IllegalStateException("cannot say"); });
        helper.succeed();
    }

    /** A place with no way to it, asked for again from a few steps to the side: not looked for at once; from well off, or right after the way is opened and
     *  the wait is up, it is. */
    @GameTest(template = EMPTY, timeoutTicks = 500, batch = "sm04_pacing")
    public static void sm04_pacing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6098000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 2, 40);
        Kit.hold(level, x, Z, 72);
        VillageFolkEntity f = t.folk().get(1);
        BlockPos at = t.heart().offset(24, 0, 24), beside = at.offset(4, 0, 0), up = at.offset(2, 5, 9), off = at.offset(-14, 0, 0);
        wall(level, up.below(5), 5, true);                                        // the top of a pillar: no way up it
        final boolean[] was = new boolean[3];
        helper.onEachTick(() -> {
            long now = helper.getTick();
            f.setJob(StationTask.NONE);
            f.clearQueue();
            f.getNavigation().stop();
            BlockPos stand = now < 41 ? at : now < 43 ? beside : off;
            f.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
            f.setDeltaMovement(0, -0.08, 0);
            f.setOnGround(true);
            FolkNavigation nav = (FolkNavigation) f.getNavigation();
            if (now == 39) {
                // (Walked up to it first, as near as it goes: what is asked from there on gets it no nearer.)
                Path p = nav.createPath(up, 0);
                Kit.log("sm04 from " + at.toShortString() + ": " + (p == null ? "none" : p.getEndNode() + " there " + p.canReach()));
                was[0] = p != null && !p.canReach();
            }
            if (now != 60) return;
            BlockPos foot = up.below(5).north();
            f.setPos(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
            nav.createPath(up, 0);                                                 // at its foot: no nearer to be had
            long spared = FolkNavigation.sparedInAll();
            f.setPos(foot.getX() + 3.5, foot.getY(), foot.getZ() + 0.5);
            Path again = nav.createPath(up, 0);
            helper.assertTrue(was[0], "a way as near as it goes, not all the way");
            helper.assertTrue(again == null && FolkNavigation.sparedInAll() == spared + 1, "from three steps to the side, not looked for again at once");
            f.setPos(off.getX() + 0.5, off.getY(), off.getZ() + 0.5);
            Path far = nav.createPath(up, 0);
            helper.assertTrue(far != null && FolkNavigation.sparedInAll() == spared + 1, "from well off, it is");
            helper.succeed();
        });
    }

    /** A walk that is stopped each tick and asked for again each tick is looked for a few times, then twice a second; the way itself, asked about, always. */
    @GameTest(template = EMPTY, timeoutTicks = 500, batch = "sm05_same_walk")
    public static void sm05_same_walk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6102000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 2, 40);
        Kit.hold(level, x, Z, 72);
        VillageFolkEntity f = t.folk().get(1);
        BlockPos at = t.heart().offset(20, 0, 24), to = at.offset(10, 0, 0);
        final int[] got = new int[2];
        helper.onEachTick(() -> {
            long now = helper.getTick();
            f.setJob(StationTask.NONE);
            f.clearQueue();
            if (now < 40) f.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            FolkNavigation nav = (FolkNavigation) f.getNavigation();
            if (now >= 40 && now < 240) {
                nav.stop();
                f.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                f.setOnGround(true);
                if (nav.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0)) got[0]++;
                if (now == 239) {
                    for (int i = 0; i < 20; i++) if (nav.createPath(to, 0) != null) got[1]++;
                    nav.stop();
                }
            }
            if (now != 262) return;
            Kit.log("sm05 sent 200 times: " + got[0] + " looked for; asked about 20 times: " + got[1]);
            // [again444] (and stood on the same spot all the while, as here, less and less often)
            helper.assertTrue(got[0] >= 8 && got[0] <= 34, "looked for a few times at once, and then twice a second or less: " + got[0]);
            helper.assertTrue(got[1] == 20, "asked about, it is always answered: " + got[1]);
            helper.succeed();
        });
    }

    /** Litter out of a player's sight goes into piles, none lost; what somebody threw, what floats and what lies far off stays as it is. */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "sm06_litter")
    public static void sm06_litter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6106000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 2, 40);
        Kit.noLeftoverPlayers(level);
        Kit.hold(level, x, Z, 72);
        BlockPos c = t.heart().offset(26, 0, 26);
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(c).inflate(24, 6, 24);
        helper.runAtTickTime(20, () -> {
            for (int i = 0; i < 12; i++) drop(level, c.offset((i % 4) - 1, 0, (i / 4) - 1), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_SAPLING), null);
            for (int i = 0; i < 4; i++) drop(level, c.offset(i - 1, 0, 1), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE), null);
            drop(level, c.offset(12, 0, 0), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_SAPLING), null);
            drop(level, c.offset(0, 0, 2), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_SAPLING), t.folk().get(1));
            drop(level, c.offset(1, 0, 2), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT), null);
            drop(level, c.offset(3, 0, 2), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT), null);
        });
        helper.onEachTick(() -> {
            for (VillageFolkEntity f : t.folk()) {                                // (kept well off: they would tidy it up)
                f.setJob(StationTask.NONE);
                f.clearQueue();
                f.setPos(t.heart().getX() - 20.5, t.heart().getY(), t.heart().getZ() - 20.5);
            }
        });
        helper.runAtTickTime(420, () -> {
            int saplings = 0, apples = 0, iron = 0, things = 0;
            for (net.minecraft.world.entity.item.ItemEntity i : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) {
                things++;
                if (i.getItem().is(net.minecraft.world.item.Items.OAK_SAPLING)) saplings += i.getItem().getCount();
                if (i.getItem().is(net.minecraft.world.item.Items.APPLE)) apples += i.getItem().getCount();
                if (i.getItem().is(net.minecraft.world.item.Items.IRON_INGOT)) iron++;
            }
            Kit.log("sm06 " + things + " things: " + saplings + " saplings, " + apples + " apples, " + iron + " irons apart");
            helper.assertTrue(saplings == 14 && apples == 4, "none lost, none made: " + saplings + " saplings, " + apples + " apples");
            helper.assertTrue(iron == 2, "the irons where they fell: " + iron);
            helper.assertTrue(things == 6, "a pile of saplings, a pile of apples, the far one, the thrown one, the two irons: " + things);
            helper.succeed();
        });
    }

    private static void drop(ServerLevel level, BlockPos at, net.minecraft.world.item.ItemStack s, net.minecraft.world.entity.Entity by) {
        net.minecraft.world.entity.item.ItemEntity i = new net.minecraft.world.entity.item.ItemEntity(level, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, s, 0, 0, 0);
        if (by != null) i.setThrower(by);
        level.addFreshEntity(i);
    }

    /** A load for a chest a hundred and fifty blocks off, with a wall across the straight way: it gets there on its own feet, and the load goes in. */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "sm07_far_chest")
    public static void sm07_far_chest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6110000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 2, 110);
        Kit.hold(level, x, Z, 152);
        VillageFolkEntity f = t.folk().get(1);
        BlockPos chest = t.heart().offset(-60, 0, 40), from = t.heart().offset(88, 0, 40);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, chest);
        for (int d = -30; d <= 30; d++) wall(level, t.heart().offset(20, 0, 40 + d), 4, true);
        final long[] since = { -1 };
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (now < 60) {
                f.setJob(StationTask.NONE);
                f.clearQueue();
                f.setPos(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
                return;
            }
            if (now == 60) {
                f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
                f.enqueue(com.jrpetty.mcassistant.entity.Job.depositAt(chest));
                since[0] = now;
            }
            if (now % 200 == 0) Kit.log("sm07 @" + now + " at " + f.blockPosition().toShortString() + ", " + Math.round(Math.sqrt(f.blockPosition().distSqr(chest))) + " to go; job " + f.peekJob());
            net.minecraft.world.Container c = (net.minecraft.world.Container) level.getBlockEntity(chest);
            int in = 0;
            for (int i = 0; c != null && i < c.getContainerSize(); i++) if (c.getItem(i).is(net.minecraft.world.item.Items.COBBLESTONE)) in += c.getItem(i).getCount();
            if (in == 0) return;
            Kit.log("sm07 " + in + " cobblestone in after " + (now - since[0]) + " ticks");
            helper.succeed();
        });
    }
}
