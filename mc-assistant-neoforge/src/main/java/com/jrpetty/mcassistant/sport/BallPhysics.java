package com.jrpetty.mcassistant.sport;

/**
 * [sports6] A ball's flight, bounce and roll, for the football, the basketball and the golf ball alike: one model, three
 * balls ({@link Ball}), and the world given as boxes and rings ({@link World}), so it runs the same on the server (the
 * truth), on the client (its guess between the server's word) and in a plain test with no game at all.
 *
 * <p><b>Units.</b> Blocks and ticks: a block is a metre, a tick a twentieth of a second. Gravity is the game's own fall for a
 * thrown thing, {@link #G} = 0.04 blocks a tick a tick (16 m/s²): a ball falls like the arrows and the snowballs round it.
 * Quadratic drag and the Magnus lift come out with the same constants in these units as in metres and seconds (each is a
 * length to the minus one or a pure number), so the balls' are the real balls' worked out: k = ρ·Cd·A / 2m, S = ρ·A·r / 2m.
 *
 * <p><b>In the air</b>: gravity; the air's drag against the ball's way through it (the wind's, where there is wind); the
 * Magnus force across it, ω × v, which bends a struck ball the way its spin turns (a swerving shot, a golf ball's backspin
 * holding it up); the spin itself dying slowly.
 *
 * <p><b>Meeting something</b>: a sphere against boxes (every block's own shape: a post, a crossbar, a wall, a slab, the
 * cup in a green) and against rings (a basketball rim, a torus of its own thickness). The touch is found at the nearest
 * point of the box, so a ball off a post's edge goes off at the angle it struck the edge, not square. The bounce keeps
 * {@code e = ball × surface} of the speed into the surface; the friction at the point of contact works on the ball's
 * spin and its run together (an impulse up to μ times the bounce's, never more than stops the slip), so topspin kicks a
 * bounce on low and quick, backspin checks it and sits it up, and a ball skidding off a kick picks up its roll.
 *
 * <p><b>On the ground</b>: sliding friction until it rolls true, then the rolling resistance of the surface (turf, the
 * green, sand, a court); the lie of the land (the slope worked out from the columns round it, {@link World#top}) pulls a
 * rolling ball downhill at g·sinθ/(1+α), which is what makes a putt break; a step no higher than a slab is rolled up at
 * the cost of the speed it takes to climb it, and a higher one is a wall.
 *
 * <p><b>Sub-steps</b>: a tick is cut so the ball never moves more than a sixth of its radius at a time (never more than
 * its radius, at the hardest a golf ball is struck), so it cannot pass
 * through anything, however thin and however hard it was struck (a post at full power; a golf ball's drive past a fence).
 */
public final class BallPhysics {

    private BallPhysics() {}

    /** Gravity, blocks a tick a tick. */
    public static final double G = 0.04;
    /** Slower than this into a surface (blocks a tick), a ball does not bounce: it settles on it. */
    public static final double SETTLE = 0.035;
    /** The highest step a rolling ball goes up (a slab, a path's edge, a carpet), blocks. */
    public static final double STEP = 0.55;
    /** The most sub-steps a tick. */
    static final int MOST_STEPS = 96;
    /** The most of its radius a ball moves in a sub-step (a bounce's height comes out true to a few in a thousand). */
    static final double FRAC = 0.15;

    // ------------------------------------------------------------------ what it meets

    /**
     * What the ball meets: how much of a bounce it gives back (times the ball's own), how it grips (μ, for the spin and the
     * skid), and how it slows a rolling ball (times the ball's own rolling resistance on turf).
     */
    public enum Surface {
        TURF(0.78, 0.40, 1.00, "the turf"),
        GRASS(0.72, 0.45, 1.40, "the grass"),
        ROUGH(0.50, 0.60, 3.20, "the rough"),
        GREEN(0.52, 0.35, 0.42, "the green"),
        SAND(0.14, 0.90, 9.00, "the sand"),
        EARTH(0.60, 0.55, 1.70, "the earth"),
        COURT(0.88, 0.55, 0.28, "the court"),
        WOOD(0.76, 0.40, 0.32, "wood"),
        STONE(0.82, 0.45, 0.30, "stone"),
        METAL(0.62, 0.20, 0.30, "iron"),
        GLASS(0.80, 0.15, 0.30, "glass"),
        NET(0.08, 1.20, 30.0, "the net"),
        SOFT(0.25, 0.80, 6.00, "something soft"),
        SNOW(0.20, 0.60, 6.00, "the snow"),
        ICE(0.70, 0.04, 0.10, "the ice");

