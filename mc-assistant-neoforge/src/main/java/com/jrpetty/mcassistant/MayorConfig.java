package com.jrpetty.mcassistant;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [mayor] A player in a town's government (serverconfig/mc_assistant-mayor-server.toml, per world): how many terms in a
 * row a player may lead one town, and how far a player's influence must reach before it may stand. No command touches it:
 * an admin edits the file. Read through safe getters, so a test or an early start falls back to the defaults.
 */
public final class MayorConfig {

    private MayorConfig() {}

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.IntValue TERM_LIMIT, LEADER_INFLUENCE, COUNCIL_INFLUENCE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Players in a town's government: standing for council and for leader, and holding office (entity/Influence, MayorDesk).").push("mayor");
        TERM_LIMIT = b.comment("The most terms in a row one player may lead the same town. 0 means no limit.")
            .defineInRange("termLimit", 0, 0, 20);
        LEADER_INFLUENCE = b.comment("The influence a player needs in a town before it may stand for its leader.")
            .defineInRange("leaderInfluence", 45, 0, 150);
        COUNCIL_INFLUENCE = b.comment("The influence a player needs in a town before it may stand for its council, or ask for a seat.")
            .defineInRange("councilInfluence", 30, 0, 150);
        b.pop();
        SPEC = b.build();
    }

    // ---- tests may set any of these over the file

    public static volatile Integer termLimitForTests;

    public static void resetForTests() {
        termLimitForTests = null;
    }

    public static int termLimit() { Integer t = termLimitForTests; return t != null ? t : read(TERM_LIMIT, 0); }
    public static int leaderInfluence() { return read(LEADER_INFLUENCE, 45); }
    public static int councilInfluence() { return read(COUNCIL_INFLUENCE, 30); }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T v = value.get();
            return v == null ? fallback : v;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
