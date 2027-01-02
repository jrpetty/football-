package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CourierLoadTest {

    /** Before a day has been measured, one to every five workers out on plots, as it always was. */
    @Test
    void unmeasured() {
        assertEquals(30, CourierLoad.hands(-1, 150));
        assertEquals(1, CourierLoad.hands(-1, 0));
        assertEquals(1, CourierLoad.hands(-1, 4));
    }

    /** Thirty-two couriers with four or five loads among them at any time: a dozen is plenty. */
    @Test
    void aQuietTown() {
        double wanted = CourierLoad.wanted(50, 50 * 5, 50 * 21, 50 * 32);
        assertTrue(wanted > 7 && wanted < 10, "wanted " + wanted);
        assertEquals(10, CourierLoad.hands(wanted, 150));
    }

    /** A backlog calls for more, never past one in five; an idle day never leaves it with none. */
    @Test
    void theEnds() {
        assertEquals(30, CourierLoad.hands(CourierLoad.wanted(50, 50 * 60, 50 * 20, 50 * 30), 150));
        assertEquals(10, CourierLoad.hands(0, 150));
        assertEquals(1, CourierLoad.hands(0, 6));
        assertTrue(CourierLoad.wanted(0, 0, 0, 0) < 0, "nothing looked at");
        assertTrue(CourierLoad.wanted(10, 100, 0, 100) < 30, "nobody at work is not a call for everybody");
    }
}
