package com.jrpetty.mcassistant.village;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * How much ground a founding levels, and how the levelled ground meets the land round it.
 *
 * <p>Only arithmetic, like TownPlan and VillageMath: no Minecraft in it, so the screen that
 * asks how many folk to start with can read the same numbers the server works to, and so the
 * shape of the ground can be checked on an ordinary machine. The world is read and written
 * in entity/Terraform; everything that decides WHAT the ground should be is here.
 *
 * <p>The ground is levelled in a square with rounded corners (|x|⁴ + |z|⁴ = R⁴) round the
 * heart, because the town is laid out square (TownPlan) and a round levelling would leave
 * its corner lots on the slope. How big a square is worked out from the town the founders
 * will build: the homes a village of that many wants, and how far out the plan has to run
 * to hold them.
 *
 * <p>Outside it the levelled ground meets the land as it was. Nothing is cut or filled more
 * than the slope allows: a block of height for every block out at first, rounding off from
 * the flat over the first six, and a block and a half for every block once the edge is
 * twenty-four out, so a hill a few blocks high is met over eight or ten blocks, a knoll of
 * fifteen over twenty, and a mountain cut through stands back from the town on a long steep
 * face rather than a cliff (up to fifty-nine blocks of it, forty-eight out). Where the land
 * is already within the slope it is left exactly as it was. A little noise moves the edge
 * in and out so it does not run like a drawn line. Worked through on made-up ground, no
 * step anywhere on the edge is more than two blocks unless the land itself had one.
 */
public final class FoundingPlan {

    private FoundingPlan() {}

    /** The fewest and the most folk a village can be founded with. */
    public static final int MIN_FOLK = 2, MAX_FOLK = 500;

    /** The town's reach with no homes yet: the square, the ring street and the lots facing it. */
    public static final int BARE = TownPlan.RING + TownPlan.STREET + TownPlan.LOT;

    /** The furthest the edge runs past the levelled ground. */
    public static final int BAND_MAX = 48;

    /** Where the slope rounds off from the flat, where it starts to steepen, and where it is steepest. */
    static final double FILLET = 6.0, STEADY = 16.0, STEEP = 24.0;
    /** The steepest the edge is ever cut or built: a block and a half up for every block across. */
    static final double STEEPEST = 1.5;
    /** Over how many blocks the flat gives way to the land, however gentle the land is. */
    static final double BLEND = 8.0;
    /** How far the noise moves the edge in or out, and how wide its swells are. */
    static final double WOBBLE = 2.0, SWELL = 20.0;

    // ------------------------------------------------------------------ how big

    /** Where each ring of blocks of the plan ends (as Villages.townReach counts it), and its homes. */
    private static int[] ringReach, ringHomes;

    private static synchronized void rings() {
        if (ringReach != null) return;
        int[] reach = new int[TownPlan.RINGS + 1];
        int[] homes = new int[TownPlan.RINGS + 1];
        reach[0] = BARE;
        for (int k = 1; k <= TownPlan.RINGS; k++) {
            reach[k] = TownPlan.RING + k * TownPlan.PERIOD + 2;
            int n = 0;
            for (TownPlan.Lot l : TownPlan.lots()) {
                if (l.use().equals("home") && l.distance() + l.halfAcross() <= reach[k]) n++;
            }
            homes[k] = Math.max(homes[k - 1] + 1, n);
        }
        ringHomes = homes;
        ringReach = reach;
    }

    /**
     * Half the width of the ground levelled for a village of this many: the square and the lots
     * facing it for a handful, and out as far as the plan has to run to hold the homes that many
     * want (VillageMath.housesWanted, crowded) for more. A village of two to eight levels about
     * thirty blocks round its heart; twenty-five, thirty-five; a hundred, forty-nine; two hundred
     * and fifty, sixty-seven; five hundred, eighty-nine, the whole of the plan's three rings. The
     * area, not the width, goes up with the homes, so it grows as the square root of the folk.
     */
    /**
     * The levelled square's radius for so many founders: the town plan's rings it needs for their
     * homes ({@link #planRadius}), forty percent wider, so a founding has room round its first rings
     * to grow on level ground (a party of forty levels a hundred and eleven blocks across, not
     * seventy-nine).
     */
    public static int coreRadius(int folk) {
        return (int) Math.round(planRadius(folk) * WIDER);
    }

    /** How much wider the levelled ground is than the plan's rings strictly need. */
    public static final double WIDER = 1.4;

    /** The rings of the town plan a party this size needs for its homes. */
    private static int planRadius(int folk) {
        rings();
        int homes = VillageMath.housesWanted(Math.max(MIN_FOLK, folk), true);
        for (int k = 1; k < ringReach.length; k++) {
            if (homes <= ringHomes[k] || k == ringReach.length - 1) {
                double a = ringReach[k - 1] * (double) ringReach[k - 1];
                double b = ringReach[k] * (double) ringReach[k];
                double t = Math.min(1.0, (homes - ringHomes[k - 1]) / (double) (ringHomes[k] - ringHomes[k - 1]));
                return (int) Math.round(Math.sqrt(a + (b - a) * Math.max(0.0, t)));
            }
        }
        return ringReach[ringReach.length - 1];
    }

    /**
     * How far round the heart has to be level before anybody stands up: the camp, and the ground
     * the founding party is set down on (the same sunflower spiral VillageFolkSpawnerBlock uses,
     * a block and a half apart). Sixteen for anything up to about eighty; thirty-one for five hundred.
     */
    public static int campRadius(int folk) {
        return Math.max(16, (int) Math.ceil(1.5 + 1.1 * Math.sqrt(Math.max(1, folk))) + 4);
    }

    /** Where the {@code i}th of a party stands, from the heart: {dx, dz}. The first at the heart itself. */
    public static int[] partySpot(int i) {
        if (i <= 0) return new int[]{ 0, 0 };
        double angle = i * 2.399963229728653;
        double reach = 1.5 + 1.1 * Math.sqrt(i);
        return new int[]{ (int) Math.round(Math.cos(angle) * reach), (int) Math.round(Math.sin(angle) * reach) };
    }

