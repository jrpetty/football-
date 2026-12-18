package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [harbour] Walking a ship's decks while she is under way. Her riders keep their places in her own frame (along her {@code u},
 * up {@code v} from her waterline, across her {@code w}: ShipEntity), and each step is worked out there against her blocks
 * as a player's step is against the world's: the same walking pace, friction, gravity, jump and step up (her stairs), her
 * rails and bulwarks solid, her ladders climbable, her doors open. Nothing is in the world for her, so nothing in the world
 * can push a rider through her deck, whatever her heading, and the server never sees a player floating.
 *
 * <p>Who works it out: the rider's own client, at once, for its player (so walking answers the keys with no lag); the
 * server checks every place it is told (inside her and clear of her blocks, not too far from the last) and puts a rider
 * back where he was if not; everybody else sees the place the server keeps.
 */
public final class DeckWalk {

    private DeckWalk() {}

    /** A walker's box: half its width, its height; the step it takes up without jumping. */
    public static final double HALF = 0.3, HEIGHT = 1.8, STEP = 0.6;

    /** A walker now: where (her frame), how fast, on her deck or not. */
    public record Walk(double u, double v, double w, double du, double dv, double dw, boolean onGround) {
        public Vec3 at() {
            return new Vec3(u, v, w);
        }

        public static Walk standing(Vec3 p) {
            return new Walk(p.x, p.y, p.z, 0, 0, 0, true);
        }
    }

    /** Her blocks as a walker meets them: each cell's collision shape placed in her frame, the climbable cells, and the walls of air round her. */
    public static final class Hull {
        final Map<Long, VoxelShape> shapes = new HashMap<>();
        final Set<Long> climb = new HashSet<>();
        /** Columns (a, b) round her with nothing of hers in them: a walker may not step out into them. */
        final Set<Long> open = new HashSet<>();
        final int minA, maxA, minB, maxB, minY, maxY;
        final Vec3 deck;

        Hull(ShipDesign.Plan p) {
            Set<Long> columns = new HashSet<>();
            for (ShipDesign.Cell c : p.cells) {
                if (c.role() == ShipDesign.Role.AIR) continue;
                columns.add(col(c.a(), c.b()));
                BlockState st = c.state();
                if (st.is(BlockTags.CLIMBABLE)) climb.add(c.key());
                if (st.getBlock() instanceof DoorBlock) continue;                  // her doors stand open under way
                VoxelShape s = st.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                if (s.isEmpty()) continue;
                shapes.put(c.key(), s.move(c.a() - 0.5, c.y(), c.b() - 0.5));
            }
            minA = p.minA; maxA = p.maxA; minB = p.minB; maxB = p.maxB; minY = p.minY; maxY = p.maxY;
            for (int a = minA - 2; a <= maxA + 2; a++) {
                for (int b = minB - 2; b <= maxB + 2; b++) if (!columns.contains(col(a, b))) open.add(col(a, b));
            }
            int[] d = p.stands.getOrDefault("deck", new int[]{ p.gangway[0], 0, p.mainDeck + 1 });
            deck = new Vec3(d[0], d[2], d[1]);
        }

        /** Her shapes (and the walls of air round her) that might meet this box (her frame). */
        List<VoxelShape> near(AABB box) {
            List<VoxelShape> out = new ArrayList<>();
            int a0 = Mth.floor(box.minX + 0.5), a1 = Mth.floor(box.maxX + 0.5);
            int b0 = Mth.floor(box.minZ + 0.5), b1 = Mth.floor(box.maxZ + 0.5);
            int y0 = Mth.floor(box.minY) - 1, y1 = Mth.floor(box.maxY);
            for (int a = a0; a <= a1; a++) {
                for (int b = b0; b <= b1; b++) {
                    if (open.contains(col(a, b))) {
                        out.add(Shapes.box(a - 0.5, minY - 8, b - 0.5, a + 0.5, maxY + 8, b + 0.5));
                        continue;
                    }
                    if (a < minA - 2 || a > maxA + 2 || b < minB - 2 || b > maxB + 2) {
                        out.add(Shapes.box(a - 0.5, minY - 8, b - 0.5, a + 0.5, maxY + 8, b + 0.5));
                        continue;
                    }
                    for (int y = y0; y <= y1; y++) {
                        VoxelShape s = shapes.get(ShipDesign.pack(a, b, y));
                        if (s != null) out.add(s);
                    }
                }
            }
            return out;
        }

