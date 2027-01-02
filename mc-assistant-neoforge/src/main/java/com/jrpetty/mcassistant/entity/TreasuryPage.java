package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.net.TreasuryNetwork;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * [policylab] The Policy Lab's pages and buttons, on the server (client/TreasuryScreen draws them): the accounts, the
 * taxes and who pays them, the scenario builder and the side-by-side comparison, the sweeps and the two-tax heat map, the
 * distribution of winners and losers, the great works' appraisals, the growth planner, the record of every change's
 * estimate against what it cost, and the treasurer's accuracy. Every forecast is run here on a fresh copy of the town
 * (TownSnapshot, TownModel) and corrected by the treasurer's bias; nothing is moved unless the leader presses Enact.
 *
 * <p>Who may do what: anybody may read the accounts at the Town Hall; the leader and the treasurer may run the Lab; the
 * leader enacts (put to the vote the town's form asks for); a player treasurer advises the leader.
 */
public final class TreasuryPage {

    private TreasuryPage() {}

    /** The forecast figures sent for the charts. */
    static final String[] SENT = { "treasury", "debt", "balance", "revenue", "spending", "taxes", "pop", "jobs", "unemp", "firms", "output", "cpi",
        "approval", "contentment", "unrest", "crime", "sick", "fires", "arrivals", "departures", "spend", "takehome", "shortage", "housing" };
    static final String[] TAX_KEYS = { "wageTax", "headTax", "toll", "profitsTax", "rates", "salesTax", "landTax", "luxuryTax", "duties", "fees" };

    // ------------------------------------------------------------------ opening

    public static void open(ServerPlayer p, Villages.Village v, String tab) {
        send(p, v, tab, null, "", "");
    }

    /** The Town Hall's Treasury button, or the talk menu: the Lab for the town the player is in. */
    public static void openHere(ServerPlayer p, String tab) {
        Villages.Village v = GovActions.here(p);
        if (v == null) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("There is no town near enough. Walk into one first."), true);
            return;
        }
        open(p, v, tab);
    }

    static void send(ServerPlayer p, Villages.Village v, String tab, CompoundTag result, String said, String kind) {
        CompoundTag t = page(p.serverLevel(), v, p);
        t.putString("tab", tab);
        if (result != null) t.put("result", result);
        t.putString("said", said);
        t.putString("saidKind", kind);
        TreasuryNetwork.send(p, t);
    }

    // ------------------------------------------------------------------ the page

    public static CompoundTag page(ServerLevel level, Villages.Village v, ServerPlayer p) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        CompoundTag t = new CompoundTag();
        t.putString("town", Villages.name(id));
        t.putLong("day", day);
        t.putString("treasurer", Treasurer.name(id));
        t.putInt("record", Treasurer.record(id));
        boolean run = p != null && Treasurer.mayRun(id, p.getUUID()), enact = p != null && Treasurer.mayEnact(id, p.getUUID());
        t.putBoolean("mayRun", run);
        t.putBoolean("mayEnact", enact);
        t.putString("role", enact ? "leader" : run ? "treasurer" : "citizen");
        t.putString("leader", PlayerLeader.leaderId(id) != null ? PlayerLeader.leaderName(id) : Policy.of(id) != null ? Policy.of(id).who() : "");
        t.putString("form", Identity.known(id) == null ? "" : Government.of(id).words);
        t.put("era", EconomyEra.snapshot(level, id));                       // [eras] the stage, the road, what is locked
        t.putString("payroll", Payroll.budgeted(id) ? Payroll.line(id) : "");   // [econ7] the town's hands paid by its budget
        t.putString("mint", TownMint.treasuryLine(level, id));             // [econ7-mint] the press, the minter, the reserve, the estimate
        t.putInt("treasury", Ledger.coins(id));
        t.putInt("debt", (int) ((Accounts.debts(id) + TownBonds.outstanding(id)) / 100));
        t.putInt("bondRoom", (int) (TownBonds.room(id) / 100));
        t.putInt("bondRate", TownBonds.rateBp(id));
        TownModel.Snapshot snap = TownSnapshot.take(level, v);
        t.put("levers", levers(id, snap));
        t.put("accounts", accounts(level, id, day));
        t.put("taxes", taxes(level, id, day, snap));
        t.put("history", history(id, day));
        t.put("accuracy", accuracy(id));
        t.put("projects", projects(id, snap));
        t.put("growth", growth(snap, day));
        CompoundTag tb = Treasurer.book(id);
        t.putString("advice", tb.getString("advice"));
        t.putString("lastMove", tb.getString("lastMove"));
        t.putString("playerAdvice", tb.getLong("playerAdviceDay") >= day - 7 ? tb.getString("playerAdvice") : "");
        return t;
    }

    static ListTag levers(UUID id, TownModel.Snapshot snap) {
        ListTag out = new ListTag();
        for (PolicyBook.Lever l : PolicyBook.all()) {
            CompoundTag e = new CompoundTag();
            e.putString("id", l.id);
            e.putString("name", l.name);
            e.putString("group", l.group.label);
            e.putString("kind", l.kind.name());
            e.putInt("min", l.min);
            e.putInt("max", l.max);
            e.putInt("step", l.step);
            int now = l.kind == PolicyBook.Kind.ACTION ? 0 : l.now(id);
            e.putInt("now", now);
            e.putString("does", l.does);
            e.putString("unit", l.unit);
            e.putBoolean("lab", l.lab);
            String why = l.why(id);
            if (why != null) e.putString("barred", why);
            // Every value in words (a lever's range is short: three hundred at the most, bonds in tens).
            ListTag w = new ListTag();
            for (int x = l.min; x <= l.max; x += l.step) w.add(StringTag.valueOf(l.say(x)));
            e.put("words", w);
            // The cost on paper of a step either way, for the slider's hint.
            PolicyBook.Cost up = l.paper.of(snap, now, l.clamp(now + l.step));
            e.putInt("stepWeek", up.week());
            out.add(e);
        }
        return out;
    }

    // ------------------------------------------------------------------ the accounts

    /**
     * [glue5] The week's money in, by kind, and out, by line: one book for the Treasury's accounts and the treasurer's weeks.
     * Each coin once: the town's hands' wages (less the services' posts, which are the services' spending); the departments'
     * spending book (less the relief booked there, which is the services'); the six services as the Services page shows them
     * spent (their posts' wages and their own coin, and the relief's rate); the war's draws on the treasury; the bonds; each
     * policy's own coin as it booked it.
     */
    static void weekBook(UUID id, long day, CompoundTag in, CompoundTag out) {
        for (String k : new String[]{ "head", "levy", "wage", "toll", "profits", "rates", "sales", "land", "duty", "players" }) {
            int n = TaxBook.takenOver(id, day, 7, k);
            if (n != 0) in.putInt(taxName(k), n);
        }
        int levied = WarChest.leviedWeek(id, day);
        if (levied > 0) in.putInt("Militia levy (the war chest)", levied);
        for (Map.Entry<String, Long> e : TownBudget.revenue7ByKind(id).entrySet()) {
            String k = e.getKey();
            if (k.equals("taxes") || k.equals("profits") || k.equals("business rates") || k.equals("sales tax") || k.equals("land tax") || k.equals("luxury tax") || k.equals("harbour duty")) continue;
            if (k.equals("licences")) continue;                                // the licence's own line, with the policies below
            int n = (int) (e.getValue() / 100);
            if (n != 0) in.putInt(capital(k), n);
        }
        int svc = 0, posts = 0;
        for (Appropriations.Dept d : Appropriations.Dept.values()) {
            svc += Appropriations.spentWeek(id, d);
            if (d != Appropriations.Dept.RELIEF) posts += Appropriations.postsWeek(id, d);
        }
        // [econ7] A town that pays its hands by its budget: what it paid them this week, not what every hand would cost.
        int handsWeek = Payroll.budgeted(id) ? Payroll.paidWeek(id, day) : Market.wageBill(id) * 7;
        out.putInt("Wages (the town's hands)", Math.max(0, handsWeek - posts));
        int depts = (int) Math.max(0, TownBudget.spent7(id) / 100 - Appropriations.bookedWeek(id));
        if (depts > 0) out.putInt("Departments (goods, posts)", depts);
        if (svc > 0) out.putInt("The services (six departments)", svc);
        int sick = Appropriations.Policy.SICK_PAY.actual(id);
        if (sick > 0) out.putInt("Sick pay", sick);
        int claims = Insurance.mutualClaimsWeek(id, day);                   // [glue5] the mutual's premiums are an in-line of the budget's
        if (claims > 0) out.putInt("The mutual's claims", claims);
        int[] war = WarChest.drawnWeek(id, day);
        if (war[0] > 0) out.putInt("The war (pay, kit, bread)", war[0]);
        int coupons = (int) (TownBonds.weekCoupons(id) / 100);
        if (coupons > 0) out.putInt("Bond coupons", coupons);
        CompoundTag acct = CivicLand.sub(Policies.lab(id), "acct");
        for (String k : acct.getAllKeys()) {
            int n = Policies.netCost(id, k, 7);
            PolicyBook.Lever l = PolicyBook.lever(k);
            String name = l != null ? l.name : k.startsWith("project.") ? "Works: " + Projects.kind(k.substring(8)).name() : capital(k);
            if (n > 0) out.putInt(name, out.getInt(name) + n);
            else if (n < 0 && l != null && !k.startsWith("tax.")) in.putInt(name, -n);
        }
    }

    static CompoundTag accounts(ServerLevel level, UUID id, long day) {
        CompoundTag a = new CompoundTag();
        // The week's money in, by kind, and out, by line (the treasurer's last week, else worked out now).
        CompoundTag in = new CompoundTag(), out = new CompoundTag();
        weekBook(id, day, in, out);
        List<String> war = WarChest.treasuryLines(id);                       // [glue5] the war's purse, in words
        if (!war.isEmpty()) {
            ListTag wl = new ListTag();
            for (String w : war) wl.add(StringTag.valueOf(w));
            a.put("war", wl);
        }
        a.put("in", in);
        a.put("out", out);
        // The weeks, oldest first.
        ListTag weeks = new ListTag();
        for (Tag x : CivicLand.list(Treasurer.book(id), "weeks")) weeks.add(x.copy());
        a.put("weeks", weeks);
        // The days: the treasury and the taxes (the treasurer's book, else the economy's series).
        ListTag days = new ListTag();
        for (Tag x : CivicLand.list(Treasurer.book(id), "days")) days.add(x.copy());
        if (days.isEmpty()) {
            long[] tr = EconIndex.series(id, "treasury"), dd = EconIndex.series(id, "day");
            for (int i = 0; i < tr.length; i++) {
                CompoundTag e = new CompoundTag();
                e.putLong("d", i < dd.length ? dd[i] : i);
                e.putInt("treasury", (int) tr[i]);
                e.putInt("taxes", TaxBook.takenOver(id, i < dd.length ? dd[i] : day, 1, null));
                days.add(e);
            }
        }
        a.put("days", days);
        return a;
    }

    static String taxName(String k) {
        return switch (k) {
            case "head" -> "Head tax";
            case "levy" -> "War levy";
            case "wage" -> "Income tax";
            case "toll" -> "Market toll";
            case "profits" -> "Profits tax";
            case "rates" -> "Business rates";
            case "sales" -> "Sales and luxury tax";
            case "land" -> "Land tax";
            case "duty" -> "Harbour duty";
            case "players" -> "Citizens' taxes";
            default -> capital(k);
        };
    }

    // ------------------------------------------------------------------ the taxes

    /** Every tax: its rate, what it brought each week, who pays it (by band, by trade, firms against households). */
    static CompoundTag taxes(ServerLevel level, UUID id, long day, TownModel.Snapshot s) {
        CompoundTag t = new CompoundTag();
        String[] keys = { "wage", "head", "toll", "profits", "rates", "sales", "land", "duty", "levy" };
        ListTag list = new ListTag();
        for (String k : keys) {
            CompoundTag e = new CompoundTag();
            e.putString("key", k);
            e.putString("name", taxName(k));
            ListTag weekly = new ListTag();
            for (int w = 5; w >= 0; w--) weekly.add(IntTag.valueOf(TaxBook.takenOver(id, day - 7L * w, 7, k)));
            e.put("weekly", weekly);
            e.putString("rate", switch (k) {
                case "wage" -> Policies.schedule(id).words() + (Policies.everyWage(id) ? " (every wage)" : " (the town's hands)");
                case "head" -> PolicyBook.lever("tax.head").say(TaxBook.head(id));
                case "toll" -> TaxBook.tollPercent(id) + "%";
                case "profits" -> TaxBook.profitsPercent(id) + "%";
                case "rates" -> PolicyBook.lever("tax.rates").say(TaxBook.ratesCoins(id));
                case "sales" -> Policies.v(id, "tax.sales") + "% on sales, " + Policies.v(id, "tax.luxury") + "% more on luxuries";
                case "land" -> PolicyBook.lever("tax.land").say(Policies.v(id, "tax.land"));
                case "duty" -> PolicyBook.lever("harbour").say(Policies.v(id, "harbour"));
                default -> PolicyBook.lever("tax.levy").say(PolicyBook.lever("tax.levy").now(id));
            });
            int ratePct = switch (k) {
                case "toll" -> TaxBook.tollPercent(id);
                case "profits" -> TaxBook.profitsPercent(id);
                case "sales" -> Policies.v(id, "tax.sales");
                case "land" -> Policies.v(id, "tax.land") * 10;
                case "duty" -> Policies.v(id, "harbour");
                default -> 0;
            };
            e.putInt("evasion", (int) Math.round(100 * PolicyMath.evasion(ratePct, s.watchLevel)));
            list.add(e);
        }
        t.put("list", list);
        // Who pays: each band's share of the income tax, the head tax, the land tax and (by its spending) the sales tax, a week.
        double[][] band = new double[TownModel.TIERS][4];
        int[] count = new int[TownModel.TIERS];
        double[] ind = new double[IndustryWages.Industry.values().length];
        double households = 0, firms = 0;
        double salesShare = Policies.v(id, "tax.sales") / (100.0 + Policies.v(id, "tax.sales"));
        for (TownModel.Folk f : s.folk) {
            if (f.child) continue;
            int b = Math.max(0, Math.min(TownModel.TIERS - 1, f.tier));
            count[b]++;
            boolean taxed = f.working && f.tier > 0 && (f.employer == TownModel.TOWN || s.now.wageReach == 1);
            double wage = taxed ? PolicyMath.taxHundredths(s.now.wage, f.wage, f.elder, f.newcomer) / 100.0 * 7 : 0;
            double head = f.working ? s.now.head : 0;
            double land = f.ownsHouse ? s.now.land / 2.0 : 0;
            double sales = f.spendDay * 7 * salesShare;
            band[b][0] += wage; band[b][1] += head; band[b][2] += land; band[b][3] += sales;
            households += wage + head + land + sales;
            if (f.industry >= 0) ind[f.industry] += wage + head;
        }
        firms = PolicyBook.profitWeek(s) * s.now.profits / 100.0 + PolicyBook.firms(s) * s.now.rates + s.retailWeek * s.now.toll / 100.0;
        ListTag bands = new ListTag();
        for (int b = 0; b < TownModel.TIERS; b++) {
            CompoundTag e = new CompoundTag();
            e.putString("band", TownModel.TIER_WORDS[b]);
            e.putInt("folk", count[b]);
            e.putDouble("income", band[b][0]);
            e.putDouble("head", band[b][1]);
            e.putDouble("land", band[b][2]);
            e.putDouble("sales", band[b][3]);
            bands.add(e);
        }
        t.put("bands", bands);
        ListTag trades = new ListTag();
        for (IndustryWages.Industry i : IndustryWages.Industry.values()) {
            if (ind[i.ordinal()] <= 0) continue;
            CompoundTag e = new CompoundTag();
            e.putString("trade", i.label);
            e.putDouble("paid", ind[i.ordinal()]);
            trades.add(e);
        }
        t.put("trades", trades);
        t.putDouble("households", households);
        t.putDouble("firms", firms);
        int[] arrears = TaxBook.arrearsTotal(id);
        t.putInt("arrearsFolk", arrears[0]);
        t.putInt("arrearsCoins", arrears[1]);
        t.putInt("burden", TaxUnrest.burden(id));
        t.putInt("unrest", TaxUnrest.level(id));
        t.putString("unrestWord", TaxUnrest.word(id));
        // The schedule, for the bands chart.
        PolicyMath.Schedule sc = Policies.schedule(id);
        t.putBoolean("progressive", sc.progressive());
        t.putIntArray("edges", sc.edges());
        t.putIntArray("rates", sc.rates());
        t.putInt("flat", sc.flat());
        t.putInt("allowance", sc.allowance());
        return t;
    }

    // ------------------------------------------------------------------ the changes made, estimate against actual

    static ListTag history(UUID id, long day) {
        ListTag out = new ListTag();
        for (CompoundTag c : PolicyBook.changes(id)) {
            CompoundTag e = c.copy();
            PolicyBook.Lever l = PolicyBook.lever(c.getString("id"));
            e.putString("name", l == null ? c.getString("id") : l.name);
            e.putString("fromW", l == null ? "" + c.getInt("from") : l.say(c.getInt("from")));
            e.putString("toW", l == null ? "" + c.getInt("to") : l.say(c.getInt("to")));
            Integer actual = PolicyBook.actualWeek(id, c, day);
            if (actual != null) e.putInt("actual", actual);
            out.add(e);
        }
        return out;
    }

    static CompoundTag accuracy(UUID id) {
        CompoundTag a = new CompoundTag();
        ListTag acc = new ListTag();
        for (Tag x : CivicLand.list(Treasurer.book(id), "acc")) acc.add(x.copy());
        a.put("list", acc);
        CompoundTag bias = CivicLand.sub(Treasurer.book(id), "bias").copy();
        a.put("bias", bias);
        a.putInt("record", Treasurer.record(id));
        ListTag pending = new ListTag();
        for (Tag x : CivicLand.list(Treasurer.book(id), "fc")) pending.add(x.copy());
        a.put("pending", pending);
        return a;
    }

    // ------------------------------------------------------------------ the works

    static ListTag projects(UUID id, TownModel.Snapshot s) {
        ListTag out = new ListTag();
        for (Projects.Kind k : Projects.KINDS) out.add(appraisal(id, Projects.appraise(s, k, 0, 52)));
        return out;
    }

    static CompoundTag appraisal(UUID id, Projects.Appraisal a) {
        CompoundTag e = new CompoundTag();
        e.putString("id", a.kind().id());
        e.putString("name", a.kind().name());
        e.putString("does", a.kind().does());
        e.putInt("cost", a.cost());
        e.putInt("weeks", a.weeks());
        e.putInt("upkeep", a.upkeep());
        e.putInt("trade", a.tradeWeek());
        e.putInt("jobs", a.jobsWeek());
        e.putInt("land", a.landWeek());
        e.putInt("tax", a.taxWeek());
        e.putInt("crime", a.crimeWeek());
        e.putInt("ret", a.returnWeek());
        e.putInt("funding", a.funding());
        e.putInt("rate", a.rateBp());
        e.putDouble("npv", a.npv());
        e.putInt("payback", a.payback());
        e.putInt("irr", a.irrBp());
        e.putDouble("economy", a.economyWeek());
        ListTag cash = new ListTag();
        for (double c : a.cash()) cash.add(DoubleTag.valueOf(c));
        e.put("cash", cash);
        String why = Projects.barred(id, a.kind());
        if (why != null) e.putString("barred", why);
        return e;
    }

    // ------------------------------------------------------------------ the growth planner

    static CompoundTag growth(TownModel.Snapshot s, long day) {
        TownModel.Forecast f = TownModel.forecast(s, s.now, 12, 4, day * 7 + 3);
        CompoundTag g = new CompoundTag();
        g.put("pop", series(f, "pop"));
        g.put("housing", series(f, "housing"));
        g.put("jobs", series(f, "jobs"));
        g.put("unemployed", series(f, "unemployed"));
        int grown = s.grown(), working = 0;
        for (TownModel.Folk x : s.folk) if (x.working) working++;
        g.putInt("grown", grown);
        g.putInt("working", working);
        g.putInt("food", s.food);
        g.putInt("foodWant", s.foodWant);
        g.putInt("homes", s.housing);
        g.putInt("folk", s.folk.size());
        List<String> bites = new ArrayList<>();
        double room = f.end("housing");
        if (room < 0) bites.add("Houses: about " + Math.round(-room) + " short within twelve weeks, at the rate folk come and are born.");
        else if (room < 3) bites.add("Houses: only " + Math.round(room) + " beds to spare in twelve weeks; the next newcomers will want building for.");
        double foodPerHead = s.food / (double) Math.max(1, s.folk.size());
        int popEnd = (int) Math.round(f.end("pop"));
        if (s.food < s.foodWant) bites.add("Food: the larder holds " + s.food + " of the " + s.foodWant + " a town this size keeps by; births slow while it is short.");
        else if (foodPerHead * s.folk.size() / Math.max(1, popEnd) < s.foodWant / (double) Math.max(1, s.folk.size())) bites.add("Food: the larder that serves " + s.folk.size() + " will be thin for " + popEnd + ".");
        double unemp = f.end("unemp");
        if (unemp > 12) bites.add("Work: about " + Math.round(unemp) + "% out of work by then; the openings do not keep up.");
        if (f.end("jobs") > grown + 2) bites.add("Hands: more posts than grown folk; the firms will want newcomers.");
        if (bites.isEmpty()) bites.add("Nothing bites in the next twelve weeks at the town's present pace.");
        ListTag b = new ListTag();
        for (String x : bites) b.add(StringTag.valueOf(x));
        g.put("bites", b);
        return g;
    }

    static ListTag series(TownModel.Forecast f, String m) {
        ListTag l = new ListTag();
        for (int w = 0; w <= f.weeks; w++) l.add(DoubleTag.valueOf(f.mid(m, w)));
        return l;
    }

    // ------------------------------------------------------------------ the buttons

    public static void act(ServerPlayer p, String action, CompoundTag args) {
        Villages.Village v = GovActions.here(p);
        if (v == null) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("You have left the town. Walk back in to use its treasury."), true);
            return;
        }
        ServerLevel level = p.serverLevel();
        UUID id = v.id();
        String tab = args.getString("tab");
        boolean run = Treasurer.mayRun(id, p.getUUID()), enact = Treasurer.mayEnact(id, p.getUUID());
        switch (action) {
            case "open" -> send(p, v, tab.isEmpty() ? "Accounts" : tab, null, "", "");
            case "forecast" -> {
                if (!run) { send(p, v, tab, null, "Only the leader and the treasurer run the Lab's forecasts. The accounts are open to all.", "warn"); return; }
                send(p, v, tab, forecast(level, v, args), "", "");
            }
            case "sweep" -> {
                if (!run) { send(p, v, tab, null, "Only the leader and the treasurer run sweeps.", "warn"); return; }
                send(p, v, tab, sweep(level, v, args), "", "");
            }
            case "heat" -> {
                if (!run) { send(p, v, tab, null, "Only the leader and the treasurer run the heat map.", "warn"); return; }
                send(p, v, tab, heat(level, v, args), "", "");
            }
            case "enact" -> {
                if (!enact) { send(p, v, tab, null, "Only the leader enacts policy. A treasurer may send it as advice.", "warn"); return; }
                String said = PolicyBook.enact(level, v, moves(args.getCompound("moves")), p.getName().getString(), true, null);
                send(p, v, tab, null, said.startsWith("!") ? said.substring(1) : said, said.startsWith("!") ? "bad" : "ok");
            }
            case "advise" -> {
                String said = Treasurer.advise(level, v, p, PolicyBook.describe(validMoves(moves(args.getCompound("moves")))));
                send(p, v, tab, null, said.startsWith("!") ? said.substring(1) : said, said.startsWith("!") ? "bad" : "ok");
            }
            case "appraise" -> {
                TownModel.Snapshot s = TownSnapshot.take(level, v);
                Projects.Appraisal a = Projects.appraise(s, Projects.kind(args.getString("kind")), args.getInt("funding"), Math.max(8, Math.min(104, args.getInt("horizon"))));
                CompoundTag r = new CompoundTag();
                r.putString("kind", "appraisal");
                r.put("appraisal", appraisal(id, a));
                send(p, v, tab, r, "", "");
            }
            case "commission" -> {
                if (!enact) { send(p, v, tab, null, "Only the leader commissions the town's works.", "warn"); return; }
                String said = Projects.commission(level, v, Projects.kind(args.getString("kind")), args.getInt("funding"), p.getName().getString());
                send(p, v, tab, null, said.startsWith("!") ? said.substring(1) : said, said.startsWith("!") ? "bad" : "ok");
            }
            case "advice" -> {
                String a = Treasurer.advice(level, v);
                send(p, v, tab, null, a == null ? "The treasurer is working it out. Ask again in a minute." : "The treasurer advises: " + a, a == null ? "warn" : "ok");
            }
            default -> { }
        }
    }

    static Map<String, Integer> moves(CompoundTag t) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String k : t.getAllKeys()) m.put(k, t.getInt(k));
        return m;
    }

    static Map<String, Integer> validMoves(Map<String, Integer> m) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : m.entrySet()) if (PolicyBook.lever(e.getKey()) != null) out.put(e.getKey(), e.getValue());
        return out;
    }

    // ------------------------------------------------------------------ a forecast: as now against up to three scenarios

    /**
     * The forecast: the town as it stands and up to three scenarios, so many weeks ahead, each series with its band, every
     * scenario's cost on paper lever by lever and all told, the drivers in words, and how each band and each sort of folk fares.
     */
    static CompoundTag forecast(ServerLevel level, Villages.Village v, CompoundTag args) {
        UUID id = v.id();
        int weeks = Math.max(1, Math.min(52, args.getInt("weeks")));
        int runs = weeks > 20 ? 6 : 8;
        long seed = level.getDayTime() / 24000L * 101 + 7;
        TownModel.Snapshot s = TownSnapshot.take(level, v);
        TownModel.Forecast base = TownModel.forecast(s, s.now, weeks, runs, seed);
        CompoundTag r = new CompoundTag();
        r.putString("kind", "forecast");
        r.putString("key", args.getString("key"));                          // the screen's drafts as they were asked
        r.putInt("weeks", weeks);
        ListTag sc = new ListTag();
        sc.add(scenario(id, "As now", s, s.now, Map.of(), base, base, weeks));
        ListTag in = args.getList("scenarios", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(3, in.size()); i++) {
            CompoundTag c = in.getCompound(i);
            Map<String, Integer> moves = validMoves(moves(c.getCompound("moves")));
            TownModel.Knobs k = PolicyBook.knobsWith(s.now, moves);
            TownModel.Forecast f = TownModel.forecast(s, k, weeks, runs, seed);
            sc.add(scenario(id, c.getString("name").isEmpty() ? "Scenario " + (char) ('A' + i) : c.getString("name"), s, k, moves, f, base, weeks));
        }
        r.put("scenarios", sc);
        return r;
    }

    static CompoundTag scenario(UUID id, String name, TownModel.Snapshot s, TownModel.Knobs k, Map<String, Integer> moves, TownModel.Forecast f, TownModel.Forecast base, int weeks) {
        CompoundTag e = new CompoundTag();
        e.putString("name", name);
        CompoundTag mv = new CompoundTag();
        for (Map.Entry<String, Integer> m : moves.entrySet()) mv.putInt(m.getKey(), m.getValue());
        e.put("moves", mv);
        CompoundTag ser = new CompoundTag();
        for (String m : SENT) {
            CompoundTag one = new CompoundTag();
            double[] mid = new double[weeks + 1], lo = new double[weeks + 1], hi = new double[weeks + 1];
            for (int w = 0; w <= weeks; w++) {
                mid[w] = Treasurer.corrected(id, m, f.mid(m, w), w);
                lo[w] = Treasurer.corrected(id, m, f.lo[TownModel.metric(m)][w], w);
                hi[w] = Treasurer.corrected(id, m, f.hi[TownModel.metric(m)][w], w);
            }
            one.put("mid", doubles(mid));
            one.put("lo", doubles(lo));
            one.put("hi", doubles(hi));
            ser.put(m, one);
        }
        e.put("series", ser);
        // Each tax's average take a week, for the revenue breakdown.
        CompoundTag taxes = new CompoundTag();
        for (String m : TAX_KEYS) taxes.putDouble(m, f.avg(m));
        e.put("taxes", taxes);
        // The cost on paper, lever by lever, and all told (the forecast's treasury and debts against as now, a week).
        ListTag costs = new ListTag();
        int paperWeek = 0, once = 0;
        for (Map.Entry<String, Integer> m : moves.entrySet()) {
            PolicyBook.Lever l = PolicyBook.lever(m.getKey());
            PolicyBook.Cost c = l.paper.of(s, s.now.values.getOrDefault(l.id, l.dflt), m.getValue());
            CompoundTag ce = new CompoundTag();
            ce.putString("name", l.name);
            ce.putString("to", l.say(m.getValue()));
            ce.putInt("week", c.week());
            ce.putInt("once", c.once());
            ce.putString("basis", c.basis());
            costs.add(ce);
            paperWeek += c.week();
            once += c.once();
        }
        e.put("costs", costs);
        e.putInt("paperWeek", paperWeek);
        e.putInt("once", once);
        double told = ((base.end("treasury") - base.end("debt")) - (f.end("treasury") - f.end("debt"))) / Math.max(1, weeks);
        e.putDouble("toldWeek", told);
        // The distribution: each band's take-home and purse against as now, and the winners and losers by sort.
        double[] bt = f.bandTake(), bt0 = base.bandTake(), bw = f.bandWorth(), bw0 = base.bandWorth();
        ListTag bands = new ListTag();
        for (int b = 0; b < TownModel.TIERS; b++) {
            CompoundTag be = new CompoundTag();
            be.putString("band", TownModel.TIER_WORDS[b]);
            be.putDouble("take", bt[b]);
            be.putDouble("dTake", bt[b] - bt0[b]);
            be.putDouble("dWorth", bw[b] - bw0[b]);
            bands.add(be);
        }
        e.put("bands", bands);
        Map<String, double[]> g = f.groups(), g0 = base.groups();
        List<Object[]> diffs = new ArrayList<>();
        for (Map.Entry<String, double[]> ge : g.entrySet()) {
            double[] was = g0.get(ge.getKey());
            if (was == null || ge.getValue()[2] < 1) continue;
            diffs.add(new Object[]{ groupName(ge.getKey()), ge.getValue()[0] - was[0], (int) Math.round(ge.getValue()[2]) });
        }
        diffs.sort(Comparator.comparingDouble(o -> -(double) o[1]));
        ListTag groups = new ListTag();
        for (Object[] d : diffs) {
            CompoundTag ge = new CompoundTag();
            ge.putString("who", (String) d[0]);
            ge.putDouble("dTake", (double) d[1]);
            ge.putInt("n", (int) d[2]);
            groups.add(ge);
        }
        e.put("groups", groups);
        e.put("drivers", drivers(s, k, moves, f, base, weeks));
        ListTag ev = new ListTag();
        for (String x : f.first.events) ev.add(StringTag.valueOf(x));
        e.put("events", ev);
        return e;
    }

    static String groupName(String key) {
        if (key.startsWith("ind:")) {
            int i = Integer.parseInt(key.substring(4));
            return IndustryWages.Industry.values()[Math.max(0, Math.min(11, i))].label;
        }
        return key;
    }

    /**
     * The drivers, in plain words: which change makes most of the difference to the treasury and which to the approval (each
     * run alone against as now), and the main way each works (the taxes it brings, the spending it costs, the folk it moves).
     */
    static ListTag drivers(TownModel.Snapshot s, TownModel.Knobs k, Map<String, Integer> moves, TownModel.Forecast f, TownModel.Forecast base, int weeks) {
        ListTag out = new ListTag();
        if (moves.isEmpty()) {
            out.add(StringTag.valueOf(String.format(Locale.ROOT, "As things stand the treasury runs %+.0f a week and ends near %.0f; the folk %.0f, the unrest %.0f.",
                f.avg("balance"), f.end("treasury"), f.end("pop"), f.end("unrest"))));
            return out;
        }
        List<Object[]> parts = new ArrayList<>();
        if (moves.size() > 1) {
            for (Map.Entry<String, Integer> m : moves.entrySet()) {
                TownModel.Forecast one = TownModel.forecast(s, PolicyBook.knobsWith(s.now, Map.of(m.getKey(), m.getValue())), weeks, 3, 77);
                double dT = ((one.end("treasury") - one.end("debt")) - (base.end("treasury") - base.end("debt"))) / Math.max(1, weeks);
                double dA = one.end("approval") - base.end("approval");
                parts.add(new Object[]{ PolicyBook.lever(m.getKey()).name.toLowerCase(Locale.ROOT), dT, dA });
            }
            parts.sort(Comparator.comparingDouble(o -> (double) o[1]));
            Object[] costliest = parts.get(0), richest = parts.get(parts.size() - 1);
            double dAll = ((f.end("treasury") - f.end("debt")) - (base.end("treasury") - base.end("debt"))) / Math.max(1, weeks);
            if (dAll < 0 && (double) costliest[1] < 0) out.add(StringTag.valueOf(String.format(Locale.ROOT, "Most of the cost is %s (%.0f a week of the %.0f).", costliest[0], -(double) costliest[1], -dAll)));
            if ((double) richest[1] > 0) out.add(StringTag.valueOf(String.format(Locale.ROOT, "Most of the money comes from %s (%+.0f a week).", richest[0], (double) richest[1])));
            parts.sort(Comparator.comparingDouble(o -> -Math.abs((double) o[2])));
            Object[] mood = parts.get(0);
            if (Math.abs((double) mood[2]) >= 0.5) out.add(StringTag.valueOf(String.format(Locale.ROOT, "Approval %s mostly from %s (%+.0f).", (double) mood[2] > 0 ? "rises" : "falls", mood[0], (double) mood[2])));
        }
        // How it works: the taxes and the spending, the folk's purses and moods.
        double dTax = f.avg("taxes") - base.avg("taxes"), dSpend = f.avg("spending") - base.avg("spending");
        double dShop = base.avg("spend") <= 0 ? 0 : 100 * (f.avg("spend") / base.avg("spend") - 1);
        double dPop = f.end("pop") - base.end("pop"), dUnrest = f.end("unrest") - base.end("unrest");
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "The taxes bring %+.0f a week and the town spends %+.0f", dTax, dSpend));
        if (Math.abs(dShop) >= 1) sb.append(String.format(Locale.ROOT, "; the folk spend %+.0f%% at the counters", dShop));
        sb.append('.');
        out.add(StringTag.valueOf(sb.toString()));
        if (Math.abs(dUnrest) >= 2) out.add(StringTag.valueOf(String.format(Locale.ROOT, "The tax unrest ends %+.0f (%s).", dUnrest,
            f.end("unrest") >= TaxUnrest.REVOLT ? "a revolt likely" : f.end("unrest") >= TaxUnrest.PROTEST ? "protests at the hall" : f.end("unrest") >= TaxUnrest.GRUMBLE ? "grumbling" : "calm enough")));
        if (Math.abs(dPop) >= 1) out.add(StringTag.valueOf(String.format(Locale.ROOT, "%+.0f folk by the end (%+.0f come, %+.0f go).", dPop,
            sum(f, "arrivals") - sum(base, "arrivals"), sum(f, "departures") - sum(base, "departures"))));
        double dCrime = f.avg("crime") - base.avg("crime"), dFires = sum(f, "fires") - sum(base, "fires");
        if (Math.abs(dCrime) >= 0.3) out.add(StringTag.valueOf(String.format(Locale.ROOT, "Crime %+.1f a week.", dCrime)));
        if (Math.abs(dFires) >= 0.3) out.add(StringTag.valueOf(String.format(Locale.ROOT, "Fires %+.1f over the %d weeks.", dFires, weeks)));
        if (f.avg("shortage") >= 5) out.add(StringTag.valueOf(String.format(Locale.ROOT, "A shortage: about %.0f%% of the bread asked for is not baked.", f.avg("shortage"))));
        return out;
    }

    static double sum(TownModel.Forecast f, String m) {
        double s = 0;
        for (int w = 1; w <= f.weeks; w++) s += f.mid(m, w);
        return s;
    }

    static ListTag doubles(double[] a) {
        ListTag l = new ListTag();
        for (double d : a) l.add(DoubleTag.valueOf(Math.round(d * 100) / 100.0));
        return l;
    }

    // ------------------------------------------------------------------ the sweep and the heat map

    /** The figures a sweep plots, by point. */
    static final String[] SWEPT = { "revenue", "pop", "unemp", "cpi", "spend", "approval", "unrest", "migration", "balance" };

    /**
     * A sweep: one lever over a range in steps, each point a forecast on its own copy of the town (with the scenario's other
     * moves), its figures at the end: the tax revenue (the last four weeks' average), the growth, the out of work, the
     * prices, the spending, the approval, the unrest, the net migration and the balance. The revenue-best point, and the
     * widest run of points that keeps the unrest under grumbling and the approval within five of as now.
     */
    public static CompoundTag sweep(ServerLevel level, Villages.Village v, CompoundTag args) {
        TownModel.Snapshot s = TownSnapshot.take(level, v);
        return sweepOn(s, args, level.getDayTime() / 24000L);
    }

    public static CompoundTag sweepOn(TownModel.Snapshot s, CompoundTag args, long day) {
        String id = args.getString("lever");
        PolicyBook.Lever l = PolicyBook.lever(id);
        CompoundTag r = new CompoundTag();
        r.putString("kind", "sweep");
        if (l == null) return r;
        int from = l.clamp(args.getInt("from")), to = l.clamp(args.getInt("to")), step = Math.max(l.step, args.getInt("step"));
        if (to < from) { int t = to; to = from; from = t; }
        int[] xs = PolicyMath.steps(from, to, step);
        if (xs.length > 25) xs = PolicyMath.steps(from, to, (to - from + 24) / 24);
        int weeks = Math.max(4, Math.min(26, args.getInt("weeks") == 0 ? 12 : args.getInt("weeks")));
        Map<String, Integer> others = validMoves(moves(args.getCompound("moves")));
        others.remove(id);
        TownModel.Forecast base = TownModel.forecast(s, PolicyBook.knobsWith(s.now, others), weeks, 3, day * 3 + 1);
        double[][] ys = new double[SWEPT.length][xs.length];
        for (int i = 0; i < xs.length; i++) {
            Map<String, Integer> m = new LinkedHashMap<>(others);
            m.put(id, xs[i]);
            TownModel.Forecast f = TownModel.forecast(s, PolicyBook.knobsWith(s.now, m), weeks, 3, day * 3 + 1);
            ys[0][i] = f.tail("taxes", 4);
            ys[1][i] = f.end("pop") - s.folk.size();
            ys[2][i] = f.end("unemp");
            ys[3][i] = f.end("cpi");
            ys[4][i] = f.tail("spend", 4);
            ys[5][i] = f.end("approval");
            ys[6][i] = f.end("unrest");
            ys[7][i] = sum(f, "arrivals") - sum(f, "departures");
            ys[8][i] = f.tail("balance", 4);
        }
        r.putString("lever", id);
        r.putString("name", l.name);
        r.putIntArray("xs", xs);
        ListTag words = new ListTag();
        for (int x : xs) words.add(StringTag.valueOf(l.say(x)));
        r.put("xWords", words);
        r.putInt("now", s.now.values.getOrDefault(id, l.dflt));
        CompoundTag series = new CompoundTag();
        for (int k = 0; k < SWEPT.length; k++) series.put(SWEPT[k], doubles(ys[k]));
        r.put("series", series);
        int best = PolicyMath.argMax(ys[0]);
        r.putInt("best", best);
        // The approval-safe range: the unrest under grumbling and the approval within five of as now.
        double[] risk = new double[xs.length];
        double a0 = base.end("approval");
        for (int i = 0; i < xs.length; i++) risk[i] = ys[6][i] >= TaxUnrest.GRUMBLE || ys[5][i] < a0 - 5 ? 1 : 0;
        int[] safe = PolicyMath.safeRange(risk, 0);
        r.putIntArray("safe", safe);
        r.putInt("weeks", weeks);
        return r;
    }

    /** The heat map: two levers over their ranges, each cell a forecast: the tax revenue a week and the approval at the end. */
    public static CompoundTag heat(ServerLevel level, Villages.Village v, CompoundTag args) {
        TownModel.Snapshot s = TownSnapshot.take(level, v);
        return heatOn(s, args, level.getDayTime() / 24000L);
    }

    public static CompoundTag heatOn(TownModel.Snapshot s, CompoundTag args, long day) {
        CompoundTag r = new CompoundTag();
        r.putString("kind", "heat");
        PolicyBook.Lever lx = PolicyBook.lever(args.getString("x")), ly = PolicyBook.lever(args.getString("y"));
        if (lx == null || ly == null || lx == ly) return r;
        int n = 7;
        int[] xs = spread(lx, args.getInt("xFrom"), args.getInt("xTo"), n), ys = spread(ly, args.getInt("yFrom"), args.getInt("yTo"), n);
        int weeks = Math.max(4, Math.min(16, args.getInt("weeks") == 0 ? 8 : args.getInt("weeks")));
        double[] rev = new double[xs.length * ys.length], app = new double[xs.length * ys.length], unrest = new double[xs.length * ys.length];
        for (int j = 0; j < ys.length; j++) {
            for (int i = 0; i < xs.length; i++) {
                Map<String, Integer> m = new LinkedHashMap<>();
                m.put(lx.id, xs[i]);
                m.put(ly.id, ys[j]);
                TownModel.Forecast f = TownModel.forecast(s, PolicyBook.knobsWith(s.now, m), weeks, 2, day * 5 + 2);
                rev[j * xs.length + i] = f.tail("taxes", 3);
                app[j * xs.length + i] = f.end("approval");
                unrest[j * xs.length + i] = f.end("unrest");
            }
        }
        r.putString("x", lx.id);
        r.putString("y", ly.id);
        r.putString("xName", lx.name);
        r.putString("yName", ly.name);
        r.putIntArray("xs", xs);
        r.putIntArray("ys", ys);
        ListTag xw = new ListTag(), yw = new ListTag();
        for (int x : xs) xw.add(StringTag.valueOf(lx.say(x)));
        for (int y : ys) yw.add(StringTag.valueOf(ly.say(y)));
        r.put("xWords", xw);
        r.put("yWords", yw);
        r.put("revenue", doubles(rev));
        r.put("approval", doubles(app));
        r.put("unrest", doubles(unrest));
        r.putInt("weeks", weeks);
        return r;
    }

    static int[] spread(PolicyBook.Lever l, int from, int to, int n) {
        if (from == to) { from = l.min; to = l.max; }
        from = l.clamp(from);
        to = l.clamp(to);
        if (to < from) { int t = to; to = from; from = t; }
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            int v = from + (int) Math.round((to - from) * i / (double) (n - 1));
            v = l.min + Math.round((v - l.min) / (float) l.step) * l.step;
            out[i] = l.clamp(v);
        }
        return out;
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
