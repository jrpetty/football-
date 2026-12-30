package com.jrpetty.mcassistant.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.jrpetty.mcassistant.village.TurnAbout;

/** [share103] The town's renovation keeps to the house its hand is at: two called turn about, and it reached neither. */
class RenovationTurnTest {

    private static final long A = 11L, B = 22L, C = 33L;
    private static final List<Long> Q = List.of(A, B, C);

    @Test
    void turnAboutWithNobodyAtIt() {
        assertEquals(0, TurnAbout.pick(Q, 2, 0, null, x -> true));
        assertEquals(1, TurnAbout.pick(Q, 2, 1, null, x -> true));
        assertEquals(0, TurnAbout.pick(Q, 2, 2, null, x -> true));
        assertEquals(0, TurnAbout.pick(List.of(A), 2, 7, null, x -> true));
    }

    @Test
    void theHandsOwnHouseWhileItWantsForNothing() {
        assertEquals(0, TurnAbout.pick(Q, 2, 1, A, x -> true), "still the one it is on its way to");
        assertEquals(1, TurnAbout.pick(Q, 2, 0, B, x -> true));
    }

    @Test
    void theOtherWhileItWaitsOnTheStores() {
        assertEquals(1, TurnAbout.pick(Q, 2, 1, A, x -> x != A));
        assertEquals(0, TurnAbout.pick(Q, 2, 0, A, x -> x != A), "its turn comes round, to ask the stores again");
    }

    @Test
    void oneNotAmongTheFirstFewIsLeft() {
        assertEquals(0, TurnAbout.pick(Q, 2, 0, C, x -> true));
    }
}
