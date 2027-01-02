package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Links;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Masonry;
import com.jrpetty.mcassistant.entity.MineDemand;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkTools;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.item.WorkItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** [torch99] What a mine's crew goes through in a day, kept by for them: torches, the coal in them, and pit props. */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public final class MineSupplyGameTests {

    private static int stock(ServerLevel level, UUID id, Item it) {
        Villages.forgetStock();
        return Market.stock(level, id, s -> s.is(it));
    }

    /**
     * Thirty miners: 240 torches wanted over the town's own, made a stack at a sitting while there's coal; the coal under its floor
     * and not a torch in the place, still made, down to a third of the floor and no further. The same town with four miners asks
     * for no more than towns always did, and leaves the coal under its floor alone.
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "ms01_torches_for_a_big_mine")
    public static void ms01_torches_for_a_big_mine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, 1562000, 24, 36, StationTask.MINE);
        helper.assertTrue(folk.size() == 36, "the town: " + folk.size());
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.IRON);
        for (int i = 0; i < 36; i++) folk.get(i).setJob(i < 30 ? StationTask.MINE : i == 30 ? StationTask.SMELT : StationTask.FARM);
        VillageFolkEntity smelter = folk.get(30);
        BlockPos at = v.centre().offset(3, 0, 3);
        for (BlockPos p : Villages.storeChests(level, id)) if (level.getBlockEntity(p) instanceof Container c) { c.clearContent(); c.setChanged(); }
        level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, at);
        Container box = (Container) level.getBlockEntity(at);
        Kit.Expect ok = new Kit.Expect();
        int mark = Masonry.keepForTests(id, Items.TORCH), props = WorkTools.wantedForTests(level, id).getOrDefault(WorkItems.PIT_PROP_ITEM.get(), 0);
        ok.that(mark >= 96 + 96, "torches kept for thirty miners and the town: " + mark);
        ok.that(props == 240, "eight props to a miner: " + props);
        // Coal in plenty: half a stack at a sitting.
        box.setItem(0, new ItemStack(Items.COAL, 64));
        box.setItem(1, new ItemStack(Items.COAL, 64));
        box.setItem(2, new ItemStack(Items.COAL, 64));
        box.setItem(3, new ItemStack(Items.OAK_PLANKS, 64));
        box.setChanged();
        Villages.forgetStock();
        String first = Links.torches(smelter, level);
        int made = stock(level, id, Items.TORCH), coal = stock(level, id, Items.COAL);
        ok.that(made == 32 && coal == 192 - 8, "half a stack at a sitting: " + first + ", " + made + " torches, coal " + coal);
        // Coal under the floor (36 for thirty-six folk) and no torches at all: made still, down to a third.
        for (BlockPos p : Villages.storeChests(level, id)) if (level.getBlockEntity(p) instanceof Container c) { c.clearContent(); c.setChanged(); }
        for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, ItemStack.EMPTY);
        box.setItem(0, new ItemStack(Items.COAL, 20));
        box.setItem(3, new ItemStack(Items.OAK_PLANKS, 64));
        box.setChanged();
        Villages.forgetStock();
        smelter.tickCount += 5000;                                        // its look at the coal is a minute old at most
        boolean age = smelter.savingCoal();
        String dark = Links.torches(smelter, level);
        int lit = stock(level, id, Items.TORCH), left = stock(level, id, Items.COAL);
        Kit.log("ms01 mark " + mark + ", props " + props + "; plenty: " + first + "; coal low (age saving " + age + "): " + dark + ", torches " + lit + ", coal " + left
            + "; coal wanted " + MineDemand.wants(level, id).get(MineDemand.Ore.COAL).need());
        ok.that(age || lit == 32 && left == 12, "the last of the coal still for the lights, down to a third of the floor: " + dark + ", torches " + lit + ", coal " + left);
        // Four miners: as it always was.
        for (int i = 4; i < 30; i++) folk.get(i).setJob(StationTask.FARM);
        int small = Masonry.keepForTests(id, Items.TORCH);
        ok.that(small == mark - 96, "four miners ask no more than ever: " + small);
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /** [logs99] A woodcutter's load is worth its walk: as ever by the town, two stacks from a wood three hundred blocks out. */
    @GameTest(template = "empty", timeoutTicks = 40, batch = "ms02_logs_worth_the_walk")
    public static void ms02_logs_worth_the_walk(GameTestHelper helper) {
        int[] trips = { 0, 40, 100, 200, 300, 900 }, want = { 0, 16, 40, 80, 120, 128 };
        for (int i = 0; i < trips.length; i++) {
            int got = com.jrpetty.mcassistant.entity.AssistantEntity.logsWorth(trips[i]);
            helper.assertTrue(got == want[i], trips[i] + " blocks: " + got + " logs, not " + want[i]);
        }
        int[] crops = { 0, 40, 100, 192, 192, 192 };                    // [chores101] and a farmer's: a crop a block, to three stacks
        for (int i = 0; i < trips.length; i++) {
            int got = com.jrpetty.mcassistant.entity.AssistantEntity.cropsWorth(trips[i]);
            helper.assertTrue(got == crops[i], trips[i] + " blocks: " + got + " crops, not " + crops[i]);
        }
        helper.succeed();
    }
}
