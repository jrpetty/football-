package com.jrpetty.mcassistant.detective;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [detective] What one clue tells you about the culprit: a partial constraint, always true of the real culprit (it is
 * read off the culprit's own Facts when the clue is laid), so several weak ones intersect down to it and none can
 * lead you astray. A boot size, a heading from the scene, a trade's clothes, a colour, a hair colour, a sex or a build,
 * who had a reason (a motive's set), who could not be accounted for at the hour, or (the strong ones) a name.
 *
 * <p>Pure: no Minecraft types.
 */
public record Lead(Type type, int a, int b, String s, Set<UUID> set, String label) {

    public enum Type {
        /** a: 1 man, 0 woman. */
        SEX,
        /** a: coarse height 0..2. */
        HEIGHT,
        /** a: build 0..2. */
        BUILD,
        /** a: age band 0..2. */
        AGE,
        /** s: the trade (StationTask name) whose clothes. */
        TRADE,
        /** a: dye id. */
        COLOUR,
        /** a: hair 0..10. */
        HAIR,
        /** a..b: boot sizes. */
        BOOT,
        /** a, b: the scene's x and z; s: the heading in degrees (0 = south, as Minecraft's yaw); lives that way. */
        HEADING,
        /** set: those with the reason (owed the victim, had a grudge, wanted what they had). */
        MOTIVE,
        /** set: those accounted for at the hour (asleep, far off); the culprit is not among them. */
        UNACCOUNTED,
        /** a: a limp. */
        LIMP,
        /** set: the one person it names (goods in their chest, the trail to their door, a witness who knew them). */
        NAMED
    }

    public static Lead sex(boolean male) { return new Lead(Type.SEX, male ? 1 : 0, 0, "", Set.of(), male ? "a man" : "a woman"); }

    public static Lead height(int coarse) { return new Lead(Type.HEIGHT, coarse, 0, "", Set.of(), Facts.HEIGHT_COARSE[coarse]); }

    public static Lead build(int build) { return new Lead(Type.BUILD, build, 0, "", Set.of(), Facts.BUILD_WORDS[build]); }

    public static Lead age(int band) { return new Lead(Type.AGE, band, 0, "", Set.of(), Facts.AGE_WORDS[band]); }

    public static Lead trade(String trade, String outfit) {
        return new Lead(Type.TRADE, 0, 0, trade, Set.of(), outfit.isEmpty() ? "plain clothes" : outfit);
    }

    public static Lead colour(int dye) { return new Lead(Type.COLOUR, dye, 0, "", Set.of(), "wears " + Facts.COLOUR_WORDS[dye]); }

    public static Lead hair(int hair) { return new Lead(Type.HAIR, hair, 0, "", Set.of(), Facts.HAIR_WORDS[hair] + " hair"); }

    public static Lead boot(int lo, int hi) {
        return new Lead(Type.BOOT, lo, hi, "", Set.of(), lo == hi ? "boot size " + lo : "boot size " + lo + "-" + hi);
    }

    public static Lead heading(int x, int z, double degrees, String words) {
        return new Lead(Type.HEADING, x, z, Integer.toString((int) Math.round(degrees)), Set.of(), "lives " + words);
    }

    public static Lead motive(Set<UUID> who, String label) { return new Lead(Type.MOTIVE, 0, 0, "", Set.copyOf(who), label); }

    public static Lead unaccounted(Set<UUID> accounted, String label) {
        return new Lead(Type.UNACCOUNTED, 0, 0, "", Set.copyOf(accounted), label);
    }

    public static Lead limp() { return new Lead(Type.LIMP, 1, 0, "", Set.of(), "limping"); }

    public static Lead named(UUID who, String name) { return new Lead(Type.NAMED, 0, 0, name, Set.of(who), "points to " + name); }

    /** How far either side of a heading a home may lie and still be "that way". */
    public static final double HEADING_SLACK = 50.0;

    /** Does this person fit it? */
    public boolean admits(Facts f) {
        // [suspects] What the town can't know of a player (its sex, its age, its hair under the skin) can't rule it out.
        if (f.player() && (type == Type.SEX || type == Type.AGE || type == Type.HAIR)) return true;
        return switch (type) {
            case SEX -> (a == 1) == f.male();
            case HEIGHT -> f.heightCoarse() == a;
            case BUILD -> f.build() == a;
            case AGE -> f.ageBand() == a;
            case TRADE -> f.trade().equals(s);
            case COLOUR -> f.colour() == a;
            case HAIR -> f.hair() == a;
            case BOOT -> f.boot() >= a && f.boot() <= b;
            case HEADING -> !f.hasHome() || within(a, b, Double.parseDouble(s), f.homeX(), f.homeZ());
            case MOTIVE -> set.contains(f.id());
            case UNACCOUNTED -> !set.contains(f.id()) && !f.accounted();
            case LIMP -> f.limp();
            case NAMED -> set.contains(f.id());
        };
    }

    /** Is (x, z) within the slack of the heading from (cx, cz)? Too near to tell counts as within. */
    public static boolean within(int cx, int cz, double heading, int x, int z) {
        double dx = x - cx, dz = z - cz;
        if (dx * dx + dz * dz < 9) return true;
        double deg = Math.toDegrees(Math.atan2(-dx, dz));   // Minecraft's yaw: 0 south, 90 west, 180 north, 270 east
        double diff = Math.abs(((deg - heading) % 360 + 540) % 360 - 180);
        return diff <= HEADING_SLACK;
    }

    /** Minecraft's yaw from one point to another. */
    public static double headingOf(int fromX, int fromZ, int toX, int toZ) {
        return Math.toDegrees(Math.atan2(-(toX - fromX), toZ - fromZ));
    }

    /** "towards the east side": the compass word for a heading. */
    public static String compass(double heading) {
        String[] w = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        int i = (int) Math.floor(((heading % 360 + 360) % 360 + 22.5) / 45.0) % 8;
        return w[i];
    }

    /** The folk who fit every lead: the suspects the clues leave. */
    public static List<Facts> narrow(List<Facts> universe, List<Lead> leads) {
        List<Facts> out = new ArrayList<>();
        for (Facts f : universe) {
            boolean ok = true;
            for (Lead l : leads) if (!l.admits(f)) { ok = false; break; }
            if (ok) out.add(f);
        }
        return out;
    }

    /** Every lead fits this person (the planner's check, and the tests': no clue may point away from the culprit). */
    public static boolean allAdmit(List<Lead> leads, Facts f) {
        for (Lead l : leads) if (!l.admits(f)) return false;
        return true;
    }

    /** The leads a witness's recall amounts to (only what it saw; a recognised face is a name). */
    public static List<Lead> of(Recall r, Facts truth) {
        List<Lead> out = new ArrayList<>();
        if (r.named) { out.add(named(truth.id(), truth.name())); return out; }
        if (r.male != Recall.NO) out.add(sex(r.male == 1));
        if (r.height != Recall.NO) out.add(height(r.heightCoarse ? r.height : truth.heightCoarse()));
        if (r.build != Recall.NO) out.add(build(r.build));
        if (r.age != Recall.NO) out.add(age(r.age));
        if (r.outfitSeen) out.add(trade(r.trade, r.outfit));
        if (r.colour != Recall.NO) out.add(colour(r.colour));
        if (r.hair != Recall.NO) out.add(hair(r.hair));
        if (r.limp) out.add(limp());
        return out;
    }

    /** Ids of a list of folk. */
    public static Set<UUID> ids(List<Facts> fs) {
        Set<UUID> out = new HashSet<>();
        for (Facts f : fs) out.add(f.id());
        return out;
    }

    // ------------------------------------------------------------------ kept

    public String save() {
        StringBuilder sb = new StringBuilder();
        for (UUID u : set) { if (sb.length() > 0) sb.append(','); sb.append(u); }
        return String.join("|", type.name(), Integer.toString(a), Integer.toString(b), s.replace('|', '/'), sb.toString(), label.replace('|', '/'));
    }

    public static Lead load(String str) {
        String[] p = str.split("\\|", -1);
        if (p.length < 6) return null;
        try {
            Set<UUID> set = new HashSet<>();
            if (!p[4].isEmpty()) for (String u : p[4].split(",")) set.add(UUID.fromString(u));
            return new Lead(Type.valueOf(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3], Set.copyOf(set), p[5]);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
