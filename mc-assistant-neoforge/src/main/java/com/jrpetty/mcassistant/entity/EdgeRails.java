package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [edge96] A fence along the edge of a deep drop beside the town's houses and streets.
 *
 * <p>Two of Foxford's houses stand either side of a ravine forty blocks deep, with nothing at its edge: five folk went over it
 * on one afternoon, on the way home from work. A hand of the town's now walks the edges near its buildings and its paths, and
 * puts a rail where the ground falls away by {@link #DEEP} or more: a fence of the town's own timber, paid for out of its stores.
 *
 * <p>Never on a path, nor where a bridge or a stair goes off the edge, nor where it would leave no way along the top; nothing on
 * the mine's ground, a building's site, ground still to be levelled, or anything a player laid.
 */
final class EdgeRails {

    private EdgeRails() {}

    static final String WORKS = "rails";
    /** The least drop railed: one more than a folk takes without harm. */
    static final int DEEP = 6;
    /** How near a building or a trodden path an edge must be; how far out from the heart it is looked for at the most. */
    private static final int BY_HOUSE = 18, BY_PATH = 3, FAR = 160;
    /** Rows of ground looked at in a visit, rails put up in one, and how many edges wait at the most. */
    private static final int ROWS = 3, RAILS = 2, MOST = 64;

    private static final class Look {
        int row = Integer.MIN_VALUE, up;
        final ArrayDeque<BlockPos> todo = new ArrayDeque<>();
    }

    private static final Map<UUID, Look> LOOKS = new ConcurrentHashMap<>();

    static void resetForTests() {
        LOOKS.clear();
    }

    /** The books: rails put up since the server started, and edges found and waiting. */
    static String state(UUID town) {
        Look l = LOOKS.get(town);
        return l == null ? "not looked at yet" : l.up + " put up, " + l.todo.size() + " waiting";
    }

    /** One visit (TownWork.paving). */
    static void tick(ServerLevel level, Villages.Village v, long now) {
        UUID id = v.id();
        if (Villages.timberForHomes(id)) return;                          // the homes' timber first
        Look l = LOOKS.computeIfAbsent(id, k -> new Look());
        if (l.todo.isEmpty()) look(level, v, l);
        for (int k = 0; k < RAILS && !l.todo.isEmpty(); k++) {
            BlockPos at = l.todo.peek();
            BlockPos stand = wants(level, v, at.getX(), at.getZ(), at.getY() - 1);
            if (stand == null || TownJobs.outOfTheWay(id, WORKS, stand, now)) {
                l.todo.poll();
                k--;
                continue;
            }
            BlockState rail = Blocks.OAK_FENCE.defaultBlockState();
            if (!TownWood.can(level, v, rail)) return;
            if (!TownJobs.atWork(level, v, WORKS, stand, "putting up a rail along the drop")) return;
            BlockState st = TownWood.pay(level, v, rail, WORKS);
            if (st == null) return;
            level.setBlock(at, Block.updateFromNeighbourShapes(st, level, at), 3);
            TownBlocks.traced(v, at, TownBlocks.Why.DECOR);
            l.todo.poll();
            l.up++;
        }
    }

    /** A few rows more of the town's ground looked over, round and round. */
    private static void look(ServerLevel level, Villages.Village v, Look l) {
        BlockPos heart = v.centre();
        int r = 40;
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!b.structure().equals("colony")) r = Math.max(r, Math.max(Math.abs(b.anchor().getX() - heart.getX()), Math.abs(b.anchor().getZ() - heart.getZ())) + BY_HOUSE);
        }
        r = Math.min(FAR, r);
        if (l.row < -r || l.row > r) l.row = -r;
        for (int k = 0; k < ROWS && l.row <= r; k++, l.row++) {
            for (int dx = -r; dx <= r && l.todo.size() < MOST; dx++) {
                int x = heart.getX() + dx, z = heart.getZ() + l.row, g = SquareMend.top(level, x, z);
                if (g == Integer.MIN_VALUE || !byTheTown(level, v, x, z, g) || wants(level, v, x, z, g) == null) continue;
                l.todo.add(new BlockPos(x, g + 1, z));
            }
        }
    }

    /** Does anybody come this way: a building of the town's near, or a trodden path beside it? (Asked only of an edge.) */
    private static boolean byTheTown(ServerLevel level, Villages.Village v, int x, int z, int g) {
        boolean edge = false;
        for (Direction d : Direction.Plane.HORIZONTAL) edge |= drop(level, x, z, g, d);
        if (!edge || !loaded(level, x, z)) return false;
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!b.structure().equals("colony") && Math.abs(b.anchor().getX() - x) <= BY_HOUSE && Math.abs(b.anchor().getZ() - z) <= BY_HOUSE) return true;
        }
        for (int dx = -BY_PATH; dx <= BY_PATH; dx++) for (int dz = -BY_PATH; dz <= BY_PATH; dz++) {
            for (int dy = -1; dy <= 1; dy++) if (level.getBlockState(new BlockPos(x + dx, g + dy, z + dz)).is(Blocks.DIRT_PATH)) return true;
        }
        return false;
    }

    /** Is the ground round it loaded, every block of it looked at here? */
    private static boolean loaded(ServerLevel level, int x, int z) {
        for (int dx = -BY_PATH; dx <= BY_PATH; dx += 2 * BY_PATH) for (int dz = -BY_PATH; dz <= BY_PATH; dz += 2 * BY_PATH) {
            if (level.getChunkSource().getChunkNow((x + dx) >> 4, (z + dz) >> 4) == null) return false;
        }
        return true;
    }

    /** Does the ground fall away on this side, onto dry land? */
    private static boolean drop(ServerLevel level, int x, int z, int g, Direction d) {
        int ox = x + d.getStepX(), oz = z + d.getStepZ(), h = SquareMend.top(level, ox, oz);
        return h != Integer.MIN_VALUE && g - h >= DEEP && level.getFluidState(new BlockPos(ox, h + 1, oz)).isEmpty();
    }

    /** Where a hand stands to rail this edge, or null if it wants no rail (or may have none). {@code g} is the top of its ground. */
    private static BlockPos wants(ServerLevel level, Villages.Village v, int x, int z, int g) {
        if (SquareMend.top(level, x, z) != g || !loaded(level, x, z)) return null;
        BlockPos in = null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!drop(level, x, z, g, d)) continue;
            // A way along the top left behind it: two blocks of ground about level with it.
            Direction back = d.getOpposite();
            int one = SquareMend.top(level, x + back.getStepX(), z + back.getStepZ()), two = SquareMend.top(level, x + 2 * back.getStepX(), z + 2 * back.getStepZ());
            if (one == Integer.MIN_VALUE || two == Integer.MIN_VALUE || Math.abs(one - g) > 1 || Math.abs(two - one) > 1) return null;
            in = new BlockPos(x + back.getStepX(), one + 1, z + back.getStepZ());
        }
        if (in == null) return null;
        BlockPos top = new BlockPos(x, g, z), at = top.above();
        BlockState ground = level.getBlockState(top), there = level.getBlockState(at);
        if (!Terraform.earth(ground) && !ground.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)) return null;   // a path, paving, a deck: a way folk go
        if (!there.isAir() && !(there.canBeReplaced() && there.getFluidState().isEmpty())) return null;
        if (!level.getBlockState(at.above()).isAir()) return null;
        // A bridge's end, a stair cut down the side: something to walk on over the drop, beside it.
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -1; dy <= 1; dy++) {
            BlockPos p = new BlockPos(x + dx, g + dy, z + dz);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                && level.getBlockState(p.below()).isAir() && level.getBlockState(p.below(2)).isAir()) return null;
        }
        BlockPos c = v.centre();
        if (PlayerBlocks.placed(level, top) || CityStreets.bySite(v, at) || TownMine.inMine(v.id(), at) || CastleWall.onWall(v.id(), c, at)
            || StreetGrades.toMove(v.id(), x - c.getX(), z - c.getZ()) || TownPlain.waits(v.id(), x, z, x, z, false)
            || !TownBlocks.allows(level, v, at, TownBlocks.Why.DECOR)) return null;
        return in;
    }

    /** Tests: the whole of the town's ground looked over and railed, so many visits. */
    static String nowForTests(ServerLevel level, Villages.Village v, int visits) {
        for (int k = 0; k < visits; k++) tick(level, v, level.getGameTime());
        return state(v.id());
    }
}
