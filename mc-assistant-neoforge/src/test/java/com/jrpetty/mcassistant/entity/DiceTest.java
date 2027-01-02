package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** [0.384.0] The day's dice: the same all day, a fresh throw the next, and as often as they say for every pair of towns. */
class DiceTest {
    @Test
    void theSameAllDay() {
        UUID who = new UUID(7L, 11L);
        assertEquals(Dice.of(who, 40L).nextDouble(), Dice.of(who, 40L).nextDouble());
    }

    @Test
    void oneChanceInTenIsOneDayInTen() {
        for (int pair = 0; pair < 40; pair++) {
            int hits = 0, runs = 0;
            boolean was = false;
            for (long day = 0; day < 1000; day++) {
                boolean hit = Dice.of(("pair" + pair).hashCode(), day).nextDouble() < 0.1;
                if (hit) hits++;
                if (hit && was) runs++;
                was = hit;
            }
            assertTrue(hits > 60 && hits < 145, "pair " + pair + ": " + hits + " days in a thousand");
            assertTrue(runs < 30, "pair " + pair + ": " + runs + " days running");
        }
    }
}
