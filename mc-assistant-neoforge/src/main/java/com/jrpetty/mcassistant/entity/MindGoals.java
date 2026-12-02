package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayormind] What a town expects of whoever leads it, by its mind: a martial town wants its watch armed, a wall round it
 * and its rival faced down ("take the iron hill from Brook"); a peaceable one wants peace made; a mercantile one a market
 * and a full treasury; a self-sufficient one a larder to last the winter; a devout one the chapel paid for; a worldly one a
 * tavern and a festival; a learned one the school; a practical one iron in the stores; an open one newcomers taken in; a
 * closed one the borders shut; a traditional one a steady hand; a forward-looking one the next age; an egalitarian one fair
 * pay and a bed for everyone; a hierarchical one a proper hall.
 *
 * <p>Set the morning a new leader is in office (a player or a folk, under whatever title), two or three from the ends the
 * town leans to most, each with its deadline; judged every morning, met or missed; the folk say so; a player leader's
 * approval and the town's verdict on any leader (MindPolicy) follow. The same goals are the promises on offer to one who
 * stands (Pledges, kind MIND), so a candidate can promise the town what it already wants.
 */
public final class MindGoals {

    private MindGoals() {}

    /** A goal: the end of the axis it answers, what it stands for with the folk, its days, its words. */
    public enum Goal {
        ARM_WATCH(Ethos.Axis.WAR, true, Values.Value.SAFETY, 10, "arm the watch: a guard for every eight folk", "a watch worth the name"),
        WALLS(Ethos.Axis.WAR, true, Values.Value.SAFETY, 14, "put a wall round the town", "a wall round the town"),
        ARMOURY(Ethos.Axis.WAR, true, Values.Value.SAFETY, 10, "fill the armoury: a dozen arms in the stores", "a full armoury"),
        RIVAL(Ethos.Axis.WAR, true, Values.Value.SAFETY, 14, "take {subject} from {rival}", "{subject} taken from {rival}"),
        PEACE(Ethos.Axis.WAR, false, Values.Value.SAFETY, 10, "make peace with {rival}", "peace with {rival}"),
        NO_WAR(Ethos.Axis.WAR, false, Values.Value.LEISURE, 12, "keep us out of any war", "no war this term"),
        MARKET(Ethos.Axis.TRADE, true, Values.Value.WEALTH, 14, "open a market square", "a market square"),
        TREASURY(Ethos.Axis.TRADE, true, Values.Value.WEALTH, 10, "a full treasury: a week's wages put by", "a full treasury"),
        FREE_TRADE(Ethos.Axis.TRADE, true, Values.Value.WEALTH, 8, "free trade: no tariffs on outside goods", "free trade"),
        LARDER(Ethos.Axis.TRADE, false, Values.Value.FOOD, 10, "a larder to last the winter", "a larder to last the winter"),
        OWN_STORES(Ethos.Axis.TRADE, false, Values.Value.HOMES, 10, "our own timber and stone in the stores", "the stores full of our own"),
        CHAPEL(Ethos.Axis.FAITH, true, Values.Value.TRADITION, 14, "build the chapel", "a chapel"),
        CHAPEL_PAID(Ethos.Axis.FAITH, true, Values.Value.TRADITION, 6, "pay the chapel's stipend from the treasury", "the chapel paid for"),
        SABBATH(Ethos.Axis.FAITH, true, Values.Value.TRADITION, 8, "keep the day of rest strictly", "the day of rest kept"),
        TAVERN(Ethos.Axis.FAITH, false, Values.Value.LEISURE, 14, "a tavern, open late", "a tavern open late"),
        FESTIVAL(Ethos.Axis.FAITH, false, Values.Value.LEISURE, 10, "a festival before the term's out", "a festival"),
        SCHOOL(Ethos.Axis.LEARNING, true, Values.Value.PROGRESS, 14, "build the schoolhouse", "a schoolhouse"),
        SCHOOL_PAID(Ethos.Axis.LEARNING, true, Values.Value.PROGRESS, 6, "a purse for the school", "the school paid for"),
        IRON(Ethos.Axis.LEARNING, false, Values.Value.PROGRESS, 10, "iron in the stores: two stacks of it", "iron in the stores"),
        WORKSHOPS_PAID(Ethos.Axis.LEARNING, false, Values.Value.WEALTH, 6, "the mine and the forge paid properly", "the workshops paid properly"),
        NEWCOMERS(Ethos.Axis.DOORS, true, Values.Value.HOMES, 12, "take in newcomers: three more folk", "newcomers taken in"),
        INN(Ethos.Axis.DOORS, true, Values.Value.LEISURE, 14, "an inn for travellers", "an inn for travellers"),
        BORDERS_SHUT(Ethos.Axis.DOORS, false, Values.Value.SAFETY, 8, "close the borders to newcomers", "the borders closed"),
        STEADY(Ethos.Axis.WAYS, true, Values.Value.TRADITION, 8, "a steady hand: the tithe and the wages left alone", "a steady hand"),
        FEAST(Ethos.Axis.WAYS, true, Values.Value.TRADITION, 10, "keep the season's feast", "the feast kept"),
        NEXT_AGE(Ethos.Axis.WAYS, false, Values.Value.PROGRESS, 16, "take the town into the next age", "the next age"),
        FAIR_PAY(Ethos.Axis.RANK, true, Values.Value.HOMES, 6, "fair pay: no trade paid a fifth over another", "fair pay for every trade"),
        BEDS(Ethos.Axis.RANK, true, Values.Value.HOMES, 10, "a bed for everyone", "a bed for everyone"),
        HALL(Ethos.Axis.RANK, false, Values.Value.TRADITION, 14, "a proper hall", "a proper hall"),
        MASTERS_PAID(Ethos.Axis.RANK, false, Values.Value.WEALTH, 6, "the skilled trades paid over the rest", "skill paid properly");

