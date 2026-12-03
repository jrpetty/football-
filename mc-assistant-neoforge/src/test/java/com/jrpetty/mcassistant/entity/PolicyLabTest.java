package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [policylab] The Policy Lab's sums, checked without a world: the income tax's bands to the hundredth, the schedule's
 * round trip, net present value, payback and yield, that a forecast never moves the copy it was run on and gives the same
 * answer for the same seed, that a sweep of the income tax rises to a peak and falls (the folk holding back, slipping
 * past the collector, leaving), and that leaders of different minds want different things.
 */
class PolicyLabTest {

    // ------------------------------------------------------------------ the brackets

    @Test
    void bracketsAreExact() {
        PolicyMath.Schedule s = PolicyMath.Schedule.bands(2, 10, 4, 20);   // nothing to 2c, 10% to 4c, 20% above
        assertEquals(0, PolicyMath.taxHundredths(s, 1, false, false));
        assertEquals(0, PolicyMath.taxHundredths(s, 2, false, false));
        assertEquals(10, PolicyMath.taxHundredths(s, 3, false, false));       // 1c in the middle band at 10%
        assertEquals(20, PolicyMath.taxHundredths(s, 4, false, false));
        assertEquals(40, PolicyMath.taxHundredths(s, 5, false, false));       // 2c at 10% and 1c at 20%
        assertEquals(20 + 6 * 20, PolicyMath.taxHundredths(s, 10, false, false));
        // an allowance of half a coin off the top: 4.5c taxed, so 2c at 10% and 0.5c at 20%
        PolicyMath.Schedule a = s.withExemptions(50, true, true);
        assertEquals(30, PolicyMath.taxHundredths(a, 5, false, false));
        assertEquals(0, PolicyMath.taxHundredths(a, 5, true, false), "the old let off");
        assertEquals(0, PolicyMath.taxHundredths(a, 5, false, true), "a newcomer let off");
        // flat: a tenth of three coins is thirty hundredths; the marginal and the average
        PolicyMath.Schedule f = PolicyMath.Schedule.flat(10);
        assertEquals(30, PolicyMath.taxHundredths(f, 3, false, false));
        assertEquals(20, PolicyMath.marginalPct(s, 4));
        assertEquals(10, PolicyMath.marginalPct(s, 3));
        assertEquals(8.0, PolicyMath.averagePct(s, 5), 1e-9);
        assertEquals(20, s.topRate());
        assertEquals(10, f.topRate());
    }

    @Test
    void scheduleRoundTrips() {
        PolicyMath.Schedule s = PolicyMath.Schedule.bands(3, 12, 7, 25).withExemptions(75, true, false);
        PolicyMath.Schedule back = PolicyMath.Schedule.decode(s.encode(), 10);
        assertTrue(back.progressive());
        assertArrayEquals(s.edges(), back.edges());
        assertArrayEquals(s.rates(), back.rates());
        assertEquals(75, back.allowance());
        assertTrue(back.elders());
        for (int w = 0; w <= 20; w++) assertEquals(PolicyMath.taxHundredths(s, w, false, false), PolicyMath.taxHundredths(back, w, false, false));
        assertEquals(10, PolicyMath.Schedule.decode("rubbish", 10).flat());
        assertEquals("nothing to 3c a day, 12% to 7c a day, 25% above; the first 0.75c free; the old let off", s.words());
    }

    // ------------------------------------------------------------------ investment

    @Test
    void npvPaybackAndYieldAreRight() {
        double[] cash = { -100, 60, 60 };
        assertEquals(20.0, PolicyMath.npv(cash, 0), 1e-9);
        double r = Math.pow(1.10, 1 / 52.0) - 1;
        assertEquals(-100 + 60 / (1 + r) + 60 / Math.pow(1 + r, 2), PolicyMath.npv(cash, 1000), 1e-9);
        assertEquals(2, PolicyMath.paybackWeek(cash));
        assertEquals(-1, PolicyMath.paybackWeek(new double[]{ -100, 10, 10 }));
        double[] year = new double[53];
        year[0] = -100;
        for (int w = 1; w < year.length; w++) year[w] = 2.2;
        int irr = PolicyMath.irrBp(year);
        assertTrue(irr > 0 && irr < 100000, "a yield inside the range: " + irr);
        assertEquals(0.0, PolicyMath.npv(year, irr), 0.05, "the yield makes the value nought");
        assertEquals(-1, PolicyMath.irrBp(new double[]{ -100, 10, 10 }));
        // a project paid in cash over its build: the cost out, then the returns ramped in, less the upkeep
        double[] p = PolicyMath.projectCash(120, 4, 2, 10, 20, 0, 500);
        double built = 0;
        for (int w = 0; w < 4; w++) built += p[w];
        assertEquals(-120.0, built, 1e-9);
        assertEquals(10 * 0.25 - 2, p[4], 1e-9);
        assertEquals(10 - 2, p[10], 1e-9);
        // with bonds: the coupon each week and the face at the end
        double[] b = PolicyMath.projectCash(100, 2, 0, 0, 10, 1, 520);
        assertEquals(-100 * 0.052 / 52, b[0], 1e-9);
        assertEquals(-100 * 0.052 / 52 - 100, b[9], 1e-9);
    }

