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
