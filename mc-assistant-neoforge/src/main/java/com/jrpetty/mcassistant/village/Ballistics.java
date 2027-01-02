package com.jrpetty.mcassistant.village;

import java.util.ArrayList;
import java.util.List;

/**
 * [siege] The flight of a siege engine's shot, as plain arithmetic: no game in it, so the unit tests (BallisticsTest) can
 * check that a trebuchet throws a hundred to a hundred and sixty blocks, a mangonel sixty to eighty, a ballista sixty to a
 * hundred on a flat line and a cannon eighty to a hundred and forty, and that what the aim screen predicts is where the
 * shot comes down.
 *
 * <p>The world's own way with a thrown thing, a tick at a time (as an arrow flies): the shot moves by its velocity, the air
 * takes a share of that velocity ({@code drag}, 0.99 keeps 99% of it a tick), gravity pulls it down ({@code gravity} blocks
 * a tick, a tick), and the wind, where there is one, leans on it a little. The shot entity (entity/siege/SiegeShot) runs
 * exactly {@link #step}, so the predicted arc and the real one are the same numbers; only the spread of a real crew's aim
 * (and the wind's gusts) put a shot off its mark.
 *
 * <p>Units: blocks and ticks. Speeds are blocks a tick (one block a tick is twenty blocks a second); angles in degrees,
 * the pitch above the horizontal.
 */
public final class Ballistics {

    private Ballistics() {}

    /** The pull of the world on every shot, blocks a tick a tick (an arrow's). */
    public static final double GRAVITY = 0.05;
    /** The longest flight followed (ticks): twenty seconds. */
    public static final int MAX_TICKS = 400;

    // ------------------------------------------------------------------ the engines' throws

    /** The trebuchet's counterweight (kilograms) and sling (metres, in blocks): the screen's limits. */
    public static final double CW_MIN = 4050, CW_MAX = 5150, SLING_MIN = 2.0, SLING_MAX = 5.0;
    /** The trebuchet's stone, kilograms; the share of the counterweight's fall that goes into the stone; the fall (blocks). */
    public static final double TREB_STONE = 60, TREB_EFFICIENCY = 0.33, TREB_FALL = 6.0;

    /**
     * The speed a trebuchet's stone leaves the sling at (blocks a tick): the counterweight's fall, a share of it given to
     * the stone (½mv² = e·M·g·h), the longer sling whipping it a little faster (a fiftieth more a metre past two).
     */
    public static double trebuchetSpeed(double counterweight, double sling) {
        double m = clamp(counterweight, CW_MIN, CW_MAX), s = clamp(sling, SLING_MIN, SLING_MAX);
        double metresPerSecond = Math.sqrt(2 * TREB_EFFICIENCY * m * 9.81 * TREB_FALL / TREB_STONE);
        return metresPerSecond / 20.0 * (1.0 + 0.02 * (s - SLING_MIN));
    }

    /** The angle a trebuchet's sling lets the stone go at: a short sling late and high (55°), a long one early and flat (43°). */
    public static double trebuchetRelease(double sling) {
        double s = clamp(sling, SLING_MIN, SLING_MAX);
        return 55.0 - 4.0 * (s - SLING_MIN);
    }

    /** A mangonel's torsion, by the turns wound into its ropes (1 to {@link #TORSION_MAX}): its throw's speed. */
    public static final int TORSION_MAX = 10;

    public static double mangonelSpeed(double turns) {
        return 1.0 + 0.115 * clamp(turns, 1, TORSION_MAX);
    }

    /** A ballista's draw, in clicks of its ratchet (1 to {@link #DRAW_MAX}): the bolt's speed. */
    public static final int DRAW_MAX = 5;

    public static double ballistaSpeed(double clicks) {
        return 3.2 + 0.3 * clamp(clicks, 1, DRAW_MAX);
    }

    /** A cannon's charge, in measures of powder (gunpowder: 1 to {@link #CHARGE_MAX}): the ball's speed. */
    public static final int CHARGE_MAX = 4;

