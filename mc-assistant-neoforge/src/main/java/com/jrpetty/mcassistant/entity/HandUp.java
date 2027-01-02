package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [work97] A hand up out of a hole.
 *
 * <p>A folk below ground is sent up the mine's stairs, or cuts its own (MineStairs.lookForAWayUp), and is never lifted out
 * (MineSafety.climbInstead). Edwin of Kingsmouth was four blocks down in the middle of the town's crops, where somebody's
 * stair had come up through the field: farmland all round, which nobody digs or treads. He was sent up a hundred and eighty
 * times in twenty minutes, and stood there. A folk sent up again and again from the same few blocks, with the open ground close
 * over its head, is now given a hand up onto it, and earth out of the stores goes into the hole behind it.
 */
final class HandUp {

    private HandUp() {}

    /** Times sent up from the one place before a hand is given; how far off the ground may be, and how high over its feet. */
    static final int SENT = 12, ACROSS = 8, HIGH = 12;
    /** The blocks laid in the hole at a time. */
    private static final int FILL = 6;

    private static final Map<UUID, BlockPos> WHERE = new ConcurrentHashMap<>();

    /** Sent up once more from here ({@code sent} times since it was last in the open): given a hand if it is getting nowhere. */
    static boolean give(ServerLevel level, VillageFolkEntity f, int sent) {
        BlockPos feet = f.blockPosition(), was = WHERE.get(f.getUUID());
        if (sent <= 1 || was == null || was.distSqr(feet) > 6 * 6) {
            WHERE.put(f.getUUID(), feet);
            if (WHERE.size() > 512) WHERE.clear();
            return false;
        }
        if (sent < SENT) return false;
        BlockPos to = ground(level, f, feet);
        if (to == null) return false;
        WHERE.remove(f.getUUID());
        f.getNavigation().stop();
        f.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        f.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        f.fallDistance = 0;
        f.brain("got a hand up out of a hole");
        int laid = fill(level, f, feet, to);
        com.mojang.logging.LogUtils.getLogger().info("[MCA-HANDUP] {} of {}: out of a hole at {} after being sent up {} times, onto {}; {} blocks laid in it",
            f.displayNameCap(), Villages.name(f.ownerId()), feet.toShortString(), sent, to.toShortString(), laid);
        return true;
    }

    /** The nearest open ground to stand on, a short way over its head; null when there is none. */
    @Nullable
    private static BlockPos ground(ServerLevel level, VillageFolkEntity f, BlockPos feet) {
        BlockPos best = null;
        for (int dx = -ACROSS; dx <= ACROSS; dx++) {
            for (int dz = -ACROSS; dz <= ACROSS; dz++) {
                int x = feet.getX() + dx, z = feet.getZ() + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                BlockPos p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
                if (p.getY() <= feet.getY() || p.getY() - feet.getY() > HIGH) continue;
                if (best != null && best.distSqr(feet) <= p.distSqr(feet)) continue;
                BlockState floor = level.getBlockState(p.below());
                if (floor.is(Blocks.FARMLAND) || floor.is(BlockTags.LEAVES) || floor.is(BlockTags.FENCES) || floor.is(BlockTags.WALLS)
                    || !floor.getFluidState().isEmpty() || !floor.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
                if (!level.getFluidState(p).isEmpty() || !level.noCollision(f, f.getDimensions(f.getPose()).makeBoundingBox(x + 0.5, p.getY(), z + 0.5))) continue;
                if (MineSafety.inAHole(level, p) || MineSafety.below(level, f.ownerId(), p)) continue;
                best = p.immutable();
            }
        }
        return best;
    }

    /**
     * Earth or rubble out of the stores into the hole, from the bottom, up to a block under the ground it came out onto. Never
     * where a stair of the mine runs, nor under anything but the sky or a field.
     */
    private static int fill(ServerLevel level, VillageFolkEntity f, BlockPos feet, BlockPos to) {
        Villages.Village v = f.ownerId() == null ? null : Villages.get(f.ownerId());
        if (v == null || MineWorks.dug(level, v.id(), feet) || MineStairs.stairsNear(level, feet, 3)) return 0;
        int laid = 0;
        for (int y = feet.getY(); y < to.getY() - 1 && laid < FILL; y++) {
            for (int dx = -1; dx <= 1 && laid < FILL; dx++) {
                for (int dz = -1; dz <= 1 && laid < FILL; dz++) {
                    BlockPos p = new BlockPos(feet.getX() + dx, y, feet.getZ() + dz);
                    if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
                    if (!TownBlocks.mayPlace(level, v, p, TownBlocks.Why.FIELD)) continue;
                    BlockState lay = DoorWays.takeFill(level, v, true);
                    if (lay == null) return laid;
                    level.setBlockAndUpdate(p, lay);
                    TownBlocks.traced(v, p, TownBlocks.Why.FIELD);
                    laid++;
                }
            }
        }
        return laid;
    }
}
