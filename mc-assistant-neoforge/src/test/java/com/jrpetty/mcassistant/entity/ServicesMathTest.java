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

    /** [grippe428] The winter sickness let loose in towns of twelve, sixty and three hundred: a hamlet may all go down with it together, but a city has a
     *  wave of it, a few weeks' worth, and never the most of its folk in bed the same morning. */
    @Test
    void grippeRunsItsCourse() {
        for (int n : new int[]{ 12, 60, 150, 300 }) {
            double worst = 0, had = 0;
            int runs = 40;
            for (int run = 0; run < runs; run++) {
                java.util.Random r = new java.util.Random(run * 131L + n);
                int[] left = new int[n], trade = new int[n];
                long[] id = new long[n];
                boolean[] ever = new boolean[n], bed = new boolean[n];
                int[] at = new int[9];
                for (int i = 0; i < n; i++) { trade[i] = Math.min(8, (int) Math.abs(r.nextGaussian() * 3)); at[trade[i]]++; id[i] = r.nextLong(); }
                left[0] = 3; ever[0] = true;
                int peak = 1;
                for (int day = 0; day < 40; day++) {
                    int about = 0, sick = 0;
                    int[] by = new int[9];
                    for (int i = 0; i < n; i++) if (left[i] > 0) { sick++; if (!bed[i]) { about++; by[trade[i]]++; } }
                    peak = Math.max(peak, sick);
                    boolean[] now = new boolean[n];
                    for (int i = 0; i < n; i++) {
                        if (ever[i] || !ServicesMath.takes(id[i], 3, n)) continue;
                        double x = 0;
                        for (int k = i / 3 * 3; k < Math.min(n, i / 3 * 3 + 3); k++) if (left[k] > 0) x += 0.35;
                        x += ServicesMath.contact(0.08, by[trade[i]], at[trade[i]], 5) + ServicesMath.contact(0.05, about, n, 8)
                            + ServicesMath.contact(0.04, sick, n, 8) + ServicesMath.contact(0.008, about, n, 30);
                        if (r.nextDouble() < ServicesMath.catchChance(x, 0.9)) now[i] = true;
                    }
                    for (int i = 0; i < n; i++) {
                        if (left[i] > 0) left[i]--;
                        bed[i] = false;
                        if (now[i]) { left[i] = 2 + r.nextInt(3); ever[i] = true; bed[i] = true; }
                    }
                }
                int all = 0;
                for (boolean b : ever) if (b) all++;
                worst = Math.max(worst, peak / (double) n);
                had += all / (double) n / runs;
            }
            System.out.println("[grippe428] a town of " + n + ": " + Math.round(had * 100) + "% had it, at worst " + Math.round(worst * 100) + "% of a morning");
            if (n >= 150) assertTrue(worst <= 0.3, "a town of " + n + " with " + worst + " of it down at once");
            if (n == 60) assertTrue(worst <= 0.5, "a town of sixty with " + worst + " of it down at once");
            if (n >= 150) assertTrue(had >= 0.05, "and yet it goes round: " + had);
        }
    }
}
