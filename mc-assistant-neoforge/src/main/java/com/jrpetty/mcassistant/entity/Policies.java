package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [policylab] Where the new policies are kept, and what each does in the live game, hook by hook. The levers themselves
 * (their names, ranges, cost models, how the model reads them, who wants them) are PolicyBook's; this class is the town's
 * settings and the places the game asks them:
 * <ul>
 * <li><b>The income tax</b> (Market.taxOn): the schedule, flat or in bands, with its allowance and exemptions; and where the
 *     firms withhold it too (Market.payWages), not only the town's own hands.</li>
 * <li><b>The tax rates set in the lab</b> (TaxBook.head, toll, levy, profits, rates): a finer rate than the council's four
 *     steps, until the council next moves that tax.</li>
 * <li><b>The sales and luxury taxes</b> (Businesses.sale): a share of every private counter's takings, the seller's to pay,
 *     a little of it slipping away as the rate climbs (PolicyMath.evasion).</li>
 * <li><b>The tariff</b> (EconRegion's gate toll on what the market buys from a neighbour): so fewer deals pay.</li>
 * <li><b>The building code</b> (FireSafety.spark's odds; a premium on every building raised), <b>the holiday</b>
 *     (RestDay.today), <b>the working day</b> (WorkHours.endsAt), <b>extra market days</b> (MarketDays), <b>the rent cap</b>
 *     (Homes.rent), <b>the new firms' tax break</b> and <b>the borrowing limit</b> (TownBudget), <b>the bread price cap</b>
 *     (PriceIndex.each, and the bakery's batches: Bakery.wanted), <b>the work drag</b> of a steep rate (the folk's pace).</li>
 * <li><b>What the treasury pays out</b>, each morning or each tax day, coin by coin from the treasury to real purses and
 *     tills: the old-age allowance, free school meals (to the cooks), the apprentices' masters, the chosen industry's
 *     subsidy, the start-up grants and homestead grants as firms open and newcomers settle, the festival, the wall, public
 *     houses (the builders paid and a house put first), the reserve kept back from the wages.</li>
 * <li><b>What it takes in</b>: the land tax from the households that own their houses, the trade licences from every firm.</li>
 * </ul>
 * Every coin each policy moves is booked against it (its account), so the Lab shows what it was estimated to cost and what
 * it has cost since. Kept with the town's civic books (CivicLand, "lab").
 */
public final class Policies {

    private Policies() {}

    /** Coins a week a step of the public baths cost to keep hot. */
    public static final int BATHS_STEP = 5;

    static CompoundTag lab(UUID village) {
        return CivicLand.sub(CivicLand.town(village), "lab");
    }

    static CompoundTag values(UUID village) {
        return CivicLand.sub(lab(village), "v");
    }

    /** A lab lever's value as set, or its default. */
    public static int value(@Nullable UUID village, String id, int dflt) {
        if (village == null) return dflt;
        CompoundTag v = values(village);
        return v.contains(id) ? v.getInt(id) : dflt;
    }

    /** Is this lever set in the lab at all (not its default)? */
    public static boolean set(@Nullable UUID village, String id) {
        return village != null && values(village).contains(id);
    }

    static void put(UUID village, String id, int value) {
        values(village).putInt(id, value);
        CivicLand.changed();
    }

    static void clear(UUID village, String id) {
        values(village).remove(id);
        CivicLand.changed();
    }

    public static int v(@Nullable UUID village, String id) {
        PolicyBook.Lever l = PolicyBook.lever(id);
        return value(village, id, l == null ? 0 : l.dflt());
    }

    // ================================================================== the income tax

    /** The town's income tax schedule: the lab's, or the law's tithe as a flat share. */
    public static PolicyMath.Schedule schedule(@Nullable UUID village) {
        int law = LawBook.taxPercent(village);
        if (village == null || !set(village, "income.scheme") && !set(village, "income.flat") && !set(village, "income.allowance")
            && !set(village, "income.elders") && !set(village, "income.newcomers")) return PolicyMath.Schedule.flat(law);
        boolean prog = v(village, "income.scheme") == 1;
        int flat = value(village, "income.flat", law);
        int a = v(village, "income.band1"), b = Math.max(a + 1, v(village, "income.band2"));
        PolicyMath.Schedule s = prog
            ? new PolicyMath.Schedule(true, flat, new int[]{ 0, a * 100, b * 100 },
                new int[]{ v(village, "income.rate0"), v(village, "income.rate1"), v(village, "income.rate2") }, 0, false, false)
            : PolicyMath.Schedule.flat(flat);
        return s.withExemptions(v(village, "income.allowance") * 25, v(village, "income.elders") == 1, v(village, "income.newcomers") == 1);
    }

    /** The tax on a wage, in hundredths (Market.taxOn): the schedule's, for this folk. */
    public static long wageTaxHundredths(VillageFolkEntity f, int wage) {
        UUID id = f.ownerId();
        PolicyMath.Schedule s = schedule(id);
        return PolicyMath.taxHundredths(s, wage, old(f), newcomer(f));
    }

    /** Past its working years (the old-age allowance's, and the income tax's exemption): sixty-six and over (Lineage.RETIRE_AT). */
    public static boolean old(VillageFolkEntity f) {
        return !f.isBaby() && f.ageYears() >= Lineage.RETIRE_AT;
    }

    /** A folk come to the town in the last fortnight (its first two weeks free, where the schedule says so). */
    static boolean newcomer(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null) return false;
        long came = Migration.cameOn(id, f.getUUID());
        long day = f.level().getDayTime() / 24000L;
        return came >= 0 && day - came < 14 || Newcomers.is(f);
    }

    /**
     * What the income tax on its own wage pushes a working folk to go (Migration.push), by the model's own sum
     * (PolicyMath.wageBite): the town's hands taxed while the treasury takes its share, a firm's hands where the firms withhold.
     */
    public static int wageBite(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null || f.isBaby() || f.stationTask() == AssistantEntity.StationTask.NONE || Wealth.tierLately(f) == Wealth.Tier.POOR) return 0;
        Business emp = Businesses.employer(id, f);
        boolean town = emp == null || emp.town();
        boolean taxed = town ? Market.taxing(id) : everyWage(id);
        if (!taxed) return 0;
        int w = JobWorth.atLeadersRate(id, Market.wage(f));
        if (town) w = IndustryWages.payFor(id, f, w);
        return PolicyMath.wageBite(schedule(id), w, old(f), newcomer(f), true, Values.top(f) == Values.Value.WEALTH);
    }

    /** Does the income tax reach every wage (the firms withholding it), or the town's own hands only? */
    public static boolean everyWage(@Nullable UUID village) {
        return village != null && v(village, "income.reach") == 1;
    }

    /** What a firm's hand pays of its day's wage where the firms withhold the tax (Market.payWages), carried as taxOn carries. */
    public static int withhold(ServerLevel level, UUID village, VillageFolkEntity f, int paid) {
        if (!everyWage(village) || paid <= 0 || Wealth.tierLately(f) == Wealth.Tier.POOR) return 0;
        CompoundTag carry = CivicLand.sub(lab(village), "carry");
        String k = f.getUUID().toString();
        // What the firm keeps back and declares: a firm short of scruple pays its hands a little in hand as the rate climbs
        // (PolicyMath.evasion on the hand's average rate, held down by the watch), the same share the Lab's model loses.
        long h = wageTaxHundredths(f, paid);
        double ev = PolicyMath.evasion((int) Math.round(PolicyMath.averagePct(schedule(village), paid)), watchLevel(village));
        long owed = carry.getLong(k) + Math.round(h * (1 - ev));
        int tax = (int) Math.min(paid, owed / 100);
        carry.putLong(k, owed - tax * 100L);
        if (carry.size() > 4096) carry.getAllKeys().clear();
        if (tax <= 0 || !f.spend(tax)) return 0;
        Ledger.addCoins(village, tax);
        Economy.tax(village, tax);
        TownBudget.in(village, "taxes", tax * 100L);
        TaxBook.book(village, level.getDayTime() / 24000L, "wage", tax);
        book(village, "income.reach", 0, tax);
        return tax;
    }

    // ================================================================== the lab's rates on the council's taxes

    /** The lab's rate on one of the council's taxes, or -1 (the council's step stands). */
    public static int override(@Nullable UUID village, TaxBook.Lever l) {
        if (village == null) return -1;
        String id = "tax." + l.name().toLowerCase(java.util.Locale.ROOT);
        return set(village, id) ? values(village).getInt(id) : -1;
    }

    /** The council moved this tax at its sitting: the lab's own rate on it gives way. */
    public static void councilMoved(UUID village, TaxBook.Lever l) {
        clear(village, "tax." + l.name().toLowerCase(java.util.Locale.ROOT));
    }

    // ================================================================== the sales and luxury taxes

    /**
     * The sales tax (and the luxury tax on a luxury) on a private counter's sale (Businesses.sale): its share of the takings,
     * the price already including it, out of the seller's till into the treasury, less what slips away. Returns the pennies.
     */
    public static long salesTax(ServerLevel level, UUID village, Business b, ItemStack what, long p, long day) {
        if (village == null || p <= 0 || b.town() || b.mirror()) return 0;
        int sales = v(village, "tax.sales"), lux = Budget.luxury(what) ? v(village, "tax.luxury") : 0;
        if (sales <= 0 && lux <= 0) return 0;
        double watch = watchLevel(village);
        long tax = Math.round(p * sales / (100.0 + sales) * (1 - PolicyMath.evasion(sales, watch)));
        long luxTax = Math.round(p * lux / (100.0 + lux) * (1 - PolicyMath.evasion(lux, watch)));
        long all = tax + luxTax;
        if (all <= 0) return 0;
        long paid = Businesses.payOut(level, village, b, all, day);
        Businesses.toTreasury(village, paid);
        Business.Day d = b.today(day);
        d.taxes += all;
        d.spent("taxes", "sales tax", tax);                                 // [biz7]
        d.spent("taxes", "luxury tax", luxTax);
        b.allTime.taxes += all;
        if (tax > 0) { TownBudget.in(village, "sales tax", Math.min(paid, tax)); bookPence(village, "tax.sales", Math.min(paid, tax)); }
        if (luxTax > 0) { TownBudget.in(village, "luxury tax", Math.max(0, paid - tax)); bookPence(village, "tax.luxury", Math.max(0, paid - tax)); }
        carrySales(village, day, paid);
        return all;
    }

    /** The sales taxes' pennies into the tax book's coins, the odd pennies carried. */
    static void carrySales(UUID village, long day, long pence) {
        CompoundTag bk = lab(village);
        long carry = bk.getLong("salesCarry") + pence;
        int coins = (int) (carry / 100);
        bk.putLong("salesCarry", carry - coins * 100L);
        TaxBook.book(village, day, "sales", coins);
    }

    /** [glue5] Sales tax taken elsewhere than at a counter (a commission's fee line, Commissions), already in the treasury: on the
     *  same account as the counters' (the budget's, the policy's, the tax book's). */
    public static void remitSales(UUID village, long day, long pence) {
        if (village == null || pence <= 0) return;
        TownBudget.in(village, "sales tax", pence);
        bookPence(village, "tax.sales", pence);
        carrySales(village, day, pence);
    }

    /** [glue5] A licence fee taken elsewhere than on tax day (a commission's, Commissions), already in the treasury: with the licences. */
    public static void remitLicence(UUID village, long pence) {
        if (village == null || pence <= 0) return;
        TownBudget.in(village, "licences", pence);
        bookPence(village, "licence", pence);
    }

    /** The watch's hold on the town, 0.3 to 1.25: [glue5] its funded level (Appropriations) and its pay (ServicesMath.watchHold,
     *  which the treasurer's model reads too). */
    static double watchLevel(UUID village) {
        return ServicesMath.watchHold(Appropriations.level(village, Appropriations.Dept.WATCH), IndustryWages.pay(village, IndustryWages.Industry.WATCH));
    }

    // ================================================================== trade

    /**
     * The gate toll on what the market buys of a neighbour (EconRegion), in the hundred: the tariff where one is set; nothing
     * between friends under a trade agreement; -1 (no deal at all) with a rival under an embargo.
     */
    public static int gateToll(@Nullable UUID village, boolean rival, int usual) {
        if (village == null) return usual;
        int t = v(village, "tariff");                                   // [glue5] the deals and embargoes are the treaties' (EconRegion.tollFor)
        return t > 0 ? Math.max(usual, t) : usual;
    }

    // ================================================================== the harbour

    /**
     * The harbour duty on what a foreign ship brings in (ShipCalls.moored): its share of her hold's worth, out of her purse,
     * less what slips past the harbourmaster as the rate climbs. Coins; booked with the taxes as "duty", and the hold's worth
     * kept so the Lab knows what the quay lands a week.
     */
    public static int harbourDuty(@Nullable UUID village, int holdWorth, int purse, long day) {
        if (village == null || holdWorth <= 0) return 0;
        noteLanded(village, day, holdWorth);
        int pct = v(village, "harbour");
        if (pct <= 0) return 0;
        int duty = (int) Math.round(holdWorth * pct / 100.0 * (1 - PolicyMath.evasion(pct, watchLevel(village))));
        return Math.max(0, Math.min(purse, duty));
    }

    /** The duty taken: into the treasury's books (the ship's coin itself is moved by the caller). */
    public static void dutyTaken(UUID village, long day, int coins) {
        if (coins <= 0) return;
        TownBudget.in(village, "harbour duty", coins * 100L);
        TaxBook.book(village, day, "duty", coins);
        book(village, "harbour", 0, coins);
    }

    /** The duty on a town ship's landed cargo in another port (Voyages): the port's harbour duty on its worth, coins. */
    public static int portDuty(@Nullable UUID port, int worth) {
        if (port == null || worth <= 0) return 0;
        int pct = v(port, "harbour");
        return pct <= 0 ? 0 : (int) Math.round(worth * pct / 100.0);
    }

    /** Days more between the foreign ships' calls (ShipCalls.gap): a day for every tenth of duty, the dear port shunned. */
    public static int harbourShunned(@Nullable UUID village) {
        return village == null ? 0 : v(village, "harbour") / 10;
    }

    static void noteLanded(UUID village, long day, int worth) {
        ListTag l = CivicLand.list(lab(village), "landed");
        CompoundTag e = new CompoundTag();
        e.putLong("d", day);
        e.putInt("w", worth);
        l.add(e);
        while (l.size() > 24) l.remove(0);
        CivicLand.changed();
    }

    /** What the foreign ships have landed a week, of late (the last four weeks), coins of worth. */
    public static double landedWeek(UUID village, long day) {
        if (!CivicLand.known(village)) return 0;
        int n = 0;
        for (Tag t : CivicLand.list(lab(village), "landed")) {
            CompoundTag e = (CompoundTag) t;
            if (day - e.getLong("d") < 28) n += e.getInt("w");
        }
        return n / 4.0;
    }

    // ================================================================== the public baths

    /** The odds against a cold (Health.chill): the baths kept hot make a chill a quarter rarer a step. */
    public static int coldOdds(@Nullable UUID village, int odds) {
        if (village == null) return odds;
        int b = v(village, "baths");
        return b <= 0 ? odds : (int) Math.round(odds * (1 + 0.25 * b));
    }

    // ================================================================== the building code, the hours, the holidays, the markets

    /** What the building code leaves of the forge's spark odds (FireSafety.spark). */
    public static double fireFactor(@Nullable UUID village) {
        return village == null ? 1.0 : PolicyMath.fireFactor(v(village, "code"));
    }

    /** A town holiday under the holiday entitlement (RestDay.today): so many a month, spread out (never on the market day). */
    public static boolean holiday(@Nullable UUID village, long day) {
        if (village == null) return false;
        int n = v(village, "holidays");
        if (n <= 0) return false;
        // [0.382.0] One that falls on market day is kept another day. (It was dropped, and four a month is one a week: one town in seven
        // had every holiday fall on market day, and never a day off for all its council had voted them.) [chores101] The Monday after,
        // a Sunday's too: kept the day after a Saturday it was on the day of rest, and two towns in seven had no more off than before.
        if (Calendar.isWeekend(day)) return false;
        return holidayFalls(village, day, n) || Calendar.day(day) == Calendar.Day.MONDAY && (holidayFalls(village, day - 1, n) || holidayFalls(village, day - 2, n));
    }

    private static boolean holidayFalls(UUID village, long day, int n) {
        int every = Math.max(2, 28 / n);
        return Math.floorMod(day + village.hashCode(), every) == every - 1;
    }

    /** The hour a day's work ends under the longest working day (WorkHours.endsAt): its start and so many hours. */
    public static int endCap(@Nullable UUID village, int start, int end) {
        if (village == null) return end;
        int h = v(village, "hours");
        return h <= 0 ? end : Math.min(end, start + h);
    }

    /** An extra market day (MarketDays.open, EXTRA): so many a week beyond the town's own. */
    public static boolean extraMarket(@Nullable UUID village, long day) {
        if (village == null) return false;
        int n = v(village, "marketdays");
        if (n <= 0) return false;
        int dow = (int) Math.floorMod(day, 7L);
        int[][] days = { {}, { 3 }, { 1, 4 }, { 1, 3, 5 } };
        for (int d : days[Math.min(3, n)]) if (dow == d) return true;
        return false;
    }

    /**
     * A rent under the rent cap (Homes.rent): at most the cap's share of the going rent, never under a coin. [glue5] One cap:
     * the council's law on rents (LawBook.Law.RENT, which holds the landlords to it too, Landlords.rentCap) is in force or
     * not; the Lab's share is its level (a hundred, the going rent, where it was never set).
     */
    public static int rentCap(@Nullable UUID village, int rent) {
        if (village == null || LawBook.value(village, LawBook.Law.RENT) != 1) return rent;
        int cap = value(village, "rentcap", 100);
        return cap >= 100 ? rent : Math.max(1, (int) Math.floor(rent * cap / 100.0));
    }

    /** [glue5] The rent cap as the book reads it: over a hundred, none; else its share of the going rent. */
    public static int rentCapPct(UUID village) {
        if (LawBook.value(village, LawBook.Law.RENT) != 1) return 105;
        return Math.min(100, value(village, "rentcap", 100));
    }

    /** [glue5] The rent cap set from the book: through the council's law, its level kept with the Lab's policies. */
    static void setRentCap(ServerLevel level, Villages.Village v, int value, String by) {
        if (value > 100) {
            clear(v.id(), "rentcap");
            if (LawBook.value(v.id(), LawBook.Law.RENT) != 0) LawBook.set(level, v, LawBook.Law.RENT, 0, by);
            return;
        }
        put(v.id(), "rentcap", value);
        if (LawBook.value(v.id(), LawBook.Law.RENT) != 1) LawBook.set(level, v, LawBook.Law.RENT, 1, by);
    }

    /** [glue5] A trade agreement in force with any town (Accords): what the book's "trade agreements" reads. */
    public static boolean treatyTrade(UUID village) {
        for (Accords.Accord a : Accords.active(village)) if (a.kind() == Accords.Kind.TRADE) return true;
        return false;
    }

    /** [glue5] An embargo between this town and any other (a treaty's or a rivalry's, Rivalry.embargoed). */
    public static boolean treatyEmbargo(UUID village) {
        for (Villages.Village o : Villages.every()) if (!o.id().equals(village) && Rivalry.embargoed(village, o.id())) return true;
        return false;
    }

    /** A firm young enough for the new firms' tax break (TownBudget: no profits tax, no rates, its first so many weeks). */
    public static boolean taxBreak(@Nullable UUID village, Business b, long day) {
        if (village == null || b == null) return false;
        int weeks = v(village, "newfirms");
        return weeks > 0 && day - b.opened < weeks * 7L;
    }

    /** What the town may owe its market before its works wait (TownBudget.limit), under the borrowing limit. */
    public static long borrowLimit(@Nullable UUID village, long limit) {
        if (village == null) return limit;
        int pct = v(village, "borrow");
        return pct == 100 ? limit : Math.round(limit * pct / 100.0);
    }

    /** The bread price under the cap (PriceIndex.each): at most the cap's share of its usual worth. */
    public static double priceCap(@Nullable UUID village, ItemStack one, double price, double usual) {
        if (village == null || !one.is(Items.BREAD)) return price;
        int cap = v(village, "breadcap");
        return cap <= 0 ? price : Math.min(price, usual * cap / 100.0);
    }

    /** The bakery's batches under the cap (Bakery.wanted): fewer loaves where the cap is under what bread would fetch. */
    public static int bakeUnderCap(@Nullable UUID village, net.minecraft.world.item.Item what, int wanted) {
        if (village == null || what != Items.BREAD) return wanted;
        int cap = v(village, "breadcap");
        if (cap <= 0) return wanted;
        double free = PriceIndex.factor(village, new ItemStack(Items.BREAD)) * 100;
        double[] c = PolicyMath.capped(cap, (int) Math.round(Math.max(1, free)));
        return (int) Math.floor(wanted * c[0]);
    }

    /** The shortage the bread cap is making, in the hundred of what is asked for (the Lab's own reading). */
    public static int breadShortage(@Nullable UUID village) {
        if (village == null) return 0;
        int cap = v(village, "breadcap");
        if (cap <= 0) return 0;
        double free = PriceIndex.factor(village, new ItemStack(Items.BREAD)) * 100;
        return (int) Math.round(100 * PolicyMath.capped(cap, (int) Math.round(Math.max(1, free)))[2]);
    }

    /**
     * How much faster or slower the folk work for the policies (VillageFolkEntity.villageWorkPercent): the drag of a steep
     * marginal rate on a middling wage, where the tax reaches them.
     */
    public static int workPercent(@Nullable UUID village) {
        if (village == null || !set(village, "income.scheme") && !set(village, "income.flat")) return 0;
        PolicyMath.Schedule s = schedule(village);
        return -PolicyMath.workDrag(PolicyMath.marginalPct(s, 3), leisureShare(village));
    }

    /** [lag102] The share, counted afresh every ten seconds: each hand's every stroke of work asked it of the whole town. */
    private static final java.util.Map<UUID, double[]> LEISURE = new java.util.concurrent.ConcurrentHashMap<>();

    static double leisureShare(UUID village) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return countLeisure(village);
        int now = server.getTickCount(), folk = Villages.headcount(village);
        double[] had = LEISURE.get(village);
        if (had != null && had[1] == folk && now >= had[0] && now - had[0] < 200) return had[2];
        double share = countLeisure(village);
        LEISURE.put(village, new double[]{ now, folk, share });
        return share;
    }

    private static double countLeisure(UUID village) {
        List<VillageFolkEntity> g = CivicLand.grown(village);
        if (g.isEmpty()) return 0;
        int n = 0;
        for (VillageFolkEntity f : g) if (Values.top(f) == Values.Value.LEISURE) n++;
        return n / (double) g.size();
    }

    // ================================================================== the treasury's own payments

    /** Each morning (PolicyBook's round): the day's allowances and grants, coin by coin, and the reserve kept back. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag lab = lab(id);
        if (lab.getLong("morning") == day + 1) return;
        lab.putLong("morning", day + 1);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && f.isAlive()) folk.add(f);
        // The old-age allowance.
        int old = v(id, "oldage");
        if (old > 0) {
            for (VillageFolkEntity f : folk) {
                if (!old(f)) continue;
                int got = Ledger.takeCoins(id, old);
                if (got <= 0) break;
                f.earn(got);
                book(id, "oldage", got, 0);
            }
        }
        // Free school meals: a coin a child, to the town's cooks (the bakery's till, else a cook's purse).
        if (v(id, "meals") == 1) {
            int kids = 0;
            for (VillageFolkEntity f : folk) if (f.isBaby()) kids++;
            if (kids > 0) {
                int got = Ledger.takeCoins(id, kids);
                if (got > 0) {
                    Business bakery = null;
                    for (Business b : Businesses.all(id)) if (b.open && !b.town() && b.type == Business.Type.BAKERY) { bakery = b; break; }
                    if (bakery != null) {
                        bakery.till += got * 100L;
                        Businesses.dirty();
                    } else {
                        VillageFolkEntity cook = null;
                        for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.COOK) { cook = f; break; }
                        if (cook != null) cook.earn(got); else Ledger.addCoins(id, got);
                    }
                    book(id, "meals", got, 0);
                }
            }
        }
        // The apprentices' masters.
        int ap = v(id, "apprentices");
        if (ap > 0) {
            for (VillageFolkEntity f : folk) {
                FolkLines l = f.lines();
                if (!Apprenticeship.APPRENTICE.equals(l.rank) || l.master == null) continue;
                if (!(level.getEntity(l.master) instanceof VillageFolkEntity m) || !m.isAlive()) continue;
                int got = Ledger.takeCoins(id, ap);
                if (got <= 0) break;
                m.earn(got);
                book(id, "apprentices", got, 0);
            }
        }
        // The reserve: kept back from the wages (Market.saveFor), its target, so the treasury never pays it out.
        int reserve = v(id, "reserve");
        if (reserve > 0) Market.saveFor(id, "the reserve", reserve, level.getGameTime());
        else Market.bought(id, "the reserve");
        // The start-up grants and the homestead grants.
        grants(level, v, day, folk);
        // The building code's premium on every building raised.
        int code = v(id, "code");
        int built = Ledger.buildings(id).size();
        int was = lab.contains("built") ? lab.getInt("built") : built;
        lab.putInt("built", built);
        if (code > 0 && built > was) {
            int prem = (int) Math.round((built - was) * houseCost(level, id) * PolicyMath.codeCostPct(code) / 100.0);
            payBuilders(level, id, folk, prem, "code");
        }
        // Tax day: the week's charges.
        if (TaxBook.taxDay(id, day)) weekly(level, v, day, folk);
        CivicLand.changed();
    }

    /** What a plain house costs the town to raise, coins: its materials at the town's prices and its builders' days. */
    static double houseCost(ServerLevel level, UUID village) {
        return 60.0 * EconIndex.cpi(village) / 10000.0;
    }

    /** Coin to the town's builders (its works' hands, the haulers; else its storekeepers, else anybody grown), out of the treasury, booked against a policy. */
    static int payBuilders(ServerLevel level, UUID village, List<VillageFolkEntity> folk, int coins, String policy) {
        if (coins <= 0) return 0;
        List<VillageFolkEntity> to = new ArrayList<>();
        for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.HAUL) to.add(f);      // the town's works' hands build
        if (to.isEmpty()) for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.STORE) to.add(f);
        if (to.isEmpty()) for (VillageFolkEntity f : folk) if (!f.isBaby()) to.add(f);
        if (to.isEmpty()) return 0;
        int got = Ledger.takeCoins(village, coins);
        for (int i = 0; i < got; i++) to.get(i % to.size()).earn(1);
        book(village, policy, got, 0);
        return got;
    }

    /** A grant to each new firm as it opens, and to each newcomer as it settles (once each). */
    static void grants(ServerLevel level, Villages.Village v, long day, List<VillageFolkEntity> folk) {
        UUID id = v.id();
        CompoundTag lab = lab(id);
        int grant = v(id, "startup");
        CompoundTag seen = CivicLand.sub(lab, "firmsSeen");
        boolean first = !lab.getBoolean("firmsLooked");
        for (Business b : Enterprise.open(id)) {
            if (seen.contains(b.id)) continue;
            seen.putBoolean(b.id, true);
            if (first || grant <= 0 || day - b.opened > 2) continue;
            long got = Businesses.fromTreasury(id, grant * 100L);
            if (got <= 0) continue;
            b.till += got;
            b.note(day, "a start-up grant of " + Businesses.pence(got) + " from the town");
            Businesses.dirty();
            book(id, "startup", (int) (got / 100), 0);
            Villages.tell(id, day, b.name + " was given the town's start-up grant (" + Businesses.pence(got) + ")");
        }
        lab.putBoolean("firmsLooked", true);
        int home = v(id, "homestead");
        CompoundTag granted = CivicLand.sub(lab, "homesteads");
        for (VillageFolkEntity f : folk) {
            if (f.isBaby() || granted.contains(f.getUUID().toString()) || !newcomer(f)) continue;
            granted.putLong(f.getUUID().toString(), day);
            if (home <= 0) continue;
            int got = Ledger.takeCoins(id, home);
            if (got <= 0) continue;
            f.earn(got);
            f.persona().remember(day, "the town gave me a homestead grant of " + got + (got == 1 ? " coin" : " coins"), 3);
            book(id, "homestead", got, 0);
        }
    }

    /** Tax day: the land tax, the trade licences, the chosen industry's subsidy, the festival, the wall, public houses. */
    static void weekly(ServerLevel level, Villages.Village v, long day, List<VillageFolkEntity> folk) {
        UUID id = v.id();
        // The land tax: so much a week from every household that owns its house, shared among its grown folk.
        int land = v(id, "tax.land");
        if (land > 0) {
            java.util.Map<Object, List<VillageFolkEntity>> houses = new java.util.HashMap<>();
            for (VillageFolkEntity f : folk) {
                if (f.isBaby() || !Homes.ownsItsHouse(f)) continue;
                Homes.Home h = Homes.homeOf(id, f.getUUID());
                houses.computeIfAbsent(h == null ? f.getUUID() : h.anchor, k -> new ArrayList<>()).add(f);
            }
            double ev = PolicyMath.evasion(land * 10, watchLevel(id));
            int take = 0;
            for (java.util.Map.Entry<Object, List<VillageFolkEntity>> e : houses.entrySet()) {
                List<VillageFolkEntity> hh = e.getValue();
                // [glue5] the property tax by where the house stands (LandValue.ratesPermille): a dear lot pays more
                double rate = e.getKey() instanceof net.minecraft.core.BlockPos at ? LandValue.ratesPermille(id, at, land * 1000) / 1000.0 : land;
                int due = (int) Math.round(rate * (1 - ev));
                for (VillageFolkEntity f : hh) {
                    if (due <= 0) break;
                    int share = Math.min(f.purse(), (due + hh.size() - 1) / hh.size());
                    if (share > 0 && f.spend(share)) { due -= share; take += share; }
                }
            }
            if (take > 0) {
                Ledger.addCoins(id, take);
                Economy.tithe(id, take);
                TownBudget.in(id, "land tax", take * 100L);
                TaxBook.book(id, day, "land", take);
                book(id, "tax.land", 0, take);
            }
        }
        // The trade licences: so much a week from every private firm, out of its till.
        int lic = v(id, "licence");
        int subInd = v(id, "subsidy.industry"), sub = v(id, "subsidy");
        for (Business b : Businesses.all(id)) {
            if (!b.open || b.town() || b.mirror()) continue;                // every private counter, as the model counts them
            if (lic > 0) {
                long paid = Businesses.payOut(level, id, b, lic * 100L, day);
                Businesses.toTreasury(id, paid);
                if (paid > 0) {
                    b.today(day).spent("taxes", "trade licence", paid);    // [biz7]
                    b.today(day).taxes += paid;
                    TownBudget.in(id, "licences", paid);
                    bookPence(id, "licence", paid);
                }
            }
            if (sub > 0 && subInd >= 0 && subInd < IndustryWages.Industry.values().length && industryOf(id, b) == subInd) {
                long got = Businesses.fromTreasury(id, sub * 100L);
                if (got > 0) {
                    b.till += got;
                    b.note(day, "the town's subsidy to " + IndustryWages.Industry.values()[subInd].word() + ": " + Businesses.pence(got));
                    book(id, "subsidy", (int) (got / 100), 0);
                }
            }
        }
        Businesses.dirty();
        // The festival: its budget spent at the tavern and the café (the food and the drink), a feast for the week.
        int fest = v(id, "festival");
        if (fest > 0) {
            int got = Ledger.takeCoins(id, fest);
            if (got > 0) {
                List<Business> at = new ArrayList<>();
                for (Business b : Businesses.all(id)) if (b.open && !b.town() && (b.type == Business.Type.TAVERN || b.type == Business.Type.CAFE || b.type == Business.Type.BAKERY)) at.add(b);
                if (at.isEmpty()) {
                    // No tavern or café: the musicians and the cooks among the folk.
                    List<VillageFolkEntity> to = new ArrayList<>();
                    for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.COOK || f.stationTask() == AssistantEntity.StationTask.BREW) to.add(f);
                    if (to.isEmpty()) for (VillageFolkEntity f : folk) if (!f.isBaby()) to.add(f);
                    for (int i = 0; i < got && !to.isEmpty(); i++) to.get(i % to.size()).earn(1);
                } else {
                    for (int i = 0; i < at.size(); i++) at.get(i).till += (long) got * 100 / at.size();
                    Businesses.dirty();
                }
                lab(id).putLong("festDay", day + 1);
                book(id, "festival", got, 0);
                Villages.tell(id, day, "the town's festival budget (" + got + " coins) was spent on a feast at " + (at.isEmpty() ? "the square" : at.get(0).name));
            }
        }
        // The public baths: their fuel and their keepers, to the healers (else the tavern's till).
        int baths = v(id, "baths");
        if (baths > 0) {
            List<VillageFolkEntity> keepers = new ArrayList<>();
            for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.HEAL) keepers.add(f);
            int due = baths * BATHS_STEP;
            Business tavern = null;
            if (keepers.isEmpty()) for (Business b : Businesses.all(id)) if (b.open && !b.town() && b.type == Business.Type.TAVERN) { tavern = b; break; }
            if (!keepers.isEmpty() || tavern != null) {
                int got = Ledger.takeCoins(id, due);
                if (got > 0) {
                    if (tavern != null) { tavern.till += got * 100L; Businesses.dirty(); }
                    else for (int i = 0; i < got; i++) keepers.get(i % keepers.size()).earn(1);
                    book(id, "baths", got, 0);
                }
            }
        }
        // The wall: its upkeep to the builders and the haulers who mend it.
        int wall = v(id, "wall");
        if (wall > 0 && Villages.hasBuilt(id, "fortify")) payBuilders(level, id, folk, wall, "wall");
        // The great works commissioned from the Lab: their builders' week.
        Projects.weekly(level, v, folk);
        // Public houses: so many a month; a week's share of one paid to the builders, and the next house put first.
        int pub = v(id, "housing");
        if (pub > 0) {
            int cost = (int) Math.round(pub / 4.0 * houseCost(level, id));
            payBuilders(level, id, folk, cost, "housing");
            Villages.request(id, "house");
        }
    }

    /** The industry a firm's hands are most of (its own trade's), or -1. */
    static int industryOf(UUID village, Business b) {
        int[] n = new int[IndustryWages.Industry.values().length];
        for (VillageFolkEntity f : Businesses.staff(village, b)) {
            IndustryWages.Industry i = IndustryWages.of(f.stationTask());
            if (i != null) n[i.ordinal()]++;
        }
        int best = -1;
        for (int i = 0; i < n.length; i++) if (n[i] > 0 && (best < 0 || n[i] > n[best])) best = i;
        return best;
    }

    /** Was a festival held on the budget this week (its part in the contentment)? */
    static boolean festivalThisWeek(UUID village, long day) {
        long f = lab(village).getLong("festDay");
        return f > 0 && day + 1 - f < 7;
    }

    // ================================================================== each policy's account

    /** So many coins out of the treasury (or in) on a policy's account, today. */
    static void book(UUID village, String policy, int out, int in) {
        if (village == null || out == 0 && in == 0) return;
        CompoundTag a = CivicLand.sub(CivicLand.sub(lab(village), "acct"), policy);
        long day = Accounts.dayNow();
        ListTag days = CivicLand.list(a, "d");
        CompoundTag last = days.isEmpty() ? null : days.getCompound(days.size() - 1);
        if (last == null || last.getLong("day") != day) {
            last = new CompoundTag();
            last.putLong("day", day);
            days.add(last);
            while (days.size() > 56) days.remove(0);
        }
        last.putInt("out", last.getInt("out") + out);
        last.putInt("in", last.getInt("in") + in);
        a.putLong("allOut", a.getLong("allOut") + out);
        a.putLong("allIn", a.getLong("allIn") + in);
        CivicLand.changed();
    }

    static void bookPence(UUID village, String policy, long pence) {
        CompoundTag a = CivicLand.sub(CivicLand.sub(lab(village), "acct"), policy);
        long carry = a.getLong("pc") + pence;
        int coins = (int) (carry / 100);
        a.putLong("pc", carry - coins * 100L);
        if (coins > 0) book(village, policy, 0, coins);
    }

    /** A policy's net cost over the last so many days (out less in), coins; negative: it earns. */
    public static int netCost(UUID village, String policy, int days) {
        CompoundTag a = CivicLand.sub(CivicLand.sub(lab(village), "acct"), policy);
        long day = Accounts.dayNow();
        int n = 0;
        for (Tag t : CivicLand.list(a, "d")) {
            CompoundTag e = (CompoundTag) t;
            if (day - e.getLong("day") < days) n += e.getInt("out") - e.getInt("in");
        }
        return n;
    }

    /** Days with any booking on a policy's account (how long the actual has had to show). */
    public static int bookedDays(UUID village, String policy) {
        return CivicLand.list(CivicLand.sub(CivicLand.sub(lab(village), "acct"), policy), "d").size();
    }

    // ================================================================== tests

    /** Tests: the town's policy settings and the policies' accounts, as text. */
    public static String labForTests(UUID village) {
        return values(village).toString() + CivicLand.sub(lab(village), "acct");
    }

    public static void setForTests(UUID village, String id, int value) {
        put(village, id, value);
    }

    public static void clearForTests(UUID village, String id) {
        clear(village, id);
    }

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        lab(v.id()).remove("morning");
        morning(level, v, day);
    }

    public static void weeklyForTests(ServerLevel level, Villages.Village v, long day) {
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v.id())) if (a instanceof VillageFolkEntity f && f.isAlive()) folk.add(f);
        weekly(level, v, day, folk);
    }

    static Set<String> names(List<VillageFolkEntity> l) {
        Set<String> s = new HashSet<>();
        for (VillageFolkEntity f : l) s.add(f.displayNameCap());
        return s;
    }
}
