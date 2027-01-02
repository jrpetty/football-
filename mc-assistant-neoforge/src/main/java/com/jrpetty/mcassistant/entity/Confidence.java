package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * [wpb] How sure a household feels of the weeks ahead: one number a folk, nought to a hundred, reckoned each morning from
 * what it has seen, and what it does with its coin because of it.
 *
 * <p><b>What moves it</b> (each morning, a third of the way toward where its reasons put it: a folk does not lose its nerve
 * overnight, nor find it):
 * <ul>
 * <li><b>Its work.</b> Out of work, a long way down; laid off this week, further. In work at a firm that is struggling, or
 *     whose hands are being let go (it saw the newest go), down. A partner, housemate or friend laid off this week: down a
 *     little each, as far as two of them (witnessed, never heard third-hand).</li>
 * <li><b>Its means.</b> Its purse and savings against its days of living: a fortnight put by steadies it, nothing put by does
 *     not. What it owes (the slate, the debts ladder) against its living, down.</li>
 * <li><b>Prices against wages</b>, a fortnight back: the town's mean wage against its price index (EconIndex).</li>
 * <li><b>The times as told</b>: the phase the crier and the gazette call (EconCycle), and the lay-offs the chronicle has had
 *     this week.</li>
 * <li><b>Its nature</b>: the cheerful a little higher, the grumpy lower; the well off steadier.</li>
 * </ul>
 *
 * <p><b>What it does.</b> A wary folk holds back on what it can do without: the market's treat, the café, the tavern, a meal
 * out, a luxury for its home, the season's fashion, a comfort off its shopping list (holdsBack). Necessities are never held
 * back: the larder, the tool of its trade, the stove's fuel. It saves more of what it does not spend (FolkCredit, Bank:
 * saveShare), and a wary firm owner borrows less (FolkCredit.judge). A sure one spends a little more freely (more): a meal
 * out on a good week. What it holds back is takings the counters do not get, and the firms that live on them feel it.
 * HousingMarket and the press read it through {@link #of}.
 */
public final class Confidence {

    private Confidence() {}

    /** Where a folk with no reason either way sits; the line under which it starts holding back. */
    static final double SETTLED = ConfidenceMath.SETTLED, WARY = ConfidenceMath.WARY;
    /** A morning's move toward its reasons. */
    static final double PACE = ConfidenceMath.PACE;
    /** Days a lay-off is felt by the one let go and those who saw it; days kept in the book. */
    static final int FELT_DAYS = 7, KEPT_DAYS = 28;

    /** What it might hold back on, and how soon it gives each up (more: sooner). */
    public enum Spend {
        MARKET("a treat at the market", 0.8), CAFE("the café", 1.0), TAVERN("a drink at the tavern", 0.9), DINE("a meal out", 1.1),
        LUXURY("something for the house", 1.4), FASHION("the season's fashion", 1.4), COMFORT("a comfort off their list", 1.2);

        public final String words;
        final double sense;

        Spend(String words, double sense) {
            this.words = words;
            this.sense = sense;
        }
    }

    private static volatile boolean onForTests;

    /** Tests: confidence read in the tests' plain towns (where the cycle is not at work it reads as settled). */
    public static void liveForTests(boolean on) {
        onForTests = on;
    }

    public static void resetForTests() {
        onForTests = false;
    }

    static CompoundTag book(UUID village) {
        return Accounts.sub(EconRegion.data(village), "conf");
    }

    /** Is it reckoned in this town: the cycle at work, the market open, and a morning reckoned. */
    static boolean live(@Nullable UUID village) {
        return village != null && (onForTests || EconCycle.enabled()) && MarketMaker.live(village) && book(village).contains("day");
    }

    // ------------------------------------------------------------------ reading it

    /** This folk's confidence, nought to a hundred (the settled figure where it is not reckoned). */
    public static int of(@Nullable VillageFolkEntity f) {
        if (f == null || f.ownerId() == null || !live(f.ownerId())) return (int) SETTLED;
        CompoundTag s = Accounts.sub(book(f.ownerId()), "folk");
        String k = f.getUUID().toString();
        return s.contains(k) ? (int) Math.round(s.getDouble(k)) : (int) SETTLED;
    }

    /** A household's confidence: the mean of its grown members' (its own where it has no home). For HousingMarket, the press. */
    static int of(UUID village, @Nullable Homes.Home h) {
        if (h == null || !live(village)) return (int) SETTLED;
        CompoundTag s = Accounts.sub(book(village), "folk");
        double sum = 0;
        int n = 0;
        for (UUID m : h.members) {
            if (!s.contains(m.toString())) continue;
            sum += s.getDouble(m.toString());
            n++;
        }
        return n == 0 ? (int) SETTLED : (int) Math.round(sum / n);
    }

    /** The household this folk belongs to, its confidence. */
    public static int ofHousehold(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null) return (int) SETTLED;
        Homes.Home h = Homes.homeOf(id, f.getUUID());
        return h == null ? of(f) : of(id, h);
    }

    /** The town's: every grown folk's, the mean (the settled figure before it is reckoned). */
    public static double town(@Nullable UUID village) {
        if (village == null || !live(village)) return SETTLED;
        return book(village).getDouble("mean");
    }

    /** Its main reason, in a few words ("laid off", "prices outrunning wages"); empty when it has none worth saying. */
    public static String reason(VillageFolkEntity f) {
        if (f.ownerId() == null || !live(f.ownerId())) return "";
        return Accounts.sub(book(f.ownerId()), "why").getString(f.getUUID().toString());
    }

    // ------------------------------------------------------------------ what it does

    /**
     * Does it hold back on this today? A wary folk (under {@link #WARY}) does, more often the warier it is and the sooner the
     * kind is given up; the well off half as often. Its own roll for the day and the kind, so it keeps to it all day.
     */
    public static boolean holdsBack(VillageFolkEntity f, Spend kind) {
        UUID id = f.ownerId();
        if (id == null || f.isBaby() || !live(id)) return false;
        double chance = (WARY - of(f)) * 2.0 * kind.sense;
        if (chance <= 0) return false;
        if (Wealth.tier(f).ordinal() >= Wealth.Tier.WELL_OFF.ordinal()) chance *= 0.5;
        long day = f.level().getDayTime() / 24000L;
        boolean held = Math.floorMod(Objects.hash(f.getUUID(), day, kind.name(), "conf"), 100) < Math.min(90, chance);
        if (held) Accounts.add(Accounts.sub(book(id), "held"), kind.name(), 1);
        return held;
    }

    /** On a sure week, how much likelier it is to spend on this (percentage points): nought under seventy. */
    public static int more(VillageFolkEntity f, Spend kind) {
        int c = of(f);
        return c < 70 ? 0 : (int) Math.round((c - 65) * kind.sense);
    }

    /** The share of what is over its keep it saves (Bank.share by its thrift), moved by its nerve: more when wary, less when sure. */
    public static int saveShare(VillageFolkEntity f, int share) {
        int c = of(f);
        if (c < 45) return Math.min(90, share + (int) Math.round((45 - c) * 1.5) + (share == 0 ? 10 : 0));
        if (c > 70) return Math.max(0, share - (c - 70));
        return share;
    }

    /** What a firm's owner will take on in loans against what the lender offers: its owners' nerve (one for the town's own). */
    static double borrowFactor(UUID village, Business b) {
        if (!live(village) || b.town()) return 1.0;
        double sum = 0;
        int n = 0;
        for (VillageFolkEntity f : Enterprise.hands(village, b)) {
            if (!b.ownedBy(f.getUUID())) continue;
            sum += of(f);
            n++;
        }
        if (n == 0) return 1.0;
        double c = sum / n;
        return c >= 45 ? 1.0 : Math.max(0.4, 0.4 + (c - 15) / 50.0);
    }

    // ------------------------------------------------------------------ lay-offs, as seen

    /** A hand laid off (LabourMarket.layOff): into the book, for the one let go, those who saw it and the town's count. */
    static void laidOff(UUID village, VillageFolkEntity f, String emp, String name, String why, long day) {
        CompoundTag b = book(village);
        ListTag l = b.getList("laid", Tag.TAG_COMPOUND);
        CompoundTag e = new CompoundTag();
        e.putLong("day", day);
        e.putUUID("who", f.getUUID());
        e.putString("name", f.displayNameCap());
        e.putString("emp", emp);
        e.putString("by", name);
        e.putBoolean("season", why.startsWith("the harvest is in"));   // a harvest hand let go: it knew the day was coming
        l.add(e);
        while (!l.isEmpty() && l.getCompound(0).getLong("day") < day - KEPT_DAYS) l.remove(0);
        b.put("laid", l);
        Accounts.add(b, "laidAll", 1);
        Accounts.dirty();
    }

    /** The lay-offs of the last {@code days} days (today among them), oldest first; not the harvest hands let go at its end. */
    static List<CompoundTag> laidSince(UUID village, long day, int days) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : book(village).getList("laid", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            if (day - e.getLong("day") < days && e.getLong("day") <= day && !e.getBoolean("season")) out.add(e);
        }
        return out;
    }

    /** Hands laid off in the town, ever (the statistics' daily count is the difference). */
    static long laidAll(UUID village) {
        return book(village).getLong("laidAll");
    }

    /** The firms that cut hands in the last week, by name. */
    public static List<String> firmsCutting(UUID village, long day) {
        Set<String> out = new java.util.LinkedHashSet<>();
        for (CompoundTag e : laidSince(village, day, FELT_DAYS)) if (e.getString("emp").startsWith("firm:")) out.add(e.getString("by"));
        return new ArrayList<>(out);
    }

    // ------------------------------------------------------------------ the morning

    /** Every grown folk's confidence a morning on (EconIndex.record, before the figures are taken). Once a day. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag b = book(id);
        if (b.contains("day") && b.getLong("day") >= day) return;
        b.putLong("day", day);
        clearHeld(id);
        CompoundTag folk = Accounts.sub(b, "folk"), why = Accounts.sub(b, "why");
        List<CompoundTag> week = laidSince(id, day, FELT_DAYS);
        Set<UUID> laid = new HashSet<>();
        Map<String, Integer> byEmp = new LinkedHashMap<>();
        for (CompoundTag e : week) {
            laid.add(e.getUUID("who"));
            byEmp.merge(e.getString("emp"), 1, Integer::sum);
        }
        double living = Math.max(2, LabourMarket.minimumWage(id));
        double realWage = realWageChange(id);
        double told = told(id);
        double sum = 0;
        int n = 0;
        Set<String> here = new HashSet<>();
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.isShowcase() || !id.equals(f.ownerId())) continue;
            String k = f.getUUID().toString();
            here.add(k);
            Reasons r = reasons(id, f, laid, byEmp, week, living, realWage, told);
            double was = folk.contains(k) ? folk.getDouble(k) : SETTLED;
            double now = step(was, r.target);
            folk.putDouble(k, now);
            if (r.why.isEmpty()) why.remove(k);
            else why.putString(k, r.why);
            sum += now;
            n++;
        }
        for (String k : new ArrayList<>(folk.getAllKeys())) if (!here.contains(k)) { folk.remove(k); why.remove(k); }
        b.putDouble("mean", n == 0 ? SETTLED : sum / n);
        Accounts.dirty();
    }

    /** Where its reasons put it, and the weightiest of them in words. */
    record Reasons(double target, String why) {}

    static Reasons reasons(UUID id, VillageFolkEntity f, Set<UUID> laid, Map<String, Integer> byEmp, List<CompoundTag> week, double living,
                           double realWage, double told) {
        double t = SETTLED;
        String worst = "";
        double worstBy = -2.5;
        boolean out = f.stationTask() == AssistantEntity.StationTask.NONE && !f.isElder();
        // Its work.
        double work = 0;
        String workWhy = "";
        if (laid.contains(f.getUUID()) && !out) {
            work = -8;                                                 // let go this week, and found work again
            workWhy = "lately let go";
        } else if (laid.contains(f.getUUID())) {
            work = -30;
            String by = "";
            for (CompoundTag e : week) if (e.getUUID("who").equals(f.getUUID())) by = e.getString("by");
            workWhy = "laid off by " + by;
        } else if (out) {
            work = OUT_OF_WORK;
            workWhy = "out of work";
        } else {
            String emp = LabourMarket.employerOf(id, f);
            int cut = byEmp.getOrDefault(emp, 0);
            if (cut > 0) {
                work = -8 - 3 * Math.min(2, cut - 1);
                workWhy = "hands let go where it works";
            }
            Business firm = Enterprise.employerOf(id, f);
            if (firm != null && !firm.ownedBy(f.getUUID())) {
                CompoundTag rec = Enterprise.rec(id, firm.id);
                if (rec != null && "struggling".equals(rec.getString("status"))) {
                    work += STRUGGLING;
                    if (workWhy.isEmpty()) workWhy = firm.name + " struggling";
                }
            }
        }
        t += work;
        if (work < worstBy) { worstBy = work; worst = workWhy; }
        // Those near it let go this week: a partner, a housemate, a friend (it saw it).
        double near = 0;
        String nearWhy = "";
        Homes.Home h = Homes.homeOf(id, f.getUUID());
        Social.Life life = f.life();
        for (UUID u : laid) {
            if (u.equals(f.getUUID())) continue;
            boolean close = u.equals(life.partner()) || h != null && h.members.contains(u);
            Social.Bond bond = life.bonds.get(u);
            boolean friend = bond != null && bond.affinity >= Social.FRIEND;
            if (!close && !friend) continue;
            near -= close ? 7 : 4;
            if (nearWhy.isEmpty()) nearWhy = (close ? "the household's " : "a friend ") + nameOf(week, u) + " laid off";
        }
        near = Math.max(-12, near);
        t += near;
        if (near < worstBy) { worstBy = near; worst = nearWhy; }
        // Its means: what it has against its days of living, and what it owes.
        int has = f.purse() + FolkCredit.balance(id, f.getUUID()) + Bank.balance(f);
        double days = has / living;
        double means = meansPart(days);
        t += means;
        if (means < worstBy) { worstBy = means; worst = "savings thin"; }
        int owes = Purchases.slate(f) + Debts.total(id, f.getUUID());
        double debt = debtPart(owes / living);
        t += debt;
        if (debt < worstBy) { worstBy = debt; worst = "debts to clear"; }
        // Prices against wages.
        double pw = pricesPart(realWage);
        t += pw;
        if (pw < worstBy) { worstBy = pw; worst = "prices outrunning wages"; }
        // The times as told, and the week's lay-offs the chronicle had.
        int others = 0;
        for (CompoundTag e : week) if (!e.getUUID("who").equals(f.getUUID())) others++;
        double times = timesPart(told, others);
        t += times;
        if (times < worstBy) { worstBy = times; worst = others > 0 ? "the lay-offs in town" : "the hard times"; }
        // Its nature and station.
        t += naturePart(life.has(Social.Trait.CHEERFUL), life.has(Social.Trait.GRUMPY), Wealth.tier(f).ordinal() >= Wealth.Tier.WELL_OFF.ordinal());
        t = Math.max(5, Math.min(95, t));
        if (worst.isEmpty() && t >= 70) worst = "+" + (has >= living * 12 ? "money put by" : told > 0 ? "the good times" : "steady work");
        return new Reasons(t, worst);
    }

    // ------------------------------------------------------------------ [glue5] the sums, apart, for the treasurer's model too

    /** [glue5] Out of work; at a firm that is struggling (ConfidenceMath holds the sums, for the treasurer's model too). */
    static final double OUT_OF_WORK = ConfidenceMath.OUT_OF_WORK, STRUGGLING = ConfidenceMath.STRUGGLING;

    static double meansPart(double d) { return ConfidenceMath.meansPart(d); }

    static double debtPart(double d) { return ConfidenceMath.debtPart(d); }

    static double pricesPart(double r) { return ConfidenceMath.pricesPart(r); }

    static double timesPart(double told, int others) { return ConfidenceMath.timesPart(told, others); }

    static double naturePart(boolean cheerful, boolean grumpy, boolean wellOff) { return ConfidenceMath.naturePart(cheerful, grumpy, wellOff); }

    static double step(double was, double target) { return ConfidenceMath.step(was, target); }

    /** The phase the crier and the gazette call, as a folk takes it. */
    public static double told(@Nullable UUID village) {
        CycleModel.Phase ph = village == null ? null : EconCycle.phase(village);
        return ph == null ? 0 : switch (ph) {
            case BOOM -> 5;
            case RECOVERING -> 2;
            case SLOWING -> -2;
            case SLUMP -> -6;
        };
    }

    private static String nameOf(List<CompoundTag> week, UUID u) {
        for (CompoundTag e : week) if (e.getUUID("who").equals(u)) return e.getString("name");
        return "somebody";
    }

    /** Wages against prices over a fortnight (or what there is): +0.05, wages five in the hundred ahead. */
    static double realWageChange(UUID id) {
        long[] cpi = EconIndex.series(id, "cpi"), wage = EconIndex.series(id, "wage");
        int n = Math.min(cpi.length, wage.length);
        if (n < 3) return 0;
        int back = Math.min(14, n - 1);
        long c0 = cpi[cpi.length - 1 - back], c1 = cpi[cpi.length - 1], w0 = wage[wage.length - 1 - back], w1 = wage[wage.length - 1];
        if (c0 <= 0 || w0 <= 0 || w1 <= 0) return 0;
        return (w1 / (double) w0 - 1) - (c1 / (double) c0 - 1);
    }

    // ------------------------------------------------------------------ in words

    /** Why the town feels as it does, in plain words, for the dashboard: the week's lay-offs, who is holding back, the prices. */
    public static List<String> townLines(UUID village, long day) {
        List<String> out = new ArrayList<>();
        if (!live(village)) return out;
        List<CompoundTag> week = laidSince(village, day, FELT_DAYS);
        List<String> firms = firmsCutting(village, day);
        int townCut = 0;
        for (CompoundTag e : week) if (!e.getString("emp").startsWith("firm:")) townCut++;
        if (!firms.isEmpty()) out.add("-" + count(firms.size(), "firm") + " cut hands this week (" + String.join(", ", firms) + ")"
            + (townCut > 0 ? ", and the town let " + count(townCut, "hand").toLowerCase(Locale.ROOT) + " go" : ""));
        else if (townCut > 0) out.add("-The town let " + count(townCut, "hand").toLowerCase(Locale.ROOT) + " go this week");
        double mean = town(village);
        long[] conf = EconIndex.series(village, "conf");
        double weekAgo = conf.length > 7 ? conf[conf.length - 8] / 10.0 : mean;
        CompoundTag held = Accounts.sub(book(village), "heldWas");
        long heldAll = 0;
        for (String k : held.getAllKeys()) heldAll += held.getLong(k);
        if (mean < WARY) out.add("-Households are holding back" + (mean < weekAgo - 2 ? ", warier than a week ago" : "")
            + (heldAll > 0 ? ": " + topHeld(held) : ""));
        else if (mean >= 66) out.add("+Households are spending freely" + (mean > weekAgo + 2 ? ", surer than a week ago" : ""));
        else if (mean > weekAgo + 3) out.add("+Households are finding their nerve again");
        double rw = realWageChange(village);
        if (rw < -0.03) out.add(String.format(Locale.ROOT, "-Prices have run %d in the hundred ahead of wages in a fortnight", Math.round(-rw * 100)));
        else if (rw > 0.03) out.add(String.format(Locale.ROOT, "+Wages have gained %d in the hundred on prices in a fortnight", Math.round(rw * 100)));
        return out;
    }

    private static String topHeld(CompoundTag held) {
        List<String> keys = new ArrayList<>(held.getAllKeys());
        keys.sort((a, b) -> Long.compare(held.getLong(b), held.getLong(a)));
        List<String> out = new ArrayList<>();
        for (String k : keys) {
            try { out.add(Spend.valueOf(k).words); } catch (IllegalArgumentException ignored) { }
            if (out.size() >= 3) break;
        }
        return "put off most: " + String.join(", ", out);
    }

    /** The day's tally of what was held back: yesterday's kept for the dashboard each morning, today's begun afresh. */
    static void clearHeld(UUID village) {
        CompoundTag b = book(village);
        b.put("heldWas", Accounts.sub(b, "held").copy());
        b.put("held", new CompoundTag());
    }

    static String count(int n, String what) {
        String[] small = { "No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten" };
        return (n < small.length ? small[n] : Integer.toString(n)) + " " + what + (n == 1 ? "" : "s");
    }

    /** The folk card's line on its spending (FolkTalk.card): empty when it is neither wary nor flush. */
    public static String cardLine(VillageFolkEntity f) {
        int c = of(f);
        if (c >= WARY && c < 70) return "";
        long day = f.level().getDayTime() / 24000L;
        int roll = Math.floorMod(Objects.hash(f.getUUID(), day / 2), 7);
        if (c < WARY) {
            String why = reasonWords(reason(f));
            String[] lines = {
                "Putting off a new coat till things pick up" + why + ".",
                "Keeping the coin in the jar for now" + why + ".",
                "The café can manage without it this week" + why + ".",
                "Buying nothing that won't keep" + why + ".",
                "Counting every coin" + why + ".",
                "Waiting to see how the week goes before spending anything" + why + ".",
                "Saving what it can, and spending what it must" + why + "." };
            return lines[roll];
        }
        String[] lines = {
            "Feeling flush: might stand a round.",
            "Thinking about a new hat. Times are good.",
            "Spending a little more freely than it did.",
            "Not counting the pennies this week.",
            "Has their eye on something for the house.",
            "Sure enough of the weeks ahead to treat itself.",
            "Eats out more often lately; why not." };
        return lines[roll];
    }

    /** ", since the layoffs at the mill", for a reason; empty for none. */
    static String reasonWords(String why) {
        if (why.isEmpty() || why.startsWith("+")) return "";
        if (why.startsWith("laid off")) return ", since it was " + why;
        if (why.equals("out of work")) return ", being out of work";
        if (why.equals("hands let go where it works")) return ", with hands let go where it works";
        if (why.endsWith("struggling")) return ", with " + why;
        if (why.endsWith("laid off")) return ", since " + why.replace("the household's ", "").replace("a friend ", "");
        return ", with " + why;
    }

    /** A word on the times as it answers "how are you?" (FolkTalk.howAreYou), now and then; empty mostly. */
    public static String aside(VillageFolkEntity f, RandomSource r) {
        if (!live(f.ownerId()) || r.nextInt(3) != 0) return "";
        int c = of(f);
        String why = reason(f);
        if (c < 40) {
            if (why.startsWith("laid off")) return FolkTalk.pick(r, "I was let go, so the purse stays shut.", "No work since " + why.substring(13) + " let me go. I'm careful now.",
                "Out of a place, and keeping every coin for the rent.", "Laid off. You learn what you can do without.",
                "Since I lost my place I don't go near the café.", "I've had better weeks. I've had better jobs, too.");
            return FolkTalk.pick(r, "I'm keeping my coin close till things settle.", "Not spending much. Nobody is.", "I'd buy a new coat if I trusted next week.",
                "Things feel shaky. The jar gets fed before I do.", "I'm holding on to what I have.", "Careful is the word just now.");
        }
        if (c >= 72) return FolkTalk.pick(r, "Work's steady and the purse is full. Can't ask more.", "Good weeks, these. I might even eat out.",
            "I've a little put by for once.", "Things are going well enough that I'm worried about it.", "Treated myself this week. Don't tell anyone.",
            "Steady pay does wonders for a temper.");
        return "";
    }

    /**
     * Folk talking of the times among themselves (Smalltalk.topic): the lay-offs, the prices, the good weeks, as either sees
     * them. Empty, as often as not, and always in a town that is not reckoned.
     */
    public static List<String[]> talk(VillageFolkEntity a, VillageFolkEntity b, ServerLevel level, RandomSource r) {
        List<String[]> out = new ArrayList<>();
        UUID id = a.ownerId();
        if (!live(id) || r.nextInt(3) != 0) return out;
        long day = level.getDayTime() / 24000L;
        int ca = of(a), cb = of(b);
        List<String> firms = firmsCutting(id, day);
        String reply = cb < WARY
            ? FolkTalk.pick(r, "Nobody's spending. I'm not either.", "I'm keeping my head down and my purse shut.", "We're eating in this week. And next.",
                "I'll believe it's over when the café's full again.", "It'll turn. It always does. Eventually.", "I've stopped looking at the prices. It helps.")
            : cb >= 70
            ? FolkTalk.pick(r, "Can't complain, myself.", "Work's steady where I am.", "Feels all right from where I'm standing.",
                "I've had worse weeks. Most of them, actually.", "We'll see. Good weeks don't announce their ending.", "Spend it while you have it, I say.")
            : FolkTalk.pick(r, "Could be worse.", "Middling, I'd say.", "We'll muddle through.", "It goes round. It always does.",
                "I don't follow it, honestly.", "Ask me next week.");
        String end = FolkTalk.pick(r, "Hm.", "True enough.", "We'll see.", "Mm.", "", "That's the way of it.");
        if (!firms.isEmpty() && ca < 60) {
            String firm = firms.get(r.nextInt(firms.size()));
            out.add(new String[]{ FolkTalk.pick(r, "Did you hear " + firm + " let hands go?", firm + " is cutting hands, I hear.",
                "Another one let go at " + firm + ".", firm + "'s laying people off. Saw it myself.", "They're short of work at " + firm + ", apparently.",
                "Heard " + firm + " can't keep its hands on."), reply, end });
            return out;
        }
        if (ca < WARY) {
            out.add(new String[]{ FolkTalk.pick(r, "Hard times, these.", "Money's tight this week.", "Nobody's buying much.", "The café was empty again.",
                "Everything costs more and pays the same.", "I'm putting off anything that can wait."), reply, end });
        } else if (ca >= 70) {
            out.add(new String[]{ FolkTalk.pick(r, "Good weeks lately.", "Trade's brisk, they say.", "Plenty of work about.", "The café was full last night.",
                "Everybody's spending, have you noticed?", "Wages are up, for once."), reply, end });
        } else if (realWageChange(id) < -0.04) {
            out.add(new String[]{ FolkTalk.pick(r, "Bread's dearer again.", "Prices keep creeping.", "My wage buys less than it did.",
                "Have you seen what they want for coal?", "Everything's gone up but the pay.", "The shop's prices again. Honestly."), reply, end });
        }
        return out;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: this folk's confidence set. */
    public static void setForTests(VillageFolkEntity f, double c) {
        if (f.ownerId() == null) return;
        Accounts.sub(book(f.ownerId()), "folk").putDouble(f.getUUID().toString(), c);
        if (!book(f.ownerId()).contains("day")) book(f.ownerId()).putLong("day", -1);
        Accounts.dirty();
    }

    /** Tests: the morning's reckoning now, whatever the day. */
    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        book(v.id()).remove("day");
        morning(level, v, day);
    }

    /**
     * Tests: a folk's discretionary spend of so many coins, held back or not by its nerve (as the café, the tavern and the
     * market's treat do): paid at the counter out of its purse into the treasury and booked as spent in town. Returns the
     * coins paid (0 if held back or it had not the coin).
     */
    public static int spendForTests(ServerLevel level, VillageFolkEntity f, int coins, Spend kind) {
        if (f.ownerId() == null || f.purse() < coins + 1 || holdsBack(f, kind)) return 0;
        int paid = Purchases.charge(level, f, f.ownerId(), coins, false, net.minecraft.world.item.ItemStack.EMPTY, 0);
        return Math.max(0, paid);
    }

    /** Tests: the lay-offs in the book this week. */
    public static int laidThisWeekForTests(UUID village, long day) {
        return laidSince(village, day, FELT_DAYS).size();
    }
}
