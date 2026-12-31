package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [lone111] The trees that stand by themselves. A woodcutter's ground was a wood (a dozen logs within six blocks, or nothing), and on a
 * savanna, a plain or a headland there is none: a town of sixty with a tree every thirty blocks had "no wild wood left", its cutters planted
 * saplings and waited on them, cut six logs, walked them home, and spent four parts in a hundred of the day with the axe going, while the
 * houses stood waiting on timber.
 *
 * <p>So a woodcutter with nothing standing on its own ground goes round the odd trees, as anybody would: the nearest one, then the next
 * from there, till it has a load worth the walk or the light is going, and then home with the lot (VillageFolkEntity, lent out). It plants
 * where each stood (GatherGoal). Nobody's tree is anybody else's: not one the town planted or keeps, not one a player planted, not in the
 * town, not on another cutter's ground, and one cutter to a tree.
 */
public final class LoneTrees {

    private LoneTrees() {}

    /** From one tree to the next, at the most; and from the heart. */
    static final int NEXT = 96, OUT = 224;
    /** [gang112] And to the first of a round, from a field or the square: the trees near a town are the first to go. */
    static final int FIRST = 224;
    /** The ground is looked over a column in so many each way (a crown is five across). */
    private static final int STEP = 4;
    /** The logs it goes home with, at the least (more from far out: AssistantEntity.logsWorth); and the round is not begun or gone on with past this hour. */
    static final int LOAD = 40, DUSK = 10000;
    /** Nothing found: not looked for again by that one for this long. A tree it couldn't get at: let be for a day (ticks). */
    private static final int AGAIN = 1200, LET_BE = 24000;

    private record Spoken(UUID by, long until) {}
    /** Where it stood when it found none, and when. */
    private record Nothing(BlockPos from, long at) {}

    /** The trees spoken for, or let be (by nobody). */
    private static final Map<Long, Spoken> SPOKEN = new ConcurrentHashMap<>();
    private static final Map<UUID, Nothing> NONE = new ConcurrentHashMap<>();
    private static final UUID NOBODY = new UUID(0, 0);
    private static volatile int felled;

    public static void resetForTests() {
        SPOKEN.clear();
        NONE.clear();
        felled = 0;
    }

    /** Is there light enough to begin on another? */
    static boolean light(ServerLevel level) {
        long t = Math.floorMod(level.getDayTime(), 24000L);
        return t < DUSK || t > 23000;
    }

    /** The foot of the nearest tree standing by itself that this one may fell, spoken for by it; or null. */
    @Nullable
    static BlockPos next(ServerLevel level, UUID town, BlockPos heart, VillageFolkEntity f) {
        long now = level.getGameTime();
        Nothing none = NONE.get(f.getUUID());
        if (none != null && now >= none.at() && now - none.at() < AGAIN && none.from().closerThan(f.blockPosition(), 32)) return null;
        if (!light(level)) return null;
        SPOKEN.values().removeIf(s -> now > s.until() || now < s.until() - LET_BE);
        Reach walk = Reach.of(level, town, heart);
        BlockPos from = f.blockPosition();
        List<BlockPos> crowns = new ArrayList<>();
        int out = f.oddTree() == null ? FIRST : NEXT;
        for (int dx = -out; dx <= out; dx += STEP) for (int dz = -out; dz <= out; dz += STEP) {
            int x = from.getX() + dx, z = from.getZ() + dz;
            if (Math.abs(x - heart.getX()) > OUT || Math.abs(z - heart.getZ()) > OUT || !Arrived.here(level, x >> 4, z >> 4)) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (top <= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)) continue;      // no crown over it
            crowns.add(new BlockPos(x, top - 1, z));
        }
        crowns.sort(java.util.Comparator.comparingDouble(c -> c.distSqr(from)));
        Map<Long, Boolean> seen = new HashMap<>();
        int looked = 0;
        WHY.clear();
        for (BlockPos c : crowns) {
            if (++looked > (out == FIRST ? 200 : 80)) break;
            BlockPos foot = trunkUnder(level, c);
            if (foot == null || seen.putIfAbsent(foot.asLong(), true) != null) continue;
            if (!mayFell(level, town, heart, f, foot, walk)) continue;
            SPOKEN.put(foot.asLong(), new Spoken(f.getUUID(), now + 6000));
            NONE.remove(f.getUUID());
            return foot;
        }
        NONE.put(f.getUUID(), new Nothing(from, now));
        if (LOG.isDebugEnabled() || level.getServer() instanceof net.minecraft.gametest.framework.GameTestServer)
            LOG.info("[MCA-LONE] {} finds no odd tree from {}: {} bits of crown in sight, {} trunks looked at, {}", f.displayNameCap(), from.toShortString(), crowns.size(), seen.size(), WHY);
        return null;
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** Why the trees of the last look wouldn't do, for the log. */
    private static final Map<String, Integer> WHY = new java.util.concurrent.ConcurrentSkipListMap<>();

