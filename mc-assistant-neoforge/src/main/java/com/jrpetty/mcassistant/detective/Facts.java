package com.jrpetty.mcassistant.detective;

import java.util.Locale;
import java.util.UUID;

/**
 * [detective] A person as they really were at a given moment: what anybody could have seen of them, and nothing else.
 * Taken from the folk's own data the moment a deed is done (entity/Misdeeds), for the culprit and for every grown folk
 * of the town (the suspects), so a witness's words, a clue's pointer and the board's suspect filter all read the same
 * truth, and none of it can drift if the culprit changes its clothes afterwards.
 *
 * <p>Kept free of Minecraft types, so the plain tests can hold it to account.
 *
 * @param height  0 short, 1 on the short side, 2 middling, 3 tall, 4 very tall
 * @param build   0 slim, 1 medium, 2 broad
 * @param tone    skin, 0 very fair .. 9 very dark (as Looks has it), -1 not known
 * @param hair    0..9 (Looks.HAIR_WORDS), 10 grey or white, -1 not known
 * @param facial  0 none .. 6 (Looks.FACIAL_WORDS)
 * @param trade   the trade whose clothes it wore (StationTask's name), "" plain clothes
 * @param outfit  those clothes in words ("a farmer's smock")
 * @param colour  its own colour (a dye id, 0..15), -1 none of its own
 * @param hooded  a hood or cowl up, hiding its hair and face
 * @param carrying what it had in its hands, in words, or ""
 * @param limp    hurt, and favouring a leg
 * @param boot    boot size (4..10)
 * @param homeX   where it lives (x, z), when {@code hasHome}
 * @param accounted asleep, or far off, at the hour of the deed (somebody could say so)
 * @param look    Looks' packed face, for the board's faces; 0 unknown
 * @param marks   Individual's marks, for the board's faces
 * @param player  [suspects] a player: its sex, age, face and hair are not known to the town (a witness never says them,
 *                and a lead about them can't rule it out); its clothes are its armour, its colour its dyed leather or skin
 */
public record Facts(UUID id, String name, boolean male, int age, int height, int build, int tone, int hair, int facial,
                    String trade, String outfit, int colour, boolean hooded, String carrying, boolean limp, int boot,
                    int homeX, int homeZ, boolean hasHome, boolean accounted, long look, int marks, boolean player) {

    /** A folk (every caller before players could be suspects). */
    public Facts(UUID id, String name, boolean male, int age, int height, int build, int tone, int hair, int facial,
                 String trade, String outfit, int colour, boolean hooded, String carrying, boolean limp, int boot,
                 int homeX, int homeZ, boolean hasHome, boolean accounted, long look, int marks) {
        this(id, name, male, age, height, build, tone, hair, facial, trade, outfit, colour, hooded, carrying, limp, boot, homeX, homeZ,
            hasHome, accounted, look, marks, false);
    }

    /** [suspects] The same person, accounted for at the hour or not. */
    public Facts accountedAs(boolean acc) {
        return new Facts(id, name, male, age, height, build, tone, hair, facial, trade, outfit, colour, hooded, carrying, limp, boot, homeX, homeZ,
            hasHome, acc, look, marks, player);
    }

    public static final String[] HEIGHT_WORDS = {"short", "on the short side", "of middling height", "tall", "very tall"};
    public static final String[] HEIGHT_COARSE = {"shortish", "middling height", "tallish"};
    public static final String[] BUILD_WORDS = {"slim", "medium-built", "broad"};
    public static final String[] AGE_WORDS = {"young", "middle-aged", "older"};
    public static final String[] TONE_WORDS = {"very fair", "fair", "light", "light olive", "olive", "tan", "light brown", "brown",
        "dark brown", "very dark"};
    public static final String[] TONE_COARSE = {"fair-skinned", "olive-skinned", "dark-skinned"};
    public static final String[] HAIR_WORDS = {"black", "dark brown", "brown", "chestnut", "auburn", "red", "ginger", "blonde", "ash",
        "flaxen", "grey"};
    public static final String[] FACIAL_WORDS = {"clean-shaven", "stubble", "a moustache", "a beard", "a long beard", "sideburns", "a goatee"};
    /** The dye colours by id, as the game numbers them. */
    public static final String[] COLOUR_WORDS = {"white", "orange", "magenta", "light blue", "yellow", "lime", "pink", "grey",
        "light grey", "cyan", "purple", "blue", "brown", "green", "red", "black"};

    public int heightCoarse() { return height <= 1 ? 0 : height == 2 ? 1 : 2; }

    public int ageBand() { return age < 25 ? 0 : age < 50 ? 1 : 2; }

    public int toneCoarse() { return tone < 0 ? -1 : tone <= 3 ? 0 : tone <= 6 ? 1 : 2; }

    public String sexWord() { return player ? "person" : male ? "man" : "woman"; }

    public String colourWord() { return colour < 0 || colour >= COLOUR_WORDS.length ? "" : COLOUR_WORDS[colour]; }

    public String hairWord() { return hair < 0 || hair >= HAIR_WORDS.length ? "" : HAIR_WORDS[hair]; }

    /** "Tall and broad, in a farmer's smock (red)": the gist, as a description card has it. */
    public String gist() {
        StringBuilder sb = new StringBuilder();
        sb.append(cap(player ? "a player" : male ? "a man" : "a woman")).append(", ").append(HEIGHT_WORDS[clamp(height, 0, 4)]).append(", ")
            .append(BUILD_WORDS[clamp(build, 0, 2)]);
        if (!outfit.isEmpty()) sb.append(", in ").append(outfit);
        if (colour >= 0) sb.append(" (").append(colourWord()).append(")");
        return sb.toString();
    }

    /** A boot's size from a person's height, sex and build: the same person always leaves the same print. */
    public static int bootOf(boolean male, int height, int build) {
        return clamp(4 + height + (male ? 2 : 0) + (build == 2 ? 1 : 0), 4, 10);
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    static String cap(String s) {
        return s == null || s.isEmpty() ? "" : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
