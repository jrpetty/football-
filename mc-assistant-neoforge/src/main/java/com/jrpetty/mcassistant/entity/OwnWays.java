package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.FolkLines;
import com.jrpetty.mcassistant.village.OwnWords;
import com.jrpetty.mcassistant.village.SmallWayBook;
import com.jrpetty.mcassistant.village.ViewBook;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;
import java.util.UUID;

/**
 * [alike107] What makes one folk not another, beyond its trade and its nature: how it starts and ends a sentence, what it calls people, its
 * manner of speech, a second little way beside its first (SmallWays), and the four things it has strong views on (Views). Given it once, from
 * whatever the fewest in its town have already, and kept with the rest of its persona, so that a town of two hundred is not sixteen people
 * over and over.
 */
public final class OwnWays {

    private OwnWays() {}

    static final int OPEN_1 = 0, OPEN_2 = 1, CLOSE_1 = 2, CLOSE_2 = 3, CALL = 4, SMALL = 5, VIEW = 6, VIEWS = 4, SIZE = VIEW + VIEWS;

    private static volatile boolean live = true;

    /** Tests of other things: the trimmings asleep (a line is then what it was); the choice of words itself is always its own. */
    public static void liveForTests(boolean on) {
        live = on;
        Tongue.resetForTests();
        SmallWays.resetForTests();
    }

    static boolean live() {
        return live;
    }

    /** Its ways, given it now if it has none yet. */
    static int[] of(VillageFolkEntity f) {
        Persona me = f.persona();
        if (me.ways != null && me.ways.length == SIZE) return me.ways;
        long self = Tongue.self(f);
        int[] open = new int[OwnWords.OPENERS.length], close = new int[OwnWords.CLOSERS.length], call = new int[OwnWords.CALLS.length],
            small = new int[SmallWayBook.all().size()], view = new int[ViewBook.all().size() * 2];
        UUID town = f.ownerId();
        if (town != null) for (AssistantEntity a : Villages.folkOf(town)) {
            if (!(a instanceof VillageFolkEntity g) || g == f) continue;
            int own = SmallWayBook.byWords(g.persona().quirk());
            if (own >= 0) small[own]++;
            int[] w = g.persona().ways;
            if (w == null || w.length != SIZE) continue;
            count(open, w[OPEN_1]); count(open, w[OPEN_2]);
            count(close, w[CLOSE_1]); count(close, w[CLOSE_2]);
            count(call, w[CALL]);
            count(small, w[SMALL]);
            for (int i = 0; i < VIEWS; i++) count(view, w[VIEW + i]);
        }
        int[] w = new int[SIZE];
        w[OPEN_1] = take(open, self, 11);
        w[OPEN_2] = take(open, self, 12);
        w[CLOSE_1] = take(close, self, 13);
        w[CLOSE_2] = take(close, self, 14);
        w[CALL] = take(call, self, 15);
        int own = SmallWayBook.byWords(me.quirk());
        if (own >= 0) small[own] = Integer.MAX_VALUE;
        // The rain is loved or hated, not both.
        if (me.quirk().equals("loves the rain")) small[SmallWayBook.byWords("hates the rain")] = Integer.MAX_VALUE;
        if (me.quirk().equals("hates the rain")) for (String s : new String[]{ "loves the rain", "jumps in puddles" }) small[SmallWayBook.byWords(s)] = Integer.MAX_VALUE;
        w[SMALL] = OwnWords.fewest(small, self, 16);
        for (int i = 0; i < VIEWS; i++) {
            int v = OwnWords.fewest(view, self, 20 + i);
            w[VIEW + i] = v;
            view[v] = view[v ^ 1] = Integer.MAX_VALUE;                         // never both for a thing and against it
        }
        me.ways = w;
        return w;
    }

    private static void count(int[] taken, int i) {
        if (i >= 0 && i < taken.length) taken[i]++;
    }

    private static int take(int[] taken, long self, int salt) {
        int i = OwnWords.fewest(taken, self, salt);
        taken[i] = Integer.MAX_VALUE;                                          // not the same one twice in one folk
        return i;
    }

    // ------------------------------------------------------------------ the way it puts things

    /** One of the everyday lines (FolkLines) as this folk would say it; {@code with}: name, value, name, value. */
    static String line(VillageFolkEntity f, String what, String... with) {
        return line(f.getRandom(), what, with);
    }

    static String line(RandomSource r, String what, String... with) {
        String s = FolkTalk.pick(r, FolkLines.of(what));
        for (int i = 0; i + 1 < with.length; i += 2) {
            String v = with[i + 1];
            s = s.replace("{" + with[i] + "}", v);
            if (!v.isEmpty()) s = s.replace("{" + Character.toUpperCase(with[i].charAt(0)) + with[i].substring(1) + "}", Character.toUpperCase(v.charAt(0)) + v.substring(1));
        }
        return s;
    }

