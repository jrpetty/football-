package com.jrpetty.mcassistant.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [fix78] Whether a place can be walked to as a player walks, never jumping: a way found over the blocks (level, down a block at
 * a time, and up only by a stair that climbs that way), then walked along it by the game's own movement
 * (MineStairWalkGameTests.walk), there and back. What a bridge, a quay or a landing is for.
 */
final class WalkCheck {

    private WalkCheck() {}

    /** "" if it can be walked there and back, else what stopped it. */
    static String between(ServerLevel level, ServerPlayer p, BlockPos from, BlockPos to) {
        for (int turn = 0; turn < 2; turn++) {
            BlockPos a = turn == 0 ? from : to, b = turn == 0 ? to : from;
            String name = a.toShortString() + " to " + b.toShortString();
            List<BlockPos> way = way(level, a, b);
            if (way.isEmpty()) return "no way without a jump from " + name;
            MineStairWalkGameTests.Walk w = MineStairWalkGameTests.walk(level, p, way);
            if (w.stuck != null || w.maxRise > 0.61) return "from " + name + ": " + w.line();
        }
        return "";
    }

    /** The shortest way over the blocks from one place one stands to another, inside the box of both and forty round it. */
    static List<BlockPos> way(ServerLevel level, BlockPos from, BlockPos to) {
        if (!stand(level, from) || !stand(level, to)) return List.of();
        int x0 = Math.min(from.getX(), to.getX()) - 40, x1 = Math.max(from.getX(), to.getX()) + 40;
        int z0 = Math.min(from.getZ(), to.getZ()) - 40, z1 = Math.max(from.getZ(), to.getZ()) + 40;
        Map<BlockPos, BlockPos> came = new HashMap<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        came.put(from, from);
        next.add(from);
        while (!next.isEmpty() && !came.containsKey(to)) {
            BlockPos at = next.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = at.relative(d);
                if (n.getX() < x0 || n.getX() > x1 || n.getZ() < z0 || n.getZ() > z1) continue;
                BlockPos m = null;
                if (climbs(level.getBlockState(n), d) && open(level, at.above(2)) && stand(level, n.above())) m = n.above();
                else if (stand(level, n)) m = n;
                else if (open(level, n) && open(level, n.above()) && stand(level, n.below())) m = n.below();
                if (m != null && came.putIfAbsent(m, at) == null) next.add(m);
            }
        }
        if (!came.containsKey(to)) return List.of();
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p = to; !p.equals(from); p = came.get(p)) out.add(p);
        out.add(from);
        Collections.reverse(out);
        return out;
    }

    /** A stair up which one walks going this way. */
    private static boolean climbs(BlockState st, Direction d) {
        return st.getBlock() instanceof StairBlock && st.getValue(StairBlock.FACING) == d && st.getValue(StairBlock.HALF) == Half.BOTTOM;
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty();
    }

    /** Room for a head and feet here, dry, with a floor (a block, a stair) right under them. */
    private static boolean stand(ServerLevel level, BlockPos feet) {
        if (!open(level, feet) || !open(level, feet.above())) return false;
        VoxelShape floor = level.getBlockState(feet.below()).getCollisionShape(level, feet.below());
        double top = floor.isEmpty() ? 0 : floor.max(Direction.Axis.Y);
        return top > 0.9 && top <= 1.0;
    }
}