        public final Ethos.Axis axis;
        public final boolean plus;
        public final Values.Value value;
        public final int days;
        final String words, noun;

        Goal(Ethos.Axis axis, boolean plus, Values.Value value, int days, String words, String noun) {
            this.axis = axis;
            this.plus = plus;
            this.value = value;
            this.days = days;
            this.words = words;
            this.noun = noun;
        }
    }

    public enum State { OPEN, MET, MISSED }

    /** One goal set: what, for whom (a rival's id), when, by when, how things stood, and how it stands. */
    public static final class Set {
        public final Goal goal;
        public final String arg;
        public long set, due;
        public int base;
        public State state = State.OPEN;

        Set(Goal goal, String arg) {
            this.goal = goal;
            this.arg = arg;
        }

        public String words(UUID village) {
            return fill(goal.words, village, arg);
        }

        public String noun(UUID village) {
            return fill(goal.noun, village, arg);
        }
    }

    static String fill(String s, UUID village, String arg) {
        String rival = "the neighbours", subject = "the high ground";
        if (!arg.isEmpty()) {
            try {
                UUID r = UUID.fromString(arg);
                rival = Villages.name(r);
                BorderDisputes.Dispute d = BorderDisputes.open(village, r);
                if (d != null && !d.subject().isEmpty()) subject = d.subject();
            } catch (RuntimeException ignored) { }
        }
        return s.replace("{rival}", rival).replace("{subject}", subject);
    }

    // ------------------------------------------------------------------ choosing them

