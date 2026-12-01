package com.jrpetty.mcassistant.entity;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [harbour] The harbour's and the ships' server config (serverconfig/mc_assistant-harbour-server.toml): whether ships move
 * at all, how many there may be, how many may be under sail at once near players, and the sea's risks.
 */
public final class HarbourConfig {

    private HarbourConfig() {}

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue MOVEMENT;
    static final ModConfigSpec.IntValue MAX_SHIPS, MAX_UNDER_SAIL, WRECK, INSURANCE;
    static final ModConfigSpec.DoubleValue PASSAGE_SCALE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Harbours and ships: the towns' ports, their merchant ships and fishing smacks.").push("harbour");
        MOVEMENT = b.comment("Let ships sail as moving ships where players can see them (warped out, setting sail, coming in). Off, ships",
                "stay as blocks at their berths and their voyages are kept in the books alone: a ship is simply at her next port",
                "when she gets there. Turn it off on a busy server to save the moving ships' cost.")
            .define("shipMovement", true);
        MAX_SHIPS = b.comment("The most ships there may be in the world, all towns together (built, afloat or on the slip).")
            .defineInRange("maxShips", 24, 0, 500);
        MAX_UNDER_SAIL = b.comment("The most ships under sail as moving ships at once; the rest come and go in the books.")
            .defineInRange("maxUnderSail", 4, 0, 64);
        WRECK = b.comment("The chance in a hundred that a ship is lost on a voyage (twice that for one in poor repair). 0: never.")
            .defineInRange("wreckChancePercent", 2, 0, 100);
        INSURANCE = b.comment("What insuring a ship's cargo costs a voyage, in the hundred of its worth.")
            .defineInRange("insurancePercent", 5, 0, 100);
        PASSAGE_SCALE = b.comment("With a player aboard, a ship really sails her course to her port of call, the chunks along it loaded ahead of",
                "her: this many times her ordinary speed (1 = her own pace; the passage can still be skipped from the Harbour page).")
            .defineInRange("passageTimeScale", 3.0, 1.0, 8.0);
        b.pop();
        SPEC = b.build();
    }

    private static volatile Boolean movementForTests;
    private static volatile Integer wreckForTests;

    public static void movementForTests(Boolean on) { movementForTests = on; }
    public static void wreckForTests(Integer pct) { wreckForTests = pct; }

    public static boolean movement() {
        Boolean t = movementForTests;
        return t != null ? t : read(MOVEMENT, true);
    }

    public static int maxShips() { return read(MAX_SHIPS, 24); }
    public static int maxUnderSail() { return read(MAX_UNDER_SAIL, 4); }

    public static int wreckChance() {
        Integer t = wreckForTests;
        return t != null ? t : read(WRECK, 2);
    }

    public static int insurancePercent() { return read(INSURANCE, 5); }

    private static volatile Double passageScaleForTests;

    public static void passageScaleForTests(Double x) { passageScaleForTests = x; }

    /** How many times her own speed a ship sails a passage with a player aboard. */
    public static double passageScale() {
        Double t = passageScaleForTests;
        return t != null ? t : read(PASSAGE_SCALE, 3.0);
    }

    private static <T> T read(ModConfigSpec.ConfigValue<T> v, T fallback) {
        try {
            return SPEC.isLoaded() ? v.get() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
