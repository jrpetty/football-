package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [diplomacy] The talk at the negotiating table (ParleyLines), checked without a world: every beat has six ways or more of
 * being said by every kind of leader; a short talk never says the same line twice; the blanks are all filled; and no line
 * is shouted.
 */
class ParleyLinesTest {

    static final String[] VARS = { "me", "Oakridge", "them", "Stonebrook", "you", "Thane Steve", "kind", "a defensive pact", "third", "Ashford",
        "amount", "40", "topic", "harvest", "why", "the terms ask too much" };

    @Test
    void everyBeatHasSixWaysForEveryLeader() {
        for (ParleyLines.Beat b : ParleyLines.Beat.values()) {
            for (ParleyLines.Character c : ParleyLines.Character.values()) {
                assertTrue(ParleyLines.variants(b, c) >= 6, b + " for a " + c + " leader has only " + ParleyLines.variants(b, c));
            }
        }
    }

    @Test
    void theCommonBeatsHaveFarMore() {
        for (ParleyLines.Beat b : List.of(ParleyLines.Beat.OPENING, ParleyLines.Beat.ACCEPT, ParleyLines.Beat.REFUSE, ParleyLines.Beat.SMALL_TALK)) {
            for (ParleyLines.Character c : ParleyLines.Character.values()) {
                assertTrue(ParleyLines.variants(b, c) >= 8, b + " for " + c + ": " + ParleyLines.variants(b, c));
            }
        }
    }

    @Test
    void aShortTalkNeverRepeatsItself() {
        for (ParleyLines.Character c : ParleyLines.Character.values()) {
            for (long seed = 0; seed < 20; seed++) {
                Random r = new Random(seed);
                Set<String> used = new HashSet<>(), said = new HashSet<>();
                for (ParleyLines.Beat b : ParleyLines.Beat.values()) {
                    for (int i = 0; i < 6; i++) {
                        String s = ParleyLines.line(b, c, r, used, VARS);
                        assertTrue(said.add(b + "|" + s), "said twice in one talk: " + b + " for " + c + ": " + s);
                    }
                }
            }
        }
    }

    @Test
    void theBlanksAreFilledAndNothingIsShouted() {
        Random r = new Random(1);
        for (ParleyLines.Beat b : ParleyLines.Beat.values()) {
            for (ParleyLines.Character c : ParleyLines.Character.values()) {
                for (String raw : ParleyLines.pool(b, c)) {
                    String s = ParleyLines.fill(raw, VARS);
                    assertFalse(s.contains("{") || s.contains("}"), "a blank left in " + b + ": " + raw);
                    assertFalse(s.contains("!!") || s.matches(".*\\b[A-Z]{5,}\\b.*"), "shouted: " + raw);
                    assertFalse(s.isBlank());
                }
            }
        }
        Set<String> used = new HashSet<>();
        String a = ParleyLines.line(ParleyLines.Beat.ACCEPT, ParleyLines.Character.GREEDY, r, used, VARS);
        assertEquals(1, used.size());
        assertFalse(a.isEmpty());
    }
}
