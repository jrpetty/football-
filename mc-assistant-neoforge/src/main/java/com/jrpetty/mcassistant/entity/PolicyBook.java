package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [policylab] The book of the town's policies: every lever the leader (or the treasurer advising it) may move, in one
 * registry, each with what it is, how far it goes, what it stands at, what it costs on paper, how the treasurer's model
 * reads it (TownModel.Knobs), what it does in the live game, and who wants it.
 *
 * <p><b>Two sorts.</b> The town's existing levers, wrapped as they are (the council's taxes, the law-book's laws, each
 * trade's pay and the stipends, the minimum wage, the week's budget lines): moving one here moves it there, through its own
 * code. And the Lab's own policies (Policies), thirty and more: the income tax schedule with its bands, allowance,
 * exemptions and reach; the sales, land and luxury taxes, the tariff and the new firms' tax break; the working day, the
 * holidays, the apprentices' subsidy; the trade licence, the bread price cap, extra market days, the guilds' price floor, a
 * chosen industry's subsidy, the start-up grant; the rent cap, the building code, public houses, homestead grants; the
 * old-age allowance, free school meals, the festival budget; the wall's upkeep; trade agreements and embargoes; the
 * borrowing limit, the balanced-budget rule, the reserve, a bond issue.
 *
 * <p><b>Plugging a lever in</b> (WP-A's departments and sick pay, at merge): build a {@link Lever} with {@link #lever(String,
 * String, Group, int, int, int, int)} and its {@code .current}, {@code .enact}, {@code .model} and {@code .paper}; call
 * {@link #register(Lever)} from the system's own class load (or add it to {@code LEVERS} here). Its {@code model} writes the
 * Knobs it means (or the generic seam: {@code extraOutWeek}, {@code extraInWeek}, {@code contentAdd}, {@code moodAdd},
 * {@code crimeMul}, {@code sickMul}, {@code fireMul}, {@code pullMul}); its {@code paper} prices it against the snapshot; its
 * {@code wants} leans a leader by ethos. Nothing else needs to change: the Lab, the forecasts, the vote and the AI pick it up.
 *
 * <p><b>Enacting.</b> Every change shows its estimated cost first (on paper, and all told by the forecast); a one-off cost is
 * paid out of the real treasury there and then; the change is put to whoever decides by the town's form (a lord, a general,
 * a chaplain or the committee decrees; the elected councils and the guild vote, each member by its party's line and what it
 * cares for; a commune asks the town); it goes into the chronicle and the books, with its estimate, so the Lab can show what
 * it has actually cost since. The folk take it by their nature (mood), the town by its mind (contentment, approval).
 *
 * <p><b>The leaders' side.</b> Once a week a folk leader, advised by its treasurer, looks over the moves open to it with the
 * same model the Lab runs (the town's copy, a few weeks ahead), weighs each by what it cares for and its party's line, and
 * makes the best of them if it is worth making; a steward minding a player's town while the player is away only mends a
 * deficit or a revolt.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PolicyBook {

    private PolicyBook() {}

    public enum Group {
        TAXES("Taxes"), LABOUR("Labour"), BUSINESS("Business"), HOUSING("Housing"), SOCIAL("Social"), SECURITY("Security"), TRADE("Trade"),
        FISCAL("Fiscal"), SERVICES("Services");

        public final String label;

        Group(String label) {
            this.label = label;
        }
    }

    public enum Kind { TOGGLE, STEPS, SLIDER, ACTION }

    /** A cost on paper: once, and a week (positive: out of the treasury; negative: into it), and how it was reckoned. */
    public record Cost(int once, int week, String basis) {
        public static final Cost NONE = new Cost(0, 0, "no coin either way");
    }

    public interface Current { int of(UUID village); }

    public interface Barred { @Nullable String why(UUID village); }

    public interface Model { void apply(TownModel.Knobs k, int value, int now); }

    public interface Paper { Cost of(TownModel.Snapshot s, int now, int to); }

    public interface Enact { void run(ServerLevel level, Villages.Village v, int value, String by); }

    public interface Words { String of(int v); }

    /** One lever. Built with {@link #lever}, its parts set by chaining. */
    public static final class Lever {
        public final String id, name;
        public final Group group;
        public final int min, max, step, dflt;
        public Kind kind = Kind.SLIDER;
        public String does = "", outcome = "treasury", unit = "";
        public boolean lab = true;
        /** [glue5] Its own code tells the chronicle when it moves (the minimum wage, a trade's pay, a stipend). */
        boolean tells;
        public String[] options;
        Words words;
        Current current;
        Barred barred = v -> null;
        Model model = (k, v, n) -> { };
        Paper paper = (s, n, t) -> Cost.NONE;
        Enact enact;

        Lever(String id, String name, Group group, int min, int max, int step, int dflt) {
            this.id = id;
            this.name = name;
            this.group = group;
            this.min = min;
            this.max = max;
            this.step = Math.max(1, step);
            this.dflt = dflt;
        }

        public Lever does(String s) { does = s; return this; }
        public Lever unit(String s) { unit = s; return this; }
        public Lever outcome(String s) { outcome = s; return this; }
        public Lever toggle(String off, String on) { kind = Kind.TOGGLE; options = new String[]{ off, on }; return this; }
        public Lever steps(String... o) { kind = Kind.STEPS; options = o; return this; }
        public Lever action() { kind = Kind.ACTION; return this; }
        public Lever words(Words w) { words = w; return this; }
        public Lever current(Current c) { current = c; lab = false; return this; }
        public Lever barred(Barred b) { barred = b; return this; }
        public Lever model(Model m) { model = m; return this; }
        public Lever paper(Paper p) { paper = p; return this; }
        public Lever enact(Enact e) { enact = e; return this; }
        public Lever tells() { tells = true; return this; }

        public int dflt() { return dflt; }

        public int clamp(int v) {
            return Math.max(min, Math.min(max, v));
        }

        /** What it stands at in this town now. */
        public int now(UUID village) {
            return current != null ? clamp(current.of(village)) : clamp(Policies.value(village, id, dflt));
        }

        /** A value in words: "12% of takings", "on", "the tavern shut at nightfall". */
        public String say(int v) {
            if (words != null) return words.of(v);
            if (options != null) return options[Math.max(0, Math.min(options.length - 1, v - min))];
            return v + unit;
        }

        @Nullable
        public String why(UUID village) {
            return barred.why(village);
        }
    }

    static Lever lever(String id, String name, Group group, int min, int max, int step, int dflt) {
        return new Lever(id, name, group, min, max, step, dflt);
    }

    private static final Map<String, Lever> LEVERS = new LinkedHashMap<>();

    /** A lever into the book (a system's own, plugged in). */
    public static void register(Lever l) {
        LEVERS.put(l.id, l);
    }

    @Nullable
    public static Lever lever(String id) {
        return LEVERS.get(id);
    }

    public static List<Lever> all() {
        return new ArrayList<>(LEVERS.values());
    }

    // ================================================================== the levers

    static String pct(int v) { return v == 0 ? "none" : v + "%"; }
    static String coins(int v) { return v + (v == 1 ? " coin" : " coins"); }

    static {
        // ---------------------------------------------------------------- taxes: the council's, at a finer rate
        register(lever("tax.head", "Head tax", Group.TAXES, 0, 5, 1, 0).does("So much from every grown hand at work, each tax day")
            .words(v -> v == 0 ? "none" : coins(v) + " a head a week").current(TaxBook::head).outcome("headTax")
            .model((k, v, n) -> k.head = v)
            .paper((s, n, t) -> new Cost(0, -(t - n) * payers(s), "a coin a step from each of " + payers(s) + " hands at work, the poor let off"))
            .enact((level, v, val, by) -> taxOverride(level, v, TaxBook.Lever.HEAD, val, by)));
        register(lever("tax.toll", "Market toll", Group.TAXES, 0, 25, 1, 0).does("A share of what folk and firms take for their own goods")
            .words(v -> pct(v) + (v > 0 ? " of takings" : "")).current(TaxBook::tollPercent).outcome("toll")
            .model((k, v, n) -> k.toll = v)
            .paper((s, n, t) -> new Cost(0, -(int) Math.round(s.tollBaseWeek * (t - n) / 100.0), "the share of about " + (int) s.tollBaseWeek + " coins of takings a week"))
            .enact((level, v, val, by) -> taxOverride(level, v, TaxBook.Lever.TOLL, val, by)));
        register(lever("tax.levy", "War levy", Group.TAXES, 0, 5, 1, 0).does("Every grown hand pays it each tax day while the town is at war")
            .words(v -> v == 0 ? "none" : coins(v) + " a head at war").current(v -> {
                int o = Policies.override(v, TaxBook.Lever.LEVY);
                return o >= 0 ? o : TaxBook.LEVY_COINS[TaxBook.rate(v, TaxBook.Lever.LEVY)];
            }).outcome("headTax").model((k, v, n) -> k.levy = v)
            .paper((s, n, t) -> new Cost(0, s.atWar ? -(t - n) * payers(s) : 0, s.atWar ? "from each hand at work, while the war lasts" : "nothing while at peace"))
            .enact((level, v, val, by) -> taxOverride(level, v, TaxBook.Lever.LEVY, val, by)));
        register(lever("tax.profits", "Profits tax", Group.TAXES, 0, 50, 1, 0).does("A share of every private firm's week's profit")
            .words(v -> pct(v) + (v > 0 ? " of profit" : "")).current(TaxBook::profitsPercent).outcome("profitsTax")
            .model((k, v, n) -> k.profits = v)
            .paper((s, n, t) -> new Cost(0, -(int) Math.round(profitWeek(s) * (t - n) / 100.0), "the share of about " + (int) profitWeek(s) + " coins of profit a week"))
            .enact((level, v, val, by) -> taxOverride(level, v, TaxBook.Lever.PROFITS, val, by)));
        register(lever("tax.rates", "Business rates", Group.TAXES, 0, 6, 1, 0).does("So much a week from every private firm for its premises")
            .words(v -> v == 0 ? "none" : coins(v) + " a firm a week").current(TaxBook::ratesCoins).outcome("rates")
            .model((k, v, n) -> k.rates = v)
            .paper((s, n, t) -> new Cost(0, -(t - n) * firms(s), "from each of " + firms(s) + " firms"))
            .enact((level, v, val, by) -> taxOverride(level, v, TaxBook.Lever.RATES, val, by)));
        // ---------------------------------------------------------------- the income tax: schedule, bands, allowance, reach
        register(lever("income.flat", "Income tax (flat rate)", Group.TAXES, 0, 40, 1, 10).does("The share of every wage the flat tax takes")
            .words(v -> v + "% of wages").current(v -> Policies.value(v, "income.flat", LawBook.taxPercent(v))).outcome("wageTax")
            .paper((s, n, t) -> incomePaper(s, s.now.wage.withFlat(t)))
            .enact((level, v, val, by) -> income(level, v, "income.flat", val, by)));
        register(lever("income.scheme", "Income tax scheme", Group.TAXES, 0, 1, 1, 0).toggle("flat", "progressive (in bands)")
            .does("One share of every wage, or bands of a day's wage each taxed at its own rate").outcome("wageTax")
            .paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.scheme", t)))
            .enact((level, v, val, by) -> income(level, v, "income.scheme", val, by)));
        register(lever("income.rate0", "Lowest band's rate", Group.TAXES, 0, 40, 1, 0).does("The rate on the first band of a day's wage")
            .words(v -> v + "%").outcome("wageTax").paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.rate0", t)))
            .enact((level, v, val, by) -> income(level, v, "income.rate0", val, by)));
        register(lever("income.band1", "First band's top", Group.TAXES, 1, 12, 1, 2).does("Where the middle band starts, coins of a day's wage")
            .words(v -> v + "c a day").outcome("wageTax").paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.band1", t)))
            .enact((level, v, val, by) -> income(level, v, "income.band1", val, by)));
        register(lever("income.rate1", "Middle band's rate", Group.TAXES, 0, 50, 1, 10).does("The rate on the middle band of a day's wage")
            .words(v -> v + "%").outcome("wageTax").paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.rate1", t)))
            .enact((level, v, val, by) -> income(level, v, "income.rate1", val, by)));
        register(lever("income.band2", "Second band's top", Group.TAXES, 2, 20, 1, 4).does("Where the top band starts, coins of a day's wage")
            .words(v -> v + "c a day").outcome("wageTax").paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.band2", t)))
            .enact((level, v, val, by) -> income(level, v, "income.band2", val, by)));
        register(lever("income.rate2", "Top band's rate", Group.TAXES, 0, 60, 1, 20).does("The rate on the part of a day's wage above the top band")
            .words(v -> v + "%").outcome("wageTax").paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.rate2", t)))
            .enact((level, v, val, by) -> income(level, v, "income.rate2", val, by)));
        register(lever("income.allowance", "Tax-free allowance", Group.TAXES, 0, 8, 1, 0).does("The part of every day's wage the tax never touches")
            .words(v -> v == 0 ? "none" : String.format(Locale.ROOT, "%.2fc a day", v / 4.0)).outcome("wageTax")
            .paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.allowance", t)))
            .enact((level, v, val, by) -> income(level, v, "income.allowance", val, by)));
        register(lever("income.elders", "The old let off", Group.TAXES, 0, 1, 1, 0).toggle("taxed as anyone", "let off the income tax")
            .does("Folk past their working years pay no income tax").outcome("wageTax")
            .paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.elders", t)))
            .enact((level, v, val, by) -> income(level, v, "income.elders", val, by)));
        register(lever("income.newcomers", "Newcomers let off", Group.TAXES, 0, 1, 1, 0).toggle("taxed as anyone", "their first fortnight free")
            .does("A folk new to the town pays no income tax its first two weeks").outcome("wageTax")
            .paper((s, n, t) -> incomePaper(s, scheduleWith(s.now, "income.newcomers", t)))
            .enact((level, v, val, by) -> income(level, v, "income.newcomers", val, by)));
        register(lever("income.reach", "Who pays income tax", Group.TAXES, 0, 1, 1, 0).toggle("the town's own hands", "every wage (the firms withhold it)")
            .does("Whether the firms keep the tax back from their hands' wages too").outcome("wageTax")
            .model((k, v, n) -> k.wageReach = v)
            .paper((s, n, t) -> { TownModel.Knobs k = s.now.copy(); k.wageReach = t; return incomePaperReach(s, k); })
            .enact((level, v, val, by) -> income(level, v, "income.reach", val, by)));
        // ---------------------------------------------------------------- the new taxes
        register(lever("tax.sales", "Sales tax", Group.TAXES, 0, 20, 1, 0).does("A share of every private counter's takings, in the price, the seller to remit")
            .words(v -> v == 0 ? "none" : v + "% on sales").outcome("salesTax").model((k, v, n) -> k.sales = v)
            .paper((s, n, t) -> new Cost(0, -(int) Math.round(s.retailWeek * (t / (100.0 + t) - n / (100.0 + n))), "the share of about " + (int) s.retailWeek + " coins of sales a week, before what slips away"))
            .enact(PolicyBook::labSet));
        register(lever("tax.land", "Land tax", Group.TAXES, 0, 6, 1, 0).does("So much a week from every household that owns its house")
            .words(v -> v == 0 ? "none" : coins(v) + " a house a week").outcome("landTax").model((k, v, n) -> k.land = v)
            .paper((s, n, t) -> new Cost(0, -(t - n) * owners(s), "from each of " + owners(s) + " houses owned"))
            .enact(PolicyBook::labSet));
        register(lever("tax.luxury", "Luxury tax", Group.TAXES, 0, 30, 1, 0).does("A further share on the dear things: drink, potions, enchantments, banners, books")
            .words(v -> v == 0 ? "none" : v + "% on luxuries").outcome("luxuryTax").model((k, v, n) -> k.luxury = v)
            .paper((s, n, t) -> new Cost(0, -(int) Math.round(s.luxuryWeek * (t / (100.0 + t) - n / (100.0 + n))), "the share of about " + (int) s.luxuryWeek + " coins of luxuries a week"))
            .enact(PolicyBook::labSet));
        register(lever("tariff", "Tariff on imports", Group.TAXES, 0, 30, 1, 0).does("The gate toll on what the market buys from a neighbour (fewer deals pay)")
            .words(v -> v == 0 ? "the usual gate toll" : v + "% at the gate").outcome("duties").model((k, v, n) -> k.tariff = v)
            .paper((s, n, t) -> new Cost(0, -(int) Math.round(s.importsWeek * (t - n) / 100.0 * Math.max(0.3, 1 - t / 60.0)), "on about " + (int) s.importsWeek + " coins of imports a week, fewer as it rises"))
            .enact((level, v, val, by) -> { labSet(level, v, val, by); LawBook.set(level, v, LawBook.Law.TARIFF, val >= 5 ? 1 : 0, by); }));
        register(lever("harbour", "Harbour duty", Group.TAXES, 0, 30, 1, 0).does("A share of what the foreign ships land, out of their purses; the dear port is called at less")
            .words(v -> v == 0 ? "none" : v + "% of the cargo").outcome("duties").model((k, v, n) -> k.harbour = v)
            .barred(v -> Harbours.pierDone(v) ? null : "no pier for the ships")
            .paper((s, n, t) -> new Cost(0, -(int) Math.round(s.harbourWeek * (t * 7.0 / (7 + t / 10) - n * 7.0 / (7 + n / 10)) / 100.0),
                "on about " + (int) s.harbourWeek + " coins landed a week, fewer ships as it rises"))
            .enact(PolicyBook::labSet));
        register(lever("newfirms", "Tax break for new firms", Group.TAXES, 0, 8, 1, 0).does("No profits tax and no rates for a new firm's first weeks")
            .words(v -> v == 0 ? "none" : v + (v == 1 ? " week" : " weeks")).outcome("founded").model((k, v, n) -> k.newFirmBreakWeeks = v)
            .paper((s, n, t) -> new Cost(0, (int) Math.round(s.foundedWeek * Math.min(t, 8) * (s.now.rates + profitWeek(s) / Math.max(1, firms(s)) * s.now.profits / 100.0) / 2.0) - (int) Math.round(s.foundedWeek * Math.min(n, 8) * (s.now.rates + profitWeek(s) / Math.max(1, firms(s)) * s.now.profits / 100.0) / 2.0), "the rates and profits tax the young firms would have paid"))
            .enact(PolicyBook::labSet));
        // ---------------------------------------------------------------- labour
        register(lever("minwage", "Minimum wage", Group.LABOUR, 0, 20, 1, 0)   // [glue5] as far as the Town Hall's office sets it.does("No hand paid under it; the firms and the treasury find the difference")
            .words(v -> v == 0 ? "the living wage only" : coins(v) + " a day").current(LabourMarket::minimumWage).outcome("takehome")
            .model((k, v, n) -> k.minWage = v)
            .paper((s, n, t) -> new Cost(0, floorCost(s, t, true) - floorCost(s, n, true), "the town's own hands paid up to it; the firms find " + (floorCost(s, t, false) - floorCost(s, n, false)) + " a week more"))
            .enact((level, v, val, by) -> LabourMarket.setMinimum(v.id(), val, by)).tells());
        register(lever("hours", "Longest working day", Group.LABOUR, 0, 12, 1, 0).does("No hand kept at work more hours than this")
            .words(v -> v == 0 ? "no limit" : v + " hours").outcome("output").model((k, v, n) -> k.maxHours = v < 6 && v > 0 ? 6 : v)
            .paper((s, n, t) -> new Cost(0, 0, "no coin out: a shorter day makes less (" + (t == 0 ? 0 : Math.max(0, 100 - t * 10)) + "% of the output)"))
            .enact(PolicyBook::labSet));
        register(lever("holidays", "Holidays", Group.LABOUR, 0, 4, 1, 0).does("Town holidays a month, paid as working days")
            .words(v -> v == 0 ? "none" : v + " a month").outcome("contentment").model((k, v, n) -> k.holidays = v)
            .paper((s, n, t) -> new Cost(0, 0, "no coin out: a day's work lost each, about " + (int) Math.round(townBill(s) * (t - n) / 4.0) + " coins of the town's wages a week for no work"))
            .enact(PolicyBook::labSet));
        register(lever("apprentices", "Apprentices' subsidy", Group.LABOUR, 0, 3, 1, 0).does("So much a day to each master for every apprentice it teaches")
            .words(v -> v == 0 ? "none" : coins(v) + " a day an apprentice").outcome("spending").model((k, v, n) -> k.apprenticeSubsidy = v)
            .paper((s, n, t) -> new Cost(0, PolicyMath.allowanceWeek(apprentices(s), t) - PolicyMath.allowanceWeek(apprentices(s), n), apprentices(s) + " apprentices"))
            .enact(PolicyBook::labSet));
        lawLever("law.APPRENTICE", "Children at work", Group.LABOUR, LawBook.Law.APPRENTICE, "unemp", (k, v, n) -> k.childLabour = v);
        for (IndustryWages.Industry ind : IndustryWages.Industry.values()) {
            register(lever("pay." + ind.name(), "Pay: " + ind.label, ind == IndustryWages.Industry.WATCH ? Group.SECURITY : Group.LABOUR, 60, 150, 5, 100)
                .does("What " + ind.hands + " are paid, in the hundred of the going rate").words(v -> v + "% of the going rate")
                .current(v -> IndustryWages.pay(v, ind)).outcome("takehome")
                .model((k, v, n) -> { k.industryPay[ind.ordinal()] = v; if (ind == IndustryWages.Industry.WATCH) k.watchPay = v; })
                .paper((s, n, t) -> new Cost(0, payCost(s, ind.ordinal(), n, t), "the town's own " + ind.hands))
                .enact((level, v, val, by) -> IndustryWages.set(level, v, ind, val, by, false)).tells());
        }
        for (IndustryWages.Stipend st : IndustryWages.Stipend.values()) {
            register(lever("stipend." + st.name(), st.label, Group.SOCIAL, 0, 4, 2, 0).does("Coins a day from the treasury to the " + st.building)
                .words(v -> v == 0 ? "none" : coins(v) + " a day").current(v -> IndustryWages.stipend(v, st)).outcome("spending")
                .model((k, v, n) -> k.extraOutWeek += (v - n) * 7)
                .paper((s, n, t) -> new Cost(0, (t - n) * 7, "a day's stipend, seven days"))
                .enact((level, v, val, by) -> IndustryWages.stipend(level, v, st, val, by, false)).tells());
        }
        // ---------------------------------------------------------------- business
        register(lever("licence", "Trade licence", Group.BUSINESS, 0, 5, 1, 0).does("So much a week from every private firm for its licence to trade")
            .words(v -> v == 0 ? "none" : coins(v) + " a firm a week").outcome("fees").model((k, v, n) -> k.licence = v)
            .paper((s, n, t) -> new Cost(0, -(t - n) * firms(s), "from each of " + firms(s) + " firms"))
            .enact(PolicyBook::labSet));
        register(lever("breadcap", "Bread price cap", Group.BUSINESS, 0, 100, 5, 0).does("The most a loaf may fetch, in the hundred of its usual worth")
            .words(v -> v == 0 ? "no cap" : v + "% of its worth").outcome("shortage").model((k, v, n) -> k.breadCap = v)
            .paper((s, n, t) -> new Cost(0, 0, t == 0 ? "no cap" : "no coin out; about " + (int) Math.round(100 * PolicyMath.capped(t, Math.max(1, s.breadWorthPct))[2]) + "% of the bread asked for not baked"))
            .enact(PolicyBook::labSet));
        register(lever("marketdays", "Extra market days", Group.BUSINESS, 0, 3, 1, 0).does("Market days a week beyond the town's own")
            .words(v -> v == 0 ? "the town's own day" : "+" + v + " a week").outcome("spend").model((k, v, n) -> k.marketDays = v)
            .paper((s, n, t) -> new Cost(0, (t - n) * 2, "the square swept and the stalls set: two coins a day"))
            .enact(PolicyBook::labSet));
        register(lever("guild", "Guild price rules", Group.BUSINESS, 0, 1, 1, 0).toggle("free prices", "a floor under the crafts' prices")
            .does("Tools, arms and armour never sold under their usual worth").outcome("cpi").model((k, v, n) -> k.guildFloor = v)
            .enact(PolicyBook::labSet));
        register(lever("subsidy.industry", "Subsidised industry", Group.BUSINESS, -1, 11, 1, -1).does("Which industry's firms the subsidy goes to")
            .words(v -> v < 0 ? "none" : IndustryWages.Industry.values()[Math.min(11, v)].label).outcome("firms")
            .model((k, v, n) -> k.subsidyIndustry = v).enact(PolicyBook::labSet));
        register(lever("subsidy", "Industry subsidy", Group.BUSINESS, 0, 10, 1, 0).does("Coins a week to every firm of the chosen industry")
            .words(v -> v == 0 ? "none" : coins(v) + " a firm a week").outcome("firms").model((k, v, n) -> k.subsidy = v)
            .paper((s, n, t) -> new Cost(0, (t - n) * firmsIn(s, s.now.subsidyIndustry), firmsIn(s, s.now.subsidyIndustry) + " firms of the chosen industry"))
            .enact(PolicyBook::labSet));
        register(lever("startup", "Start-up grant", Group.BUSINESS, 0, 40, 5, 0).does("Coins to every new firm as it opens")
            .words(v -> v == 0 ? "none" : coins(v) + " a new firm").outcome("founded").model((k, v, n) -> k.startupGrant = v)
            .paper((s, n, t) -> new Cost(0, PolicyMath.grantWeek(s.foundedWeek * 1.2, t) - PolicyMath.grantWeek(s.foundedWeek * 1.2, n), String.format(Locale.ROOT, "about %.1f new firms a week", s.foundedWeek * 1.2)))
            .enact(PolicyBook::labSet));
        // ---------------------------------------------------------------- housing
        // [glue5] One rent cap: the council's law on rents (LawBook.Law.RENT, Landlords) is how it is enacted, and the Lab's share
        // of the going rent its level; no cap above a hundred.
        register(lever("rentcap", "Rent cap", Group.HOUSING, 50, 105, 5, 105).does("The most a house's rent may be, in the hundred of the going rent (the council's law on rents)")
            .words(v -> v > 100 ? "no cap" : v == 100 ? "the going rent" : v + "% of the going rent").current(Policies::rentCapPct).outcome("rent")
            .model((k, v, n) -> k.rentCap = Math.min(100, v))
            .barred(v -> Identity.known(v) == null ? "the town keeps no law-book yet" : null)
            .paper((s, n, t) -> new Cost(0, (int) Math.round(s.rentInWeek * (Math.min(100, n) - Math.min(100, t)) / 100.0), "of about " + (int) s.rentInWeek + " coins of the town's rents a week"))
            .enact(Policies::setRentCap));
        register(lever("code", "Building code", Group.HOUSING, 0, 2, 1, 0).steps("none", "the plain code", "the strict code")
            .does("Stone round the hearths and water by the forges: fewer fires, dearer buildings").outcome("fires").model((k, v, n) -> k.buildingCode = v)
            .paper((s, n, t) -> new Cost(0, (int) Math.round(s.buildsMonth / 4.0 * 60 * s.cpi / 10000.0 * (PolicyMath.codeCostPct(t) - PolicyMath.codeCostPct(n)) / 100.0),
                String.format(Locale.ROOT, "%d%% on about %.1f buildings a month; fires at %d%% of the odds", PolicyMath.codeCostPct(t), s.buildsMonth, (int) Math.round(100 * PolicyMath.fireFactor(t)))))
            .enact(PolicyBook::labSet));
        register(lever("housing", "Public houses", Group.HOUSING, 0, 4, 1, 0).does("Houses a month the town pays its builders to raise, first in the queue")
            .words(v -> v == 0 ? "none" : v + " a month").outcome("housing").model((k, v, n) -> k.publicHousing = v)
            .paper((s, n, t) -> new Cost(0, (int) Math.round((t - n) / 4.0 * 60 * s.cpi / 10000.0), "a plain house's materials and days, about " + (int) Math.round(60 * s.cpi / 10000.0) + " coins"))
            .enact(PolicyBook::labSet));
        register(lever("homestead", "Homestead grant", Group.HOUSING, 0, 20, 2, 0).does("Coins to every newcomer as it settles")
            .words(v -> v == 0 ? "none" : coins(v) + " a newcomer").outcome("arrivals").model((k, v, n) -> k.homestead = v)
            .paper((s, n, t) -> new Cost(0, PolicyMath.grantWeek(s.arrivalsWeek, t) - PolicyMath.grantWeek(s.arrivalsWeek, n), String.format(Locale.ROOT, "about %.1f newcomers a week (more with it)", s.arrivalsWeek)))
            .enact(PolicyBook::labSet));
        // ---------------------------------------------------------------- social
        register(lever("oldage", "Old-age allowance", Group.SOCIAL, 0, 3, 1, 0).does("Coins a day to every folk past its working years")
            .words(v -> v == 0 ? "none" : coins(v) + " a day").outcome("elderPurse").model((k, v, n) -> k.oldAge = v)
            .paper((s, n, t) -> new Cost(0, PolicyMath.allowanceWeek(elders(s), t) - PolicyMath.allowanceWeek(elders(s), n), elders(s) + " of the old"))
            .enact(PolicyBook::labSet));
        register(lever("meals", "Free school meals", Group.SOCIAL, 0, 1, 1, 0).toggle("none", "a meal a day for every child")
            .does("The town pays its cooks a coin a day a child").outcome("sick").model((k, v, n) -> k.schoolMeals = v)
            .paper((s, n, t) -> new Cost(0, (t - n) * children(s) * 7, children(s) + " children"))
            .enact(PolicyBook::labSet));
        register(lever("festival", "Festival budget", Group.SOCIAL, 0, 40, 5, 0).does("Coins a week spent on a feast at the tavern and the café")
            .words(v -> v == 0 ? "none" : coins(v) + " a week").outcome("contentment").model((k, v, n) -> k.festival = v)
            .paper((s, n, t) -> new Cost(0, t - n, "spent with the town's own taverns and cooks"))
            .enact(PolicyBook::labSet));
        register(lever("baths", "Public baths", Group.SOCIAL, 0, 3, 1, 0).steps("shut", "warm on market day", "warm most days", "hot every day")
            .does("Coins a week for the baths' fuel and keepers (the healers, else the tavern): fewer colds caught").outcome("sick")
            .model((k, v, n) -> k.sickMul *= (1 + 0.25 * n) / (1 + 0.25 * v))
            .paper((s, n, t) -> new Cost(0, (t - n) * Policies.BATHS_STEP, Policies.BATHS_STEP + " coins a week a step; a chill a quarter rarer a step"))
            .enact(PolicyBook::labSet));
        lawLever("law.CURFEW", "Curfew", Group.SOCIAL, LawBook.Law.CURFEW, "crime", (k, v, n) -> k.curfew = v);
        lawLever("law.DRINK", "Licensing hours", Group.SOCIAL, LawBook.Law.DRINK, "crime", (k, v, n) -> k.drink = v);
        lawLever("law.SABBATH", "The day of rest", Group.SOCIAL, LawBook.Law.SABBATH, "contentment", (k, v, n) -> { });
        // ---------------------------------------------------------------- security
        // [glue5] The watch's size, the works and the relief are the departments' appropriations now (Appropriations' levers,
        // in Services): the old three budget steps (Duties) were never paid once the departments came in.
        register(lever("wall", "Wall upkeep", Group.SECURITY, 0, 10, 1, 0).does("Coins a week to the hands who mend the wall")
            .words(v -> v == 0 ? "none" : coins(v) + " a week").outcome("crime").model((k, v, n) -> { k.wallUpkeep = v; k.crimeMul *= 1 - 0.01 * v; })
            .barred(v -> Villages.hasBuilt(v, "fortify") ? null : "no wall to keep up")
            .paper((s, n, t) -> new Cost(0, t - n, "to the builders and haulers"))
            .enact(PolicyBook::labSet));
        lawLever("law.CONSCRIPTION", "Conscription", Group.SECURITY, LawBook.Law.CONSCRIPTION, "crime", (k, v, n) -> k.conscription = v);
        lawLever("law.WEAPONS", "Weapons in the streets", Group.SECURITY, LawBook.Law.WEAPONS, "crime", (k, v, n) -> k.crimeMul *= v == 1 ? 0.95 : 1);
        // ---------------------------------------------------------------- trade and abroad
        lawLever("law.BORDERS", "The borders", Group.TRADE, LawBook.Law.BORDERS, "arrivals", (k, v, n) -> k.borders = v);
        // [glue5] The trade agreements and the embargoes are the treaties' (Accords, made at the negotiating table, and the
        // rivalries' embargoes): the book reads them, for the forecast and the leanings, and the gate toll is theirs (EconRegion).
        register(lever("tradedeal", "Trade agreements", Group.TRADE, 0, 1, 1, 0).toggle("none", "a trade agreement in force")
            .does("The gate tolls cut to nothing with the towns it has a trade agreement with (the Treaties page)").outcome("cpi")
            .current(v -> Policies.treatyTrade(v) ? 1 : 0).model((k, v, n) -> k.tradeDeal = v)
            .barred(v -> "agreed with each town at the negotiating table (the Treaties page)")
            .paper((s, n, t) -> new Cost(0, (int) Math.round(s.importsWeek * 0.03 * (t - n)), "the friends' gate tolls given up"))
            .enact(PolicyBook::labSet));
        register(lever("embargo", "Embargoes", Group.TRADE, 0, 1, 1, 0).toggle("none", "an embargo in force")
            .does("The market buys nothing of a town under an embargo (a treaty's, or a rivalry's)").outcome("cpi")
            .current(v -> Policies.treatyEmbargo(v) ? 1 : 0).model((k, v, n) -> k.embargo = v)
            .barred(v -> "agreed with an ally at the negotiating table, or the rivalry's (the Treaties page)")
            .enact(PolicyBook::labSet));
        // [glue5] The town's mutual: kept beside the bank, or not (Insurance).
        register(lever("mutual", "The town's mutual", Group.FISCAL, 0, 1, 1, 1).toggle("no mutual", "a mutual beside the bank")
            .does("The town insures its folk's houses and goods itself where no insurer has opened: premiums in, claims out of the treasury").outcome("treasury")
            .paper((s, n, t) -> new Cost(0, (int) Math.round((t - n) * (s.extra.getOrDefault("mutual.claims", 0.0) - s.extra.getOrDefault("mutual.premiums", 0.0))),
                "the last week's claims against its premiums"))
            .enact(PolicyBook::labSet));
        // ---------------------------------------------------------------- fiscal
        register(lever("borrow", "Borrowing limit", Group.FISCAL, 25, 200, 25, 100).does("What the town may owe its market before its works wait, in the hundred of the usual")
            .words(v -> v + "% of the usual").outcome("debt").model((k, v, n) -> k.borrowLimitPct = v).enact(PolicyBook::labSet));
        register(lever("balanced", "Balanced-budget rule", Group.FISCAL, 0, 1, 1, 0).toggle("none", "no new borrowing; no change that runs a deficit")
            .does("The works wait while the town owes, and no policy is made that would run the week short").outcome("balance")
            .model((k, v, n) -> k.balanced = v).enact(PolicyBook::labSet));
        register(lever("reserve", "Reserve fund", Group.FISCAL, 0, 200, 10, 0).does("Coins kept back in the treasury, never paid out in wages")
            .words(v -> v == 0 ? "none" : coins(v) + " kept back").outcome("reserve").model((k, v, n) -> k.reserve = v)
            .paper((s, n, t) -> new Cost(0, 0, "no coin spent: " + coins(Math.max(0, t - n)) + " held back from the wages and the works"))
            .enact(PolicyBook::labSet));
        // [econ7-mint] How hard the town's mint strikes after Coin Day: a mark of coin a head it strikes the stores' gold toward
        // (TownMint). Past a dozen a head and a quarter, every price climbs a little each morning; the Accounts page has the estimate.
        register(lever("mint.rate", "The mint", Group.FISCAL, 0, TownMint.LEVELS.length - 1, 1, TownMint.AS_NEEDED)
            .steps(TownMint.LEVELS).does("How much of the stores' gold the minter strikes into coin: a mark of coin a head in the town")
            .words(v -> TownMint.LEVELS[Math.max(0, Math.min(TownMint.LEVELS.length - 1, v))] + (v <= 0 ? "" : " (to " + TownMint.perHead(v) + " coins a head)"))
            .current(TownMint::level).outcome("treasury")
            .barred(v -> !EconomyEra.coin(v) ? "no coin yet: the mint's reserve is sealed till Coin Day" : EconomyEra.collective(v)
                ? "a collective strikes only for its dealings abroad" : null)
            .paper((s, n, t) -> new Cost(0, 0, "no coin spent: " + TownMint.LEVELS[Math.max(0, Math.min(TownMint.LEVELS.length - 1, t))]
                + (t > TownMint.AS_NEEDED ? "; prices climb once coin passes a dozen a head and a quarter" : "") + " (the estimate is on the Accounts page)"))
            .enact(TownMint::setLevel));
        register(lever("bond", "Bond issue", Group.FISCAL, 0, 300, 10, 0).action().does("Bonds offered now: the savings club, the firms and the careful folk buy them")
            .words(v -> v == 0 ? "none" : coins(v) + " of bonds").outcome("debt").model((k, v, n) -> k.bondIssue = v)
            .barred(v -> TownBonds.room(v) < 1000 ? "no room for more bonds" : null)
            .paper((s, n, t) -> new Cost(-t, (int) Math.round(t * s.bondRateBp / 10000.0 / 52.0), "raised now; the coupon at " + String.format(Locale.ROOT, "%.1f%%", s.bondRateBp / 5200.0) + " a week"))
            .enact((level, v, val, by) -> {
                if (val <= 0) return;
                TownBonds.Sale s = TownBonds.sell(level, v, Math.min(TownBonds.room(v.id()), val * 100L), level.getDayTime() / 24000L);
                Policies.book(v.id(), "bond", 0, (int) (s.raised / 100));
            }));
        // ---------------------------------------------------------------- [glue5] plugged in: the services, the war
        Appropriations.registerLevers();
        WarChest.registerLevers();
    }

    /** A law of the law-book, as a lever (its options its words). */
    static void lawLever(String id, String name, Group g, LawBook.Law law, String outcome, Model m) {
        Lever l = lever(id, name, g, 0, law.options.length - 1, 1, LawBook.defaults()[law.ordinal()]);
        if (law.options.length == 2) l.toggle(law.options[0], law.options[1]); else l.steps(law.options);
        register(l.does("The town's law on " + law.name).current(v -> LawBook.value(v, law)).outcome(outcome).model(m)
            .barred(v -> Identity.known(v) == null ? "the town keeps no law-book yet" : null)
            .enact((level, v, val, by) -> LawBook.set(level, v, law, val, by)));
    }

    // ------------------------------------------------------------------ the cost models' readings of the snapshot

    static int payers(TownModel.Snapshot s) {
        int n = 0;
        for (TownModel.Folk f : s.folk) if (!f.child && f.working && f.tier > 0) n++;
        return n;
    }

    static int firms(TownModel.Snapshot s) {
        int n = 0;
        for (TownModel.Firm f : s.firms) if (f.open && !f.town) n++;
        return n;
    }

    static int firmsIn(TownModel.Snapshot s, int ind) {
        int n = 0;
        for (TownModel.Firm f : s.firms) if (f.open && !f.town && f.industry == ind && ind >= 0) n++;
        return n;
    }

    static double profitWeek(TownModel.Snapshot s) {
        double p = 0;
        for (TownModel.Firm f : s.firms) {
            if (!f.open || f.town) continue;
            long w = 0;
            int i = s.firms.indexOf(f);
            for (TownModel.Folk x : s.folk) if (x.working && x.employer == i) w += x.wage;
            p += Math.max(0, (f.revDay - f.cogsDay - f.rentDay) * 7 / 100.0 - w * 7);
        }
        return p;
    }

    static int owners(TownModel.Snapshot s) {
        int n = 0;
        for (TownModel.Folk f : s.folk) if (!f.child && f.ownsHouse) n++;
        return (n + 1) / 2;
    }

    static int elders(TownModel.Snapshot s) {
        int n = 0;
        for (TownModel.Folk f : s.folk) if (f.elder) n++;
        return n;
    }

    static int children(TownModel.Snapshot s) {
        int n = 0;
        for (TownModel.Folk f : s.folk) if (f.child) n++;
        return n;
    }

    static int apprentices(TownModel.Snapshot s) {
        int n = 0;
        for (TownModel.Folk f : s.folk) if (f.apprentice) n++;
        return n;
    }

    static double townBill(TownModel.Snapshot s) {
        double b = 0;
        for (TownModel.Folk f : s.folk) if (f.working && f.employer == TownModel.TOWN) b += f.wage;
        return b;
    }

    static int floorCost(TownModel.Snapshot s, int floor, boolean town) {
        List<Integer> w = new ArrayList<>();
        for (TownModel.Folk f : s.folk) if (f.working && !f.child && (f.employer == TownModel.TOWN) == town) w.add(f.wage);
        int[] a = new int[w.size()];
        for (int i = 0; i < a.length; i++) a[i] = w.get(i);
        return PolicyMath.floorCost(a, Math.max(floor, s.livingWage));
    }

    static int payCost(TownModel.Snapshot s, int ind, int now, int to) {
        double d = 0;
        for (TownModel.Folk f : s.folk) if (f.working && f.employer == TownModel.TOWN && f.industry == ind && now > 0) d += f.wage * (to - now) / (double) now;
        return (int) Math.round(d * 7);
    }

    /** The week's income tax under a schedule against the town's now: every taxed hand's day, seven days. */
    static Cost incomePaper(TownModel.Snapshot s, PolicyMath.Schedule to) {
        TownModel.Knobs k = s.now.copy();
        k.wage = to;
        return incomePaperReach(s, k);
    }

    static Cost incomePaperReach(TownModel.Snapshot s, TownModel.Knobs k) {
        double now = 0, then = 0;
        int n = 0;
        for (TownModel.Folk f : s.folk) {
            if (f.child || !f.working || f.tier == 0) continue;
            boolean taxedNow = f.employer == TownModel.TOWN || s.now.wageReach == 1, taxedThen = f.employer == TownModel.TOWN || k.wageReach == 1;
            if (taxedNow) now += PolicyMath.taxHundredths(s.now.wage, f.wage, f.elder, f.newcomer) / 100.0;
            if (taxedThen) { then += PolicyMath.taxHundredths(k.wage, f.wage, f.elder, f.newcomer) / 100.0; n++; }
        }
        return new Cost(0, -(int) Math.round((then - now) * 7), "on " + n + " taxed wages a day, seven days (" + k.wage.words() + ")");
    }

    /** The town's schedule with one of its income levers moved (the knobs' values carry the rest). */
    static PolicyMath.Schedule scheduleWith(TownModel.Knobs now, String id, int value) {
        Map<String, Integer> vals = new LinkedHashMap<>(now.values);
        vals.put(id, value);
        return scheduleOf(vals, now.wage.flat());
    }

    /** The schedule the income levers' values make. */
    static PolicyMath.Schedule scheduleOf(Map<String, Integer> vals, int lawFlat) {
        boolean prog = vals.getOrDefault("income.scheme", 0) == 1;
        int flat = vals.getOrDefault("income.flat", lawFlat);
        int a = vals.getOrDefault("income.band1", 2), b = Math.max(a + 1, vals.getOrDefault("income.band2", 4));
        PolicyMath.Schedule s = prog
            ? new PolicyMath.Schedule(true, flat, new int[]{ 0, a * 100, b * 100 },
                new int[]{ vals.getOrDefault("income.rate0", 0), vals.getOrDefault("income.rate1", 10), vals.getOrDefault("income.rate2", 20) }, 0, false, false)
            : PolicyMath.Schedule.flat(flat);
        return s.withExemptions(vals.getOrDefault("income.allowance", 0) * 25, vals.getOrDefault("income.elders", 0) == 1, vals.getOrDefault("income.newcomers", 0) == 1);
    }

    // ================================================================== the knobs: the town now, and a scenario

    /** The town's policies as they stand, as the model reads them (and every lever's value by id, and the town's ethos). */
    public static TownModel.Knobs knobsNow(UUID village) {
        TownModel.Knobs k = new TownModel.Knobs();
        Map<String, Integer> vals = new LinkedHashMap<>();
        for (Lever l : LEVERS.values()) vals.put(l.id, l.kind == Kind.ACTION ? 0 : l.now(village));
        k.values.putAll(vals);
        for (Lever l : LEVERS.values()) l.model.apply(k, vals.get(l.id), vals.get(l.id));
        k.wage = Policies.schedule(village);
        for (Ethos.Axis a : Ethos.Axis.values()) k.values.put("ethos." + a.ordinal(), TownMind.lean(village, a));
        return k;
    }

    /** A scenario: the town's knobs with these levers moved (by id), the model's reading of each, the schedule rebuilt. */
    public static TownModel.Knobs knobsWith(TownModel.Knobs now, Map<String, Integer> moves) {
        TownModel.Knobs k = now.copy();
        for (Map.Entry<String, Integer> e : moves.entrySet()) {
            Lever l = LEVERS.get(e.getKey());
            if (l == null) continue;
            int v = l.clamp(e.getValue());
            int was = now.values.getOrDefault(l.id, l.dflt);
            k.values.put(l.id, v);
            l.model.apply(k, v, was);
        }
        boolean income = false;
        for (String id : moves.keySet()) if (id.startsWith("income.")) income = true;
        if (income) {
            PolicyMath.Schedule s = scheduleOf(k.values, now.wage.flat());
            k.wage = s;
        }
        return k;
    }

    // ================================================================== enacting

    /** One change's estimate, written with it: what it stood at, what to, the cost on paper and all told, and who did it. */
    public record Change(String id, int from, int to, Cost paper, int forecastWeek, String by) {}

    /** How the vote went: carried, the ayes and nays by name, and how it was decided ("decreed", "the council voted"). */
    public record Tally(boolean carried, int ayes, int nays, List<String> ayeNames, List<String> nayNames, String how) {}

    /**
     * Enact a set of changes: the cost on paper and all told estimated, put to the vote the town's form asks for, then each
     * lever moved through its own code, a one-off cost paid out of the treasury, the chronicle told, the books kept. Returns
     * what was said ("!" first: refused).
     */
    public static String enact(ServerLevel level, Villages.Village v, Map<String, Integer> moves, String by, boolean player, @Nullable VillageFolkEntity leader) {
        UUID id = v.id();
        Map<String, Integer> real = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : moves.entrySet()) {
            Lever l = LEVERS.get(e.getKey());
            if (l == null) continue;
            int to = l.clamp(e.getValue());
            String why = l.why(id);
            if (why != null) return "!" + l.name + ": " + why + ".";
            if (l.kind != Kind.ACTION && to == l.now(id)) continue;
            if (l.kind == Kind.ACTION && to <= 0) continue;
            real.put(l.id, to);
        }
        if (real.isEmpty()) return "!Nothing to change: every lever already stands there.";
        TownModel.Snapshot snap = TownSnapshot.take(level, v);
        // The balanced-budget rule: no change that would run the week short.
        TownModel.Knobs after = knobsWith(snap.now, real);
        TownModel.Forecast base = TownModel.forecast(snap, snap.now, 4, 3, level.getDayTime() / 24000L);
        TownModel.Forecast with = TownModel.forecast(snap, after, 4, 3, level.getDayTime() / 24000L);
        int allTold = (int) Math.round((base.end("treasury") - with.end("treasury")) / 4.0);
        if (Policies.v(id, "balanced") == 1 && !real.containsKey("balanced") && with.avg("balance") < 0 && allTold > 0) {
            return "!The balanced-budget rule stands against it: it would run the week " + Math.round(-with.avg("balance")) + " coins short.";
        }
        // A one-off cost out of the treasury first: it must be there.
        int once = 0;
        Map<String, Cost> papers = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : real.entrySet()) {
            Lever l = LEVERS.get(e.getKey());
            Cost c = l.paper.of(snap, snap.now.values.getOrDefault(l.id, l.dflt), e.getValue());
            papers.put(l.id, c);
            if (c.once() > 0) once += c.once();
        }
        if (once > Ledger.coins(id)) return "!The treasury holds " + Ledger.coins(id) + " of the " + once + " coins it would cost at once.";
        Tally t = vote(level, v, real, snap, player, leader);
        long day = level.getDayTime() / 24000L;
        String what = describe(real);
        record(id, day, "vote", t.carried() ? "carried" : "lost", what + " (" + t.how() + ", " + t.ayes() + " to " + t.nays() + ")");
        if (!t.carried()) {
            Villages.tell(id, day, "the council voted down " + what + ", " + t.ayes() + " to " + t.nays());
            return "!" + capital(t.how()) + " voted it down, " + t.ayes() + " to " + t.nays() + (t.nayNames().isEmpty() ? "" : " (against: "
                + String.join(", ", t.nayNames().subList(0, Math.min(4, t.nayNames().size()))) + ")") + ".";
        }
        if (once > 0) {
            int got = Ledger.takeCoins(id, once);
            Policies.book(id, "once", got, 0);
        }
        for (Map.Entry<String, Integer> e : real.entrySet()) {
            Lever l = LEVERS.get(e.getKey());
            int from = l.kind == Kind.ACTION ? 0 : l.now(id);
            l.enact.run(level, v, e.getValue(), by);
            Cost c = papers.get(l.id);
            int share = real.size() == 1 ? allTold : (int) Math.round(allTold * share(c, papers));
            history(id, new Change(l.id, from, e.getValue(), c, share, by), day);
        }
        String line = t.how().equals("decreed") ? Government.title(id) + " " + by + "'s law on " + what + ": decreed it"
            : t.how() + " voted " + what + ", " + t.ayes() + " to " + t.nays();
        // [glue5] Decreed, a lever whose own code tells the chronicle is told there once; the rest in the book's own line.
        Map<String, Integer> quiet = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : real.entrySet()) if (!LEVERS.get(e.getKey()).tells) quiet.put(e.getKey(), e.getValue());
        if (!t.how().equals("decreed")) Villages.tell(id, day, capital(line));
        else if (!quiet.isEmpty()) Villages.tell(id, day, capital(Government.title(id) + " " + by + "'s law on " + describe(quiet) + ": decreed it"));
        Market.assemblyNews(id, capital(what) + ".");
        TaxUnrest.forgetBurden(id);
        MindPolicy.forget(id);
        CHANGED.put(id, day);
        KNOBS.remove(id);
        return "Done: " + what + "." + (once > 0 ? " " + coins(once) + " out of the treasury now." : "") + " Estimated "
            + costWords(papers.values().stream().mapToInt(Cost::week).sum()) + " on paper, " + costWords(allTold) + " all told.";
    }

    static double share(Cost c, Map<String, Cost> all) {
        double sum = 0;
        for (Cost x : all.values()) sum += Math.abs(x.week());
        return sum == 0 ? 1.0 / all.size() : Math.abs(c.week()) / sum;
    }

    /** "12 coins a week" / "earns 5 coins a week" / "no cost". */
    public static String costWords(int week) {
        return week > 0 ? coins(week) + " a week" : week < 0 ? "earning " + coins(-week) + " a week" : "no cost a week";
    }

    static String describe(Map<String, Integer> real) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : real.entrySet()) {
            Lever l = LEVERS.get(e.getKey());
            parts.add(l.name.toLowerCase(Locale.ROOT) + " to " + l.say(e.getValue()));
        }
        return String.join("; ", parts);
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** A lab policy set: kept with the town's books (its live hooks read it from there). */
    static void labSet(ServerLevel level, Villages.Village v, int value, String by) {
        // the caller knows which lever: set through enact's loop (see labPut)
    }

    /** The lab lever's value written (the enact loop calls this for a lab lever after its own enact). */
    static void labPut(UUID village, Lever l, int value) {
        if (value == l.dflt) Policies.clear(village, l.id); else Policies.put(village, l.id, value);
    }

    /** A tax at the lab's rate (one of the council's): the books, the unrest stirred or settled, the chronicle. */
    static void taxOverride(ServerLevel level, Villages.Village v, TaxBook.Lever l, int value, String by) {
        UUID id = v.id();
        int was = switch (l) {
            case HEAD -> TaxBook.head(id);
            case TOLL -> TaxBook.tollPercent(id);
            case PROFITS -> TaxBook.profitsPercent(id);
            case RATES -> TaxBook.ratesCoins(id);
            case LEVY -> Policies.override(id, l) >= 0 ? Policies.override(id, l) : TaxBook.LEVY_COINS[TaxBook.rate(id, l)];
            default -> 0;
        };
        Policies.put(id, "tax." + l.name().toLowerCase(Locale.ROOT), value);
        TaxUnrest.forgetBurden(id);
        if (value != was && CivicLand.live()) TaxUnrest.changed(level, v, value < was ? -1 : 1, l);
    }

    /** One of the income tax's levers moved: the schedule rebuilt from the lab's values, the unrest stirred or settled. */
    static void income(ServerLevel level, Villages.Village v, String id, int value, String by) {
        UUID town = v.id();
        PolicyMath.Schedule before = Policies.schedule(town);
        Lever l = LEVERS.get(id);
        // The first move in the lab writes the law's tithe down as the flat rate, so nothing else changes with it.
        if (!Policies.set(town, "income.flat")) Policies.put(town, "income.flat", LawBook.taxPercent(town));
        Policies.put(town, id, value);
        PolicyMath.Schedule after = Policies.schedule(town);
        TaxUnrest.forgetBurden(town);
        double b = PolicyMath.averagePct(before, 3), a = PolicyMath.averagePct(after, 3);
        if (Math.abs(a - b) >= 1 && CivicLand.live()) TaxUnrest.changed(level, v, a < b ? -1 : 1, TaxBook.Lever.WAGE);
    }

    // ------------------------------------------------------------------ the vote

    /**
     * Who decides, by the town's form: a lord, a general, the chaplain, the planned state's committee and a player leader in
     * most forms decree; an elected council, the elders and the guild vote, each member by its party's line (or its own
     * cares) on what the change does to the taxes and what it leans toward; a commune asks every grown folk.
     */
    static Tally vote(ServerLevel level, Villages.Village v, Map<String, Integer> real, TownModel.Snapshot snap, boolean player, @Nullable VillageFolkEntity leader) {
        UUID id = v.id();
        Government.Form form = Identity.known(id) == null ? Government.Form.REEVE : Government.of(id);
        TownModel.Knobs after = knobsWith(snap.now, real);
        boolean councilVotes = form == Government.Form.DEMOCRACY || form == Government.Form.COUNCIL || form == Government.Form.GUILD;
        if (form == Government.Form.COMMUNE) {
            List<String> ay = new ArrayList<>(), ny = new ArrayList<>();
            for (VillageFolkEntity f : CivicLand.grown(id)) {
                double m = PolicyLeanings.folkMood(after, snap.now, TownSnapshot.folk(f, id, snap));
                if (m >= 0) ay.add(f.displayNameCap()); else ny.add(f.displayNameCap());
            }
            return new Tally(ay.size() >= ny.size(), ay.size(), ny.size(), ay, ny, "the town");
        }
        if (!councilVotes) return new Tally(true, 1, 0, List.of(by(leader, id)), List.of(), "decreed");
        List<VillageFolkEntity> members = Council.members(id);
        if (members.isEmpty()) return new Tally(true, 1, 0, List.of(by(leader, id)), List.of(), "decreed");
        int[] ethos = PolicyLeanings.ethos(snap.now);
        List<String> ay = new ArrayList<>(), ny = new ArrayList<>();
        for (VillageFolkEntity m : members) {
            int partyTax = form == Government.Form.DEMOCRACY && Factions.member(id, m.getUUID()) ? Factions.partyOf(m).tax : 0;
            int[] vals = Values.of(m);
            double w = PolicyLeanings.leaderWants(ethos, vals, partyTax, m.life().has(Social.Trait.GENEROUS), m.life().has(Social.Trait.EASYGOING), after, snap.now);
            // The leader's own measure has the benefit of the doubt with its own side; a player leader's with the members who like it.
            if (leader != null && m.getUUID().equals(leader.getUUID())) w += 5;
            if (player) w += 1;
            if (w >= 0) ay.add(m.displayNameCap()); else ny.add(m.displayNameCap());
        }
        return new Tally(ay.size() > ny.size() || ay.size() == ny.size() && leader != null, ay.size(), ny.size(), ay, ny, "the council");
    }

    static String by(@Nullable VillageFolkEntity leader, UUID village) {
        return leader != null ? leader.displayNameCap() : PlayerLeader.leaderId(village) != null ? PlayerLeader.leaderName(village) : "the hall";
    }

    // ------------------------------------------------------------------ the books of changes

    static ListTag historyList(UUID village) {
        return CivicLand.list(Policies.lab(village), "history");
    }

    static void history(UUID village, Change c, long day) {
        CompoundTag e = new CompoundTag();
        e.putLong("day", day);
        e.putString("id", c.id());
        e.putInt("from", c.from());
        e.putInt("to", c.to());
        e.putInt("once", c.paper().once());
        e.putInt("week", c.paper().week());
        e.putString("basis", c.paper().basis());
        e.putInt("told", c.forecastWeek());
        e.putString("by", c.by());
        // What the treasury's own books showed of this policy's money before it (for the actual's baseline).
        e.putInt("before", Policies.netCost(village, c.id(), 7));
        ListTag h = historyList(village);
        h.add(e);
        while (h.size() > 60) h.remove(0);
        Lever l = LEVERS.get(c.id());
        if (l != null && l.lab) labPut(village, l, c.to());
        CivicLand.changed();
    }

    static void record(UUID village, long day, String kind, String result, String text) {
        ListTag h = CivicLand.list(Policies.lab(village), "votes");
        CompoundTag e = new CompoundTag();
        e.putLong("day", day);
        e.putString("kind", kind);
        e.putString("result", result);
        e.putString("text", text);
        h.add(e);
        while (h.size() > 20) h.remove(0);
        CivicLand.changed();
    }

    /** The changes made, newest last: each with its estimate on paper and all told. */
    public static List<CompoundTag> changes(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : historyList(village)) out.add((CompoundTag) t);
        return out;
    }

    /**
     * What a change has actually cost a week since it was made: its own account's money (allowances, grants, fees, the new
     * taxes) where it has one, else the tax it moved as the books show it, against the week before. Coins a week; null
     * while it has had too few days to show.
     */
    @Nullable
    public static Integer actualWeek(UUID village, CompoundTag change, long day) {
        String id = change.getString("id");
        long since = day - change.getLong("day");
        if (since < 3) return null;
        int days = (int) Math.min(28, since);
        if (Policies.bookedDays(village, id) > 0) return (int) Math.round(Policies.netCost(village, id, days) * 7.0 / days);
        String key = switch (id) {
            case "tax.head", "tax.levy" -> "head";
            case "tax.toll" -> "toll";
            case "tax.profits" -> "profits";
            case "tax.rates" -> "rates";
            case "harbour" -> "duty";
            default -> id.startsWith("income.") ? "wage" : null;
        };
        if (key == null) return null;
        int after = TaxBook.takenOver(village, day, days, key) * 7 / days;
        int before = TaxBook.takenOver(village, change.getLong("day") - 1, 7, key);
        return -(after - before);
    }

    // ================================================================== the folk and the town take it

    /** The town's policies against their defaults, as the model reads them (a few seconds' cache). */
    private static final Map<UUID, Object[]> KNOBS = new ConcurrentHashMap<>();
    /** When the hall last changed a policy (for the stronger feeling of a change just made). */
    private static final Map<UUID, Long> CHANGED = new ConcurrentHashMap<>();

    static TownModel.Knobs[] knobsCached(UUID village, long gameTime) {
        Object[] c = KNOBS.get(village);
        if (c != null && gameTime - (Long) c[0] < 400 && gameTime >= (Long) c[0]) return (TownModel.Knobs[]) c[1];
        TownModel.Knobs now = knobsNow(village);
        TownModel.Knobs dflt = defaults(village, now);
        TownModel.Knobs[] pair = { now, dflt };
        KNOBS.put(village, new Object[]{ gameTime, pair });
        return pair;
    }

    /** The town's knobs with every lab policy at its default and the council's taxes at their own steps (what folk are used to). */
    static TownModel.Knobs defaults(UUID village, TownModel.Knobs now) {
        Map<String, Integer> moves = new LinkedHashMap<>();
        for (Lever l : LEVERS.values()) if (l.lab) moves.put(l.id, l.dflt);
        TownModel.Knobs k = knobsWith(now, moves);
        k.wage = PolicyMath.Schedule.flat(LawBook.taxPercent(village));
        k.wageReach = 0;
        return k;
    }

    /** The folk's spirits (VillageFolkEntity.refreshMood): what it thinks of the town's policies, by its nature and its lot. */
    public static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        UUID id = f.ownerId();
        if (id == null || !CivicLand.live() || f.isBaby() || !CivicLand.known(id) || !CivicLand.town(id).contains("lab")) return m;
        TownModel.Knobs[] k = knobsCached(id, f.level().getGameTime());
        TownModel.Folk me = TownSnapshot.folk(f, id, null);
        double p = PolicyLeanings.folkMood(k[0], k[1], me);
        Long changed = CHANGED.get(id);
        if (changed != null && day - changed <= 2) p *= 1.5;                    // a change just made is felt the more
        int pts = (int) Math.round(Math.max(-8, Math.min(8, p)));
        if (pts >= 2) { m += pts; why.add(new Object[]{ "policy_glad", pts }); }
        else if (pts <= -2) { m += pts; why.add(new Object[]{ "policy_sore", -pts }); }
        return m;
    }

    /** How a folk says it, asked how it is (FolkTalk.reason): six ways each. */
    public static String moodWords(VillageFolkEntity f, String why) {
        var r = f.getRandom();
        return switch (why) {
            case "policy_glad" -> FolkTalk.pick(r, "The hall's done something sensible for once. I'll not say it twice.",
                "Whoever thought up the new rules, I'd buy them a drink.", "The council's new measures suit me. Don't tell it I said so.",
                "For a change the town's been run with folk like me in mind.", "I've no complaints about the hall this week. Mark the day.",
                "The new policy's a fair one. Even my neighbour grudges agreeing.");
            case "policy_sore" -> FolkTalk.pick(r, "The hall's latest notion lands on my shoulders, as usual.",
                "Somebody at the council's never had to live on what I live on.", "These new rules. I read them twice and liked them less.",
                "The treasurer's sums never have my name in them.", "Another bright idea from the hall. My purse feels it first.",
                "I'd like a word with whoever drew up the new policy. A short word.");
            default -> "";
        };
    }

    /** The town's contentment (Contentment.compute): what its policies do for it, the same table the model reads. */
    public static int contentment(UUID village, List<String> good, List<String> bad) {
        if (!CivicLand.live() || !CivicLand.known(village) || !CivicLand.town(village).contains("lab")) return 0;
        TownModel.Knobs[] k = knobsCached(village, gameTime());
        double shortage = Policies.breadShortage(village) / 100.0;
        double c = TownModel.contentOf(k[0], shortage) - TownModel.contentOf(k[1], 0);
        if (k[0].festival > 0 && !Policies.festivalThisWeek(village, Accounts.dayNow())) c -= Math.min(4, k[0].festival / 10.0);
        int pts = (int) Math.round(c);
        if (shortage > 0.15) bad.add("no bread at the price");
        if (k[0].oldAge > 0) good.add("the old looked after");
        if (k[0].festival > 0 && Policies.festivalThisWeek(village, Accounts.dayNow())) good.add("a feast on the town");
        if (k[0].holidays > 0) good.add("holidays");
        return Math.max(-8, Math.min(8, pts));
    }

    static long gameTime() {
        net.minecraft.server.MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return s == null ? 0 : s.overworld().getGameTime();
    }

    // ================================================================== the leaders' side

    /** A move the model has weighed: the levers moved, its score, and what it is expected to do, in words. */
    public record Choice(Map<String, Integer> moves, double score, double treasuryWeek, double approval, String why) {}

    /**
     * What a leader of this mind would do: every move open to it (each lab lever and the minimum wage a step up or down,
     * the old-age allowance, the festival, a tax break...), run on the town's copy a few weeks ahead, scored by the treasury,
     * the approval, the contentment and the unrest as this leader weighs them, and what it wants for its own sake. The best,
     * or null if nothing beats standing still. {@code caretaker}: a steward's, only to mend a deficit or a revolt.
     */
    @Nullable
    public static Choice choose(ServerLevel level, Villages.Village v, TownModel.Snapshot snap, @Nullable VillageFolkEntity leader, boolean caretaker) {
        Weighing w = new Weighing(level, v, snap, leader, caretaker);
        while (w.step()) { }
        return w.result();
    }

    /**
     * [lag90] A leader's moves being weighed, one a step ({@link #choose}: all of them at once). A town of two hundred has a hundred moves
     * to think over, twenty milliseconds each on the town's copy: all in the one tick, they stopped the server two seconds every
     * council's day. The council takes them a move at a time instead (Treasurer.think). The copy it weighs them on is taken once,
     * at the start, so it comes to the same answer either way.
     */
    static final class Weighing {
        private static final int WEEKS = 6, RUNS = 3;
        private final UUID id;
        private final TownModel.Snapshot snap;
        private final boolean caretaker, generous, easy;
        private final long seed;
        private final int partyTax;
        @Nullable private final int[] values;
        private int[] ethos;
        private double wTreasury = 1.0, wApproval = 1.0, scale;
        private boolean short_, angry;
        private TownModel.Forecast base;
        private List<Map<String, Integer>> moves;
        private int at;
        @Nullable private Choice best;

        Weighing(ServerLevel level, Villages.Village v, TownModel.Snapshot snap, @Nullable VillageFolkEntity leader, boolean caretaker) {
            this.id = v.id();
            this.snap = snap;
            this.caretaker = caretaker;
            this.seed = level.getDayTime() / 24000L * 13 + id.getLeastSignificantBits();
            this.values = leader == null ? null : Values.of(leader);
            this.partyTax = leader != null && Government.of(id) == Government.Form.DEMOCRACY ? Factions.partyOf(leader).tax : 0;
            this.generous = leader != null && leader.life().has(Social.Trait.GENEROUS);
            this.easy = leader != null && leader.life().has(Social.Trait.EASYGOING);
        }

        /** One more move weighed (the first step: how the town does if nothing is changed). False once there are none left. */
        boolean step() {
            if (base == null) {
                base = TownModel.forecast(snap, snap.now, WEEKS, RUNS, seed);
                ethos = PolicyLeanings.ethos(snap.now);
                // How this leader weighs things: a frugal mind the treasury, a populist the approval.
                if (values != null) {
                    wTreasury += values[TownModel.V_WEALTH] / 100.0 + values[TownModel.V_TRADITION] / 200.0;
                    wApproval += values[TownModel.V_LEISURE] / 100.0 + values[TownModel.V_HOMES] / 200.0;
                }
                short_ = base.avg("balance") < 0 && base.end("treasury") < snap.treasury;
                angry = snap.unrest >= TaxUnrest.GRUMBLE;
                scale = Math.max(10, Math.abs(base.avg("revenue")));
                moves = caretaker && !short_ && !angry ? List.of() : candidates(id, snap, caretaker);
                return !moves.isEmpty();
            }
            if (at >= moves.size()) return false;
            weigh(moves.get(at++));
            return at < moves.size();
        }

        private void weigh(Map<String, Integer> move) {
            TownModel.Knobs k = knobsWith(snap.now, move);
            if (Policies.v(id, "balanced") == 1) {
                TownModel.Forecast f0 = TownModel.forecast(snap, k, WEEKS, 1, seed);
                if (f0.avg("balance") < 0 && f0.end("treasury") < base.end("treasury")) return;
            }
            TownModel.Forecast f = TownModel.forecast(snap, k, WEEKS, RUNS, seed);
            double dT = (f.end("treasury") - f.end("debt")) - (base.end("treasury") - base.end("debt"));
            double dA = f.end("approval") - base.end("approval");
            double dC = f.end("contentment") - base.end("contentment");
            double dU = f.end("unrest") - base.end("unrest");
            double dP = f.end("pop") - base.end("pop");
            double score = wTreasury * dT / scale * (short_ ? 12 : 5) + wApproval * dA * 0.6 + dC * 0.4 - dU * (angry ? 0.5 : 0.2) + dP * 1.5;
            if (!caretaker) score += PolicyLeanings.leaderWants(ethos, values, partyTax, generous, easy, k, snap.now) * 0.5;
            score -= 1.0;                                                          // the bother of a change
            if (best == null || score > best.score()) {
                best = new Choice(move, score, dT / WEEKS, dA, describe(move) + String.format(Locale.ROOT, ": the treasury %+.0f a week, approval %+.0f, contentment %+.0f",
                    dT / WEEKS, dA, dC));
            }
        }

        /** The best of them, or null if nothing beats standing still. */
        @Nullable
        Choice result() {
            return best != null && best.score() > (caretaker ? 0.5 : 1.5) ? best : null;
        }
    }

    /** The moves a leader considers: each lab lever (and a few of the town's own) a step either way, one at a time. */
    static List<Map<String, Integer>> candidates(UUID village, TownModel.Snapshot snap, boolean caretaker) {
        List<Map<String, Integer>> out = new ArrayList<>();
        String[] ids = caretaker
            ? new String[]{ "festival", "oldage", "startup", "homestead", "subsidy", "housing", "tax.sales", "licence", "tax.land", "income.flat", "minwage", "meals" }
            : new String[]{ "tax.sales", "tax.land", "tax.luxury", "licence", "tariff", "newfirms", "startup", "homestead", "oldage", "meals", "festival",
                "holidays", "hours", "code", "housing", "rentcap", "apprentices", "marketdays", "reserve", "minwage", "income.flat", "breadcap", "tradedeal",
                "harbour", "baths", "wall", "embargo" };
        List<String> all = new ArrayList<>(List.of(ids));
        for (Lever l : LEVERS.values()) {                                      // [glue5] the departments, the policies, the war's purse
            if (l.group == Group.SERVICES && (!caretaker || l.kind != Kind.TOGGLE)) all.add(l.id);
            if (l.id.startsWith("war.") && !caretaker) all.add(l.id);
        }
        for (String id : all) {
            Lever l = LEVERS.get(id);
            if (l == null || l.why(village) != null) continue;
            int now = snap.now.values.getOrDefault(id, l.dflt);
            int stepBig = switch (id) {
                case "festival", "startup", "reserve" -> 10;
                case "homestead" -> 4;
                case "breadcap" -> now == 0 ? 85 : 0;
                case "rentcap" -> 10;
                default -> l.step;
            };
            for (int dir : new int[]{ -1, 1 }) {
                int to = id.equals("breadcap") ? (now == 0 ? 85 : 0) : l.clamp(now + dir * stepBig);
                if (to == now) continue;
                if (id.equals("breadcap") && dir < 0) continue;
                Map<String, Integer> m = new LinkedHashMap<>();
                m.put(id, to);
                out.add(m);
            }
        }
        return out;
    }

    // ================================================================== the round

    /** Every five seconds, a beat after the taxes: each town's policies' morning, and the treasurer's week. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        int tick = event.getServer().getTickCount();
        com.jrpetty.mcassistant.Guard.run("the council's thinking", () -> Treasurer.think(event.getServer(), tick));   // [lag90]
        if (tick % CivicLand.EVERY != 83) return;
        com.jrpetty.mcassistant.Guard.run("the policies", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Villages.Village v : Villages.every()) {
                    if (!v.dim().equals(level.dimension()) || !Arrived.at(level, v.centre()) || Villages.headcount(v.id()) < 1) continue;
                    tick(level, v);
                }
            }
        });
    }

    static void tick(ServerLevel level, Villages.Village v) {
        long day = level.getDayTime() / 24000L, t = level.getDayTime() % 24000L;
        if (t < 1200) return;                                                   // after the payday and the morning's books
        if (!CivicLand.known(v.id()) || !CivicLand.town(v.id()).contains("lab")) {
            // Nothing set in the lab: only the treasurer's books (in a live world), nothing paid or charged.
            if (CivicLand.live()) Treasurer.morning(level, v, day);
            return;
        }
        Policies.morning(level, v, day);
        if (CivicLand.live()) Treasurer.morning(level, v, day);
    }

    public static void resetForTests() {
        KNOBS.clear();
        CHANGED.clear();
        Treasurer.forgetThinking();
    }
}
