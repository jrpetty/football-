package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [econ7] The sums of a town's wages paid out of what it takes in, and a made thing's cost floor.
 */
class PayMathTest {

    // ------------------------------------------------------------------ the cost floor

    @Test
    void scarcityIsCountedOnceInTheCostFloor() {
        // Bread worth 2.0 (its dear wheat in it), indexed 1.5 (half again for its own scarcity): the floor is the worth, not
        // the worth half again (it was 3.0).
        assertEquals(2.0, PayMath.costFloor(1.5, 2.0, 1.5, 0.8), 1e-9);
        // Scarce enough that the indexed price is over the worth: the indexed price.
        assertEquals(3.0, PayMath.costFloor(3.0, 2.0, 3.0, 0.8), 1e-9);
    }

    @Test
    void aGlutTakesTheFloorDownAFifthAtMost() {
        assertEquals(1.6, PayMath.costFloor(0.5, 2.0, 0.5, 0.8), 1e-9);
        assertEquals(1.8, PayMath.costFloor(0.9, 2.0, 0.9, 0.8), 1e-9);
        assertEquals(0.7, PayMath.costFloor(0.7, 0, 1.4, 0.8), 1e-9);    // not a made thing: its indexed price
    }

    // ------------------------------------------------------------------ the budget

    @Test
    void theBudgetIsTheTakingsShareAndASeventhOfTheReserveNeverMoreThanHeld() {
        assertEquals(0, PayMath.budget(-1, 0, 0.85, 7));
        assertEquals(2, PayMath.budget(-1, 14, 0.85, 7));                  // no takings yet: a seventh of 14
        assertEquals(10, PayMath.budget(10, 14, 0.85, 7));                 // 8.5 + 2
        assertEquals(5, PayMath.budget(100, 5, 0.85, 7));                  // never more than it holds
        assertEquals(1, PayMath.budget(-20, 7, 0.85, 7));                  // a treasury losing coin: the reserve's part only
    }

    @Test
    void theTakingsAreSmoothed() {
        assertEquals(12, PayMath.smooth(-1, 12, 0.3), 1e-9);
        assertEquals(13, PayMath.smooth(10, 20, 0.3), 1e-9);
        assertEquals(7, PayMath.smooth(10, 0, 0.3), 1e-9);
    }

    // ------------------------------------------------------------------ the posts

    @Test
    void postsAreWholeWagesInOrderAndNobodyIsPaidShort() {
        int[] wages = { 5, 5, 4, 6, 3 };
        int[] order = { 0, 1, 2, 3, 4 };
        boolean[] paid = PayMath.posts(wages, order, 12);
        // 5 + 5 = 10; the 4 does not fit in 2, nor the 6; the 3 does not fit either.
        assertArrayEquals(new boolean[]{ true, true, false, false, false }, paid);
        paid = PayMath.posts(wages, order, 13);
        assertArrayEquals(new boolean[]{ true, true, false, false, true }, paid);   // a smaller wage further down still fits
        int sum = 0;
        for (int i = 0; i < wages.length; i++) if (paid[i]) sum += wages[i];
        assertTrue(sum <= 13, "never more than the budget");
    }

    @Test
    void moreCoinComingInBuysMorePosts() {
        int[] wages = { 4, 4, 4, 4, 4, 4, 4, 4 };
        int[] order = { 0, 1, 2, 3, 4, 5, 6, 7 };
        int lean = count(PayMath.posts(wages, order, PayMath.budget(2, 14, 0.85, 7)));
        int better = count(PayMath.posts(wages, order, PayMath.budget(20, 40, 0.85, 7)));
        assertEquals(0, lean);
        assertTrue(better > lean, "more coming in, more paid posts: " + better);
        assertEquals(0, count(PayMath.posts(wages, order, 0)));
    }

    private static int count(boolean[] b) {
        int n = 0;
        for (boolean x : b) if (x) n++;
        return n;
    }
}
