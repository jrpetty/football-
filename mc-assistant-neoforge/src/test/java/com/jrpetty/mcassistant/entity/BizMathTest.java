package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [biz7] The "How it earns" reckoning (BizMath) from a fixed set of books: the takings split by ware and by who paid come
 * to the penny of the takings; the anatomy of the week (each ware's margin in, each cost out) comes to its net; the
 * changes since last week split into more sold and dearer; the verdicts name the real cause (a ware that carries it, the
 * wages over the margin since a hand was taken on, a ware sold under cost, sales missed); break-even is its fixed costs
 * over the share of each sale it keeps; a town with no coin gets a note and no numbers.
 */
class BizMathTest {

    static final long TODAY = 40;
    static final UUID ANNA = new UUID(1, 1), BEN = new UUID(2, 2), CAL = new UUID(3, 3);
    static final int FOLK = BizMath.FOLK, PLAYER = BizMath.PLAYER, VISITOR = BizMath.VISITOR;

    /** A day's sale of {@code n} at {@code each} pennies, costing {@code cost} each, paid by {@code who}. */
    static void sell(BizMath.Books b, long day, String key, long n, long each, long cost, int who) {
        BizMath.Day d = b.today(day);
        BizMath.Line l = d.line(key);
        l.units += n;
        l.revenue += n * each;
        l.cogs += n * cost;
        l.by[who] += n * each;
        d.revenue += n * each;
        d.cogs += n * cost;
        d.from[who] += n * each;
        d.trans += n;
    }

    static void pay(BizMath.Books b, long day, UUID who, String name, long p) {
        BizMath.Day d = b.today(day);
        d.wages += p;
        d.staffPay.merge(who, p, Long::sum);
        d.staffNames.put(who, name);
    }

    static void spend(BizMath.Day d, String head, String what, long p) {
        d.spent.merge(head + "|" + what, p, Long::sum);
        switch (head) {
            case "rent" -> d.rent += p;
            case "other" -> d.other += p;
            case "taxes" -> d.taxes += p;
            case "losses" -> d.losses += p;
            default -> d.interest += p;
        }
    }

    /**
     * A bakery a month old: 22 loaves a day at a coin (cost 52 pennies: 48% margin), five cookies at half a coin, a cake on
     * even days for a visitor; its baker on 9 coins a day, more hands from four days ago if asked; rent of 1.20c a day and
     * its repairs; the town's toll of 5%. Last week it sold four loaves a day fewer.
     */
    static BizMath.Books bakery(int hands) {
        BizMath.Books b = new BizMath.Books();
        b.id = "firm:1";
        b.name = "Wren's Bakery";
        b.opened = TODAY - 30;
        for (long d = TODAY - 13; d <= TODAY; d++) {
            boolean thisWeek = d > TODAY - 7;
            sell(b, d, "minecraft:bread", thisWeek ? 20 : 16, 100, 52, FOLK);
            sell(b, d, "minecraft:bread", 2, 100, 52, PLAYER);
            sell(b, d, "minecraft:cookie", 5, 50, 20, FOLK);
            if (d % 2 == 0) sell(b, d, "minecraft:cake", 1, 400, 150, VISITOR);
            pay(b, d, ANNA, "Anna", 900);
            if (hands > 1 && d > TODAY - 5) pay(b, d, BEN, "Ben", 900);
            if (hands > 2 && d > TODAY - 5) pay(b, d, CAL, "Cal", 900);
            BizMath.Day day = b.today(d);
            spend(day, "rent", "rent to the town for its premises", 120);
            spend(day, "other", "repairs", 12);
            spend(day, "taxes", "market toll", day.revenue * 5 / 100);
        }
        b.stock.put("minecraft:bread", new BizMath.Lot(30, 30 * 52));
        return b;
    }

    static BizMath.Facts facts() {
        BizMath.Facts f = new BizMath.Facts();
        f.today = TODAY;
        f.rentDay = 120;
        f.premises = "small premises";
        f.tollPct = 5;
        f.till = 4000;
        f.hands.add(new BizMath.Hand(ANNA, "Anna", "baker", 9, false, 4));
        f.wares.put("minecraft:bread", new BizMath.Ware(1.05, 1.05, 1.00, 0, "", List.of(new BizMath.Rival("Tam's Ovens", 0.85, 30))));
        return f;
    }

    static long sum(List<BizMath.Node> list, String key) {
        long n = 0;
        for (BizMath.Node r : list) n += r.l(key);
        return n;
    }

    static BizMath.Node ware(BizMath.Node e, String key) {
        for (BizMath.Node r : e.nodes("wares")) if (r.s("k").equals(key)) return r;
        return null;
    }

    @Test
    void takingsByWareAndByPayerComeToTheTakings() {
        BizMath.Books b = bakery(1);
        BizMath.Node e = BizMath.reckon(b, facts());
        BizMath.Day w = b.last(TODAY, 7);
        assertEquals(w.revenue, ((long[]) e.get("wk"))[0]);
        assertEquals(w.revenue, sum(e.nodes("from"), "v"), "by who paid, to the penny");
        assertEquals(w.revenue, sum(e.nodes("top"), "rev"), "by ware, to the penny");
        assertEquals(w.revenue - w.cogs, sum(e.nodes("top"), "gross"), "the margin by ware, to the penny");
        long players = 0, visitors = 0;
        for (BizMath.Node r : e.nodes("from")) {
            if (r.l("k") == PLAYER) players = r.l("v");
            if (r.l("k") == VISITOR) visitors = r.l("v");
        }
        assertEquals(7 * 2 * 100, players, "two loaves a day to players");
        assertEquals(4 * 400, visitors, "a cake on each even day to a visitor");
        for (BizMath.Node r : e.nodes("wares")) {
            long by = 0;
            for (long x : (long[]) r.get("by")) by += x;
            assertEquals(r.l("rev"), by, r.s("n") + "'s buyers come to its takings");
        }
        // takings booked by a way that names no payer land in "not recorded", still to the penny
        b.today(TODAY).revenue += 333;
        e = BizMath.reckon(b, facts());
        assertEquals(w.revenue + 333, sum(e.nodes("from"), "v"));
        assertEquals(w.revenue + 333, sum(e.nodes("top"), "rev"), "the unitemised takings shown as not sold by the piece");
    }

    @Test
    void theWeeksAnatomyComesToItsNet() {
        BizMath.Books b = bakery(1);
        BizMath.Node e = BizMath.reckon(b, facts());
        BizMath.Day w = b.last(TODAY, 7);
        long margins = 0, costs = 0;
        for (BizMath.Node r : e.nodes("help")) if (r.s("n").contains(" sold, ")) margins += r.l("v");
        for (BizMath.Node r : e.nodes("hurt")) {
            String n = r.s("n");
            if (n.startsWith("Wages") || n.startsWith("Rent") || n.startsWith("Running") || n.startsWith("Taxes")) costs += r.l("v");
        }
        assertEquals(w.net(), margins + costs, "each ware's margin in, each cost out: its net");
        assertEquals(w.rent + w.other + w.taxes + w.losses + w.interest, sum(e.nodes("fees"), "v"), "the fees, itemised, come to its costs");
        for (BizMath.Node r : e.nodes("fees")) assertFalse(r.s("w").isEmpty(), "each with what it is for: " + r.s("n"));
    }

    @Test
    void whatChangedSplitsIntoMoreSoldAndDearer() {
        BizMath.Books b = bakery(1);
        BizMath.Day w = b.last(TODAY, 7), pw = b.last(TODAY - 7, 7);
        long[] ch = BizMath.changes(w, pw);
        assertEquals(w.revenue - pw.revenue, ch[0] + ch[1], "volume and price come to the change in takings");
        assertEquals(7 * 4 * 100 + 400, ch[0], "four more loaves a day, and one more cake");
        assertEquals(0, ch[1], "no dearer");
        assertEquals(0, ch[2], "nor its stock");
        BizMath.Node e = BizMath.reckon(b, facts());
        assertTrue(e.nodes("help").stream().anyMatch(r -> r.s("n").startsWith("More sold") && r.s("n").contains("bread") && r.l("v") == ch[0]),
            "more sold, most of it bread: " + e.nodes("help"));
    }

    @Test
    void aProfitableBakeryIsCarriedByItsBread() {
        BizMath.Books b = bakery(1);
        BizMath.Node e = BizMath.reckon(b, facts());
        List<String> v = e.words("v");
        assertTrue(b.last(TODAY, 7).net() > 0, "in profit");
        assertTrue(v.get(0).contains("a day") && v.get(0).contains("bread"), "the bottom line a day at a time, and bread its maker: " + v);
        assertTrue(v.get(1).toLowerCase().contains("bread") && v.get(1).contains("%"), "bread carries it, with its share: " + v);
        assertTrue(v.stream().anyMatch(s -> s.contains("Tam's Ovens")), "the cheaper rival named: " + v);
        BizMath.Node bread = ware(e, "minecraft:bread");
        assertEquals(154, bread.l("u"));
        assertEquals(1.0, bread.d("avg"), 1e-9);
        assertEquals(0.52, bread.d("cost"), 1e-9);
        assertEquals(1.05, bread.d("going"), 1e-9);
        assertEquals(30 * 7 / 154.0, bread.d("dl"), 1e-9, "days of stock at this week's rate");
        assertEquals("best", bread.s("flag"));
        assertEquals(48, bread.l("pm"), "last week's margin");
        int[] p7 = (int[]) bread.get("p7"), u7 = (int[]) bread.get("u7");
        for (int i = 0; i < 7; i++) { assertEquals(100, p7[i]); assertEquals(22, u7[i]); }
        assertTrue(e.nodes("hurt").stream().anyMatch(r -> r.s("n").startsWith("Under the going price on bread")), "a little under the going price");
    }

    @Test
    void breakEvenIsFixedCostsOverTheShareKept() {
        BizMath.Books b = bakery(1);
        BizMath.Node be = BizMath.reckon(b, facts()).node("be");
        BizMath.Day w = b.last(TODAY, 7);
        long fixed = w.wages + w.rent + w.other + w.interest;
        assertEquals(fixed, be.l("fixed"));
        double cm = (w.revenue - w.cogs - w.taxes) / (double) w.revenue;    // the toll goes with the takings
        assertEquals(cm, be.d("cm"), 1e-9);
        assertEquals(Math.round(fixed / cm), be.l("need"));
        assertTrue(be.d("safety") > 0, "over break-even");
        assertTrue(be.s("words").contains("margin of safety"), be.s("words"));
        // the rates and a licence are fixed; the profits tax neither
        b.today(TODAY).spent.put("taxes|business rates", 200L);
        b.today(TODAY).spent.put("taxes|profits tax", 300L);
        b.today(TODAY).taxes += 500;
        be = BizMath.reckon(b, facts()).node("be");
        assertEquals(fixed + 200, be.l("fixed"));
        assertEquals(cm, be.d("cm"), 1e-9, "the profits tax is not a cost of a sale");
        assertEquals(0, BizMath.breakEven(0, 0.4));
        assertEquals(-1, BizMath.breakEven(1000, 0));
        assertEquals(2500, BizMath.breakEven(1000, 0.4));
    }

    @Test
    void tooManyHandsLoseMoneyAndTheVerdictSaysSoAndSinceWhen() {
        BizMath.Books b = bakery(3);
        BizMath.Node e = BizMath.reckon(b, facts());
        BizMath.Day w = b.last(TODAY, 7);
        assertTrue(w.net() < 0, "three hands lose money: " + w.net());
        String bottom = e.words("v").get(0);
        assertTrue(bottom.contains("×") || bottom.contains(" to 1"), "the wages named, as a multiple of the margin: " + bottom);
        assertTrue(bottom.contains("Ben was taken on"), "and since when: " + bottom);
        assertTrue(bottom.contains(BizMath.c(-w.net() / 7)), "losing so much a day: " + bottom);
        assertTrue(e.nodes("hurt").get(0).s("n").startsWith("Wages"), "wages hurt most: " + e.nodes("hurt").get(0));
        assertTrue(e.node("out").l("cash") > 0, "days of cash left at this rate");
        assertTrue(e.node("be").d("safety") < 0, "under break-even");
        BizMath.Node row = BizMath.row(b, TODAY, BizMath::plainName);
        assertTrue(row.s("line").contains("×") || row.s("line").contains("to 1"), row.s("line"));
        assertEquals(-1, row.l("trend"), "profit down on last week");
        assertEquals("Bread, Cookie", row.s("wares"), "its two biggest by takings");
    }

    @Test
    void aWareSoldUnderCostIsNamed() {
        BizMath.Books b = new BizMath.Books();
        b.id = "firm:2";
        b.opened = TODAY - 20;
        for (long d = TODAY - 6; d <= TODAY; d++) {
            sell(b, d, "minecraft:candle", 4, 80, 140, FOLK);
            spend(b.today(d), "rent", "rent to the town for its premises", 60);
        }
        BizMath.Facts f = new BizMath.Facts();
        f.today = TODAY;
        BizMath.Node e = BizMath.reckon(b, f);
        String bottom = e.words("v").get(0);
        assertTrue(bottom.toLowerCase().contains("candle"), bottom);
        assertTrue(bottom.contains("1.40c") && bottom.contains("0.80c"), "its cost and its price: " + bottom);
        assertEquals(-1, e.node("be").l("need"), "no amount of trade breaks even under cost");
        assertEquals("", ware(e, "minecraft:candle").s("flag"), "its only ware is neither its best nor its worst");
    }

    @Test
    void missedSalesAreLostTakings() {
        BizMath.Books b = bakery(1);
        for (long d = TODAY - 6; d <= TODAY; d++) b.today(d).line("minecraft:bread").missed += 3;
        BizMath.Node e = BizMath.reckon(b, facts());
        BizMath.Node bread = ware(e, "minecraft:bread");
        assertEquals(21, bread.l("miss"));
        assertEquals(2100, bread.l("lost"), "21 loaves at the 1.00c it sold them for");
        assertEquals("out", bread.s("flag"));
        assertTrue(e.words("v").stream().anyMatch(s -> s.contains("21")), "the verdicts say it: " + e.words("v"));
        assertTrue(e.nodes("hurt").stream().anyMatch(r -> r.s("n").startsWith("Ran out") && r.l("v") == -21 * 48), "the margin it missed: " + e.nodes("hurt"));
        BizMath.Node row = BizMath.row(b, TODAY, BizMath::plainName);
        assertTrue(row.s("line").contains("bread") && row.s("line").contains("21"), row.s("line"));
    }

    @Test
    void handsShareTheWorkAndTheTakingsByTheirDays() {
        BizMath.Books b = bakery(2);
        BizMath.Node e = BizMath.reckon(b, facts());
        List<BizMath.Node> hands = e.nodes("hands");
        assertEquals(2, hands.size());
        assertEquals(b.last(TODAY, 7).wages, sum(hands, "pay"), "every penny of pay is someone's");
        assertTrue(Math.abs(sum(hands, "take") - b.last(TODAY, 7).revenue) <= 2, "the takings shared out by days worked");
        BizMath.Node ben = hands.get(1);
        assertEquals("Ben", ben.s("n"));
        assertEquals(TODAY - 4, ben.l("hired"), "taken on four days ago");
        assertEquals(5, ben.l("days"));
        assertEquals(60, ben.l("hrs"), "five days of twelve hours");
        assertEquals(Boolean.FALSE, ben.get("now"), "paid this week, not on the hands' list now");
        assertEquals(-1, hands.get(0).l("hired"), "Anna was there before the books' first day");
    }

    @Test
    void whenItSellsByDayAndHour() {
        BizMath.Books b = bakery(1);
        for (long d = TODAY - 13; d <= TODAY; d++) b.today(d).hours[9] += 10;
        b.today(TODAY).hours[10] += 5;
        BizMath.Facts f = facts();
        f.marketDay = d -> d == TODAY;
        b.today(TODAY).revenue += 5000;
        BizMath.Node when = BizMath.reckon(b, f).node("when");
        List<String> words = when.words("words");
        assertTrue(words.stream().anyMatch(s -> s.startsWith("Busiest 9:00 to 11:00")), words.toString());
        assertTrue(words.stream().anyMatch(s -> s.startsWith("Market days take")), words.toString());
        assertTrue(words.get(0).contains(f.dayNames[(int) Math.floorMod(TODAY, 7L)]), "its best day the market day: " + words);
    }

    @Test
    void aTownWithNoCoinGetsANoteNotNumbers() {
        BizMath.Facts f = facts();
        f.era = "No coin changes hands here yet.";
        BizMath.Node e = BizMath.reckon(bakery(1), f);
        assertEquals("No coin changes hands here yet.", e.s("note"));
        assertFalse(e.containsKey("wk"));
    }

    @Test
    void theWordsVaryByDayButHoldThroughIt() {
        BizMath.Books b = bakery(1);
        assertEquals(BizMath.reckon(b, facts()).words("v"), BizMath.reckon(b, facts()).words("v"), "the same all day");
        Set<String> forms = new HashSet<>();
        for (int i = 0; i < 12; i++) forms.add(BizLines.pick(i, BizLines.CARRIES, "Bread", 61, 48, "bread"));
        assertTrue(forms.size() >= 6, "six forms or more: " + forms);
        for (String[] lines : List.of(BizLines.PROFIT, BizLines.LOSS_WAGES, BizLines.LOSS_THIN, BizLines.LOSS_UNDER, BizLines.LOSS_COST, BizLines.NO_TRADE,
            BizLines.EVEN, BizLines.CARRIES, BizLines.SOLE, BizLines.SPREAD, BizLines.EARNER, BizLines.MISSED, BizLines.RIVAL, BizLines.INPUT_UP, BizLines.INPUT_DOWN,
            BizLines.SHORT_CARRIES, BizLines.SHORT_WAGES, BizLines.SHORT_THIN, BizLines.SHORT_MISSED, BizLines.SHORT_NONE, BizLines.SHORT_STEADY)) {
            assertTrue(lines.length >= 6, "six forms: " + lines[0]);
            for (String l : lines) assertFalse(l.contains("!"), "dry, never exclaimed: " + l);
        }
    }

    @Test
    void aNewBusinessReadsItsFewDays() {
        BizMath.Books b = new BizMath.Books();
        b.id = "cafe";
        b.opened = TODAY - 1;
        sell(b, TODAY - 1, "minecraft:bread", 4, 150, 50, FOLK);
        sell(b, TODAY, "minecraft:bread", 6, 150, 50, FOLK);
        pay(b, TODAY, ANNA, "Anna", 300);
        BizMath.Node e = BizMath.reckon(b, facts());
        assertEquals(2, ((long[]) e.get("wk"))[12], "two days open");
        assertEquals(5.0, ware(e, "minecraft:bread").d("pd"), 1e-9, "five a day over its two days");
        assertTrue(e.node("be").s("words").contains("for these 2 days"), e.node("be").s("words"));
        assertEquals(0, BizMath.row(b, TODAY, BizMath::plainName).l("trend"), "no trend in its first week");
    }
}
