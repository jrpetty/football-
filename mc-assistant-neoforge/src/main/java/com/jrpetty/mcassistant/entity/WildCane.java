package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [cane447] A town's first sugar cane, cut where it grows wild. The farmers have always cut and replanted what stands by their water (Links.cane), but
 * only from a cutting already in their pack, and nobody went for one: Willowplain, three hundred folk and cane on three shores round it, had not a
 * sheet of paper, and so no letters, no books and no library. A farm hand walks out to the nearest of it, leaves the roots to grow again, and the
 * farmers plant from the stores till the town has rows enough for its size.
 */
public final class WildCane {

    private WildCane() {}

    static final String WORKS = "wildcane";
    /** The furthest from the heart it is looked for, and the most brought home of one errand. */
    private static final int REACH = 200, LOAD = 12;
    /** With nothing found, or an errand done: this long before it is thought of again. */
    private static final long AGAIN = 12000L;
    /** Cane in the stores enough to be going on with. */
    private static final int ENOUGH = 4;

    private static final Map<UUID, BlockPos> AT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();
    /** What stands by each farmer's water, as it last saw it: {roots, when}. */
    private static final Map<UUID, Map<UUID, long[]>> ROWS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        AT.clear();
        LOOKED.clear();
        ROWS.clear();
    }

    /** A farmer's look at its water's edge: so many roots of cane there. */
    static void seen(UUID village, UUID farmer, int roots, long now) {
        if (village != null) ROWS.computeIfAbsent(village, k -> new ConcurrentHashMap<>()).put(farmer, new long[]{ roots, now });
    }

    /** The roots of cane growing by the town's farmers' water (as seen these two days). */
    static int growing(UUID village, long now) {
        Map<UUID, long[]> rows = ROWS.get(village);
        if (rows == null) return 0;
        rows.values().removeIf(r -> now - r[1] > 48000L || now < r[1]);
        int n = 0;
        for (long[] r : rows.values()) n += (int) r[0];
        return n;
    }

    /** Rows enough for a town this size: paper for its letters and books, sugar for its bakers. */
    static int enough(UUID village) { return 12 + Villages.headcount(village) / 10; }

    /** From the town's round, by day. */
    static void tick(ServerLevel level, Villages.Village v) {
        long t = level.getDayTime() % 24000L, now = level.getGameTime();
        if (t < 1000L || t > 10000L) return;
        UUID id = v.id();
        BlockPos at = AT.get(id);
        if (at == null) {
            Long last = LOOKED.get(id);
            if (last != null && now - last < AGAIN && now >= last) return;
            LOOKED.put(id, now);
            if (Market.stock(level, id, s -> s.is(Items.SUGAR_CANE)) >= ENOUGH || growing(id, now) >= ENOUGH) return;
            at = nearest(level, v);
            if (at == null) return;
            AT.put(id, at);
        }
        if (!Arrived.at(level, at)) return;
        if (!level.getBlockState(at).is(Blocks.SUGAR_CANE)) { AT.remove(id); return; }
        if (!TownJobs.atWork(level, v, WORKS, at, "cutting wild sugar cane", AssistantEntity.StationTask.FARM)) {
            if (TownJobs.outOfTheWay(id, WORKS, at, now)) AT.remove(id);
            return;
        }
        int cut = cut(level, id, at);
        AT.remove(id);
        LOOKED.put(id, now);
        if (cut == 0) return;
        Crafts.store(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(Items.SUGAR_CANE, cut)));
        VillageFolkEntity f = TownJobs.handAt(level, id, WORKS);
        if (f == null) return;
        f.brain("cut " + cut + " wild sugar cane for the town");
        if (level.getRandom().nextInt(2) == 0) FolkTalk.speak(f, FolkTalk.pick(level.getRandom(), "That'll be paper, in a month or so.", "Cane. Wet feet, but cane.",
            "Somebody wanted to write a letter. Here's how it starts.", "Leave the roots and it comes back. Unlike my socks.", "Enough to plant. Not enough to eat on the way home.",
            "Mind the edge. I didn't."));
    }

    /** What is cut here: all but the roots; or where it is all roots, every other one of them. */
    private static int cut(ServerLevel level, UUID village, BlockPos at) {
        List<BlockPos> roots = new ArrayList<>();
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -3, -6), at.offset(6, 3, 6))) {
            if (wild(level, village, p)) roots.add(p.immutable());
        }
        for (BlockPos r : roots) {
            for (int k = 3; k >= 1; k--) {
                if (n >= LOAD || !level.getBlockState(r.above(k)).is(Blocks.SUGAR_CANE)) continue;
                level.setBlock(r.above(k), Blocks.AIR.defaultBlockState(), 2 | 16);
                n++;
            }
        }
        for (int i = 1; i < roots.size() && n < 4; i += 2) {
            level.destroyBlock(roots.get(i), false);
            n++;
        }
        return n;
    }

    /** [cane453] On a farmer's own ground: its own row by the water, and its to cut. */
    private static boolean inAField(UUID village, BlockPos p) {
        Villages.Village v = Villages.get(village);
        return v != null && Villages.onFarmland(village, v.centre(), p, 1);
    }

    /** The root of a wild cane: nobody's planting, in no building, no engineer's machine ([cane453] the town's own cane farm had its roots cut out), and not the villagers'. */
    private static boolean wild(ServerLevel level, UUID village, BlockPos p) {
        return level.getBlockState(p).is(Blocks.SUGAR_CANE) && !level.getBlockState(p.below()).is(Blocks.SUGAR_CANE) && !PlayerBlocks.placed(level, p)
            && !Land.inABuilding(village, p) && !Engineers.onAMachine(village, p) && !inAField(village, p) && !VanillaVillages.theirs(level, p) && !Borders.theirs(village, level, p);
    }

    /** The nearest stand of it the town can walk to, on the ground that is in the world now. */
    @Nullable
    private static BlockPos nearest(ServerLevel level, Villages.Village v) {
        BlockPos c = v.centre(), best = null;
        Reach walk = Reach.of(level, v.id(), c);
        if (walk == null) return null;
        double near = Double.MAX_VALUE;
        int lo = level.getSectionIndex(Math.max(level.getMinBuildHeight(), c.getY() - 64)), hi = level.getSectionIndex(Math.min(level.getMaxBuildHeight() - 1, c.getY() + 48));
        for (int cx = c.getX() - REACH >> 4; cx <= c.getX() + REACH >> 4; cx++) {
            for (int cz = c.getZ() - REACH >> 4; cz <= c.getZ() + REACH >> 4; cz++) {
                double dx = (cx << 4) + 8 - c.getX(), dz = (cz << 4) + 8 - c.getZ();
                if (dx * dx + dz * dz > REACH * REACH || Math.sqrt(dx * dx + dz * dz) - 12 > near) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int i = lo; i <= hi; i++) {
                    LevelChunkSection s = chunk.getSection(i);
                    if (s.hasOnlyAir() || !s.maybeHas(st -> st.is(Blocks.SUGAR_CANE))) continue;
                    int y0 = level.getSectionYFromSectionIndex(i) << 4;
                    for (int k = 0; k < 4096; k++) {
                        BlockState st = s.getBlockState(k & 15, k >> 8, k >> 4 & 15);
                        if (!st.is(Blocks.SUGAR_CANE)) continue;
                        BlockPos p = new BlockPos((cx << 4) + (k & 15), y0 + (k >> 8), (cz << 4) + (k >> 4 & 15));
                        double d = Math.sqrt(Visitors.flat(p, c));
                        if (d < near && walk.reaches(p, 3) && wild(level, v.id(), p)) { near = d; best = p; }
                    }
                }
            }
        }
        return best;
    }

    /** Tests: this town's round now. */
    public static void tickForTests(ServerLevel level, Villages.Village v) { tick(level, v); }
}
