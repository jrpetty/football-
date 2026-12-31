package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nullable;

/** [seen415] A way in for the tests to the square's wall, the bare ground and the tents. */
public final class SeenForTests {
    private SeenForTests() {}

    /** The wall round the square seen to, so many visits: {still to do, taken down, laid}. */
    public static int[] wall(ServerLevel level, Villages.Village v, int visits) { return SquareWall.nowForTests(level, v, visits); }
    /** Columns of the town's ground still bare rock; and one visit to them. */
    public static int bare(ServerLevel level, Villages.Village v) { return BareGround.count(level, v); }
    public static int turf(ServerLevel level, Villages.Village v) { return BareGround.tick(level, v); }
    /** {beds at the edge, how many with a tent over them}; and one visit to them. */
    public static int[] tents(ServerLevel level, Villages.Village v) { return Tents.count(level, v.id()); }
    public static void pitch(ServerLevel level, Villages.Village v) { Tents.tick(level, v); }
    /** [slope422] As if a tent had been pitched over the bed with its head here. */
    public static void clothForTests(Villages.Village v, BlockPos head, net.minecraft.core.Direction f) { Tents.clothForTests(v.id(), head, f); }
    @Nullable
    public static BlockPos lay(ServerLevel level, Villages.Village v, BlockPos edge, Block bed) {
        BlockPos at = Tents.lay(level, v, edge, bed);
        if (at != null) Settlers.tent(v.id(), at);
        return at;
    }
    @Nullable
    public static BlockPos fire(ServerLevel level, Villages.Village v) { return Tents.fire(level, v.id()); }
    /** [camp419] A place by this fire not among those taken; and may this one sit by the town's fire? */
    @Nullable
    public static BlockPos seat(ServerLevel level, BlockPos fire, java.util.Set<BlockPos> taken, int first) { return Tents.byTheFire(level, fire, taken, first); }
    @Nullable
    public static BlockPos campPlace(ServerLevel level, Villages.Village v) { return Tents.campPlace(level, v); }
    public static boolean fireside(ServerLevel level, Villages.Village v, VillageFolkEntity f) { return Tents.sleepsByTheFire(level, v, f); }
    public static boolean holds(Villages.Village v, BlockPos pos) { return Tents.holds(v.id(), pos); }
    public static int due(int dx, int dz, Villages.Age age) { return CityStreets.squareDue(dx, dz, age); }
}
