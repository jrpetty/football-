package com.jrpetty.mcassistant.village;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * [layout409] How one town is laid out: its streets, its lots and its greens, as offsets from its heart.
 *
 * <p>Every town used to be the same grid (TownPlan): a street every twenty-five blocks, four lots to a block. A town that
 * people settled and built on for years doesn't look like that. So a town has a layout of its own now:
 * <ul>
 * <li><b>What is the same everywhere:</b> the square and the street round it, the four straight avenues, the great lots and
 *     the trades' lots by the square, and how far out each ring of blocks reaches (so the town wall, its gates on the avenues
 *     and a town's growth ring by ring are as they were).</li>
 * <li><b>What is its own:</b> the streets round the town turn their corners in a sweep, wide or tight, and bow in here and
 *     there; lanes wander between them at their own angles instead of crossing at every block; there is a crescent round a
 *     green, a small square where lanes meet; and the houses stand along all of that wherever they fit, square to the world
 *     as every building is, with a path from the door to the street where the street bends away.</li>
 * </ul>
 *
 * <p>It is all worked out from the town's seed, the ring it bends from and the ground as it was surveyed (a square in eight
 * of water or cliff, {@link Land}), so it is the same each time, on the server and on a player's map. The streets keep off the
 * bad ground where they can: a corner sweeps wide of a pond, a lane that would run into the river is not drawn. A town from
 * before (no note) has the old grid, and its rings laid out from now on bend. Several seeds are tried against the ground and
 * the one that suits it best kept (entity/Layouts).
 *
 * <p>Only arithmetic, like TownPlan. Asking what a spot is takes no longer than a look in a table.
 */
public final class TownLayout {

    /** What a spot is: nothing of the plan's, a street, a path from a door to its street, a green kept clear of houses. */
    public static final byte NONE = 0, STREET = 1, PATH = 2, GREEN = 3;

    private static final int SPAN = TownPlan.reach(TownPlan.MAX_RINGS) + TownPlan.STREET + 2, SIDE = 2 * SPAN + 1;
    /** The furthest a door may stand back from its street. */
    public static final int SET_BACK = 5;
    /** A lot's half width. */
    private static final int HALF = TownPlan.LOT / 2;

    public enum Way { AVENUE, ROUND, LANE, CRESCENT }

    /** One street: what sort, and the line of its middle, end to end (a street round the town comes back to its start). */
    public record Street(int id, Way way, int ring, List<int[]> line) {}

    /** A green: a crescent's half moon, a small square's middle, a corner left over; its middle, how wide it is about. */
    public record Green(int x, int z, int across, String kind, int ring) {}

    /**
     * The ground round a town as it was surveyed, in squares of eight: which of them no street or house wants to be on (open
     * water, a cliff, ground far above or below the square).
     */
    public static final class Land {
        public static final int CELL = 8, R = (TownPlan.reach(TownPlan.MAX_RINGS) + CELL) / CELL, SIDE = 2 * R + 1;
        public final java.util.BitSet bad;

        public Land(java.util.BitSet bad) { this.bad = bad; }

        /** The square this offset is in, or -1 past the survey. */
        public static int cell(int x, int z) {
            int i = Math.floorDiv(x + CELL / 2, CELL) + R, j = Math.floorDiv(z + CELL / 2, CELL) + R;
            return i < 0 || j < 0 || i >= SIDE || j >= SIDE ? -1 : j * SIDE + i;
        }

        public boolean bad(int x, int z) {
            int c = cell(x, z);
            return c >= 0 && bad.get(c);
        }

        String text() {
            return bad.isEmpty() ? "" : java.util.Base64.getEncoder().withoutPadding().encodeToString(bad.toByteArray());
        }

        static Land read(String t) {
            return new Land(t.isEmpty() ? new java.util.BitSet() : java.util.BitSet.valueOf(java.util.Base64.getDecoder().decode(t)));
        }
    }

    public final long seed;
    public final Land land;
    /** The first ring of blocks that bends (0: all of it past the street round the square); MAX_RINGS: the old grid. */
    public final int from;

    private final byte[] mask;
    private final short[] street;
    private final List<TownPlan.Lot> lots;
    private final List<Street> streets = new ArrayList<>();
    private final List<Green> greens = new ArrayList<>();

    // ------------------------------------------------------------------ having one

