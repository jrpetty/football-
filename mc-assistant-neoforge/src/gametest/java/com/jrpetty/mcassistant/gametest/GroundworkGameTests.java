package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageBoardBlock;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Blink;
import com.jrpetty.mcassistant.entity.GroundCrew;
import com.jrpetty.mcassistant.entity.Terraform;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [convert] A town's ground made ready for its pieces and its buildings (entity/GroundCrew), in an ordinary town founded
 * where it stands on rough ground: lumpy, overgrown, a slope, trees on the plot, snow, desert. The board waits for its
 * plot; the plot comes out flush under it, its edge feathered out to the land a block at a time, every top dressed in the
 * land's own soil (no dirt left showing), and every tree in the way felled whole (no leaves left hanging). Where a player
 * can see it, a folk of the town digs it a block at a time and nobody is ever seen to jump; where nobody can, it is done at
 * once.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class GroundworkGameTests {

    private static final String EMPTY = "empty";
    static final int X = -3_300_000 + 12000, Z = -3_300_000;

    enum Rough { LUMPY, SLOPE, TREES, SNOW, DESERT }

    /** Lumpy, overgrown meadow, nobody watching: the plot is made ready at once and the board goes up on it. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "gw01_lumpy")
    public static void gw01_lumpy(GameTestHelper helper) {
        unseen(helper, "gw01", X, Z, Rough.LUMPY);
    }

    /** A hillside: the plot cut into it and built out of it, its edges graded, no sheer face. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "gw02_slope")
    public static void gw02_slope(GameTestHelper helper) {
        unseen(helper, "gw02", X, Z + 1000, Rough.SLOPE);
    }

    /** A wood: the trees on the plot felled whole (no leaves left hanging), the logs to the stores, a sapling set again. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "gw03_trees")
    public static void gw03_trees(GameTestHelper helper) {
        unseen(helper, "gw03", X, Z + 2000, Rough.TREES);           // (it counts from nothing: GroundCrew.resetForTests)
        helper.assertTrue(GroundCrew.felled > 0, "trees in the way were felled");
    }

    /** Snowy ground: the plot topped with grass under snow, as the land round it is. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "gw04_snow")
    public static void gw04_snow(GameTestHelper helper) {
        unseen(helper, "gw04", X, Z + 3000, Rough.SNOW);
    }

    /** Desert: the plot topped with sand. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "gw05_desert")
    public static void gw05_desert(GameTestHelper helper) {
        unseen(helper, "gw05", X, Z + 4000, Rough.DESERT);
    }

    /**
     * A player standing by: the board waits while a folk of the town walks to the plot and digs and fills it a block at a
     * time; then it goes up. Nobody jumps in the player's sight.
     */
    @GameTest(template = EMPTY, timeoutTicks = 9000, batch = "gw06_by_hand")
    public static void gw06_by_hand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        GroundCrew.resetForTests();
        TownJobs.instantForTests(false);
        Blink.reset();
        level.setDayTime(1000);
        final int cx = X, cz = Z + 5000;
        Kit.hold(level, cx, cz, 72);
        Kit.prepare(level, cx, cz, 72);
        int surface = Kit.surface(level, cx, cz).getY();
        rough(level, cx, cz, 40, surface, Rough.LUMPY);
        BlinkGameTests.watcher(helper, level, cx + 0.5, surface + 2, cz + 20.5);
        BlockPos heart = Kit.surface(level, cx, cz);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null && first.ownerId() != null, "a town is founded");
        Villages.Village v = Villages.get(first.ownerId());
        for (int i = 0; i < 6; i++) VillageFolkSpawnerBlock.raise(level, Kit.surface(level, cx + 2 + i, cz + 3), 0.0F);
        helper.assertTrue(VillageBoards.boardOf(v.id()) == null && VillageBoards.waitingForGround(v.id()),
            "the board waits while its ground is made ready (a player can see it)");
        final long hand0 = GroundCrew.byHand;
        final int[] t = { 0 };
        helper.onEachTick(() -> {
            t[0]++;
            if (level.getDayTime() % 24000L > 11000L) level.setDayTime(1000);       // the town's works are done by day
            if (t[0] % 600 == 0) {
                VillageFolkEntity hand = TownJobs.handAt(level, v.id(), GroundCrew.WORKS);
                Kit.log("gw06 @" + t[0] + " by hand " + (GroundCrew.byHand - hand0) + ", board " + VillageBoards.boardOf(v.id())
                    + ", hand " + (hand == null ? "none" : hand.debugLine()) + ", seen jumps " + Blink.seenJumps());
            }
            if (VillageBoards.boardOf(v.id()) == null) return;
            try {
                List<String> problems = new ArrayList<>();
                checkPlot(level, v, Rough.LUMPY, problems);
                long dug = GroundCrew.byHand - hand0;
                Kit.log("gw06 the board up after " + t[0] + " ticks; " + dug + " blocks by hand, " + GroundCrew.quickly + " at once; seen jumps "
                    + Blink.seenJumps() + "; problems " + problems);
                for (String l : Blink.seenLines()) Kit.log("gw06 seen: " + l);
                helper.assertTrue(dug > 0, "folk dug the plot by hand: " + dug);
                helper.assertTrue(Blink.seenJumps() == 0, "nobody jumped in the player's sight: " + Blink.seenJumps());
                helper.assertTrue(problems.isEmpty(), "gw06: " + problems);
                helper.succeed();
            } finally {
                TownJobs.instantForTests(true);
            }
        });
    }

    /**
     * [0.383.0] A block of flats' lot, hundreds of blocks of digging and filling, where a player can see it: more than one hand at it
     * (one did it all, a day and a half, with the builder stood by), and it comes out as flat as with one.
     */
    @GameTest(template = EMPTY, timeoutTicks = 12000, batch = "gw08_many_hands")
    public static void gw08_many_hands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        GroundCrew.resetForTests();
        TownJobs.instantForTests(false);
        Blink.reset();
        level.setDayTime(1000);
        final int cx = X, cz = Z + 7000;
        Kit.hold(level, cx, cz, 72);
        Kit.prepare(level, cx, cz, 72);
        int surface = Kit.surface(level, cx, cz).getY();
        BlockPos heart = Kit.surface(level, cx, cz);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null && first.ownerId() != null, "a town is founded");
        Villages.Village v = Villages.get(first.ownerId());
        for (int i = 0; i < 11; i++) VillageFolkSpawnerBlock.raise(level, Kit.surface(level, cx - 4 + i, cz + 6), 0.0F);
        BlockPos anchor = new BlockPos(cx + 34, surface, cz - 30);             // (off the street out of the square, which the town lays)
        rough(level, cx + 34, cz - 30, 22, surface, Rough.LUMPY);
        BlinkGameTests.watcher(helper, level, cx + 14.5, surface + 2, cz - 12.5);
        Villages.Site site = new Villages.Site(anchor, Direction.SOUTH, 0);
        final String what = "terrace";
        final int[] t = { 0 }, most = { 0 };
        final long hand0 = GroundCrew.byHand;
        final Set<java.util.UUID> hands = new HashSet<>();
        helper.onEachTick(() -> {
            t[0]++;
            if (level.getDayTime() % 24000L > 11000L) level.setDayTime(1000);
            boolean ready = GroundCrew.lotReady(level, v, what, site);
            Set<java.util.UUID> now = new HashSet<>();
            for (int lane = 0; lane < 4; lane++) {
                for (int m = 0; m <= 3; m++) {
                    VillageFolkEntity h = TownJobs.handAt(level, v.id(), GroundCrew.WORKS + (lane == 0 ? "" : "/" + lane) + (m == 0 ? "" : "+" + m));
                    if (h != null) now.add(h.getUUID());
                }
            }
            hands.addAll(now);
            most[0] = Math.max(most[0], now.size());
            if (t[0] % 600 == 0) Kit.log("gw08 @" + t[0] + " by hand " + (GroundCrew.byHand - hand0) + ", " + now.size() + " at it, " + GroundCrew.statusForTests(v.id()));
            if (!ready) return;
            try {
                int[] box = com.jrpetty.mcassistant.entity.goal.BuildGoal.box(what, anchor, Direction.SOUTH, false);
                Set<Long> pad = new HashSet<>();
                for (int x = box[0]; x <= box[1]; x++) for (int z = box[2]; z <= box[3]; z++) pad.add(BlockPos.asLong(x, 0, z));
                List<String> problems = new ArrayList<>();
                checkPad(level, pad, anchor.getY() - 1, 2, Blocks.GRASS_BLOCK, problems);
                Kit.log("gw08 the lot ready after " + t[0] + " ticks, " + (GroundCrew.byHand - hand0) + " blocks by hand, at most " + most[0]
                    + " at once, " + hands.size() + " in all; earth from the spoil " + GroundCrew.fromSpoil + ", the stores " + GroundCrew.fromStores
                    + ", the land about " + GroundCrew.borrowed + ", none for " + GroundCrew.unfilled + "; seen jumps " + Blink.seenJumps() + "; problems " + problems);
                helper.assertTrue(most[0] >= 2, "more than one hand at a big lot: " + most[0]);
                helper.assertTrue(problems.isEmpty(), "gw08: " + problems);
                helper.assertTrue(Blink.seenJumps() == 0, "nobody jumped in the player's sight: " + Blink.seenJumps());
                helper.succeed();
            } finally {
                TownJobs.instantForTests(true);
            }
        });
    }

    /**
     * [0.383.0] A house's lot in a hollow, with no high ground on it to fill it from and nothing in the stores: filled out of the land
     * round about, level, and that land taken down evenly (it was dug two and three deep at one corner of the ring round the lot,
     * over and over, and a hollow bigger than that corner gave was left a hollow).
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "gw09_no_pit")
    public static void gw09_no_pit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        GroundCrew.resetForTests();
        final int cx = X, cz = Z + 8000;
        Kit.hold(level, cx, cz, 96);
        Kit.prepare(level, cx, cz, 96);
        int surface = Kit.surface(level, cx, cz).getY();
        Villages.Village v = Villages.found(level, Kit.surface(level, cx, cz));
        BlockPos anchor = new BlockPos(cx + 44, surface, cz - 34);
        int[] box = com.jrpetty.mcassistant.entity.goal.BuildGoal.box("house", anchor, Direction.SOUTH, false);
        int hollow = 0;
        for (int x = box[0] - 2; x <= box[1] + 2; x++) for (int z = box[2] - 2; z <= box[3] + 2; z++) {
            level.setBlock(new BlockPos(x, surface - 1, z), Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x, surface - 2, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            hollow++;
        }
        boolean ready = GroundCrew.lotReady(level, v, "house", new Villages.Site(anchor, Direction.SOUTH, 0));
        Set<Long> pad = new HashSet<>();
        for (int x = box[0]; x <= box[1]; x++) for (int z = box[2]; z <= box[3]; z++) pad.add(BlockPos.asLong(x, 0, z));
        List<String> problems = new ArrayList<>();
        checkPad(level, pad, anchor.getY() - 1, 2, Blocks.GRASS_BLOCK, problems);
        int lowest = surface, taken = 0;
        for (int x = box[0] - 44; x <= box[1] + 44; x++) for (int z = box[2] - 44; z <= box[3] + 44; z++) {
            if (pad.contains(BlockPos.asLong(x, 0, z))) continue;
            int g = Terraform.groundY(level, x, z);
            lowest = Math.min(lowest, g);
            if (g < surface - 1) taken++;
        }
        Kit.log("gw09 a hollow of " + hollow + ": ready " + ready + ", earth from the land about " + GroundCrew.borrowed + ", none for " + GroundCrew.unfilled
            + "; the lowest of the land " + (surface - 1 - lowest) + " down, " + taken + " columns of it; problems " + problems);
        helper.assertTrue(ready && problems.isEmpty(), "gw09 the lot level: " + ready + ", " + problems);
        helper.assertTrue(GroundCrew.borrowed >= pad.size() && GroundCrew.unfilled == 0, "every hole filled out of the land about: " + GroundCrew.borrowed + ", none for " + GroundCrew.unfilled);
        helper.assertTrue(lowest >= surface - 2, "no pit in the land it came off: " + (surface - 1 - lowest) + " down");
        helper.succeed();
    }

    /** A house's lot on lumpy ground: brought level under its footing and graded round it before the builder starts. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "gw07_lot")
    public static void gw07_lot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        GroundCrew.resetForTests();
        final int cx = X, cz = Z + 6000;
        Kit.hold(level, cx, cz, 64);
        Kit.prepare(level, cx, cz, 64);
        int surface = Kit.surface(level, cx, cz).getY();
        Villages.Village v = Villages.found(level, Kit.surface(level, cx, cz));
        rough(level, cx + 30, cz, 18, surface, Rough.LUMPY);
        BlockPos anchor = new BlockPos(cx + 30, surface, cz);
        Villages.Site site = new Villages.Site(anchor, Direction.SOUTH, 0);
        boolean ready = GroundCrew.lotReady(level, v, "house", site);
        int[] box = com.jrpetty.mcassistant.entity.goal.BuildGoal.box("house", anchor, Direction.SOUTH, false);
        Set<Long> pad = new HashSet<>();
        for (int x = box[0]; x <= box[1]; x++) for (int z = box[2]; z <= box[3]; z++) pad.add(BlockPos.asLong(x, 0, z));
        List<String> problems = new ArrayList<>();
        checkPad(level, pad, anchor.getY() - 1, 2, Blocks.GRASS_BLOCK, problems);
        Kit.log("gw07 the lot ready " + ready + "; problems " + problems);
        helper.assertTrue(ready, "the lot is made ready (nobody watching: at once)");
        helper.assertTrue(problems.isEmpty(), "gw07: " + problems);
        helper.succeed();
    }

    // ============================================================== the work

    private static void unseen(GameTestHelper helper, String tag, int cx, int cz, Rough rough) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        GroundCrew.resetForTests();
        Kit.hold(level, cx, cz, 72);
        Kit.prepare(level, cx, cz, 72);
        int surface = Kit.surface(level, cx, cz).getY();
        rough(level, cx, cz, 44, surface, rough);
        BlockPos heart = Kit.surface(level, cx, cz);
        Villages.Village v = Villages.found(level, heart);
        List<String> problems = new ArrayList<>();
        checkPlot(level, v, rough, problems);
        Kit.log(tag + " " + rough + ": board " + VillageBoards.boardOf(v.id()) + " facing " + VillageBoards.facingOf(v.id())
            + "; " + GroundCrew.quickly + " blocks at once, felled " + GroundCrew.felled + ", replanted " + GroundCrew.replanted
            + "; problems " + problems);
        ConvertGameTests.map(level, tag, heart, 30);
        helper.assertTrue(GroundCrew.quickly > 0 || rough == Rough.SLOPE, "the ground was worked for the board");
        helper.assertTrue(problems.isEmpty(), tag + " " + rough + ": " + problems);
        helper.succeed();
    }

    /** The board's plot: its row and the two in front of it flush, the ring round it graded, its tops the land's soil. */
    static void checkPlot(ServerLevel level, Villages.Village v, Rough rough, List<String> problems) {
        BlockPos a = VillageBoards.boardOf(v.id());
        Direction f = VillageBoards.facingOf(v.id());
        if (a == null || f == null) { problems.add("no board"); return; }
        if (!(level.getBlockState(a).getBlock() instanceof VillageBoardBlock)) problems.add("no board panel at " + a.toShortString());
        Direction right = f.getCounterClockWise();
        Set<Long> pad = new HashSet<>();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            for (int j = 0; j <= 2; j++) {
                BlockPos col = a.relative(right, c).relative(f, j);
                pad.add(BlockPos.asLong(col.getX(), 0, col.getZ()));
                int g = Terraform.groundY(level, col.getX(), col.getZ());
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
            }
        }
        if (a.getY() - 2 != hi) problems.add("the board stands " + (a.getY() - 2 - hi) + " off its plot");
        Block soil = rough == Rough.DESERT ? Blocks.SAND : Blocks.GRASS_BLOCK;
        checkPad(level, pad, hi, 3, soil, problems);
        if (rough == Rough.SNOW) {
            BlockPos m = a.relative(right, VillageBoardBlock.WIDE / 2).relative(f, 2);
            int g = Terraform.groundY(level, m.getX(), m.getZ());
            if (!level.getBlockState(m.atY(g + 1)).is(Blocks.SNOW)) problems.add("no snow on the plot as on the land round it");
        }
    }

    /** A pad flush at {@code top}, a ring {@code ring} wide round it with no step over a block, every top the land's soil, no
     *  leaves left hanging and no log left standing in it. */
    static void checkPad(ServerLevel level, Set<Long> pad, int top, int ring, Block soil, List<String> problems) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long c : pad) {
            int x = BlockPos.getX(c), z = BlockPos.getZ(c);
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z);
        }
        Map<Long, Integer> g = new HashMap<>();
        for (int x = x0 - ring - 1; x <= x1 + ring + 1; x++) {
            for (int z = z0 - ring - 1; z <= z1 + ring + 1; z++) g.put(BlockPos.asLong(x, 0, z), Terraform.groundY(level, x, z));
        }
        int bad = 0;
        for (long c : pad) {
            if (g.get(c) != top && bad++ < 3) problems.add("the pad is not flush at " + BlockPos.getX(c) + "," + BlockPos.getZ(c) + ": " + g.get(c) + " for " + top);
        }
        int steps = 0, scars = 0;
        for (int x = x0 - ring; x <= x1 + ring; x++) {
            for (int z = z0 - ring; z <= z1 + ring; z++) {
                long k = BlockPos.asLong(x, 0, z);
                int h = g.get(k);
                BlockState t = level.getBlockState(new BlockPos(x, h, z));
                if ((t.is(Blocks.DIRT) || t.is(Blocks.ROOTED_DIRT)) && scars++ < 3) problems.add("dirt left showing at " + x + "," + h + "," + z);
                if (soil == Blocks.SAND && pad.contains(k) && !t.is(Blocks.SAND) && scars++ < 3) problems.add("not sand on the pad at " + x + "," + z + ": " + t);
                if (pad.contains(k)) continue;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    long n = BlockPos.asLong(x + d.getStepX(), 0, z + d.getStepZ());
                    int nd = Math.max(Math.max(x0 - (x + d.getStepX()), (x + d.getStepX()) - x1), Math.max(z0 - (z + d.getStepZ()), (z + d.getStepZ()) - z1));
                    int md = Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1));
                    if (nd >= md || !g.containsKey(n)) continue;           // toward the pad only
                    if (Math.abs(g.get(n) - h) > 1 && steps++ < 3) problems.add("a step of " + Math.abs(g.get(n) - h) + " at " + x + "," + z);
                }
            }
        }
        // No leaves left hanging, no logs left in the plot.
        for (int x = x0 - ring - 4; x <= x1 + ring + 4; x++) {
            for (int z = z0 - ring - 4; z <= z1 + ring + 4; z++) {
                int h = Terraform.groundY(level, x, z);
                for (int y = h + 1; y <= h + 12; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = level.getBlockState(p);
                    boolean inPlot = x >= x0 - ring && x <= x1 + ring && z >= z0 - ring && z <= z1 + ring;
                    if (s.is(BlockTags.LOGS) && !boardPost(level, p) && inPlot) { problems.add("a log left in the plot at " + p.toShortString()); return; }   // [organic4] (the board's posts are the town's own logs)
                    if (s.is(BlockTags.LEAVES) && !s.getValue(LeavesBlock.PERSISTENT) && !reachesLog(level, p)) {
                        problems.add("leaves left hanging at " + p.toShortString());
                        return;
                    }
                }
            }
        }
    }

    private static boolean reachesLog(ServerLevel level, BlockPos leaf) {
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        Map<BlockPos, Integer> d = new HashMap<>();
        q.add(leaf);
        d.put(leaf, 0);
        while (!q.isEmpty()) {
            BlockPos p = q.poll();
            int k = d.get(p);
            for (Direction dir : Direction.values()) {
                BlockPos n = p.relative(dir);
                BlockState s = level.getBlockState(n);
                if (s.is(BlockTags.LOGS)) return true;
                if (k < 6 && s.is(BlockTags.LEAVES) && !d.containsKey(n)) { d.put(n, k + 1); q.add(n); }
            }
        }
        return false;
    }

    // ============================================================== rough ground

    /** The flat test world made rough round a spot. */
    static void rough(ServerLevel level, int cx, int cz, int r, int surface, Rough kind) {
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                int h = switch (kind) {
                    case LUMPY, SNOW, DESERT -> Math.floorMod(x + 2 * z, 3) - 1 + (Math.floorMod(x * 5 + z * 3, 7) == 0 ? 1 : 0);
                    case SLOPE -> Math.max(-1, Math.min(3, Math.floorDiv(x - cx, 4))) + (Math.floorMod(x + 2 * z, 3) == 0 ? 1 : 0);
                    case TREES -> 0;
                };
                BlockPos top = new BlockPos(x, surface - 1, z);
                Block soil = kind == Rough.DESERT ? Blocks.SAND : Blocks.GRASS_BLOCK;
                Block under = kind == Rough.DESERT ? Blocks.SAND : Blocks.DIRT;
                level.setBlock(top.above(), Blocks.AIR.defaultBlockState(), 2);
                if (h >= 0) {
                    for (int i = 0; i < h; i++) level.setBlock(top.above(i), under.defaultBlockState(), 2);
                    level.setBlock(top.above(h), soil.defaultBlockState(), 2);
                    if (kind == Rough.DESERT) for (int i = 1; i <= 3; i++) level.setBlock(top.below(i), Blocks.SAND.defaultBlockState(), 2);
                } else {
                    level.setBlock(top, Blocks.AIR.defaultBlockState(), 2);
                    level.setBlock(top.below(), soil.defaultBlockState(), 2);
                }
                int g = surface - 1 + h;
                BlockPos over = new BlockPos(x, g + 1, z);
                int k = Math.floorMod(x * 7 + z * 13, 11);
                if (kind == Rough.SNOW) level.setBlock(over, Blocks.SNOW.defaultBlockState(), 3);
                else if (kind == Rough.LUMPY && k < 2) level.setBlock(over, Blocks.SHORT_GRASS.defaultBlockState(), 2);
                else if (kind == Rough.LUMPY && k == 3) level.setBlock(over, Blocks.POPPY.defaultBlockState(), 2);
            }
        }
        if (kind == Rough.TREES || kind == Rough.LUMPY) {
            for (int x = cx - r + 3; x <= cx + r - 3; x += kind == Rough.TREES ? 5 : 13) {
                for (int z = cz - r + 3; z <= cz + r - 3; z += kind == Rough.TREES ? 5 : 11) {
                    if (Math.abs(x - cx) <= 2 && Math.abs(z - cz) <= 2) continue;
                    Kit.wildTree(level, x, z);
                }
            }
        }
    }

    /** [organic4] A log of a board's post: logs straight up from it to a panel of the town's board. */
    static boolean boardPost(ServerLevel level, BlockPos p) {
        BlockPos q = p;
        for (int i = 0; i < 4 && level.getBlockState(q).is(BlockTags.LOGS); i++) q = q.above();
        return level.getBlockState(q).getBlock() instanceof com.jrpetty.mcassistant.block.VillageBoardBlock;
    }
}
