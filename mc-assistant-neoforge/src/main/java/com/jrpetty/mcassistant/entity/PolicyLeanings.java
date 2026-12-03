package com.jrpetty.mcassistant.entity;

/**
 * [policylab] How the policies lean, in one table the live game, the model and the leaders all read.
 *
 * <p><b>Along the town's seven axes</b> (Ethos: mercantile, martial, devout, learned, open, traditional, egalitarian), each
 * policy pulls one way or another: a tariff toward the self-reliant end, a curfew toward the martial and the hierarchical, a
 * festival toward the worldly, free school meals toward the learned, a minimum wage and an old-age allowance toward the
 * egalitarian, many changes at once toward the forward-looking. The town likes what leans its own way (MindPolicy's
 * levers, the approval), and a leader of a given mind wants what leans its way (PolicyBook.choose).
 *
 * <p><b>Each folk by its nature</b>: what it cares for (Values) and its lot (old, newly come, owning a firm or a house, out of
 * work) make it glad or sore of a policy: the old of the allowance, the hands of a minimum wage and the owners not, the
 * merry of a holiday and against a curfew, the careful of the watch. A few points of spirits, never more than eight.
 */
public final class PolicyLeanings {

    private PolicyLeanings() {}

    public static final int AXES = 7;
    public static final int A_TRADE = 0, A_WAR = 1, A_FAITH = 2, A_LEARNING = 3, A_DOORS = 4, A_WAYS = 5, A_RANK = 6;

    /** Where a set of policies leans on each axis, -1 to 1 roughly (toward the axis's first-named end). */
    public static double[] axes(TownModel.Knobs k) {
        double[] a = new double[AXES];
        // trade
        a[A_TRADE] += -k.tariff / 20.0 - k.embargo * 0.6 + k.tradeDeal * 0.5 - k.licence / 6.0 - (k.sales + k.profits) / 80.0 + k.marketDays * 0.15
            - (k.breadCap > 0 ? 0.3 : 0) + (k.guildFloor == 1 ? -0.2 : 0) + (k.startupGrant > 0 ? 0.2 : 0) + (k.newFirmBreakWeeks > 0 ? 0.2 : 0)
            - k.harbour / 40.0;
        // war
        a[A_WAR] += (k.watchPay - 100) / 40.0 + (k.svc[TownModel.D_WATCH] - 100) / 80.0 + k.wallUpkeep / 10.0 + k.conscription * 0.5 + k.curfew * 0.3 + k.levy * 0.1
            + k.militia * 0.1 + Math.min(0.3, k.warChest / 500.0);
        // faith
        a[A_FAITH] += k.drink * 0.3 - Math.min(0.6, k.festival / 20.0) - k.holidays * 0.05 + k.curfew * 0.1;
        // learning
        a[A_LEARNING] += k.schoolMeals * 0.4 + k.apprenticeSubsidy * 0.25 + (k.childLabour - 1) * 0.4 + (k.svc[TownModel.D_SCHOOL] - 100) / 100.0;
        // [glue5] the streets toward trade, the upkeep toward the old ways (as Appropriations.Dept's leanings)
        a[A_TRADE] += (k.svc[TownModel.D_STREETS] - 100) / 150.0;
        a[A_WAYS] += (k.svc[TownModel.D_UPKEEP] - 100) / 150.0;
        // doors
        a[A_DOORS] += (k.borders == 1 ? -0.8 : 0.3) + Math.min(0.5, k.homestead / 20.0) - k.embargo * 0.3 - k.tariff / 40.0;
        // rank: what is shared out, and how evenly the taxes fall
        double prog = k.wage.progressive() ? 0.4 : 0;
        a[A_RANK] += prog + (k.minWage > 0 ? 0.3 : 0) + Math.min(0.5, k.oldAge * 0.2) + (k.rentCap < 100 ? 0.3 : 0) + (k.publicHousing > 0 ? 0.3 : 0)
            + (k.svc[TownModel.D_RELIEF] - 100) / 100.0 + k.sickPay * 0.3 + k.luxury / 40.0 + baths(k) * 0.1 - k.curfew * 0.2 + (k.breadCap > 0 ? 0.2 : 0) + (k.maxHours > 0 ? 0.2 : 0) - k.head / 6.0;
        return a;
    }

    /** How many of the policies stand otherwise than the town's now (each a change from the hall: the forward-looking's pull). */
    public static int changes(TownModel.Knobs k, TownModel.Knobs now) {
        int n = 0;
        for (var e : k.values.entrySet()) {
            Integer was = now.values.get(e.getKey());
            if (was != null && !was.equals(e.getValue())) n++;
        }
        return n;
    }

