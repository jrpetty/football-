package com.jrpetty.mcassistant;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [mayorduty] The leader's job (serverconfig/mc_assistant-mayorduty-server.toml, per world): the morning docket, the standing
 * duties, the town's troubles and what neglect leads to. No command touches it: an admin edits the file. Read through safe
 * getters, so a test or an early start falls back to the defaults.
 */
public final class MayorDutyConfig {

    private MayorDutyConfig() {}

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue DOCKET, DUTIES, TROUBLES, AI_TROUBLES;
    static final ModConfigSpec.IntValue DOCKET_MOST, TROUBLE_ODDS, RECALL_AT, NO_CONFIDENCE_AT;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("The leader's job: the morning's order of the day, the standing duties, the town's troubles (entity/MayorDuty).").push("mayorduty");
        DOCKET = b.comment("A player who leads gets an order of the day each morning: petitions, disputes, sign-offs, the court, visitors, ceremonies.")
            .define("docket", true);
        DOCKET_MOST = b.comment("The most new items on one morning's docket (two at the least, when the town has that much going on).")
            .defineInRange("docketMost", 5, 2, 8);
        DUTIES = b.comment("The standing duties: the council meeting, the budget, surgery hours, the inspections, representing the town at market.")
            .define("duties", true);
        TROUBLES = b.comment("The town's troubles: famine, strikes, sickness, crime waves, debt, feuds, fire, bandits, housing, scandal, borders.")
            .define("troubles", true);
        AI_TROUBLES = b.comment("Troubles in towns the folk lead too, settled by their own leader and shown on the board.")
            .define("aiTroubles", true);
        TROUBLE_ODDS = b.comment("One morning in so many, a town with no trouble on may find one of the chance ones (a scandal, a feud, bandits...).")
            .defineInRange("troubleOdds", 9, 2, 100);
        RECALL_AT = b.comment("Neglect (a point for each thing left undone, worked off by doing the job) at which the town gets up a recall petition.")
            .defineInRange("neglectRecall", 8, 2, 50);
        NO_CONFIDENCE_AT = b.comment("Neglect at which the council moves no confidence (where it can).")
            .defineInRange("neglectNoConfidence", 12, 3, 60);
        b.pop();
        SPEC = b.build();
    }

    public static boolean docket() { return read(DOCKET, true); }
    public static int docketMost() { return read(DOCKET_MOST, 5); }
    public static boolean duties() { return read(DUTIES, true); }
    public static boolean troubles() { return read(TROUBLES, true); }
    public static boolean aiTroubles() { return read(AI_TROUBLES, true); }
    public static int troubleOdds() { return read(TROUBLE_ODDS, 9); }
    public static int neglectRecall() { return read(RECALL_AT, 8); }
    public static int neglectNoConfidence() { return read(NO_CONFIDENCE_AT, 12); }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T v = value.get();
            return v == null ? fallback : v;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
