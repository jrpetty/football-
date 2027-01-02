package com.jrpetty.mcassistant.entity;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.jrpetty.mcassistant.village.TownPlan;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * [shore429] The water's edge a town can walk to, and walk home from. The fishing club met at the nearest water there was, as the crow flies:
 * at Willowplain the point of land across the lake, under the cliff, and two dozen members swam over to it of a Saturday morning and
 * swam home at noon.
 *
 * <p>So the ground is walked from the square, a block up or a block down at a time (what goes down such a way comes home by it), never through
 * water, over what bridges and through what gates there are; and a shore is a dry cell of that ground with open water beside it. The nearest on
 * foot. A ditch by a field or the square's fountain is no shore while there is better.
 */
final class Shores {

    private Shores() {}

    static final int REACH = 56;
    private static final int W = REACH * 2 + 1, KEEP = 6000, KEEP_NONE = 1200, NOT = Integer.MIN_VALUE, OPEN = 16;

    /** The feet's height at every cell walked to (NOT where none), and the shore. */
    private record Look(long at, BlockPos centre, int[] feet, @Nullable BlockPos shore) {}

    private static final Map<UUID, Look> LOOKS = new ConcurrentHashMap<>();

    static void resetForTests() { LOOKS.clear(); }

    /** The nearest shore on foot, or null with none within reach. */
    @Nullable
    static BlockPos near(ServerLevel level, Villages.Village v) {
        Look l = look(level, v);
        return l == null ? null : l.shore();
    }

    /** Can this bank be walked to from the square, and home again? (True as well past the reach of the look, where nothing is known against it.) */
    static boolean walkedTo(ServerLevel level, Villages.Village v, BlockPos bank) {
        Look l = look(level, v);
        if (l == null) return true;
        int i = bank.getX() - l.centre().getX() + REACH, k = bank.getZ() - l.centre().getZ() + REACH;
        if (i < 0 || k < 0 || i >= W || k >= W) return true;
        int y = l.feet()[i * W + k];
        return y != NOT && Math.abs(y - bank.getY()) <= 1;
    }

    @Nullable
    private static Look look(ServerLevel level, Villages.Village v) {
        long now = level.getGameTime();
        Look had = LOOKS.get(v.id());
        if (had != null && had.centre().equals(v.centre()) && now >= had.at() && now - had.at() < (had.shore() == null ? KEEP_NONE : KEEP)
            && (had.shore() == null || !Arrived.at(level, had.shore()) || Clubs.waterBeside(level, had.shore()))) return had;
        if (!Arrived.at(level, v.centre())) return had;
        Look l = walk(level, v.centre(), now);
        LOOKS.put(v.id(), l);
        return l;
    }

    private static Look walk(ServerLevel level, BlockPos c, long now) {
        int[] feet = new int[W * W];
        Arrays.fill(feet, NOT);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int r = 0; r <= 6 && q.isEmpty(); r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {      // the square's own floor
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            int y = top(level, m, c.getX() + dx, c.getZ() + dz);
            if (y == NOT || Math.abs(y - c.getY()) > 3) continue;
            int n = (dx + REACH) * W + dz + REACH;
            feet[n] = y;
            q.add(n);
        }
        BlockPos any = null, shore = null;
        while (!q.isEmpty()) {
            int n = q.poll(), i = n / W, k = n % W, y = feet[n], dx = i - REACH, dz = k - REACH;
            if (shore == null && Math.max(Math.abs(dx), Math.abs(dz)) >= 8 && !TownPlan.isSquare(dx, dz)) {
                BlockPos at = new BlockPos(c.getX() + dx, y, c.getZ() + dz);
                if (Clubs.waterBeside(level, at)) {
                    if (any == null) any = at;
                    if (open(level, m, at)) shore = at;
                }
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int ni = i + d.getStepX(), nk = k + d.getStepZ();
                if (ni < 0 || nk < 0 || ni >= W || nk >= W || feet[ni * W + nk] != NOT) continue;
                int x = c.getX() + ni - REACH, z = c.getZ() + nk - REACH;
                if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                int t = top(level, m, x, z);
                if (t == NOT || Math.abs(t - y) > 1) t = MineWay.through(level, m, x, z, y);                                 // in at a gate, under a bough
                if (t == NOT) continue;
                feet[ni * W + nk] = t;
                q.add(ni * W + nk);
            }
        }
        return new Look(now, c, feet, shore != null ? shore : any);
    }

    /** Where feet stand on top of the ground here; NOT over water, a fence or a wall. */
    private static int top(ServerLevel level, BlockPos.MutableBlockPos m, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockState st = level.getBlockState(m.set(x, y - 1, z));
        return st.getFluidState().isEmpty() && !st.is(BlockTags.FENCES) && !st.is(BlockTags.WALLS) ? y : NOT;
    }

    /** Is it open water by this bank: a pond's worth of it, not a ditch or a trough? */
    private static boolean open(ServerLevel level, BlockPos.MutableBlockPos m, BlockPos at) {
        int n = 0;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            m.set(at.getX() + dx, at.getY() - 1, at.getZ() + dz);
            if (Arrived.at(level, m) && level.getFluidState(m).is(FluidTags.WATER) && ++n >= OPEN) return true;
        }
        return false;
    }
}