    /** The distance that makes the levelled square round at the corners. */
    public static double reach(int dx, int dz) {
        double x = dx * (double) dx, z = dz * (double) dz;
        return Math.sqrt(Math.sqrt(x * x + z * z));
    }

    // ------------------------------------------------------------------ the shape of the edge

    /** How far from level the ground may stand this far out past the levelled ground. */
    public static double allowance(double u) {
        if (u <= 0) return 0;
        if (u <= FILLET) return u * u / (2 * FILLET);
        double atFillet = FILLET / 2;
        if (u <= STEADY) return atFillet + (u - FILLET);
        double atSteady = atFillet + (STEADY - FILLET);
        double span = STEEP - STEADY, rise = STEEPEST - 1.0;
        if (u <= STEEP) return atSteady + (u - STEADY) + rise * (u - STEADY) * (u - STEADY) / (2 * span);
        return atSteady + span * (1.0 + rise / 2) + STEEPEST * (u - STEEP);
    }

    /** How much of the land as it was shows this far out: none at the levelled edge, all of it eight out. */
    static double blend(double u) {
        if (u <= 0) return 0;
        double t = Math.min(1.0, u / BLEND);
        return t * t * (3 - 2 * t);
    }

    /**
     * [terra10] How far from level the ground may stand this far out, as a walkable bank: a block up for a block
     * across after the first rounding (a step of two is a wall nobody climbs, folk or player). Only land standing
     * further off the level than such a bank reaches across the whole band (forty-five blocks) is met steeper,
     * blending to {@link #allowance} (a block and a half a block) as the height to be met grows to what that reaches,
     * so a mountain still stands back on a slope rather than a cliff at the band's end. How steep is reckoned for the
     * way out from the heart ({@link #steepness}), the same for neighbouring columns, or the bank stepped where one
     * column was met steeper than the next.
     */
    public static double walkable(double u, double steep) {
        if (u <= 0) return 0;
        double gentle = u <= FILLET ? u * u / (2 * FILLET) : FILLET / 2 + (u - FILLET);
        return gentle + Math.max(0.0, Math.min(1.0, steep)) * (allowance(u) - gentle);
    }

    /** [terra10] How steep a bank must be (0 walkable, 1 a block and a half a block) to meet ground {@code need} off the level at the band's end. */
    public static double steepFor(double need) {
        double reach = FILLET / 2 + (BAND_MAX - FILLET), most = allowance(BAND_MAX);
        return Math.max(0.0, Math.min(1.0, (need - reach) / (most - reach)));
    }

    /** [terra10] The steepness the band is met with, by the way out from the heart (degrees, a bin each), smoothed round. */
    static final int BINS = 360, SPREAD = 15;

    /**
     * [terra10] For each way out from the heart, the most the land in the band that way stands off the level, the
     * greatest within fifteen degrees, averaged over fifteen degrees more: so it changes smoothly from one way to
     * the next. As the steepness ({@link #steepFor}) of each way.
     */
    static double[] steepness(Ground g, int radius, int level, long seed) {
        return steepness(g, radius, level, seed, null);
    }

    /** [city26] The same, each column's height to be met reckoned from {@code base} (a terraced town's edge) where given. */
    static double[] steepness(Ground g, int radius, int level, long seed, double[] base) {
        double[] raw = new double[BINS];
        for (int i = 0; i < g.side * g.side; i++) {
            byte k = g.kind[i];
            if (k != LAND && k != FILL) continue;
            int dx = g.dx(i), dz = g.dz(i);
            double u = reach(dx, dz) - radius + WOBBLE * noise(seed, dx, dz);
            if (u <= 0 || u >= BAND_MAX || reach(dx, dz) > g.outer) continue;
            double was = k == FILL ? g.fluid[i] : g.ground[i];
            int b = bin(dx, dz);
            raw[b] = Math.max(raw[b], Math.abs(was - (base != null ? base[i] : level)));
        }
        double[] env = new double[BINS], out = new double[BINS];
        for (int b = 0; b < BINS; b++) {
            double m = 0;
            for (int d = -SPREAD; d <= SPREAD; d++) m = Math.max(m, raw[Math.floorMod(b + d, BINS)]);
            env[b] = m;
        }
        for (int b = 0; b < BINS; b++) {
            double sum = 0;
            for (int d = -SPREAD; d <= SPREAD; d++) sum += env[Math.floorMod(b + d, BINS)];
            out[b] = steepFor(sum / (2 * SPREAD + 1));
        }
        return out;
    }

    static int bin(int dx, int dz) {
        return Math.floorMod((int) Math.floor(Math.toDegrees(Math.atan2(dz, dx))), BINS);
    }

    /** [terra10] The steepness at this column, between the bins either side of its way out. */
    static double steepAt(double[] steep, int dx, int dz) {
        if (steep == null) return 0;
        double deg = Math.toDegrees(Math.atan2(dz, dx));
        int b0 = (int) Math.floor(deg);
        double t = deg - b0;
        return steep[Math.floorMod(b0, BINS)] * (1 - t) + steep[Math.floorMod(b0 + 1, BINS)] * t;
    }

    /** The height wanted for ground {@code was} high, {@code u} blocks past the levelled ground, as steep as the land there wants. */
    public static double target(double was, int level, double u) {
        return target(was, level, u, steepFor(Math.abs(was - level)));
    }

    /** [terra10] The same, met with the bank's steepness given. */
    public static double target(double was, double level, double u, double steep) {
        if (u <= 0) return level;
        if (u >= BAND_MAX) return was;
        double a = walkable(u, steep);                                      // [terra10] a walkable bank
        double kept = Math.max(level - a, Math.min(level + a, was));
        return level + (kept - level) * blend(u);
    }

    /** [ground3] The run of a plain's edge for every block it rises or falls: two and a half (a slope anybody walks, mows
     *  and builds a path down, never a bank of bare earth). */
    public static final double RUN = 2.5;

