package com.jrpetty.mcassistant;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [mayormind] A town's mind and how it judges its leader (serverconfig/mc_assistant-townmind-server.toml, per world):
 * whether manners count toward influence, whether the town's verdict on its leader's policies moves a player leader's
 * approval, whether folk leaders set the industries' pay by their own sums, and how many hands a morning a better wage may
 * draw from one trade to another. No command touches it: an admin edits the file. Read through safe getters, so a test or an
 * early start falls back to the defaults.
 */
public final class TownMindConfig {

    private TownMindConfig() {}

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue MANNERS, FIT_APPROVAL, AI_WAGES;
    static final ModConfigSpec.IntValue MOVERS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("A town's mind: manners and influence, wages by industry, and how the town judges its leader (entity/TownMind).").push("townmind");
        MANNERS = b.comment("Kind words, insults and friends made in talk count toward a player's influence (the Friends and manners source).")
            .define("manners", true);
        FIT_APPROVAL = b.comment("How well the leader's policies and style fit the town's mind moves a player leader's approval each morning.")
            .define("fitMovesApproval", true);
        AI_WAGES = b.comment("Folk leaders set each industry's pay by their own sums each morning.")
            .define("aiWages", true);
        MOVERS = b.comment("Hands a morning a better-paid trade that is short may draw from a trade with enough.")
            .defineInRange("moversADay", 1, 0, 5);
        b.pop();
        SPEC = b.build();
    }

    public static boolean mannersOn() { return read(MANNERS, true); }
    public static boolean fitMovesApproval() { return read(FIT_APPROVAL, true); }
    public static boolean aiWages() { return read(AI_WAGES, true); }
    public static int moversADay() { return read(MOVERS, 1); }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T v = value.get();
            return v == null ? fallback : v;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