        public final double bounce, grip, roll;
        public final String words;

        Surface(double bounce, double grip, double roll, String words) {
            this.bounce = bounce;
            this.grip = grip;
            this.roll = roll;
            this.words = words;
        }

        private static final Surface[] ALL = values();

        public static Surface of(int i) { return i >= 0 && i < ALL.length ? ALL[i] : TURF; }
    }

    /**
     * A ball: its radius (blocks), its inertia as a share of m·r² (2/3 a hollow ball, 2/5 a solid one), the air's drag on it
     * (k, per block), its Magnus lift (S), its own bounce (times the surface's), its rolling resistance on turf (times g), how
     * much of its spin it keeps a tick in the air, and the hardest it can be struck (blocks a tick). {@code floats}: it
     * floats on water (a golf ball sinks).
     */
    public static final class Ball {
        public final String name;
        public final double radius, alpha, drag, magnus, bounce, roll, spinKeep, maxSpeed;
        public final boolean floats;

        public Ball(String name, double radius, double alpha, double drag, double magnus, double bounce, double roll,
                    double spinKeep, double maxSpeed, boolean floats) {
            this.name = name; this.radius = radius; this.alpha = alpha; this.drag = drag; this.magnus = magnus;
            this.bounce = bounce; this.roll = roll; this.spinKeep = spinKeep; this.maxSpeed = maxSpeed; this.floats = floats;
        }

        public String name() { return name; }
    }

    /** A leather football: half a block across, hollow, the real ball's drag and lift (k 0.012, S 0.0055). */
    public static final Ball FOOTBALL = new Ball("football", 0.25, 2.0 / 3.0, 0.012, 0.0055, 0.88, 0.060, 0.994, 1.7, true);
    /** A basketball: two-fifths of a block, hollow, livelier (its own bounce whole), a touch more drag. */
    public static final Ball BASKETBALL = new Ball("basketball", 0.20, 2.0 / 3.0, 0.016, 0.0050, 1.00, 0.050, 0.993, 1.4, true);
    /** A golf ball: small, solid, slippery in the air (k 0.0045) and lifted hard by its backspin (S 0.0006); it sinks. */
    public static final Ball GOLF = new Ball("golf ball", 0.07, 0.4, 0.0045, 0.0006, 0.66, 0.350, 0.998, 4.2, false);

    // ------------------------------------------------------------------ the ball's state

    /** Where the ball is (its centre), how it is going (blocks a tick), its spin (radians a tick), and whether it is down. */
    public static final class State {
        public double x, y, z;
        public double vx, vy, vz;
        public double wx, wy, wz;
        /** Resting or rolling on something under it at the end of the last tick, and what. */
        public boolean ground;
        public Surface under = Surface.TURF;
        /** The ground's normal under it (straight up on a level floor). */
        public double nx, ny = 1.0, nz;
        /** Lying still: nothing to do until something moves it. */
        public boolean still;

        public State set(double x, double y, double z) { this.x = x; this.y = y; this.z = z; still = false; return this; }

        public State vel(double vx, double vy, double vz) { this.vx = vx; this.vy = vy; this.vz = vz; still = false; return this; }

        public State spin(double wx, double wy, double wz) { this.wx = wx; this.wy = wy; this.wz = wz; still = false; return this; }

        public double speed() { return Math.sqrt(vx * vx + vy * vy + vz * vz); }

        public double flatSpeed() { return Math.sqrt(vx * vx + vz * vz); }

        public double spinRate() { return Math.sqrt(wx * wx + wy * wy + wz * wz); }

        public State copy() {
            State s = new State();
            s.x = x; s.y = y; s.z = z; s.vx = vx; s.vy = vy; s.vz = vz; s.wx = wx; s.wy = wy; s.wz = wz;
            s.ground = ground; s.under = under; s.nx = nx; s.ny = ny; s.nz = nz; s.still = still;
            return s;
        }

        /** Rolling true on the ground: the spin that matches its run (no slip at the point of contact). */
        public void rollTrue(double radius) {
            // ω = (n × v) / r, n up: (vz, 0, -vx) / r
            wx = vz / radius;
            wy = 0.0;
            wz = -vx / radius;
        }
    }

