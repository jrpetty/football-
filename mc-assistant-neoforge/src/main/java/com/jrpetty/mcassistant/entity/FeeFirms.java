package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Business.Lot;
import com.jrpetty.mcassistant.entity.BusinessTypes.BusinessType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [wpd] Firms that earn fees for a service rather than sell wares: a paper's copies (Press), a coach's seats (Coaches),
 * and, when it comes, an insurer's premiums. The seam is one field on a kind of business ({@link BusinessType#service()}):
 * a {@link Service} saying what one unit of it is called, its fee, what the kit costs to set up, and a {@link Kind} that
 * knows the town's real want of it and runs its day. Everything else is a firm's like any other (Enterprise): founded by
 * a folk who sees the want or by a player's charter, its hands taken on at its trade, its rent, its wages, its books, its
 * fortunes, bankrupt or thriving.
 *
 * <p><b>The want.</b> A service's demand is not a shelf's: no ware is sold, asked for and missed at a counter. The kind
 * says how many units a week the town would buy at the fee, from what is so (households who read, folk with ties in the
 * next town); the firms of the kind already supply what they sold last week. The gap, the fee over a unit's running
 * cost, the rent and the wages make the week's profit a founder weighs (Enterprise.weigh asks {@link #weigh}).
 *
 * <p><b>The money.</b> A fee is paid out of a real purse (a folk's, a player's pack or account) into the firm's till
 * ({@link #chargeFolk}, {@link #chargePlayer}) and booked on its day as revenue on the line "fee/&lt;unit&gt;"
 * ({@link #fee}); a folk from another town paying is booked as visitors' coin both sides (CoinCensus). Its running costs
 * are real goods bought at the market into its stock and used up ({@link #restock}, {@link #use}): paper and ink for a
 * paper, feed for a coach's horses.
 *
 * <p><b>For another kind</b> (WP-C's insurer): give its BusinessType a {@code new FeeFirms.Service(...)} with a Kind, call
 * {@link #chargeFolk}/{@link #chargePlayer} where the premium is paid, {@link #payOut} where a claim is met.
 */
public final class FeeFirms {

    private FeeFirms() {}

    /** What one kind of fee-earning firm needs to tell the rest of the economy. */
    public interface Kind {
        /** Units a week the town would buy of it at its fee, from what is so in the town now. */
        double wanted(ServerLevel level, Villages.Village v);

        /** The running cost of one unit, in coin (its makings at the market, its beasts' feed). */
        default double unitCost(ServerLevel level, UUID village) {
            return 0;
        }

        /** Just opened: its record set up (a paper's editor named, a coach's road picked). */
        default void opened(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {}

        /**
         * [fit88] What this town cannot give one of its kind to set up with and run on ("two horses"), or null when it can. {@code r}:
         * a firm already open and still being fitted out (what it has is not asked for again), or null for one not opened yet.
         */
        @Nullable
        default String lacks(ServerLevel level, Villages.Village v, @Nullable CompoundTag r) { return null; }

        /** [fit88] Has it ever done what it is for (a paper printed, a coach run)? */
        default boolean everRan(CompoundTag r) { return true; }

        /** Each morning it trades (Enterprise.morning): its day's work. */
        default void morning(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {}

        /** Its third sign line ("A copy 1c"), or null for the fee. */
        @Nullable
        default String signLine(UUID village, Business b, CompoundTag r) {
            return null;
        }
    }

    /**
     * A service: one {@code unit} of it ("copy"), its plural, the fee for one in coin (the firm may set its own: the
     * record's "fee"), the kit a founder puts up besides its premises (a press, a coach and its horses), in pennies, and its
     * Kind.
     */
    public record Service(String unit, String units, int fee, long kitPence, Kind kind) {
        /** Its line in the books. */
        public String line() {
            return "fee/" + unit;
        }
    }

    // ------------------------------------------------------------------ the firms of a kind

    /** The service a firm sells, or null for one of wares (or no firm). */
    @Nullable
    public static Service serviceOf(UUID village, @Nullable Business b) {
        if (b == null || !Enterprise.isFirm(b)) return null;
        BusinessType t = Enterprise.kindOf(village, b);
        return t == null ? null : t.service();
    }

    /** The town's firms of this kind trading now. */
    public static List<Business> firms(UUID village, String kind) {
        List<Business> out = new ArrayList<>();
        for (Business b : Enterprise.open(village)) {
            BusinessType t = Enterprise.kindOf(village, b);
            if (t != null && t.key().equals(kind)) out.add(b);
        }
        return out;
    }

    /** The first of the town's firms of this kind trading now, or null. */
    @Nullable
    public static Business first(UUID village, String kind) {
        List<Business> all = firms(village, kind);
        return all.isEmpty() ? null : all.get(0);
    }

    /** A firm's record (its kind, founder, staff and the kind's own keys). */
    @Nullable
    public static CompoundTag record(UUID village, Business b) {
        return Enterprise.rec(village, b.id);
    }

    /** Its fee for a unit now, coin: its own if its owner set one, else its kind's. */
    public static int feeOf(UUID village, Business b) {
        CompoundTag r = record(village, b);
        Service s = serviceOf(village, b);
        int base = s == null ? 1 : s.fee();
        return r != null && r.getInt("fee") > 0 ? r.getInt("fee") : base;
    }

    /** Its owner sets its fee (a coin at least, twenty at most). */
    public static void setFee(UUID village, Business b, int coins) {
        CompoundTag r = record(village, b);
        if (r == null) return;
        r.putInt("fee", Math.max(1, Math.min(20, coins)));
        Accounts.dirty();
    }

    /** Units it sold in the last week (its fee line). */
    public static long units7(ServerLevel level, UUID village, Business b) {
        Service s = serviceOf(village, b);
        if (s == null) return 0;
        Business.Line l = b.last(Businesses.today(level), 7).lines.get(s.line());
        return l == null ? 0 : l.units;
    }

    /** Its share of its kind's units in the town last week (nought with nothing sold). */
    public static double shareOf(ServerLevel level, UUID village, Business b) {
        BusinessType t = Enterprise.kindOf(village, b);
        if (t == null || !t.earnsFees()) return 0;
        long mine = units7(level, village, b), all = 0;
        for (Business o : firms(village, t.key())) all += units7(level, village, o);
        return all <= 0 ? 0 : mine / (double) all;
    }

    // ------------------------------------------------------------------ the money

    /**
     * A fee taken (its coin already in the till): onto today's book as revenue on its line, its buyer and hour counted.
     * {@code pence} the whole of it for {@code n} units.
     */
    public static void fee(ServerLevel level, UUID village, Business b, String unit, long n, long pence, @Nullable String who, boolean player) {
        if (pence <= 0 && n <= 0) return;
        long day = Businesses.today(level);
        Business.Day d = b.today(day);
        String key = "fee/" + unit;
        Business.Line l = d.line(key);
        l.units += n;
        l.revenue += pence;
        d.revenue += pence;
        b.allTime.revenue += pence;
        Business.Line all = b.allTime.line(key);
        all.units += n;
        all.revenue += pence;
        Businesses.buyer(who, player);
        Businesses.trade(level, b, d);
        Businesses.dirty();
    }

    /**
     * A folk pays a firm so many coins for so many units: out of its purse into the till, booked. A folk of another town
     * paying is visitors' coin into the firm's town and out of its own (CoinCensus). False (nothing taken) if it has not
     * the coin.
     */
    public static boolean chargeFolk(ServerLevel level, Business b, VillageFolkEntity f, int coins, String unit, long n) {
        UUID village = townOf(b);
        if (village == null || coins <= 0 || f.purse() < coins || !f.spend(coins)) return false;
        b.till += coins * 100L;
        UUID home = CoinCensus.purseTown(f);
        if (home != null && !home.equals(village)) {
            CoinCensus.flow(village, CoinCensus.Flow.VISITOR_IN, coins);
            CoinCensus.flow(home, CoinCensus.Flow.VISITOR_OUT, coins);
        }
        fee(level, village, b, unit, n, coins * 100L, f.displayNameCap(), false);
        return true;
    }

    /**
     * A player pays a firm: out of its pack, then its account, into the till; booked, and in its own books as a fee.
     * Returns the coins paid (all of them, or nothing).
     */
    public static int chargePlayer(ServerLevel level, Business b, ServerPlayer p, int coins, String unit, long n, String why) {
        UUID village = townOf(b);
        if (village == null || coins <= 0) return 0;
        int paid = PropertyBook.pay(p, village, coins, PlayerFinance.Cat.FEES, why, true);
        if (paid <= 0) return 0;
        // PropertyBook.pay put it in the treasury: it is the firm's, out of the treasury into its till.
        b.till += Businesses.fromTreasury(village, paid * 100L);
        fee(level, village, b, unit, n, paid * 100L, p.getGameProfile().getName(), true);
        return paid;
    }

    /** Pay a folk out of the firm (a claim met, a refund): out of the till (raising what it is short of), into its purse. */
    public static long payOut(ServerLevel level, Business b, VillageFolkEntity f, long pence, String why) {
        UUID village = townOf(b);
        if (village == null || pence <= 0) return 0;
        long day = Businesses.today(level);
        if (b.till < pence) Businesses.raise(level, village, b, pence - b.till, day);
        long coins = Math.min(pence, Math.max(0, b.till)) / 100;
        if (coins <= 0) return 0;
        b.till -= coins * 100;
        f.earn((int) coins);
        Business.Day d = b.today(day);
        d.other += coins * 100;
        b.allTime.other += coins * 100;
        b.note(day, why + ": " + Businesses.pence(coins * 100) + " to " + f.displayNameCap());
        Businesses.dirty();
        return coins * 100;
    }

    /** The town a business belongs to (its books are kept by town), or null. */
    @Nullable
    static UUID townOf(Business b) {
        for (Villages.Village v : Villages.every()) {
            if (Businesses.of(v.id(), b.id) == b) return v.id();
        }
        return null;
    }

    // ------------------------------------------------------------------ its makings

    /** What it holds of a thing it uses (paper, ink, feed). */
    public static long held(Business b, Item item) {
        Lot l = b.stock.get(Stockroom.key(new ItemStack(item)));
        return l == null ? 0 : l.qty;
    }

    /** Its stock of a thing it uses brought up to {@code want}, bought at the market (on its credit if need be). */
    public static long restock(ServerLevel level, UUID village, Business b, Item item, long want) {
        long have = held(b, item);
        if (have >= want) return 0;
        Businesses.OrderResult res = Businesses.order(level, village, b, new ItemStack(item), want - have, true);
        return res.ok() ? res.qty() : 0;
    }

    /**
     * So many of a thing it holds used up in its work: out of its stock at what they cost (its cost of sales today) and
     * out of the stores where its goods are kept in its name. Returns how many were used (as many as it held, up to
     * {@code n}).
     */
    public static long use(ServerLevel level, Villages.Village v, Business b, Item item, long n) {
        String key = Stockroom.key(new ItemStack(item));
        Lot l = b.stock.get(key);
        long k = l == null ? 0 : Math.min(n, l.qty);
        if (k <= 0) return 0;
        Crafts.take(level, v, s -> s.is(item), (int) k);
        long cost = l.take(k);
        long day = Businesses.today(level);
        Business.Day d = b.today(day);
        d.cogs += cost;
        b.allTime.cogs += cost;
        Business.Line line = d.line(key);
        line.used += k;
        Businesses.dirty();
        return k;
    }

    /** Tests: what a town cannot give a new firm of this kind, or null. */
    @Nullable
    public static String lacksForTests(ServerLevel level, Villages.Village v, String type) {
        return BusinessTypes.of(type).service().kind().lacks(level, v, null);
    }

    /** Tests: a firm's own morning (its kind's day, and whether it gives up). */
    public static void morningForTests(ServerLevel level, Villages.Village v, Business b, long day) {
        morning(level, v, b, record(v.id(), b), day);
    }

    /** [fit88] Can the stores sell a business this many of a thing today? */
    static boolean forSale(ServerLevel level, UUID village, Item item, int n) {
        return Businesses.spareFor(level, village, new ItemStack(item)) >= n;
    }

    /** [fit88] Days a firm waits for the kit it cannot get before its owner shuts it and takes home what is left. */
    static final int GIVES_UP = 5;

    /** [fit88] It has never once done its work, the town still cannot fit it out, and it has waited long enough. */
    public static boolean neverGoing(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
        Service s = serviceOf(v.id(), b);
        return s != null && !r.hasUUID("player") && day - r.getLong("day") >= GIVES_UP && !s.kind().everRan(r) && s.kind().lacks(level, v, r) != null;
    }

    // ------------------------------------------------------------------ the want, for a founder

    /** The week's want of a service and what a new firm might make of it (Enterprise.weigh, for a fee-earning kind). */
    @Nullable
    static Enterprise.Opportunity weigh(ServerLevel level, Villages.Village v, BusinessType t) {
        Service s = t.service();
        if (s == null) return null;
        UUID id = v.id();
        double want = Math.max(0, s.kind().wanted(level, v));
        double have = 0;
        int firms = 0;
        for (Business b : firms(id, t.key())) {
            firms++;
            have += Math.max(units7(level, id, b), want / Math.max(1, firms + 1));   // a new firm's share till it has its own week
        }
        double fee = s.fee() * MarketMaker.priceLevel(id);
        double unit = s.kind().unitCost(level, id);
        double cost = unit;                                                  // its hands are wages, below
        double gap = Math.max(0, want - 0.9 * have);
        double margin = cost <= 0 ? 2.0 : fee / cost;
        double score = gap * (fee - cost) / (1 + firms);
        // [fit88] A service the town cannot fit out (no piston to be had for a press, no horse in the stables for a coach) is nobody's
        // business yet: four of a town's seven firms had opened so, paid out their owners' savings in wages and never took a coin.
        if (score > 0 && s.kind().lacks(level, v, null) != null) score = 0;
        double rent7 = (t.stall() ? 30 : 60) * Wealth.standing(id) / 10.0 * 7 / 100.0;
        double profit7 = score * 0.5 - rent7 - t.startStaff() * Enterprise.wageOf(t.work(), id) * 7;
        double startup = startup(id, t, null) / 100.0;
        return new Enterprise.Opportunity(t, s.line(), want, have, fee, cost, unit, gap, score, profit7, startup, firms);
    }

    /** A fee-earning kind's start-up, pennies: its premises, its kit, a week's wages for its hands. */
    static long startup(UUID village, BusinessType t, @Nullable UUID founder) {
        Service s = t.service();
        long premises = t.stall() ? Math.round(Enterprise.STALL_PENCE * MarketMaker.priceLevel(village)) : 0;
        if (founder != null && t.stall() && Accounts.sub(Enterprise.data(village), "stalls").getInt(founder.toString()) > 0) premises = 0;
        long kit = s == null ? 0 : Math.round(s.kitPence() * MarketMaker.priceLevel(village));
        long wages = (long) t.startStaff() * Enterprise.wageOf(t.work(), village) * 100L * 7;
        return premises + kit + wages;
    }

    // ------------------------------------------------------------------ the day

    /** A firm's day (Enterprise.morning, every firm): its advert in the paper told on its name; a fee-earning firm's own work. */
    static void morning(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
        Press.advertLift(v.id(), b, r, day);                                 // any firm in the paper this week: a little more of a name
        BusinessType t = Enterprise.kindOf(v.id(), b);
        if (t == null || t.service() == null) return;
        try {
            t.service().kind().morning(level, v, b, r, day);
            if (neverGoing(level, v, b, r, day)) {                           // [fit88]
                Enterprise.windUp(level, v.id(), b, day, "it never could get " + t.service().kind().lacks(level, v, r));
            }
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("[MCA-FEES] {}'s morning failed", b.name, e);
        }
    }

    /** A town's morning chore run on its own: its failure logged, the rest of the morning not taken down with it. */
    static void guard(String what, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("[MCA-WPD] {} failed this morning", what, e);
        }
    }

    /** Just opened (Enterprise.found): its kind's record set up. */
    static void opened(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
        BusinessType t = Enterprise.kindOf(v.id(), b);
        if (t != null && t.service() != null) t.service().kind().opened(level, v, b, r, day);
    }

    /** Its sign's third line: the kind's own, or its fee. */
    static String signLine(UUID village, Business b, CompoundTag r, Service s) {
        String own = s.kind().signLine(village, b, r);
        if (own != null) return own;
        int fee = feeOf(village, b);
        return "A " + s.unit() + " " + fee + "c";
    }
}
