package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongPredicate;
import java.util.function.LongToIntFunction;

/**
 * [biz7] How a business makes its money, or loses it, worked out from a plain copy of its books (BizReckon.books: the
 * same Business.Day books its till and its costs are booked into as they happen) and a few facts from beyond them (what
 * a ware goes for in the town today, who else sells it at what, the walk, its name, the town's mood). Plain Java and plain
 * data in and out, so it is tested from a fixed set of books (BizMathTest); BizReckon turns the page into a tag for the
 * screen. Nothing here is a model of its own: every figure is a sum of what was booked.
 *
 * <p>What it works out:
 * <ul>
 * <li><b>Where the money comes from</b>: the week's takings split by ware (each one's share of the takings and of the
 *   margin) and by who paid (the town's folk, players, visitors, other businesses and contracts, the town itself), all to
 *   the penny of its takings; and when (its days of the week over four weeks, its sales by the clock, market days).</li>
 * <li><b>What it sells</b>: each ware sold or held: units and units a day, its price against the town's going price, what
 *   one cost it, the margin a piece and in the hundred, how much of what it had it sold, what is left and how many days
 *   that lasts, the sales it missed for want of it on the shelf and about what they would have taken, its price and units
 *   day by day, who bought it, and who else sells it at what.</li>
 * <li><b>Why</b>: the week's anatomy (each ware's margin in, each cost out: they come to its net), what changed since last
 *   week (more or fewer sold at last week's prices, dearer or cheaper, its stock dearer a piece), and the rest that bears
 *   on it (rivals, the walk, its name, the town's mood, its buyers, each hand-day's work), ranked into what is helping and
 *   what is hurting; and one-line verdicts in a dry voice (BizLines).</li>
 * <li><b>Trend and outlook</b>: this week against last, fourteen days of takings, costs and profit, next week at this
 *   week's rate, and how long its till lasts at a loss.</li>
 * <li><b>Break-even</b>: the takings its fixed costs want at the share of each sale it keeps, and how far over or under.</li>
 * <li><b>Its costs</b>: each hand's pay, days, hours and share of the work and the takings (by days worked); what it
 *   bought from whom; its inputs a piece against last week; rent, taxes and fees, each with what it is for.</li>
 * </ul>
 */
public final class BizMath {

    private BizMath() {}

    /** Who paid, by Business.Payer's order: the same words. */
    static final String[] PAYERS = { "Village folk", "Players", "Visitors and traders", "Businesses and contracts", "The town", "Not recorded" };
    static final int FOLK = 0, PLAYER = 1, VISITOR = 2, FIRM = 3, TOWN = 4, UNKNOWN = 5;

    /** The walk: so much dearer in the hundred for every sixteen blocks (Sellers.WALK). */
    static final double WALK = 0.02;
    /** Wares on the page at most (a store holds hundreds): the rest are counted. */
    static final int MOST_WARES = 60;

    // ================================================================== a plain copy of the books

    /** A ware's line on a day: units, takings, cost of goods, used, made, bought in, missed; takings by who paid. */
    public static final class Line {
        public long units, revenue, cogs, used, made, in, missed;
        public long[] by = new long[PAYERS.length];

        void add(Line o) {
            units += o.units; revenue += o.revenue; cogs += o.cogs; used += o.used; made += o.made; in += o.in; missed += o.missed;
            for (int i = 0; i < by.length; i++) by[i] += o.by[i];
        }

        long byTotal() {
            long n = 0;
            for (long x : by) n += x;
            return n;
        }
    }

    /** A day's books (pennies), as Business.Day. */
    public static final class Day {
        public long day, revenue, cogs, wages, rent, other, taxes, losses, interest, trans, customers, repeats;
        public final int[] hours = new int[24];
        public final long[] from = new long[PAYERS.length];
        public final Map<String, Long> spent = new LinkedHashMap<>();
        public final Map<String, Line> lines = new LinkedHashMap<>();
        public final Map<UUID, Long> staffPay = new LinkedHashMap<>();
        public final Map<UUID, String> staffNames = new HashMap<>();

        public long net() {
            return revenue - cogs - wages - rent - other - taxes - losses - interest;
        }

        public Line line(String key) {
            return lines.computeIfAbsent(key, k -> new Line());
        }

        void add(Day d) {
            revenue += d.revenue; cogs += d.cogs; wages += d.wages; rent += d.rent; other += d.other; taxes += d.taxes; losses += d.losses;
            interest += d.interest; trans += d.trans; customers += d.customers; repeats += d.repeats;
            for (int i = 0; i < 24; i++) hours[i] += d.hours[i];
            for (int i = 0; i < from.length; i++) from[i] += d.from[i];
            d.spent.forEach((k, v) -> spent.merge(k, v, Long::sum));
            d.lines.forEach((k, v) -> line(k).add(v));
            d.staffPay.forEach((k, v) -> staffPay.merge(k, v, Long::sum));
            staffNames.putAll(d.staffNames);
        }
    }

    /** So many in stock, and what they cost all told (pennies). */
    public record Lot(long qty, long cost) {
        double each() {
            return qty <= 0 ? 0 : cost / (double) qty;
        }
    }

    /** A purchase: the day, from whom, what, how many, the total (pennies). */
    public record Order(long day, String supplier, String item, long qty, long total) {}

    /** A business's books, as much of them as the page reads. */
    public static final class Books {
        public String id = "", name = "";
        public long opened;
        public boolean town, mirror;
        public final List<Day> days = new ArrayList<>();
        public final Map<String, Lot> stock = new LinkedHashMap<>();
        public final List<Order> orders = new ArrayList<>();
        public final Set<String> dropped = new LinkedHashSet<>();

        /** The last {@code n} days added together (today among them). */
        public Day last(long today, int n) {
            Day sum = new Day();
            sum.day = today;
            for (Day d : days) if (today - d.day < n && d.day <= today) sum.add(d);
            return sum;
        }

        /** A day's book, opened if need be (tests). */
        public Day today(long day) {
            for (Day d : days) if (d.day == day) return d;
            Day d = new Day();
            d.day = day;
            days.add(d);
            days.sort(Comparator.comparingLong(x -> x.day));
            return d;
        }
    }

    /** Another seller of a ware: its name, its price each (coin), the walk from the square to it (blocks). */
    public record Rival(String name, double price, int walk) {}

    /** A ware in the town today: the going price, the town counter's, what this business asks, which way the price goes,
     *  why it is dear or cheap (PriceIndex.hint), and who else sells it, cheapest first. Coin each. */
    public record Ware(double going, double town, double asks, int trend, String why, List<Rival> rivals) {}

    /** A hand working there: who, its job, its wage a day (coin), on short time, its level at its trade (-1 not known). */
    public record Hand(UUID id, String name, String job, int wage, boolean shortTime, int skill) {}

