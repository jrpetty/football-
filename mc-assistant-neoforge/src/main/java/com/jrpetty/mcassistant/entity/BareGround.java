package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [seen415] The bare rock in a town turned back to grass. A town that levels a hill to stand on cuts down into the stone under
 * it, and what it cut to was left as it was: sheets of grey with coal and copper showing in them across the lots, the greens
 * and the way between the houses. A hand picks the top of it out (the cobble and the ore into the stores) and lays earth
 * there out of them, and the grass creeps over it from round about, as it does. The streets and the square are not its work:
 * those are paved over the rock (CityStreets). Never a mine's ground, a building's, a site's or a player's.
 */
final class BareGround {

    private BareGround() {}

    /** The most columns looked at a visit, the most dug, how near the hand, and the earth left in the stores for the plain and the beds. */
    private static final int LOOK = 1500, DIG = 10, WITHIN = 4, KEEP = 24, LEVELLING = 48;
    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> REST = new ConcurrentHashMap<>();

    static void resetForTests() {
        CURSOR.clear();
        REST.clear();
    }

    /** One visit (TownLook, every quarter of a minute): blocks of rock turned to earth. */
    static int tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        TownPlain.Plan p = TownPlain.plan(id);
        if (p == null || p.want.length == 0 || Villages.headcount(id) < TownJobs.SETTLED) return 0;
        if (p.surface != Blocks.GRASS_BLOCK && p.surface != Blocks.PODZOL && p.surface != Blocks.MYCELIUM) return 0;   // a town on sand or on the bare hill: that is its ground
        long now = level.getGameTime(), rest = REST.getOrDefault(id, 0L);
        if (now < rest && rest - now <= 12000L) return 0;
        int n = p.want.length, at = Math.floorMod(CURSOR.getOrDefault(id, 0), n);
        for (int looked = 0; looked < LOOK; looked++, at = (at + 1) % n) {
            if (looked >= n) { REST.put(id, now + 6000L); break; }
            BlockPos t = bare(level, v, p, at);
            if (t == null) {
                if (at == n - 1) REST.put(id, now + 1200L);                      // been all the way round: a while before the next
                continue;
            }
            CURSOR.put(id, at);
            if (Market.stock(level, id, s -> s.is(Items.DIRT)) <= (TownPlain.finished(id) ? KEEP : LEVELLING)) {
                REST.put(id, now + 2400L);
                InputWants.want(id, Items.DIRT, 64);
                return 0;
            }
            if (!TownJobs.atWork(level, v, "turfing", t.above(), "laying earth over the bare rock")) return 0;
            List<BlockPos> dig = new ArrayList<>();
            for (int dx = -WITHIN; dx <= WITHIN; dx++) for (int dz = -WITHIN; dz <= WITHIN; dz++) {
                int i = p.index(t.getX() + dx, t.getZ() + dz);
                BlockPos q = i < 0 ? null : bare(level, v, p, i);
                if (q != null) dig.add(q);
            }
            dig.sort(java.util.Comparator.comparingDouble(q -> q.distSqr(t)));
            int done = 0;
            for (BlockPos q : dig) {
                if (done >= DIG) break;
                if (!TownBlocks.mayPlace(level, v, q, TownBlocks.Why.TIDY)) continue;
                if (!TownWork.take(level, v, s -> s.is(Items.DIRT), 1)) break;
                BlockState was = level.getBlockState(q);
                CityStreets.rockUp(level, v, q, was);
                Mint.placed("BareGround", true);                                 // [organic] earth out of the stores
                level.setBlock(q, Blocks.DIRT.defaultBlockState(), 3);
                done++;
            }
            if (done > 0) level.playSound(null, t, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.BLOCKS, 0.8F, 0.9F);
            else CURSOR.put(id, at + 1);
            return done;
        }
        CURSOR.put(id, at);
        return 0;
    }

    /** The top of this column of the town's plain if it is bare rock that ought to be grass, else null. */
    @javax.annotation.Nullable
    private static BlockPos bare(ServerLevel level, Villages.Village v, TownPlain.Plan p, int i) {
        if (!TownPlain.dressed(p, i)) return null;
        int x = p.x(i), z = p.z(i), y = p.target(i);
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return null;
        BlockPos t = new BlockPos(x, y, z);
        BlockState s = chunk.getBlockState(t);
        if (!CityStreets.rock(s) && !s.is(Blocks.GRAVEL)) return null;
        BlockState over = chunk.getBlockState(t.above());
        if (!over.isAir() && !(over.canBeReplaced() && over.getFluidState().isEmpty()) || !level.canSeeSky(t.above())) return null;
        int dx = x - v.centre().getX(), dz = z - v.centre().getZ();
        if (TownPlan.isSquare(dx, dz) || Layouts.street(v, dx, dz) && TownWork.laidFor(v, dx, dz, level.getGameTime())) return null;
        if (PlayerBlocks.placed(level, t) || LandPlots.at(v.id(), x, z) != null) return null;
        if (MineGround.meets(v.id(), x, z, x, z) || SiteClaims.meets(v.id(), x, z, x, z, 1) != null) return null;
        return TownBlocks.buildingAt(level, v, t) == null && TownBlocks.buildingAt(level, v, t.above()) == null ? t : null;
    }

    /** Tests and the books: how many columns of the town's own ground still show bare rock. */
    static int count(ServerLevel level, Villages.Village v) {
        TownPlain.Plan p = TownPlain.plan(v.id());
        int n = 0;
        if (p != null) for (int i = 0; i < p.want.length; i++) if (bare(level, v, p, i) != null) n++;
        return n;
    }
}
