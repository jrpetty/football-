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

    // ------------------------------------------------------------------ [crimefix] P1, P2

    private static final String[] KINDS = {"SHOPLIFTING", "PICKPOCKET", "BURGLARY", "VANDALISM", "FRAUD", "ASSAULT", "MURDER",
        "STORES", "POACHING", "FORGERY", "SMUGGLING"};
    private static final String[] GOODS = {"", "a bread", "3 bread", "a window", "a lamp", "a fence", "an apple", "2 coins", "nothing much",
        "4 iron ingots", "a sheep", "things", "goods", "property", "something broken"};

    @Test
    @DisplayName("a victim's report: no doubled articles, no placeholder left, no sentence begun in lower case, and never its own name")
    void victimGrammar() {
        java.util.regex.Pattern doubled = java.util.regex.Pattern.compile("(?i)\\b(a|an|the|my|some)\\s+(a|an|the|my|some)\\b");
        java.util.regex.Pattern lowStart = java.util.regex.Pattern.compile("(^|[.!?] )[a-z]");
        int checked = 0;
        for (String kind : KINDS) {
            for (String goods : GOODS) {
                for (int coins : new int[]{0, 1, 5}) {
                    String thing = ReportLines.thing(kind, goods, coins);
                    assertFalse(thing.isBlank(), kind + "/" + goods + ": no thing");
                    for (String line : ReportLines.victimPool(kind)) {
                        // Everything a report could be handed, the summary with the victim's name in it too: none of it may show.
                        String said = Lines.fill(line, "thing", thing, "place", "the well", "what", "A window smashed, Bree's", "victim", "Bree", "name", "Bree");
                        assertFalse(said.contains("{") || said.contains("}"), kind + ": a placeholder left: " + said);
                        assertFalse(doubled.matcher(said).find(), kind + "/" + goods + ": doubled article: " + said);
                        assertFalse(lowStart.matcher(said).find(), kind + "/" + goods + ": a sentence begun in lower case: " + said);
                        assertFalse(said.contains("Bree"), kind + ": the victim names itself: " + said);
                        assertFalse(said.contains("..") && !said.contains("..."), kind + ": a doubled stop: " + said);
                        checked++;
                    }
                }
            }
        }
        assertTrue(checked > 1000, "checked " + checked);
        assertTrue(ReportLines.thing("VANDALISM", "a window", 0).equals("my window"), ReportLines.thing("VANDALISM", "a window", 0));
        assertTrue(ReportLines.thing("SHOPLIFTING", "a bread", 0).equals("a loaf of bread"), ReportLines.thing("SHOPLIFTING", "a bread", 0));
        assertTrue(ReportLines.thing("PICKPOCKET", "", 3).equals("3 coins"), ReportLines.thing("PICKPOCKET", "", 3));
    }

    @Test
    @DisplayName("a child only speaks of somebody lying down after an assault or a body")
    void childByKind() {
        for (String kind : KINDS) {
            boolean hurt = kind.equals("MURDER") || kind.equals("ASSAULT");
            String[] pool = ReportLines.childPool(kind);
            assertTrue(pool.length >= 6, kind + " child lines: " + pool.length);
            for (String l : pool) {
                String low = l.toLowerCase(Locale.ROOT);
                if (!hurt) assertFalse(low.contains("lying") || low.contains("won't get up") || low.contains("hurt") || low.contains("scary"),
                    kind + ": a child speaks of a body for a theft: " + l);
                assertFalse(l.contains("{what}") || l.contains("{victim}"), "a child gives no detail: " + l);
            }
        }
    }
}
