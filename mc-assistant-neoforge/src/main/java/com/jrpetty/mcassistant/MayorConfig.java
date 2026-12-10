package com.jrpetty.mcassistant;

import com.jrpetty.mcassistant.entity.Standing;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * [mayor] A player in a town's government (serverconfig/mc_assistant-mayor-server.toml, per world): how many terms in a
 * row a player may lead one town, how far a player's influence must reach before it may stand, and the trust the town
 * must show in a player before it may even put its name forward for leader ([mayortrust] MayorPath: backers, days as a
 * citizen, its standing, service, a clean record). No command touches it: an admin edits the file. Read through safe
 * getters, so a test or an early start falls back to the defaults.
 */
public final class MayorConfig {

    private MayorConfig() {}

    /** The influence defaults (InfluenceMath.LEADER and COUNCIL). */
    static final int DEFAULT_LEADER = 60, DEFAULT_COUNCIL = 35;

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.IntValue TERM_LIMIT, LEADER_INFLUENCE, COUNCIL_INFLUENCE;
    static final ModConfigSpec.IntValue BACKERS_MIN, BACKERS_SHARE, BACKER_TRUST, CITIZEN_DAYS, CLEAN_DAYS;
    static final ModConfigSpec.EnumValue<Standing.Title> LEADER_STANDING;
    static final ModConfigSpec.BooleanValue SERVICE_FIRST;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Players in a town's government: standing for council and for leader, and holding office (entity/Influence, MayorDesk).").push("mayor");
        TERM_LIMIT = b.comment("The most terms in a row one player may lead the same town. 0 means no limit.")
            .defineInRange("termLimit", 0, 0, 20);
        LEADER_INFLUENCE = b.comment("The influence a player needs in a town before it may stand for its leader.")
            .defineInRange("leaderInfluence", DEFAULT_LEADER, 0, 150);
        COUNCIL_INFLUENCE = b.comment("The influence a player needs in a town before it may stand for its council, or ask for a seat.")
            .defineInRange("councilInfluence", DEFAULT_COUNCIL, 0, 150);
        b.pop();
        b.comment("[mayortrust] The trust a town must show in a player before it may even put its name forward for leader (mayor in a",
            "democracy; the top seat in the other forms, and the player next in line where nobody votes). Sitting leaders keep office.").push("trust");
        BACKERS_MIN = b.comment("The fewest townsfolk who must back a player's nomination (each trusting it personally).")
            .defineInRange("backersMin", 5, 0, 50);
        BACKERS_SHARE = b.comment("Or this share of the town's grown folk, in the hundred, whichever is more (never more than the town has).")
            .defineInRange("backersShare", 20, 0, 100);
        BACKER_TRUST = b.comment("How far a folk must trust a player (its own opinion of it, -100 to 100) to back it. Below it, a backer withdraws.")
            .defineInRange("backerTrust", 60, 0, 100);
        CITIZEN_DAYS = b.comment("The game days a player must have been a citizen of the town before it may stand.")
            .defineInRange("citizenDays", 7, 0, 120);
        LEADER_STANDING = b.comment("The lowest title the town must count a player before it may stand for leader (the council needs no more than before).")
            .defineEnum("leaderStanding", Standing.Title.HONOURED);
        SERVICE_FIRST = b.comment("Must a player have served the town first (a council seat, a post, the jury roll, the militia, the watch's oath, a master's title)?")
            .define("serviceFirst", true);
        CLEAN_DAYS = b.comment("The game days since a player's last conviction in the town before it may stand. Open cases and a scandal bar it too.")
            .defineInRange("cleanRecordDays", 10, 0, 120);
        b.pop();
        SPEC = b.build();
    }

    // ---- tests may set any of these over the file

    public static volatile Integer termLimitForTests;

    public static void resetForTests() {
        termLimitForTests = null;
    }

    public static int termLimit() { Integer t = termLimitForTests; return t != null ? t : read(TERM_LIMIT, 0); }
    public static int leaderInfluence() { return read(LEADER_INFLUENCE, DEFAULT_LEADER); }
    public static int councilInfluence() { return read(COUNCIL_INFLUENCE, DEFAULT_COUNCIL); }
    public static int backersMin() { return read(BACKERS_MIN, 5); }
    public static int backersShare() { return read(BACKERS_SHARE, 20); }
    public static int backerTrust() { return read(BACKER_TRUST, 60); }
    public static int citizenDays() { return read(CITIZEN_DAYS, 7); }
    public static Standing.Title leaderStanding() { return read(LEADER_STANDING, Standing.Title.HONOURED); }
    public static boolean serviceFirst() { return read(SERVICE_FIRST, true); }
    public static int cleanRecordDays() { return read(CLEAN_DAYS, 10); }

    private static <T> T read(ModConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T v = value.get();
            return v == null ? fallback : v;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
