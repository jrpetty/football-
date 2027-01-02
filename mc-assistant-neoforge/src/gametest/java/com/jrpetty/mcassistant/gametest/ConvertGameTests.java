package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.AssistantConfig;
import com.jrpetty.mcassistant.VillagerTakeover;
import com.jrpetty.mcassistant.block.VillageBoardBlock;
import com.jrpetty.mcassistant.entity.CivicSites;
import com.jrpetty.mcassistant.entity.Terraform;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Watch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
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
 * [convert] The villages of the game's own villagers, taken over (replaceVillagers) and made towns of the folk: where
 * the town's civic pieces go in a village that is already built (entity/CivicSites).
 *
 * <p>Each test lays down a real village of the game's own, the way the world builds one (/place structure), takes it
 * over the way a world with the takeover switched on does (the villagers swept up and made folk), and reads back where
 * the town put its heart, its board, its stores and its bell: on solid, level ground with room over it, in reach of the
 * paths on foot, against no house, by no door, on no path, field or water, and not one block of the villagers' houses,
 * wells or farms taken for it. A map of the ground round each is logged (Kit.log "map").
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class ConvertGameTests {

    private static final String EMPTY = "empty";
    static final int X = -3_300_000, Z = -3_300_000;

    // ============================================================== the villages, by kind

    /** A plains village on level ground. */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv01_plains")
    public static void cv01_plains(GameTestHelper helper) {
        village(helper, "cv01", "plains", X, Z, Ground.LEVEL);
    }

    /** A desert village (its houses of sandstone, which reads as earth: the houses' own ground is kept off all the same). */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv02_desert")
    public static void cv02_desert(GameTestHelper helper) {
        village(helper, "cv02", "desert", X, Z + 2000, Ground.LEVEL);
    }

    /** A savanna village. */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv03_savanna")
    public static void cv03_savanna(GameTestHelper helper) {
        village(helper, "cv03", "savanna", X, Z + 4000, Ground.LEVEL);
    }

    /** A taiga village (its houses' corner posts are logs: never felled as a tree). */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv04_taiga")
    public static void cv04_taiga(GameTestHelper helper) {
        village(helper, "cv04", "taiga", X, Z + 6000, Ground.LEVEL);
    }

    /** A snowy village. */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv05_snowy")
    public static void cv05_snowy(GameTestHelper helper) {
        village(helper, "cv05", "snowy", X, Z + 8000, Ground.LEVEL);
    }

    /** A plains village on hilly ground: the open ground between its houses rolling up and down a few blocks. */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv06_hilly")
    public static void cv06_hilly(GameTestHelper helper) {
        village(helper, "cv06", "plains", X + 4000, Z, Ground.HILLY);
    }

    /** A taiga village on hilly ground. */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv07_hilly_taiga")
    public static void cv07_hilly_taiga(GameTestHelper helper) {
        village(helper, "cv07", "taiga", X + 4000, Z + 2000, Ground.HILLY);
    }

    /**
     * A cramped village: every bit of open ground round its middle lumpy and grown over (humps and hollows a block or
     * two, saplings, small trees), so nowhere will do for the board as it is. The town clears and levels a plot for it,
     * wears a path to it, and says so in its chronicle; nothing but earth and what grows on it is moved.
     */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "cv08_cramped")
    public static void cv08_cramped(GameTestHelper helper) {
        village(helper, "cv08", "plains", X + 4000, Z + 4000, Ground.CRAMPED);
    }

    /**
     * A board already standing badly in an existing world (its ground dug out and flooded) is moved once to good
     * ground, and the town told; a board standing well is left where it is, and one moved is never moved again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cv09_moved_once")
    public static void cv09_moved_once(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int cx = X + 8000, cz = Z;
        Kit.hold(level, cx, cz, 80);
        Kit.prepare(level, cx, cz, 80);
        BlockPos heart = Kit.surface(level, cx, cz);
        Villages.Village v = Villages.found(level, heart);
        BlockPos good = VillageBoards.boardOf(v.id());
        helper.assertTrue(good != null, "the town has its board");
        // Standing well: left be.
        VillageBoards.lookAgainForTests(v.id());
        VillageBoards.keepNow(level, v);
        helper.assertTrue(good.equals(VillageBoards.boardOf(v.id())) && VillageBoards.broken(level, good) == null,
            "a board standing well is not moved");
        // Its ground dug out from under it and flooded: in water.
        Direction f = VillageBoards.facingOf(v.id());
        Direction right = f.getCounterClockWise();
        for (int c = -1; c <= VillageBoardBlock.WIDE; c++) {
            for (int j = 0; j <= 3; j++) {
                BlockPos col = good.relative(right, c).relative(f, j);
                int g = Terraform.groundY(level, col.getX(), col.getZ());
                for (int y = g - 2; y <= g; y++) level.setBlock(new BlockPos(col.getX(), y, col.getZ()), Blocks.WATER.defaultBlockState(), 3);
                BlockState over = level.getBlockState(new BlockPos(col.getX(), g + 1, col.getZ()));
                if (plant(over)) level.setBlock(new BlockPos(col.getX(), g + 1, col.getZ()), Blocks.AIR.defaultBlockState(), 3);
            }
        }
        String why = VillageBoards.broken(level, good);
        Kit.log("cv09 the board at " + good.toShortString() + " flooded: " + why);
        helper.assertTrue(why != null, "a board in water is seen to be standing badly");
        VillageBoards.lookAgainForTests(v.id());
        String did = VillageBoards.keepNow(level, v);
        BlockPos moved = VillageBoards.boardOf(v.id());
        Kit.log("cv09 " + did + ": now at " + moved + "; news " + Villages.news(v.id()));
        helper.assertTrue(moved != null && !moved.equals(good), "the board is moved off the water");
        helper.assertTrue(level.getBlockState(moved).getBlock() instanceof VillageBoardBlock, "and stands where it was moved to");
        helper.assertTrue(!(level.getBlockState(good).getBlock() instanceof VillageBoardBlock), "and not where it was");
        helper.assertTrue(VillageBoards.broken(level, moved) == null, "on good ground");
        boolean told = false;
        for (com.jrpetty.mcassistant.village.Chronicle.Entry n : com.jrpetty.mcassistant.village.Chronicle.of(v.id())) told |= n.text().contains("board was");
        helper.assertTrue(told, "the town is told");
        List<String> problems = new ArrayList<>();
        checkBoard(level, v, Map.of(), problems, false);
        helper.assertTrue(problems.isEmpty(), "the moved board stands well: " + problems);
        // Once only: flooded again, it is left.
        Direction f2 = VillageBoards.facingOf(v.id());
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            for (int j = 1; j <= 2; j++) {
                BlockPos col = moved.relative(f2.getCounterClockWise(), c).relative(f2, j);
                int g = Terraform.groundY(level, col.getX(), col.getZ());
                level.setBlock(new BlockPos(col.getX(), g, col.getZ()), Blocks.WATER.defaultBlockState(), 3);
            }
        }
        VillageBoards.lookAgainForTests(v.id());
        VillageBoards.keepNow(level, v);
        helper.assertTrue(moved.equals(VillageBoards.boardOf(v.id())), "a board is moved once in a town's life, not every time");
        helper.succeed();
    }

    // ============================================================== the work

    enum Ground { LEVEL, HILLY, CRAMPED }

    /** The village's own blocks being watched (who takes one, with the stack that did it, for the log). */
    private static final Map<Long, Block> WATCHED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int[] TRACED = { 0 };
    private static boolean listening;

    private static void listen() {
        if (listening) return;
        listening = true;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.NeighborNotifyEvent e) -> {
            Block was = WATCHED.get(e.getPos().asLong());
            if (was == null || e.getState().getBlock() == was || TRACED[0] >= 4) return;
            TRACED[0]++;
            StringBuilder st = new StringBuilder();
            for (StackTraceElement el : new Throwable().getStackTrace()) {
                String c = el.getClassName();
                if (c.contains("jrpetty") && !c.contains("ConvertGameTests")) st.append(" < ").append(el.getClassName().replace("com.jrpetty.mcassistant.", "")).append('.').append(el.getMethodName()).append(':').append(el.getLineNumber());
            }
            Kit.log("TRACE " + name(was) + " at " + e.getPos().toShortString() + " -> " + name(e.getState().getBlock()) + st);
        });
    }

    private static void village(GameTestHelper helper, String tag, String kind, int cx, int cz, Ground ground) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.hold(level, cx, cz, 128);
        Kit.prepare(level, cx, cz, 128);
        AssistantConfig.replaceVillagersForTests(true);
        VillagerTakeover.suspended = true;
        BlockPos at = Kit.surface(level, cx, cz);
        List<String> said = Kit.command(level, "place structure minecraft:village_" + kind + " " + cx + " " + at.getY() + " " + cz);
        Kit.log(tag + " " + kind + ": " + said);
        helper.assertTrue(said.toString().contains("Generated"), "the village is laid down: " + said);
        final int r = 100, y0 = at.getY() - 8, y1 = at.getY() + 24;
        Map<Long, Block> built = snapshot(level, cx, cz, r, y0, y1);
        BlockPos bell = CivicSites.nearestBell(level, at, 100);
        if (ground == Ground.HILLY) roll(level, at.getY(), cx, cz, r, built, 0.0, 3);
        if (ground == Ground.CRAMPED) {
            BlockPos mid = bell != null ? bell : at;
            roll(level, at.getY(), mid.getX(), mid.getZ(), 44, built, 1.0, 2);
            overgrow(level, mid.getX(), mid.getZ(), 44, built);
        }
        // What the ground was before the town touched it, everything in the box (for what was moved).
        BlockState[] before = scan(level, cx, cz, r, y0, y1);
        map(level, tag + "-before", bell != null ? bell : at, 44);
        // Who takes a block of the village's, and when (for the log: the first few, with the folk by them and what they do).
        final int[] told = { 0 };
        final List<Long> watch = new ArrayList<>();
        listen();
        WATCHED.clear();
        TRACED[0] = 0;
        for (Map.Entry<Long, Block> e : built.entrySet()) {
            if (isPathBlock(e.getValue()) || e.getValue() == Blocks.FARMLAND || isPlant(e.getValue())) continue;
            watch.add(e.getKey());
            WATCHED.put(e.getKey(), e.getValue());
        }
        helper.onEachTick(() -> {
            if (told[0] >= 3 || level.getGameTime() % 2 != 0) return;
            for (long k : new ArrayList<>(watch)) {
                BlockPos p = BlockPos.of(k);
                if (level.getBlockState(p).getBlock() == built.get(k)) continue;
                if (built.get(k) instanceof net.minecraft.world.level.block.CropBlock) continue;
                told[0]++;
                StringBuilder who = new StringBuilder();
                for (com.jrpetty.mcassistant.entity.VillageFolkEntity f : level.getEntitiesOfClass(com.jrpetty.mcassistant.entity.VillageFolkEntity.class, new AABB(p).inflate(6))) {
                    who.append(" | ").append(f.debugLine());
                }
                Kit.log(tag + " LOST " + name(built.get(k)) + " at " + p.toShortString() + " -> " + name(level.getBlockState(p).getBlock())
                    + " (tick " + level.getGameTime() + ")" + who);
                watch.remove(Long.valueOf(k));                                           // told once
                break;
            }
        });
        helper.runAtTickTime(10, () -> {
            int villagers = level.getEntitiesOfClass(Villager.class, new AABB(at).inflate(r)).size();
            VillagerTakeover.suspended = false;
            int turned = VillagerTakeover.sweep(level);
            Kit.log(tag + " " + villagers + " villagers, " + turned + " taken over");
            helper.assertTrue(turned > 0, "the villagers are taken over");
        });
        helper.runAtTickTime(60, () -> {
            try {
                List<String> problems = new ArrayList<>();
                Villages.Village v = Villages.nearest(level, at, 200);
                long here = Villages.every().stream().filter(t -> t.dim().equals(level.dimension())
                    && Math.max(Math.abs(t.centre().getX() - at.getX()), Math.abs(t.centre().getZ() - at.getZ())) <= 300).count();
                helper.assertTrue(v != null && here == 1, "one town is made of the village: " + here);
                Kit.log(tag + " town " + Villages.name(v.id()) + " heart " + v.centre().toShortString() + " bell " + bell
                    + " board " + VillageBoards.boardOf(v.id()) + " facing " + VillageBoards.facingOf(v.id()));
                map(level, tag + "-after", v.centre(), 44);
                checkHeart(level, v, built, problems);
                checkBoard(level, v, built, problems, true);
                // The bell: the villagers' own, rung where it hangs; no second one hung beside it.
                BlockPos rung = Watch.bell(level, v, true);
                if (bell != null && !bell.equals(rung)) problems.add("the alarm bell " + rung + " is not the villagers' bell at " + bell);
                // The stores chest of a town with none: where it would go.
                CivicSites.Plot stores = CivicSites.storesPlot(level, v);
                if (stores == null) problems.add("nowhere by the heart for the stores chest");
                else {
                    checkSmall(level, "the stores chest", stores, built, problems);
                    Kit.log(tag + " the stores chest would go at " + stores.origin().toShortString() + " (" + stores.verdict().why() + ")");
                }
                // Not one block of the villagers' houses, wells or farms moved.
                int lost = 0;
                for (Map.Entry<Long, Block> e : built.entrySet()) {
                    BlockState now = level.getBlockState(BlockPos.of(e.getKey()));
                    if (now.getBlock() == e.getValue()) continue;
                    if (e.getValue() == Blocks.FARMLAND || now.is(Blocks.FARMLAND)) continue;   // trodden or tilled by the folk
                    if (e.getValue() instanceof net.minecraft.world.level.block.CropBlock) continue;   // harvested
                    if (e.getValue() instanceof net.minecraft.world.level.block.StemBlock && (now.is(Blocks.WATER) || now.isAir())) continue;   // the farm's own water, over a seedling
                    if (isPathBlock(e.getValue()) && now.is(Blocks.DIRT)) continue;                // a worn path gone back to earth
                    if (lost++ < 8) problems.add("a block of the village's own (" + name(e.getValue()) + ") at "
                        + BlockPos.of(e.getKey()).toShortString() + " is now " + name(now.getBlock()));
                }
                // And everything the town moved was earth or what grows on it, or became the town's own pieces.
                int moved = 0, notNatural = 0;
                BlockState[] after = scan(level, cx, cz, r, y0, y1);
                int w = 2 * r + 1, h = y1 - y0 + 1;
                for (int i = 0; i < before.length; i++) {
                    if (before[i] == after[i]) continue;
                    moved++;
                    BlockState b = before[i];
                    BlockPos p = pos(i, cx, cz, r, y0, w, h);
                    if (b.isAir() || b.getBlock() == after[i].getBlock() || b.is(Blocks.FARMLAND) || b.is(BlockTags.CROPS)) continue;
                    if (b.is(Blocks.DIRT_PATH) && after[i].is(Blocks.DIRT)) continue;
                    if (Terraform.natural(b) && !built.containsKey(p.asLong())) continue;
                    if (notNatural++ < 6) problems.add("the town moved " + name(b.getBlock()) + " at " + p.toShortString()
                        + " (now " + name(after[i].getBlock()) + ")");
                }
                Kit.log(tag + " blocks changed in the village: " + moved + "; problems: " + problems);
                if (ground == Ground.CRAMPED) {
                    boolean cleared = false;
                    for (com.jrpetty.mcassistant.village.Chronicle.Entry n : com.jrpetty.mcassistant.village.Chronicle.of(v.id())) {
                        cleared |= n.text().contains("plot was cleared and levelled for the village board");
                    }
                    if (!cleared) problems.add("no plot was cleared for the board (the chronicle says nothing of it)");
                }
                helper.assertTrue(problems.isEmpty(), tag + " " + kind + ": " + problems);
            } catch (RuntimeException | AssertionError e) {
                AssistantConfig.replaceVillagersForTests(null);
                throw e;
            }
        });
        // The storehouse: its lot, once the town looks for one, off the villagers' houses, paths and fields.
        helper.runAtTickTime(400, () -> {
            try {
                List<String> problems = new ArrayList<>();
                Villages.Village v = Villages.nearest(level, at, 200);
                Villages.Site site = v == null ? null : Villages.siteFor(level, v.id(), "storehouse");
                Kit.log(tag + " the storehouse's lot: " + (site == null ? "none yet (" + com.jrpetty.mcassistant.entity.SiteWhy.class.getSimpleName() + ")"
                    : site.anchor().toShortString() + " facing " + site.facing()));
                if (site != null) checkLot(level, "the storehouse", site, com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint("storehouse"), built, problems);
                // And twenty seconds of the town's life later, still not one block of the villagers' own taken.
                int lostLater = 0;
                for (Map.Entry<Long, Block> e : built.entrySet()) {
                    BlockState now = level.getBlockState(BlockPos.of(e.getKey()));
                    if (now.getBlock() == e.getValue() || e.getValue() == Blocks.FARMLAND || now.is(Blocks.FARMLAND)
                        || e.getValue() instanceof net.minecraft.world.level.block.CropBlock || isPathBlock(e.getValue())
                        || e.getValue() instanceof net.minecraft.world.level.block.StemBlock && (now.is(Blocks.WATER) || now.isAir())) continue;
                    if (lostLater++ < 6) problems.add("later, a block of the village's own (" + name(e.getValue()) + ") at "
                        + BlockPos.of(e.getKey()).toShortString() + " is now " + name(now.getBlock()));
                }
                helper.assertTrue(problems.isEmpty(), tag + " " + kind + ": " + problems);
                helper.succeed();
            } finally {
                AssistantConfig.replaceVillagersForTests(null);
            }
        });
    }

    /** A building's lot: nothing of the village's on it or right against it, no path or field under it. */
    static void checkLot(ServerLevel level, String what, Villages.Site site, int[] half, Map<Long, Block> built, List<String> problems) {
        boolean turned = site.facing().getAxis() == Direction.Axis.X;
        int hx = turned ? half[1] : half[0], hz = turned ? half[0] : half[1];
        BlockPos a = site.anchor();
        for (int dx = -hx - 1; dx <= hx + 1; dx++) {
            for (int dz = -hz - 1; dz <= hz + 1; dz++) {
                for (int dy = -1; dy <= 4; dy++) {
                    BlockPos q = a.offset(dx, dy, dz);
                    Block b = built.get(q.asLong());
                    if (b == null || isPlant(b)) continue;
                    boolean edge = Math.abs(dx) > hx || Math.abs(dz) > hz;
                    if (edge && dy < 0) continue;
                    problems.add(what + "'s lot at " + a.toShortString() + " takes the village's " + name(b) + " at " + q.toShortString());
                    return;
                }
            }
        }
    }

    private static BlockPos pos(int i, int cx, int cz, int r, int y0, int w, int h) {
        int y = i % h, xz = i / h, dx = xz / w - r, dz = xz % w - r;
        return new BlockPos(cx + dx, y0 + y, cz + dz);
    }

    // ============================================================== reading it back

    /** The heart: somebody can stand there (solid underfoot, room over), and it is in no house and against none. */
    static void checkHeart(ServerLevel level, Villages.Village v, Map<Long, Block> built, List<String> problems) {
        BlockPos h = v.centre();
        if (level.getBlockState(h.below()).getCollisionShape(level, h.below()).isEmpty()) problems.add("the heart " + h.toShortString() + " has nothing solid under it");
        if (!level.getBlockState(h).getCollisionShape(level, h).isEmpty() || !level.getBlockState(h.above()).getCollisionShape(level, h.above()).isEmpty()) {
            problems.add("no room to stand at the heart " + h.toShortString() + ": " + level.getBlockState(h) + " under " + level.getBlockState(h.above()));
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    Block b = built.get(h.offset(dx, dy, dz).asLong());
                    if (b != null && !isPlant(b) && !isPathBlock(b) && !treePart(level, h.offset(dx, dy, dz))) { problems.add("the heart " + h.toShortString() + " is in or against the village's " + name(b)); return; }
                }
            }
        }
        if (!level.canSeeSky(h.above())) problems.add("the heart " + h.toShortString() + " is under a roof");
    }

    /**
     * The board: every post on solid ground, its row near level and its posts short (not on stilts), not on a path, a
     * field or water; the two rows in front of it clear to stand in and near level with it; nothing of the village's
     * against it or over it, no door within two of it, and a path within a short walk of its front.
     */
    static void checkBoard(ServerLevel level, Villages.Village v, Map<Long, Block> built, List<String> problems, boolean needPaths) {
        BlockPos a = VillageBoards.boardOf(v.id());
        Direction f = VillageBoards.facingOf(v.id());
        if (a == null || f == null) { problems.add("no board"); return; }
        Direction right = f.getCounterClockWise();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            BlockPos col = a.relative(right, c);
            if (!(level.getBlockState(col).getBlock() instanceof VillageBoardBlock)) problems.add("a panel of the board missing at " + col.toShortString());
            int y = a.getY() - 1;
            while (y > a.getY() - 30) {
                BlockState s = level.getBlockState(new BlockPos(col.getX(), y, col.getZ()));
                if (s.isAir() || s.is(net.minecraft.tags.BlockTags.LOGS) || plant(s)) y--;   // [organic4] its posts, of any wood
                else break;
            }
            BlockPos top = new BlockPos(col.getX(), y, col.getZ());
            BlockState s = level.getBlockState(top);
            if (isPathBlock(s.getBlock())) problems.add("the board stands on a path at " + top.toShortString());
            else if (s.is(Blocks.FARMLAND)) problems.add("the board stands on farmland at " + top.toShortString());
            else if (!s.getFluidState().isEmpty()) problems.add("the board stands in water at " + top.toShortString());
            else if (built.containsKey(top.asLong())) problems.add("the board stands on the village's own " + name(built.get(top.asLong())) + " at " + top.toShortString());
            else if (!Terraform.earth(s)) problems.add("the board stands on " + name(s.getBlock()) + " at " + top.toShortString());
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        if (hi - lo > 1) problems.add("the board's ground is " + (hi - lo) + " out of true");
        if (a.getY() - 1 - hi > 1) problems.add("the board floats " + (a.getY() - 1 - hi) + " over its ground");
        // In front: room to stand, near its level.
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            for (int j = 1; j <= 2; j++) {
                BlockPos col = a.relative(right, c).relative(f, j);
                int y = standY(level, col.getX(), col.getZ(), a.getY() + 4);
                BlockPos underAt = new BlockPos(col.getX(), y - 1, col.getZ());
                BlockState under = level.getBlockState(underAt);
                if (!under.getFluidState().isEmpty() || under.is(Blocks.FARMLAND)
                        || built.containsKey(underAt.asLong()) && !isPathBlock(under.getBlock())) {
                    problems.add("in front of the board, " + name(under.getBlock()) + " at " + underAt.toShortString());
                }
                if (Math.abs(y - 1 - hi) > 1) problems.add("the ground in front of the board is " + (y - 1 - hi) + " off its level at " + col.toShortString());
            }
        }
        // Against nothing of the village's; no door near.
        outer:
        for (int c = -1; c <= VillageBoardBlock.WIDE; c++) {
            for (int j = -1; j <= 3; j++) {
                BlockPos col = a.relative(right, c).relative(f, j);
                for (int y = lo + 1; y <= a.getY() + VillageBoardBlock.HIGH; y++) {
                    Block b = built.get(new BlockPos(col.getX(), y, col.getZ()).asLong());
                    if (b != null && !isPlant(b) && !isPathBlock(b) && b != Blocks.FARMLAND && !treePart(level, new BlockPos(col.getX(), y, col.getZ()))) {
                        problems.add("the board is against the village's " + name(b) + " at " + new BlockPos(col.getX(), y, col.getZ()).toShortString());
                        break outer;
                    }
                }
            }
        }
        doors:
        for (int c = -2; c <= VillageBoardBlock.WIDE + 1; c++) {
            for (int j = -2; j <= 4; j++) {
                BlockPos col = a.relative(right, c).relative(f, j);
                for (int y = lo - 1; y <= lo + 4; y++) {
                    if (level.getBlockState(new BlockPos(col.getX(), y, col.getZ())).is(BlockTags.DOORS)) {
                        problems.add("a door by the board at " + new BlockPos(col.getX(), y, col.getZ()).toShortString());
                        break doors;
                    }
                }
            }
        }
        int steps = stepsToPath(level, a.relative(right, VillageBoardBlock.WIDE / 2).relative(f, 2), 16);
        if (needPaths && steps < 0) problems.add("no path within sixteen steps of the board's front");
        Kit.log("check the board at " + a.toShortString() + " facing " + f + ": ground " + lo + ".." + hi + ", base " + a.getY()
            + ", a path " + steps + " steps from its front");
    }

    /** A small piece's plot (the stores chest, the bell): solid, clear, against nothing of the village's, no door by it. */
    static void checkSmall(ServerLevel level, String what, CivicSites.Plot p, Map<Long, Block> built, List<String> problems) {
        if (!p.verdict().fit()) { problems.add(what + ": " + p.verdict().why()); return; }
        BlockPos at = p.origin();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    BlockPos q = at.offset(dx, dy, dz);
                    Block b = built.get(q.asLong());
                    if (b != null && !isPlant(b) && !isPathBlock(b) && !treePart(level, q)) {
                        problems.add(what + " at " + at.toShortString() + " (" + p.facing() + ") would be against the village's " + name(b) + " at " + q.toShortString()
                            + " [reads: " + CivicSites.describe(level, at, q.getX(), q.getZ()) + "; its own: " + CivicSites.describe(level, at, at.getX(), at.getZ()) + "]");
                        return;
                    }
                }
            }
        }
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 3, 2))) {
            if (level.getBlockState(q).is(BlockTags.DOORS)) { problems.add(what + " would be by a door at " + q.toShortString()); return; }
        }
    }

    /** A tree's leaf the world grew, or a log under such leaves: no building of anybody's. */
    private static boolean treePart(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.is(BlockTags.LEAVES)) return !s.getValue(LeavesBlock.PERSISTENT);
        if (!s.is(BlockTags.LOGS)) return false;
        for (int dy = 1; dy <= 10; dy++) {
            BlockState up = level.getBlockState(p.above(dy));
            if (up.is(BlockTags.LEAVES)) return !up.getValue(LeavesBlock.PERSISTENT);
            if (!up.is(BlockTags.LOGS)) return leaning(level, p);
        }
        return false;
    }

    /** [cv445] An acacia leans: up its trunk, or one across and one up, to a leaf the world grew right over the end of it, with nothing built against it on the way. */
    private static boolean leaning(ServerLevel level, BlockPos p) {
        BlockPos at = p;
        for (int i = 0; i < 12; i++) {
            if (!level.getBlockState(at).is(Blocks.ACACIA_LOG)) return false;
            BlockPos on = null;
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                BlockState by = level.getBlockState(q);
                if (by.is(BlockTags.PLANKS) || by.is(BlockTags.STAIRS) || by.is(BlockTags.SLABS) || by.is(Blocks.ACACIA_WOOD) || by.is(BlockTags.TERRACOTTA)) return false;
                if (q.getY() == at.getY() + 1 && by.is(Blocks.ACACIA_LOG) && (on == null || q.distSqr(at) < on.distSqr(at))) on = q.immutable();
            }
            if (on == null) {
                BlockState up = level.getBlockState(at.above());
                return i > 0 && up.is(BlockTags.LEAVES) && !up.getValue(LeavesBlock.PERSISTENT);
            }
            at = on;
        }
        return false;
    }

    private static boolean isPathBlock(Block b) {
        return b == Blocks.DIRT_PATH || CivicSites.paving(b.defaultBlockState());
    }

    private static boolean isPlant(Block b) {
        return b instanceof net.minecraft.world.level.block.BushBlock || b == Blocks.SNOW || b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS;
    }

    private static boolean plant(BlockState s) {
        return !s.isAir() && Terraform.growth(s) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && s.getFluidState().isEmpty();
    }

    /** Where somebody stands in this column (the first air over something solid or wet), looking down from {@code from}. */
    static int standY(ServerLevel level, int x, int z, int from) {
        for (int y = from; y > from - 30; y--) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState under = level.getBlockState(p.below());
            if (!under.getCollisionShape(level, p.below()).isEmpty() || !under.getFluidState().isEmpty()) return y;
        }
        return from - 30;
    }

    /** Steps on foot from here to the nearest path (a step up or down at a time, room for two), or -1. */
    static int stepsToPath(ServerLevel level, BlockPos from, int most) {
        Map<Long, Integer> seen = new HashMap<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        BlockPos start = new BlockPos(from.getX(), standY(level, from.getX(), from.getZ(), from.getY() + 3), from.getZ());
        q.add(start);
        seen.put(BlockPos.asLong(start.getX(), 0, start.getZ()), 0);
        while (!q.isEmpty()) {
            BlockPos p = q.poll();
            int d = seen.get(BlockPos.asLong(p.getX(), 0, p.getZ()));
            if (isPathBlock(level.getBlockState(p.below()).getBlock()) || level.getBlockState(p).is(Blocks.DIRT_PATH)) return d;
            if (d >= most) continue;
            for (Direction s : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(s);
                long k = BlockPos.asLong(n.getX(), 0, n.getZ());
                if (seen.containsKey(k)) continue;
                int y = standY(level, n.getX(), n.getZ(), p.getY() + 2);
                if (Math.abs(y - p.getY()) > 1) continue;
                BlockPos np = new BlockPos(n.getX(), y, n.getZ());
                BlockState under = level.getBlockState(np.below());
                if (!under.getFluidState().isEmpty() || under.is(Blocks.FARMLAND)) continue;
                if (!level.getBlockState(np).getCollisionShape(level, np).isEmpty()
                    || !level.getBlockState(np.above()).getCollisionShape(level, np.above()).isEmpty()) continue;
                seen.put(k, d + 1);
                q.add(np);
            }
        }
        return -1;
    }

    // ============================================================== making the ground

    /** Everything the village laid that is not plain earth or a plant, by position (its sandstone, snow and terracotta
     *  too, above the world's own floor: a desert house is built of what a desert is made of). */
    static Map<Long, Block> snapshot(ServerLevel level, int cx, int cz, int r, int y0, int y1) {
        Map<Long, Block> out = new HashMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int floor = Kit.surface(level, cx, cz).getY() - 1;          // the flat world's own top
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                for (int y = y0; y <= y1; y++) {
                    BlockState s = level.getBlockState(p.set(x, y, z));
                    if (s.isAir()) continue;
                    boolean houseEarth = s.is(Blocks.SANDSTONE) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PACKED_ICE) || s.is(BlockTags.TERRACOTTA);
                    if (Terraform.earth(s) && !(houseEarth && y >= floor)) continue;
                    if (plant(s) && !s.is(BlockTags.CROPS)) continue;
                    if (treePart(level, p)) continue;                       // a spruce growing by the houses: its woodcutters may fell it, and plant it again
                    out.put(p.asLong(), s.getBlock());
                }
            }
        }
        return out;
    }

    /**
     * The open ground of the village rolled into humps and hollows (natural earth only, a grass top): the bigger swell of
     * a hillside ({@code noise} 0) or a choppy, lumpy meadow ({@code noise} 1), up to {@code amp} blocks, tapering to
     * nothing beside anything the village built, so no house is buried or undermined.
     */
    static void roll(ServerLevel level, int surface, int cx, int cz, int r, Map<Long, Block> built, double noise, int amp) {
        Map<Long, Integer> near = new HashMap<>();
        for (Map.Entry<Long, Block> e : built.entrySet()) {
            BlockPos b = BlockPos.of(e.getKey());
            if (b.getY() < surface - 2 || isPathBlock(e.getValue()) || e.getValue() == Blocks.FARMLAND) continue;   // buildings only
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    near.merge(BlockPos.asLong(b.getX() + dx, 0, b.getZ() + dz), Math.max(Math.abs(dx), Math.abs(dz)), Math::min);
                }
            }
        }
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                int d = near.getOrDefault(BlockPos.asLong(x, 0, z), 4);
                if (d <= 1) continue;
                int hgt;
                if (noise == 0.0) {
                    double hill = amp * (Math.sin(x / 9.0) * 0.6 + Math.cos(z / 7.0) * 0.5 + Math.sin((x + z) / 13.0) * 0.4);
                    hgt = (int) Math.round(hill * (d >= 4 ? 1.0 : (d - 1) / 3.0));
                } else {
                    // Lumps a block or two up and down, every few columns, right up to a block from the houses.
                    hgt = Math.floorMod(x + 2 * z, 3) - 1;
                    if (Math.floorMod(x * 5 + z * 3, 7) == 0) hgt = Math.min(amp, 2);
                }
                if (hgt == 0) continue;
                BlockPos top = new BlockPos(x, surface - 1, z);
                if (!level.getBlockState(top).is(Blocks.GRASS_BLOCK)) continue;          // paths, fields and water left as they are
                BlockState over = level.getBlockState(top.above());
                if (!over.isAir() && !plant(over)) continue;
                level.setBlock(top.above(), Blocks.AIR.defaultBlockState(), 2);
                if (hgt > 0) {
                    for (int i = 0; i < hgt; i++) level.setBlock(top.above(i), Blocks.DIRT.defaultBlockState(), 2);
                    level.setBlock(top.above(hgt), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                } else {
                    for (int i = 0; i < -hgt; i++) level.setBlock(top.below(i), Blocks.AIR.defaultBlockState(), 2);
                    level.setBlock(top.below(-hgt), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                }
            }
        }
    }

    /** Saplings, tall grass and a few small trees on the open ground, clear of anything the village built. */
    static void overgrow(ServerLevel level, int cx, int cz, int r, Map<Long, Block> built) {
        int n = 0;
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos p = new BlockPos(x, y, z);
                if (!level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK) || !level.getBlockState(p).isAir()) continue;
                boolean clear = true;
                for (int dx = -3; dx <= 3 && clear; dx++) {
                    for (int dz = -3; dz <= 3 && clear; dz++) {
                        for (int dy = -2; dy <= 6; dy++) {
                            Block b = built.get(p.offset(dx, dy, dz).asLong());
                            if (b != null && !isPathBlock(b)) { clear = false; break; }
                        }
                    }
                }
                if (!clear) continue;
                int h = (x * 7 + z * 13) & 15;
                if (h == 0 && (n++ & 1) == 0) {
                    for (int i = 0; i < 3; i++) level.setBlock(p.above(i), Blocks.OAK_LOG.defaultBlockState(), 2);
                    for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 2, -1), p.offset(1, 3, 1))) {
                        if (level.getBlockState(q).isAir()) {
                            level.setBlock(q, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.DISTANCE, 1), 2);
                        }
                    }
                } else if (h < 4) {
                    level.setBlock(p, Blocks.TALL_GRASS.defaultBlockState(), 2);
                    level.setBlock(p.above(), Blocks.TALL_GRASS.defaultBlockState().setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF,
                        net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
                } else if (h < 6) {
                    level.setBlock(p, Blocks.OAK_SAPLING.defaultBlockState(), 2);
                } else if (h < 9) {
                    level.setBlock(p, Blocks.SHORT_GRASS.defaultBlockState(), 2);
                }
            }
        }
    }

    // ============================================================== the log

    /** A map of the ground round a spot, a character a column, for the log: # built, = path, ~ water, f farmland or
     *  crops, D door, b bell, W board, C chest, t tree, , plant, . ground at the spot's level, digits the ground's
     *  height above it, letters a-e below it. */
    static void map(ServerLevel level, String label, BlockPos at, int r) {
        StringBuilder sb = new StringBuilder();
        Map<String, Integer> tops = new java.util.TreeMap<>();
        int y0 = Terraform.groundY(level, at.getX(), at.getZ()) + 1;
        for (int dz = -r; dz <= r; dz++) {
            sb.setLength(0);
            for (int dx = -r; dx <= r; dx++) {
                int x = at.getX() + dx, z = at.getZ() + dz;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                char c = mapChar(level, x, z, top, y0);
                if (c == '#') tops.merge(name(level.getBlockState(new BlockPos(x, top, z)).getBlock()), 1, Integer::sum);
                if (dx == 0 && dz == 0) c = '@';
                sb.append(c);
            }
            Kit.log("map " + label + " " + String.format("%+04d", dz) + " " + sb);
        }
        Kit.log("map " + label + " # tops: " + tops);
    }

    static char mapChar(ServerLevel level, int x, int z, int top, int y0) {
        for (int y = top + 1; y >= top - 6; y--) {
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (s.getBlock() instanceof VillageBoardBlock) return 'W';
            if (s.is(Blocks.CHEST) || s.is(Blocks.BARREL)) return 'C';
            if (s.is(Blocks.BELL)) return 'b';
            if (s.is(BlockTags.DOORS)) return 'D';
        }
        BlockState s = level.getBlockState(new BlockPos(x, top, z));
        if (!s.getFluidState().isEmpty()) return '~';
        if (s.is(Blocks.DIRT_PATH) || CivicSites.paving(s)) return '=';
        if (s.is(Blocks.FARMLAND) || s.is(BlockTags.CROPS)) return 'f';
        if (s.is(BlockTags.LEAVES) && !s.getValue(LeavesBlock.PERSISTENT)) return 't';
        if (!Terraform.natural(s) || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) return '#';
        if (plant(s)) return ',';
        int d = top + 1 - y0;
        if (d == 0) return '.';
        if (d > 0) return d > 9 ? '9' : (char) ('0' + d);
        return d < -5 ? 'e' : (char) ('a' - d - 1);
    }

    static String name(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).getPath();
    }

    /** Every block in the box, column by column. */
    static BlockState[] scan(ServerLevel level, int cx, int cz, int r, int y0, int y1) {
        int w = 2 * r + 1, h = y1 - y0 + 1;
        BlockState[] out = new BlockState[w * w * h];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int i = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int y = y0; y <= y1; y++) out[i++] = level.getBlockState(p.set(cx + dx, y, cz + dz));
            }
        }
        return out;
    }
}
