package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * [policylab] The treasurer's model of the town: a copy of the town as it stands (a Snapshot, taken by TownSnapshot from the
 * real purses, wages, firms, treasury, debts, prices, larder and moods), stepped day by day under a set of policies (Knobs),
 * with the live game's own sums where it has them (PolicyMath: the income tax schedule, the burden and the unrest, the
 * holding back, the evasion, the migration push, the price cap, the fire odds), and the town's own recent history for the
 * rest (how often firms open and close, how many come and go, how much crime and sickness a week).
 *
 * <p>Nothing here touches the world: it is plain data and arithmetic, so a forecast cannot move a coin, and it runs as well
 * in a test without a world as on the server. Chance (a firm founded, a folk who leaves, a fire) is rolled with a seeded
 * die, so the same snapshot, policies and seed give the same forecast every time; several seeds make the band.
 *
 * <p><b>A day</b>: the wages (the town's hands out of the treasury, short when it is empty, the share of wages kept back
 * while the treasury is under a week's wages, [policylab] and from every wage where the firms withhold it); the shopping
 * (each folk's day's spending, held back as the taxes bite, dearer by the sales tax, a slump's caution); the firms' takings,
 * costs and failures; the out of work and their relief; the town's other money in and out, the policies' own costs; the
 * prices; the unrest; the town's contentment and the folk's spirits; every other day, the one most minded to leave; the
 * week's newcomers, births and deaths, crime, sickness and fires; the town's own debts when its coin runs out.
 */
public final class TownModel {

    private TownModel() {}

    /** Wealth tiers, as Wealth.Tier: poor, getting by, comfortable, well off, wealthy. */
    public static final int TIERS = 5;
    public static final String[] TIER_WORDS = { "Poor", "Getting by", "Comfortable", "Well off", "Wealthy" };
    /** Values, as Values.Value: food, homes, progress, safety, wealth, leisure, tradition. */
    public static final int V_FOOD = 0, V_HOMES = 1, V_PROGRESS = 2, V_SAFETY = 3, V_WEALTH = 4, V_LEISURE = 5, V_TRADITION = 6;
    /** Industries, as IndustryWages.Industry (twelve), and the watch's own. */
    public static final int INDUSTRIES = 12, I_WATCH = 9, I_KITCHENS = 6, I_TRADE = 8;
    /** [glue5] The departments, as Appropriations.Dept: the watch, health, schooling, streets, upkeep, relief. */
    public static final int DEPTS = 6, D_WATCH = 0, D_HEALTH = 1, D_SCHOOL = 2, D_STREETS = 3, D_UPKEEP = 4, D_RELIEF = 5;
    /** Who pays a hand: the treasury, or none (out of work); a firm by its index. */
    public static final int TOWN = -1, NONE = -2;

    /** The weekly series a forecast carries, by name (the screen's charts and the calibration's keys). */
    public static final String[] METRICS = {
        "treasury", "debt", "revenue", "spending", "balance", "taxes", "pop", "jobs", "unemployed", "firms", "output", "cpi",
        "unemp", "approval", "contentment", "unrest", "crime", "sick", "fires", "arrivals", "departures", "spend", "takehome",
        "wageTax", "headTax", "toll", "profitsTax", "rates", "salesTax", "landTax", "luxuryTax", "duties", "fees", "shortage",
        "elderPurse", "founded", "closed", "rent", "reserve", "housing" };
    static final Map<String, Integer> INDEX = new HashMap<>();
    static {
        for (int i = 0; i < METRICS.length; i++) INDEX.put(METRICS[i], i);
    }

    public static int metric(String name) {
        Integer i = INDEX.get(name);
        if (i == null) throw new IllegalArgumentException("no metric " + name);
        return i;
    }

    // ================================================================== the copy of the town

    /** One folk as the model knows it. */
    public static final class Folk {
        public boolean child, elder, working, newcomer, ownsHouse, owner, apprentice, pupil, generous, grumpy, easygoing, gone;
        public int industry = -1;        // its trade's industry, or -1
        public int wage;                 // coins a day, as payday reckons it, before the tax
        public int employer = NONE;      // TOWN, NONE, or a firm's index
        public int purse, tier, top, mood = 55, ties, arrears;
        public boolean cheerful;          // [glue5] for its nerve (Confidence)
        public double conf = 56;          // [glue5] how sure it feels of the weeks ahead (Confidence), nought to a hundred
        double confStart = Double.NaN, confOffset;
        public double spendDay;          // what it spends on a usual day, coins
        public double carry;             // its tax's hundredths carried to the next payday
        public int tierAtStart;
        double takeWeek;                 // this week's take-home, coins
        int startMood = 55;              // its spirits when the run began
        int bornWeek = -1;

        public Folk copy() {
            Folk f = new Folk();
            f.child = child; f.elder = elder; f.working = working; f.newcomer = newcomer; f.ownsHouse = ownsHouse; f.owner = owner;
            f.apprentice = apprentice; f.pupil = pupil; f.generous = generous; f.grumpy = grumpy; f.easygoing = easygoing; f.gone = gone;
            f.industry = industry; f.wage = wage; f.employer = employer; f.purse = purse; f.tier = tier; f.top = top; f.mood = mood;
            f.ties = ties; f.arrears = arrears; f.spendDay = spendDay; f.carry = carry; f.tierAtStart = tierAtStart; f.bornWeek = bornWeek;
            f.cheerful = cheerful; f.conf = conf; f.confStart = confStart; f.confOffset = confOffset;
            return f;
        }
    }

    /** One business as the model knows it (pennies, as its books keep them). */
    public static final class Firm {
        public String name = "";
        public boolean town, consumer, luxury, bakery, producer, open = true, rentsFromTown;
        public int industry = -1, ageDays, lossDays, premises;
        public long cash, revDay, cogsDay, rentDay;   // pennies; its usual day's takings, their cost, its rent
        int foundedWeek = -1;

        public Firm copy() {
            Firm f = new Firm();
            f.name = name; f.town = town; f.consumer = consumer; f.luxury = luxury; f.bakery = bakery; f.producer = producer; f.open = open;
            f.rentsFromTown = rentsFromTown; f.industry = industry; f.ageDays = ageDays; f.lossDays = lossDays; f.premises = premises;
            f.cash = cash; f.revDay = revDay; f.cogsDay = cogsDay; f.rentDay = rentDay; f.foundedWeek = foundedWeek;
            return f;
        }
    }

    /** The town as it stands: everything the model starts from. */
    public static final class Snapshot {
        public String town = "";
        public long day;
        public int taxDow;                       // days until tax day, 0 to 6
        public List<Folk> folk = new ArrayList<>();
        public List<Firm> firms = new ArrayList<>();
        public int treasury, debt, reserve, bonds, couponsWeek, bondRateBp = 500, loanRateBp = 800;
        public int borrowLimit = 50;              // what the town may owe its market before its works wait, coins
        public double otherInDay;                 // money in that is not modelled tax: rents, the market's surplus, takings, fees (coins a day)
        public double deptOutDay;                 // the departments' own spending a day (works, watch, hall), coins
        public int marketShareTown = 25;          // of what the folk spend, the share that goes to the town's own stalls, in the hundred
        public boolean marketLive = true, atWar, lord, revolt, hasDestination = true;
        public int unrest, contentment = 55, approval = 50, mindFit, arrearsFolk, payShare = 100;
        public double caringShare = 0.3, leisureShare = 0.15;
        public int contentFood = 20, contentHomes = 18, contentWages = 5;
        public int cpi = 10000;                   // hundredths
        public double inflationDay;               // the recent drift, a fraction a day
        public int food, foodWant = 24, foodMadeDay, foodEatenDay, housing, breadWorthPct = 100;
        public double crimeWeek, sickNow, firesMonth, birthsWeek, deathsWeek, arrivalsWeek, departuresWeek, foundedWeek, closedWeek, hiresDay = 0.3;
        public double tollBaseWeek, importsWeek, harbourWeek, luxuryWeek, retailWeek, rentInWeek, reliefDay = 1, buildsMonth;
        public double watchLevel = 1.0;
        public int closeAfterDays = 14;           // how long a firm runs at a loss with an empty till before it shuts
        public int livingWage = 1;
        // [glue5] the services (Appropriations): each department's need and appropriation a week, its posts' wages a week (in the
        // town's wage bill already; the relief's: its rate paid the out of work), and the level it stands at
        public int[] svcNeed = new int[DEPTS], svcVoted = new int[DEPTS], svcPosts = new int[DEPTS], svcOwn = new int[DEPTS];
        public double[] svcLevel = filledD(DEPTS, 1.0);
        // [glue5] the war (WarChest): its daily burn on the treasury (the army's pay, the sellswords, the standing army; not
        // what a leader pays out of its own purse), and the times as the crier tells them, for the folk's nerve (Confidence)
        public double warOutDay, confTold;
        public Map<String, Double> extra = new HashMap<>();   // anything a plug-in lever reads (WP-A's departments)
        public Knobs now = new Knobs();

        public Snapshot copy() {
            Snapshot s = new Snapshot();
            s.town = town; s.day = day; s.taxDow = taxDow;
            for (Folk f : folk) s.folk.add(f.copy());
            for (Firm f : firms) s.firms.add(f.copy());
            s.treasury = treasury; s.debt = debt; s.reserve = reserve; s.bonds = bonds; s.couponsWeek = couponsWeek; s.bondRateBp = bondRateBp;
            s.loanRateBp = loanRateBp; s.borrowLimit = borrowLimit; s.otherInDay = otherInDay; s.deptOutDay = deptOutDay;
            s.marketShareTown = marketShareTown; s.marketLive = marketLive; s.atWar = atWar; s.lord = lord; s.revolt = revolt;
            s.hasDestination = hasDestination; s.unrest = unrest; s.contentment = contentment; s.approval = approval; s.mindFit = mindFit;
            s.arrearsFolk = arrearsFolk; s.payShare = payShare; s.caringShare = caringShare; s.leisureShare = leisureShare;
            s.contentFood = contentFood; s.contentHomes = contentHomes; s.contentWages = contentWages; s.cpi = cpi; s.inflationDay = inflationDay;
            s.food = food; s.foodWant = foodWant; s.foodMadeDay = foodMadeDay; s.foodEatenDay = foodEatenDay; s.housing = housing;
            s.breadWorthPct = breadWorthPct; s.crimeWeek = crimeWeek; s.sickNow = sickNow; s.firesMonth = firesMonth; s.birthsWeek = birthsWeek;
            s.deathsWeek = deathsWeek; s.arrivalsWeek = arrivalsWeek; s.departuresWeek = departuresWeek; s.foundedWeek = foundedWeek;
            s.closedWeek = closedWeek; s.hiresDay = hiresDay; s.tollBaseWeek = tollBaseWeek; s.importsWeek = importsWeek; s.harbourWeek = harbourWeek;
            s.luxuryWeek = luxuryWeek; s.retailWeek = retailWeek; s.rentInWeek = rentInWeek; s.reliefDay = reliefDay; s.buildsMonth = buildsMonth;
            s.watchLevel = watchLevel; s.closeAfterDays = closeAfterDays; s.livingWage = livingWage; s.extra = new HashMap<>(extra);
            s.svcNeed = svcNeed.clone(); s.svcVoted = svcVoted.clone(); s.svcPosts = svcPosts.clone(); s.svcOwn = svcOwn.clone(); s.svcLevel = svcLevel.clone();
            s.warOutDay = warOutDay; s.confTold = confTold;
            s.now = now.copy();
            return s;
        }

        public int grown() {
            int n = 0;
            for (Folk f : folk) if (!f.child && !f.gone) n++;
            return n;
        }
    }

    // ================================================================== the policies, as the model reads them

    /**
     * Every lever the model reads, at the town's settings ("as now") or a scenario's. The levers (PolicyBook) write these;
     * the model reads nothing else of the policies. The generic ones at the end are the seam for a lever the model does not
     * know by name (WP-A's departments): so much a week out or in, points of contentment and spirits, and multipliers on
     * crime, sickness, fires and the pull on newcomers.
     */
    public static final class Knobs {
        // taxes
        public int head, levy, toll, profits, rates, sales, land, luxury, tariff, harbour, newFirmBreakWeeks;
        public PolicyMath.Schedule wage = PolicyMath.Schedule.flat(10);
        public int wageReach;                     // 0 the town's hands only (as the game always took it), 1 every wage, withheld by the firms
        // labour
        public int minWage, maxHours, holidays, sickPay, apprenticeSubsidy, childLabour = 1;
        // business
        public int licence, breadCap, marketDays, guildFloor, subsidyIndustry = -1, subsidy, startupGrant;
        // housing
        public int rentCap = 100, buildingCode, publicHousing, homestead;
        // social
        public int oldAge, schoolMeals, festival, curfew, drink;
        // security
        public int watchPay = 100, wallUpkeep, conscription;
        // services [glue5]: each department's appropriation in the hundred of its need; sick pay (above), the closures
        public int[] svc = filled(DEPTS, 100);
        public int shutSchool, shutTavern;
        // war [glue5]: the militia levy, a head a day at war; the war chest set aside
        public int militia, warChest;
        // trade
        public int borders, tradeDeal, embargo;
        // fiscal
        public int borrowLimitPct = 100, balanced, reserve, bondIssue;
        public int[] industryPay = filled(INDUSTRIES, 100);
        // the seam
        public double extraOutWeek, extraInWeek, contentAdd, moodAdd, crimeMul = 1, sickMul = 1, fireMul = 1, pullMul = 1;
        public Map<String, Integer> values = new LinkedHashMap<>();   // every lever's value by id, for the books

        public Knobs copy() {
            Knobs k = new Knobs();
            k.head = head; k.levy = levy; k.toll = toll; k.profits = profits; k.rates = rates; k.sales = sales; k.land = land; k.luxury = luxury;
            k.tariff = tariff; k.harbour = harbour; k.newFirmBreakWeeks = newFirmBreakWeeks; k.wage = wage; k.wageReach = wageReach;
            k.minWage = minWage; k.maxHours = maxHours; k.holidays = holidays; k.sickPay = sickPay; k.apprenticeSubsidy = apprenticeSubsidy;
            k.childLabour = childLabour; k.licence = licence; k.breadCap = breadCap; k.marketDays = marketDays; k.guildFloor = guildFloor;
            k.subsidyIndustry = subsidyIndustry; k.subsidy = subsidy; k.startupGrant = startupGrant; k.rentCap = rentCap; k.buildingCode = buildingCode;
            k.publicHousing = publicHousing; k.homestead = homestead; k.oldAge = oldAge; k.schoolMeals = schoolMeals; k.festival = festival;
            k.curfew = curfew; k.drink = drink; k.watchPay = watchPay; k.svc = svc.clone(); k.shutSchool = shutSchool; k.shutTavern = shutTavern;
            k.militia = militia; k.warChest = warChest;
            k.wallUpkeep = wallUpkeep; k.conscription = conscription; k.borders = borders; k.tradeDeal = tradeDeal; k.embargo = embargo;
            k.borrowLimitPct = borrowLimitPct; k.balanced = balanced; k.reserve = reserve; k.bondIssue = bondIssue; k.industryPay = industryPay.clone();
            k.extraOutWeek = extraOutWeek; k.extraInWeek = extraInWeek; k.contentAdd = contentAdd; k.moodAdd = moodAdd; k.crimeMul = crimeMul;
            k.sickMul = sickMul; k.fireMul = fireMul; k.pullMul = pullMul; k.values = new LinkedHashMap<>(values);
            return k;
        }
    }

    static int[] filled(int n, int v) {
        int[] a = new int[n];
        Arrays.fill(a, v);
        return a;
    }

    static double[] filledD(int n, double v) {
        double[] a = new double[n];
        Arrays.fill(a, v);
        return a;
    }

    /**
     * [glue5] A department's appropriation in coins a week at so many in the hundred of its need: the snapshot's own as voted
     * where the town's policy stands as it is, so the "as now" forecast spends what the town does.
     */
    public static int svcCoins(Snapshot s, Knobs now, int dept, int pct) {
        if (pct == now.svc[dept]) return s.svcVoted[dept];
        return (int) Math.round(s.svcNeed[dept] * pct / 100.0);
    }

    /** [glue5] The level a department's appropriation buys, as the live town reckons it (ServicesMath.level). */
    static double svcTarget(Snapshot s, Knobs k, int dept) {
        return ServicesMath.level(svcCoins(s, s.now, dept, k.svc[dept]), s.svcNeed[dept]);
    }

    /** [glue5] The services' share of the contentment at these levels (ServicesMath.contentPoints, as Appropriations.contentment). */
    static int svcContent(Snapshot s, double[] lv) {
        boolean[] needed = new boolean[DEPTS];
        for (int i = 0; i < DEPTS; i++) needed[i] = s.svcNeed[i] > 0;
        return ServicesMath.contentPoints(lv, needed);
    }

    // ================================================================== a forecast

    /** One run's weekly series ([metric][week], week 0 the town now), and how each band and each sort of folk fared. */
    public static final class Run {
        public final double[][] series;
        public final double[] bandTake = new double[TIERS], bandWorth = new double[TIERS];
        public final int[] bandCount = new int[TIERS];
        public final Map<String, double[]> groups = new LinkedHashMap<>();   // {take-home a week, purse change, count}
        public final List<String> events = new ArrayList<>();

        Run(int weeks) {
            series = new double[METRICS.length][weeks + 1];
        }

        public double at(String metric, int week) {
            return series[metric(metric)][week];
        }
    }

    /** Several runs together: the middle and the band (a tenth and nine tenths) of each series, and the first run's detail. */
    public static final class Forecast {
        public final int weeks;
        public final double[][] mid, lo, hi;
        public final Run first;
        public final List<Run> runs;

        Forecast(int weeks, List<Run> runs) {
            this.weeks = weeks;
            this.runs = runs;
            this.first = runs.get(0);
            mid = new double[METRICS.length][weeks + 1];
            lo = new double[METRICS.length][weeks + 1];
            hi = new double[METRICS.length][weeks + 1];
            double[] xs = new double[runs.size()];
            for (int m = 0; m < METRICS.length; m++) {
                for (int w = 0; w <= weeks; w++) {
                    for (int r = 0; r < runs.size(); r++) xs[r] = runs.get(r).series[m][w];
                    mid[m][w] = PolicyMath.quantile(xs, 0.5);
                    lo[m][w] = PolicyMath.quantile(xs, 0.1);
                    hi[m][w] = PolicyMath.quantile(xs, 0.9);
                }
            }
        }

        public double mid(String metric, int week) {
            return mid[metric(metric)][Math.min(weeks, week)];
        }

        public double end(String metric) {
            return mid(metric, weeks);
        }

        /** The average of a weekly flow over the forecast's weeks (week 0 is the town now, left out). */
        public double avg(String metric) {
            double s = 0;
            int m = metric(metric);
            for (int w = 1; w <= weeks; w++) s += mid[m][w];
            return weeks == 0 ? 0 : s / weeks;
        }

        /** The average of a weekly flow over the last {@code n} weeks. */
        public double tail(String metric, int n) {
            double s = 0;
            int m = metric(metric), c = 0;
            for (int w = Math.max(1, weeks - n + 1); w <= weeks; w++) { s += mid[m][w]; c++; }
            return c == 0 ? 0 : s / c;
        }

        /** Each band's average take-home a week, over the runs. */
        public double[] bandTake() {
            double[] out = new double[TIERS];
            for (Run r : runs) for (int i = 0; i < TIERS; i++) out[i] += r.bandTake[i] / runs.size();
            return out;
        }

        public double[] bandWorth() {
            double[] out = new double[TIERS];
            for (Run r : runs) for (int i = 0; i < TIERS; i++) out[i] += r.bandWorth[i] / runs.size();
            return out;
        }

        /** Each sort of folk's {take-home a week, purse change, count}, averaged over the runs. */
        public Map<String, double[]> groups() {
            Map<String, double[]> out = new LinkedHashMap<>();
            for (Run r : runs) {
                for (Map.Entry<String, double[]> e : r.groups.entrySet()) {
                    double[] a = out.computeIfAbsent(e.getKey(), k -> new double[3]);
                    for (int i = 0; i < 3; i++) a[i] += e.getValue()[i] / runs.size();
                }
            }
            return out;
        }
    }

    /**
     * The forecast: so many runs of the model, each on its own copy of the snapshot, under the same policies, with a die of
     * its own (the seed and the run's number) and, past the first run, a little doubt in the town's habits (its spending,
     * its foundings, its comings and goings), so the band widens with the weeks as it should.
     */
    public static Forecast forecast(Snapshot s, Knobs k, int weeks, int runs, long seed) {
        List<Run> out = new ArrayList<>();
        int n = Math.max(1, runs);
        for (int r = 0; r < n; r++) out.add(run(s, k, weeks, seed * 31 + r * 7919L, r == 0 ? 0 : 1));
        return new Forecast(weeks, out);
    }

    // ================================================================== one run

    /** The run's working state (a copy of the snapshot's, never the snapshot itself). */
    static final class State {
        final Snapshot s;
        final Knobs k;
        final SplittableRandom die;
        final List<Folk> folk = new ArrayList<>();
        final List<Firm> firms = new ArrayList<>();
        double treasury, debt, reserve, bonds;
        double cpi, unrest, content, approval;
        double spendJitter = 1, foundJitter = 1, moveJitter = 1;
        int payShare;
        double baseSpend, baseOutput;
        double[] week = new double[METRICS.length];
        int weekNo, dayNo;
        boolean revolt;
        double shortage;
        double priceShift = 1;          // the one-off rise from a sales tax or a dearer wage, worked in over a fortnight
        double housingBuilt;
        double burden0 = Double.NaN, mood0 = Double.NaN;
        double[] svcLvl;                // [glue5] each department's level, a fifth of the way a day toward what it is voted
        final List<String> events = new ArrayList<>();

        State(Snapshot s0, Knobs k, long seed, double doubt) {
            this.s = s0.copy();
            this.k = k;
            this.die = new SplittableRandom(seed);
            for (Folk f : s.folk) { f.startMood = f.mood; folk.add(f); }
            for (Firm f : s.firms) firms.add(f);
            treasury = s.treasury;
            debt = s.debt;
            reserve = s.reserve;
            bonds = s.bonds;
            cpi = s.cpi;
            unrest = s.unrest;
            content = s.contentment;
            approval = s.approval;
            payShare = s.payShare;
            revolt = s.revolt;
            if (doubt > 0) {
                spendJitter = 1 + gauss() * 0.06 * doubt;
                foundJitter = Math.max(0.2, 1 + gauss() * 0.3 * doubt);
                moveJitter = Math.max(0.2, 1 + gauss() * 0.3 * doubt);
            }
            for (Folk f : folk) baseSpend += f.gone ? 0 : f.spendDay;
            svcLvl = s.svcLevel.clone();
            baseOutput = Math.max(1, working());
            housingBuilt = 0;
        }

        double gauss() {
            // Box-Muller from the seeded die
            double u = Math.max(1e-9, die.nextDouble()), v = die.nextDouble();
            return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v);
        }

        int working() {
            int n = 0;
            for (Folk f : folk) if (!f.gone && f.working) n++;
            return n;
        }

        int grown() {
            int n = 0;
            for (Folk f : folk) if (!f.gone && !f.child) n++;
            return n;
        }

        int present() {
            int n = 0;
            for (Folk f : folk) if (!f.gone) n++;
            return n;
        }

        void add(String metric, double v) {
            week[metric(metric)] += v;
        }
    }

    static Run run(Snapshot s0, Knobs k, int weeks, long seed, double doubt) {
        State st = new State(s0, k, seed, doubt);
        Run run = new Run(weeks);
        Snapshot s = st.s;
        // The town now: week 0.
        record(st, run, 0, true);
        // A bond issued on the day: its coin in now, its coupon each week after.
        if (k.bondIssue > 0) {
            st.treasury += k.bondIssue;
            st.bonds += k.bondIssue;
        }
        double[] take0 = new double[st.folk.size()];
        int[] purse0 = new int[st.folk.size()];
        for (int i = 0; i < st.folk.size(); i++) purse0[i] = st.folk.get(i).purse;
        double[] takeAll = new double[st.folk.size()];
        for (int w = 1; w <= weeks; w++) {
            st.weekNo = w;
            Arrays.fill(st.week, 0);
            for (int d = 0; d < 7; d++) {
                st.dayNo = (w - 1) * 7 + d;
                day(st, (d + 7 - s.taxDow) % 7 == 0);
            }
            weekly(st, run);
            record(st, run, w, false);
            for (int i = 0; i < takeAll.length; i++) takeAll[i] += st.folk.get(i).takeWeek;   // the folk there at the start (newcomers after)
            for (Folk f : st.folk) f.takeWeek = 0;
        }
        // How each band and each sort fared: the folk there at the start (and still there), their take-home and purse.
        Map<String, double[]> g = run.groups;
        for (int i = 0; i < Math.min(st.folk.size(), purse0.length); i++) {
            Folk f = st.folk.get(i);
            if (f.child) continue;
            double take = weeks == 0 ? 0 : takeAll[i] / weeks;
            double dPurse = f.purse - purse0[i];
            int t = Math.max(0, Math.min(TIERS - 1, f.tierAtStart));
            run.bandTake[t] += take;
            run.bandWorth[t] += dPurse;
            run.bandCount[t]++;
            for (String key : groupsOf(f)) {
                double[] a = g.computeIfAbsent(key, x -> new double[3]);
                a[0] += take;
                a[1] += dPurse;
                a[2]++;
            }
        }
        for (int t = 0; t < TIERS; t++) if (run.bandCount[t] > 0) { run.bandTake[t] /= run.bandCount[t]; run.bandWorth[t] /= run.bandCount[t]; }
        for (double[] a : g.values()) if (a[2] > 0) { a[0] /= a[2]; a[1] /= a[2]; }
        run.events.addAll(st.events);
        return run;
    }

    /** The sorts a folk counts among on the distribution page: its trade's industry, its age, a newcomer, an owner, out of work. */
    static List<String> groupsOf(Folk f) {
        List<String> out = new ArrayList<>();
        if (f.elder) out.add("The old");
        if (f.newcomer) out.add("Newcomers");
        if (f.owner) out.add("Firm owners");
        if (f.employer == TOWN && f.working) out.add("The town's own hands");
        if (f.employer >= 0) out.add("Hands at firms");
        if (!f.working && !f.elder) out.add("Out of work");
        if (f.industry >= 0) out.add("ind:" + f.industry);
        return out;
    }

    // ------------------------------------------------------------------ a day

    static void day(State st, boolean taxDay) {
        Snapshot s = st.s;
        Knobs k = st.k;
        // ---- [glue5] the services: each department's level a fifth of the way toward what its appropriation buys (ServicesMath)
        for (int i = 0; i < DEPTS; i++) st.svcLvl[i] = ServicesMath.drift(st.svcLvl[i], svcTarget(s, k, i));
        // ---- the wages: the town's hands out of the treasury
        double bill = 0;
        List<Folk> townHands = new ArrayList<>();
        for (Folk f : st.folk) {
            if (f.gone || !f.working || f.child) continue;
            f.wage = wageOf(st, f);
            if (f.employer == TOWN) { townHands.add(f); bill += f.wage; }
        }
        double purse = st.treasury - reserveHeld(st);
        int share;
        boolean taxing = purse < 7 * bill;
        if (bill <= 0) share = 100;
        else if (purse <= 0) share = 0;
        else share = (int) Math.round(100.0 * Math.min(purse, bill) / bill);
        st.payShare = share;
        boolean holiday = holidayToday(st);
        for (Folk f : townHands) {
            double due = bill <= 0 ? 0 : f.wage * share / 100.0;
            if (holiday && k.holidays > 0) due = f.wage * share / 100.0;   // a paid holiday: paid all the same
            if (due <= 0) continue;
            double tax = taxing && f.tier > 0 ? taxOf(st, f, (int) Math.floor(due)) : 0;
            st.treasury -= due - tax;
            f.purse += (int) Math.round(due - tax);
            f.takeWeek += due - tax;
            st.add("wageTax", tax);
            st.add("takehome", due - tax);
        }
        // ---- the firms' hands, out of their tills; [policylab] the tax withheld where the firms withhold it
        for (Folk f : st.folk) {
            if (f.gone || !f.working || f.employer < 0 || f.employer >= st.firms.size()) continue;
            Firm m = st.firms.get(f.employer);
            if (!m.open) { f.working = false; f.employer = NONE; continue; }
            int w = f.wage;
            m.cash -= w * 100L;
            double tax = k.wageReach == 1 && f.tier > 0 ? taxOf(st, f, w, PolicyMath.evasion((int) Math.round(PolicyMath.averagePct(k.wage, w)), watchNow(st))) : 0;
            st.treasury += tax;
            f.purse += (int) Math.round(w - tax);
            f.takeWeek += w - tax;
            st.add("wageTax", tax);
            st.add("takehome", w - tax);
        }
        // ---- the shopping
        double burdenNow = burden(st);
        int hold = PolicyMath.holdBackPct((int) Math.round(burdenNow), false);
        int holdArrears = PolicyMath.holdBackPct((int) Math.round(burdenNow), true);
        double confidence = confidence(st);
        double spentAll = 0, salesTax = 0, luxTax = 0, toTown = 0;
        double salesEv = PolicyMath.evasion(k.sales, watchNow(st));
        double luxEv = PolicyMath.evasion(k.luxury, watchNow(st));
        double priceUp = (1 + k.sales / 100.0 * 0.6) * st.priceShift;   // what the shopper's coin buys less of
        for (Folk f : st.folk) {
            if (f.gone || f.child) continue;
            double want = f.spendDay * confidence * st.spendJitter * nerve(st, f);
            if (f.tier < 3) {
                int pct = f.arrears > 0 ? holdArrears : hold;
                if (st.die.nextInt(100) < pct) want = 0;
            }
            if (!f.working && f.employer == NONE && !f.elder) want *= 0.6;     // out of work: the necessaries only
            double spend = Math.min(f.purse, want);
            if (spend <= 0) continue;
            f.purse -= (int) Math.round(spend);
            spentAll += spend;
            double net = spend / (1 + k.sales / 100.0);
            double st0 = spend - net;
            salesTax += st0 * (1 - salesEv);
            double lux = net * luxuryShare(f);
            luxTax += lux * k.luxury / 100.0 * (1 - luxEv);
            toTown += net * s.marketShareTown / 100.0;
        }
        st.add("spend", spentAll);
        st.add("salesTax", salesTax);
        st.add("luxuryTax", luxTax);
        st.treasury += salesTax + luxTax + toTown * 0.25;                     // the market's own margin on what it sells
        // ---- the firms' day
        double demand = st.baseSpend <= 0 ? 1 : spentAll / Math.max(1e-6, st.baseSpend * st.spendJitter) * (1 / priceUp);
        double output = outputIndex(st);
        double breadSupply = 1;
        if (k.breadCap > 0) {
            double[] c = PolicyMath.capped(k.breadCap, Math.max(1, s.breadWorthPct));
            breadSupply = c[0];
            st.shortage = c[2];
        } else st.shortage = 0;
        for (int i = 0; i < st.firms.size(); i++) {
            Firm m = st.firms.get(i);
            if (!m.open) continue;
            m.ageDays++;
            double rev = m.revDay;
            if (m.consumer) rev *= Math.max(0.1, demand) * (1 - luxuryTaxDrag(k, m));
            if (m.producer) rev *= output * (k.embargo == 1 ? 0.9 : 1) * (k.tradeDeal == 1 ? 1.05 : 1) * (1 - k.tariff / 400.0);
            if (m.bakery && k.breadCap > 0) rev *= breadSupply * (k.breadCap / (double) Math.max(1, s.breadWorthPct));
            if (k.marketDays > 0 && m.consumer) rev *= 1 + 0.04 * k.marketDays;
            if (k.guildFloor == 1 && m.producer && (m.industry == 4 || m.industry == 7 || m.industry == 10)) rev *= 1.03;
            long r = Math.round(rev);
            long cogs = Math.round(m.cogsDay * (m.revDay <= 0 ? 0 : r / (double) m.revDay));
            m.cash += r - cogs;
            if (m.rentsFromTown) {
                m.cash -= m.rentDay;
                st.treasury += m.rentDay / 100.0;
                st.add("rent", m.rentDay / 100.0);
            }
            if (m.cash < 0) m.lossDays++; else m.lossDays = Math.max(0, m.lossDays - 1);
            if (m.cash < 0 && m.lossDays >= s.closeAfterDays) closeFirm(st, i, "its till ran dry");
        }
        // ---- the out of work: taken on as openings come, and their relief
        int out = 0;
        for (Folk f : st.folk) if (!f.gone && !f.child && !f.elder && !f.working) out++;
        if (out > 0) {
            double hires = s.hiresDay * st.foundJitter * hiringFactor(st);
            int taken = poisson(st, hires);
            for (Folk f : st.folk) {
                if (taken <= 0) break;
                if (f.gone || f.child || f.elder || f.working) continue;
                Firm at = openFirm(st);
                if (at == null) break;
                f.working = true;
                f.employer = st.firms.indexOf(at);
                f.wage = Math.max(Math.max(1, s.livingWage), f.wage);
                taken--;
            }
            double relief = out * s.reliefDay * Math.min(ServicesMath.MOST, st.svcLvl[D_RELIEF]);   // its rate at the relief's level (Appropriations.reliefShare)
            relief = Math.min(relief, Math.max(0, st.treasury));
            st.treasury -= relief;
            for (Folk f : st.folk) if (!f.gone && !f.child && !f.elder && !f.working && out > 0) f.purse += (int) Math.round(relief / out);
            st.add("spending", relief);
        }
        // ---- the town's other money in and out
        st.treasury += s.otherInDay * (st.present() / Math.max(1.0, s.folk.size())) + k.extraInWeek / 7;
        st.add("fees", k.extraInWeek / 7);
        double dept = s.deptOutDay + servicesDay(st) + warDay(st) + k.extraOutWeek / 7;
        st.treasury -= dept;
        st.add("spending", dept + bill);
        // ---- [glue5] the militia levy, a head a day at war, into the treasury (and the war chest); the tavern's takings shut off
        if (s.atWar && k.militia > 0) {
            double got = 0;
            for (Folk f : st.folk) {
                if (f.gone || f.child) continue;
                int pay = Math.min(f.purse, k.militia);
                f.purse -= pay;
                got += pay;
            }
            st.treasury += got;
            st.add("headTax", got);
        }
        double tavern = s.extra.getOrDefault("svc.tavern", 0.0) / 7.0 * (k.shutTavern - s.now.shutTavern);
        st.treasury -= tavern;
        st.add("spending", tavern);                                            // takings given up: the week's balance the worse
        // ---- the policies' own costs, a day
        policyDay(st);
        // ---- the prices
        double gap = (demand - output) * 0.004;
        st.cpi *= 1 + s.inflationDay + Math.max(-0.01, Math.min(0.01, gap));
        // ---- the unrest, the contentment, the spirits
        int target = PolicyMath.unrestTarget((int) Math.round(burdenNow), s.caringShare, s.lord, arrearsFolk(st), st.payShare,
            k.levy > 0 && !s.atWar, st.revolt);
        st.unrest = PolicyMath.unrestStep((int) Math.round(st.unrest), target);
        if (st.unrest >= TaxUnrest.REVOLT && !st.revolt && st.die.nextInt(4) == 0) { st.revolt = true; }
        else if (st.revolt && st.unrest < 50) st.revolt = false;
        st.content = contentment(st, burdenNow);
        for (Folk f : st.folk) if (!f.gone) f.mood = (int) Math.round(f.mood + (moodTarget(st, f) - f.mood) * 0.25);
        // ---- every other day: the one most minded to go
        if (st.dayNo % 2 == 1) migrateOut(st);
        // ---- the treasury short: the IOUs (nothing is refused for want of money)
        if (st.treasury < 0) {
            st.debt += -st.treasury;
            st.treasury = 0;
        } else if (st.debt > 0 && st.treasury > 7 * bill) {
            double pay = Math.min(st.debt, (st.treasury - 7 * bill) * 0.5);
            st.debt -= pay;
            st.treasury -= pay;
        }
    }

    /** The wage payday would pay this hand: its trade's pay as the leader set it, the minimum wage, never under the living wage. */
    static int wageOf(State st, Folk f) {
        Knobs k = st.k, now = st.s.now;
        double w = f.wage;
        if (f.industry >= 0) {
            int was = now.industryPay[f.industry], to = k.industryPay[f.industry];
            if (f.industry == I_WATCH) { was = now.watchPay; to = k.watchPay; }
            if (was != to && was > 0) w = w * to / (double) was;
        }
        int floor = Math.max(st.s.livingWage, k.minWage);
        return (int) Math.max(floor, Math.round(w));
    }

    /** The tax on a hand's day, in coins (its hundredths carried as Market.taxOn carries them). */
    static double taxOf(State st, Folk f, int wage) {
        return taxOf(st, f, wage, 0);
    }

    /** The same, less the share a firm keeps off its books (Policies.withhold). */
    static double taxOf(State st, Folk f, int wage, double evasion) {
        long h = Math.round(PolicyMath.taxHundredths(st.k.wage, wage, f.elder, f.newcomer) * (1 - evasion));
        double owed = f.carry + h;
        int whole = (int) Math.min(wage, Math.floor(owed / 100.0));
        f.carry = owed - whole * 100.0;
        return whole;
    }

    static double reserveHeld(State st) {
        return Math.min(st.treasury, st.reserve);
    }

    static boolean holidayToday(State st) {
        if (st.k.holidays <= 0) return false;
        int every = Math.max(1, 28 / st.k.holidays);
        return st.dayNo % every == every - 1;
    }

    /** The watch's hold as the live code reckons it (Policies.watchLevel: ServicesMath.watchHold), at the scenario's funded
     *  level and pay. */
    static double watchNow(State st) {
        double was = ServicesMath.watchHold(st.s.svcLevel[D_WATCH], st.s.now.watchPay);
        return Math.max(0.3, Math.min(ServicesMath.MOST, st.s.watchLevel * ServicesMath.watchHold(st.svcLvl[D_WATCH], st.k.watchPay) / Math.max(0.3, was)));
    }

    /**
     * [glue5] The services' own spending today, out of the treasury: each department's appropriation less its posts' wages (on
     * the wage bill already), as it went the last week and moved by what the scenario votes it. Voted under its posts' wages,
     * posts are let go and their wages saved (Appropriations.layOffUnpaid, Healers.wanted), never more than they come to. The
     * relief's rate for the out of work is paid with them (above); its own coin to the poorest is the rest of its vote.
     */
    static double servicesDay(State st) {
        Snapshot s = st.s;
        Knobs k = st.k;
        double out = 0;
        for (int i = 0; i < DEPTS; i++) {
            double d = svcCoins(s, s.now, i, k.svc[i]) - s.svcVoted[i];
            if (i == D_RELIEF) {
                double outOfWork = 0;
                for (Folk f : s.folk) if (!f.child && !f.elder && !f.working) outOfWork++;
                double rate = outOfWork * s.reliefDay * 7 * (Math.min(ServicesMath.MOST, svcTarget(s, k, i)) - Math.min(ServicesMath.MOST, svcTarget(s, s.now, i)));
                out += Math.max(0, s.svcOwn[i] + d - rate);
            } else out += Math.max(-s.svcPosts[i], s.svcOwn[i] + d);
        }
        // Sick pay: as it has gone the last week where it is paid, else its estimate.
        out += s.extra.getOrDefault("svc.sickpay", 0.0) * k.sickPay;
        return out / 7.0;
    }

    /** [glue5] The war's burn on the treasury today: the army's pay, the sellswords, the standing army (WarChest). */
    static double warDay(State st) {
        return st.s.warOutDay;
    }

    /**
     * [glue5] A household's nerve (Confidence), stepped each day toward where its reasons put it in the model's town: out of
     * work or at a firm whose till is empty, its purse in days of living, its arrears, the times as told, its nature (each by
     * ConfidenceMath, the live town's sums), from where the live town had it when the run began. What it
     * spends goes with it (ConfidenceMath.spendShare), against how it stood when the run began.
     */
    static double nerve(State st, Folk f) {
        double living = Math.max(2, Math.max(st.s.livingWage, st.k.minWage));
        double work = 0;
        if (!f.working && !f.elder) work = ConfidenceMath.OUT_OF_WORK;
        else if (f.employer >= 0 && f.employer < st.firms.size() && st.firms.get(f.employer).cash < 0 && !f.owner) work = ConfidenceMath.STRUGGLING;
        boolean wellOff = f.tier >= 3;
        double t = ConfidenceMath.target(work, ConfidenceMath.meansPart(f.purse / living), ConfidenceMath.debtPart(f.arrears / living), 0,
            ConfidenceMath.timesPart(st.s.confTold, 0), ConfidenceMath.naturePart(f.cheerful, f.grumpy, wellOff));
        // What the live town's reasons hold that the model's copy does not (the prices, the lay-offs heard of, those near it let
        // go) is kept as it stood: the model moves it only by what it changes.
        if (Double.isNaN(f.confStart)) { f.confStart = f.conf; f.confOffset = f.conf - t; }
        f.conf = ConfidenceMath.step(f.conf, Math.max(0, Math.min(100, t + f.confOffset)));
        double was = ConfidenceMath.spendShare(f.confStart, wellOff);
        return was <= 0 ? 1 : ConfidenceMath.spendShare(f.conf, wellOff) / was;
    }

    static double luxuryShare(Folk f) {
        return f.tier >= 3 ? 0.35 : f.tier == 2 ? 0.15 : 0.03;
    }

    static double luxuryTaxDrag(Knobs k, Firm m) {
        return m.luxury ? Math.min(0.5, k.luxury / 100.0 * 0.8) : 0;
    }

    /** The town's burden, as TaxUnrest reckons it, under these policies. */
    static double burden(State st) {
        Knobs k = st.k;
        int heads = Math.max(1, st.grown());
        double bill = 0;
        int working = 0;
        double wagePctSum = 0;
        for (Folk f : st.folk) {
            if (f.gone || f.child || !f.working) continue;
            bill += f.wage;
            working++;
            if (f.employer == TOWN || k.wageReach == 1) wagePctSum += PolicyMath.averagePct(k.wage, f.wage);
            else wagePctSum += 0;
        }
        double weekWage = 7.0 * Math.max(1, bill) / heads;
        double wagePct = working == 0 ? 0 : k.wageReach == 1 ? wagePctSum / working : PolicyMath.averagePct(k.wage, (int) Math.max(1, Math.round(bill / Math.max(1, working))));
        double owners = 0;
        for (Folk f : st.folk) if (!f.gone && !f.child && f.ownsHouse) owners++;
        double landPerHead = k.land * owners / heads / 2.0;   // a household of two to a house
        int levy = st.s.atWar ? k.levy : 0;
        return PolicyMath.burden(wagePct, st.treasury < 7 * bill || k.wageReach == 1, k.head, levy, weekWage, k.toll, k.sales, landPerHead, k.luxury);
    }

    /** The town's spirits about spending: a slump's caution, a high unrest's, the shortage; 1 as the town is now. */
    static double confidence(State st) {
        double c = 1.0;
        c -= Math.max(0, st.unrest - st.s.unrest) / 400.0;
        c -= st.shortage * 0.1;
        c += (st.k.festival > 0 ? 0.02 : 0) + 0.01 * st.k.marketDays;
        return Math.max(0.6, Math.min(1.15, c));
    }

    /** How much the town makes, against now: its hands at work, the pace of a steep rate, shorter hours, holidays. */
    static double outputIndex(State st) {
        Knobs k = st.k;
        double drag = PolicyMath.workDrag(PolicyMath.marginalPct(k.wage, 3), st.s.leisureShare) - PolicyMath.workDrag(PolicyMath.marginalPct(st.s.now.wage, 3), st.s.leisureShare);
        double hours = k.maxHours <= 0 ? 1 : Math.min(1, k.maxHours / 10.0);
        double holi = k.holidays <= 0 ? 1 : 1 - k.holidays / 28.0;
        double pace = 1 + (st.content - st.s.contentment) / 400.0;
        double hands = st.working() / st.baseOutput;
        return Math.max(0.2, hands * (1 - drag / 100.0) * hours * holi * pace);
    }

    static double hiringFactor(State st) {
        return Math.max(0.2, Math.min(1.5, 1 + (st.k.apprenticeSubsidy > 0 ? 0.1 : 0) - (st.k.minWage > st.s.livingWage ? 0.15 * (st.k.minWage - st.s.livingWage) : 0)));
    }

    /** A firm with room for another hand (the busiest open one), or null. */
    static Firm openFirm(State st) {
        Firm best = null;
        for (Firm m : st.firms) if (m.open && !m.town && m.cash > 0 && (best == null || m.revDay > best.revDay)) best = m;
        return best;
    }

    static void closeFirm(State st, int i, String why) {
        Firm m = st.firms.get(i);
        if (!m.open || m.town) return;
        m.open = false;
        st.add("closed", 1);
        for (Folk f : st.folk) if (f.employer == i) { f.working = false; f.employer = NONE; }
        if (st.events.size() < 40) st.events.add("week " + st.weekNo + ": " + (m.name.isEmpty() ? "a firm" : m.name) + " shut (" + why + ")");
    }

    static int arrearsFolk(State st) {
        int n = 0;
        for (Folk f : st.folk) if (!f.gone && f.arrears > 0) n++;
        return n;
    }

    /** The town's contentment: as it stood, moved by the unrest, the wages, the larder, the beds, the spirits and the policies. */
    static double contentment(State st, double burden) {
        Snapshot s = st.s;
        Knobs k = st.k;
        double c = s.contentment;
        c += PolicyMath.unrestContentment((int) Math.round(st.unrest), (int) Math.round(burden)) - PolicyMath.unrestContentment(s.unrest, (int) Math.round(burden0(st)));
        int wagesNow = st.payShare >= 90 ? 5 : st.payShare >= 50 ? 3 : st.payShare >= 20 ? 1 : 0;
        c += wagesNow - s.contentWages;
        if (st.shortage > 0.15) c -= Math.min(6, st.shortage * 12);
        int pop = st.present();
        int homes = s.housing + (int) st.housingBuilt;
        if (pop > homes && s.folk.size() <= s.housing) c -= 5;
        double avgMood = 0;
        int n = 0;
        for (Folk f : st.folk) if (!f.gone) { avgMood += f.mood; n++; }
        c += (n == 0 ? 0 : avgMood / n - moodStart(st)) / 4.0;
        c += policyContent(st) + k.contentAdd;
        c += svcContent(s, st.svcLvl) - svcContent(s, s.svcLevel);           // [glue5] the services as the town feels them
        return Math.max(0, Math.min(100, c));
    }

    /** The burden the town bore at the start (the snapshot's own policies), for the contentment's starting point. */
    static double burden0(State st) {
        if (Double.isNaN(st.burden0)) st.burden0 = burdenWith(st, st.s.now);
        return st.burden0;
    }

    static double burdenWith(State st, Knobs k) {
        int heads = Math.max(1, st.s.grown());
        double bill = 0;
        int working = 0;
        for (Folk f : st.s.folk) if (!f.gone && !f.child && f.working) { bill += f.wage; working++; }
        double weekWage = 7.0 * Math.max(1, bill) / heads;
        double wagePct = working == 0 ? 0 : PolicyMath.averagePct(k.wage, (int) Math.max(1, Math.round(bill / working)));
        double owners = 0;
        for (Folk f : st.s.folk) if (!f.gone && !f.child && f.ownsHouse) owners++;
        return PolicyMath.burden(wagePct, st.s.treasury < 7 * bill || k.wageReach == 1, k.head, st.s.atWar ? k.levy : 0, weekWage, k.toll, k.sales,
            k.land * owners / heads / 2.0, k.luxury);
    }

    static double moodStart(State st) {
        if (Double.isNaN(st.mood0)) {
            double m = 0;
            int n = 0;
            for (Folk f : st.s.folk) if (!f.gone) { m += f.mood; n++; }
            st.mood0 = n == 0 ? 55 : m / n;
        }
        return st.mood0;
    }

    /** The policies' own part in the town's contentment (PolicyBook.contentment reads the same, live). */
    static double policyContent(State st) {
        Knobs k = st.k, n = st.s.now;
        return contentOf(k, st.shortage) - contentOf(n, 0);
    }

    /** What a set of policies does to the town's contentment, in points (the same table the live hook uses: Policies.content). */
    public static double contentOf(Knobs k, double shortage) {
        double c = 0;
        if (k.oldAge > 0) c += Math.min(3, k.oldAge);
        if (k.schoolMeals > 0) c += 1;
        if (k.festival > 0) c += Math.min(4, k.festival / 10.0);
        if (k.holidays > 0) c += Math.min(3, k.holidays);
        if (k.maxHours > 0 && k.maxHours <= 10) c += 1;
        if (k.breadCap > 0) c += shortage > 0.15 ? -Math.min(6, shortage * 12) : 1;
        if (k.rentCap < 100) c += 1;
        if (k.publicHousing > 0) c += 1;
        if (k.curfew == 1) c -= 1;
        if (k.minWage > 0) c += 1;
        return c;
    }

    /** Where a folk's spirits are heading: as they stood, moved by its purse, its work, the town and what it thinks of the policies. */
    static double moodTarget(State st, Folk f) {
        Snapshot s = st.s;
        double m = f.startMood;
        if (!f.working && !f.elder && !f.child) m -= 6;
        if (st.payShare < 100 && f.employer == TOWN) m -= 4;
        if (f.arrears > 0) m -= 3;
        if (st.content >= 80) m += 4; else if (st.content < 25) m -= 6;
        m += PolicyLeanings.folkMood(st.k, st.s.now, f) + st.k.moodAdd;
        return Math.max(0, Math.min(100, m));
    }

    // ------------------------------------------------------------------ the policies' own money

    static void policyDay(State st) {
        Knobs k = st.k;
        Snapshot s = st.s;
        // The old-age allowance: so much a day to each of the old, out of the treasury.
        if (k.oldAge > 0) {
            int elders = 0;
            for (Folk f : st.folk) if (!f.gone && f.elder) elders++;
            double pay = Math.min(Math.max(0, st.treasury), elders * (double) k.oldAge);
            st.treasury -= pay;
            for (Folk f : st.folk) if (!f.gone && f.elder && elders > 0) { f.purse += (int) Math.round(pay / elders); f.takeWeek += pay / elders; }
            st.add("spending", pay);
            st.add("elderPurse", pay);
        }
        // Free school meals: a coin a day for each pupil, to the town's cooks.
        if (k.schoolMeals > 0) {
            int pupils = 0;
            for (Folk f : st.folk) if (!f.gone && f.child) pupils++;
            st.treasury -= pupils;
            st.add("spending", pupils);
        }
        // The apprentices' subsidy: to the masters, a day.
        if (k.apprenticeSubsidy > 0) {
            int ap = 0;
            for (Folk f : st.folk) if (!f.gone && f.apprentice) ap++;
            st.treasury -= ap * k.apprenticeSubsidy;
            st.add("spending", ap * (double) k.apprenticeSubsidy);
        }
        // The reserve: a tenth of what is over a week's wages put by until the target is met.
        if (k.reserve > 0 && st.reserve < k.reserve) {
            double spare = Math.max(0, st.treasury - st.reserve) * 0.1;
            st.reserve = Math.min(k.reserve, st.reserve + spare);
        } else if (k.reserve <= 0) st.reserve = 0;
    }

    // ------------------------------------------------------------------ the week

    static void weekly(State st, Run run) {
        Snapshot s = st.s;
        Knobs k = st.k;
        int grown = st.grown();
        // ---- tax day: the head tax and the levy from every grown hand at work; the poor let off while the treasury can bear it
        boolean mercy = st.treasury >= 3 * townBill(st);
        double headTake = 0;
        int levy = s.atWar ? k.levy : 0;
        for (Folk f : st.folk) {
            if (f.gone || f.child || !f.working) continue;
            int due = k.head + levy + f.arrears;
            if (due <= 0) continue;
            if (st.revolt && f.tier <= 1 && st.die.nextInt(2) == 0) { f.arrears = due; continue; }
            if ((f.tier == 0 || f.purse < due) && mercy && f.arrears == 0) continue;
            int pay = Math.min(f.purse, due);
            f.purse -= pay;
            f.arrears = due - pay;
            headTake += pay;
        }
        st.treasury += headTake;
        st.add("headTax", headTake);
        // ---- the land tax: so much a week from every household that owns its house
        if (k.land > 0) {
            double ev = PolicyMath.evasion(k.land * 10, watchNow(st));
            double take = 0;
            for (Folk f : st.folk) {
                if (f.gone || f.child || !f.ownsHouse) continue;
                int pay = (int) Math.min(f.purse, Math.round(k.land / 2.0 * (1 - ev)));
                f.purse -= pay;
                take += pay;
            }
            st.treasury += take;
            st.add("landTax", take);
        }
        // ---- the toll on the folk's own sales; the duties on imports and on the harbour's trade
        double tollEv = 0;                                                     // the toll is taken at the counter: nothing slips (TaxBook)
        double toll = s.tollBaseWeek * outputIndex(st) * k.toll / 100.0 * (1 - tollEv);
        st.treasury += toll;
        st.add("toll", toll);
        double imports = s.importsWeek * (k.embargo == 1 ? 0.6 : 1) * (k.tradeDeal == 1 ? 1.15 : 1) * Math.max(0.3, 1 - k.tariff / 60.0);
        double duties = imports * k.tariff / 100.0 + harbourLanded(s, k) * k.harbour / 100.0 * (1 - PolicyMath.evasion(k.harbour, watchNow(st)));   // the gate's toll whole; the quay's duty less what slips (Policies.harbourDuty)
        st.treasury += duties;
        st.add("duties", duties);
        // ---- the firms' week: the rates, the licence, the profits tax, a subsidy; the new ones
        double rates = 0, profits = 0, fees = 0, subs = 0;
        for (Firm m : st.firms) {
            if (!m.open || m.town) continue;
            boolean breakOn = k.newFirmBreakWeeks > 0 && m.ageDays < k.newFirmBreakWeeks * 7;
            if (!breakOn && k.rates > 0) {
                long due = k.rates * (m.premises > 0 ? 2L : 1L) * 100L;
                m.cash -= due;
                rates += due / 100.0;
            }
            if (k.licence > 0) {
                long due = k.licence * 100L;
                m.cash -= due;
                fees += k.licence;
            }
            long weekNet = (m.revDay - m.cogsDay - m.rentDay) * 7 - wagesOf(st, m) * 100L * 7;
            if (!breakOn && k.profits > 0 && weekNet > 0) {
                double ev = 0;                                                     // the profits tax is out of the books (TownBudget): nothing slips
                long tax = Math.round(weekNet * k.profits / 100.0 * (1 - ev));
                m.cash -= tax;
                profits += tax / 100.0;
            }
            if (k.subsidy > 0 && k.subsidyIndustry >= 0 && m.industry == k.subsidyIndustry) {
                m.cash += k.subsidy * 100L;
                subs += k.subsidy;
            }
        }
        st.treasury += rates + profits + fees - subs;
        st.add("rates", rates);
        st.add("profitsTax", profits);
        st.add("fees", fees);
        st.add("spending", subs);
        // ---- new firms: as often as the town has opened them of late, by the founders' nerve
        double nerve = 1.0 + (k.startupGrant > 0 ? Math.min(0.5, k.startupGrant / 40.0) : 0) + (k.newFirmBreakWeeks > 0 ? 0.15 + 0.02 * k.newFirmBreakWeeks : 0)
            - k.licence / 10.0 - Math.max(0, k.profits - s.now.profits) / 100.0 - Math.max(0, st.unrest - s.unrest) / 200.0;
        int founded = poisson(st, Math.max(0, s.foundedWeek * nerve * st.foundJitter));
        for (int i = 0; i < founded; i++) {
            Folk founder = null;
            for (Folk f : st.folk) if (!f.gone && !f.child && !f.elder && !f.working) { founder = f; break; }
            if (founder == null) for (Folk f : st.folk) if (!f.gone && !f.child && !f.elder && f.working && f.employer == TOWN && st.die.nextInt(3) == 0) { founder = f; break; }
            if (founder == null) break;
            Firm m = new Firm();
            m.name = "a new firm";
            m.consumer = true;
            m.revDay = avgSmallRev(st);
            m.cogsDay = Math.round(m.revDay * 0.45);
            m.cash = 1500 + k.startupGrant * 100L;
            m.foundedWeek = st.weekNo;
            st.firms.add(m);
            founder.working = true;
            founder.owner = true;
            founder.employer = st.firms.size() - 1;
            founder.wage = Math.max(founder.wage, s.livingWage);
            if (k.startupGrant > 0) {
                st.treasury -= k.startupGrant;
                st.add("spending", k.startupGrant);
            }
            st.add("founded", 1);
        }
        // ---- the week's policy costs: the festival, the wall, the homestead grants, public houses, the building code's premium
        double weekOut = k.festival + k.wallUpkeep;
        st.treasury -= weekOut;
        st.add("spending", weekOut);
        if (k.publicHousing > 0) {
            double houses = k.publicHousing / 4.0;
            double cost = houses * houseCost(st);
            st.treasury -= cost;
            st.housingBuilt += houses;
            st.add("spending", cost);
        }
        double builds = s.buildsMonth / 4.0;
        if (k.buildingCode > 0 && builds > 0) {
            double prem = builds * houseCost(st) * PolicyMath.codeCostPct(k.buildingCode) / 100.0;
            st.treasury -= prem;
            st.add("spending", prem);
        }
        // ---- the bonds' coupon
        double coupon = st.bonds * s.bondRateBp / 10000.0 / 52.0;
        st.treasury -= coupon;
        st.add("spending", coupon);
        // ---- the comings and goings, births and deaths
        double pull = s.arrivalsWeek * k.pullMul * st.moveJitter;
        if (k.borders == 1) pull = 0;
        if (k.homestead > 0) pull *= 1 + Math.min(0.8, k.homestead / 30.0);
        pull *= Math.max(0.2, 1 + (st.content - s.contentment) / 50.0);
        int room = s.housing + (int) st.housingBuilt - st.present();
        if (room <= 0) pull *= 0.4;
        int arrivals = poisson(st, pull);
        for (int i = 0; i < arrivals; i++) {
            Folk f = new Folk();
            f.newcomer = true;
            f.tier = 1;
            f.tierAtStart = -1;
            f.mood = 60;
            f.startMood = 60;
            f.ties = 2;
            f.purse = 4 + k.homestead;
            f.spendDay = avgSpend(st) * 0.7;
            f.wage = s.livingWage;
            Firm at = openFirm(st);
            if (at != null && st.die.nextInt(2) == 0) { f.working = true; f.employer = st.firms.indexOf(at); }
            f.bornWeek = st.weekNo;
            st.folk.add(f);
            if (k.homestead > 0) { st.treasury -= k.homestead; st.add("spending", k.homestead); }
        }
        st.add("arrivals", arrivals);
        double foodRatio = s.foodWant <= 0 ? 1 : Math.min(1.5, s.food / (double) s.foodWant);
        int births = poisson(st, s.birthsWeek * Math.max(0.3, Math.min(1.4, foodRatio)) * Math.max(0.5, st.content / Math.max(20.0, s.contentment)));
        for (int i = 0; i < births; i++) {
            Folk c = new Folk();
            c.child = true;
            c.tierAtStart = -1;
            c.bornWeek = st.weekNo;
            st.folk.add(c);
        }
        int deaths = poisson(st, s.deathsWeek);
        for (Folk f : st.folk) {
            if (deaths <= 0) break;
            if (!f.gone && f.elder) { f.gone = true; deaths--; }
        }
        // ---- the week's crime, sickness and fires
        double poorNow = shareOf(st, f -> f.tier == 0) + shareOf(st, f -> !f.working && !f.child && !f.elder);
        double poor0 = 0;
        int g0 = Math.max(1, s.grown());
        for (Folk f : s.folk) if (!f.gone && !f.child && (f.tier == 0 || !f.working && !f.elder)) poor0++;
        poor0 /= g0;
        double[] l0 = s.svcLevel, l1 = st.svcLvl;
        double svcCrime = ServicesMath.crimeFactor(l1[D_WATCH], l1[D_STREETS], l1[D_RELIEF]) / ServicesMath.crimeFactor(l0[D_WATCH], l0[D_STREETS], l0[D_RELIEF]);
        double crimeMul = (1 + (poorNow - poor0) * 1.2) * crimeLaw(k) / crimeLaw(s.now) * k.crimeMul * svcCrime;
        st.add("crime", Math.max(0, s.crimeWeek * crimeMul * (0.8 + 0.4 * st.die.nextDouble())));
        // [glue5] the sick at a time: as often caught (how catching, ServicesMath.spreadFactor) times as long laid up (illLength),
        // at the health level bought; fewer caught at the bench with sick pay, in the classroom and round the fire with them shut
        double svcSick = ServicesMath.illLength(l1[D_HEALTH]) / ServicesMath.illLength(l0[D_HEALTH])
            * ServicesMath.spreadFactor(l1[D_HEALTH]) / ServicesMath.spreadFactor(l0[D_HEALTH])
            * ServicesMath.policySpread(k.sickPay, k.shutSchool, k.shutTavern) / ServicesMath.policySpread(s.now.sickPay, s.now.shutSchool, s.now.shutTavern);
        st.add("sick", Math.max(0, s.sickNow * k.sickMul * svcSick * (k.schoolMeals > 0 ? 0.9 : 1) * (st.present() > s.housing ? 1.15 : 1)));
        double fireOdds = s.firesMonth / 4.0 * PolicyMath.fireFactor(k.buildingCode) / PolicyMath.fireFactor(s.now.buildingCode) * k.fireMul;
        st.add("fires", poisson(st, fireOdds));
        // ---- the tiers move with the purses (a crude Wealth.tier)
        for (Folk f : st.folk) {
            if (f.gone || f.child) continue;
            f.tier = f.purse <= 2 ? 0 : f.purse < 12 ? 1 : f.purse < 40 ? 2 : f.purse < 120 ? 3 : 4;
        }
        // The approval: as it stood, moved by the contentment and the unrest (the screen's "approval").
        st.approval = Math.max(0, Math.min(100, st.s.approval + (st.content - s.contentment) * 0.6 - (st.unrest - s.unrest) * 0.3
            + PolicyLeanings.fitDelta(k, s.now)));
    }

    /** What the ships land a week under this duty: fewer of them as the port grows dear (ShipCalls.gap's day a tenth). */
    static double harbourLanded(Snapshot s, Knobs k) {
        double gap0 = 7 + s.now.harbour / 10, gap = 7 + k.harbour / 10;
        return s.harbourWeek * gap0 / gap;
    }

    static double crimeLaw(Knobs k) {
        double x = 1.0;
        if (k.curfew == 1) x *= 0.8;
        x *= k.drink == 2 ? 0.92 : k.drink == 1 ? 0.96 : 1.0;
        x *= 1.0 / Math.max(0.5, 0.9 + (k.watchPay - 100) / 400.0);        // its pay (its funded level: ServicesMath.crimeFactor)
        if (k.festival > 0) x *= 1.03;
        return x;
    }

    static double townBill(State st) {
        double b = 0;
        for (Folk f : st.folk) if (!f.gone && f.working && f.employer == TOWN) b += f.wage;
        return b;
    }

    static long wagesOf(State st, Firm m) {
        int i = st.firms.indexOf(m);
        long w = 0;
        for (Folk f : st.folk) if (!f.gone && f.working && f.employer == i) w += f.wage;
        return w;
    }

    static long avgSmallRev(State st) {
        long sum = 0;
        int n = 0;
        for (Firm m : st.firms) if (m.consumer && m.open && !m.town) { sum += m.revDay; n++; }
        return n == 0 ? 600 : Math.max(200, sum / n / 2);
    }

    static double avgSpend(State st) {
        double s = 0;
        int n = 0;
        for (Folk f : st.folk) if (!f.gone && !f.child) { s += f.spendDay; n++; }
        return n == 0 ? 1 : s / n;
    }

    /** What a plain house costs the town to raise, coins: its materials at the price level and its builders' days. */
    static double houseCost(State st) {
        return 60.0 * st.cpi / 10000.0;
    }

    interface FolkTest { boolean test(Folk f); }

    static double shareOf(State st, FolkTest t) {
        int n = 0, all = 0;
        for (Folk f : st.folk) {
            if (f.gone || f.child) continue;
            all++;
            if (t.test(f)) n++;
        }
        return all == 0 ? 0 : n / (double) all;
    }

    /** Every other day: the one with most reason to go, if its reasons outweigh its ties (Migration.assess's own sums). */
    static void migrateOut(State st) {
        Snapshot s = st.s;
        if (!s.hasDestination || st.present() <= 8) return;
        Folk best = null;
        int bestNet = Migration.THINK - 1;
        int homes = s.housing + (int) st.housingBuilt;
        boolean noBed = st.present() > homes;
        boolean townShort = st.treasury < 7 * townBill(st);                     // [lag90] the one sum for them all (nobody's pay moves in here)
        for (Folk f : st.folk) {
            if (f.gone || f.child || f.newcomer && f.bornWeek >= st.weekNo) continue;
            int pts = 0;
            if (st.content < 45) pts += (int) Math.round(45 - st.content);
            if (f.mood < 40) pts += 40 - f.mood;
            if (st.shortage > 0.3) pts += 18;
            if (noBed && f.newcomer) pts += 14;
            if (st.payShare < 100 && f.employer == TOWN) pts += st.payShare < 50 ? 16 : 8;
            pts += PolicyMath.taxPush((int) Math.round(st.unrest));
            if (f.working && f.tier > 0) {                                      // the bite out of its own wage (Policies.wageBite)
                boolean taxed = f.employer == TOWN ? townShort : f.employer >= 0 && st.k.wageReach == 1;
                pts += PolicyMath.wageBite(st.k.wage, f.wage, f.elder, f.newcomer, taxed, f.top == V_WEALTH);
            }
            int net = (int) Math.round((pts - f.ties) * st.moveJitter);
            if (net > bestNet) { bestNet = net; best = f; }
        }
        if (best == null) return;
        best.gone = true;
        if (best.employer >= 0) best.employer = NONE;
        st.add("departures", 1);
        if (st.events.size() < 40) st.events.add("week " + st.weekNo + ": a folk left the town");
    }

    static int poisson(State st, double mean) {
        if (mean <= 0) return 0;
        if (mean > 30) return (int) Math.max(0, Math.round(mean + st.gauss() * Math.sqrt(mean)));
        double l = Math.exp(-mean), p = 1;
        int n = 0;
        do { n++; p *= st.die.nextDouble(); } while (p > l);
        return n - 1;
    }

    // ------------------------------------------------------------------ the week's figures

    static void record(State st, Run run, int w, boolean start) {
        double[] row = st.week;
        if (start) Arrays.fill(row, 0);
        Snapshot s = st.s;
        int pop = st.present();
        int working = st.working();
        int grown = st.grown();
        int out = 0;
        for (Folk f : st.folk) if (!f.gone && !f.child && !f.elder && !f.working) out++;
        int firms = 0;
        for (Firm m : st.firms) if (m.open && !m.town) firms++;
        double taxes = row[metric("wageTax")] + row[metric("headTax")] + row[metric("toll")] + row[metric("profitsTax")] + row[metric("rates")]
            + row[metric("salesTax")] + row[metric("landTax")] + row[metric("luxuryTax")] + row[metric("duties")];
        double revenue = taxes + row[metric("fees")] + row[metric("rent")] + s.otherInDay * 7;
        set(run, "treasury", w, st.treasury);
        set(run, "debt", w, st.debt + st.bonds);
        set(run, "taxes", w, start ? weekTaxesNow(s) : taxes);
        set(run, "revenue", w, start ? weekTaxesNow(s) + s.otherInDay * 7 : revenue);
        set(run, "spending", w, start ? s.extra.getOrDefault("spendingWeek", s.deptOutDay * 7) : row[metric("spending")]);
        set(run, "balance", w, start ? 0 : revenue - row[metric("spending")]);
        set(run, "pop", w, pop);
        set(run, "jobs", w, working);
        set(run, "unemployed", w, out);
        set(run, "firms", w, firms);
        set(run, "output", w, 100 * outputIndex(st));
        set(run, "cpi", w, st.cpi / 100.0);
        set(run, "unemp", w, grown == 0 ? 0 : 100.0 * out / Math.max(1, out + working));
        set(run, "approval", w, st.approval);
        set(run, "contentment", w, st.content);
        set(run, "unrest", w, st.unrest);
        set(run, "reserve", w, Math.min(st.treasury, st.reserve));
        set(run, "housing", w, s.housing + st.housingBuilt - pop);
        set(run, "shortage", w, 100 * st.shortage);
        for (String m : new String[]{ "crime", "sick", "fires", "arrivals", "departures", "spend", "takehome", "wageTax", "headTax", "toll", "profitsTax",
                "rates", "salesTax", "landTax", "luxuryTax", "duties", "fees", "elderPurse", "founded", "closed", "rent" }) {
            set(run, m, w, start ? startFlow(s, m) : row[metric(m)]);
        }
    }

    static void set(Run run, String m, int w, double v) {
        run.series[metric(m)][w] = v;
    }

    /** The town's taxes over the last week, as booked (what week 0 shows). */
    static double weekTaxesNow(Snapshot s) {
        Double v = s.extra.get("taxesWeek");
        return v == null ? 0 : v;
    }

    static double startFlow(Snapshot s, String m) {
        Double v = s.extra.get("week." + m);
        if (v != null) return v;
        return switch (m) {
            case "crime" -> s.crimeWeek;
            case "sick" -> s.sickNow;
            case "fires" -> s.firesMonth / 4.0;
            case "arrivals" -> s.arrivalsWeek;
            case "departures" -> s.departuresWeek;
            case "founded" -> s.foundedWeek;
            case "closed" -> s.closedWeek;
            default -> 0;
        };
    }
}