    /** [ground3] The height wanted for ground {@code was} high, {@code u} out past a plain at {@code level}: the land as it
     *  is wherever it stands within a block in RUN of the plain, else graded to that. */
    public static double gentle(double was, double level, double u) {
        if (u <= 0) return level;
        if (u >= BAND_MAX) return was;
        double a = u / RUN;
        return Math.max(level - a, Math.min(level + a, was));
    }

    /**
     * [ground3] The widest plain, from {@code radius} down to {@code least}, whose gentle edge meets the land before the
     * ground read runs out: on a hillside the plain is made smaller (it grows with the town, lot by lot, later) rather
     * than left standing in a pit under a cliff at its edge. Each width is met at its own level ({@link #level}).
     */
    public static int plainRadius(Ground g, int radius, int least, int seaLevel) {
        g.plain = true;
        g.hill = Boolean.FALSE;
        for (int r = radius; r > least; r -= 3) {
            if (meets(g, r, level(g, r, seaLevel))) return r;
        }
        return least;
    }

    /** [ground3] Does a plain this wide at this level meet the land within its edge (all but a few columns of it)? */
    static boolean meets(Ground g, int r, int lv) {
        int end = Math.min(r + (int) BAND_MAX, g.outer) - 1, n = 0, off = 0;
        for (int i = 0; i < g.side * g.side; i++) {
            if (g.kind[i] != LAND) continue;
            double d = reach(g.dx(i), g.dz(i));
            if (d < end - 3 || d > end) continue;
            n++;
            if (Math.abs(g.ground[i] - lv) > (d - r - WOBBLE) / RUN) off++;
        }
        return off * 50 <= n;
    }

    /**
     * [ground3] The plain's edge merged with the land, every column of it a block at most off each of its neighbours: where
     * the land beyond rises (or falls) faster than the gentle grade reaches, the grade is let steepen, a block a block at
     * the most, to meet the land rather than leave a cut face or a bank (a mountain is ramped into as far as the edge runs
     * and then followed as it lies). Worked from the land inward: a cut column is cut no lower than a block under its
     * highest neighbour, a built-up one built no higher than a block over its lowest, and never past the land as it was
     * (a cut never turns to a fill). The plain itself is left level.
     */
    static void mergeEdge(Ground g, int radius, long seed, boolean[] let) {
        int side = g.side, n = side * side;
        boolean[] edge = new boolean[n];
        int[] was = new int[n];
        for (int i = 0; i < n; i++) {
            byte k = g.kind[i];
            if (k != LAND && k != FILL && k != BOARD) continue;
            int dx = g.dx(i), dz = g.dz(i);
            double r = reach(dx, dz);
            if (r > g.outer || r - radius + WOBBLE * noise(seed, dx, dz) <= 0) continue;
            edge[i] = true;
            was[i] = k == FILL || let[i] ? g.fluid[i] : g.ground[i];
        }
        int[] nb = new int[4];
        for (int pass = 0; pass < 4 * BAND_MAX; pass++) {
            boolean moved = false;
            for (int i = 0; i < n; i++) {
                if (!edge[i]) continue;
                int t = g.target[i], hi = Integer.MIN_VALUE, lo = Integer.MAX_VALUE;
                int c = Terraces.neighbours(i, side, nb);
                for (int q = 0; q < c; q++) {
                    int j = nb[q], h = (g.kind[j] == KEEP || g.kind[j] == WATER) && g.fluid[j] != Integer.MIN_VALUE ? g.fluid[j] : g.target[j];   // water: its top
                    hi = Math.max(hi, h);
                    lo = Math.min(lo, h);
                }
                if (t < was[i] && hi - t > 1) t = Math.min(was[i], hi - 1);
                else if (t > was[i] && t - lo > 1) t = Math.max(was[i], lo + 1);
                if (t != g.target[i]) { g.target[i] = t; moved = true; }
            }
            if (!moved) break;
        }
        // A column of the edge that still stands more than a block off a neighbour (a slot too narrow to grade: a ravine's
        // floor beside its wall) is left as the land had it: the face is the land's own, never one the work made.
        for (int pass = 0; pass < BAND_MAX; pass++) {
            boolean moved = false;
            for (int i = 0; i < n; i++) {
                if (!edge[i] || g.target[i] == was[i]) continue;
                int c = Terraces.neighbours(i, side, nb);
                for (int q = 0; q < c; q++) {
                    int j = nb[q], h = (g.kind[j] == KEEP || g.kind[j] == WATER) && g.fluid[j] != Integer.MIN_VALUE ? g.fluid[j] : g.target[j];
                    if (g.kind[j] == KEEP || g.kind[j] == WATER) continue;
                    if (Math.abs(h - g.target[i]) > 1) { g.target[i] = was[i]; moved = true; break; }
                }
            }
            if (!moved) break;
        }
    }

