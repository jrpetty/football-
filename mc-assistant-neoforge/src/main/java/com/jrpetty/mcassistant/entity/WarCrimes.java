package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

import java.util.List;
import java.util.UUID;

/**
 * [warcommand] What the region thinks of how a town makes war: its infamy for the harm done to folk who never took up arms,
 * and its name for mercy.
 *
 * <p><b>Infamy.</b> A raid on the fields or the stores is a small thing (a point or two); a town sacked is more; soldiers
 * turned on the townsfolk is the worst there is. Every town hears of it (word travels, and the chroniclers write it down):
 * each thinks the worse of the town that did it, the wronged most of all and for longest (Bonds), and a town that already
 * hated it, with the victim's friends behind it, may take up arms over it: a coalition, once a town's infamy is high
 * enough. The peace it gets is the harsher for it (WarAndPeace.terms: a butcher that loses pays more, one that wins is
 * granted less). At home its own folk are ashamed of it for a week, the kind-hearted most (and a martial town least), and
 * the soldiers who were ordered to it lose heart; some will not do it at all (WarOrders: an abhorrent order refused), and
 * some walk away over it. It fades a point a day once the war is over, never all at once.
 *
 * <p><b>Mercy.</b> Quarter given, a town taken and spared: every town thinks the better of the victor, the spared remember
 * it, and its own kind-hearted folk are proud of it.
 */
public final class WarCrimes {

    private WarCrimes() {}

    /** Infamy at which neighbours start to band together against a town. */
    public static final int COALITION = 45;
    /** How long the shame (or the pride) sits on a town's folk, in days. */
    static final int SHAME_DAYS = 6;

    public static int infamy(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.infamy"), 0);
    }

