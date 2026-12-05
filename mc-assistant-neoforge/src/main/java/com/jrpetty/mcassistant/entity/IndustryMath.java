package com.jrpetty.mcassistant.entity;

/**
 * [mayormind] The sums behind a town's wages by industry (IndustryWages), kept free of the game's classes so the plain
 * unit tests read them: how short or long a trade is on its goods, what its pay does to its hands' spirits and pace, when
 * a cut turns to grumbling and a strike, when a rise is coin thrown at a glut, who is drawn to a better-paid trade, and how
 * a folk leader nudges the pay each morning.
 */
public final class IndustryMath {

    private IndustryMath() {}

    /** The pay a leader may set an industry, in the hundred of its going rate, and the step of the desk's buttons. */
    public static final int LEAST = 70, MOST = 140, STEP = 5, USUAL = 100;

    /** How a trade stands for its goods: well short, tight, enough, plenty (a glut), or not wanted yet. */
    public enum Supply {
        SHORT("short", 3), TIGHT("tight", 2), ENOUGH("enough", 1), PLENTY("plenty", 4), IDLE("not needed yet", 0);

        public final String word;
        /** The page's colour: 1 good, 2 a warning, 3 bad, 4 faint. */
        public final int colour;

        Supply(String word, int colour) {
            this.word = word;
            this.colour = colour;
        }

        public boolean wanting() { return this == SHORT || this == TIGHT; }
    }

    /** What its stores against what the town wants of them make of a trade (ratio: held over wanted). */
    public static Supply supply(double ratio, boolean wanted) {
        if (!wanted) return Supply.IDLE;
        if (ratio < 0.6) return Supply.SHORT;
        if (ratio < 0.95) return Supply.TIGHT;
        if (ratio <= 2.0) return Supply.ENOUGH;
        return Supply.PLENTY;
    }

    /** A pay level held in its bounds, on the step. */
    public static int clampPay(int pct) {
        int p = Math.max(LEAST, Math.min(MOST, pct));
        return Math.round(p / (float) STEP) * STEP;
    }

    /** A wage at this pay level (never under one coin for a wage that was something). */
    public static int pay(int wage, int pct) {
        if (wage <= 0) return wage;
        return Math.max(1, (int) Math.round(wage * pct / 100.0));
    }

    /** What its pay does to a hand's spirits every day: up to six for a good wage, down to nine for a poor one. */
    public static int mood(int pct) {
        int d = pct - USUAL;
        if (d >= 0) return Math.min(6, d / 5);
        return Math.max(-9, d / 3);
    }

    /** The day of a change and the two after: a rise felt at five, a cut at seven. */
    public static int changeMood(int delta) {
        if (delta > 0) return Math.min(8, 3 + delta / 5);
        if (delta < 0) return Math.max(-10, -4 + delta / 4);
        return 0;
    }

    /** What its pay does to its pace (on top of what its spirits do): two in a hundred for every ten over, three under; a strike stops it. */
    public static int workPercent(int pct, boolean strike) {
        if (strike) return -60;
        int d = pct - USUAL;
        return d >= 0 ? Math.min(8, d / 5) : Math.max(-12, (int) Math.floor(d * 0.3));
    }

    /** A trade grumbles at its pay: cut, and its hands low or its goods short. */
    public static boolean grumbles(int pct, int morale, Supply s) {
        return pct < USUAL - 4 && (morale < 50 || s.wanting());
    }

    /** And downs tools: cut hard, short of what it makes, and grumbling two mornings already. */
    public static boolean strikes(int pct, int morale, Supply s, int grumbledDays) {
        return pct <= 85 && s.wanting() && morale < 55 && grumbledDays >= 2;
    }

    /** Coin thrown at a glut: the part of a day's pay over the going rate, for a trade drowning in its goods. */
    public static int wasted(int bill, int pct, Supply s) {
        if (s != Supply.PLENTY || pct <= USUAL || bill <= 0) return 0;
        return (int) Math.round(bill - bill * USUAL / (double) pct);
    }

    /**
     * Is a hand drawn from one trade to another for the pay: the other pays a tenth more at least, wants hands or goods,
     * and the trade it leaves has enough of both (never the last hand of a trade short itself).
     */
    public static boolean drawn(int fromPct, Supply from, int toPct, Supply to) {
        return toPct - fromPct >= 10 && to.wanting() && !from.wanting() && from != Supply.IDLE;
    }

    /**
     * A folk leader's morning look at one trade's pay: short and wanting, up a step (to 120, 130 for a town that leans its
     * way); a glut, down a step (to 90); a thin treasury, down; otherwise back toward the going rate. {@code lean} is how far
     * the town's mind favours the trade, -1 to 1; {@code generous} the leader's own hand, -1 lean, 0 steady, 1 generous.
     */
    public static int aiTarget(int now, Supply s, int treasuryDays, double lean, int generous) {
        int top = 115 + (int) Math.round(15 * Math.max(0, lean)) + generous * 5;
        int floor = 90 - (lean < 0 ? (int) Math.round(10 * -lean) : 0) - (generous < 0 ? 5 : 0);
        if (treasuryDays < 3 && now > floor) return clampPay(now - STEP);
        if (s.wanting()) return now < top && treasuryDays >= 3 ? clampPay(now + STEP) : now;
        if (s == Supply.PLENTY && now > floor) return clampPay(now - STEP);
        int rest = USUAL + (int) Math.round(10 * lean) + generous * 5;
        if (now > rest + 2) return clampPay(now - STEP);
        if (now < rest - 2) return clampPay(now + STEP);
        return now;
    }

    /** The spread of a town's pay: its best paid trade over its worst, points in the hundred. */
    public static int spread(int[] pcts) {
        if (pcts.length == 0) return 0;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int p : pcts) { lo = Math.min(lo, p); hi = Math.max(hi, p); }
        return hi - lo;
    }
}
