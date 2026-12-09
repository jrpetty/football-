package com.jrpetty.mcassistant.village;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * [ages7] What a town's next age is waiting on, every one of the age's wants, met or not, as the age itself reckons them
 * (Villages.ageWants: the same stores, over the same reach, with the watch's armour and the ore at the smelters counted as
 * iron): what it is, what the town has and what it needs. One list, read three ways: the journal's Village page (the text
 * block below), the town's books (the tag) and the board in the square (its short lines). A town in the Wood Age at day
 * eight could say only "To come into the Stone Age: houses." — not that it had two houses, room for thirty-one, and
 * fourteen sleeping on the ground.
 *
 * <p>Kept apart from the server's classes so the screens read it without them (the books' tag: AgeTrackTag).
 */
public final class AgeTrack {

    private AgeTrack() {}

    /** How a want is measured: a stock against a mark, a building standing or not, so many built, at most so many short. */
    public enum Kind { STOCK, BUILDING, COUNT, AT_MOST }

    /**
     * One want. {@code have} and {@code need}: for a stock, what is in the stores and the mark; for a building, 1 or 0 of
     * 1; for a count, how many are built of how many; for at-most, how many are over (folk without a bed) and the most
     * allowed, of {@code of} (the folk). {@code state}: a building's "built", "going up" or "not begun"; a count's "going up"
     * while one more is going up; else empty.
     */
    public record Row(String label, String what, Kind kind, int have, int need, int of, String state) {

        public boolean met() {
            return kind == Kind.AT_MOST ? have <= need : have >= need;
        }

        /** How far short: what is still to get, how many more to build, how many over the most; 1 for a building. */
        public int shortBy() {
            if (met()) return 0;
            return switch (kind) {
                case STOCK, COUNT -> need - have;
                case AT_MOST -> have - need;
                case BUILDING -> 1;
            };
        }

        /** 0 to 1: how far along. A building going up counts for half. */
        public float progress() {
            if (met()) return 1F;
            return switch (kind) {
                case STOCK -> need <= 0 ? 1F : Math.max(0F, Math.min(1F, have / (float) need));
                case COUNT -> need <= 0 ? 1F : Math.max(0F, Math.min(1F, (have + ("going up".equals(state) ? 0.5F : 0F)) / need));
                case AT_MOST -> of - need <= 0 ? 0F : Math.max(0F, Math.min(1F, (of - have) / (float) (of - need)));
                case BUILDING -> "going up".equals(state) ? 0.5F : 0F;
            };
        }

        /** The want's figures as the panel shows them: "140 / 288", "going up", "1 / 2 built", "14 of 31 without a bed (3 at most)". */
        public String amounts() {
            return switch (kind) {
                case STOCK -> have + " / " + need;
                case BUILDING -> state.isEmpty() ? (met() ? "built" : "not begun") : state;
                case COUNT -> have + " / " + need + " built" + ("going up".equals(state) ? ", one going up" : "");
                case AT_MOST -> have + " of " + of + " without a bed (" + need + " at most)";
            };
        }

        /** What is still to do, in words: "148 timber", "a well", "1 more house", "beds for 11 more folk". */
        public String toDo() {
            return switch (kind) {
                case STOCK -> shortBy() + " " + what;
                case BUILDING -> what;
                case COUNT -> shortBy() + " more " + (shortBy() == 1 ? singular(what) : what);
                case AT_MOST -> "beds for " + shortBy() + " more folk";
            };
        }
    }

    /**
     * The whole: the age the town is in, the age it is waiting for (empty once in the last), every want in the age's own
     * order, and, in the Nether Age with its gateway lit, the great work the wants are for.
     */
    public record Track(String age, String next, List<Row> rows, String greatWork) {

        public int metCount() {
            int n = 0;
            for (Row r : rows) if (r.met()) n++;
            return n;
        }

        /** 0 to 1 over every want, each counted by how far along it is. */
        public float progress() {
            if (rows.isEmpty()) return 1F;
            float s = 0;
            for (Row r : rows) s += r.progress();
            return s / rows.size();
        }

        /** What it is aiming for: "the Stone Age", or "a granary" past the last age. */
        public String goal() {
            return !greatWork.isEmpty() ? greatWork : next.isEmpty() ? "nothing more" : next;
        }

        /** "Waiting for the Stone Age on: beds for 12 more folk, 40 timber." (all of them, unless {@code most} cuts it short). */
        public String waitingLine(int most) {
            List<String> left = new ArrayList<>();
            for (Row r : rows) if (!r.met()) left.add(r.toDo());
            if (left.isEmpty()) return next.isEmpty() && greatWork.isEmpty() ? "Every age reached."
                : "Everything " + goal() + " asks for is in hand: it comes at the next reckoning.";
            String more = "";
            if (most > 0 && left.size() > most) {
                more = " and " + (left.size() - most) + " more";
                left = left.subList(0, most);
            }
            return "Waiting for " + goal() + " on: " + String.join(", ", left) + more + ".";
        }

        /** "Done: somewhere to store things, a shelter, a well." or empty with nothing done. */
        public String doneLine() {
            List<String> done = new ArrayList<>();
            for (Row r : rows) if (r.met()) done.add(r.label().toLowerCase(Locale.ROOT));
            return done.isEmpty() ? "" : "Done: " + String.join(", ", done) + ".";
        }
    }

    // ------------------------------------------------------------------ the journal's text

    /** The block the journal's Village page starts with: a line for the ages, then one for each want. */
    public static final String OPEN = "[[ages]]\n", CLOSE = "[[/ages]]\n";

    public static String toText(Track t) {
        StringBuilder sb = new StringBuilder(OPEN);
        sb.append("A|").append(clean(t.age())).append('|').append(clean(t.next())).append('|').append(clean(t.greatWork())).append('\n');
        for (Row r : t.rows()) {
            sb.append("W|").append(clean(r.label())).append('|').append(clean(r.what())).append('|').append(r.kind().name()).append('|')
                .append(r.have()).append('|').append(r.need()).append('|').append(r.of()).append('|').append(clean(r.state())).append('\n');
        }
        return sb.append(CLOSE).toString();
    }

    /** The track at the head of a page's text, or null if it has none. */
    public static Track fromText(String text) {
        if (text == null || !text.startsWith(OPEN)) return null;
        int end = text.indexOf(CLOSE);
        if (end < 0) return null;
        String age = "", next = "", work = "";
        List<Row> rows = new ArrayList<>();
        for (String line : text.substring(OPEN.length(), end).split("\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length >= 4 && p[0].equals("A")) { age = p[1]; next = p[2]; work = p[3]; }
            else if (p.length >= 8 && p[0].equals("W")) {
                try {
                    rows.add(new Row(p[1], p[2], kind(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5]), Integer.parseInt(p[6]), p[7]));
                } catch (NumberFormatException ignored) { }
            }
        }
        return new Track(age, next, rows, work);
    }

    /** The page's text with the track taken off its head. */
    public static String rest(String text) {
        if (text == null || !text.startsWith(OPEN)) return text;
        int end = text.indexOf(CLOSE);
        return end < 0 ? text : text.substring(end + CLOSE.length());
    }

    static Kind kind(String s) {
        try {
            return Kind.valueOf(s);
        } catch (IllegalArgumentException e) {
            return Kind.STOCK;
        }
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', '/').replace('\n', ' ');
    }

    private static String singular(String what) {
        return what.endsWith("ses") ? what.substring(0, what.length() - 1) : what.endsWith("s") ? what.substring(0, what.length() - 1) : what;
    }
}
