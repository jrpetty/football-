package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Accords.Clause;
import com.jrpetty.mcassistant.entity.Accords.Kind;
import com.jrpetty.mcassistant.entity.ParleyLines.Beat;
import com.jrpetty.mcassistant.entity.ParleyLines.Character;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [diplomacy] Leaders talking terms: the table where treaties are made (Accords), in person or by letter (Letters), between
 * a player and a folk leader, or between two folk leaders on their own account.
 *
 * <p><b>Who sits down.</b> A player who leads a town (or one its leader has made envoy) walks into another town's hall and
 * talks to its leader ("Let's talk terms"), or writes from the diplomacy desk at home. Anybody else may talk to a leader,
 * and carry letters, but signs nothing.
 *
 * <p><b>The leader across the table</b> is a kind of leader (blunt, cunning, proud, timid, grasping, honourable or genial:
 * {@link #character}), out of its nature, its temper and its town's mind. It weighs a proposal ({@link #evaluate}) by
 * what each clause is worth to its town (its need, its strength against yours, shared enemies, its town's mind), how it
 * stands with you (relations, broken treaties, your name for perfidy) and how the talk has gone (warmth from courtesy,
 * flattery, gifts; fear from threats). It says yes, says what it would take (a counter: less tribute, coin on top, a
 * clause left out), haggles a little or not at all, puts it to its council where its town votes on such things, or says
 * no with its reasons. The read of how it is leaning is on the table as you change the terms.
 *
 * <p><b>The talk.</b> A greeting by how things stand; what it brings up of its own accord (the treaty you broke, the
 * threat you made last time, the famine, your new office, your strength); small talk; your tone (courteous, flattering,
 * blunt, threatening, generous), each landing by its nature: flattery wears thin and a cunning one sees through it, a
 * threat cows the timid and enrages the proud. Its patience runs down; at the end it walks out. It remembers the talk.
 */
public final class Parley {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Parley() {}

    // ------------------------------------------------------------------ the leader's nature

    /** What kind of leader leads this town: set for a test, or out of its leader's nature and its town's mind. */
    public static Character character(@Nullable UUID town) {
        if (town == null) return Character.GENIAL;
        String forced = Ledger.note(town, "parley.char");
        if (forced != null && !forced.isEmpty()) {
            try { return Character.valueOf(forced); } catch (IllegalArgumentException ignored) { }
        }
        VillageFolkEntity f = Envoys.leader(town);
        Social.Trait t0 = null, t1 = null;
        if (f != null && f.life().rolled() && !f.life().traits().isEmpty()) {
            t0 = f.life().traits().get(0);
            t1 = f.life().traits().size() > 1 ? f.life().traits().get(1) : null;
            Ledger.note(town, "parley.nature", t0.name() + (t1 == null ? "" : "," + t1.name()));
        } else {
            String was = Ledger.note(town, "parley.nature");
            if (was != null && !was.isEmpty()) {
                String[] p = was.split(",");
                try {
                    t0 = Social.Trait.valueOf(p[0]);
                    t1 = p.length > 1 ? Social.Trait.valueOf(p[1]) : null;
                } catch (IllegalArgumentException ignored) { }
            }
        }
        if (t0 == null) {
            return switch (Envoys.temper(town)) {
                case PRICKLY -> Character.PROUD;
                case SHREWD -> Character.CUNNING;
                case WARY -> Character.TIMID;
                case GENEROUS -> Character.HONOURABLE;
                default -> Character.GENIAL;
            };
        }
        return switch (t0) {
            case GRUMPY -> Ethos.lean(town, Ethos.Axis.WAR) > 0 || Ethos.lean(town, Ethos.Axis.RANK) < 0 ? Character.PROUD : Character.BLUNT;
            case HARDWORKING -> Ethos.lean(town, Ethos.Axis.TRADE) >= Ethos.NAMED || t1 == Social.Trait.GRUMPY ? Character.GREEDY : Character.BLUNT;
            case CURIOUS -> Character.CUNNING;
            case SHY -> Character.TIMID;
            case GENEROUS -> Character.HONOURABLE;
            case CHEERFUL, SOCIABLE -> t1 == Social.Trait.HARDWORKING ? Character.HONOURABLE : Character.GENIAL;
            case EASYGOING -> t1 == Social.Trait.SHY ? Character.TIMID : Character.GENIAL;
        };
    }

    public static void characterForTests(UUID town, @Nullable Character c) {
        Ledger.note(town, "parley.char", c == null ? "" : c.name());
    }

    static int patienceOf(Character c) {
        return switch (c) {
            case GENIAL -> 100;
            case TIMID -> 90;
            case HONOURABLE, CUNNING -> 80;
            case GREEDY -> 70;
            case BLUNT, PROUD -> 60;
        };
    }

    // ------------------------------------------------------------------ weighing a proposal

    /** How the talk has gone: warmth (courtesy, gifts, flattery) and fear (threats that landed). */
    public record Mood(int warmth, int fear) {
        public static final Mood NONE = new Mood(0, 0);
    }

    /** The leader's read: its score (yes at nought and over), each reason with its weight, the likelihood, its council. */
    public record Read(int score, List<Reason> reasons, int likelihood, boolean council, int councilLean) {
        public boolean yes() { return score >= 0; }
    }

    /** One reason, in words, and what it weighed. {@code beat} the objection it is, for the leader's own words. */
    public record Reason(int weight, String words, @Nullable Beat beat) {}

    /** The likelihood of a yes, 1 to 99, from the score. */
    static int likelihood(int score) {
        double p = 1.0 / (1.0 + Math.exp(-score / 9.0));
        return (int) Math.max(1, Math.min(99, Math.round(p * 100)));
    }

    /** What coin is worth to a town: much to a poor one, little to a rich one. */
    static double money(int coins, UUID town) {
        return coins * 100.0 / (100.0 + Math.max(0, Ledger.coins(town)));
    }

    /**
     * The host's leader weighs the clauses the guest offers: its attitude to the guest (relations, trust, how the talk has
     * gone, its nature), and each clause's worth to its town. Yes at nought and over.
     */
    public static Read evaluate(ServerLevel level, UUID host, UUID guest, List<Clause> clauses, Mood mood) {
        List<Reason> rs = new ArrayList<>();
        attitude(level, host, guest, mood, rs);
        long day = level.getDayTime() / 24000L;
        Character ch = character(host);
        boolean major = false;
        int councilLean = 0;
        for (Clause c : clauses) {
            value(level, host, guest, c, ch, rs, day);
            if (majorKind(c, host)) major = true;
            councilLean += Accords.mood(host, c) * 2;
        }
        if (clauses.isEmpty()) rs.add(new Reason(-10, "there's nothing on the table", Beat.OBJ_NO_NEED));
        int score = 0;
        for (Reason r : rs) score += r.weight;
        boolean council = major && councilVotes(host);
        return new Read(score, rs, likelihood(council ? score + Math.min(0, councilLean) : score), council, councilLean);
    }

    /** Does this town's council vote on its treaties (a council, a democracy, a commune, a guild)? */
    static boolean councilVotes(UUID town) {
        Government.Form f = Government.of(town);
        return f == Government.Form.COUNCIL || f == Government.Form.DEMOCRACY || f == Government.Form.COMMUNE || f == Government.Form.GUILD;
    }

    static boolean majorKind(Clause c, UUID host) {
        return switch (c.kind()) {
            case ALLIANCE, DEFENSIVE_PACT, WAR_PACT, VASSALAGE, PEACE, MARRIAGE, MIGRATION -> true;
            case TRIBUTE, LAND, PASSAGE -> host.equals(c.giver());
            default -> false;
        };
    }

    /** How the host stands with the guest, whatever is proposed: the reasons, which the leader will tell you if you ask. */
    static void attitude(ServerLevel level, UUID host, UUID guest, Mood mood, List<Reason> rs) {
        long day = level.getDayTime() / 24000L;
        Character ch = character(host);
        int rel = Ledger.relation(host, guest);
        String gn = Villages.name(guest);
        rs.add(new Reason(rel / 4, rel >= Diplomacy.ALLIANCE ? "we count " + gn + " among our closest friends"
            : rel >= Diplomacy.FRIENDLY ? "we're on good terms with " + gn
            : rel > Diplomacy.UNEASY ? "we've no strong feelings about " + gn
            : rel > Diplomacy.FEUD ? "there's bad blood with " + gn : "we're in a feud with " + gn, rel < Diplomacy.UNEASY ? Beat.OBJ_TRUST : null));
        int broken = Accords.brokenWith(guest, host);
        if (broken > 0) rs.add(new Reason(-22 * broken, gn + " broke its treaty with us", Beat.OBJ_TRUST));
        int perf = Accords.perfidy(guest, day);
        if (perf > 0) rs.add(new Reason(-8 * perf * (ch == Character.HONOURABLE ? 2 : 1), gn + " has broken its word to others", Beat.OBJ_TRUST));
        int kept = 0;
        for (Accords.Accord a : Accords.of(host)) if (a.involves(guest) && (a.status() == Accords.Status.EXPIRED || a.status() == Accords.Status.DONE || a.active() && day - a.signed() > 7)) kept++;
        if (kept > 0) rs.add(new Reason(Math.min(10, kept * 3), "our treaties with " + gn + " have been kept", null));
        int feel = Bonds.feeling(host, guest, day);
        if (Math.abs(feel) >= 6) rs.add(new Reason(Math.max(-12, Math.min(12, feel / 3)), feel > 0 ? "we've good memories of " + gn + " lately"
            : "we've bad memories of " + gn + " lately", feel < 0 ? Beat.OBJ_TRUST : null));
        if (Wars.atWar(host, guest)) rs.add(new Reason(-15, "we are at war with " + gn, Beat.OBJ_TRUST));
        if (mood.warmth != 0) rs.add(new Reason(mood.warmth, mood.warmth > 0 ? "the talk has gone well" : "the talk has gone badly", null));
        if (mood.fear != 0) rs.add(new Reason(mood.fear, "we'd rather not cross " + gn, null));
        int base = switch (ch) {
            case TIMID -> 3;
            case GENIAL -> 2;
            case CUNNING -> -3;
            case PROUD -> -2;
            default -> 0;
        };
        rs.add(new Reason(base - 4, "the leader is " + ch.word + ": it " + ch.how, null));
        UUID p = PlayerLeader.leaderId(guest);
        if (p != null && PlayerLeader.approval(guest) < 35) rs.add(new Reason(-5, gn + "'s own folk are turning against its leader", Beat.OBJ_TRUST));
    }

    /** Is there a town both are at war with, or in a feud with? Its id, or null. */
    @Nullable
    static UUID sharedEnemy(UUID x, UUID y) {
        for (Villages.Village v : Villages.every()) {
            UUID t = v.id();
            if (t.equals(x) || t.equals(y)) continue;
            boolean ex = Wars.atWar(x, t) || Ledger.knowEachOther(x, t) && Ledger.relation(x, t) <= Diplomacy.FEUD;
            boolean ey = Wars.atWar(y, t) || Ledger.knowEachOther(y, t) && Ledger.relation(y, t) <= Diplomacy.FEUD;
            if (ex && ey) return t;
        }
        return null;
    }

    static int strength(ServerLevel level, UUID t) {
        return Math.max(1, WarAndPeace.own(level, t).strength());
    }

    /** One clause's worth to the host, with its reason. */
    static void value(ServerLevel level, UUID host, UUID guest, Clause c, Character ch, List<Reason> rs, long day) {
        boolean hostGives = host.equals(c.giver());
        String gn = Villages.name(guest), w = c.kind().words;
        int rel = Ledger.relation(host, guest);
        int sh = strength(level, host), sg = strength(level, guest);
        boolean weaker = sh * 10 < sg * 8, stronger = sh * 10 > sg * 15;
        UUID shared = sharedEnemy(host, guest);
        List<UUID> guestWars = new ArrayList<>(Wars.enemies(guest));
        guestWars.remove(host);
        boolean peaceable = Ethos.is(host, Ethos.Axis.WAR, false), martial = Ethos.is(host, Ethos.Axis.WAR, true);
        int merc = Ethos.lean(host, Ethos.Axis.TRADE) / 10;
        double coinW = ch == Character.GREEDY ? 1.5 : ch == Character.PROUD ? 0.7 : 1.0;
        double pride = ch == Character.PROUD ? 1.6 : ch == Character.TIMID ? 0.6 : ch == Character.HONOURABLE ? 1.1 : 1.0;
        int weeks = c.weeks() != 0 ? c.weeks() : Math.max(1, c.kind().weeks);
        switch (c.kind()) {
            case DEFENSIVE_PACT -> {
                int v = (shared != null ? 18 : 0) + (weaker ? 14 : stronger ? -6 : 2) + (peaceable ? 5 : 0) + (rel >= 20 ? 4 : rel < 0 ? -10 : 0)
                    + (Wars.footing(host) != Wars.Footing.PEACE ? 8 : 0);
                if (shared != null) rs.add(new Reason(18, "we've a common enemy in " + Villages.name(shared), null));
                if (weaker) rs.add(new Reason(14, gn + "'s strength would cover ours", null));
                if (stronger) rs.add(new Reason(-6, "we'd be lending " + gn + " our strength for little back", Beat.OBJ_STRENGTH));
                if (!guestWars.isEmpty()) {
                    int d = Ledger.relation(host, guestWars.get(0)) <= Diplomacy.FEUD ? 6 : -24;
                    rs.add(new Reason(d, d < 0 ? gn + " is at war with " + Villages.name(guestWars.get(0)) + ", and we'd be dragged in"
                        : "we'd gladly stand against " + Villages.name(guestWars.get(0)), d < 0 ? Beat.OBJ_DRAGGED : null));
                }
                rs.add(new Reason(v - (shared != null ? 18 : 0) - (weaker ? 14 : stronger ? -6 : 0), "what " + w + " does for our safety", null));
            }
            case NON_AGGRESSION -> {
                int v = (weaker ? 14 : 2) + (rel < 0 ? 8 : 3) + (peaceable ? 8 : martial ? -6 : 0);
                if (WarAndPeace.realGrievance(host, guest, day)) v -= 10;
                rs.add(new Reason(v, v >= 0 ? "peace on the boundary suits us" : "we hold too much against " + gn + " to tie our hands", v < 0 ? Beat.OBJ_ETHOS : null));
            }
            case ALLIANCE -> {
                int v = (rel >= 30 ? 6 : -22) + (shared != null ? 22 : 0) + (martial ? 5 : peaceable ? -5 : 0) + (weaker ? 6 : 0);
                rs.add(new Reason(v, rel < 30 ? "an alliance wants better friends than we are yet" : shared != null ? "an alliance against "
                    + Villages.name(shared) + " makes sense" : "a full alliance is a big step", rel < 30 ? Beat.OBJ_TRUST : null));
                if (!guestWars.isEmpty() && Ledger.relation(host, guestWars.get(0)) > Diplomacy.FEUD) {
                    rs.add(new Reason(-26, "we'd be joining " + gn + "'s war with " + Villages.name(guestWars.get(0)), Beat.OBJ_DRAGGED));
                }
            }
            case TRADE, ROUTE -> {
                int fit = complement(level, host, guest);
                int v = 6 + fit * 4 + merc + (Rivalry.rivals(host, guest) ? -10 : 0) + (Ethos.is(host, Ethos.Axis.TRADE, false) ? -8 : 0);
                rs.add(new Reason(v, fit > 0 ? "our stores and " + gn + "'s fit together" : "there's little either of us lacks", v < 0 ? Beat.OBJ_NO_NEED : null));
            }
            case EXCLUSIVE -> rs.add(hostGives ? new Reason(-10, "selling our " + Accords.itemWords(c.item()) + " to nobody else costs us buyers", Beat.OBJ_BURDEN)
                : new Reason(8, gn + "'s " + Accords.itemWords(c.item()) + " for our merchants alone", null));
            case SUPPLY -> {
                double val = Accords.worth(c.item()) * c.amount();
                if (hostGives) {
                    int have = Accords.held(level, host, c.item());
                    int v = have < c.amount() * 2 ? -20 : (int) (merc + 2 - c.amount() / 32.0);
                    rs.add(new Reason(v, have < c.amount() * 2 ? "we haven't the " + Accords.itemWords(c.item()) + " to spare every week"
                        : "a steady buyer for our " + Accords.itemWords(c.item()), v < 0 ? Beat.OBJ_BURDEN : null));
                } else {
                    boolean short_ = Market.hungry(host) && Market.goodFor(new net.minecraft.world.item.ItemStack(Accords.item(c.item()) == null
                        ? net.minecraft.world.item.Items.AIR : Accords.item(c.item()))) != null;
                    int v = (short_ ? 14 : 4) - (int) money((int) val / 4, host) / 4;
                    rs.add(new Reason(v, "a sure supply of " + Accords.itemWords(c.item()), null));
                }
            }
            case PASSAGE -> rs.add(hostGives ? new Reason(-8 - (Ethos.is(host, Ethos.Axis.DOORS, false) ? 12 : 0) + (rel > 40 ? 6 : 0)
                - (guestWars.isEmpty() ? 0 : 8), "foreign armies on our roads", Beat.OBJ_BURDEN) : new Reason(4, "our armies free to cross " + gn, null));
            case HARBOUR, FISHING -> rs.add(hostGives ? new Reason(-5 + merc, "sharing our " + (c.kind() == Kind.HARBOUR ? "harbour" : "waters"), Beat.OBJ_BURDEN)
                : new Reason(5, "the use of " + gn + "'s " + (c.kind() == Kind.HARBOUR ? "harbour" : "waters"), null));
            case BORDER -> {
                boolean dispute = Borders.contested(host, guest) || Borders.disputed(host, guest);
                rs.add(new Reason(dispute ? 10 : 2, dispute ? "an end to the quarrel over the line" : "the line's quiet already", null));
            }
            case JOINT_WORKS -> {
                int share = c.amount() - c.amount() / 2;
                int v = 8 + merc - (int) money(share, host) / 3 + (RoadWorks.grade(host, guest) >= 2 ? -8 : 0);
                rs.add(new Reason(v, RoadWorks.grade(host, guest) >= 2 ? "the road's good enough already" : "a better road to " + gn, v < 0 ? Beat.OBJ_BURDEN : null));
            }
            case MARRIAGE -> {
                int v = rel < -20 ? -22 : 10 + (ch == Character.HONOURABLE || ch == Character.GENIAL ? 5 : 0);
                if (ch == Character.PROUD && Villages.headcount(guest) * 2 < Villages.headcount(host)) v -= 15;
                rs.add(new Reason(v, v < 0 ? "our families have no business marrying" : "the families joined would bind us for good", v < 0 ? Beat.OBJ_PRIDE : null));
            }
            case TRIBUTE -> {
                int total = c.amount() * weeks;
                if (hostGives) rs.add(new Reason((int) (-money(total, host) / 2 * coinW - 18 * pride), "tribute: " + c.amount() + " coins a week to " + gn, Beat.OBJ_PRIDE));
                else rs.add(new Reason((int) (money(total, host) / 2 * coinW), gn + "'s tribute", null));
            }
            case VASSALAGE -> rs.add(hostGives ? new Reason((int) (-60 * pride), "we'd be " + gn + "'s vassal", Beat.OBJ_PRIDE)
                : new Reason(28, gn + " under our banner", null));
            case RANSOM -> {
                int held = 0;
                for (Prisoners.Pow p : Prisoners.heldBy(hostGives ? host : guest)) if ((hostGives ? guest : host).equals(p.home)) held += Math.max(1, p.worth);
                rs.add(hostGives ? new Reason((int) (money(c.amount(), host) / 2 * coinW) - held, "a ransom of " + c.amount() + " coins for " + gn + "'s folk", null)
                    : new Reason(held + 6 - (int) money(c.amount(), host) / 2, "our folk home from " + gn, null));
            }
            case REPARATIONS, COINS, ULTIMATUM -> {
                if (c.kind() == Kind.ULTIMATUM && hostGives) {
                    double ratio = sg / (double) sh;
                    int fear = (int) Math.round((ratio - 1) * 30);
                    if (ch == Character.TIMID) fear += 12;
                    if (ch == Character.PROUD) fear = ratio > 6 && Wars.enemies(host).isEmpty() ? fear / 4 - 10 : -20;   // a proud leader is not to be frightened, short of ruin
                    if (ch == Character.HONOURABLE) fear -= 8;
                    rs.add(new Reason(fear, ratio > 1.2 ? gn + "'s army is the bigger" : "we can hold " + gn + " off", fear < 0 ? Beat.OBJ_PRIDE : null));
                    rs.add(new Reason((int) (-money(c.amount(), host) / 2 * coinW) - 8, "meeting demands made under threat", Beat.OBJ_PRIDE));
                    break;
                }
                if (hostGives) rs.add(new Reason((int) (-money(c.amount(), host) / 2 * coinW) - (c.kind() == Kind.REPARATIONS ? (int) (10 * pride) : 0),
                    c.amount() + " coins out of our treasury", Beat.OBJ_BURDEN));
                else rs.add(new Reason((int) Math.round(money(c.amount(), host) / 2 * coinW), c.amount() + " coins for our treasury", null));
            }
            case GOODS -> {
                int val = (int) Math.round(Accords.worth(c.item()) * c.amount());
                rs.add(hostGives ? new Reason((int) (-money(val, host) / 2), c.amount() + " " + Accords.itemWords(c.item()) + " out of our stores", Beat.OBJ_BURDEN)
                    : new Reason((int) Math.round(money(val, host) / 2 * coinW), c.amount() + " " + Accords.itemWords(c.item()) + " for our stores", null));
            }
            case LAND -> rs.add(hostGives ? new Reason((int) (-18 * pride), "giving up the disputed ground", Beat.OBJ_PRIDE)
                : new Reason(15, "the disputed ground ours", null));
            case CEASEFIRE, PEACE -> {
                if (!Wars.atWar(host, guest)) {
                    rs.add(new Reason(c.kind() == Kind.PEACE ? 2 : -6, "we're not at war", Beat.OBJ_NO_NEED));
                    break;
                }
                int weary = WarAndPeace.weariness(host) / 3;
                double edge = WarAndPeace.edge(host, guest);
                int v = weary + (int) Math.round((1.0 - edge) * 20) + (c.kind() == Kind.CEASEFIRE ? 4 : 0) + (peaceable ? 6 : martial ? -6 : 0);
                rs.add(new Reason(v, edge < 1 ? "the war is going against us" : weary > 5 ? "the town is weary of the war" : "the war is going our way", v < 0 ? Beat.OBJ_PRIDE : null));
            }
            case EMBARGO -> {
                UUID t = c.third();
                if (t == null || t.equals(host) || t.equals(guest)) { rs.add(new Reason(-50, "an embargo on nobody", Beat.OBJ_NO_NEED)); break; }
                int rt = Ledger.knowEachOther(host, t) ? Ledger.relation(host, t) : 0;
                int trade = (int) Rivalry.tradeRun(host, t);
                int v = (rt <= Diplomacy.UNEASY ? 14 : rt >= Diplomacy.FRIENDLY ? -22 : -6) - trade / 3;
                rs.add(new Reason(v, rt >= Diplomacy.FRIENDLY ? "we're on good terms with " + Villages.name(t) : rt <= Diplomacy.UNEASY
                    ? Villages.name(t) + " has it coming" : "we'd lose the trade with " + Villages.name(t), rt >= Diplomacy.FRIENDLY ? Beat.OBJ_FRIEND_OF_THIRD : null));
            }
            case WAR_PACT -> {
                UUID t = c.third();
                if (t == null || t.equals(host) || t.equals(guest)) { rs.add(new Reason(-50, "a war on nobody", Beat.OBJ_NO_NEED)); break; }
                int rt = Ledger.knowEachOther(host, t) ? Ledger.relation(host, t) : 0;
                int v = (rt <= Diplomacy.FEUD ? 18 : rt >= 0 ? -40 : -14) + (martial ? 8 : peaceable ? -18 : 0) + (Wars.enemies(host).isEmpty() ? 0 : -20);
                rs.add(new Reason(v, rt <= Diplomacy.FEUD ? "we'd settle our score with " + Villages.name(t) : "we've no quarrel with " + Villages.name(t)
                    + " worth a war", rt >= 0 ? Beat.OBJ_FRIEND_OF_THIRD : v < 0 ? Beat.OBJ_ETHOS : null));
            }
            case MILITARY_AID -> {
                if (hostGives) {
                    boolean bound = Accords.defends(host, guest);
                    int v = -10 - c.amount() * 3 + rel / 4 + (bound ? 25 : 0);
                    rs.add(new Reason(v, bound ? "our pact binds us to help" : "our guards on " + gn + "'s walls", v < 0 ? Beat.OBJ_DRAGGED : null));
                } else rs.add(new Reason(Wars.enemies(host).isEmpty() ? 2 : 14, gn + "'s guards on our walls", null));
            }
            case FOOD_AID -> {
                if (hostGives) {
                    int food = Contentment.of(level, host) == null ? 0 : Contentment.of(level, host).food();
                    int v = -c.amount() / 4 + (food >= 18 ? 6 : food <= 8 ? -20 : 0) + (ch == Character.HONOURABLE || ch == Character.GENIAL ? 6 : 0)
                        + (Market.hungry(guest) ? 6 : -4) + rel / 6;
                    rs.add(new Reason(v, food <= 8 ? "we've barely enough for ourselves" : Market.hungry(guest) ? gn + "'s folk are hungry" : "food out of our stores",
                        v < 0 ? Beat.OBJ_BURDEN : null));
                } else rs.add(new Reason(Market.hungry(host) ? 24 : 4, Market.hungry(host) ? "food, when we're short of it" : "food for our stores", null));
            }
            case LOAN -> {
                if (hostGives) {
                    int trust = Accords.perfidy(guest, day) > 0 ? -15 : 0;
                    int v = (int) (-money(c.amount(), host) / 3 + c.amount() / 10.0 * (ch == Character.GREEDY ? 0.6 : 0.3)) + trust + (Ledger.coins(guest) > c.amount() ? 4 : -4);
                    rs.add(new Reason(v, "lending " + c.amount() + " coins to " + gn, v < 0 ? Beat.OBJ_BURDEN : null));
                } else rs.add(new Reason((int) (money(c.amount(), host) / 4) - 2, "a loan of " + c.amount() + " coins", null));
            }
            case RECOGNITION -> rs.add(hostGives ? new Reason(rel < -20 ? -10 : 3, "recognising " + gn + "'s leader", rel < -20 ? Beat.OBJ_TRUST : null)
                : new Reason(3, gn + "'s recognition", null));
            case EXTRADITION -> rs.add(new Reason(3 + (Ethos.is(host, Ethos.Axis.DOORS, false) ? 3 : 0), "outlaws handed back", null));
            case MIGRATION -> rs.add(new Reason(Ethos.is(host, Ethos.Axis.DOORS, true) ? 8 : Ethos.is(host, Ethos.Axis.DOORS, false) ? -14 : 0,
                "folk coming and going freely", Ethos.is(host, Ethos.Axis.DOORS, false) ? Beat.OBJ_ETHOS : null));
            case PROMISE -> rs.add(hostGives ? new Reason(-1, "our word", null)
                : new Reason(Accords.perfidy(guest, day) > 0 ? 0 : ch == Character.HONOURABLE ? 8 : 5, gn + "'s word", null));
        }
    }

    /** How well two towns' books fit: wares one has to spare that the other is short of. */
    static int complement(ServerLevel level, UUID x, UUID y) {
        try {
            TradeBook.Book a = TradeBook.of(level, x), b = TradeBook.of(level, y);
            int n = 0;
            for (TradeBook.Entry e : a.surpluses()) if (b.get(e.ware()) != null && b.get(e.ware()).status() == TradeBook.Status.SHORT) n++;
            for (TradeBook.Entry e : b.surpluses()) if (a.get(e.ware()) != null && a.get(e.ware()).status() == TradeBook.Status.SHORT) n++;
            return Math.min(4, n);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ the counter-offer

    /** What the host would sign instead, and in words what changed; null when it is too far apart to bother. */
    public record Counter(List<Clause> clauses, String why) {}

    @Nullable
    public static Counter counter(ServerLevel level, UUID host, UUID guest, List<Clause> clauses, Mood mood) {
        Read r = evaluate(level, host, guest, clauses, mood);
        if (r.yes() || r.score < -45 || clauses.isEmpty()) return null;
        Character ch = character(host);
        // Leave out a clause it cannot stomach, if that does it.
        for (int i = 0; i < clauses.size(); i++) {
            List<Reason> one = new ArrayList<>();
            value(level, host, guest, clauses.get(i), ch, one, level.getDayTime() / 24000L);
            int v = 0;
            for (Reason x : one) v += x.weight;
            if (v > -20 || clauses.size() == 1) continue;
            List<Clause> less = new ArrayList<>(clauses);
            Clause gone = less.remove(i);
            if (evaluate(level, host, guest, less, mood).yes()) return new Counter(less, "leave out " + gone.kind().words);
        }
        // Less of what it gives: the tribute, the coin, the goods, the loan.
        for (int i = 0; i < clauses.size(); i++) {
            Clause c = clauses.get(i);
            if (!host.equals(c.giver()) || !c.kind().counted() || c.amount() <= 1 || c.kind() == Kind.ULTIMATUM) continue;
            for (double f : new double[]{ 0.75, 0.5, 0.3 }) {
                List<Clause> next = new ArrayList<>(clauses);
                int n = Math.max(1, (int) Math.round(c.amount() * f));
                next.set(i, c.withAmount(n));
                if (evaluate(level, host, guest, next, mood).yes()) return new Counter(next, "make it " + n + " in place of " + c.amount() + " (" + c.kind().words + ")");
            }
        }
        // Coin on top, from the guest: the least that does it, a grasping leader a little more.
        int purse = Ledger.coins(guest);
        int existing = -1;
        for (int i = 0; i < clauses.size(); i++) if (clauses.get(i).kind() == Kind.COINS && guest.equals(clauses.get(i).giver())) existing = i;
        for (int step = 1; step <= 12; step++) {
            int n = (int) Math.round(step * step * 5 * (ch == Character.GREEDY ? 1.3 : 1.0));
            if (n > purse) break;
            List<Clause> next = new ArrayList<>(clauses);
            if (existing >= 0) next.set(existing, next.get(existing).withAmount(next.get(existing).amount() + n));
            else next.add(new Clause(Kind.COINS, guest, host, n, 0, "-", null));
            if (ch == Character.CUNNING || ch == Character.PROUD) {
                boolean promised = false;
                for (Clause c : next) if (c.kind() == Kind.PROMISE && guest.equals(c.giver())) promised = true;
                if (!promised) next.add(new Clause(Kind.PROMISE, guest, host, 0, 24, "-", null));
            }
            if (evaluate(level, host, guest, next, mood).yes()) {
                String extra = ch == Character.CUNNING || ch == Character.PROUD ? ", and your word to back us" : "";
                return new Counter(next, "add " + n + " coins" + (existing >= 0 ? " to what you offer" : "") + extra);
            }
        }
        // A shorter term for what binds it.
        for (int i = 0; i < clauses.size(); i++) {
            Clause c = clauses.get(i);
            int wk = c.weeks() != 0 ? c.weeks() : c.kind().weeks;
            if (wk <= 4 || !c.kind().standing) continue;
            List<Clause> next = new ArrayList<>(clauses);
            next.set(i, c.withWeeks(Math.max(4, wk / 2)));
            if (evaluate(level, host, guest, next, mood).yes()) return new Counter(next, "make " + c.kind().words + " run " + Math.max(4, wk / 2) + " weeks, not " + wk);
        }
        return null;
    }

    // ------------------------------------------------------------------ a talk at the table

    /** The tones a player can take. */
    public enum Tone { COURTEOUS, FLATTER, BLUNT, THREAT, GENEROUS }

    /** One talk in progress: a player and a folk leader. */
    static final class Talk {
        final UUID player, host, guest;
        final String playerName;
        final Character ch;
        final boolean letter;
        int entityId = -1;
        UUID leaderId;
        int warmth, fear, patience, flattery, threats, gifts, courtesy, small;
        boolean ended, signed, walked;
        final List<String[]> log = new ArrayList<>();
        final Set<String> used = new HashSet<>();
        List<Clause> draft = new ArrayList<>();
        @Nullable List<Clause> counter;
        String counterWhy = "";
        final Random rng;

        Talk(UUID player, String playerName, UUID host, UUID guest, boolean letter, long seed) {
            this.player = player;
            this.playerName = playerName;
            this.host = host;
            this.guest = guest;
            this.letter = letter;
            this.ch = character(host);
            this.patience = patienceOf(ch);
            this.rng = new Random(seed);
        }

        Mood mood() { return new Mood(warmth, fear); }

        String[] vars(String... more) {
            List<String> v = new ArrayList<>(List.of("me", Villages.name(host), "them", Villages.name(guest), "you", playerName));
            v.addAll(List.of(more));
            return v.toArray(new String[0]);
        }

        void say(Beat b, String... more) {
            String s = ParleyLines.line(b, ch, rng, used, vars(more));
            if (!s.isEmpty()) log.add(new String[]{ "them", s });
        }

        void me(Beat b, String... more) {
            String s = ParleyLines.line(b, ch, rng, used, vars(more));
            if (!s.isEmpty()) log.add(new String[]{ "me", s });
        }

        void note(String s) {
            log.add(new String[]{ "note", s });
        }
    }

    private static final Map<UUID, Talk> TALKS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        TALKS.clear();
    }

    /** May this player sign for this town: its leader, or the envoy its leader named? */
    public static boolean maySign(@Nullable UUID town, UUID player) {
        if (town == null) return false;
        if (PlayerLeader.leads(town, player)) return true;
        String s = Ledger.note(town, "parley.envoy/" + player);
        return s != null && !s.isEmpty();
    }

    /** The town this player speaks for: the one it leads, else the one that named it envoy, else its home town. */
    @Nullable
    public static UUID speaksFor(Player p) {
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        if (led != null) return led;
        for (Villages.Village v : Villages.every()) if (maySign(v.id(), p.getUUID())) return v.id();
        for (Villages.Village v : Villages.every()) if (Citizens.is(v.id(), p.getUUID())) return v.id();
        return null;
    }

    /** "Let's talk terms" to a town's leader: the table opens (or the reason it does not). */
    public static String open(ServerPlayer p, VillageFolkEntity f) {
        UUID host = f.ownerId();
        if (host == null || !f.getUUID().equals(Villages.elder(host))) return "Terms? You want our leader for that, not me.";
        UUID guest = speaksFor(p);
        if (guest == null) return "And who would you be speaking for? Come back with a town behind you.";
        if (guest.equals(host)) return "We're the same town. Talk to the council.";
        if (PlayerLeader.leaderId(host) != null) return "The town is led by a player. Write to them.";
        ServerLevel level = (ServerLevel) p.level();
        Talk t = new Talk(p.getUUID(), p.getName().getString(), host, guest, false, level.getGameTime() ^ p.getUUID().getMostSignificantBits());
        t.entityId = f.getId();
        t.leaderId = f.getUUID();
        greet(level, t);
        TALKS.put(p.getUUID(), t);
        send(p, t, "talk", true);
        return ParleyLines.line(Beat.RAISE, t.ch, t.rng, new HashSet<>(), t.vars("topic", topic(level, host)));
    }

    /** The diplomacy desk at home: letters, treaties, the web of relations, and terms to write to any town known. */
    public static void openDesk(ServerPlayer p, @Nullable UUID writeTo) {
        UUID mine = speaksFor(p);
        ServerLevel level = (ServerLevel) p.level();
        Talk t = null;
        if (mine != null && writeTo != null && !writeTo.equals(mine)) {
            t = new Talk(p.getUUID(), p.getName().getString(), writeTo, mine, true, level.getGameTime());
            t.note("A letter to " + Villages.name(writeTo) + ". Set the terms; the read of how they'll take it is your clerk's best guess.");
            TALKS.put(p.getUUID(), t);
        }
        send(p, t, t == null ? "letters" : "talk", true);
    }

    /** The greeting, and what the leader brings up of its own accord. */
    static void greet(ServerLevel level, Talk t) {
        long day = level.getDayTime() / 24000L;
        UUID h = t.host, g = t.guest;
        int rel = Ledger.relation(h, g);
        String mem = Ledger.note(h, "parley.mem/" + g);
        if (Wars.atWar(h, g)) t.say(Beat.GREET_ENEMY);
        else if ((mem == null || mem.isEmpty()) && !Ledger.knowEachOther(h, g)) t.say(Beat.GREET_FIRST);
        else if (rel >= Diplomacy.FRIENDLY) t.say(Beat.GREET_FRIEND);
        else if (rel <= Diplomacy.UNEASY) t.say(Beat.GREET_COLD);
        else t.say(Beat.OPENING);
        int said = 0;
        List<Beat> remarks = new ArrayList<>();
        if (Accords.brokenWith(g, h) > 0) remarks.add(Beat.RECALL_BROKEN);
        else if (Accords.perfidy(g, day) > 0) remarks.add(Beat.RECALL_PERFIDY);
        if (mem != null && !mem.isEmpty()) {
            String[] m = mem.split("\\|");
            String how = m.length > 1 ? m[1] : "";
            switch (how) {
                case "threat" -> remarks.add(Beat.RECALL_THREAT);
                case "walkout" -> remarks.add(Beat.RECALL_WALKOUT);
                case "gift" -> remarks.add(Beat.RECALL_GIFT);
                case "deal" -> remarks.add(Beat.RECALL_DEAL);
                default -> { }
            }
            if (how.equals("threat")) t.warmth -= 6;
            if (how.equals("walkout")) t.warmth -= 3;
            if (how.equals("gift") || how.equals("deal")) t.warmth += 3;
        }
        long lastWar = WarBooks.num(Ledger.note(h, "wp.lastwar"), -1000);
        if (!Wars.atWar(h, g) && day - lastWar < 20 && rel < 0) remarks.add(Beat.RECENT_WAR);
        if (Market.hungry(h)) remarks.add(Beat.FAMINE_US);
        if (Market.hungry(g)) remarks.add(Beat.FAMINE_YOU);
        long since = PlayerLeader.since(g);
        if (since >= 0 && day - since <= 5) remarks.add(Beat.NEW_LEADER_YOU);
        List<UUID> wars = Wars.enemies(h);
        wars.remove(g);
        if (!wars.isEmpty()) remarks.add(Beat.AT_WAR_ELSEWHERE);
        if (strength(level, g) > strength(level, h) * 3 / 2) remarks.add(Beat.YOU_STRONG);
        if (PlayerLeader.leaderId(g) != null && PlayerLeader.approval(g) < 35) remarks.add(Beat.YOUR_FOLK_GRUMBLE);
        for (Beat b : remarks) {
            if (said >= 2) break;
            t.say(b, "third", wars.isEmpty() ? "" : Villages.name(wars.get(0)));
            said++;
        }
    }

    /** Small talk: what's on the town's mind. */
    static String topic(ServerLevel level, UUID town) {
        if (Market.hungry(town)) return "harvest";
        if (!Wars.enemies(town).isEmpty()) return "war";
        String[] t = { "harvest", "roads", "weather", "market", "river", "prices", "new houses", "price of iron", "wool", "fair" };
        return t[(int) Math.floorMod(level.getDayTime() / 24000L + town.hashCode(), t.length)];
    }

    /** A tone taken: the player's line, the leader's answer, and what it does to the talk. */
    static void tone(ServerLevel level, Talk t, Tone tone) {
        Character ch = t.ch;
        int sh = strength(level, t.host), sg = strength(level, t.guest);
        switch (tone) {
            case COURTEOUS -> {
                t.me(Beat.P_COURTEOUS);
                int d = ch == Character.HONOURABLE ? 5 : ch == Character.CUNNING ? 1 : 3;
                if (t.courtesy++ >= 3) d = 1;
                t.warmth += d;
                t.say(Beat.COURTEOUS);
                t.patience -= 4;
            }
            case FLATTER -> {
                t.me(Beat.P_FLATTER);
                int n = t.flattery++;
                if (ch == Character.CUNNING) {
                    t.warmth += n == 0 ? 1 : -4;
                    t.say(n == 0 ? Beat.FLATTERED : Beat.FLATTERY_SEEN);
                } else if (ch == Character.BLUNT) {
                    t.warmth -= 2;
                    t.say(Beat.BLUNT_DISLIKED);
                } else {
                    int base = ch == Character.PROUD ? 8 : ch == Character.GENIAL ? 6 : 5;
                    double f = n == 0 ? 1 : n == 1 ? 0.5 : n == 2 ? 0.25 : -0.5;
                    t.warmth += (int) Math.round(base * f);
                    t.say(f > 0.3 ? Beat.FLATTERED : Beat.FLATTERY_TIRED);
                }
                t.patience -= 6;
            }
            case BLUNT -> {
                t.me(Beat.P_BLUNT);
                int d = switch (ch) {
                    case BLUNT -> 5;
                    case HONOURABLE -> 2;
                    case GREEDY, CUNNING -> 1;
                    case PROUD -> -4;
                    case TIMID, GENIAL -> -2;
                };
                t.warmth += d;
                t.say(d >= 0 ? Beat.BLUNT_LIKED : Beat.BLUNT_DISLIKED);
                t.patience -= 2;
            }
            case THREAT -> {
                t.me(Beat.P_THREAT);
                double ratio = sg / (double) sh;
                int n = t.threats++;
                if (ratio < 0.9) {
                    t.warmth -= 6;
                    t.say(Beat.THREAT_LAUGHED);
                } else {
                    int gain = (int) Math.round(Math.min(2.5, ratio) * 10) >> Math.min(3, n);
                    switch (ch) {
                        case TIMID -> { t.fear += gain * 2; t.warmth -= 6; t.say(Beat.THREAT_YIELD); }
                        case GREEDY, GENIAL -> { t.fear += gain; t.warmth -= 8; t.say(Beat.THREAT_COLD); }
                        case CUNNING -> { t.fear += gain; t.warmth -= 10; t.say(Beat.THREAT_COLD); }
                        case BLUNT -> { t.fear += gain / 2; t.warmth -= 8; t.say(Beat.THREAT_COLD); }
                        case HONOURABLE -> { t.warmth -= 15; t.say(Beat.THREAT_COLD); }
                        case PROUD -> { t.warmth -= 25; t.patience -= 40; t.say(Beat.THREAT_BACKFIRE); }
                    }
                }
                t.patience -= 15;
            }
            case GENEROUS -> {
                int gift = Math.max(5, Math.min(25, Ledger.coins(t.guest) / 10));
                boolean leader = maySign(t.guest, t.player);
                ServerPlayer sp = level.getServer().getPlayerList().getPlayer(t.player);
                int paid;
                if (leader) paid = Ledger.takeCoins(t.guest, gift);
                else if (sp != null && Market.coinsHeld(sp) >= gift) {
                    Market.payOut(sp, gift);
                    paid = gift;
                } else paid = 0;
                if (paid <= 0) {
                    t.note("You've nothing to give: the purse is empty.");
                    return;
                }
                Ledger.addCoins(t.host, paid);
                if (!leader && sp != null) CoinCensus.playerIn(t.host, paid, sp, PlayerFinance.Cat.GIFTS, "a gift at the table");
                t.me(Beat.P_GENEROUS);
                double w = money(paid, t.host) / 2 * (ch == Character.GREEDY ? 2 : ch == Character.PROUD ? 0.6 : 1) / (1 + t.gifts++);
                t.warmth += (int) Math.max(1, Math.round(w));
                t.note(paid + " coins from " + (leader ? Villages.name(t.guest) + "'s treasury" : "your purse") + " to " + Villages.name(t.host) + "'s.");
                t.say(ch == Character.GREEDY ? Beat.GIFT_GREEDY : ch == Character.PROUD ? Beat.GIFT_PROUD : Beat.GIFT_THANKS);
                t.patience -= 2;
            }
        }
        patience(t);
    }

    /** The leader's patience: thin, it says so; gone, it ends the talk. */
    static void patience(Talk t) {
        if (t.ended) return;
        if (t.patience <= 0) {
            t.say(Beat.WALKOUT_THEM);
            t.ended = true;
        } else if (t.patience <= 20 && !t.used.contains("warned")) {
            t.used.add("warned");
            t.say(Beat.PATIENCE_LOW);
        }
    }

    /** The proposal on the table, put: yes (signed there and then), a counter, the council's vote, or no. */
    static void propose(ServerLevel level, ServerPlayer p, Talk t, List<Clause> clauses, boolean theirs) {
        if (t.ended) return;
        if (!maySign(t.guest, t.player)) {
            t.note("Only " + Villages.name(t.guest) + "'s leader, or the envoy it names, can sign a treaty. You can carry letters.");
            return;
        }
        if (clauses.isEmpty()) {
            t.note("There's nothing on the table yet. Add a term.");
            return;
        }
        String kinds = words(clauses);
        if (theirs) t.me(Beat.P_TAKE_COUNTER);
        else t.me(Beat.P_PROPOSE, "kind", kinds);
        Clause lead = clauses.get(0);
        for (Clause c : clauses) {
            Beat special = switch (c.kind()) {
                case PEACE, CEASEFIRE -> Beat.CONSIDER_PEACE;
                case MARRIAGE -> Beat.CONSIDER_MARRIAGE;
                case VASSALAGE -> Beat.CONSIDER_VASSAL;
                case ULTIMATUM -> Beat.CONSIDER_ULTIMATUM;
                case WAR_PACT -> Beat.CONSIDER_WAR_PACT;
                default -> null;
            };
            if (special != null) { lead = c; break; }
        }
        if (!theirs) t.say(switch (lead.kind()) {
            case PEACE, CEASEFIRE -> Beat.CONSIDER_PEACE;
            case MARRIAGE -> Beat.CONSIDER_MARRIAGE;
            case VASSALAGE -> Beat.CONSIDER_VASSAL;
            case ULTIMATUM -> Beat.CONSIDER_ULTIMATUM;
            case WAR_PACT -> Beat.CONSIDER_WAR_PACT;
            case COINS, LOAN, REPARATIONS, TRIBUTE -> Beat.CONSIDER_MONEY;
            default -> Beat.CONSIDER;
        }, "kind", lead.kind().words, "amount", Integer.toString(lead.amount()), "third", lead.third() == null ? "" : Villages.name(lead.third()));
        t.patience -= 8;
        Read r = evaluate(level, t.host, t.guest, clauses, t.mood());
        long day = level.getDayTime() / 24000L;
        boolean ultimatum = false;
        for (Clause c : clauses) if (c.kind() == Kind.ULTIMATUM) ultimatum = true;
        if (r.yes()) {
            if (r.council()) {
                t.say(Beat.COUNCIL_NEEDED);
                if (r.score + r.councilLean < 0) {
                    t.say(Beat.COUNCIL_NO);
                    t.counter = null;
                    patience(t);
                    return;
                }
                t.say(Beat.COUNCIL_YES);
            }
            t.say(r.score < 6 ? Beat.ACCEPT_RELUCTANT : Beat.ACCEPT);
            String done = Accords.sign(level, t.host, t.guest, clauses, day, p, false);
            if (done.startsWith("!")) {
                t.note("The clerks stop: " + done.substring(1) + ".");
                return;
            }
            t.me(Beat.P_SHAKE);
            t.say(Beat.HANDSHAKE);
            t.note("Signed: " + done + ". A copy is in your pack.");
            t.signed = true;
            t.counter = null;
            t.draft = new ArrayList<>();
            return;
        }
        Counter c = ultimatum ? null : counter(level, t.host, t.guest, clauses, t.mood());
        if (c != null) {
            t.counter = c.clauses();
            t.counterWhy = c.why();
            t.say(Beat.COUNTER, "why", c.why());
        } else {
            Reason worst = worst(r);
            if (worst != null && worst.beat != null) t.say(worst.beat, "third", thirdOf(clauses));
            t.say(r.score < -40 ? Beat.REFUSE_FLAT : Beat.REFUSE, "why", worst == null ? "it isn't enough" : worst.words);
            t.counter = null;
            if (ultimatum) {
                for (Clause u : clauses) {
                    if (u.kind() != Kind.ULTIMATUM) continue;
                    if (WarAndPeace.declare(level, t.guest, t.host, day, WarAndPeace.Goal.TRIBUTE, u.amount(), u.amount() + " coins, refused")) {
                        t.note("They refused your demands. " + Villages.name(t.guest) + " is at war with " + Villages.name(t.host) + ".");
                        t.ended = true;
                    }
                }
            }
        }
        patience(t);
    }

    static String thirdOf(List<Clause> clauses) {
        for (Clause c : clauses) if (c.third() != null) return Villages.name(c.third());
        return "them";
    }

    @Nullable
    static Reason worst(Read r) {
        Reason w = null;
        for (Reason x : r.reasons) if (w == null || x.weight < w.weight) w = x;
        return w == null || w.weight >= 0 ? null : w;
    }

    static String words(List<Clause> clauses) {
        List<String> out = new ArrayList<>();
        for (Clause c : clauses) out.add(c.kind().words);
        return String.join(", ", out);
    }

    /** "Meet me halfway": the counter's extra eased toward the player's terms, by the leader's nature, if it can be. */
    static void haggle(ServerLevel level, Talk t) {
        if (t.ended || t.counter == null) return;
        t.me(Beat.P_HAGGLE);
        t.patience -= 15;
        t.warmth -= 1;
        double give = switch (t.ch) {
            case TIMID -> 0.6;
            case GENIAL -> 0.5;
            case HONOURABLE -> 0.4;
            case BLUNT, PROUD -> 0.3;
            case CUNNING -> 0.25;
            case GREEDY -> 0.2;
        };
        List<Clause> eased = new ArrayList<>();
        boolean changed = false;
        for (Clause c : t.counter) {
            Clause was = null;
            for (Clause d : t.draft) if (d.kind() == c.kind() && d.giver().equals(c.giver())) was = d;
            if (c.kind().counted() && c.giver().equals(t.guest)) {
                int from = was == null ? 0 : was.amount();
                if (c.amount() > from) {
                    int n = (int) Math.round(c.amount() - (c.amount() - from) * give);
                    if (n < c.amount()) { c = c.withAmount(n); changed = true; }
                }
            } else if (c.kind().counted() && c.giver().equals(t.host) && was != null && c.amount() < was.amount()) {
                int n = (int) Math.round(c.amount() + (was.amount() - c.amount()) * give);
                if (n > c.amount()) { c = c.withAmount(n); changed = true; }
            }
            eased.add(c);
        }
        int slack = Math.max(0, t.warmth / 2) + 4;
        if (changed && evaluate(level, t.host, t.guest, eased, t.mood()).score >= -slack && t.patience > 15) {
            t.counter = eased;
            t.say(Beat.HAGGLE_GIVE);
            t.counterWhy = describe(eased, t.guest);
        } else {
            t.say(Beat.HAGGLE_FIRM);
        }
        patience(t);
    }

    static String describe(List<Clause> clauses, UUID guest) {
        List<String> out = new ArrayList<>();
        for (Clause c : clauses) out.add(c.words());
        return String.join("; ", out);
    }

    /** The talk ends: the leader remembers how it went. */
    static void close(ServerLevel level, Talk t, boolean walkedOut) {
        if (t.letter) return;
        long day = level.getDayTime() / 24000L;
        if (walkedOut && !t.ended) {
            t.me(Beat.P_WALK_OUT);
            t.say(Beat.FAREWELL_BAD);
            Bonds.remember(t.host, t.guest, day, -2, t.playerName + " of " + Villages.name(t.guest) + " walked out of our talks");
            t.walked = true;
        } else if (!t.ended) {
            t.say(t.signed || t.warmth >= 0 ? Beat.FAREWELL_GOOD : Beat.FAREWELL_BAD);
        }
        t.ended = true;
        String how = t.signed ? "deal" : t.threats > 0 ? "threat" : t.walked ? "walkout" : t.gifts > 0 ? "gift" : "talk";
        Ledger.note(t.host, "parley.mem/" + t.guest, day + "|" + how + "|" + t.warmth + "|" + t.fear);
        if (t.threats > 0) Bonds.remember(t.host, t.guest, day, -3, t.playerName + " of " + Villages.name(t.guest) + " threatened us at the table");
        if (t.warmth >= 10) Ledger.relate(t.host, t.guest, 2);
        if (t.warmth <= -15) Ledger.relate(t.host, t.guest, -3);
        if (t.leaderId != null && level.getEntity(t.leaderId) instanceof VillageFolkEntity f) {
            f.persona().remember(day, "I talked terms with " + t.playerName + " of " + Villages.name(t.guest) + ": " + switch (how) {
                case "deal" -> "we signed";
                case "threat" -> "it threatened us";
                case "walkout" -> "it walked out";
                case "gift" -> "it came bearing gifts";
                default -> "nothing came of it";
            }, 4);
        }
    }

    // ------------------------------------------------------------------ the wire (ParleyNetwork)

    /** What the screen asked: a tone, the terms changed, a proposal, a haggle, a letter, a treaty torn up... */
    public static void act(ServerPlayer p, CompoundTag a) {
        ServerLevel level = (ServerLevel) p.level();
        String act = a.getString("act");
        Talk t = TALKS.get(p.getUUID());
        String tab = a.contains("tab") ? a.getString("tab") : "talk";
        switch (act) {
            case "tone" -> {
                if (t != null && !t.ended && !t.letter) {
                    try { tone(level, t, Tone.valueOf(a.getString("tone"))); } catch (IllegalArgumentException ignored) { }
                }
            }
            case "small" -> {
                if (t != null && !t.ended && !t.letter) {
                    String topic = topic(level, t.host);
                    t.me(Beat.P_SMALL_TALK, "topic", topic);
                    t.say(Beat.SMALL_TALK, "topic", topic);
                    t.patience -= t.ch == Character.BLUNT ? 12 : t.ch == Character.GENIAL ? 0 : 4;
                    t.warmth += t.ch == Character.GENIAL ? 2 : t.ch == Character.BLUNT ? -1 : t.small++ < 2 ? 1 : 0;
                    patience(t);
                }
            }
            case "opinion" -> {
                if (t != null && !t.ended && !t.letter) {
                    t.me(Beat.P_OPINION);
                    List<Reason> rs = new ArrayList<>();
                    attitude(level, t.host, t.guest, t.mood(), rs);
                    rs.sort((x, y) -> Integer.compare(Math.abs(y.weight), Math.abs(x.weight)));
                    List<String> top = new ArrayList<>();
                    for (Reason r : rs) if (top.size() < 2 && r.weight != 0 && !r.words.startsWith("the leader is")) top.add(r.words);
                    t.say(Beat.OPINION, "why", top.isEmpty() ? "we hardly know you" : String.join("; and ", top));
                    t.patience -= 4;
                    patience(t);
                }
            }
            case "draft" -> {
                if (t != null) t.draft = clauses(level, t, a.getList("clauses", Tag.TAG_COMPOUND));
            }
            case "propose" -> {
                if (t != null) {
                    t.draft = clauses(level, t, a.getList("clauses", Tag.TAG_COMPOUND));
                    if (t.letter) Letters.post(level, p, t.guest, t.host, t.draft, a.getBoolean("courier"));
                    else propose(level, p, t, t.draft, false);
                    if (t.letter) {
                        TALKS.remove(p.getUUID());
                        t = null;
                        tab = "letters";
                    }
                }
            }
            case "take" -> {
                if (t != null && t.counter != null) {
                    List<Clause> c = t.counter;
                    t.draft = new ArrayList<>(c);
                    propose(level, p, t, c, true);
                }
            }
            case "haggle" -> {
                if (t != null) haggle(level, t);
            }
            case "walk" -> {
                if (t != null) close(level, t, true);
            }
            case "close" -> {
                if (t != null) {
                    close(level, t, false);
                    TALKS.remove(p.getUUID());
                }
                return;
            }
            case "write" -> {
                UUID to = WarBooks.id(a.getString("town"));
                if (to != null) openDesk(p, to);
                return;
            }
            case "repudiate" -> {
                String said = Accords.repudiate(level, p, a.getString("id"));
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal(said.startsWith("!") ? said.substring(1) : said));
                tab = "treaties";
            }
            case "renew" -> {
                renewAsk(level, p, a.getString("id"));
                tab = "treaties";
            }
            case "letter" -> {
                Letters.answer(level, p, a.getString("id"), a.getBoolean("yes"));
                tab = "letters";
            }
            case "appoint" -> {
                appoint(p, a.getString("player"));
                tab = "letters";
            }
            default -> { }
        }
        send(p, t, tab, false);
    }

    /** Clauses from the screen: "me" and "them" made the two towns; nonsense left out. */
    static List<Clause> clauses(ServerLevel level, Talk t, ListTag l) {
        List<Clause> out = new ArrayList<>();
        for (int i = 0; i < l.size() && out.size() < 8; i++) {
            CompoundTag c = l.getCompound(i);
            Kind k = Kind.named(c.getString("kind"));
            if (k == null) continue;
            boolean mine = !"them".equals(c.getString("giver"));
            UUID giver = mine ? t.guest : t.host, getter = mine ? t.host : t.guest;
            UUID third = WarBooks.id(c.getString("third"));
            int amount = Math.max(0, Math.min(5000, c.getInt("amount")));
            int weeks = Math.max(-1, Math.min(104, c.getInt("weeks")));
            out.add(new Clause(k, giver, getter, amount, weeks, c.getString("item").isEmpty() ? "-" : c.getString("item"), third));
        }
        return out;
    }

    static CompoundTag tag(Clause c, UUID guest) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", c.kind().name());
        t.putString("giver", c.giver().equals(guest) ? "me" : "them");
        t.putInt("amount", c.amount());
        t.putInt("weeks", c.weeks());
        t.putString("item", c.item() == null ? "-" : c.item());
        t.putString("third", c.third() == null ? "" : c.third().toString());
        t.putString("words", c.words());
        return t;
    }

    /** A treaty near its end renewed: the other side asked (a folk leader by its read of it now). */
    static void renewAsk(ServerLevel level, ServerPlayer p, String id) {
        UUID town = PlayerLeader.townLedBy(p.getUUID());
        if (town == null) return;
        long day = level.getDayTime() / 24000L;
        for (Accords.Accord a : Accords.active(town)) {
            if (!a.id().equals(id)) continue;
            UUID other = a.other(town);
            boolean yes = PlayerLeader.leaderId(other) != null || evaluate(level, other, town, List.of(a.clause()), Mood.NONE).score >= -5;
            if (yes) {
                Accords.renew(a, day);
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal(Villages.name(other) + " agreed: " + a.kind().words + " renewed."));
            } else {
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal(Villages.name(other) + " will not renew " + a.kind().words + " as it stands. Talk terms in person."));
            }
        }
    }

    /** The leader names a player its envoy (or, named again, un-names it). */
    static void appoint(ServerPlayer p, String name) {
        UUID town = PlayerLeader.townLedBy(p.getUUID());
        if (town == null || name == null || name.isEmpty()) return;
        ServerPlayer who = p.getServer().getPlayerList().getPlayerByName(name);
        if (who == null || who == p) return;
        String key = "parley.envoy/" + who.getUUID();
        boolean was = Ledger.note(town, key) != null && !Ledger.note(town, key).isEmpty();
        Ledger.note(town, key, was ? "" : who.getName().getString());
        String line = was ? who.getName().getString() + " is no longer " + Villages.name(town) + "'s envoy."
            : who.getName().getString() + " is now " + Villages.name(town) + "'s envoy, and may sign treaties for it.";
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal(line));
        who.sendSystemMessage(net.minecraft.network.chat.Component.literal(line));
    }

    /** The whole table, for the screen. */
    static void send(ServerPlayer p, @Nullable Talk t, String tab, boolean open) {
        CompoundTag d = data((ServerLevel) p.level(), p, t);
        d.putBoolean("open", open);
        d.putString("tab", tab);
        com.jrpetty.mcassistant.net.ParleyNetwork.send(p, d);
    }

    public static CompoundTag data(ServerLevel level, ServerPlayer p, @Nullable Talk t) {
        CompoundTag d = new CompoundTag();
        long day = level.getDayTime() / 24000L;
        UUID mine = speaksFor(p);
        d.putBoolean("leader", mine != null && maySign(mine, p.getUUID()));
        d.putString("mine", mine == null ? "" : mine.toString());
        d.putString("mineName", mine == null ? "no town" : Villages.name(mine));
        d.putString("playerName", p.getName().getString());
        d.putInt("coins", mine == null ? 0 : Ledger.coins(mine));
        d.putInt("day", (int) day);
        if (t != null) {
            CompoundTag th = new CompoundTag();
            th.putString("id", t.host.toString());
            th.putString("town", Villages.name(t.host));
            th.putString("leader", capitalWords(Accords.leaderWords(t.host)));
            th.putInt("entity", t.entityId);
            th.putString("uuid", t.leaderId == null ? "" : t.leaderId.toString());
            th.putString("char", t.ch.word);
            th.putString("how", t.ch.how);
            int rel = Ledger.relation(t.host, t.guest);
            th.putInt("relation", rel);
            th.putString("terms", Diplomacy.terms(rel).words);
            th.putInt("coins", Ledger.coins(t.host));
            th.putString("mood", moodWord(t));
            th.putInt("patience", Math.max(0, t.patience));
            th.putInt("patienceMax", patienceOf(t.ch));
            th.putString("gov", Government.of(t.host).words);
            th.putBoolean("council", councilVotes(t.host));
            th.putInt("colour", Villages.colour(t.host));
            List<Reason> rs = new ArrayList<>();
            attitude(level, t.host, t.guest, t.mood(), rs);
            th.put("reasons", reasons(rs));
            List<String> treaties = new ArrayList<>();
            for (Accords.Accord a : Accords.between(t.host, t.guest)) treaties.add(a.kind().words);
            th.putString("treaties", String.join(", ", treaties));
            d.put("them", th);
            d.putBoolean("letterMode", t.letter);
            d.putBoolean("ended", t.ended);
            d.putBoolean("signed", t.signed);
            ListTag log = new ListTag();
            for (String[] l : t.log.subList(Math.max(0, t.log.size() - 60), t.log.size())) {
                CompoundTag e = new CompoundTag();
                e.putString("who", l[0]);
                e.putString("text", l[1]);
                log.add(e);
            }
            d.put("log", log);
            ListTag dr = new ListTag();
            for (Clause c : t.draft) dr.add(tag(c, t.guest));
            d.put("draft", dr);
            if (t.counter != null) {
                ListTag co = new ListTag();
                for (Clause c : t.counter) co.add(tag(c, t.guest));
                d.put("counter", co);
                d.putString("counterWhy", t.counterWhy);
            }
            Read r = evaluate(level, t.host, t.guest, t.draft, t.letter ? Mood.NONE : t.mood());
            d.putInt("lean", t.draft.isEmpty() ? 0 : r.likelihood());
            d.putBoolean("needsCouncil", r.council());
            List<Reason> clauseReasons = new ArrayList<>();
            for (Reason x : r.reasons) if (!rs.contains(x)) clauseReasons.add(x);
            d.put("leanWhy", reasons(clauseReasons));
            d.put("kinds", kinds(level, t));
            d.put("wares", wares(level, t.guest));
            d.put("hostWares", wares(level, t.host));
        }
        ListTag towns = new ListTag();
        for (Villages.Village v : Villages.every()) {
            CompoundTag e = new CompoundTag();
            e.putString("id", v.id().toString());
            e.putString("name", Villages.name(v.id()));
            e.putInt("x", v.centre().getX());
            e.putInt("z", v.centre().getZ());
            e.putInt("colour", Villages.colour(v.id()));
            e.putString("char", character(v.id()).word);
            e.putString("leader", capitalWords(Accords.leaderWords(v.id())));
            e.putInt("folk", Villages.headcount(v.id()));
            e.putBoolean("known", mine != null && (mine.equals(v.id()) || Ledger.knowEachOther(mine, v.id())));
            e.putBoolean("atWar", !Wars.enemies(v.id()).isEmpty());
            e.putInt("perfidy", Accords.perfidy(v.id(), day));
            towns.add(e);
        }
        d.put("towns", towns);
        ListTag edges = new ListTag();
        List<Villages.Village> all = Villages.every();
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                UUID a = all.get(i).id(), b = all.get(j).id();
                if (!Ledger.knowEachOther(a, b)) continue;
                CompoundTag e = new CompoundTag();
                e.putString("a", a.toString());
                e.putString("b", b.toString());
                e.putInt("rel", Ledger.relation(a, b));
                e.putBoolean("war", Wars.atWar(a, b));
                List<String> pacts = new ArrayList<>();
                boolean pact = false, trade = false;
                for (Accords.Accord x : Accords.between(a, b)) {
                    if (!x.told() && (mine == null || !x.involves(mine))) continue;
                    pacts.add(x.kind().words);
                    if (x.kind() == Kind.DEFENSIVE_PACT || x.kind() == Kind.ALLIANCE) pact = true;
                    if (x.kind() == Kind.TRADE || x.kind() == Kind.ROUTE || x.kind() == Kind.SUPPLY) trade = true;
                }
                if (Envoys.allied(a, b)) pact = true;
                e.putBoolean("pact", pact);
                e.putBoolean("trade", trade || Envoys.pact(a, b));
                e.putString("pacts", String.join(", ", pacts));
                edges.add(e);
            }
        }
        d.put("edges", edges);
        ListTag news = new ListTag();
        for (String s : Accords.news()) news.add(net.minecraft.nbt.StringTag.valueOf(s));
        d.put("news", news);
        ListTag tr = new ListTag();
        if (mine != null) {
            for (Accords.Accord a : Accords.of(mine)) {
                CompoundTag e = new CompoundTag();
                e.putString("id", a.id());
                e.putString("kind", a.kind().words);
                e.putString("other", Villages.name(a.other(mine)));
                e.putString("words", Accords.capital(a.clause().words()));
                e.putString("status", a.status().name().toLowerCase(Locale.ROOT));
                e.putInt("signed", (int) a.signed() + 1);
                e.putInt("until", a.until() < 0 ? -1 : (int) a.until() + 1);
                e.putBoolean("active", a.active());
                e.putBoolean("renew", a.active() && a.until() >= 0 && a.until() - day <= 7 && Accords.renewable(a));
                e.putString("breaker", a.breaker() == null ? "" : Villages.name(a.breaker()));
                tr.add(e);
                if (tr.size() >= 40) break;
            }
        }
        d.put("treaties", tr);
        d.put("letters", Letters.list(level, p, mine));
        ListTag envoys = new ListTag();
        if (mine != null && PlayerLeader.leads(mine, p.getUUID())) {
            for (ServerPlayer o : level.getServer().getPlayerList().getPlayers()) {
                if (o == p) continue;
                CompoundTag e = new CompoundTag();
                e.putString("name", o.getName().getString());
                e.putBoolean("on", maySign(mine, o.getUUID()));
                envoys.add(e);
            }
        }
        d.put("envoys", envoys);
        return d;
    }

    static String capitalWords(String s) {
        return Accords.capital(s);
    }

    static String moodWord(Talk t) {
        if (t.ended && !t.signed) return "done talking";
        int w = t.warmth;
        if (t.fear >= 15) return "uneasy";
        return w >= 15 ? "warm" : w >= 5 ? "agreeable" : w > -5 ? "guarded" : w > -15 ? "irritated" : "angry";
    }

    static ListTag reasons(List<Reason> rs) {
        ListTag l = new ListTag();
        for (Reason r : rs) {
            if (r.weight == 0) continue;
            CompoundTag e = new CompoundTag();
            e.putInt("w", r.weight);
            e.putString("t", r.words);
            l.add(e);
        }
        return l;
    }

    /** Every kind, with whether it makes sense now and why not. */
    static ListTag kinds(ServerLevel level, Talk t) {
        ListTag l = new ListTag();
        boolean war = Wars.atWar(t.host, t.guest);
        boolean prisoners = false;
        for (Prisoners.Pow p : Prisoners.heldBy(t.host)) if (t.guest.equals(p.home)) prisoners = true;
        for (Prisoners.Pow p : Prisoners.heldBy(t.guest)) if (t.host.equals(p.home)) prisoners = true;
        for (Kind k : Kind.values()) {
            CompoundTag e = new CompoundTag();
            e.putString("id", k.name());
            e.putString("words", k.words);
            e.putString("effect", k.effect);
            e.putBoolean("mutual", k.mutual());
            e.putBoolean("counted", k.counted());
            e.putBoolean("third", k.third());
            e.putBoolean("ware", k.ware());
            e.putInt("weeks", k.weeks);
            String no = switch (k) {
                case CEASEFIRE, PEACE -> war ? "" : "you're not at war";
                case RANSOM -> prisoners ? "" : "neither holds the other's folk";
                case DEFENSIVE_PACT, NON_AGGRESSION, ALLIANCE, TRADE, ROUTE, MARRIAGE, EXTRADITION, MIGRATION ->
                    Accords.has(t.host, t.guest, k) ? "already in force" : war ? "not while you're at war" : "";
                case BORDER -> Borders.contested(t.host, t.guest) || Borders.disputed(t.host, t.guest) ? "" : "no line in dispute";
                case LAND -> Borders.contested(t.host, t.guest) || Borders.disputed(t.host, t.guest) ? "" : "no ground in dispute";
                case MILITARY_AID -> Wars.enemies(t.guest).isEmpty() && Wars.enemies(t.host).isEmpty() ? "nobody is at war" : "";
                default -> "";
            };
            e.putString("no", no);
            l.add(e);
        }
        return l;
    }

    static ListTag wares(ServerLevel level, UUID town) {
        ListTag l = new ListTag();
        for (Object[] w : Accords.stock(level, town, 8)) {
            CompoundTag e = new CompoundTag();
            e.putString("id", (String) w[0]);
            e.putString("name", Accords.itemWords((String) w[0]));
            e.putInt("n", (int) w[1]);
            l.add(e);
        }
        return l;
    }

    // ------------------------------------------------------------------ talk menu

    /** [FolkTalk.talkContext] " parley" for a town's leader a player can talk terms with; " letter" with a letter for it. */
    public static String contextFlags(VillageFolkEntity f, ServerPlayer p) {
        UUID town = f.ownerId();
        if (town == null || !f.getUUID().equals(Villages.elder(town))) return "";
        StringBuilder sb = new StringBuilder();
        UUID mine = speaksFor(p);
        if (mine != null && !mine.equals(town)) sb.append(" parley");
        if (Letters.carrying(p, town)) sb.append(" letter");
        return sb.toString();
    }

    /** [PlayerCivic.talk] A player's words about terms, letters or the desk; the folk's answer, or null. */
    @Nullable
    public static String talk(VillageFolkEntity f, ServerPlayer p, String t) {
        if (has(t, "talk terms", "discuss terms", "negotiate", "a treaty", "parley", "talk treaty")) return open(p, f);
        if (has(t, "letter for you", "i've a letter", "ive a letter", "deliver this letter", "a letter from")) return Letters.deliver(p, f);
        if (has(t, "diplomacy desk", "the diplomacy", "our treaties", "foreign affairs", "write a letter to")) {
            openDesk(p, null);
            return "The desk's yours. The ink's in the left drawer.";
        }
        return null;
    }

    private static boolean has(String text, String... words) {
        for (String w : words) if (text.contains(w)) return true;
        return false;
    }

    // ------------------------------------------------------------------ folk leaders among themselves

    /**
     * [Accords.daily] Now and then two neighbouring folk leaders talk terms of their own accord, each by its town's
     * interests: a common enemy makes a pact, friends with a common enemy an alliance, a tense boundary a pact of
     * non-aggression, stores that fit a trade agreement, a famine food aid, a quarrel over the line a settlement, a busy
     * road joint works, a rich treasury a loan, a common foe an embargo, old friends a marriage. The other weighs it as
     * it would a player's; a near miss gets one counter. What they sign is told to the world.
     */
    public static boolean betweenFolk(ServerLevel level, Villages.Village a, Villages.Village b, long day, Random rng) {
        if (rng.nextInt(5) != 0) return false;
        return betweenFolkNow(level, a.id(), b.id(), day, rng);
    }

    public static boolean betweenFolkNow(ServerLevel level, UUID a, UUID b, long day, Random rng) {
        if (PlayerLeader.leaderId(a) != null || PlayerLeader.leaderId(b) != null) return false;
        if (Vassals.isVassal(a) || Vassals.isVassal(b)) return false;
        UUID from = rng.nextBoolean() ? a : b, to = from.equals(a) ? b : a;
        List<Clause> offer = interests(level, from, to, day);
        if (offer.isEmpty()) {
            UUID swap = from; from = to; to = swap;
            offer = interests(level, from, to, day);
        }
        if (offer.isEmpty()) return false;
        Read r = evaluate(level, to, from, offer, Mood.NONE);
        List<Clause> deal = r.yes() ? offer : null;
        if (deal == null) {
            Counter c = counter(level, to, from, offer, Mood.NONE);
            if (c != null && evaluate(level, from, to, c.clauses(), Mood.NONE).score >= -4) deal = c.clauses();
        }
        if (deal == null) {
            if (r.score > -25) Villages.tell(from, day, "our elder sent terms to " + Villages.name(to) + " (" + words(offer) + "), and they would not have them");
            return false;
        }
        String done = Accords.sign(level, from, to, deal, day, null, false);
        return !done.startsWith("!");
    }

    /** What a folk leader would put to that neighbour today, if anything: the first interest that holds. */
    static List<Clause> interests(ServerLevel level, UUID from, UUID to, long day) {
        List<Clause> out = new ArrayList<>();
        if (Wars.atWar(from, to)) return out;
        int rel = Ledger.relation(from, to);
        UUID shared = sharedEnemy(from, to);
        Character ch = character(from);
        if (shared != null && rel >= 10 && !Accords.defends(from, to)) {
            out.add(new Clause(rel >= Diplomacy.ALLIANCE - 10 ? Kind.ALLIANCE : Kind.DEFENSIVE_PACT, from, to, 0, 0, "-", null));
            return out;
        }
        if (Market.hungry(to) && !Market.hungry(from) && rel >= 10 && (ch == Character.HONOURABLE || ch == Character.GENIAL || rel >= 40)) {
            out.add(new Clause(Kind.FOOD_AID, from, to, 16, 0, "-", null));
            return out;
        }
        if (Market.hungry(from) && rel >= 0 && !Market.hungry(to)) {
            out.add(new Clause(Kind.FOOD_AID, to, from, 16, 0, "-", null));
            out.add(new Clause(Kind.PROMISE, from, to, 0, 24, "-", null));
            return out;
        }
        if (rel <= Diplomacy.UNEASY + 10 && rel > Diplomacy.FEUD - 20 && !Accords.nonAggression(from, to)
                && (Ethos.is(from, Ethos.Axis.WAR, false) || strength(level, from) * 10 < strength(level, to) * 8 || ch == Character.TIMID)) {
            out.add(new Clause(Kind.NON_AGGRESSION, from, to, 0, 0, "-", null));
            return out;
        }
        if ((Borders.contested(from, to) || Borders.disputed(from, to)) && rel >= -10 && !Bonds.border(from, to)) {
            out.add(new Clause(Kind.BORDER, from, to, 0, -1, "-", null));
            return out;
        }
        if (rel >= 0 && !Accords.has(from, to, Kind.TRADE) && complement(level, from, to) > 0 && !Rivalry.embargoed(from, to)) {
            out.add(new Clause(Kind.TRADE, from, to, 0, 0, "-", null));
            return out;
        }
        for (Villages.Village v : Villages.every()) {
            UUID t = v.id();
            if (t.equals(from) || t.equals(to) || !Ledger.knowEachOther(from, t) || !Ledger.knowEachOther(to, t)) continue;
            if (Ledger.relation(from, t) <= Diplomacy.FEUD && Ledger.relation(to, t) <= Diplomacy.UNEASY && rel >= Diplomacy.FRIENDLY
                    && !Accords.embargoed(from, t)) {
                out.add(new Clause(Kind.EMBARGO, from, to, 0, 0, "-", t));
                return out;
            }
        }
        if (rel >= 30 && Ethos.lean(from, Ethos.Axis.TRADE) > 0 && RoadWorks.grade(from, to) < 2 && Ledger.coins(from) > 80 && Ledger.coins(to) > 80
                && !Accords.has(from, to, Kind.JOINT_WORKS)) {
            out.add(new Clause(Kind.JOINT_WORKS, from, to, 60, 0, "-", null));
            return out;
        }
        if (rel >= 20 && Ledger.coins(from) > 300 && Ledger.coins(to) < 60 && !Accords.has(from, to, Kind.LOAN)) {
            out.add(new Clause(Kind.LOAN, from, to, 60, 8, "-", null));
            return out;
        }
        if (rel >= Diplomacy.ALLIANCE && !Accords.has(from, to, Kind.MARRIAGE) && Math.floorMod((int) day + from.hashCode(), 7) == 0) {
            out.add(new Clause(Kind.MARRIAGE, from, to, 0, -1, "-", null));
            return out;
        }
        if (rel >= Diplomacy.FRIENDLY + 10 && !Accords.has(from, to, Kind.EXTRADITION) && Math.floorMod((int) day + to.hashCode(), 9) == 0) {
            out.add(new Clause(Kind.EXTRADITION, from, to, 0, 0, "-", null));
        }
        return out;
    }

    /** [Accords.keep] Would both sides renew this treaty as it stands? Folk leaders by their read of it; a player's only at the desk. */
    static boolean wouldRenew(ServerLevel level, Accords.Accord a, long day) {
        if (PlayerLeader.leaderId(a.giver()) != null || PlayerLeader.leaderId(a.getter()) != null) return false;
        Clause c = a.clause();
        return evaluate(level, a.giver(), a.getter(), List.of(c), Mood.NONE).score >= -5
            && evaluate(level, a.getter(), a.giver(), List.of(c), Mood.NONE).score >= -5;
    }

    /** The blanks with more on the end. */
    static String[] with(String[] vars, String... more) {
        String[] out = java.util.Arrays.copyOf(vars, vars.length + more.length);
        System.arraycopy(more, 0, out, vars.length, more.length);
        return out;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: a talk opened between a player-less guest town and a host, without a screen; its id is the player's. */
    public static List<String> talkForTests(ServerLevel level, UUID player, UUID host, UUID guest, String... steps) {
        Talk t = new Talk(player, "Tester", host, guest, false, 42L);
        greet(level, t);
        for (String s : steps) {
            if (s.startsWith("tone:")) tone(level, t, Tone.valueOf(s.substring(5)));
            else if (s.equals("small")) {
                String topic = topic(level, host);
                t.me(Beat.P_SMALL_TALK, "topic", topic);
                t.say(Beat.SMALL_TALK, "topic", topic);
            }
        }
        List<String> out = new ArrayList<>();
        for (String[] l : t.log) out.add(l[0] + ": " + l[1]);
        out.add("warmth=" + t.warmth + " fear=" + t.fear + " patience=" + t.patience);
        return out;
    }

    /** Tests: the mood a single tone leaves, from fresh. */
    public static Mood moodAfterForTests(ServerLevel level, UUID host, UUID guest, Tone tone) {
        Talk t = new Talk(UUID.randomUUID(), "Tester", host, guest, false, 7L);
        tone(level, t, tone);
        return t.mood();
    }
}
