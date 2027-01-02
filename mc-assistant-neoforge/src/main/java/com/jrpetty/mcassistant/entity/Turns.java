package com.jrpetty.mcassistant.entity;

/**
 * [0.382.0] A round within a round. The server's tick count starts at nothing whenever a world is loaded; the world's age goes on
 * from where it was. A round kept by the one ({@code getTickCount() % 20 == 13}) that asks for an exact tick of the other
 * ({@code getGameTime() % 1200 == 77}) comes to it in one loaded world in twenty and never in the rest: in every other world,
 * loaded on an odd tick of its age, nobody dug any ground at all, and no load sent by road between two towns came in but in one
 * in a hundred. (TwoClocksTest keeps it so.)
 */
final class Turns {

    private Turns() {}

    /** Is it this round's turn: once in every {@code every} ticks, for something looked at every {@code step} ticks? */
    static boolean now(long age, int every, int step) {
        return Math.floorMod(age, (long) every) < step;
    }
}
