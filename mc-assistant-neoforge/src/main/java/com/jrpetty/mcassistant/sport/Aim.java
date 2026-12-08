package com.jrpetty.mcassistant.sport;

import com.jrpetty.mcassistant.sport.BallPhysics.Ball;
import com.jrpetty.mcassistant.sport.BallPhysics.State;
import com.jrpetty.mcassistant.sport.BallPhysics.Surface;

/**
 * [sports6] The reckoning a player does before it strikes a ball, worked out on the same physics the ball flies by
 * (BallPhysics): the speed a jump shot needs at its arc to drop through the rim; the pass weighted to where a running
 * teammate will be, arriving at its feet at a touch it can take; the golf clubs (loft, speed, spin) and the power a
 * golfer swings with for the distance it wants. Each is solved, not guessed: a few dozen flights in a plain world, cut in
 * half until they land where they should. Nothing here knows the game.
 */
public final class Aim {

    private Aim() {}

    // ------------------------------------------------------------------ a shot through a ring

    /**
     * The speed a ball needs, launched at this angle with this backspin (radians a tick), for its centre to come down
     * through a point {@code dist} away and {@code rise} above where it leaves the hand (the rim's middle). Flown on the
     * ball's own physics, so the spin's lift and the drag are reckoned in. NaN if no speed in the ball's range does it.
     */
    public static double shotSpeed(Ball b, double dist, double rise, double angle, double backspin) {
        double lo = 0.05, hi = b.maxSpeed * 1.2;
        double far = landing(b, hi, angle, rise, backspin);
        if (Double.isNaN(far) || far < dist) return Double.NaN;
        for (int i = 0; i < 36; i++) {
            double mid = (lo + hi) / 2;
            double got = landing(b, mid, angle, rise, backspin);
            if (Double.isNaN(got) || got < dist) lo = mid; else hi = mid;
        }
        return (lo + hi) / 2;
    }

    public static double shotSpeed(Ball b, double dist, double rise, double angle) {
        return shotSpeed(b, dist, rise, angle, 0.0);
    }

    private static final BallPhysics.World OPEN = (x0, y0, z0, x1, y1, z1, out) -> { };

    /** How far along a ball launched so (along +x) has gone when it comes down through this height (NaN if it never does). */
    static double landing(Ball b, double speed, double angle, double rise, double backspin) {
        State s = new State().set(0, 0, 0).vel(speed * Math.cos(angle), speed * Math.sin(angle), 0).spin(0, 0, backspin);
        BallPhysics.Shapes sh = new BallPhysics.Shapes();
        BallPhysics.Events ev = new BallPhysics.Events();
        boolean over = false;
        for (int t = 0; t < 400; t++) {
            double px = s.x, py = s.y;
            BallPhysics.step(s, b, OPEN, sh, ev);
            if (s.y > rise) over = true;
            if (over && s.vy < 0 && s.y <= rise) {
                double f = (py - rise) / (py - s.y);
                return px + (s.x - px) * f;
            }
            if (!over && s.vy < 0) return Double.NaN;
        }
        return Double.NaN;
    }

    /** The arc for a shot from so far: steep close in (a lay-up laid soft over the front of the rim), flatter from range. */
    public static double shotAngle(double dist) {
        return Math.toRadians(dist < 2.5 ? 55.75 + (2.5 - dist) * 5.5 : 58.0 - Math.min(8.0, dist * 0.9));
    }

    // ------------------------------------------------------------------ a pass along the ground

    /** The speed a rolled pass must leave the foot at to arrive {@code dist} away at {@code arrive} blocks a tick. */
    public static double rollSpeed(Ball b, Surface s, double dist, double arrive) {
        double a = b.roll * s.roll * BallPhysics.G;
        return Math.sqrt(arrive * arrive + 2.0 * a * Math.max(0.0, dist));
    }

    /** How many ticks a rolled pass takes to go {@code dist}, leaving at {@code speed} (infinite if it stops short). */
    public static double rollTime(Ball b, Surface s, double dist, double speed) {
        double a = b.roll * s.roll * BallPhysics.G;
        double d = speed * speed - 2.0 * a * dist;
        if (d < 0) return Double.POSITIVE_INFINITY;
        return a < 1.0E-9 ? dist / speed : (speed - Math.sqrt(d)) / a;
    }

    /**
     * A pass weighted to a runner: where to aim it so it meets a teammate at (tx, tz) going (tvx, tvz) blocks a tick, from
     * (px, pz), arriving at a touch it can take. {x, z, speed}: the meeting point and the speed off the foot.
     */
    public static double[] lead(Ball b, Surface s, double px, double pz, double tx, double tz, double tvx, double tvz, double arrive) {
        double mx = tx, mz = tz, speed = 0;
        for (int i = 0; i < 8; i++) {
            double d = Math.hypot(mx - px, mz - pz);
            speed = Math.min(b.maxSpeed * 0.7, rollSpeed(b, s, d, arrive));
            double t = rollTime(b, s, d, speed);
            if (Double.isInfinite(t)) t = d / Math.max(0.05, speed);
            t = Math.min(t, 60);
            mx = tx + tvx * t;
            mz = tz + tvz * t;
        }
        return new double[]{ mx, mz, speed };
    }