        boolean climbable(AABB box) {
            int a0 = Mth.floor(box.minX + 0.5), a1 = Mth.floor(box.maxX + 0.5);
            int b0 = Mth.floor(box.minZ + 0.5), b1 = Mth.floor(box.maxZ + 0.5);
            int y0 = Mth.floor(box.minY), y1 = Mth.floor(box.minY + 0.5);
            for (int a = a0; a <= a1; a++) for (int b = b0; b <= b1; b++) for (int y = y0; y <= y1; y++) {
                if (climb.contains(ShipDesign.pack(a, b, y))) return true;
            }
            return false;
        }

        /** Her main deck's standing place (her frame): where a walker lost from her is put back. */
        public Vec3 deck() {
            return deck;
        }

        private static long col(int a, int b) {
            return ShipDesign.pack(a, b, 0);
        }
    }

    private static final Map<ShipClass, Hull> HULLS = new EnumMap<>(ShipClass.class);

    /** Her hull as walkers meet it (the same for every colour of her). */
    public static synchronized Hull hull(ShipClass k) {
        return HULLS.computeIfAbsent(k, x -> new Hull(ShipDesign.of(x, DyeColor.WHITE)));
    }

    private static final Map<ShipDesign.Plan, Hull> BY_PLAN = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** [harbour] Her hull as she is fitted now (what her people put aboard her is as solid as her own blocks). */
    public static Hull hull(ShipDesign.Plan p) {
        return BY_PLAN.computeIfAbsent(p, Hull::new);
    }

    public static AABB box(double u, double v, double w) {
        return new AABB(u - HALF, v, w - HALF, u + HALF, v + HEIGHT, w + HALF);
    }

    /** Is this a place a walker may stand (in her, his box clear of her blocks)? */
    public static boolean clear(Hull h, Vec3 p) {
        if (p.x < h.minA - 2 || p.x > h.maxA + 2 || p.z < h.minB - 2 || p.z > h.maxB + 2 || p.y < h.minY - 1 || p.y > h.maxY + 2) return false;
        AABB box = box(p.x, p.y, p.z).deflate(0.02);
        VoxelShape me = Shapes.create(box);
        for (VoxelShape s : h.near(box)) if (Shapes.joinIsNotEmpty(s, me, BooleanOp.AND)) return false;
        return true;
    }

    /**
     * One step (a tick) of a walker: the keys (strafe and forward, -1..1), jump, sneak (a slow step), sprint; where he looks
     * (his yaw, the world's degrees), her heading (degrees: 0 east, 90 south), his walking speed (the attribute's base).
     */
    public static Walk step(Hull h, Walk s, float strafe, float forward, boolean jump, boolean sneak, boolean sprint,
                            float yaw, float heading, double speed) {
        if (sneak) {
            strafe *= 0.3F;
            forward *= 0.3F;
        }
        double len = strafe * strafe + forward * forward;
        if (len > 1) {
            double n = Math.sqrt(len);
            strafe /= (float) n;
            forward /= (float) n;
        }
        double friction = s.onGround ? 0.6 * 0.91 : 0.91;
        double accel = s.onGround ? speed * (sprint ? 1.3 : 1.0) * (0.21600002 / (friction * friction * friction)) : (sprint ? 0.026 : 0.02);
        // The keys, turned by where he looks (the world's frame), then into hers.
        float sy = Mth.sin(yaw * Mth.DEG_TO_RAD), cy = Mth.cos(yaw * Mth.DEG_TO_RAD);
        double wx = (strafe * cy - forward * sy) * accel, wz = (forward * cy + strafe * sy) * accel;
        double hr = Math.toRadians(heading), ch = Math.cos(hr), sh = Math.sin(hr);
        double du = s.du + wx * ch + wz * sh, dw = s.dw - wx * sh + wz * ch, dv = s.dv;
        if (jump && s.onGround) {
            dv = 0.42;
            if (sprint && forward > 0) {
                double fx = -sy * 0.2, fz = cy * 0.2;
                du += fx * ch + fz * sh;
                dw += -fx * sh + fz * ch;
            }
        }
        AABB box = box(s.u, s.v, s.w);
        boolean climbing = h.climbable(box);
        if (climbing) {
            du = Mth.clamp(du, -0.15, 0.15);
            dw = Mth.clamp(dw, -0.15, 0.15);
            dv = Math.max(dv, sneak ? 0 : -0.15);
        }
        Vec3 want = new Vec3(du, dv, dw);
        Vec3 got = collide(h, box, want, s.onGround);
        boolean hitX = Math.abs(got.x - want.x) > 1e-7, hitZ = Math.abs(got.z - want.z) > 1e-7, hitY = Math.abs(got.y - want.y) > 1e-7;
        boolean ground = hitY && want.y < 0;
        double u = s.u + got.x, v = s.v + got.y, w = s.w + got.z;
        if (hitX) du = 0;
        if (hitZ) dw = 0;
        if (hitY) dv = 0;
        if (climbing && (hitX || hitZ || jump)) dv = 0.2;
        dv = (dv - 0.08) * 0.98;
        du *= friction;
        dw *= friction;
        if (Math.abs(du) < 0.003) du = 0;
        if (Math.abs(dw) < 0.003) dw = 0;
        // Lost from her (never, through her rails and the walls of air round her; but a place gone wrong is put right).
        if (v < h.minY - 2) return Walk.standing(h.deck());
        return new Walk(u, v, w, du, dv, dw, ground);
    }

