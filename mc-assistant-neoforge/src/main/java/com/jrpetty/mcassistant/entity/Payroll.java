package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.PayMath;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [econ7] The town's wages paid out of what it takes in.
 *
 * <p><b>The treasury's posts.</b> A market town's treasury pays its own hands (the watch, the healer, the storehouse's
 * staff its market does not pay, the trades it still runs) out of what it has really been taking in: its taxes and fees,
 * its rents, its market's surplus, its mint's share, all of it read as what the treasury gained between one payday and
 * the next, smoothed over a few days, and a seventh of what it holds over that. It offers a post only at a wage it can
 * pay in full, and never under the living wage or the council's minimum: so the budget buys so many whole wages, the
 * town's essential work first (the offices, the watch and the healer, then the market's staff, the crafts, then the trades
 * it runs), a hand already in a post before a new one at the same work. A hand with no post this morning is <b>on the
 * commons</b>: it works its trade for the town's stores as the founders did, its work goes into the stores without a coin
 * changing hands, and it draws its food and fuel out of them (two meals and a coal a day, Accounts.folkPays) without paying
 * for them, as a hand in a young town did before there was coin. Nobody is paid short and nobody goes hungry; a town with
 * more coin coming in has more paid posts.
 *
 * <p>The old way paid every hand the living wage whatever came in: a town of a hundred owed six hundred a day against a
 * dozen coming in, paid every hand a few in the hundred of it, and the purses stayed empty.
 *
 * <p>Only where the market is at work in a coin town that keeps its eras (MarketMaker.enabled, EconomyEra.tracked and
 * market): the tests' plain towns keep the old payday. Also the day's tally of what was owed and paid, by payer, for the books and the soaks.
 */
public final class Payroll {

    private Payroll() {}

    /** Who pays a hand. */
    public enum Payer { TREASURY, FIRM, MARKET }

    /** Of the treasury's smoothed takings a day, the share the posts may take (the rest for the departments' bills). */
    static final double OF_INCOME = 0.85;
    /** A treasury with coin put by spends this many days' worth of it on wages, a day: a seventh. */
    static final int RESERVE_DAYS = 7;
    /** How far the smoothed takings move toward each day's. */
    static final double SMOOTH = 0.3;

    // ------------------------------------------------------------------ is it at work

    /**
     * Does this town pay its treasury's hands by its budget: a coin town on the market road that keeps its eras (every town
     * of a world being played), the market at work? The tests' plain towns, eras or no market, keep the old payday.
     */
    public static boolean budgeted(@Nullable UUID village) {
        return village != null && MarketMaker.enabled() && EconomyEra.tracked(village) && EconomyEra.market(village);
    }

    // ------------------------------------------------------------------ the takings

    /** The treasury's coin after the last payday, and the day; the smoothed takings a day (-1: none yet). */
    static final String AFTER = "pay.after", AFTER_DAY = "pay.afterDay", EMA = "pay.ema", BUDGET = "pay.budget", POSTS = "pay.posts";

    /**
     * The morning's budget for the treasury's hands: what came into the treasury since the last payday read into its
     * smoothed takings, the posts' share of those, and a seventh of what it holds; never more than it holds.
     */
    static int budget(UUID village, long day, int purse) {
        long afterDay = parseLong(Ledger.note(village, AFTER_DAY), -1);
        double ema = parseDouble(Ledger.note(village, EMA), -1);
        if (afterDay >= 0 && afterDay < day) {
            long gained = Ledger.coins(village) - parseLong(Ledger.note(village, AFTER), 0);
            ema = PayMath.smooth(ema, gained, SMOOTH);
            Ledger.note(village, EMA, String.format(java.util.Locale.ROOT, "%.3f", ema));
        }
        int b = PayMath.budget(ema, purse, OF_INCOME, RESERVE_DAYS);
        Ledger.note(village, BUDGET, day + "|" + b);
        return b;
    }

