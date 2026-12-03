package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Factions.Party;
import com.jrpetty.mcassistant.entity.Gazette.Desk;

import java.util.Locale;
import java.util.Random;

/**
 * [wpd] What the paper says and how it says it (Press): its headlines, framed by the desk a story comes from and leant on
 * by its editor's party; the editor's leader; its motto; the folk's letters; the readers quoting it; the classifieds'
 * openings. Six ways or more to say each, in the paper's own dry voice. Pure text, no world: a test reads it as is.
 */
public final class PressLines {

    private PressLines() {}

    // ------------------------------------------------------------------ headlines

    /** Plain frames by desk: "{F}" the fact capitalised, "{f}" as it stands. */
    public static final String[][] FRAMES = {
        // TOWN
        { "{F}", "In town: {f}", "{F}, and the town took note", "News from the square: {f}", "{F}. Neighbours confirm it", "Yesterday, in brief: {f}" },
        // CIVIC
        { "{F}", "From the hall: {f}", "{F}, the record shows", "Council matters: {f}", "{F}. The minutes say as much", "Official: {f}" },
        // TRADE
        { "{F}", "Market report: {f}", "{F}, say the books", "On the counters: {f}", "{F}. Prices noted", "Trade: {f}" },
        // CRIME
        { "{F}", "The watch reports: {f}", "{F}, the court heard", "Law and order: {f}", "{F}. The watch house confirms", "From the cells: {f}" },
        // WAR
        { "{F}", "The war: {f}", "{F}, it is reported", "From the front: {f}", "{F}. Arms are noted", "Under arms: {f}" },
        // CULTURE
        { "{F}", "About town: {f}", "{F}, and well attended", "Leisure: {f}", "{F}. Reviews were mixed", "The arts: {f}" },
    };

    /** An editor's warm frame for a story on the desk its party cares for. */
    public static final String[][] WARM = {
        // HEARTH
        { "Good news for every hearth: {f}", "{F}. Families will be glad", "At last, a kindness: {f}", "{F}, as the Courier always said it would",
            "A fuller larder: {f}", "{F}. The kettle can go on" },
        // LEDGER
        { "Business booming: {f}", "{F}. The counters are busy", "Sound money: {f}", "{F}, and the market thanks nobody but itself",
            "Trade as it should be: {f}", "{F}. The till rings" },
        // LANTERN
        { "Forward: {f}", "{F}. Progress, at its usual pace", "Light in the next age: {f}", "{F}, and the town is the cleverer for it",
            "The schoolroom approves: {f}", "{F}. Somebody read a book" },
        // WATCH
        { "The watch delivers: {f}", "{F}. Order kept", "Sound walls, sound sleep: {f}", "{F}, and the roads are the safer for it",
            "Vigilance rewarded: {f}", "{F}. The lanterns stayed lit" },
        // OLD_ROAD
        { "As it always was: {f}", "{F}. The old ways hold", "Customs kept: {f}", "{F}, as our grandparents would have wished",
            "Tradition stands: {f}", "{F}. Nothing new, thankfully" },
        // GREENWOOD
        { "A merrier town: {f}", "{F}. The commons rejoice", "Rest well earned: {f}", "{F}, and nobody worked too hard for it",
            "Green and pleasant: {f}", "{F}. A good day for it" },
    };

    /** The headline for a story: the editor's warm frame when its desk is the party's, else the desk's plain frame. */
    public static String headline(Party lean, Desk desk, String fact, Random r) {
        String f = shorten(fact, 60);
        String[] frames = desk == caresFor(lean) ? WARM[lean.ordinal()] : FRAMES[desk.ordinal()];
        String frame = frames[r.nextInt(frames.length)];
        return fill(frame, f);
    }

    /** The desk each party's paper leads with when it can. */
    public static Desk caresFor(Party p) {
        return switch (p) {
            case HEARTH -> Desk.TOWN;
            case LEDGER -> Desk.TRADE;
            case LANTERN -> Desk.CULTURE;
            case WATCH -> Desk.CRIME;
            case OLD_ROAD -> Desk.CIVIC;
            case GREENWOOD -> Desk.CULTURE;
        };
    }