    // ------------------------------------------------------------------ the model

    /** A town of forty: a dozen of the town's own hands, twenty at six firms, the old and the young, a full treasury. */
    static TownModel.Snapshot town() {
        TownModel.Snapshot s = new TownModel.Snapshot();
        s.town = "Testby";
        s.treasury = 400;
        s.unrest = 5;
        s.contentment = 60;
        s.approval = 55;
        s.livingWage = 2;
        s.housing = 46;
        s.food = 60;
        s.foodWant = 40;
        s.arrivalsWeek = 0.6;
        s.birthsWeek = 0.3;
        s.deathsWeek = 0.1;
        s.foundedWeek = 0.25;
        s.crimeWeek = 1;
        s.otherInDay = 60;                                                  // what keeps the town's own hands paid: its stalls, its rents
        s.deptOutDay = 4;
        s.tollBaseWeek = 120;
        s.retailWeek = 200;
        for (int i = 0; i < 6; i++) {
            TownModel.Firm m = new TownModel.Firm();
            m.name = "firm " + i;
            m.consumer = i % 2 == 0;
            m.producer = i % 2 == 1;
            m.industry = i;
            m.cash = 3000;
            m.revDay = 4200;
            m.cogsDay = 1300;
            s.firms.add(m);
        }
        for (int i = 0; i < 40; i++) {
            TownModel.Folk f = new TownModel.Folk();
            if (i < 4) f.child = true;
            else if (i < 8) f.elder = true;
            else {
                f.working = true;
                f.employer = i < 20 ? TownModel.TOWN : (i - 20) % 6;
                f.wage = 3 + i % 4;
                f.industry = i % 12;
            }
            f.purse = 20 + i % 7;
            f.tier = 2;
            f.tierAtStart = 2;
            f.top = i % 7;
            f.mood = 60;
            f.ties = 6 + i % 5;
            f.spendDay = f.elder ? 0.5 : 2;
            s.folk.add(f);
        }
        s.now.wage = PolicyMath.Schedule.flat(10);
        s.now.wageReach = 1;
        return s;
    }

    static String fingerprint(TownModel.Snapshot s) {
        StringBuilder sb = new StringBuilder();
        sb.append(s.treasury).append(',').append(s.debt).append(',').append(s.unrest).append(',').append(s.cpi).append(',').append(s.folk.size()).append(';');
        for (TownModel.Folk f : s.folk) sb.append(f.purse).append(f.mood).append(f.working).append(f.employer).append(f.wage).append(f.gone).append(f.tier).append(f.carry).append('|');
        for (TownModel.Firm m : s.firms) sb.append(m.cash).append(m.open).append(m.lossDays).append(m.ageDays).append('|');
        sb.append(s.now.wage.encode()).append(s.now.sales);
        return sb.toString();
    }

    @Test
    void aForecastNeverMovesItsCopy() {
        TownModel.Snapshot s = town();
        String before = fingerprint(s);
        TownModel.Knobs k = s.now.copy();
        k.sales = 15;
        k.oldAge = 2;
        k.wage = PolicyMath.Schedule.flat(40);
        TownModel.forecast(s, k, 12, 4, 99);
        TownModel.forecast(s, s.now, 52, 2, 7);
        assertEquals(before, fingerprint(s), "the snapshot is as it was");
        assertEquals(10, s.now.wage.flat(), "its knobs too");
    }

    @Test
    void theSameSeedGivesTheSameForecast() {
        TownModel.Snapshot s = town();
        TownModel.Forecast a = TownModel.forecast(s, s.now, 12, 3, 42), b = TownModel.forecast(s, s.now, 12, 3, 42);
        for (String m : TownModel.METRICS) assertArrayEquals(a.mid[TownModel.metric(m)], b.mid[TownModel.metric(m)], 1e-12, m);
        // the band holds the middle
        for (int w = 0; w <= 12; w++) assertTrue(a.lo[TownModel.metric("treasury")][w] <= a.mid("treasury", w) + 1e-9 && a.mid("treasury", w) <= a.hi[TownModel.metric("treasury")][w] + 1e-9);
    }