    public static double cannonSpeed(double measures) {
        return 2.15 + 0.16 * clamp(measures, 1, CHARGE_MAX);
    }

    // ------------------------------------------------------------------ the flight

    /** One shot's air: gravity, the share of its speed the air leaves it a tick, the wind's lean (blocks a tick a tick). */
    public record Air(double gravity, double drag, double windX, double windZ) {
        public static Air still(double drag) {
            return new Air(GRAVITY, drag, 0, 0);
        }
    }

    /**
     * One tick of flight, in place: {@code p} the position and {@code v} the velocity (x, y, z). The shot moves, then the air
     * slows it, the wind leans on it and gravity pulls it down. The shot entity calls exactly this.
     */
    public static void step(double[] p, double[] v, Air air) {
        p[0] += v[0];
        p[1] += v[1];
        p[2] += v[2];
        v[0] = v[0] * air.drag() + air.windX();
        v[1] = v[1] * air.drag() - air.gravity();
        v[2] = v[2] * air.drag() + air.windZ();
    }

    /** The velocity of a shot thrown at this speed, pitch (degrees above the level) and yaw (the game's: 0 south, 90 west). */
    public static double[] velocity(double speed, double pitch, double yaw) {
        double p = Math.toRadians(pitch), y = Math.toRadians(yaw);
        double h = Math.cos(p) * speed;
        return new double[]{ -Math.sin(y) * h, Math.sin(p) * speed, Math.cos(y) * h };
    }

    /**
     * Where a shot comes down, flying over level ground {@code drop} blocks below where it was let go (a negative drop: the
     * ground higher): the horizontal distance it covers, found where its path crosses the ground between two ticks. With
     * no wind. NaN if it never comes down within {@link #MAX_TICKS}.
     */
    public static double range(double speed, double pitch, double drop, Air air) {
        double[] p = { 0, 0, 0 }, v = velocity(speed, pitch, 0);
        double floor = -drop;
        if (floor >= 0 && v[1] <= 0) return 0;                  // thrown down at ground it stands on: it lands at once
        // It comes down on the ground once it has been over it: at once for ground below the start; for ground above, only
        // after it has risen past it (else it never reaches it at all: NaN).
        boolean rose = floor < 0 || floor == 0 && v[1] > 0;
        for (int t = 0; t < MAX_TICKS; t++) {
            double z0 = p[2], y0 = p[1];
            step(p, v, air);
            if (p[1] > floor) rose = true;
            if (rose && p[1] <= floor && v[1] < 0) {
                double f = (y0 - floor) / (y0 - p[1]);
                return z0 + (p[2] - z0) * f;
            }
            if (!rose && v[1] < 0) return Double.NaN;           // past its top, and never as high as the ground it was thrown at
        }
        return Double.NaN;
    }

    /** The ticks a shot is in the air before it comes down {@code drop} blocks below its start (NaN if never). */
    public static double flightTicks(double speed, double pitch, double drop, Air air) {
        double[] p = { 0, 0, 0 }, v = velocity(speed, pitch, 0);
        double floor = -drop;
        boolean rose = floor < 0 || floor == 0 && v[1] > 0;
        for (int t = 0; t < MAX_TICKS; t++) {
            double y0 = p[1];
            step(p, v, air);
            if (p[1] > floor) rose = true;
            if (rose && p[1] <= floor && v[1] < 0) return t + (y0 - floor) / (y0 - p[1]);
        }
        return Double.NaN;
    }

    /** The highest a shot rises over its start (blocks). */
    public static double apex(double speed, double pitch, Air air) {
        double[] p = { 0, 0, 0 }, v = velocity(speed, pitch, 0);
        double top = 0;
        for (int t = 0; t < MAX_TICKS && v[1] > 0; t++) {
            step(p, v, air);
            top = Math.max(top, p[1]);
        }
        return top;
    }

