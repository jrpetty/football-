package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.AssistantConfig;

/**
 * [growth5] The pace a town grows at (villageGrowthSpeed): the clocks of courting and births, and the gap between one
 * party of newcomers and the next, divided by it. Whether anybody comes or is born at all is for food, work and room to
 * say (Settlers.draw, VillageFolkEntity.raisedAChild); this is only how soon.
 */
public final class GrowthPace {

    private GrowthPace() {}

    private static double forTests = -1;

    /** Tests: the pace as if configured so (-1: the config's). */
    public static void speedForTests(double s) {
        forTests = s;
    }

    /** The configured pace, 1.0 the old one. */
    public static double speed() {
        double s = forTests > 0 ? forTests : AssistantConfig.villageGrowthSpeed();
        return Math.max(0.25, Math.min(10.0, s));
    }

    /** A clock of so many ticks at the old pace, at this one (never under a tenth of it, nor under a second). */
    public static int ticks(int usual) {
        return (int) Math.max(20, Math.max(usual / 10.0, usual / speed()));
    }

    public static long ticks(long usual) {
        return (long) Math.max(20, Math.max(usual / 10.0, usual / speed()));
    }
}
