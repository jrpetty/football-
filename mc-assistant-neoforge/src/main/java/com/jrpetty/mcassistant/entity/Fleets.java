package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * [harbour] The town's own fleet: what its council orders at the yard, and how the yard and the harbour works get their makings.
 *
 * <ul>
 * <li><b>Ordered by the council</b> once the town has a stone quay and its slip is free: a merchant ship when there is another
 *     port within reach it has a way by sea to (one at a quay, two at a deep-water port), the biggest kind that fits: its own
 *     harbour's channel (wide enough for her beam and two, deep enough for her draught and one: Port.channel) and the way to
 *     the other port (Voyages.fits: every neck and bend of it), and that the treasury can pay for; a fishing smack if it has
 *     none and the water takes one. A town whose water takes no trading craft orders none, and its trade goes by the road.</li>
 * <li><b>Makings</b> for the yard and the works come out of the town's stores. Short of something, the town says it wants it
 *     (its producers hear: InputWants) and buys it out of another town's stores, the nearest that can spare it, paying that
 *     town out of the works' fund. Nobody has it to sell: the work waits. Nothing is made of coin.</li>
 * </ul>
 */
public final class Fleets {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Fleets() {}

    static final String LAST = "hb.fleet.ordered", WHY = "hb.fleet.why";

    /** [Port.tick] The council looks at its fleet (about once a minute; an order at most every other day). */
    static void council(ServerLevel level, Villages.Village v) {
        if (level.getGameTime() % 1200L >= 200L) return;
        sits(level, v);
    }

    /** [harbour5, HarbourBooks.slept] The council sits while the town sleeps too: an order at most every other day, as awake. */
    static void councilInBooks(ServerLevel level, Villages.Village v) {
        sits(level, v);
    }

    private static void sits(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        String last = Ledger.note(id, LAST);
        if (last != null && !last.isEmpty() && day - Harbours.parse(last) < 2) return;
        ShipClass k = want(level, id);
        if (k == null) return;
        String[] why = new String[1];
        Ships.Ship s = Shipyard.order(level, id, k, null, why);
        if (s != null) {
            Ledger.note(id, LAST, Long.toString(day));
            Ledger.note(id, WHY, "");
            LOG.info("[MCA-HARBOUR] {}: the council ordered {} ({}) at the yard", Villages.name(id), s.name, k.label);
        } else {
            Ledger.note(id, WHY, why[0] == null ? "" : why[0]);
        }
    }

    /** The ship the town wants next (the biggest its water and its trade take, and it can pay for), or null. */
    @Nullable
    static ShipClass want(ServerLevel level, UUID id) {
        int merchants = 0, smacks = 0;
        for (Ships.Ship s : Ships.of(level, id)) {
            if (s.owner != null || s.state == Ships.State.WRECKED) continue;
            if (s.state == Ships.State.YARD) return null;
            if (s.kind == ShipClass.SMACK) smacks++;
            else if (s.kind.built()) merchants++;
        }
        List<UUID> partners = Voyages.partners(level, id);
        int wanted = Port.tier(id) == Port.Tier.PORT ? 2 : 1;
        if (!partners.isEmpty() && merchants < wanted) {
            for (ShipClass k : new ShipClass[]{ ShipClass.MERCHANTMAN, ShipClass.BRIG, ShipClass.CUTTER }) {
                if (!Shipyard.cannot(level, id, k).isEmpty() || !tradeFits(level, id, k, partners)) continue;
                if (Ledger.coins(id) >= k.coins) return k;
            }
        }
        if (smacks == 0 && Shipyard.cannot(level, id, ShipClass.SMACK).isEmpty() && Ledger.coins(id) >= ShipClass.SMACK.coins) return ShipClass.SMACK;
        return null;
    }

    /** Does a ship of this kind fit the way to at least one of these ports (as far as it is sounded: not yet is no)? */
    static boolean tradeFits(ServerLevel level, UUID id, ShipClass k, List<UUID> partners) {
        if (!Voyages.channelFits(id, k)) return false;
        for (UUID p : partners) if (Voyages.fits(level, k, id, p)) return true;
        return false;
    }

