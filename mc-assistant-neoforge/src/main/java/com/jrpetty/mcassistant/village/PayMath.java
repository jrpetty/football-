package com.jrpetty.mcassistant.village;

/**
 * [econ7] The sums behind a town's wages paid out of what it takes in (entity/Payroll) and a made thing's cost floor
 * (entity/ValueAdded), kept free of the game so they can be checked on their own.
 */
public final class PayMath {

    private PayMath() {}

    /**
     * A made thing's going price against its worth: the indexed price (the town's supply and demand, the thing's own
     * scarcity in it), never under the worth (its makings at their going prices, their scarcity in them), a glut easing the
     * floor down to {@code glutLeast} of the worth. Scarcity is counted once: the floor is never the worth times it again.
     */
    public static double costFloor(double indexed, double worth, double factor, double glutLeast) {
        if (worth <= 0) return indexed;
        return Math.max(indexed, worth * Math.max(glutLeast, Math.min(1.0, factor)));
    }

    /** The treasury's takings a day, smoothed: the last figure ({@code ema}, negative for none) moved toward today's. */
    public static double smooth(double ema, long gained, double alpha) {
        return ema < 0 ? gained : ema + alpha * (gained - ema);
    }

    /**
     * The morning's budget for the treasury's own hands, whole coins: its share of the smoothed takings, and a day's part
     * of what it holds ({@code reserveDays} days of it); never more than it holds, never under nothing.
     */
    public static int budget(double ema, int purse, double ofIncome, int reserveDays) {
        int b = (int) Math.floor(Math.max(0, ema) * ofIncome + Math.max(0, purse) / (double) Math.max(1, reserveDays));
        return Math.max(0, Math.min(b, Math.max(0, purse)));
    }

    /**
     * Which wages a budget pays, whole: down the hands in {@code order} (the most needed first), each paid in full while
     * the budget runs to it; a wage it cannot pay in full is not paid at all (no hand is paid short), and a smaller one
     * further down may still be. Returns which are paid.
     */
    public static boolean[] posts(int[] wages, int[] order, int budget) {
        boolean[] paid = new boolean[wages.length];
        int left = Math.max(0, budget);
        for (int i : order) {
            int w = wages[i];
            if (w <= 0 || w > left) continue;
            paid[i] = true;
            left -= w;
        }
        return paid;
    }
}