    /**
     * The fit of a set of policies with a town of these leanings (-100 to 100 a lean, as TownMind keeps them), in points of
     * approval: what leans the town's way counts for it, against it otherwise; and many changes cost a traditional town.
     */
    public static double fit(int[] ethos, TownModel.Knobs k, TownModel.Knobs now) {
        if (ethos == null || ethos.length < AXES) return 0;
        double[] a = axes(k);
        double f = 0;
        for (int i = 0; i < AXES; i++) f += ethos[i] / 100.0 * a[i] * 6;
        f -= ethos[A_WAYS] / 100.0 * changes(k, now) * 1.5;
        return f;
    }

    /** The change in approval a set of policies makes against the town's own, for the model (its ethos kept on the snapshot). */
    public static double fitDelta(TownModel.Knobs k, TownModel.Knobs now) {
        int[] e = ethos(now);
        return Math.max(-15, Math.min(15, fit(e, k, now) - fit(e, now, now)));
    }

    /** The town's leanings, carried on its knobs as values "ethos.0" to "ethos.6" (TownSnapshot puts them there). */
    static int[] ethos(TownModel.Knobs now) {
        int[] e = new int[AXES];
        for (int i = 0; i < AXES; i++) {
            Integer v = now.values.get("ethos." + i);
            e[i] = v == null ? 0 : v;
        }
        return e;
    }

    /**
     * A folk's own view of the policies against the town's now, in points of spirits (-8 to 8): by what it cares for and its
     * lot. The live mood hook (PolicyBook.mood) and the model both call it.
     */
    public static double folkMood(TownModel.Knobs k, TownModel.Knobs now, TownModel.Folk f) {
        if (f.child) return 0;
        double m = 0;
        int top = f.top;
        boolean hand = f.working && !f.owner;
        // pay and hours
        if (k.minWage > now.minWage && hand && f.tier <= 1) m += 2;
        if (k.minWage > now.minWage && f.owner) m -= 2;
        if (k.maxHours > 0 && now.maxHours == 0) m += hand ? 1 : f.owner ? -1 : 0;
        if (k.holidays > now.holidays) m += (hand ? 1.5 : 0) + (top == TownModel.V_LEISURE ? 1.5 : 0) - (f.owner ? 1 : 0);
        if (k.apprenticeSubsidy > now.apprenticeSubsidy && f.apprentice) m += 2;
        // what the treasury hands out
        if (k.oldAge > now.oldAge) m += f.elder ? Math.min(4, 2 + k.oldAge) : top == TownModel.V_WEALTH ? -0.5 : 0;
        if (k.schoolMeals > now.schoolMeals && (top == TownModel.V_HOMES || top == TownModel.V_FOOD)) m += 1.5;
        if (k.festival > now.festival) m += top == TownModel.V_LEISURE ? 2.5 : top == TownModel.V_TRADITION ? 1 : 0.5;
        if (k.homestead > now.homestead && f.newcomer) m += 3;
        if (k.publicHousing > now.publicHousing && top == TownModel.V_HOMES) m += 2;
        if (k.rentCap < now.rentCap && !f.ownsHouse) m += 1.5;
        if (k.startupGrant > now.startupGrant && top == TownModel.V_WEALTH) m += 1;
        if (k.subsidy > now.subsidy && k.subsidyIndustry >= 0 && f.industry == k.subsidyIndustry) m += 2;
        // the law
        if (k.curfew > now.curfew) m += top == TownModel.V_LEISURE ? -3 : top == TownModel.V_SAFETY ? 2 : -0.5;
        if (k.curfew < now.curfew) m += top == TownModel.V_LEISURE ? 2 : top == TownModel.V_SAFETY ? -1 : 0;
        if (k.drink > now.drink) m += top == TownModel.V_LEISURE ? -2 : top == TownModel.V_TRADITION ? 1 : 0;
        if (k.drink < now.drink) m += top == TownModel.V_LEISURE ? 2 : top == TownModel.V_TRADITION ? -1 : 0;
        if (k.conscription > now.conscription) m += top == TownModel.V_SAFETY ? 1 : -2;
        if (k.borders > now.borders) m += f.newcomer ? -4 : top == TownModel.V_TRADITION || top == TownModel.V_SAFETY ? 1 : 0;
        if (k.borders < now.borders) m += f.newcomer ? 2 : top == TownModel.V_TRADITION ? -1 : 0;
        if ((k.watchPay > now.watchPay || k.svc[TownModel.D_WATCH] > now.svc[TownModel.D_WATCH]) && top == TownModel.V_SAFETY) m += 2;
        // [glue5] the services, felt: the out of work and the poor of the relief, the sick-prone of sick pay, the regulars of the tavern
        int dRelief = k.svc[TownModel.D_RELIEF] - now.svc[TownModel.D_RELIEF];
        if (dRelief != 0 && (!f.working && !f.elder || f.tier == 0)) m += Math.max(-3, Math.min(3, dRelief / 20.0));
        if (k.sickPay > now.sickPay) m += f.working && !f.owner ? 1 : f.owner ? -0.5 : 0;
        if (k.shutTavern > now.shutTavern) m += top == TownModel.V_LEISURE ? -3 : top == TownModel.V_TRADITION ? 0.5 : -0.5;
        if (k.militia > now.militia) m -= (k.militia - now.militia) * (f.tier <= 1 ? 1.5 : 0.7);
        // the taxes, felt in the purse
        double wageNow = PolicyMath.averagePct(now.wage, Math.max(1, f.wage)), wageThen = PolicyMath.averagePct(k.wage, Math.max(1, f.wage));
        boolean taxedHere = f.employer == TownModel.TOWN || k.wageReach == 1;
        boolean taxedBefore = f.employer == TownModel.TOWN || now.wageReach == 1;
        double dw = (taxedHere ? wageThen : 0) - (taxedBefore ? wageNow : 0);
        if (f.working && Math.abs(dw) >= 2) m -= dw / 5.0 * (top == TownModel.V_WEALTH ? 2 : 1);
        if (k.sales != now.sales) m -= (k.sales - now.sales) / 5.0 * (top == TownModel.V_WEALTH ? 1.5 : 1);
        if (k.land > now.land && f.ownsHouse) m -= 1.5 * (k.land - now.land);
        if (k.head != now.head && f.working) m -= (k.head - now.head) * (f.tier <= 1 ? 1.5 : 0.7);
        if ((k.licence > now.licence || k.profits > now.profits + 5) && f.owner) m -= 2;
        if (k.luxury > now.luxury && f.tier >= 3) m -= 1.5;
        if (k.breadCap > 0 && now.breadCap == 0 && top == TownModel.V_FOOD) m += 1.5;
        if (baths(k) > baths(now)) m += f.elder || top == TownModel.V_HOMES ? 1.5 : top == TownModel.V_WEALTH ? -0.5 : 0.5;
        if (f.generous && (k.oldAge > now.oldAge || k.schoolMeals > now.schoolMeals)) m += 1;
        if (f.grumpy && m < 0) m *= 1.3;
        if (f.easygoing) m *= 0.7;
        return Math.max(-8, Math.min(8, m));
    }

