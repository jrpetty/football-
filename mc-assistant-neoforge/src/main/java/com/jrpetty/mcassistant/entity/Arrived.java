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

    /**
     * [open468] The biome at a spot, never waited for. The game blurs the edges between biomes, so at the edge of a chunk it asks the next
     * one along, and if that is still on its way the whole server stands till it is there: a town's first woodcutter to wonder whether
     * it was raining stopped the game for five to eleven seconds, every time the world was opened. Until the ground is there, what the
     * land was drawn from says as much.
     */
    public static net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome(Level level, BlockPos p) {
        return round(level, p, 4) ? level.getBiome(p) : level.getUncachedNoiseBiome(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2);
    }

    /** [open468] Does rain fall on this spot (raining, under the open sky, and not snow or a desert's dry sky)? Never waited for. */
    public static boolean rainsAt(Level level, BlockPos p) {
        if (!level.isRaining() || !here(level, p)) return false;
        if (round(level, p, 4)) return level.isRainingAt(p);
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) <= p.getY()
            && biome(level, p).value().getPrecipitationAt(p) == net.minecraft.world.level.biome.Biome.Precipitation.RAIN;
    }

    /** [smooth113] All the ground within so many blocks of a spot. */
    public static boolean round(Level level, BlockPos p, int r) {
        for (int cx = p.getX() - r >> 4; cx <= p.getX() + r >> 4; cx++)
            for (int cz = p.getZ() - r >> 4; cz <= p.getZ() + r >> 4; cz++) if (!here(level, cx, cz)) return false;
        return true;
    }

    /**
     * [wait461] A chest's goods changed: the game tells the blocks round it too, and where the next one along is ground asked for and not come
     * yet (a chest on the edge of a chunk), it waits for it. There, the chest alone is marked to be saved.
     */
    public static void changed(net.minecraft.world.Container c) {
        if (c instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity be && be.getLevel() instanceof ServerLevel s
                && !round(s, be.getBlockPos(), 1)) s.blockEntityChanged(be.getBlockPos());
        else c.setChanged();
    }

    /** [0.381.0] As Level.isLoaded, of ground that has arrived: false over and under the world, too. */
    public static boolean at(Level level, BlockPos p) {
        return !level.isOutsideBuildHeight(p) && here(level, p);
    }
}
