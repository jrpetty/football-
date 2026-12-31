package com.jrpetty.mcassistant.entity;

/**
 * [services] The arithmetic of the town's services, apart from the world so it can be tested on its own (Appropriations):
 * a service level from what was voted against what is needed, the fifth-a-day drift toward it, the funded posts, and what
 * a shortfall would cost in tax.
 */
public final class ServicesMath {

    private ServicesMath() {}

    /** The most a department's level reaches, however much is voted it. */
    public static final double MOST = 1.25;

    /**
     * The level bought: voted ÷ needed, up to 1 as it comes; above 1 at half the rate (a second lamplighter lights no more
     * lamps than the first), never over {@link #MOST}. A department with nothing to do is at 1 whatever it is voted.
     */
    public static double level(double voted, double need) {
        if (need <= 0) return 1.0;
        double r = Math.max(0, voted) / need;
        return r <= 1 ? r : Math.min(MOST, 1 + (r - 1) * 0.5);
    }

    /** A fifth of the way a day: nothing collapses overnight, and nothing is mended overnight either. */
    public static double drift(double now, double target) {
        double d = (target - now) / 5.0;
        if (Math.abs(target - now) < 0.01) return target;
        return now + d;
    }

    /** The posts a level pays for out of so many wanted: at least one where any are wanted (the town keeps its one). */
    public static int posts(int wanted, double level) {
        if (wanted <= 0) return 0;
        return Math.max(1, Math.min(wanted, (int) Math.round(wanted * Math.min(1.0, level))));
    }

    /**
     * What a weekly shortfall would take in the share of wages, in the hundred: {@code short} coins a week over a weekly
     * wage bill of {@code wages}. Nought for no shortfall; rounded up.
     */
    public static int taxPoints(int shortWeek, int wagesWeek) {
        if (shortWeek <= 0) return 0;
        if (wagesWeek <= 0) return 99;
        return (int) Math.ceil(shortWeek * 100.0 / wagesWeek);
    }

    /** The trend over a run of levels (oldest first, in thousandths): 1 rising, -1 falling, 0 steady. */
    public static int trend(int[] hist) {
        int n = 0;
        for (int h : hist) if (h > 0) n++;
        if (n < 2) return 0;
        int first = -1, last = -1;
        for (int h : hist) if (h > 0) { if (first < 0) first = h; last = h; }
        int d = last - first;
        return d >= 40 ? 1 : d <= -40 ? -1 : 0;
    }

    /** A chance a day of catching an illness from so much contact (each sick contact weighed), as one minus e to the minus. */
    public static double catchChance(double exposure, double scale) {
        if (exposure <= 0 || scale <= 0) return 0;
        return 1 - Math.exp(-exposure * scale);
    }

    /**
     * [grippe428] What the sick at one place (a trade, the tavern, a well) come to for one of the folk who goes there: each weighed as
     * ever, but it meets only so many of them in a day. A bench of six meets everybody at it; a miner among sixty-seven works beside a
     * few. (Every one of them was counted, so a town of three hundred had two hundred and sixty down with it on the second morning.)
     */
    public static double contact(double weight, int sick, int there, int meets) {
        if (sick <= 0 || weight <= 0) return 0;
        return weight * sick * Math.min(1.0, meets / (double) Math.max(1, there));
    }

    /**
     * [grippe428] Does one take this winter's sickness at all? In a hamlet anybody may; the bigger the town, the more of it have had
     * the like before and shake it off, down to half of them in a city. Told by the folk and the winter, so it is not thrown for twice.
     */
    public static boolean takes(long folk, int year, int count) {
        double share = takesShare(count);
        long h = (folk ^ year * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 31;
        return Math.floorMod(h, 1000) < share * 1000;
    }

    static double takesShare(int count) {
        return Math.max(0.5, Math.min(1.0, 1.0 - (count - 20) / 120.0));
    }

    /** How crime runs against the services (Misdeeds): a starved watch, dark streets, a poor relief; a full watch helps. */
    public static double crimeFactor(double watch, double streets, double relief) {
        double f = watch < 1 ? 1 + (1 - watch) * 0.8 : 1 - (watch - 1) * 0.4;
        if (streets < 1) f *= 1 + (1 - streets) * 0.3;
        if (relief < 1) f *= 1 + (1 - relief) * 0.5;
        return Math.max(0.5, f);
    }

    /** An illness's length against the health level: half as long again starved, a fifth off at the most when flush. */
    public static double illLength(double health) {
        return health < 1 ? 1 + (1 - health) * 0.6 : Math.max(0.8, 1 - (health - 1) * 0.8);
    }

    /**
     * [glue5] What the services as a whole do to the town's contentment, in points: a starved one (under six tenths of its
     * need) two off each, eight at the most; four or more well kept, two on. Departments with nothing to do are passed
     * over. Appropriations.contentment and the treasurer's model (TownModel) both reckon it here.
     */
    public static int contentPoints(double[] levels, boolean[] needed) {
        int starved = 0, full = 0;
        for (int i = 0; i < levels.length; i++) {
            if (!needed[i]) continue;
            if (levels[i] < 0.6) starved++;
            else if (levels[i] >= 0.95) full++;
        }
        return starved > 0 ? -Math.min(8, starved * 2) : full >= 4 ? 2 : 0;
    }

    /**
     * [glue5] The watch's hold on the town, 0.3 to 1.25 (the evasion and the slips, PolicyMath.evasion): its funded level,
     * and its pay against the going rate. Policies.watchLevel live and TownModel.watchNow both read it.
     */
    public static double watchHold(double watchLevel, int payPct) {
        return Math.max(0.3, Math.min(MOST, watchLevel + (payPct - 100) / 200.0));
    }

    /** [glue5] Of the contacts an illness passes by, the share left with sick pay (the sick kept off the bench), the school shut
     *  (no classroom) and the tavern shut (no fireside), as the treasurer's model reckons them: a sixth, a tenth, a tenth. */
    public static double policySpread(int sickPay, int shutSchool, int shutTavern) {
        return (sickPay > 0 ? 0.85 : 1) * (shutSchool > 0 ? 0.9 : 1) * (shutTavern > 0 ? 0.9 : 1);
    }

    /** How easily an illness passes, against the health level (healers' visits, remedies, the sick sent home). */
    public static double spreadFactor(double health) {
        return Math.max(0.55, Math.min(1.35, 1.35 - 0.6 * health));
    }
}
