package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.HomeBuilders;
import com.jrpetty.mcassistant.entity.HomeSites;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.TownBudget;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [wood416] Wood for the homes: what kept a town of a hundred and twenty at five logs.
 * <ul>
 * <li><b>wh01</b>: a town that owes more than it can carry, stone and timber in its chests: its woodcutter and its miner still make
 *     themselves an axe and a pick of it.</li>
 * <li><b>wh02</b>: the stores full of stone and the homes waiting on logs: not one of its woodcutters set to building.</li>
 * <li><b>wh03</b>: saplings down a pit in the wood: left there; those lying about on its own ground, swept up.</li>
 * <li><b>wh04</b>: nothing left standing and half a load in its pack: home with it.</li>
 * <li><b>wh05</b>: lent to one of the town's small jobs, the homes short of logs by the time it is done: not passed on to the next.</li>
 * </ul>
 * x 6,080,000, z 98000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WoodForHomesGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    private static Container chest(ServerLevel level, PropertyKit.T t, ItemStack... goods) {
        BlockPos at = t.heart().offset(5, 0, 5);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        ZoneChests.mark(level, at);
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length; i++) c.setItem(i, goods[i]);
        Villages.forgetStores(t.id());
        return c;
    }

    private static int has(VillageFolkEntity f, String kind) {
        java.util.function.Predicate<ItemStack> tool = s -> !s.isEmpty()
            && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith(kind);
        return f.countCarried(tool) + (tool.test(f.getMainHandItem()) ? 1 : 0);
    }

    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "wh01_tools_on_credit")
    public static void wh01_tools_on_credit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6080000, Z, 4, 24);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        chest(level, t, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.BREAD, 64));
        MarketMaker.liveForTests(true);
        MarketMaker.openForTests(level, t.v());
        VillageFolkEntity cutter = t.folk().get(1), miner = t.folk().get(2);
        for (VillageFolkEntity f : t.folk()) f.setJob(f == cutter ? StationTask.WOOD : f == miner ? StationTask.MINE : StationTask.GUARD);
        for (VillageFolkEntity f : List.of(cutter, miner)) {
            f.emptyOfForTests(s -> {
                String p = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
                return p.endsWith("_axe") || p.endsWith("_pickaxe") || s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS) || s.is(Items.STICK) || s.is(Items.COBBLESTONE);
            });
        }
        Kit.Expect ok = new Kit.Expect();
        ok.that(MarketMaker.live(t.id()), "its market is open");
        ok.that(has(cutter, "_axe") == 0 && has(miner, "_pickaxe") == 0, "bare hands to begin with: " + cutter.debugLine() + " / " + miner.debugLine());
        TownBudget.roomForTests(t.id(), 0L);
        ok.that(cutter.asItselfForTests(() -> TownBudget.mayTake(level, t.id(), new ItemStack(Items.COBBLESTONE), 3)) == 0, "stone for anything else is held back");
        // [heap433] But the builders' stone out of a heap of it nobody will buy: let go, whatever it owes; its timber held back still.
        Villages.crewForTests(t.id(), cutter.getUUID(), "house", level.getGameTime());
        ok.that(cutter.asItselfForTests(() -> TownBudget.mayTake(level, t.id(), new ItemStack(Items.STONE), 64)) == 0, "a builder's stone held back too, with no heap of it");
        ItemStack[] heap = new ItemStack[27];
        java.util.Arrays.setAll(heap, i -> new ItemStack(Items.ANDESITE, 64));
        level.setBlockAndUpdate(t.heart().offset(5, 0, 8), Blocks.CHEST.defaultBlockState());
        ZoneChests.mark(level, t.heart().offset(5, 0, 8));
        Container pile = (Container) level.getBlockEntity(t.heart().offset(5, 0, 8));
        for (int i = 0; i < heap.length; i++) pile.setItem(i, heap[i]);
        ok.that(cutter.asItselfForTests(() -> TownBudget.mayTake(level, t.id(), new ItemStack(Items.ANDESITE), 64)) == 64, "out of a heap of 1,728 it may have it");
        ok.that(cutter.asItselfForTests(() -> TownBudget.mayTake(level, t.id(), new ItemStack(Items.OAK_PLANKS), 64)) == 0, "and its planks wait for the day's money");
        ok.that(miner.asItselfForTests(() -> TownBudget.mayTake(level, t.id(), new ItemStack(Items.ANDESITE), 64)) == 0, "nor is it anybody's but the builder's");
        Villages.crewForTests(t.id(), cutter.getUUID(), null, level.getGameTime() - 100000);
        helper.onEachTick(() -> {
            TownBudget.roomForTests(t.id(), 0L);
            if (level.getDayTime() % 24000L > 9000) level.setDayTime(24000L * 8 + 2100);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ok.clean(), ok.summary());
            helper.assertTrue(has(cutter, "_axe") > 0, "the woodcutter an axe: " + cutter.debugLine());
            helper.assertTrue(has(miner, "_pickaxe") > 0, "the miner a pick: " + miner.debugLine());
            TownBudget.roomForTests(t.id(), null);
            MarketMaker.liveForTests(false);
            Kit.log("[VT] wh01 an axe and a pick by tick " + helper.getTick());
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "wh02_cutters_stay_at_it")
    public static void wh02_cutters_stay_at_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 6084000;
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos at = Kit.surface(level, x, Z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 44; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(i < 30 ? StationTask.WOOD : i < 36 ? StationTask.FISH : StationTask.GUARD);
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        Villages.tentedForTests(v, 30);
        Kit.Expect ok = new Kit.Expect();
        long now = level.getGameTime();
        Villages.timberShortForTests(v, false);
        HomeSites.stockForTests(v, now, 20000);
        HomeBuilders.resetForTests();
        HomeBuilders.lookForTests(level, v);
        int spare = cutters(folk);
        Villages.timberShortForTests(v, true);
        HomeSites.stockForTests(v, now, 20000);
        HomeBuilders.resetForTests();
        HomeBuilders.lookForTests(level, v);
        int short_ = cutters(folk);
        ok.that(HomeSites.atOnce(v) >= 3, "stores for a street of houses: " + HomeSites.atOnce(v));
        ok.that(spare > 0, "logs to spare: some of the cutters raise the homes, " + spare);
        ok.that(short_ == 0 && HomeBuilders.any(v), "none to spare: the homes are raised by the rest, " + short_ + " cutters among them");
        Kit.log("[VT] wh02 " + spare + " of the cutters building with logs to spare, " + short_ + " with none");
        Villages.timberShortForTests(v, false);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    private static int cutters(List<VillageFolkEntity> folk) {
        int n = 0;
        for (VillageFolkEntity f : folk) if (f.stationTask() == StationTask.WOOD && HomeBuilders.is(f)) n++;
        return n;
    }

    private static ItemEntity drop(ServerLevel level, double x, double y, double z) {
        ItemEntity e = new ItemEntity(level, x, y, z, new ItemStack(Items.OAK_SAPLING));
        e.setDeltaMovement(0, 0, 0);
        level.addFreshEntity(e);
        return e;
    }

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "wh03_down_the_pit")
    public static void wh03_down_the_pit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6088000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 60);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        BlockPos plot = new BlockPos(x + 44, t.heart().getY(), Z + 8);
        for (int dx = 3; dx <= 5; dx++) for (int dz = -1; dz <= 1; dz++) for (int h = 1; h <= 9; h++)
            level.setBlock(plot.offset(dx, -h, dz), Blocks.AIR.defaultBlockState(), 2);
        VillageFolkEntity f = t.folk().get(1);
        for (VillageFolkEntity o : t.folk()) o.setJob(o == f ? StationTask.WOOD : StationTask.GUARD);
        f.assignPlot(WorkZone.around(plot, 8, WorkZone.DEFAULT_DEPTH), "wood");
        f.insertItem(new ItemStack(Items.IRON_AXE));
        f.insertItem(new ItemStack(Items.BREAD, 12));
        f.teleportTo(plot.getX() + 0.5, plot.getY(), plot.getZ() + 0.5);
        List<ItemEntity> pit = new ArrayList<>(), about = new ArrayList<>();
        for (int i = 0; i < 4; i++) pit.add(drop(level, plot.getX() + 4.5, plot.getY() - 8.5, plot.getZ() + 0.5));
        for (int i = 0; i < 4; i++) about.add(drop(level, plot.getX() - 5 + 0.5, plot.getY() + 0.3, plot.getZ() - 3 + 2 * i + 0.5));
        ItemEntity far = drop(level, plot.getX() - 14.5, plot.getY() + 0.3, plot.getZ() + 0.5);
        Kit.Expect ok = new Kit.Expect();
        BlockPos from = plot;
        ok.that(!f.worthSweeping(pit.get(0), from), "not worth going down for");
        ok.that(f.worthSweeping(about.get(0), from), "worth picking up");
        ok.that(!f.worthSweeping(far, from), "nor off its own ground for");
        int[] lowest = { 1000 };
        helper.onEachTick(() -> lowest[0] = Math.min(lowest[0], f.blockPosition().getY() - plot.getY()));
        helper.succeedWhen(() -> {
            helper.assertTrue(ok.clean(), ok.summary());
            int left = 0;
            for (ItemEntity e : about) if (e.isAlive() && !e.getItem().isEmpty()) left++;
            helper.assertTrue(left == 0, "swept up: " + left + " of " + about.size() + " still lying, " + f.debugLine());
            helper.assertTrue(helper.getTick() > 700, "a while more");
            helper.assertTrue(lowest[0] >= -2, "never down the pit: " + lowest[0]);
            Kit.log("[VT] wh03 swept by tick " + helper.getTick() + ", never lower than " + lowest[0]);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "wh04_home_with_it")
    public static void wh04_home_with_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 6092000;
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 100);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        level.setDayTime(24000L * 8 + 2100);
        chest(level, t, new ItemStack(Items.BREAD, 64));
        VillageFolkEntity f = t.folk().get(1);
        for (VillageFolkEntity o : t.folk()) o.setJob(o == f ? StationTask.WOOD : StationTask.GUARD);
        BlockPos plot = new BlockPos(x + 88, t.heart().getY(), Z);
        f.assignPlot(WorkZone.around(plot, 8, WorkZone.DEFAULT_DEPTH), "wood");
        f.insertItem(new ItemStack(Items.IRON_AXE));
        f.insertItem(new ItemStack(Items.BREAD, 12));
        f.insertItem(new ItemStack(Items.OAK_LOG, 24));
        f.teleportTo(plot.getX() + 0.5, plot.getY(), plot.getZ() + 0.5);
        helper.onEachTick(() -> {
            Villages.timberShortForTests(t.id(), true);
            if (helper.getTick() % 500 == 0) Kit.log("[VT] wh04 @" + helper.getTick() + " " + f.debugLine());
        });
        helper.succeedWhen(() -> {
            Villages.forgetStores(t.id());
            int in = com.jrpetty.mcassistant.entity.Market.stock(level, t.id(), s -> s.is(ItemTags.LOGS));
            helper.assertTrue(in >= 20, "its logs in the stores: " + in + "; " + f.debugLine());
            Villages.timberShortForTests(t.id(), false);
            Kit.log("[VT] wh04 home with " + in + " logs by tick " + helper.getTick());
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "wh05_not_handed_on")
    public static void wh05_not_handed_on(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6096000;
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity cutter = null;
        for (int i = 0; i < 14; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 6 + (i % 7) * 2, Z - 2 + (i / 7) * 4), 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(i == 3 ? StationTask.WOOD : StationTask.HAUL);
            if (i == 3) cutter = f;
        }
        UUID id = Villages.nearest(level, heart, 64).id();
        Villages.ageForTests(id, Villages.Age.STONE);
        TownJobs.instantForTests(false);
        BlockPos lamp = Kit.surface(level, x + 16, Z), storey = Kit.surface(level, x + 4, Z + 14);
        VillageFolkEntity axe = cutter;
        long[] did = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 20 != 0) return;
            Villages.Village v = Villages.get(id);
            if (did[0] < 0) {
                Villages.timberShortForTests(id, false);
                boolean done = TownJobs.atWork(level, v, "wh05 lamp", lamp, "putting up a street lamp", StationTask.WOOD);
                VillageFolkEntity at = TownJobs.handAt(level, id, "wh05 lamp");
                helper.assertTrue(at == null || at == axe, "logs to spare: the cutter is lent to the lamp, not " + (at == null ? "nobody" : at.debugLine()));
                if (done) did[0] = t;
                return;
            }
            if (t - did[0] < 140) return;
            Villages.timberShortForTests(id, true);
            TownJobs.atWork(level, v, "wh05 storey", storey, "raising a second storey on the house");
            VillageFolkEntity next = TownJobs.handAt(level, id, "wh05 storey");
            Kit.log("[VT] wh05 the lamp done at " + did[0] + "; the storey: " + (next == null ? "nobody" : next.debugLine()));
            helper.assertTrue(next != axe, "the homes short of logs: the cutter is not passed on to the next job");
            Villages.timberShortForTests(id, false);
            TownJobs.instantForTests(true);
            helper.succeed();
        });
    }
}