    /** What the books alone do not hold. A unit test fills it by hand; BizReckon.facts from the world. */
    public static final class Facts {
        public long today;
        /** A ware's name from its key ("minecraft:bread" to "Bread"), and the many of it in a sentence ("bread", "cookies"). */
        public Function<String, String> names = BizMath::plainName;
        public Function<String, String> plurals = BizMath::plainPlural;
        public final Map<String, Ware> wares = new HashMap<>();
        public final List<Hand> hands = new ArrayList<>();
        /** What it holds, when not its books' stock (a player's shop: its shelves). */
        public Map<String, Lot> stock;
        /** Its rent a day (pennies), and what its premises are ("medium premises"). */
        public long rentDay;
        public String premises = "";
        /** The walk from the square to its door and to the town's own counter (blocks), -1 not known. */
        public int walk = -1, townWalk = -1;
        /** Its name for good work, nought to one (the town's counter: a half), -1 not known. */
        public double rep = -1;
        /** The town's confidence (5 to 95) and its settled figure; -1 not known. */
        public double confidence = -1, settled = ConfidenceMath.SETTLED;
        /** Grown folk in the town; its market toll in the hundred; hours a day it opens. */
        public int folk, tollPct, openHours = 12;
        /** A note when the town keeps no coin (the commons, barter, the collective): the page says it and no numbers. */
        public String era = "";
        /** Its till and the credit it has left at the stores (pennies). */
        public long till, credit;
        /** [biggrow] Its premises (BigPremises): the customers it turned away this week and why ("Turned away 14 at lunch: the
         *  room's full"); a bigger place that runs half empty, and what its room costs a week over the small one's; and a line on
         *  its room to grow. Empty when there is nothing to say. */
        public int roomTurned;
        public String roomWhy = "", roomIdle = "", roomGrow = "";
        public long roomIdleCost;
        public LongPredicate marketDay = d -> Math.floorMod(d, 7) == 5;
        public LongToIntFunction dow = d -> (int) Math.floorMod(d, 7L);
        public String[] dayNames = { "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun" };
    }

    /** A page's node: named values (Long, Integer, Double, String, Boolean, long[], int[], a node, a list of nodes or words). */
    public static final class Node extends LinkedHashMap<String, Object> {
        Node with(String k, Object v) {
            put(k, v);
            return this;
        }

        public long l(String k) {
            Object v = get(k);
            return v instanceof Number n ? n.longValue() : 0;
        }

        public double d(String k) {
            Object v = get(k);
            return v instanceof Number n ? n.doubleValue() : 0;
        }

        public String s(String k) {
            Object v = get(k);
            return v == null ? "" : v.toString();
        }

        @SuppressWarnings("unchecked")
        public List<Node> nodes(String k) {
            Object v = get(k);
            return v instanceof List<?> l ? (List<Node>) l : List.of();
        }

        @SuppressWarnings("unchecked")
        public List<String> words(String k) {
            Object v = get(k);
            return v instanceof List<?> l ? (List<String>) l : List.of();
        }

        public Node node(String k) {
            Object v = get(k);
            return v instanceof Node n ? n : new Node();
        }
    }

    // ================================================================== the reckoning

