package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** [services] The arithmetic of the town's services: levels, the daily drift, posts, the tax a shortfall needs, the effects. */
class ServicesMathTest {

    @Test
    void levelIsVotedOverNeedWithDiminishingReturns() {
        assertEquals(0.5, ServicesMath.level(50, 100), 1e-9);
        assertEquals(1.0, ServicesMath.level(100, 100), 1e-9);
        assertEquals(1.1, ServicesMath.level(120, 100), 1e-9);
        assertEquals(1.25, ServicesMath.level(500, 100), 1e-9);
        assertEquals(1.0, ServicesMath.level(0, 0), 1e-9, "nothing to do is done");
        assertEquals(0.0, ServicesMath.level(-5, 100), 1e-9);
    }

    @Test
    void levelsDriftAFifthADay() {
        double l = 1.0;
        for (int i = 0; i < 5; i++) l = ServicesMath.drift(l, 0.0);
        assertTrue(l > 0.3 && l < 0.35, "five days starved: " + l);
        assertEquals(0.5, ServicesMath.drift(0.505, 0.5), 1e-9, "close enough is there");
    }

    @Test
    void postsKeepOneAndNeverExceedWanted() {
        assertEquals(1, ServicesMath.posts(3, 0.0));
        assertEquals(2, ServicesMath.posts(3, 0.6));
        assertEquals(3, ServicesMath.posts(3, 1.25));
        assertEquals(0, ServicesMath.posts(0, 1.0));
    }

    @Test
    void shortfallInTaxPoints() {
        assertEquals(0, ServicesMath.taxPoints(0, 700));
        assertEquals(2, ServicesMath.taxPoints(14, 700));
        assertEquals(3, ServicesMath.taxPoints(15, 700), "rounded up");
        assertEquals(99, ServicesMath.taxPoints(10, 0));
    }

    @Test
    void trendArrows() {
        assertEquals(1, ServicesMath.trend(new int[]{ 500, 600, 700 }));
        assertEquals(-1, ServicesMath.trend(new int[]{ 1000, 800, 640 }));
        assertEquals(0, ServicesMath.trend(new int[]{ 1000, 1010, 1000 }));
        assertEquals(0, ServicesMath.trend(new int[]{ 900 }));
    }

    @Test
    void underfundingCausesTroubleAndFundingRelievesIt() {
        assertTrue(ServicesMath.crimeFactor(0.3, 1, 1) > 1.5, "a starved watch");
        assertTrue(ServicesMath.crimeFactor(1, 0.3, 0.3) > 1.4, "dark streets, thin relief");
        assertTrue(ServicesMath.crimeFactor(1.25, 1, 1) < 1.0, "a full watch");
        assertTrue(ServicesMath.illLength(0.2) > 1.4 && ServicesMath.illLength(1.25) < 1.0, "illness length");
        assertTrue(ServicesMath.spreadFactor(0.1) > 2 * ServicesMath.spreadFactor(1.25) - 0.1, "less catching when health is paid for");
        assertTrue(ServicesMath.catchChance(0, 5) == 0 && ServicesMath.catchChance(1, 1) > 0.6 && ServicesMath.catchChance(1, 1) < 0.65);
    }
}
