package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.entity.MineDemand;
import com.jrpetty.mcassistant.entity.MineGround;
import com.jrpetty.mcassistant.entity.MineSites;
import com.jrpetty.mcassistant.entity.MineWorks;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.goal.WorksGoal;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [0.380.0] A town's shaft that never got down. A taiga town's stood at nothing for good, its way in four blocks inside a bank;
 * a sixty-day town's at seven steps for fifty days, beside a lake, one miner at its foot with water in the cell before it and
 * nothing to stop it with. No shaft, no stone, no iron: both towns stood still with it. x band 3,930,000 to 3,960,000, z 90000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class MineStuckGameTests {

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) level.setBlock(p.set(x, y, z), b.defaultBlockState(), 2);
    }

    /** A miner's town, its mine to sit on ground the test lays round the site (from this height down), the works as the town lays them out. */
    private static MineWorksGameTests.Rig ground(GameTestHelper helper, int x, int top, java.util.function.BiConsumer<ServerLevel, int[]> lay) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> miners = MineSiteGameTests.town(level, x, 190, 1, StationTask.MINE);
        VillageFolkEntity m = miners.get(0);
        UUID v = m.ownerId();
        BlockPos heart = m.villageCentre();
        MineWorks.forgetForTests(v);
        int sx = heart.getX() + 136, sz = heart.getZ();
        MineWorksGameTests.stone(level, sx - 26, top - 24, sz - 14, sx + 10, top - 1, sz + 14);
        lay.accept(level, new int[]{ sx, sz });
        Ledger.note(v, "mine.site", sx + "," + sz);
        MineGround.reserve(level, v, heart, new BlockPos(sx, 0, sz), false);
        MineDemand.stockForTests(v, MineWorksGameTests.plenty());
        level.setDayTime(1000);
        WorksGoal.resetCountsForTests();
        return new MineWorksGameTests.Rig(level, miners, v, heart, sx, sz);
    }

    /** The way in under a bank five high: the miner cuts it down from the top of the bank, walks in by it, and sinks the shaft. */
    @GameTest(template = "empty", timeoutTicks = 9000, batch = "ms01_way_in_under_a_bank")
    public static void ms01_way_in_under_a_bank(GameTestHelper helper) {
        final int top = 100;
        MineWorksGameTests.Rig r = ground(helper, 3_973_000, top, (level, s) -> fill(level, s[0] - 26, top, s[1] - 14, s[0] - 4, top + 4, s[1] + 14, Blocks.DIRT));
        ServerLevel level = r.level();
        VillageFolkEntity m = r.miners().get(0);
        MineWorksGameTests.kit(m, Items.STONE_PICKAXE);
        m.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(new BlockPos(r.sx(), top, r.sz()), 8, 16), "Mine");
        m.teleportTo(r.sx() - 15.5, top + 5, r.sz() + 4.5);
        BlockPos mouth = MineWorks.mouthForTests(level, r.v());
        Kit.log("[VT] ms01 the shaft at " + r.sx() + ", " + r.sz() + "; the way in comes out at " + mouth);
        helper.assertTrue(mouth != null && mouth.getY() == top + 5 && level.getBlockState(mouth).isAir() && !level.getBlockState(mouth.below()).isAir(),
            "the way in comes out on the ground on top of the bank: " + mouth);
        MineWorksGameTests.fast(level);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            MineWorksGameTests.keepAtIt(r, m);
            int sunk = MineWorks.shaftForTests(level, r.v())[0];
            if (sunk < 8 && tick[0] < 8500) return false;
            int[] c = WorksGoal.countsForTests();
            Kit.log("[VT] ms01 sunk " + sunk + " steps in " + tick[0] + " ticks, broken " + c[0] + ", put on the way when stuck " + c[3] + ", gave up "
                + WorksGoal.GAVE_UP + " | " + String.join(" | ", MineWorks.eventsForTests()));
            helper.assertTrue(sunk >= 8, "the shaft sunk from the top of the bank: " + sunk + " steps");
            helper.assertTrue(c[3] == 0, "walked all the way, never put there: " + c[3] + " " + WorksGoal.hopsForTests());
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /** A shaft beside a lake, in gravel, the miner with nothing in its pack: the water stopped with what the shaft is cut in. */
    @GameTest(template = "empty", timeoutTicks = 14000, batch = "ms02_beside_a_lake")
    public static void ms02_beside_a_lake(GameTestHelper helper) {
        final int top = 100;
        MineWorksGameTests.Rig r = ground(helper, 3940000, top, (level, s) -> {
            fill(level, s[0] - 3, top - 12, s[1] - 3, s[0] + 6, top - 3, s[1] + 8, Blocks.GRAVEL);
            fill(level, s[0] + 4, top - 10, s[1] - 4, s[0] + 9, top - 3, s[1] + 12, Blocks.WATER);
            fill(level, s[0] - 3, top - 5, s[1] + 2, s[0] + 3, top - 4, s[1] + 9, Blocks.WATER);         // and in under the second flight
            fill(level, s[0] + 4, top - 2, s[1] - 4, s[0] + 9, top - 1, s[1] + 12, Blocks.AIR);
        });
        ServerLevel level = r.level();
        VillageFolkEntity m = r.miners().get(0);
        MineWorksGameTests.kit(m, Items.STONE_PICKAXE);
        m.removeMatching(s -> s.is(Items.COBBLESTONE), 999);
        m.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(new BlockPos(r.sx(), top, r.sz()), 8, 16), "Mine");
        m.teleportTo(r.sx() - 6.5, top, r.sz() - 1.5);
        MineWorksGameTests.fast(level);
        final int[] tick = { 0 }, last = { -1 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            MineWorksGameTests.keepAtIt(r, m);
            int sunk = MineWorks.shaftForTests(level, r.v())[0];
            // Its pack emptied of anything to stop water with at every piece (a shift taken on with what the stores left it).
            if (sunk != last[0]) {
                last[0] = sunk;
                m.removeMatching(s -> s.getItem() instanceof net.minecraft.world.item.BlockItem && !s.is(Items.TORCH), 999);
            }
            if (sunk < 12 && tick[0] < 13500) return false;
            int[] c = WorksGoal.countsForTests();
            Kit.log("[VT] ms02 sunk " + sunk + " steps in " + tick[0] + " ticks, broken " + c[0] + ", sealed " + c[1] + ", taken out of the wall " + WorksGoal.PLUGS
                + ", gave up " + WorksGoal.GAVE_UP + ", hops " + c[3] + " | " + String.join(" | ", MineWorks.eventsForTests()));
            helper.assertTrue(sunk >= 12, "the shaft sunk past the water: " + sunk + " steps");
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /** A shaft that has not gone down in two days, no level open, is given up for other ground; one that goes down is not. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ms03_stood_still")
    public static void ms03_stood_still(GameTestHelper helper) {
        MineWorksGameTests.Rig r = MineWorksGameTests.rig(helper, 3950000, 1);
        ServerLevel level = r.level();
        Villages.Village v = Villages.get(r.v());
        MineWorksGameTests.tower(r, MineWorksGameTests.TOP - 20);
        MineWorks.tick(level, v);
        long now = level.getGameTime();
        // Not a level open yet: its miners are for the shaft before anything (MineHands).
        com.jrpetty.mcassistant.entity.MineHands.forgetForTests();
        boolean first = com.jrpetty.mcassistant.entity.MineHands.kept(level, r.v());
        com.jrpetty.mcassistant.entity.MineHands.forgetForTests();
        // Nobody at it, however long it stands: the shaft is kept (a town with its one miner busy elsewhere).
        MineWorks.atIt(r.v(), now - 90_000L);
        MineWorks.stallForTests(level, r.v(), 600L, 11_900L);
        MineWorks.tick(level, v);
        String idle = MineSites.pending(r.v());
        // Worked at for half a day: kept.
        MineWorks.atIt(r.v(), now);
        MineWorks.stallForTests(level, r.v(), 600L, 5_000L);
        MineWorks.tick(level, v);
        String half = MineSites.pending(r.v());
        // A day's work, but it went down: kept.
        MineWorks.stallForTests(level, r.v(), 600L, 11_900L);
        MineWorks.sinkForTests(level, r.v(), 4, r.miners().get(0));
        MineWorks.tick(level, v);
        String moved = MineSites.pending(r.v());
        // A day's work and not a step: other ground wanted.
        MineWorks.stallForTests(level, r.v(), 600L, 11_900L);
        MineWorks.tick(level, v);
        String stood = MineSites.pending(r.v());
        Kit.log("[VT] ms03 nobody at it: " + idle + "; half a day's work: " + half + "; a day's, gone down: " + moved + "; a day's, standing: " + stood);
        helper.assertTrue(first, "a shaft with no level open has its miners first");
        helper.assertTrue(idle == null, "a shaft nobody has worked at is kept: " + idle);
        helper.assertTrue(half == null, "half a day is not enough: " + half);
        helper.assertTrue(moved == null, "a shaft going down is kept: " + moved);
        helper.assertTrue(stood != null, "a day's work and not a step: a new mine wanted");
        MineSiteGameTests.standDown(level);
        helper.succeed();
    }

    /**
     * [0.380.0] ms04: a rocky bank across a river against plain ground on the town's own side. The mine goes where it can be walked
     * to, unless the bank is so much the better that it is worth the bridges; and with no river, to the bank.
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "ms04_this_side_of_the_river")
    public static void ms04_this_side_of_the_river(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 3_966_000, z = 96_000;
        Kit.hold(level, x, z, 120);
        Kit.prepare(level, x, z, 120);
        BlockPos heart = Kit.surface(level, x, z), bank = Kit.surface(level, x + 60, z), plain = Kit.surface(level, x - 60, z);
        List<BlockPos> both = List.of(bank, plain);
        BlockPos dry = com.jrpetty.mcassistant.entity.TownMine.pickForTests(level, heart, both, 200.0, 0.0);
        for (int dz = -118; dz <= 118; dz++) for (int dx = 28; dx <= 34; dx++) {
            level.setBlock(Kit.surface(level, x + dx, z + dz).below(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        }
        BlockPos river = com.jrpetty.mcassistant.entity.TownMine.pickForTests(level, heart, both, 200.0, 0.0);
        BlockPos rich = com.jrpetty.mcassistant.entity.TownMine.pickForTests(level, heart, both, 400.0, 0.0);
        // A far bank with room for forty of the mine's places, every one better ground than the one place on this side.
        List<BlockPos> many = new java.util.ArrayList<>();
        double[] sits = new double[41];
        for (int i = 0; i < 40; i++) {
            many.add(Kit.surface(level, x + 60 + 3 * (i % 8), z - 20 + 8 * (i / 8)));
            sits[i] = 150.0 + i;
        }
        many.add(plain);
        BlockPos crowd = com.jrpetty.mcassistant.entity.TownMine.pickForTests(level, heart, many, sits);
        // A bank five high right round the heart, which every way out has to climb: the river still counts.
        for (int d = -12; d <= 12; d++) for (int h = 0; h < 5; h++) for (int[] c : new int[][]{ { d, -12 }, { d, 12 }, { -12, d }, { 12, d } }) {
            level.setBlock(new BlockPos(x + c[0], heart.getY() + h, z + c[1]), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
        }
        BlockPos banked = com.jrpetty.mcassistant.entity.TownMine.pickForTests(level, heart, both, 200.0, 0.0);
        Kit.log("[VT] ms04 no river " + dry + "; a river " + river + "; the far bank richer still " + rich + "; forty places over there " + crowd
            + "; a bank round the town " + banked);
        helper.assertTrue(bank.equals(dry), "no river: the better ground, " + dry);
        helper.assertTrue(plain.equals(river), "a river: the ground that can be walked to, " + river);
        helper.assertTrue(bank.equals(rich), "much the better ground is worth a bridge, " + rich);
        helper.assertTrue(plain.equals(crowd), "however many places the far bank has, " + crowd);
        helper.assertTrue(plain.equals(banked), "a bank to climb whichever way it goes is no reason to cross a river, " + banked);
        helper.succeed();
    }

    /**
     * [0.384.0] ms05: a wood over the shaft. The trees come down whole, trunk and crown; a trunk left bare by an earlier clearing goes
     * too; a post somebody built stays. Then the way in is cut and the shaft goes down.
     */
    @GameTest(template = "empty", timeoutTicks = 9000, batch = "ms05_a_wood_over_the_shaft")
    public static void ms05_a_wood_over_the_shaft(GameTestHelper helper) {
        final int top = 100;
        MineWorksGameTests.Rig r = ground(helper, 3_980_000, top, (level, s) -> {
            fill(level, s[0] - 26, top, s[1] - 14, s[0] - 4, top + 4, s[1] + 14, Blocks.DIRT);
            fill(level, s[0] - 9, top + 13, s[1] - 4, s[0] - 5, top + 15, s[1], Blocks.BIRCH_LEAVES);          // a birch, nine high, in the way in
            fill(level, s[0] - 7, top + 5, s[1] - 2, s[0] - 7, top + 13, s[1] - 2, Blocks.BIRCH_LOG);
            fill(level, s[0] - 8, top + 5, s[1] - 3, s[0] - 8, top + 7, s[1] - 3, Blocks.OAK_LOG);            // a bare trunk beside it
            fill(level, s[0] + 6, top - 1, s[1] + 6, s[0] + 6, top - 1, s[1] + 6, Blocks.DIRT);               // a lamp post on the far side
            fill(level, s[0] + 6, top, s[1] + 6, s[0] + 6, top + 2, s[1] + 6, Blocks.OAK_LOG);
            fill(level, s[0] + 6, top + 3, s[1] + 6, s[0] + 6, top + 3, s[1] + 6, Blocks.LANTERN);
        });
        ServerLevel level = r.level();
        VillageFolkEntity m = r.miners().get(0);
        MineWorksGameTests.kit(m, Items.STONE_PICKAXE);
        m.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(new BlockPos(r.sx(), top, r.sz()), 8, 16), "Mine");
        m.teleportTo(r.sx() - 15.5, top + 5, r.sz() + 4.5);
        BlockPos mouth = MineWorks.mouthForTests(level, r.v());
        BlockPos birch = new BlockPos(r.sx() - 7, top + 5, r.sz() - 2), oak = new BlockPos(r.sx() - 8, top + 5, r.sz() - 3);
        BlockPos post = new BlockPos(r.sx() + 6, top, r.sz() + 6);
        MineWorks.tick(level, Villages.get(r.v()));
        MineWorks.tick(level, Villages.get(r.v()));
        int trunk = 0, leaves = 0, posts = 0;
        for (int y = 0; y < 9; y++) if (level.getBlockState(birch.above(y)).is(Blocks.BIRCH_LOG)) trunk++;
        for (int y = 0; y < 3; y++) if (level.getBlockState(oak.above(y)).is(Blocks.OAK_LOG)) trunk++;
        for (int y = 0; y < 3; y++) if (level.getBlockState(post.above(y)).is(Blocks.OAK_LOG)) posts++;
        for (BlockPos q : BlockPos.betweenClosed(birch.offset(0, 0, -2), birch.offset(2, 12, 2))) if (level.getBlockState(q).is(Blocks.BIRCH_LEAVES)) leaves++;
        Kit.log("[VT] ms05 the way in comes out at " + mouth + "; trunk left " + trunk + ", leaves left " + leaves + ", the lamp post " + posts + " of 3");
        helper.assertTrue(trunk == 0, "the trees over the shaft came down whole: " + trunk + " of the trunks left");
        helper.assertTrue(leaves == 0, "and their crowns: " + leaves);
        helper.assertTrue(posts == 3, "the lamp post is no tree: " + posts + " of 3");
        MineWorksGameTests.fast(level);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            MineWorksGameTests.keepAtIt(r, m);
            int sunk = MineWorks.shaftForTests(level, r.v())[0];
            if (sunk < 4 && tick[0] < 8500) return false;
            Kit.log("[VT] ms05 sunk " + sunk + " steps in " + tick[0] + " ticks | " + String.join(" | ", MineWorks.eventsForTests()));
            helper.assertTrue(sunk >= 4, "the shaft sunk where the wood stood: " + sunk + " steps");
            MineWorksGameTests.done(helper);
            return true;
        });
    }

    /**
     * [home453] The way to the mine and a house off to the side of it: the miner is left to the town's map, not led back to the pithead it has just
     * come from; the square and the pithead themselves are led to as ever, and with no map the stop nearest the house.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void ms06_home_from_the_mine(GameTestHelper helper) {
        java.util.List<int[]> line = new java.util.ArrayList<>();
        for (int i = 0; i <= 100; i++) line.add(new int[]{ -i * 3, -i * 2 });                                   // the heart at 0, 0; the pit at -300, -200
        int pit = com.jrpetty.mcassistant.entity.MineWay.endForTests(line, 50, -298, -204, true);
        int square = com.jrpetty.mcassistant.entity.MineWay.endForTests(line, 50, 20, 10, true);
        int house = com.jrpetty.mcassistant.entity.MineWay.endForTests(line, 97, -190, -60, true);              // nearer the pit than the heart
        int unmapped = com.jrpetty.mcassistant.entity.MineWay.endForTests(line, 97, -190, -60, false);
        int there = com.jrpetty.mcassistant.entity.MineWay.endForTests(line, 98, -298, -204, true);
        Kit.log("[VT] ms06 to the pit " + pit + ", the square " + square + ", a house off the way " + house + ", with no map " + unmapped + ", nearly there " + there);
        helper.assertTrue(pit == 100 && square == 0, "the two ends led to: " + pit + ", " + square);
        helper.assertTrue(house == -1, "home left to the town's map: " + house);
        helper.assertTrue(unmapped > 30 && unmapped < 80, "with no map, to the stop nearest the house: " + unmapped);
        helper.assertTrue(there == -1, "nearly there: " + there);
        helper.succeed();
    }
}