    /** The page, from its books and the facts. */
    public static Node reckon(Books b, Facts f) {
        Node t = new Node();
        long today = f.today;
        long seed = b.id.hashCode() * 31L + today;
        if (!f.era.isEmpty()) return t.with("note", f.era);
        Day w = b.last(today, 7), pw = b.last(today - 7, 7), month = b.last(today, 28);
        int days = daysOpen(b, today);
        boolean older = today - b.opened >= 7;
        t.put("wk", sums(w, days));
        t.put("pw", sums(pw, older ? (int) Math.max(1, Math.min(7, today - 6 - b.opened)) : 0));
        Map<String, Lot> stock = f.stock != null ? f.stock : b.stock;
        long gross = w.revenue - w.cogs;

        // --- where the money comes from: by who paid, to the penny of the takings
        List<Node> from = new ArrayList<>();
        long[] payers = w.from.clone();
        long seen = 0;
        for (long x : payers) seen += x;
        payers[UNKNOWN] += w.revenue - seen;                                  // booked by a way that names nobody
        for (int p = 0; p < PAYERS.length; p++) if (payers[p] != 0) from.add(new Node().with("k", p).with("n", PAYERS[p]).with("v", payers[p]));
        t.put("from", from);

        // --- by ware: the top five, everything else, and what was not sold by the piece
        List<Map.Entry<String, Line>> sold = sold(w);
        List<Node> top = new ArrayList<>();
        long lineRev = 0, lineCogs = 0, restRev = 0, restCogs = 0, restUnits = 0;
        for (int i = 0; i < sold.size(); i++) {
            Line l = sold.get(i).getValue();
            lineRev += l.revenue;
            lineCogs += l.cogs;
            if (i < 5) top.add(share(name(f, sold.get(i).getKey()), sold.get(i).getKey(), l.revenue, l.revenue - l.cogs, l.units));
            else { restRev += l.revenue; restCogs += l.cogs; restUnits += l.units; }
        }
        if (restRev != 0) top.add(share("Everything else (" + (sold.size() - 5) + ")", "", restRev, restRev - restCogs, restUnits));
        long pieceless = w.revenue - lineRev, piecelessGross = pieceless - (w.cogs - lineCogs);
        if (pieceless != 0 || piecelessGross != 0) top.add(share("Not sold by the piece", "", pieceless, piecelessGross, 0));
        t.put("top", top);

        // --- when: its days of the week over four weeks (takings an open day), its sales by the clock, market days
        t.put("when", when(b, f, month, today));

        // --- what it sells, ware by ware
        Map<Long, Day> byDay = new HashMap<>();
        for (Day d : b.days) byDay.put(d.day, d);
        Set<String> keys = new LinkedHashSet<>();
        for (Map.Entry<String, Line> e : sold) keys.add(e.getKey());
        for (Map.Entry<String, Line> e : w.lines.entrySet()) if (e.getValue().units > 0 || e.getValue().missed > 0) keys.add(e.getKey());
        for (Map.Entry<String, Lot> e : stock.entrySet()) if (e.getValue().qty() > 0) keys.add(e.getKey());
        for (Map.Entry<String, Line> e : pw.lines.entrySet()) if (e.getValue().units > 0) keys.add(e.getKey());
        List<Node> wares = new ArrayList<>();
        boolean makes = false;                                              // [lifefix] it made something this week or last
        for (Line l : w.lines.values()) makes |= l.made > 0;
        for (Line l : pw.lines.values()) makes |= l.made > 0;
        String bestKey = null, worstKey = null, missKey = null, underKey = null;
        long bestGross = Long.MIN_VALUE, missedAll = 0, lostAll = 0, lostGrossAll = 0, missMost = 0, premium = 0, underLoss = 0;
        double worstMargin = Double.MAX_VALUE;
        for (String k : keys) {
            Line l = w.lines.getOrDefault(k, new Line()), pl = pw.lines.getOrDefault(k, new Line());
            Lot lot = stock.get(k);
            Ware mk = f.wares.get(k);
            long left = lot == null ? 0 : lot.qty();
            if (l.units == 0 && l.missed == 0 && left == 0 && l.revenue == 0 && pl.units == 0) continue;
            Node r = new Node().with("k", k).with("n", name(f, k)).with("u", l.units).with("pd", l.units / (double) days).with("rev", l.revenue).with("cogs", l.cogs);
            double avg = l.units > 0 ? l.revenue / 100.0 / l.units : 0;
            double each = l.units > 0 && l.cogs > 0 ? l.cogs / 100.0 / l.units : lot != null && lot.qty() > 0 ? lot.each() / 100.0 : 0;
            r.with("avg", avg).with("cost", each);
            if (mk != null) {
                r.with("going", mk.going()).with("town", mk.town()).with("asks", mk.asks()).with("tr", mk.trend());
                if (!mk.why().isEmpty()) r.put("why", mk.why());
                List<Node> rv = new ArrayList<>();
                for (Rival x : mk.rivals()) rv.add(new Node().with("n", x.name()).with("p", x.price()).with("walk", x.walk()));
                r.put("rivals", rv);
                if (l.units > 0 && mk.going() > 0) premium += Math.round((avg - mk.going()) * 100 * l.units);
                long under = l.units > 0 && mk.going() > 0 && avg < mk.going() ? Math.round((mk.going() - avg) * 100 * l.units) : 0;
                if (under > underLoss) { underLoss = under; underKey = k; }
            }
            r.with("left", left).with("dl", l.units > 0 && left > 0 ? left * days / (double) l.units : -1.0)
                .with("st", l.units + left > 0 ? l.units / (double) (l.units + left) : 0.0).with("miss", l.missed);
            double price = avg > 0 ? avg : mk != null && mk.asks() > 0 ? mk.asks() : 0;
            long lost = Math.round(l.missed * price * 100), lostGross = Math.round(l.missed * Math.max(0, price - each) * 100);
            r.with("lost", lost).with("in", l.in).with("made", l.made).with("used", l.used);
            int[] p7 = new int[7], u7 = new int[7];
            for (int i = 0; i < 7; i++) {
                Day d = byDay.get(today - 6 + i);
                Line x = d == null ? null : d.lines.get(k);
                if (x != null && x.units > 0) { p7[i] = (int) Math.round(x.revenue / (double) x.units); u7[i] = (int) x.units; }
            }
            r.with("p7", p7).with("u7", u7);
            long[] by = l.by.clone();
            by[UNKNOWN] += l.revenue - l.byTotal();
            r.with("by", by).with("pm", pl.revenue > 0 ? (int) Math.round((pl.revenue - pl.cogs) * 100.0 / pl.revenue) : -999);
            String flag = b.dropped.contains(k) ? "dropped" : l.units == 0 && pl.units > 0 && left == 0 ? "stopped" : l.missed > 0 ? "out"
                : l.units == 0 && l.revenue == 0 && (l.used > 0 || pl.used > 0 || makes && pl.units == 0 && l.made == 0 && pl.made == 0 && left > 0) ? "makings" : "";
            r.put("flag", flag);
            wares.add(r);
            long g = l.revenue - l.cogs;
            if (l.units > 0 && g > bestGross) { bestGross = g; bestKey = k; }
            double m = l.revenue > 0 ? g / (double) l.revenue : 0;
            if (l.units > 0 && m < worstMargin) { worstMargin = m; worstKey = k; }
            missedAll += l.missed;
            lostAll += lost;
            lostGrossAll += lostGross;
            if (l.missed > missMost) { missMost = l.missed; missKey = k; }
        }
        long selling = wares.stream().filter(r -> r.l("u") > 0).count();
        for (Node r : wares) {
            if (!r.s("flag").isEmpty() || selling < 2) continue;              // best and worst only among two or more
            if (r.s("k").equals(bestKey)) r.put("flag", "best");
            else if (r.s("k").equals(worstKey)) r.put("flag", "worst");
        }
        if (wares.size() > MOST_WARES) {                                    // the stores' hundreds: its biggest by takings, then by stock
            wares.sort(Comparator.comparingLong((Node r) -> -r.l("rev")).thenComparingLong(r -> -r.l("left")));
            t.put("waresMore", wares.size() - MOST_WARES);
            wares = new ArrayList<>(wares.subList(0, MOST_WARES));
        }
        t.put("wares", wares);

        // --- the hands: pay, days, hours, their share of the work and the takings
        Map<UUID, long[]> paid = new LinkedHashMap<>();                    // pay this week, days paid
        Map<UUID, String> names = new HashMap<>();
        Map<UUID, Long> firstPaid = new HashMap<>();
        for (Day d : b.days) {
            for (UUID u : d.staffPay.keySet()) firstPaid.merge(u, d.day, Math::min);
            if (today - d.day >= 7 || d.day > today) continue;
            for (Map.Entry<UUID, Long> e : d.staffPay.entrySet()) {
                long[] a = paid.computeIfAbsent(e.getKey(), k -> new long[2]);
                a[0] += e.getValue();
                a[1]++;
                names.put(e.getKey(), d.staffNames.getOrDefault(e.getKey(), "?"));
            }
        }
        long earliest = b.days.isEmpty() ? today : b.days.get(0).day;
        Map<UUID, Hand> hands = new LinkedHashMap<>();
        for (Hand h : f.hands) hands.put(h.id(), h);
        Set<UUID> everyone = new LinkedHashSet<>(hands.keySet());
        everyone.addAll(paid.keySet());
        long handDays = 0, work = 0;
        for (long[] a : paid.values()) handDays += a[1];
        for (Line l : w.lines.values()) work += l.units + l.made;
        List<Node> hl = new ArrayList<>();
        String newHand = null;
        long newDay = -1;
        for (UUID u : everyone) {
            Hand h = hands.get(u);
            long[] a = paid.getOrDefault(u, new long[2]);
            double sh = handDays > 0 ? a[1] / (double) handDays : 0;
            Long fp = firstPaid.get(u);
            long hired = fp != null && fp > earliest && fp > b.opened + 1 && today - fp < 14 ? fp : -1;
            Node r = new Node().with("n", h != null ? h.name() : names.getOrDefault(u, "?")).with("job", h != null ? h.job() : "")
                .with("wage", h != null ? h.wage() : a[1] > 0 ? (int) (a[0] / 100 / a[1]) : 0).with("pay", a[0]).with("days", a[1])
                .with("hrs", a[1] * f.openHours).with("share", sh).with("take", Math.round(w.revenue * sh)).with("out", Math.round(work * sh))
                .with("hired", hired).with("now", h != null).with("short", h != null && h.shortTime()).with("skill", h != null ? h.skill() : -1);
            hl.add(r);
            if (hired >= 0 && hired > newDay) { newDay = hired; newHand = r.s("n"); }
        }
        t.put("hands", hl);

        // --- what it bought, from whom; its inputs a piece against last week
        Map<String, long[]> sup = new LinkedHashMap<>();
        Map<String, Set<String>> supItems = new HashMap<>();
        Map<String, long[]> inp = new LinkedHashMap<>();                     // qty, total this week; qty, total the week before
        for (Order o : b.orders) {
            long age = today - o.day();
            if (age < 0 || age >= 14) continue;
            long[] in = inp.computeIfAbsent(o.item(), k -> new long[4]);
            if (age < 7) {
                long[] s = sup.computeIfAbsent(o.supplier(), k -> new long[2]);
                s[0] += o.total();
                s[1] += o.qty();
                supItems.computeIfAbsent(o.supplier(), k -> new LinkedHashSet<>()).add(name(f, o.item()).toLowerCase(Locale.ROOT));
                in[0] += o.qty();
                in[1] += o.total();
            } else {
                in[2] += o.qty();
                in[3] += o.total();
            }
        }
        List<Node> sl = new ArrayList<>();
        sup.entrySet().stream().sorted((a, c) -> Long.compare(c.getValue()[0], a.getValue()[0])).forEach(e -> sl.add(new Node().with("n", e.getKey())
            .with("total", e.getValue()[0]).with("qty", e.getValue()[1]).with("items", String.join(", ", supItems.getOrDefault(e.getKey(), Set.of())))));
        t.put("sup", sl);
        List<Node> il = new ArrayList<>();
        String upKey = null, downKey = null;
        int upPct = 0, downPct = 0;
        for (Map.Entry<String, long[]> e : inp.entrySet()) {
            long[] a = e.getValue();
            if (a[0] <= 0) continue;
            double now = a[1] / 100.0 / a[0], was = a[2] > 0 ? a[3] / 100.0 / a[2] : -1;
            int ch = was > 0 ? (int) Math.round((now / was - 1) * 100) : 0;
            il.add(new Node().with("n", name(f, e.getKey())).with("now", now).with("was", was).with("pct", ch));
            if (was > 0 && ch > upPct) { upPct = ch; upKey = e.getKey(); }
            if (was > 0 && ch < downPct) { downPct = ch; downKey = e.getKey(); }
        }
        t.put("inp", il);

        // --- rent, taxes and fees, each with what it is for
        List<Node> fees = new ArrayList<>();
        long varTaxes = 0, fixedTaxes = 0;
        String[][] heads = { { "rent", "Rent" }, { "other", "Running costs" }, { "taxes", "Taxes and fees" }, { "losses", "Losses" }, { "interest", "Interest" } };
        long[] totals = { w.rent, w.other, w.taxes, w.losses, w.interest };
        for (int i = 0; i < heads.length; i++) {
            long itemised = 0;
            for (Map.Entry<String, Long> e : w.spent.entrySet()) {
                int bar = e.getKey().indexOf('|');
                if (bar < 0 || !e.getKey().substring(0, bar).equals(heads[i][0]) || e.getValue() == 0) continue;
                String what = e.getKey().substring(bar + 1);
                itemised += e.getValue();
                fees.add(fee(heads[i][1], what, e.getValue(), forWhat(what, f)));
                if (heads[i][0].equals("taxes") && !what.equals("profits tax")) {
                    if (what.equals("business rates") || what.equals("trade licence")) fixedTaxes += e.getValue();
                    else varTaxes += e.getValue();
                }
            }
            long rest = totals[i] - itemised;
            if (rest != 0) {
                fees.add(fee(heads[i][1], "not itemised", rest, "booked without a word of what for (before its books kept it, or by a way that doesn't)"));
                if (heads[i][0].equals("taxes")) varTaxes += rest;
            }
        }
        t.put("fees", fees);

        // --- break-even: the takings its fixed costs want at the share of each sale it keeps
        long fixed = w.wages + w.rent + w.other + w.interest + fixedTaxes;
        long variable = w.cogs + varTaxes + w.losses;
        double cm = w.revenue > 0 ? (w.revenue - variable) / (double) w.revenue : 0;
        long need = breakEven(fixed, cm);
        t.put("be", new Node().with("fixed", fixed).with("var", variable).with("cm", cm).with("need", need).with("rev", w.revenue)
            .with("safety", need > 0 && w.revenue > 0 ? (w.revenue - need) / (double) w.revenue : 0.0).with("words", breakEvenWords(w.revenue, fixed, cm, need, days)));

        // --- why: the week's anatomy, what changed, and the rest; ranked
        List<Driver> help = new ArrayList<>(), hurt = new ArrayList<>();
        for (Map.Entry<String, Line> e : sold) {
            Line l = e.getValue();
            long g = l.revenue - l.cogs;
            String words = name(f, e.getKey()) + ": " + l.units + " sold, " + (l.revenue > 0 ? pct(g, l.revenue) + "% margin" : "no takings");
            if (g > 0) help.add(new Driver(words, g));
            else if (g < 0) hurt.add(new Driver(words + " (sold under cost)", g));
        }
        if (piecelessGross > 0) help.add(new Driver("Takings not by the piece (commissions, fees)", piecelessGross));
        else if (piecelessGross < 0) hurt.add(new Driver("Stock cost booked without a sale (sold off at cost)", piecelessGross));
        if (w.wages > 0) {
            int n = hl.size();
            hurt.add(new Driver("Wages: " + n + (n == 1 ? " hand" : " hands") + (w.revenue > 0 ? ", " + c2(w.wages / (double) w.revenue) + " a coin of takings" : "")
                + (gross > 0 ? ", " + ratio(w.wages, gross) + "× the gross margin" : "") + (newHand != null ? "; " + newHand + " taken on day " + (newDay + 1) : ""),
                -w.wages));
        }
        if (w.rent > 0) hurt.add(new Driver("Rent: " + (f.rentDay > 0 ? c(f.rentDay) + " a day" : c(w.rent)) + (f.premises.isEmpty() ? "" : " for " + f.premises)
            + (w.revenue > 0 ? ", " + ofTakings(w.rent, w.revenue) : ""), -w.rent));
        if (w.other > 0) hurt.add(new Driver("Running costs (lights, repairs and the rest)" + (w.revenue > 0 ? ": " + ofTakings(w.other, w.revenue) : ""), -w.other));
        if (w.taxes > 0) hurt.add(new Driver("Taxes and fees" + (w.revenue > 0 ? ": " + ofTakings(w.taxes, w.revenue) : ""), -w.taxes));
        if (w.losses > 0) hurt.add(new Driver("Losses (stale stock, fire, kit)", -w.losses));
        if (w.interest > 0) hurt.add(new Driver("Interest on what it owes", -w.interest));
        if (lostGrossAll > 0) hurt.add(new Driver("Ran out: " + missedAll + " sales missed, about " + c(lostAll) + " of takings (" + c(lostGrossAll) + " of margin)", -lostGrossAll));
        if (!f.roomWhy.isEmpty()) {                                         // [biggrow] the premises: customers turned away, at what they'd have left
            long perSale = w.trans > 0 ? Math.max(0, gross) / w.trans : 0;
            hurt.add(new Driver(f.roomWhy + (perSale > 0 ? " (about " + c(perSale * f.roomTurned) + " of margin)" : ""), -perSale * f.roomTurned));
        }
        if (!f.roomIdle.isEmpty()) hurt.add(new Driver(f.roomIdle + (f.roomIdleCost > 0 ? ": " + c(f.roomIdleCost) + " a week over the small place" : ""), -f.roomIdleCost));
        if (older && pw.revenue + pw.wages + pw.rent > 0) {
            long[] ch = changes(w, pw);                                     // volume, price, input; the ware that moved most
            String volKey = ch[3] < 0 ? null : new ArrayList<>(both(w, pw)).get((int) ch[3]);
            if (ch[0] != 0) (ch[0] > 0 ? help : hurt).add(new Driver((ch[0] > 0 ? "More sold than last week" : "Fewer sold than last week")
                + (volKey == null ? "" : ", most of it " + many(f, volKey)), ch[0]));
            if (ch[1] != 0) (ch[1] > 0 ? help : hurt).add(new Driver(ch[1] > 0 ? "Dearer than last week, a piece" : "Cheaper than last week, a piece", ch[1]));
            if (ch[2] != 0) (ch[2] < 0 ? help : hurt).add(new Driver(ch[2] > 0 ? "Its stock cost more a piece than last week" : "Its stock cost less a piece than last week",
                -ch[2]));
        }
        if (premium > 0) help.add(new Driver("Its prices over the going rate: " + c(premium) + " more than the going price would have taken", 0));
        if (underKey != null && underLoss > 0) hurt.add(new Driver("Under the going price on " + many(f, underKey) + ": " + c(underLoss)
            + " less than the going price would have taken", 0));
        help.sort(Comparator.comparingLong((Driver d) -> -Math.abs(d.v())));
        hurt.sort(Comparator.comparingLong((Driver d) -> -Math.abs(d.v())));
        t.put("help", drivers(help, 7));
        t.put("hurt", drivers(hurt, 7));

        // --- the rest that bears on it, in words: rivals, the walk, its name, the town's mood, its buyers, the work
        List<String> ctx = new ArrayList<>();
        String rivalLine = rivalLine(f, keys, w, seed);
        if (rivalLine != null) ctx.add(rivalLine);
        if (f.walk >= 0) {
            int mine = (int) Math.round(WALK * f.walk / 16.0 * 100), theirs = f.townWalk >= 0 ? (int) Math.round(WALK * f.townWalk / 16.0 * 100) : -1;
            ctx.add(f.walk <= 12 ? "On the square: no walk to speak of for its buyers."
                : "A buyer from the square counts its prices " + mine + "% dearer for the " + f.walk + "-block walk"
                + (theirs >= 0 && !b.town && Math.abs(f.walk - f.townWalk) > 8 ? " (the town's counter: " + theirs + "%)" : "") + ".");
        }
        if (f.rep >= 0) {
            long n = Math.round((f.rep - 0.5) * 100);
            ctx.add(n > 5 ? "Its name for good work is worth " + String.format(Locale.ROOT, "%.1f", n * 0.15) + "% of the going price to a buyer, over the town's counter."
                : n < -5 ? "Its name is weaker than the town counter's: " + String.format(Locale.ROOT, "%.1f", -n * 0.15) + "% of the going price against it with every buyer."
                : "Its name is about the town counter's: neither helps nor hinders.");
        }
        if (f.confidence >= 0) {
            int cf = (int) Math.round(f.confidence), st = (int) Math.round(f.settled);
            ctx.add(cf < st - 3 ? "Folk are holding back: the town's confidence is " + cf + ", under the settled " + st + "."
                : cf > st + 3 ? "Folk are spending freely: the town's confidence is " + cf + ", over the settled " + st + "."
                : "The town's mood is settled (" + cf + "): no help, no hindrance.");
        }
        if (older && w.customers + pw.customers > 0) {
            ctx.add(w.customers + " buyers this week (counted a day at a time), " + pw.customers + " last" + (w.repeats > 0 ? "; " + w.repeats + " had bought before" : "")
                + (f.folk > 0 ? ". " + f.folk + " grown folk in town." : "."));
        }
        long units = 0;
        for (Line l : w.lines.values()) units += l.units;
        int skilled = 0, levels = 0;
        for (Hand h : f.hands) if (h.skill() >= 0) { skilled++; levels += h.skill(); }
        if (skilled > 0) ctx.add((skilled == 1 ? "Its hand is" : "Its " + skilled + " hands are") + " level " + (skilled == 1 ? levels : String.format(Locale.ROOT, "%.1f on average", levels / (double) skilled))
            + " at the trade" + (levels / skilled >= 10 ? ": a skilled house." : levels / skilled <= 2 ? ": still learning it." : "."));
        if (handDays > 0 && units > 0) ctx.add("Each hand-day sold " + String.format(Locale.ROOT, "%.1f", units / (double) handDays) + " pieces and took "
            + c(w.revenue / handDays) + (w.wages > 0 ? ", for " + c(w.wages / handDays) + " of pay" : "") + ".");
        if (upKey != null && upPct >= 5) ctx.add(cap(BizLines.pick(seed + 3, BizLines.INPUT_UP, many(f, upKey), upPct, cc(each(inp, upKey, 0)), cc(each(inp, upKey, 2)))));
        if (downKey != null && downPct <= -5) ctx.add(cap(BizLines.pick(seed + 4, BizLines.INPUT_DOWN, many(f, downKey), -downPct, cc(each(inp, downKey, 0)),
            cc(each(inp, downKey, 2)))));
        if (!f.roomGrow.isEmpty()) ctx.add(f.roomGrow);                      // [biggrow] room to grow
        t.put("ctx", ctx);

        // --- trend and outlook
        List<Node> chart = new ArrayList<>();
        for (long d = today - 13; d <= today; d++) {
            Day one = byDay.get(d);
            long rev = one == null ? 0 : one.revenue, net = one == null ? 0 : one.net();
            chart.add(new Node().with("d", d + 1).with("rev", rev).with("net", net).with("cost", rev - net));
        }
        t.put("chart", chart);
        long perDay = w.net() / days;
        long cashDays = perDay < 0 ? (Math.max(0, f.till) + Math.max(0, f.credit)) / -perDay : -1;
        List<String> ow = new ArrayList<>();
        if (older && (pw.revenue > 0 || pw.net() != 0)) {
            ow.add("Against last week: takings " + signed(w.revenue - pw.revenue) + (pw.revenue > 0 ? " (" + signedPct(w.revenue, pw.revenue) + ")" : "")
                + ", profit " + signed(w.net() - pw.net()) + ".");
        }
        if (w.revenue > 0 || w.net() != 0) ow.add("If this week's trade carries on, next week " + (perDay >= 0 ? "makes about " + c(perDay * 7) : "loses about " + c(-perDay * 7)) + ".");
        if (cashDays >= 0) ow.add("At this rate its till" + (f.credit > 0 ? " and its credit at the stores last" : " lasts") + " about " + cashDays + (cashDays == 1 ? " day." : " days."));
        t.put("out", new Node().with("next", perDay * 7).with("cash", cashDays).with("words", ow));

        // --- the verdicts, the most telling first
        List<String> v = new ArrayList<>();
        v.add(bottomLine(b, w, gross, fixed, need, sold, f, newHand, seed));
        String carry = carryLine(sold, w, gross, f, seed);
        if (carry != null) v.add(carry);
        if (missKey != null && missMost >= 2) {
            Line ml = w.lines.get(missKey);
            double pr = ml != null && ml.units > 0 ? ml.revenue / 100.0 / ml.units : f.wares.containsKey(missKey) ? f.wares.get(missKey).asks() : 0;
            v.add(BizLines.pick(seed + 1, BizLines.MISSED, many(f, missKey), missMost, c(Math.round(missMost * pr * 100))));
        } else if (!f.roomWhy.isEmpty() && f.roomTurned >= 5) v.add(f.roomWhy + ".");   // [biggrow] the premises hold it back
        else if (!f.roomIdle.isEmpty()) v.add(f.roomIdle + ".");
        else if (rivalLine != null) v.add(rivalLine);
        else if (upKey != null && upPct >= 10) v.add(cap(BizLines.pick(seed + 3, BizLines.INPUT_UP, many(f, upKey), upPct, cc(each(inp, upKey, 0)), cc(each(inp, upKey, 2)))));
        t.put("v", v.size() > 3 ? v.subList(0, 3) : v);
        return t;
    }

