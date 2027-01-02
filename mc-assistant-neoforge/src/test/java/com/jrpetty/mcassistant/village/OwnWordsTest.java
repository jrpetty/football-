package com.jrpetty.mcassistant.village;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** [alike107] Each folk's own words: the same few it leans to, nobody's the same, and the lines themselves as they should be. */
class OwnWordsTest {

    private static long self(int i) {
        UUID id = new UUID(new Random(i * 7919L).nextLong(), new Random(i * 104729L).nextLong());
        return id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 23);
    }

    @Test
    void leansToItsOwn() {
        String[] lines = FolkLines.of("do.WOOD");
        int[] favourite = new int[lines.length];
        double share = 0;
        Random dice = new Random(5);
        for (int f = 0; f < 200; f++) {
            int[] n = new int[lines.length];
            for (int i = 0; i < 300; i++) n[OwnWords.choose(self(f), 0, lines, new int[0], new int[0], dice.nextDouble())]++;
            int best = 0;
            for (int i = 1; i < n.length; i++) if (n[i] > n[best]) best = i;
            favourite[best]++;
            int[] by = n.clone();
            Arrays.sort(by);
            share += (by[by.length - 1] + by[by.length - 2] + by[by.length - 3]) / 300.0;
        }
        share /= 200;
        assertTrue(share > 0.6 && share < 0.98, "three of its lines are most of what it says of its work: " + share);
        for (int i = 0; i < favourite.length; i++) assertTrue(favourite[i] >= 6, "every line is somebody's own: " + Arrays.toString(favourite));
    }

    @Test
    void notTheSameTwiceRunning() {
        String[] lines = FolkLines.of("hi");
        Random dice = new Random(9);
        int again = 0, heard = 0;
        for (int f = 0; f < 60; f++) {
            int last = -1;
            for (int i = 0; i < 50; i++) {
                int[] own = last < 0 ? new int[0] : new int[]{ OwnWords.key(lines[last]) };
                int k = OwnWords.choose(self(f), 0, lines, own, new int[0], dice.nextDouble());
                if (k == last) again++;
                last = k;
                int echo = OwnWords.choose(self(f + 500), 0, lines, new int[0], new int[]{ OwnWords.key(lines[k]) }, dice.nextDouble());
                if (echo == k) heard++;
            }
        }
        assertTrue(again < 75, "hardly ever the same line twice running: " + again + " of 3000");
        assertTrue(heard < 210, "nor the one somebody has just said: " + heard + " of 3000");
    }

    @Test
    void natureTells() {
        String[] lines = { "Mm.", "Lovely! Come in, come in!", "I was only saying to somebody the other day that you never come by any more, and here you are." };
        int[] grumpy = new int[3], sociable = new int[3];
        Random dice = new Random(3);
        for (int f = 0; f < 3000; f++) {
            grumpy[OwnWords.choose(self(f), OwnWords.GRUMPY, lines, new int[0], new int[0], dice.nextDouble())]++;
            sociable[OwnWords.choose(self(f), OwnWords.SOCIABLE, lines, new int[0], new int[0], dice.nextDouble())]++;
        }
        assertTrue(grumpy[0] > grumpy[1] * 2, "the grumpy keep it short: " + Arrays.toString(grumpy));
        assertTrue(sociable[2] > sociable[0] * 1.8, "the sociable don't: " + Arrays.toString(sociable));
    }

    @Test
    void theSameLineWhoeverIsInIt() {
        assertEquals(OwnWords.key("Have you seen Ada lately?"), OwnWords.key("Have you seen Bryn lately?"));
        assertEquals(OwnWords.key("I've 12 coins put by."), OwnWords.key("I've 340 coins put by."));
        assertNotEquals(OwnWords.key("Not great."), OwnWords.key("Not bad."));
        assertNotEquals(0, OwnWords.key("Mm."));
    }

    @Test
    void sharedOutEvenly() {
        int[] taken = new int[OwnWords.CALLS.length];
        for (int f = 0; f < taken.length * 3; f++) taken[OwnWords.fewest(taken, self(f), 15)]++;
        for (int t : taken) assertEquals(3, t, "every word is had by as many: " + Arrays.toString(taken));
    }

    @Test
    void itsMannerOfSpeech() {
        assertEquals("I do not know. It is a good day, and I am off.", OwnWords.formal("I don't know. It's a good day, and I'm off."));
        assertEquals("Don't you think?", OwnWords.formal("Don't you think?"));
        assertEquals("It's gone.", OwnWords.formal("It's gone."), "\"it has gone\", not \"it is gone\"");
        assertEquals("Ada's here.", OwnWords.formal("Ada's here."));
        assertEquals("Morning, captain. What can I do for you?", OwnWords.called("Morning. What can I do for you?", "captain"));
        assertEquals("Morning, Sam. Still here, then?", OwnWords.called("Morning, Sam. Still here, then?", "captain"), "named already");
        assertEquals("Good year for it, eh?", OwnWords.tagged("Good year for it.", "eh?"));
        assertEquals("What's that?", OwnWords.tagged("What's that?", "eh?"));
        assertEquals("Quiet day. Quiet day. I like it.", OwnWords.twice("Quiet day. I like it."));
        assertEquals("Well enough... I've had worse.", OwnWords.trailing("Well enough. I've had worse."));
        int[] n = new int[5];
        for (int f = 0; f < 3000; f++) n[OwnWords.mannerOf(self(f))]++;
        assertTrue(n[0] > 1500 && n[0] < 1900 && n[OwnWords.FORMAL] > 200 && n[OwnWords.TAGS] > 350 && n[OwnWords.TWICE] > 120 && n[OwnWords.TRAILS] > 200, Arrays.toString(n));
    }

    private static final Pattern HOLE = Pattern.compile("\\{([A-Za-z]+)}");
    private static final Set<String> HOLES = Set.of("place", "depth", "after", "hobby", "you", "time", "me", "job", "n", "what", "who", "folk", "work", "doing", "love");

    @Test
    void theLines() {
        assertTrue(FolkLines.all().size() > 60);
        for (Map.Entry<String, String[]> e : FolkLines.all().entrySet()) {
            assertTrue(e.getValue().length >= 6, e.getKey() + " has too few: " + e.getValue().length);
            assertEquals(e.getValue().length, new HashSet<>(List.of(e.getValue())).size(), e.getKey() + " says one twice");
            for (String s : e.getValue()) {
                proper(e.getKey(), s);
                Matcher m = HOLE.matcher(s);
                while (m.find()) assertTrue(HOLES.contains(m.group(1).toLowerCase()), e.getKey() + ": " + s);
            }
        }
    }

    @Test
    void theLittleWays() {
        Set<String> seen = new HashSet<>(), mine = new HashSet<>();
        assertTrue(SmallWayBook.all().size() >= 50, "" + SmallWayBook.all().size());
        for (SmallWayBook.Way w : SmallWayBook.all()) {
            assertTrue(seen.add(w.seen()) && mine.add(w.mine()), w.seen());
            assertTrue(w.lines().length >= 6, w.seen());
            for (String s : w.lines()) {
                proper(w.seen(), s);
                boolean who = w.cue() == SmallWayBook.Cue.FOLK || w.cue() == SmallWayBook.Cue.GUARD;
                assertTrue(who || !s.contains("{who}") && !s.contains("{Who}"), "nobody to name: " + s);
            }
        }
        // The old ones as the old towns have them.
        assertEquals("hums while working", SmallWayBook.all().get(0).seen());
        assertEquals("remembers every birthday", SmallWayBook.all().get(SmallWayBook.OLD - 1).seen());
        for (String s : new String[]{ "loves the rain", "hates the rain", "jumps in puddles", "is afraid of the dark", "keeps a diary" }) assertTrue(SmallWayBook.byWords(s) >= 0, s);
    }

    @Test
    void theViews() {
        assertTrue(ViewBook.all().size() >= 24 && ViewBook.all().size() <= 31, "a bit for each in an int");
        for (ViewBook.Topic t : ViewBook.all()) {
            assertTrue(t.yes().length >= 4 && t.no().length >= 4, t.name());
            for (String s : t.yes()) proper(t.name(), s);
            for (String s : t.no()) proper(t.name(), s);
        }
        assertEquals("cats", ViewBook.all().get(ViewBook.asked("What do you think of cats?")).name());
        assertEquals("mushrooms", ViewBook.all().get(ViewBook.asked("do you like mushrooms")).name());
        assertEquals("the Nether", ViewBook.all().get(ViewBook.asked("How do you feel about the Nether?")).name());
        assertEquals("lie-ins", ViewBook.all().get(ViewBook.asked("what's your view on days off?")).name());
        assertEquals(-1, ViewBook.asked("Where are the cats?"));
        assertEquals(-1, ViewBook.asked("What do you think of Ada?"));
        int yes = 0;
        for (int f = 0; f < 1000; f++) if (ViewBook.leans(self(f), 3)) yes++;
        assertTrue(yes > 430 && yes < 570, "people differ: " + yes);
    }

    private static void proper(String where, String s) {
        assertFalse(s.contains("\u2014") || s.contains("\u2013"), where + ": a dash in: " + s);
        assertFalse(s.contains("  "), where + ": " + s);
        assertFalse(s.toLowerCase().matches(".*\\baye\\b.*"), where + ": " + s);
        assertEquals(s.stripLeading(), s, where + ": " + s);
    }
}