    /** Smooth noise in -1..1, the same for the same seed and place. */
    public static double noise(long seed, int x, int z) {
        double fx = x / SWELL, fz = z / SWELL;
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        double tx = smooth(fx - ix), tz = smooth(fz - iz);
        double a = lattice(seed, ix, iz), b = lattice(seed, ix + 1, iz);
        double c = lattice(seed, ix, iz + 1), d = lattice(seed, ix + 1, iz + 1);
        double top = a + (b - a) * tx, bottom = c + (d - c) * tx;
        return top + (bottom - top) * tz;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lattice(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return ((h >>> 11) * 0x1.0p-53) * 2.0 - 1.0;
    }

    // ------------------------------------------------------------------ the whole plan

    /** What a column is, as read from the world. */
    public static final byte OUTSIDE = 0, LAND = 1, BUILT = 2, WATER = 3, LAVA = 4, BOARD = 5;
    /** And what it becomes in the plan: a pond to fill, water to leave be, ground round a building to leave be. */
    public static final byte FILL = 6, KEEP = 7, PROTECT = 8;
    /** [terra10] A hole with something in it anybody could have made: left exactly as it is, and nothing held to it. */
    public static final byte HOLE = 9;
    /** [terra10] Who could have made what is built in a column (bits of {@link Ground#made}): the world, an old mine's
     *  rails and webs, the boards and lights a mine has (only with its rails or webs), anybody. */
    public static final byte MADE_WORLD = 1, MADE_MINE = 2, MADE_TIMBER = 4, MADE_ANYBODY = 8;

    /** Nothing to hold to (the spreads below start from here). */
    private static final int NONE_LOW = Integer.MIN_VALUE / 4, NONE_HIGH = Integer.MAX_VALUE / 4;

    /** A pond this small, this shallow, and wholly inside the ground being levelled, is filled in. */
    public static final int POND_COLUMNS = 96, POND_DEPTH = 5;

    /** How many columns round anything built are left exactly as they are. */
    public static final int MARGIN = 2;

    /**
     * The ground, read from the world, and what is to be made of it. A square grid of
     * {@code side} by {@code side} columns centred on the heart; {@code ground} is the top of
     * the earth in each (the bed, under water), {@code fluid} the top of the water or lava on
     * it (or {@link Integer#MIN_VALUE}), and {@code kind} what the column is. {@link #make}
     * fills in the rest.
     */
    public static final class Ground {
        public final int outer, side;
        public final int[] ground, fluid;
        /** [terra10] The top of what is built in a column read as built (MIN_VALUE in any other). */
        public final int[] cover;
        /** [terra10] Who could have made what is built in a column, as MADE_* bits. */
        public final byte[] made;
        public final byte[] kind;
        /** The height each column is to be, once planned. */
        public int[] target;
        /** The columns in the order they are worked: the heart first, outwards. */
        public int[] order;
        /** How many of {@link #order} lie within the camp: they are done before anybody stands up. */
        public int campIndex;
        /** How many columns hold water left as it is, and how many ponds are filled. */
        public int keptWater, filledPonds, protectedColumns;
        /**
         * How many columns of the levelled square itself the plan holds off the level, and by what:
         * the bank right beside water left as it is (never cut below the water, or it runs into the
         * town), or something built beside it. With the first of them, for the log.
         */
        public int heldBank, heldBuilt;
        public String heldFirst = "";
        /** Columns of water standing above the level inside the square, let out so it is cut flat. */
        public int drained;
        /** [terra10] Columns built over at the foot of a hole (an old mine's boards in a ravine), filled over; columns of
         *  shallow water, and of water wholly in the square, filled; columns of lava covered. */
        public int buried, shallows, lava;
        /** [terra10] Columns of holes left as they are for something in them anybody could have made. */
        public int keptHoles;
        /** [city26] On a hillside, the terrace height of each column of the levelled square (Terraces.NONE elsewhere, and
         *  null for ground levelled to one height); and how many columns were terraced. */
        public int[] terrace;
        public int terraced;
        /** [city26] Columns of the levelled square left off the terraces to the edge (a lot's lone corner), or null. */
        public boolean[] trimmed;
        /** [city26] The terraced columns that are a street or the square's (not a lot): where its steps go. */
        public boolean[] street;
        /** [city26] Whether this ground is terraced, decided once from the land as read (Terraces.wanted). */
        public Boolean hill;

        /** [ground3] One level plain, its edge graded gently back into the land (never terraced, never walled): every
         *  founding's ground now, worked by hand (TownPlain). */
        public boolean plain;

        /** [city26] Is this ground terraced under a levelled square this wide (decided the first time it is asked)? */
        public boolean hill(int radius) {
            if (plain) return false;                                          // [ground3] a plain is never terraced
            if (hill == null) hill = Terraces.wanted(this, radius);
            return hill;
        }

        public Ground(int outer) {
            this.outer = outer;
            this.side = 2 * outer + 1;
            int n = side * side;
            this.ground = new int[n];
            this.fluid = new int[n];
            this.kind = new byte[n];
            this.cover = new int[n];
            this.made = new byte[n];
            Arrays.fill(fluid, Integer.MIN_VALUE);
            Arrays.fill(cover, Integer.MIN_VALUE);
        }

        public int index(int dx, int dz) {
            return (dz + outer) * side + (dx + outer);
        }

        public int dx(int i) {
            return i % side - outer;
        }

        public int dz(int i) {
            return i / side - outer;
        }
    }

    /** Lifted to the sea's height by no more than this: a beach town is raised out of the wet, a dry
     *  basin far under the sea's height is not built up into a mound. */
    public static final int MOST_LIFT = 8;

    /**
     * The level the ground is brought to: the middle height of the dry land inside; and beside water a
     * little under the sea's height, it is lifted to just under the top of the sea, so the town does not
     * stand in a pit behind its banks. Dry ground well under the sea's height (a deep valley, a flat
     * world whose ground is far below its sea level) stays at its own height: lifting it meant building
     * a mound a hundred blocks high.
     */
    public static int level(Ground g, int radius, int seaLevel) {
        // [city26] A hillside is terraced: its heart is brought to the middle of the land round the heart, not of the whole.
        if (g.hill(radius)) {
            int heart = Terraces.heartLevel(g);
            if (heart != Terraces.NONE) return heart;
        }
        int[] heights = new int[g.side * g.side];
        int[] tops = new int[g.side * g.side];
        int n = 0, wetIn = 0;
        boolean water = false;
        for (int i = 0; i < heights.length; i++) {
            if (g.kind[i] == WATER) {
                water = true;
                if (reach(g.dx(i), g.dz(i)) <= radius) tops[wetIn++] = g.fluid[i];
            }
            if (g.kind[i] != LAND || reach(g.dx(i), g.dz(i)) > radius) continue;
            heights[n++] = g.ground[i];
        }
        if (n == 0) return seaLevel;
        Arrays.sort(heights, 0, n);
        int middle = heights[n / 2];
        if (water && middle < seaLevel - 1 && seaLevel - 1 - middle <= MOST_LIFT) return seaLevel - 1;
        // An island, or a shore with a lake or the sea over much of the square: the town sits a block over the
        // water, its edge a step down to it, not a quay as high as the hill was. A jungle island's town was
        // levelled to its hilltop, nine over the sea, and stood on a cliff all round.
        if (wetIn > 0 && n * 5 < (n + wetIn) * 3) {
            Arrays.sort(tops, 0, wetIn);
            int low = tops[wetIn / 2] + 1;
            if (middle > low && middle - low <= MOST_ISLAND_CUT) return low;
        }
        return middle;
    }

    /** The most a town by the water is cut down to sit a block over it: a high island keeps its height. */
    public static final int MOST_ISLAND_CUT = 16;

    /**
     * Plan the ground: which ponds are filled and which water is left, what is left alone round
     * anything built, and the height every other column is to be. {@code radius} is the levelled
     * square's, {@code level} the height it is brought to, {@code camp} the camp's radius.
     */
    public static void make(Ground g, int radius, int level, int camp, long seed) {
        int side = g.side, n = side * side;
        g.hill(radius);                                                       // [city26] decided on the land as read
        buriedInHoles(g);                                                     // [terra10]
        // ---- the water: a pond inside is filled, anything bigger, deeper or running out of
        // the ground being levelled (a river, a lake, the sea) is left exactly as it is.
        int[] comp = new int[n];
        Arrays.fill(comp, -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        int next = 0;
        for (int start = 0; start < n; start++) {
            byte k = g.kind[start];
            if ((k != WATER && k != LAVA) || comp[start] >= 0) continue;
            int id = next++;
            comp[start] = id;
            queue.add(start);
            int size = 0, deepest = 0, surface = Integer.MIN_VALUE;
            boolean edge = false, inside = false;
            java.util.List<Integer> cells = new java.util.ArrayList<>();
            while (!queue.isEmpty()) {
                int i = queue.poll();
                cells.add(i);
                size++;
                deepest = Math.max(deepest, g.fluid[i] - g.ground[i]);
                surface = Math.max(surface, g.fluid[i]);
                int x = i % side, z = i / side;
                double r = reach(x - g.outer, z - g.outer);
                if (r > g.outer - 2) edge = true;
                if (r <= radius + 2) inside = true;
                int[] nb = { x > 0 ? i - 1 : -1, x < side - 1 ? i + 1 : -1, z > 0 ? i - side : -1, z < side - 1 ? i + side : -1 };
                for (int j : nb) {
                    if (j < 0 || comp[j] >= 0 || g.kind[j] != k) continue;
                    comp[j] = id;
                    queue.add(j);
                }
            }
            boolean pond = inside && !edge && size <= POND_COLUMNS && deepest <= POND_DEPTH;
            if (g.plain && k == WATER && surface > level) pond = false;      // [ground3] over the plain's level: kept, never drained by hand
            if (k == LAVA) pond = true;                                       // [terra10] lava is never left in a town's ground
            if (k == LAVA) g.lava += size;
            for (int i : cells) g.kind[i] = pond ? FILL : KEEP;
            if (pond) g.filledPonds++;
            else g.keptWater += size;
        }
        wetSquare(g, radius, level, seed);                                    // [terra10]
        // ---- anything built, and the ground round it, is left as it is.
        boolean[] built = new boolean[n];
        for (int i = 0; i < n; i++) built[i] = g.kind[i] == BUILT;
        for (int i = 0; i < n; i++) {
            if (!built[i]) continue;
            int x = i % side, z = i / side;
            for (int ddz = -MARGIN; ddz <= MARGIN; ddz++) {
                for (int ddx = -MARGIN; ddx <= MARGIN; ddx++) {
                    int xx = x + ddx, zz = z + ddz;
                    if (xx < 0 || zz < 0 || xx >= side || zz >= side) continue;
                    int j = zz * side + xx;
                    byte k = g.kind[j];
                    if (k == LAND || k == BUILT || k == FILL) {
                        g.kind[j] = PROTECT;
                        g.protectedColumns++;
                    }
                }
            }
        }
        // ---- the square itself is flat, whatever water stands about it. Water above the level
        // inside the square (a stream down the hillside the town is cut into, a tarn on it) is let
        // out there, the square cut flat through it; what is left of it outside is held back by its
        // bank (below). Water at or under the level is left as it is, the square ending in a quay
        // at its edge.
        // [terra10] And out past the square too, as far as its bank could not stand within a walkable slope of the
        // square (a stream on the hillside just past the edge was dammed by a bank four high over the square's edge):
        // let out there, the ground cut or built to the slope through it, and walled where it is kept.
        boolean[] let = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (g.kind[i] != KEEP || g.fluid[i] <= level) continue;
            if (g.plain) continue;                                            // [ground3] water is never let out over the plain: its bank kept
            int dx = g.dx(i), dz = g.dz(i);
            double u = reach(dx, dz) - radius + WOBBLE * noise(seed, dx, dz);
            int need = g.fluid[i] - level;
            if (u > 0 && need <= walkable(u, steepFor(need)) - 1) continue;
            g.kind[i] = LAND;
            let[i] = true;
            g.drained++;
        }
        // ---- what holds the rest: never more than a block a block from what is left alone, and
        // the banks of water that is kept never lower than the water (it would run into the town).
        // Out past the square the hold is spread, a slope; in the square only the bank itself
        // holds, the block beside the water, so it is flat to a wall there and not terraced up to it.
        int[] low = new int[n], wet = new int[n], high = new int[n], shore = new int[n];
        Arrays.fill(low, NONE_LOW);
        Arrays.fill(wet, NONE_LOW);
        Arrays.fill(high, NONE_HIGH);
        Arrays.fill(shore, NONE_HIGH);
        for (int i = 0; i < n; i++) {
            byte k = g.kind[i];
            if (k == PROTECT) {
                low[i] = Math.max(low[i], g.ground[i] * 10);
                high[i] = Math.min(high[i], g.ground[i] * 10);
            } else if (k == KEEP) {
                // The fill beside water slopes down to it, a beach rather than a wall (out past the square).
                shore[i] = (g.fluid[i] - 1) * 10;
                int x = i % side, z = i / side;
                int[] nb = { x > 0 ? i - 1 : -1, x < side - 1 ? i + 1 : -1, z > 0 ? i - side : -1, z < side - 1 ? i + side : -1 };
                for (int j : nb) {
                    if (j < 0) continue;
                    byte kj = g.kind[j];
                    if (kj == LAND || kj == FILL || kj == BOARD) wet[j] = Math.max(wet[j], g.fluid[i] * 10);
                }
            }
        }
        int[] bank = wet.clone();
        // [terra10] The square itself holds the edge up too, a block a block from it: the beach down to kept water
        // starts from the square's own height and not from the water's, or the quay stood three high over it.
        // ---- [city26] on a hillside, the terraces: each column of the square its own terrace's height, the edge met from it.
        double[] surf = null;
        if (g.hill(radius)) {
            surf = new double[n];
            g.terrace = Terraces.plan(g, radius, level, seed, surf);
            for (int i = 0; i < n; i++) if (g.terrace[i] != Terraces.NONE) g.terraced++;
        }
        int[] sqLow = new int[n];
        Arrays.fill(sqLow, NONE_LOW);
        for (int i = 0; i < n; i++) {
            byte k = g.kind[i];
            if ((k == LAND || k == FILL) && reach(g.dx(i), g.dz(i)) - radius + WOBBLE * noise(seed, g.dx(i), g.dz(i)) <= 0 && (g.trimmed == null || !g.trimmed[i])) sqLow[i] = (g.terrace != null && g.terrace[i] != Terraces.NONE ? g.terrace[i] : level) * 10;   // [city26] its terrace
        }
        spreadLow(sqLow, side);
        spreadLow(low, side);
        spreadLow(wet, side);
        spreadHigh(high, side);
        spreadHigh(shore, side);
        // ---- and the height of every column to be worked.
        double[] base = null;                                             // [city26] a terraced town's edge, met from its terraces
        if (g.terrace != null) {
            base = new double[n];
            for (int i = 0; i < n; i++) base[i] = reach(g.dx(i), g.dz(i)) > g.outer ? level : edgeBase(g, surf, g.dx(i), g.dz(i), radius, level);
        }
        double[] steep = steepness(g, radius, level, seed, base);         // [terra10]
        g.target = new int[n];
        for (int i = 0; i < n; i++) {
            byte k = g.kind[i];
            int dx = g.dx(i), dz = g.dz(i);
            double r = reach(dx, dz);
            if (k == OUTSIDE || k == KEEP || k == PROTECT || k == HOLE || r > g.outer) {
                g.target[i] = g.ground[i];
                continue;
            }
            // A pond is reckoned as land at the top of its water, so where the land round it is
            // left as it is, the pond is filled to the brim and no lower.
            double was = k == FILL || let[i] ? g.fluid[i] : g.ground[i];      // [terra10] water let out: as land at its top
            double u = r - radius + WOBBLE * noise(seed, dx, dz);
            boolean square = u <= 0;
            double want = g.plain ? gentle(was, level, u)                     // [ground3] a gentle grade, a block in RUN
                : target(was, level, u, steepAt(steep, dx, dz));              // [terra10] as steep as that way wants
            if (g.terrace != null) {                                          // [city26] the terrace's height; the edge met from it
                if (square && g.terrace[i] != Terraces.NONE) want = g.terrace[i];
                else if (square && g.trimmed != null && g.trimmed[i]) want = target(was, base[i], 0.5, steepAt(steep, dx, dz));
                else if (!square) want = target(was, base[i], u, steepAt(steep, dx, dz));
            }
            // What holds it only ever holds it back: a cut no deeper than it allows and a fill no
            // higher, and never a change where the plan made none. In the square, only something
            // built and the bank right beside water hold it; out past it, the slopes to them too,
            // and the beach down to water.
            int sql = Math.min(sqLow[i], high[i]);                          // [terra10] never over what holds round a building
            // [ground3] A plain is held off by water as its edge is, a block a block (a bank graded down to a pond kept, never
            // a wall of earth one block thick between the water and the cut).
            boolean held = square && !g.plain;
            int holdLow = Math.max(low[i], held ? bank[i] : Math.max(wet[i], sql));
            int holdHigh = held ? high[i] : Math.min(high[i], Math.max(shore[i], sql));
            double lower = Math.min(was, holdLow / 10.0);
            double upper = Math.max(was, holdHigh / 10.0);
            want = Math.max(lower, Math.min(upper, want));
            g.target[i] = (int) Math.round(want);
            if (square && g.target[i] != level && (g.terrace == null || g.target[i] != g.terrace[i])) {
                String why;
                if (g.target[i] > level && bank[i] > level * 10 && bank[i] >= low[i]) { g.heldBank++; why = "the bank of water"; }
                else { g.heldBuilt++; why = "something built"; }
                if (g.heldFirst.isEmpty()) g.heldFirst = why + " at " + dx + "," + dz + " (y=" + (int) Math.round(was) + " kept at " + g.target[i] + ")";
            }
        }
        if (g.plain) mergeEdge(g, radius, seed, let);                    // [ground3] no face on the edge, met with the land
        // [econ32d] ---- no terrace column left a pillar: one standing two or more over three or four of the columns beside it
        // (the next terraces, or the edge where it meets the land) comes down to the highest of them. A lot's corner or a
        // street's end at the square's edge with lower ground on three sides was left a stub a block across and three to ten
        // high: the hillside's audit found one on a street now and then, as the plan's seed fell.
        if (g.terrace != null) {
            int[] nbr = new int[4];
            for (int pass = 0; pass < 4; pass++) {
                boolean moved = false;
                for (int i = 0; i < n; i++) {
                    if (g.terrace[i] == Terraces.NONE || g.target[i] != g.terrace[i] || g.target[i] == level) continue;
                    int c = Terraces.neighbours(i, side, nbr), under = 0, top = Integer.MIN_VALUE;
                    for (int k = 0; k < c; k++) {
                        int j = nbr[k];
                        if (reach(g.dx(j), g.dz(j)) > g.outer || g.target[i] - g.target[j] < 2) continue;
                        under++;
                        top = Math.max(top, g.target[j]);
                    }
                    if (under >= 3) { g.target[i] = top; g.terrace[i] = top; moved = true; }
                }
                if (!moved) break;
            }
        }
        // ---- the order: nearest the heart first, so the camp is level first.
        long[] keys = new long[n];
        int m = 0;
        for (int i = 0; i < n; i++) {
            double r = reach(g.dx(i), g.dz(i));
            if (r > g.outer) continue;
            keys[m++] = ((long) (r * 1024.0) << 24) | i;
        }
        keys = Arrays.copyOf(keys, m);
        Arrays.sort(keys);
        g.order = new int[m];
        g.campIndex = m;
        for (int j = 0; j < m; j++) {
            g.order[j] = (int) (keys[j] & 0xFFFFFF);
            if (g.campIndex == m && (keys[j] >>> 24) / 1024.0 > camp) g.campIndex = j;
        }
    }

    /**
     * [city26] The height a terraced town's edge meets the land from: the streets' surface at the levelled square's edge
     * straight in from the column (a few blocks inside, clear of the edge's wobble).
     */
    static double edgeBase(Ground g, double[] surf, int dx, int dz, int radius, int level) {
        double r = reach(dx, dz);
        if (r <= 0 || surf == null) return level;
        for (int back = 3; back <= 9; back += 3) {
            double t = Math.max(0, radius - back) / r;
            double fx = dx * t, fz = dz * t;
            int x0 = (int) Math.floor(fx), z0 = (int) Math.floor(fz);
            if (Math.abs(x0) + 1 > g.outer || Math.abs(z0) + 1 > g.outer) continue;
            double a = surf[g.index(x0, z0)], b = surf[g.index(x0 + 1, z0)], c = surf[g.index(x0, z0 + 1)], d = surf[g.index(x0 + 1, z0 + 1)];
            if (Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(c) || Double.isNaN(d)) continue;
            double tx = fx - x0, tz = fz - z0;                            // between the four columns round it, smoothly
            return (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
        }
        return level;
    }

    /** [terra10] How far below the land round it the top of something built must stand to be down a hole, not on the land. */
    public static final int BURIED = 6;
    /** [terra10] Water no deeper than this in the square is filled: a swamp's pools, a river's or a beach's shallows. */
    public static final int SHALLOW = 2;
    /** [terra10] Water wholly inside the square is filled if no deeper than this. */
    public static final int SQUARE_POND_DEPTH = 12;
    /** [pool482] Deeper, it is built over, a roof of earth laid out from its rim, if it is no wider than this (columns). */
    public static final int SQUARE_POOL = 600;

    /**
     * [terra10] Something built standing at the foot of a hole: an old mine's boards and rails at the bottom of a
     * ravine, a ruin in a pit, cobble where lava met water in a cave mouth. It was taken for somebody's building on the
     * land, the ground round it held to its height, a block for every block out, and the founding dug the town down
     * into a funnel to it: half the square of a dark-forest town cut down eighty blocks to a few boards in a ravine.
     * Where the top of what is built stands {@link #BURIED} or more below the land round it (the middle of the land's
     * heights within five), it is down a hole, not on the land. If everything built in the hole is the world's own (raw
     * ore, the stone of lava meeting water, a cave's crystals, moss and sculk, an old mine's rails and webs and the
     * timbers with them), the hole is filled over it, the fill resting on its top. If anything in it is what anybody
     * could have made (a chest, a bed, a door, a torch, boards with no mine's rails, glass, anything a player is known
     * to have set down), the hole is left exactly as it is, its every column, and nothing is held to it: the town is
     * levelled to its rim, a walled pit, and never dug down to it.
     */
    static void buriedInHoles(Ground g) {
        int side = g.side;
        int[] near = new int[121];
        for (int i = 0; i < side * side; i++) {
            if (g.kind[i] != BUILT || g.cover[i] == Integer.MIN_VALUE) continue;
            int x = i % side, z = i / side, m = 0;
            for (int dz = -5; dz <= 5; dz++) for (int dx = -5; dx <= 5; dx++) {
                int xx = x + dx, zz = z + dz;
                if (xx < 0 || zz < 0 || xx >= side || zz >= side) continue;
                int j = zz * side + xx;
                if (g.kind[j] == LAND) near[m++] = g.ground[j];
            }
            if (m < 8) continue;
            Arrays.sort(near, 0, m);
            int floor = near[m / 2] - BURIED;
            if (g.cover[i] > floor) continue;
            // The whole hole: every column round it standing as low (what is built in it by its top, the rest by its ground).
            java.util.List<Integer> hole = new java.util.ArrayList<>();
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            ArrayDeque<Integer> q = new ArrayDeque<>();
            q.add(i);
            seen.add(i);
            byte made = 0;
            boolean tooBig = false;
            while (!q.isEmpty()) {
                int j = q.poll();
                hole.add(j);
                if (g.kind[j] == BUILT) made |= g.made[j];
                if (hole.size() > MOST_HOLE) { tooBig = true; break; }
                int xj = j % side, zj = j / side;
                int[] nb = { xj > 0 ? j - 1 : -1, xj < side - 1 ? j + 1 : -1, zj > 0 ? j - side : -1, zj < side - 1 ? j + side : -1 };
                for (int k : nb) {
                    if (k < 0 || seen.contains(k)) continue;
                    byte kk = g.kind[k];
                    int top = kk == BUILT && g.cover[k] != Integer.MIN_VALUE ? g.cover[k] : g.ground[k];
                    if ((kk != LAND && kk != BUILT) || top > floor) continue;
                    seen.add(k);
                    q.add(k);
                }
            }
            if (tooBig) continue;                                     // a valley, not a hole: what is built in it is on the land
            boolean world = (made & MADE_ANYBODY) == 0 && ((made & MADE_TIMBER) == 0 || (made & MADE_MINE) != 0);
            for (int j : hole) {
                if (world) {
                    if (g.kind[j] != BUILT) continue;
                    g.kind[j] = LAND;                                 // filled over, the fill resting on its top
                    g.ground[j] = g.cover[j];
                    g.buried++;
                } else {
                    g.kind[j] = HOLE;                                 // left as it is, walls and all; nothing held to it
                    g.keptHoles++;
                }
            }
        }
    }

    /** [terra10] The most columns a hole can be: anything wider is a valley. */
    public static final int MOST_HOLE = 4096;

    /**
     * [terra10] The water in the square that is left as a hole in the town: a swamp's pools and a river's or a beach's
     * shallows ({@link #SHALLOW} deep or less) are filled, and then any water left wholly inside the square (a pool the
     * shallows were round, a lake in the middle of the town); the deep water running out of it (a river's channel, the
     * sea) is kept, a bank on it.
     */
    static void wetSquare(Ground g, int radius, int level, long seed) {
        int side = g.side, n = side * side;
        boolean[] sq = new boolean[n];
        for (int i = 0; i < n; i++) sq[i] = reach(g.dx(i), g.dz(i)) - radius + WOBBLE * noise(seed, g.dx(i), g.dz(i)) <= 0;
        for (int i = 0; i < n; i++) {
            if (g.kind[i] != KEEP || !sq[i] || g.fluid[i] > level || g.fluid[i] - g.ground[i] > SHALLOW) continue;
            g.kind[i] = FILL;
            g.shallows++;
            g.keptWater--;
        }
        int[] comp = new int[n];
        Arrays.fill(comp, -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int start = 0; start < n; start++) {
            if (g.kind[start] != KEEP || comp[start] >= 0) continue;
            comp[start] = start;
            queue.add(start);
            java.util.List<Integer> cells = new java.util.ArrayList<>();
            boolean inside = true, well = true;                               // (well: none of it by the edge, where the ground is graded)
            int deepest = 0;
            while (!queue.isEmpty()) {
                int i = queue.poll();
                cells.add(i);
                if (reach(g.dx(i), g.dz(i)) > radius - 3) well = false;
                if (!sq[i] || g.fluid[i] > level) inside = false;
                deepest = Math.max(deepest, g.fluid[i] - g.ground[i]);
                int x = i % side, z = i / side;
                int[] nb = { x > 0 ? i - 1 : -1, x < side - 1 ? i + 1 : -1, z > 0 ? i - side : -1, z < side - 1 ? i + side : -1 };
                for (int j : nb) {
                    if (j < 0 || comp[j] >= 0 || g.kind[j] != KEEP) continue;
                    comp[j] = start;
                    queue.add(j);
                }
            }
            if (!inside || deepest > SQUARE_POND_DEPTH && (!well || cells.size() > SQUARE_POOL)) continue;
            for (int i : cells) g.kind[i] = FILL;
            g.shallows += cells.size();
            g.keptWater -= cells.size();
        }
    }

    /** Is this column inside the levelled square itself (not the edge)? With the noise, as the plan reckons it. */
    public static boolean levelled(int dx, int dz, int radius, long seed) {
        return reach(dx, dz) - radius + WOBBLE * noise(seed, dx, dz) <= 0;
    }

    /** Every cell the greatest of the seeds less a block for every block from it (in tenths, 10 across, 14 corner to corner). */
    static void spreadLow(int[] a, int side) {
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                int i = z * side + x, v = a[i];
                if (x > 0) v = Math.max(v, a[i - 1] - 10);
                if (z > 0) {
                    v = Math.max(v, a[i - side] - 10);
                    if (x > 0) v = Math.max(v, a[i - side - 1] - 14);
                    if (x < side - 1) v = Math.max(v, a[i - side + 1] - 14);
                }
                a[i] = v;
            }
        }
        for (int z = side - 1; z >= 0; z--) {
            for (int x = side - 1; x >= 0; x--) {
                int i = z * side + x, v = a[i];
                if (x < side - 1) v = Math.max(v, a[i + 1] - 10);
                if (z < side - 1) {
                    v = Math.max(v, a[i + side] - 10);
                    if (x < side - 1) v = Math.max(v, a[i + side + 1] - 14);
                    if (x > 0) v = Math.max(v, a[i + side - 1] - 14);
                }
                a[i] = v;
            }
        }
    }