    // ------------------------------------------------------------------ the world, as the ball sees it

    /** The boxes and rings near the ball, filled by the world for each tick; reused, nothing made a tick. */
    public static final class Shapes {
        /** min x, y, z, max x, y, z, surface: seven doubles a box. */
        double[] box = new double[7 * 32];
        int boxes;
        /** Rings: centre x, y, z, radius, tube radius, surface. */
        double[] ring = new double[6 * 4];
        int rings;
        /** Soft zones (a net under a rim): centre x, top y, centre z, radius, depth. */
        double[] soft = new double[5 * 4];
        int softs;

        public void clear() { boxes = 0; rings = 0; softs = 0; }

        public int boxCount() { return boxes; }

        public void box(double x0, double y0, double z0, double x1, double y1, double z1, Surface s) {
            if (boxes * 7 + 7 > box.length) box = java.util.Arrays.copyOf(box, box.length * 2);
            int i = boxes++ * 7;
            box[i] = x0; box[i + 1] = y0; box[i + 2] = z0; box[i + 3] = x1; box[i + 4] = y1; box[i + 5] = z1;
            box[i + 6] = s.ordinal();
        }

        public void ring(double x, double y, double z, double radius, double tube, Surface s) {
            if (rings * 6 + 6 > ring.length) ring = java.util.Arrays.copyOf(ring, ring.length * 2);
            int i = rings++ * 6;
            ring[i] = x; ring[i + 1] = y; ring[i + 2] = z; ring[i + 3] = radius; ring[i + 4] = tube; ring[i + 5] = s.ordinal();
        }

        public void soft(double x, double top, double z, double radius, double depth) {
            if (softs * 5 + 5 > soft.length) soft = java.util.Arrays.copyOf(soft, soft.length * 2);
            int i = softs++ * 5;
            soft[i] = x; soft[i + 1] = top; soft[i + 2] = z; soft[i + 3] = radius; soft[i + 4] = depth;
        }
    }

    /** The world round the ball. */
    public interface World {
        /** Every solid box, ring and net near here, into {@code out}. */
        void shapes(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Shapes out);

        /** The top of the ground in this block column near this height (the lie of the land), or NaN. */
        default double top(int bx, int bz, double nearY) { return Double.NaN; }

        /** Is this point under water? */
        default boolean water(double x, double y, double z) { return false; }

        /** The wind here, blocks a tick, into {@code out} (x, y, z): still by default. */
        default void wind(double x, double y, double z, double[] out) { out[0] = 0; out[1] = 0; out[2] = 0; }
    }

    /** What happened in a tick: the hardest knock and on what, the rim touched, a ring passed down through, the net. */
    public static final class Events {
        public double impact;
        public Surface impactOn;
        public double ix, iy, iz;
        public int rimHits;
        public double rimSpeed;
        /** The ring passed down through (its index in the world's rings), or -1. */
        public int through = -1;
        public boolean net, water, climbed;
        /** Sub-steps taken (the tests: no tunnelling at any speed). */
        public int steps;

        public void reset() {
            impact = 0; impactOn = null; rimHits = 0; rimSpeed = 0; through = -1; net = false; water = false; climbed = false; steps = 0;
        }
    }

    // ------------------------------------------------------------------ a tick