    // ================================================================== its line on the town's list

    /**
     * Its line on the town's list of businesses, from its books alone: its main wares, its margin in the hundred (-1 with
     * no takings), which way its profit went against last week (+1, -1, 0), and a few words why.
     */
    public static Node row(Books b, long today, Function<String, String> names) {
        Day w = b.last(today, 7), pw = b.last(today - 7, 7);
        long seed = b.id.hashCode() * 31L + today;
        List<Map.Entry<String, Line>> sold = sold(w);
        List<String> main = new ArrayList<>();
        for (int i = 0; i < Math.min(2, sold.size()); i++) if (sold.get(i).getValue().revenue > 0) main.add(names.apply(sold.get(i).getKey()));
        long gross = w.revenue - w.cogs, a = w.net(), p = pw.net();
        boolean older = today - b.opened >= 7;
        int trend = !older ? 0 : Math.abs(a - p) < Math.max(100, Math.abs(p) / 20) ? 0 : a > p ? 1 : -1;
        Node r = new Node().with("wares", String.join(", ", main)).with("margin", w.revenue > 0 ? (int) Math.round(gross * 100.0 / w.revenue) : -1)
            .with("gross7", gross).with("trend", trend).with("netPrev", p);
        long missMost = 0;
        String missKey = null;
        for (Map.Entry<String, Line> e : w.lines.entrySet()) if (e.getValue().missed > missMost) { missMost = e.getValue().missed; missKey = e.getKey(); }
        long fixed = w.wages + w.rent + w.other + w.interest;
        double cm = w.revenue > 0 ? (gross - w.losses - w.taxes) / (double) w.revenue : 0;
        String line;
        if (b.mirror && w.revenue == 0 && w.wages == 0) line = "";
        else if (w.revenue <= 0) line = BizLines.pick(seed, BizLines.SHORT_NONE);
        else if (a < 0 && gross > 0 && w.wages > gross) line = BizLines.pick(seed, BizLines.SHORT_WAGES, ratio(w.wages, gross));
        else if (a < 0 && cm > 0 && fixed > 0) line = BizLines.pick(seed, BizLines.SHORT_THIN, (int) Math.min(99, Math.round(w.revenue * cm * 100.0 / fixed)));
        else if (missKey != null && missMost >= 3) line = BizLines.pick(seed, BizLines.SHORT_MISSED, plainPlural(names.apply(missKey)), missMost);
        else if (!sold.isEmpty() && sold.get(0).getValue().revenue * 100 / w.revenue >= 40) {
            String n = names.apply(sold.get(0).getKey());
            line = BizLines.pick(seed, BizLines.SHORT_CARRIES, n, (int) (sold.get(0).getValue().revenue * 100 / w.revenue), plainPlural(n));
        } else line = BizLines.pick(seed, BizLines.SHORT_STEADY, c(Math.max(0, a) / daysOpen(b, today)));
        return r.with("line", line);
    }

