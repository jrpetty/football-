package com.jrpetty.mcassistant.detective;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** [reporting] What folk say when they report a crime: six ways or more each, every one its own, nothing grim. */
class ReportLinesTest {

    private static final String[] GRIM = {"blood", "gore", "guts", "suicide", "kill myself", "hang myself", "corpse", "stab", "slit"};

    @Test
    @DisplayName("every line set has six or more lines, all different, none empty, nothing gory or self-harming")
    void sixWaysEach() throws IllegalAccessException {
        int sets = 0;
        for (Field f : ReportLines.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != String[].class) continue;
            String[] lines = (String[]) f.get(null);
            sets++;
            assertTrue(lines.length >= 6, f.getName() + " has " + lines.length + " lines");
            Set<String> seen = new HashSet<>();
            for (String l : lines) {
                assertFalse(l == null || l.isBlank(), f.getName() + " has an empty line");
                assertTrue(seen.add(l), f.getName() + " repeats \"" + l + "\"");
                assertTrue(l.length() <= 170, f.getName() + ": too long for a bubble: " + l);
                String low = l.toLowerCase(Locale.ROOT);
                for (String g : GRIM) assertFalse(low.matches("(?s).*\\b" + g + "\\b.*"), f.getName() + " says \"" + g + "\": " + l);
            }
        }
        assertTrue(sets >= 25, "the sets are all there: " + sets);
    }

    @Test
    @DisplayName("a child never says how, and the finder never says who")
    void childAndFinder() {
        for (String l : ReportLines.CHILD) assertFalse(l.contains("{victim}") || l.contains("{what}"), "a child gives no detail: " + l);
        for (String l : ReportLines.CHILD_SAW) assertFalse(l.contains("{"), "a child asked gives no detail: " + l);
        for (String l : ReportLines.FINDER_SAW) assertTrue(l.contains("{victim}") || l.contains("{place}") || l.contains("{hour}"), "the finder says what it found: " + l);
        String filled = Lines.fill(ReportLines.FINDER[0], "victim", "Bree", "place", "the well");
        assertFalse(filled.contains("{"), "filled: " + filled);
    }
}