    /**
     * How much a leader of these leanings, this nature and this party wants a set of policies against the town's now (its own
     * line, not the forecast): the town's ethos counted half, its own values and party line the rest. PolicyBook.choose adds
     * this to the forecast's sums.
     */
    public static double leaderWants(int[] ethos, int[] values, int partyTax, boolean generous, boolean easygoing, TownModel.Knobs k, TownModel.Knobs now) {
        double w = 0.5 * (fit(ethos, k, now) - fit(ethos, now, now));
        double[] a = axes(k), b = axes(now);
        if (values != null && values.length >= 7) {
            // A leader's values as a lean of its own: safety toward the martial, wealth toward the mercantile, progress toward
            // the learned and the forward-looking, homes and food toward the egalitarian, tradition toward the devout and the old ways.
            double[] lean = new double[AXES];
            lean[A_WAR] += values[TownModel.V_SAFETY] / 100.0;
            lean[A_TRADE] += values[TownModel.V_WEALTH] / 100.0;
            lean[A_LEARNING] += values[TownModel.V_PROGRESS] / 100.0;
            lean[A_WAYS] += (values[TownModel.V_TRADITION] - values[TownModel.V_PROGRESS]) / 100.0;
            lean[A_RANK] += (values[TownModel.V_HOMES] + values[TownModel.V_FOOD]) / 200.0;
            lean[A_FAITH] += (values[TownModel.V_TRADITION] - values[TownModel.V_LEISURE]) / 100.0;
            for (int i = 0; i < AXES; i++) w += lean[i] * (a[i] - b[i]) * 5;
        }
        // The party's line on the taxes: the tax take up or down.
        double take = taxTake(k) - taxTake(now);
        w += partyTax * take * 0.4;
        if (generous) w += (k.oldAge - now.oldAge) * 1.0 + (k.schoolMeals - now.schoolMeals) * 1.5 + (k.homestead - now.homestead) / 10.0;
        if (easygoing) w += (k.holidays - now.holidays) * 1.0 - (k.curfew - now.curfew) * 2;
        return w;
    }

    static int baths(TownModel.Knobs k) {
        return k.values.getOrDefault("baths", 0);
    }

    /** A rough measure of how hard the taxes take (for the party lines): the rates added up, each by its weight. */
    static double taxTake(TownModel.Knobs k) {
        return k.head * 3 + k.wage.topRate() / 2.0 + k.toll / 2.0 + k.profits / 3.0 + k.rates * 2 + k.sales / 1.5 + k.land * 2 + k.luxury / 4.0
            + k.tariff / 4.0 + k.harbour / 4.0 + k.licence * 2;
    }
}
