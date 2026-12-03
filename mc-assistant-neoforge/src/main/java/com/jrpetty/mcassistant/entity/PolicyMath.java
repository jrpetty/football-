package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * [policylab] The arithmetic the town's policies and the treasurer's forecasts share, kept apart from the world so that the
 * live game and the Policy Lab (TownModel) reckon with the very same sums, and so the tests can check them without a world.
 *
 * <p><b>The income tax schedule.</b> Flat (one share of every wage) or progressive (bands of a day's wage, each taxed at its
 * own rate on the part of the wage inside it), with an allowance off the top and exemptions for the old and the newly come.
 * Reckoned in hundredths of a coin, so a hand on three coins a day under a tenth pays thirty hundredths, carried to its next
 * payday as the share of wages always was (Market.taxOn).
 *
 * <p><b>How the town takes its taxes.</b> The burden (what the taxes take of a working folk's week, TaxUnrest), where the
 * unrest heads for, how far a morning moves it, and how often a folk short of comfort keeps its coin rather than spend it
 * (TaxBook.holdsBack). The live code calls these; so does the model.
 *
 * <p><b>Behaviour.</b> Evasion (a share of what is owed that never reaches the collector, growing with the rate and falling
 * with the watch), the work drag of a steep marginal rate, the shortage a price cap makes, the fire odds a building code
 * cuts.
 *
 * <p><b>Investment.</b> Net present value at the town's borrowing rate, the payback week, and the yearly rate that makes
 * the value nought.
 */
public final class PolicyMath {

    private PolicyMath() {}

    // ================================================================== the income tax schedule

    /**
     * A schedule: flat or progressive; the flat rate (in the hundred); the bands' lower edges (hundredths of a coin a day,
     * ascending, the first always nought) and their rates (in the hundred); an allowance off every wage (hundredths a day);
     * and whether the old and the newly come (their first fortnight) are let off.
     */
    public record Schedule(boolean progressive, int flat, int[] edges, int[] rates, int allowance, boolean elders, boolean newcomers) {
        public Schedule {
            edges = edges == null ? new int[]{ 0 } : edges.clone();
            rates = rates == null ? new int[]{ flat } : rates.clone();
            if (edges.length != rates.length || edges.length == 0) throw new IllegalArgumentException("bands and rates differ");
        }

        /** The law's tithe as a flat schedule (the town's plain share of wages). */
        public static Schedule flat(int pct) {
            return new Schedule(false, pct, new int[]{ 0 }, new int[]{ pct }, 0, false, false);
        }

        /** A three-band schedule: nothing to {@code a}, {@code r1} to {@code b}, {@code r2} above (edges in coins a day). */
        public static Schedule bands(int a, int r1, int b, int r2) {
            return new Schedule(true, r1, new int[]{ 0, a * 100, b * 100 }, new int[]{ 0, r1, r2 }, 0, false, false);
        }

        public Schedule withFlat(int pct) {
            return new Schedule(false, clampPct(pct), edges, rates, allowance, elders, newcomers);
        }

        public Schedule withExemptions(int allowance, boolean elders, boolean newcomers) {
            return new Schedule(progressive, flat, edges, rates, Math.max(0, allowance), elders, newcomers);
        }

        /** The same bands, every rate moved by {@code by} points (a sweep over a progressive schedule moves its top rates). */
        public Schedule shifted(int by) {
            if (!progressive) return withFlat(flat + by);
            int[] r = rates.clone();
            for (int i = 0; i < r.length; i++) if (r[i] > 0 || i == r.length - 1) r[i] = clampPct(r[i] + by);
            return new Schedule(true, flat, edges, r, allowance, elders, newcomers);
        }

        /** The top marginal rate. */
        public int topRate() {
            if (!progressive) return flat;
            int m = 0;
            for (int r : rates) m = Math.max(m, r);
            return m;
        }

        /** "fl:10|0|0|0" or "pr:0,200,400:0,10,20|50|1|1" (bands, allowance, elders let off, newcomers let off). */
        public String encode() {
            StringBuilder sb = new StringBuilder(progressive ? "pr:" : "fl:");
            if (progressive) sb.append(join(edges)).append(':').append(join(rates));
            else sb.append(flat);
            return sb.append('|').append(allowance).append('|').append(elders ? 1 : 0).append('|').append(newcomers ? 1 : 0).toString();
        }

        public static Schedule decode(String s, int fallbackFlat) {
            if (s == null || s.isEmpty()) return flat(fallbackFlat);
            try {
                String[] p = s.split("\\|");
                String head = p[0];
                int allowance = p.length > 1 ? Integer.parseInt(p[1]) : 0;
                boolean el = p.length > 2 && "1".equals(p[2]), nw = p.length > 3 && "1".equals(p[3]);
                if (head.startsWith("fl:")) {
                    int f = clampPct(Integer.parseInt(head.substring(3)));
                    return new Schedule(false, f, new int[]{ 0 }, new int[]{ f }, allowance, el, nw);
                }
                String[] q = head.substring(3).split(":");
                int[] e = split(q[0]), r = split(q[1]);
                for (int i = 0; i < r.length; i++) r[i] = clampPct(r[i]);
                Arrays.sort(e);
                e[0] = 0;
                return new Schedule(true, r.length > 1 ? r[1] : r[0], e, r, allowance, el, nw);
            } catch (RuntimeException ex) {
                return flat(fallbackFlat);
            }
        }

        /** "nothing to 2c a day, 10% to 4c, 20% above" */
        public String words() {
            StringBuilder sb = new StringBuilder();
            if (!progressive) sb.append(flat).append("% of every wage");
            else {
                for (int i = 0; i < edges.length; i++) {
                    if (i > 0) sb.append(", ");
                    String rate = rates[i] == 0 ? "nothing" : rates[i] + "%";
                    if (i + 1 < edges.length) sb.append(rate).append(" to ").append(coinWords(edges[i + 1])).append(" a day");
                    else sb.append(rate).append(i == 0 ? "" : " above");
                }
            }
            if (allowance > 0) sb.append("; the first ").append(coinWords(allowance)).append(" free");
            if (elders) sb.append("; the old let off");
            if (newcomers) sb.append("; newcomers' first fortnight free");
            return sb.toString();
        }
    }

    static int clampPct(int p) {
        return Math.max(0, Math.min(60, p));
    }

    static String coinWords(int hundredths) {
        return hundredths % 100 == 0 ? (hundredths / 100) + "c" : String.format(java.util.Locale.ROOT, "%.2fc", hundredths / 100.0);
    }

    private static String join(int[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) { if (i > 0) sb.append(','); sb.append(a[i]); }
        return sb.toString();
    }

    private static int[] split(String s) {
        String[] q = s.split(",");
        int[] out = new int[q.length];
        for (int i = 0; i < q.length; i++) out[i] = Integer.parseInt(q[i].trim());
        return out;
    }

    /**
     * The tax on a day's wage, in hundredths of a coin: the allowance off the top, then each band's rate on the part of the
     * wage inside it (a flat schedule: its one rate on all of it). Exact: no rounding until the hundredths.
     */
    public static long taxHundredths(Schedule s, int wageCoins, boolean elder, boolean newcomer) {
        if (wageCoins <= 0) return 0;
        if (elder && s.elders() || newcomer && s.newcomers()) return 0;
        long w = Math.max(0, wageCoins * 100L - s.allowance());
        if (!s.progressive()) return w * s.flat() / 100;
        long tax = 0;
        int[] e = s.edges(), r = s.rates();
        for (int i = 0; i < e.length; i++) {
            long lo = e[i], hi = i + 1 < e.length ? e[i + 1] : Long.MAX_VALUE;
            if (w <= lo) break;
            long inBand = Math.min(w, hi) - lo;
            tax += inBand * r[i];
        }
        return tax / 100;
    }

    /** The average rate on a day's wage, in the hundred (for the burden and the chart). */
    public static double averagePct(Schedule s, int wageCoins) {
        if (wageCoins <= 0) return 0;
        return 100.0 * taxHundredths(s, wageCoins, false, false) / (wageCoins * 100.0);
    }

    /** The marginal rate on the next coin of a day's wage, in the hundred. */
    public static int marginalPct(Schedule s, int wageCoins) {
        return (int) Math.round(taxHundredths(s, wageCoins + 1, false, false) - taxHundredths(s, wageCoins, false, false));
    }

    // ================================================================== how the town takes its taxes

    /**
     * What the taxes take of a working folk's pay, in the hundred (TaxUnrest.burden): the share of wages (a third while the
     * treasury is full and takes none), the head tax and the levy against a week's wage, a third of the toll (it falls on the
     * few who sell), [policylab] and the new taxes: the sales tax (most of it falls on the shopper), the land tax against a
     * week's wage of the households that own, a fifth of the luxury tax.
     */
    public static int burden(double wagePct, boolean taxing, int head, int levy, double weekWage, int tollPct,
                             int salesPct, double landPerHead, int luxuryPct) {
        double b = wagePct * (taxing ? 1.0 : 0.3)
            + 100.0 * (head + levy + landPerHead) / Math.max(1.0, weekWage)
            + tollPct / 3.0
            + salesPct * 0.6
            + luxuryPct / 5.0;
        return (int) Math.round(b);
    }

    /**
     * Where the unrest heads (TaxUnrest.daily): the burden over ten, heavier where the folk care for their wages and leisure,
     * lighter under a lord; the folk in arrears; wages paid short; a levy with no war; a revolt feeding on itself.
     */
    public static int unrestTarget(int burden, double caringShare, boolean lord, int arrearsFolk, int payShare, boolean levyNoWar, boolean revolt) {
        int target = 0;
        double heavy = Math.max(0, Math.min(45, (burden - 10) * 2.5));
        if (heavy > 0) {
            heavy *= 0.8 + 0.6 * caringShare;
            if (lord) heavy *= 0.85;
            target += (int) Math.round(heavy);
        }
        if (arrearsFolk > 0) target += Math.min(15, arrearsFolk * 3);
        if (payShare >= 0 && payShare < 100) target += (100 - payShare) / 4;
        if (levyNoWar) target += 6;
        if (revolt) target += 8;
        return target;
    }

    /** A morning's move of the unrest toward its target: at most ten up, eight down, kept nought to a hundred. */
    public static int unrestStep(int before, int target) {
        int u = before + Math.max(-TaxUnrest.FALL, Math.min(TaxUnrest.RISE, target - before));
        return Math.max(0, Math.min(100, u));
    }

    /** The town's mood off the unrest (TaxUnrest.contentment): a point lost in eight, light taxes a little liked. */
    public static int unrestContentment(int unrest, int burden) {
        int n = -Math.min(10, unrest / 8);
        if (unrest < 15 && burden <= 12) n += 2;
        return n;
    }

    /** How hard the taxes push a folk to leave (RealmLinks.taxPush): nothing below grumbling. */
    public static int taxPush(int unrest) {
        return unrest < TaxUnrest.GRUMBLE ? 0 : (unrest - 30) / 3;
    }

    /**
     * How hard the income tax on its own wage pushes a working folk to go (Migration.push): nothing while it takes under
     * fifteen in the hundred of the wage, then a point for every two over, half as much again for one who cares most for
     * its wealth; twenty-five at most. {@code taxed}: whether the tax reaches this wage at all today.
     */
    public static int wageBite(Schedule s, int wageCoins, boolean elder, boolean newcomer, boolean taxed, boolean wealthMinded) {
        if (!taxed || wageCoins <= 0) return 0;
        double pct = 100.0 * taxHundredths(s, wageCoins, elder, newcomer) / (wageCoins * 100.0);
        if (pct <= 15) return 0;
        double p = (pct - 15) / 2.0 * (wealthMinded ? 1.5 : 1.0);
        return (int) Math.min(25, Math.round(p));
    }

    /**
     * The chance in the hundred that a folk short of comfort keeps its coin today instead of spending it (TaxBook.holdsBack):
     * three in the hundred for each point of burden over eight, a quarter more for one in arrears, sixty at most.
     */
    public static int holdBackPct(int burden, boolean arrears) {
        int pressure = Math.max(0, burden - 8) * 3 + (arrears ? 25 : 0);
        return Math.max(0, Math.min(60, pressure));
    }

    /**
     * The share of a tax owed that slips away (a seller who does not quite declare its takings, a buyer who goes round the
     * back): nought under a tenth, rising with the rate past it, held down by the watch (its level 0 to 1.25) and a
     * hard-handed regime.
     */
    public static double evasion(int ratePct, double watchLevel) {
        if (ratePct <= 10) return 0;
        double e = Math.pow((ratePct - 10) / 50.0, 1.4) * 0.6;
        e *= 1.25 - 0.5 * Math.max(0, Math.min(1.25, watchLevel));
        return Math.max(0, Math.min(0.5, e));
    }

    /**
     * How much slower a working folk goes for a steep marginal rate, in the hundred (VillageFolkEntity.villageWorkPercent):
     * nothing to a quarter, then a point for every two over, more where the town cares for its leisure; ten at most.
     */
    public static int workDrag(int marginalPct, double leisureShare) {
        if (marginalPct <= 25) return 0;
        double d = (marginalPct - 25) / 2.0 * (0.6 + 0.8 * leisureShare);
        return (int) Math.min(10, Math.round(d));
    }

    // ================================================================== prices and shortages

    /**
     * A price capped at {@code capPct} of its worth while the free price stands at {@code freePct}: what the bakers still
     * bring to market (their supply falls as the cap bites under their cost) against what is asked for (more, at the lower
     * price). Returns {supply share, demand share, shortage share of demand} (shares of the uncapped trade).
     */
    public static double[] capped(int capPct, int freePct) {
        if (capPct <= 0 || capPct >= freePct) return new double[]{ 1, 1, 0 };
        double r = capPct / (double) freePct;
        double supply = Math.pow(r, 1.6);
        double demand = Math.pow(r, -0.4);
        double shortage = Math.max(0, (demand - supply) / demand);
        return new double[]{ supply, demand, shortage };
    }

    /** The fire odds a building code leaves (FireSafety.spark): none, the plain code, the strict code. */
    public static double fireFactor(int code) {
        return switch (Math.max(0, Math.min(2, code))) {
            case 1 -> 0.65;
            case 2 -> 0.4;
            default -> 1.0;
        };
    }

    /** What a building code adds to what a new building costs the town, in the hundred. */
    public static int codeCostPct(int code) {
        return switch (Math.max(0, Math.min(2, code))) {
            case 1 -> 8;
            case 2 -> 18;
            default -> 0;
        };
    }

    // ================================================================== investment

    /** The net present value of so many weeks' cash (index 0 is now), at a yearly rate in basis points (a year of 52 weeks). */
    public static double npv(double[] weekly, int yearRateBp) {
        double r = Math.pow(1 + yearRateBp / 10000.0, 1 / 52.0) - 1;
        double v = 0, f = 1;
        for (double c : weekly) {
            v += c / f;
            f *= 1 + r;
        }
        return v;
    }

    /** The first week by which the running total turns from owing to paid back (-1 never). */
    public static int paybackWeek(double[] weekly) {
        double run = 0;
        boolean wasNeg = false;
        for (int i = 0; i < weekly.length; i++) {
            run += weekly[i];
            if (run < 0) wasNeg = true;
            if (wasNeg && run >= 0) return i;
        }
        return wasNeg ? -1 : 0;
    }

    /** The yearly rate (basis points) at which the value is nought, by halving; -1 if it never pays at any rate. */
    public static int irrBp(double[] weekly) {
        if (npv(weekly, 0) <= 0) return -1;
        int lo = 0, hi = 100000;
        if (npv(weekly, hi) > 0) return hi;
        for (int i = 0; i < 40 && hi - lo > 1; i++) {
            int mid = (lo + hi) / 2;
            if (npv(weekly, mid) > 0) lo = mid; else hi = mid;
        }
        return lo;
    }

    /**
     * A project's weekly cash: the cost paid over its build weeks (from a bond or a loan, the coupon instead, and the
     * principal at the end of the horizon), then the upkeep against the returns, which ramp up over a few weeks once built.
     */
    public static double[] projectCash(int cost, int buildWeeks, int upkeepWeek, int returnWeek, int horizon, int funding, int rateBp) {
        double[] c = new double[Math.max(1, horizon)];
        int bw = Math.max(1, buildWeeks);
        double weekRate = rateBp / 10000.0 / 52.0;
        for (int w = 0; w < c.length; w++) {
            if (funding == 0) {
                if (w < bw) c[w] -= cost / (double) bw;
            } else {
                // Borrowed: the coupon (a bond) or the instalment of a loan paid over the horizon.
                if (funding == 1) {
                    c[w] -= cost * weekRate;
                    if (w == c.length - 1) c[w] -= cost;
                } else {
                    double n = c.length;
                    double pay = weekRate <= 0 ? cost / n : cost * weekRate / (1 - Math.pow(1 + weekRate, -n));
                    c[w] -= pay;
                }
            }
            if (w >= bw) {
                double ramp = Math.min(1.0, (w - bw + 1) / 4.0);
                c[w] += returnWeek * ramp - upkeepWeek;
            }
        }
        return c;
    }

    // ================================================================== the cost models

    /** An allowance paid each day to so many: a week's cost, coins. */
    public static int allowanceWeek(int heads, int coinsADay) {
        return Math.max(0, heads) * Math.max(0, coinsADay) * 7;
    }

    /** A grant paid once to each of so many expected a week: the week's expected cost, coins. */
    public static int grantWeek(double expectedAWeek, int coinsEach) {
        return (int) Math.round(Math.max(0, expectedAWeek) * Math.max(0, coinsEach));
    }

    /** A fee of so much a week from each of so many payers, less what slips away: the week's take, coins. */
    public static int feeWeek(int payers, int coins, double evasion) {
        return (int) Math.round(Math.max(0, payers) * Math.max(0, coins) * (1 - evasion));
    }

    /** A share of a base, less what slips away: coins. */
    public static int shareOf(double base, int pct, double evasion) {
        return (int) Math.round(Math.max(0, base) * Math.max(0, pct) / 100.0 * (1 - evasion));
    }

    /** What a minimum wage costs the town's purse a week: the shortfall of every hand paid under it, coins. */
    public static int floorCost(int[] wages, int floor) {
        long n = 0;
        for (int w : wages) if (w > 0 && w < floor) n += floor - w;
        return (int) (n * 7);
    }

    // ================================================================== calibration and bands

    /** The bias carried after one more forecast is checked: a fifth of the way toward the new error (an even average). */
    public static double bias(double was, double error) {
        return was + (error - was) * 0.2;
    }

    /** How near a forecast came, in the hundred (100 dead on): one less its error against the larger of the two. */
    public static int accuracy(double forecast, double actual) {
        double d = Math.max(Math.abs(actual), Math.max(Math.abs(forecast), 1.0));
        return (int) Math.max(0, Math.round(100 - 100 * Math.abs(actual - forecast) / d));
    }

    /** The value at a share {@code q} (0 to 1) of the way up a sorted copy. */
    public static double quantile(double[] xs, double q) {
        if (xs.length == 0) return 0;
        double[] s = xs.clone();
        Arrays.sort(s);
        double pos = Math.max(0, Math.min(1, q)) * (s.length - 1);
        int i = (int) Math.floor(pos);
        double f = pos - i;
        return i + 1 < s.length ? s[i] * (1 - f) + s[i + 1] * f : s[i];
    }

    /** The points along a sweep at which the curve is highest: their indices, the best first (ties keep the lower rate). */
    public static int argMax(double[] ys) {
        int best = 0;
        for (int i = 1; i < ys.length; i++) if (ys[i] > ys[best] + 1e-9) best = i;
        return best;
    }

    /** The run of points whose values all stay at or under {@code most}, as {from, to} indices (the widest), or {-1,-1}. */
    public static int[] safeRange(double[] ys, double most) {
        int bestFrom = -1, bestTo = -1, from = -1;
        for (int i = 0; i <= ys.length; i++) {
            boolean ok = i < ys.length && ys[i] <= most;
            if (ok && from < 0) from = i;
            if (!ok && from >= 0) {
                if (bestFrom < 0 || i - 1 - from > bestTo - bestFrom) { bestFrom = from; bestTo = i - 1; }
                from = -1;
            }
        }
        return new int[]{ bestFrom, bestTo };
    }

    /** The values of a range, in steps: {from, from+step, ..., to}. */
    public static int[] steps(int from, int to, int step) {
        List<Integer> out = new ArrayList<>();
        int s = Math.max(1, step);
        for (int v = from; v <= to; v += s) out.add(v);
        if (out.isEmpty() || out.get(out.size() - 1) != to) out.add(to);
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }
}