    static String fill(String frame, String f) {
        String low = f.isEmpty() ? f : Character.toLowerCase(f.charAt(0)) + f.substring(1);
        if (f.length() > 1 && Character.isUpperCase(f.charAt(0)) && Character.isLowerCase(f.charAt(1)) && f.contains(" ")) {
            // a name first ("Wren Ashby opened...") keeps its capital
            String first = f.substring(0, f.indexOf(' '));
            if (first.length() > 2 && !COMMON.contains(" " + first.toLowerCase(Locale.ROOT) + " ")) low = f;
        }
        String cap = f.isEmpty() ? f : Character.toUpperCase(f.charAt(0)) + f.substring(1);
        return frame.replace("{F}", cap).replace("{f}", low);
    }

    private static final String COMMON = " the a an one two three four five six seven eight nine ten nobody nothing yesterday today ";

    /** A fact cut to a headline's length at a word, its full stop dropped. */
    public static String shorten(String s, int max) {
        String t = s.replaceAll("§.", "").trim();
        if (t.endsWith(".")) t = t.substring(0, t.length() - 1);
        if (t.length() <= max) return t;
        int cut = t.lastIndexOf(' ', max);
        return (cut > 20 ? t.substring(0, cut) : t.substring(0, max)) + "…";
    }

    // ------------------------------------------------------------------ the editor

    /** The editor's leader, a few dry lines in its party's voice. */
    public static final String[][] LEADERS = {
        // HEARTH
        { "A town is judged by its suppers. Ours, this week, were adequate. We ask for better.",
            "The Courier holds that every family needs a roof and a full pot. Neither is a luxury, whatever the Ledger says.",
            "Rents are a topic. So is bread. We mention both because nobody else will.",
            "We do not ask for much: a warm house, a fed child, a neighbour who waves. The hall might manage two of three.",
            "Somebody, somewhere, is doing the sums on the larder. We hope they carry the one.",
            "It costs little to be kind. It costs a little more to be kind with a budget. We recommend it anyway." },
        // LEDGER
        { "Taxes are a cost like any other, except that nobody chose them. We note the rate and move on.",
            "Trade was brisk. The Courier takes no credit, and asks the council to take none either.",
            "A busy market is the best policy the hall never wrote. We ask it to keep not writing it.",
            "The till, unlike the council, does not lie. Our readers may draw their own conclusions.",
            "Prices go up and prices come down. The Courier advises patience and a sharp pencil.",
            "We have read the budget so you need not. It could be shorter. So could most things." },
        // LANTERN
        { "The next age will not build itself, though some on the council appear to be waiting for it to.",
            "The library lent more books this week than last. We consider this the week's real news.",
            "A school is cheaper than a jail. We have checked the figures twice, as a schoolteacher would.",
            "Progress is slow, uneven and occasionally on fire. It remains the only direction worth going.",
            "Somebody invented something. We are not sure what. We are in favour.",
            "Ignorance is free. That is the best that can be said of it." },
        // WATCH
        { "A quiet night is not luck. It is a guard who stayed awake. We thank them, briefly, as they prefer.",
            "The walls stand. The Courier would like them to go on standing, and says so in print.",
            "Crime does not pay. The watch does, and is worth every coin of it.",
            "We note another arrest and sleep the better for it. Our readers may do the same.",
            "Lock your door, light your lantern, and support the watch. In that order.",
            "Order is dull. Disorder is duller, and louder. We prefer the first." },
        // OLD_ROAD
        { "There is nothing wrong with this town that leaving it alone would not mend.",
            "The old customs were good enough for our grandparents. Our grandparents were not fools, merely old.",
            "We are told change is coming. We have asked it to wipe its feet.",
            "The festival was kept, the dead were remembered, and nobody invented anything. A good week.",
            "Novelty is a fine thing in a pie. In a council, less so.",
            "We report the news. We do not necessarily approve of it." },
        // GREENWOOD
        { "Rest is not idleness. It is what makes the work bearable. The Courier is taking the afternoon off to prove it.",
            "The commons were green and full of folk doing nothing much. We call that a success.",
            "A town that cannot enjoy itself has misunderstood what a town is for.",
            "The tavern was busy. The square was busy. The council was, as usual, busy with something else.",
            "We ask for one more rest day. Then we will ask for another. It is a long campaign.",
            "Work hard, by all means. Then stop. The second part is where most of us fall down." },
    };

    public static String leader(Party lean, Random r) {
        String[] l = LEADERS[lean.ordinal()];
        return l[r.nextInt(l.length)];
    }

