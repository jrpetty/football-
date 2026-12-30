package com.jrpetty.mcassistant.net;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** [wire111] Whatever is handed to a packet comes out no longer than the packet takes. */
class WireTest {

    @Test
    void neverLongerThanItMayBe() {
        String words = "a bridge builder of some renown and twice the mayor ".repeat(60), solid = "x".repeat(5000), lines = "Trade|baker, level nine\n".repeat(200), odd = "\uD83D\uDE00".repeat(300);
        for (String s : new String[]{ words, solid, lines, odd, "", "short" }) for (int most = 0; most < 400; most++) assertTrue(Wire.fit(s, most).length() <= most, most + " of " + s.length());
        assertEquals("", Wire.fit(null, 10));
        assertEquals("short", Wire.fit("short", 5));
    }

    @Test
    void cutWhereItReads() {
        assertEquals("Trade|baker\nHome|Mill Lane", Wire.fit("Trade|baker\nHome|Mill Lane\nMood|cheerful, all told", 34));
        assertEquals("the mayor of…", Wire.fit("the mayor of Kingsbank and all its lands", 15));
        String faces = Wire.fit("\uD83D\uDE00".repeat(20), 10);
        assertTrue(Character.isLowSurrogate(faces.charAt(faces.length() - 2)), "a whole face before the dots");
    }
}
