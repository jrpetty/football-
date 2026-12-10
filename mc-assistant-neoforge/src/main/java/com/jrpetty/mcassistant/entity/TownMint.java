package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [econ7-mint] The town's mint: the coin press as a department of its government, and coin let out into the town only
 * once enough of it has been struck to go round.
 *
 * <p><b>The press, funded.</b> A barter town's council has a proposal put to it, with its cost: five iron, a furnace and
 * three smooth stone out of the stores, and the smith's keep for the making (four loaves' worth of food). The morning
 * after, it funds it if the stores hold the makings, and the smith makes the press at the bench and sets it out by the
 * hall; it waits, a morning at a time, while they do not. Where coin is about already (an old save's town, a press taken
 * down after Coin Day), the mint's department pays out of the treasury: the makings at the market's prices, the smith a
 * day's wage. Nothing makes a press on its own.
 *
 * <p><b>The minter.</b> Once the press stands the town appoints a minter (an office: a smelter or a smith first, never
 * the watch or the elder). Each working morning it walks to the press and strikes the stores' gold, fifty coins to the
 * ingot, never more than the stores hold and never more than the day's work wants.
 *
 * <p><b>The sealed reserve.</b> Before Coin Day the coin goes into the mint's reserve and nowhere else: no purse, wage,
 * price, shop or tax sees it, nobody can spend it, and the town goes on bartering. The census counts it as struck and
 * held (a holder of its own), so the morning's count balances. The minter is paid in kind meanwhile, a meal out of the
 * stores a striking day, as any barter-era hand is kept. The reserve's mark is the town's own: a starting purse for every
 * grown folk (three coins, half a day's living wage), three days' wages for the posts the treasury keeps first (the
 * offices, the watch, the healer, the market's staff: one for every ten folk at the least), and a coin a head for the
 * market's change (twenty at the least); sixty grown folk and ten posts at most, so a fast-growing town's mark does not
 * run away from its mine. No gold, no coin: the town stays in barter till it mines or trades for some. A player may give
 * gold to the reserve, or have it struck at forty-nine coins to the bar, the reserve keeping the fiftieth.
 *
 * <p><b>Coin Day</b> ({@link #coinDay}): the reserve full and the town otherwise ready (EconomyEra.launchReady), it is
 * let out. On the market road every grown folk has a purse of it for its share of the commons (half the reserve at the
 * most), the treasury keeps the rest as working coin, and wages, prices, shops, rent and taxes come on; on the
 * collective road it all stays in the treasury, for trade with other towns. Every coin was in the reserve a moment
 * before: the count does not move.
 *
 * <p><b>After it.</b> The mint stays a department: the minter strikes the stores' gold into the treasury as the town
 * needs it, by the lever the leader sets (PolicyBook "mint.rate": stopped, careful, as the town needs, free-handed,
 * flooding), each a mark of coin a head in the town; the treasury pays the market the mint's price for the gold it took
 * (MarketMaker.mintBuys, forty-nine to the bar) out of what it struck, so nobody is paid in coin that does not exist yet,
 * and the minter's allowance is the treasury's (Offices). Coin past what the town needs (more than a quarter over a dozen a
 * head) pushes every price up by a little each morning ({@link #priceFactor}, read by PriceIndex), and eases back once it
 * is under the dozen again.
 *
 * <p>Cost: once a second a look at each loaded town's hour (the morning only); a day's sums once a day a town.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class TownMint {

    private TownMint() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The town's notes. */
    static final String RESERVE = "mint.reserve", PROPOSED = "mint.proposed", FUNDED = "mint.funded", MINTER = "mint.minter",
        LEVEL = "mint.level", DAY = "mint.day", TODAY = "mint.today", LAUNCHED = "mint.launched", PRESSURE = "mint.pressure",
        GIVEN = "mint.given", WAITED = "mint.waited", HELD = "mint.held";
    /** The post's key in its stints. */
    static final String POST = "minter";

    /** A starting purse a grown folk, coins (half a day's living wage). */
    public static final int PURSE_EACH = 3;
    /** The reserve's mark counts so many grown folk, and so many of the treasury's first posts, at the most. */
    static final int HEADS_MOST = 60, POSTS_MOST = 10;   // a coin town's budget pays a handful of posts, not every hand (Payroll)
    /** Days of the first posts' wages in the reserve's mark, and the market's change at the least. */
    static final int WAGE_DAYS = 1, FLOAT_LEAST = 20;
    /**
     * [econ8] Coins in the mark for every grown folk (the first purses come out of half the reserve, PURSE_EACH a folk at
     * most). Three a folk, three days of wages and a coin a head made a mark of 432 for a town of a hundred, nine bars:
     * a soak's town of a hundred with thirty miners brought home a bar every two or three days and never met it. A coin a
     * folk, a day of the first posts' wages and the change is three or four bars; the lever strikes the rest once coin is out.
     */
    static final int MARK_EACH = 1;
    /** Bars a press strikes in a morning before Coin Day. */
    public static final int BARS_A_DAY = 6;
    /** Of the reserve, the most that goes out in purses on Coin Day. */
    static final double TO_PURSES_MOST = 0.5;
    /** The smith's keep for the making, food out of the stores. */
    static final int KEEP_MEALS = 4;

    /** The lever's steps: coin a head the mint strikes toward, the most bars a morning, in words. */
    static final int[] PER_HEAD = { 0, 8, 12, 18, 30 };
    static final int[] BARS_MOST = { 0, 1, 2, 4, 8 };
    public static final String[] LEVELS = { "stopped", "careful", "as the town needs", "free-handed", "flooding the town with coin" };
    public static final int AS_NEEDED = 2;
    /** A collective's treasury coin for trade abroad, a head. */
    static final int COLLECTIVE_A_HEAD = 4;

    /** The minter's morning at the press: from after the dawn bell; past the last hour it strikes wherever it was held up. */
    static final long MORNING_FROM = 1500L, MORNING_TILL = 9000L, STINT = 1600L, STUCK = 1000L;
    static final int AT_PRESS = 10;

    /** The day's bars, worked out once a morning a town: "day|bars". */
    private static final Map<UUID, long[]> BARS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        BARS.clear();
        HELD_AT.clear();
    }

    /** Tests: the town's mint forgotten (an old save, before its first look). */
    public static void forgetForTests(UUID village) {
        for (String k : List.of(RESERVE, PROPOSED, FUNDED, MINTER, LEVEL, DAY, TODAY, LAUNCHED, PRESSURE, GIVEN, WAITED, HELD)) Ledger.forget(village, k);
        BARS.remove(village);
        HELD_AT.remove(village);
    }

    private static long num(@Nullable String s) {
        if (s == null || s.isEmpty()) return 0;
        int bar = s.indexOf('|');
        try { return Long.parseLong(bar < 0 ? s : s.substring(0, bar)); } catch (NumberFormatException e) { return 0; }
    }

    private static String[] parts(@Nullable String s) {
        return s == null || s.isEmpty() ? new String[0] : s.split("\\|");
    }

    // ------------------------------------------------------------------ the reserve

    /** The coin in the mint's sealed reserve, not yet let out (0 after Coin Day). */
    public static long reserve(@Nullable UUID village) {
        return village == null ? 0 : num(Ledger.note(village, RESERVE));
    }

    private static void reserve(UUID village, long coins) {
        if (coins <= 0) Ledger.forget(village, RESERVE);
        else Ledger.note(village, RESERVE, Long.toString(coins));
    }

    /** The town's coin about it, out of the reserve: every holder the census counts but the sealed reserve, coins. */
    public static long circulating(UUID village) {
        return CoinCensus.count(village) / 100 - reserve(village);
    }

    /** Is this one of the posts the treasury keeps first (the offices, the watch, the healer, the market's staff)? */
    static boolean firstPost(VillageFolkEntity f) {
        StationTask t = f.stationTask();
        return t == StationTask.GUARD || t == StationTask.GOLEMS || t == StationTask.HEAL || t == StationTask.STORE
            || t == StationTask.HAUL || t == StationTask.BANK || !Offices.of(f).isEmpty();
    }

    /**
     * The reserve's mark, coins: a starting purse for every grown folk, three days of the first posts' wages, and a coin a
     * head for the market's change (sixty grown folk and ten posts at the most; a post for every ten folk at the least).
     */
    public static int target(UUID village) {
        int head = Villages.headcount(village), grown = 0, posts = 0;
        long wages = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            grown++;
            if (posts < POSTS_MOST && firstPost(f)) {
                posts++;
                StationTask t = f.stationTask() == StationTask.NONE ? StationTask.STORE : f.stationTask();
                wages += Math.max(1, JobWorth.rate(t, village));
            }
        }
        int least = Math.min(POSTS_MOST, (head + 9) / 10);
        if (posts < least) wages += (long) (least - posts) * livingWage(village);
        int purses = MARK_EACH * Math.min(grown, HEADS_MOST);
        int change = Math.max(FLOAT_LEAST, Math.min(head, HEADS_MOST) / 2);
        return (int) Math.min(Integer.MAX_VALUE, purses + WAGE_DAYS * wages + change);
    }

    static int livingWage(UUID village) {
        try {
            return Math.max(1, JobWorth.scale(null, village).floor);
        } catch (RuntimeException e) {
            return 4;
        }
    }

    // ------------------------------------------------------------------ the lever

    /** How hard the mint strikes after Coin Day (the lever's step, 0 stopped to 4 flooding). */
    public static int level(@Nullable UUID village) {
        if (village == null) return AS_NEEDED;
        String n = Ledger.note(village, LEVEL);
        if (n == null || n.isEmpty()) return AS_NEEDED;
        return (int) Math.max(0, Math.min(LEVELS.length - 1, num(n)));
    }

    /** The leader moves the lever (PolicyBook "mint.rate"): written, and told. */
    public static void setLevel(ServerLevel level, Villages.Village v, int to, String by) {
        UUID id = v.id();
        int was = level(id);
        int now = Math.max(0, Math.min(LEVELS.length - 1, to));
        if (now == was) return;
        Ledger.note(id, LEVEL, Integer.toString(now));
        BARS.remove(id);
        Villages.tell(id, level.getDayTime() / 24000L, (by == null || by.isEmpty() ? "the council" : by) + " set the mint to strike "
            + LEVELS[now] + (now == 0 ? "" : " (to " + PER_HEAD[now] + " coins a head)") + ", from " + LEVELS[was]);
    }

    /** Coin a head the mint strikes toward at this step. */
    public static int perHead(int step) {
        return PER_HEAD[Math.max(0, Math.min(PER_HEAD.length - 1, step))];
    }

    /**
     * The estimate for a step of the lever, in words: coin struck a day, gold used, and what it does to prices.
     * "as the town needs: about 100 coins a day (2 bars; the stores hold 5) while the town's coin is under 1,440 (380 now); prices steady".
     */
    public static String estimate(ServerLevel level, UUID village, int step) {
        int s = Math.max(0, Math.min(LEVELS.length - 1, step));
        if (s == 0) return LEVELS[0] + ": no coin struck; the stores' gold is kept for the smiths";
        int head = Math.max(1, Villages.headcount(village));
        long have = circulating(village);
        long want = (long) PER_HEAD[s] * head;
        int gold = EconomyEra.gold(level, village);
        long shortBy = want - have;
        int bars = shortBy <= 0 ? 0 : (int) Math.min(Math.min(BARS_MOST[s], gold), (shortBy + Market.COINS_PER_GOLD - 1) / Market.COINS_PER_GOLD);
        double over = want / (double) (PER_HEAD[AS_NEEDED] * head);
        String risk = over <= 1.25 ? "prices steady" : String.format(Locale.ROOT, "prices up about %.0f%% a day once the town's coin passes %d",
            Math.min(4.0, 2.0 * (over - 1.25)), (int) Math.round(PER_HEAD[AS_NEEDED] * head * 1.25));
        return LEVELS[s] + ": about " + bars * Market.COINS_PER_GOLD + " coins a day (" + bars + (bars == 1 ? " bar" : " bars") + " of gold; the stores hold "
            + gold + ") while the town's coin is under " + want + " (" + have + " now); " + risk;
    }

    // ------------------------------------------------------------------ prices

    /**
     * The town's prices against what its coin would buy at a dozen coins a head (1.0 at or under it): pushed up a little
     * each morning while the coin about the town is more than a quarter over the dozen, eased back while it is under the
     * dozen. Gold and coin are never priced by it (the mint's price is fixed). 1.0 in a town not on the market road.
     */
    public static double priceFactor(@Nullable UUID village) {
        if (village == null || !EconomyEra.tracked(village) || !EconomyEra.market(village)) return 1.0;
        String n = Ledger.note(village, PRESSURE);
        if (n == null || n.isEmpty()) return 1.0;
        try { return Math.max(1.0, Math.min(3.0, Double.parseDouble(n))); } catch (NumberFormatException e) { return 1.0; }
    }

    /** The morning's look at the coin about the town against what it needs, the price factor moved. */
    static void pressure(UUID village) {
        if (!EconomyEra.market(village)) return;
        double need = PER_HEAD[AS_NEEDED] * (double) Math.max(1, Villages.headcount(village));
        double r = circulating(village) / need;
        double f = priceFactor(village);
        if (r > 1.25) f *= 1.0 + Math.min(0.04, 0.02 * (r - 1.25));
        else if (r < 1.0) f = Math.max(1.0, f * 0.99);
        f = Math.min(3.0, f);
        if (f <= 1.0001) Ledger.forget(village, PRESSURE);
        else Ledger.note(village, PRESSURE, String.format(Locale.ROOT, "%.4f", f));
    }

    // ------------------------------------------------------------------ the press, funded

    /** The proposal before the council, in words, or null: "proposed on day 9: five iron, ...". */
    @Nullable
    public static String proposal(UUID village) {
        String[] p = parts(Ledger.note(village, PROPOSED));
        if (p.length < 2) return null;
        return "proposed on day " + (num(p[0]) + 1) + ": " + p[1];
    }

    /** What the press costs the town, in words, as it would pay: goods out of the stores, or coin out of the treasury. */
    static String cost(ServerLevel level, UUID village) {
        if (EconomyEra.coin(village)) {
            int makings = (int) Math.ceil(Prices.each(McAssistantMod.COIN_PRESS_ITEM.get()));
            int wage = Math.max(1, JobWorth.rate(StationTask.SMITH, village));
            return (makings + wage) + " coins out of the treasury on the mint's account (the makings " + makings + " at the market, the smith's day " + wage + ")";
        }
        return "five iron, a furnace and three smooth stone out of the stores, and the smith's keep for the making (" + KEEP_MEALS + " meals)";
    }

    /** Who makes the press: the town's best smith, else a smelter, else a shopkeeper, else any grown hand off the watch. */
    @Nullable
    static VillageFolkEntity maker(UUID village) {
        VillageFolkEntity best = null;
        int bestScore = Integer.MIN_VALUE;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || f.stationTask() == StationTask.GUARD) continue;
            StationTask t = f.stationTask();
            int s = f.veteranLevel() + (t == StationTask.SMITH ? 1000 : t == StationTask.SMELT ? 500 : t == StationTask.SHOP ? 200 : 0);
            if (s > bestScore) { bestScore = s; best = f; }
        }
        return best;
    }

    /**
     * The press seen to, a morning (barter or coin, none standing): a proposal put to the council with its cost; the
     * morning after, funded and made if the stores hold the makings, else waited on. True if the press stands now.
     */
    static boolean seePress(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (CoinPress.stands(level, id)) {
            unhold(level, v);                                            // [econ8] a press came some other way: the makings back
            return true;
        }
        String[] p = parts(Ledger.note(id, PROPOSED));
        if (p.length < 2) {
            String c = cost(level, id);
            Ledger.note(id, PROPOSED, day + "|" + c);
            Ledger.forget(id, FUNDED);
            String line = "the council has a proposal before it to fund a coin press for the town: " + c;
            Villages.tell(id, day, line);
            Market.assemblyNews(id, "Before the council: a coin press, at " + c + ".");
            hold(level, v);
            return false;
        }
        hold(level, v);
        if (num(p[0]) >= day) return false;                              // the council sits on it tomorrow
        return fund(level, v, day);
    }

    /**
     * [econ8] Is the town's gold kept for its mint: in barter, a press proposed or standing, the reserve short of its mark?
     * Then only the minter draws gold out of the stores (TownWork.take).
     */
    public static boolean keepsGold(@Nullable UUID village) {
        if (village == null || !EconomyEra.tracked(village) || !EconomyEra.barter(village)) return false;
        if (Ledger.note(village, PROPOSED) == null && CoinPress.at(village) == null) return false;
        return reserve(village) < target(village);
    }

    // ------------------------------------------------------------------ [econ8] the press's makings, put by

    /** What the council has put by for the press out of the stores: iron, smooth stone, stone (to fire), a furnace. */
    private static final net.minecraft.world.item.Item[] HOLD = { Items.IRON_INGOT, Items.SMOOTH_STONE, Items.STONE, Items.FURNACE };
    /** The game time each town's makings were last looked to (every half minute while the press is proposed). */
    private static final Map<UUID, Long> HELD_AT = new ConcurrentHashMap<>();
    static final long HOLD_EVERY = 600L;

    static int[] held(UUID village) {
        String[] p = parts(Ledger.note(village, HELD));
        int[] h = new int[HOLD.length];
        for (int i = 0; i < h.length && i < p.length; i++) h[i] = (int) num(p[i]);
        return h;
    }

    private static void held(UUID village, int[] h) {
        boolean any = false;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < h.length; i++) { if (i > 0) b.append('|'); b.append(h[i]); any |= h[i] > 0; }
        if (any) Ledger.note(village, HELD, b.toString());
        else Ledger.forget(village, HELD);
    }

    /** Has the council put by the whole of the press's makings: five iron, three of stone, a furnace? */
    static boolean heldAll(UUID village) {
        int[] h = held(village);
        return h[0] >= 5 && h[1] + h[2] >= 3 && h[3] >= 1;
    }

    /** Tests: is the whole of the press's makings put by? */
    public static boolean heldAllForTests(UUID village) {
        return heldAll(village);
    }

    /** What the press still waits on, in words ("" if nothing). */
    static String heldShort(UUID village) {
        int[] h = held(village);
        List<String> out = new ArrayList<>();
        if (h[0] < 5) out.add((5 - h[0]) + " iron");
        if (h[1] + h[2] < 3) out.add((3 - h[1] - h[2]) + " smooth stone");
        if (h[3] < 1) out.add("a furnace");
        return String.join(", ", out);
    }

    private static int takeUpTo(ServerLevel level, Villages.Village v, net.minecraft.world.item.Item item, int n) {
        int got = 0;
        while (got < n && TownWork.take(level, v, s -> s.is(item) && s.isComponentsPatchEmpty(), 1)) got++;
        return got;
    }

    /**
     * [econ8] The press's makings put by out of the stores as they come in, from the morning the press is proposed: the
     * iron, the stone and a furnace are the council's, kept for the smith (a note in the books, the things out of the
     * stores), so the builders and the crafts do not take them first. A soak's town had forty iron in its stores the
     * morning before its press was proposed and one the morning after, every bar gone to the Diamond Age's picks and the
     * lighthouse, and its press waited four days on its makings while its gold went into lamps.
     */
    static void hold(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (heldAll(id)) return;
        HELD_AT.put(id, level.getGameTime());
        int[] h = held(id), was = h.clone();
        h[0] += takeUpTo(level, v, Items.IRON_INGOT, 5 - h[0]);
        if (h[1] + h[2] < 3) h[1] += takeUpTo(level, v, Items.SMOOTH_STONE, 3 - h[1] - h[2]);
        if (h[1] + h[2] < 3) h[2] += takeUpTo(level, v, Items.STONE, 3 - h[1] - h[2]);   // the bench fires it at the town's furnaces
        if (h[3] < 1) h[3] += takeUpTo(level, v, Items.FURNACE, 1 - h[3]);
        if (java.util.Arrays.equals(h, was)) return;
        held(id, h);
        LOG.info("[mint] {}: put by for the press: {} iron, {} smooth stone, {} stone, {} furnace{}", Villages.name(id), h[0], h[1], h[2], h[3],
            heldAll(id) ? " (all of it)" : "; waiting on " + heldShort(id));
    }

    /** [econ8] What was put by for the press, back into the stores (the press made, or come some other way). */
    static void unhold(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        int[] h = held(id);
        for (int i = 0; i < h.length; i++) if (h[i] > 0) Crafts.store(level, v, new ItemStack(HOLD[i], h[i]));
        Ledger.forget(id, HELD);
    }

    /**
     * The press out of the stores, else made at the bench of their makings by its maker: the town's furnaces are the
     * smelters' and the ones its folk carry, so the bench may fire the stone for the press's footing (smooth stone is
     * cobble fired twice). False, nothing taken, if the stores cannot make it.
     */
    static boolean makePress(ServerLevel level, Villages.Village v, @Nullable VillageFolkEntity maker) {
        net.minecraft.world.item.Item press = McAssistantMod.COIN_PRESS_ITEM.get();
        if (TownWork.take(level, v, s -> s.is(press) && s.isComponentsPatchEmpty(), 1)) return true;
        Bench.Hand h = Bench.handOf(level, v, maker, "workshop");
        boolean furnace = h.furnace();
        if (!furnace) {
            for (AssistantEntity a : Villages.folkOf(v.id())) {
                if (a instanceof VillageFolkEntity f && (f.stationTask() == StationTask.SMELT || f.countCarried(x -> x.is(Items.FURNACE)) > 0)) { furnace = true; break; }
            }
        }
        Bench.Hand hand = new Bench.Hand(h.skill(), h.maker(), h.table(), furnace, h.smoker(), h.campfire(), h.smithy());
        Bench.Plan plan = Bench.plan(level, v, press, 1, hand);
        if (!plan.ok() || Bench.make(level, v, plan, null, hand).isEmpty()) return false;
        return TownWork.take(level, v, s -> s.is(press) && s.isComponentsPatchEmpty(), 1);
    }

    /**
     * [econ8] The press made of what the council put by for it: the five iron, the three of stone (plain stone fired at a
     * smelter's furnace, a coal for the firing), the furnace, out of the stores they were just put back in. The bench's own
     * keeps (the smith's iron, iron put by for the age) are not asked: the council voted these to the press. A soak's town in
     * the Diamond Age kept every bar for the age, and the bench would make the press of none of it. False, nothing taken,
     * if any of it is not there.
     */
    static boolean makeOfHeld(ServerLevel level, Villages.Village v, int[] h) {
        List<Runnable> back = new ArrayList<>();
        boolean ok = true;
        for (int i = 0; i < h.length && ok; i++) {
            if (h[i] <= 0) continue;
            net.minecraft.world.item.Item it = HOLD[i];
            int n = i == 0 ? 5 : i == 3 ? 1 : h[i];
            if (TownWork.take(level, v, s -> s.is(it) && s.isComponentsPatchEmpty(), n, false)) back.add(() -> Crafts.store(level, v, new ItemStack(it, n)));
            else ok = false;
        }
        if (ok && h[2] > 0) {                                            // the plain stone fired: a coal for it
            Predicate<ItemStack> fuel = s -> s.is(Items.COAL) || s.is(Items.CHARCOAL);
            ok = TownWork.take(level, v, fuel, 1, false);
        }
        if (!ok) for (Runnable r : back) r.run();
        return ok;
    }

    /** The council funds the press and its maker makes it: out of the stores (and the smith kept), or on the mint's account. */
    static boolean fund(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        BlockPos spot = CoinPress.spot(level, v);
        if (spot == null) {
            if (!Long.toString(day).equals(Ledger.note(id, WAITED))) LOG.info("[mint] {}: the council's press has nowhere to stand near the hall, the board or the heart", Villages.name(id));
            Ledger.note(id, WAITED, Long.toString(day));
            return false;
        }
        boolean coin = EconomyEra.coin(id);
        VillageFolkEntity maker = maker(id);
        boolean made;
        int[] put = held(id);
        boolean all = heldAll(id);
        unhold(level, v);                                                // [econ8] the makings put by, to the smith
        if (coin) {
            try (Accounts.Scope mint = Accounts.as(Accounts.Dept.MINT, Accounts.Purpose.WORK)) {
                made = all ? makeOfHeld(level, v, put) : makePress(level, v, maker);
            }
        } else {
            made = all ? makeOfHeld(level, v, put) : makePress(level, v, maker);
        }
        if (!made) {
            hold(level, v);
            if (!Long.toString(day).equals(Ledger.note(id, WAITED))) {
                LOG.info("[mint] {}: the council's press waits on its makings ({})", Villages.name(id), heldAll(id) ? "put by, but the bench could not make it" : heldShort(id));
                if (Ledger.note(id, WAITED) == null) Villages.tell(id, day, "the council voted the coin press its funds, but the stores lack its makings"
                    + " (five iron, a furnace, three smooth stone): the smith waits on them");
                Ledger.note(id, WAITED, Long.toString(day));
            }
            return false;
        }
        VillageFolkEntity smith = maker;
        String who = smith == null ? "the town's crafters" : smith.displayNameCap() + (smith.stationTask() == StationTask.SMITH ? " the smith" : "");
        String paid;
        if (coin) {
            int wage = Math.max(1, JobWorth.rate(StationTask.SMITH, id));
            int got = smith == null ? 0 : Ledger.takeCoins(id, wage);
            if (got > 0) {
                smith.earn(got);
                Accounts.deptBook(id, Accounts.Dept.MINT, got * 100L, 0);
            }
            paid = got > 0 ? "; the treasury paid " + who + " " + got + " coins for the day, on the mint's account" : "";
        } else {
            int meals = 0;
            if (smith != null) {
                Predicate<ItemStack> food = s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null && !s.is(Items.ROTTEN_FLESH);
                for (int i = 0; i < KEEP_MEALS; i++) {
                    ItemStack one = Crafts.takeOne(level, v, s -> s.is(Items.BREAD));
                    if (one.isEmpty()) one = Crafts.takeOne(level, v, food);
                    if (one.isEmpty()) break;
                    ItemStack left = smith.insertGiven(one);
                    if (!left.isEmpty()) Crafts.store(level, v, left);
                    meals++;
                }
            }
            paid = meals > 0 ? "; " + who + " was kept " + meals + (meals == 1 ? " meal" : " meals") + " out of the stores for the making" : "";
        }
        Direction face = VillageBoards.facingOf(id) != null ? VillageBoards.facingOf(id) : Direction.SOUTH;
        level.setBlock(spot, McAssistantMod.COIN_PRESS.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face), Block.UPDATE_ALL);
        Mint.placed("TownMint.fund", true);
        Ledger.note(id, CoinPress.AT, spot.getX() + "," + spot.getY() + "," + spot.getZ());
        Ledger.note(id, FUNDED, Long.toString(day));
        Ledger.forget(id, WAITED);
        LOG.info("[mint] {}: the council's press made and set out at {} on day {}", Villages.name(id), spot.toShortString(), day + 1);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, spot.getX() + 0.5, spot.getY() + 1.0, spot.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.0);
        String line = who + " made the coin press the council funded, " + (coin ? "on the mint's account" : "of the stores' iron and stone")
            + ", and set it out by the hall: " + Villages.name(id) + " has a mint" + paid;
        Villages.tell(id, day, line);
        Ledger.note(id, EconomyEra.NEWS, day + "|" + (coin ? EconomyEra.stage(id).name() : "BARTER") + "|" + line);
        Market.assemblyNews(id, "The council's coin press stands by the hall.");
        BARS.remove(id);
        return true;
    }

    // ------------------------------------------------------------------ the minter

    /** The minter's id, as the books have it (null: none appointed). */
    @Nullable
    public static UUID minterId(@Nullable UUID village) {
        if (village == null) return null;
        String n = Ledger.note(village, MINTER);
        if (n == null || n.isEmpty()) return null;
        try { return UUID.fromString(n); } catch (IllegalArgumentException e) { return null; }
    }

    /** The minter, in the world now, or null. */
    @Nullable
    public static VillageFolkEntity minter(UUID village) {
        UUID m = minterId(village);
        if (m == null) return null;
        for (AssistantEntity a : AssistantEntity.allFor(village)) {
            if (a instanceof VillageFolkEntity f && f.isAlive() && f.getUUID().equals(m)) return f;
        }
        return null;
    }

    /** The minter's name, or "no minter". */
    public static String minterName(UUID village) {
        VillageFolkEntity f = minter(village);
        return f != null ? f.displayNameCap() : minterId(village) != null ? "the minter (away)" : "no minter";
    }

    /** Fit for the post: grown and at home, not the elder, the watch, the healer, nor away. */
    static boolean fit(VillageFolkEntity f, UUID village) {
        if (!f.isAlive() || f.isBaby() || f.isShowcase() || f.isHired() || f.isElder() || !village.equals(f.ownerId())) return false;
        if (f.expedition() != null) return false;
        StationTask t = f.stationTask();
        return t != StationTask.GUARD && t != StationTask.HEAL && t != StationTask.NETHER && t != StationTask.CAVE && t != StationTask.SCOUT
            && t != StationTask.FERRY && t != StationTask.DIVER && t != StationTask.EMERALD;
    }

    /** The minter, appointed if the town has none (or its minter is gone): a smelter or a smith first. */
    @Nullable
    static VillageFolkEntity appoint(ServerLevel level, UUID village, long day) {
        VillageFolkEntity now = minter(village);
        String missed = Ledger.note(village, MINTER + ".missed");
        if (now != null && fit(now, village)) {
            if (missed != null) Ledger.forget(village, MINTER + ".missed");
            return now;
        }
        if (now == null && minterId(village) != null && Villages.headcount(village) > 0) {
            // Out of the loaded world (or gone): looked for a day or so before another is named.
            long since = missed == null || missed.isEmpty() ? -1 : num(missed);
            if (since < 0) {
                Ledger.note(village, MINTER + ".missed", Long.toString(day));
                return null;
            }
            if (day - since < 2) return null;
            Ledger.forget(village, MINTER);
        }
        VillageFolkEntity best = null;
        int bestScore = Integer.MIN_VALUE;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || !fit(f, village)) continue;
            StationTask t = f.stationTask();
            int s = f.veteranLevel() + f.ageYears() / 4 + (t == StationTask.SMELT ? 60 : t == StationTask.SMITH ? 50 : t == StationTask.STORE ? 30 : 0);
            if (s > bestScore) { bestScore = s; best = f; }
        }
        if (best == null) return null;
        Ledger.note(village, MINTER, best.getUUID().toString());
        Ledger.forget(village, MINTER + ".missed");
        Offices.forgetForTests(village);                                      // the allowance's books, at the next ask
        Villages.tell(village, day, best.displayNameCap() + " was appointed the town's minter, to work the coin press");
        return best;
    }

    // ------------------------------------------------------------------ the morning

    /** A barter town's morning (EconomyEra.morning): the press seen to, a minter at it, and Coin Day if the reserve is full. */
    static void barterMorning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        BARS.remove(id);
        if (!seePress(level, v, day)) return;
        appoint(level, id, day);
        if (ready(level, v, day)) coinDay(level, v, day);
    }

    /** A coin town's morning: the press seen to (on the mint's account), a minter at it, the price factor moved. */
    static void coinMorning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        BARS.remove(id);
        pressure(id);
        if (!seePress(level, v, day)) return;
        appoint(level, id, day);
    }

    /** The reserve full and the town otherwise ready for coin? */
    static boolean ready(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        return EconomyEra.barter(id) && CoinPress.stands(level, id) && reserve(id) > 0 && reserve(id) >= target(id) && EconomyEra.launchReady(level, v, day);
    }

    /** The bars the minter strikes this morning (worked out once a morning). */
    static int barsToday(ServerLevel level, UUID village, long day) {
        long[] b = BARS.get(village);
        if (b != null && b[0] == day) return (int) b[1];
        int bars = reckonBars(level, village);
        BARS.put(village, new long[]{ day, bars });
        return bars;
    }

    static int reckonBars(ServerLevel level, UUID village) {
        int gold = EconomyEra.gold(level, village);
        if (gold <= 0) return 0;
        int per = Market.COINS_PER_GOLD;
        if (!EconomyEra.coin(village)) {
            if (!EconomyEra.barter(village)) return 0;
            long shortBy = target(village) - reserve(village);
            return shortBy <= 0 ? 0 : (int) Math.min(Math.min(gold, BARS_A_DAY), (shortBy + per - 1) / per);
        }
        int head = Math.max(1, Villages.headcount(village));
        if (EconomyEra.collective(village)) {
            long shortBy = (long) COLLECTIVE_A_HEAD * head - Ledger.coins(village);
            return shortBy <= 0 ? 0 : (int) Math.min(Math.min(gold, BARS_MOST[AS_NEEDED]), (shortBy + per - 1) / per);
        }
        int s = level(village);
        if (s <= 0) return 0;
        long shortBy = (long) PER_HEAD[s] * head - circulating(village);
        return shortBy <= 0 ? 0 : (int) Math.min(Math.min(gold, BARS_MOST[s]), (shortBy + per - 1) / per);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 13) return;
        com.jrpetty.mcassistant.Guard.run("mint", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                long t = level.getDayTime() % 24000L;
                if (t < MORNING_FROM) continue;
                for (Villages.Village v : Villages.every()) {
                    if (!v.dim().equals(level.dimension()) || !level.isLoaded(v.centre())) continue;
                    work(level, v, t);
                }
            }
        });
    }

    /** The minter's morning: to the press and at it a while, then the day's striking; past the last hour, wherever it was. */
    static void work(ServerLevel level, Villages.Village v, long t) {
        UUID id = v.id();
        if (!EconomyEra.tracked(id) || TownLod.away(id) || EconomyEra.commons(id)) return;
        long day = level.getDayTime() / 24000L;
        if (Long.toString(day).equals(Ledger.note(id, DAY))) return;
        if (!CoinPress.stands(level, id)) {
            // [econ8] The press proposed and the council sat: its makings put by as they come in, and made the hour they are all in.
            String[] p = parts(Ledger.note(id, PROPOSED));
            Long at = HELD_AT.get(id);
            long now = level.getGameTime();
            if (p.length >= 2 && (at == null || now - at >= HOLD_EVERY || now < at)) {
                HELD_AT.put(id, now);
                hold(level, v);
                if (num(p[0]) < day && heldAll(id)) fund(level, v, day);
            }
            return;
        }
        int bars = barsToday(level, id, day);
        if (bars <= 0) {
            Ledger.note(id, DAY, Long.toString(day));
            return;
        }
        VillageFolkEntity m = appoint(level, id, day);
        if (m == null) return;
        BlockPos press = CoinPress.at(id);
        if (press == null) return;
        boolean late = t >= MORNING_TILL;
        if (!late && !PostStints.stuck(m, STUCK)) {
            if (!PostStints.call(m, POST, press, "striking coin at the press", STINT, 0L)) return;
            int sec = PostStints.worked(m);
            if (sec % 4 == 1) level.playSound(null, press, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.5F, 1.4F);
            if (sec < AT_PRESS) return;
        }
        PostStints.end(m, 0L);
        strike(level, v, day, bars, m);
    }

    /** Tests: the minter's day's striking, now (its walk to the press not waited for). Returns the coins struck. */
    public static int strikeForTests(ServerLevel level, Villages.Village v, long day) {
        BARS.remove(v.id());
        int bars = barsToday(level, v.id(), day);
        if (bars <= 0) return 0;
        VillageFolkEntity m = appoint(level, v.id(), day);
        if (m == null) return 0;
        return strike(level, v, day, bars, m);
    }

    /**
     * The day's striking: so many of the stores' gold ingots (no more than they hold), fifty coins each. Before Coin Day
     * into the sealed reserve (the minter kept a meal out of the stores for its day), and Coin Day the morning it is full;
     * after it into the treasury, which pays the market the mint's price for the gold out of what it struck.
     */
    static int strike(ServerLevel level, Villages.Village v, long day, int bars, @Nullable VillageFolkEntity m) {
        UUID id = v.id();
        Ledger.note(id, DAY, Long.toString(day));
        int took = 0;
        try (Accounts.Scope gold = Accounts.free("the mint's gold, paid for below")) {
            while (took < bars && TownWork.take(level, v, s -> s.is(Items.GOLD_INGOT) && s.isComponentsPatchEmpty(), 1, false)) took++;
        }
        if (took <= 0) return 0;
        int coins = took * Market.COINS_PER_GOLD;
        String who = m == null ? "the minter" : m.displayNameCap();
        BlockPos press = CoinPress.at(id);
        if (press != null && level.isLoaded(press)) {
            level.playSound(null, press, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8F, 1.2F);
            level.sendParticles(ParticleTypes.WAX_ON, press.getX() + 0.5, press.getY() + 1.0, press.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.0);
        }
        if (!EconomyEra.coin(id)) {
            reserve(id, reserve(id) + coins);
            CoinCensus.flow(id, CoinCensus.Flow.MINT, coins);
            CoinPress.tally(id, coins, took + " gold_ingot");
            if (m != null) {
                ItemStack meal = Crafts.takeOne(level, v, s -> s.is(Items.BREAD));
                if (meal.isEmpty()) meal = Crafts.takeOne(level, v, s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null && !s.is(Items.ROTTEN_FLESH));
                if (!meal.isEmpty()) {
                    ItemStack left = m.insertGiven(meal);
                    if (!left.isEmpty()) Crafts.store(level, v, left);
                }
            }
            Ledger.note(id, TODAY, day + "|" + coins + "|" + took);
            int target = target(id);
            Villages.tell(id, day, who + " struck " + coins + " coins of " + took + (took == 1 ? " bar" : " bars") + " of the stores' gold into the mint's"
                + " sealed reserve: " + reserve(id) + " of " + target + "; coin goes out when it is full");
            if (ready(level, v, day)) coinDay(level, v, day);
            return coins;
        }
        CoinPress.struck(id, coins, took + " gold_ingot");
        if (MarketMaker.live(id)) MarketMaker.mintBuys(level, id, took);       // the market's gold, paid for out of what was struck
        Ledger.note(id, TODAY, day + "|" + coins + "|" + took);
        Villages.tell(id, day, who + " struck " + coins + " coins of " + took + (took == 1 ? " bar" : " bars") + " of the stores' gold for the treasury"
            + (EconomyEra.collective(id) ? ", for its dealings with other towns" : ", the mint set to " + LEVELS[level(id)]));
        return coins;
    }

    /** Coin struck today (0 none), and its bars: {coins, bars}. */
    public static int[] today(UUID village, long day) {
        String[] p = parts(Ledger.note(village, TODAY));
        if (p.length < 3 || num(p[0]) != day) return new int[]{ 0, 0 };
        return new int[]{ (int) num(p[1]), (int) num(p[2]) };
    }

    // ------------------------------------------------------------------ Coin Day

    /**
     * Coin Day: the reserve let out. On the market road every grown folk a purse for its share of the commons (half the
     * reserve at the most), the treasury the rest as working coin, and the town a market town from today; on the
     * collective road it all stays in the treasury for trade with other towns. Every coin out of the reserve.
     */
    static void coinDay(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        long r = reserve(id);
        if (r <= 0) return;
        EconomyEra.Route route = Collective.decide(id) ? EconomyEra.Route.COLLECTIVE : EconomyEra.Route.MARKET;
        reserve(id, 0);
        Ledger.addCoins(id, (int) Math.min(Integer.MAX_VALUE, r));
        List<VillageFolkEntity> grown = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isBaby()) grown.add(f);
        int paid = 0, each = 0, folkPaid = 0;
        if (route == EconomyEra.Route.MARKET && !grown.isEmpty()) {
            int pool = (int) Math.min((long) (r * TO_PURSES_MOST), (long) PURSE_EACH * Math.min(grown.size(), HEADS_MOST));
            each = Math.max(1, pool / grown.size());
            for (VillageFolkEntity f : grown) {
                if (paid + each > Math.max(each, pool)) break;
                int got = Ledger.takeCoins(id, each);
                if (got <= 0) break;
                f.earn(got);
                paid += got;
                folkPaid++;
            }
        }
        long kept = r - paid;
        Ledger.note(id, LAUNCHED, day + "|" + r + "|" + paid + "|" + folkPaid + "|" + each);
        Ledger.note(id, EconomyEra.FIRST, day + "|" + r + "|" + (r / Market.COINS_PER_GOLD) + "|" + paid + "|" + grown.size() + "|" + each);
        EconomyEra.advance(level, v, EconomyEra.Stage.COIN, route, day);
        BlockPos p = CoinPress.at(id);
        if (p != null && level.isLoaded(p)) {
            level.playSound(null, p, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.0F, 1.0F);
            level.sendParticles(ParticleTypes.WAX_ON, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 16, 0.4, 0.4, 0.4, 0.0);
        }
        String line = route == EconomyEra.Route.MARKET
            ? "Coin Day: the mint's reserve of " + r + " coins went out" + (folkPaid > 0 ? "; " + folkPaid + " folk had " + each + " each for their share of the commons" : "")
                + ", and the treasury keeps " + kept + " as working coin; wages, prices, shops, rent and taxes are on"
            : "Coin Day: the mint's reserve of " + r + " coins went into the treasury, for the town's dealings with other towns; at home it keeps its stores in common";
        Villages.tell(id, day, line);
        Ledger.note(id, EconomyEra.NEWS, day + "|COIN|" + line);
        Market.assemblyNews(id, "Hear this: " + EconomyEra.capital(line) + ".");
        LOG.info("[eras] {} struck its first coin on day {}: {} of {} bars, {} paid to {} folk ({}); Coin Day, the reserve let out",
            Villages.name(id), day + 1, r, r / Market.COINS_PER_GOLD, paid, grown.size(), route.cap);
    }

    /** Tests: the reserve as struck so far, put straight (staging), and Coin Day now if it is ready. */
    public static void reserveForTests(UUID village, long coins) {
        reserve(village, coins);
    }

    /** Tests: Coin Day now, whatever the mark (the reserve as it is). */
    public static void coinDayForTests(ServerLevel level, Villages.Village v, long day) {
        coinDay(level, v, day);
    }

    /** Tests: a barter or coin town's morning of the mint, now. */
    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        if (EconomyEra.coin(v.id())) coinMorning(level, v, day);
        else if (EconomyEra.barter(v.id())) barterMorning(level, v, day);
    }

    // ------------------------------------------------------------------ the player at the press

    /**
     * A player's gold at the press before Coin Day: struck for it at forty-nine coins to the bar, the reserve keeping the
     * fiftieth; or ({@code give}) given to the reserve whole, fifty coins to the bar toward its mark. After Coin Day a gift
     * is struck into the treasury. The ingots are melted into the coin: none of them goes back into the stores.
     */
    public static String playerGold(ServerLevel level, Villages.Village v, net.minecraft.server.level.ServerPlayer p, boolean give) {
        UUID id = v.id();
        ItemStack hand = p.getMainHandItem();
        int n = hand.getCount();
        if (n <= 0 || !hand.is(Items.GOLD_INGOT)) return "Bring gold ingots to the press.";
        if (!CoinPress.stands(level, id)) return "There's no coin press standing in " + Villages.name(id) + " to strike it.";
        if (EconomyEra.commons(id)) return Villages.name(id) + " keeps no coin: its stores are shared, and nobody here would take it.";
        int all = n * Market.COINS_PER_GOLD;
        if (give) {
            hand.shrink(n);
            if (EconomyEra.coin(id)) CoinPress.struck(id, all, n + " gold_ingot, a player's gift");
            else {
                reserve(id, reserve(id) + all);
                CoinCensus.flow(id, CoinCensus.Flow.MINT, all);
                CoinPress.tally(id, all, n + " gold_ingot, a player's gift");
            }
            Ledger.note(id, GIVEN, Long.toString(num(Ledger.note(id, GIVEN)) + all));
            Villages.tell(id, level.getDayTime() / 24000L, p.getGameProfile().getName() + " gave " + n + " gold " + (n == 1 ? "bar" : "bars") + " to the mint: "
                + all + " coins struck " + (EconomyEra.coin(id) ? "for the treasury" : "into the reserve"));
            if (!EconomyEra.coin(id) && ready(level, v, level.getDayTime() / 24000L)) coinDay(level, v, level.getDayTime() / 24000L);
            return EconomyEra.coin(id) ? "The mint struck your " + n + " gold " + (n == 1 ? "bar" : "bars") + " into " + all + " coins for the treasury. A gift; the books say so."
                : "The mint struck your " + n + " gold " + (n == 1 ? "bar" : "bars") + " into " + all + " coins for its reserve: " + reserve(id) + " of " + target(id)
                    + ". Coin goes out when it is full.";
        }
        if (EconomyEra.coin(id)) return MarketMaker.mintForPlayer(level, v, p);
        int each = MarketMaker.STRUCK - MarketMaker.SEIGNIORAGE;
        int yours = n * each, kept = n * MarketMaker.SEIGNIORAGE;
        hand.shrink(n);
        reserve(id, reserve(id) + kept);
        CoinCensus.flow(id, CoinCensus.Flow.MINT, all);
        CoinCensus.flow(id, CoinCensus.Flow.PLAYER_OUT, yours);
        CoinPress.tally(id, all, n + " gold_ingot, a player's");
        ItemStack c = new ItemStack(McAssistantMod.VILLAGE_COIN.get(), yours);
        if (!p.getInventory().add(c)) p.drop(c, false);
        PlayerFinance.book(p, id, yours, PlayerFinance.Cat.SALES, "gold struck into coin at the mint");
        if (ready(level, v, level.getDayTime() / 24000L)) coinDay(level, v, level.getDayTime() / 24000L);
        return "The mint struck your " + n + " gold " + (n == 1 ? "bar" : "bars") + " into " + yours + " coins (" + each + " to the bar; the reserve keeps one)."
            + " Nobody in " + Villages.name(id) + " will take them yet: the town barters till its reserve is full.";
    }

    // ------------------------------------------------------------------ what the board, the books and the minter say

    /** The board's lines for the mint (the Economy section), or none. */
    public static List<String> boardLines(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        if (!EconomyEra.tracked(village) || EconomyEra.commons(village)) return out;
        boolean stands = CoinPress.stands(level, village);
        int gold = EconomyEra.gold(level, village);
        if (!stands) {
            String prop = proposal(village);
            String waits = prop == null ? "" : heldAll(village) ? " Its makings are put by." : " Put by for it so far; still wanted: " + heldShort(village) + ".";   // [econ8]
            out.add("The mint: no press yet. " + (prop != null ? "The council's coin press, " + prop + "." + waits : "The council has not yet had a press put to it."));
            return out;
        }
        long day = level.getDayTime() / 24000L;
        int[] t = today(village, day);
        String who = minterName(village);
        if (!EconomyEra.coin(village)) {
            long r = reserve(village);
            int mark = target(village);
            out.add("The mint's reserve: " + r + " of " + mark + " coins struck; coin goes out when it is full. Minter: " + who + "; struck today "
                + t[0] + "; gold in the stores " + gold + (gold == 1 ? " bar" : " bars") + "; sealed, and nobody's to spend.");
            return out;
        }
        out.add("The mint: the press stands; minter " + who + "; struck today " + t[0] + ", " + CoinPress.struckInAll(village) + " in all; gold in the stores "
            + gold + (gold == 1 ? " bar" : " bars") + "; " + (EconomyEra.collective(village) ? "for the treasury's dealings abroad"
            : "striking " + LEVELS[level(village)] + (level(village) > 0 ? " (to " + PER_HEAD[level(village)] + " coins a head; " + circulating(village) / Math.max(1, Villages.headcount(village)) + " a head now)" : "")) + ".");
        return out;
    }

    /** The treasury's line for the mint (its page and its estimate), or "". */
    public static String treasuryLine(ServerLevel level, UUID village) {
        if (!EconomyEra.tracked(village) || EconomyEra.commons(village)) return "";
        List<String> b = boardLines(level, village);
        String head = b.isEmpty() ? "" : b.get(0);
        if (!EconomyEra.market(village) || !CoinPress.stands(level, village)) return head;
        return head + " Estimate: " + estimate(level, village, level(village)) + ".";
    }

    /** The minter's word at the press, dry. */
    public static String minterSays(ServerLevel level, UUID village, RandomSource r) {
        long day = level.getDayTime() / 24000L;
        if (!EconomyEra.coin(village)) {
            long res = reserve(village);
            int mark = target(village);
            return EconomyEra.pick(r,
                "The reserve's at " + res + " of " + mark + ". Nobody spends a coin of it till it's full. Not even me.",
                "Fifty coins to the bar. The bars are the hard part.",
                "I strike it, I seal it, I count it again. Then I go home.",
                "The miners bring gold up and I turn it into something nobody can use yet. Progress.",
                "Every coin in that chest is spoken for, by the day it goes out.",
                "Barter till the chest is full. Ask the miners how long, not me.",
                "It's a press, not a well. No gold, no coin.");
        }
        int[] t = today(village, day);
        return EconomyEra.pick(r,
            "Struck " + t[0] + " today. The treasury says thank you, in its way.",
            "Fifty to the bar, and the mint keeps one when it's yours. That's the whole trade.",
            "More coin isn't more bread. The council knows. Mostly.",
            "I strike what the town needs. The rest stays gold.",
            "If prices climb, ask who moved the lever. It wasn't the press.",
            "Every coin here was gold this morning.",
            "Bring me gold and I'll make it rounder.");
    }
}