    /** The motto under the masthead, one a paper (by its name). */
    public static final String[][] MOTTOES = {
        { "For every hearth", "A roof, a pot, a paper", "Fed, housed and informed", "Printed by the fire", "Kind, mostly", "News you can eat by" },
        { "Sound money, sound news", "The till does not lie", "Read it, then trade on it", "Brisk since we opened", "Figures first", "Worth every penny, and only a penny" },
        { "Light for the next age", "Read more", "Facts, carefully", "Ahead of its time, slightly", "The schoolroom's paper", "Lit by a better lamp" },
        { "Vigilant since day one", "Lock up, then read", "All quiet, we hope", "The lanterns stay lit", "Printed behind sound walls", "Order, in print" },
        { "As it always was", "Established, obviously", "Nothing new under the sun", "The old road, the long view", "Kept as it was", "Mind the customs" },
        { "Greener every week", "Printed at leisure", "Read it on the commons", "No rush", "The merrier paper", "A day off, in print" },
    };

    public static String motto(Party lean, String paperName) {
        String[] m = MOTTOES[lean.ordinal()];
        return m[Math.floorMod(paperName.hashCode(), m.length)];
    }

    /** What a party's paper calls its line, in a word for the masthead's corner. */
    public static String lineWords(Party p) {
        return switch (p) {
            case HEARTH -> "leans to the Hearth";
            case LEDGER -> "leans to the Ledger";
            case LANTERN -> "leans to the Lantern";
            case WATCH -> "leans to the Watch";
            case OLD_ROAD -> "leans to the Old Road";
            case GREENWOOD -> "leans to the Greenwood";
        };
    }

    // ------------------------------------------------------------------ letters

    /** A letter's topics: the key, its words, the party its "for" helps, the party its "against" helps. */
    public enum Topic {
        TAXES("taxes", "the taxes", Party.WATCH, Party.LEDGER),
        BUDGET("budget", "the budget", Party.HEARTH, Party.LEDGER),
        WATCH("watch", "the watch", Party.WATCH, Party.GREENWOOD),
        SCHOOLING("schooling", "schooling", Party.LANTERN, Party.OLD_ROAD),
        HOMES("homes", "homes and rents", Party.HEARTH, Party.LEDGER),
        REST("rest", "rest days", Party.GREENWOOD, Party.LEDGER),
        CUSTOMS("customs", "the old customs", Party.OLD_ROAD, Party.LANTERN);

        public final String key, words;
        public final Party forParty, againstParty;

        Topic(String key, String words, Party forParty, Party againstParty) {
            this.key = key;
            this.words = words;
            this.forParty = forParty;
            this.againstParty = againstParty;
        }

        public Party helps(boolean inFavour) {
            return inFavour ? forParty : againstParty;
        }

        public static Topic of(String key) {
            for (Topic t : values()) if (t.key.equalsIgnoreCase(key)) return t;
            return TAXES;
        }

        /** The topic a party's folk write in about most. */
        public static Topic ofParty(Party p) {
            return switch (p) {
                case HEARTH -> HOMES;
                case LEDGER -> TAXES;
                case LANTERN -> SCHOOLING;
                case WATCH -> WATCH;
                case OLD_ROAD -> CUSTOMS;
                case GREENWOOD -> REST;
            };
        }
    }

    /** A folk's letter on a topic, for or against: six ways each. */
    public static String folkLetter(Topic t, boolean inFavour, Random r) {
        String w = t.words;
        String[] pro = {
            "Sir, I write in support of " + w + ". I have thought about it at length, and my opinion has not changed.",
            "Sir, more " + w + ", please. That is the whole of my letter. I am a busy person.",
            "Sir, I see " + w + " mentioned again. Good. Keep mentioning it until the hall listens.",
            "Sir, my neighbour disagrees with me about " + w + ". My neighbour is wrong, and I would like that in print.",
            "Sir, I have nothing against change in general, but in the matter of " + w + " I am heartily in favour.",
            "Sir, a word for " + w + ". It has done this town no harm and some good, which is more than I can say for the weather." };
        String[] con = {
            "Sir, I write against " + w + ". I have written before. I shall write again.",
            "Sir, enough about " + w + ". Some of us have work to do.",
            "Sir, who asked for more " + w + "? Not I. Not anybody I have met. Not my dog.",
            "Sir, I am told " + w + " is for our own good. So, I am told, is cabbage.",
            "Sir, the hall spends a great deal of breath on " + w + ". I would rather it spent less of my coin.",
            "Sir, I have read the arguments for " + w + " with interest and remain entirely unconvinced." };
        String[] l = inFavour ? pro : con;
        return l[r.nextInt(l.length)];
    }

