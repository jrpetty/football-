package com.jrpetty.mcassistant.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [siege] The siege engines' settings on a player's own computer (config/mc_assistant-siege-client.toml): whether the
 * ground shakes under a nearby impact and how hard, whether a far crash is heard late (as sound travels), and whether
 * "watch the shot" starts on for the engines this player fires.
 */
public final class SiegeClientConfig {

    private SiegeClientConfig() {}

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue SHAKE, ECHO, WATCH;
    static final ModConfigSpec.DoubleValue SHAKE_STRENGTH;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Siege engines, as this computer shows them.").push("siege");
        SHAKE = b.comment("Shake the view when a shot lands (or a cannon fires) near you.").define("screenShake", true);
        SHAKE_STRENGTH = b.comment("How hard the view shakes (1.0 as made; 0.25 gentle; 2.0 violent).").defineInRange("shakeStrength", 1.0, 0.0, 3.0);
        ECHO = b.comment("Hear a far crash late, as sound travels (and again off the hills).").define("distantEcho", true);
        WATCH = b.comment("Start with 'Watch the shot' on: the camera follows each shot you fire, then comes back.").define("watchShot", false);
        b.pop();
        SPEC = b.build();
    }

    static boolean shake() { return read(SHAKE, true); }
    static double shakeStrength() { return read(SHAKE_STRENGTH, 1.0); }
    static boolean echo() { return read(ECHO, true); }
    static boolean watch() { return read(WATCH, false); }

    private static <T> T read(ModConfigSpec.ConfigValue<T> v, T fallback) {
        try {
            T t = v.get();
            return t == null ? fallback : t;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
