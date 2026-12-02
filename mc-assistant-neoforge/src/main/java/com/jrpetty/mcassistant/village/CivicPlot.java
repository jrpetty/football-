package com.jrpetty.mcassistant.village;

/**
 * [convert] How good a plot of ground is for one of a town's civic pieces (the village board, the stores chest, the
 * bell, the heart itself), from what was read of the ground there (entity/CivicSites reads it). Plain numbers only, so
 * the unit tests can hand it made-up ground.
 *
 * <p>A plot is a rectangle of columns, {@code w} along and {@code d} deep. Its first row ({@code j == 0}) is where the
 * piece itself stands; the rows in front of it are where somebody stands to use it. The verdict says whether the piece
 * may stand there at all, whether it may stand there as the ground is now (<b>ready</b>), or only once the plot has been
 * levelled and cleared (and how much work that is), and a score to choose between plots (lower is better).
 *
 * <p>What rules a plot out, whatever the work: a column that is not loaded; the piece's own row on a path, farmland,
 * water or anything built; its front on farmland, water or anything built; anything built over it (a roof, a lamp, a
 * bell); anything built right up against it (a house wall, a fence); a door beside it or looking onto it; and ground too
 * steep to level by hand (a column more than {@link Rules#maxCut} above the level, or {@link Rules#maxFill} below it).
 */
public final class CivicPlot {

    private CivicPlot() {}

    /** What tops a column. */
    public static final byte EARTH = 0, PATH = 1, FARM = 2, WET = 3, BUILT = 4, VOID = 5;

    /** What was read of the ground of one plot. */
    public static final class Reading {
        public int w, d;
        /** The top of the earth (the block stood on), per column, {@code j * w + i}. */
        public int[] ground = new int[0];
        public byte[] kind = new byte[0];
        /** Trees to fell over each column (logs and leaves); plants and snow are cleared without counting. */
        public int[] growth = new int[0];
        /** Something built hangs over the column (a roof, a lamp, an awning). */
        public boolean[] overhead = new boolean[0];
        /** Built blocks right against the plot, at its height (a house wall, a fence, a well's rim). */
        public int builtNear;
        /** Doors beside the plot, or looking onto it from a few blocks off. */
        public int doorNear;
        /** Farmland or crops, and water, within two blocks of it. */
        public int farmNear, wetNear;
        /** Steps on foot from the plot's front to the nearest path (-1: none reached). */
        public int pathSteps = -1;
        /** Are there paths about at all (a village), or is this open country? */
        public boolean pathsAround;
        /** The deepest drop just outside the plot, below its level (a cliff edge). */
        public int cliff;
        /** How far it is from the town's heart. */
        public double heartDistance;
        /** Open to the sky over the piece's own row. */
        public boolean sky = true;
        /** The ground of the piece's own row may be a worn path (the heart may be on a square or a street). */
        public boolean rowMayBePath;
    }

    /** How hard a plot may be worked: the most a column may be cut down or built up to the level, and how far out of
     *  true the piece's own row may be and still count as ready (a board stands on posts; a chest wants it level). */
    public record Rules(int maxCut, int maxFill, int readyStep, int maxPathSteps) {
        public static final Rules BOARD = new Rules(2, 3, 0, 12);          // [convert] its pad flush
        public static final Rules SMALL = new Rules(2, 3, 0, 10);
        public static final Rules HEART = new Rules(1, 2, 1, 6);
    }

    /** The verdict on a plot: {@code fit} (may stand there at all), {@code ready} (as the ground is), the level its earth
     *  is to be (the top block, stood on), the blocks to cut, fill and fell to make it so, its score, and why not. */
    public record Verdict(boolean fit, boolean ready, int level, int cut, int fill, int fell, double score, String why) {
        public static Verdict no(String why) {
            return new Verdict(false, false, 0, 0, 0, 0, Double.MAX_VALUE, why);
        }

        /** The work a prepared plot takes, in blocks. */
        public int work() {
            return cut + fill + fell;
        }
    }

    /** Judge one plot. */
    public static Verdict judge(Reading r, Rules rules) {
        int n = r.w * r.d;
        if (n <= 0 || r.ground.length < n || r.kind.length < n) return Verdict.no("no ground read");
        int rowLo = Integer.MAX_VALUE, rowHi = Integer.MIN_VALUE;
        for (int c = 0; c < n; c++) {
            byte k = r.kind[c];
            boolean own = c < r.w;
            if (k == VOID) return Verdict.no("not loaded");
            if (k == BUILT) return Verdict.no(own ? "on something built" : "something built in front");
            if (k == WET) return Verdict.no(own ? "in water" : "water in front");
            if (k == FARM) return Verdict.no(own ? "on farmland" : "farmland in front");
            if (own && k == PATH && !r.rowMayBePath) return Verdict.no("on a path");
            if (c < r.overhead.length && r.overhead[c]) return Verdict.no("under something built");
            if (own) {
                rowLo = Math.min(rowLo, r.ground[c]);
                rowHi = Math.max(rowHi, r.ground[c]);
            }
        }
        if (r.builtNear > 0) return Verdict.no("against a building");
        if (r.doorNear > 0) return Verdict.no("by a door");
        int fell = 0;
        for (int c = 0; c < n && c < r.growth.length; c++) fell += r.growth[c];
        // Ready as it is: the piece's own row as near level as the piece needs, every column of the front within a
        // step of it, nothing to fell, no drop beside it, and (in a village) a path within reach.
        boolean pathOk = !r.pathsAround || (r.pathSteps >= 0 && r.pathSteps <= rules.maxPathSteps());
        boolean frontOk = true;
        for (int c = r.w; c < n; c++) if (Math.abs(r.ground[c] - rowHi) > Math.max(rules.readyStep(), r.kind[c] == PATH ? 1 : 0)) { frontOk = false; break; }
        boolean ready = rowHi - rowLo <= rules.readyStep() && frontOk && fell == 0 && r.cliff <= 2 && pathOk && r.sky;
        // The level a prepared plot is made to: the middle of its columns' heights (the least work), and how much.
        int[] hs = new int[n];
        System.arraycopy(r.ground, 0, hs, 0, n);
        java.util.Arrays.sort(hs);
        int level = ready ? rowHi : hs[n / 2];
        int cut = 0, fill = 0;
        if (!ready) {
            for (int c = 0; c < n; c++) {
                int g = r.ground[c];
                if (g - level > rules.maxCut()) return Verdict.no("too steep to cut (" + (g - level) + " above)");
                if (level - g > rules.maxFill()) return Verdict.no("too deep to fill (" + (level - g) + " below)");
                cut += Math.max(0, g - level);
                fill += Math.max(0, level - g);
            }
        }
        double score = r.heartDistance
            + (cut + fill) * 3.0 + fell * 0.5
            + (r.pathsAround ? (r.pathSteps < 0 ? 40.0 : r.pathSteps * 1.5) : 0.0)
            + r.farmNear * 1.5 + r.wetNear * 2.0
            + Math.max(0, r.cliff - 2) * 8.0
            + (r.sky ? 0.0 : 12.0)
            + (ready ? 0.0 : 25.0);
        String why = ready ? "ready" : rowHi - rowLo > rules.readyStep() || !frontOk ? "wants levelling"
            : fell > 0 ? "trees to clear" : r.cliff > 2 ? "by a drop" : !pathOk ? "far from the paths" : "in the shade";
        return new Verdict(true, ready, level, cut, fill, fell, score, why);
    }
}