    // ================================================================== the arithmetic, on its own

    /** The takings that cover {@code fixed} at a contribution of {@code cm} of each sale; -1 when none can (cm nought or less). */
    static long breakEven(long fixed, double cm) {
        if (fixed <= 0) return 0;
        return cm > 0.0001 ? Math.round(fixed / cm) : -1;
    }

    /**
     * What changed in its takings since last week, ware by ware: {volume, price, input, index of the ware that moved
     * most in volume (in {@link #both}) or -1}. Volume is the change in units at last week's price; price the change in
     * price on this week's units; input the change in what a piece cost it on this week's units (a ware new this week
     * or gone: at its own week's price). Volume and price come to the change in takings.
     */
    static long[] changes(Day w, Day pw) {
        long volume = 0, price = 0, input = 0, most = 0;
        int i = 0, at = -1;
        for (String k : both(w, pw)) {
            Line a = w.lines.getOrDefault(k, new Line()), p = pw.lines.getOrDefault(k, new Line());
            double p0 = p.units > 0 ? p.revenue / (double) p.units : a.units > 0 ? a.revenue / (double) a.units : 0;
            double p1 = a.units > 0 ? a.revenue / (double) a.units : p0;
            double c0 = p.units > 0 ? p.cogs / (double) p.units : a.units > 0 ? a.cogs / (double) a.units : 0;
            double c1 = a.units > 0 ? a.cogs / (double) a.units : c0;
            long v = Math.round((a.units - p.units) * p0);
            volume += v;
            price += Math.round((p1 - p0) * a.units);
            input += Math.round((c1 - c0) * a.units);
            if (Math.abs(v) > Math.abs(most)) { most = v; at = i; }
            i++;
        }
        return new long[]{ volume, price, input, at };
    }

