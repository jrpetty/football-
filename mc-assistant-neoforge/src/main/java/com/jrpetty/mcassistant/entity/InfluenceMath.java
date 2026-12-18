package com.jrpetty.mcassistant.entity;

/**
 * [mayor] The sums behind a player's influence in a town (Influence), kept free of the game's classes so the plain unit
 * tests read them as they stand: the caps on each source, the slow decay of what was earned while the player stays
 * away, the penalty for being gone, the thresholds and the words for a score.
 */
public final class InfluenceMath {

    private InfluenceMath() {}

    /** Below this a player is not heard at all: appointed to nothing, its word on a candidate worth nothing. */
    public static final int APPOINT = 20;
    /** A player's endorsement of another counts from here. */
    public static final int ENDORSE = 30;
    /** Standing for the council (and asking the elders, the masters or the town for a seat) from here. */
    public static final int COUNCIL = 35;
    /** Offering the lord one's service as its reeve (a step up, not the seat) from here. */
    public static final int REEVE = 45;
    /** Standing for the town's leader from here ([mayortrust] with the town's trust besides: MayorPath). */
    public static final int LEADER = 60;
    /** A player next in line in a town that does not vote (the lord's reeve, the chapel's warden...) from here: above the leader's. */
    public static final int SUCCEED = 65;

    /** What being next in line needs, kept above whatever the world sets for standing for leader. */
    public static int succeed(int leaderNeeds) {
        return Math.max(SUCCEED, leaderNeeds + 5);
    }

    /**
     * [mayortrust] How many townsfolk must back a nomination: the more of {@code least} and {@code sharePct} in the hundred
     * of the town's grown folk (rounded up), never more than the town has, and one at least where it has anybody.
     */
    public static int backersNeeded(int grown, int least, int sharePct) {
        int share = (int) Math.ceil(Math.max(0, grown) * Math.max(0, sharePct) / 100.0);
        int need = Math.max(least, share);
        return grown <= 0 ? Math.max(0, need) : Math.max(1, Math.min(grown, need));
    }

    /** Days a player may be away before what it earned starts to fade. */
    public static final int GRACE = 2;
    /** What is left each day after the grace: a tenth goes. */
    public static final double DAILY_KEEP = 0.9;
    /** The most being away costs. */
    public static final int ABSENCE_MOST = 15;

    /** A value held between two bounds. */
    public static int clamp(double v, int lo, int hi) {
        return (int) Math.max(lo, Math.min(hi, Math.round(v)));
    }

    /**
     * What earned points are worth now: {@code value} last brought up to date on {@code lastDecay}, the player last seen
     * on {@code seen}. Nothing goes while it is about the town or within the grace; after that a tenth a day.
     */
    public static double decayed(double value, long seen, long lastDecay, long day) {
        if (value <= 0 || day <= lastDecay) return value;
        long from = Math.max(lastDecay, seen + GRACE);
        long days = Math.max(0, day - from);
        return days == 0 ? value : value * Math.pow(DAILY_KEEP, days);
    }

    /** The cost of being away: a point a day past the grace, fifteen at most. 0 for one never seen (it is not away). */
    public static int absence(long seen, long day) {
        if (seen < 0) return 0;
        return (int) Math.max(0, Math.min(ABSENCE_MOST, day - seen - GRACE));
    }

    /** What the town's opinion of a player (its standing score, -100 to 100) is worth: half of it, forty either way. */
    public static int name(int standingScore, int knownBy) {
        return knownBy <= 0 ? 0 : clamp(standingScore * 0.5, -40, 40);
    }

    /** Work: two a day worked, five a business owned (ten at most), one a hand employed (six at most); twenty-two in all. */
    public static int work(int daysWorked, int businesses, int hands) {
        return clamp(daysWorked * 2 + Math.min(10, businesses * 5) + Math.min(6, hands), 0, 22);
    }

    /** One's word: four a promise kept, six off a promise broken; from minus twenty to twelve. */
    public static int word(int kept, int broken) {
        return clamp(kept * 4 - broken * 6, -20, 12);
    }

    /** The words for a score. */
    public static String title(int score) {
        if (score < 0) return "Mistrusted";
        if (score < 10) return "Unknown";
        if (score < APPOINT) return "A known face";
        if (score < 30) return "Listened to";
        if (score < 45) return "A voice in the town";
        if (score < 70) return "A leading citizen";
        return "A pillar of the town";
    }

    /** How far toward the next threshold, 0 to 1, for the page's bar. */
    public static double toward(int score) {
        int[] steps = { 0, APPOINT, COUNCIL, LEADER, 80, 100 };
        for (int i = 1; i < steps.length; i++) {
            if (score < steps[i]) return Math.max(0, (score - steps[i - 1]) / (double) (steps[i] - steps[i - 1]));
        }
        return 1.0;
    }

    /** The next threshold above this score, or -1 past the last. */
    public static int next(int score) {
        for (int t : new int[]{ APPOINT, COUNCIL, LEADER, 80 }) if (score < t) return t;
        return -1;
    }
}