    /** A tick of the ball's life: forces, flight in sub-steps, every touch, the roll. */
    public static void step(State s, Ball b, World w, Shapes shapes, Events ev) {
        ev.reset();
        double speed = s.speed();
        if (s.still && speed < 1.0E-6) {
            // Lying still: is the ground still under it? (A block taken from under it: it falls.)
            shapes.clear();
            w.shapes(s.x - b.radius - 0.1, s.y - b.radius - 0.2, s.z - b.radius - 0.1, s.x + b.radius + 0.1, s.y + b.radius, s.z + b.radius + 0.1, shapes);
            if (supported(s, b, shapes)) return;
            s.still = false;
        }
        s.still = false;
        if (speed > b.maxSpeed * 1.6) {
            double k = b.maxSpeed * 1.6 / speed;
            s.vx *= k; s.vy *= k; s.vz *= k;
            speed = b.maxSpeed * 1.6;
        }
        // The shapes along this tick's way (and a margin round it).
        double r = b.radius, m = r + 0.6;
        double ex = s.x + s.vx, ey = s.y + s.vy - G, ez = s.z + s.vz;
        shapes.clear();
        w.shapes(Math.min(s.x, ex) - m, Math.min(s.y, ey) - m - 0.6, Math.min(s.z, ez) - m,
            Math.max(s.x, ex) + m, Math.max(s.y, ey) + m, Math.max(s.z, ez) + m, shapes);
        int n = shapes.boxes + shapes.rings + shapes.softs == 0 ? Math.max(1, (int) Math.ceil(speed / 1.0))
            : Math.max(2, Math.min(MOST_STEPS, (int) Math.ceil((speed + G) / (r * FRAC))));
        double dt = 1.0 / n;
        boolean wasGround = s.ground;
        // The lie of the land under it, once a tick (the slope it rolls down).
        double[] lie = LIE.get();
        lie[0] = 0; lie[1] = 0;
        if (wasGround && s.ny > 0.95) lie(w, s, b, lie);
        double[] wind = WIND.get();
        w.wind(s.x, s.y, s.z, wind);
        boolean wet = w.water(s.x, s.y, s.z);
        if (wet) ev.water = true;
        s.ground = false;
        for (int i = 0; i < n; i++) {
            ev.steps++;
            forces(s, b, dt, wind, wet, wasGround || s.ground, lie);
            double py = s.y;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.z += s.vz * dt;
            touch(s, b, shapes, dt, ev, wasGround || s.ground);
            rings(s, b, shapes, ev, py);
            softs(s, b, shapes, dt, ev);
            s.vy -= G * dt * 0.5;
        }
        // The spin dies a little in the air; on the ground the roll keeps it true (touch), the sidespin dies quicker.
        if (!s.ground) {
            s.wx *= b.spinKeep; s.wy *= b.spinKeep; s.wz *= b.spinKeep;
        } else {
            double wn = s.wx * s.nx + s.wy * s.ny + s.wz * s.nz;
            double cut = wn * 0.12;
            s.wx -= cut * s.nx; s.wy -= cut * s.ny; s.wz -= cut * s.nz;
            // At rest: still, if the slope cannot move it against its rolling resistance.
            double slope = Math.sqrt(lie[0] * lie[0] + lie[1] * lie[1]);
            double c = b.roll * s.under.roll;
            if (s.flatSpeed() < 0.0025 && Math.abs(s.vy) < 0.025 && slope / (1.0 + b.alpha) <= c) {
                s.vx = 0; s.vy = 0; s.vz = 0; s.wx = 0; s.wy = 0; s.wz = 0;
                s.still = true;
            }
        }
    }

    private static final ThreadLocal<double[]> LIE = ThreadLocal.withInitial(() -> new double[2]);
    private static final ThreadLocal<double[]> WIND = ThreadLocal.withInitial(() -> new double[3]);

    /** Is a still ball held up by something under it? */
    static boolean supported(State s, Ball b, Shapes sh) {
        double foot = s.y - b.radius;
        for (int i = 0; i < sh.boxes; i++) {
            int k = i * 7;
            if (s.x < sh.box[k] - 0.01 || s.x > sh.box[k + 3] + 0.01 || s.z < sh.box[k + 2] - 0.01 || s.z > sh.box[k + 5] + 0.01) continue;
            if (Math.abs(sh.box[k + 4] - foot) < 0.03) return true;
        }
        for (int i = 0; i < sh.rings; i++) {
            int k = i * 6;
            double dx = s.x - sh.ring[k], dz = s.z - sh.ring[k + 2];
            double rho = Math.sqrt(dx * dx + dz * dz) - sh.ring[k + 3], dy = s.y - sh.ring[k + 1];
            if (rho * rho + dy * dy < (b.radius + sh.ring[k + 4] + 0.03) * (b.radius + sh.ring[k + 4] + 0.03) && dy > 0) return true;
        }
        return false;
    }

