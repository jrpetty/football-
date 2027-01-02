package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * [mayormind] The sums and the reading behind a player's manners in a town (Manners), kept free of the game's classes so
 * the plain unit tests read them as they stand: the tone of what was said (kind, polite, rude, an insult, a threat), the
 * diminishing return of saying nice things to the same folk over and over, the slow fading of a reputation for manners,
 * and the worth of knowing many folk across the town's trades and families.
 *
 * <p>The reading is plain keyword work, not a mind-reader: personal insults ("idiot", "fool") count wherever they fall;
 * the softer ones ("useless", "lazy") only when aimed ("you", "your"); a "not" just before a word turns it (a "not
 * stupid" is no insult, a "not kind" is a little rude); threats outweigh everything. A compliment wants a "you" or a
 * "your" too; thanks and please are polite wherever they are.
 */
public final class MannersMath {

    private MannersMath() {}

    /** What was said, as the folk took it. */
    public enum Tone {
        THREAT, INSULT, RUDE, NEUTRAL, POLITE, KIND;

        public boolean bad() { return this == THREAT || this == INSULT || this == RUDE; }

        public boolean good() { return this == POLITE || this == KIND; }
    }

    /** The reading: its tone, its strength (minus five to plus three) and what it was ("a compliment", "an insult"). */
    public record Read(Tone tone, int strength, String what) {
        public static final Read NONE = new Read(Tone.NEUTRAL, 0, "");
    }

    // ------------------------------------------------------------------ the words

    /** Insults that are personal wherever they fall. */
    static final Set<String> SLURS = Set.of("idiot", "idiots", "fool", "fools", "moron", "morons", "imbecile", "dimwit", "halfwit", "nitwit",
        "dunce", "oaf", "clod", "buffoon", "cretin", "simpleton", "numbskull", "dolt", "twit", "prat", "pillock", "git", "muppet", "clown",
        "scum", "vermin", "parasite", "leech", "loser", "peasant", "wretch", "bastard", "bitch", "wanker", "tosser", "dickhead", "jerk", "creep", "freak");
    /** Words that sting when aimed ("you're useless"), and are only grumbling otherwise ("this weather is rubbish"). */
    static final Set<String> STINGS = Set.of("useless", "lazy", "stupid", "dumb", "thick", "pathetic", "worthless", "hopeless", "ugly",
        "disgusting", "revolting", "rubbish", "terrible", "awful", "dreadful", "incompetent", "slow", "smelly", "stink", "stinks", "reek",
        "reeks", "filthy", "boring", "dull", "fat", "weak", "coward", "cowardly", "liar", "cheat", "disgrace", "shameful",
        "pitiful", "spineless", "gormless", "witless", "brainless", "clueless", "ignorant", "rude", "nasty", "horrible", "vile",
        "shabby", "mangy", "scruffy", "shoddy", "lousy", "crap", "crappy", "shit", "shite", "bloody", "damn", "damned");
    /** Swearing: a sting at anybody, and a little rude said to the air. */
    static final Set<String> SWEARS = Set.of("fuck", "fucking", "fucker", "shit", "shite", "crap", "arse", "ass", "arsehole", "asshole",
        "bollocks", "bugger", "piss", "pissed", "sod", "bloody", "damn", "hell");
    /** Phrases that say get lost, shut up, nobody likes you. */
    static final String[] SNUBS = { "shut up", "shut your", "get lost", "clear off", "push off", "naff off", "sod off", "bugger off", "piss off",
        "out of my way", "nobody likes you", "nobody cares", "who asked you", "mind your own", "waste of space", "waste of time",
        "you're a waste", "youre a waste", "go to hell", "drop dead", "get out of my sight", "i hate you", "can't stand you", "cant stand you",
        "what a joke", "you're a joke", "youre a joke", "beneath me", "know your place", "pull your finger out", "do your job properly",
        "useless lot", "you people", "your lot", "pay attention", "stop dawdling", "hurry up you" };
    /** Threats: the worst of it. */
    static final String[] THREATS = { "kill you", "i'll kill", "ill kill", "i will kill", "murder you", "hurt you", "i'll hurt", "ill hurt",
        "burn your", "burn down your", "burn it down", "smash your", "break your", "watch your back", "or else", "you'll regret", "youll regret",
        "you'll pay for", "youll pay for", "make you pay", "i'll get you", "ill get you", "i know where you live", "end you", "gut you",
        "beat you", "thrash you", "punch you", "hit you", "slap you", "run you out", "drive you out", "throw you out", "hang you",
        "i'll have you", "ill have you", "you're dead", "youre dead", "you're finished", "youre finished" };
    /** Compliments, when aimed at the folk or what is its. */
    static final Set<String> PRAISE = Set.of("kind", "kindly", "clever", "wise", "brave", "strong", "lovely", "wonderful", "marvellous",
        "marvelous", "splendid", "brilliant", "excellent", "skilled", "skilful", "skillful", "talented", "gifted", "handsome", "beautiful",
        "pretty", "charming", "generous", "honest", "fair", "decent", "patient", "gentle", "funny", "witty", "sharp", "bright", "smart",
        "tidy", "neat", "fine", "good", "great", "best", "impressive", "admirable", "hardworking", "diligent", "careful", "thoughtful",
        "sweet", "dear", "kindest", "cleverest", "wisest", "bravest", "finest", "hero", "treasure", "gem", "star", "legend", "credit");
    /** Phrases of warmth wherever they are. */
    static final String[] WARM = { "thank you", "thanks", "much obliged", "obliged to you", "i appreciate", "appreciate it", "appreciate you",
        "kind of you", "good of you", "glad to see you", "good to see you", "nice to see you", "lovely to see you", "pleasure to meet",
        "nice to meet", "good to meet", "pleased to meet", "take care", "look after yourself", "have a good day", "have a lovely day",
        "have a nice day", "bless you", "well done", "good job", "nice work", "good work", "fine job", "proud of you", "keep it up",
        "you look well", "looking well", "you're a credit", "youre a credit", "i like your", "i love your", "i admire", "you're right",
        "youre right", "good point", "you've a point", "how kind", "how lovely", "that's kind", "thats kind", "glad you're here",
        "glad youre here", "you make this town", "you make the town", "couldn't do it without you", "couldnt do it without you",
        "sorry to bother you", "if you don't mind", "if you dont mind", "after you", "my friend", "old friend", "dear friend",
        "i'm here if you need", "im here if you need", "let me help", "can i help", "i'll help", "ill help", "here to help" };
    /** Politeness: a little, wherever. */
    static final String[] POLITE = { "please", "excuse me", "pardon me", "if you would", "would you kindly", "good morning", "good afternoon",
        "good evening", "good day", "morning", "evening", "hello", "how do you do", "cheers", "ta " };

    /** [fix78] Words that ask for something, whatever kind or polite ones come with them. */
    static final String[] ASKS = { " please ", " could i ", " can i ", " may i ", " might i ", " could you ", " can you ", " would you ", " will you ",
        " could we ", " can we ", " i'd like ", " id like ", " i would like ", " i'll take ", " ill take ", " i'll have ", " ill have ", " i want ",
        " i need ", " sell me ", " give me ", " let me have ", " have you got ", " do you have ", " is there ", " are there " };

    // ------------------------------------------------------------------ reading it

    /** The words, lowercased, without punctuation (apostrophes kept), padded with spaces either end. */
    public static String norm(String text) {
        if (text == null) return " ";
        String t = text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z' ]", " ").replaceAll("\\s+", " ").trim();
        return " " + t + " ";
    }

    /** A phrase as remembered for "you said that already": its words, without the little ones and the folk's name. */
    public static String gist(String text, String name) {
        String t = norm(text);
        if (name != null && !name.isEmpty()) t = t.replace(" " + name.toLowerCase(Locale.ROOT) + " ", " ");
        StringBuilder sb = new StringBuilder();
        for (String w : t.trim().split(" ")) {
            if (w.length() <= 2 || w.equals("the") || w.equals("you") || w.equals("your") || w.equals("are") || w.equals("you're")
                || w.equals("youre") || w.equals("very") || w.equals("really") || w.equals("such") || w.equals("and")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(w);
        }
        return sb.toString();
    }

    /** Words that make a remark about the one spoken to. */
    static final Set<String> YOU = Set.of("you", "you're", "youre", "ur", "u", "ya", "yer", "yourself", "thou");
    static final Set<String> DETERMINERS = Set.of("the", "this", "that", "those", "these", "their", "his", "her", "its", "our");
    static final Set<String> LINKS = Set.of("is", "are", "was", "were", "looks", "look", "smells", "tastes", "seems", "seem", "feels", "sounds");

    /**
     * Is the word at {@code i} said of the one spoken to: "you're <b>useless</b>", "you are a <b>terrible</b> cook", "<b>damn</b> you",
     * "your bread is <b>lovely</b>"? Not "did you hear the awful news" (a "you" too far back, or a "the" between).
     */
    static boolean aimedAt(String[] w, int i) {
        for (int k = i - 1; k >= Math.max(0, i - 2); k--) {
            if (DETERMINERS.contains(w[k])) break;
            if (YOU.contains(w[k])) return true;
        }
        if (i + 1 < w.length && (w[i + 1].equals("you") || w[i + 1].equals("lot") || w[i + 1].equals("yourself"))) return true;
        if (i > 0 && LINKS.contains(w[i - 1]) || i > 1 && LINKS.contains(w[i - 2]) && !DETERMINERS.contains(w[i - 1])) {
            for (int k = Math.max(0, i - 6); k < i - 1; k++) if (w[k].equals("your") || w[k].equals("yer") || w[k].equals("ur")) return true;
        }
        return false;
    }

    /** Is the word at {@code i} turned by a "not" (or a "never", a "n't") just before it? */
    private static boolean turned(String[] w, int i) {
        for (int k = Math.max(0, i - 2); k < i; k++) {
            String x = w[k];
            if (x.equals("not") || x.equals("never") || x.equals("no") || x.endsWith("n't") || x.equals("isnt") || x.equals("arent")
                || x.equals("wasnt") || x.equals("dont") || x.equals("aint") || x.equals("hardly")) return true;
        }
        return false;
    }

    /** [fix78] Is something asked for in these words ("a pint, please"; "you're a star: is there a room?"), or are they only manners? */
    public static boolean asks(String text) {
        if (text == null) return false;
        if (text.indexOf('?') >= 0) return true;
        String t = norm(text);
        for (String p : ASKS) if (t.contains(p)) return true;
        return false;
    }

    private static int count(String t, String[] phrases) {
        int n = 0;
        for (String p : phrases) if (t.contains(p.startsWith(" ") ? p : " " + p) || t.contains(p)) n++;
        return n;
    }

    /** What was said, as a folk would take it. */
    public static Read read(String text) {
        if (text == null || text.isBlank()) return Read.NONE;
        String t = norm(text);
        if (count(t, THREATS) > 0) return new Read(Tone.THREAT, -5, "a threat");
        String[] w = t.trim().split(" ");
        int bad = 0, good = 0, slurs = 0, stung = 0;
        for (int i = 0; i < w.length; i++) {
            String x = w[i];
            boolean not = turned(w, i);
            if (SLURS.contains(x)) {
                if (!not) { bad += 3; slurs++; }
            } else if (SWEARS.contains(x)) {
                bad += aimedAt(w, i) ? 2 : 1;
            } else if (STINGS.contains(x)) {
                if (!not && aimedAt(w, i)) { bad += 3; stung++; }                     // "you're not useless": no harm, and no credit either
            } else if (PRAISE.contains(x)) {
                if (aimedAt(w, i)) {
                    if (not) bad += 1;                                   // "you're not much good"
                    else good += 1;
                }
            }
        }
        int snubs = count(t, SNUBS);
        bad += snubs * 3;
        int warm = count(t, WARM);
        good += warm * 2;
        int polite = count(t, POLITE);
        if (bad > 0) {
            // A kind word with a sneer is a sneer.
            if (slurs > 0 || stung > 0 || bad >= 5) return new Read(Tone.INSULT, -Math.min(4, 2 + bad / 3), "an insult");
            if (bad >= good + 1) return new Read(Tone.RUDE, -Math.min(2, bad / 2 + 1), snubs > 0 ? "a snub" : "a rude remark");
        }
        if (good >= 3) return new Read(Tone.KIND, Math.min(3, 1 + good / 3), warm > 0 && good - warm * 2 <= 0 ? "a kind word" : "a compliment");
        if (good >= 1) return new Read(Tone.KIND, 1, warm > 0 ? "a kind word" : "a compliment");
        if (polite > 0) return new Read(Tone.POLITE, 1, "good manners");
        return Read.NONE;
    }

    // ------------------------------------------------------------------ the sums

    /** The share of a kind word's worth the n-th of the day to the same folk is (the first counts whole). */
    public static double diminish(int nthToday) {
        return nthToday <= 1 ? 1.0 : nthToday == 2 ? 0.5 : nthToday == 3 ? 0.25 : 0.0;
    }

    /** A reputation for manners, faded a tenth a day toward nothing (a grudge for rudeness fades half as fast). */
    public static double faded(double score, long days) {
        if (days <= 0 || score == 0) return score;
        double keep = score > 0 ? 0.9 : 0.95;
        return score * Math.pow(keep, days);
    }

    /**
     * Knowing the town: a point for every two folk who like you (warmth fifteen and more), a point for every two trades
     * among them past the first, and a point for every two families past the first; at most ten. One close friend is not a town.
     */
    public static int breadth(int liked, int trades, int families) {
        double n = Math.min(5, liked / 2.0) + Math.min(3, Math.max(0, trades - 1) / 2.0) + Math.min(2, Math.max(0, families - 1) / 2.0);
        return (int) Math.max(0, Math.min(10, Math.floor(n)));
    }

    /** The source's points: knowing the town, and its manners (a sour name counting in full, a sweet one to eight). */
    public static int part(int breadth, double manners) {
        int m = (int) Math.round(Math.max(-15, Math.min(8, manners)));
        return Math.max(-15, Math.min(16, breadth + m));
    }

    /** What a kind word is worth in manners: its strength, scaled by how many times today, a third more for a stranger. */
    public static double kindWorth(int strength, int nthToday, boolean firstMeeting) {
        return Math.max(0, strength) * 0.5 * diminish(nthToday) * (firstMeeting ? 1.3 : 1.0);
    }

    /** What a nasty one costs: its strength, more for every folk who saw it (half again each, twice at most), more to a friend. */
    public static double nastyCost(int strength, int witnesses, int affinityBefore) {
        double c = Math.abs(strength) * (1.0 + Math.min(1.0, 0.5 * witnesses));
        if (affinityBefore >= 40) c *= 1.25;
        return c;
    }

    /** The warmth (affinity) a kind word is worth to the one told: shy and grumpy folk warm slower; none past the day's third. */
    public static int warmth(int strength, int nthToday, boolean grumpy, boolean shy) {
        double w = (1 + strength) * diminish(nthToday);
        if (grumpy) w *= 0.5;
        if (shy) w *= 0.75;
        return (int) Math.round(w);
    }

    /** The cold a nasty word leaves: an insult six, a threat fifteen, a rude remark three; grumpy folk take it worse. */
    public static int hurt(Tone tone, boolean grumpy) {
        int h = switch (tone) {
            case THREAT -> 15;
            case INSULT -> 7;
            case RUDE -> 3;
            default -> 0;
        };
        return grumpy ? h + h / 3 : h;
    }

    /** Signed influence delta words: "+2", "-3". */
    public static String signed(int n) {
        return (n > 0 ? "+" : "") + n;
    }

    /** The words of a phrase list, for the tests. */
    public static List<String> threatsForTests() {
        return new ArrayList<>(List.of(THREATS));
    }
}
