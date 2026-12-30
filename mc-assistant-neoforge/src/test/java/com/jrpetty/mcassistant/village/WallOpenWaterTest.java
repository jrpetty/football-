package com.jrpetty.mcassistant.village;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** [share103] The town wall leaves a lake to be the barrier, and still crosses a river (WallPlan.openWater). */
class WallOpenWaterTest {

    private static int[] side(int dry, int water, int after) {
        int[] k = new int[dry + water + after];
        Arrays.fill(k, dry, dry + water, WallPlan.WATER);
        return k;
    }

    @Test
    void aRiverIsStillBridged() {
        assertNull(WallPlan.openWater(side(30, WallPlan.LAKE - 1, 30), i -> false));
    }

    @Test
    void aLakeIsLeftButForItsShores() {
        int[] k = WallPlan.openWater(side(30, 60, 30), i -> false);
        assertNotNull(k);
        assertEquals(0, k[29]);
        assertEquals(WallPlan.WATER, k[30]);
        assertEquals(WallPlan.WATER, k[34]);
        assertEquals(WallPlan.GULF, k[35]);
        assertEquals(WallPlan.GULF, k[84]);
        assertEquals(WallPlan.WATER, k[85]);
        assertEquals(0, k[90]);
    }

    @Test
    void aGateOutInTheLakeGoesWithIt() {
        int[] k = side(20, 80, 20);
        for (int a = 60 - WallPlan.GATE; a <= 60 + WallPlan.GATE; a++) k[a] = WallPlan.OPENING;
        k = WallPlan.openWater(k, i -> false);
        assertNotNull(k);
        for (int a = 60 - WallPlan.GATE; a <= 60 + WallPlan.GATE; a++) assertEquals(WallPlan.GULF, k[a], "column " + a);
    }

    @Test
    void aLakeToTheEndOfTheSideIsLeftToTheEnd() {
        int[] k = WallPlan.openWater(side(20, 60, 0), i -> false);
        assertNotNull(k);
        assertEquals(WallPlan.WATER, k[24]);
        assertEquals(WallPlan.GULF, k[79]);
    }

    @Test
    void whatIsBuiltAlreadyStays() {
        assertNull(WallPlan.openWater(side(30, 60, 30), i -> i % 2 == 0));
    }
}
