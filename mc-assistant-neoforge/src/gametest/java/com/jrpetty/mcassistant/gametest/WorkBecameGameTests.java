package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Accounts;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Bench;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkBecame;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** [became99] What a player's work became: followed from the stores to whoever has it, and told by them. */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WorkBecameGameTests {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static boolean takes(ServerLevel level, Villages.Village v, VillageFolkEntity f, Item it, int n) {
        return WorkBecame.takeForTests(level, v, f, it, n);
    }

    /**
     * A player's five ingots, put in with the town's own: hammered into a helmet by the smith, taken for a miner, and told by
     * that miner, once. The last of the smith's iron after that is nobody's of ours, and nothing is said of it.
     */
    @GameTest(template = "empty", batch = "zWorkBecame", timeoutTicks = 400)
    public void wb01_iron_to_a_helmet(GameTestHelper helper) {
        WorkBecame.resetForTests();
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 158400, 5);
        ServerLevel level = helper.getLevel();
        ServerPlayer p = WorkWorthGameTests.player(helper, t, t.heart(), 0);
        UUID id = t.id();
        VillageFolkEntity smith = t.folk().get(1), miner = t.folk().get(2), other = t.folk().get(3);
        smith.setJob(StationTask.SMITH);
        miner.setJob(StationTask.MINE);
        helper.assertTrue(WorkBecame.linesForTests(p.getUUID(), id).isEmpty() && WorkBecame.tellForTests(level, p).isEmpty(), "nothing before anything is brought");
        WorkWorthGameTests.fill(id, t.store(), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64));
        WorkBecame.broughtForTests(p, id, new ItemStack(Items.IRON_INGOT, 5));
        make(helper, level, t.v(), smith, Items.IRON_HELMET);
        List<String> lines = WorkBecame.linesForTests(p.getUUID(), id);
        LOG.info("[became99] after the smith: {} lots {}", lines, WorkBecame.lotsForTests(p.getUUID(), id));
        helper.assertTrue(lines.size() == 1 && lines.get(0).equals("Your iron ingots: an iron helmet, made by " + smith.displayNameCap() + "."), "the smith's work told: " + lines);
        helper.assertTrue(WorkBecame.lotsForTests(p.getUUID(), id).equals(java.util.Map.of("minecraft:iron_helmet", 1)), "the helmet is followed now, and the ingots not");
        helper.assertTrue(takes(level, t.v(), miner, Items.IRON_HELMET, 1), "the miner takes the helmet");
        lines = WorkBecame.linesForTests(p.getUUID(), id);
        helper.assertTrue(lines.size() == 2 && lines.get(0).equals("Your iron ingots: an iron helmet, with " + miner.displayNameCap() + " now."), "and who has it: " + lines);
        // The miner, next by, says so; the smith, next by, says theirs; then there is nothing left to say.
        for (VillageFolkEntity f : t.folk()) f.teleportTo(t.heart().getX() + 60.5, t.heart().getY(), t.heart().getZ() + 0.5);
        miner.teleportTo(p.getX() + 2, p.getY(), p.getZ());
        String said = WorkBecame.tellForTests(level, p);
        LOG.info("[became99] {}", said);
        helper.assertTrue(said.startsWith(miner.displayNameCap() + ": ") && said.contains("iron ingots") && said.contains("iron helmet"), "the miner says whose iron it is: " + said);
        helper.assertTrue(WorkBecame.tellForTests(level, p).contains("iron helmet"), "and of the smith who made it");
        helper.assertTrue(WorkBecame.tellForTests(level, p).isEmpty(), "each said once");
        // The town's own iron is not the player's.
        make(helper, level, t.v(), smith, Items.IRON_HELMET);
        takes(level, t.v(), other, Items.IRON_HELMET, 1);
        helper.assertTrue(WorkBecame.linesForTests(p.getUUID(), id).size() == 2 && WorkBecame.tellForTests(level, p).isEmpty(), "nothing claimed that was not the player's");
        helper.succeed();
    }

    /** Carrots eaten, logs into the building going up, ore through the furnace and on; and a second player's kept apart. */
    @GameTest(template = "empty", batch = "zWorkBecame", timeoutTicks = 400)
    public void wb02_eaten_built_and_smelted(GameTestHelper helper) {
        WorkBecame.resetForTests();
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 158800, 6);
        ServerLevel level = helper.getLevel();
        ServerPlayer p = WorkWorthGameTests.player(helper, t, t.heart(), 0), q = WorkWorthGameTests.player(helper, t, t.heart(), 0);
        UUID id = t.id();
        VillageFolkEntity a = t.folk().get(1), b = t.folk().get(2), smelter = t.folk().get(3), smith = t.folk().get(4), hauler = t.folk().get(5);
        smelter.setJob(StationTask.SMELT);
        smith.setJob(StationTask.SMITH);
        hauler.setJob(StationTask.HAUL);
        a.setJob(StationTask.WOOD);
        b.setJob(StationTask.WOOD);
        WorkWorthGameTests.fill(id, t.store(), new ItemStack(Items.CARROT, 20), new ItemStack(Items.OAK_LOG, 40), new ItemStack(Items.RAW_IRON, 10), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64));
        WorkBecame.broughtForTests(p, id, new ItemStack(Items.CARROT, 6));
        WorkBecame.broughtForTests(p, id, new ItemStack(Items.OAK_LOG, 24));
        WorkBecame.broughtForTests(p, id, new ItemStack(Items.RAW_IRON, 8));
        WorkBecame.broughtForTests(q, id, new ItemStack(Items.CARROT, 4));
        helper.assertTrue(takes(level, t.v(), a, Items.CARROT, 3) && takes(level, t.v(), b, Items.CARROT, 5), "supper");
        helper.assertTrue(WorkBecame.linesForTests(p.getUUID(), id).equals(List.of("Your carrots: eaten by " + a.displayNameCap() + " and " + b.displayNameCap() + ".")),
            "the first in, the first out: " + WorkBecame.linesForTests(p.getUUID(), id));
        helper.assertTrue(WorkBecame.linesForTests(q.getUUID(), id).equals(List.of("Your carrots: eaten by " + b.displayNameCap() + ".")), "and the other player's after: " + WorkBecame.linesForTests(q.getUUID(), id));
        Villages.crewForTests(id, a.getUUID(), "smithy", level.getGameTime());
        helper.assertTrue(takes(level, t.v(), a, Items.OAK_LOG, 16), "timber for the smithy");
        helper.assertTrue(WorkBecame.linesForTests(p.getUUID(), id).get(0).equals("Your oak logs: 16 into the smithy."), "into the building: " + WorkBecame.linesForTests(p.getUUID(), id));
        // A hauler's load is on its way to somebody: nothing to tell.
        helper.assertTrue(takes(level, t.v(), hauler, Items.OAK_LOG, 4) && WorkBecame.linesForTests(p.getUUID(), id).size() == 2, "a hauler's load is no tale");
        // The ore goes through the fire, and the player's name with it.
        helper.assertTrue(takes(level, t.v(), smelter, Items.RAW_IRON, 8), "the ore to the furnace");
        helper.assertTrue(WorkBecame.lotsForTests(p.getUUID(), id).getOrDefault("minecraft:iron_ingot", 0) == 8, "ingots now: " + WorkBecame.lotsForTests(p.getUUID(), id));
        make(helper, level, t.v(), smith, Items.IRON_HELMET);
        List<String> lines = WorkBecame.linesForTests(p.getUUID(), id);
        LOG.info("[became99] {} | {}", lines, WorkBecame.linesForTests(q.getUUID(), id));
        helper.assertTrue(lines.get(0).equals("Your raw iron: an iron helmet, made by " + smith.displayNameCap() + "."), "the ore is a helmet: " + lines);
        helper.succeed();
    }

    /** Every line, filled in: no mark left in it, no "logs's", no double "the the"; at least six ways of saying each. */
    @GameTest(template = "empty", batch = "zWorkBecame", timeoutTicks = 60)
    public void wb03_the_lines_read_right(GameTestHelper helper) {
        List<String> all = new ArrayList<>();
        all.addAll(WorkBecame.allLinesForTests(Items.RAW_IRON, Items.IRON_BOOTS, "Rowan", "smithy"));
        all.addAll(WorkBecame.allLinesForTests(Items.OAK_LOG, Items.WOODEN_PICKAXE, "Rowan", "Great Forge"));
        all.addAll(WorkBecame.allLinesForTests(Items.WHEAT, Items.BREAD, "Rowan", "Brook's Bakery"));
        all.addAll(WorkBecame.allLinesForTests(Items.CARROT, Items.CARROT, "Rowan", "Brook's Bakery"));
        all.addAll(WorkBecame.allLinesForTests(Items.COAL, Items.TORCH, "Rowan", "Brook's Bakery"));
        for (String s : all) LOG.info("[became99] {}", s);
        for (String s : all) {
            String x = s.substring(s.indexOf(": ") + 2);
            helper.assertTrue(!x.contains("{") && !x.contains("s's") && !x.contains("  ") && !x.contains("the the ") && !x.contains("those raw") && Character.isUpperCase(x.charAt(0)), "reads right: " + x);
        }
        helper.assertTrue(all.size() > 280, "lines enough: " + all.size());
        helper.succeed();
    }

    private static void make(GameTestHelper helper, ServerLevel level, Villages.Village v, VillageFolkEntity smith, Item what) {
        int d = Accounts.enter(smith);
        try {
            Bench.Hand hand = new Bench.Hand(10, smith.displayNameCap(), true, true, false, false);
            Bench.Plan plan = Bench.plan(level, v, what, 1, hand);
            helper.assertTrue(plan.ok(), "the makings of " + what + " are in: " + plan.shortOf);
            helper.assertTrue(!Bench.make(level, v, plan, smith, hand).isEmpty(), "made");
        } finally {
            Accounts.leave(d);
        }
    }
}
