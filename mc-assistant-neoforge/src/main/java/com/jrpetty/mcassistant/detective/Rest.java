package com.jrpetty.mcassistant.detective;

/**
 * [detective] How a stiff body rests on blocky ground: given the height of the ground at points along it (t, from its
 * feet to its head, or from one side to the other), the line it lies along is the lowest one that clears every point
 * (nothing pokes through it) with its slope held within what a body can lie at. On flat ground that is the ground; on a
 * hillside of block steps it leans from corner to corner; with a step under its middle it lies on the step's edge, the
 * low end a little off the ground rather than buried in it. Pure (no Minecraft types), tested in DetectiveLogicTest.
 */
public final class Rest {

    private Rest() {}

    /**
     * The line {@code height(t) = a + s * t} the body lies along: returns {a, s}, the height at its middle (t = 0) and
     * the slope, |s| at most {@code maxSlope}. Of the lines that clear every point, the one lowest at its middle; of
     * those, the flattest.
     */
    public static double[] line(double[] t, double[] g, double maxSlope) {
        int n = Math.min(t.length, g.length);
        if (n == 0) return new double[] {0, 0};
        double bestA = Double.POSITIVE_INFINITY, bestS = 0;
        // The lowest clearing line is a hull edge (through two of the points) or held at the slope limit, or flat.
        java.util.List<Double> slopes = new java.util.ArrayList<>();
        slopes.add(0.0);
        slopes.add(maxSlope);
        slopes.add(-maxSlope);
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++)
                if (Math.abs(t[j] - t[i]) > 1.0E-9) slopes.add(Math.max(-maxSlope, Math.min(maxSlope, (g[j] - g[i]) / (t[j] - t[i]))));
        for (double s : slopes) {
            double a = Double.NEGATIVE_INFINITY;
            for (int k = 0; k < n; k++) a = Math.max(a, g[k] - s * t[k]);
            if (a < bestA - 1.0E-6 || (Math.abs(a - bestA) <= 1.0E-6 && Math.abs(s) < Math.abs(bestS))) {
                bestA = a;
                bestS = s;
            }
        }
        return new double[] {bestA, bestS};
    }
}
