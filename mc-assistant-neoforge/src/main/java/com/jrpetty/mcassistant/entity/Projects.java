package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [policylab] The treasurer's appraisal of the town's great works: a paved road, a bridge, a schoolhouse, a harbour quay, a
 * wall, a market hall, a mine. For each, from the town as it stands: what it costs at today's prices, how long it takes to
 * build, its upkeep, and what it brings back (more trade over the counters and through the gate, the jobs, the land worth
 * more and so dearer rents, and the town's share of all that in its taxes), then the payback week, the net present value at
 * the town's borrowing rate over the horizon, and the yearly return that makes the value nought; paid for in cash, with
 * bonds (the coupon each week and the face at the end) or a loan from the savings club (paid off over the horizon).
 *
 * <p>The ones the town builds from a drawing (the schoolhouse, the market hall, the harbour, the stockade) the leader may
 * commission from the Lab: the money raised as chosen, the builders paid week by week out of the treasury, the work put
 * first in the town's queue. Roads, bridges and mines the works make as the town reaches its neighbours and its ore: those
 * the Lab prices, so the leader knows what they are worth.
 */
public final class Projects {

    private Projects() {}

    /** A work: its name, the drawing it is built from ("" for none), its cost and build weeks, upkeep, and what it brings. */
    public record Kind(String id, String name, String structure, int cost, int weeks, int upkeep, double trade, double land, double output, int jobs,
                       double crime, String does) {}

    public static final List<Kind> KINDS = List.of(
        new Kind("road", "A paved road", "", 80, 3, 1, 0.06, 0.05, 0.0, 0, 0, "the carts come quicker: more trade at the gate and the counters"),
        new Kind("bridge", "A bridge", "", 120, 4, 1, 0.08, 0.03, 0.0, 0, 0, "the far bank's trade, and the long way round no more"),
        new Kind("school", "A schoolhouse", "school", 90, 3, 3, 0.0, 0.04, 0.02, 1, 0, "lessons every morning: abler hands in a few years"),
        new Kind("harbour", "A harbour quay", "harbour", 200, 6, 3, 0.12, 0.04, 0.0, 2, 0, "ships to unload: imports, exports and the harbour's dues"),
        new Kind("wall", "A wall (stockade)", "stockade", 150, 5, 2, 0.0, 0.02, 0.0, 0, 0.15, "the town shut at night: less crime, and safer folk"),
        new Kind("market", "A market hall", "market", 110, 4, 2, 0.10, 0.03, 0.0, 1, 0, "a roof over the stalls: more trade, and the toll on it"),
        new Kind("mine", "A mine", "", 100, 3, 1, 0.0, 0.0, 0.04, 2, 0, "ore of the town's own: work for the miners and the forge"));

    public static Kind kind(String id) {
        for (Kind k : KINDS) if (k.id().equals(id)) return k;
        return KINDS.get(0);
    }

    /** One appraisal: the cost, the weekly parts, the cash week by week, and the verdict. */
    public record Appraisal(Kind kind, int cost, int weeks, int upkeep, int tradeWeek, int jobsWeek, int landWeek, int taxWeek, int crimeWeek,
                            int returnWeek, int funding, int rateBp, double[] cash, double npv, int payback, int irrBp, double economyWeek) {}

    /**
     * Appraise a work for this town now: its cost at today's prices (and a larger town's longer reach), the returns as the
     * town's share (its taxes on the extra trade, its dearer rents, the crime it saves), the cash over so many weeks as the
     * funding has it (0 cash, 1 bonds, 2 a loan), and its value at the borrowing rate.
     */
    public static Appraisal appraise(TownModel.Snapshot s, Kind k, int funding, int horizon) {
        double price = s.cpi / 10000.0;
        int pop = Math.max(1, s.folk.size());
        int cost = (int) Math.round(k.cost() * price * (1 + Math.min(1.0, pop / 120.0)));
        double activity = s.retailWeek + s.importsWeek;
        double taxesWeek = s.extra.getOrDefault("taxesWeek", 0.0);
        double wages = 0;
        for (TownModel.Folk f : s.folk) if (f.working) wages += f.wage * 7;
        double taxRatio = Math.max(0.03, Math.min(0.4, taxesWeek / Math.max(1, s.retailWeek + wages)));
        int trade = (int) Math.round(activity * k.trade());
        int jobs = (int) Math.round(k.jobs() * Math.max(1, s.livingWage) * 7.0);
        int land = (int) Math.round(s.rentInWeek * k.land());
        int output = (int) Math.round(wages * k.output());
        int crime = (int) Math.round(s.crimeWeek * k.crime() * 3);
        // The town's own return: its taxes on the trade, the output and the new wages, its dearer rents, the losses it saves.
        int tax = (int) Math.round((trade + output + jobs) * taxRatio);
        int ret = tax + land + crime;
        int rate = funding == 2 ? Math.max(100, FolkCreditRate.of(s)) : Math.max(100, s.bondRateBp);
        double[] cash = PolicyMath.projectCash(cost, k.weeks(), k.upkeep(), ret, horizon, funding, rate);
        double npv = PolicyMath.npv(cash, rate);
        int payback = PolicyMath.paybackWeek(cash);
        int irr = PolicyMath.irrBp(cash);
        double economy = trade + output + jobs + land;
        return new Appraisal(k, cost, k.weeks(), k.upkeep(), trade, jobs, land, tax, crime, ret, funding, rate, cash, npv, payback, irr, economy);
    }

    /** The savings club's lending rate a year (from its week's rate), kept on the snapshot's extras. */
    static final class FolkCreditRate {
        static int of(TownModel.Snapshot s) {
            Double r = s.extra.get("clubRateBp");
            return r == null ? s.bondRateBp : (int) Math.round(r);
        }
    }

    /** Can the town commission this work from the Lab (built from a drawing, not already standing)? Null if so, else why not. */
    public static String barred(UUID village, Kind k) {
        if (k.structure().isEmpty()) return "the works make " + k.name().toLowerCase(Locale.ROOT).replace("a ", "") + "s as the town reaches out: priced here, not commissioned";
        if (Villages.hasBuilt(village, k.structure())) return "the town has one";
        for (CompoundTag p : underway(village)) if (p.getString("kind").equals(k.id())) return "already under way";
        return null;
    }

    static ListTag list(UUID village) {
        return CivicLand.list(Policies.lab(village), "projects");
    }

    public static List<CompoundTag> underway(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (var t : list(village)) out.add((CompoundTag) t);
        return out;
    }

    /**
     * Commission a work: the money raised as chosen (bonds sold now, or the savings club's loan), the work put first in the
     * queue, the builders paid a share each tax day out of the treasury till it is paid for. Returns what was said.
     */
    public static String commission(ServerLevel level, Villages.Village v, Kind k, int funding, String by) {
        UUID id = v.id();
        String why = barred(id, k);
        if (why != null) return "!" + capital(why) + ".";
        TownModel.Snapshot s = TownSnapshot.take(level, v);
        Appraisal a = appraise(s, k, funding, 52);
        long day = level.getDayTime() / 24000L;
        int raised = 0;
        if (funding == 1) {
            TownBonds.Sale sale = TownBonds.sell(level, v, Math.min(TownBonds.room(id), a.cost() * 100L), day);
            raised = (int) (sale.raised / 100);
            if (raised < a.cost() / 2) return "!Bonds offered for " + a.cost() + " coins found only " + raised + " in buyers: not enough to begin.";
        } else if (funding == 2) {
            long lent = FolkCredit.forBonds(id, a.cost() * 100L, FolkCredit.rateBp(id));
            if (lent > 0) {
                TownBonds.issue(id, FolkCredit.bondHolderKind(id), FolkCredit.bondHolderKind(id), FolkCredit.lenderName(id), lent, FolkCredit.rateBp(id), day);
                Businesses.toTreasury(id, lent);
            }
            raised = (int) (lent / 100);
            if (raised < a.cost() / 2) return "!The savings club could lend only " + raised + " of the " + a.cost() + " coins.";
        } else if (Ledger.coins(id) < a.cost() / Math.max(1, k.weeks())) {
            return "!The treasury cannot meet even the first week's " + a.cost() / Math.max(1, k.weeks()) + " coins.";
        }
        CompoundTag p = new CompoundTag();
        p.putString("kind", k.id());
        p.putInt("cost", a.cost());
        p.putInt("paid", 0);
        p.putInt("weeks", k.weeks());
        p.putInt("funding", funding);
        p.putInt("raised", raised);
        p.putLong("day", day);
        p.putString("by", by);
        p.putInt("estReturn", a.returnWeek());
        list(id).add(p);
        Villages.request(id, k.structure());
        CivicLand.changed();
        String how = funding == 0 ? "out of the treasury" : funding == 1 ? "with " + raised + " coins of bonds" : "with a loan of " + raised + " coins from the savings club";
        Villages.tell(id, day, by + " commissioned " + k.name().toLowerCase(Locale.ROOT) + " for " + a.cost() + " coins, " + how);
        return "Commissioned: " + k.name() + ", " + a.cost() + " coins " + how + ". The builders are paid each tax day; it goes up first.";
    }

    /** Tax day (Policies.weekly): each work's builders paid their week's share, and finished works dropped from the list. */
    static void weekly(ServerLevel level, Villages.Village v, List<VillageFolkEntity> folk) {
        UUID id = v.id();
        ListTag l = list(id);
        for (int i = l.size() - 1; i >= 0; i--) {
            CompoundTag p = l.getCompound(i);
            int share = (int) Math.ceil(p.getInt("cost") / (double) Math.max(1, p.getInt("weeks")));
            int due = Math.min(share, p.getInt("cost") - p.getInt("paid"));
            if (due > 0) p.putInt("paid", p.getInt("paid") + Policies.payBuilders(level, id, folk, due, "project." + p.getString("kind")));
            if (p.getInt("paid") >= p.getInt("cost")) {
                Kind k = kind(p.getString("kind"));
                if (Villages.hasBuilt(id, k.structure()) || level.getDayTime() / 24000L - p.getLong("day") > 7L * (p.getInt("weeks") + 4)) l.remove(i);
            }
        }
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
