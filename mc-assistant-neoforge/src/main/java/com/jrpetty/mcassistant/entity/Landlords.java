package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [wpc-let] Folk landlords: the well-off buy houses to let, and the rented sector is where a town's class shows.
 *
 * <ul>
 * <li><b>Buying to let.</b> Once a week a well-off folk (its standing well off or better, or comfortable with a Merchant's
 *     heart), sure enough of the weeks ahead (Confidence), weighs a house against its savings: a week's rent over the price
 *     against the bank's rate. When the house wins, it buys one the council has standing empty and for sale, at its price,
 *     out of its purse and its account, into the treasury. Three at most a landlord; a fifth of the town's houses at most let
 *     privately.</li>
 * <li><b>The rent</b> is the landlord's to set: the going rent for that house (its size, the housing market, the land
 *     under it) by the landlord's nature: a Merchant, an ambitious or a shrewd one asks a quarter over, a Homemaker or a
 *     well-liked one a tenth under; where houses are scarce it asks more again. A rent cap the council has passed holds it
 *     ({@link #capped}). The tenants pay it weekly out of their purses into the landlord's.</li>
 * <li><b>The house's state.</b> It wears a little each week. A careful landlord mends it when it is worn (planks of the
 *     stores bought at the market's price, a hand paid for the day); a careless, a spendthrift or a grasping one lets it go:
 *     a slum landlord. Tenants in a worn house complain, think less of their landlord, and in the end give notice and move
 *     out (and do not take the same house again in a hurry).</li>
 * <li><b>Arrears.</b> A tenant three weeks behind is taken to the town's court: the leader's order of the day where a player
 *     leads (the docket's dispute, "arrears"), the hall's own ruling otherwise. Found for the landlord, the household is put
 *     out; found for the tenant, the arrears are written off; split, half paid and the rest forgiven.</li>
 * <li><b>A rent cap</b> (LawBook.RENT): at most the going rent for the house. Landlords who would ask more grumble, and the
 *     grasping sell up to the council over the weeks (rented supply falls slowly): the trade-off the Property page shows.</li>
 * </ul>
 * Kept with the town's accounts ("landlords"). A folk-let house is on Homes' books as a rented house with a landlord.
 */
public final class Landlords {

    private Landlords() {}

    /** Houses a landlord holds at most; the share of the town's houses that may be let privately (one in so many). */
    static final int MOST_HOUSES = 3, ONE_IN = 5;
    /** Days between rent days; weeks behind before the court; the wear a week; mended below; worn out at. */
    static final int WEEK = 7, COURT_WEEKS = 3, WEAR = 6, MEND_BELOW = 70, SLUM_AT = 40;
    /** Complaints before a household gives notice in a worn house. */
    static final int NOTICE_AFTER = 3;
    /** Confidence a buyer needs. */
    static final int SURE = 48;

    @Nullable private static Boolean FORCE_FOR_TESTS;

    static CompoundTag book(UUID village) {
        return Accounts.sub(Accounts.town(village), "landlords");
    }

    /** A let house's own record (its state, complaints, rent days). */
    static CompoundTag rec(UUID village, Homes.Home h) {
        return Accounts.sub(Accounts.sub(book(village), "houses"), Long.toString(h.anchor.asLong()));
    }

    // ------------------------------------------------------------------ who lets

    /** The town's folk-let houses. */
    static List<Homes.Home> lets(UUID village) {
        List<Homes.Home> out = new ArrayList<>();
        for (Homes.Home h : Homes.homes(village).values()) if (Homes.folkLet(h)) out.add(h);
        return out;
    }

    public static int letCount(UUID village) {
        return lets(village).size();
    }

    /** The houses this folk lets. */
    static List<Homes.Home> heldBy(UUID village, UUID folk) {
        List<Homes.Home> out = new ArrayList<>();
        for (Homes.Home h : lets(village)) if (folk.equals(h.landlord)) out.add(h);
        return out;
    }

    /** A landlord's nature, for its rent and its repairs: 1 grasping, 0 middling, -1 generous. */
    static int nature(VillageFolkEntity f) {
        java.util.EnumSet<Temperament.Mark> m = Temperament.marks(f);
        Values.Value top = Values.top(f);
        // The heart first (a Merchant's or a Homemaker's counts double), its manner after.
        int n = (top == Values.Value.WEALTH ? 2 : 0) - (top == Values.Value.HOMES ? 2 : 0);
        if (m.contains(Temperament.Mark.AMBITIOUS) || m.contains(Temperament.Mark.SHREWD)) n++;
        if (m.contains(Temperament.Mark.WELL_LIKED)) n--;
        return Integer.signum(n);
    }

    /** Does this landlord let its houses go (careless, a spendthrift, or grasping and easygoing about the rest)? */
    static boolean slumLandlord(VillageFolkEntity f) {
        java.util.EnumSet<Temperament.Mark> m = Temperament.marks(f);
        return m.contains(Temperament.Mark.CARELESS) || m.contains(Temperament.Mark.SPENDTHRIFT)
            || nature(f) > 0 && (m.contains(Temperament.Mark.EASYGOING) || m.contains(Temperament.Mark.RECKLESS));
    }

    // ------------------------------------------------------------------ the rent

    /** The going rent for a house: what the town would let it for (its size, the market, the land under it). */
    static int going(UUID village, Homes.Home h) {
        return Homes.rent(village, h);
    }

    /** What this landlord asks for a house, a day: the going rent by its nature and the town's want of homes, then capped. */
    static int asking(UUID village, Homes.Home h, @Nullable VillageFolkEntity landlord) {
        int going = going(village, h);
        double by = landlord == null ? 1.05 : switch (nature(landlord)) {
            case 1 -> 1.25;
            case -1 -> 0.9;
            default -> 1.05;
        };
        int[] m = HousingMarket.market(village);
        if (m[0] > m[3]) by += 0.1;                                      // more households waiting than houses empty
        int asked = Math.max(1, (int) Math.round(going * by));
        if (landlord != null && nature(landlord) > 0) asked = Math.max(asked, going + 1);   // a grasping one a coin over at the least
        return capped(village, h, asked);
    }

    /**
     * [wpc-let] The rent cap's ceiling on this house, a day: the going rent where the council has capped rents, else none
     * (Integer.MAX_VALUE). The policy lab's housing policies wrap this one method.
     */
    public static int rentCap(UUID village, Homes.Home h) {
        if (LawBook.value(village, LawBook.Law.RENT) != 1) return Integer.MAX_VALUE;
        return Math.max(1, going(village, h));
    }

    /** A rent as asked, held to the cap. */
    public static int capped(UUID village, Homes.Home h, int asked) {
        return Math.min(asked, rentCap(village, h));
    }

    public static String capWords(UUID village) {
        return LawBook.value(village, LawBook.Law.RENT) == 1 ? "Rents are capped at the going rent for each house (the council's law)."
            : "No rent cap: landlords ask what they like.";
    }

    // ------------------------------------------------------------------ the days

    /** Each morning (Homes.payday's turn, after the rents): the weekly buying, the let houses' wear and mending, a cap's sales. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        if (!EconomyEra.capital(v.id())) return;                                 // [eras] not before capital
        UUID id = v.id();
        CompoundTag bk = book(id);
        if (bk.getLong("day") == day) return;
        bk.putLong("day", day);
        for (Homes.Home h : lets(id)) week(level, v, h, day);
        if (Math.floorMod(day + id.hashCode(), WEEK) == 0 || Boolean.TRUE.equals(FORCE_FOR_TESTS)) {
            consider(level, v, day);
            if (LawBook.value(id, LawBook.Law.RENT) == 1) sellUp(level, v, day);
        }
        Accounts.dirty();
    }

    /** A let house's day: a week's wear on its rent day, mending, the tenants' patience. */
    static void week(ServerLevel level, Villages.Village v, Homes.Home h, long day) {
        UUID id = v.id();
        CompoundTag r = rec(id, h);
        if (!r.contains("state")) r.putInt("state", 90);
        if (r.getLong("woreOn") + WEEK > day) return;
        r.putLong("woreOn", day);
        r.putInt("state", Math.max(0, r.getInt("state") - WEAR));
        VillageFolkEntity lord = h.landlord == null ? null : Homes.loaded(id, h.landlord);
        if (lord == null && h.landlord != null && Villages.folkOf(id).stream().noneMatch(a -> a.getUUID().equals(h.landlord))) {
            r.putInt("gone", r.getInt("gone") + 1);
            if (r.getInt("gone") >= 3) { lapse(level, v, h, day, "its landlord, " + h.landlordName + ", is gone from the town"); return; }
        } else r.putInt("gone", 0);
        if (lord != null && r.getInt("state") < MEND_BELOW && !slumLandlord(lord)) mend(level, v, h, lord, r, day);
        List<VillageFolkEntity> household = Homes.loadedMembers(id, h);
        if (!household.isEmpty() && r.getInt("state") < SLUM_AT) complain(level, v, h, household, r, day);
    }

    /** A careful landlord mends a worn house: two planks of the stores at the market's price, a hand paid a day's work. */
    static void mend(ServerLevel level, Villages.Village v, Homes.Home h, VillageFolkEntity lord, CompoundTag r, long day) {
        UUID id = v.id();
        double plank = PriceIndex.each(level, id, Items.OAK_PLANKS);
        int labour = Math.max(1, Wealth.tradeWage(AssistantEntity.StationTask.SMITH, id) / 2);
        int cost = (int) Math.ceil(plank * 2) + labour;
        if (lord.purse() < cost) return;
        VillageFolkEntity hand = handFor(level, v, h, lord);
        if (!Crafts.usePlanks(level, v, 2)) return;
        if (!lord.spend(cost)) return;
        int planks = cost - labour;
        if (MarketMaker.live(id)) MarketMaker.cashIn(id, planks * 100L);
        else Ledger.addCoins(id, planks);
        if (hand != null) hand.earn(labour);
        else Ledger.addCoins(id, labour);                                   // the council's hands, the treasury's
        r.putInt("state", Math.min(100, r.getInt("state") + 35));
        r.putInt("complaints", 0);
        Accounts.add(r, "spent", cost);
        Villages.tell(id, day, lord.displayNameCap() + " had " + Homes.address(id, v, h) + " mended (" + cost + Homes.coins(cost) + ")"
            + (hand == null ? "" : ", " + hand.displayNameCap() + " at the work"));
    }

    @Nullable
    static VillageFolkEntity handFor(ServerLevel level, Villages.Village v, Homes.Home h, VillageFolkEntity lord) {
        VillageFolkEntity best = null;
        double bd = Double.MAX_VALUE;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f == lord || f.isBaby() || !f.isAlive() || f.stationTask() == AssistantEntity.StationTask.GUARD) continue;
            boolean trade = f.stationTask() == AssistantEntity.StationTask.SMITH || f.stationTask() == AssistantEntity.StationTask.SHOP;
            double d = f.blockPosition().distSqr(h.anchor) / (trade ? 4 : 1);
            if (d < bd) { bd = d; best = f; }
        }
        return best;
    }

    /** Tenants in a worn house: they say so, think less of their landlord, and after enough of it give notice. */
    static void complain(ServerLevel level, Villages.Village v, Homes.Home h, List<VillageFolkEntity> household, CompoundTag r, long day) {
        UUID id = v.id();
        int n = r.getInt("complaints") + 1;
        r.putInt("complaints", n);
        VillageFolkEntity voice = null;
        for (VillageFolkEntity f : household) {
            if (f.isBaby()) continue;
            if (voice == null) voice = f;
            if (h.landlord != null) f.life().feel(h.landlord, h.landlordName, -3);
            f.persona().remember(day, "the house leaks and " + h.landlordName + " won't see to it", 2);
        }
        if (voice == null) return;
        FolkTalk.speak(voice, FolkTalk.pick(level.getRandom(),
            "The roof's letting the weather in. " + h.landlordName + " says it'll keep.",
            "We pay " + h.landlordName + " every week and the door still won't shut.",
            "Damp in the walls, draught in the windows. Rent on time, mind.",
            "I've asked " + h.landlordName + " three times about the boards. Three.",
            "A landlord who collects on rent day and vanishes the other six.",
            "If this house were a horse they'd have shot it."));
        Villages.tell(id, day, Homes.names(household) + " complained of the state of " + Homes.address(id, v, h) + ", let by " + h.landlordName);
        if (n >= NOTICE_AFTER) moveOut(level, v, h, household, day, "the state of the house");
    }

    /** A household gives notice and goes: off the house's books, to find another (not this one again for a fortnight). */
    static void moveOut(ServerLevel level, Villages.Village v, Homes.Home h, List<VillageFolkEntity> household, long day, String why) {
        UUID id = v.id();
        String where = Homes.address(id, v, h);
        CompoundTag shun = Accounts.sub(book(id), "shun");
        for (VillageFolkEntity f : household) {
            shun.putLong(f.getUUID() + "|" + h.anchor.asLong(), day + 14);
            f.persona().remember(day, "we left " + where + ": " + why, 4);
        }
        h.members.clear();
        int owed = h.owed;
        Homes.vacate(id, h, household.isEmpty() ? null : household.get(0));
        rec(id, h).putInt("complaints", 0);
        if (owed > 0) Villages.tell(id, day, "they left owing " + h.landlordName + " " + owed + Homes.coins(owed));
        Villages.tell(id, day, Homes.names(household) + " gave " + h.landlordName + " notice and left " + where + ": " + why);
    }

    /** Is this household keeping clear of a house it walked out of lately? */
    static boolean shuns(UUID village, Homes.Home h, List<VillageFolkEntity> household) {
        if (!Homes.folkLet(h) || household.isEmpty()) return false;
        CompoundTag shun = Accounts.sub(book(village), "shun");
        long day = LandValue.today();
        for (VillageFolkEntity f : household) if (shun.getLong(f.getUUID() + "|" + h.anchor.asLong()) > day) return true;
        return false;
    }

    // ------------------------------------------------------------------ rent day

    /**
     * A tenant household's payday in a folk-let house (Homes.payday): on its rent day, a week's rent and anything owed out of
     * its purses into the landlord's; what it cannot pay is arrears; three weeks behind, the court.
     */
    static void payday(ServerLevel level, Villages.Village v, Homes.Home h, List<VillageFolkEntity> household, long day) {
        UUID id = v.id();
        if (h.since < 0) h.since = day;
        if (h.rent <= 0) h.rent = asking(id, h, h.landlord == null ? null : Homes.loaded(id, h.landlord));
        int cap = rentCap(id, h);
        if (h.rent > cap) h.rent = cap;                                    // a cap passed: the rent comes down to it
        if (Math.floorMod(day - h.since, WEEK) != 0 || day == h.since) { Homes.save(id, h); return; }
        VillageFolkEntity lord = h.landlord == null ? null : Homes.loaded(id, h.landlord);
        if (lord == null) { Homes.save(id, h); return; }                   // away: collected when it is about
        int due = WEEK * h.rent + h.owed;
        int paid = Homes.take(household, h, due);
        if (paid > 0) lord.earn(paid);
        h.owed = due - paid;
        CompoundTag r = rec(id, h);
        Accounts.add(r, "collected", paid);
        Accounts.add(book(id), "collectedAll", paid);
        r.putLong("lastPaid", paid);
        if (h.owed >= COURT_WEEKS * WEEK * Math.max(1, h.rent) && !r.getBoolean("toCourt")) toCourt(level, v, h, household, lord, day);
        Homes.save(id, h);
        if (paid > 0 && level.getRandom().nextInt(3) == 0) {
            FolkTalk.speak(lord, FolkTalk.pick(level.getRandom(), "Rent day. The best day of the week, in my book.",
                "Bricks and mortar. Better than the bank, and the bank knows it.", "Another week's rent in. Houses don't argue.",
                "Collected. They grumble, but they pay.", "A house earns while you sleep. Remember that.", "Rent's in. Roof's on. Everyone's happy."));
        }
    }

    /** Three weeks behind: the landlord takes the tenant to the town's court. */
    static void toCourt(ServerLevel level, Villages.Village v, Homes.Home h, List<VillageFolkEntity> household, VillageFolkEntity lord, long day) {
        UUID id = v.id();
        VillageFolkEntity tenant = null;
        for (VillageFolkEntity f : household) if (!f.isBaby()) { tenant = f; break; }
        if (tenant == null) return;
        rec(id, h).putBoolean("toCourt", true);
        String key = lord.getUUID() + "|" + tenant.getUUID();
        Villages.tell(id, day, lord.displayNameCap() + " took " + tenant.displayNameCap() + " to court over " + h.owed + Homes.coins(h.owed)
            + " of rent owed on " + Homes.address(id, v, h));
        if (PlayerLeader.leaderId(id) != null && !Docket.has(id, Docket.Kind.DISPUTE, key)) {
            CompoundTag c = Docket.post(level, id, Docket.Kind.DISPUTE, key, lord.displayNameCap() + " and " + tenant.displayNameCap() + ": arrears",
                lord.displayNameCap() + " wants " + tenant.displayNameCap() + "'s household out of " + Homes.address(id, v, h) + " for " + h.owed
                    + " coins of rent owed. " + tenant.displayNameCap() + " says the house isn't worth the rent asked.", 2);
            c.putString("a", lord.getUUID().toString());
            c.putString("an", lord.displayNameCap());
            c.putString("b", tenant.getUUID().toString());
            c.putString("bn", tenant.displayNameCap());
            c.putString("about", "arrears");
            c.putLong("anchor", h.anchor.asLong());
            return;
        }
        // No player leads: the hall rules on it. A generous hall, or a landlord who let the house go, splits it; else out.
        String opt = Homes.generous(id) || rec(id, h).getInt("state") < SLUM_AT ? "split" : "a";
        ruled(level, v, h, opt, day);
    }

    /** The docket's ruling on arrears (Docket.apply): for the landlord, the tenant, or split. */
    public static void ruled(ServerLevel level, Villages.Village v, CompoundTag c, String opt) {
        Homes.Home h = Homes.homes(v.id()).get(c.getLong("anchor"));
        if (h != null && Homes.folkLet(h)) ruled(level, v, h, opt, level.getDayTime() / 24000L);
    }

    static void ruled(ServerLevel level, Villages.Village v, Homes.Home h, String opt, long day) {
        UUID id = v.id();
        List<VillageFolkEntity> household = Homes.loadedMembers(id, h);
        rec(id, h).putBoolean("toCourt", false);
        switch (opt) {
            case "a" -> {
                Villages.tell(id, day, "the court found for " + h.landlordName + ": " + Homes.names(household) + " put out of " + Homes.address(id, v, h));
                Accounts.add(book(id), "evictions", 1);
                if (!household.isEmpty()) moveOut(level, v, h, household, day, "evicted for arrears");
            }
            case "b" -> {
                Villages.tell(id, day, "the court found for the tenants of " + Homes.address(id, v, h) + ": " + h.owed + " coins of arrears written off");
                h.owed = 0;
            }
            default -> {
                int half = h.owed / 2;
                int got = Homes.take(household, h, half);
                VillageFolkEntity lord = h.landlord == null ? null : Homes.loaded(id, h.landlord);
                if (lord != null && got > 0) lord.earn(got);
                else if (got > 0) household.get(0).earn(got);                    // nobody to take it: back where it came from
                Villages.tell(id, day, "the court split the arrears on " + Homes.address(id, v, h) + ": " + got + " paid, the rest forgiven");
                h.owed = 0;
            }
        }
        Homes.save(id, h);
    }

    // ------------------------------------------------------------------ buying, and selling up

    /** The week's buyers: the well-off who would rather have a house than the bank's rate, the most eager first; only a house the council has to spare. */
    static void consider(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (!Homes.forSale(id) && !Boolean.TRUE.equals(FORCE_FOR_TESTS)) return;
        int houses = 0;
        for (Homes.Home h : Homes.homes(id).values()) if (!Homes.seat(h) && !Flats.isFlat(h)) houses++;
        if (letCount(id) + 1 > Math.max(1, houses / ONE_IN)) return;
        int[] m = HousingMarket.market(id);
        if (m[3] - m[0] < 1 && !Boolean.TRUE.equals(FORCE_FOR_TESTS)) return;   // the council's empty houses are wanted by its own waiting list first
        Homes.Home pick = forSale(level, id);
        if (pick == null) return;
        int price = Homes.price(id, pick);
        VillageFolkEntity best = null;
        double bestScore = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || f.isHired() || f.isShowcase()) continue;
            double s = wants(level, id, f, pick, price);
            if (s > bestScore) { bestScore = s; best = f; }
        }
        if (best != null) buy(level, v, best, pick, price, day);
    }

    /** A house the council has standing empty and would sell: not the hall, a flat, a manor kept for an owner, or one going up. */
    @Nullable
    static Homes.Home forSale(ServerLevel level, UUID village) {
        Homes.Home best = null;
        for (Homes.Home h : Homes.homes(village).values()) {
            if (!h.vacant() || Homes.seat(h) || Flats.isFlat(h) || h.tenure != Homes.Tenure.RENTED || h.landlord != null) continue;
            if (h.structure.equals("manor") || Ledger.raising(village, h.anchor) || HousingMarket.isPrivate(village, h.anchor)) continue;
            if (best == null || Homes.price(village, h) < Homes.price(village, best)) best = h;
        }
        return best;
    }

    /**
     * How keen this folk is to buy this house to let, nought for not at all: well off (or comfortable with a Merchant's heart),
     * sure of the weeks ahead, the price in hand over its keep, fewer than three houses held, and a week's rent over the price
     * beating the bank's rate. The keener the better the yield and the bolder its nature.
     */
    static double wants(ServerLevel level, UUID village, VillageFolkEntity f, Homes.Home h, int price) {
        Wealth.Tier t = Wealth.tier(f);
        boolean merchant = Values.top(f) == Values.Value.WEALTH;
        if (t.ordinal() < Wealth.Tier.WELL_OFF.ordinal() && !(merchant && t == Wealth.Tier.COMFORTABLE)) return 0;
        if (Confidence.of(f) < SURE) return 0;                              // [wpb] a wary folk keeps its savings where they are
        if (heldBy(village, f.getUUID()).size() >= MOST_HOUSES) return 0;
        Homes.Home own = Homes.homeOf(village, f.getUUID());
        if (own != null && own.anchor.equals(h.anchor)) return 0;
        int cash = Math.max(0, f.purse() - Homes.LIVE_ON) + Math.max(0, Bank.balance(f));
        if (cash < price + price / 10) return 0;
        int rent = asking(village, h, f);
        double weekYield = rent * WEEK / (double) Math.max(1, price);
        double bank = Bank.DEPOSIT_BP / 10000.0;
        if (weekYield <= bank) return 0;
        return weekYield / Math.max(0.001, bank) * (merchant ? 1.5 : 1.0) * (1 + Math.max(0, nature(f)) * 0.3)
            * (Confidence.of(f) / 60.0);
    }

    /** It buys: the price out of its purse, then its account, into the treasury; the house its to let. */
    static boolean buy(ServerLevel level, Villages.Village v, VillageFolkEntity f, Homes.Home h, int price, long day) {
        UUID id = v.id();
        int fromPurse = Math.min(price, Math.max(0, f.purse() - Homes.LIVE_ON));
        int need = price - fromPurse;
        if (need > 0 && Bank.balance(f) >= need) Bank.withdraw(id, Bank.state(id), f, need);
        if (f.purse() < price || !f.spend(price)) return false;
        Ledger.addCoins(id, price);
        Economy.houseSold(id, price);
        h.landlord = f.getUUID();
        h.landlordName = f.displayNameCap();
        h.tenure = Homes.Tenure.RENTED;
        h.price = price;
        h.rent = asking(id, h, f);
        h.owed = 0;
        h.toLet = true;
        Homes.save(id, h);
        CompoundTag r = rec(id, h);
        r.putInt("state", 90);
        r.putLong("bought", day);
        r.putInt("paid", price);
        Accounts.add(book(id), "boughtAll", 1);
        String where = Homes.address(id, v, h);
        Villages.tell(id, day, f.displayNameCap() + " bought " + where + " from the council for " + price + Homes.coins(price) + ", to let at "
            + h.rent + Homes.coins(h.rent) + " a day");
        f.persona().remember(day, "I bought " + where + " to let, for " + price + " coins", 6);
        FolkTalk.speak(f, FolkTalk.pick(level.getRandom(), "A house of my own to let. The bank pays a pittance by comparison.",
            "Property. They're not making any more land, you know.", "I've bought the house on " + where + ". Tenants wanted, references preferred.",
            "Money in the bank sits there. Money in a house works.", "A landlord now. My mother would be appalled. Then impressed.",
            "Bought it. Now to find somebody who pays on time."));
        return true;
    }

    /**
     * Under a rent cap: a grasping landlord whose house would let for more without it sells up to the council, one a week
     * at most, at the council's floor price out of the treasury (its tenants stay on as the town's). Rented supply falls.
     */
    static void sellUp(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        for (Homes.Home h : lets(id)) {
            VillageFolkEntity lord = h.landlord == null ? null : Homes.loaded(id, h.landlord);
            if (lord == null || nature(lord) <= 0) continue;
            int going = going(id, h), wanted = Math.max(going + 1, (int) Math.round(going * 1.25));
            if (wanted <= rentCap(id, h)) continue;
            int back = HousingMarket.saleFloor(id, h);
            if (back <= 0 || Ledger.coins(id) < back) continue;
            if (Ledger.takeCoins(id, back) < back) continue;
            lord.earn(back);
            String where = Homes.address(id, v, h);
            h.landlord = null;
            h.landlordName = "";
            h.toLet = false;
            h.rent = Homes.rent(id, h);
            h.price = Homes.price(id, h);
            Homes.save(id, h);
            Accounts.add(book(id), "soldUp", 1);
            Villages.tell(id, day, lord.displayNameCap() + " sold " + where + " back to the council for " + back + Homes.coins(back)
                + ": not worth letting under the rent cap");
            FolkTalk.speak(lord, FolkTalk.pick(level.getRandom(), "Capped rents. I'll put my coin somewhere it's welcome.",
                "Sold up. Let the council fix the roofs at the council's rent.", "A cap on what I can ask but none on what the repairs cost. No.",
                "I've sold the house. Blame the hall.", "Out of property. The bank never told me what to charge.",
                "There goes the rented house. Watch how many more follow."));
            return;
        }
    }

    /** A landlord dead (Lineage.died): the houses it let to its partner, else its eldest grown child, else back to the council. */
    static void died(ServerLevel level, VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null) return;
        List<Homes.Home> held = heldBy(id, f.getUUID());
        if (held.isEmpty()) return;
        long day = level.getDayTime() / 24000L;
        VillageFolkEntity heir = null;
        UUID partner = f.life().partner();
        if (partner != null && level.getEntity(partner) instanceof VillageFolkEntity p && p.isAlive() && p != f) heir = p;
        if (heir == null) for (VillageFolkEntity c : Lineage.children(f)) if (!c.isBaby() && c.isAlive()) { heir = c; break; }
        Villages.Village v = Villages.get(id);
        for (Homes.Home h : held) {
            if (heir == null) {
                if (v != null) lapse(level, v, h, day, f.displayNameCap() + " died with nobody to have it");
                continue;
            }
            h.landlord = heir.getUUID();
            h.landlordName = heir.displayNameCap();
            Homes.save(id, h);
            heir.persona().remember(day, "I have " + f.displayNameCap() + "'s house to let now", 5);
            if (v != null) Villages.tell(id, day, heir.displayNameCap() + " has " + f.displayNameCap() + "'s let house, " + Homes.address(id, v, h) + ", now");
        }
    }

    /** Its landlord gone and nobody to have it: the house goes back to the council, its tenants staying on as the town's. */
    static void lapse(ServerLevel level, Villages.Village v, Homes.Home h, long day, String why) {
        UUID id = v.id();
        String where = Homes.address(id, v, h), was = h.landlordName;
        h.landlord = null;
        h.landlordName = "";
        h.toLet = false;
        h.rent = Homes.rent(id, h);
        h.price = Homes.price(id, h);
        h.owed = 0;
        Homes.save(id, h);
        Villages.tell(id, day, where + " went back to the council: " + why + " (it was let by " + was + ")");
    }

    // ------------------------------------------------------------------ words

    /** A folk's card line as a landlord or a tenant of one, or null. */
    @Nullable
    public static String cardLine(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null) return null;
        List<Homes.Home> held = heldBy(id, f.getUUID());
        if (!held.isEmpty()) {
            int rent = 0, let = 0;
            for (Homes.Home h : held) { if (!h.members.isEmpty()) { rent += h.rent; let++; } }
            return "A landlord: " + held.size() + (held.size() == 1 ? " house" : " houses") + ", " + let + " let, " + rent * WEEK + " a week in rent"
                + (slumLandlord(f) ? " (and not one for repairs)" : "");
        }
        Homes.Home h = Homes.homeOf(id, f.getUUID());
        if (h != null && Homes.folkLet(h)) {
            int state = rec(id, h).getInt("state");
            return "Rents from " + h.landlordName + " at " + h.rent * WEEK + " a week" + (h.owed > 0 ? ", " + h.owed + " behind" : "")
                + (state < SLUM_AT ? "; the house is in a poor way" : "");
        }
        return null;
    }

    /** The Property page's lines on the town's private lets. */
    public static List<String> lines(UUID village) {
        List<String> out = new ArrayList<>();
        CompoundTag bk = book(village);
        List<Homes.Home> all = lets(village);
        int worn = 0;
        for (Homes.Home h : all) if (rec(village, h).getInt("state") < SLUM_AT) worn++;
        out.add(String.format(Locale.ROOT, "%d houses let by folk landlords; %d coins of rent collected in all; %d bought, %d sold up, %d evictions%s",
            all.size(), bk.getLong("collectedAll"), bk.getInt("boughtAll"), bk.getInt("soldUp"), bk.getInt("evictions"),
            worn > 0 ? "; " + worn + " in a poor way" : ""));
        Villages.Village v = Villages.get(village);
        for (Homes.Home h : all) {
            if (out.size() > 8 || v == null) break;
            out.add(Homes.address(village, v, h) + ": " + h.landlordName + "'s, " + (h.members.isEmpty() ? "empty, asking " : "let at ") + h.rent * WEEK
                + "c a week; repair " + rec(village, h).getInt("state") + "%" + (h.owed > 0 ? "; " + h.owed + "c behind" : ""));
        }
        out.add(capWords(village));
        return out;
    }

    // ------------------------------------------------------------------ tests

    public static void forceForTests(@Nullable Boolean on) {
        FORCE_FOR_TESTS = on;
    }

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        book(v.id()).remove("day");
        morning(level, v, day);
    }

    public static boolean buyForTests(ServerLevel level, Villages.Village v, VillageFolkEntity f, net.minecraft.core.BlockPos anchor) {
        Homes.Home h = Homes.homes(v.id()).get(anchor.asLong());
        return h != null && buy(level, v, f, h, Homes.price(v.id(), h), level.getDayTime() / 24000L);
    }

    public static double wantsForTests(ServerLevel level, UUID village, VillageFolkEntity f, net.minecraft.core.BlockPos anchor) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        return h == null ? -1 : wants(level, village, f, h, Homes.price(village, h));
    }

    public static int askingForTests(UUID village, net.minecraft.core.BlockPos anchor, @Nullable VillageFolkEntity lord) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        return h == null ? -1 : asking(village, h, lord);
    }

    public static int goingForTests(UUID village, net.minecraft.core.BlockPos anchor) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        return h == null ? -1 : going(village, h);
    }

    public static void stateForTests(UUID village, net.minecraft.core.BlockPos anchor, int state) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        if (h != null) rec(village, h).putInt("state", state);
    }

    @Nullable
    public static UUID landlordForTests(UUID village, net.minecraft.core.BlockPos anchor) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        return h == null || !Homes.folkLet(h) ? null : h.landlord;
    }

    public static int rentForTests(UUID village, net.minecraft.core.BlockPos anchor) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        return h == null ? -1 : h.rent;
    }

    public static void rentForTests(UUID village, net.minecraft.core.BlockPos anchor, int rent) {
        Homes.Home h = Homes.homes(village).get(anchor.asLong());
        if (h != null) { h.rent = rent; Homes.save(village, h); }
    }
}
