package com.jrpetty.mcassistant.village;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * [alike107] One folk's words, told from another's. Out of every handful of ways to say a thing each folk has two or three it leans to, the
 * same ones from one day to the next; it does not say the same line twice running, nor one somebody has just said beside it; and what it leans
 * to goes with its nature (the grumpy say it short, the sociable at length). Beside that a way of putting things of its own: how it starts,
 * how it ends, what it calls people, and a manner of speech.
 *
 * <p>All of it worked out from the folk's own id, so nothing here is rolled twice; plain sums and words, with no game in them, for the unit tests.
 */
public final class OwnWords {

    private OwnWords() {}

    // ------------------------------------------------------------------ which line

    /** Its nature, as bits. */
    public static final int CHEERFUL = 1, GRUMPY = 2, SHY = 4, SOCIABLE = 8, CURIOUS = 16;

    /** What a line is, whoever is named in it and whatever it counts: its words but for the capitals and the numbers. Never nought. */
    public static int key(String line) {
        int h = 7;
        boolean any = false, start = true, skip = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '\'') { start = true; continue; }
            if (start) { skip = Character.isUpperCase(c) || Character.isDigit(c); start = false; if (!skip) h = h * 31 + 1; }
            if (!skip) { h = h * 31 + c; any = true; }
        }
        int k = any ? h : line.hashCode();
        return k == 0 ? 1 : k;
    }

    /** From nought to one: how much this folk leans to that. The same every time. */
    public static double liking(long self, long what) {
        long z = self ^ what * 0x9E3779B97F4A7C15L;
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return ((z ^ z >>> 31) >>> 11) * 0x1.0p-53;
    }

    /** How well a line goes with a nature. */
    static double fit(int nature, String line) {
        double w = 1.0;
        int n = line.length();
        boolean loud = line.indexOf('!') >= 0;
        if ((nature & CHEERFUL) != 0 && loud) w *= 1.7;
        if ((nature & GRUMPY) != 0) w *= loud ? 0.35 : n <= 28 ? 1.5 : 1.0;
        if ((nature & SHY) != 0) w *= (loud ? 0.6 : 1.0) * (n <= 32 ? 1.5 : n > 80 ? 0.5 : 1.0);
        if ((nature & SOCIABLE) != 0) w *= n > 45 ? 1.5 : n < 15 ? 0.6 : 1.0;
        if ((nature & CURIOUS) != 0 && line.indexOf('?') >= 0) w *= 1.5;
        return w;
    }

    /**
     * Which of these it says. {@code own}: the keys of what it said last, the newest first (a quarter of the lines at most are held back, so that it still
     * comes round to its own); {@code near}: of what was last said about it; {@code roll}: nought to one.
     */
    public static int choose(long self, int nature, String[] lines, int[] own, int[] near, double roll) {
        double[] w = new double[lines.length];
        double all = 0;
        boolean[] lately = new boolean[lines.length];
        int left = Math.max(1, lines.length / 4);
        for (int o = 0; o < own.length && left > 0; o++) {
            for (int i = 0; i < lines.length; i++) if (own[o] != 0 && !lately[i] && lines[i] != null && key(lines[i]) == own[o]) { lately[i] = true; left--; break; }
        }
        for (int i = 0; i < lines.length; i++) {
            if (lines[i] == null || lines[i].isEmpty()) {
                w[i] = 0.6;                                                    // nothing said, where nothing is one of the choices
            } else {
                int k = key(lines[i]);
                double l = liking(self, k);
                w[i] = (lines.length <= 3 ? 0.3 + 2.0 * l * l : 0.05 + 3.0 * l * l * l * l * l) * fit(nature, lines[i]);
                if (lately[i]) w[i] *= 0.02;
                else if (has(near, k)) w[i] *= 0.12;
            }
            all += w[i];
        }
        double at = roll * all;
        for (int i = 0; i < w.length; i++) if ((at -= w[i]) < 0) return i;
        return w.length - 1;
    }

    private static boolean has(int[] in, int k) {
        for (int x : in) if (x == k) return true;
        return false;
    }

    // ------------------------------------------------------------------ how it puts it

    /** Before an answer. */
    public static final String[] OPENERS = {
        "Listen.", "Right, then.", "Look.", "So.", "Now.", "I'll tell you.", "Truth be told.", "Since you ask.", "Between us.", "Mm.", "Let me think.", "I'll be honest.",
        "Here's how it is.", "Well, now.", "As it happens.", "Straight answer?", "Hold on. Right.", "Where do I start.", "Put it this way.", "Don't tell anyone.", "Quick as I can.",
        "I was just thinking.", "Give me a second.", "Funny you should ask.", "Let me put this down first.", "In short.", "Not to go on about it.", "Ah. That.", "Good question.", "You'll like this.",
        "Seeing as it's you.", "All right.",
    };

    /** After a statement. */
    public static final String[] CLOSERS = {
        "That's my view of it.", "Ask anyone.", "And that's that.", "Mark my words.", "Don't quote me.", "But what do I know.", "I'll say no more.", "So there you are.",
        "Make of that what you will.", "That's the short of it.", "It could be worse.", "As my mother used to say.", "As my father never said.", "I've thought about it a lot.",
        "I haven't thought about it much.", "You get used to it.", "There it is.", "Take it or leave it.", "I may be wrong. I'm not.", "You didn't hear it from me.", "I'd swear to it.",
        "More or less.", "Give or take.", "If you see what I mean.", "Not that anybody asks.", "Somebody had to say it.", "I've said too much.", "And I'm not complaining.", "And I am complaining.",
        "Such is life.", "You'll see.", "I'll leave it there.", "Which is something.", "No offence meant.", "I'd put coins on it.", "Well. You asked.", "I'm only saying.", "Every time.",
        "Don't look at me like that.", "That's how it is.", "I wouldn't change it. Much.", "Same as you, I expect.", "And I'd say it again.", "Write that down.",
    };

    /** What it calls people it knows; people it doesn't; and, once it is old, anybody younger. */
    public static final String[] CALLS = {
        "friend", "neighbour", "pal", "chief", "boss", "captain", "my friend", "partner", "mate", "skipper", "good neighbour", "comrade", "champ", "professor", "sunshine", "old friend",
    };
    public static final String[] TO_STRANGERS = { "stranger", "traveller", "newcomer", "whoever you are" };
    public static final String[] TO_THE_YOUNG = { "young one", "youngster", "my dear", "little one" };

    /** Its manner of speech. Most have none to speak of. */
    public static final int PLAIN = 0, FORMAL = 1, TAGS = 2, TWICE = 3, TRAILS = 4;
    /** So many of each in thirty. */
    private static final int[] MANNERS = { 17, 3, 5, 2, 3 };

    public static int mannerOf(long self) {
        int at = (int) (liking(self, 991) * 30);
        for (int i = 0; i < MANNERS.length; i++) if ((at -= MANNERS[i]) < 0) return i;
        return PLAIN;
    }

    private static final String[] TAG = { "eh?", "no?", "you know?", "right?", "isn't it?" };

    /** The word it hangs on the end of things, if it is one who does. */
    public static String tagOf(long self) {
        return TAG[(int) (liking(self, 313) * (TAG.length - 1))];               // (never "isn't it?": it doesn't go on every sentence)
    }

    /** Of so many choices, one the fewest in the town have already ({@code taken}: how many have each); of those, the one it leans to. */
    public static int fewest(int[] taken, long self, int salt) {
        int least = Integer.MAX_VALUE;
        for (int t : taken) least = Math.min(least, t);
        int best = 0;
        double most = -1;
        for (int i = 0; i < taken.length; i++) {
            if (taken[i] != least) continue;
            double l = liking(self, salt * 1000L + i);
            if (l > most) { most = l; best = i; }
        }
        return best;
    }

    // ------------------------------------------------------------------ worked on a sentence

    private static final String[][] LONG = {
        { "I'm", "I am" }, { "I've", "I have" }, { "I'll", "I will" }, { "you're", "you are" }, { "you've", "you have" }, { "you'll", "you will" }, { "we're", "we are" },
        { "we've", "we have" }, { "we'll", "we will" }, { "they're", "they are" }, { "they've", "they have" }, { "they'll", "they will" }, { "can't", "cannot" }, { "won't", "will not" },
        { "don't", "do not" }, { "doesn't", "does not" }, { "didn't", "did not" }, { "isn't", "is not" }, { "aren't", "are not" }, { "wasn't", "was not" }, { "weren't", "were not" },
        { "couldn't", "could not" }, { "wouldn't", "would not" }, { "shouldn't", "should not" }, { "haven't", "have not" }, { "hasn't", "has not" },
    };
    /** "It's", "that's": only before a word that shows it is "is" and not "has". */
    private static final Pattern IS = Pattern.compile("\\b(it|that|there|here|what|where)'s (?=(?:a|an|the|not|no|my|your|our|all|too|just|very|only|in|on|at|for|how|what|why|where|nothing|always|never|quite|so)\\b)", Pattern.CASE_INSENSITIVE);

    /** Nothing cut short: "I am", "do not", "it is a good day". A question turned round ("don't you think") is left as it was. */
    public static String formal(String said) {
        String s = said;
        for (String[] w : LONG) {
            String after = w[0].endsWith("n't") ? "\\b(?! (?:you|they|we|it|I|he|she|there|that)\\b)" : "\\b(?!')";
            s = s.replaceAll("\\b" + w[0] + after, w[1]);
            String cap = Character.toUpperCase(w[0].charAt(0)) + w[0].substring(1);
            if (!cap.equals(w[0])) s = s.replaceAll("\\b" + cap + after, Character.toUpperCase(w[1].charAt(0)) + w[1].substring(1));
        }
        Matcher m = IS.matcher(s);
        return m.replaceAll("$1 is ");
    }

    /** Where its first sentence stops, or -1 if that is nowhere a word could be put in. */
    private static int stop(String said) {
        for (int i = 3; i < Math.min(said.length(), 74); i++) {
            char c = said.charAt(i);
            if (c == '"' || c == '\u2026' || c == ':') return -1;
            if ((c == '.' || c == '!' || c == '?') && (i + 1 == said.length() || said.charAt(i + 1) == ' ')) return Character.isLetter(said.charAt(i - 1)) ? i : -1;
        }
        return -1;
    }

    /** "Morning, boss.": what it calls them put in at the end of its first sentence, if there is room for it. */
    public static String called(String said, String call) {
        int at = stop(said);
        if (at < 0 || call.isEmpty()) return said;
        String first = said.substring(0, at);
        int comma = first.lastIndexOf(',');
        if (comma >= 0 && at - comma < 14 || first.toLowerCase(java.util.Locale.ROOT).contains(call)) return said;
        return first + ", " + call + said.substring(at);
    }

    /** "Good year for it, eh?" on the end of one short sentence. */
    public static String tagged(String said, String tag) {
        if (said.length() > 80 || said.length() < 12 || !said.endsWith(".") || said.endsWith("..") || !Character.isLetter(said.charAt(said.length() - 2))) return said;
        return said.substring(0, said.length() - 1) + ", " + tag;
    }

    /** "Quiet day. Quiet day.": a very short first sentence, said again. */
    public static String twice(String said) {
        int at = stop(said);
        if (at < 0 || at > 22 || said.charAt(at) != '.' || said.indexOf(' ') > at) return said;
        String first = said.substring(0, at + 1);
        return first + " " + first + said.substring(at + 1);
    }

    /** "Well enough... I've had worse.": trailing off at the first stop. */
    public static String trailing(String said) {
        int at = stop(said);
        return at < 0 || said.charAt(at) != '.' ? said : said.substring(0, at) + "..." + said.substring(at + 1);
    }
}
