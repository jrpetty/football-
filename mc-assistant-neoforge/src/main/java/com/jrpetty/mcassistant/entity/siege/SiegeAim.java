package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.village.Ballistics;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * [siege] Where an engine's shot would come down as it stands aimed: the arc, a point a tick, followed through the world
 * until it meets a block (the same sum the shot flies by, Ballistics.step, from the same muzzle at the same speed), the
 * point it lands, how far that is across the ground and how long it takes. The aim screen draws it (a client, every frame
 * it moves), the server answers with it (and with whether the shot may strike there), and the folk crews aim by it.
 */
public final class SiegeAim {

    private SiegeAim() {}

    /** The predicted flight: its points (a tick apart), where it lands (null if it never does), across the ground, ticks. */
    public record Arc(List<Vec3> points, @Nullable Vec3 landing, double range, int ticks, double apex) {}

    /** The velocity an engine set like this gives its shot, at this bearing (no spread). */
    public static Vec3 velocity(Engine k, double a, double b, float yaw) {
        double[] v = Ballistics.velocity(k.speed(a, b), k.pitch(a, b), yaw);
        return new Vec3(v[0], v[1], v[2]);
    }

    /** As it stands now. */
    public static Arc predict(Level level, SiegeEngineEntity e, @Nullable Ammo ammo) {
        Engine k = e.kind();
        Ammo a = ammo != null ? ammo : e.loaded() != null ? e.loaded() : e.next();
        return predict(level, e.muzzle(e.aimYaw()), velocity(k, e.controlA(), e.controlB(), e.aimYaw()), k.air(a), e);
    }

    /** At other settings (the screen's sliders before they are sent). */
    public static Arc predict(Level level, SiegeEngineEntity e, double ca, double cb, float yaw, @Nullable Ammo ammo) {
        Engine k = e.kind();
        Ammo a = ammo != null ? ammo : e.next();
        Vec3 muzzle = e.muzzleAt(yaw, ca);
        return predict(level, muzzle, velocity(k, ca, cb, yaw), k.air(a), e);
    }

    /** From this muzzle at this velocity through this air, till it meets a block or the ticks run out. */
    public static Arc predict(Level level, Vec3 muzzle, Vec3 velocity, Ballistics.Air air, @Nullable net.minecraft.world.entity.Entity self) {
        List<Vec3> pts = new ArrayList<>();
        double[] p = { muzzle.x, muzzle.y, muzzle.z }, v = { velocity.x, velocity.y, velocity.z };
        pts.add(muzzle);
        Vec3 landing = null;
        int ticks = 0;
        double apex = muzzle.y;
        for (int t = 0; t < Ballistics.MAX_TICKS; t++) {
            Vec3 from = new Vec3(p[0], p[1], p[2]);
            Vec3 to = new Vec3(p[0] + v[0], p[1] + v[1], p[2] + v[2]);
            if (!com.jrpetty.mcassistant.entity.Arrived.at(level, net.minecraft.core.BlockPos.containing(to)) && t > 2) {
                // Off where the world is not loaded: carried on to the muzzle's level as though over flat ground.
                Ballistics.step(p, v, air);
                pts.add(new Vec3(p[0], p[1], p[2]));
                if (p[1] < muzzle.y - 64) break;
                continue;
            }
            HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
                self != null ? net.minecraft.world.phys.shapes.CollisionContext.of(self) : net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS) {
                landing = hit.getLocation();
                pts.add(landing);
                ticks = t + 1;
                break;
            }
            Ballistics.step(p, v, air);
            apex = Math.max(apex, p[1]);
            pts.add(new Vec3(p[0], p[1], p[2]));
            if (p[1] < level.getMinBuildHeight()) break;
        }
        double range = landing == null ? 0 : Math.hypot(landing.x - muzzle.x, landing.z - muzzle.z);
        return new Arc(pts, landing, range, ticks, apex - muzzle.y);
    }
}
