package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * [biz7] A business's "How it earns" page, for its books (BusinessBooks.books, client BusinessScreen) and the town's list:
 * its books copied plain (books), the facts from beyond them gathered from the world (facts: what a ware goes for in the
 * town today, its own price and its rivals', the walk to its door, its name, the town's mood, its hands, whether the town
 * keeps coin at all), the page worked out (BizMath.reckon) and made a tag; and the page in words (the command's text, the
 * screens' dump). Reckoned when the books are opened, a few milliseconds: never on the tick.
 */
public final class BizReckon {

    private BizReckon() {}

    /** Days of its books the page reads: four weeks (its days of the week), fourteen days (the chart, a hand taken on). */
    static final int DAYS = 28;

    // ================================================================== the page

    /** The page for its books. */
    public static CompoundTag page(ServerLevel level, UUID village, Business b) {
        return tag(BizMath.reckon(books(b, Businesses.today(level)), facts(level, village, b)));
    }

    /** Its line on the town's list: its main wares, margin, trend and why, from its books alone. */
    public static CompoundTag row(Business b, long today, Function<String, String> names) {
        return tag(BizMath.row(books(b, today), today, names));
    }

    /** Its books, as much as the page reads, copied plain: four weeks of days, its stock, a fortnight's orders. */
    static BizMath.Books books(Business b, long today) {
        BizMath.Books o = new BizMath.Books();
        o.id = b.id;
        o.name = b.name;
        o.opened = b.opened;
        o.town = b.town();
        o.mirror = b.mirror();
        for (Business.Day d : b.days) {
            if (today - d.day >= DAYS || d.day > today) continue;
            BizMath.Day x = new BizMath.Day();
            x.day = d.day;
            x.revenue = d.revenue; x.cogs = d.cogs; x.wages = d.wages; x.rent = d.rent; x.other = d.other; x.taxes = d.taxes; x.losses = d.losses;
            x.interest = d.interest; x.trans = d.trans; x.customers = d.customers; x.repeats = d.repeats;
            System.arraycopy(d.hours, 0, x.hours, 0, 24);
            System.arraycopy(d.from, 0, x.from, 0, Math.min(d.from.length, x.from.length));
            x.spent.putAll(d.spent);
            x.staffPay.putAll(d.staffPay);
            x.staffNames.putAll(d.staffNames);
            for (Map.Entry<String, Business.Line> e : d.lines.entrySet()) {
                Business.Line l = e.getValue();
                BizMath.Line y = x.line(e.getKey());
                y.units = l.units; y.revenue = l.revenue; y.cogs = l.cogs; y.used = l.used; y.made = l.made; y.in = l.in; y.missed = l.missed;
                if (l.by != null) System.arraycopy(l.by, 0, y.by, 0, Math.min(l.by.length, y.by.length));
            }
            o.days.add(x);
        }
        for (Map.Entry<String, Business.Lot> e : b.stock.entrySet()) if (e.getValue().qty > 0) o.stock.put(e.getKey(), new BizMath.Lot(e.getValue().qty, e.getValue().cost));
        for (Business.Order r : b.orders) if (today - r.day() < 14) o.orders.add(new BizMath.Order(r.day(), r.supplier(), r.item(), r.qty(), r.total()));
        o.dropped.addAll(b.dropped);
        return o;
    }

    /** A page's node as a tag, for the wire. */
    static CompoundTag tag(BizMath.Node n) {
        CompoundTag t = new CompoundTag();
        for (Map.Entry<String, Object> e : n.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (v instanceof Integer i) t.putInt(k, i);
            else if (v instanceof Long l) t.putLong(k, l);
            else if (v instanceof Double d) t.putDouble(k, d);
            else if (v instanceof Boolean x) t.putBoolean(k, x);
            else if (v instanceof String s) t.putString(k, s);
            else if (v instanceof long[] a) t.putLongArray(k, a);
            else if (v instanceof int[] a) t.putIntArray(k, a);
            else if (v instanceof BizMath.Node m) t.put(k, tag(m));
            else if (v instanceof List<?> list) {
                ListTag lt = new ListTag();
                for (Object x : list) {
                    if (x instanceof BizMath.Node m) lt.add(tag(m));
                    else if (x != null) lt.add(StringTag.valueOf(x.toString()));
                }
                t.put(k, lt);
            }
        }
        return t;
    }

    // ================================================================== in words

    /** The page in words (the command's text, the screens' dump): the verdicts, where the money comes from, why, the rest. */
    public static String words(String name, CompoundTag e) {
        StringBuilder sb = new StringBuilder();
        sb.append("HOW IT EARNS: ").append(name).append('\n');
        if (e.contains("note")) return sb.append(e.getString("note")).append('\n').toString();
        for (Tag x : e.getList("v", Tag.TAG_STRING)) sb.append("  * ").append(x.getAsString()).append('\n');
        long[] wk = e.getLongArray("wk");
        if (wk.length >= 13) {
            sb.append("\nThe week (").append(wk[12]).append(wk[12] == 1 ? " day" : " days").append("): took ").append(BizMath.c(wk[0])).append(", stock ").append(BizMath.c(wk[1]))
                .append(", gross margin ").append(BizMath.c(wk[0] - wk[1])).append(", wages ").append(BizMath.c(wk[2])).append(", rent ").append(BizMath.c(wk[3])).append(", running ")
                .append(BizMath.c(wk[4])).append(", taxes ").append(BizMath.c(wk[5])).append(", losses ").append(BizMath.c(wk[6])).append(", interest ").append(BizMath.c(wk[7])).append(": net ")
                .append(BizMath.c(wk[8])).append('\n');
        }
        long rev = wk.length > 0 ? wk[0] : 0;
        sb.append("\nWHERE THE MONEY COMES FROM\n  By ware:\n");
        for (Tag x : e.getList("top", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append(String.format(Locale.ROOT, "    %-26s %10s  %3d%% of takings  %10s margin  %3s of margin%n", r.getString("n"), BizMath.c(r.getLong("rev")),
                BizMath.pct(r.getLong("rev"), rev), BizMath.c(r.getLong("gross")), wk.length > 1 && wk[0] - wk[1] > 0 ? BizMath.pct(r.getLong("gross"), wk[0] - wk[1]) + "%" : "-"));
        }
        sb.append("  By who paid:\n");
        for (Tag x : e.getList("from", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append(String.format(Locale.ROOT, "    %-26s %10s  %3d%%%n", r.getString("n"), BizMath.c(r.getLong("v")), BizMath.pct(r.getLong("v"), rev)));
        }
        CompoundTag when = e.getCompound("when");
        for (Tag x : when.getList("words", Tag.TAG_STRING)) sb.append("  ").append(x.getAsString()).append('\n');
        sb.append("\nWHAT IT SELLS (this week)\n");
        sb.append(String.format(Locale.ROOT, "    %-18s %5s %6s %8s %8s %8s %8s %5s %6s %5s %6s%n", "Ware", "Sold", "/day", "Price", "Going", "Cost", "Margin", "M%",
            "Left", "Days", "Missed"));
        for (Tag x : e.getList("wares", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            double avg = r.getDouble("avg"), cost = r.getDouble("cost");
            sb.append(String.format(Locale.ROOT, "    %-18s %5d %6.1f %8s %8s %8s %8s %5s %6d %5s %6d %s%n", clip(r.getString("n"), 18), r.getLong("u"), r.getDouble("pd"),
                avg > 0 ? BizMath.cc(avg) : "-", r.contains("going") ? BizMath.cc(r.getDouble("going")) : "-", cost > 0 ? BizMath.cc(cost) : "-", avg > 0 ? BizMath.cc(avg - cost) : "-",
                r.getLong("rev") > 0 ? BizMath.pct(r.getLong("rev") - r.getLong("cogs"), r.getLong("rev")) + "%" : "-", r.getLong("left"),
                r.getDouble("dl") >= 0 ? String.format(Locale.ROOT, "%.1f", r.getDouble("dl")) : "-", r.getLong("miss"),
                r.getString("flag").isEmpty() ? "" : "[" + r.getString("flag") + "]"));
        }
        sb.append("\nWHY\n  What's helping:\n");
        for (Tag x : e.getList("help", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append("    + ").append(r.getLong("v") != 0 ? String.format(Locale.ROOT, "%10s  ", BizMath.signed(r.getLong("v"))) : "            ").append(r.getString("n")).append('\n');
        }
        sb.append("  What's hurting:\n");
        for (Tag x : e.getList("hurt", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append("    - ").append(r.getLong("v") != 0 ? String.format(Locale.ROOT, "%10s  ", BizMath.signed(r.getLong("v"))) : "            ").append(r.getString("n")).append('\n');
        }
        for (Tag x : e.getList("ctx", Tag.TAG_STRING)) sb.append("  ").append(x.getAsString()).append('\n');
        sb.append("\nTREND\n");
        CompoundTag out = e.getCompound("out");
        for (Tag x : out.getList("words", Tag.TAG_STRING)) sb.append("  ").append(x.getAsString()).append('\n');
        sb.append("  14 days (takings / costs / profit):\n");
        for (Tag x : e.getList("chart", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            if (r.getLong("rev") == 0 && r.getLong("cost") == 0) continue;
            sb.append(String.format(Locale.ROOT, "    day %3d  %9s  %9s  %9s%n", r.getLong("d"), BizMath.c(r.getLong("rev")), BizMath.c(r.getLong("cost")), BizMath.c(r.getLong("net"))));
        }
        sb.append("\nBREAK-EVEN\n  ").append(e.getCompound("be").getString("words")).append('\n');
        return sb.toString();
    }

    /** The Costs tab in words: the hands, the suppliers, the inputs, the fees. */
    public static String costWords(CompoundTag e) {
        StringBuilder sb = new StringBuilder("COSTS\n  The hands:\n");
        for (Tag x : e.getList("hands", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append(String.format(Locale.ROOT, "    %-16s %-10s %3dc/day  paid %9s  %d days, %d hours  %3d%% of the work  ~%9s of takings, %d pieces%s%n",
                clip(r.getString("n"), 16), clip(r.getString("job"), 10), r.getInt("wage"), BizMath.c(r.getLong("pay")), r.getLong("days"), r.getLong("hrs"),
                Math.round(r.getDouble("share") * 100), BizMath.c(r.getLong("take")), r.getLong("out"),
                (r.getInt("skill") >= 0 ? "  level " + r.getInt("skill") : "") + (r.getLong("hired") >= 0 ? "  (taken on day " + (r.getLong("hired") + 1) + ")" : "")
                    + (r.getBoolean("short") ? " (short time)" : "")
                    + (r.getBoolean("now") ? "" : " (gone)")));
        }
        sb.append("  Bought from:\n");
        for (Tag x : e.getList("sup", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append(String.format(Locale.ROOT, "    %-24s %9s  %d pieces: %s%n", clip(r.getString("n"), 24), BizMath.c(r.getLong("total")), r.getLong("qty"), r.getString("items")));
        }
        sb.append("  Its inputs a piece:\n");
        for (Tag x : e.getList("inp", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append(String.format(Locale.ROOT, "    %-18s now %7s  %s%n", clip(r.getString("n"), 18), BizMath.cc(r.getDouble("now")),
                r.getDouble("was") > 0 ? "was " + BizMath.cc(r.getDouble("was")) + " (" + (r.getInt("pct") >= 0 ? "+" : "") + r.getInt("pct") + "%)" : "(new this week)"));
        }
        sb.append("  Rent, taxes and fees:\n");
        for (Tag x : e.getList("fees", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            sb.append(String.format(Locale.ROOT, "    %-14s %-34s %9s  %s%n", r.getString("h"), clip(r.getString("n"), 34), BizMath.c(r.getLong("v")), r.getString("w")));
        }
        return sb.toString();
    }

    // ================================================================== the world's facts

    /** The facts beyond its books, from the world: prices, rivals, the walk, its name, the mood, its hands. */
    public static BizMath.Facts facts(ServerLevel level, UUID village, Business b) {
        BizMath.Facts f = new BizMath.Facts();
        long today = Businesses.today(level);
        f.today = today;
        f.names = BizReckon::wareName;
        f.plurals = k -> k.startsWith("service/") || k.startsWith("fee/") ? BizMath.plainPlural(k) : Stockroom.plural(k);
        Map<String, Business.Lot> held = BizData.stockOf(level, village, b);   // a player's shop: its shelves
        f.stock = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Business.Lot> e : held.entrySet()) if (e.getValue().qty > 0) f.stock.put(e.getKey(), new BizMath.Lot(e.getValue().qty, e.getValue().cost));
        f.dow = Calendar::dow;
        f.dayNames = new String[7];
        for (int i = 0; i < 7; i++) f.dayNames[i] = Calendar.Day.values()[i].shortWord;
        f.marketDay = d -> Market.marketDay(village, d);
        if (EconomyEra.moneyless(village)) {
            EconomyEra.Stage s = EconomyEra.stage(village);
            f.era = "No coin changes hands in " + Villages.name(village) + " yet (" + s.words + ": " + s.what + "). What its hands make goes to the town's "
                + "stores and out again by need, so there are no takings, wages or profit to read. Its books open when the town takes up coin.";
            return f;
        }
        if (EconomyEra.collective(village)) {
            f.era = Villages.name(village) + " keeps its stores in common (the collective: rations and work points, the council's plan). Its hands work "
                + "for points, not wages, and what they make is the town's, so there is no till, margin or profit to read.";
            return f;
        }
        Villages.Village v = Villages.get(village);
        BlockPos centre = v == null ? null : v.centre();
        // its wares: what they go for, its own price, and who else sells them
        Business.Day w = b.last(today, 7), pw = b.last(today - 7, 7);
        Set<String> keys = new LinkedHashSet<>(w.lines.keySet());
        keys.addAll(pw.lines.keySet());
        keys.addAll(f.stock.keySet());
        boolean firm = Enterprise.isFirm(b);
        List<Business> firms = Enterprise.open(village);
        int n = 0;
        for (String k : keys) {
            if (k.startsWith("service/") || k.startsWith("fee/") || ++n > 40) continue;
            ItemStack one = Stockroom.sampleOf(k);
            if (one.isEmpty()) continue;
            double going = Market.askEach(level, village, one), town = Purchases.priceEach(level, village, one, null);
            double asks = firm ? Sellers.priceOf(level, village, b, one) : town;
            List<BizMath.Rival> rivals = new ArrayList<>();
            for (Business o : firms) {
                if (o == b || !o.open) continue;
                Business.Lot lot = o.stock.get(k);
                if (lot == null || lot.qty <= 0) continue;
                int walk = o.at == null || centre == null ? -1 : (int) Math.round(Math.sqrt(o.at.distSqr(centre)));
                rivals.add(new BizMath.Rival(o.name, Sellers.priceOf(level, village, o, one), walk));
            }
            if (firm && v != null && Market.stock(level, village, Stockroom.matcher(k)) > 0) {
                int walk = centre == null ? -1 : (int) Math.round(Math.sqrt(Sellers.counter(level, v).distSqr(centre)));
                rivals.add(new BizMath.Rival("The town's counter", town, walk));
            }
            rivals.sort(Comparator.comparingDouble(BizMath.Rival::price));
            f.wares.put(k, new BizMath.Ware(going, town, asks, PriceIndex.trend(village, one), PriceIndex.hint(village, one), rivals));
        }
        // its hands
        boolean shop = b.id.startsWith("shop:");
        if (!shop) {
            for (VillageFolkEntity h : BizData.handsOf(village, b)) {
                f.hands.add(new BizMath.Hand(h.getUUID(), h.displayNameCap(), JobWorth.postOf(h).noun(), Wealth.wage(h), b.shortTime.contains(h.getUUID()),
                    h.tradeLevel(h.stationTask())));
            }
        } else {
            for (PlayerShops.Shop s : PlayerShops.all(village)) {
                if (!b.id.equals("shop:" + s.key()) || s.keeper == null) continue;
                f.hands.add(new BizMath.Hand(s.keeper, s.keeperName, "keeper", 0, false, -1));
            }
        }
        f.rentDay = b.town() || b.mirror() ? 0 : Businesses.rent(village, b);
        f.premises = BigPremises.premisesWords(village, b);                   // [biggrow] "large premises", "medium premises"
        BigPremises.facts(level, village, b, f);                               // [biggrow] turned away, the idle room, room to grow
        if (b.at != null && centre != null) f.walk = (int) Math.round(Math.sqrt(b.at.distSqr(centre)));
        if (v != null && centre != null) f.townWalk = (int) Math.round(Math.sqrt(Sellers.counter(level, v).distSqr(centre)));
        f.rep = firm ? Sellers.reputation(village, b) : -1;
        f.confidence = Confidence.town(village);
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity x && !x.isBaby()) f.folk++;
        f.tollPct = TaxBook.tollPercent(village);
        Business.Hours h = b.hours();
        f.openHours = Math.max(1, h.close() - h.open());
        f.till = b.till;
        f.credit = b.town() || b.mirror() ? 0 : Math.max(0, Businesses.creditLimit(b, today) - Math.max(0, -b.account));
        return f;
    }


    /** A ware's name in the books: a service, a fee by its unit, else the item's. */
    static String wareName(String key) {
        if (key.startsWith("service/")) return "Service (" + key.substring(8) + ")";
        if (key.startsWith("fee/")) return BizMath.plainName(key);
        return Businesses.nameOf(key);
    }



    static String clip(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n - 1) + "\u2026";
    }
}