    static Set<String> both(Day w, Day pw) {
        Set<String> s = new LinkedHashSet<>(w.lines.keySet());
        s.addAll(pw.lines.keySet());
        return s;
    }

    // ================================================================== pieces

    record Driver(String n, long v) {}

    static List<Node> drivers(List<Driver> list, int most) {
        List<Node> out = new ArrayList<>();
        for (int i = 0; i < Math.min(most, list.size()); i++) out.add(new Node().with("n", list.get(i).n()).with("v", list.get(i).v()));
        return out;
    }

    static int daysOpen(Books b, long today) {
        return (int) Math.max(1, Math.min(7, today - b.opened + 1));
    }

    static List<Map.Entry<String, Line>> sold(Day w) {
        List<Map.Entry<String, Line>> sold = new ArrayList<>();
        for (Map.Entry<String, Line> e : w.lines.entrySet()) if (e.getValue().revenue != 0) sold.add(e);
        sold.sort((a, c) -> Long.compare(c.getValue().revenue, a.getValue().revenue));
        return sold;
    }

    static long[] sums(Day d, int days) {
        long units = 0;
        for (Line l : d.lines.values()) units += l.units;
        return new long[]{ d.revenue, d.cogs, d.wages, d.rent, d.other, d.taxes, d.losses, d.interest, d.net(), units, d.trans, d.customers, days };
    }

    static Node share(String n, String k, long rev, long gross, long units) {
        return new Node().with("n", n).with("k", k).with("rev", rev).with("gross", gross).with("u", units);
    }

    static Node fee(String head, String what, long p, String why) {
        return new Node().with("h", head).with("n", what).with("v", p).with("w", why);
    }

