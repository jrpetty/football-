package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * [0.380.0] Is this ground in the world yet, and not merely asked for?
 *
 * <p>The game's own {@code hasChunk} (and {@code isLoaded}, which asks it) says yes to a chunk from the moment a ticket is out
 * for it, before a block of it has been made; reading a block there then stops the whole server till the world generator is
 * done with it. A new town asks for the ground round it a ring at a time, and everything that looked over that ground (the
 * lamps, the verges, the quarry, the way to the mine) stopped the game, up to eleven seconds of it at one go on a busy machine.
 */
public final class Arrived {

    private Arrived() {}

    public static boolean here(Level level, int cx, int cz) {
        // (Off the server's own thread there is no asking for it, and the old answer stands.)
        if (level instanceof ServerLevel s && s.getServer().isSameThread()) return s.getChunkSource().getChunkNow(cx, cz) != null;
        return level.hasChunk(cx, cz);
    }

    public static boolean here(Level level, BlockPos p) {
        return here(level, p.getX() >> 4, p.getZ() >> 4);
    }

    /** [0.381.0] As Level.isLoaded, of ground that has arrived: false over and under the world, too. */
    public static boolean at(Level level, BlockPos p) {
        return !level.isOutsideBuildHeight(p) && here(level, p);
    }
}