    /** The payday done: the treasury's coin now, for tomorrow's takings. */
    static void after(UUID village, long day) {
        Ledger.note(village, AFTER, Integer.toString(Ledger.coins(village)));
        Ledger.note(village, AFTER_DAY, Long.toString(day));
    }

    /** The smoothed takings a day, coins (0 before the first). */
    public static double takings(UUID village) {
        return Math.max(0, parseDouble(Ledger.note(village, EMA), 0));
    }

    /** The last budget: {day, coins}, or null. */
    @Nullable
    public static long[] lastBudget(UUID village) {
        String n = Ledger.note(village, BUDGET);
        if (n == null || n.isEmpty()) return null;
        String[] p = n.split("\\|");
        try { return new long[]{ Long.parseLong(p[0]), Long.parseLong(p[1]) }; } catch (RuntimeException e) { return null; }
    }

    /** Days of its posts' wages the treasury keeps back from what it lends its market and its firms. */
    static final int KEEP_DAYS = 2;

    /**
     * What the treasury may lend its market (short of cash to pay a producer) and the firms (their trade credit), pennies:
     * half of what it holds over two days of its posts' wages (the posts it paid, or the offices', the watch's and the
     * healer's if it paid fewer), so a treasury with no posts yet keeps its coin for the first. Lent without end, the
     * market's buying emptied the treasury every morning before payday, and the posts it had could not be paid; kept for
     * the posts it paid alone, a morning with none lent every tax it took to the market and paid none the next.
     * Where the town is not budgeted: all it holds.
     */
    public static long lendable(@Nullable UUID village) {
        if (!budgeted(village)) return Long.MAX_VALUE;
        long keep = KEEP_DAYS * Math.max(bill(village), first(village)) * 100L;
        return Math.max(0, (Businesses.treasuryPence(village) - keep) / 2);
    }

    /**
     * [watch89] Of so much just come into the treasury, how much goes on its IOUs to its own market: what it holds over two days'
     * wages of its offices, its watch and its healer, and a quarter of it whatever it holds. Every tax and rent went on them the
     * moment it came in, oldest first, so a town with five hundred coins a day coming in had nothing in its treasury at any
     * payday: not a guard on a wage, and nobody with money to spend in its shops. (Wages first, then the suppliers.)
     */
    static long forIous(@Nullable UUID village, long pence) {
        if (pence <= 0 || !budgeted(village)) return pence;
        long keep = KEEP_DAYS * first(village) * 100L;
        return Math.max(pence / 4, Math.min(pence, Businesses.treasuryPence(village) - keep));
    }

    /** [chores101] What the treasury is short of for a day of the wages that come first (the offices, the watch, the healer), pennies. */
    static long wagesShort(@Nullable UUID village) {
        return budgeted(village) ? Math.max(0, first(village) * 100L - Businesses.treasuryPence(village)) : 0;
    }

    /**
     * [chores101] The last payday's two bills, coins: its posts', and the wages' that come first. Kept with the town: they were in
     * memory alone, so the first morning after a world was opened the town thought it owed no wages, and lent its market the coin.
     */
    static final String BILLS = "pay.bills";

    static long bill(UUID village) {
        Long b = BILL.get(village);
        return b != null ? b : bills(village, 0);
    }

    static long first(UUID village) {
        Long f = FIRST.get(village);
        return f != null ? f : bills(village, 1);
    }

    private static long bills(UUID village, int i) {
        String n = Ledger.note(village, BILLS);
        String[] p = n == null ? new String[0] : n.split("\\|");
        return p.length > i ? Math.max(0, parseLong(p[i], 0)) : 0;
    }

    public static void firstForTests(UUID village, long coins) { FIRST.put(village, coins); }

    /** Tests: {bill, first} as the town has them; and as they are once the world has been closed and opened. */
    public static long[] billsForTests(UUID village, boolean reopened) {
        if (reopened) { BILL.remove(village); FIRST.remove(village); }
        return new long[]{ bill(village), first(village) };
    }

