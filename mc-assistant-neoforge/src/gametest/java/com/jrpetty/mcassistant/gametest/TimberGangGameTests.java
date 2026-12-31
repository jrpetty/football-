package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Leader;
import com.jrpetty.mcassistant.entity.LoneTrees;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.TimberGang;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkHours;
import com.jrpetty.mcassistant.entity.WorkZone;
import com.jrpetty.mcassistant.entity.ZoneChests;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * [gang112] The timber for the homes.
 * <ul>
 * <li><b>tg01</b>: a town with folk in tents, no logs and days of food sends hands out of its fields to the trees; the rest stay at them,
 *     logs come into the stores, and all are back at their own work when the timber is no longer wanted.</li>
 * <li><b>tg02</b>: a woodcutter away from a plot with no tree left on it goes to the nearest tree, not back to the stumps.</li>
 * <li><b>tg03</b>: a morning's first few logs are not carried home on their own.</li>
 * </ul>
 * x 6,070,000, z 98000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class TimberGangGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    @GameTest(template = EMPTY, timeoutTicks = 9000, batch = "tg01_called_out")
    public static void tg01_called_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6070000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 18, 60);
        Kit.hold(level, x, Z, 152);
        Kit.prepare(level, x, Z, 152);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        for (int row = 0; row < 3; row++) for (int k = -3; k <= 3; k++) Kit.wildTree(level, x + 82 + 18 * row, Z + 20 * k);
        BlockPos chest = t.heart().offset(6, 0, 6);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        for (int i = 0; i < 9; i++) ((Container) level.getBlockEntity(chest)).setItem(i, new ItemStack(Items.BREAD, 64));
        final int[] st = { 0, 0, 0 };                                             // the most out, farmers left at the fields then, logs at the start
        final boolean[] over = { false };
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (now < 700) return;
            if (now == 700) {
                Villages.forgetStores(t.id());
                for (VillageFolkEntity f : t.folk()) {
                    f.setJob(StationTask.FARM);
                    f.insertItem(new ItemStack(Items.BREAD, 12));
                    f.insertItem(new ItemStack(Items.STONE_AXE));
                }
                st[2] = logs(level, t);
            }
            Villages.tentedForTests(t.id(), over[0] ? 0 : 9);
            Villages.timberShortForTests(t.id(), !over[0]);
            Market.hungryForTests(t.id(), false);
            Leader.booksForTests(t.id(), new Leader.Books(576, 60, 40, 60, 40, 10, Leader.Plan.PLENTY, level.getDayTime() / 24000L));
            int out = TimberGang.out(t.id());
            if (out > st[0]) {
                st[0] = out;
                int left = 0;
                for (VillageFolkEntity f : t.folk()) if (f.stationTask() == StationTask.FARM && !TimberGang.is(f)) left++;
                st[1] = left;
            }
            if (!over[0] && LoneTrees.felledForTests() >= 4 && logs(level, t) - st[2] >= 16) over[0] = true;
            if (now % 1000 == 0) {
                StringBuilder sb = new StringBuilder();
                for (VillageFolkEntity f : t.folk()) if (TimberGang.is(f)) sb.append("\n      ").append(f.debugLine());
                Kit.log("[VT] tg01 @" + now + " out " + out + ", down " + LoneTrees.felledForTests() + ", logs in " + (logs(level, t) - st[2]) + "; " + TimberGang.whyForTests(level, t.id()) + sb);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(st[0] >= 2, "hands called out for timber: " + st[0]);
            helper.assertTrue(st[1] * 2 >= 18, "half and more still at the fields: " + st[1]);
            helper.assertTrue(over[0], "trees down and logs in the stores: " + LoneTrees.felledForTests() + " trees, " + (logs(level, t) - st[2]) + " logs");
            helper.assertTrue(TimberGang.out(t.id()) == 0, "back at their own work once it isn't wanted: " + TimberGang.out(t.id()) + " still out");
            Kit.log("[VT] tg01 " + st[0] + " went, " + st[1] + " at the fields, " + LoneTrees.felledForTests() + " trees by tick " + helper.getTick());
        });
    }

    private static int logs(ServerLevel level, PropertyKit.T t) {
        Villages.forgetStores(t.id());
        return Market.stock(level, t.id(), s -> s.is(ItemTags.LOGS));
    }

    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "tg02_not_to_the_stumps")
    public static void tg02_not_to_the_stumps(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6074000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 60);
        Kit.hold(level, x, Z, 168);
        Kit.prepare(level, x, Z, 168);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        for (int k = -2; k <= 2; k++) Kit.wildTree(level, x + 84, Z + 18 * k);     // the trees one way, its bare plot the other
        BlockPos stumps = new BlockPos(x - 130, t.heart().getY(), Z);
        VillageFolkEntity f = t.folk().get(1);
        final int[] st = { 0, Integer.MAX_VALUE, 0 };
        helper.onEachTick(() -> {
            Villages.timberShortForTests(t.id(), true);
            long now = helper.getTick();
            if (now == 700) {
                for (VillageFolkEntity o : t.folk()) if (o != f) o.setJob(o == t.folk().get(0) ? StationTask.STORE : StationTask.GUARD);
                f.setJob(StationTask.WOOD);
                f.assignPlot(WorkZone.around(stumps, 6, WorkZone.DEFAULT_DEPTH), "wood");
                f.insertItem(new ItemStack(Items.IRON_AXE));
                f.insertItem(new ItemStack(Items.BREAD, 12));
                f.teleportTo(x + 8.5, t.heart().getY(), Z + 8.5);
                st[0] = 1;
            }
            if (st[0] == 0) return;
            st[1] = Math.min(st[1], (int) Math.sqrt(f.blockPosition().distSqr(stumps)));
            st[2] = Math.max(st[2], f.countCarried(s -> s.is(ItemTags.LOGS)));
            if (now % 500 == 0) Kit.log("[VT] tg02 @" + now + " nearest the stumps " + st[1] + ", logs " + st[2] + "; " + f.debugLine());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(st[2] >= 4, "a tree down: " + st[2] + " logs in hand at the most");
            helper.assertTrue(st[1] > 90, "and it never went back to its stumps for it: " + st[1] + " off at the nearest");
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 9000, batch = "tg03_not_home_with_six")
    public static void tg03_not_home_with_six(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6078000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 60);
        Kit.hold(level, x, Z, 152);
        Kit.prepare(level, x, Z, 152);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        BlockPos wood = new BlockPos(x + 110, t.heart().getY(), Z);
        VillageFolkEntity f = t.folk().get(1);
        final int[] st = { 0, 0, 0 };                                             // begun; the least it set off home with (or -1); the most logs in hand
        final boolean[] was = { false };
        helper.onEachTick(() -> {
            Market.hungryForTests(t.id(), false);
            Villages.timberShortForTests(t.id(), true);
            long now = helper.getTick();
            if (now == 700) {
                for (VillageFolkEntity o : t.folk()) if (o != f) o.setJob(o == t.folk().get(0) ? StationTask.STORE : StationTask.GUARD);
                // The wood grown now: the others, with nothing of their own and the town short of timber, had half of it down before this one set foot in it.
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) Kit.wildTree(level, wood.getX() + 7 * dx, wood.getZ() + 7 * dz);
                f.setJob(StationTask.WOOD);
                f.assignPlot(WorkZone.around(wood, 12, WorkZone.DEFAULT_DEPTH), "wood");
                f.insertItem(new ItemStack(Items.IRON_AXE));
                f.insertItem(new ItemStack(Items.BREAD, 12));
                f.teleportTo(wood.getX() + 3.5, wood.getY(), wood.getZ() + 3.5);
                f.stashedForTests(-20000);                                        // nothing banked since yesterday noon: the night has gone by
                st[0] = 1;
                st[1] = -1;
            }
            if (st[0] == 0) return;
            st[2] = Math.max(st[2], f.countCarried(s -> s.is(ItemTags.LOGS)));
            boolean going = f.peekJob() != null && f.peekJob().type() == com.jrpetty.mcassistant.entity.Job.Type.DEPOSIT;
            if (going && !was[0] && f.blockPosition().distSqr(t.heart()) > 60 * 60) {
                st[1] = st[1] < 0 ? f.stashable() : Math.min(st[1], f.stashable());
                Kit.log("[VT] tg03 @" + now + " sets off home with " + f.stashable() + "; " + f.debugLine());
            }
            was[0] = going;
            if (now % 500 == 0) Kit.log("[VT] tg03 @" + now + " most " + st[2] + ", home with " + st[1] + "; " + f.debugLine());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(st[1] < 0 || st[1] >= 13, "a load before it goes home: set off with " + st[1]);
            helper.assertTrue(helper.getTick() > 8000 && st[2] >= 16, "a day at the trees: the most in hand " + st[2] + " logs, by " + helper.getTick());
        });
    }
}