    /** Its days of the week over four weeks, its sales by the clock, market days against the rest; and in words. */
    static Node when(Books b, Facts f, Day month, long today) {
        long[] dowTake = new long[7], dowN = new long[7];
        long mkt = 0, mktDays = 0, other = 0, otherDays = 0;
        for (Day d : b.days) {
            if (today - d.day >= 28 || d.day > today || d.day < b.opened) continue;
            int k = f.dow.applyAsInt(d.day);
            dowTake[k] += d.revenue;
            dowN[k]++;
            if (f.marketDay.test(d.day)) { mkt += d.revenue; mktDays++; } else { other += d.revenue; otherDays++; }
        }
        long[] dowAvg = new long[7];
        for (int i = 0; i < 7; i++) dowAvg[i] = dowN[i] == 0 ? 0 : dowTake[i] / dowN[i];
        List<String> words = new ArrayList<>();
        int bestDow = -1, n = 0;
        long all = 0;
        for (int i = 0; i < 7; i++) {
            if (dowAvg[i] > 0 && (bestDow < 0 || dowAvg[i] > dowAvg[bestDow])) bestDow = i;
            if (dowN[i] > 0) { all += dowAvg[i]; n++; }
        }
        if (bestDow >= 0) {
            long mean = n == 0 ? 0 : all / n;
            words.add(n > 1 && dowAvg[bestDow] * 10 < mean * 11 ? "Much the same takings every day of the week: about " + c(mean) + "."
                : "Its best day is " + f.dayNames[bestDow] + ": " + c(dowAvg[bestDow]) + " on average" + (mean > 0 && n > 1 ? ", against " + c(mean)
                + " a day across the week" : "") + ".");
        }
        int[] hrs = month.hours;
        int bestHour = -1, sales = 0;
        for (int i = 0; i < 24; i++) {
            sales += hrs[i];
            int two = hrs[i] + hrs[(i + 1) % 24];
            if (two > 0 && (bestHour < 0 || two > hrs[bestHour] + hrs[(bestHour + 1) % 24])) bestHour = i;
        }
        if (bestHour >= 0 && sales >= 4) {
            int two = hrs[bestHour] + hrs[(bestHour + 1) % 24];
            words.add("Busiest " + bestHour + ":00 to " + ((bestHour + 2) % 24) + ":00, with " + pct(two, sales) + "% of its sales.");
        }
        if (mktDays > 0 && otherDays > 0 && mkt + other > 0) {
            long a = mkt / mktDays, o = other / otherDays;
            words.add(Math.abs(a - o) * 20 <= o ? "Market days take about what the others do (" + c(a) + " a day)."
                : "Market days take " + c(a) + " a day against " + c(o) + " on the others" + (o > 0 ? " (" + signedPct(a, o) + ")" : "") + ".");
        }
        return new Node().with("dow", dowAvg).with("names", List.of(f.dayNames)).with("hours", hrs.clone()).with("words", words);
    }

    /** What a cost is for, in a few words. */
    static String forWhat(String what, Facts f) {
        return switch (what) {
            case "rent to the town for its premises" -> "the town owns the building" + (f.premises.isEmpty() ? "" : ": " + f.premises)
                + (f.rentDay > 0 ? ", " + c(f.rentDay) + " a day" : "");
            case "rent to its landlord" -> "a player holds the title to its premises: the rent goes to them";
            case "lights" -> "a torch each evening out of the town's stores";
            case "repairs" -> "a tenth of its rent to the town's builders, for upkeep";
            case "market toll" -> "the town's toll on takings at the counter" + (f.tollPct > 0 ? ", " + f.tollPct + "%" : "");
            case "sales tax" -> "the council's tax on each sale, inside the price";
            case "luxury tax" -> "the council's extra tax on luxuries";
            case "trade licence" -> "the council's weekly licence to trade";
            case "profits tax" -> "the council's share of the week's profit, paid as it is earned";
            case "business rates" -> "so much a week for its premises, profit or none";
            case "stale stock" -> "fresh food held past what it sells, written off at cost";
            case "fire: stock spoilt" -> "stock spoilt by fire and water";
            case "fire: repairs" -> "three days' rent to the builders after a fire";
            case "wear on its tools" -> "its tools and kit worn off day by day";
            case "an advert on the board" -> "its notice on the town's board";
            case "an advert in the paper" -> "its notice in the town's paper";
            case "claims it paid out" -> "insurance claims it met";
            case "its stall's fee" -> "its pitch at the market";
            case "kit lost or sold under its book value" -> "kit gone for less than it stood in the books";
            case "on its credit at the stores" -> "the stores' interest on what it owes past a week";
            case "wage" -> "its keeper's wage";
            default -> what.startsWith("on its loan") ? "the lender's interest, a week's rate a day at a time" : "";
        };
    }

    /** The bottom line in a sentence, its main cause named. */
    static String bottomLine(Books b, Day w, long gross, long fixed, long need, List<Map.Entry<String, Line>> sold, Facts f, String newHand, long seed) {
        int days = daysOpen(b, f.today);
        long net = w.net(), perDay = net / days;
        if (w.revenue <= 0) return BizLines.pick(seed, BizLines.NO_TRADE, c(w.revenue - net));
        if (Math.abs(net) < Math.max(50, w.revenue / 50)) return BizLines.pick(seed, BizLines.EVEN, c(net), c(w.revenue));
        if (net > 0) return BizLines.pick(seed, BizLines.PROFIT, c(perDay), many(f, bestGrossKey(sold)), c(net));
        // a loss: a ware sold under cost, the wages over the margin, one cost out of all proportion, or too little trade
        Map.Entry<String, Line> under = null;
        for (Map.Entry<String, Line> e : sold) {
            Line l = e.getValue();
            if (l.units > 0 && l.cogs > l.revenue && (under == null || l.cogs - l.revenue > under.getValue().cogs - under.getValue().revenue)) under = e;
        }
        if (under != null && under.getValue().cogs - under.getValue().revenue > -net / 3) {
            Line l = under.getValue();
            return BizLines.pick(seed, BizLines.LOSS_UNDER, c(-perDay), name(f, under.getKey()), cc(l.cogs / 100.0 / l.units), cc(l.revenue / 100.0 / l.units));
        }
        if (gross > 0 && w.wages > gross) return BizLines.pick(seed, BizLines.LOSS_WAGES, c(-perDay), ratio(w.wages, gross), newHand != null ? " since " + newHand + " was taken on" : "");
        long[] costs = { w.rent, w.other, w.taxes, w.losses, w.interest };
        String[] costNames = { "the rent", "running costs", "taxes and fees", "losses", "interest" };
        int big = 0;
        for (int i = 1; i < costs.length; i++) if (costs[i] > costs[big]) big = i;
        if (costs[big] * 100 / w.revenue >= 25) return BizLines.pick(seed, BizLines.LOSS_COST, c(-perDay), costNames[big], (int) (costs[big] * 100 / w.revenue));
        long target = need > 0 ? need : fixed;
        return BizLines.pick(seed, BizLines.LOSS_THIN, c(-perDay), c(w.revenue), c(target), c(target - w.revenue));
    }

    static String bestGrossKey(List<Map.Entry<String, Line>> sold) {
        String best = sold.isEmpty() ? "its trade" : sold.get(0).getKey();
        long most = Long.MIN_VALUE;
        for (Map.Entry<String, Line> e : sold) {
            long g = e.getValue().revenue - e.getValue().cogs;
            if (g > most) { most = g; best = e.getKey(); }
        }
        return best;
    }