    public static long forIousForTests(UUID village, long pence, long firstWages) {
        FIRST.put(village, firstWages);
        return forIous(village, pence);
    }

    // ------------------------------------------------------------------ the posts

    /** The treasury's paid posts, by town: the hands it paid at its last payday. */
    private static final Map<UUID, Set<UUID>> HELD = new ConcurrentHashMap<>();
    /** The paid posts' bill at the last payday, coins, by town. */
    private static final Map<UUID, Long> BILL = new ConcurrentHashMap<>();
    /** The wages of the posts that come first (the offices, the watch, the healer) at the last payday, paid or not, coins. */
    private static final Map<UUID, Long> FIRST = new ConcurrentHashMap<>();
    /** The posts held before this morning's payday, by town (who lost one, who was given one). */
    private static final Map<UUID, Set<UUID>> WAS = new ConcurrentHashMap<>();
    /** The hands on the commons today, by town, and the day. */
    private static final Map<UUID, Set<UUID>> COMMONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> COMMONS_DAY = new ConcurrentHashMap<>();

    /** How much the town's own work comes first: the offices, the watch and the healer; the market's staff; the crafts; the trades it runs. */
    static int rank(VillageFolkEntity f, boolean civicOnly) {
        if (civicOnly) return 0;
        StationTask t = f.stationTask();
        return switch (t) {
            case GUARD, GOLEMS, HEAL -> 1;
            case STORE, HAUL, BANK -> 2;
            default -> Privatisation.producer(t) ? 4 : 3;
        };
    }

