package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [fixes14] A field where the farmer can walk to it, when the town's farmland has none.
 *
 * <p>A mountain town marks out its farmland on the side with the best ground; on a mountain the best ground lay on a
 * tableland up a sheer face from the town, and its squares were let in because a column a few blocks off them could be
 * walked to. A field's square now wants its middle and most of its ground walked to (Reach.fieldReaches). And where the
 * farmland's side has nothing the farmer can walk to, the field does not go wherever there is soil (it went up the
 * cliff, or across the tarn, and nobody tilled it): it goes on another side of the town, on the farmland's own squares
 * there, or failing those on ground just out past the town the farmer walks to, out of the way of its lots and buildings. On a
 * slope the furrows follow the ground a block up or down at a time (the walk's own step), a terrace to each height,
 * walked up and down from one to the next.
 */
public final class Fields14 {

    private Fields14() {}

    /** Another side's squares, then ground by the town, the farmer walks to; null if none (the farmer waits). */
    @Nullable
    static BlockPos fallback(VillageFolkEntity f, BlockPos heart, Reach walk, Predicate<BlockPos> near) {
        UUID town = f.ownerId();
        if (town == null) return null;
        int half = VillageFolkEntity.FIELD_MOST / 2;
        int mine = Villages.fieldsSide(town);
        // [land100] The nearest to the town first, whichever side it is on; and before the far ones, ground by the town for a small
        // field. A side at a time, a farmer was given a square two hundred blocks off with good ground at a hundred.
        java.util.List<int[]> all = new java.util.ArrayList<>();
        for (int side = 0; side < 4; side++) if (side != mine) all.addAll(Villages.fieldSquares(side));
        all.sort(java.util.Comparator.comparingInt((int[] q) -> q[0] * q[0] + q[1] * q[1]));
        int by = LandUse.fieldLine(town) + VillageFolkEntity.FIELD_FIRST + 2 + NEAR;
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                BlockPos small = byTheTown(f, heart, walk);
                if (small != null) return small;
            }
            for (int[] sq : all) {
                if (Math.max(Math.abs(sq[0]), Math.abs(sq[1])) > by != (pass == 1)) continue;
                BlockPos p = f.surfaceAt(heart.getX() + sq[0], heart.getZ() + sq[1]);
                if (p == null || Math.abs(p.getY() - heart.getY()) > climb(town)) continue;
                if (LandUse.inFieldRoom(town, heart, p, VillageFolkEntity.FIELD_MOST)) continue;   // [econ51] not in the town's room to grow
                if (!walk.fieldReaches(p, half)) continue;
                if (Villages.builtOver(town, sq[0], sq[1], VillageFolkEntity.FIELD_MOST, VillageFolkEntity.FIELD_MOST)) continue;
                if (VillageFolkEntity.buildingNearFor14(town, p, VillageFolkEntity.FIELD_MOST + 4)) continue;
                if (MineGround.anyMeets(p.getX() - VillageFolkEntity.FIELD_MOST - 1, p.getZ() - VillageFolkEntity.FIELD_MOST - 1,
                        p.getX() + VillageFolkEntity.FIELD_MOST + 1, p.getZ() + VillageFolkEntity.FIELD_MOST + 1)) continue;
                if (Bonds.overBorder(town, heart, p, VillageFolkEntity.FIELD_MOST)) continue;
                if (f.fieldGroundFor14(p, VillageFolkEntity.FIELD_MOST)) return p;
            }
        }
        return null;
    }

    /**
     * [land100] The most a field may lie above or below the town: a grown one's, further, where the way there is known to be walked
     * (Reach: a step at a time all the way). On a hill over a river two thirds of the ground round a town of sixty buildings was
     * turned down for lying more than ten blocks under its square, the valley's best soil with it.
     */
    static int climb(@Nullable UUID town) {
        return town != null && LandUse.builtRings(town) > 2 ? 24 : VillageFolkEntity.FIELD_CLIMB;
    }

    /** How far past the line the small fields' ground is looked for. */
    private static final int NEAR = 48;

    /** Ground by the town: rings out from just past the town's edge, every fourth column, a small field's room clear. */
    @Nullable
    private static BlockPos byTheTown(VillageFolkEntity f, BlockPos heart, Reach walk) {
        UUID town = f.ownerId();
        int small = VillageFolkEntity.FIELD_FIRST;
        int from = LandUse.fieldLine(town) + small + 2;                    // [econ51] past the growth line
        for (int r = from; r <= from + NEAR; r += 4) {
            for (int dx = -r; dx <= r; dx += 4) {
                for (int dz = -r; dz <= r; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos p = f.surfaceAt(heart.getX() + dx, heart.getZ() + dz);
                    if (p == null || Math.abs(p.getY() - heart.getY()) > climb(town)) continue;
                    if (!walk.fieldReaches(p, small + 1)) continue;
                    if (!Villages.outsideBuilt(town, heart, p, small)) continue;          // out of the town's own ground
                    if (Villages.builtOver(town, dx, dz, small + 2, small + 2)) continue;
                    if (VillageFolkEntity.buildingNearFor14(town, p, small + 6)) continue;
                    if (com.jrpetty.mcassistant.village.TownPlan.isStreet(dx, dz) || com.jrpetty.mcassistant.village.TownPlan.isSquare(dx, dz)) continue;
                    if (MineGround.anyMeets(p.getX() - small - 1, p.getZ() - small - 1, p.getX() + small + 1, p.getZ() + small + 1)) continue;
                    if (f.fieldGroundFor14(p, small + 2)) return p;
                }
            }
        }
        return null;
    }

    /** [land100] What is wrong with the ground by the town for a small field, by the first thing wrong with it: "climb 210, not walked to 64". */
    public static String why(VillageFolkEntity f) {
        UUID town = f.ownerId();
        Villages.Village v = town == null ? null : Villages.get(town);
        if (v == null || !(f.level() instanceof net.minecraft.server.level.ServerLevel level)) return "no town";
        BlockPos heart = v.centre();
        Reach walk = Reach.of(level, town, heart);
        if (walk == null) return "no survey";
        java.util.Map<String, Integer> n = new java.util.TreeMap<>();
        int small = VillageFolkEntity.FIELD_FIRST, from = LandUse.fieldLine(town) + small + 2;
        for (int r = from; r <= from + NEAR; r += 4) {
            for (int dx = -r; dx <= r; dx += 4) {
                for (int dz = -r; dz <= r; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos p = f.surfaceAt(heart.getX() + dx, heart.getZ() + dz);
                    String s = p == null ? "not loaded" : Math.abs(p.getY() - heart.getY()) > climb(town) ? "climb"
                        : !walk.fieldReaches(p, small + 1) ? "not walked to" : !Villages.outsideBuilt(town, heart, p, small) ? "in the town"
                        : Villages.builtOver(town, dx, dz, small + 2, small + 2) || VillageFolkEntity.buildingNearFor14(town, p, small + 6) ? "a building"
                        : com.jrpetty.mcassistant.village.TownPlan.isStreet(dx, dz) || com.jrpetty.mcassistant.village.TownPlan.isSquare(dx, dz) ? "a street"
                        : MineGround.anyMeets(p.getX() - small - 1, p.getZ() - small - 1, p.getX() + small + 1, p.getZ() + small + 1) ? "the mine"
                        : !f.fieldGroundFor14(p, small + 2) ? "taken or no soil" : "free";
                    n.merge(s, 1, Integer::sum);
                }
            }
        }
        StringBuilder sb = new StringBuilder("from " + from + " to " + (from + NEAR) + " blocks out: ");
        n.forEach((k, c) -> sb.append(k).append(' ').append(c).append(", "));
        return sb.toString();
    }
}