    /** Which ware carries it, or the one that earns far more of the margin than of the takings, or that none does. */
    static String carryLine(List<Map.Entry<String, Line>> sold, Day w, long gross, Facts f, long seed) {
        if (sold.isEmpty() || w.revenue <= 0) return null;
        Line top = sold.get(0).getValue();
        int share = (int) (top.revenue * 100 / w.revenue);
        String n = name(f, sold.get(0).getKey());
        int m = top.revenue > 0 ? (int) Math.round((top.revenue - top.cogs) * 100.0 / top.revenue) : 0;
        if (share >= 95) return BizLines.pick(seed + 2, BizLines.SOLE, many(f, sold.get(0).getKey()), m, c(top.revenue));
        if (share >= 40) return BizLines.pick(seed + 2, BizLines.CARRIES, n, share, m, many(f, sold.get(0).getKey()));
        if (gross > 0) {
            for (Map.Entry<String, Line> e : sold) {
                Line l = e.getValue();
                int ts = (int) (l.revenue * 100 / w.revenue), gs = (int) ((l.revenue - l.cogs) * 100 / gross);
                if (gs >= 20 && gs >= ts * 3 / 2 + 5) return BizLines.pick(seed + 2, BizLines.EARNER, name(f, e.getKey()), ts, gs);
            }
        }
        if (sold.size() >= 2) {
            int both = (int) ((top.revenue + sold.get(1).getValue().revenue) * 100 / w.revenue);
            return BizLines.pick(seed + 2, BizLines.SPREAD, n, many(f, sold.get(1).getKey()), both);
        }
        return null;
    }

    /** The cheapest rival under its price on the ware that matters most to it, in a sentence; null if none undercuts it. */
    static String rivalLine(Facts f, Set<String> keys, Day w, long seed) {
        String best = null;
        long weight = 0;
        for (String k : keys) {
            Ware mk = f.wares.get(k);
            Line l = w.lines.get(k);
            if (mk == null || mk.rivals().isEmpty()) continue;
            double ours = l != null && l.units > 0 ? l.revenue / 100.0 / l.units : mk.asks();
            Rival r = mk.rivals().get(0);
            if (ours <= 0 || r.price() >= ours * 0.97) continue;
            long wt = (l == null ? 1 : l.revenue + 1) * 1000 + Math.round((ours - r.price()) * 100);
            if (wt > weight) {
                weight = wt;
                best = BizLines.pick(seed + 5, BizLines.RIVAL, r.name(), many(f, k), cc(r.price()), (int) Math.round((1 - r.price() / ours) * 100), cc(ours));
            }
        }
        return best;
    }

    static String breakEvenWords(long rev, long fixed, double cm, long need, int days) {
        if (fixed <= 0) return "No fixed costs this week: every sale over its stock is profit.";
        if (rev <= 0) return "Its fixed costs came to " + c(fixed) + "; with nothing sold there is no margin to reckon the takings that would cover them.";
        if (need < 0) return "Its fixed costs came to " + c(fixed) + ", and its goods cost as much as they sold for: at these prices no amount of trade breaks even.";
        String s = "Fixed costs (wages, rent, running, interest, rates) came to " + c(fixed) + ". It keeps " + Math.round(cm * 100) + "% of each sale after its stock "
            + "and the toll, so it needs " + c(need) + " of takings" + (days < 7 ? " for these " + days + " days" : " a week") + " to break even. ";
        return s + (rev >= need ? "It took " + c(rev) + ": " + Math.round((rev - need) * 100.0 / rev) + "% clear of it (its margin of safety)."
            : "It took " + c(rev) + ", " + c(need - rev) + " short: " + Math.round(rev * 100.0 / need) + "% of break-even.");
    }

    /** An input's price a piece (coin), this week ({@code at} 0) or the week before (2). */
    static double each(Map<String, long[]> inp, String k, int at) {
        long[] a = inp.get(k);
        return a == null || a[at] <= 0 ? 0 : a[at + 1] / 100.0 / a[at];
    }

    static String name(Facts f, String key) {
        String n = f.names.apply(key);
        return n == null || n.isEmpty() ? key : n;
    }

    /** A key made a name without the game's words: "minecraft:baked_potato" to "Baked potato", "fee/lesson" to "Lesson". */
    static String plainName(String key) {
        int at = Math.max(key.indexOf('/'), key.indexOf(':'));
        String k = key.substring(at + 1).replace('_', ' ');
        return k.isEmpty() ? key : Character.toUpperCase(k.charAt(0)) + k.substring(1);
    }

    // ------------------------------------------------------------------ numbers in words

    /** Pennies as coin: "15.00c". */
    static String c(long p) {
        return String.format(Locale.ROOT, "%,.2fc", p / 100.0);
    }

    static String cc(double coins) {
        return String.format(Locale.ROOT, "%,.2fc", coins);
    }

    static String c2(double coins) {
        return String.format(Locale.ROOT, "%.2fc", coins);
    }

    static String signed(long p) {
        return (p > 0 ? "+" : p < 0 ? "−" : "") + c(Math.abs(p));
    }

    static int pct(long part, long whole) {
        return whole == 0 ? 0 : (int) Math.round(part * 100.0 / whole);
    }

    /** A cost as a share of the takings: "9% of takings", "under 1% of takings", "4.2\u00D7 its takings". */
    static String ofTakings(long part, long whole) {
        int p = pct(part, whole);
        if (p >= 200) return String.format(Locale.ROOT, "%.1f\u00D7 its takings", part / (double) whole);
        return (p == 0 && part > 0 ? "under 1%" : p + "%") + " of takings";
    }

    /** The many of a ware in a sentence: "bread", "cookies". */
    static String many(Facts f, String key) {
        String n = f.plurals.apply(key);
        return n == null || n.isEmpty() ? name(f, key).toLowerCase(Locale.ROOT) : n;
    }

    /** A plural made without the game's words: "cookie" to "cookies", "bread" kept, "glass" kept. */
    static String plainPlural(String key) {
        String n = (key.contains(":") || key.contains("/") ? plainName(key) : key).toLowerCase(Locale.ROOT);
        if (n.endsWith("s") || n.endsWith("bread") || n.endsWith("wheat") || n.endsWith("fish") || n.endsWith("meat") || n.endsWith("stew") || n.endsWith("soup")) return n;
        if (n.endsWith("y") && n.length() > 2 && "aeiou".indexOf(n.charAt(n.length() - 2)) < 0) return n.substring(0, n.length() - 1) + "ies";
        if (n.endsWith("ch") || n.endsWith("sh") || n.endsWith("x")) return n + "es";
        return n + "s";
    }

    static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String signedPct(long now, long was) {
        if (was == 0) return "new";
        long p = Math.round((now - was) * 100.0 / was);
        return (p > 0 ? "+" : p < 0 ? "−" : "") + Math.abs(p) + "%";
    }

    static String ratio(long a, long b) {
        return b == 0 ? "-" : String.format(Locale.ROOT, "%.1f", a / (double) b);
    }
}
