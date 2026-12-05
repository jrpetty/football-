package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [battle] A peace treaty's terms, beyond what the war was for: the clauses a victor writes in, by how complete its
 * victory was and what it went to war for, and each applied for real.
 *
 * <ul>
 * <li><b>Reparations</b>: coin out of the loser's treasury into the victor's, there and then (no more than it has).</li>
 * <li><b>Land</b>: the disputed ground (Borders.afterWar), the border redrawn on the map table.</li>
 * <li><b>Tribute</b>: so much a week out of the loser's treasury for so many weeks (Ledger "treaty.tribute/&lt;to&gt;"),
 *     paid on the seventh day, the books saying so; short of coin, what it has, and resentment.</li>
 * <li><b>Trade concessions</b>: a trade pact between them (Envoys' pact: the caravans run) and the victor's goods taken
 *     without the loser's tolls for the treaty's time (Ledger "treaty.trade/&lt;victor&gt;").</li>
 * <li><b>An alliance</b> sworn (after a hard draw, or a loser glad of a strong friend), or <b>vassalage</b>: the loser
 *     the victor's vassal (Vassals), for a war of conquest won outright.</li>
 * </ul>
 * The treaty is made through the war-and-peace work's own peace (WarAndPeace.makePeace: the war ended, the books, the
 * banners down, the feast, the memorial), then these clauses on top, each told in both towns' chronicles. Both towns'
 * moods move with it: a victor's pride, a loser's grumbling under tribute (Dissent).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Treaties {

    private Treaties() {}

    /** A clause. */
    public enum Clause {
        REPARATIONS("reparations"), LAND("land"), TRIBUTE("tribute"), TRADE("trade concessions"), ALLIANCE("an alliance"), VASSAL("vassalage");

        public final String words;
        Clause(String words) { this.words = words; }
    }

    /** One clause: what, how much (coin), for how many weeks. */
    public record Term(Clause clause, int amount, int weeks) {
        public String words(String winner, String loser) {
            return switch (clause) {
                case REPARATIONS -> loser + " pays " + winner + " " + amount + " coins in reparations";
                case LAND -> "the disputed land goes to " + winner;
                case TRIBUTE -> loser + " pays " + winner + " " + amount + " coins a week for " + weeks + " weeks";
                case TRADE -> winner + "'s caravans trade in " + loser + " free of its tolls";
                case ALLIANCE -> winner + " and " + loser + " swear an alliance";
                case VASSAL -> loser + " becomes " + winner + "'s vassal";
            };
        }
    }

    /** A treaty: the victor (or the first party, for a draw), the other, the clauses. */
    public record Treaty(UUID winner, UUID loser, List<Term> terms, boolean drawn) {
        public String words() {
            String w = Villages.name(winner), l = Villages.name(loser);
            List<String> out = new ArrayList<>();
            for (Term t : terms) out.add(t.words(w, l));
            return out.isEmpty() ? "peace, and nothing more" : String.join("; ", out);
        }

        public boolean has(Clause c) {
            for (Term t : terms) if (t.clause == c) return true;
            return false;
        }
    }

    /**
     * The terms a victor writes in: by how complete the victory ({@code balance}, its strength over the loser's after the
     * war), what it went to war for, and what the loser can pay.
     */
    public static Treaty draft(UUID winner, UUID loser, double balance, WarAndPeace.Goal goal, boolean drawn) {
        List<Term> t = new ArrayList<>();
        int purse = Math.max(0, Ledger.coins(loser));
        if (drawn) {
            if (Ledger.relation(winner, loser) > -40) t.add(new Term(Clause.ALLIANCE, 0, 0));
            t.add(new Term(Clause.TRADE, 0, 8));
            return new Treaty(winner, loser, t, true);
        }
        if (goal == WarAndPeace.Goal.SUBJUGATE && balance >= 2.0) t.add(new Term(Clause.VASSAL, 0, 0));
        int rep = Math.min(purse / 4, 20 + (int) Math.round(balance * 10));
        if (rep > 0) t.add(new Term(Clause.REPARATIONS, rep, 0));
        if (goal == WarAndPeace.Goal.BORDER || balance >= 2.5) t.add(new Term(Clause.LAND, 0, 0));
        if (goal == WarAndPeace.Goal.TRIBUTE || balance >= 1.8 && !t.isEmpty() && t.get(0).clause != Clause.VASSAL) {
            t.add(new Term(Clause.TRIBUTE, Math.max(2, Math.min(15, purse / 20)), balance >= 2.5 ? 8 : 4));
        }
        if (goal == WarAndPeace.Goal.TRADE || balance >= 1.3) t.add(new Term(Clause.TRADE, 0, 12));
        if (balance < 1.3 && Ledger.relation(winner, loser) > -50) t.add(new Term(Clause.ALLIANCE, 0, 0));
        return new Treaty(winner, loser, t, false);
    }

    /**
     * Make the peace on this treaty: the war ended through WarAndPeace.makePeace (its own share of the goal by who won),
     * then every clause applied. The treaty's words, as signed.
     */
    public static String sign(ServerLevel level, Treaty t, long day, String how) {
        UUID w = t.winner, l = t.loser;
        if (Wars.atWar(w, l)) {
            WarAndPeace.Terms base = WarAndPeace.terms(level, w, l);
            int share = t.drawn ? 0 : base.aggressor().equals(w) ? 2 : 0;
            WarAndPeace.Terms terms = new WarAndPeace.Terms(base.aggressor(), base.defender(), base.goal(), base.balance(), share, share > 0 ? base.coins() : 0, 0,
                t.words());
            WarAndPeace.makePeace(level, w, l, day, terms, how, null);
        }
        return apply(level, t, day);
    }

    /** Every clause applied for real; told in both chronicles. The words. */
    public static String apply(ServerLevel level, Treaty t, long day) {
        UUID w = t.winner, l = t.loser;
        String wn = Villages.name(w), ln = Villages.name(l);
        List<String> done = new ArrayList<>();
        for (Term term : t.terms) {
            switch (term.clause) {
                case REPARATIONS -> {
                    int paid = Ledger.takeCoins(l, term.amount);
                    Ledger.addCoins(w, paid);
                    PastWars.money(w, l, paid);
                    done.add(ln + " paid " + wn + " " + paid + " coins in reparations");
                }
                case LAND -> {
                    String land = Borders.afterWar(level, w, l, WarAndPeace.Goal.BORDER, 2, day);
                    if (!land.isEmpty()) {                                       // no ground between them in dispute: the clause says nothing
                        done.add(land);
                        PastWars.land(w, l, land);
                    }
                }
                case TRIBUTE -> {
                    Ledger.note(l, "treaty.tribute/" + w, term.amount + "|" + (day + term.weeks * 7L) + "|" + day);
                    done.add(term.words(wn, ln));
                }
                case TRADE -> {
                    Envoys.sign(w, l, day);
                    Ledger.note(l, "treaty.trade/" + w, Long.toString(day + term.weeks * 7L));
                    done.add(term.words(wn, ln));
                }
                case ALLIANCE -> {
                    Envoys.swear(w, l, day);
                    done.add(term.words(wn, ln));
                }
                case VASSAL -> done.add(Vassals.make(level, w, l, day, "by the treaty"));
            }
        }
        String text = String.join("; ", done);
        if (!text.isEmpty()) {
            Villages.tell(w, day, "the treaty with " + ln + ": " + text);
            Villages.tell(l, day, "the treaty with " + wn + ": " + text);
            WarCommand.note(w, "treaty", "the treaty signed: " + text);
            WarCommand.note(l, "treaty", "the treaty signed: " + text);
            PastWars.set(w, l, "terms", "the treaty: " + text);              // the war's record has the treaty as signed, not the elders' first terms
            PastWars.set(l, w, "terms", "the treaty: " + text);
        }
        if (!t.drawn && (t.has(Clause.TRIBUTE) || t.has(Clause.VASSAL))) Dissent.stir(l, day, 6, "the treaty's tribute");
        if (!Accords.has(w, l, Accords.Kind.PEACE)) {                       // [diplomacy] on the Treaties page; a war over it is a breach
            Accords.record(new Accords.Clause(Accords.Kind.PEACE, l, w, 0, 16, "-", null), day, day + 16 * 7L);
        }
        return text;
    }

    /** Is the victor's trade free of this town's tolls under a treaty now? */
    public static boolean tollFree(UUID town, UUID trader, long day) {
        String s = Ledger.note(town, "treaty.trade/" + trader);
        return s != null && !s.isEmpty() && WarBooks.num(s, 0) >= day;
    }

    // ------------------------------------------------------------------ [diplomacy] offers across the lines (the war command's seam)

    /**
     * What came of an offer: accepted (and made, there and then), what the other leader said, the terms in words, and its
     * counter when it would take something else ({@code null} when it simply refused, or the offer went by letter).
     */
    public record Offer(boolean accepted, String said, String terms, @javax.annotation.Nullable List<Accords.Clause> counter) {}

    /** A treaty's clauses as the table's clauses (Accords), the peace itself first. */
    public static List<Accords.Clause> clauses(UUID from, UUID to, @javax.annotation.Nullable Treaty t) {
        List<Accords.Clause> out = new ArrayList<>();
        out.add(new Accords.Clause(Accords.Kind.PEACE, from, to, 0, 16, "-", null));
        if (t == null) return out;
        for (Term term : t.terms()) {
            Accords.Clause c = switch (term.clause()) {
                case REPARATIONS -> new Accords.Clause(Accords.Kind.REPARATIONS, t.loser(), t.winner(), term.amount(), 0, "-", null);
                case LAND -> new Accords.Clause(Accords.Kind.LAND, t.loser(), t.winner(), 0, 0, "-", null);
                case TRIBUTE -> new Accords.Clause(Accords.Kind.TRIBUTE, t.loser(), t.winner(), term.amount(), term.weeks(), "-", null);
                case TRADE -> new Accords.Clause(Accords.Kind.TRADE, t.loser(), t.winner(), 0, term.weeks(), "-", null);
                case ALLIANCE -> new Accords.Clause(Accords.Kind.ALLIANCE, t.loser(), t.winner(), 0, 0, "-", null);
                case VASSAL -> new Accords.Clause(Accords.Kind.VASSALAGE, t.loser(), t.winner(), 0, -1, "-", null);
            };
            out.add(c);
        }
        return out;
    }

    /**
     * [diplomacy] One warring town offers the other peace on these terms ({@code terms} null: peace and nothing more). A
     * folk-led town's leader weighs it as at the table (Parley.evaluate: the war's course, its weariness, its nature, the
     * terms): yes, and the peace is made now (the war ended, every clause applied, both books written); or its counter, or
     * no. To a town led by a player it goes as a letter, to answer at the desk.
     */
    public static Offer offerPeace(ServerLevel level, UUID from, UUID to, @javax.annotation.Nullable Treaty terms) {
        List<Accords.Clause> cs = clauses(from, to, terms);
        return offer(level, from, to, cs, terms, "by a peace offered across the lines");
    }

    /** [diplomacy] A ceasefire of so many days (a truce to collect the wounded is a day or two), weighed as a peace is. */
    public static Offer offerCeasefire(ServerLevel level, UUID from, UUID to, int days) {
        List<Accords.Clause> cs = new ArrayList<>();
        cs.add(new Accords.Clause(Accords.Kind.CEASEFIRE, from, to, 0, Math.max(1, (days + 6) / 7), "-", null));
        return offer(level, from, to, cs, null, "by a ceasefire");
    }

    /**
     * [diplomacy] The loser surrenders: the winner writes the terms by how complete its victory and what it fought for
     * (draft) and the peace is signed on them at once. The treaty as signed.
     */
    public static Treaty surrender(ServerLevel level, UUID loser, UUID winner) {
        long day = level.getDayTime() / 24000L;
        WarAndPeace.Terms base = Wars.atWar(loser, winner) ? WarAndPeace.terms(level, winner, loser) : null;
        double balance = base == null ? 2.0 : Math.max(1.5, base.balance());
        WarAndPeace.Goal goal = base != null && base.aggressor().equals(winner) ? base.goal() : WarAndPeace.Goal.REVENGE;
        Treaty t = draft(winner, loser, balance, goal, false);
        sign(level, t, day, "by surrender");
        return t;
    }

    /**
     * [diplomacy] The war bar's hook (WarBar.Talks.terms): the terms a winner writes for a loser, by the war's balance and
     * what it fought for, then by how they stand: a loser that broke a treaty with the winner, or is known for perfidy, gets
     * harder terms; an honourable or genial winner writes softer ones, a grasping or proud one harder.
     */
    public static Treaty talksTerms(ServerLevel level, UUID winner, UUID loser, boolean drawn) {
        long day = level.getDayTime() / 24000L;
        WarAndPeace.Terms base = Wars.atWar(winner, loser) ? WarAndPeace.terms(level, winner, loser) : null;
        double balance = Math.max(1.2, WarAndPeace.own(level, winner).strength() / (double) Math.max(1, WarAndPeace.own(level, loser).strength()));
        if (Accords.brokenWith(loser, winner) > 0) balance += 0.6;
        balance += 0.2 * Math.min(3, Accords.perfidy(loser, day));
        balance += switch (Parley.character(winner)) {
            case HONOURABLE, GENIAL, TIMID -> -0.3;
            case GREEDY, PROUD -> 0.3;
            default -> 0.0;
        };
        WarAndPeace.Goal goal = base != null && base.aggressor().equals(winner) ? base.goal() : WarAndPeace.Goal.REVENGE;
        return draft(winner, loser, Math.max(1.0, balance), goal, drawn);
    }

    /**
     * [diplomacy] The war bar's hook (WarBar.Talks.peace): the peace made on this treaty (the war ended, every clause
     * applied), written on the Treaties page and told in the diplomatic news. Its words.
     */
    public static String talksPeace(ServerLevel level, Treaty t, long day, String how) {
        String done = sign(level, t, day, how);
        Accords.news(day, Villages.name(t.winner()) + " and " + Villages.name(t.loser()) + " made peace " + how
            + (done.isEmpty() ? "" : ": " + done));
        return done;
    }

    static Offer offer(ServerLevel level, UUID from, UUID to, List<Accords.Clause> cs, @javax.annotation.Nullable Treaty terms, String how) {
        long day = level.getDayTime() / 24000L;
        String words = Parley.words(cs);
        if (PlayerLeader.leaderId(to) != null) {
            Letters.postFor(level, from, to, cs, Accords.leaderWords(from));
            return new Offer(false, "The offer rides to " + Villages.name(to) + "'s leader, to answer at the desk.", words, null);
        }
        Parley.Read r = Parley.evaluate(level, to, from, cs, Parley.Mood.NONE);
        ParleyLines.Character ch = Parley.character(to);
        java.util.Random rng = new java.util.Random(day * 31 + from.hashCode());
        java.util.Set<String> used = new java.util.HashSet<>();
        String[] vars = { "me", Villages.name(to), "them", Villages.name(from), "you", Accords.leaderWords(from) };
        if (r.yes()) {
            String done;
            if (terms != null) {
                done = sign(level, terms, day, how);
            } else {
                done = Accords.sign(level, from, to, cs, day, null, false);
            }
            return new Offer(true, ParleyLines.line(ParleyLines.Beat.ACCEPT, ch, rng, used, vars), done.startsWith("!") ? words : done, null);
        }
        Parley.Counter c = Parley.counter(level, to, from, cs, Parley.Mood.NONE);
        if (c != null) return new Offer(false, ParleyLines.line(ParleyLines.Beat.COUNTER, ch, rng, used, Parley.with(vars, "why", c.why())), words, c.clauses());
        Parley.Reason w = Parley.worst(r);
        return new Offer(false, ParleyLines.line(ParleyLines.Beat.REFUSE, ch, rng, used, Parley.with(vars, "why", w == null ? "it isn't enough" : w.words())), words, null);
    }

    // ------------------------------------------------------------------ the tribute, weekly

    private static long lastDay = -1;

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 200 != 0) return;
        ServerLevel level = event.getServer().overworld();
        long day = level.getDayTime() / 24000L;
        if (day == lastDay) return;
        lastDay = day;
        com.jrpetty.mcassistant.Guard.run("treaty tribute", () -> tribute(level, day));
    }

    /** Each day: every tribute due on its seventh day paid; one run out struck off. */
    public static int tribute(ServerLevel level, long day) {
        int paid = 0;
        for (Villages.Village pv : Villages.every()) {
            UUID payer = pv.id();
            for (var e : new ArrayList<>(Ledger.notes(payer).entrySet())) {
                if (!e.getKey().startsWith("treaty.tribute/") || e.getValue() == null || e.getValue().isEmpty()) continue;
                UUID to = WarBooks.id(e.getKey().substring("treaty.tribute/".length()));
                String[] p = e.getValue().split("\\|");
                if (to == null || p.length < 3) continue;
                int amount = (int) WarBooks.num(p[0], 0);
                long until = WarBooks.num(p[1], 0), from = WarBooks.num(p[2], 0);
                if (day > until) {
                    Ledger.forget(payer, e.getKey());
                    Villages.tell(payer, day, "the last of the treaty's tribute to " + Villages.name(to) + " is paid");
                    continue;
                }
                if ((day - from) % 7 != 0 || day == from) continue;
                int got = Ledger.takeCoins(payer, amount);
                Ledger.addCoins(to, got);
                PastWars.money(to, payer, got);
                paid += got;
                Villages.tell(payer, day, "the treaty's tribute paid to " + Villages.name(to) + ": " + got + " coins" + (got < amount ? " (all the treasury had)" : ""));
                Villages.tell(to, day, Villages.name(payer) + "'s tribute came in: " + got + " coins");
            }
        }
        return paid;
    }
}
