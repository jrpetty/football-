package com.jrpetty.mcassistant.entity.siege;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [siege] The siege engines' server settings (serverconfig/mc_assistant-siege-server.toml, per world): whether a shot breaks
 * blocks at all, where it never does (round the world's spawn; a town's ground, unless the engine's side is at war with
 * it), whether a player may throw at all outside a war, the widest hole a shot may make, the most engines in one battle,
 * the wind, and how much of what is knocked down drops. No command touches any of it: an admin edits the file. Read
 * through safe getters, so a test or an early start falls back to the defaults; tests may set any of it over the file.
 */
public final class SiegeConfig {

    private SiegeConfig() {}

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue DAMAGE, PLAYER_USE, WIND, CLAIMS, WALLS;
    static final ModConfigSpec.IntValue SPAWN_RADIUS, MAX_ENGINES, DEBRIS, BREACH_WIDTH;
    static final ModConfigSpec.DoubleValue MAX_RADIUS, DROPS, SECTION_STRENGTH;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Siege engines: trebuchets, mangonels, ballistas, cannons and battering rams (entity/siege).").push("siege");
        DAMAGE = b.comment("Whether a siege engine's shot (or a ram) damages and breaks blocks at all. Off, shots still strike bodies.")
            .define("siegeDamage", true);
        PLAYER_USE = b.comment("Whether a player may break blocks with an engine outside a war (in the wild only: a town's ground is never",
                "struck except by a side at war with it).")
            .define("playerUseOutsideWar", true);
        CLAIMS = b.comment("Whether a town's ground (and the ground it holds) is safe from every engine but those of a side at war with it.")
            .define("respectClaims", true);
        SPAWN_RADIUS = b.comment("No block is damaged within this many blocks of the world's spawn.")
            .defineInRange("protectedSpawnRadius", 32, 0, 1024);
        MAX_RADIUS = b.comment("The widest a shot's hole may be, in blocks (the largest shots are about 2.6).")
            .defineInRange("maxBlastRadius", 3.0, 0.5, 6.0);
        MAX_ENGINES = b.comment("The most engines one side may have at one battle (and one town in the field), for the server's sake.")
            .defineInRange("maxEnginesPerBattle", 6, 1, 32);
        WIND = b.comment("Whether the wind leans on a shot in flight (a few blocks at long range).")
            .define("wind", true);
        DEBRIS = b.comment("Falling chunks thrown up by each impact (short-lived falling blocks): 0 for none.")
            .defineInRange("debrisPerImpact", 6, 0, 24);
        DROPS = b.comment("The share of the blocks a shot breaks that drop as items (the rest is rubble and dust).")
            .defineInRange("blockDrops", 0.25, 0.0, 1.0);
        WALLS = b.comment("Whether a wall wears down under repeated hits and a worn-out stretch of it gives way as a whole (a breach).",
                "Off, only the blocks a shot breaks outright come down.")
            .define("wallsWearDown", true);
        SECTION_STRENGTH = b.comment("What a stretch of wall (three blocks along, its full height) takes before it gives way. A cannonball",
                "into dressed stone does about 26, a trebuchet's stone 20, a mangonel's 12, a ballista bolt 5; softer walls take more,",
                "harder ones less. Obsidian and bedrock never wear.")
            .defineInRange("wallSectionStrength", 100.0, 10.0, 5000.0);
        BREACH_WIDTH = b.comment("How wide a breach is when a stretch of wall gives way, in blocks.")
            .defineInRange("breachWidth", 5, 3, 9);
        b.pop();
        SPEC = b.build();
    }

    public static volatile Boolean damageForTests, playerUseForTests, windForTests, claimsForTests;
    public static volatile Integer spawnRadiusForTests;
    public static volatile Double sectionStrengthForTests;

    public static void resetForTests() {
        damageForTests = null;
        playerUseForTests = null;
        windForTests = null;
        claimsForTests = null;
        spawnRadiusForTests = null;
        sectionStrengthForTests = null;
    }

    public static boolean damage() { Boolean t = damageForTests; return t != null ? t : read(DAMAGE, true); }
    public static boolean playerUse() { Boolean t = playerUseForTests; return t != null ? t : read(PLAYER_USE, true); }
    public static boolean claims() { Boolean t = claimsForTests; return t != null ? t : read(CLAIMS, true); }
    public static boolean wind() { Boolean t = windForTests; return t != null ? t : read(WIND, true); }
    public static int spawnRadius() { Integer t = spawnRadiusForTests; return t != null ? t : read(SPAWN_RADIUS, 32); }
    public static double maxRadius() { return read(MAX_RADIUS, 3.0); }
    public static int maxEngines() { return read(MAX_ENGINES, 6); }
    public static int debris() { return read(DEBRIS, 6); }
    public static double drops() { return read(DROPS, 0.25); }
    public static boolean walls() { return read(WALLS, true); }
    public static double sectionStrength() { Double t = sectionStrengthForTests; return t != null ? t : read(SECTION_STRENGTH, 100.0); }
    public static int breachWidth() { return read(BREACH_WIDTH, 5); }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T v = value.get();
            return v == null ? fallback : v;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
