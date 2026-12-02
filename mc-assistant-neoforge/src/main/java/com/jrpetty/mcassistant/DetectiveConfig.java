package com.jrpetty.mcassistant;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [detective] The crime-and-detective game's server settings (serverconfig/mc_assistant-detective-server.toml, per
 * world): how often folk turn to crime and which crimes, the mix of evidence crimes leave, whether the watch solves cases
 * nobody is working, and the bodies (who leaves one, how long it stays, how many at once, a player's body holding its
 * things). No command touches any of it: an admin edits the file. Read through safe getters so a test or an early
 * start-up falls back to the defaults; the tests may set some of them over the file.
 */
public final class DetectiveConfig {

    private DetectiveConfig() {}

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue ENABLED, MURDER, ASSAULT, WATCH_SOLVES, BODIES, BODIES_FOLK, BODIES_PLAYERS, BODIES_SOLDIERS,
        BODIES_MOBS, PLAYER_BODY_ITEMS;
    static final ModConfigSpec.DoubleValue RATE, BODY_MINUTES;
    static final ModConfigSpec.IntValue W_SINGLE, W_MEDIUM, W_OBVIOUS, W_SUBTLE, WATCH_DAYS, MAX_BODIES, MAX_BATTLE, BODY_DETAIL, STRIKES;

    /** [crimescene] A body's while: fifteen real minutes. A player's body holding its things waits longer, never past an hour. */
    public static final double DEFAULT_BODY_MINUTES = 15.0, MOST_PLAYER_BODY_MINUTES = 60.0;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Crime and the detective game: natural folk crime, clues, witnesses, the crime board and bodies (entity/Detective).").push("crime");
        ENABLED = b.comment("Folk now and then commit crimes of their own (shoplifting to murder) that leave clues to follow.").define("folkCrime", true);
        RATE = b.comment("How often: 1.0 is rare; 0 never; 3.0 a crime wave.").defineInRange("crimeRate", 1.0, 0.0, 5.0);
        ASSAULT = b.comment("Whether folk crime includes assault.").define("assault", true);
        MURDER = b.comment("Whether folk crime includes murder (the rarest of all, and only from a deep grudge or jealousy).").define("murder", true);
        b.pop();
        b.comment("The mix of evidence a crime leaves (any numbers: they are shares of the total).",
            "single: one kind of evidence only; medium: two or three; obvious: plenty, one of it naming the culprit;",
            "subtle: nothing points straight at anyone, but the faint clues intersect. Every case stays solvable.").push("evidence");
        W_SINGLE = b.defineInRange("single", 25, 0, 1000);
        W_MEDIUM = b.defineInRange("medium", 45, 0, 1000);
        W_OBVIOUS = b.defineInRange("obvious", 15, 0, 1000);
        W_SUBTLE = b.defineInRange("subtle", 15, 0, 1000);
        b.pop();
        b.comment("The watch, and players who work cases.").push("watch");
        WATCH_SOLVES = b.comment("The watch investigates a case nobody has taken on, and may solve it and make an arrest.").define("watchSolves", true);
        WATCH_DAYS = b.comment("Roughly how many in-game days the watch takes over a case before it is solved or goes cold.").defineInRange("watchDays", 2, 1, 14);
        STRIKES = b.comment("False accusations by a special constable before the watch takes back its badge.").defineInRange("falseAccusationStrikes", 3, 1, 20);
        b.pop();
        b.comment("Bodies: every death leaves one, until buried, taken by the undertaker, or timed out.").push("bodies");
        BODIES = b.define("bodies", true);
        BODIES_FOLK = b.comment("Folk who die leave a body.").define("folk", true);
        BODIES_PLAYERS = b.comment("Players who die leave a body.").define("players", true);
        BODIES_SOLDIERS = b.comment("Soldiers who fall in a battle leave a body (capped: battlefieldMax).").define("soldiers", true);
        BODIES_MOBS = b.comment("Other creatures (zombies, villagers...) leave a body.").define("mobs", false);
        PLAYER_BODY_ITEMS = b.comment("A player's body holds the things it died with (unless keepInventory is on), for its owner to take back.",
                "Such a body waits four times bodyMinutes for its owner, but never more than 60 minutes.")
            .define("playerBodyHoldsItems", false);
        // [crimescene] "bodyMinutes", not the old "minutes" (30): a new key so a server's existing file picks up the new default.
        BODY_MINUTES = b.comment("How long any body stays before the healer or the undertaker takes it away, in real minutes.",
                "A murder victim's body the coroner has not yet seen goes too: the coroner's word is written into the case file first.",
                "(This replaces the old 'minutes' key.)")
            .defineInRange("bodyMinutes", DEFAULT_BODY_MINUTES, 0.5, 600.0);
        MAX_BODIES = b.comment("The most bodies in the world at once (the oldest is taken away first).").defineInRange("max", 40, 1, 500);
        MAX_BATTLE = b.comment("The most soldiers' bodies at once.").defineInRange("battlefieldMax", 24, 0, 500);
        BODY_DETAIL = b.comment("Within this many blocks a body is drawn in full; beyond it, as a covered shape.").defineInRange("detailDistance", 32, 8, 128);
        b.pop();
        SPEC = b.build();
    }

    // ---- tests may set any of these over the file

    public static volatile Boolean enabledForTests, playerBodyItemsForTests;
    public static volatile Double rateForTests, bodyMinutesForTests;

    public static void resetForTests() {
        enabledForTests = null;
        playerBodyItemsForTests = null;
        rateForTests = null;
        bodyMinutesForTests = null;
    }

    public static boolean enabled() { Boolean t = enabledForTests; return t != null ? t : read(ENABLED, true); }
    public static double rate() { Double t = rateForTests; return t != null ? t : read(RATE, 1.0); }
    public static boolean murder() { return read(MURDER, true); }
    public static boolean assault() { return read(ASSAULT, true); }
    public static int[] weights() {
        return new int[]{ read(W_SINGLE, 25), read(W_MEDIUM, 45), read(W_OBVIOUS, 15), read(W_SUBTLE, 15) };
    }
    public static boolean watchSolves() { return read(WATCH_SOLVES, true); }
    public static int watchDays() { return read(WATCH_DAYS, 2); }
    public static int strikes() { return read(STRIKES, 3); }
    public static boolean bodies() { return read(BODIES, true); }
    public static boolean bodiesFolk() { return read(BODIES_FOLK, true); }
    public static boolean bodiesPlayers() { return read(BODIES_PLAYERS, true); }
    public static boolean bodiesSoldiers() { return read(BODIES_SOLDIERS, true); }
    public static boolean bodiesMobs() { return read(BODIES_MOBS, false); }
    public static boolean playerBodyItems() { Boolean t = playerBodyItemsForTests; return t != null ? t : read(PLAYER_BODY_ITEMS, false); }
    public static double bodyMinutes() { Double t = bodyMinutesForTests; return t != null ? t : read(BODY_MINUTES, DEFAULT_BODY_MINUTES); }
    public static int maxBodies() { return read(MAX_BODIES, 40); }
    public static int maxBattlefield() { return read(MAX_BATTLE, 24); }
    public static int bodyDetail() { return read(BODY_DETAIL, 32); }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T v = value.get();
            return v == null ? fallback : v;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }
}