    /**
     * Which of the treasury's hands it pays this morning: as many whole wages as its budget buys, the most needed work
     * first, a hand already in a post first at the same work, the more skilled next. Returns which are paid; the rest are on
     * the commons today (noted for the stores to feed them, Accounts.folkPays).
     */
    static boolean[] choose(ServerLevel level, UUID village, List<VillageFolkEntity> hands, List<Integer> wages, List<Boolean> civicOnly, int budget, long day) {
        int n = hands.size();
        boolean[] paid = new boolean[n];
        Set<UUID> held = HELD.getOrDefault(village, Set.of());
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, Comparator
            .comparingInt((Integer i) -> rank(hands.get(i), civicOnly.get(i)))
            .thenComparingInt(i -> held.contains(hands.get(i).getUUID()) ? 0 : 1)
            .thenComparingInt(i -> -hands.get(i).tradeLevel(hands.get(i).stationTask()))
            .thenComparing(i -> hands.get(i).getUUID()));
        int[] w = new int[n], ord = new int[n];
        for (int i = 0; i < n; i++) { w[i] = wages.get(i); ord[i] = order[i]; }
        boolean[] got = PayMath.posts(w, ord, budget);
        int left = budget;
        Set<UUID> now = new HashSet<>();
        for (int i = 0; i < n; i++) {
            if (!got[i]) continue;
            paid[i] = true;
            left -= w[i];
            now.add(hands.get(i).getUUID());
        }
        Set<UUID> commons = ConcurrentHashMap.newKeySet();
        for (int i = 0; i < n; i++) if (!paid[i] && !civicOnly.get(i)) commons.add(hands.get(i).getUUID());
        WAS.put(village, held);
        HELD.put(village, now);
        BILL.put(village, (long) (budget - left));
        long first = 0;
        for (int i = 0; i < n; i++) if (rank(hands.get(i), civicOnly.get(i)) <= 1) first += w[i];
        FIRST.put(village, first);
        Ledger.note(village, BILLS, (budget - left) + "|" + first);              // [chores101]
        COMMONS.put(village, commons);
        COMMONS_DAY.put(village, day);
        Ledger.note(village, POSTS, day + "|" + now.size() + "|" + commons.size());
        return paid;
    }

    /** Is this folk on the commons today (a hand the treasury had no post for this morning, or a grown folk out of work)? */
    public static boolean onCommons(@Nullable UUID village, @Nullable VillageFolkEntity f) {
        if (village == null || f == null) return false;
        if (!f.isBaby() && f.stationTask() == StationTask.NONE && budgeted(village) && LabourMarket.outOfWork(f)) return true;   // out of work: fed in kind
        Set<UUID> s = COMMONS.get(village);
        if (s == null || !s.contains(f.getUUID())) return false;
        Long d = COMMONS_DAY.get(village);
        long today = f.level().getDayTime() / 24000L;
        return d != null && today - d <= 1 && budgeted(village);
    }

    /** Did this folk hold one of the treasury's paid posts at its last payday? */
    public static boolean posted(@Nullable UUID village, @Nullable VillageFolkEntity f) {
        if (village == null || f == null) return false;
        return HELD.getOrDefault(village, Set.of()).contains(f.getUUID());
    }

    /** The posts at the last payday: {day, paid posts, hands on the commons}, or null. */
    @Nullable
    public static long[] lastPosts(UUID village) {
        String n = Ledger.note(village, POSTS);
        if (n == null || n.isEmpty()) return null;
        String[] p = n.split("\\|");
        try { return new long[]{ Long.parseLong(p[0]), Long.parseLong(p[1]), Long.parseLong(p[2]) }; } catch (RuntimeException e) { return null; }
    }

    /** The hands on the commons now, by town. */
    public static int commonsCount(UUID village) {
        Set<UUID> s = COMMONS.get(village);
        return s == null ? 0 : s.size();
    }

    /** The treasury's payday in a line (the books, the soaks). */
    public static String line(UUID village) {
        long[] b = lastBudget(village), p = lastPosts(village);
        if (b == null || p == null) return "the treasury has paid no wages by its budget yet";
        return "the treasury's takings " + String.format(java.util.Locale.ROOT, "%.1f", takings(village)) + " a day; its budget " + b[1]
            + " coins bought " + p[1] + " paid post" + (p[1] == 1 ? "" : "s") + ", paid in full; " + p[2] + " hand" + (p[2] == 1 ? "" : "s")
            + " on the commons, fed from the stores";
    }

    // ------------------------------------------------------------------ the day's tally

    /** One day's tally: {day, owed[3], paid[3], hands[3]} by payer. */
    public static final class Day {
        public final long day;
        public final long[] owed = new long[3], paid = new long[3], hands = new long[3];

        Day(long day) { this.day = day; }

        public long owed() { return owed[0] + owed[1] + owed[2]; }
        public long paid() { return paid[0] + paid[1] + paid[2]; }
    }

    private static final Map<UUID, Day> TODAY = new ConcurrentHashMap<>();
    private static final Map<UUID, Day> LAST = new ConcurrentHashMap<>();

    static Day day(UUID village, long day) {
        Day d = TODAY.get(village);
        if (d == null || d.day != day) {
            if (d != null) LAST.put(village, d);
            d = new Day(day);
            TODAY.put(village, d);
        }
        return d;
    }

    /** A hand's wage owed and what it was paid (coins, before the tax). */
    static void tally(UUID village, long day, Payer by, long owed, long paid) {
        Day d = day(village, day);
        d.owed[by.ordinal()] += Math.max(0, owed);
        d.paid[by.ordinal()] += Math.max(0, paid);
        d.hands[by.ordinal()]++;
    }

    /** The treasury's wages paid (before the tax) by day, the last seven paydays, by town: {day, coins} pairs. */
    private static final Map<UUID, java.util.ArrayDeque<long[]>> WEEK = new ConcurrentHashMap<>();

    /** The treasury's wages today, for the week's book. */
    static void paidToday(UUID village, long day, long coins) {
        java.util.ArrayDeque<long[]> q = WEEK.computeIfAbsent(village, k -> new java.util.ArrayDeque<>());
        long[] last = q.peekLast();
        if (last != null && last[0] == day) last[1] += coins;
        else q.addLast(new long[]{ day, coins });
        while (q.size() > 7) q.removeFirst();
    }

    /** The treasury's wages over the last seven days, coins (the treasury page's book). */
    public static int paidWeek(UUID village, long today) {
        java.util.ArrayDeque<long[]> q = WEEK.get(village);
        if (q == null) return 0;
        long n = 0;
        for (long[] e : q) if (today - e[0] < 7) n += e[1];
        return (int) n;
    }

    /** The latest payday's tally (today's if it has been, else the last), or null. */
    @Nullable
    public static Day latest(UUID village) {
        Day d = TODAY.get(village);
        return d != null ? d : LAST.get(village);
    }

    // ------------------------------------------------------------------ what the folk say

    /**
     * The payday as the hands feel it: a couple who lost their post or were given one say so (a dry word, not every one,
     * not every morning), and every third morning with hands on the commons the elder tells the assembly how it stands.
     */
    static void spoken(ServerLevel level, Villages.Village v, List<VillageFolkEntity> posted, List<VillageFolkEntity> commons, long day) {
        UUID id = v.id();
        Set<UUID> was = WAS.getOrDefault(id, Set.of());
        net.minecraft.util.RandomSource r = level.getRandom();
        int said = 0;
        for (VillageFolkEntity f : commons) {
            if (said >= 2 || !was.contains(f.getUUID()) || r.nextInt(2) != 0) continue;
            FolkTalk.speak(f, FolkTalk.pick(r, "No wage this morning. The treasury hasn't the coin, so I work for the stores.",
                "Back on the commons. Same work, no pay, supper from the stores.",
                "The treasury can't keep us all on. I'll eat from the stores till it can.",
                "No coin for my work today. The stores feed me; my purse can wait.",
                "Unpaid, but fed. There are worse arrangements.",
                "They've wages for the watch and not for me. Somebody has to fill the stores.",
                "Working for my keep again. Honest, if not lucrative."));
            said++;
        }
        said = 0;
        for (VillageFolkEntity f : posted) {
            if (said >= 2 || was.contains(f.getUUID()) || was.isEmpty() || r.nextInt(2) != 0) continue;
            FolkTalk.speak(f, FolkTalk.pick(r, "The treasury's taken me on. A wage, and the whole of it.",
                "Paid this morning, in full. I'd forgotten the feel of it.",
                "A post with the town. Coin in the purse, and no promises it'll last.",
                "On the town's books now. Paid what I'm owed, which is a novelty.",
                "A wage again. I'll try not to spend it all at the stores.",
                "The town can afford me this week. I'll take it."));
            said++;
        }
        long last = parseLong(Ledger.note(id, "pay.postsnews"), -10);
        if (!commons.isEmpty() && day - last >= 3) {
            Ledger.note(id, "pay.postsnews", Long.toString(day));
            Market.assemblyNews(id, "The treasury pays " + posted.size() + " wage" + (posted.size() == 1 ? "" : "s") + " this morning, every one in full. "
                + "The rest of us work for the stores and eat from them till more coin comes in: sell to the traders, and bring gold to the press.");
        }
    }

    public static void resetForTests() {
        WEEK.clear();
        WAS.clear();
        BILL.clear();
        FIRST.clear();
        TODAY.clear();
        LAST.clear();
        HELD.clear();
        COMMONS.clear();
        COMMONS_DAY.clear();
    }

    /** Tests: put this folk on the commons today, as a payday with no post for it would. */
    public static void commonsForTests(UUID village, VillageFolkEntity f) {
        COMMONS.computeIfAbsent(village, k -> ConcurrentHashMap.newKeySet()).add(f.getUUID());
        COMMONS_DAY.put(village, f.level().getDayTime() / 24000L);
    }

    // ------------------------------------------------------------------ helpers

    static long parseLong(@Nullable String s, long or) {
        try { return s == null || s.isEmpty() ? or : Long.parseLong(s.trim()); } catch (NumberFormatException e) { return or; }
    }

    static double parseDouble(@Nullable String s, double or) {
        try { return s == null || s.isEmpty() ? or : Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return or; }
    }

}