    /** Her blocks against a move (her frame), with the step up onto a stair or a deck's edge as the world's walkers have it. */
    static Vec3 collide(Hull h, AABB box, Vec3 m, boolean onGround) {
        List<VoxelShape> shapes = h.near(box.expandTowards(m).expandTowards(0, STEP, 0).inflate(1.0E-7));
        Vec3 r = m.lengthSqr() == 0 ? m : with(m, box, shapes);
        boolean hitX = m.x != r.x, hitZ = m.z != r.z, hitY = m.y != r.y;
        boolean ground = onGround || hitY && m.y < 0;
        if (ground && (hitX || hitZ)) {
            Vec3 a = with(new Vec3(m.x, STEP, m.z), box, shapes);
            Vec3 up = with(new Vec3(0, STEP, 0), box.expandTowards(m.x, 0, m.z), shapes);
            if (up.y < STEP) {
                Vec3 b = with(new Vec3(m.x, 0, m.z), box.move(up), shapes).add(up);
                if (b.horizontalDistanceSqr() > a.horizontalDistanceSqr()) a = b;
            }
            if (a.horizontalDistanceSqr() > r.horizontalDistanceSqr()) {
                return a.add(with(new Vec3(0, -a.y + m.y, 0), box.move(a), shapes));
            }
        }
        return r;
    }

    private static Vec3 with(Vec3 m, AABB box, List<VoxelShape> shapes) {
        if (shapes.isEmpty()) return m;
        double x = m.x, y = m.y, z = m.z;
        if (y != 0) {
            y = Shapes.collide(Direction.Axis.Y, box, shapes, y);
            if (y != 0) box = box.move(0, y, 0);
        }
        boolean zFirst = Math.abs(x) < Math.abs(z);
        if (zFirst && z != 0) {
            z = Shapes.collide(Direction.Axis.Z, box, shapes, z);
            if (z != 0) box = box.move(0, 0, z);
        }
        if (x != 0) {
            x = Shapes.collide(Direction.Axis.X, box, shapes, x);
            if (!zFirst && x != 0) box = box.move(x, 0, 0);
        }
        if (!zFirst && z != 0) z = Shapes.collide(Direction.Axis.Z, box, shapes, z);
        return new Vec3(x, y, z);
    }

    // ------------------------------------------------------------------ her frame and the world's

    /** Her frame to the world's: a place on her (u, v, w) where she is now. */
    public static Vec3 toWorld(double ex, double ey, double ez, float heading, Vec3 local) {
        double h = Math.toRadians(heading);
        return new Vec3(ex + local.x * Math.cos(h) - local.z * Math.sin(h), ey + local.y, ez + local.x * Math.sin(h) + local.z * Math.cos(h));
    }

    /** The world's to her frame. */
    public static Vec3 toLocal(double ex, double ey, double ez, float heading, Vec3 world) {
        double h = Math.toRadians(heading);
        double dx = world.x - ex, dz = world.z - ez;
        return new Vec3(dx * Math.cos(h) + dz * Math.sin(h), world.y - ey, -dx * Math.sin(h) + dz * Math.cos(h));
    }
}