    /** Gravity, the air and the spin's lift; on the ground, the slope; in water, the water. */
    static void forces(State s, Ball b, double dt, double[] wind, boolean wet, boolean down, double[] lie) {
        s.vy -= G * dt * 0.5;                                   // half the fall now, half after the move: a true parabola
        double rx = s.vx - wind[0], ry = s.vy - wind[1], rz = s.vz - wind[2];
        double rv = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (rv > 1.0E-9) {
            double k = b.drag * rv * dt;
            s.vx -= k * rx; s.vy -= k * ry; s.vz -= k * rz;
            // Magnus: S · (ω × v)
            double S = b.magnus * dt;
            s.vx += S * (s.wy * rz - s.wz * ry);
            s.vy += S * (s.wz * rx - s.wx * rz);
            s.vz += S * (s.wx * ry - s.wy * rx);
        }
        if (down && (lie[0] != 0 || lie[1] != 0)) {
            double a = G / (1.0 + b.alpha) * dt;
            s.vx -= a * lie[0];
            s.vz -= a * lie[1];
        }
        if (wet) {
            double keep = Math.pow(0.80, dt);
            s.vx *= keep; s.vz *= keep; s.vy *= keep;
            s.vy += (b.floats ? 1.9 : 0.35) * G * dt;
            if (b.floats && s.vy > 0.06) s.vy = 0.06;
            s.wx *= keep; s.wy *= keep; s.wz *= keep;
        }
    }