    /** The biggest kind this harbour's channel takes, for the yard's word to a player (null: not even a smack). */
    @Nullable
    static ShipClass biggestFor(UUID port) {
        for (ShipClass k : new ShipClass[]{ ShipClass.MERCHANTMAN, ShipClass.BRIG, ShipClass.CUTTER, ShipClass.SMACK }) {
            if (Voyages.channelFits(port, k) && Port.tier(port).ordinal() >= k.tier) return k;
        }
        return null;
    }

    // ------------------------------------------------------------------ makings

    /**
     * So many of a thing for the works: out of the town's stores, else bought out of another town's (the nearest that can
     * spare it over its own reserve), paid out of the fund. False (and the town's want said) if neither. [fix78] Planks they
     * are short of are sawn from their logs first: a quay stood "waiting on the stores for plank" beside two thousand logs.
     */
    static boolean makings(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, Item shown, int n, IntSupplier fund, IntConsumer setFund) {
        if (TownWork.take(level, v, what, n)) return true;
        if (sawn(level, v, what, n)) return true;
        return buy(level, v, shown, n, fund, setFund);
    }

    /** [fix78] So many planks of the stores' logs, sawn and taken (Crafts.planks); false if it is not planks that are wanted. */
    static boolean sawn(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, int n) {
        return what.test(new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS)) && Crafts.planks(level, v, n) && TownWork.take(level, v, what, n);
    }

    /**
     * [harbour5] The same, in the books (the town asleep): so many of one thing out of the stores (all of one kind, so the works'
     * account knows what it holds), else bought out of another town's with the fund. The thing it was, or null (the want said).
     */
    @Nullable
    static Item makingsKind(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, Item shown, int n, IntSupplier fund, IntConsumer setFund) {
        Item k = HarbourBooks.takeKind(level, v, what, n);
        if (k != null) return k;
        return buy(level, v, shown, n, fund, setFund) ? shown : null;
    }

    /** So many of a thing bought out of another town's stores for the works, paid out of the fund (the want said first). */
    private static boolean buy(ServerLevel level, Villages.Village v, Item shown, int n, IntSupplier fund, IntConsumer setFund) {
        InputWants.want(v.id(), shown, n);
        int f = fund.getAsInt();
        if (f <= 0) return false;
        // [organic] Bought of another town's stores (TownImports: out of its chests, its coin into its treasury), paid out of the
        // works' fund: the fund's coin goes back into the treasury to pay with, and what was not spent comes out again.
        int price = Math.max(1, Market.askLot(level, v.id(), new ItemStack(shown), n));
        if (price > f) return false;
        Ledger.addCoins(v.id(), price);
        TownImports.Bought got = TownImports.buy(level, v, shown, n, price, 1, false);
        if (got.lots() <= 0) {
            Ledger.takeCoins(v.id(), price);
            return false;
        }
        setFund.accept(f - got.coins());
        if (got.coins() < price) Ledger.takeCoins(v.id(), price - got.coins());
        Villages.forgetStock();
        LOG.info("[MCA-HARBOUR] {} bought {} {} for its works of {} for {} coin", Villages.name(v.id()), n, new ItemStack(shown).getHoverName().getString(), got.from(), got.coins());
        return true;
    }

    /** Tests: the ship the council would order now. */
    @Nullable
    public static ShipClass wantForTests(ServerLevel level, UUID id) {
        return want(level, id);
    }

    /** Tests: the council's look at its fleet now (no waiting for its hour): the ship ordered, or null. */
    @Nullable
    public static Ships.Ship councilNowForTests(ServerLevel level, UUID id) {
        ShipClass k = want(level, id);
        if (k == null) return null;
        String[] why = new String[1];
        return Shipyard.order(level, id, k, null, why);
    }
}
