package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * [roof435] Work that is in a building is on its floor. A folk's plot is a square of the map, and where it had to be put on it, it was
 * put on the top of the ground there: for a mine or a field the ground, for a cook whose plot is the tavern the ridge of the tavern's
 * roof. Two of a city's three cooks spent their evenings and slept their nights up there, with no way down that any walk could find.
 */
public final class WorkFloor {

    private WorkFloor() {}

    /** How far from the middle of the plot a place to stand is looked for, and how high over the floor a foot is on the roof. */
    private static final int ROUND = 3, UP = 4;
    /** Looks (one a second) on a roof with nothing doing before it is helped down. */
    private static final int LOOKS = 15;
    private static final Map<UUID, Integer> ON = new ConcurrentHashMap<>();

    /** Somewhere to stand on the floor of the building this column is in, the nearest it; null if it is in none, or there is no room. */
    @Nullable
    static BlockPos at(ServerLevel level, @Nullable UUID village, BlockPos c) {
        Ledger.Building b = village == null ? null : building(village, c);
        return b == null || !Arrived.here(level, b.anchor()) ? null : floor(level, b, c);
    }

    @Nullable
    private static BlockPos floor(ServerLevel level, Ledger.Building b, BlockPos c) {
        int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), false);
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -ROUND; dx <= ROUND; dx++) {
            for (int dz = -ROUND; dz <= ROUND; dz++) {
                int x = c.getX() + dx, z = c.getZ() + dz;
                if (x <= box[0] || x >= box[1] || z <= box[2] || z >= box[3]) continue;              // inside its walls
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos p = new BlockPos(x, b.anchor().getY() + dy, z);
                    double d = dx * dx + dz * dz + 0.5 * dy;
                    if (d < bestD && MineRoof.standable(level, p) && top(level, p) > p.getY() + 2) { best = p; bestD = d; }
                }
            }
        }
        return best;
    }

    /** The building of the town's this column is in (its walls and towers aside: their tops are for standing on). */
    @Nullable
    private static Ledger.Building building(UUID village, BlockPos c) {
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (Math.abs(b.anchor().getX() - c.getX()) > 40 || Math.abs(b.anchor().getZ() - c.getZ()) > 40 || lookout(b.structure())) continue;
            int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), false);
            if (c.getX() >= box[0] && c.getX() <= box[1] && c.getZ() >= box[2] && c.getZ() <= box[3]) return b;
        }
        return null;
    }

    private static boolean lookout(String s) {
        return s.equals("fortify") || s.contains("wall") || s.contains("tower") || s.contains("keep") || s.contains("castle") || s.contains("gate")
            || s.contains("bridge") || s.contains("lighthouse") || s.contains("windmill") || s.contains("barracks");
    }

    /** Every second: on a roof a quarter of a minute with nothing to do up there and nowhere to go, it is helped down (out of a player's sight). */
    static void check(VillageFolkEntity f, ServerLevel level) {
        if (!stuckUp(f, level)) { ON.remove(f.getUUID()); return; }
        if (ON.merge(f.getUUID(), 1, Integer::sum) < LOOKS) return;
        ON.remove(f.getUUID());
        down(f, level);
    }

    private static boolean stuckUp(VillageFolkEntity f, ServerLevel level) {
        if (f.ownerId() == null || f.isPassenger() || !f.isAlive() || !f.onGround() && !f.isSleeping() || f.peekJob() != null || !f.getNavigation().isDone()
            || f.stationTask() == AssistantEntity.StationTask.GUARD) return false;
        BlockPos at = f.blockPosition();
        BlockState under = level.getBlockState(at.below()), in = level.getBlockState(at);
        if (!roofing(under) && !roofing(in) || top(level, at) > at.getY() + 1) return false;
        Ledger.Building b = building(f.ownerId(), at);
        return b != null && at.getY() >= b.anchor().getY() + UP;
    }

    /** The top of everything in this column (the roof over a floor; the light says it too, but not till it has caught up with the building). */
    private static int top(ServerLevel level, BlockPos p) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ());
    }

    private static boolean roofing(BlockState s) {
        return s.is(BlockTags.STAIRS) || s.is(BlockTags.SLABS) || s.is(BlockTags.PLANKS);
    }

    private static boolean down(VillageFolkEntity f, ServerLevel level) {
        BlockPos to = at(level, f.ownerId(), f.blockPosition());
        if (to == null || !Blink.mayJumpTo(f, to.getX() + 0.5, to.getZ() + 0.5, "helped down off a roof")) return false;
        if (f.isSleeping()) f.stopSleeping();
        f.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, f.getYRot(), f.getXRot());
        f.brain("helped down off the roof");
        return true;
    }

    /** Tests: is it up on a roof with nothing doing, and helped down now if so. */
    public static boolean downForTests(VillageFolkEntity f) {
        return f.level() instanceof ServerLevel level && stuckUp(f, level) && down(f, level);
    }

    /** Tests: the floor of the building this column is in. */
    @Nullable
    public static BlockPos forTests(ServerLevel level, UUID village, BlockPos c) {
        return at(level, village, c);
    }
}