    private static boolean no(String why) {
        WHY.merge(why, 1, Integer::sum);
        return false;
    }

    /** [smooth113] Is the land in, so many blocks each way of here? A block read past the edge of it has the server stop and fetch the next piece. */
    private static boolean allIn(ServerLevel level, BlockPos p, int by) {
        for (int cx = (p.getX() - by) >> 4; cx <= (p.getX() + by) >> 4; cx++)
            for (int cz = (p.getZ() - by) >> 4; cz <= (p.getZ() + by) >> 4; cz++) if (!Arrived.here(level, cx, cz)) return false;
        return true;
    }

    /** The foot of the trunk this bit of a crown belongs to: the nearest log with earth under it, down to a dozen below. */
    @Nullable
    private static BlockPos trunkUnder(ServerLevel level, BlockPos crown) {
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        if (!allIn(level, crown, 4)) return null;                             // [smooth113] a crown at the edge of the land that is in: the rest of its tree is not
        for (BlockPos p : BlockPos.betweenClosed(crown.offset(-4, -3, -4), crown.offset(4, 0, 4))) {
            if (!level.getBlockState(p).is(BlockTags.LOGS)) continue;
            double d = p.distSqr(crown);
            if (d < nearest) {
                nearest = d;
                best = p.immutable();
            }
        }
        if (best == null) return null;
        // Down it, and across where it leans (an acacia's does): any log one below.
        for (int i = 0; i < 40; i++) {
            BlockPos under = null;
            if (!allIn(level, best, 1)) return null;
            if (level.getBlockState(best.below()).is(BlockTags.LOGS)) under = best.below();
            else for (BlockPos p : BlockPos.betweenClosed(best.offset(-1, -1, -1), best.offset(1, -1, 1))) if (level.getBlockState(p).is(BlockTags.LOGS)) under = p.immutable();
            if (under == null) break;
            best = under;
        }
        return level.getBlockState(best.below()).is(BlockTags.DIRT) ? best : null;
    }

    private static boolean mayFell(ServerLevel level, UUID town, BlockPos heart, VillageFolkEntity f, BlockPos foot, @Nullable Reach walk) {
        Spoken s = SPOKEN.get(foot.asLong());
        if (s != null && !s.by().equals(f.getUUID())) return no("spoken for");
        if (walk == null || walk.covers(foot.getX(), foot.getZ()) && !walk.reaches(foot, 4)) return no("can't be walked to");
        if (!Villages.outsideTown(town, heart, foot, 3)) return no("in the town");
        if (PlayerBlocks.placed(level, foot) || !wildCrown(level, foot) || TownTrees.ours(level, foot)) return no("somebody's");
        if (Villages.onFarmland(town, heart, foot, 1)) return no("on the fields");
        for (AssistantEntity a : Villages.folkOf(town)) {
            if (a != f && a.stationTask() == AssistantEntity.StationTask.WOOD && a.workZone() != null && a.workZone().containsColumn(foot)) return no("another cutter's");
        }
        Villages.Village near = Villages.nearest(level, foot, Villages.VILLAGE_RANGE);
        if (near != null && !near.id().equals(town)) return no("another town's");                                      // another town's side of the line
        return near == null || Laws.builtBy(level, near, foot) == null;
    }

    /** Leaves that grew there (not a hedge somebody set) over the trunk. */
    private static boolean wildCrown(ServerLevel level, BlockPos foot) {
        BlockPos top = foot;
        for (int i = 0; i < 40 && level.getBlockState(top.above()).is(BlockTags.LOGS); i++) top = top.above();
        int wild = 0;
        if (!allIn(level, top, 4)) return false;                             // [smooth419] a tree at the edge of the land that is in: left for when the rest of it is (the server stopped 238 ms to fetch it)
        for (BlockPos p : BlockPos.betweenClosed(top.offset(-4, -1, -4), top.offset(4, 5, 4))) {
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LEAVES)) continue;
            if (s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT)) return false;
            if (++wild >= 6) return true;
        }
        return false;
    }

    /** Done with that one: down, or (still standing) not to be got at, and let be. */
    static void doneWith(ServerLevel level, BlockPos foot) {
        if (level.getBlockState(foot).is(BlockTags.LOGS)) SPOKEN.put(foot.asLong(), new Spoken(NOBODY, level.getGameTime() + LET_BE));
        else {
            SPOKEN.remove(foot.asLong());
            felled++;
        }
    }

    /** Tests: how many have come down, and the nearest one this folk would go to. */
    public static int felledForTests() { return felled; }

    @Nullable
    public static BlockPos nextForTests(VillageFolkEntity f) {
        return f.level() instanceof ServerLevel level && f.ownerId() != null && Villages.get(f.ownerId()) != null
            ? next(level, f.ownerId(), Villages.get(f.ownerId()).centre(), f) : null;
    }
}