    /** The same the other way up: every cell the least of the seeds plus a block for every block from it. */
    static void spreadHigh(int[] a, int side) {
        for (int i = 0; i < a.length; i++) a[i] = -a[i];
        spreadLow(a, side);
        for (int i = 0; i < a.length; i++) a[i] = -a[i];
    }

    // ------------------------------------------------------------------ for the screen

    /** The trades a village of this size settles into (VillageMath.shapeOf), in words, the biggest first. */
    public static String trades(int folk) {
        return trades(folk, Integer.MAX_VALUE);
    }

    /** The same, the first {@code shown} of them and how many kinds more. */
    public static String trades(int folk, int shown) {
        int[] shape = VillageMath.shapeOf(Math.max(1, folk));
        String[][] names = {
            { "farmer", "farmers" }, { "miner", "miners" }, { "woodcutter", "woodcutters" }, { "smelter", "smelters" },
            { "of the watch", "of the watch" }, { "carrier", "carriers" }, { "storekeeper", "storekeepers" },
            { "rancher", "ranchers" }, { "fisher", "fishers" }, { "hunter", "hunters" } };
        Integer[] idx = new Integer[shape.length];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> shape[b] != shape[a] ? Integer.compare(shape[b], shape[a]) : Integer.compare(a, b));
        StringBuilder sb = new StringBuilder();
        int said = 0, more = 0;
        for (int i : idx) {
            if (shape[i] <= 0) continue;
            if (said >= shown) { more++; continue; }
            if (sb.length() > 0) sb.append(", ");
            sb.append(shape[i]).append(' ').append(names[i][shape[i] == 1 ? 0 : 1]);
            said++;
        }
        if (more > 0) sb.append(" and ").append(more).append(more == 1 ? " more" : " more kinds");
        return sb.toString();
    }

    /** How many kinds of work a village of this size has from the start. */
    public static int tradeKinds(int folk) {
        int n = 0;
        for (int c : VillageMath.shapeOf(Math.max(1, folk))) if (c > 0) n++;
        return n;
    }

    /** About what so many folk cost a server every tick, in milliseconds (three hundred, about twenty). */
    public static double msPerTick(int folk) {
        return folk * 20.0 / 300.0;
    }
}
