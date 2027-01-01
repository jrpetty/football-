package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.OneWood;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.TownWood;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

/** [wood100] One roof, one wood: a house built out of mixed stores, and a patched one put right. */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class OneWoodGameTests {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static int have(ServerLevel level, WorkWorthGameTests.Town t, Item it) {
        return Market.stock(level, t.id(), s -> s.is(it));
    }

    /** What stands of a part of a house, by its wood. */
    private static Map<String, Integer> woods(ServerLevel level, BlockPos a, OneWood.Of of) {
        Map<String, Integer> n = new HashMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan("house", a, Direction.NORTH, 13)) {
            if (OneWood.part(p.style()) != of) continue;
            String w = TownWood.of(level.getBlockState(p.pos()).getBlock());
            if (w != null) n.merge(w, 1, Integer::sum);
        }
        return n;
    }

    /** A roof with twenty of its stairs in another wood: laid in its own once the stores can spare it, not a day before, the odd ones back in them. */
    @GameTest(template = "empty", batch = "zOneWood", timeoutTicks = 400)
    public void ow01_patched_roof(GameTestHelper helper) {
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 159600, 3);
        ServerLevel level = helper.getLevel();
        OneWood.resetForTests();
        BlockPos a = t.heart().offset(26, 0, 0);
        BuildGoal.stamp(level, "house", a, Direction.NORTH, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "house", a, Direction.NORTH);
        Ledger.Building b = new Ledger.Building("house", a, Direction.NORTH);
        // The painter's roof is whatever wood the painter roofs in: the odd ones are laid in another.
        Map<String, Integer> as = woods(level, a, OneWood.Of.ROOF);
        String own = as.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("none");
        String odds = own.equals("birch") ? "oak" : "birch";
        Item planks = TownWood.as(Blocks.OAK_PLANKS.defaultBlockState(), own).getBlock().asItem();
        Item oddStairs = TownWood.as(Blocks.OAK_STAIRS.defaultBlockState(), odds).getBlock().asItem();
        int swapped = 0;
        for (BuildGoal.Placement p : BuildGoal.plan("house", a, Direction.NORTH, 13)) {
            BlockState st = level.getBlockState(p.pos());
            if (swapped < 20 && st.is(net.minecraft.tags.BlockTags.WOODEN_STAIRS) && OneWood.part(p.style()) == OneWood.Of.ROOF && own.equals(TownWood.of(st.getBlock()))) {
                level.setBlock(p.pos(), TownWood.as(st, odds), 2 | 16);
                swapped++;
            }
        }
        LOG.info("[wood100] the roof before: {}, {} of them {} now", as, swapped, odds);
        int odd = OneWood.patchedForTests(level, b, OneWood.Of.ROOF);
        TownJobs.instantForTests(true);
        int none, done, left;
        try {
            none = OneWood.mendForTests(level, t.v(), b);
            WorkWorthGameTests.fill(t.id(), t.store(), new ItemStack(planks, 64), new ItemStack(planks, 64));
            done = OneWood.mendForTests(level, t.v(), b);
            left = have(level, t, planks);
        } finally {
            TownJobs.instantForTests(false);
        }
        int still = OneWood.patchedForTests(level, b, OneWood.Of.ROOF), back = have(level, t, oddStairs);
        LOG.info("[wood100] {} odd of {} swapped; {} changed with nothing in the stores, {} with planks; {} odd left, {} birch stairs back, {} planks left",
            odd, swapped, none, done, still, back, left);
        helper.assertTrue(swapped == 20 && odd == 20, "twenty odd stairs: " + odd);
        helper.assertTrue(none == 0, "nothing laid out of empty stores: " + none);
        helper.assertTrue(done == 20 && still == 0, "all twenty in the roof's own wood: " + done + ", " + still);
        helper.assertTrue(back == 20 && left == 128 - 30, "the odd ones back in the stores, a plank and a half a stair out of them: " + back + ", " + left);
        helper.succeed();
    }

    /** A house out of stores with a little oak and plenty of birch: its roof one wood and its walls one wood, all through. */
    @GameTest(template = "empty", batch = "zOneWood2", timeoutTicks = 600)
    public void ow02_house_of_one_wood(GameTestHelper helper) {
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 160400, 3);
        ServerLevel level = helper.getLevel();
        OneWood.resetForTests();
        WorkWorthGameTests.fill(t.id(), t.store(), new ItemStack(Items.OAK_PLANKS, 40), new ItemStack(Items.OAK_LOG, 6), new ItemStack(Items.OAK_STAIRS, 9),
            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64),
            new ItemStack(Items.BIRCH_PLANKS, 64), new ItemStack(Items.BIRCH_PLANKS, 64), new ItemStack(Items.BIRCH_PLANKS, 64), new ItemStack(Items.BIRCH_PLANKS, 64),
            new ItemStack(Items.BIRCH_LOG, 64), new ItemStack(Items.BIRCH_LOG, 64), new ItemStack(Items.CHEST, 4), new ItemStack(Items.FURNACE, 2),
            new ItemStack(Items.CRAFTING_TABLE, 2), new ItemStack(Items.GLASS_PANE, 32), new ItemStack(Items.OAK_DOOR, 4), new ItemStack(Items.TORCH, 32),
            new ItemStack(Items.WHITE_BED, 1), new ItemStack(Items.WHITE_BED, 1), new ItemStack(Items.OAK_FENCE, 32), new ItemStack(Items.LADDER, 16));
        VillageFolkEntity f = t.folk().get(1);
        f.setJob(StationTask.NONE);
        BlockPos a = t.heart().offset(26, 0, 0);
        Villages.Site site = new Villages.Site(a, Direction.NORTH, 13);
        int[] loads = {0};
        String said = BuildGoal.buildNowForTests(f, "house", a, Direction.NORTH, (who, p) -> {
            if (who.countCarried(BuildGoal::isBuildingBlock) >= 24 && p != null) return;
            if (loads[0]++ < 12) f.stockedForTests("house", site);
        });
        Map<String, Integer> roof = woods(level, a, OneWood.Of.ROOF), walls = woods(level, a, OneWood.Of.WALLS), frame = woods(level, a, OneWood.Of.FRAME);
        LOG.info("[wood100] built in {} loads: roof {}, walls {}, frame {}; {}", loads[0], roof, walls, frame, said);
        int up = 0;
        for (int n : roof.values()) up += n;
        helper.assertTrue(up >= 30, "the roof is on: " + roof + " " + said);
        helper.assertTrue(roof.size() == 1, "one wood to the roof: " + roof);
        helper.assertTrue(walls.size() <= 1, "one to the walls: " + walls);
        helper.succeed();
    }

    /**
     * [raise466] A house out of stores with timber enough and not a stone in them: up without its furnace, on the town's books, and the furnace put in
     * by the menders once there is one. (It waited two minutes at a time for eight cobblestone, with folk in tents beside it.)
     */
    @GameTest(template = "empty", batch = "zOneWood3", timeoutTicks = 600)
    public void ow03_up_without_its_furnace(GameTestHelper helper) {
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 164400, 3);
        ServerLevel level = helper.getLevel();
        WorkWorthGameTests.fill(t.id(), t.store(), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64),
            new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG, 64),
            new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_DOOR, 4), new ItemStack(Items.TORCH, 16), new ItemStack(Items.WHITE_BED, 1), new ItemStack(Items.WHITE_BED, 1));
        VillageFolkEntity f = t.folk().get(1);
        f.setJob(StationTask.NONE);
        Villages.Site site = Villages.siteFor(level, t.id(), "house");  // (the town's own pick: clear of its streets, every cell the house's)
        helper.assertTrue(site != null, "a lot for it");
        BlockPos a = site.anchor();
        Direction way = site.facing();
        boolean[] ready = {false};
        int[] loads = {0};
        String said = BuildGoal.buildNowForTests(f, "house", a, way, (who, p) -> {
            if (who.countCarried(BuildGoal::isBuildingBlock) >= 24 && p != null) return;
            if (loads[0]++ < 30) ready[0] |= f.stockedForTests("house", site);
        });
        BlockPos hearth = null;
        int drawn = 0, there = 0;
        Map<String, Integer> bare = new java.util.TreeMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan("house", a, way, 13)) {
            if (p.part() == BuildGoal.Part.FURNACE) hearth = p.pos();
            if (p.part() != BuildGoal.Part.BLOCK) continue;
            drawn++;
            if (!level.getBlockState(p.pos()).isAir()) there++;
            else bare.merge(p.style() + "@" + (p.pos().getY() - a.getY()), 1, Integer::sum);
        }
        boolean without = hearth != null && level.getBlockState(hearth).isAir();
        LOG.info("[wood100] ow03 ready {} in {} loads; {} of {} blocks up; no furnace {}; {}; bare {}", ready[0], loads[0], there, drawn, without, said, bare);
        helper.assertTrue(ready[0], "its load made up with no furnace to be had: " + said);
        helper.assertTrue(there >= drawn * 95 / 100, "the house up: " + there + " of " + drawn + " " + said);
        helper.assertTrue(without, "and no furnace out of nothing");
        Ledger.built(t.id(), "house", a, way);
        com.jrpetty.mcassistant.entity.TownBlocks.invalidate(t.id());
        WorkWorthGameTests.fill(t.id(), t.store(), new ItemStack(Items.FURNACE, 1));
        TownJobs.instantForTests(true);
        com.jrpetty.mcassistant.entity.Restore.standDownForTests(false);
        try {
            com.jrpetty.mcassistant.entity.Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 20 && level.getBlockState(hearth).isAir(); visit++) com.jrpetty.mcassistant.entity.Restore.work(level, t.v(), 16, 2);
        } finally {
            com.jrpetty.mcassistant.entity.Restore.standDownForTests(true);
            TownJobs.instantForTests(false);
        }
        helper.assertTrue(level.getBlockState(hearth).is(Blocks.FURNACE), "the menders put its furnace in: " + level.getBlockState(hearth));
        helper.succeed();
    }
}
