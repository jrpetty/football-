package com.jrpetty.mcassistant.village;

import java.util.regex.Pattern;

/**
 * [words429] The last look at a sentence before it is said or goes in the news. Most of them are put together out of a number and the name of a
 * thing, and "There, a iron boots" and "picked up 1 items" came out of it, a hundred places over. Put right here, once: the article before a
 * vowel, the things that come in pairs, and one of anything. No Minecraft in it, so the unit tests can read it.
 */
public final class Wording {

    private Wording() {}

    /** A word that starts with a vowel's sound: not "one", "once", "useful", "unit", "ewe", nor the small words after the letter A itself. */
    private static final String VOWEL = "(?=(?:[aio]|e(?!u|we)|u(?!s|k|t|ni))(?!ne\\b|nce\\b|ne-))(?!(?:and|or|is|at|of|in|on|as|if|it|are|am)\\b)";
    private static final String BEGINS = "(?:^|(?<=[.!?:*\"\\u2014] ))";
    private static final Pattern A_VOWEL = Pattern.compile("(?<![\\w'])a " + VOWEL), CAP_A_VOWEL = Pattern.compile(BEGINS + "A " + VOWEL);
    private static final Pattern AN_CONSONANT = Pattern.compile("(?<![\\w'])an (?=[bcdfgjklmnpqrstvwyz][a-z])"),
        CAP_AN_CONSONANT = Pattern.compile(BEGINS + "An (?=[bcdfgjklmnpqrstvwyz][a-z])");
    /** What comes in pairs, and what it may be made of or like. */
    private static final Pattern PAIR = Pattern.compile("(?<![\\w'])([Aa])n? ((?:(?:old|new|good|fine|spare|sturdy|worn|warm|leather|iron|golden|gold|"
        + "diamond|chainmail|netherite|copper|dyed|red|blue|green|black|white|brown|grey|magenta) )*)(boots|leggings|shears|trousers|gloves)\\b(?!-| maker| seller)");
    /** One of a thing told by the many ("1 items"): not 1.1 items or 21, nor what is left of "day 1". */
    private static final Pattern ONE = Pattern.compile("(?<![\\d.,:/#-])(?<!day |Day |level |Level |ring |stage |number |No |year )\\b1 ((?!of|in|and|or|by|to|for|per)[a-z]+ )?"
        + "(item|crop|log|plank|part|block|day|night|week|hour|minute|coin|sapling|egg|tree|bed|house|step|door|share|ingot|brick|seed|stone|meal|ration|"
        + "crate|stall|field|animal|cow|chicken|pig|horse|lamb|torche|batche|loave)s\\b");

    public static String tidy(String s) {
        if (s == null || s.length() < 3) return s;
        if (s.indexOf("1 ") >= 0) {
            s = ONE.matcher(s).replaceAll(m -> "1 " + (m.group(1) == null ? "" : m.group(1)) + switch (m.group(2)) {
                case "torche" -> "torch";
                case "batche" -> "batch";
                case "loave" -> "loaf";
                default -> m.group(2);
            });
        }
        if (s.contains("a ") || s.contains("an ") || s.contains("A ") || s.contains("An ")) {
            s = PAIR.matcher(s).replaceAll("$1 pair of $2$3");
            s = A_VOWEL.matcher(s).replaceAll("an ");
            s = CAP_A_VOWEL.matcher(s).replaceAll("An ");
            s = AN_CONSONANT.matcher(s).replaceAll("a ");
            s = CAP_AN_CONSONANT.matcher(s).replaceAll("A ");
        }
        return s;
    }
}
