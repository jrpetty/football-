package com.jrpetty.mcassistant.entity;

/**
 * [glue5] The arithmetic of a household's nerve (Confidence), apart from the world: where its reasons put it, the morning's
 * step toward them, and what it spends at it. Confidence reckons the live town with it, and the treasurer's model
 * (TownModel) its copy of the town, so a forecast's shoppers hold back as the town's own do.
 */
public final class ConfidenceMath {

    private ConfidenceMath() {}

    /** Where a folk with no reason either way sits; the line under which it starts holding back. */
    public static final double SETTLED = 56, WARY = 52;
    /** A morning's move toward its reasons. */
    public static final double PACE = 0.35;
    /** Out of work; at a firm that is struggling: what each does to where its reasons put it. */
    public static final double OUT_OF_WORK = -20, STRUGGLING = -6;
    /** Of a household's spending, the share it can do without (the treats, the meals out, the luxuries, the fashion). */
    public static final double HOLDABLE = 0.4;
    /** How soon the kinds it can do without are given up, on the whole (Confidence.Spend's senses, averaged). */
    public static final double MEAN_SENSE = (0.8 + 1.0 + 0.9 + 1.1 + 1.4 + 1.4 + 1.2) / 7.0;

    /** Its means: days of living put by, a fortnight's worth steadying it, nothing put by not. */
    public static double meansPart(double daysOfLiving) {
        return Math.max(-12, Math.min(12, (daysOfLiving - 6) * 1.2));
    }

    /** What it owes, in days of living. */
    public static double debtPart(double owedDays) {
        return owedDays <= 0 ? 0 : -Math.min(12, owedDays * 2);
    }

    /** Wages against prices (+0.05: wages five in the hundred ahead). */
    public static double pricesPart(double realWage) {
        return Math.max(-10, Math.min(8, realWage * 60));
    }

    /** The times as the crier tells them, and the week's lay-offs it heard of. */
    public static double timesPart(double told, int othersLaidOff) {
        return told - Math.min(8, othersLaidOff * 1.5);
    }

    public static double naturePart(boolean cheerful, boolean grumpy, boolean wellOff) {
        return (cheerful ? 5 : 0) - (grumpy ? 5 : 0) + (wellOff ? 4 : 0);
    }

    /** Where its reasons put it, all told: the settled figure moved by each, five to ninety-five. */
    public static double target(double work, double means, double debt, double prices, double times, double nature) {
        return Math.max(5, Math.min(95, SETTLED + work + means + debt + prices + times + nature));
    }

    /** A morning's move toward its reasons. */
    public static double step(double was, double target) {
        return Math.max(0, Math.min(100, was + PACE * (target - was)));
    }

    /**
     * Of what it would spend on a usual day, the share it does at this nerve: the chance of holding back each kind
     * (Confidence.holdsBack, the kinds' senses averaged, the well off half as often) on the part it can do without; a sure
     * folk's readier spending (Confidence.more) likewise.
     */
    public static double spendShare(double conf, boolean wellOff) {
        double held = Math.max(0, Math.min(90, (WARY - conf) * 2.0 * MEAN_SENSE * (wellOff ? 0.5 : 1))) / 100.0;
        double more = conf < 70 ? 0 : (conf - 65) * MEAN_SENSE / 100.0;
        return 1 - HOLDABLE * held + HOLDABLE * more;
    }
}