    /** The pitch that throws furthest at this speed over this drop (the air makes it a little under 45°), to a tenth of a degree. */
    public static double bestPitch(double speed, double drop, Air air) {
        double best = 45, far = -1;
        for (double a = 5; a <= 75; a += 0.5) {
            double r = range(speed, a, drop, air);
            if (r > far) { far = r; best = a; }
        }
        for (double a = best - 0.5; a <= best + 0.5; a += 0.1) {
            double r = range(speed, a, drop, air);
            if (r > far) { far = r; best = a; }
        }
        return best;
    }

    /** The furthest a shot at this speed goes over this drop. */
    public static double maxRange(double speed, double drop, Air air) {
        return range(speed, bestPitch(speed, drop, air), drop, air);
    }

    /**
     * The pitch to put a shot down {@code distance} blocks off, {@code drop} below its start: the low, flat arc
     * ({@code high} false: under the best pitch) or the high, plunging one; NaN when it is out of reach. To a hundredth of a
     * degree, by halving.
     */
    public static double pitchFor(double speed, double distance, double drop, Air air, boolean high) {
        double best = bestPitch(speed, drop, air);
        if (range(speed, best, drop, air) < distance) return Double.NaN;
        double lo = high ? best : -20, hi = high ? 85 : best;
        // On the low arc the range rises with the pitch; on the high one it falls.
        if (!high && !(range(speed, lo, drop, air) <= distance)) return lo;
        for (int i = 0; i < 60; i++) {
            double mid = (lo + hi) / 2, r = range(speed, mid, drop, air);
            if (Double.isNaN(r)) r = 0;
            if ((r < distance) != high) lo = mid;
            else hi = mid;
        }
        return (lo + hi) / 2;
    }

    /** The speed a shot at this pitch wants to come down {@code distance} off, {@code drop} below; NaN past {@code most}. */
    public static double speedFor(double pitch, double distance, double drop, Air air, double most) {
        if (range(most, pitch, drop, air) < distance) return Double.NaN;
        double lo = 0.05, hi = most;
        for (int i = 0; i < 60; i++) {
            double mid = (lo + hi) / 2, r = range(mid, pitch, drop, air);
            if (Double.isNaN(r) || r < distance) lo = mid;
            else hi = mid;
        }
        return (lo + hi) / 2;
    }

    /**
     * The path, a point a tick ({x, y, z} from the start), till it falls {@code floor} blocks below the start or the ticks
     * run out: what the aim screen draws, before it looks for the ground along it.
     */
    public static List<double[]> path(double[] velocity, Air air, double floor, int ticks) {
        List<double[]> out = new ArrayList<>();
        double[] p = { 0, 0, 0 }, v = velocity.clone();
        out.add(p.clone());
        for (int t = 0; t < ticks; t++) {
            step(p, v, air);
            out.add(p.clone());
            if (p[1] < -floor && v[1] < 0) break;
        }
        return out;
    }

    // ------------------------------------------------------------------ the aim

    /**
     * How far off its mark a shot strays, in degrees (one standard deviation, of the pitch and the yaw alike): the engine's
     * own play ({@code base}), halved by a skilled crew (skill 0 to 1), widened by a short-handed one (crew short of what it
     * wants) and by the wind's strength (blocks a tick a tick: a gale is 0.004).
     */
    public static double spread(double base, double skill, int crew, int wants, double wind) {
        double s = base * (1.0 - 0.5 * clamp(skill, 0, 1));
        if (wants > 0 && crew < wants) s *= 1.0 + 0.5 * (wants - Math.max(0, crew)) / wants;
        return s + Math.abs(wind) * 250.0;
    }

    /** The reload (ticks) for a crew of {@code crew} of the {@code wants} an engine wants, at this skill: a hand short is slower. */
    public static int reload(int base, int crew, int wants, double skill) {
        int c = Math.max(1, crew);
        double hands = Math.min(c, wants * 1.5) / Math.max(1, wants);
        double t = base / Math.max(0.25, hands) * (1.15 - 0.3 * clamp(skill, 0, 1));
        return (int) Math.max(20, Math.round(t));
    }

    static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : x > hi ? hi : x;
    }
}