    /** The goals a town of this mind would set, best first ({goal, arg}): its strongest ends', two or three of them. */
    public static List<Object[]> wanted(ServerLevel level, UUID village) {
        List<Object[]> out = new ArrayList<>();
        UUID rival = TownMind.rival(village);
        for (int[] e : MindQuestions.leanings(village)) {
            Ethos.Axis a = Ethos.Axis.values()[e[0]];
            boolean plus = e[1] == 1;
            int took = 0;
            for (Goal g : Goal.values()) {
                if (g.axis != a || g.plus != plus || took >= (e[2] >= 50 ? 2 : 1)) continue;
                String arg = "";
                if (g == Goal.RIVAL || g == Goal.PEACE) {
                    if (rival == null) continue;
                    arg = rival.toString();
                }
                if (g == Goal.NO_WAR && rival != null) continue;
                if (alreadyMet(level, village, g, arg)) continue;
                out.add(new Object[]{ g, arg });
                took++;
            }
            if (out.size() >= 3) break;
        }
        if (out.isEmpty()) {
            if (!alreadyMet(level, village, Goal.LARDER, "")) out.add(new Object[]{ Goal.LARDER, "" });
            if (!alreadyMet(level, village, Goal.BEDS, "")) out.add(new Object[]{ Goal.BEDS, "" });
        }
        return out.size() > 3 ? new ArrayList<>(out.subList(0, 3)) : out;
    }

    /** A goal the town has already (a wall standing, the borders shut): not worth setting. */
    static boolean alreadyMet(ServerLevel level, UUID village, Goal g, String arg) {
        return switch (g) {
            case WALLS -> Villages.hasBuilt(village, "fortify");
            case MARKET -> Villages.hasBuilt(village, "market");
            case CHAPEL -> Villages.hasBuilt(village, "chapel");
            case CHAPEL_PAID -> !Villages.hasBuilt(village, "chapel") || IndustryWages.stipend(village, IndustryWages.Stipend.CHAPEL) > 0;
            case SCHOOL -> Villages.hasBuilt(village, "school");
            case SCHOOL_PAID -> !Villages.hasBuilt(village, "school") || IndustryWages.stipend(village, IndustryWages.Stipend.SCHOOL) > 0;
            case TAVERN -> Villages.hasBuilt(village, "tavern") && LawBook.value(village, LawBook.Law.DRINK) == 0;
            case INN -> Villages.hasBuilt(village, "inn") || Villages.hasBuilt(village, "guesthouse");
            case HALL -> Villages.hasBuilt(village, "townhall") || Villages.hasBuilt(village, "hall");
            case FREE_TRADE -> LawBook.value(village, LawBook.Law.TARIFF) == 0;
            case BORDERS_SHUT -> LawBook.bordersClosed(village);
            case SABBATH -> LawBook.value(village, LawBook.Law.SABBATH) == 2;
            case BEDS -> Pledges.bedless(village) == 0;
            case NEXT_AGE -> Villages.ageOf(village) == Villages.Age.NETHER;
            default -> false;
        };
    }

    /** How things stand now, to judge a goal by later (the guards, the folk, the age). */
    static int base(ServerLevel level, UUID village, Goal g) {
        return switch (g) {
            case NEWCOMERS -> Villages.headcount(village);
            case NEXT_AGE -> Villages.ageOf(village).ordinal();
            case STEADY -> MindPolicy.changes(TownMind.events(village, level.getDayTime() / 24000L, 0));
            default -> 0;
        };
    }

