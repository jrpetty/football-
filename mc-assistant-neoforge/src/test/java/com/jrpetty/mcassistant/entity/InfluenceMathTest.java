package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** [mayor] The sums behind a player's influence (InfluenceMath): the caps, the fading while away, the thresholds. */
class InfluenceMathTest {

    @Test
    void thresholdsClimb() {
        assertTrue(InfluenceMath.APPOINT < InfluenceMath.COUNCIL && InfluenceMath.COUNCIL < InfluenceMath.LEADER && InfluenceMath.LEADER < InfluenceMath.SUCCEED);
        assertEquals(InfluenceMath.COUNCIL, InfluenceMath.next(InfluenceMath.APPOINT));
        assertEquals("A leading citizen", InfluenceMath.title(50));
        assertEquals("Mistrusted", InfluenceMath.title(-3));
        assertEquals(-1, InfluenceMath.next(200));
        // [mayortrust] Leader above the council, and next in line above the leader whatever the world sets.
        assertEquals(60, InfluenceMath.LEADER);
        assertEquals(35, InfluenceMath.COUNCIL);
        assertEquals(InfluenceMath.SUCCEED, InfluenceMath.succeed(InfluenceMath.LEADER));
        assertTrue(InfluenceMath.succeed(90) > 90);
    }

    @Test
    void backersAreFiveOrAFifth() {
        assertEquals(5, InfluenceMath.backersNeeded(12, 5, 20));      // a fifth of twelve is three: five
        assertEquals(6, InfluenceMath.backersNeeded(30, 5, 20));      // a fifth of thirty is six
        assertEquals(9, InfluenceMath.backersNeeded(41, 5, 20));      // rounded up
        assertEquals(3, InfluenceMath.backersNeeded(3, 5, 20));       // never more than the town has
        assertEquals(1, InfluenceMath.backersNeeded(4, 0, 0));        // one at least
        assertEquals(5, InfluenceMath.backersNeeded(0, 5, 20));
    }

    @Test
    void nothingFadesWithinTheGrace() {
        assertEquals(10.0, InfluenceMath.decayed(10, 5, 5, 5 + InfluenceMath.GRACE), 1e-9);
        assertEquals(9.0, InfluenceMath.decayed(10, 5, 5, 5 + InfluenceMath.GRACE + 1), 1e-9);
        // Faded once already up to day 9: only the days since are taken.
        double once = InfluenceMath.decayed(10, 0, 0, 9);
        assertEquals(InfluenceMath.decayed(10, 0, 0, 12), InfluenceMath.decayed(once, 0, 9, 12), 1e-9);
    }

    @Test
    void absenceCostsAPointADayToFifteen() {
        assertEquals(0, InfluenceMath.absence(-1, 100));
        assertEquals(0, InfluenceMath.absence(10, 12));
        assertEquals(5, InfluenceMath.absence(10, 17));
        assertEquals(InfluenceMath.ABSENCE_MOST, InfluenceMath.absence(0, 200));
    }

    @Test
    void sourcesAreCapped() {
        assertEquals(40, InfluenceMath.name(100, 5));
        assertEquals(-40, InfluenceMath.name(-100, 5));
        assertEquals(0, InfluenceMath.name(60, 0));
        assertEquals(22, InfluenceMath.work(30, 5, 20));
        assertEquals(8, InfluenceMath.work(4, 0, 0));
        assertEquals(12, InfluenceMath.word(9, 0));
        assertEquals(-20, InfluenceMath.word(0, 9));
    }
}
