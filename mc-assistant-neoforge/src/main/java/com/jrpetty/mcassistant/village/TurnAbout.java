package com.jrpetty.mcassistant.village;

import java.util.List;
import java.util.function.LongPredicate;

/** [share103] Works seen to a few at a time, turn about, by one hand. */
public final class TurnAbout {

    private TurnAbout() {}

    /**
     * Which of the first few in the list has this turn: turn about, but the one the hand is at, or on its way to, is stayed with while it
     * wants for nothing. (Two houses being renovated were called turn about, half a minute each, and their one hand went to and fro between
     * them: three minutes on its feet from the one to the other, forty blocks apart, and not a block of either done.)
     *
     * @param hand where the hand is called to (as the list has it), or null
     */
    public static int pick(List<Long> list, int few, long turn, Long hand, LongPredicate wantsNothing) {
        int n = Math.min(few, list.size());
        int about = (int) Math.floorMod(turn, (long) n);
        if (hand != null) for (int i = 0; i < n; i++) if (list.get(i).longValue() == hand) return wantsNothing.test(hand) ? i : about;
        return about;
    }
}