    /** The heading a letter is printed under. */
    public static String letterHeading(Topic t, boolean inFavour, Random r) {
        String[] h = inFavour ? new String[]{ "In defence of " + t.words, "More " + t.words + ", please", "A word for " + t.words,
            "On " + t.words + ", in favour", "Support for " + t.words, "Why " + t.words + " matters" }
            : new String[]{ "Against " + t.words, "Enough of " + t.words, "A word against " + t.words, "On " + t.words + ", unconvinced",
            "No more " + t.words, "The trouble with " + t.words };
        return h[r.nextInt(h.length)];
    }

    /** The paper's reply to a letter it will not print (said to the player who wrote it). */
    public static String declined(String editor, Random r) {
        String[] l = { editor + " read your letter and put it in a drawer. It may come out again. It may not.",
            "The Courier thanks you for your letter, which it will not be printing.",
            editor + " found your letter interesting, in the sense that it was not printed.",
            "No room in this issue, says " + editor + ", nor, it seems, in the next.",
            "Your letter was read with care by " + editor + " and returned without comment.",
            editor + " says the letters page is full. It is a small page." };
        return l[r.nextInt(l.length)];
    }

    /** A player's letter in print, said to it. */
    public static String printed(String paper, Random r) {
        String[] l = { "Your letter is in today's " + paper + ". Folk will have opinions.",
            "The " + paper + " printed your letter. It reads better in type.",
            "You are in the " + paper + "'s letters page this morning. Several people have mentioned it.",
            "Your letter ran in the " + paper + ". The editor fixed one comma.",
            "In print, in the " + paper + ": your letter. The town has read it over breakfast.",
            "The " + paper + " ran your letter. Somebody has already written in to disagree." };
        return l[r.nextInt(l.length)];
    }

    // ------------------------------------------------------------------ readers and fillers

    /** A reader quoting the day's headline. */
    public static String quoting(String paper, String headline, Random r) {
        String h = shorten(headline, 50);
        String low = h.isEmpty() ? h : Character.toLowerCase(h.charAt(0)) + h.substring(1);
        String[] l = { "The " + paper + " says " + low + ". I believe it.", "Read in the " + paper + ": " + low + ". Well, there it is.",
            "\"" + h + ".\" That's what the " + paper + " says.", "Did you see the " + paper + "? " + h + ".",
            "According to the " + paper + ", " + low + ". I'd have said so myself, given the chance.",
            "The " + paper + " has it that " + low + ". I read it twice." };
        return l[r.nextInt(l.length)];
    }

    /** The weather corner. */
    public static String weather(boolean rain, Random r) {
        String[] wet = { "Rain. Bring the washing in.", "Wet, and likely to stay so.", "Rain again. The ducks are pleased.",
            "Showers, then more showers.", "Damp. The Courier recommends a hat.", "Rain, as forecast by everybody's knees." };
        String[] dry = { "Fair. Nobody complained.", "Dry, with a chance of more dry.", "Clear skies. Make hay.",
            "Mild. A good day for the commons.", "Fine weather, briefly.", "Bright. The gulls approve." };
        String[] l = rain ? wet : dry;
        return l[r.nextInt(l.length)];
    }

    /** When the town had nothing to report. */
    public static String quietDay(Random r) {
        String[] l = { "Nothing happened, and the Courier was there to see it.", "A quiet day. We printed it anyway.",
            "No news is good news, and this is very good news.", "The town kept itself to itself.",
            "All calm. The editor went for a walk.", "Little to report. We report it." };
        return l[r.nextInt(l.length)];
    }

    /** The "Seen about town" column's opening, ahead of what the reporter saw with its own eyes. */
    public static String seenOpening(String reporter, Random r) {
        String[] l = { "Our reporter, " + reporter + ", saw:", reporter + " was there:", "Seen by " + reporter + ", with their own eyes:",
            "From " + reporter + "'s notebook:", reporter + " reports, having watched:", "As witnessed by " + reporter + ":" };
        return l[r.nextInt(l.length)];
    }

    /** What a firm's advert says. */
    public static String advert(String firm, String noun, Random r) {
        String[] l = { firm + ". The best " + noun + " in town, says " + firm + ".", "Visit " + firm + ". You could do worse.",
            firm + ": open today, and most days.", "Why go elsewhere? " + firm + " is right here.",
            firm + ". Quality, at a price.", "Ask for " + firm + " by name. They will be pleased." };
        return l[r.nextInt(l.length)];
    }
}