    @Test
    void anAllowanceCostsWhatItsCostModelSays() {
        // The old-age allowance's cost on paper (four of the old, two coins a day, seven days) against the model's own spending.
        TownModel.Snapshot s = town();
        TownModel.Knobs k = s.now.copy();
        k.oldAge = 2;
        TownModel.Forecast base = TownModel.forecast(s, s.now, 4, 1, 3), with = TownModel.forecast(s, k, 4, 1, 3);
        double paid = with.mid("elderPurse", 1);
        assertEquals(PolicyMath.allowanceWeek(4, 2), paid, 0.01, "the first week's allowance");
        assertTrue(with.mid("treasury", 1) < base.mid("treasury", 1));
    }

    @Test
    void aStarvedWatchRaisesTheForecastsCrimeAndSavesItsCoin() {
        // [glue5] The departments read through ServicesMath: the watch voted half its need buys half the level, a fifth a day.
        TownModel.Snapshot s = town();
        for (int i = 0; i < TownModel.DEPTS; i++) { s.svcNeed[i] = 70; s.svcVoted[i] = 70; s.svcOwn[i] = 20; s.svcPosts[i] = 50; }
        s.crimeWeek = 6;
        TownModel.Knobs half = s.now.copy();
        half.svc[TownModel.D_WATCH] = 50;
        assertEquals(35, TownModel.svcCoins(s, s.now, TownModel.D_WATCH, 50));
        TownModel.Forecast base = TownModel.forecast(s, s.now, 6, 6, 5), with = TownModel.forecast(s, half, 6, 6, 5);
        assertTrue(with.avg("crime") > base.avg("crime") * 1.1, "crime up as the watch falls: " + base.avg("crime") + " -> " + with.avg("crime"));
        assertTrue(with.mid("spending", 1) < base.mid("spending", 1), "and its coin saved");
        assertEquals(-2, ServicesMath.contentPoints(new double[]{ 0.5, 1, 1, 1, 1, 1 }, new boolean[]{ true, true, true, true, true, true }));
    }

    @Test
    void aWaryHouseholdSpendsLess() {
        // [glue5] Confidence's sums, as the model reads them: the settled spend as they do, the wary hold back, the sure spend more.
        assertEquals(1.0, ConfidenceMath.spendShare(ConfidenceMath.WARY, false), 1e-9);
        assertTrue(ConfidenceMath.spendShare(30, false) < ConfidenceMath.spendShare(30, true));
        assertTrue(ConfidenceMath.spendShare(30, false) < 1 && ConfidenceMath.spendShare(80, false) > 1);
        assertEquals(ConfidenceMath.SETTLED - 20, ConfidenceMath.target(ConfidenceMath.OUT_OF_WORK, 0, 0, 0, 0, 0), 1e-9);
    }

    @Test
    void theIncomeTaxSweepRisesAndFalls() {
        TownModel.Snapshot s = town();
        int[] rates = PolicyMath.steps(0, 60, 5);
        double[] rev = new double[rates.length];
        for (int i = 0; i < rates.length; i++) {
            TownModel.Knobs k = s.now.copy();
            k.wage = PolicyMath.Schedule.flat(rates[i]);
            TownModel.Forecast f = TownModel.forecast(s, k, 12, 3, 11);
            rev[i] = f.tail("wageTax", 4);
        }
        int best = PolicyMath.argMax(rev);
        assertTrue(rev[0] < 0.5, "no tax, no take: " + Arrays.toString(rev));
        assertTrue(best > 0 && best < rates.length - 1, "the take peaks short of the top rate: " + Arrays.toString(rev));
        assertTrue(rev[rev.length - 1] < rev[best] * 0.97, "and falls after it: " + Arrays.toString(rev));
        assertTrue(rev[2] > rev[1] && rev[3] > rev[2], "it rises at first: " + Arrays.toString(rev));
    }

    @Test
    void aSalesTaxCutsTheShopping() {
        TownModel.Snapshot s = town();
        TownModel.Knobs k = s.now.copy();
        k.sales = 20;
        TownModel.Forecast base = TownModel.forecast(s, s.now, 8, 3, 5), with = TownModel.forecast(s, k, 8, 3, 5);
        assertTrue(with.avg("salesTax") > 0);
        assertTrue(with.end("unrest") > base.end("unrest"), "a fifth on every sale is felt");
    }

    // ------------------------------------------------------------------ behaviour sums