    /** Is the goal met, as things stand? */
    public static boolean met(ServerLevel level, UUID village, Goal g, String arg, int base, long since) {
        long day = level.getDayTime() / 24000L;
        return switch (g) {
            case ARM_WATCH -> Pledges.guards(village) >= Math.max(2, (int) Math.ceil(Villages.headcount(village) / 8.0));
            case WALLS -> Villages.hasBuilt(village, "fortify");
            case ARMOURY -> Market.stock(level, village, IndustryWages.ARMS) >= 12;
            case RIVAL, PEACE -> {
                UUID r;
                try { r = UUID.fromString(arg); } catch (RuntimeException e) { yield true; }
                yield !Wars.atWar(village, r) && BorderDisputes.open(village, r) == null && Ledger.relation(village, r) > Diplomacy.FEUD;
            }
            case NO_WAR -> false;                                       // judged at the deadline: kept if no war came
            case MARKET -> Villages.hasBuilt(village, "market");
            case TREASURY -> Ledger.coins(village) >= Math.max(60, Market.wageBill(village) * 7);
            case FREE_TRADE -> LawBook.value(village, LawBook.Law.TARIFF) == 0;
            case LARDER -> {
                Villages.Village v = Villages.get(village);
                yield v != null && Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(village))
                    >= 2 * Math.max(24, Villages.larderForBirth(village));
            }
            case OWN_STORES -> {
                Villages.Village v = Villages.get(village);
                int head = Math.max(1, Villages.headcount(village));
                yield v != null && Villages.stock(level, v.centre(), Villages.Task.LOGS, Villages.storesRadius(village)) >= 64 + 4 * head
                    && Villages.stock(level, v.centre(), Villages.Task.STONE, Villages.storesRadius(village)) >= 96 + 4 * head;
            }
            case CHAPEL -> Villages.hasBuilt(village, "chapel");
            case CHAPEL_PAID -> IndustryWages.stipend(village, IndustryWages.Stipend.CHAPEL) > 0;
            case SABBATH -> LawBook.value(village, LawBook.Law.SABBATH) == 2;
            case TAVERN -> Villages.hasBuilt(village, "tavern") && LawBook.value(village, LawBook.Law.DRINK) == 0;
            case FESTIVAL, FEAST -> Pledges.festivalBetween(village, since, day);
            case SCHOOL -> Villages.hasBuilt(village, "school");
            case SCHOOL_PAID -> IndustryWages.stipend(village, IndustryWages.Stipend.SCHOOL) > 0;
            case IRON -> {
                Villages.Village v = Villages.get(village);
                yield v != null && Villages.stock(level, v.centre(), Villages.Task.IRON, Villages.storesRadius(village)) >= 128;
            }
            case WORKSHOPS_PAID -> IndustryWages.pay(village, IndustryWages.Industry.MINING) >= 110
                && IndustryWages.pay(village, IndustryWages.Industry.SMITHING) >= 105;
            case NEWCOMERS -> Villages.headcount(village) >= base + 3;
            case INN -> Villages.hasBuilt(village, "inn") || Villages.hasBuilt(village, "guesthouse");
            case BORDERS_SHUT -> LawBook.bordersClosed(village);
            case STEADY -> false;                                       // judged at the deadline: kept if nothing changed
            case NEXT_AGE -> Villages.ageOf(village).ordinal() > base;
            case FAIR_PAY -> fairPay(village);
            case BEDS -> Pledges.bedless(village) == 0;
            case HALL -> Villages.hasBuilt(village, "townhall") || Villages.hasBuilt(village, "hall");
            case MASTERS_PAID -> IndustryWages.pay(village, IndustryWages.Industry.SMITHING) >= 115
                || IndustryWages.pay(village, IndustryWages.Industry.CRAFTS) >= 115;
        };
    }

    static boolean fairPay(UUID village) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (IndustryWages.Industry i : IndustryWages.Industry.values()) {
            if (IndustryWages.hands(village, i).isEmpty()) continue;
            int p = IndustryWages.pay(village, i);
            lo = Math.min(lo, p);
            hi = Math.max(hi, p);
        }
        return lo == Integer.MAX_VALUE || hi - lo <= 15;
    }

    /** How a goal stands for the page: "3 of 4 guards", "the wall not begun". */
    public static String progress(ServerLevel level, UUID village, Set s) {
        return switch (s.goal) {
            case ARM_WATCH -> Pledges.guards(village) + " of " + Math.max(2, (int) Math.ceil(Villages.headcount(village) / 8.0)) + " guards in their kit";
            case ARMOURY -> Market.stock(level, village, IndustryWages.ARMS) + " of 12 arms in the stores";
            case TREASURY -> Ledger.coins(village) + " of " + Math.max(60, Market.wageBill(village) * 7) + " coins";
            case NEWCOMERS -> Math.max(0, Villages.headcount(village) - s.base) + " of 3 newcomers";
            case STEADY -> MindPolicy.changes(TownMind.events(village, level.getDayTime() / 24000L, (int) Math.max(0, level.getDayTime() / 24000L - s.set)))
                + " changes so far";
            case NO_WAR -> Wars.enemies(village).isEmpty() ? "at peace so far" : "at war";
            case FAIR_PAY -> fairPay(village) ? "fair as it stands" : "the pay too far apart";
            default -> met(level, village, s.goal, s.arg, s.base, s.set) ? "done" : "not yet";
        };
    }

    // ------------------------------------------------------------------ kept with the town

    public static List<Set> load(UUID village) {
        List<Set> out = new ArrayList<>();
        String s = Ledger.note(village, "mind.goals");
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            String[] q = one.split("\\|", -1);
            if (q.length < 6) continue;
            try {
                Set g = new Set(Goal.valueOf(q[0]), q[1]);
                g.set = Long.parseLong(q[2]);
                g.due = Long.parseLong(q[3]);
                g.state = State.valueOf(q[4]);
                g.base = Integer.parseInt(q[5]);
                out.add(g);
            } catch (RuntimeException ignored) { }
        }
        return out;
    }

    static void save(UUID village, List<Set> list) {
        StringBuilder sb = new StringBuilder();
        for (Set g : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(g.goal.name()).append('|').append(g.arg).append('|').append(g.set).append('|').append(g.due).append('|')
                .append(g.state.name()).append('|').append(g.base);
        }
        Ledger.note(village, "mind.goals", sb.toString());
    }

    /** Goals met and missed under the leader in office: {met, missed}. */
    public static int[] record(UUID village) {
        int met = 0, missed = 0;
        for (Set g : load(village)) {
            if (g.state == State.MET) met++;
            else if (g.state == State.MISSED) missed++;
        }
        return new int[]{ met, missed };
    }

    // ------------------------------------------------------------------ the morning

    /**
     * Once a morning (TownMind.morning): a leader new to office is given the town's goals (told in the chronicle, the
     * gazette and by a folk or two); every goal open is looked at, met or missed; the folk say so.
     */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        UUID leader = IndustryWages.leaderOf(id);
        String now = leader == null ? "" : leader.toString();
        String was = Ledger.note(id, "mind.goals.for");
        if (!now.equals(was == null ? "" : was)) {
            Ledger.note(id, "mind.goals.for", now);
            Ledger.note(id, "mind.goals.since", Long.toString(day));
            if (leader == null) { save(id, new ArrayList<>()); return; }
            setFor(level, v, day);
            return;
        }
        if (leader == null) return;
        List<Set> list = load(id);
        boolean changed = false;
        String title = Government.title(id);
        for (Set g : list) {
            if (g.state != State.OPEN) continue;
            boolean late = day > g.due;
            boolean met;
            if (g.goal == Goal.STEADY) met = late && MindPolicy.changes(TownMind.events(id, day, (int) (day - g.set))) <= g.base;
            else if (g.goal == Goal.NO_WAR) met = late && Wars.enemies(id).isEmpty();
            else met = met(level, id, g.goal, g.arg, g.base, g.set);
            if (met) {
                g.state = State.MET;
                changed = true;
                Villages.tell(id, day, "the town's wish was met: " + g.noun(id));
                Market.assemblyNews(id, "The town asked for " + g.noun(id) + ", and has it.");
                TownMind.murmur(level, id, MindLines.Kind.GOAL_MET, g.noun(id), 2);
                if (PlayerLeader.leaderId(id) != null) PlayerLeader.approval(id, PlayerLeader.approval(id) + 6);
                else nudgeFolkLeader(id, 3);
            } else if (late) {
                g.state = State.MISSED;
                changed = true;
                Villages.tell(id, day, "the town's wish was not met: " + g.noun(id));
                Market.assemblyNews(id, "The town asked for " + g.noun(id) + ". It did not get it.");
                TownMind.murmur(level, id, MindLines.Kind.GOAL_MISSED, g.noun(id), 2);
                if (PlayerLeader.leaderId(id) != null) PlayerLeader.approval(id, PlayerLeader.approval(id) - 8);
                else nudgeFolkLeader(id, -3);
            }
        }
        if (changed) {
            save(id, list);
            MindPolicy.forget(id);
        }
        // A term that has met or missed every goal: the town sets more, from where it stands now.
        if (!list.isEmpty() && list.stream().noneMatch(g -> g.state == State.OPEN) && day - list.get(list.size() - 1).set >= 6) {
            List<Set> next = new ArrayList<>(list);
            for (Object[] w : wanted(level, id)) {
                Goal goal = (Goal) w[0];
                if (next.stream().anyMatch(g -> g.goal == goal && g.state == State.OPEN)) continue;
                next.add(start(level, id, goal, (String) w[1], day));
                if (next.stream().filter(g -> g.state == State.OPEN).count() >= 2) break;
            }
            while (next.size() > 8) next.remove(0);
            save(id, next);
        }
    }

    static Set start(ServerLevel level, UUID village, Goal goal, String arg, long day) {
        Set s = new Set(goal, arg);
        s.set = day;
        s.due = day + goal.days;
        s.base = base(level, village, goal);
        return s;
    }

    /** The goals for a leader new to office, set and told. */
    static void setFor(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        List<Set> list = new ArrayList<>();
        // A player's own promises in tune with the town's mind are the town's goals already: they are judged with the promises.
        List<String> words = new ArrayList<>();
        for (Object[] w : wanted(level, id)) {
            Set s = start(level, id, (Goal) w[0], (String) w[1], day);
            list.add(s);
            words.add(s.words(id));
        }
        save(id, list);
        MindPolicy.forget(id);
        if (words.isEmpty()) return;
        String title = Government.title(id);
        String said = String.join("; ", words);
        Villages.tell(id, day, "the town's wishes of its new " + title + ": " + said);
        Market.assemblyNews(id, "What the town expects of its " + title + ": " + said + ".");
        TownMind.murmur(level, id, MindLines.Kind.GOALS_SET, words.get(0), 2);
    }

    /** A folk leader judged on the town's wishes: the town thinks the better or worse of it. */
    static void nudgeFolkLeader(UUID village, int by) {
        UUID leader = Villages.elder(village);
        if (leader == null) return;
        String name = Villages.elderName(village);
        for (VillageFolkEntity f : Elections.voters(village)) if (!f.getUUID().equals(leader)) f.life().feel(leader, name, by);
    }

    // ------------------------------------------------------------------ as promises (Pledges, kind MIND)

    /** The goals on offer as promises to one who stands ("mind:WALLS", "mind:RIVAL~<id>"). */
    public static List<String> pledgeArgs(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        if (MindQuestions.leanings(village).isEmpty()) return out;         // a town of no strong mind: the usual promises only
        for (Object[] w : wanted(level, village)) out.add(((Goal) w[0]).name() + (((String) w[1]).isEmpty() ? "" : "~" + w[1]));
        return out;
    }

    @Nullable
    static Object[] parse(String arg) {
        if (arg == null || arg.isEmpty()) return null;
        String[] q = arg.split("~", 2);
        try {
            return new Object[]{ Goal.valueOf(q[0].toUpperCase(Locale.ROOT)), q.length > 1 ? q[1] : "" };
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** What the folk hear in a promise of this goal. */
    public static Values.Value value(String arg) {
        Object[] g = parse(arg);
        return g == null ? Values.Value.TRADITION : ((Goal) g[0]).value;
    }

    /** "put a wall round the town". */
    public static String words(@Nullable UUID village, String arg) {
        Object[] g = parse(arg);
        if (g == null) return "do what the town asks";
        return village == null ? ((Goal) g[0]).words.replace("{rival}", "the neighbours").replace("{subject}", "the high ground")
            : fill(((Goal) g[0]).words, village, (String) g[1]);
    }

    /** "a wall round the town". */
    public static String noun(String arg) {
        Object[] g = parse(arg);
        if (g == null) return "what the town asks";
        return ((Goal) g[0]).noun.replace("{rival}", "our rivals").replace("{subject}", "the high ground");
    }

    /** Does this phrase name the goal ("I promise a wall", "I'll arm the watch")? */
    public static boolean named(String arg, String t) {
        Object[] g = parse(arg);
        if (g == null) return false;
        return switch ((Goal) g[0]) {
            case ARM_WATCH -> t.contains("arm the watch") || t.contains("arm the guard") || t.contains("watch worth");
            case WALLS -> t.contains(" wall");
            case ARMOURY -> t.contains("armoury") || t.contains("armory") || t.contains(" arms ");
            case RIVAL -> t.contains(" take ") || t.contains("face down") || t.contains("stand up to");
            case PEACE -> t.contains("make peace");
            case NO_WAR -> t.contains("no war") || t.contains("out of any war") || t.contains("out of war");
            case MARKET -> t.contains("market");
            case TREASURY -> t.contains("treasury");
            case FREE_TRADE -> t.contains("free trade") || t.contains("tariff");
            case LARDER -> t.contains("larder") || t.contains("winter");
            case OWN_STORES -> t.contains("our own") || t.contains("timber and stone");
            case CHAPEL -> t.contains("chapel") && !t.contains("stipend") && !t.contains("pay");
            case CHAPEL_PAID -> t.contains("chapel") && (t.contains("stipend") || t.contains("pay") || t.contains("fund"));
            case SABBATH -> t.contains("day of rest") || t.contains("sabbath");
            case TAVERN -> t.contains("tavern");
            case FESTIVAL -> t.contains("festival");
            case SCHOOL -> t.contains("school") && !t.contains("purse") && !t.contains("pay");
            case SCHOOL_PAID -> t.contains("school") && (t.contains("purse") || t.contains("pay") || t.contains("fund"));
            case IRON -> t.contains("iron");
            case WORKSHOPS_PAID -> t.contains("mine") && t.contains("forge") || t.contains("workshops");
            case NEWCOMERS -> t.contains("newcomer");
            case INN -> t.contains(" inn");
            case BORDERS_SHUT -> t.contains("border") || t.contains("keep them out") || t.contains("keep outsiders");
            case STEADY -> t.contains("steady") || t.contains("leave the tithe");
            case FEAST -> t.contains("feast");
            case NEXT_AGE -> t.contains("next age");
            case FAIR_PAY -> t.contains("fair pay") || t.contains("pay every trade");
            case BEDS -> t.contains(" bed");
            case HALL -> t.contains(" hall");
            case MASTERS_PAID -> t.contains("skill") || t.contains("masters");
        };
    }

    /** A promise of a goal judged in office, as the town judges the goal. */
    public static Pledges.State judge(ServerLevel level, UUID village, String arg, int base, long made, boolean late) {
        Object[] g = parse(arg);
        if (g == null) return Pledges.State.KEPT;
        Goal goal = (Goal) g[0];
        long day = level.getDayTime() / 24000L;
        boolean met;
        if (goal == Goal.STEADY) met = late && MindPolicy.changes(TownMind.events(village, day, (int) (day - made))) <= base;
        else if (goal == Goal.NO_WAR) met = late && Wars.enemies(village).isEmpty();
        else met = met(level, village, goal, (String) g[1], base, made);
        return met ? Pledges.State.KEPT : late ? Pledges.State.BROKEN : Pledges.State.OPEN;
    }

    /** How things stand to judge a promise of a goal by. */
    public static int pledgeBase(ServerLevel level, UUID village, String arg) {
        Object[] g = parse(arg);
        return g == null ? 0 : base(level, village, (Goal) g[0]);
    }

    /** The end of the axis a promise of a goal answers, or null. */
    @Nullable
    public static Goal goalOf(String arg) {
        Object[] g = parse(arg);
        return g == null ? null : (Goal) g[0];
    }

    // ------------------------------------------------------------------ tests

    public static List<String> goalsForTests(UUID village) {
        List<String> out = new ArrayList<>();
        for (Set g : load(village)) out.add(g.goal.name() + ":" + g.state.name());
        return out;
    }

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        morning(level, v, day);
    }

    /** Tests: a goal's deadline brought forward to this day. */
    public static void dueForTests(UUID village, long day) {
        List<Set> list = load(village);
        for (Set g : list) if (g.state == State.OPEN) g.due = day;
        save(village, list);
    }
}
