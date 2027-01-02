package com.jrpetty.mcassistant.entity;

import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [supply] The tests' look at a town's supply chains: for each ware, day by day, what came into its market (whose output,
 * by trade) and what went out of its stores (to whom, for what, from which place in the code). Off in play; the long
 * tests turn it on and log it every morning, so where a town's wheat goes (the baker's bread, a hungry hand's own loaves,
 * the archery's bales) can be read off rather than guessed.
 */
public final class SupplyTrace {

    private SupplyTrace() {}

    /** [iron452] On from the start with -Dmca.supply=iron_ingot,raw_iron (a live town run for a look): those wares' lines so far today logged every two minutes. */
    private static final List<String> WARES = wares(System.getProperty("mca.supply", ""));
    private static volatile boolean on = !WARES.isEmpty();
    private static volatile long logged;

    private static List<String> wares(String said) {
        List<String> out = new ArrayList<>();
        for (String w : said.split(",")) if (!w.isBlank()) out.add(w.indexOf(':') < 0 ? "minecraft:" + w.trim() : w.trim());
        return out;
    }

    private static void logNow(UUID village) {
        if (WARES.isEmpty()) return;
        long ms = System.currentTimeMillis();
        if (ms - logged < 120_000L) return;
        logged = ms;
        for (Villages.Village v : Villages.every()) for (long day = Accounts.dayNow() - 1; day <= Accounts.dayNow(); day++) {
            for (String line : dayLines(v.id(), day, WARES)) com.mojang.logging.LogUtils.getLogger().info("[MCA-SUPPLY] {} day {}: {}", Villages.name(v.id()), day, line);
        }
    }

    /** village|day|ware -> "in: who" / "out: who" -> count. */
    private static final Map<String, Map<String, Long>> BOOK = new ConcurrentHashMap<>();

    public static void traceForTests(boolean b) {
        on = b || !WARES.isEmpty();
        if (!b) BOOK.clear();
    }

    public static boolean tracing() {
        return on;
    }

    private static Map<String, Long> page(UUID village, String key) {
        if (BOOK.size() > 20000) BOOK.clear();
        logNow(village);
        return BOOK.computeIfAbsent(village + "|" + Accounts.dayNow() + "|" + key, k -> new ConcurrentHashMap<>());
    }

    /** Out of the stores (MarketMaker.taken): so many, to whom ({@code how}: commons, charged, free...). */
    static void out(UUID village, ItemStack st, int k, String how, Accounts.Resolved r) {
        if (!on || village == null || k <= 0) return;
        VillageFolkEntity a = Accounts.actor();
        String who = how + " " + r.account().kind().name().toLowerCase(Locale.ROOT) + "/" + r.purpose().name().toLowerCase(Locale.ROOT)
            + (a == null ? "" : " " + a.stationTask().name().toLowerCase(Locale.ROOT) + jobs(a)) + " @" + site();
        page(village, Stockroom.key(st)).merge("out: " + who, (long) k, Long::sum);
    }

    /** A withdrawal's reason: the craft queued after it ("[craft bread]"). */
    private static String jobs(VillageFolkEntity a) {
        for (Job j : a.queuedJobs()) if (j.type() == Job.Type.CRAFT) return " [craft " + j.arg() + "]";
        return "";
    }

    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final java.util.Set<String> PLUMBING = java.util.Set.of(SupplyTrace.class.getName(), IouBook.class.getName(), Accounts.class.getName(),
        MarketMaker.class.getName(), TownWork.class.getName(), Crafts.class.getName(), Market.class.getName(), Workshop.class.getName(),
        Storekeeping.class.getName(), Sellers.class.getName(), Masonry.class.getName(), TownWood.class.getName());

    /** The first places outside the money's plumbing that led here ("Cafe.cook:120<Crafts.now:88"). */
    static String site() {
        return WALKER.walk(st -> {
            List<String> out = new ArrayList<>();
            st.filter(f -> !PLUMBING.contains(f.getClassName()) && f.getClassName().startsWith("com.jrpetty"))
                .limit(3).forEach(f -> out.add(f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber()));
            return out.isEmpty() ? "?" : String.join("<", out);
        });
    }

    /** Into the market (a producer's output bought). */
    static void in(UUID village, ItemStack st, long n, @Nullable String who) {
        if (!on || village == null || n <= 0) return;
        page(village, Stockroom.key(st)).merge("in: " + (who == null ? "?" : who), n, Long::sum);
    }

    /** Anything else worth a line (a field sown, a ware made). */
    public static void note(UUID village, String key, String what, long n) {
        if (!on || village == null || n <= 0) return;
        page(village, key).merge(what, n, Long::sum);
    }

    /** A day's lines, the wares asked for (all if null): "wheat: in 150 (farm 140); out 160 (...)". */
    public static List<String> dayLines(UUID village, long day, @Nullable List<String> wares) {
        List<String> out = new ArrayList<>();
        String head = village + "|" + day + "|";
        Map<String, Map<String, Long>> mine = new TreeMap<>();
        for (Map.Entry<String, Map<String, Long>> e : BOOK.entrySet()) {
            if (!e.getKey().startsWith(head)) continue;
            String ware = e.getKey().substring(head.length());
            if (wares != null && !wares.contains(ware)) continue;
            mine.put(ware, e.getValue());
        }
        for (Map.Entry<String, Map<String, Long>> e : mine.entrySet()) {
            long in = 0, outN = 0;
            List<Map.Entry<String, Long>> rows = new ArrayList<>(e.getValue().entrySet());
            rows.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
            StringBuilder ins = new StringBuilder(), outs = new StringBuilder(), other = new StringBuilder();
            for (Map.Entry<String, Long> r : rows) {
                if (r.getKey().startsWith("in: ")) { in += r.getValue(); ins.append(r.getKey().substring(4)).append(' ').append(r.getValue()).append(", "); }
                else if (r.getKey().startsWith("out: ")) { outN += r.getValue(); outs.append(r.getKey().substring(5)).append(' ').append(r.getValue()).append(", "); }
                else other.append(r.getKey()).append(' ').append(r.getValue()).append(", ");
            }
            out.add(e.getKey().replace("minecraft:", "") + ": in " + in + " (" + ins + "); out " + outN + " (" + outs + ")" + (other.length() > 0 ? "; " + other : ""));
        }
        return out;
    }
}