    @Test
    void evasionCapAndUnrestBehave() {
        assertEquals(0.0, PolicyMath.evasion(10, 1.0));
        assertTrue(PolicyMath.evasion(40, 1.0) > PolicyMath.evasion(20, 1.0));
        assertTrue(PolicyMath.evasion(40, 1.25) < PolicyMath.evasion(40, 0.4), "a strong watch holds it down");
        assertTrue(PolicyMath.evasion(100, 0) <= 0.5);
        double[] c = PolicyMath.capped(80, 100);
        assertTrue(c[0] < 1 && c[1] > 1 && c[2] > 0, "a cap under the free price: less baked, more wanted, a queue");
        assertArrayEquals(new double[]{ 1, 1, 0 }, PolicyMath.capped(120, 100), 1e-9);
        assertEquals(0, PolicyMath.unrestTarget(10, 0.5, false, 0, 100, false, false));
        assertTrue(PolicyMath.unrestTarget(30, 0.5, false, 0, 100, false, false) > PolicyMath.unrestTarget(30, 0.5, true, 0, 100, false, false), "a lordship's folk bear it");
        assertEquals(10, PolicyMath.unrestStep(0, 50));
        assertEquals(42, PolicyMath.unrestStep(50, 0));
        assertEquals(0, PolicyMath.taxPush(39));
        assertEquals(15, PolicyMath.taxPush(75));
        assertEquals(60, PolicyMath.holdBackPct(80, true));
        assertEquals(0.4, PolicyMath.fireFactor(2), 1e-9);
        assertEquals(1, PolicyMath.argMax(new double[]{ 1, 3, 3, 2 }));
        assertArrayEquals(new int[]{ 2, 4 }, PolicyMath.safeRange(new double[]{ 1, 1, 0, 0, 0, 1 }, 0));
    }

    // ------------------------------------------------------------------ leaders by their minds

    @Test
    void leadersWantWhatLeansTheirWay() {
        TownModel.Knobs now = new TownModel.Knobs();
        TownModel.Knobs deal = now.copy(), tariff = now.copy(), wall = now.copy(), oldAge = now.copy(), closed = now.copy();
        deal.tradeDeal = 1;
        tariff.tariff = 20;
        wall.wallUpkeep = 8;
        wall.svc[TownModel.D_WATCH] = 130;
        oldAge.oldAge = 2;
        closed.borders = 1;
        int[] none = new int[7];
        int[] merchant = { 10, 10, 10, 10, 10, 10, 10 }, soldier = merchant.clone(), carer = merchant.clone();
        merchant[TownModel.V_WEALTH] = 90;
        soldier[TownModel.V_SAFETY] = 90;
        carer[TownModel.V_HOMES] = 80;
        carer[TownModel.V_FOOD] = 80;
        // by its own values
        assertTrue(PolicyLeanings.leaderWants(none, merchant, 0, false, false, deal, now) > PolicyLeanings.leaderWants(none, merchant, 0, false, false, tariff, now),
            "a money-minded leader wants the trade deal, not the tariff");
        assertTrue(PolicyLeanings.leaderWants(none, soldier, 0, false, false, wall, now) > PolicyLeanings.leaderWants(none, merchant, 0, false, false, wall, now),
            "a safety-minded leader wants the wall and the watch more than a merchant does");
        assertTrue(PolicyLeanings.leaderWants(none, carer, 0, false, false, oldAge, now) > PolicyLeanings.leaderWants(none, merchant, 0, false, false, oldAge, now),
            "a leader who cares for homes and food wants the old looked after");
        // by the town's ethos: an open town against a closed one, a mercantile one against a self-reliant one
        int[] open = new int[7], shut = new int[7], trading = new int[7], selfReliant = new int[7];
        open[PolicyLeanings.A_DOORS] = 80;
        shut[PolicyLeanings.A_DOORS] = -80;
        trading[PolicyLeanings.A_TRADE] = 80;
        selfReliant[PolicyLeanings.A_TRADE] = -80;
        assertTrue(PolicyLeanings.fit(shut, closed, now) > PolicyLeanings.fit(open, closed, now), "a closed town likes its borders shut");
        assertTrue(PolicyLeanings.fit(selfReliant, tariff, now) > 0 && PolicyLeanings.fit(trading, tariff, now) < 0, "the tariff: liked by the self-reliant, not by the traders");
        // a party of low taxes against one of high
        TownModel.Knobs taxUp = now.copy();
        taxUp.sales = 10;
        assertTrue(PolicyLeanings.leaderWants(none, null, -2, false, false, taxUp, now) < PolicyLeanings.leaderWants(none, null, 2, false, false, taxUp, now));
        // a folk: the old glad of their allowance, a hand sore of a sales tax
        TownModel.Folk elder = new TownModel.Folk();
        elder.elder = true;
        TownModel.Folk hand = new TownModel.Folk();
        hand.working = true;
        hand.wage = 3;
        hand.top = TownModel.V_WEALTH;
        assertTrue(PolicyLeanings.folkMood(oldAge, now, elder) >= 2);
        assertTrue(PolicyLeanings.folkMood(taxUp, now, hand) < 0);
    }
}