    private static final Map<String, TownLayout> MADE = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, TownLayout> e) { return size() > 24; }
    };

    private static TownLayout grid;

    /** The old grid, every town's before 0.409.0. */
    public static synchronized TownLayout grid() {
        if (grid == null) grid = new TownLayout();
        return grid;
    }

    public static TownLayout of(long seed, int from) {
        return of(seed, from, null);
    }

    /** The layout from this seed on this ground, bending from this ring on (kept: worked out once). */
    public static TownLayout of(long seed, int from, Land land) {
        if (from >= TownPlan.MAX_RINGS) return grid();
        String k = seed + ":" + Math.max(0, from) + ":" + (land == null ? "" : land.text());
        synchronized (TownLayout.class) {
            TownLayout had = MADE.get(k);
            if (had != null) return had;
        }
        TownLayout made = new TownLayout(seed, Math.max(0, from), land == null ? new Land(new java.util.BitSet()) : land);
        synchronized (TownLayout.class) {
            MADE.put(k, made);
        }
        return made;
    }

    /** From a town's note ("seed:from:ground"); the old grid for no note, or one that can't be read. */
    public static TownLayout read(String note) {
        if (note == null || note.isEmpty()) return grid();
        String[] n = note.split(":", 3);
        try {
            return of(Long.parseLong(n[0]), n.length < 2 ? 0 : Integer.parseInt(n[1]), n.length < 3 ? null : Land.read(n[2]));
        } catch (IllegalArgumentException e) {
            return grid();
        }
    }

    public String note() {
        return from >= TownPlan.MAX_RINGS ? "" : seed + ":" + from + ":" + land.text();
    }

    /** One from a seed on this ground that is not kept (the ones tried against the ground, off the server's own thread). */
    public static TownLayout trial(long seed, int from, Land land) {
        return new TownLayout(seed, Math.max(0, from), land == null ? new Land(new java.util.BitSet()) : land);
    }

    /**
     * How well this layout suits its ground, over the rings a town lays out first (those from {@code first} to {@code last},
     * the nearer counting more): a good home lot is worth two, a street's block in the water or up a cliff loses a fifth.
     */
    public double suits(int first, int last) {
        double sum = 0;
        for (TownPlan.Lot l : lots) {
            int k = TownPlan.ringOf(l);
            if (l.kind() != TownPlan.Kind.LOT || k < first || k > last) continue;
            boolean good = !land.bad(l.x(), l.z()) && !land.bad(l.x() - HALF, l.z() - HALF) && !land.bad(l.x() + HALF, l.z() + HALF)
                && !land.bad(l.x() - HALF, l.z() + HALF) && !land.bad(l.x() + HALF, l.z() - HALF);
            if (good) sum += 2.0 / (1 + 0.15 * k);
        }
        for (Street s : streets) {
            if (s.way() == Way.AVENUE || s.ring() < first || s.ring() > last + 1) continue;
            for (int[] c : s.line()) if (land.bad(c[0], c[1])) sum -= 0.2;
        }
        return sum;
    }

    public boolean bent() { return from < TownPlan.MAX_RINGS; }

    // ------------------------------------------------------------------ asking it

    private static int at(int x, int z) {
        return x < -SPAN || x > SPAN || z < -SPAN || z > SPAN ? -1 : (z + SPAN) * SIDE + x + SPAN;
    }

    /** Is this offset on a street, an avenue, the ring street or a door's path (not the square)? */
    public boolean isStreet(int x, int z) {
        if (mask == null) return TownPlan.isStreet(x, z);
        int i = at(x, z);
        return i < 0 ? Math.abs(x) <= TownPlan.AVENUE || Math.abs(z) <= TownPlan.AVENUE : mask[i] == STREET || mask[i] == PATH;
    }

    public boolean isSquare(int x, int z) { return TownPlan.isSquare(x, z); }

    /** Only the path from a door to its street, a block wide? */
    public boolean isPath(int x, int z) {
        int i = mask == null ? -1 : at(x, z);
        return i >= 0 && mask[i] == PATH;
    }

    /** Is this offset on ground kept green (no house goes there)? */
    public boolean isGreen(int x, int z) {
        int i = mask == null ? -1 : at(x, z);
        return i >= 0 && mask[i] == GREEN;
    }

    /** On one of the greens listed: a crescent's, a little square's, a common, a corner wide enough to be one (not every strip between two lots)? */
    public boolean isPark(int x, int z) {
        if (!isGreen(x, z)) return false;
        java.util.BitSet p = (java.util.BitSet) kept.computeIfAbsent("park", k -> {
            java.util.BitSet b = new java.util.BitSet();
            for (Green g : greens) {
                int h = g.kind().equals("crescent") ? g.across() : g.across() / 2;
                for (int dz = -h; dz <= h; dz++) for (int dx = -h; dx <= h; dx++) if (isGreen(g.x() + dx, g.z() + dz)) b.set(at(g.x() + dx, g.z() + dz));
            }
            return b;
        });
        return p.get(at(x, z));
    }

    /** Which street this offset is on (its id in {@link #streets}), 0 for none or on the old grid. */
    public int streetAt(int x, int z) {
        int i = mask == null ? -1 : at(x, z);
        return i < 0 ? 0 : street[i];
    }

    /**
     * The street's cells straight across it from this one, itself among them (offsets along {@code step}): on the old grid by
     * its lines; on a bent street, whichever way across it is the shorter. Null at a crossing or in the open (a small square).
     */
    public int[] across(int x, int z) {
        if (mask == null) {
            boolean onX = TownPlan.onLine(Math.abs(x)), onZ = TownPlan.onLine(Math.abs(z));
            return onX == onZ ? null : onX ? new int[]{ 1, 0 } : new int[]{ 0, 1 };
        }
        int wide = run(x, z, 1, 0), deep = run(x, z, 0, 1);
        if (Math.min(wide, deep) > 2 * TownPlan.AVENUE + 1 || wide == deep) return null;
        return wide < deep ? new int[]{ 1, 0 } : new int[]{ 0, 1 };
    }

    /** How many blocks of street in a row there are here along this way (counted to eight each side). */
    private int run(int x, int z, int sx, int sz) {
        int n = 1;
        for (int way = -1; way <= 1; way += 2) for (int k = 1; k <= 8 && isStreet(x + way * k * sx, z + way * k * sz); k++) n++;
        return n;
    }

    /** The lot whose middle is here, or null. */
    public TownPlan.Lot lotAt(int x, int z) {
        Map<Long, TownPlan.Lot> m = byMiddle;
        if (m == null) {
            m = new java.util.HashMap<>();
            for (TownPlan.Lot l : lots) if (l.kind() == TownPlan.Kind.LOT) m.put(TownPlan.cellKey(l.x(), l.z()), l);
            byMiddle = m;
        }
        return m.get(TownPlan.cellKey(x, z));
    }

    private volatile Map<Long, TownPlan.Lot> byMiddle;
    /** Kept with a layout by what is worked out from it (the rows for terraces: TerraceLots; the cells in paving order). */
    public final Map<String, Object> kept = new Kept();

    /**
     * [kept429] Worked out once and kept, and what is being worked out may ask for something else that is kept: the street trees ask where the
     * parks are. The game's own map doesn't allow that ("Recursive update") when the two land in the same drawer, and whether they did hung on
     * which was asked for first: a curved town came back from a restart with its small works failing twenty times a second. Two that work the
     * same thing out at once both do, and the first to finish is the one that is kept.
     */
    private static final class Kept extends java.util.concurrent.ConcurrentHashMap<String, Object> {
        private static final long serialVersionUID = 1L;

        @Override
        public Object computeIfAbsent(String key, java.util.function.Function<? super String, ? extends Object> how) {
            Object had = get(key);
            if (had != null) return had;
            Object made = how.apply(key);
            if (made == null) return null;
            Object first = putIfAbsent(key, made);
            return first == null ? made : first;
        }
    }

    public List<TownPlan.Lot> lots() { return lots; }

    public List<Street> streets() { return streets; }

    public List<Green> greens() { return greens; }

    // ------------------------------------------------------------------ its streets, one by one

    /** Is this offset on the part of the town that is still the old grid (all of it, for a town with no layout of its own)? */
    public boolean old(int x, int z) {
        return mask == null || Math.max(Math.abs(x), Math.abs(z)) <= line(from) + 1;
    }

    /** The street of this id. */
    public Street street(int id) { return streets.get(id - 1); }

    /** A stretch of street with one name: a lane or a crescent whole, a street round the town a quarter of the way at a time. 0: none. */
    public int part(int x, int z) {
        int id = streetAt(x, z);
        if (id == 0 || streets.get(id - 1).way() == Way.AVENUE) return 0;
        return id * 4 + (streets.get(id - 1).way() == Way.ROUND ? (x >= 0 ? 1 : 0) + (z >= 0 ? 2 : 0) : 0);
    }

    /** Every such stretch past the old grid, the nearest the square first: its number, and a street of it. */
    public List<Integer> parts() {
        List<Integer> out = new ArrayList<>();
        for (int k = from; k <= TownPlan.MAX_RINGS; k++) for (Street s : streets) {
            if (s.ring() != k || s.way() == Way.AVENUE || s.way() == Way.ROUND && k <= from) continue;
            if (s.way() == Way.ROUND) for (int q = 0; q < 4; q++) out.add(s.id() * 4 + q);
            else out.add(s.id() * 4);
        }
        return out;
    }

    /** A place where two streets meet: where, the two streets, and the first ground off the street beside it (for a post). */
    public record Corner(int x, int z, int one, int other, int px, int pz) {}

    /** The street corners past the old grid: where a lane or a crescent comes in, and where a street round the town crosses an avenue. */
    @SuppressWarnings("unchecked")
    public List<Corner> corners() {
        return (List<Corner>) kept.computeIfAbsent("street corners", k -> {
            List<Corner> out = new ArrayList<>();
            if (mask == null) return out;
            for (Street s : streets) {
                if (s.way() == Way.AVENUE) continue;
                if (s.way() == Way.ROUND) {
                    if (s.ring() <= from) continue;
                    int c = line(s.ring());
                    for (int q = 0; q < 4; q++) {
                        int[] at = turned(q, 0, c);
                        corner(out, at[0], at[1], street[at(at[0], at[1])], s.id());
                    }
                    continue;
                }
                for (int[] at : new int[][]{ s.line().get(0), s.line().get(s.line().size() - 1) }) {
                    int by = meets(at[0], at[1], s.id());
                    if (by > 0) corner(out, at[0], at[1], s.id(), by);
                }
            }
            out.sort(Comparator.comparingInt(c -> Math.max(Math.abs(c.x()), Math.abs(c.z()))));
            return List.copyOf(out);
        });
    }

    /** The other street a street's end comes to. */
    private int meets(int x, int z, int id) {
        for (int r = 0; r <= 3; r++) for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            int o = streetAt(x + dx, z + dz);
            if (o != 0 && o != id) return o;
        }
        return 0;
    }

    private void corner(List<Corner> out, int x, int z, int one, int other) {
        int best = Integer.MAX_VALUE, px = 0, pz = 0, d0 = Math.abs(x) + Math.abs(z);
        for (int dz = -7; dz <= 7; dz++) for (int dx = -7; dx <= 7; dx++) {
            int i = at(x + dx, z + dz);
            if (i < 0 || mask[i] == STREET || mask[i] == PATH || TownPlan.isSquare(x + dx, z + dz) || dx == 0 || dz == 0) continue;
            // Two sides of it to the street: a corner proper. Off the lots if it can be, and on the side away from the heart.
            boolean ns = isStreet(x + dx, z + dz + 1) || isStreet(x + dx, z + dz - 1), ew = isStreet(x + dx + 1, z + dz) || isStreet(x + dx - 1, z + dz);
            if (!ns && !ew) continue;
            int score = (dx * dx + dz * dz) * 2 + (ns && ew ? 0 : 20) + (mask[i] == GREEN ? 0 : 8) + (Math.abs(x + dx) + Math.abs(z + dz) > d0 ? 0 : 3);
            if (score < best) { best = score; px = x + dx; pz = z + dz; }
        }
        if (best < Integer.MAX_VALUE) out.add(new Corner(x, z, one, other, px, pz));
    }

    /**
     * A house's number on its street, by its door: they go up along the street from its end nearest the square, odd on one
     * side and even on the other. 0 if the door is not on one of this layout's own streets.
     */
    @SuppressWarnings("unchecked")
    public int number(int doorX, int doorZ) {
        int part = part(doorX, doorZ);
        if (part == 0) return 0;
        Map<Integer, List<int[]>> on = (Map<Integer, List<int[]>>) kept.get("numbers");
        if (on == null) {
            on = new java.util.HashMap<>();
            for (TownPlan.Lot l : lots) {
                if (l.kind() != TownPlan.Kind.LOT) continue;
                int[] f = TownPlan.front(l);
                int p = part(f[0], f[1]);
                if (p > 0) on.computeIfAbsent(p, k -> new ArrayList<>()).add(along(p / 4, f[0], f[1]));
            }
            for (List<int[]> l : on.values()) l.sort(Comparator.comparingInt((int[] a) -> a[0]).thenComparingInt(a -> a[1]));
            kept.put("numbers", on);
        }
        int[] me = along(part / 4, doorX, doorZ);
        int n = 0;
        for (int[] o : on.getOrDefault(part, List.of())) if (o[1] == me[1] && o[0] < me[0]) n++;
        return n * 2 + (me[1] > 0 ? 1 : 2);
    }

    /** How far along street id this door is, and which side of it (1 or -1). */
    private int[] along(int id, int x, int z) {
        List<int[]> l = streets.get(id - 1).line();
        int best = Integer.MAX_VALUE, at = 0;
        for (int i = 0; i < l.size(); i++) {
            int d = (l.get(i)[0] - x) * (l.get(i)[0] - x) + (l.get(i)[1] - z) * (l.get(i)[1] - z);
            if (d < best) { best = d; at = i; }
        }
        int[] a = l.get(Math.max(0, at - 2)), b = l.get(Math.min(l.size() - 1, at + 2)), c = l.get(at);
        int side = (b[0] - a[0]) * (z - c[1]) - (b[1] - a[1]) * (x - c[0]);
        return new int[]{ at, side >= 0 ? 1 : -1 };
    }

    /** Eight points round street k of the town, by the compass from the north: on the avenues, and half way between them on its bends. */
    public List<int[]> roundPoints(int k) {
        List<int[]> out = new ArrayList<>();
        int c = line(k);
        if (mask == null || k <= from) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) out.add(new int[]{ dx * c, dz * c });
            return out;
        }
        for (int s = 0; s < 4; s++) out.add(turned(s, 0, c));
        for (Street s : streets) {
            if (s.way() != Way.ROUND || s.ring() != k) continue;
            for (int q = 0; q < 4; q++) {
                int[] best = null;
                int off = Integer.MAX_VALUE;
                for (int[] p : s.line()) {
                    if ((p[0] >= 0 ? 1 : 0) + (p[1] >= 0 ? 2 : 0) != q) continue;
                    int o = Math.abs(Math.abs(p[0]) - Math.abs(p[1]));
                    if (o < off) { off = o; best = p; }
                }
                if (best != null) out.add(best);
            }
        }
        return out;
    }

    /**
     * The streets past the old grid out to this reach, in the order they are paved: a street round the town, then the lanes and
     * crescents of the ring outside it, each from one end to the other, the paths to its doors with it.
     */
    public List<int[]> paving(int reach) {
        List<int[]> out = new ArrayList<>();
        if (mask == null) return out;
        boolean[] had = new boolean[SIDE * SIDE];
        Map<Integer, List<int[]>> paths = new java.util.HashMap<>();
        for (int z = -reach; z <= reach; z++) for (int x = -reach; x <= reach; x++) {
            if (isPath(x, z)) paths.computeIfAbsent(streetAt(x, z), k -> new ArrayList<>()).add(new int[]{ x, z });
        }
        for (int k = from; k <= TownPlan.MAX_RINGS; k++) for (int pass = 0; pass < 2; pass++) for (Street s : streets) {
            if (s.ring() != k || s.way() == Way.AVENUE || (s.way() == Way.ROUND) != (pass == 0)) continue;
            for (int[] c : s.line()) {
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) pave(out, had, c[0] + dx, c[1] + dz, reach);
            }
            for (int[] c : paths.getOrDefault(s.id(), List.of())) pave(out, had, c[0], c[1], reach);
        }
        for (int z = -reach; z <= reach; z++) for (int x = -reach; x <= reach; x++) if (isStreet(x, z)) pave(out, had, x, z, reach);   // the small squares
        return out;
    }

    private void pave(List<int[]> out, boolean[] had, int x, int z, int reach) {
        int i = at(x, z);
        if (i < 0 || had[i] || Math.max(Math.abs(x), Math.abs(z)) > reach || !isStreet(x, z) || old(x, z)
            || Math.abs(x) <= TownPlan.AVENUE || Math.abs(z) <= TownPlan.AVENUE) return;
        had[i] = true;
        out.add(new int[]{ x, z });
    }

    /** The town's common ({x0, z0, x1, z1}): the wide green kept for the central park, a street round the town running through it; null if none. */
    public int[] common() { return common == null ? null : common.clone(); }

    /** The street round the town the common lies across. */
    public int commonRing() { return commonAt; }

    private int[] common;
    private int commonAt;

    /** Is this offset on the common, or within so many blocks of it? */
    private boolean onCommon(int x, int z, int by) {
        return common != null && x >= common[0] - by && x <= common[2] + by && z >= common[1] - by && z <= common[3] + by;
    }

    /**
     * How many of the lots outside street {@link #from} (the last of the old ones) come before this door on their stretch of
     * it: they are not where the old grid's were, so their numbers are counted. -1 if the door is not one of those.
     */
    @SuppressWarnings("unchecked")
    public int outside(int doorX, int doorZ) {
        if (mask == null || !old(doorX, doorZ)) return -1;
        Map<Integer, List<Integer>> on = (Map<Integer, List<Integer>>) kept.get("outside");
        if (on == null) {
            on = new java.util.HashMap<>();
            for (TownPlan.Lot l : lots) {
                int[] f = TownPlan.front(l);
                if (l.kind() != TownPlan.Kind.LOT || old(l.x(), l.z())) continue;
                int h = halfOf(f[0], f[1]);
                if (h >= 0) on.computeIfAbsent(h, k -> new ArrayList<>()).add(alongOld(f[0], f[1]));
            }
            for (List<Integer> l : on.values()) l.sort(null);
            kept.put("outside", on);
        }
        int h = halfOf(doorX, doorZ);
        if (h < 0) return -1;
        int me = alongOld(doorX, doorZ), n = 0;
        for (int o : on.getOrDefault(h, List.of())) if (o < me) n++;
        return n;
    }

    private int alongOld(int x, int z) { return Math.abs(Math.abs(x) >= Math.abs(z) ? z : x); }

    /** Which of the eight halves of street {@link #from}'s sides this is on, or -1. */
    private int halfOf(int x, int z) {
        int ax = Math.abs(x), az = Math.abs(z);
        if (Math.abs(Math.max(ax, az) - line(from)) > 1) return -1;
        return ax >= az ? (x > 0 ? 0 : 1) * 2 + (z >= 0 ? 1 : 0) : 4 + (z > 0 ? 0 : 1) * 2 + (x >= 0 ? 1 : 0);
    }

    /** No street in this box (a door's path does not count: the lot it belongs to goes with the box)? */
    public boolean clear(int x0, int z0, int x1, int z1) {
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            if (TownPlan.isSquare(x, z) || isStreet(x, z) && !isPath(x, z)) return false;
        }
        return true;
    }

    /**
     * The middles of the ground between two streets round the town, wide enough for something bigger than a lot
     * ({@code across} blocks square, no more than twenty-two): along each side of each ring that bends, every few blocks.
     */
    public List<int[]> openBlocks(int ring, int across) {
        List<int[]> out = new ArrayList<>();
        if (mask == null || ring < Math.max(1, from) || ring >= TownPlan.MAX_RINGS) return out;
        int d = line(ring) + 2 + TownPlan.LOT, h = across / 2;
        for (int s = 0; s < 4; s++) for (int a = -line(ring + 1) + h; a <= line(ring + 1) - h; a += 3) {
            int[] c = turned(s, a, d);
            if (clear(c[0] - h, c[1] - h, c[0] + across - h - 1, c[1] + across - h - 1)) out.add(c);
        }
        return out;
    }

    // ------------------------------------------------------------------ laying it out

    private TownLayout() {
        seed = 0;
        land = new Land(new java.util.BitSet());
        from = TownPlan.MAX_RINGS;
        mask = null;
        street = null;
        lots = TownPlan.lots();
    }

    /** The middle of the street round the town outside ring k - 1 (0: the one round the square). */
    static int line(int k) { return TownPlan.RING + k * TownPlan.PERIOD + 1; }

    /** Lots taken while it is laid out (only then). */
    private boolean[] taken;
    private final List<TownPlan.Lot> laid = new ArrayList<>();

    private TownLayout(long seed, int from, Land land) {
        this.seed = seed;
        this.land = land;
        this.from = from;
        mask = new byte[SIDE * SIDE];
        street = new short[SIDE * SIDE];
        taken = new boolean[SIDE * SIDE];
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + 77);
        avenues();
        old();
        // The streets round the town: how each turns its four corners, and where it bows in.
        pickCommon();
        int[][] turn = new int[TownPlan.MAX_RINGS + 1][4];
        double[][] bow = new double[TownPlan.MAX_RINGS + 1][8];
        for (int k = from + 1; k <= TownPlan.MAX_RINGS; k++) {
            for (int q = 0; q < 4; q++) {
                int before = k - 1 > from ? turn[k - 1][q] : k == 1 ? 0 : 6;
                turn[k][q] = k == 1 ? (r.nextInt(5) == 0 ? 4 : 13) : Math.min(Math.min(66, line(k) - 26), Math.max(14, before + 4 + r.nextInt(24)));
                if (k == commonAt && q == commonCorner) turn[k][q] = Math.min(turn[k][q], line(k) - 51);
                if (k == commonAt - 1 && q == commonCorner) turn[k][q] = Math.min(turn[k][q], line(k + 1) - 55);
                if (k >= 2) turn[k][q] = clearer(k, q, turn[k][q], before);
                if (k == commonAt && q == commonCorner && turn[k][q] > line(k) - 51) turn[k][q] = line(k) - 51;
            }
            for (int h = 0; h < 8; h++) {
                bow[k][h] = k >= 2 && r.nextInt(100) < 24 ? 3 + r.nextInt(4) : 0;
                if (k >= 2) bow[k][h] = clearBow(k, h, turn[k], bow[k][h]);
                if (h == commonHalf && (k == commonAt || k == commonAt + 1)) bow[k][h] = 0;
            }
            round(k, turn[k], bow[k]);
        }
        for (int k = Math.max(from, 0); k < TownPlan.MAX_RINGS; k++) if (k > 0) lanes(k, turn, r);
        if (common != null) {
            for (int z = common[1]; z <= common[3]; z++) for (int x = common[0]; x <= common[2]; x++) if (mask[at(x, z)] == NONE) mask[at(x, z)] = GREEN;
            greens.add(new Green((common[0] + common[2]) / 2, (common[1] + common[3]) / 2, WIDE, "common", commonAt));
        }
        if (from == 0) heart();
        for (int k = Math.max(1, from); k < TownPlan.MAX_RINGS; k++) block(k, turn, bow, r);
        leftOver();
        laid.sort(Comparator.comparingInt(TownPlan.Lot::distance).thenComparingInt(l -> Math.abs(l.x()) + Math.abs(l.z()))
            .thenComparingInt(TownPlan.Lot::x).thenComparingInt(TownPlan.Lot::z));
        lots = List.copyOf(laid);
        taken = null;
    }

    /** The common's width: two blocks of the old plan and the street between them, as the central park was drawn for. */
    private static final int WIDE = 2 * TownPlan.PERIOD - TownPlan.STREET;
    private int commonHalf = -1, commonCorner = -1;

    /** Where the common goes: beside an avenue, across the third street round the town (or the first new one), on good ground. */
    private void pickCommon() {
        int k = Math.max(3, from + 1);
        if (k >= TownPlan.MAX_RINGS) return;
        Random r = new Random(seed ^ 0x2545F4914F6CDD1DL);
        int first = r.nextInt(8), least = 5, c = line(k), h = WIDE / 2, mid = TownPlan.AVENUE + 1 + h;
        for (int n = 0; n < 8; n++) {
            int half = (first + n * 3) % 8, s = half / 2, way = half % 2 == 0 ? -1 : 1;
            int[] m = turned(s, way * mid, c);
            int bad = 0;
            for (int dz = -h; dz <= h; dz += 4) for (int dx = -h; dx <= h; dx += 4) if (land.bad(m[0] + dx, m[1] + dz)) bad++;
            if (bad >= least) continue;
            least = bad;
            commonAt = k;
            commonHalf = half;
            commonCorner = way < 0 ? s : (s + 1) % 4;
            common = new int[]{ m[0] - h, m[1] - h, m[0] + h, m[1] + h };
            if (bad == 0) return;
        }
    }

    private void avenues() {
        for (int s = 0; s < 4; s++) {
            List<int[]> l = new ArrayList<>();
            for (int d = TownPlan.PLAZA; d <= SPAN; d++) l.add(turned(s, 0, d));
            streets.add(new Street(streets.size() + 1, Way.AVENUE, 0, l));
            for (int[] c : l) for (int a = -TownPlan.AVENUE; a <= TownPlan.AVENUE; a++) {
                int[] p = s % 2 == 0 ? new int[]{ a, c[1] } : new int[]{ c[0], a };
                put(p[0], p[1], STREET, streets.size());
            }
        }
    }

    /** Side s of the town (0 north, 1 east, 2 south, 3 west), a along it, d out from the heart, as an offset. */
    static int[] turned(int s, int a, int d) {
        return switch (s) {
            case 0 -> new int[]{ a, -d };
            case 1 -> new int[]{ d, a };
            case 2 -> new int[]{ -a, d };
            default -> new int[]{ -d, -a };
        };
    }

    /** The rings from before, and the street round the square: the old grid as it is. */
    private void old() {
        int to = line(from) + 1;
        for (int z = -to; z <= to; z++) for (int x = -to; x <= to; x++) if (TownPlan.isStreet(x, z)) put(x, z, STREET, street[at(x, z)]);
        for (int k = 0; k <= from; k++) {
            List<int[]> l = new ArrayList<>();
            int c = line(k);
            for (int s = 0; s < 4; s++) for (int a = -c; a < c; a++) l.add(turned(s, a, c));
            streets.add(new Street(streets.size() + 1, Way.ROUND, k, l));
            for (int[] p : l) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (street[at(p[0] + dx, p[1] + dz)] == 0) street[at(p[0] + dx, p[1] + dz)] = (short) streets.size();
            }
        }
        if (from == 0) {
            // The short streets between the trades' lots and the great ones, out to the next street round.
            int far = line(1) - 2;
            for (int z = -far; z <= far; z++) for (int x = -far; x <= far; x++) if (TownPlan.isStreet(x, z) && mask[at(x, z)] == NONE) put(x, z, STREET, streets.size());
            return;
        }
        for (TownPlan.Lot l : TownPlan.lots()) {
            int[] b = TownPlan.box(l);
            if (Math.max(Math.max(-b[0], b[2]), Math.max(-b[1], b[3])) <= to) lay(l);
        }
    }

    /** The street round the town outside ring k - 1: straight by the avenues, its corners swept, bowed in where it bows. */
    private void round(int k, int[] turn, double[] bow) {
        int c = line(k);
        List<int[]> l = new ArrayList<>();
        for (int s = 0; s < 4; s++) {
            int into = turn[s], out = turn[(s + 1) % 4];                          // the corner before this side, and the one after it
            for (int a = -c + into; a <= c - out; a++) {
                int half = a < 0 ? 0 : 1, end = a < 0 ? c - into : c - out;
                l.add(turned(s, a, c - (int) Math.round(bend(Math.abs(a), end, bow[s * 2 + half]))));
            }
            for (int step = 1; step < out * 2; step++) {
                double t = Math.PI / 2 * step / (out * 2.0);
                l.add(turned(s, (int) Math.round(c - out + out * Math.sin(t)), (int) Math.round(c - out + out * Math.cos(t))));
            }
        }
        draw(l, Way.ROUND, k);
    }

    /** The sweep of a corner that keeps it off bad ground: as drawn if that is dry, else the one with the least of it in its way. */
    private int clearer(int k, int q, int drawn, int before) {
        if (land.bad.isEmpty()) return drawn;
        int best = drawn, least = corner(k, q, drawn);
        for (int t = Math.max(14, before + 4); t <= Math.min(66, line(k) - 26) && least > 0; t += 6) {
            int n = corner(k, q, t);
            if (n < least) { least = n; best = t; }
        }
        return best;
    }

    /** Blocks of bad ground a corner of street k swept this wide would run over (corner q: between side q - 1 and side q). */
    private int corner(int k, int q, int out) {
        int c = line(k), n = 0, s = (q + 3) % 4;
        for (int step = 0; step <= out * 2; step++) {
            double t = Math.PI / 2 * step / (out * 2.0);
            int[] p = turned(s, (int) Math.round(c - out + out * Math.sin(t)), (int) Math.round(c - out + out * Math.cos(t)));
            if (land.bad(p[0], p[1])) n++;
        }
        for (int a = c - 66; a < c - out; a++) {
            int[] p = turned(s, a, c), o = turned(q, -a, c);
            if (land.bad(p[0], p[1])) n++;
            if (land.bad(o[0], o[1])) n++;
        }
        return n;
    }

    /** How deep a stretch of street k bows in: as drawn if it is dry, else as keeps it off the most of the bad ground. */
    private double clearBow(int k, int h, int[] turn, double drawn) {
        if (land.bad.isEmpty()) return drawn;
        int s = h / 2, half = h % 2, c = line(k), end = half == 0 ? c - turn[s] : c - turn[(s + 1) % 4];
        double best = drawn;
        int least = Integer.MAX_VALUE;
        for (double d : new double[]{ drawn, 0, 3, 4.5, 6 }) {
            int n = 0;
            for (int a = 0; a <= end; a++) {
                int[] p = turned(s, half == 0 ? -a : a, c - (int) Math.round(bend(a, end, d)));
                if (land.bad(p[0], p[1])) n++;
            }
            if (n < least) { least = n; best = d; }
        }
        return best;
    }

    /** How far in a bow is, a along from the avenue, on a straight that ends at {@code end}: none within 18 of the avenue or at its end. */
    private static double bend(int a, int end, double deep) {
        if (deep <= 0 || end - 18 < 24 || a <= 18 || a >= end) return 0;
        double t = (a - 18.0) / (end - 18.0);
        return deep * Math.sin(Math.PI * t) * Math.sin(Math.PI * t);
    }

    /** The lanes across ring k, from the street inside it to the one outside: at their own spacing and their own slant. */
    private void lanes(int k, int[][] turn, Random r) {
        int in = line(k), out = line(k + 1);
        for (int s = 0; s < 4; s++) for (int way = -1; way <= 1; way += 2) {
            int corner = way < 0 ? turn[k + 1][s] : turn[k + 1][(s + 1) % 4];
            int end = in - (k > from ? (way < 0 ? turn[k][s] : turn[k][(s + 1) % 4]) : 0);
            for (int a = 26 + 11 * r.nextInt(3) + r.nextInt(3); a < end - 6; a += 25 + 11 * (1 + r.nextInt(3))) {
                int slant = r.nextInt(3) == 0 ? 0 : r.nextInt(23) - 11;
                if (a + slant > out - corner - 4) slant = Math.min(0, out - corner - 4 - a);
                lane(s, way, a, a + slant, in, out, k);
            }
        }
        // A small square or two in the ring, where a lane comes in: paved round, with a tree in the middle of it.
        List<int[]> ends = new ArrayList<>();
        for (Street l : streets) if (l.way() == Way.LANE && l.ring() == k) ends.add(l.line().get(r.nextInt(2) == 0 ? 0 : l.line().size() - 1));
        for (int n = 0; n < 2 && !ends.isEmpty(); n++) {
            int[] c = ends.remove(r.nextInt(ends.size()));
            int id = street[at(c[0], c[1])], wide = 5 + r.nextInt(2);
            int d = Math.max(Math.abs(c[0]), Math.abs(c[1]));
            if (d + wide > out + 1 || d - wide < in - 1 && k <= from) continue;       // never over the line a wall stands on
            if (onCommon(c[0], c[1], wide + 1)) continue;
            for (int dz = -wide; dz <= wide; dz++) for (int dx = -wide; dx <= wide; dx++) {
                if (dx * dx + dz * dz > wide * wide + 2 || Math.max(Math.abs(c[0] + dx), Math.abs(c[1] + dz)) > out + 1) continue;
                int i = at(c[0] + dx, c[1] + dz);
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) { mask[i] = GREEN; street[i] = 0; } else if (mask[i] != GREEN) put(c[0] + dx, c[1] + dz, STREET, id);
            }
            greens.add(new Green(c[0], c[1], 3, "place", k));
        }
        // A lane out through a corner now and then, from sweep to sweep.
        for (int q = 0; q < 4; q++) {
            if (r.nextInt(100) >= 55) continue;
            int ri = k > from ? turn[k][(q + 1) % 4] : 0, ro = turn[k + 1][(q + 1) % 4];
            double i = in - ri + ri * Math.sqrt(0.5), o = out - ro + ro * Math.sqrt(0.5);
            int bendy = r.nextInt(9) - 4;
            List<int[]> l = new ArrayList<>();
            for (int step = 0; step <= 60; step++) {
                double t = step / 60.0, d = i + (o - i) * t, w = bendy * Math.sin(Math.PI * t);
                l.add(turned(q, (int) Math.round(d + w), (int) Math.round(d - w)));
            }
            if (!wet(l)) draw(l, Way.LANE, k);
        }
    }

    /** More than a fifth of this lane over water or a cliff: not worth drawing. */
    private boolean wet(List<int[]> line) {
        for (int[] c : line) if (onCommon(c[0], c[1], 1)) return true;                       // nor one over the common
        if (land.bad.isEmpty()) return false;
        int n = 0;
        for (int[] c : line) if (land.bad(c[0], c[1])) n++;
        return n * 5 > line.size();
    }

    private void lane(int s, int way, int a0, int a1, int in, int out, int k) {
        List<int[]> l = new ArrayList<>();
        int n = (out - in) * 3;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, e = t * t * (3 - 2 * t);
            l.add(turned(s, way * (int) Math.round(a0 + (a1 - a0) * e), (int) Math.round(in + (out - in) * t)));
        }
        // A bowed street is a little further in than its line: the lane runs on to it anyway (it is drawn over nothing).
        if (wet(l)) return;
        draw(l, Way.LANE, k);
    }

    private void draw(List<int[]> line, Way way, int ring) {
        List<int[]> whole = new ArrayList<>();
        int[] was = null;
        for (int[] c : line) {
            if (was != null && was[0] == c[0] && was[1] == c[1]) continue;
            if (was != null && was[0] != c[0] && was[1] != c[1]) whole.add(new int[]{ c[0], was[1] });   // never only corner to corner
            whole.add(c);
            was = c;
        }
        int id = streets.size() + 1;
        streets.add(new Street(id, way, ring, List.copyOf(whole)));
        for (int[] c : whole) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) put(c[0] + dx, c[1] + dz, STREET, id);
    }

    private void put(int x, int z, byte what, int id) {
        int i = at(x, z);
        if (i < 0 || TownPlan.isSquare(x, z)) return;
        if (what == STREET && mask[i] == STREET && street[i] != 0) return;
        mask[i] = what;
        street[i] = (short) id;
    }

    // ------------------------------------------------------------------ the lots

    private boolean free(int x0, int z0, int x1, int z1) {
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            int i = at(x, z);
            if (i < 0 || mask[i] != NONE || taken[i] || TownPlan.isSquare(x, z)) return false;
        }
        return true;
    }

    private void lay(TownPlan.Lot l) {
        int[] b = TownPlan.box(l);
        for (int z = b[1]; z <= b[3]; z++) for (int x = b[0]; x <= b[2]; x++) { int i = at(x, z); if (i >= 0) taken[i] = true; }
        laid.add(l);
    }

    /** The first ring: the great lots, the trades' and the watchtowers' as they always were, and the homes behind them the corners leave room for. */
    private void heart() {
        for (TownPlan.Lot l : TownPlan.lots()) {
            if (TownPlan.ringOf(l) != 0) continue;
            int[] b = TownPlan.box(l);
            if (l.kind() == TownPlan.Kind.LONG) { laid.add(l); continue; }           // the same ground as its two halves
            if (!free(b[0], b[1], b[2], b[3])) continue;
            lay(l);
        }
    }

    /** Which way a lot's back is when its door looks this way out of side s: toward the heart, or away from it. */
    private static int back(int s, boolean inward) {
        int b = s == 0 ? TownPlan.NORTH : s == 1 ? TownPlan.EAST : s == 2 ? TownPlan.SOUTH : TownPlan.WEST;
        return inward ? b : (b + 2) % 4;
    }

    /** Ring k's lots: the long ones by the avenues, a crescent or a small square here and there, the rows along the streets, then wherever else one fits. */
    private void block(int k, int[][] turn, double[][] bow, Random r) {
        int in = line(k) + 2, out = line(k + 1) - 2;                                // the first and the last of its ground
        for (int s = 0; s < 4; s++) for (int side = -1; side <= 1; side += 2) {
            int[] near = turned(s, side * 8, in + HALF), far = turned(s, side * 8, out - HALF);
            if (onCommon(near[0], near[1], 0) || onCommon(far[0], far[1], 0)) continue;
            for (int[] c : new int[][]{ near, far }) lay(new TownPlan.Lot(c[0], c[1], c == near ? back(s, true) : back(s, false),
                TownPlan.Kind.LOT, HALF, HALF, new long[]{ TownPlan.cellKey(c[0], c[1]) }, "home"));
            int[] m = middle(s, near, far);
            laid.add(new TownPlan.Lot(m[0], m[1], back(s, true), TownPlan.Kind.LONG, HALF, TownPlan.LOT - 1,
                new long[]{ TownPlan.cellKey(near[0], near[1]), TownPlan.cellKey(far[0], far[1]) }, "long"));
        }
        for (int s = 0; s < 4; s++) for (int way = -1; way <= 1; way += 2) {
            if (k >= 2 && r.nextInt(100) < 38) crescent(s, way, k, turn, bow, r);
        }
        for (int s = 0; s < 4; s++) for (int way = -1; way <= 1; way += 2) {
            row(s, way, k, true);
            row(s, way, k, false);
        }
        fill(k);
    }

    private static int[] middle(int s, int[] near, int[] far) {
        // centred on the pair as TownPlan's long lots are: the near one's middle and half a lot on
        int dx = Integer.signum(far[0] - near[0]), dz = Integer.signum(far[1] - near[1]);
        return new int[]{ near[0] + dx * HALF, near[1] + dz * HALF };
    }

    /** A crescent off the street outside ring k: a lane that leaves it and comes back to it, round a half moon of green. */
    private void crescent(int s, int way, int k, int[][] turn, double[][] bow, Random r) {
        int out = line(k + 1), wide = 15 + r.nextInt(6), deep = 11, corner = way < 0 ? turn[k + 1][s] : turn[k + 1][(s + 1) % 4], room = out - corner - 18 - 2 * wide;
        if (room < 0 || bow[k + 1][s * 2 + (way < 0 ? 0 : 1)] > 0) return;
        int mid = 17 + wide + r.nextInt(room + 1);
        for (int a = mid - wide - 3; a <= mid + wide + 3; a++) for (int d = out - deep - 3; d <= out - 2; d++) {
            int[] c = turned(s, way * a, d);
            if (mask[at(c[0], c[1])] == STREET && d < out - 7) return;                   // a lane there already
        }
        List<int[]> l = new ArrayList<>();
        for (int i = 0; i <= 160; i++) {
            double t = Math.PI * i / 160;
            l.add(turned(s, way * (int) Math.round(mid - wide * Math.cos(t)), (int) Math.round(out - deep * Math.pow(Math.sin(t), 0.8))));
        }
        if (wet(l)) return;
        draw(l, Way.CRESCENT, k);
        int id = streets.size();
        // Within it, green.
        for (int a = mid - wide; a <= mid + wide; a++) {
            boolean in = false;
            for (int d = out - deep; d < out; d++) {
                int[] c = turned(s, way * a, d);
                int i = at(c[0], c[1]);
                if (mask[i] == STREET && street[i] == id) { in = true; continue; }
                if (in && mask[i] == NONE) mask[i] = GREEN;
            }
        }
        int[] g = turned(s, way * mid, out - deep / 2);
        greens.add(new Green(g[0], g[1], wide, "crescent", k));
        // The houses behind it look onto it.
        for (int a = mid - 17; a + 10 <= mid + 17; a += 11) place(s, way, a, line(k) + 2, line(k) + 5, false, 1);
    }

    /** The lots along one half of one side of ring k: along the street inside it (their doors to the heart), or the one outside. */
    private void row(int s, int way, int k, boolean inward) {
        int in = line(k) + 2, out = line(k + 1) - 2;
        for (int a = 14; a + 10 <= out; ) {
            boolean put = inward ? place(s, way, a, in - 6, in + 9, true, 1) : place(s, way, a, out - 10 + 0, out - 10 - 9, false, -1);
            a += put ? TownPlan.LOT : 1;
        }
    }

    /** A lot whose near edge along the side is a, at the first depth from d0 to d1 it fits at with its door on a street. */
    private boolean place(int s, int way, int a, int d0, int d1, boolean inward, int step) {
        for (int d = d0; step > 0 ? d <= d1 : d >= d1; d += step) {
            int[] c = turned(s, way * (a + HALF), d + HALF);
            if (house(c[0], c[1], back(s, inward), SET_BACK, ringOf(d + HALF))) return true;
        }
        return false;
    }

    private static int ringOf(int d) { return TownPlan.ringAt(d); }

    /** Is this lot whole within ring k's ground (the town's wall stands on the line between two rings)? */
    private static boolean within(int x, int z, int k) {
        int most = Math.max(Math.abs(x), Math.abs(z)) + HALF;
        int least = Math.max(Math.abs(x) - (Math.abs(x) >= Math.abs(z) ? HALF : -HALF), Math.abs(z) - (Math.abs(z) > Math.abs(x) ? HALF : -HALF));
        return most <= line(k + 1) - 2 && Math.max(Math.abs(x) - HALF, Math.abs(z) - HALF) >= line(k) - 7;
    }

    /** A home's lot here, its back this way, if its ground is free and its door comes onto a street within {@code back} blocks. */
    private boolean house(int x, int z, int back, int most, int k) {
        if (!within(x, z, k) || !free(x - HALF, z - HALF, x + HALF, z + HALF)) return false;
        int dx = back == TownPlan.EAST ? -1 : back == TownPlan.WEST ? 1 : 0, dz = back == TownPlan.NORTH ? 1 : back == TownPlan.SOUTH ? -1 : 0;
        int gap = -1;
        for (int g = 0; g <= most; g++) {
            int i = at(x + dx * (HALF + 1 + g), z + dz * (HALF + 1 + g));
            if (i < 0 || taken[i]) return false;
            if (mask[i] == STREET) { gap = g; break; }
            if (mask[i] != NONE) return false;
        }
        if (gap < 0) return false;
        int id = street[at(x + dx * (HALF + 1 + gap), z + dz * (HALF + 1 + gap))];
        for (int g = 0; g < gap; g++) put(x + dx * (HALF + 1 + g), z + dz * (HALF + 1 + g), PATH, id);
        lay(new TownPlan.Lot(x, z, back, TownPlan.Kind.LOT, HALF, HALF, new long[]{ TownPlan.cellKey(x, z) }, "home"));
        return true;
    }

    /** Whatever ground of ring k is left that takes a lot with a street before its door: by the lanes, in the corners. */
    private void fill(int k) {
        int out = line(k + 1) - 2;
        for (int gap = 0; gap <= SET_BACK; gap += gap == 0 ? 2 : 3) {
            for (int z = -out + HALF; z <= out - HALF; z++) for (int x = -out + HALF; x <= out - HALF; x++) {
                if (Math.max(Math.abs(x), Math.abs(z)) < line(k) - 6) { x = line(k) - 7; continue; }
                int i = at(x, z);
                if (taken[i] || mask[i] != NONE) continue;
                for (int back = 0; back < 4; back++) if (house(x, z, back, gap, k)) break;
            }
        }
    }

    /**
     * What is left between the lots and the streets is green: gardens by the bends, a common in a corner. All of it is kept
     * clear of houses; the places wide enough for something to be put there are listed, the widest first.
     */
    private void leftOver() {
        int[] run = new int[SIDE * SIDE];
        int most = line(TownPlan.MAX_RINGS);
        for (int z = -most; z <= most; z++) for (int x = -most; x <= most; x++) {
            int i = at(x, z);
            if (mask[i] == NONE && !taken[i] && !TownPlan.isSquare(x, z) && Math.max(Math.abs(x), Math.abs(z)) > TownPlan.PLAZA) mask[i] = GREEN;
            if (mask[i] == GREEN) run[i] = 1 + Math.min(run[i - 1], Math.min(run[i - SIDE], run[i - SIDE - 1]));
        }
        boolean[] had = new boolean[SIDE * SIDE];
        for (int size = 17; size >= 6; size--) {
            for (int z = -most; z <= most; z++) for (int x = -most; x <= most; x++) {
                int i = at(x, z);
                if (run[i] < size) continue;
                boolean clear = true;
                for (int dz = 0; dz < size && clear; dz++) for (int dx = 0; dx < size; dx++) if (had[at(x - dx, z - dz)]) { clear = false; break; }
                if (!clear) continue;
                int cx = x - size / 2, cz = z - size / 2;
                if (land.bad(cx, cz)) continue;
                for (int dz = 0; dz < size; dz++) for (int dx = 0; dx < size; dx++) had[at(x - dx, z - dz)] = true;
                greens.add(new Green(cx, cz, size, "green", TownPlan.ringAt(Math.max(Math.abs(cx), Math.abs(cz)))));
            }
        }
    }
}
