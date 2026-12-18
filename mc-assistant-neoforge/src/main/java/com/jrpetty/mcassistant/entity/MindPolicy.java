package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [mayormind] How well the leader's policies and style fit the town's mind (Ethos): a score, and every reason for it.
 *
 * <p><b>The levers.</b> Each policy the town can see leans one way along one of the seven axes, and the town likes it as far
 * as it leans the same way: the watch's pay, the wall, the armoury, the plan, a war, conscription (martial against
 * peaceable); the tariffs, a market square, the traders' pay, a light tithe, the farmers' pay, a full larder (mercantile
 * against self-sufficient); the chapel, its stipend, the day of rest, the tavern's hours, the festivals (devout against
 * worldly); the school, the library, the school's purse, the apprentice age, the learned crafts' pay, the workshops' pay
 * (learned against practical); the borders, newcomers taken in or turned away, an inn, a wall (open against closed); how
 * often the hall changes things, a new age (traditional against forward-looking); how far apart the trades are paid, who
 * may own a house, the town asked or told, a grand hall, folk without a bed (egalitarian against hierarchical). A
 * strongly martial town (lean 70) paying its watch 130 in the hundred: about plus four; a peaceable one, about minus three.
 *
 * <p><b>Whatever the town.</b> Promises kept and broken, the goals the town set its leader (MindGoals) met or missed, how
 * the leader speaks to folk (Manners), a heavy tithe and coin thrown at a glut.
 *
 * <p><b>The style.</b> What the leader has done of late, in words: hawkish or dovish, frugal or open-handed, populist,
 * iron-fisted or consultative, steady or restless, pious, bookish, mercantile, kindly or abrasive, trustworthy or not (and
 * a folk leader's own way, from its Policy). Read from the chronicle of the hall's doings (TownMind.heard) and how things
 * stand. Shown as "Your style: hawkish, steady, kindly", and a style that matches the town's leanings counts a little more.
 */
public final class MindPolicy {

    private MindPolicy() {}

    /** One reason: the axis it is on (null: whatever the town), its points, its words, and whether it is about pay. */
    public record Factor(@Nullable Ethos.Axis axis, int points, String why, boolean pay) {}

    /** The fit: its score (-20 to 20), the reasons (biggest first), the style in words, and the style's own part. */
    public record Fit(int score, List<Factor> factors, List<String> style, int styleFit) {
        public String styleLine() {
            return style.isEmpty() ? "still unformed" : String.join(", ", style);
        }
    }

    public static final int MOST = 20;

    private record Cached(Fit fit, long at) {}

    private static final Map<UUID, Cached> CACHE = new ConcurrentHashMap<>();

    public static void resetForTests() {
        CACHE.clear();
    }

    public static void forget(UUID village) {
        CACHE.remove(village);
    }

    /** The fit, worked out at most every half minute. */
    public static Fit of(ServerLevel level, UUID village) {
        Cached c = CACHE.get(village);
        long now = level.getGameTime();
        if (c != null && now - c.at() < 600 && now >= c.at()) return c.fit();
        Fit f = compute(level, village);
        CACHE.put(village, new Cached(f, now));
        return f;
    }

    /** The fit as it stands this moment (before and after a change). */
    public static int score(ServerLevel level, UUID village) {
        Fit f = compute(level, village);
        CACHE.put(village, new Cached(f, level.getGameTime()));
        return f.score();
    }

    /** The last fit worked out, without a level (0 before any). */
    public static int lastScore(UUID village) {
        Cached c = CACHE.get(village);
        return c == null ? 0 : c.fit().score();
    }

    @Nullable
    public static Fit last(UUID village) {
        Cached c = CACHE.get(village);
        return c == null ? null : c.fit();
    }

    // ------------------------------------------------------------------ the sums

    /** A lever: its value toward the axis's positive end (-1 to 1), weighed by how far the town leans that way. */
    static void lever(List<Factor> out, UUID village, Ethos.Axis a, double v, double weight, String why, boolean pay) {
        int lean = TownMind.lean(village, a);
        if (lean == 0 || v == 0) return;
        int pts = (int) Math.round(Math.max(-1, Math.min(1, v)) * lean / 100.0 * weight);
        if (pts == 0) return;
        out.add(new Factor(a, pts, a.word(lean) + " town: " + why, pay));
    }

    static void plain(List<Factor> out, int pts, String why, boolean pay) {
        if (pts != 0) out.add(new Factor(null, pts, why, pay));
    }

    static double payLean(UUID village, IndustryWages.Industry ind) {
        return (IndustryWages.pay(village, ind) - IndustryMath.USUAL) / 30.0;
    }

    static Fit compute(ServerLevel level, UUID village) {
        List<Factor> out = new ArrayList<>();
        if (Identity.neutral() || Identity.known(village) == null) return new Fit(0, out, List.of(), 0);
        long day = level.getDayTime() / 24000L;
        Villages.Age age = Villages.ageOf(village);
        boolean stone = age.ordinal() >= Villages.Age.STONE.ordinal();
        Map<IndustryWages.Industry, Integer> pays = IndustryWages.pays(village);
        List<String[]> events = TownMind.events(village, day, 7);
        Orders.Order order = Orders.current(village);

        // ---- martial and peaceable
        int watch = pays.get(IndustryWages.Industry.WATCH);
        if (watch != IndustryMath.USUAL) lever(out, village, Ethos.Axis.WAR, payLean(village, IndustryWages.Industry.WATCH), 5,
            "the watch paid " + watch + " in the hundred", true);
        if (stone) {
            boolean wall = Villages.hasBuilt(village, "fortify");
            lever(out, village, Ethos.Axis.WAR, wall ? 0.7 : -0.5, 5, wall ? "a wall round the town" : "no wall round the town", false);
        }
        int guards = Pledges.guards(village);
        int arms = Market.stock(level, village, IndustryWages.ARMS);
        if (arms >= Math.max(6, guards * 2)) lever(out, village, Ethos.Axis.WAR, 0.6, 5, arms + " arms in the armoury", false);
        else if (arms == 0 && Villages.wants(village, AssistantEntity.StationTask.GUARD)) lever(out, village, Ethos.Axis.WAR, -0.4, 5, "an empty armoury", false);
        if (order == Orders.Order.WATCH) lever(out, village, Ethos.Axis.WAR, 0.6, 4, "the town told to man the walls", false);
        List<UUID> enemies = Wars.enemies(village);
        if (!enemies.isEmpty()) lever(out, village, Ethos.Axis.WAR, 0.5, 5, "at war with " + Villages.name(enemies.get(0)), false);
        if (LawBook.value(village, LawBook.Law.CONSCRIPTION) == 1) lever(out, village, Ethos.Axis.WAR, 0.5, 4, "every fit adult drills", false);
        int bonuses = count(events, "BONUS");
        if (bonuses > 0) lever(out, village, Ethos.Axis.WAR, 0.4, 3, "a bonus for the watch", false);

        // ---- mercantile and self-sufficient
        int tariff = LawBook.value(village, LawBook.Law.TARIFF);
        lever(out, village, Ethos.Axis.TRADE, tariff == 0 ? 0.4 : -0.6, 5, tariff == 0 ? "free trade" : "tariffs on outside goods", false);
        if (Villages.hasBuilt(village, "market")) lever(out, village, Ethos.Axis.TRADE, 0.5, 4, "a market square", false);
        else if (age.ordinal() >= Villages.Age.IRON.ordinal()) lever(out, village, Ethos.Axis.TRADE, -0.4, 4, "no market square yet", false);
        int trade = pays.get(IndustryWages.Industry.TRADE);
        if (trade != IndustryMath.USUAL) lever(out, village, Ethos.Axis.TRADE, payLean(village, IndustryWages.Industry.TRADE), 5,
            "the traders paid " + trade + " in the hundred", true);
        int farm = pays.get(IndustryWages.Industry.FARMING);
        if (farm != IndustryMath.USUAL) lever(out, village, Ethos.Axis.TRADE, -payLean(village, IndustryWages.Industry.FARMING), 4,
            "the farmers paid " + farm + " in the hundred", true);
        if (order == Orders.Order.MARKET) lever(out, village, Ethos.Axis.TRADE, 0.5, 3, "the stalls filled first", false);
        if (order == Orders.Order.LARDER) lever(out, village, Ethos.Axis.TRADE, -0.4, 3, "the larder filled first", false);
        int tithe = tithe(village);
        if (tithe < 10) lever(out, village, Ethos.Axis.TRADE, 0.5, 4, "a light tithe (" + tithe + " in the hundred)", false);
        if (tithe >= 15) plain(out, -2, "a heavy tithe (" + tithe + " in the hundred)", false);
        Villages.Village v = Villages.get(village);
        if (v != null) {
            int food = Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(village));
            int want = Math.max(24, Villages.larderForBirth(village));
            if (food >= want * 2) lever(out, village, Ethos.Axis.TRADE, -0.4, 3, "a larder that would last the winter", false);
        }

        // ---- devout and worldly
        boolean chapel = Villages.hasBuilt(village, "chapel");
        if (chapel) lever(out, village, Ethos.Axis.FAITH, 0.4, 4, "a chapel at the heart of things", false);
        else if (stone) lever(out, village, Ethos.Axis.FAITH, -0.4, 4, "no chapel", false);
        int cs = IndustryWages.stipend(village, IndustryWages.Stipend.CHAPEL);
        if (cs > 0) lever(out, village, Ethos.Axis.FAITH, 0.3 + cs * 0.1, 5, "the chapel paid for, " + cs + " a day", true);
        else if (chapel) lever(out, village, Ethos.Axis.FAITH, 0.25, -4, "the chapel left to pass the plate", true);
        int sab = LawBook.value(village, LawBook.Law.SABBATH);
        if (sab != 1) lever(out, village, Ethos.Axis.FAITH, sab == 2 ? 0.5 : -0.5, 4, sab == 2 ? "the day of rest kept strictly" : "the day of rest kept loosely", false);
        int drink = LawBook.value(village, LawBook.Law.DRINK);
        lever(out, village, Ethos.Axis.FAITH, drink == 2 ? 0.6 : drink == 1 ? 0.3 : -0.4, 4,
            drink == 2 ? "a dry town" : drink == 1 ? "the tavern shut at nightfall" : "the tavern open late", false);
        int merry = count(events, "FESTIVAL") + count(events, "HOLIDAY");
        if (merry > 0) lever(out, village, Ethos.Axis.FAITH, -Math.min(0.6, 0.3 * merry), 4, merry == 1 ? "a festival lately" : "festivals and holidays lately", false);

        // ---- learned and practical
        if (Villages.hasBuilt(village, "school")) lever(out, village, Ethos.Axis.LEARNING, 0.4, 4, "a schoolhouse", false);
        else if (stone) lever(out, village, Ethos.Axis.LEARNING, -0.3, 4, "no schoolhouse", false);
        if (Villages.hasBuilt(village, "library")) lever(out, village, Ethos.Axis.LEARNING, 0.4, 3, "a library", false);
        int ss = IndustryWages.stipend(village, IndustryWages.Stipend.SCHOOL);
        if (ss > 0) lever(out, village, Ethos.Axis.LEARNING, 0.3 + ss * 0.1, 5, "the school's purse, " + ss + " a day", true);
        int app = LawBook.value(village, LawBook.Law.APPRENTICE);
        if (app != 1) lever(out, village, Ethos.Axis.LEARNING, app == 2 ? 0.5 : -0.5, 4, app == 2 ? "the children kept at school longer" : "the children apprenticed early", false);
        int crafts = pays.get(IndustryWages.Industry.CRAFTS);
        if (crafts != IndustryMath.USUAL) lever(out, village, Ethos.Axis.LEARNING, payLean(village, IndustryWages.Industry.CRAFTS), 3,
            "the learned crafts paid " + crafts + " in the hundred", true);
        int works = (pays.get(IndustryWages.Industry.MINING) + pays.get(IndustryWages.Industry.SMITHING)) / 2;
        if (works != IndustryMath.USUAL) lever(out, village, Ethos.Axis.LEARNING, -(works - IndustryMath.USUAL) / 30.0, 4,
            "the mine and the forge paid " + works + " in the hundred", true);

        // ---- open and closed
        boolean closed = LawBook.bordersClosed(village);
        lever(out, village, Ethos.Axis.DOORS, closed ? -0.6 : 0.4, 5, closed ? "the borders closed to newcomers" : "the borders open to newcomers", false);
        Identity.Rec rec = Identity.known(village);
        if (rec != null) {
            if (recent(rec.days(Identity.Ev.TAKEN_IN), day, 10)) lever(out, village, Ethos.Axis.DOORS, 0.5, 4, "newcomers taken in", false);
            if (recent(rec.days(Identity.Ev.TURNED_AWAY), day, 10)) lever(out, village, Ethos.Axis.DOORS, -0.5, 4, "newcomers turned away", false);
        }
        if (Villages.hasBuilt(village, "inn") || Villages.hasBuilt(village, "guesthouse")) lever(out, village, Ethos.Axis.DOORS, 0.3, 3, "an inn for travellers", false);
        if (stone && Villages.hasBuilt(village, "fortify")) lever(out, village, Ethos.Axis.DOORS, -0.3, 3, "a gate that shuts", false);

        // ---- traditional and forward-looking
        int changes = changes(events);
        long inOffice = TownMind.inOffice(village, day);
        if (inOffice >= 2) lever(out, village, Ethos.Axis.WAYS, changes == 0 ? 0.5 : changes <= 2 ? 0 : changes <= 4 ? -0.4 : -0.8, 5,
            changes == 0 ? "a steady hand at the hall" : changes + " changes from the hall this week", false);
        if (day - Villages.agedOn(village) <= 5 && Villages.agedOn(village) > 0) lever(out, village, Ethos.Axis.WAYS, -0.5, 4, "a new age begun", false);

        // ---- egalitarian and hierarchical
        List<Integer> set = new ArrayList<>();
        String best = "", worst = "";
        int hi = Integer.MIN_VALUE, lo = Integer.MAX_VALUE;
        for (IndustryWages.Industry i : IndustryWages.Industry.values()) {
            if (IndustryWages.hands(village, i).isEmpty()) continue;
            int p = pays.get(i);
            set.add(p);
            if (p > hi) { hi = p; best = i.hands; }
            if (p < lo) { lo = p; worst = i.hands; }
        }
        int spread = set.isEmpty() ? 0 : hi - lo;
        if (spread >= 25) lever(out, village, Ethos.Axis.RANK, -Math.min(1.0, spread / 50.0), 5, best + " paid " + spread + " in the hundred over " + worst, true);
        else if (spread <= 10 && set.stream().anyMatch(p -> p != IndustryMath.USUAL)) lever(out, village, Ethos.Axis.RANK, 0.5, 4, "every trade paid alike", true);
        int houses = LawBook.value(village, LawBook.Law.HOUSES);
        if (houses != 0) lever(out, village, Ethos.Axis.RANK, houses == 2 ? 0.6 : -0.3, 4, houses == 2 ? "the houses are the town's" : "only citizens own houses", false);
        int asked = count(events, "REFERENDUM") + count(events, "COUNCIL");
        int decreed = count(events, "DECREE");
        if (asked > 0) lever(out, village, Ethos.Axis.RANK, 0.4, 4, "the town asked, not told", false);
        if (decreed >= 2) lever(out, village, Ethos.Axis.RANK, -0.5, 4, decreed + " laws decreed from the hall", false);
        if (Villages.hasBuilt(village, "townhall") || Villages.hasBuilt(village, "hall")) lever(out, village, Ethos.Axis.RANK, -0.3, 3, "a hall worth the name", false);
        int bedless = Pledges.bedless(village);
        if (bedless > 0) lever(out, village, Ethos.Axis.RANK, -0.4, 4, bedless + (bedless == 1 ? " folk" : " folk") + " without a bed", false);

        Appropriations.mindFactors(out, village);                           // [services] the budget against the town's mind

        // ---- whatever the town
        UUID leader = PlayerLeader.leaderId(village);
        if (leader != null) {
            int[] kb = Influence.keptBroken(village, leader);
            plain(out, Math.max(-6, Math.min(6, kb[0] * 2 - kb[1] * 3)), kb[0] + " promises kept, " + kb[1] + " broken", false);
            int m = (int) Math.round(Manners.score(village, leader) / 3.0);
            plain(out, Math.max(-4, Math.min(3, m)), m >= 0 ? "how you speak to folk" : "how you speak to folk: sharply", false);
        }
        int[] goals = MindGoals.record(village);
        plain(out, Math.max(-6, Math.min(6, goals[0] * 3 - goals[1] * 3)), goals[0] + " of the town's goals met, " + goals[1] + " missed", false);
        int wasted = 0;
        for (IndustryWages.Industry i : IndustryWages.Industry.values()) {
            if (pays.get(i) <= IndustryMath.USUAL) continue;
            IndustryWages.Perf p = IndustryWages.perf(level, village, i);
            wasted += p.wasted();
        }
        if (wasted > 0) plain(out, -Math.min(3, 1 + wasted / 5), "about " + wasted + " coins a day paid for a glut", true);

        // ---- the style
        List<String[]> traits = style(level, village, day, events, pays, spread);
        List<String> words = new ArrayList<>();
        int styleFit = 0;
        for (String[] t : traits) {
            words.add(t[0]);
            if (t[1].isEmpty()) continue;
            Ethos.Axis a = Ethos.Axis.valueOf(t[1].substring(0, t[1].length() - 1));
            int lean = TownMind.lean(village, a);
            int sign = t[1].endsWith("+") ? 1 : -1;
            if (Math.abs(lean) >= Ethos.NAMED) styleFit += Integer.signum(lean) * sign;
        }
        styleFit = Math.max(-3, Math.min(3, styleFit));
        if (styleFit != 0) plain(out, styleFit, styleFit > 0 ? "a style that suits the town (" + String.join(", ", words) + ")"
            : "a style that grates (" + String.join(", ", words) + ")", false);

        int score = 0;
        for (Factor f : out) score += f.points();
        out.sort((x, y) -> Integer.compare(Math.abs(y.points()), Math.abs(x.points())));
        return new Fit(Math.max(-MOST, Math.min(MOST, score)), out, words, styleFit);
    }

    /** The tithe as it stands, in the hundred: the player leader's, or the law's. */
    static int tithe(UUID village) {
        if (PlayerLeader.leaderId(village) != null) return PlayerLeader.titheRate(village);
        return switch (LawBook.value(village, LawBook.Law.TITHE)) {
            case 0 -> 5;
            case 2 -> 15;
            case 3 -> 20;
            default -> 10;
        };
    }

    static boolean recent(List<Long> days, long day, int within) {
        for (long d : days) if (day - d <= within && day >= d) return true;
        return false;
    }

    static int count(List<String[]> events, String kind) {
        int n = 0;
        for (String[] e : events) if (e[1].equals(kind)) n++;
        return n;
    }

    /** The hall's changes of policy in the window (the tithe, the wages, a trade's pay, a law, a stipend, the plan). */
    static int changes(List<String[]> events) {
        int n = 0;
        for (String[] e : events) {
            switch (e[1]) {
                case "TITHE_UP", "TITHE_DOWN", "WAGES_UP", "WAGES_DOWN", "PAY_UP", "PAY_DOWN", "DECREE", "COUNCIL", "STIPEND_UP", "STIPEND_CUT", "PLAN" -> n++;
                default -> { }
            }
        }
        return n;
    }

    /** The style, in words: each {word, the axis end it leans to ("WAR+"), or "" for none}, the strongest three. */
    static List<String[]> style(ServerLevel level, UUID village, long day, List<String[]> events, Map<IndustryWages.Industry, Integer> pays, int spread) {
        List<Object[]> scored = new ArrayList<>();
        int watch = pays.get(IndustryWages.Industry.WATCH);
        int sum = 0, n = 0;
        for (int p : pays.values()) { sum += p; n++; }
        double avg = n == 0 ? 100 : sum / (double) n;
        Orders.Order order = Orders.current(village);
        add(scored, "hawkish", "WAR+", (watch - 100) / 10.0 + (order == Orders.Order.WATCH ? 2 : 0) + 1.5 * count(events, "BONUS") + count(events, "WATCH_UP") * 1.5);
        add(scored, "dovish", "WAR-", (100 - watch) / 10.0 + count(events, "WATCH_DOWN") * 1.5 + count(events, "PEACE") * 2);
        add(scored, "frugal", "", (100 - avg) / 2.5 + count(events, "TITHE_UP") * 1.5 + count(events, "WAGES_DOWN") + count(events, "STIPEND_CUT"));
        add(scored, "open-handed", "", (avg - 100) / 2.5 + count(events, "STIPEND_UP") + count(events, "WAGES_UP"));
        add(scored, "populist", "RANK+", 1.3 * (count(events, "FESTIVAL") + count(events, "HOLIDAY") + count(events, "TITHE_DOWN") + count(events, "WAGES_UP")));
        add(scored, "iron-fisted", "RANK-", 1.5 * count(events, "DECREE"));
        add(scored, "consultative", "RANK+", 2.0 * count(events, "REFERENDUM") + 1.5 * count(events, "COUNCIL"));
        int ch = changes(events);
        long inOffice = TownMind.inOffice(village, day);
        add(scored, "steady", "WAYS+", ch <= 1 && inOffice >= 3 ? 2.0 : 0);
        add(scored, "restless", "WAYS-", ch >= 4 ? ch - 2.0 : 0);
        int cs = IndustryWages.stipend(village, IndustryWages.Stipend.CHAPEL);
        add(scored, "pious", "FAITH+", cs > 0 ? 2 + cs / 2.0 : 0);
        add(scored, "bookish", "LEARNING+", IndustryWages.stipend(village, IndustryWages.Stipend.SCHOOL) > 0 ? 2.5 : 0);
        add(scored, "mercantile", "TRADE+", (pays.get(IndustryWages.Industry.TRADE) - 100) / 8.0 + (order == Orders.Order.MARKET ? 2 : 0));
        add(scored, "favours some trades", "RANK-", spread >= 30 ? spread / 12.0 : 0);
        UUID leader = PlayerLeader.leaderId(village);
        if (leader != null) {
            double m = Manners.score(village, leader);
            add(scored, "kindly", "", m >= 4 ? m / 2.0 : 0);
            add(scored, "abrasive", "", m <= -4 ? -m / 2.0 : 0);
            int[] kb = Influence.keptBroken(village, leader);
            add(scored, "trustworthy", "", kb[0] >= 2 && kb[1] == 0 ? 2.0 + kb[0] / 2.0 : 0);
            add(scored, "unreliable", "", kb[1] >= 1 && kb[1] >= kb[0] ? 2.0 + kb[1] : 0);
        } else {
            Policy.Stance s = Policy.of(village);
            if (s != null && !s.style().isEmpty()) add(scored, s.style(), switch (s.style()) {
                case "cautious" -> "WAYS+";
                case "bold" -> "WAYS-";
                case "consulting" -> "RANK+";
                case "strict", "planned" -> "RANK-";
                default -> "";
            }, 1.6);
        }
        scored.sort((a, b) -> Double.compare((Double) b[2], (Double) a[2]));
        List<String[]> out = new ArrayList<>();
        for (Object[] o : scored) {
            if ((Double) o[2] < 1.5 || out.size() >= 3) break;
            out.add(new String[]{ (String) o[0], (String) o[1] });
        }
        return out;
    }

    private static void add(List<Object[]> list, String word, String axis, double score) {
        if (score > 0) list.add(new Object[]{ word, axis, score });
    }

    /** "+4 martial town: the watch paid 120 in the hundred", for the logs and tests. */
    public static List<String> linesForTests(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        for (Factor f : compute(level, village).factors()) out.add(MannersMath.signed(f.points()) + " " + f.why());
        return out;
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    static int ledgerInt(UUID village, String key, int fallback) {
        String s = Ledger.note(village, key);
        try { return s == null || s.isEmpty() ? fallback : Integer.parseInt(s); } catch (NumberFormatException e) { return fallback; }
    }
}