    public static int mercy(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "war.mercy"), 0);
    }

    static void addInfamy(UUID town, int by) {
        int n = Math.max(0, Math.min(100, infamy(town) + by));
        if (n == 0) Ledger.forget(town, "war.infamy");
        else Ledger.note(town, "war.infamy", Integer.toString(n));
    }

    static void addMercy(UUID town, int by) {
        int n = Math.max(0, Math.min(100, mercy(town) + by));
        if (n == 0) Ledger.forget(town, "war.mercy");
        else Ledger.note(town, "war.mercy", Integer.toString(n));
    }

    /** "a butcher", "harsh", "hard but fair", "merciful": how the region speaks of the town's soldiers. */
    public static String name(UUID town) {
        int i = infamy(town), m = mercy(town);
        if (i >= 60) return "butchers";
        if (i >= 30) return "brutal";
        if (i >= 10 && i > m) return "harsh";
        if (m >= 20 && m > i) return "merciful";
        return "soldiers like any other";
    }

    // ------------------------------------------------------------------ harm

    /** A lesser harm (fields stripped, stores looted): a point or two of infamy, and the wronged town the sorer. */
    static void harm(ServerLevel level, UUID by, UUID victim, int weight, String what) {
        addInfamy(by, weight);
        if (Ledger.knowEachOther(victim, by)) Ledger.relate(victim, by, -2 * weight);
        Bonds.remember(victim, by, level.getDayTime() / 24000L, -weight, Villages.name(by) + "'s army " + what);
    }

    /** The worst of war, done (soldiers set on townsfolk; a town sacked): the whole region told, and every reckoning that follows. */
    public enum Kind {
        SLAUGHTER("turned its soldiers on the townsfolk of", 18, 12, "BLOOD"),
        SACK("sacked", 8, 5, "THEFT");

        public final String words;
        public final int infamy, others;
        final String wrong;

        Kind(String words, int infamy, int others, String wrong) {
            this.words = words;
            this.infamy = infamy;
            this.others = others;
            this.wrong = wrong;
        }
    }

    /**
     * It is done: infamy, every town told and the sorer for it, the victim's wrong written for good, the town's own folk
     * ashamed, its soldiers in the field disheartened, the chronicles, and a coalition if it has come to that. {@code n}: how
     * many folk it touched (struck down, or households robbed).
     */
    public static void atrocity(ServerLevel level, UUID by, UUID victim, Kind k, int n, String where) {
        long day = level.getDayTime() / 24000L;
        String bn = Villages.name(by), vn = Villages.name(victim);
        addInfamy(by, k.infamy + Math.min(10, n / 2));
        Ledger.note(by, "war.shame", Long.toString(day));
        Ledger.note(by, "war.shame.kind", k.name());
        Ledger.relate(victim, by, -Math.min(60, 25 + 4 * n));
        Bonds.remember(victim, by, day, -6, bn + " " + k.words + " " + vn + (n > 0 ? " (" + n + " of our folk)" : ""));
        WarBooks.wrong(victim, by, day, WarAndPeace.Wrong.valueOf(k.wrong), bn + " " + k.words + " us");
        WarBooks.course(by, victim, day, "our army " + k.words + " " + vn + (n > 0 ? ": " + n + " folk" : ""));
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(by) || o.id().equals(victim)) continue;
            int lean = Ethos.lean(o.id(), Ethos.Axis.WAR) > Ethos.POLE ? 2 : 0;          // a martial town shrugs a little
            Ledger.relate(o.id(), by, -(k.others - lean));
            Villages.tell(o.id(), day, "word came that " + bn + "'s army " + k.words + " " + vn + where);
        }
        Villages.tell(by, day, "our army " + k.words + " " + vn + where + "; the town will not soon live it down");
        Villages.tell(victim, day, bn + "'s army " + k.words + " us" + where + (n > 0 ? ": " + n + " of our folk" : ""));
        PastWars.event(by, "atrocity", "our army " + k.words + " " + vn);
        PastWars.event(victim, "atrocity", bn + " " + k.words + " us");
        WarCommand.note(by, "atrocity", "the army " + k.words + " " + vn);
        // Its soldiers in the field: none of them is the better for it; the kind-hearted least.
        Campaigns.Campaign c = Campaigns.ofTown(by);
        Armies.Army a = c == null ? null : c.armies[c.a.equals(by) ? 0 : 1];
        if (a != null) {
            a.morale = Math.max(0, a.morale - (k == Kind.SLAUGHTER ? 10 : 4));
            for (Companies.Company co : Companies.of(by)) co.morale = Math.max(0, co.morale - (k == Kind.SLAUGHTER ? 8 : 3));
            for (Armies.Fighter f : a.fighters) {
                if (level.getEntity(f.id) instanceof VillageFolkEntity e && e.persona() != null) {
                    e.persona().remember(day, (k == Kind.SLAUGHTER ? "what we were ordered to do at " : "the sack of ") + vn, conscience(e) >= 12 ? -8 : -3);
                }
            }
        }
        coalition(level, by, victim, day);
    }

    /** Quarter given; a town taken and spared; the townsfolk spared when the order was the other way. */
    public static void mercyShown(ServerLevel level, UUID by, UUID victim, String what) {
        long day = level.getDayTime() / 24000L;
        addMercy(by, 8);
        addInfamy(by, -3);
        Ledger.note(by, "war.pride", Long.toString(day));
        String bn = Villages.name(by), vn = Villages.name(victim);
        Bonds.remember(victim, by, day, 3, bn + " " + what);
        Ledger.relate(victim, by, 8);
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(by) || o.id().equals(victim)) continue;
            Ledger.relate(o.id(), by, 2);
        }
        Villages.tell(by, day, "our army " + what + " at " + vn);
        Villages.tell(victim, day, bn + "'s army " + what);
        WarBooks.course(by, victim, day, "we " + what.replace("its ", "our ").replace("gave ", "gave ") + " at " + vn);
        PastWars.event(by, "mercy", "our army " + what + " at " + vn);
    }

    /**
     * A coalition: once the town's infamy is high, each town that already hates it (and is the victim's friend, or sworn to
     * it) takes up arms to make it answer: a war declared for revenge. Two at most for one deed, each once.
     */
    static void coalition(ServerLevel level, UUID by, UUID victim, long day) {
        if (infamy(by) < COALITION) return;
        int joined = 0;
        for (Villages.Village o : Villages.every()) {
            if (joined >= 2) break;
            UUID t = o.id();
            if (t.equals(by) || t.equals(victim) || Wars.atWar(t, by)) continue;
            if (Ledger.relation(t, by) > -40) continue;
            if (Ledger.relation(t, victim) < 0 && !Envoys.allied(t, victim)) continue;
            if (Ledger.note(t, "war.coalition/" + by) != null) continue;
            if (!WarAndPeace.declare(level, t, by, day, WarAndPeace.Goal.REVENGE, 20 + infamy(by) / 2, "to make " + Villages.name(by) + " answer for what it did at " + Villages.name(victim))) continue;
            Ledger.note(t, "war.coalition/" + by, Long.toString(day));
            Villages.tell(t, day, "we took up arms against " + Villages.name(by) + " over what its army did at " + Villages.name(victim));
            Villages.tell(by, day, Villages.name(t) + " has declared war on us over what our army did at " + Villages.name(victim));
            WarCommand.note(by, "coalition", Villages.name(t) + " declared war over " + Villages.name(victim));
            joined++;
        }
    }

    /** The towns that joined a coalition against this one. */
    public static int coalitionAgainst(UUID by) {
        int n = 0;
        for (Villages.Village o : Villages.every()) if (Ledger.note(o.id(), "war.coalition/" + by) != null) n++;
        return n;
    }

    /** A point a day off, once the war is over: folk remember, but not for ever. */
    static void fade(UUID town) {
        if (!Wars.enemies(town).isEmpty()) return;
        if (infamy(town) > 0) addInfamy(town, -1);
    }

    // ------------------------------------------------------------------ the peace

    /**
     * [WarAndPeace.terms] The peace made harsher for a town that made war on townsfolk: a share of the balance off it when it
     * wins, onto it when it loses. 1.0 for neither.
     */
    public static double termsEdge(UUID aggressor, UUID defender) {
        double e = 1.0 - Math.min(0.3, infamy(aggressor) / 200.0) + Math.min(0.3, infamy(defender) / 200.0);
        return Math.max(0.6, Math.min(1.4, e));
    }

    /** Reparations made heavier for an infamous aggressor that gained nothing. */
    public static int moreReparations(UUID aggressor, int reparations) {
        return reparations <= 0 ? reparations : reparations + reparations * Math.min(100, infamy(aggressor)) / 100;
    }

    // ------------------------------------------------------------------ the folk

    /** How much a folk minds harm done to those who cannot fight back (about 0 to 24): the kind-hearted and the homely most. */
    public static int conscience(VillageFolkEntity f) {
        int n = 10;
        if (f.life().has(Social.Trait.GENEROUS)) n += 6;
        if (f.life().has(Social.Trait.CHEERFUL)) n += 2;
        if (f.life().has(Social.Trait.GRUMPY)) n -= 3;
        java.util.EnumSet<Temperament.Mark> m = Temperament.marks(f);
        if (m.contains(Temperament.Mark.RECKLESS) || m.contains(Temperament.Mark.QUARRELSOME)) n -= 4;
        if (m.contains(Temperament.Mark.WELL_LIKED)) n += 2;
        Values.Value v = Values.top(f);
        if (v == Values.Value.HOMES || v == Values.Value.FOOD || v == Values.Value.TRADITION) n += 3;
        if (v == Values.Value.SAFETY) n -= 1;
        UUID town = f.ownerId();
        if (town != null && Ethos.lean(town, Ethos.Axis.WAR) > Ethos.POLE) n -= 3;
        return Math.max(0, Math.min(24, n));
    }

    /** [VillageFolkEntity.refreshMood] Ashamed of what its town's army did; or proud of the mercy it showed. */
    public static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        UUID v = f.ownerId();
        if (v == null || f.isBaby()) return m;
        long shamed = WarBooks.num(Ledger.note(v, "war.shame"), -100);
        if (day - shamed <= SHAME_DAYS) {
            int hit = Math.min(14, 2 + conscience(f) / 2);
            why.add(new Object[]{ "warshame", hit });
            return m - hit;
        }
        long proud = WarBooks.num(Ledger.note(v, "war.pride"), -100);
        if (day - proud <= SHAME_DAYS && conscience(f) >= 12) {
            why.add(new Object[]{ "warmercy", 3 });
            return m + 3;
        }
        return m;
    }

    /** [FolkTalk] What it says of it. */
    public static String moodWords(VillageFolkEntity f, String key) {
        RandomSource r = f.getRandom();
        UUID v = f.ownerId();
        if (key.equals("warmercy")) {
            return FolkTalk.pick(r, "We spared them. I'm glad of that, at least.", "They'll say we were merciful. Good.",
                "Quarter given. That's how it should be done.", "Nobody can say we're butchers.", "I'm proud we showed mercy.", "We won, and we didn't stoop. Remember that.");
        }
        boolean sack = v != null && "SACK".equals(Ledger.note(v, "war.shame.kind"));
        if (sack) {
            return FolkTalk.pick(r, "Robbing folk in their own houses. Is that what we are now?", "I can't look at the plunder in the stores.",
                "They'll remember the sack for a hundred years.", "We went through their houses. Their houses.", "I hear what the other towns are saying about us.",
                "Victory, they call it. I call it theft.");
        }
        return FolkTalk.pick(r, "What our army did — I can't stop thinking about it.", "Townsfolk. They weren't even armed.",
            "I'm ashamed to say where I'm from this week.", "Nobody will trade with us after this, and they're right not to.",
            "Whoever gave that order should answer for it.", "My cousin was with the army. He won't talk about it.");
    }
}
