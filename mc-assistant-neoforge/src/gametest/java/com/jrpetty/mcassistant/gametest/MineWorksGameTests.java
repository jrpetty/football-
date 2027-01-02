package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Job;
import com.jrpetty.mcassistant.entity.MineDemand;
import com.jrpetty.mcassistant.entity.MineGround;
import com.jrpetty.mcassistant.entity.MineWorks;
import com.jrpetty.mcassistant.entity.Social;
import com.jrpetty.mcassistant.entity.TownDigs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkZone;
import com.jrpetty.mcassistant.entity.goal.WorksGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [mine8] The town's mine as a mine (MineWorks): the main shaft and the pithead, the levels shared out by what the town is
 * short of, a drift driven straight with its branches and turns, two miners on one level, water and lava stopped, the work
 * kept inside the mine's ground, and the whole kept over a save and a load. The rock is laid by the test (the test world is
 * flat turf over bedrock): a pillar round the shaft and a bed of rock at the level worked. x band 3,800,000 to 3,900,000,
 * z 90000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class MineWorksGameTests {

    private static final int Z = 90000;
    /** The shaft's first landing: high enough for all five levels to be planned. */
    static final int TOP = 100;

    record Rig(ServerLevel level, List<VillageFolkEntity> miners, UUID v, BlockPos heart, int sx, int sz) {}

    /** A town of miners on the flat; its mine's site set out past its ground, the ground set aside, the works laid out. */
    static Rig rig(GameTestHelper helper, int x, int n) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> miners = MineSiteGameTests.town(level, x, 190, n, StationTask.MINE);
        helper.assertTrue(miners.size() == n, "the miners");
        UUID v = miners.get(0).ownerId();
        BlockPos heart = miners.get(0).villageCentre();
        MineWorks.forgetForTests(v);
        int sx = heart.getX() + 136, sz = heart.getZ();
        Ledger.note(v, "mine.site", sx + "," + sz);
        MineGround.reserve(level, v, heart, new BlockPos(sx, 0, sz), false);
        MineWorks.layOutForTests(level, v, TOP);
        level.setDayTime(1000);
        WorksGoal.resetCountsForTests();
        MineWorks.JOINS = 0;
        // [organic3] The pithead's makings in the stores (the test's setting up): the headframe's logs, the rails' fences,
        // the lift's lining, bars, levers, buttons, chain, cap and lanterns, all paid for out of them as a town's are.
        Villages.Village town = Villages.get(v);
        if (town != null) {
            Object[][] want = { { Items.SPRUCE_LOG, 64 }, { Items.SPRUCE_PLANKS, 64 }, { Items.SPRUCE_FENCE, 64 }, { Items.SPRUCE_TRAPDOOR, 8 },
                { Items.LANTERN, 64 }, { Items.STONE_BRICKS, 256 }, { Items.COBBLESTONE, 256 }, { Items.GRAVEL, 64 }, { Items.IRON_BARS, 64 },
                { Items.LEVER, 16 }, { Items.STONE_BUTTON, 16 }, { Items.CHAIN, 16 } };
            for (Object[] w : want) {
                Item it = (Item) w[0];
                for (int left = (Integer) w[1]; left > 0; left -= 64) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, town, new ItemStack(it, Math.min(64, left)));
            }
        }
        return new Rig(level, miners, v, heart, sx, sz);
    }

    static void stone(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1) {
        BlockState st = Blocks.STONE.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) level.setBlock(p.set(x, y, z), st, 2);
    }

    /** The pillar of rock the shaft is cut in, from here up to the top. */
    static void tower(Rig r, int bottom) {
        stone(r.level, r.sx - 6, bottom, r.sz - 6, r.sx + 6, TOP - 1, r.sz + 6);
    }

    /** A bed of rock at a level (two under its floor to three over), with veins of this ore in it. */
    static void bed(Rig r, int y, int half, Block ore, int veins, long seed) {
        stone(r.level, r.sx - half, y - 2, r.sz - half, r.sx + half, y + 3, r.sz + half);
        RandomSource rnd = RandomSource.create(seed);
        for (int i = 0; i < veins; i++) {
            int x = r.sx + rnd.nextInt(2 * half - 4) - half + 2, z = r.sz + rnd.nextInt(2 * half - 4) - half + 2;
            int yy = y - 1 + rnd.nextInt(4);
            for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) for (int c = 0; c < 2; c++)
                if (rnd.nextInt(3) > 0 && yy + c <= y + 2) r.level.setBlock(new BlockPos(x + a, yy + c, z + b), ore.defaultBlockState(), 2);
        }
    }

    static void kit(VillageFolkEntity m, Item pick) {
        m.removeMatching(st -> st.is(net.minecraft.tags.ItemTags.PICKAXES), 64);
        if (m.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) m.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        m.insertItem(new ItemStack(pick));
        m.insertItem(new ItemStack(Items.TORCH, 64));
        m.insertItem(new ItemStack(Items.COBBLESTONE, 64));
        m.insertItem(new ItemStack(Items.BREAD, 16));
    }

    static void zone(Rig r, VillageFolkEntity m, int depth) {
        m.assignPlot(WorkZone.around(new BlockPos(r.sx, TOP, r.sz), 8, depth), "Mine");
    }

    /** The miner kept at it: daylight, and a shift in the works whenever it has nothing in hand. */
    static void keepAtIt(Rig r, VillageFolkEntity m) {
        if (r.level.getDayTime() % 24000L > 10000L) r.level.setDayTime(1000);
        // Its spoil banked for it: the test's rock stands in the air, with no walk home to the stores from it.
        int spoil = m.countMatching(s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.DIRT) || s.is(Items.GRAVEL));
        if (spoil > 96) m.removeMatching(s -> s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.DIRT) || s.is(Items.GRAVEL) || s.is(Items.COBBLESTONE), spoil - 64);
        if (m.peekJob() == null) m.enqueue(Job.mine(m.workZone() != null ? m.workZone().depth() : 16, MineWorks.ARG));
    }

    static Map<MineDemand.Ore, Integer> plenty() {
        Map<MineDemand.Ore, Integer> m = new EnumMap<>(MineDemand.Ore.class);
        for (MineDemand.Ore o : MineDemand.Ore.values()) m.put(o, 9999);
        return m;
    }

    static void fast(ServerLevel level) {
        level.getServer().tickRateManager().setTickRate(60.0F);
    }

    /** Passed: in the test's own tick (a pass called from a server tick listener is never reported, and the run stalls). */
    static void done(GameTestHelper helper) {
        MineSiteGameTests.standDown(helper.getLevel());
        helper.runAfterDelay(1, helper::succeed);
    }

    /**
     * The main shaft sunk by a miner from the pithead: its steps open three high and dressed as stairs, the landings level,
     * one turn of it a quarter of the way to the iron; water and lava met in its walls stopped with cobblestone; then the
     * headframe over it and the railings round its open top. The five levels planned at the ores' depths.
     */
    @GameTest(template = "empty", timeoutTicks = 14000, batch = "mw01_shaft")
    public static void mw01_shaft(GameTestHelper helper) {
        Rig r = rig(helper, 3802000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        MineDemand.stockForTests(r.v, plenty());
        List<String> plan = MineWorks.planForTests(level, r.v);
        Kit.log("[VT] mw01 the levels planned from Y" + TOP + ": " + plan);
        helper.assertTrue(plan.size() == 5, "five levels at the ores' depths: " + plan);
        tower(r, TOP - 20);
        // Water and lava behind the walls of the steps of the second and third sides.
        BlockPos water = MineWorks.stepForTests(level, r.v, 6).get(1).east().above();
        BlockPos lava = MineWorks.stepForTests(level, r.v, 10).get(1).south().above();
        level.setBlock(water, Blocks.WATER.defaultBlockState(), 2);
        level.setBlock(lava, Blocks.LAVA.defaultBlockState(), 2);
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 16);
        m.teleportTo(r.sx - 5.5, TOP, r.sz - 1.5);
        fast(level);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            int sunk = MineWorks.shaftForTests(level, r.v)[0];
            if (sunk < 16 && tick[0] < 13000) return false;
            Villages.Village vil = Villages.get(r.v);
            MineWorks.tick(level, vil);
            int open = 0, cells = 0, stairs = 0, slices = 0;
            for (int i = 0; i < 16; i++) {
                List<BlockPos> step = MineWorks.stepForTests(level, r.v, i);
                for (BlockPos c : step) {
                    cells++;
                    if (clear(level, c) && clear(level, c.above()) && clear(level, c.above(2))) open++;
                    if (i % 4 != 0) {
                        slices++;
                        if (level.getBlockState(c.below()).getBlock() instanceof StairBlock) stairs++;
                    }
                }
            }
            int[] s = MineWorks.shaftForTests(level, r.v);
            boolean head = level.getBlockState(new BlockPos(r.sx - 1, TOP, r.sz - 1)).is(BlockTags.LOGS)
                && level.getBlockState(new BlockPos(r.sx, TOP + 3, r.sz)).is(Blocks.LANTERN);
            int fences = 0;
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++)
                if (level.getBlockState(new BlockPos(r.sx + dx, TOP, r.sz + dz)).is(BlockTags.FENCES)) fences++;
            boolean entry = !level.getBlockState(new BlockPos(r.sx - 2, TOP, r.sz - 2)).is(BlockTags.FENCES);
            BlockState w = level.getBlockState(water), l = level.getBlockState(lava);
            int[] counts = WorksGoal.countsForTests();
            Kit.log("[VT] mw01 sunk " + s[0] + " steps in " + tick[0] + " ticks (Y" + TOP + " to " + (TOP - 12) + "): " + open + " of " + cells
                + " cells open three high, " + stairs + " of " + slices + " steps laid as stairs; headframe " + head + ", " + fences + " fences round the top, the way in clear "
                + entry + "; water now " + w.getBlock() + ", lava now " + l.getBlock() + "; broken " + counts[0] + ", sealed " + counts[1] + ", put on the way when stuck " + counts[3]
                + " | " + String.join(" | ", MineWorks.report(level, r.v)));
            helper.assertTrue(s[0] >= 16, "the shaft sunk a whole turn: " + s[0]);
            helper.assertTrue(open == cells, "every step open three high: " + open + "/" + cells);
            helper.assertTrue(stairs >= slices - 2, "the steps laid as stairs: " + stairs + "/" + slices);
            helper.assertTrue(head && fences >= 4 && entry, "the headframe over it, the railings round the open top, the way in clear");
            helper.assertTrue(w.getFluidState().isEmpty() && l.getFluidState().isEmpty() && counts[1] >= 2, "water and lava stopped with cobblestone");
            done(helper);
            return true;
        });
    }

    /** A level laid ready in the test's rock: the shaft sunk to it and its landing cut (by the test, for nothing). */
    static int level(Rig r, int id, Block ore, int veins, VillageFolkEntity dresser) {
        int y = MineWorks.levelY(r.level, r.v, id);
        tower(r, y - 3);
        bed(r, y, 36, ore, veins, 4242L + id);
        int corner = 4 * ((TOP - y) / 3);
        MineWorks.sinkForTests(r.level, r.v, corner + 1, dresser);
        MineWorks.roomForTests(r.level, r.v, id);
        return y;
    }

    /** Nothing to bump into here (air, a torch on the wall). */
    static boolean clear(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty();
    }

    static int carried(VillageFolkEntity m, java.util.function.Predicate<ItemStack> what) {
        return m.countCarried(what);
    }

    /** A town short of one ore (the rest in plenty) sends its miner to the level where that ore lies, and it is dug. */
    static void shortOf(GameTestHelper helper, int x, MineDemand.Ore ore, Villages.Age age, Item pick, int wantLevel, Block oreBlock,
                        java.util.function.Predicate<ItemStack> got, String tag) {
        Rig r = rig(helper, x, 3);
        ServerLevel level = r.level;
        Villages.ageForTests(r.v, age);
        Map<MineDemand.Ore, Integer> stock = plenty();
        stock.put(ore, 0);
        MineDemand.stockForTests(r.v, stock);
        for (VillageFolkEntity m : r.miners) { kit(m, pick); zone(r, m, -50); }
        int[] lv = new int[3];
        for (int i = 0; i < 3; i++) lv[i] = MineWorks.levelForTests(level, r.miners.get(i));
        int on = 0;
        for (int l : lv) if (l == wantLevel) on++;
        boolean told = false;
        for (Villages.News n : Villages.news(r.v)) if (n.text().contains("turned") && n.text().contains(ore.word)) told = true;
        Kit.log("[VT] " + tag + " " + age + ", short of " + ore.word + " only: the three miners sent to levels " + lv[0] + ", " + lv[1] + ", " + lv[2]
            + " (the " + ore.word + "'s is " + wantLevel + "); the news says so " + told);
        helper.assertTrue(on >= 1 && on < 3, "one or two of the three to the " + ore.word + ", the rest where the age sends them: " + on);
        helper.assertTrue(told, "the town's news tells of it");
        // The ore dug: one miner, its level laid ready in rock with veins of the ore, the miner set down on the landing.
        VillageFolkEntity m = null;
        for (int i = 0; i < 3; i++) if (lv[i] == wantLevel) m = r.miners.get(i);
        for (VillageFolkEntity o : r.miners) if (o != m) o.discard();
        VillageFolkEntity miner = m;
        int y = level(r, wantLevel, oreBlock, 260, miner);
        int[] mid = MineWorks.shaftForTests(level, r.v);
        int lvl = wantLevel;
        // The middle of the landing, corner-ways off the shaft (MineWorks.roomMiddle).
        int side = ((TOP - y) / 3) % 4;
        int ox = side == 0 || side == 3 ? -1 : 1, oz = side < 2 ? -1 : 1;
        miner.teleportTo(mid[2] + 6 * ox + 0.5, y, mid[3] + 6 * oz + 0.5);
        int before = carried(miner, got);
        fast(level);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, miner);
            int now = carried(miner, got);
            if (now - before < 4 && tick[0] < 5500) return false;
            Kit.log("[VT] " + tag + " the " + ore.word + " carried by the miner sent for it: " + before + " -> " + now + " in " + tick[0] + " ticks; level "
                + lvl + " at Y" + y + " | " + String.join(" | ", MineWorks.report(level, r.v)));
            helper.assertTrue(now - before >= 4, "the " + ore.word + " rises: " + before + " -> " + now);
            done(helper);
            return true;
        });
    }

    /** A Diamond Age town with iron and diamonds to spare and no coal sends a miner back up to the coal level, and coal comes in. */
    @GameTest(template = "empty", timeoutTicks = 7000, batch = "mw02_coal_short")
    public static void mw02_coal_short(GameTestHelper helper) {
        shortOf(helper, 3806000, MineDemand.Ore.COAL, Villages.Age.DIAMOND, Items.IRON_PICKAXE, MineWorks.COAL, Blocks.COAL_ORE,
            s -> s.is(Items.COAL), "mw02");
    }

    /** An Iron Age town short of copper (and nothing else) sends a miner to the copper level, and copper comes in. */
    @GameTest(template = "empty", timeoutTicks = 7000, batch = "mw03_copper_short")
    public static void mw03_copper_short(GameTestHelper helper) {
        shortOf(helper, 3810000, MineDemand.Ore.COPPER, Villages.Age.IRON, Items.STONE_PICKAXE, MineWorks.COPPER, Blocks.COPPER_ORE,
            s -> s.is(Items.RAW_COPPER), "mw03");
    }

    /**
     * [lava436] A town gathering for its gateway, its level cut through rock with lava pockets all through it: the miner with the
     * diamond pick puts water on what it meets, brings out the obsidian, stops each hole with a stone from its pack and goes on, and
     * no lava stands open to its tunnels. The miner with an iron pick stops it with cobblestone as before.
     */
    @GameTest(template = "empty", timeoutTicks = 7000, batch = "mw12_lava")
    public static void mw12_lava(GameTestHelper helper) {
        Rig r = rig(helper, 3834000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        Villages.ageForTests(r.v, Villages.Age.NETHER);
        Map<MineDemand.Ore, Integer> stock = plenty();
        stock.put(MineDemand.Ore.IRON, 0);
        MineDemand.stockForTests(r.v, stock);
        kit(m, Items.DIAMOND_PICKAXE);
        m.insertItem(new ItemStack(Items.WATER_BUCKET));
        m.insertItem(new ItemStack(Items.COBBLESTONE, 64));
        zone(r, m, -50);
        int id = MineWorks.levelForTests(level, m), y = level(r, id, Blocks.IRON_ORE, 60, m);
        int pockets = 0;
        for (int dx = -34; dx <= 34; dx += 3) {
            for (int dz = -34; dz <= 34; dz += 3) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) < 11) continue;
                BlockPos p = new BlockPos(r.sx + dx, y + Math.floorMod(dx + dz, 2), r.sz + dz);
                if (level.getBlockState(p).isAir()) continue;
                level.setBlock(p, Blocks.LAVA.defaultBlockState(), 2);
                pockets++;
            }
        }
        int[] mid = MineWorks.shaftForTests(level, r.v);
        int side = ((TOP - y) / 3) % 4, ox = side == 0 || side == 3 ? -1 : 1, oz = side < 2 ? -1 : 1;
        m.teleportTo(mid[2] + 6 * ox + 0.5, y, mid[3] + 6 * oz + 0.5);
        int laid = pockets;
        fast(level);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            int had = carried(m, s -> s.is(Items.OBSIDIAN));
            if (had < 6 && tick[0] < 6000 && m.isAlive()) return false;
            int open = 0, left = 0;
            for (BlockPos p : BlockPos.betweenClosed(r.sx - 35, y - 2, r.sz - 35, r.sx + 35, y + 3, r.sz + 35)) {
                if (!level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) continue;
                left++;
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) if (level.getBlockState(p.relative(d)).isAir()) { open++; break; }
            }
            Kit.log("[VT] mw12 " + had + " obsidian on the miner after " + tick[0] + " ticks; lava " + laid + " -> " + left + ", " + open
                + " of it open to the works; bucket still on it " + carried(m, s -> s.is(Items.WATER_BUCKET)) + ", health " + m.getHealth() + " | "
                + String.join(" | ", MineWorks.report(level, r.v)));
            helper.assertTrue(m.isAlive() && had >= 6, "obsidian brought out of the lava it met: " + had);
            helper.assertTrue(open == 0, "and none of it left open to the tunnels: " + open);
            done(helper);
            return true;
        });
    }

    /**
     * [cross438] A drift closed at a cave eight blocks across and nine deep, with rock on its far side; another at a cave with a pool of lava
     * in the bottom of it. The day's look opens the first again and leaves the second. Its miner lays a floor over, a low wall each side of it,
     * and digs on past the far wall; and no drop is left beside the way.
     */
    @GameTest(template = "empty", timeoutTicks = 9000, batch = "mw16_over_a_cave")
    public static void mw16_over_a_cave(GameTestHelper helper) {
        Rig r = rig(helper, 3850000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        MineDemand.stockForTests(r.v, plenty());
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 88);
        int y = level(r, MineWorks.COAL, Blocks.STONE, 0, m);
        stone(level, r.sx - 36, y - 12, r.sz - 36, r.sx + 36, y - 3, r.sz - 8);
        stone(level, r.sx - 36, y - 12, r.sz + 8, r.sx + 36, y - 3, r.sz + 36);
        BlockPos hot = MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.SOUTH, 6);
        BlockPos end = MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.NORTH, 6);
        helper.assertTrue(end != null && hot != null, "the two drifts");
        MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.EAST, 2);              // (the landing's other walls begun from, as in a mine long worked)
        MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.WEST, 2);
        for (int dx = -5; dx <= 5; dx++) for (int dz = 1; dz <= 8; dz++) for (int h = -9; h <= 2; h++) {
            level.setBlock(end.offset(dx, h, -dz), Blocks.AIR.defaultBlockState(), 2);
            if (h >= -5) level.setBlock(hot.offset(dx, h, dz), (h == -5 ? Blocks.LAVA : Blocks.AIR).defaultBlockState(), 2);
        }
        com.jrpetty.mcassistant.entity.CaveCrossing.resetForTests();
        int opened = com.jrpetty.mcassistant.entity.CaveCrossing.lookForTests(level, r.v);
        helper.assertTrue(opened == 1, "the one that can go over opened again, and not the one over the lava: " + opened);
        m.teleportTo(end.getX() + 0.5, end.getY(), end.getZ() + 0.5);
        fast(level);
        WorksGoal.CROSSED = 0;
        final int[] tick = { 0 }, low = { 999 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            if (m.countMatching(st -> st.is(Items.COBBLESTONE)) < 32) m.insertItem(new ItemStack(Items.COBBLESTONE, 32));
            if (m.getZ() < end.getZ() - 0.5 && m.getZ() > end.getZ() - 8.5) low[0] = Math.min(low[0], m.getBlockY() - y);
            int[] d = null;
            for (int[] q : MineWorks.driftsForTests(level, r.v)) if (d == null || q[3] > d[3]) d = q;
            if ((d == null || d[3] < 17) && tick[0] < 8500) return false;
            int floor = 0, walls = 0, lit = 0;
            StringBuilder gaps = new StringBuilder();
            for (int dz = 1; dz <= 8; dz++) {
                BlockPos c = end.offset(0, 0, -dz);
                if (!level.getBlockState(c.below()).isAir()) floor++;
                if (!level.getBlockState(c.east()).isAir()) walls++; else gaps.append(" east of ").append(dz);
                if (!level.getBlockState(c.west()).isAir()) walls++; else gaps.append(" west of ").append(dz);
                if (level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, c) >= 6) lit++;
            }
            Kit.log("[VT] mw16 after " + tick[0] + " ticks: the drift " + (d == null ? -1 : d[3]) + " long; over the cave " + floor + " of 8 floored, " + walls
                + " of 16 walled" + (gaps.length() == 0 ? "" : " (none" + gaps + ")") + ", " + lit + " lit; the lowest its miner stood out there " + low[0] + "; " + WorksGoal.stateForTests(m)
                + " | " + String.join(" | ", MineWorks.pathsForTests(level, r.v)));
            helper.assertTrue(d != null && d[3] >= 17, "driven on past the far side");
            helper.assertTrue(floor == 8 && walls == 16, "a floor over it, and a low wall each side");
            helper.assertTrue(low[0] >= 0 && low[0] < 3, "and nobody down the hole: " + low[0]);
            MineDemand.stockForTests(r.v, null);
            done(helper);
            return true;
        });
    }

    /**
     * [deep438] The land one way from the shaft is the town's, kept for its streets. A drift may not go out under it twelve blocks down; deep
     * down, with thirty blocks of rock over it, it may. An iron level written off with that wall of its landing whole is opened again, and its
     * miner drives a drift out there.
     */
    @GameTest(template = "empty", timeoutTicks = 9000, batch = "mw17_under_the_plan")
    public static void mw17_under_the_plan(GameTestHelper helper) {
        Rig r = rig(helper, 3854000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        com.jrpetty.mcassistant.entity.DeepGround.resetForTests();
        Map<MineDemand.Ore, Integer> stock = plenty();
        stock.put(MineDemand.Ore.IRON, 0);
        MineDemand.stockForTests(r.v, stock);
        kit(m, Items.IRON_PICKAXE);
        Villages.ageForTests(r.v, Villages.Age.IRON);
        int y = level(r, MineWorks.IRON, Blocks.STONE, 0, m);
        zone(r, m, y);
        stone(level, r.sx - 40, TOP - 1, r.sz - 40, r.sx - 7, TOP - 1, r.sz + 40);                        // the land over it
        stone(level, r.sx + 7, TOP - 1, r.sz - 40, r.sx + 40, TOP - 1, r.sz + 40);
        stone(level, r.sx - 6, TOP - 1, r.sz - 40, r.sx + 6, TOP - 1, r.sz - 7);
        stone(level, r.sx - 6, TOP - 1, r.sz + 7, r.sx + 6, TOP - 1, r.sz + 40);
        final Direction town = Direction.WEST;                                                            // (where the town lies)
        StringBuilder faces = new StringBuilder("0:0"), ground = new StringBuilder();
        for (int i = 0; i <= 2; i++) for (int j = -2; j <= 2; j++) {
            if (i > 0) faces.append(';').append(i).append(':').append(j);
            if (i > 0 || j == 0) ground.append(r.sx + 17 * i - 11).append(',').append(r.sz + 17 * j - 11).append(',').append(r.sx + 17 * i + 11).append(',').append(r.sz + 17 * j + 11).append(';');
        }
        Ledger.note(r.v, "mine.faces", faces.toString());
        Ledger.note(r.v, "mine.ground", ground.toString());
        MineGround.forgetCache();
        BlockPos out = new BlockPos(r.sx, y, r.sz).relative(town, 16);
        boolean deep = com.jrpetty.mcassistant.entity.DeepGround.fitsForTests(level, r.v, out),
            shallow = com.jrpetty.mcassistant.entity.DeepGround.fitsForTests(level, r.v, out.atY(TOP - 12));
        com.jrpetty.mcassistant.entity.MineLevels.spendForTests(level, r.v, MineWorks.IRON);
        int back = com.jrpetty.mcassistant.entity.DeepGround.reopenForTests(level, r.v);
        boolean spent = com.jrpetty.mcassistant.entity.MineLevels.spentForTests(level, r.v, MineWorks.IRON);
        MineWorks.pinForTests(r.v, town);
        m.teleportTo(r.sx - 6 + 0.5, y, r.sz - 6 + 0.5);
        fast(level);
        final Direction way = town;
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            int under = 0;
            for (BlockPos c : MineWorks.cellsForTests(level, r.v, MineWorks.IRON)) if (!MineGround.reserved(r.v, c.getX(), c.getZ()) && clear(level, c)) under++;
            if (under < 12 && tick[0] < 8500) return false;
            Kit.log("[VT] mw17 the town's side is " + way.getName() + "; at Y" + y + " a drift there " + deep + ", at Y" + (TOP - 12) + " " + shallow + "; levels opened again " + back
                + ", still written off " + spent + "; after " + tick[0] + " ticks " + under + " cells cut under the town's land; " + WorksGoal.stateForTests(m)
                + " | " + String.join(" | ", MineWorks.pathsForTests(level, r.v)));
            helper.assertTrue(TOP - y >= 30 && deep && !shallow, "deep under the plan, and never near the top of it");
            helper.assertTrue(back == 1 && !spent, "the level opened again");
            helper.assertTrue(under >= 12, "and a drift driven out there");
            MineWorks.pinForTests(r.v, null);
            MineDemand.stockForTests(r.v, null);
            done(helper);
            return true;
        });
    }



    /**
     * [caves437] A drift of the coal level that ended at a cave, ore in the cave's walls: the cave is put on the cave team's report
     * (a drift's end with no cave by it is not), and a team of two goes down the shaft's stair and along the drift to it, together, and
     * brings out the ore.
     */
    @GameTest(template = "empty", timeoutTicks = 14000, batch = "mw13_cave_off_the_mine")
    public static void mw13_cave_off_the_mine(GameTestHelper helper) { caveOffTheMine(helper, "mw13", 3838000, 0); }

    /**
     * [pools437] The same, in a town gathering for its gateway, a pool of lava two deep in the cave's floor: a bucket of water out of the
     * stores goes down with the team, and the pool's top comes up as the ten obsidian the gateway wants, no lava left running.
     */
    @GameTest(template = "empty", timeoutTicks = 14000, batch = "mw14_obsidian_from_a_pool")
    public static void mw14_obsidian_from_a_pool(GameTestHelper helper) { caveOffTheMine(helper, "mw14", 3842000, 1); }

    /**
     * [trail437] A cave that goes down and round and comes back in under the drift it opens off, the ore at the bottom of it: the leader goes
     * down it, and the other comes after by the leader's marks. (It stood at the drift's end, right over the leader's head, for lost.)
     */
    @GameTest(template = "empty", timeoutTicks = 14000, batch = "mw15_down_and_round")
    public static void mw15_down_and_round(GameTestHelper helper) { caveOffTheMine(helper, "mw15", 3846000, 2); }

    /**
     * [near483] The next stretch to cut is the nearest free one: at the end of the south drift its branches are off that end, at the end of the north
     * drift off that one. (The first in the books, before, wherever in the mine it was: a walk from corner to corner after every six blocks.)
     */
    @GameTest(template = "empty", timeoutTicks = 4000, batch = "mw21_the_nearest_stretch")
    public static void mw21_the_nearest_stretch(GameTestHelper helper) {
        Rig r = rig(helper, 5586000, 2);
        ServerLevel level = r.level;
        Villages.ageForTests(r.v, Villages.Age.IRON);
        VillageFolkEntity miner = r.miners.get(0);
        level(r, MineWorks.COAL, Blocks.STONE, 0, miner);
        BlockPos[] ends = { MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.NORTH, 26),
            MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.SOUTH, 26) };
        MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.EAST, 2);
        MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.WEST, 2);
        MineWorks.holdShaftForTests(r.v);                                                            // (not sent to sink the shaft on)
        helper.runAfterDelay(40, () -> {                                                             // (till the light down there is known: canSeeSky)
            int[] off = new int[2];
            for (int i = 0; i < 2; i++) {
                miner.moveTo(ends[i].getX() + 0.5, ends[i].getY(), ends[i].getZ() + 0.5);
                MineWorks.Task t = MineWorks.next(level, miner);
                off[i] = t == null || t.cells.isEmpty() ? 999 : t.cells.get(0).distManhattan(ends[i]);
                Kit.log("mw21 from " + ends[i].toShortString() + ": " + (t == null ? "nothing" : t.kind + " at " + t.cells.get(0).toShortString() + ", " + t.route.size() + " steps from the top"));
                if (t != null) MineWorks.release(r.v, t, miner.getUUID());
            }
            helper.assertTrue(off[0] <= 14 && off[1] <= 14, "the stretch it is given is by it: " + off[0] + " and " + off[1] + " blocks off");
            helper.succeed();
        });
    }

    private static void caveOffTheMine(GameTestHelper helper, String tag, int x, int kind) {
        final boolean pool = kind == 1, winding = kind == 2;
        Rig r = rig(helper, x, 3);
        ServerLevel level = r.level;
        Villages.ageForTests(r.v, pool ? Villages.Age.NETHER : Villages.Age.IRON);
        VillageFolkEntity a = r.miners.get(0), b = r.miners.get(1), miner = r.miners.get(2);
        int y = level(r, MineWorks.COAL, Blocks.STONE, 0, miner);
        stone(level, r.sx - 36, y + 4, r.sz - 36, r.sx - 7, y + 9, r.sz + 36);                       // a thick roof over the cave
        BlockPos blind = MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.SOUTH, 6);     // (into solid rock)
        BlockPos end = MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.NORTH, 9);
        helper.assertTrue(end != null && blind != null, "the two drifts");
        int ore = 0;
        if (winding) {
            stone(level, end.getX() - 26, y - 18, end.getZ() - 22, end.getX() + 12, y + 6, end.getZ() - 1);
            stone(level, end.getX() - 26, y - 18, end.getZ() - 1, end.getX() + 12, y - 3, end.getZ() + 5);
            List<BlockPos> way = new ArrayList<>();
            for (int i = 1; i <= 8; i++) way.add(end.offset(0, 0, -i));                         // on from the drift
            for (int i = 1; i <= 12; i++) way.add(end.offset(-i, -i, -8));                       // down to the west
            for (int i = 1; i <= 6; i++) way.add(end.offset(-12, -12, -8 - i));                  // round
            for (int i = 1; i <= 12; i++) way.add(end.offset(-12 + i, -12, -14));                // back to the east
            for (int i = 1; i <= 14; i++) way.add(end.offset(0, -12, -14 + i));                  // and in under the drift
            for (BlockPos c : way) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int h = 0; h < 3; h++)
                if (c.getZ() + dz < end.getZ() || c.getY() < y - 3) level.setBlock(c.offset(dx, h, dz), Blocks.AIR.defaultBlockState(), 2);
            for (int dx = -1; dx <= 1; dx++) for (int h = 0; h < 2; h++) {
                level.setBlock(end.offset(dx, -12 + h, 2), Blocks.IRON_ORE.defaultBlockState(), 2);
                ore++;
            }
        } else {
            for (int dx = -5; dx <= 5; dx++) for (int dz = -11; dz <= -1; dz++) for (int h = 0; h < 5; h++)
                level.setBlock(end.offset(dx, h, dz), Blocks.AIR.defaultBlockState(), 2);
            for (int dz = -8; dz <= -4; dz++) for (int h = 0; h < 2; h++) {
                level.setBlock(end.offset(-6, h, dz), Blocks.IRON_ORE.defaultBlockState(), 2);
                ore++;
            }
        }
        final List<BlockPos> lava = new ArrayList<>();
        if (pool) {
            for (int dx = 0; dx <= 3; dx++) for (int dz = -9; dz <= -6; dz++) for (int h = -2; h <= -1; h++) {
                level.setBlock(end.offset(dx, h, dz), Blocks.LAVA.defaultBlockState(), 2);
                if (h == -1) lava.add(end.offset(dx, h, dz));
            }
            com.jrpetty.mcassistant.entity.Homes.storeForTests(level, Villages.get(r.v), new ItemStack(Items.WATER_BUCKET));
            com.jrpetty.mcassistant.entity.Homes.storeForTests(level, Villages.get(r.v), new ItemStack(Items.COBBLESTONE, 64));
        }
        for (VillageFolkEntity f : List.of(a, b)) {
            kit(f, pool ? Items.DIAMOND_PICKAXE : Items.IRON_PICKAXE);
            f.insertItem(new ItemStack(Items.IRON_SWORD));
            f.insertItem(new ItemStack(Items.BREAD, 32));
            f.setJob(StationTask.CAVE);
        }
        BlockPos head = MineWorks.stepForTests(level, r.v, 0).get(0);
        com.jrpetty.mcassistant.entity.CaveDwellers.Party p = com.jrpetty.mcassistant.entity.CaveDwellers.setOutForTests(level, Villages.get(r.v));
        List<com.jrpetty.mcassistant.entity.CaveDwellers.Find> report = com.jrpetty.mcassistant.entity.CaveDwellers.report(r.v);
        Kit.log("[VT] " + tag + " the drift's end " + end.toShortString() + "; on the report: " + report + "; " + (p == null ? "nobody went" : p.plan().words()));
        helper.assertTrue(report.size() == 1 && report.get(0).at().distSqr(end) <= 9, "the cave the miners broke into on the team's report, and the blind drift not: " + report);
        helper.assertTrue(p != null && p.members().size() == 2, "the team off to it");
        // (Fitted out at home; the mine of the test stands on a pillar with no road to it: set down at its head.)
        a.teleportTo(head.getX() + 0.5, head.getY(), head.getZ() + 0.5);
        b.teleportTo(head.getX() + 0.5, head.getY(), head.getZ() + 0.5);
        fast(level);
        final int[] tick = { 0 }, into = { -1 };
        final int laid = ore;
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            if (level.getDayTime() % 24000L > 6000L) level.setDayTime(1000);
            if (into[0] < 0 && !"out".equals(p.phase())) into[0] = tick[0];
            if (tick[0] % 400 == 0) Kit.log("[VT] " + tag + " @" + tick[0] + " " + p.phase() + " at " + a.blockPosition().toShortString() + " and " + b.blockPosition().toShortString()
                + ", mined " + p.mined() + "; " + a.hobbyNow());
            int obsidian = a.countMatching(s -> s.is(Items.OBSIDIAN)) + b.countMatching(s -> s.is(Items.OBSIDIAN));
            if (p.mined() < laid + (pool ? 10 : 0) && !p.homeward() && tick[0] < 9000) return false;
            if (pool) {
                int running = 0;
                for (BlockPos q : BlockPos.betweenClosed(end.offset(-5, 0, -11), end.offset(5, 3, -1))) if (!level.getFluidState(q).isEmpty()) running++;
                Kit.log("[VT] mw14 obsidian " + obsidian + ", lava over the cave's floor " + running);
                helper.assertTrue(obsidian == 10, "the gateway's ten obsidian out of the pool: " + obsidian);
                helper.assertTrue(running == 0, "no lava let run over the floor: " + running);
            }
            Kit.log("[VT] " + tag + " in the cave after " + into[0] + " ticks; " + p.mined() + " of " + laid + " ore mined in " + tick[0] + "; most apart "
                + String.format(java.util.Locale.ROOT, "%.1f", p.spread()) + "; " + p.phase() + " " + p.why());
            helper.assertTrue(into[0] > 0 && p.mined() >= laid - 2 + (pool ? 10 : 0), "down the mine to the cave, and its ore brought out: " + p.mined() + " of " + laid + ", " + p.phase() + " " + p.why());
            helper.assertTrue(p.spread() <= 20, "together on the way down: " + p.spread());
            done(helper);
            return true;
        });
    }

    /**
     * The levels by tools and by want: a wooden pick on the top level only; a stone pick never on the deep level; short of
     * redstone, an iron pick to the deep level; with nothing short, where the age sends it (the depth of its plot).
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "mw04_levels")
    public static void mw04_levels(GameTestHelper helper) {
        Rig r = rig(helper, 3814000, 3);
        ServerLevel level = r.level;
        Villages.ageForTests(r.v, Villages.Age.DIAMOND);
        VillageFolkEntity wood = r.miners.get(0), stoneP = r.miners.get(1), iron = r.miners.get(2);
        kit(wood, Items.WOODEN_PICKAXE);
        kit(stoneP, Items.STONE_PICKAXE);
        kit(iron, Items.IRON_PICKAXE);
        for (VillageFolkEntity m : r.miners) zone(r, m, -50);
        MineDemand.stockForTests(r.v, plenty());
        int w0 = MineWorks.levelForTests(level, wood), s0 = MineWorks.levelForTests(level, stoneP), i0 = MineWorks.levelForTests(level, iron);
        Map<MineDemand.Ore, Integer> red = plenty();
        red.put(MineDemand.Ore.REDSTONE, 0);
        MineDemand.stockForTests(r.v, red);
        int w1 = MineWorks.levelForTests(level, wood), s1 = MineWorks.levelForTests(level, stoneP), i1 = MineWorks.levelForTests(level, iron);
        Kit.log("[VT] mw04 nothing short: wooden pick to level " + w0 + ", stone " + s0 + ", iron " + i0 + "; short of redstone: wooden " + w1 + ", stone " + s1
            + ", iron " + i1 + " | " + String.join(" | ", MineWorks.report(level, r.v)));
        helper.assertTrue(w0 == MineWorks.COAL && w1 == MineWorks.COAL, "a wooden pick works the top level only");
        helper.assertTrue(s0 != MineWorks.DEEP && s1 != MineWorks.DEEP, "a stone pick never the deep level");
        helper.assertTrue(i0 == MineWorks.DEEP, "nothing short: where the age sends it (down to the deep level for this one)");
        helper.assertTrue(i1 == MineWorks.DEEP, "short of redstone: the iron pick to the deep level");
        MineDemand.stockForTests(r.v, null);
        helper.succeed();
    }

    /**
     * [spare440] Ten miners with iron picks, the town out of iron and with more than it can use of everything else: as many as the iron level
     * has room for go to it, and none are left to dig what nobody wants while there is room there. (One or two of them went.) And [rubble440]
     * of a rock the stores are full of, a miner keeps what it needs in hand and leaves the rest, and never the ore, nor anybody not a miner.
     */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "mw18_spare_hands")
    public static void mw18_spare_hands(GameTestHelper helper) {
        Rig r = rig(helper, 3866000, 10);
        ServerLevel level = r.level;
        Villages.ageForTests(r.v, Villages.Age.DIAMOND);
        for (VillageFolkEntity m : r.miners) {
            kit(m, Items.IRON_PICKAXE);
            zone(r, m, -50);
        }
        Map<MineDemand.Ore, Integer> stock = plenty();
        stock.put(MineDemand.Ore.IRON, 2);
        MineDemand.stockForTests(r.v, stock);
        int iron = 0;
        StringBuilder where = new StringBuilder();
        for (VillageFolkEntity m : r.miners) {
            int l = MineWorks.levelForTests(level, m);
            if (l % 5 == MineWorks.IRON) iron++;
            where.append(l).append(' ');
        }
        VillageFolkEntity m = r.miners.get(0);
        com.jrpetty.mcassistant.entity.Rubble.overForTests(level, r.v, java.util.Set.of(Items.COBBLESTONE));
        ItemStack cobble = new ItemStack(Items.COBBLESTONE, 2);
        boolean full = com.jrpetty.mcassistant.entity.Rubble.leaves(m, cobble);
        boolean ore = com.jrpetty.mcassistant.entity.Rubble.leaves(m, new ItemStack(Items.RAW_IRON));
        boolean slate = com.jrpetty.mcassistant.entity.Rubble.leaves(m, new ItemStack(Items.COBBLED_DEEPSLATE));
        m.removeMatching(s -> s.is(Items.COBBLESTONE), 64);
        boolean bare = com.jrpetty.mcassistant.entity.Rubble.leaves(m, cobble);
        VillageFolkEntity other = r.miners.get(1);
        other.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.STORE);
        boolean keeper = com.jrpetty.mcassistant.entity.Rubble.leaves(other, cobble);
        com.jrpetty.mcassistant.entity.Rubble.overForTests(level, r.v, null);
        MineDemand.stockForTests(r.v, null);
        Kit.log("[VT] mw18 levels " + where + "-> " + iron + " of 10 at the iron; rubble left: with a stack in hand " + full + ", ore " + ore
            + ", a rock not over " + slate + ", with none in hand " + bare + ", a storekeeper " + keeper);
        helper.assertTrue(iron >= 7, "the spare miners to the ore the town is out of: " + iron + " (" + where + ")");
        helper.assertTrue(full && !ore && !slate && !bare && !keeper, "the waste rock left, and nothing else");
        helper.succeed();
    }

    /**
     * A drift driven out from the landing by one miner: straight, with branches off it every fourth block, a turn where it
     * met water, all of it inside the mine's ground and none in the town's; the veins it met followed; then kept over a save
     * and a load and carried on from where it stopped.
     */
    @GameTest(template = "empty", timeoutTicks = 12000, batch = "mw05_drift")
    public static void mw05_drift(GameTestHelper helper) {
        Rig r = rig(helper, 3818000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        MineDemand.stockForTests(r.v, plenty());
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 88);
        MineWorks.pinForTests(r.v, Direction.NORTH);          // out across the mine's ground, into the water put in its way
        int y = level(r, MineWorks.COAL, Blocks.IRON_ORE, 90, m);
        m.teleportTo(r.sx - 6 + 0.5, y, r.sz - 6 + 0.5);
        fast(level);
        final int[] tick = { 0 };
        final boolean[] wet = { false };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            List<int[]> drifts = MineWorks.driftsForTests(level, r.v);
            int[] d = drifts.isEmpty() ? null : drifts.get(0);
            if (d != null && !wet[0] && d[3] >= 10) {
                // Water three blocks ahead of the face, in the way it is going.
                List<BlockPos> cells = MineWorks.cellsForTests(level, r.v, MineWorks.COAL);
                BlockPos tip = cells.get(d[3] - 1), prev = cells.get(d[3] - 2);
                Direction way = Direction.fromDelta(tip.getX() - prev.getX(), 0, tip.getZ() - prev.getZ());
                if (way != null) {
                    level.setBlock(tip.relative(way, 3), Blocks.WATER.defaultBlockState(), 2);
                    wet[0] = true;
                }
            }
            boolean enough = d != null && d[3] >= 20 && d[4] >= 1 && d[6] >= 2;
            if (!enough && tick[0] < 11000) return false;
            List<BlockPos> cells = MineWorks.cellsForTests(level, r.v, MineWorks.COAL);
            int out = 0, inTown = 0, open = 0;
            for (BlockPos c : cells) {
                if (!MineGround.reserved(r.v, c.getX(), c.getZ())) out++;
                if (TownDigs.inTownGroundRaw(level, r.v, r.heart, c, 0)) inTown++;
                if (clear(level, c) && clear(level, c.above())) open++;
            }
            String path = d == null ? "" : String.valueOf(d[3]);
            int longest = 0;
            if (d != null) {
                // The longest straight run of the drift (its first cells are its own: the branches come after).
                BlockPos a = null, b = null;
                int run = 0;
                for (int i = 0; i < d[3]; i++) {
                    BlockPos c = cells.get(i);
                    if (a != null && b != null && c.getX() - b.getX() == b.getX() - a.getX() && c.getZ() - b.getZ() == b.getZ() - a.getZ()) run++;
                    else run = 1;
                    longest = Math.max(longest, run);
                    a = b;
                    b = c;
                }
            }
            int[] counts = WorksGoal.countsForTests();
            String before = Ledger.note(r.v, "mine.works");
            Ledger.reloadForTests();
            MineWorks.forgetCache();
            MineGround.forgetCache();
            List<int[]> after = MineWorks.driftsForTests(level, r.v);
            boolean same = after.size() == drifts.size() && d != null && after.get(0)[3] == d[3] && after.get(0)[6] == d[6];
            Kit.log("[VT] mw05 after " + tick[0] + " ticks: drift " + (d == null ? "none" : "length " + path + ", turned " + d[4] + ", bent " + d[5] + ", branches " + d[6]
                + ", ended " + (char) d[7]) + ", longest straight run " + longest + "; " + cells.size() + " cells of tunnel, " + open + " open, " + out
                + " outside the mine's ground, " + inTown + " in the town's; broken " + counts[0] + ", ore left " + counts[2] + "; after a save and a load the same "
                + same + " (" + (before == null ? 0 : before.length()) + " chars); the miner " + WorksGoal.stateForTests(m) + " — " + m.debugLine() + " | " + String.join(" | ", MineWorks.report(level, r.v)) + " || " + String.join(" | ", MineWorks.eventsForTests()) + " || paths " + MineWorks.pathsForTests(level, r.v));
            helper.assertTrue(d != null && d[3] >= 20, "a drift driven twenty blocks and more");
            helper.assertTrue(longest >= 8, "straight, in long runs: " + longest);
            helper.assertTrue(d[4] >= 1, "it turned where it met the water");
            helper.assertTrue(d[6] >= 2, "branches cut off it: " + d[6]);
            helper.assertTrue(out == 0 && inTown == 0, "all of it in the mine's ground, none in the town's");
            helper.assertTrue(open >= cells.size() - 2, "its cells open two high");
            helper.assertTrue(same, "kept over a save and a load");
            done(helper);
            return true;
        });
    }

    /** Two miners on one level: each drives a drift its own way, or the sociable one joins the other's and cuts its branches. */
    @GameTest(template = "empty", timeoutTicks = 10000, batch = "mw06_two_miners")
    public static void mw06_two_miners(GameTestHelper helper) {
        Rig r = rig(helper, 3822000, 2);
        ServerLevel level = r.level;
        MineDemand.stockForTests(r.v, plenty());
        VillageFolkEntity a = r.miners.get(0), b = r.miners.get(1);
        b.life().setTraitsForTests(Social.Trait.SOCIABLE);
        for (VillageFolkEntity m : r.miners) { kit(m, Items.IRON_PICKAXE); zone(r, m, 88); }
        int y = level(r, MineWorks.COAL, Blocks.COAL_ORE, 60, a);
        a.teleportTo(r.sx - 6 + 0.5, y, r.sz - 6 + 0.5);
        b.teleportTo(r.sx - 5 + 0.5, y, r.sz - 6 + 0.5);
        fast(level);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, a);
            keepAtIt(r, b);
            List<int[]> drifts = MineWorks.driftsForTests(level, r.v);
            int byA = 0, byB = 0;
            for (int[] d : drifts) {
                if (d[2] == a.getUUID().hashCode() && d[3] >= 6) byA++;
                if (d[2] == b.getUUID().hashCode() && d[3] >= 6) byB++;
            }
            boolean shared = byA >= 1 && (byB >= 1 || MineWorks.JOINS >= 1);
            if (!shared && tick[0] < 9000) return false;
            Kit.log("[VT] mw06 after " + tick[0] + " ticks: drifts " + drifts.size() + " (by the first " + byA + ", by the sociable one " + byB + "), branches cut in a mate's drift "
                + MineWorks.JOINS + " | " + String.join(" | ", MineWorks.report(level, r.v)));
            helper.assertTrue(shared, "both at work on the level: their own drifts, or one in with the other");
            done(helper);
            return true;
        });
    }

    /** On low ground (a flat world's hill, as in a village test) the works still plan a level and sink their shaft. */
    @GameTest(template = "empty", timeoutTicks = 5000, batch = "mw07_low_ground")
    public static void mw07_low_ground(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> miners = MineSiteGameTests.town(level, 3826000, 190, 1, StationTask.MINE);
        VillageFolkEntity m = miners.get(0);
        UUID v = m.ownerId();
        BlockPos heart = m.villageCentre();
        MineWorks.forgetForTests(v);
        int sx = heart.getX() + 124, sz = heart.getZ();
        Kit.hill(level, sx, sz, 14, 12, 77L);
        Ledger.note(v, "mine.site", sx + "," + sz);
        MineGround.reserve(level, v, heart, new BlockPos(sx, 0, sz), false);
        MineDemand.stockForTests(v, plenty());
        WorksGoal.resetCountsForTests();
        Rig r = new Rig(level, miners, v, heart, sx, sz);
        kit(m, Items.IRON_PICKAXE);
        BlockPos head = Kit.surface(level, sx, sz);
        m.assignPlot(WorkZone.around(head, 8, 16), "Mine");
        m.teleportTo(sx - 4.5, Kit.surface(level, sx - 5, sz - 2).getY(), sz - 1.5);
        level.setDayTime(1000);
        List<String> plan = MineWorks.planForTests(level, v);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            int[] c = WorksGoal.countsForTests();
            if (tick[0] % 500 == 0) Kit.log("[VT] mw07 @" + tick[0] + " broken " + c[0] + ", at " + m.blockPosition().toShortString() + ": " + WorksGoal.stateForTests(m));
            if (c[0] < 40 && tick[0] < 4500) return false;
            Kit.log("[VT] mw07 a hill at Y" + head.getY() + ": levels " + MineWorks.planForTests(level, v) + " (at first " + plan + "); broken " + c[0] + " in " + tick[0]
                + " ticks | " + String.join(" | ", MineWorks.report(level, v)) + " || " + String.join(" | ", MineWorks.eventsForTests()));
            helper.assertTrue(!plan.isEmpty(), "a level planned on low ground");
            helper.assertTrue(c[0] >= 40, "the shaft sunk into the hill: " + c[0] + " blocks");
            done(helper);
            return true;
        });
    }

    /** The landing of a level cut by a miner once the shaft reaches it: furnished, and the level's first drift begun. */
    @GameTest(template = "empty", timeoutTicks = 5000, batch = "mw08_landing")
    public static void mw08_landing(GameTestHelper helper) {
        Rig r = rig(helper, 3830000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        MineDemand.stockForTests(r.v, plenty());
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 88);
        int y = MineWorks.levelY(level, r.v, MineWorks.COAL);
        tower(r, y - 3);
        bed(r, y, 20, Blocks.COAL_ORE, 30, 99L);
        MineWorks.sinkForTests(level, r.v, 4 * ((TOP - y) / 3) + 1, m);
        m.teleportTo(r.sx - 5.5, TOP, r.sz - 1.5);
        fast(level);
        final int[] tick = { 0 };
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            int[] s = MineWorks.shaftForTests(level, r.v);
            boolean room = (s[5] & 1) != 0;
            List<int[]> drifts = MineWorks.driftsForTests(level, r.v);
            if ((!room || drifts.isEmpty() || drifts.get(0)[3] < 2) && tick[0] < 4500) {
                if (tick[0] % 500 == 0) Kit.log("[VT] mw08 @" + tick[0] + " at " + m.blockPosition().toShortString() + ": " + WorksGoal.stateForTests(m));
                return false;
            }
            int[] o = { -1, -1 };
            BlockPos chest = new BlockPos(r.sx + 8 * o[0], y, r.sz + 8 * o[1]);
            BlockState chestIs = level.getBlockState(chest), lampIs = level.getBlockState(new BlockPos(r.sx - 6, y + 2, r.sz - 6));
            boolean furnished = chestIs.is(Blocks.CHEST) && lampIs.is(Blocks.LANTERN);
            Kit.log("[VT] mw08 after " + tick[0] + " ticks: the landing cut " + room + ", furnished " + furnished + " (" + chestIs.getBlock() + ", " + lampIs.getBlock()
                + "; lanterns left " + com.jrpetty.mcassistant.entity.Market.stock(level, r.v, st -> st.is(Items.LANTERN)) + ", planks "
                + com.jrpetty.mcassistant.entity.Market.stock(level, r.v, st -> st.is(net.minecraft.tags.ItemTags.PLANKS)) + "), drifts " + drifts.size()
                + " | " + String.join(" | ", MineWorks.eventsForTests()));
            helper.assertTrue(room && furnished, "the landing cut and furnished");
            helper.assertTrue(!drifts.isEmpty() && drifts.get(0)[3] >= 2, "a drift begun from it");
            // [fix80] The lantern gone and a miner's torch where the chest goes: made good at the works' next round, the torch
            // back in the stores (a torch stood in the last cell cut left the landing with no chest for good).
            BlockPos lamp = new BlockPos(r.sx - 6, y + 2, r.sz - 6);
            level.setBlock(chest, Blocks.TORCH.defaultBlockState(), 3);
            level.setBlock(lamp, Blocks.AIR.defaultBlockState(), 3);
            int torches = com.jrpetty.mcassistant.entity.Market.stock(level, r.v, st -> st.is(Items.TORCH));
            MineWorks.tick(level, Villages.get(r.v));
            int torchesAfter = com.jrpetty.mcassistant.entity.Market.stock(level, r.v, st -> st.is(Items.TORCH));
            Kit.log("[VT] mw08 the next round: " + level.getBlockState(chest).getBlock() + ", " + level.getBlockState(lamp).getBlock() + "; torches " + torches + " -> " + torchesAfter);
            helper.assertTrue(level.getBlockState(chest).is(Blocks.CHEST) && level.getBlockState(lamp).is(Blocks.LANTERN), "its chest and lantern made good");
            // [way91] No bench is set down in the works' ways, only in a landing's corners; one left in its mouth goes back to the stores.
            BlockPos mouth = new BlockPos(r.sx - 3, y, r.sz - 4), corner = new BlockPos(r.sx - 8, y, r.sz - 7);
            helper.assertTrue(MineWorks.aWay(level, r.v, mouth) && !MineWorks.aWay(level, r.v, corner) && MineWorks.aWay(level, r.v, new BlockPos(r.sx - 2, y + 1, r.sz)),
                "the landing's mouth and the stair are ways, its corner is not");
            int benches = com.jrpetty.mcassistant.entity.Market.stock(level, r.v, st -> st.is(Items.CRAFTING_TABLE));
            level.setBlock(mouth, Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
            MineWorks.tick(level, Villages.get(r.v));
            int benchesAfter = com.jrpetty.mcassistant.entity.Market.stock(level, r.v, st -> st.is(Items.CRAFTING_TABLE));
            Kit.log("[VT] mw08 the bench in the mouth: " + level.getBlockState(mouth).getBlock() + "; benches in the stores " + benches + " -> " + benchesAfter);
            helper.assertTrue(level.getBlockState(mouth).isAir() && benchesAfter == benches + 1, "a bench in the mouth taken up into the stores");
            done(helper);
            return true;
        });
    }

    // ============================================================ mw09 the climb kept, mw10 dug free

    /**
     * [climb87] A miner thirty blocks down on its way up, its day cleared every second by one thing and another (the bell, the mine
     * cut off, a call to the town's work): it climbs out all the same.
     */
    @GameTest(template = "empty", timeoutTicks = 2600, batch = "mw09_climb_kept")
    public static void mw09_climb_kept(GameTestHelper helper) {
        Rig r = rig(helper, 5470000, 1);
        VillageFolkEntity m = r.miners().get(0);
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 16);
        int deep = TOP - 30;
        tower(r, deep - 3);
        MineWorks.sinkForTests(r.level(), r.v(), 40, m);
        m.clearQueue();
        final int[] cleared = { 0 };
        final int[] from = { 0 };
        helper.runAtTickTime(5, () -> {
            BlockPos at = null;
            for (int y = deep; y < TOP - 12 && at == null; y++) for (int dx = -4; dx <= 4 && at == null; dx++) for (int dz = -4; dz <= 4; dz++) {
                BlockPos p = new BlockPos(r.sx() + dx, y, r.sz() + dz);
                if (r.level().getBlockState(p).isAir() && r.level().getBlockState(p.above()).isAir()
                        && r.level().getBlockState(p.below()).isFaceSturdy(r.level(), p.below(), net.minecraft.core.Direction.UP)) { at = p; break; }
            }
            helper.assertTrue(at != null, "a step of the shaft's stair to stand on, deep down");
            m.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            from[0] = at.getY();
            m.interject(com.jrpetty.mcassistant.entity.Job.mine(at.getY(), com.jrpetty.mcassistant.entity.MineStairs.OUT));
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10) return;
            if (r.level().getDayTime() % 24000L > 5000L) r.level().setDayTime(1000);
            boolean below = MineWorks.below(m);
            if (below && t % 20 == 0) { m.clearQueue(); cleared[0]++; }
            if (t % 400 == 0) Kit.log("[VT] mw09 @" + t + " at y " + m.getBlockY() + " (from " + from[0] + "), cleared " + cleared[0] + " times: " + m.debugLine());
            if (!below) {
                Kit.log("[VT] mw09 out at " + t + ", y " + m.getBlockY() + " from " + from[0] + ", its day cleared " + cleared[0] + " times on the way");
                helper.assertTrue(cleared[0] >= 3, "its day cleared on the way: " + cleared[0]);
                helper.succeed();
            } else if (t >= 2500) {
                helper.fail("still below at y " + m.getBlockY() + " (from " + from[0] + ") after " + t + ", cleared " + cleared[0] + " times: " + m.debugLine());
            }
        });
    }

    /** [shift451] The world opened with a miner thirty blocks down, its shift half done: on with it there, not up to the top as one lost. */
    @GameTest(template = "empty", timeoutTicks = 700, batch = "mw19_on_with_the_shift")
    public static void mw19_on_with_the_shift(GameTestHelper helper) {
        Rig r = rig(helper, 5474000, 1);
        VillageFolkEntity m = r.miners().get(0);
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 16);
        int deep = TOP - 30;
        tower(r, deep - 3);
        MineWorks.sinkForTests(r.level(), r.v(), 40, m);
        m.clearQueue();
        r.level().setDayTime(8 * 24000L + 3000);
        final String[] did = { "", "" };
        // A bit of gallery in the rock, sixty blocks out from the shaft: well off its plot at the pithead.
        BlockPos spot = new BlockPos(r.sx() + 60, TOP - 30, r.sz());
        Kit.hold(r.level(), spot.getX(), spot.getZ(), 16);
        helper.runAtTickTime(20, () -> {
            stone(r.level(), spot.getX() - 4, spot.getY() - 1, spot.getZ() - 4, spot.getX() + 4, spot.getY() + 14, spot.getZ() + 4);   // (rock enough over it that it is no pocket under the turf: StuckSpots)
            for (int dx = -2; dx <= 2; dx++) for (int dy = 0; dy <= 1; dy++) r.level().setBlock(spot.offset(dx, dy, 0), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            m.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        });
        helper.runAtTickTime(100, () -> {                       // (the sky's light gone from it)
            m.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
            m.freshForTests();
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 102) return;
            com.jrpetty.mcassistant.entity.Job j = m.peekJob();
            if (j != null && j.type() == com.jrpetty.mcassistant.entity.Job.Type.BUILD) { m.clearQueue(); return; }   // (a town of one: nobody else to call to its building)
            if (j != null && j.type() == com.jrpetty.mcassistant.entity.Job.Type.MINE && did[0].isEmpty()) did[0] = j.arg() + " at tick " + t;
            if (!did[0].isEmpty() || t >= 600) {
                Kit.log("[VT] mw19 its first job: " + did[0] + "; " + m.debugLine());
                helper.assertTrue(did[0].startsWith(MineWorks.ARG), "on with its shift: " + did[0]);
                helper.succeed();
            }
        });
    }

    /** [props462] Sets of timber down a drift: one in twenty-four blocks of sound rock, none while the homes wait on logs, one in eight under earth and gravel. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "mw20_sets_of_timber")
    public static void mw20_sets_of_timber(GameTestHelper helper) {
        Rig r = rig(helper, 5582000, 1);
        BlockPos spot = new BlockPos(r.sx() + 20, TOP - 20, r.sz());
        Kit.hold(r.level(), spot.getX(), spot.getZ(), 16);
        helper.runAtTickTime(20, () -> {
            stone(r.level(), spot.getX() - 3, spot.getY() - 1, spot.getZ() - 3, spot.getX() + 3, spot.getY() + 6, spot.getZ() + 3);
            int[] got = new int[4];
            for (int k = 0; k < 4; k++) {                                       // sound rock, gravel; and the same with the homes waiting on logs
                r.level().setBlock(spot.above(2), (k % 2 == 0 ? net.minecraft.world.level.block.Blocks.STONE : net.minecraft.world.level.block.Blocks.GRAVEL).defaultBlockState(), 2);
                com.jrpetty.mcassistant.entity.Villages.timberShortForTests(r.v(), k >= 2);
                for (int i = 0; i < 96; i += 8) if (MineWorks.setWantedForTests(r.level(), r.v(), spot, i)) got[k]++;
            }
            com.jrpetty.mcassistant.entity.Villages.timberShortForTests(r.v(), false);
            Kit.log("[VT] mw20 sets in ninety-six blocks: " + java.util.Arrays.toString(got));
            helper.assertTrue(got[0] == 4 && got[1] == 12 && got[2] == 0 && got[3] == 12, "4, 12, 0, 12: " + java.util.Arrays.toString(got));
            helper.succeed();
        });
    }

    /** [climb87] A folk shut in solid rock on every side digs its head free and lives. */
    @GameTest(template = "empty", timeoutTicks = 700, batch = "mw10_dug_free")
    public static void mw10_dug_free(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> one = MineSiteGameTests.town(level, 5478000, 40, 1, StationTask.MINE);
        VillageFolkEntity m = one.get(0);
        BlockPos c = m.blockPosition().offset(12, 0, 0);
        final float[] least = { 100.0F };
        helper.runAtTickTime(5, () -> {
            stone(level, c.getX() - 5, c.getY() - 1, c.getZ() - 5, c.getX() + 5, c.getY() + 9, c.getZ() + 5);
            m.getInventoryItems().clear();
            m.setHealth(m.getMaxHealth());
            m.teleportTo(c.getX() + 0.5, c.getY() + 2, c.getZ() + 0.5);
        });
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10) return;
            least[0] = Math.min(least[0], m.getHealth());
            if (t % 100 == 0) Kit.log("[VT] mw10 @" + t + " hp " + m.getHealth() + " in a wall " + m.isInWall() + " at " + m.blockPosition().toShortString());
            if (!m.isAlive()) { helper.fail("died shut in the rock at " + t); return; }
            if (t >= 400) {
                Kit.log("[VT] mw10 at " + t + ": hp " + m.getHealth() + ", the least " + least[0] + " of " + m.getMaxHealth());
                helper.assertTrue(!m.isInWall(), "its head free");
                helper.assertTrue(least[0] > m.getMaxHealth() - 6.0F, "and not much the worse for it: " + least[0]);
                helper.succeed();
            }
        });
    }

    /**
     * [works98] Gravel come down across a drift already cut, six blocks of it, two high and more lying on top: the miner digs it out
     * and goes on with its face. It stood at the foot of it three minutes, was sent up, and the next was sent to the same spot.
     */
    @GameTest(template = "empty", timeoutTicks = 12000, batch = "mw11_gravel_fall")
    public static void mw11_gravel_fall(GameTestHelper helper) {
        Rig r = rig(helper, 3832000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        MineDemand.stockForTests(r.v, plenty());
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 88);
        MineWorks.pinForTests(r.v, Direction.NORTH);
        int y = level(r, MineWorks.COAL, Blocks.IRON_ORE, 20, m);
        m.teleportTo(r.sx - 6 + 0.5, y, r.sz - 6 + 0.5);
        fast(level);
        final int[] tick = { 0 }, fell = { 0, 0, 0 };
        final int gaveUp = WorksGoal.GAVE_UP;
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            // Nor has it any stores to take a load up to from here: sent back to its face, not left walking for them.
            if (m.peekJob() != null && m.peekJob().type() == Job.Type.DEPOSIT) m.interject(Job.mine(m.workZone() != null ? m.workZone().depth() : 16, MineWorks.ARG));
            List<int[]> drifts = MineWorks.driftsForTests(level, r.v);
            int[] d = drifts.isEmpty() ? null : drifts.get(0);
            if (fell[0] == 0) {
                if (d == null || d[3] < 14) {
                    if (tick[0] > 6000) helper.fail("no drift to bring the gravel down in: " + m.debugLine());
                    return false;
                }
                // Back at the landing, and the roof down over cells five to ten of its drift.
                m.teleportTo(r.sx - 6 + 0.5, y, r.sz - 6 + 0.5);
                m.getNavigation().stop();
                List<BlockPos> cells = MineWorks.cellsForTests(level, r.v, MineWorks.COAL);
                for (int i = 4; i < 10; i++) for (int h = 0; h < 3; h++) level.setBlock(cells.get(i).above(h), Blocks.GRAVEL.defaultBlockState(), 2);
                fell[0] = tick[0];
                fell[1] = WorksGoal.countsForTests()[0];
                fell[2] = d[3];
                return false;
            }
            boolean on = d != null && d[3] > fell[2];
            if (!on && tick[0] - fell[0] < 4000) return false;
            List<BlockPos> cells = MineWorks.cellsForTests(level, r.v, MineWorks.COAL);
            int shut = 0;
            // (Shut: no way through on foot. One block of it left on the floor with the roof gone over it is stepped over, and was, one run in ten.)
            for (int i = 4; i < 10; i++) {
                BlockPos c = cells.get(i);
                if (!clear(level, c.above()) || !clear(level, c) && !clear(level, c.above(2))) shut++;
            }
            StringBuilder left = new StringBuilder();
            for (int i = 3; i < 11; i++) for (int h = 0; h < 4; h++) {
                net.minecraft.world.level.block.state.BlockState bs = level.getBlockState(cells.get(i).above(h));
                if (!bs.isAir()) left.append(' ').append(i).append('+').append(h).append('=').append(bs.getBlock().getName().getString().replace(' ', '_'));
            }
            for (String hop : WorksGoal.hopsForTests()) Kit.log("[VT] mw11   hop: " + hop);
            Kit.log("[VT] mw11 the cells " + cells.get(3).toShortString() + " to " + cells.get(10).toShortString() + ":" + left);
            Kit.log("[VT] mw11 " + (tick[0] - fell[0]) + " ticks after the fall: the drift " + fell[2] + " then " + (d == null ? "-" : d[3]) + " long, " + shut
                + " of six cells still shut, " + WorksGoal.FALLS + " blocks of the fall dug, " + (WorksGoal.GAVE_UP - gaveUp) + " pieces given up, hops "
                + WorksGoal.countsForTests()[3] + "; " + WorksGoal.stateForTests(m) + " " + m.debugLine());
            helper.assertTrue(on, "the drift driven on past the fall");
            helper.assertTrue(shut == 0, "the fall dug out: " + shut + " cells still shut");
            helper.assertTrue(WorksGoal.GAVE_UP == gaveUp, "nothing given up over it");
            done(helper);
            return true;
        });
    }

    /**
     * [plug483] A plug across a drift with water against it: nothing beyond it is given out, and its face is closed. (Every miner of a town's coal was sent
     * down to one such face in turn, stood at the plug three minutes and came up again, for days.)
     */
    @GameTest(template = "empty", timeoutTicks = 4000, batch = "mw22_a_plug_against_water")
    public static void mw22_a_plug_against_water(GameTestHelper helper) {
        Rig r = rig(helper, 5590000, 2);
        ServerLevel level = r.level;
        Villages.ageForTests(r.v, Villages.Age.IRON);
        VillageFolkEntity miner = r.miners.get(0);
        level(r, MineWorks.COAL, Blocks.STONE, 0, miner);
        BlockPos end = MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, Direction.NORTH, 26);
        for (Direction d : new Direction[]{ Direction.SOUTH, Direction.EAST, Direction.WEST }) MineWorks.caveDriftForTests(level, r.v, MineWorks.COAL, d, 2);
        MineWorks.openFacesForTests(level, r.v);
        MineWorks.holdShaftForTests(r.v);
        BlockPos plug = end.offset(0, 0, 7);                                                         // (its nineteenth cell)
        helper.runAfterDelay(40, () -> {
            int[] z = new int[2];
            char[] face = new char[2];
            for (int i = 0; i < 2; i++) {
                if (i == 1) {
                    for (int h = 0; h < 2; h++) level.setBlock(plug.above(h), Blocks.COBBLESTONE.defaultBlockState(), 2);
                    level.setBlock(plug.above().east(), Blocks.WATER.defaultBlockState(), 2);
                    MineWorks.openFacesForTests(level, r.v);
                }
                miner.moveTo(end.getX() + 0.5, end.getY(), end.getZ() + 4.5);
                MineWorks.Task t = MineWorks.next(level, miner);
                z[i] = t == null || t.cells.isEmpty() ? Integer.MIN_VALUE : t.cells.get(0).getZ() - plug.getZ();
                face[i] = (char) MineWorks.driftsForTests(level, r.v).get(0)[7];
                Kit.log("mw22 " + (i == 0 ? "open" : "plugged") + ": " + (t == null ? "nothing" : t.kind + " at " + t.cells.get(0).toShortString()) + ", its face " + face[i]);
                if (t != null) MineWorks.release(r.v, t, miner.getUUID());
            }
            helper.assertTrue(z[0] < 0 && face[0] == '-', "beyond where the plug goes, before it is there: " + z[0]);
            helper.assertTrue(z[1] > 0 && face[1] == 'w', "this side of the plug, and the face beyond it closed: " + z[1] + ", " + face[1]);
            helper.succeed();
        });
    }

    /** [plug483] A plug of cobblestone left across a drift with no water behind it any more: the miner takes it out and goes on with its face. */
    @GameTest(template = "empty", timeoutTicks = 12000, batch = "mw23_a_dry_plug")
    public static void mw23_a_dry_plug(GameTestHelper helper) {
        Rig r = rig(helper, 5594000, 1);
        ServerLevel level = r.level;
        VillageFolkEntity m = r.miners.get(0);
        MineDemand.stockForTests(r.v, plenty());
        kit(m, Items.IRON_PICKAXE);
        zone(r, m, 88);
        MineWorks.pinForTests(r.v, Direction.NORTH);
        int y = level(r, MineWorks.COAL, Blocks.IRON_ORE, 20, m);
        m.teleportTo(r.sx - 6 + 0.5, y, r.sz - 6 + 0.5);
        fast(level);
        final int[] tick = { 0 }, fell = { 0, 0, 0 };
        final int gaveUp = WorksGoal.GAVE_UP;
        MineSiteGameTests.each(helper, () -> {
            tick[0]++;
            keepAtIt(r, m);
            // Nor has it any stores to take a load up to from here: sent back to its face, not left walking for them.
            if (m.peekJob() != null && m.peekJob().type() == Job.Type.DEPOSIT) m.interject(Job.mine(m.workZone() != null ? m.workZone().depth() : 16, MineWorks.ARG));
            List<int[]> drifts = MineWorks.driftsForTests(level, r.v);
            int[] d = drifts.isEmpty() ? null : drifts.get(0);
            if (fell[0] == 0) {
                if (d == null || d[3] < 14) {
                    if (tick[0] > 6000) helper.fail("no drift to bring the gravel down in: " + m.debugLine());
                    return false;
                }
                // Back at the landing, and a plug across its drift at cell eight.
                m.teleportTo(r.sx - 6 + 0.5, y, r.sz - 6 + 0.5);
                m.getNavigation().stop();
                List<BlockPos> cells = MineWorks.cellsForTests(level, r.v, MineWorks.COAL);
                for (int h = 0; h < 2; h++) level.setBlock(cells.get(7).above(h), Blocks.COBBLESTONE.defaultBlockState(), 2);
                fell[0] = tick[0];
                fell[1] = WorksGoal.countsForTests()[0];
                fell[2] = d[3];
                return false;
            }
            boolean on = d != null && d[3] > fell[2];
            if (!on && tick[0] - fell[0] < 4000) return false;
            List<BlockPos> cells = MineWorks.cellsForTests(level, r.v, MineWorks.COAL);
            int shut = 0;
            // (Shut: no way through on foot. One block of it left on the floor with the roof gone over it is stepped over, and was, one run in ten.)
            for (int i = 4; i < 10; i++) {
                BlockPos c = cells.get(i);
                if (!clear(level, c.above()) || !clear(level, c) && !clear(level, c.above(2))) shut++;
            }
            StringBuilder left = new StringBuilder();
            for (int i = 3; i < 11; i++) for (int h = 0; h < 4; h++) {
                net.minecraft.world.level.block.state.BlockState bs = level.getBlockState(cells.get(i).above(h));
                if (!bs.isAir()) left.append(' ').append(i).append('+').append(h).append('=').append(bs.getBlock().getName().getString().replace(' ', '_'));
            }
            for (String hop : WorksGoal.hopsForTests()) Kit.log("[VT] mw23   hop: " + hop);
            Kit.log("[VT] mw23 the cells " + cells.get(3).toShortString() + " to " + cells.get(10).toShortString() + ":" + left);
            Kit.log("[VT] mw23 " + (tick[0] - fell[0]) + " ticks after the fall: the drift " + fell[2] + " then " + (d == null ? "-" : d[3]) + " long, " + shut
                + " of six cells still shut, " + WorksGoal.FALLS + " blocks of the fall dug, " + (WorksGoal.GAVE_UP - gaveUp) + " pieces given up, hops "
                + WorksGoal.countsForTests()[3] + "; " + WorksGoal.stateForTests(m) + " " + m.debugLine());
            helper.assertTrue(on, "the drift driven on past the plug");
            helper.assertTrue(shut == 0, "the plug taken out: " + shut + " cells still shut");
            helper.assertTrue(WorksGoal.GAVE_UP == gaveUp, "nothing given up over it");
            done(helper);
            return true;
        });
    }
}