    /** What it said to the player, in its own way: how it starts, how it ends, now and then, never both. */
    static String told(VillageFolkEntity f, String said, boolean answering) {
        if (!live || f.isBaby() || said.isEmpty()) return said;
        int[] w = of(f);
        RandomSource r = f.getRandom();
        said = manner(f, said);
        if (said.length() > 220) return said;
        int n = r.nextInt(100);
        if (answering && n < 14) {
            String o = OwnWords.OPENERS[w[r.nextInt(3) == 0 ? OPEN_2 : OPEN_1] % OwnWords.OPENERS.length];
            if (!starts(said, o)) said = o + " " + said;
        } else if (n < 30 && said.endsWith(".") && !said.endsWith("..") && said.length() > 24 && f.persona().mood() >= 25) {
            String c = OwnWords.CLOSERS[w[r.nextInt(3) == 0 ? CLOSE_2 : CLOSE_1] % OwnWords.CLOSERS.length];
            if (!said.endsWith(c)) said += " " + c;
        }
        return said;
    }

    private static boolean starts(String said, String opener) {
        String a = said.toLowerCase(Locale.ROOT), b = opener.toLowerCase(Locale.ROOT).replaceAll("[^a-z ].*", "");
        return a.startsWith(b.contains(" ") ? b.substring(0, b.indexOf(' ')) : b);
    }

    /** Its manner of speech: nothing cut short, a word on the end, the first thing said twice, or trailing off. */
    static String manner(VillageFolkEntity f, String said) {
        if (!live || f.isBaby()) return said;
        long self = Tongue.self(f);
        return switch (OwnWords.mannerOf(self)) {
            case OwnWords.FORMAL -> OwnWords.formal(said);
            case OwnWords.TAGS -> f.getRandom().nextInt(3) == 0 ? OwnWords.tagged(said, OwnWords.tagOf(self)) : said;
            case OwnWords.TWICE -> f.getRandom().nextInt(2) == 0 ? OwnWords.twice(said) : said;
            case OwnWords.TRAILS -> f.getRandom().nextInt(4) == 0 ? OwnWords.trailing(said) : said;
            default -> said;
        };
    }

    /** What it calls them: the mayor "boss", a stranger that, the young so by the old, and people it likes by its own word for them. "" for nothing. */
    static String calls(VillageFolkEntity f, Player p) {
        if (!live || f.isBaby()) return "";
        int aff = f.persona().affinity(p.getUUID());
        if (aff < 0) return "";
        if (aff < 10) return OwnWords.TO_STRANGERS[(int) (OwnWords.liking(Tongue.self(f), 41) * OwnWords.TO_STRANGERS.length)];
        if (f.ageYears() >= 60) return OwnWords.TO_THE_YOUNG[(int) (OwnWords.liking(Tongue.self(f), 42) * OwnWords.TO_THE_YOUNG.length)];
        return OwnWords.CALLS[of(f)[CALL] % OwnWords.CALLS.length];
    }

    /** "Morning, captain.": now and then, in a hello or a goodbye. */
    static String called(VillageFolkEntity f, Player p, String said) {
        if (!live || f.getRandom().nextInt(3) != 0) return said;
        return OwnWords.called(said, calls(f, p));
    }

    // ------------------------------------------------------------------ on its card

    /** Both of its little ways, as others say them. */
    static String small(VillageFolkEntity f) {
        String own = f.persona().quirk();
        if (!live || f.level().isClientSide) return own;
        String other = SmallWayBook.all().get(of(f)[SMALL] % SmallWayBook.all().size()).seen();
        return own.isEmpty() ? other : own + ", " + other;
    }

    public static String smallForTests(VillageFolkEntity f) { return small(f); }
    public static String viewsForTests(VillageFolkEntity f) { return cardLine(f); }

    /** Its second little way alone, as others say it. */
    static String second(VillageFolkEntity f) {
        return SmallWayBook.all().get(of(f)[SMALL] % SmallWayBook.all().size()).seen();
    }

    /** As it says them itself: "hum while I work, and I bow to cats". */
    static String mine(VillageFolkEntity f) {
        String own = f.persona().quirkOfMine();
        if (!live) return own;
        String other = SmallWayBook.all().get(of(f)[SMALL] % SmallWayBook.all().size()).mine();
        return own.isEmpty() ? other : own + ", and I " + other;
    }

    /** "for cats, beetroot; against early starts, walls". */
    static String cardLine(VillageFolkEntity f) {
        if (!live || f.isBaby() || !f.persona().rolled()) return "";
        StringBuilder yes = new StringBuilder(), no = new StringBuilder();
        for (int i = 0; i < VIEWS; i++) {
            int v = of(f)[VIEW + i];
            StringBuilder sb = (v & 1) == 0 ? yes : no;
            sb.append(sb.isEmpty() ? "" : ", ").append(ViewBook.all().get(v / 2 % ViewBook.all().size()).name());
        }
        return (yes.isEmpty() ? "" : "for " + yes) + (yes.isEmpty() || no.isEmpty() ? "" : "; ") + (no.isEmpty() ? "" : "against " + no);
    }
}
