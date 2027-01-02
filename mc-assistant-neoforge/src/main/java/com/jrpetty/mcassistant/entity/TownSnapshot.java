package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [policylab] The copy of the town the treasurer's model starts from: read off the real town as it stands this moment,
 * folk by folk (their wages as payday would pay them, who pays them, their purses, what they care for, their spirits and
 * their ties), firm by firm (their tills and their last week's takings, costs and rent), the treasury, its IOUs and bonds,
 * the prices, the larder, the beds, the taxes and every policy, and the town's recent habits from its own books (how
 * often firms open and shut, how many come and go, the crime and the sickness of a week). Reading only: nothing in the town
 * is moved by taking it.
 *
 * <p>The model's baseline money in is calibrated off the treasury's own path: what the treasury did over the last week,
 * with the wages, the departments and the taxes the model reckons for itself taken out, is the rest of what comes in (the
 * takings, the market's surplus, the rents), so an unchanged forecast carries on the way the books have been going.
 */
public final class TownSnapshot {

    private TownSnapshot() {}

    /** The town now. */
    public static TownModel.Snapshot take(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        TownModel.Snapshot s = new TownModel.Snapshot();
        long day = level.getDayTime() / 24000L;
        s.town = Villages.name(id);
        s.day = day;
        s.taxDow = (int) (TaxBook.nextTaxDay(id, day + 1) - (day + 1));
        s.now = PolicyBook.knobsNow(id);
        // ---- the firms
        List<Business> all = Businesses.all(id);
        Map<String, Integer> firmIndex = new HashMap<>();
        double consumerRev = 0, luxuryRev = 0, retail = 0, rentIn = 0;
        for (Business b : all) {
            if (!b.open || b.mirror()) continue;
            TownModel.Firm m = new TownModel.Firm();
            m.name = b.name;
            m.town = b.town();
            m.consumer = consumer(b.type);
            m.producer = producer(b.type);
            m.luxury = b.type == Business.Type.TAVERN || b.type == Business.Type.BREWERY || b.type == Business.Type.ENCHANTER || b.type == Business.Type.THEATRE;
            m.bakery = b.type == Business.Type.BAKERY;
            Business.Day w = b.last(day, 7);
            int days = (int) Math.max(1, Math.min(7, day - b.opened));
            m.revDay = w.revenue / days;
            m.cogsDay = w.cogs / days;
            m.rentDay = w.rent / days;
            m.rentsFromTown = w.rent > 0;
            m.cash = b.till + Math.min(0, b.account);
            m.ageDays = (int) Math.max(0, day - b.opened);
            m.lossDays = b.lossDays;
            m.industry = b.town() ? -1 : Policies.industryOf(id, b);
            var rec = Enterprise.rec(id, b.id);
            m.premises = rec != null ? rec.getInt("premises") : 0;
            firmIndex.put(b.id, s.firms.size());
            s.firms.add(m);
            if (!m.town) {
                retail += w.revenue / 100.0;
                if (m.consumer) consumerRev += m.revDay / 100.0;
                if (m.luxury) luxuryRev += w.revenue / 100.0;
                rentIn += w.rent / 100.0;
            }
        }
        s.retailWeek = retail;
        s.luxuryWeek = luxuryRev + retail * 0.05;
        s.tollBaseWeek = retail;
        s.rentInWeek = rentIn + houseRentsWeek(id);
        // ---- the folk
        int grown = 0, caring = 0, leisure = 0, working = 0, babies = 0, elders = 0, recent = 0, sick = 0;
        double townBill = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive() || f.isShowcase() || f.isHired()) continue;
            TownModel.Folk x = folk(f, id, null);
            Business emp = Businesses.employer(id, f);
            if (x.working) {
                Integer idx = emp == null ? null : firmIndex.get(emp.id);
                x.employer = idx != null && !s.firms.get(idx).town ? idx : TownModel.TOWN;
                if (x.employer == TownModel.TOWN) townBill += x.wage;
                working++;
            }
            if (x.child) babies++;
            else {
                grown++;
                Values.Value top = Values.top(f);
                if (top == Values.Value.WEALTH || top == Values.Value.LEISURE) caring++;
                if (top == Values.Value.LEISURE) leisure++;
            }
            if (x.elder) elders++;
            if (x.newcomer) recent++;
            if (Health.laidUp(f)) sick++;
            s.folk.add(x);
        }
        // What each grown folk spends of a day: the consumer firms' takings shared out by purse and tier.
        double weightSum = 0;
        for (TownModel.Folk x : s.folk) if (!x.child) weightSum += spendWeight(x);
        for (TownModel.Folk x : s.folk) if (!x.child) x.spendDay = weightSum <= 0 ? 0 : consumerRev * spendWeight(x) / weightSum;
        s.caringShare = grown == 0 ? 0 : caring / (double) grown;
        s.leisureShare = grown == 0 ? 0 : leisure / (double) grown;
        // ---- the treasury, its debts, its money in and out
        s.treasury = Ledger.coins(id);
        s.debt = (int) (Accounts.debts(id) / 100);
        s.bonds = (int) (TownBonds.outstanding(id) / 100);
        s.couponsWeek = (int) (TownBonds.weekCoupons(id) / 100);
        s.bondRateBp = TownBonds.rateBp(id) * 52;
        s.borrowLimit = (int) (TownBudget.limit(id) / 100);
        s.reserve = Policies.v(id, "reserve");
        s.marketLive = MarketMaker.live(id);
        // [glue5] The departments' spending book, less the services' part of it (the relief, booked there as it went out), which
        // the model pays through the services' own levers; one book for each coin.
        s.deptOutDay = Math.max(0, TownBudget.spent7(id) / 100.0 - Appropriations.bookedWeek(id)) / 7.0;
        int svcOut = services(level, id, s);
        int[] war = WarChest.drawnWeek(id, day);
        s.warOutDay = Math.max(0, war[0] - war[1]) / 7.0;
        int levied = WarChest.leviedWeek(id, day);
        int taxesWeek = TaxBook.takenOver(id, day, 7, null);
        s.extra.put("taxesWeek", (double) taxesWeek);
        for (String k : new String[]{ "head", "toll", "profits", "rates", "wage", "sales", "land", "levy", "duty" }) {
            s.extra.merge("week." + metricOf(k), (double) TaxBook.takenOver(id, day, 7, k), Double::sum);   // the head tax and the levy, together
        }
        s.extra.merge("week.headTax", (double) levied, Double::sum);         // [glue5] and the militia levy, a head a day at war
        // The rest of what comes in, off the treasury's own path (and the IOUs it ran up): what it did, with the wages, the
        // departments and the budget lines the model pays out taken back out, and the taxes it takes in itself taken off.
        long[] tr = EconIndex.series(id, "treasury"), debt = EconIndex.series(id, "debt");
        double modelOut = townBill * 7 + s.deptOutDay * 7 + svcOut + s.warOutDay * 7;
        s.extra.put("spendingWeek", modelOut);
        if (tr.length >= 8) {
            double dT = tr[tr.length - 1] - tr[tr.length - 8];
            double dD = debt.length >= 8 ? debt[debt.length - 1] - debt[debt.length - 8] : 0;
            double other = (dT - dD + modelOut - taxesWeek - levied) / 7.0;
            s.otherInDay = Math.max(0, other);
        } else {
            long rev = TownBudget.revenue7(id) / 100;
            s.otherInDay = Math.max(0, (rev - taxesWeek) / 7.0);
            if (rev == 0) s.otherInDay = townBill * 0.9;              // no books yet: the town's takings about meet its wages
        }
        // ---- the town's mood and the taxes' bite
        Contentment.View view = Contentment.of(level, id);
        s.contentment = view.score();
        s.contentFood = view.food();
        s.contentHomes = view.homes();
        s.contentWages = view.wages();
        s.unrest = TaxUnrest.level(id);
        s.revolt = TaxUnrest.revolt(id);
        s.lord = Identity.known(id) != null && Government.of(id) == Government.Form.LORD;
        s.arrearsFolk = TaxBook.arrearsTotal(id)[0];
        s.payShare = Math.max(-1, Market.lastShare(id));
        if (s.payShare < 0) s.payShare = 100;
        s.mindFit = MindPolicy.lastScore(id);
        s.approval = PlayerLeader.leaderId(id) != null ? PlayerLeader.approval(id) : Math.max(0, Math.min(100, 50 + s.mindFit * 2 + (s.contentment - 55) / 2));
        s.atWar = !Wars.enemies(id).isEmpty();
        s.hasDestination = !Diplomacy.neighboursOf(id).isEmpty() || !Ledger.links().isEmpty();
        // ---- prices, the larder, the beds
        s.cpi = (int) EconIndex.cpi(id);
        s.inflationDay = Math.max(-0.01, Math.min(0.01, EconIndex.inflationWeek(id) / 7.0));
        s.food = Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(id));
        s.foodWant = Math.max(1, Villages.larderForBirth(id));
        s.housing = Villages.housing(id);
        s.breadWorthPct = (int) Math.round(PriceIndex.factor(id, new ItemStack(Items.BREAD)) * 100);
        // ---- the town's habits, from its own books
        int casesMonth = 0;
        for (Crime.Case c : Crime.cases(id)) if (day - c.day < 28) casesMonth++;
        s.crimeWeek = casesMonth / 4.0;
        s.sickNow = sick;
        s.firesMonth = Treasurer.firesMonth(id);
        s.deathsWeek = elders * 0.06;
        s.birthsWeek = babies / 4.0;
        s.arrivalsWeek = Math.max(0.2, recent / 2.0);
        s.departuresWeek = Treasurer.departuresWeek(id);
        int opened = 0, shut = 0;
        for (Business b : Enterprise.all(id)) {
            if (day - b.opened < 28) opened++;
            if (!b.open && b.closedDay >= 0 && day - b.closedDay < 28) shut++;
        }
        s.foundedWeek = opened / 4.0;
        s.closedWeek = shut / 4.0;
        s.hiresDay = 0.25 + 0.04 * s.firms.size();
        s.buildsMonth = Treasurer.buildsMonth(id);
        long[] trade = new long[2];
        for (int i = 1; i <= 7; i++) {
            long[] t = EconRegion.onDay(id, day - i);
            trade[0] += t[0];
            trade[1] += t[1];
        }
        s.importsWeek = trade[0] / 100.0;
        s.harbourWeek = Policies.landedWeek(id, day);                      // what the foreign ships have landed a week of late
        s.watchLevel = Policies.watchLevel(id);
        s.livingWage = LabourMarket.livingWage(id);
        s.extra.put("clubRateBp", (double) FolkCredit.rateBp(id) * 52);
        s.reliefDay = LabourMarket.live(id) ? Math.max(0, s.livingWage * LabourMarket.RELIEF_SHARE) : 0;   // the rate before the relief's level
        s.confTold = Confidence.told(id);
        Long prem = TownBudget.revenue7ByKind(id).get(Insurance.PREMIUMS);      // [glue5] the mutual, for its lever's paper
        s.extra.put("mutual.premiums", prem == null ? 0.0 : prem / 100.0);
        s.extra.put("mutual.claims", (double) Insurance.mutualClaimsWeek(id, day));
        return s;
    }

    /**
     * [glue5] The services as the model starts from them (Appropriations): each department's need, its appropriation, its
     * posts' wages and its own spending over the last week, and its level; sick pay as paid (else its estimate) and the
     * tavern's takings. Returns what the services spent out of the treasury the last week beyond the wage bill (the relief's
     * rate and its own coin, the others' own spending, the sick pay), for the calibration.
     */
    static int services(ServerLevel level, UUID id, TownModel.Snapshot s) {
        int out = 0;
        for (Appropriations.Dept d : Appropriations.Dept.values()) {
            int i = d.ordinal();
            s.svcNeed[i] = Appropriations.need(id, d);
            s.svcVoted[i] = Appropriations.voted(id, d);
            s.svcPosts[i] = Appropriations.postsWeek(id, d);
            s.svcOwn[i] = Appropriations.ownWeek(id, d);
            s.svcLevel[i] = Appropriations.level(id, d);
            out += s.svcOwn[i] + (d == Appropriations.Dept.RELIEF ? s.svcPosts[i] : 0);
        }
        Appropriations.Policy sp = Appropriations.Policy.SICK_PAY, tav = Appropriations.Policy.SHUT_TAVERN;
        int sick = sp.on(id) ? sp.actual(id) : sp.estimate(level, id);
        s.extra.put("svc.sickpay", (double) sick);
        if (sp.on(id)) out += sick;
        s.extra.put("svc.tavern", (double) (tav.on(id) ? tav.estimated(id) : tav.estimate(level, id)));
        return out;
    }

    static String metricOf(String key) {
        return switch (key) {
            case "head", "levy" -> "headTax";
            case "wage" -> "wageTax";
            case "profits" -> "profitsTax";
            case "sales" -> "salesTax";
            case "land" -> "landTax";
            case "duty" -> "duties";
            default -> key;
        };
    }

    /** What the town's own houses bring in rent a week (Homes' tenants), coins: its budget's book. */
    static double houseRentsWeek(UUID village) {
        Long r = TownBudget.revenue7ByKind(village).get("rents");
        return r == null ? 0 : r / 100.0;
    }

    static boolean consumer(Business.Type t) {
        return switch (t) {
            case CAFE, RESTAURANT, TAVERN, INN, BAKERY, SHOP, BREWERY, THEATRE, STABLES, TAILOR, ENTERPRISE, FISHMARKET, APIARY -> true;
            default -> false;
        };
    }

    static boolean producer(Business.Type t) {
        return switch (t) {
            case FARM, WOODLOT, MINE, FISHERY, RANCH, HUNTING, FOUNDRY, SMITHY, MILL, FLETCHER, POWDER -> true;
            default -> false;
        };
    }

    static double spendWeight(TownModel.Folk x) {
        return 1 + Math.min(4, x.purse / 20.0) + x.tier * 0.5 + (x.working ? 0.5 : 0);
    }

    /** One folk as the model knows it (the snapshot's own index of its employer set by the caller). */
    static TownModel.Folk folk(VillageFolkEntity f, UUID village, @Nullable TownModel.Snapshot s) {
        TownModel.Folk x = new TownModel.Folk();
        x.child = f.isBaby();
        x.elder = !x.child && Policies.old(f);                               // past its working years (not the village elder)
        x.working = !x.child && f.stationTask() != AssistantEntity.StationTask.NONE;
        IndustryWages.Industry ind = IndustryWages.of(f.stationTask());
        x.industry = ind == null ? -1 : ind.ordinal();
        int w = x.working ? JobWorth.atLeadersRate(village, Market.wage(f)) : 0;
        Business emp = x.working ? Businesses.employer(village, f) : null;
        if (x.working && (emp == null || emp.town())) w = IndustryWages.payFor(village, f, w);
        x.wage = w;
        x.employer = x.working ? (emp == null || emp.town() ? TownModel.TOWN : 0) : TownModel.NONE;
        x.purse = f.purse();
        x.tier = Wealth.tierLately(f).ordinal();
        x.tierAtStart = x.tier;
        x.top = Values.top(f).ordinal();
        x.mood = f.persona().mood();
        x.ties = x.child ? 99 : Migration.tiesForMood(f);
        x.newcomer = !x.child && Policies.newcomer(f);
        x.ownsHouse = !x.child && Homes.ownsItsHouse(f);
        x.owner = !x.child && Enterprise.ownsAny(village, f.getUUID());
        x.apprentice = Apprenticeship.APPRENTICE.equals(f.lines().rank);
        x.generous = f.life().has(Social.Trait.GENEROUS);
        x.grumpy = f.life().has(Social.Trait.GRUMPY);
        x.easygoing = f.life().has(Social.Trait.EASYGOING);
        x.cheerful = f.life().has(Social.Trait.CHEERFUL);
        x.conf = Confidence.of(f);                                           // [glue5] its nerve, as the live town reckons it
        x.arrears = TaxBook.arrears(village, f.getUUID());
        return x;
    }
}