    // ------------------------------------------------------------------ golf

    /** The clubs: loft (degrees), the fastest it sends the ball (blocks a tick), the backspin it puts on (radians a tick per
     *  block a tick of ball speed). The putter rolls the ball true along the green. */
    public enum Club {
        DRIVER("driver", 11.0, 3.00, 4.0),
        IRON("iron", 24.0, 1.80, 11.0),
        WEDGE("wedge", 46.0, 1.30, 16.0),
        PUTTER("putter", 2.0, 0.50, 0.0);

        public final String word;
        public final double loft, top, spin;

        Club(String word, double loft, double top, double spin) {
            this.word = word;
            this.loft = loft;
            this.top = top;
            this.spin = spin;
        }
    }

    /**
     * The ball struck with this club at this power (0 to 1) toward this heading (radians: 0 along +x, turning toward +z):
     * its velocity and spin set. A shade of sidespin ({@code curl}, -1 to 1: a draw or a fade) bends it in the air.
     */
    public static void strike(State s, Club c, double power, double heading, double curl) {
        double v = c.top * Math.max(0.0, Math.min(1.0, power));
        double loft = Math.toRadians(c.loft);
        double h = v * Math.cos(loft);
        double dx = Math.cos(heading), dz = Math.sin(heading);
        s.vel(dx * h, v * Math.sin(loft), dz * h);
        if (c == Club.PUTTER) {
            s.vy = 0.0;
            s.vx = dx * v;
            s.vz = dz * v;
            s.rollTrue(BallPhysics.GOLF.radius);
            return;
        }
        // Backspin about the axis across the way it goes (−(n × d)): it lifts the ball and checks it on landing.
        double w = c.spin * v;
        s.spin(-dz * w, curl * w * 0.35, dx * w);
    }

    /**
     * How far the ball goes (carried and rolled) struck so on a level fairway (turf) with no wind: what a golfer reckons by.
     */
    public static double reach(Club c, double power, Surface lie) {
        BallPhysics.Flat w = new BallPhysics.Flat(0.0, lie);
        State s = BallPhysics.onFloor(BallPhysics.GOLF, 0.0, 0.0, 0.0);
        strike(s, c, power, 0.0, 0.0);
        BallPhysics.settle(s, BallPhysics.GOLF, w, 1200);
        return s.x;
    }

    /** The carry alone: where it first comes down. */
    public static double carry(Club c, double power) {
        BallPhysics.Flat w = new BallPhysics.Flat(0.0, Surface.TURF);
        State s = BallPhysics.onFloor(BallPhysics.GOLF, 0.0, 0.0, 0.0);
        strike(s, c, power, 0.0, 0.0);
        BallPhysics.Shapes sh = new BallPhysics.Shapes();
        BallPhysics.Events ev = new BallPhysics.Events();
        boolean up = false;
        for (int t = 0; t < 600; t++) {
            BallPhysics.step(s, BallPhysics.GOLF, w, sh, ev);
            if (s.y > BallPhysics.GOLF.radius + 0.3) up = true;
            if (up && ev.impact > 0) return ev.ix;
        }
        return s.x;
    }

    /** The club a golfer takes for this distance on this lie: the putter on the green, else the least club that gets there. */
    public static Club clubFor(double dist, Surface lie) {
        if (lie == Surface.GREEN) return Club.PUTTER;
        if (dist > reachMax(Club.IRON, lie) * 0.92 && lie != Surface.SAND && lie != Surface.ROUGH) return Club.DRIVER;
        if (dist > reachMax(Club.WEDGE, lie) * 0.9) return Club.IRON;
        return Club.WEDGE;
    }

    private static final java.util.Map<String, Double> MAX = new java.util.concurrent.ConcurrentHashMap<>();

    static double reachMax(Club c, Surface lie) {
        return MAX.computeIfAbsent(c.name() + lie.name(), k -> reach(c, 1.0, lie));
    }

    /** The power to swing this club at for the ball to finish {@code dist} away on this lie (1 if it cannot). */
    public static double powerFor(Club c, double dist, Surface lie) {
        if (reachMax(c, lie) <= dist) return 1.0;
        double lo = 0.0, hi = 1.0;
        for (int i = 0; i < 18; i++) {
            double mid = (lo + hi) / 2;
            if (reach(c, mid, lie) < dist) lo = mid; else hi = mid;
        }
        return (lo + hi) / 2;
    }

    /** The putt's speed off the face for a green's roll to finish {@code past} beyond the hole {@code dist} away. */
    public static double puttPower(double dist, double past) {
        double v = rollSpeed(BallPhysics.GOLF, Surface.GREEN, dist + past, 0.0);
        return Math.min(1.0, v / Club.PUTTER.top);
    }
}
