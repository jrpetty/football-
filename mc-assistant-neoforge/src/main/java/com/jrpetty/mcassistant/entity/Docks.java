package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.CargoCraneBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [harbour] Working a ship's cargo at the wharf. The docker at the crane lowers the hook through her hatch, brings a lot up
 * out of her hold in the cargo net, swings it across and sets it down on the wharf; a second docker rolls it up the wharf
 * to the warehouse (a cask on his shoulder), where it goes into the town's stores. Loading is the same the other way: the
 * lots for her next port (a deal's shipment, her own trade) come down from the warehouse and are swung aboard into her
 * chests and barrels. A lot is one stack; the crane takes a lot every eight seconds. A port with no crane (a quay not yet
 * built: a ship of another town's calling) has its dockers carry the lots over the gangplank instead, slower.
 *
 * <p>What a ship lands is real: it comes out of her hold's chests (a lot a player has taken out of her hold is short, and
 * the books say so), and a deal's shipment is settled (Shipments.delivered) when the last of it is ashore.
 */
public final class Docks {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Docks() {}

    static final String CRANE = "harbour/crane", CARRY = "harbour/carry";

    /** Lots landed so far, by shipment, till the last of each is ashore. */
    private static final Map<String, List<ItemStack>> LANDED = new HashMap<>();
    /** Tests: the crane's time not waited for. */
    private static volatile boolean quick;

    public static void resetForTests() {
        LANDED.clear();
    }

    public static void quickForTests(boolean on) {
        quick = on;
    }

    /** Her dockers: so many hands, each carrying one lot (a stack) a trip. */
    static final int HANDS = 3;

    static String hand(int i) {
        return "harbour/dock" + i;
    }

    static boolean forHere(Ships.Ship s, Ships.Lot l) {
        return s.port != null && s.port.equals(l.to);
    }

    /** [harbour5] May this lot be taken on here: not one kept for her in another port's stores (she loads it there)? */
    static boolean loadsHere(Ships.Ship s, Ships.Lot l) {
        return !Voyages.kept(l) || l.from == null || l.from.equals(s.port);
    }

    /** [harbour5] Has anything of this shipment come ashore yet (its last lot not landed)? */
    static boolean landedAny(String shipment) {
        return LANDED.containsKey(shipment);
    }

    /** Lots still to come out of her here (aboard, on the wharf, in hand), and to go into her (not yet aboard). */
    static int[] left(Ships.Ship s) {
        int out = 0, in = 0;
        for (Ships.Lot l : s.cargo) {
            if (forHere(s, l)) { if (l.stage == Ships.Lot.ABOARD || l.stage == Ships.Lot.ON_WHARF_OUT || l.stage == Ships.Lot.CARRIED_ASHORE) out++; }
            else if (l.stage != Ships.Lot.ABOARD && loadsHere(s, l)) in++;
        }
        return new int[]{ out, in };
    }

    /** Has the work on her here been done (nothing to land, nothing to load: her manifest stowed)? */
    static boolean done(ServerLevel level, Ships.Ship s) {
        int[] l = left(s);
        return l[0] == 0 && l[1] == 0;
    }

    static String doing(ServerLevel level, Ships.Ship s) {
        int[] l = left(s);
        if (l[0] > 0) {
            int all = Math.max(s.landTotal, l[0]);
            return "unloading: " + (all - l[0]) + " of " + all + " lots landed";
        }
        if (l[1] > 0) {
            int all = 0;
            for (Ships.Lot x : s.cargo) if (!forHere(s, x)) all++;
            return "loading: " + (all - l[1]) + " of " + all + " lots stowed";
        }
        return "lying at her berth";
    }

    /**
     * One turn of the work on her at her berth. Her dockers (three hands of the town's) each carry a lot a trip: landing,
     * out of her hold at the gangplank (or off the wharf where the crane set it down) and up to the warehouse door, into
     * the stores; loading, out of the stores at the warehouse door and down the quay, up the gangplank into her hold (or onto
     * the wharf under the crane, which swings it in through her hatch). The crane lifts one lot at a time, eight seconds a lift.
     * Nothing leaves the stores or her hold till a hand takes it; nothing is in the other till it is carried in.
     */
    static void work(ServerLevel level, Villages.Village v, Ships.Ship s) {
        if (s.port == null || s.state != Ships.State.MOORED) return;
        long now = level.getGameTime();
        BlockPos craneAt = s.berth == 0 ? Port.crane(level, s.port) : null;
        CargoCraneBlockEntity crane = craneAt != null && level.getBlockEntity(craneAt) instanceof CargoCraneBlockEntity c ? c : null;
        BlockPos hatch = Ships.place(s, s.plan().hatch[0], 0, s.plan().mainDeck + 1);
        BlockPos landing = Port.landing(level, s.port);
        if (crane != null && landing == null) crane = null;
        BlockPos[] gw = Ships.gangwayPlaces(level, s);
        BlockPos plank = gw != null ? gw[0] : hatch;
        BlockPos door = Port.warehouseDoor(level, s.port);
        if (door == null) {
            List<BlockPos> st = Villages.storeChests(level, s.port);
            door = st.isEmpty() ? v.centre() : st.get(0);
        }
        boolean landingNow = left(s)[0] > 0;
        SHIP_FOR_SHOULDER = s;
        if (done(level, s)) standDown(s);
        // The crane: a lot up out of her hatch onto the wharf, or one off the wharf down into her.
        if (crane != null && (quick || !crane.busy(now))) {
            Ships.Lot up = null, down = null;
            for (Ships.Lot l : s.cargo) {
                if (up == null && forHere(s, l) && l.stage == Ships.Lot.ABOARD) up = l;
                if (down == null && !forHere(s, l) && l.stage == Ships.Lot.ON_WHARF_IN) down = l;
            }
            Ships.Lot lot = up != null ? up : landingNow ? null : down;
            String job = lot == up ? "landing " + s.name + "'s cargo" : "loading " + s.name;
            if (lot != null && (TownJobs.atWork(level, v, CRANE, craneAt, job)
                || TownJobs.crewOf(level, v, CRANE) == null && reach(level, v, s, HANDS, craneAt, job))) {   // none of the town's at the crane: one of hers
                if (lot == up) {
                    lot.want = lot.stack.getCount();
                    int got = takeFromHold(level, s, lot.stack, lot.want);
                    lot.stack = lot.stack.copyWithCount(got);
                    lot.aboard = false;
                    lot.stage = Ships.Lot.ON_WHARF_OUT;
                    lift(crane, now, hatch.below(), landing, got > 0 ? lot.stack : new ItemStack(net.minecraft.world.item.Items.BARREL));
                } else {
                    stow(level, s, lot);
                    lift(crane, now, landing, hatch.below(), lot.stack);
                }
                level.playSound(null, hatch, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.8F, 0.8F);
                Ships.dirty();
            }
        }
        // The dockers.
        for (int i = 0; i < HANDS; i++) {
            Ships.Lot l = null;
            for (Ships.Lot x : s.cargo) if (x.gang == i) { l = x; break; }
            if (l == null) l = assign(s, i, crane != null, landingNow);
            if (l == null) {
                VillageFolkEntity f = TownJobs.crewOf(level, v, hand(i));
                if (f != null && f.getItemBySlot(EquipmentSlot.MAINHAND).is(net.minecraft.world.item.Items.BARREL)) f.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                continue;
            }
            step(level, v, s, l, i, crane != null ? landing : plank, door, crane != null);
        }
        Ships.dirty();
    }

    /** Her own company working her cargo for want of the town's dockers: crew member's id -> the place it is going. */
    private static final Map<UUID, BlockPos> SHIPHANDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Is this one of a ship's company carrying her cargo (her post-keeping leaves it to it)? */
    static boolean carrying(UUID crew) {
        return SHIPHANDS.containsKey(crew);
    }

    /** The one doing hand i's trips: the town's docker, or (none to be had) one of her own company. */
    @Nullable
    static VillageFolkEntity who(ServerLevel level, Villages.Village v, Ships.Ship s, int i) {
        VillageFolkEntity f = TownJobs.crewOf(level, v, hand(i));
        if (f != null) return f;
        List<VillageFolkEntity> company = ShipCrew.about(level, s);
        // Her hands only (the captain keeps the quarterdeck): the last of her company first.
        int k = company.size() - 1 - i;
        return k >= 1 ? company.get(k) : null;
    }

    /**
     * Is a hand at this spot for hand i's next leg? The town's docker is called (TownJobs); with none to be had (a town with
     * no fit hand free), one of her own company walks there instead: her hands work her cargo themselves.
     */
    static boolean reach(ServerLevel level, Villages.Village v, Ships.Ship s, int i, BlockPos at, String what) {
        if (TownJobs.atWork(level, v, hand(i), at, what)) return true;
        if (TownJobs.crewOf(level, v, hand(i)) != null) return false;           // the town's docker on its way
        long t = level.getDayTime() % 24000L;
        if (t >= 12500L && t < 23500L) return false;                            // by day
        VillageFolkEntity f = who(level, v, s, i);
        if (f == null) return false;
        SHIPHANDS.put(f.getUUID(), at);
        if (f.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(at)) < 3.0 * 3.0) return true;
        if (f.isPassenger()) f.stopRiding();
        if (f.getNavigation().isDone()) f.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.6);
        return false;
    }

    /** Her company back to their posts (the work on her done, or she is sailing). */
    static void standDown(Ships.Ship s) {
        for (UUID u : s.crew) SHIPHANDS.remove(u);
    }

    /** The next lot for a hand that has none: landing first (her hold, or the wharf under the crane), then loading. */
    @Nullable
    static Ships.Lot assign(Ships.Ship s, int i, boolean crane, boolean landingNow) {
        for (Ships.Lot l : s.cargo) {
            if (l.gang >= 0) continue;
            boolean take = landingNow ? forHere(s, l) && (crane ? l.stage == Ships.Lot.ON_WHARF_OUT : l.stage == Ships.Lot.ABOARD)
                : !forHere(s, l) && l.stage == Ships.Lot.PLANNED && loadsHere(s, l);
            if (take) {
                l.gang = i;
                return l;
            }
        }
        return null;
    }

    /** One leg of a hand's trip with its lot. */
    static void step(ServerLevel level, Villages.Village v, Ships.Ship s, Ships.Lot l, int i, BlockPos ship, BlockPos door, boolean crane) {
        String h = hand(i);
        switch (l.stage) {
            case Ships.Lot.ABOARD -> {                                          // out of her hold at the gangplank (no crane)
                if (!reach(level, v, s, i, ship, "carrying " + s.name + "'s cargo ashore")) return;
                l.want = l.stack.getCount();
                int got = takeFromHold(level, s, l.stack, l.want);
                l.stack = l.stack.copyWithCount(got);
                l.aboard = false;
                l.stage = Ships.Lot.CARRIED_ASHORE;
                shoulder(level, v, h, l.stack);
            }
            case Ships.Lot.ON_WHARF_OUT -> {                                    // off the wharf where the crane set it down
                if (!reach(level, v, s, i, ship, "carrying " + s.name + "'s cargo up the wharf")) return;
                l.stage = Ships.Lot.CARRIED_ASHORE;
                shoulder(level, v, h, l.stack);
            }
            case Ships.Lot.CARRIED_ASHORE -> {                                  // up to the warehouse, into the stores
                if (!reach(level, v, s, i, door, "rolling a cask up to the warehouse")) return;
                l.gang = -1;
                shoulder(level, v, h, ItemStack.EMPTY);
                settle(level, s, l, l.stack.copy(), Math.max(l.want, l.stack.getCount()), true);
            }
            case Ships.Lot.PLANNED -> {                                         // out of the stores at the warehouse door
                if (!reach(level, v, s, i, door, "fetching " + s.name + "'s cargo out of the warehouse")) return;
                if (!pickUp(level, v, s, l)) {
                    l.gang = -1;
                    return;
                }
                l.stage = Ships.Lot.CARRIED_ABOARD;
                shoulder(level, v, h, l.stack);
            }
            case Ships.Lot.CARRIED_ABOARD -> {                                  // down the quay: up the gangplank, or under the crane
                if (!reach(level, v, s, i, ship, crane ? "bringing a lot down to the crane" : "carrying a lot up " + s.name + "'s gangplank")) return;
                l.gang = -1;
                shoulder(level, v, h, ItemStack.EMPTY);
                if (crane) {
                    l.stage = Ships.Lot.ON_WHARF_IN;
                } else {
                    stow(level, s, l);
                    level.playSound(null, ship, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.8F, 0.8F);
                }
            }
            default -> l.gang = -1;
        }
        Ships.dirty();
    }

    /**
     * A lot taken out of the stores for her: her own trade's as far as the stores have it (and paid for to the town at the
     * price on her manifest, pro rata), [harbour5] a deal's load kept for her in the stores taken out now, as it is lifted (what
     * the stores no longer hold is short: a part lot, and the books say so), a player's freight as he handed it over. False
     * (and the lot struck off her manifest) if the stores have none of it.
     */
    static boolean pickUp(ServerLevel level, Villages.Village v, Ships.Ship s, Ships.Lot l) {
        if (l.reserved && l.stage == Ships.Lot.PLANNED) return lift(level, v, s, l);
        if (!"own".equals(l.shipment)) return true;
        Item it = l.stack.getItem();
        int want = Math.max(1, l.want > 0 ? l.want : l.stack.getCount());
        int have = Market.stock(level, s.port, st -> st.is(it) && st.isComponentsPatchEmpty());
        int n = Math.min(want, have);
        int cost = l.cost * n / want;
        if (n > 0 && !Voyages.purseIs(s, l.from) && Voyages.purseCoins(level, s) < cost) {
            Ships.log(s, Ships.day(level), "could not pay for " + words(l.stack) + ": left in the stores");
            s.cargo.remove(l);
            return false;
        }
        if (n <= 0 || !TownWork.take(level, v, st -> st.is(it) && st.isComponentsPatchEmpty(), n)) {
            Ships.log(s, Ships.day(level), "no " + words(l.stack) + " in the stores for her: struck off her manifest");
            s.cargo.remove(l);
            return false;
        }
        Villages.forgetStock();
        Voyages.outOfPurse(level, s, l.from, cost, "cargo");                  // paid for as it is taken (her owner's books on credit if short)
        if (n < want) Ships.log(s, Ships.day(level), "took on " + n + " of the " + want + " " + words(l.stack) + " on her manifest (the stores had no more)");
        l.cost = cost;
        l.value = l.value * n / want;
        l.stack = new ItemStack(it, n);
        return true;
    }

    /**
     * [harbour5] A deal's lot lifted out of its sender's stores, where it was kept for her: the lot's goods leave the stores only
     * now. Its own keeping set aside first (it is the one being taken), what the stores hold of it over what is kept for her other
     * lots is what there is: all of it, a part (the rest gone from the stores meanwhile: a part lot, logged), or none (struck off
     * her manifest; a shipment with nothing of it carried is settled lost, with nothing: nothing left the stores).
     */
    static boolean lift(ServerLevel level, Villages.Village v, Ships.Ship s, Ships.Lot l) {
        ItemStack like = l.stack.copy();
        java.util.function.Predicate<ItemStack> same = st -> ItemStack.isSameItemSameComponents(st, like);
        int want = Math.max(1, l.want > 0 ? l.want : l.stack.getCount());
        UUID from = l.from != null ? l.from : s.port;
        Villages.Village sender = from == null ? v : Villages.get(from);
        if (sender == null) sender = v;
        l.stage = Ships.Lot.CARRIED_ABOARD;                                 // its own keeping off while it is counted and taken
        Villages.forgetStock();
        int have = Market.stock(level, sender.id(), same);                   // less what is kept for her other lots
        int n = Math.min(want, Math.max(0, have));
        while (n > 0 && !TownWork.take(level, sender, same, n)) n--;          // all of it, else as much as will come
        l.stage = Ships.Lot.PLANNED;
        l.reserved = false;                                                  // in hand now: no longer the stores'
        Villages.forgetStock();
        if (n <= 0) {
            Ships.log(s, Ships.day(level), "no " + words(l.stack) + " left in " + Villages.name(sender.id()) + "'s stores for the deal's load: struck off her manifest");
            LOG.info("[MCA-HARBOUR] {}: a deal's lot of {} {} short at loading: none left in {}'s stores; struck off", s.name, want, words(l.stack), Villages.name(sender.id()));
            s.cargo.remove(l);
            Voyages.struck(level, s, l, "none of it was left in the stores when " + s.name + " loaded");
            return false;
        }
        if (n < want) {
            Ships.log(s, Ships.day(level), "took on " + n + " of the " + want + " " + words(l.stack) + " of a deal's load (the rest was gone from the stores)");
            LOG.info("[MCA-HARBOUR] {}: a deal's lot short at loading: {} of {} {} in {}'s stores", s.name, n, want, words(l.stack), Villages.name(sender.id()));
        }
        l.stack = like.copyWithCount(n);
        return true;
    }

    /** Into her hold (what has no room goes back ashore); aboard. */
    static void stow(ServerLevel level, Ships.Ship s, Ships.Lot l) {
        ItemStack left = intoHold(level, s, l.stack.copy());
        stowedShort(level, s, l, left);
        l.aboard = true;
        l.stage = Ships.Lot.ABOARD;
        if (l.to == null) l.to = s.dest;
        Voyages.noteOut(s, l.stack);
    }

    private static Ships.Ship SHIP_FOR_SHOULDER;

    /** A hand with what it carries on its shoulder (shown in its hand; nothing it could drop: the goods are the lot's). */
    static void shoulder(ServerLevel level, Villages.Village v, String h, ItemStack what) {
        VillageFolkEntity f = TownJobs.crewOf(level, v, h);
        if (f == null && SHIP_FOR_SHOULDER != null) f = who(level, v, SHIP_FOR_SHOULDER, Integer.parseInt(h.substring(h.length() - 1)));
        if (f == null) return;
        f.setDropChance(EquipmentSlot.MAINHAND, 0F);
        // [organic] A prop of what it carries (for show: never dropped, never stored); the goods themselves are the lot's.
        f.setItemSlot(EquipmentSlot.MAINHAND, what.isEmpty() ? ItemStack.EMPTY : Leisure.prop(what.getItem()));
    }

    /** Her ground let go mid-work: hands let go of their lots (the goods stay the lot's: the books finish the job). */
    static void dropHands(ServerLevel level, Ships.Ship s) {
        for (Ships.Lot l : s.cargo) l.gang = -1;
    }

    /**
     * [harbour] A lot come ashore here (what of it came out of her hold): into the warehouse (or the stores), and settled.
     * Her own trade's lot is sold to the port at its price (paid into her purse; her earnings the difference from what she
     * paid for it where she took it on); a smack's catch goes to the fish market; a deal's load is delivered to its buyer
     * when the last of it is ashore, and the sender pays her freight. Nothing comes ashore that did not come out of her.
     */
    static void settle(ServerLevel level, Ships.Ship s, Ships.Lot lot, ItemStack ashore, int want, boolean warehouse) {
        int got = ashore.getCount();
        lot.aboard = false;
        s.cargo.remove(lot);
        UUID port = s.port;
        if (got < want) Ships.log(s, Ships.day(level), "landed " + got + " of " + want + " " + words(lot.stack) + " (the rest gone from her hold)");
        if (got > 0) Voyages.noteIn(s, ashore);
        if (lot.shipment.equals("own")) {
            if (got > 0) {
                ItemStack left = warehouse ? intoWarehouse(level, port, ashore.copy()) : ashore.copy();
                if (!left.isEmpty()) Market.intoStores(level, port, left);
                Villages.forgetStock();
            }
            int pay = lot.value * got / Math.max(1, want), cost = lot.cost * got / Math.max(1, want);
            int paid = Voyages.intoPurse(level, s, port, pay, "trade");
            earn(level, s, paid - cost);
        } else if (lot.shipment.equals("catch")) {
            landCatch(level, s, ashore);
        } else if (lot.shipment.startsWith(Voyages.FREIGHT)) {
            // A player's freight: kept at the harbour office here for him (the harbourmaster, or her company, hands it over).
            try {
                UUID owner = UUID.fromString(lot.shipment.substring(Voyages.FREIGHT.length()));
                Ships.parcel(level, owner, port, ashore);
                net.minecraft.server.level.ServerPlayer pl = level.getServer().getPlayerList().getPlayer(owner);
                if (pl != null) pl.displayClientMessage(net.minecraft.network.chat.Component.literal("Your freight is in at " + Villages.name(port)
                    + " on the " + s.name + ": " + got + " " + words(lot.stack) + ". Ask the harbourmaster there."), false);
            } catch (IllegalArgumentException ignored) { }
        } else {
            LANDED.computeIfAbsent(lot.shipment, k -> new ArrayList<>()).add(ashore);
            boolean more = false;
            for (Ships.Lot l : s.cargo) if (l.shipment.equals(lot.shipment) && l.aboard) more = true;
            if (!more) {
                List<ItemStack> all = LANDED.remove(lot.shipment);
                try {
                    UUID id = UUID.fromString(lot.shipment);
                    Shipments.Shipment sh = Shipments.get(id);
                    Shipments.delivered(level, id, all == null ? List.of() : all);
                    // Her freight: two coin a lot, paid by the sender (nothing moves when she is the sender's own town's ship).
                    int freight = Math.max(1, all == null ? 0 : all.size()) * 2;
                    UUID sender = sh != null ? sh.from() : lot.from;
                    earn(level, s, sender == null ? 0 : Voyages.intoPurse(level, s, sender, freight, "freight"));
                } catch (IllegalArgumentException ignored) { }
            }
        }
    }

    private static void lift(CargoCraneBlockEntity crane, long now, BlockPos from, BlockPos to, ItemStack load) {
        BlockPos c = crane.getBlockPos();
        crane.lift(now, from.getX() - c.getX(), from.getY() - c.getY(), from.getZ() - c.getZ(), to.getX() - c.getX(), to.getY() - c.getY(),
            to.getZ() - c.getZ(), load);
    }

    /** Her earnings: the owner's (or the town's), shared with her shareholders. */
    static void earn(ServerLevel level, Ships.Ship s, int coin) {
        // [harbour] Her earnings: what came into her purse (her owner's books, or her town's treasury: Voyages.intoPurse)
        // over what she paid out. Her shareholders' parts are paid out of that purse: no coin is made here.
        s.earned += coin;
        if (coin <= 0) return;
        for (Map.Entry<UUID, Integer> e : s.shares.entrySet()) {
            int part = coin * e.getValue() / 100;
            if (part <= 0) continue;
            int paid = Voyages.outOfPurse(level, s, null, part, "shares");
            if (paid > 0) ShipShares.owe(e.getKey(), paid);
        }
    }

    /** No room in her hold for all of a lot: the rest back into the stores of the port it came from, and what she paid for it back. */
    static void stowedShort(ServerLevel level, Ships.Ship s, Ships.Lot lot, ItemStack left) {
        if (left.isEmpty()) return;
        int all = lot.stack.getCount();
        UUID back = lot.from != null && lot.shipment.equals("own") ? lot.from : s.port;
        Market.intoStores(level, back, left);
        if (lot.shipment.equals("own") && lot.cost > 0 && all > 0) {
            int refund = lot.cost * left.getCount() / all;
            Voyages.refund(level, s, back, refund);
            lot.cost -= refund;
            lot.value = lot.value * (all - left.getCount()) / all;
        }
        lot.stack = lot.stack.copyWithCount(all - left.getCount());
    }

    // ------------------------------------------------------------------ [harbour] her hold in the books

    private static net.minecraft.world.SimpleContainer box(ServerLevel level, net.minecraft.nbt.CompoundTag t) {
        net.minecraft.core.NonNullList<ItemStack> l = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        net.minecraft.world.ContainerHelper.loadAllItems(t, l, level.registryAccess());
        net.minecraft.world.SimpleContainer c = new net.minecraft.world.SimpleContainer(27);
        for (int i = 0; i < 27; i++) c.setItem(i, l.get(i));
        return c;
    }

    private static void back(ServerLevel level, net.minecraft.nbt.CompoundTag t, net.minecraft.world.SimpleContainer c) {
        net.minecraft.core.NonNullList<ItemStack> l = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        for (int i = 0; i < 27; i++) l.set(i, c.getItem(i));
        t.remove("Items");
        net.minecraft.world.ContainerHelper.saveAllItems(t, l, true, level.registryAccess());
    }

    /** Take so many of a thing out of her hold as the books keep it (she is not blocks): how many came out. */
    static int takeFromBooks(ServerLevel level, Ships.Ship s, ItemStack like, int n) {
        int got = 0;
        for (int[] h : s.plan().holds) {
            if (got >= n) break;
            net.minecraft.nbt.CompoundTag t = s.stowed.get(ShipDesign.pack(h[0], h[1], h[2]));
            if (t == null) continue;
            net.minecraft.world.SimpleContainer c = box(level, t);
            for (int i = 0; i < 27 && got < n; i++) {
                ItemStack st = c.getItem(i);
                if (!ItemStack.isSameItemSameComponents(st, like)) continue;
                int take = Math.min(n - got, st.getCount());
                st.shrink(take);
                got += take;
            }
            back(level, t, c);
        }
        if (got > 0) Ships.dirty();
        return got;
    }

    /** Put this into her hold as the books keep it; what would not fit. */
    static ItemStack intoBooks(ServerLevel level, Ships.Ship s, ItemStack stack) {
        ItemStack left = stack.copy();
        for (int[] h : s.plan().holds) {
            if (left.isEmpty()) break;
            net.minecraft.nbt.CompoundTag t = s.stowed.computeIfAbsent(ShipDesign.pack(h[0], h[1], h[2]), k -> new net.minecraft.nbt.CompoundTag());
            net.minecraft.world.SimpleContainer c = box(level, t);
            left = c.addItem(left);
            back(level, t, c);
        }
        Ships.dirty();
        return left;
    }

    /**
     * [harbour] Her port's work done in the books (she lies at a port nobody is near): every lot for here out of her hold
     * and settled into the port's stores, then every lot waiting for her taken aboard. What moves is what is in her hold
     * and in the stores, as at a quay with a crane; only nobody is there to see the dockers do it.
     */
    static void workInBooks(ServerLevel level, Ships.Ship s) {
        if (s.port == null) return;
        Villages.Village v = Villages.get(s.port);
        for (Ships.Lot l : new ArrayList<>(s.cargo)) {
            if (!forHere(s, l)) continue;
            l.gang = -1;
            if (l.stage == Ships.Lot.ABOARD) {
                int want = l.stack.getCount(), got = takeFromBooks(level, s, l.stack, want);
                settle(level, s, l, l.stack.copyWithCount(got), want, false);
            } else if (l.stage == Ships.Lot.ON_WHARF_OUT || l.stage == Ships.Lot.CARRIED_ASHORE) {
                settle(level, s, l, l.stack.copy(), Math.max(l.want, l.stack.getCount()), false);
            }
        }
        for (Ships.Lot l : new ArrayList<>(s.cargo)) {
            if (forHere(s, l) || l.stage == Ships.Lot.ABOARD || !loadsHere(s, l)) continue;
            l.gang = -1;
            if (l.stage == Ships.Lot.PLANNED && (v == null || !pickUp(level, v, s, l))) continue;
            ItemStack left = intoBooks(level, s, l.stack.copy());
            stowedShort(level, s, l, left);
            l.aboard = true;
            l.stage = Ships.Lot.ABOARD;
            if (l.to == null) l.to = s.dest;
            Voyages.noteOut(s, l.stack);
        }
        Ships.dirty();
    }

    /** A smack's catch landed into the fish market by one of her hands (FishMarket), else into the stores. */
    static void landCatch(ServerLevel level, Ships.Ship s, ItemStack fish) {
        Villages.Village v = Villages.get(s.port);
        if (v == null || fish.isEmpty()) return;
        VillageFolkEntity hand = ShipCrew.hand(level, s);
        if (hand != null) {
            hand.insertItem(fish.copy());
            FishMarket.land(level, v, hand, Map.of(fish.getItem(), fish.getCount()));
        } else {
            Market.intoStores(level, s.port, fish.copy());
        }
    }

    /** Into the warehouse's chests (the town's stores on the quay) as far as they take it; what would not go in. */
    static ItemStack intoWarehouse(ServerLevel level, UUID port, ItemStack stack) {
        List<Container> boxes = new ArrayList<>();
        for (BlockPos p : Port.warehouseChests(level, port)) if (level.getBlockEntity(p) instanceof Container c) boxes.add(c);
        if (boxes.isEmpty()) return stack;
        ItemStack left = Stacking.insert(boxes, stack);
        for (Container c : boxes) c.setChanged();
        return left;
    }

    static String words(ItemStack st) {
        return st.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
    }

    /** Take so many of a thing out of her hold's chests and barrels: how many came out. */
    static int takeFromHold(ServerLevel level, Ships.Ship s, ItemStack like, int n) {
        int got = 0;
        for (BlockPos p : Ships.holdPlaces(s)) {
            if (!(level.getBlockEntity(p) instanceof Container c)) continue;
            for (int i = 0; i < c.getContainerSize() && got < n; i++) {
                ItemStack st = c.getItem(i);
                if (!ItemStack.isSameItemSameComponents(st, like)) continue;
                int take = Math.min(n - got, st.getCount());
                st.shrink(take);
                got += take;
            }
            c.setChanged();
            if (got >= n) break;
        }
        return got;
    }

    /** Put this into her hold's chests and barrels; what would not fit. */
    static ItemStack intoHold(ServerLevel level, Ships.Ship s, ItemStack stack) {
        ItemStack left = stack.copy();
        for (BlockPos p : Ships.holdPlaces(s)) {
            if (left.isEmpty()) break;
            if (!(level.getBlockEntity(p) instanceof Container c)) continue;
            for (int i = 0; i < c.getContainerSize() && !left.isEmpty(); i++) {
                ItemStack st = c.getItem(i);
                if (st.isEmpty()) {
                    c.setItem(i, left.copy());
                    left = ItemStack.EMPTY;
                } else if (ItemStack.isSameItemSameComponents(st, left) && st.getCount() < st.getMaxStackSize()) {
                    int room = st.getMaxStackSize() - st.getCount(), put = Math.min(room, left.getCount());
                    st.grow(put);
                    left.shrink(put);
                }
            }
            c.setChanged();
        }
        return left;
    }

    /** Tests: the work on her done now, turn after turn, as far as it goes. Lots moved. */
    public static int workNowForTests(ServerLevel level, Ships.Ship s, int turns) {
        Villages.Village v = Villages.get(s.port);
        int n = 0;
        quick = true;
        try {
            for (int i = 0; i < turns; i++) {
                String before = state(s);
                work(level, v, s);
                if (before.equals(state(s))) break;
                n++;
            }
        } finally {
            quick = false;
        }
        return n;
    }

    /** Her cargo's handling in a word (tests: has a turn moved anything?). */
    static String state(Ships.Ship s) {
        StringBuilder sb = new StringBuilder();
        for (Ships.Lot l : s.cargo) sb.append(l.stage).append(l.gang).append(l.stack.getCount()).append(',');
        return sb.toString();
    }

    /** Tests: the dockers' trips counted (a lot carried out of the stores or her hold to the other is one). */
    public static int tripsForTests(ServerLevel level, Ships.Ship s, int turns) {
        Villages.Village v = Villages.get(s.port);
        int trips = 0;
        quick = true;
        try {
            for (int i = 0; i < turns; i++) {
                java.util.Set<Ships.Lot> carried = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                for (Ships.Lot l : s.cargo) if (l.stage == Ships.Lot.CARRIED_ABOARD || l.stage == Ships.Lot.CARRIED_ASHORE) carried.add(l);
                String before = state(s);
                work(level, v, s);
                for (Ships.Lot l : s.cargo) if ((l.stage == Ships.Lot.CARRIED_ABOARD || l.stage == Ships.Lot.CARRIED_ASHORE) && !carried.contains(l)) trips++;
                if (before.equals(state(s))) break;
            }
        } finally {
            quick = false;
        }
        return trips;
    }

    /** Tests: a lot of her own trade put on the wharf for her to load, bound for that port. */
    public static void lotForTests(Ships.Ship s, ItemStack st, @Nullable UUID to, int value) {
        Ships.Lot l = new Ships.Lot();
        l.shipment = "own";
        l.stack = st.copy();
        l.to = to;
        l.value = value;
        l.stage = Ships.Lot.PLANNED;
        l.want = st.getCount();
        s.cargo.add(l);
        Ships.dirty();
    }
}