    /** The slope under a ball on the ground: the plane through the tops of the nine columns round it (rise over run). */
    static void lie(World w, State s, Ball b, double[] out) {
        int bx = (int) Math.floor(s.x), bz = (int) Math.floor(s.z);
        double foot = s.y - b.radius;
        double h0 = w.top(bx, bz, foot);
        if (Double.isNaN(h0)) return;
        double gx = 0, gz = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                double h = w.top(bx + dx, bz + dz, foot);
                if (Double.isNaN(h) || Math.abs(h - h0) > 1.01) h = h0;   // a wall or a drop: not the lie of the land
                gx += dx * (h - h0);
                gz += dz * (h - h0);
            }
        }
        out[0] = gx / 6.0;
        out[1] = gz / 6.0;
    }

    /** Every box touched: pushed out, bounced, gripped, rolled; a slab's step climbed. */
    static void touch(State s, Ball b, Shapes sh, double dt, Events ev, boolean rolling) {
        double r = b.radius;
        for (int pass = 0; pass < 2; pass++) {
            boolean any = false;
            for (int i = 0; i < sh.boxes; i++) {
                int k = i * 7;
                double x0 = sh.box[k], y0 = sh.box[k + 1], z0 = sh.box[k + 2], x1 = sh.box[k + 3], y1 = sh.box[k + 4], z1 = sh.box[k + 5];
                double cx = clamp(s.x, x0, x1), cy = clamp(s.y, y0, y1), cz = clamp(s.z, z0, z1);
                double dx = s.x - cx, dy = s.y - cy, dz = s.z - cz;
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 >= r * r) continue;
                double nx, ny, nz, pen;
                if (d2 < 1.0E-12) {
                    // The centre inside the box: out by the shortest way.
                    double[] o = { s.x - x0, x1 - s.x, s.y - y0, y1 - s.y, s.z - z0, z1 - s.z };
                    int best = 0;
                    for (int j = 1; j < 6; j++) if (o[j] < o[best]) best = j;
                    nx = best == 0 ? -1 : best == 1 ? 1 : 0;
                    ny = best == 2 ? -1 : best == 3 ? 1 : 0;
                    nz = best == 4 ? -1 : best == 5 ? 1 : 0;
                    pen = o[best] + r;
                } else {
                    // An edge or a corner shared with a box beside it, flush (the seam between two blocks of a floor or a
                    // wall): not an edge at all. The box the ball is over takes the touch, square.
                    if (internal(sh, i, s, cx, cy, cz)) continue;
                    double d = Math.sqrt(d2);
                    nx = dx / d; ny = dy / d; nz = dz / d;
                    pen = r - d;
                }
                Surface surf = Surface.of((int) sh.box[k + 6]);
                // A low step met side on while rolling: up it, if it has the speed to climb it.
                double rise = y1 - (s.y - r);
                if (rolling && ny < 0.5 && ny > -0.2 && rise > 0.001 && rise <= STEP && s.vy < 0.05) {
                    double vh2 = s.vx * s.vx + s.vz * s.vz, into = -(s.vx * nx + s.vz * nz);
                    double need = 2.0 * G * rise / (1.0 + b.alpha);
                    if (into > 0 && vh2 > need && !blockedAbove(sh, s, r, y1)) {
                        double keep = Math.sqrt((vh2 - need) / vh2);
                        s.vx *= keep; s.vz *= keep;
                        s.y = y1 + r + 1.0E-4;
                        s.vy = 0;
                        ev.climbed = true;
                        any = true;
                        continue;
                    }
                }
                s.x += nx * pen; s.y += ny * pen; s.z += nz * pen;
                hit(s, b, nx, ny, nz, surf, dt, ev, false);
                any = true;
            }
            if (!any) break;
        }
    }

    /**
     * Is this touch on an edge of box {@code i} that another box continues flush (a seam)? True when the ball's centre lies
     * outside the box on two or three axes and, for one of the faces it is beyond, another box shares that face's plane
     * and lies under the centre's shadow on it.
     */
    static boolean internal(Shapes sh, int i, State s, double cx, double cy, double cz) {
        int k = i * 7;
        boolean ox = s.x != cx, oy = s.y != cy, oz = s.z != cz;
        if ((ox ? 1 : 0) + (oy ? 1 : 0) + (oz ? 1 : 0) < 2) return false;
        for (int j = 0; j < sh.boxes; j++) {
            if (j == i) continue;
            int q = j * 7;
            if (oy) {
                double face = s.y > cy ? sh.box[k + 4] : sh.box[k + 1];
                double other = s.y > cy ? sh.box[q + 4] : sh.box[q + 1];
                if (Math.abs(face - other) < 1.0E-6 && s.x >= sh.box[q] && s.x <= sh.box[q + 3] && s.z >= sh.box[q + 2] && s.z <= sh.box[q + 5]) return true;
            }
            if (ox) {
                double face = s.x > cx ? sh.box[k + 3] : sh.box[k];
                double other = s.x > cx ? sh.box[q + 3] : sh.box[q];
                if (Math.abs(face - other) < 1.0E-6 && s.y >= sh.box[q + 1] && s.y <= sh.box[q + 4] && s.z >= sh.box[q + 2] && s.z <= sh.box[q + 5]) return true;
            }
            if (oz) {
                double face = s.z > cz ? sh.box[k + 5] : sh.box[k + 2];
                double other = s.z > cz ? sh.box[q + 5] : sh.box[q + 2];
                if (Math.abs(face - other) < 1.0E-6 && s.x >= sh.box[q] && s.x <= sh.box[q + 3] && s.y >= sh.box[q + 1] && s.y <= sh.box[q + 4]) return true;
            }
        }
        return false;
    }

    /** Is there something solid over the top of a step (so it is a wall, not a step)? */
    private static boolean blockedAbove(Shapes sh, State s, double r, double top) {
        for (int i = 0; i < sh.boxes; i++) {
            int k = i * 7;
            if (sh.box[k + 1] >= top - 1.0E-6 && sh.box[k + 1] < top + 2 * r
                && s.x + r > sh.box[k] && s.x - r < sh.box[k + 3] && s.z + r > sh.box[k + 2] && s.z - r < sh.box[k + 5]
                && sh.box[k + 4] > top + 1.0E-6) return true;
        }
        return false;
    }

    /** The rings (a rim): a torus of the rim's own thickness. And down through one? */
    static void rings(State s, Ball b, Shapes sh, Events ev, double prevY) {
        double r = b.radius;
        for (int i = 0; i < sh.rings; i++) {
            int k = i * 6;
            double cx = sh.ring[k], cy = sh.ring[k + 1], cz = sh.ring[k + 2], R = sh.ring[k + 3], t = sh.ring[k + 4];
            double dx = s.x - cx, dz = s.z - cz;
            double rho = Math.sqrt(dx * dx + dz * dz);
            // Down through it: its centre crossing the ring's plane well inside the ring.
            if (prevY > cy && s.y <= cy && s.vy < 0 && rho < R - t * 0.5) ev.through = i;
            double qx, qz;
            if (rho < 1.0E-6) { qx = cx + R; qz = cz; } else { qx = cx + dx / rho * R; qz = cz + dz / rho * R; }
            double ex = s.x - qx, ey = s.y - cy, ez = s.z - qz;
            double d2 = ex * ex + ey * ey + ez * ez, reach = r + t;
            if (d2 >= reach * reach || d2 < 1.0E-12) continue;
            double d = Math.sqrt(d2);
            double nx = ex / d, ny = ey / d, nz = ez / d, pen = reach - d;
            s.x += nx * pen; s.y += ny * pen; s.z += nz * pen;
            double into = -(s.vx * nx + s.vy * ny + s.vz * nz);
            if (into > 0) {
                ev.rimHits++;
                ev.rimSpeed = Math.max(ev.rimSpeed, into);
            }
            hit(s, b, nx, ny, nz, Surface.of((int) sh.ring[k + 5]), 0.0, ev, true);
        }
    }

    /** A net: a soft hold that slows a ball through it and draws it to the middle (the swish). */
    static void softs(State s, Ball b, Shapes sh, double dt, Events ev) {
        for (int i = 0; i < sh.softs; i++) {
            int k = i * 5;
            double dx = s.x - sh.soft[k], dz = s.z - sh.soft[k + 2], top = sh.soft[k + 1];
            if (s.y > top || s.y < top - sh.soft[k + 4]) continue;
            double rho = Math.sqrt(dx * dx + dz * dz);
            if (rho > sh.soft[k + 3]) continue;
            ev.net = true;
            double keep = Math.pow(0.55, dt);
            s.vx *= keep; s.vz *= keep;
            if (s.vy < -0.18) s.vy = -0.18 + (s.vy + 0.18) * keep;
            if (rho > 1.0E-6) {
                s.vx -= dx / rho * 0.01 * dt;
                s.vz -= dz / rho * 0.01 * dt;
            }
        }
    }

    /**
     * One touch, the ball against a surface whose outward normal is n: the bounce (or a settle), and the friction at the
     * point of contact acting on the run and the spin together, never past the point where it stops slipping. On the
     * ground the friction's budget is the weight's for the sub-step, and the rolling resistance slows the roll.
     */
    static void hit(State s, Ball b, double nx, double ny, double nz, Surface surf, double dt, Events ev, boolean rim) {
        double r = b.radius;
        double vn = s.vx * nx + s.vy * ny + s.vz * nz;
        double jn = 0;
        if (vn < 0) {
            double speed = -vn;
            double e = speed > SETTLE ? b.bounce * surf.bounce : 0.0;
            jn = -(1.0 + e) * vn;
            s.vx += jn * nx; s.vy += jn * ny; s.vz += jn * nz;
            if (speed > ev.impact) {
                ev.impact = speed;
                ev.impactOn = surf;
                ev.ix = s.x - nx * r; ev.iy = s.y - ny * r; ev.iz = s.z - nz * r;
            }
        }
        boolean floor = ny > 0.6;
        if (floor) {
            s.ground = true;
            s.under = surf;
            s.nx = nx; s.ny = ny; s.nz = nz;
            jn = Math.max(jn, G * ny * dt);                      // resting on it: its weight presses
        }
        if (jn <= 0) return;
        // The contact point's velocity: v + ω × (−r n).
        double ux = s.vx + (s.wy * (-r * nz) - s.wz * (-r * ny));
        double uy = s.vy + (s.wz * (-r * nx) - s.wx * (-r * nz));
        double uz = s.vz + (s.wx * (-r * ny) - s.wy * (-r * nx));
        double un = ux * nx + uy * ny + uz * nz;
        double tx = ux - un * nx, ty = uy - un * ny, tz = uz - un * nz;
        double ut = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (ut > 1.0E-7) {
            tx /= ut; ty /= ut; tz /= ut;
            double stop = ut / (1.0 + 1.0 / b.alpha);
            double jt = Math.min(surf.grip * jn, stop);
            s.vx -= jt * tx; s.vy -= jt * ty; s.vz -= jt * tz;
            // Δω = jt / (α r) · (n × t̂)
            double kw = jt / (b.alpha * r);
            s.wx += kw * (ny * tz - nz * ty);
            s.wy += kw * (nz * tx - nx * tz);
            s.wz += kw * (nx * ty - ny * tx);
        }
        if (floor && !rim) {
            // Rolling resistance against the run along the ground.
            double vtx = s.vx - (s.vx * nx + s.vy * ny + s.vz * nz) * nx, vty = s.vy - (s.vx * nx + s.vy * ny + s.vz * nz) * ny,
                vtz = s.vz - (s.vx * nx + s.vy * ny + s.vz * nz) * nz;
            double vt = Math.sqrt(vtx * vtx + vty * vty + vtz * vtz);
            if (vt > 1.0E-9) {
                double slow = Math.min(vt, b.roll * surf.roll * G * dt);
                double k = (vt - slow) / vt;
                s.vx = s.vx - vtx + vtx * k; s.vy = s.vy - vty + vty * k; s.vz = s.vz - vtz + vtz * k;
                // The roll's spin slows with it (the contact keeps it true).
                s.wx *= k; s.wz *= k;
                if (ny < 0.999) s.wy *= k;
            }
        }
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    // ------------------------------------------------------------------ simple worlds (the tests, the folk's reckoning)

    /** A level floor at this height of one surface, and whatever boxes and rings are added to it. */
    public static class Flat implements World {
        public final double floorY;
        public final Surface surface;
        public final java.util.List<double[]> boxes = new java.util.ArrayList<>();
        public final java.util.List<double[]> rings = new java.util.ArrayList<>();
        public final java.util.List<double[]> softs = new java.util.ArrayList<>();
        /** The lie: rise per block along x and z (a tilted green), read as the columns' tops. */
        public double slopeX, slopeZ;
        public double windX, windZ;
        public double waterTop = Double.NEGATIVE_INFINITY;
        public double[] waterBox;

        public Flat(double floorY, Surface surface) {
            this.floorY = floorY;
            this.surface = surface;
        }

        public Flat box(double x0, double y0, double z0, double x1, double y1, double z1, Surface s) {
            boxes.add(new double[]{ x0, y0, z0, x1, y1, z1, s.ordinal() });
            return this;
        }

        public Flat ring(double x, double y, double z, double radius, double tube, Surface s) {
            rings.add(new double[]{ x, y, z, radius, tube, s.ordinal() });
            return this;
        }

        public Flat soft(double x, double top, double z, double radius, double depth) {
            softs.add(new double[]{ x, top, z, radius, depth });
            return this;
        }

        /** The floor's surface at this point (a bunker, a green). */
        public Surface surfaceAt(double x, double z) { return surface; }

        @Override
        public void shapes(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Shapes out) {
            if (minY <= floorY + 0.01) {
                // The floor as blocks, so a surface can change from block to block.
                for (int x = (int) Math.floor(minX); x <= (int) Math.floor(maxX); x++) {
                    for (int z = (int) Math.floor(minZ); z <= (int) Math.floor(maxZ); z++) {
                        out.box(x, floorY - 1.0, z, x + 1, floorY, z + 1, surfaceAt(x + 0.5, z + 0.5));
                    }
                }
            }
            for (double[] b : boxes) {
                if (b[3] < minX || b[0] > maxX || b[4] < minY || b[1] > maxY || b[5] < minZ || b[2] > maxZ) continue;
                out.box(b[0], b[1], b[2], b[3], b[4], b[5], Surface.of((int) b[6]));
            }
            for (double[] g : rings) {
                if (g[0] + g[3] + g[4] < minX || g[0] - g[3] - g[4] > maxX || g[2] + g[3] + g[4] < minZ || g[2] - g[3] - g[4] > maxZ) continue;
                if (g[1] + g[4] < minY || g[1] - g[4] > maxY) continue;
                out.ring(g[0], g[1], g[2], g[3], g[4], Surface.of((int) g[5]));
            }
            for (double[] f : softs) out.soft(f[0], f[1], f[2], f[3], f[4]);
        }

        @Override
        public double top(int bx, int bz, double nearY) {
            return floorY + slopeX * (bx + 0.5) + slopeZ * (bz + 0.5);
        }

        @Override
        public boolean water(double x, double y, double z) {
            if (waterBox == null) return y < waterTop;
            return x >= waterBox[0] && x <= waterBox[3] && y >= waterBox[1] && y <= waterBox[4] && z >= waterBox[2] && z <= waterBox[5];
        }

        @Override
        public void wind(double x, double y, double z, double[] out) {
            out[0] = windX; out[1] = 0; out[2] = windZ;
        }
    }

    /** A ball set down on a level floor of this height, centred on (x, z), still. */
    public static State onFloor(Ball b, double x, double floorY, double z) {
        State s = new State().set(x, floorY + b.radius, z);
        s.ground = true;
        return s;
    }

    /** Ticks a ball until it lies still (or so many ticks pass); how many ticks it took. */
    public static int settle(State s, Ball b, World w, int most) {
        Shapes sh = new Shapes();
        Events ev = new Events();
        for (int t = 0; t < most; t++) {
            step(s, b, w, sh, ev);
            if (s.still) return t + 1;
        }
        return most;
    }
}
