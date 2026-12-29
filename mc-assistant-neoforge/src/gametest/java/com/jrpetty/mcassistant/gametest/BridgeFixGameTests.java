package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.BridgeKit;
import com.jrpetty.mcassistant.entity.BridgeStage;
import com.jrpetty.mcassistant.entity.BridgeStairAudit;
import com.jrpetty.mcassistant.entity.BridgeSurvey;
import com.jrpetty.mcassistant.entity.MineWay;
import com.jrpetty.mcassistant.entity.TownBlocks;
import com.jrpetty.mcassistant.entity.Footways;
import com.jrpetty.mcassistant.entity.RoadWorks;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.TradeWorld;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Visitors;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [bridgefix] The bridges as the user met them on real ground (0.366-0.368): "semi complete and you can't walk on them, like
 * it doesn't fully connect to where it is meant to, and they didn't have stairs to walk up to the bridge level sometimes."
 * Each scene is the shape of a crossing the world's own ground made in the real-ground survey (BridgeSurvey on generated
 * seeds) that the staged rivers of BridgeStairGameTests never had: a bank far higher than the deck, a ravine, a sandbar in the
 * river, a high bank of sand, a tree on the bank, a street over a river between banks of two heights, a great work's bridge
 * between a high bank and a low one; and the bridges' finishing: the way to a mine taken up after a restart, and a bridge's
 * lights hung once the stores have them. Each built bridge is audited as a player meets it (BridgeStairAudit.bridge): no
 * piece missing, each end meeting the ground, no full step, the deck walked onto from both banks, and the walk's own faults
 * nought. Scenes at x 4,830,000 and on, z 90000. (bf12: a road gang's own bridge up a high bank, the road coming slantwise.)
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class BridgeFixGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 90000;
    private static final long DAY = 24000L * 4;

    private static void fresh(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        TradeWorld.resetForTests();
        Visitors.resetForTests();
        level.setDayTime(DAY + 2000);
        level.setWeatherParameters(24000, 0, false, false);
    }

    private static void hold(ServerLevel level, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1 + 64; x += 64) {
            for (int z = z0; z <= z1 + 64; z += 64) {
                Kit.hold(level, Math.min(x, x1), Math.min(z, z1), 40);
                Kit.prepare(level, Math.min(x, x1), Math.min(z, z1), 40);
            }
        }
    }

    /** Flat grass (its top at y - 1) round a river nine wide running north-south from x, its water's top at y - 1. */
    private static void scene(ServerLevel level, int x, int y) {
        BridgeStage.flat(level, x - 60, x + 70, Z - 40, Z + 40, y);
        BridgeStage.river(level, x, x + 8, Z - 40, Z + 40, y);
    }

    /** The ground from x0 to x1 raised h above y (its top at y + h - 1): earth, its top of {@code top}. */
    private static void raise(ServerLevel level, int x0, int x1, int y, int h, Block top, Block fill) {
        BridgeStage.box(level, x0, x1, y, y + h - 2, Z - 40, Z + 40, fill.defaultBlockState());
        BridgeStage.box(level, x0, x1, y + h - 1, y + h - 1, Z - 40, Z + 40, top.defaultBlockState());
    }

    private static BlockPos at(ServerLevel level, int x, int z) {
        return Kit.surface(level, x, z);
    }

    /** One kind of bridge built over the scene's river on the line at z (from x - 30 to x + 38), audited, and judged. */
    private static String judge(ServerLevel level, String label, String kind, int x, int z) {
        BridgeSurvey.Found f = BridgeSurvey.buildForTests(level, kind, at(level, x - 30, z), at(level, x + 38, z));
        if (f == null) {
            Kit.log("[VT] " + label + " " + kind + ": nothing built");
            return kind + ": nothing built";
        }
        Kit.log("[VT] " + label + " " + f.line());
        return fault(kind, f.counts(), f.missing());
    }

    /** What is wrong with a bridge, in a line; "" if nothing. */
    private static String fault(String kind, BridgeStairAudit.Counts c, int missing) {
        StringBuilder b = new StringBuilder();
        if (c.ends() > 0) b.append(" ends ").append(c.ends()).append(" (incomplete ").append(c.incomplete).append(", endGaps ").append(c.endGaps)
            .append(", noStairs ").append(c.noStairs).append(", unreachable ").append(c.unreachable).append(") ").append(c.endsWhere);
        if (missing > 0) b.append(" missing ").append(missing);
        if (c.gaps + c.drops + c.fullSteps + c.rails + c.unlit + c.wrongStairs + c.mixed > 0) b.append(" faults ").append(c);
        if (!c.walked) b.append(" not walked dry");
        return b.length() == 0 ? "" : kind + ":" + b;
    }

    private static void verdict(GameTestHelper helper, List<String> faults) {
        faults.removeIf(String::isEmpty);
        if (faults.isEmpty()) helper.succeed();
        else helper.fail(String.join("; ", faults));
    }

    // ============================================================ bf01: a bank far higher than the deck

    /** A river with a low west bank and an east bank twelve over the water: a road's, a mine's and a great work's bridge each
     *  climb all the way up it (a ramp nine long stopped two blocks short of the top: a wall at its head). */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf01_high_bank")
    public static void bf01_high_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4830000;
        fresh(helper);
        hold(level, x - 70, x + 80, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            scene(level, x, y);
            raise(level, x + 9, x + 70, y, 13, Blocks.GRASS_BLOCK, Blocks.DIRT);
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf01", "road", x, Z - 22));
            faults.add(judge(level, "bf01", "mineway", x, Z));
            faults.add(judge(level, "bf01", "works", x, Z + 22));
            verdict(helper, faults);
        });
    }

    // ============================================================ bf02: a ravine

    /** A river at the foot of a ravine eighteen deep: the road's bridge spans it high, at the height of its sides (or near it),
     *  its ramps meeting them; the mine's, low by the water, climbs out each side by a stair with landings. */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf02_ravine")
    public static void bf02_ravine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4832000;
        fresh(helper);
        hold(level, x - 70, x + 80, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            scene(level, x, y);
            raise(level, x - 60, x - 1, y, 19, Blocks.GRASS_BLOCK, Blocks.STONE);
            raise(level, x + 9, x + 70, y, 19, Blocks.GRASS_BLOCK, Blocks.STONE);
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf02", "road", x, Z - 15));
            faults.add(judge(level, "bf02", "mineway", x, Z + 15));
            verdict(helper, faults);
        });
    }

    // ============================================================ bf03: a sandbar

    /** Water, a sandbar two wide, water: one bridge over both (a bridge to the bar ended there, its ramp down into the water). */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf03_strip")
    public static void bf03_strip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4834000;
        fresh(helper);
        hold(level, x - 70, x + 80, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 60, x + 70, Z - 40, Z + 40, y);
            BridgeStage.river(level, x, x + 5, Z - 40, Z + 40, y);
            BridgeStage.river(level, x + 8, x + 13, Z - 40, Z + 40, y);
            BridgeStage.box(level, x + 6, x + 7, y - 1, y - 1, Z - 40, Z + 40, Blocks.SAND.defaultBlockState());
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf03", "road", x, Z - 15));
            faults.add(judge(level, "bf03", "mineway", x, Z + 15));
            verdict(helper, faults);
        });
    }

    // ============================================================ bf04: a high bank of sand

    /** An east bank of sand eight over the water: the ramp's cutting open to the sky, nothing fallen into it (cleared from the
     *  bottom up, the sand over each cleared block came down onto the steps). */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf04_sand")
    public static void bf04_sand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4836000;
        fresh(helper);
        hold(level, x - 70, x + 80, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            scene(level, x, y);
            raise(level, x + 9, x + 70, y, 9, Blocks.SAND, Blocks.SAND);
        });
        // The sand let fall (a few ticks) before the bridge is judged.
        helper.runAtTickTime(10, () -> {
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf04", "road", x, Z - 15));
            faults.add(judge(level, "bf04", "stone", x, Z + 15));
            helper.runAfterDelay(40, () -> {
                // Judged again once anything loosed has fallen.
                List<BridgeSurvey.Found> again = new java.util.ArrayList<>();
                for (int z : new int[]{ Z - 15, Z + 15 }) {
                    BridgeSurvey.Found f = BridgeSurvey.buildForTests(level, z < Z ? "road" : "stone", at(level, x - 30, z), at(level, x + 38, z));
                    if (f != null) again.add(f);
                }
                for (BridgeSurvey.Found f : again) {
                    Kit.log("[VT] bf04 settled " + f.line());
                    faults.add(fault(f.kind() + " settled", f.counts(), f.missing()));
                }
                verdict(helper, faults);
            });
        });
    }

    // ============================================================ bf06: a tree on the bank

    /** A great work's bridge with an oak standing at the water's edge where its deck comes ashore: the deck at the height of the
     *  bank, not of the tree's crown, and whole (the trunk in its way cut, not a hole left where it stood). */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf06_tree")
    public static void bf06_tree(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4838000;
        fresh(helper);
        hold(level, x - 70, x + 80, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            scene(level, x, y);
            for (int dz : new int[]{ -1, 0, 1 }) {
                for (int h = 0; h < 6; h++) level.setBlock(new BlockPos(x - 1, y + h, Z + dz), Blocks.OAK_LOG.defaultBlockState(), 2);
                for (int dx = -2; dx <= 0; dx++) for (int h = 4; h < 8; h++) {
                    BlockPos p = new BlockPos(x - 1 + dx, y + h, Z + dz);
                    if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), 2);
                }
            }
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf06", "works", x, Z));
            verdict(helper, faults);
        });
    }

    // ============================================================ bf08: a street over a river between banks of two heights

    /** A street carried over a river seven wide from a bank level with the water to one two higher: a ramp up to it (laid flush
     *  at the near bank's height, the deck met the far bank with a wall two blocks high). */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf08_street")
    public static void bf08_street(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4840000;
        fresh(helper);
        hold(level, x - 70, x + 80, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 60, x + 70, Z - 40, Z + 40, y);
            BridgeStage.river(level, x, x + 6, Z - 40, Z + 40, y);
            raise(level, x + 7, x + 70, y, 2, Blocks.GRASS_BLOCK, Blocks.DIRT);
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf08", "street", x, Z));
            verdict(helper, faults);
        });
    }

    // ============================================================ bf11: a great work between a high bank and a low one

    /** A great work's bridge from a bank twelve over the water to one level with it: its deck low over the water and a ramp up
     *  the high bank (its deck at the high bank's height had eight steps down the other side, four short of the ground). */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf11_works_high")
    public static void bf11_works_high(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4842000;
        fresh(helper);
        hold(level, x - 70, x + 80, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            scene(level, x, y);
            raise(level, x - 60, x - 1, y, 12, Blocks.GRASS_BLOCK, Blocks.DIRT);
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf11", "works", x, Z));
            verdict(helper, faults);
        });
    }

    // ============================================================ bf09: the way to a mine taken up after a restart

    /**
     * A town whose mine is over a river: its decks laid, then the server stops (what is kept in memory forgotten) before the
     * railings, the end posts and the lights went up. On the way's next look the town takes it up where it was left and
     * finishes it: every piece of the bridge standing, its ends meeting the banks (left to a fresh look, the flood walked over
     * the bare decks and the railings were never put up).
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "bf09_mineway_restart")
    public static void bf09_mineway_restart(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4844000;
        fresh(helper);
        hold(level, x - 130, x + 110, Z - 70, Z + 70);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 130, x + 110, Z - 70, Z + 70, y);
            BridgeStage.river(level, x, x + 8, Z - 70, Z + 70, y);
            Villages.Village v = BridgeStage.town(level, x - 70, Z, y, 7);
            helper.assertTrue(v != null, "a town");
            UUID id = v.id();
            com.jrpetty.mcassistant.village.Ledger.note(id, "mine.site", (x + 60) + "," + Z);
            boolean was = TownJobs.instantNow();
            TownJobs.instantForTests(true);
            try {
                boolean forgot = false;
                for (int i = 0; i < 600; i++) {
                    MineWay.lookAgainForTests(id);
                    MineWay.tick(level, v);
                    if (!forgot && MineWay.decksDownForTests(id)) {
                        Kit.log("[VT] bf09 the decks down at visit " + i + ": " + MineWay.status(id) + "; the server stops");
                        MineWay.forgetForTests(id);
                        BridgeKit.forgetForTests();
                        forgot = true;
                        continue;
                    }
                    if (forgot && !MineWay.cutOff(id) && MineWay.plansForTests(id) == 0) break;
                }
                Kit.log("[VT] bf09 after: " + MineWay.status(id) + (forgot ? "" : " (the decks never came down)"));
                List<String> faults = new java.util.ArrayList<>();
                if (!forgot) faults.add("the decks never came down: " + MineWay.status(id));
                List<BridgeSurvey.Found> all = BridgeSurvey.censusForTests(level, id);
                if (all.isEmpty()) faults.add("no bridge found");
                for (BridgeSurvey.Found f : all) {
                    Kit.log("[VT] bf09 " + f.line());
                    faults.add(fault(f.kind() + " " + f.name(), f.counts(), f.missing()));
                    if (!f.finished()) faults.add(f.name() + " not finished");
                }
                verdict(helper, faults);
            } finally {
                TownJobs.instantForTests(was);
            }
        });
    }

    // ============================================================ bf12: the bridge to a mine the town has left

    /**
     * [way85] A town begins a bridge to its mine over the river, then moves its mine to its own side: the new mine is not cut
     * off, before a restart or after one. (Half a town's miners stayed at home for days "till the bridge is built": the old
     * mine's.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "bf12_mine_moved")
    public static void bf12_mine_moved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4856000;
        fresh(helper);
        hold(level, x - 130, x + 110, Z - 70, Z + 70);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 130, x + 110, Z - 70, Z + 70, y);
            BridgeStage.river(level, x, x + 8, Z - 70, Z + 70, y);
            Villages.Village v = BridgeStage.town(level, x - 70, Z, y, 7);
            helper.assertTrue(v != null, "a town");
            UUID id = v.id();
            com.jrpetty.mcassistant.village.Ledger.note(id, "mine.site", (x + 60) + "," + Z);
            boolean was = TownJobs.instantNow();
            TownJobs.instantForTests(true);
            try {
                for (int i = 0; i < 3; i++) { MineWay.lookAgainForTests(id); MineWay.tick(level, v); }
                String before = MineWay.status(id);
                boolean cut = MineWay.cutOff(id);
                com.jrpetty.mcassistant.village.Ledger.note(id, "mine.site", (x - 70) + "," + (Z - 50));
                MineWay.lookAgainForTests(id);
                for (int i = 0; i < 2; i++) { MineWay.tick(level, v); MineWay.lookAgainForTests(id); }
                String after = MineWay.status(id);
                boolean still = MineWay.cutOff(id);
                MineWay.forgetForTests(id);
                BridgeKit.forgetForTests();
                for (int i = 0; i < 2; i++) { MineWay.tick(level, v); MineWay.lookAgainForTests(id); }
                Kit.log("[VT] bf12 over the river: " + before + " | moved: " + after + " | after a restart: " + MineWay.status(id));
                helper.assertTrue(cut, "the mine over the river is cut off: " + before);
                helper.assertFalse(still, "the mine moved to the town's own side is not: " + after);
                helper.assertFalse(MineWay.cutOff(id), "nor after a restart: " + MineWay.status(id));
                helper.succeed();
            } finally {
                TownJobs.instantForTests(was);
            }
        });
    }

    // ============================================================ bf13: a bridge in the stone the town has

    /**
     * [way85] A town with no wood, nor any to be had, and no stone either begins to want a bridge to its mine: drawn in planks, it
     * waits. Its stores come by cobblestone: the bridge is drawn over in that, and finished. (One stood waiting on planks for
     * days beside chests full of stone, its miners at home.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "bf13_stone_for_planks")
    public static void bf13_stone_for_planks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4860000;
        fresh(helper);
        hold(level, x - 130, x + 110, Z - 70, Z + 70);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 130, x + 110, Z - 70, Z + 70, y);
            BridgeStage.river(level, x, x + 8, Z - 70, Z + 70, y);
            Villages.Village v = BridgeStage.town(level, x - 70, Z, y, 7);
            helper.assertTrue(v != null, "a town");
            UUID id = v.id();
            for (int k = 0; k < 3; k++) if (level.getBlockEntity(new BlockPos(x - 73 - k, y, Z - 5)) instanceof net.minecraft.world.Container box) box.clearContent();
            for (net.minecraft.world.entity.Entity e : level.getAllEntities())
                if (e instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity f && id.equals(f.ownerId())) f.getInventoryItems().clear();
            Villages.forgetStock();
            com.jrpetty.mcassistant.village.Ledger.note(id, "mine.site", (x + 60) + "," + Z);
            boolean was = TownJobs.instantNow();
            TownJobs.instantForTests(true);
            try {
                for (int i = 0; i < 3; i++) { MineWay.lookAgainForTests(id); MineWay.tick(level, v); }
                String before = MineWay.status(id);
                boolean cut = MineWay.cutOff(id);
                if (level.getBlockEntity(new BlockPos(x - 73, y, Z - 5)) instanceof net.minecraft.world.Container box) {
                    for (int i = 0; i < 20; i++) box.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
                    box.setChanged();
                }
                Villages.forgetStock();
                int visits = 0;
                while (visits++ < 400 && MineWay.cutOff(id)) { MineWay.lookAgainForTests(id); MineWay.tick(level, v); }
                Kit.log("[VT] bf13 with nothing: " + before + " | with stone, after " + visits + " visits: " + MineWay.status(id));
                int stone = 0, planks = 0;
                for (int dx = -4; dx <= 12; dx++) for (int dz = -60; dz <= 60; dz++) for (int dy = -3; dy <= 6; dy++) {
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(new BlockPos(x + dx, y + dy, Z + dz));
                    if (st.is(Blocks.COBBLESTONE) || st.is(Blocks.COBBLESTONE_SLAB) || st.is(Blocks.COBBLESTONE_STAIRS)) stone++;
                    if (st.is(net.minecraft.tags.BlockTags.PLANKS)) planks++;
                }
                helper.assertTrue(cut, "with nothing to build with the mine is cut off: " + before);
                helper.assertFalse(MineWay.cutOff(id), "with stone in the stores the way is open: " + MineWay.status(id));
                helper.assertTrue(stone >= 20 && planks == 0, "a bridge of cobblestone: " + stone + " of it, " + planks + " planks");
                helper.succeed();
            } finally {
                TownJobs.instantForTests(was);
            }
        });
    }

    // ============================================================ bf14: a bank as high as a hill

    /**
     * [bridge85] The east bank a hill thirty over the water: every bridge climbs through it to the top and is walked, without the
     * whole hill dug open to the sky (a mine's bridge of five thousand pieces, four thousand of them the cutting, was never done).
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf14_hill_bank")
    public static void bf14_hill_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4864000;
        fresh(helper);
        hold(level, x - 70, x + 90, Z - 50, Z + 50);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            scene(level, x, y);
            raise(level, x + 9, x + 80, y, 30, Blocks.GRASS_BLOCK, Blocks.DIRT);
            List<String> faults = new java.util.ArrayList<>();
            faults.add(judge(level, "bf14", "road", x, Z - 22));
            faults.add(judge(level, "bf14", "mineway", x, Z));
            int dug = 0;
            for (int dx = 9; dx <= 80; dx++) for (int dz = -10; dz <= 10; dz++) for (int dy = 0; dy < 30; dy++)
                if (level.getBlockState(new BlockPos(x + dx, y + dy, Z + dz)).isAir()) dug++;
            Kit.log("[VT] bf14 dug out of the hill for the mine's way: " + dug);
            if (dug > 1200) faults.add("the hill dug open: " + dug + " blocks");
            verdict(helper, faults);
        });
    }

    // ============================================================ bf15: a street carried to land, not to a rock

    /**
     * [bridge85] A town's street runs into a river nine across: it may be carried over. Another's runs into a lake with a rock one block
     * wide seven out: it stays on its bank (an avenue was bridged out to the rock, and its ramp down off it into the deep).
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf15_rock_in_lake")
    public static void bf15_rock_in_lake(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4868000, far = x + 400;
        fresh(helper);
        hold(level, x - 110, x + 110, Z - 110, Z + 110);
        hold(level, far - 110, far + 110, Z - 110, Z + 110);
        int y = Kit.surface(level, x, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 110, x + 110, Z - 110, Z + 110, y);
            BridgeStage.flat(level, far - 110, far + 110, Z - 110, Z + 110, y);
            int ring = com.jrpetty.mcassistant.village.TownPlan.RING, bank = ring + com.jrpetty.mcassistant.village.TownPlan.STREET;
            BridgeStage.river(level, x + ring, x + bank - 1, Z - 110, Z + 110, y);
            BridgeStage.river(level, far + ring, far + 110, Z - 110, Z + 110, y);
            BridgeStage.box(level, far + bank, far + bank, y - 6, y - 1, Z - 6, Z + 6, Blocks.STONE.defaultBlockState());
            Villages.Village river = BridgeStage.town(level, x, Z, y, 7), lake = BridgeStage.town(level, far, Z, y, 7);
            helper.assertTrue(river != null && lake != null, "two towns");
            List<String> over = com.jrpetty.mcassistant.entity.CityCrossings.planForTests(level, river);
            List<String> out = com.jrpetty.mcassistant.entity.CityCrossings.planForTests(level, lake);
            Kit.log("[VT] bf15 " + com.jrpetty.mcassistant.entity.CityCrossings.eastForTests(level, river, 28));
            Kit.log("[VT] bf15 over the river: " + over + " | out into the lake: " + out);
            List<String> faults = new java.util.ArrayList<>();
            if (over.isEmpty()) faults.add("no street carried over a river");
            if (!out.isEmpty()) faults.add("a street carried to a rock in a lake: " + out);
            verdict(helper, faults);
        });
    }

    // ============================================================ bf10: a bridge's lights hung once there are lights

    /**
     * Two towns' road made a path over a river while their stores held no lantern and no torch: the bridge was laid without its
     * lights (it does not wait on them). The stores come by lanterns: within a day or two the town hangs them, and the deck is
     * lit end to end (a light passed over was never come back to).
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "bf10_lights_kept")
    public static void bf10_lights_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4848000;
        fresh(helper);
        hold(level, x - 40, x + 260, Z - 60, Z + 80);
        int y = Kit.surface(level, x, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 30, x + 250, Z - 50, Z + 74, y);
            int rx = x + 106;
            BridgeStage.river(level, rx, rx + 8, Z - 50, Z + 74, y);
            Villages.Village a = BridgeStage.town(level, x, Z, y, 7), b = BridgeStage.town(level, x + 220, Z + 24, y, 7);
            helper.assertTrue(a != null && b != null, "two towns");
            for (Villages.Village v : new Villages.Village[]{ a, b }) lights(level, v, false);
            BridgeStage.grade(level, a, b, 1, Villages.Age.STONE);
            UUID owner = RoadWorks.firstForTests(a.id(), b.id());
            Villages.Village keeper = Villages.get(owner);
            List<BridgeSurvey.Found> dark = BridgeSurvey.censusForTests(level, owner);
            for (BridgeSurvey.Found f : dark) Kit.log("[VT] bf10 laid in the dark: " + f.line());
            helper.assertTrue(!dark.isEmpty(), "a bridge on the road");
            int unlitBefore = dark.stream().mapToInt(f -> f.counts().unlit).sum();
            // The stores come by lanterns; a day or two on.
            lights(level, keeper, true);
            boolean was = TownJobs.instantNow();
            TownJobs.instantForTests(true);
            try {
                for (int d = 1; d <= 3; d++) {
                    level.setDayTime(level.getDayTime() + 24000L);
                    RoadWorks.tick(level, keeper);
                }
            } finally {
                TownJobs.instantForTests(was);
            }
            List<String> faults = new java.util.ArrayList<>();
            List<BridgeSurvey.Found> lit = BridgeSurvey.censusForTests(level, owner);
            for (BridgeSurvey.Found f : lit) {
                Kit.log("[VT] bf10 days later: " + f.line());
                if (f.counts().unlit > 0 || f.missing() > 0) faults.add("still dark or short: unlit " + f.counts().unlit + ", missing " + f.missing()
                    + " (unlit when laid " + unlitBefore + ")");
            }
            verdict(helper, faults);
        });
    }

    // ============================================================ bf12: a road's own bridge up a high bank, slantwise

    /**
     * Two towns' road made a path by their own gangs out of their stores (the stage's decree: every step laid, the stores paying),
     * the road meeting a river slantwise with its far bank ten over the water and the far town up on the high ground: the
     * bridge finished, its ramp all the way up the bank, and the deck walked onto from the road's own line on both banks.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "bf12_road_high_bank")
    public static void bf12_road_high_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4852000;
        fresh(helper);
        hold(level, x - 40, x + 260, Z - 60, Z + 90);
        int y = Kit.surface(level, x, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 30, x + 250, Z - 50, Z + 84, y);
            int rx = x + 106;
            BridgeStage.river(level, rx, rx + 8, Z - 50, Z + 84, y);
            BridgeStage.box(level, rx + 9, x + 250, y, y + 8, Z - 50, Z + 84, Blocks.DIRT.defaultBlockState());
            BridgeStage.box(level, rx + 9, x + 250, y + 9, y + 9, Z - 50, Z + 84, Blocks.GRASS_BLOCK.defaultBlockState());
            Villages.Village a = BridgeStage.town(level, x, Z, y, 7), b = BridgeStage.town(level, x + 220, Z + 30, y + 10, 7);
            helper.assertTrue(a != null && b != null, "two towns");
            BridgeStage.grade(level, a, b, 1, Villages.Age.STONE);
            UUID owner = RoadWorks.firstForTests(a.id(), b.id());
            List<BridgeSurvey.Found> all = BridgeSurvey.censusForTests(level, owner);
            List<String> faults = new java.util.ArrayList<>();
            if (all.isEmpty()) faults.add("no bridge on the road");
            for (BridgeSurvey.Found f : all) {
                Kit.log("[VT] bf12 " + f.line());
                faults.add(fault(f.kind() + " " + f.name(), f.counts(), f.missing()));
                if (!f.finished()) faults.add(f.name() + " not finished");
            }
            faults.add(RoadWorks.halfForTests(a.id(), b.id())[0] == 1 && RoadWorks.halfForTests(b.id(), a.id())[0] == 1 ? ""
                : "both halves a path: " + java.util.Arrays.toString(RoadWorks.halfForTests(a.id(), b.id())) + " "
                + java.util.Arrays.toString(RoadWorks.halfForTests(b.id(), a.id())));
            verdict(helper, faults);
        });
    }

    /**
     * [watch87] Foxford's hill: a stair up a bank, and another drawn square across it, whose blocks and cutting would shut the
     * first: it is not cut. One up the same bank thirty blocks along is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bf16_stair_across")
    public static void bf16_stair_across(GameTestHelper helper) {
        fresh(helper);
        ServerLevel level = helper.getLevel();
        int x = 4857000, y = 80;
        hold(level, x - 30, x + 60, Z - 60, Z + 60);
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 30, x + 60, Z - 60, Z + 60, y);
            BridgeStage.box(level, x, x + 60, y, y + 6, Z - 3, Z + 60, Blocks.STONE.defaultBlockState());
            BlockPos west = Kit.surface(level, x - 1, Z), south = Kit.surface(level, x + 3, Z - 4), far = Kit.surface(level, x + 33, Z - 4);
            UUID id = UUID.nameUUIDFromBytes("bf16".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Boolean across = MineWay.blocksForTests(level, id, west, net.minecraft.core.Direction.EAST, south, net.minecraft.core.Direction.SOUTH);
            Boolean along = MineWay.blocksForTests(level, id, west, net.minecraft.core.Direction.EAST, far, net.minecraft.core.Direction.SOUTH);
            Kit.log("[VT] bf16 from " + west.toShortString() + ": across it at " + south.toShortString() + " " + across + ", along at " + far.toShortString() + " " + along);
            helper.assertTrue(Boolean.TRUE.equals(across), "the stair across it is refused: " + across);
            helper.assertTrue(Boolean.FALSE.equals(along), "one well along is cut: " + along);
            helper.succeed();
        });
    }

    // ============================================================ bf17: something stood in the way to the mine

    /**
     * [open98] A town's bridge to its mine is down and open, and a post is stood across its deck (a lamp in the middle of the one
     * lane shut Foxford's miners off for weeks, "no way on foot to the mine" at every start). The town finds the way it could
     * walk but for that, sends a hand, takes the post out and nothing else, and the mine is reached on foot again. Nor may a lamp
     * be stood there in the first place.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "bf17_post_in_the_way")
    public static void bf17_post_in_the_way(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 4858500;
        fresh(helper);
        hold(level, x - 130, x + 110, Z - 70, Z + 70);
        int y = Kit.surface(level, x - 50, Z).getY();
        helper.runAtTickTime(5, () -> {
            BridgeStage.flat(level, x - 130, x + 110, Z - 70, Z + 70, y);
            BridgeStage.river(level, x, x + 8, Z - 70, Z + 70, y);
            Villages.Village v = BridgeStage.town(level, x - 70, Z, y, 7);
            helper.assertTrue(v != null, "a town");
            UUID id = v.id();
            if (level.getBlockEntity(new BlockPos(x - 73, y, Z - 5)) instanceof Container box) {
                for (int i = 0; i < 20; i++) box.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
                box.setChanged();
            }
            Villages.forgetStock();
            com.jrpetty.mcassistant.village.Ledger.note(id, "mine.site", (x + 60) + "," + Z);
            boolean was = TownJobs.instantNow();
            TownJobs.instantForTests(true);
            try {
                int visits = 0;
                do { MineWay.lookAgainForTests(id); MineWay.tick(level, v); } while (++visits < 900 && (MineWay.cutOff(id) || MineWay.plansForTests(id) != 0));
                String before = MineWay.status(id);
                // The deck over the middle of the river: every place on it a folk can stand.
                List<BlockPos> lane = new ArrayList<>();
                for (int dz = -60; dz <= 60; dz++) for (int dy = 0; dy <= 6; dy++) {
                    BlockPos p = new BlockPos(x + 4, y + dy, Z + dz);
                    if (Footways.passable(level, p) && Footways.passable(level, p.above()) && Footways.floor(level, p.below())
                        && level.getFluidState(p.below()).isEmpty() && level.getFluidState(p).isEmpty()) { lane.add(p); break; }
                }
                helper.assertTrue(!lane.isEmpty(), "a deck over the river: " + before);
                boolean lamp = false;
                for (BlockPos p : lane) lamp |= TownBlocks.allows(level, v, p, TownBlocks.Why.LAMP);
                for (BlockPos p : lane) level.setBlock(p, Blocks.OAK_FENCE.defaultBlockState(), 3);
                MineWay.lookAgainForTests(id);
                int[] found = null;
                int looks = 0;
                while (looks++ < 200) {
                    MineWay.lookAgainForTests(id);
                    MineWay.tick(level, v);
                    found = MineWay.clearingForTests(id);
                    if (found != null && found[1] == 0) break;
                }
                int left = 0;
                for (BlockPos p : lane) if (level.getBlockState(p).is(Blocks.OAK_FENCE)) left++;
                Kit.log("[VT] bf17 the bridge after " + visits + " visits: " + before + "; " + lane.size() + " across the deck, " + left + " posts left after " + looks + " looks: "
                    + java.util.Arrays.toString(found) + ", " + MineWay.status(id));
                helper.assertFalse(lamp, "no lamp is stood in the way over a bridge");
                helper.assertTrue(found != null && found[2] == 1, "one post out of the way, and nothing else: " + java.util.Arrays.toString(found));
                helper.assertTrue(left == lane.size() - 1, "one of the " + lane.size() + " posts gone: " + left);
                helper.assertTrue(MineWay.onFoot(id) && !MineWay.cutOff(id), "the mine is reached on foot: " + MineWay.status(id));
                helper.succeed();
            } finally {
                TownJobs.instantForTests(was);
            }
        });
    }

    /** The town's chests' lanterns and torches taken out, or a stack of lanterns put in. */
    private static void lights(ServerLevel level, Villages.Village v, boolean give) {
        BlockPos heart = v.centre();
        for (int k = 0; k < 3; k++) {
            BlockPos c = new BlockPos(heart.getX() - 3 - k, heart.getY(), heart.getZ() - 5);
            for (int dy = -2; dy <= 2; dy++) {
                if (!(level.getBlockEntity(c.above(dy)) instanceof Container box)) continue;
                for (int i = 0; i < box.getContainerSize(); i++) {
                    ItemStack s = box.getItem(i);
                    if (!give && (s.is(Items.LANTERN) || s.is(Items.TORCH))) box.setItem(i, ItemStack.EMPTY);
                }
                if (give && k == 0) {
                    for (int i = 0; i < box.getContainerSize(); i++) if (box.getItem(i).isEmpty()) { box.setItem(i, new ItemStack(Items.LANTERN, 32)); break; }
                }
                box.setChanged();
            }
        }
        Villages.forgetStock();
    }
}
