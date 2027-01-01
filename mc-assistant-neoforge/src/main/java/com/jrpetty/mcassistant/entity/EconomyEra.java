package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [eras] How a town's economy grows up, in the order real ones did: nobody founds a town with a market in it.
 *
 * <ul>
 * <li><b>The commons</b> ({@link Stage#COMMONS}), from the founding until the larder and the woodpile run ahead of the
 *     mouths: no coin at all. Everything made goes into the town's stores; every folk works its trade for the town and
 *     takes its food, tools and makings out of the stores by need (the founders' commons: MarketMaker, TownWork); the
 *     town builds its houses and works out of the same stores. No wages, no rent, no taxes, no stalls, no shops.</li>
 * <li><b>Barter</b> ({@link Stage#BARTER}), once the stores hold days of food a head and timber to spare, mornings in a
 *     row (the timber and stone judged over the last few mornings, with what the folk carry and the builders have drawn:
 *     {@link #spare}), and the folk have taken to separate trades: each producer keeps a share of what it makes as its own, and folk
 *     swap goods with one another at what they are worth (Barter: the worth list, BaseWorth by way of Prices), the
 *     market day a barter fair. Still no coin: a swap needs two folk who each want what the other has, and the misses
 *     are counted, because that is what money is for.</li>
 * <li><b>Coin</b> ({@link Stage#COIN}), the market switch: [econ7-mint] the council has funded a coin press, its minter
 *     has struck the stores' gold into the mint's sealed reserve (fifty coins to the bar) until there is enough to go
 *     round, and the town has the folk and the trades to need it (TownMint). On Coin Day the reserve goes out: every folk
 *     a purse for its share of the commons, the treasury the rest, and wages, shops and stalls, the market, rent, taxes,
 *     fees and commissions for coin all come on. A market town's day is on the board.</li>
 * <li><b>Capital</b> ({@link Stage#CAPITAL}), once a bank stands and coin has gone round a week: loans and mortgages,
 *     shares and the bourse, insurance, landlords, firms with hands of their own, the full fiscal tools.</li>
 * </ul>
 *
 * <p><b>The route.</b> At the switch a town of a certain mind does not take up markets at all ({@link Route#COLLECTIVE}):
 * a planned state, a commune, an egalitarian town that keeps its stores in common and its plan on the hall door
 * (Collective): rations by need and work points in place of wages, the council's targets for each trade, housing by
 * allotment, coin struck only for the treasury's dealings with other towns. Its mind, its government and its governing
 * parties keep weighing it: a collective can vote itself markets, a market town can collectivise (a planned state or a
 * commune taking power does it at once).
 *
 * <p><b>One gate.</b> Every system that uses coin asks here ({@link #coin}, {@link #market}, {@link #capital},
 * {@link #inKind}) and stands down, or works in kind, before its stage: nothing pays, charges or spawns coin in a town
 * that has none. Kept in the town's notes, so a restart keeps every town's stage and the day it came to it.
 *
 * <p><b>Old saves.</b> A town first looked at with coin about it already (a treasury opened, its market opened) is put
 * straight into coin, or capital if its bank stands, on the market route unless its government is a planned state or a
 * commune; nothing in it changes. A new town starts in the commons. The tests' plain towns (as the market's: nothing
 * changes unless a test asks) are in capital unless a test sets their stage.
 */
public final class EconomyEra {

    private EconomyEra() {}

    /** Where a town's economy has come to. */
    public enum Stage {
        COMMONS("the commons", "Commons", "everything shared out of the town's stores, by need; no coin"),
        BARTER("barter", "Barter", "folk keep a share of their work and swap it, goods for goods; still no coin"),
        COIN("coin", "Coin", "struck coin: wages, shops and stalls, the market, rent and taxes"),
        CAPITAL("capital", "Capital", "the bank's lending, shares and the bourse, insurance, landlords and firms with hands");

        public final String words, cap, what;

        Stage(String words, String cap, String what) {
            this.words = words;
            this.cap = cap;
            this.what = what;
        }

        @Nullable
        public static Stage named(@Nullable String s) {
            if (s == null || s.isEmpty()) return null;
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
        }
    }

    /** Which way a town took at the market switch. */
    public enum Route {
        MARKET("the market", "Market", "prices, wages and private trade"),
        COLLECTIVE("the collective", "Collective", "the stores held in common, rations and work points, the council's plan");

        public final String words, cap, what;

        Route(String words, String cap, String what) {
            this.words = words;
            this.cap = cap;
            this.what = what;
        }

        @Nullable
        public static Route named(@Nullable String s) {
            if (s == null || s.isEmpty()) return null;
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
        }
    }

    // ------------------------------------------------------------------ the thresholds

    /** Food a head eats in a day, near enough (three meals), for the surplus's days. */
    public static final int FOOD_A_DAY = 3;
    /** Days of food a head the town must hold (its stores and what its folk carry over their own two days), mornings in a
     *  row, for barter. [econ7] Three: at five a growing town never got there, every new mouth it drew raising the bar
     *  (a soak's town of a hundred held two days in its stores and four more in its packs on day eleven). */
    public static final int SURPLUS_DAYS = 3;
    /** [econ7] What a folk carries that is its own: two days' food. Over that, the town's surplus. */
    static final int PACK_KEEP = 2 * FOOD_A_DAY;
    /** Timber to spare: so many logs, and so many more a head. */
    public static final int TIMBER_BASE = 24, TIMBER_A_HEAD = 2;
    /** Trades taken up (specialised) for barter, and for coin. */
    public static final int BARTER_TRADES = 3, COIN_TRADES = 5;
    /** The fewest folk for barter, and for coin. */
    public static final int BARTER_FOLK = 4, COIN_FOLK = 10;
    /** Mornings in a row the surplus must hold before the town takes to swapping. */
    public static final int STEADY_MORNINGS = 3;
    /** Days of barter before coin, and of coin before capital. */
    public static final int BARTER_DAYS = 3, COIN_DAYS = 7;

    // ------------------------------------------------------------------ the notes

    static final String STAGE = "era.stage", ROUTE = "era.route", ON = "era.on.", HOW = "era.how", STEADY = "era.steady",
        STRUCK = "era.struck", FIRST = "era.first", NEWS = "era.news", LEAN = "era.lean", MATS = "era.mats";

    /** The stage and route as last read, by town (the notes are the record; these are only quick). */
    private static final Map<UUID, Stage> STAGES = new ConcurrentHashMap<>();
    private static final Map<UUID, Route> ROUTES = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------ is it live

    private static volatile boolean liveForTests;
    /** The tests' plain towns: no eras unless a test asks (as MarketMaker's). A world being played is never plain. */
    private static volatile boolean plain;

    /** Are eras at work: in a world being played, or in a test of them. */
    public static boolean enabled() {
        return liveForTests || !plain;
    }

    public static void liveForTests(boolean on) {
        liveForTests = on;
        STAGES.clear();
        ROUTES.clear();
    }

    public static void resetForTests() {
        GOLD_ASKED.clear();
        plain = !com.jrpetty.mcassistant.SessionReset.opening();
        liveForTests = false;
        STAGES.clear();
        ROUTES.clear();
        Barter.resetForTests();
        Collective.resetForTests();
        CoinPress.resetForTests();
        TownMint.resetForTests();
    }

    /** Does this town keep a stage of its own (eras at work, or a test set it)? A plain test town does not. */
    public static boolean tracked(@Nullable UUID village) {
        if (village == null) return false;
        if (STAGES.containsKey(village)) return true;
        if (Stage.named(Ledger.note(village, STAGE)) != null) return true;
        return enabled();
    }

    // ------------------------------------------------------------------ the stage

    /** Where the town's economy is. A town with no stage of its own (a plain test town; no town) is in capital. */
    public static Stage stage(@Nullable UUID village) {
        if (village == null) return Stage.CAPITAL;
        Stage s = STAGES.get(village);
        if (s != null) return s;
        s = Stage.named(Ledger.note(village, STAGE));
        if (s == null) {
            if (!enabled()) return Stage.CAPITAL;
            s = firstLook(village);
        }
        STAGES.put(village, s);
        return s;
    }

    /** The route it took at the switch: MARKET until it takes one (and for a town with no stage of its own). */
    public static Route route(@Nullable UUID village) {
        if (village == null) return Route.MARKET;
        Route r = ROUTES.get(village);
        if (r != null) return r;
        stage(village);                                         // a first look sets the route with the stage
        r = Route.named(Ledger.note(village, ROUTE));
        if (r == null) r = Route.MARKET;
        ROUTES.put(village, r);
        return r;
    }

    /** Coin exists in the town: the press has struck it (a collective's, the treasury's alone). */
    public static boolean coin(@Nullable UUID village) {
        return stage(village).ordinal() >= Stage.COIN.ordinal();
    }

    /** No coin at all: the commons or barter. */
    public static boolean moneyless(@Nullable UUID village) {
        return !coin(village);
    }

    /** The market is on: coin, on the market route. Wages, shops and stalls, rent, taxes, fees, commissions for coin. */
    public static boolean market(@Nullable UUID village) {
        return coin(village) && route(village) == Route.MARKET;
    }

    /** Capital is on: the bank's lending, mortgages, shares, the bourse, insurance, landlords, firms with hands. */
    public static boolean capital(@Nullable UUID village) {
        return stage(village) == Stage.CAPITAL && route(village) == Route.MARKET;
    }

    /** The town keeps its economy in common past the switch. */
    public static boolean collective(@Nullable UUID village) {
        return coin(village) && route(village) == Route.COLLECTIVE;
    }

    /** Barter is the town's way: folk keep a share and swap. */
    public static boolean barter(@Nullable UUID village) {
        return stage(village) == Stage.BARTER;
    }

    /** The commons: nothing kept, nothing swapped, everything the town's. */
    public static boolean commons(@Nullable UUID village) {
        return stage(village) == Stage.COMMONS;
    }

    /** Is what the town pays its services, its army, its relief, paid in kind out of the stores (no coin, or a plan)? */
    public static boolean inKind(@Nullable UUID village) {
        return !market(village);
    }

    /** Do the town's folk carry coin of their own (wages paid in it)? */
    public static boolean purses(@Nullable UUID village) {
        return market(village);
    }

    /**
     * No coin out of nothing for the town's output (Market.takings): never in a town with no coin or keeping its stores in
     * common, nor in one that came by its coin at its press; an old save's town keeps the old way until its market opens.
     */
    public static boolean noTakings(@Nullable UUID village) {
        if (!tracked(village)) return false;
        if (!coin(village) || collective(village)) return true;
        return !how(village).equals("converted");
    }

    /**
     * A folk's share of the common stores, coins' worth (Wealth.tier): where there is no coin, or the stores are held in
     * common, a folk is as well off as the stores it draws on; nothing where wealth is coin and goods of one's own.
     */
    public static int fairShare(@Nullable UUID village) {
        if (village == null || !tracked(village) || !inKind(village)) return 0;
        String n = Ledger.note(village, "worth.stores");
        int stores;
        try { stores = n == null || n.isEmpty() ? 0 : Integer.parseInt(n); } catch (NumberFormatException e) { stores = 0; }
        return Math.min(120, stores / Math.max(1, Villages.headcount(village)));
    }

    /** Goods a town must have to spare, by worth, for each coin a market town would want put by (means). */
    static final int MEANS_IN_GOODS = 2;
    /** The stores' worth a town keeps back a head before it counts any of it as to spare. */
    static final int RESERVE_A_HEAD = 20;

    /** The stores' worth (as counted each morning, Economy.countWorth) over a reserve a head: what it has to spare. */
    public static int storesSpare(UUID village) {
        String n = Ledger.note(village, "worth.stores");
        int stores;
        try { stores = n == null || n.isEmpty() ? 0 : Integer.parseInt(n); } catch (NumberFormatException e) { stores = 0; }
        return Math.max(0, stores - RESERVE_A_HEAD * Math.max(1, Villages.headcount(village)));
    }

    /**
     * Can the town meet something a market town pays for in coin put by (a sports ground's threshold, say): the treasury's
     * coin where coin is its measure; in the commons, barter and on the collective road (whose coin is for trade abroad),
     * the goods its stores have to spare, at {@link #MEANS_IN_GOODS} worth for each coin. An untracked town: its coin.
     */
    public static boolean means(@Nullable UUID village, int coins) {
        if (village == null) return false;
        if (!tracked(village) || market(village)) return Ledger.coins(village) >= coins;
        return storesSpare(village) >= coins * MEANS_IN_GOODS;
    }

    /** The same, in words: "40 coins put by", or "goods to spare worth 80" where the measure is goods. */
    public static String meansWords(@Nullable UUID village, int coins) {
        if (village == null || !tracked(village) || market(village)) return coins + " coins put by";
        return "goods to spare worth " + coins * MEANS_IN_GOODS + (collective(village) ? " in the common stores" : " in its stores");
    }

    /**
     * The town's means as so many coins: the treasury where coin is its measure, else its stores' goods to spare at
     * {@link #MEANS_IN_GOODS} worth a coin, so a town in the commons, barter or the plan is not reckoned poor for having no coin.
     */
    public static int meansCoins(@Nullable UUID village) {
        if (village == null) return 0;
        if (!tracked(village) || market(village)) return Ledger.coins(village);
        return storesSpare(village) / MEANS_IN_GOODS;
    }

    /** "coin" where coin is the town's measure, "goods" where it is not. */
    public static String spareWord(@Nullable UUID village) {
        return village == null || !tracked(village) || market(village) ? "coin" : "goods";
    }

    /** The day the town came to this stage (or took its route, for {@code null}), or -1. */
    public static long on(UUID village, @Nullable Stage s) {
        String n = Ledger.note(village, ON + (s == null ? "route" : s.name()));
        if (n == null || n.isEmpty()) return -1;
        try { return Long.parseLong(n); } catch (NumberFormatException e) { return -1; }
    }

    /** How the town came by its stage: "founded" (a new town), "converted" (an old save), "test". */
    public static String how(UUID village) {
        String h = Ledger.note(village, HOW);
        return h == null ? "" : h;
    }

    /** The day it became a market town (struck coin on the market route), or -1. */
    public static long marketTownSince(UUID village) {
        if (!market(village)) return -1;
        long route = on(village, null), coin = on(village, Stage.COIN);
        return Math.max(route, coin);
    }

    // ------------------------------------------------------------------ setting it

    /** A new town is founded: the commons, from today (only where eras are at work; a plain test town keeps capital). */
    public static void founded(UUID village, long day) {
        if (!enabled() || Stage.named(Ledger.note(village, STAGE)) != null) return;
        write(village, Stage.COMMONS, null, day, "founded");
        for (Stage s : Stage.values()) if (s != Stage.COMMONS) Ledger.forget(village, ON + s.name());
        Ledger.forget(village, ON + "route");
    }

    /** The first look at a town with no stage: coin about it already (an old save) is coin, else the commons. */
    private static Stage firstLook(UUID village) {
        long day = today();
        boolean coined = Ledger.hasTreasury(village) || Ledger.coins(village) > 0 || MarketMaker.openedDay(village) >= 0
            || Market.purses(village) > 0;
        if (!coined) {
            write(village, Stage.COMMONS, null, day, "founded");
            return Stage.COMMONS;
        }
        Stage s = Villages.builtStructure(village, "bank") != null ? Stage.CAPITAL : Stage.COIN;
        Route r = Collective.mindedAtConversion(village) ? Route.COLLECTIVE : Route.MARKET;
        if (r == Route.COLLECTIVE && s == Stage.CAPITAL) s = Stage.COIN;      // a collective's bank lends nothing: coin, as a town collectivising
        write(village, s, r, day, "converted");
        // Its eras' days unknown: the books begin today, and say so (the board reads "before the books").
        for (Stage t : Stage.values()) if (t.ordinal() <= s.ordinal()) Ledger.note(village, ON + t.name(), "-2");
        Ledger.note(village, ON + "route", "-2");
        com.mojang.logging.LogUtils.getLogger().info("[eras] {} had coin before the eras were kept: {} on the {} route, from today",
            Villages.name(village), s.cap, r.cap);
        return s;
    }

    private static void write(UUID village, Stage s, @Nullable Route r, long day, @Nullable String how) {
        Ledger.note(village, STAGE, s.name());
        if (on(village, s) == -1) Ledger.note(village, ON + s.name(), Long.toString(day));
        if (r != null) {
            Ledger.note(village, ROUTE, r.name());
            Ledger.note(village, ON + "route", Long.toString(day));
            ROUTES.put(village, r);
        }
        if (how != null) Ledger.note(village, HOW, how);
        STAGES.put(village, s);
    }

    /** The town's road turned (Collective.turn: a vote, a new government), its stage as given: written, the turn's own words told there. */
    static void turnRoute(UUID village, Stage s, Route r, long day) {
        write(village, s, r, day, null);
    }

    /** Tests: the town set to this stage (and route, or null to keep it), today; the stage's own changes not run. */
    public static void setForTests(UUID village, Stage s, @Nullable Route r) {
        STAGES.remove(village);
        ROUTES.remove(village);
        long day = today();
        for (Stage t : Stage.values()) {
            if (t.ordinal() > s.ordinal()) Ledger.forget(village, ON + t.name());
            else if (on(village, t) == -1) Ledger.note(village, ON + t.name(), Long.toString(day));
        }
        Ledger.forget(village, STEADY);
        Ledger.forget(village, MATS);
        write(village, s, r == null ? (coinStage(s) ? Route.MARKET : null) : r, day, "test");
        if (!coinStage(s)) {
            Ledger.forget(village, ROUTE);
            ROUTES.remove(village);
        }
    }

    /** Tests: the town's era forgotten altogether (a town of an old save, before its first look). */
    public static void forgetForTests(UUID village) {
        for (String k : List.of(STAGE, ROUTE, HOW, STEADY, STRUCK, FIRST, NEWS, LEAN, MATS)) Ledger.forget(village, k);
        TownMint.forgetForTests(village);
        for (Stage t : Stage.values()) Ledger.forget(village, ON + t.name());
        Ledger.forget(village, ON + "route");
        STAGES.remove(village);
        ROUTES.remove(village);
    }

    private static boolean coinStage(Stage s) {
        return s.ordinal() >= Stage.COIN.ordinal();
    }

    static long today() {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return server == null ? 0 : server.overworld().getDayTime() / 24000L;
    }

    // ------------------------------------------------------------------ the morning

    /**
     * The morning (Market.tick, first of the money's business, so the rest of it reads today's stage): the surplus
     * counted, the next stage come to if the town is ready for it, the route weighed, and the stage's own day (the
     * swaps, the plan).
     */
    public static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (!tracked(id) || TownLod.away(id)) return;
        Stage s = stage(id);
        int steady = steady(id);
        boolean surplus = surplus(level, v, day);
        steady = surplus ? steady + 1 : 0;
        Ledger.note(id, STEADY, Integer.toString(steady));
        switch (s) {
            case COMMONS -> {
                if (barterReady(level, v)) advance(level, v, Stage.BARTER, null, day);
            }
            case BARTER -> TownMint.barterMorning(level, v, day);        // [econ7-mint] the press funded, the reserve struck, Coin Day
            case COIN -> {
                TownMint.coinMorning(level, v, day);
                if (route(id) == Route.MARKET && capitalReady(id, day)) advance(level, v, Stage.CAPITAL, null, day);
            }
            case CAPITAL -> TownMint.coinMorning(level, v, day);
        }
        if (coin(id)) Collective.weigh(level, v, day);
        if (barter(id)) Barter.morning(level, v, day);
        if (collective(id)) Collective.morning(level, v, day);
    }

    /** The town comes to a new stage (and route): set, told, remarked on. */
    static void advance(ServerLevel level, Villages.Village v, Stage to, @Nullable Route route, long day) {
        UUID id = v.id();
        Stage was = stage(id);
        if (to == was && (route == null || route == route(id))) return;
        write(id, to, route, day, null);
        String name = Villages.name(id);
        String line = switch (to) {
            case COMMONS -> name + " went back to the commons";
            case BARTER -> name + " took to barter: the stores ran ahead of the mouths, and folk began keeping a share of their work "
                + "and swapping it, goods for goods";
            case COIN -> route(id) == Route.COLLECTIVE
                ? name + " let its first coin out of the mint's reserve, and kept it in the treasury for trade with other towns: at home it keeps its stores in common"
                : name + " became a market town on Coin Day: the mint's reserve went out, and wages, shops and the market came on";
            case CAPITAL -> name + " came to capital: its bank lends, its firms take on hands, shares change hands";
        };
        Villages.tell(id, day, line);
        Market.assemblyNews(id, "Hear this: " + capital(line) + ".");
        Ledger.note(id, NEWS, day + "|" + to.name() + "|" + line);
        com.mojang.logging.LogUtils.getLogger().info("[eras] {} on day {}: {} -> {} ({})", name, day + 1, was.cap, to.cap, route(id).cap);
    }

    // ------------------------------------------------------------------ what each stage wants

    static int steady(UUID village) {
        String n = Ledger.note(village, STEADY);
        try { return n == null || n.isEmpty() ? 0 : Integer.parseInt(n); } catch (NumberFormatException e) { return 0; }
    }

    /** Days of food a head in the stores (steadied: a morning that missed the storehouse is not a famine), and in the
     *  folk's packs over their own two days [econ7]: the founders' commons is everybody's, carried or stored. */
    public static int foodDays(ServerLevel level, Villages.Village v, long day) {
        int head = Math.max(1, Villages.headcount(v.id()));
        int food = Villages.steadyStock(level, v, Villages.Task.FOOD, day);
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a instanceof VillageFolkEntity f && !f.isBaby()) food += Math.max(0, f.countFood() - PACK_KEEP);
        }
        return food / (head * FOOD_A_DAY);
    }

    /** [econ7] The heads the materials' surplus is reckoned for, at most: what a growing town fells and quarries goes into its
     *  houses as fast as it comes in, and a woodpile and a heap (three dozen logs' worth) are its surplus. Two logs a head
     *  kept a soak's town of sixty out of barter with a thousand food in store, and at fifty it sat at 23 of 84, building
     *  every day. */
    static final int TIMBER_HEADS = 6;

    /** [econ7] Stone blocks to a log's worth of building, for the materials to spare. (Planks the same: four to a log.) */
    static final int STONE_A_LOG = 4;
    /** [barter] Logs' worth of timber and stone a folk carries that is its own working stock (half a stack of cobble for its
     *  footing, a few logs), not the town's to spare. What a builder has drawn for the building it is stocking is not its own:
     *  that is the town's, earmarked, and counts in full. */
    static final int CARRIED_KEPT = 8;
    /** [barter] Mornings the materials to spare are judged over: this morning and the three before it. */
    public static final int MATERIAL_MORNINGS = 4;

    /**
     * [barter] The town's timber and stone to spare, as judged for barter: what a count found this morning (in the stores,
     * in the folk's packs over their own working stock, and drawn by the builders for the buildings they are stocking), the
     * mean of the counts over the last {@link #MATERIAL_MORNINGS} mornings, the judged figure (the better of the two), and
     * what the surplus wants. All logs' worth.
     */
    public record Spare(int stores, int carried, int builders, int mean, int mornings, int need) {
        public int now() {
            return stores + carried + builders;
        }

        /** What barter is judged on: the mean of the last mornings, or this morning's count if it is better. */
        public int judged() {
            return Math.max(now(), mean);
        }
    }

    /**
     * Logs in the stores, and the timber the surplus wants. [econ7] Counted as building materials to spare: the stores' logs,
     * their stone at four blocks to a log, and the logs folk carry over a stack's quarter each. A town building its houses of
     * the timber it fells and the stone it quarries has materials to spare as much as one with logs piled up.
     * [barter] Judged over the last four mornings (Spare.judged), with the stone and planks folk carry and what the builders
     * have drawn for their buildings counted with the stores'.
     */
    public static int[] timber(ServerLevel level, Villages.Village v) {
        Spare s = spare(level, v);
        return new int[]{ s.judged(), s.need() };
    }

    /** [barter] The materials to spare now, judged with the mornings already counted (nothing written). */
    public static Spare spare(ServerLevel level, Villages.Village v) {
        return spare(level, v, level.getDayTime() / 24000L, false);
    }

    /**
     * [barter] The materials to spare on this day. {@code record}: the morning's count, kept with the mornings before it.
     *
     * <p>Judged on one morning's count alone, a growing town's "timber and stone to spare" swung from nothing to more than
     * twice its want and back from one morning to the next (0, 81, 35, 62, 68, 16, 19, 0, 27, 167 in a soak's town of sixty to
     * ninety), as the builders drew the stores down to stock their houses and the crafts and the charcoal burners took the
     * logs, and the town sat in the commons on its twentieth day with ten days' food a head in store: three mornings in a row
     * never all fell on a full woodpile. Its folk had the stone in their packs all the while (seven hundred to two thousand
     * cobblestone carried, uncounted), and its builders the timber they had drawn.
     */
    static Spare spare(ServerLevel level, Villages.Village v, long day, boolean record) {
        UUID id = v.id();
        int head = Math.max(1, Math.min(TIMBER_HEADS, Villages.headcount(id)));
        int logs = Villages.stock(level, v.centre(), Villages.Task.LOGS, Villages.storesRadius(id));
        int stone = Market.stock(level, id, s -> s.is(Items.COBBLESTONE) || s.is(Items.STONE) || s.is(Items.COBBLED_DEEPSLATE));
        int carried = 0, builders = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            int loose = 0, held = 0;                                    // quarters of a log
            for (net.minecraft.world.item.ItemStack st : f.getInventoryItems()) {
                int q = quarters(st);
                if (q == 0) continue;
                if (f.buildCargo(st)) held += q * st.getCount();
                else loose += q * st.getCount();
            }
            for (net.minecraft.world.entity.EquipmentSlot slot : new net.minecraft.world.entity.EquipmentSlot[]{
                    net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.entity.EquipmentSlot.OFFHAND }) {
                net.minecraft.world.item.ItemStack st = f.getItemBySlot(slot);
                int q = quarters(st);
                if (q > 0) loose += q * st.getCount();
            }
            carried += Math.max(0, loose / STONE_A_LOG - CARRIED_KEPT);
            builders += held / STONE_A_LOG;
        }
        int stores = logs + stone / STONE_A_LOG;
        int now = stores + carried + builders;
        List<long[]> w = materialMornings(id);
        w.removeIf(e -> e[0] >= day || e[0] <= day - MATERIAL_MORNINGS);
        w.add(new long[]{ day, now });
        if (record) {
            StringBuilder b = new StringBuilder();
            for (long[] e : w) b.append(b.length() == 0 ? "" : ";").append(e[0]).append(':').append(e[1]);
            Ledger.note(id, MATS, b.toString());
        }
        long sum = 0;
        for (long[] e : w) sum += e[1];
        return new Spare(stores, carried, builders, (int) (sum / w.size()), w.size(), TIMBER_BASE + TIMBER_A_HEAD * head);
    }

    /** [barter] A stack's worth as building material, in quarters of a log: a log four, a plank or a block of stone one. */
    static int quarters(net.minecraft.world.item.ItemStack s) {
        if (s.isEmpty()) return 0;
        if (s.is(net.minecraft.tags.ItemTags.LOGS)) return 4;
        if (s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(Items.COBBLESTONE) || s.is(Items.STONE) || s.is(Items.COBBLED_DEEPSLATE)) return 1;
        return 0;
    }

    /** [barter] The mornings' counts of materials to spare as kept, by day ({day, logs' worth}), oldest first. */
    static List<long[]> materialMornings(UUID village) {
        List<long[]> out = new ArrayList<>();
        String n = Ledger.note(village, MATS);
        if (n == null || n.isEmpty()) return out;
        for (String part : n.split(";")) {
            String[] kv = part.split(":");
            if (kv.length != 2) continue;
            try { out.add(new long[]{ Long.parseLong(kv[0].trim()), Long.parseLong(kv[1].trim()) }); } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    /** The trades its grown folk have taken up (none, the carriers and the storekeepers left out). */
    public static Set<AssistantEntity.StationTask> trades(UUID village) {
        Set<AssistantEntity.StationTask> out = EnumSet.noneOf(AssistantEntity.StationTask.class);
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            AssistantEntity.StationTask t = f.stationTask();
            if (t == AssistantEntity.StationTask.NONE || t == AssistantEntity.StationTask.HAUL || t == AssistantEntity.StationTask.STORE) continue;
            out.add(t);
        }
        return out;
    }

    /** Is there food and timber to spare this morning? [barter] The timber and stone judged over the last mornings (Spare),
     *  this morning's count kept with them while the town is in the commons. */
    static boolean surplus(ServerLevel level, Villages.Village v, long day) {
        boolean commons = commons(v.id());
        Spare t = spare(level, v, day, commons);
        int food = foodDays(level, v, day);
        boolean yes = food >= SURPLUS_DAYS && t.judged() >= t.need();
        if (commons) com.mojang.logging.LogUtils.getLogger().info("[eras] {} morning {}: timber and stone {} (stores {}, packs {}, builders {}), "
            + "{} over {} mornings, judged {} of {}; food {} of {} days a head: {}", Villages.name(v.id()), day + 1, t.now(), t.stores(),
            t.carried(), t.builders(), t.mean(), t.mornings(), t.judged(), t.need(), food, SURPLUS_DAYS, yes ? "a surplus" : "no surplus");
        return yes;
    }

    /**
     * [barter] Why the commons has or has not come to barter, in a line (the board's and the economy screen's): the timber
     * and stone as judged, where it is (the stores, the folk's packs, the builders'), and what barter still waits on.
     */
    @Nullable
    public static String commonsLine(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v == null || !commons(village)) return null;
        long day = level.getDayTime() / 24000L;
        Spare t = spare(level, v, day, false);
        StringBuilder b = new StringBuilder("Timber and stone to spare, judged over the last " + MATERIAL_MORNINGS + " mornings, not one: "
            + t.judged() + " logs' worth of " + t.need() + " wanted (this morning " + t.now() + ": " + t.stores() + " in the stores, "
            + t.carried() + " in the folk's packs, " + t.builders() + " drawn by the builders for their buildings");
        if (t.mornings() > 1) b.append("; ").append(t.mean()).append(" a morning on average");
        b.append(").");
        List<String> waits = new ArrayList<>();
        for (Want w : next(level, village)) {
            if (w.done() || w.what().startsWith("mornings")) continue;
            waits.add(w.what() + " (" + Math.max(0, w.have()) + " of " + w.need() + (w.unit().isEmpty() ? "" : " " + w.unit()) + ")");
        }
        int steady = steady(village);
        if (!waits.isEmpty()) b.append(" Barter waits on ").append(String.join(", ", waits)).append('.');
        else if (steady < STEADY_MORNINGS) b.append(" A surplus ").append(steady).append(steady == 1 ? " morning" : " mornings")
            .append(" in a row: barter comes at ").append(STEADY_MORNINGS).append('.');
        return b.toString();
    }

    static boolean barterReady(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        return steady(id) >= STEADY_MORNINGS && Villages.headcount(id) >= BARTER_FOLK && trades(id).size() >= BARTER_TRADES;
    }

    /** Gold ingots in the stores, smelted and waiting for the press. */
    public static int gold(ServerLevel level, UUID village) {
        return Market.stock(level, village, s -> s.is(Items.GOLD_INGOT));
    }

    /**
     * [econ7] Gold the town's economy asks of its mine, ingots (0: none). [econ7-mint] A barter town wants the bars its
     * mint's reserve is short of its mark (TownMint.target), once it has a press funded or proposed; a market town the bars
     * its coin a head is short of the mint's lever; a collective a few for its treasury's dealings abroad; a town in the
     * commons none. Before this the mine dug gold only from the Iron Age, for the smith, and a barter town waited on its
     * bars for as long as it took a miner to meet a seam by chance: no gold was struck in sixteen days of a soak.
     */
    public static int goldWanted(@Nullable UUID village) {
        if (village == null || !tracked(village)) return 0;
        Stage s = stage(village);
        int per = Market.COINS_PER_GOLD;
        if (s == Stage.BARTER) {
            long shortBy = TownMint.target(village) - TownMint.reserve(village);
            return shortBy <= 0 ? 0 : (int) Math.min(24, (shortBy + per - 1) / per);
        }
        if (!coin(village)) return 0;
        int head = Math.max(1, Villages.headcount(village));
        long want = collective(village) ? (long) TownMint.COLLECTIVE_A_HEAD * head - Ledger.coins(village)
            : TownMint.measure(village, TownMint.level(village)) - TownMint.circulating(village);
        return want <= 0 ? 0 : (int) Math.min(24, (want + per - 1) / per + 1);
    }

    /** Is the town's economy asking for gold now (its mine sent for it, iron picks on the rack for it)? */
    public static boolean wantsGold(ServerLevel level, @Nullable UUID village) {
        if (village == null) return false;
        // [lag447] Asked for every stack of ore a smelter looks at, and each time every purse in the town was counted over (up to four tenths
        // of a second in a city): answered from ten seconds ago in a town past the first few streets, and from the same tick in any.
        long now = level.getGameTime(), keep = Villages.headcount(village) > 60 ? 200L : 1L;
        long[] said = GOLD_ASKED.get(village);
        if (said != null && now >= said[0] && now - said[0] < keep) return said[1] != 0;
        int want = goldWanted(village);
        boolean wants = want > 0 && gold(level, village) < want;
        GOLD_ASKED.put(village, new long[]{ now, wants ? 1 : 0 });
        return wants;
    }

    /** [lag447] When each town was last asked if it wants gold, and what it said. */
    private static final Map<UUID, long[]> GOLD_ASKED = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * [econ7-mint] Is the town ready for Coin Day but for its reserve: barter a while, and the folk and the trades to need
     * coin (the reserve's mark and its press are TownMint's to see).
     */
    static boolean launchReady(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        long since = on(id, Stage.BARTER);
        if (since >= 0 && day - since < BARTER_DAYS) return false;
        return Villages.headcount(id) >= COIN_FOLK && trades(id).size() >= COIN_TRADES;
    }

    static boolean capitalReady(UUID village, long day) {
        long since = on(village, Stage.COIN);
        if (since >= 0 && day - since < COIN_DAYS) return false;
        return Villages.builtStructure(village, "bank") != null;
    }

    /** Should the town want a bank among its extras yet (coin, on the market route)? A plain test town always. */
    public static boolean wantsBank(@Nullable UUID village) {
        return market(village);
    }

    // ------------------------------------------------------------------ the next stage's progress

    /** One thing the next stage wants: what it is, how far on, and whether it is done. */
    public record Want(String what, int have, int need, String unit) {
        public boolean done() {
            return have >= need;
        }

        /** A bar of five, filled as far as it has come. */
        public String bar() {
            int n = need <= 0 ? 5 : (int) Math.min(5, Math.floor(5.0 * Math.max(0, have) / need));
            return "■".repeat(n) + "□".repeat(5 - n);
        }

        public String line() {
            return what + " " + Math.min(have, Math.max(have, 0)) + "/" + need + (unit.isEmpty() ? "" : " " + unit);
        }
    }

    /** What the next stage wants, thing by thing (empty in capital, or a collective's: its own way). */
    public static List<Want> next(ServerLevel level, UUID village) {
        List<Want> out = new ArrayList<>();
        Villages.Village v = Villages.get(village);
        if (v == null) return out;
        long day = level.getDayTime() / 24000L;
        int head = Villages.headcount(village);
        switch (stage(village)) {
            case COMMONS -> {
                int[] t = timber(level, v);
                out.add(new Want("food in store", foodDays(level, v, day), SURPLUS_DAYS, "days a head"));
                out.add(new Want("timber and stone to spare", t[0], t[1], "logs' worth"));
                out.add(new Want("trades taken up", trades(village).size(), BARTER_TRADES, ""));
                out.add(new Want("folk", head, BARTER_FOLK, ""));
                out.add(new Want("mornings in a row with a surplus", steady(village), STEADY_MORNINGS, ""));
            }
            case BARTER -> {
                long since = on(village, Stage.BARTER);
                out.add(new Want("days of barter", since < 0 ? BARTER_DAYS : (int) Math.max(0, day - since), BARTER_DAYS, ""));
                boolean press = CoinPress.stands(level, village);
                out.add(new Want(press ? "the council's coin press" : "the council's coin press (5 cobblestone, a furnace, 3 planks, the smith's keep)", press ? 1 : 0, 1, ""));
                out.add(new Want("a minter at the press", TownMint.minterId(village) != null ? 1 : 0, 1, ""));
                out.add(new Want("the mint's reserve", (int) Math.min(Integer.MAX_VALUE, TownMint.reserve(village)), TownMint.target(village), "coins struck"));
                out.add(new Want("folk", head, COIN_FOLK, ""));
                out.add(new Want("trades taken up", trades(village).size(), COIN_TRADES, ""));
            }
            case COIN -> {
                if (route(village) == Route.MARKET) {
                    long since = on(village, Stage.COIN);
                    out.add(new Want("days of coin", since < 0 ? COIN_DAYS : (int) Math.max(0, day - since), COIN_DAYS, ""));
                    out.add(new Want("a bank standing", Villages.builtStructure(village, "bank") != null ? 1 : 0, 1, ""));
                }
            }
            case CAPITAL -> { }
        }
        return out;
    }

    /** What is locked at this stage, in words (the policy lab's and the treasury's lists). */
    public static List<String> locked(UUID village) {
        List<String> out = new ArrayList<>();
        if (!coin(village)) {
            out.add("wages (folk work for the stores and draw on them)");
            out.add("taxes, rent and fees");
            out.add("shops, stalls and the market for coin");
            out.add("the bank, loans, shares and insurance");
        } else if (collective(village)) {
            out.add("wages (work points and rations instead)");
            out.add("rent and the housing market (homes by allotment)");
            out.add("private firms and landlords");
            out.add("the bank's lending, shares and the bourse");
        } else if (!capital(village)) {
            out.add("the bank's lending and mortgages (a bank must stand)");
            out.add("shares, the bourse and insurance");
            out.add("landlords and firms with hands of their own");
        }
        return out;
    }

    // ------------------------------------------------------------------ the board, the books, the press

    /** The stage and route in a word or two: "Commons", "Barter", "Coin · Market", "Capital · Market", "Coin · Collective". */
    public static String label(UUID village) {
        Stage s = stage(village);
        return coinStage(s) ? s.cap + " · " + route(village).cap : s.cap;
    }

    /** The banner: the line the board puts first under its Economy heading. */
    public static String banner(UUID village) {
        String name = Villages.name(village);
        Stage s = stage(village);
        if (collective(village)) {
            long since = on(village, null);
            return name + " keeps its economy in common" + (since >= 0 ? " since day " + (since + 1) : "") + ": rations and work points, the plan on the hall door";
        }
        if (market(village)) {
            long since = marketTownSince(village);
            String when = since >= 0 ? " on day " + (since + 1) : since == -2 ? " before the books were kept" : "";
            return name + " became a market town" + when + (s == Stage.CAPITAL ? "; capital since " + dayWords(on(village, Stage.CAPITAL)) : "");
        }
        return s == Stage.BARTER ? "Barter, since " + dayWords(on(village, Stage.BARTER)) + ": folk swap what they make, goods for goods; no coin yet"
            : "The commons: everything shared out of the town's stores, by need; no coin";
    }

    private static String dayWords(long d) {
        return d >= 0 ? "day " + (d + 1) : d == -2 ? "before the books" : "today";
    }

    /** The days each stage was reached: "commons day 1, barter day 9, coin day 34". */
    public static String daysLine(UUID village) {
        List<String> out = new ArrayList<>();
        for (Stage s : Stage.values()) {
            long d = on(village, s);
            if (d == -1) continue;
            out.add(s.words + " " + dayWords(d));
        }
        return String.join(", ", out);
    }

    /**
     * The board's Economy section (VillageBoards.compose): a heading, the banner (in the era's colour), what the next
     * stage wants as bars, the days each stage was reached, and the stage's own line (the swaps, the plan, the coin).
     */
    public static List<String> board(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        if (!tracked(village)) return out;
        out.add("RH|Our economy: " + label(village));
        out.add((market(village) ? "RE|" : collective(village) ? "RC|" : "RQ|") + banner(village) + ".");
        List<Want> next = next(level, village);
        if (!next.isEmpty()) {
            Stage to = stage(village) == Stage.COIN ? Stage.CAPITAL : Stage.values()[Math.min(Stage.values().length - 1, stage(village).ordinal() + 1)];
            List<String> parts = new ArrayList<>();
            for (Want w : next) parts.add(w.bar() + " " + w.line());
            out.add("RN|To come to " + to.words + ": " + String.join("; ", parts) + ".");
        }
        String days = daysLine(village);
        if (!days.isEmpty()) out.add("RM|Reached: " + days + ".");
        String own = switch (stage(village)) {
            case COMMONS -> commonsLine(level, village);                  // [barter] what the surplus is judged on, and what it waits on
            case BARTER -> Barter.boardLine(village);
            case COIN, CAPITAL -> collective(village) ? Collective.boardLine(level, village) : CoinPress.boardLine(village);
        };
        if (own != null) out.add("RN|" + own);
        for (String m : TownMint.boardLines(level, village)) out.add("RN|" + m);   // [econ7-mint] the press, the minter, the reserve
        return out;
    }

    /** The books' part (Annals.snapshot "era"): the stage, the route, the banner, the bars, the days and what is locked. */
    public static CompoundTag snapshot(ServerLevel level, UUID village) {
        CompoundTag t = new CompoundTag();
        Stage s = stage(village);
        t.putUUID("village", village);
        t.putString("stage", s.name());
        t.putString("stage_words", s.cap);
        t.putString("route", coin(village) ? route(village).name() : "");
        t.putString("label", label(village));
        t.putString("banner", banner(village));
        t.putString("what", collective(village) ? Route.COLLECTIVE.what : s.what);
        t.putBoolean("tracked", tracked(village));
        t.putLong("market_since", marketTownSince(village));
        t.putString("days", daysLine(village));
        ListTag wants = new ListTag();
        for (Want w : next(level, village)) {
            CompoundTag x = new CompoundTag();
            x.putString("what", w.what());
            x.putInt("have", w.have());
            x.putInt("need", w.need());
            x.putString("unit", w.unit());
            wants.add(x);
        }
        t.put("next", wants);
        ListTag locked = new ListTag();
        for (String l : locked(village)) locked.add(net.minecraft.nbt.StringTag.valueOf(l));
        t.put("locked", locked);
        String own = switch (s) {
            case COMMONS -> nz(commonsLine(level, village));
            case BARTER -> nz(Barter.boardLine(village));
            case COIN, CAPITAL -> collective(village) ? nz(Collective.boardLine(level, village)) : nz(CoinPress.boardLine(village));
        };
        for (String m : TownMint.boardLines(level, village)) own = own.isEmpty() ? m : own + "  " + m;   // [econ7-mint]
        t.putString("own", own);
        t.putLong("mint_reserve", TownMint.reserve(village));
        t.putInt("mint_target", s == Stage.BARTER ? TownMint.target(village) : 0);
        t.putInt("lean", Collective.lean(village));
        return t;
    }

    private static String nz(@Nullable String s) {
        return s == null ? "" : s;
    }

    /** The gazette's economy column: the town's news of its economy yesterday, or null. */
    @Nullable
    public static String gazette(UUID village, long day) {
        if (!tracked(village)) return null;
        String n = Ledger.note(village, NEWS);
        List<String> lines = new ArrayList<>();
        if (n != null && !n.isEmpty()) {
            String[] p = n.split("\\|", 3);
            try {
                if (p.length == 3 && Long.parseLong(p[0]) >= day - 1) lines.add(capital(p[2]) + ".");
            } catch (NumberFormatException ignored) { }
        }
        String own = barter(village) ? Barter.gazette(village, day) : collective(village) ? Collective.gazette(village, day) : null;
        if (own != null) lines.add(own);
        if (lines.isEmpty()) return null;
        return "§lThe economy§r\n" + String.join("\n", lines);
    }

    /** Its subtitle's word for the board's top line: "Commons", "Barter", "Market town", "Collective". */
    public static String subtitle(UUID village) {
        if (!tracked(village)) return "";
        if (collective(village)) return "Collective";
        if (market(village)) return stage(village) == Stage.CAPITAL ? "Market town, capital" : "Market town";
        return stage(village).cap;
    }

    // ------------------------------------------------------------------ the folk

    /**
     * What the economy does to a folk's spirits (VillageFolkEntity.refreshMood): the first coin in its first days (a
     * merchant's heart lifts, the old ways' sinks a little); a good swap or a missed one; the plan's equal shares, by what
     * the folk values; rations short.
     */
    public static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        UUID id = f.ownerId();
        if (id == null || !tracked(id)) return m;
        long coined = on(id, Stage.COIN);
        if (coined >= 0 && day - coined <= 2) {
            Values.Value top = Values.top(f);
            if (top == Values.Value.WEALTH) { m += 6; why.add(new Object[]{"coined", 6}); }
            else if (top == Values.Value.TRADITION) { m -= 3; why.add(new Object[]{"coinwary", 3}); }
            else { m += 3; why.add(new Object[]{"coined", 3}); }
        }
        long bartered = on(id, Stage.BARTER);
        if (bartered >= 0 && day - bartered <= 1 && barter(id)) { m += 3; why.add(new Object[]{"barterstart", 3}); }
        m = Barter.mood(f, day, m, why);
        m = Collective.mood(f, day, m, why);
        return m;
    }

    /** A folk's words for an economy reason (FolkTalk.reason), or null if the reason is not the economy's. */
    @Nullable
    public static String reason(VillageFolkEntity f, String why, net.minecraft.util.RandomSource r) {
        UUID id = f.ownerId();
        String town = id == null ? "the town" : Villages.name(id);
        return switch (why) {
            case "coined" -> pick(r, "Coin, in " + town + ". I've a purse now, and something in it.",
                "The press struck our first coin. Feels like the town grew up overnight.",
                "Real coin. I keep checking it's still in my pocket.",
                "They paid us our share of the stores in coin. Strange thing to hold.",
                "No more haggling over a cheese for a chisel. I'll pay you two coins.",
                "Money at last. I suppose now we find out what everything costs.");
            case "coinwary" -> pick(r, "Coin, now. It'll change us, mark me. It always does.",
                "The stores were everybody's. Now it's whose purse is fattest.",
                "I liked the old way. You knew what a loaf was worth: a loaf.",
                "Money in " + town + ". My grandmother wouldn't have trusted it.",
                "They say it's progress. They said that about the new roof, too.",
                "Coin's all very well until the treasury runs short.");
            case "barterstart" -> pick(r, "We're swapping now. I traded a spare loaf for a good knife.",
                "Folk keep a share of their work now, and trade it. Feels like ours.",
                "There's enough to go round, and a bit over to swap. That's new.",
                "I've something of my own to trade. Never had that before.",
                "Barter day. Everybody wants eggs and nobody has them.",
                "A little of what I make is mine now. I mean to make the most of it.");
            default -> {
                String b = Barter.reason(f, why, r);
                yield b != null ? b : Collective.reason(f, why, r);
            }
        };
    }

    static String pick(net.minecraft.util.RandomSource r, String... options) {
        return FolkTalk.pick(r, options);
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ the player

    /**
     * Why a player's coin is no good in this town now, or null if it is: a town with no coin of its own takes none, and
     * says what it takes instead.
     */
    @Nullable
    public static String refusesCoin(@Nullable UUID village) {
        if (village == null || coin(village)) return null;
        String name = Villages.name(village);
        return barter(village)
            ? "Nobody in " + name + " takes coin yet: there is nothing here it would buy. They will swap you goods for goods, at what each is worth."
            : "There is no coin in " + name + ": the town shares its stores. Bring what you can spare to the stores, and draw on them as a citizen does.";
    }

    /** What the town's coin is worth to a player here: nothing yet, or a coin a coin. For the net worth's line. */
    public static boolean coinCounts(@Nullable UUID village) {
        return village == null || coin(village);
    }
}
