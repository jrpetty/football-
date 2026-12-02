package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.CargoCraneBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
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

    /** Lots still to come out of her here, and to go into her. */
    static int[] left(Ships.Ship s) {
        int out = 0, in = 0;
        for (Ships.Lot l : s.cargo) {
            if (l.aboard && s.port != null && s.port.equals(l.to)) out++;
            if (!l.aboard && (l.to == null || !l.to.equals(s.port))) in++;
        }
        return new int[]{ out, in };
    }

    /** Has the work on her here been done (nothing to land, nothing to load)? */
    static boolean done(ServerLevel level, Ships.Ship s) {
        int[] l = left(s);
        return l[0] == 0 && l[1] == 0;
    }

    static String doing(ServerLevel level, Ships.Ship s) {
        int[] l = left(s);
        if (l[0] > 0) return "landing her cargo (" + l[0] + " lots to come out)";
        if (l[1] > 0) return "loading (" + l[1] + " lots to go in)";
        return "lying at her berth";
    }

    /** One turn of the work on her: a lot out (first), else a lot in, the crane's lift and the dockers' walk. */
    static void work(ServerLevel level, Villages.Village v, Ships.Ship s) {
        if (s.port == null || s.state != Ships.State.MOORED) return;
        Ships.Lot next = null;
        boolean out = false;
        for (Ships.Lot l : s.cargo) {
            if (l.aboard && s.port.equals(l.to)) { next = l; out = true; break; }
        }
        if (next == null) {
            for (Ships.Lot l : s.cargo) if (!l.aboard && (l.to == null || !l.to.equals(s.port))) { next = l; break; }
        }
        if (next == null) return;
        long now = level.getGameTime();
        BlockPos craneAt = s.berth == 0 ? Port.crane(level, s.port) : null;
        CargoCraneBlockEntity crane = craneAt != null && level.getBlockEntity(craneAt) instanceof CargoCraneBlockEntity c ? c : null;
        if (crane != null && crane.busy(now) && !quick) return;
        BlockPos hatch = Ships.place(s, s.plan().hatch[0], 0, s.plan().mainDeck + 1);
        BlockPos at = crane != null ? craneAt : hatch;
        if (!TownJobs.atWork(level, v, CRANE, at, out ? "landing " + s.name + "'s cargo" : "loading " + s.name)) return;
        BlockPos landing = Port.landing(level, s.port);
        BlockPos door = Port.warehouseDoor(level, s.port);
        if (door != null) TownJobs.atWork(level, v, CARRY, door, "rolling casks up to the warehouse");
        carrying(level, v);
        if (out) land(level, s, next, crane, hatch, landing, now);
        else load(level, s, next, crane, hatch, landing, now);
        Ships.dirty();
    }

    /** The carrying docker with a cask on his shoulder while the work goes on. */
    private static void carrying(ServerLevel level, Villages.Village v) {
        VillageFolkEntity f = TownJobs.crewOf(level, v, CARRY);
        // [organic] A prop cask (for show: never dropped, never stored), not a barrel out of nothing.
        if (f != null && f.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) f.setItemSlot(EquipmentSlot.MAINHAND, Leisure.prop(Items.BARREL));
    }

    /** A lot out of her hold: out of her chests, up in the net, onto the wharf, into the stores. */
    static void land(ServerLevel level, Ships.Ship s, Ships.Lot lot, @Nullable CargoCraneBlockEntity crane, BlockPos hatch, @Nullable BlockPos landing,
                     long now) {
        int want = lot.stack.getCount(), got = takeFromHold(level, s, lot.stack, want);
        ItemStack ashore = lot.stack.copyWithCount(got);
        lot.aboard = false;
        s.cargo.remove(lot);
        if (crane != null && landing != null) lift(crane, now, hatch.below(), landing, ashore.isEmpty() ? lot.stack : ashore);
        level.playSound(null, hatch, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.8F, 0.8F);
        UUID port = s.port;
        if (got < want) Ships.log(s, Ships.day(level), "landed " + got + " of " + want + " " + words(lot.stack) + " (the rest gone from her hold)");
        if (lot.shipment.equals("own")) {
            if (got > 0) {
                ItemStack left = intoWarehouse(level, port, ashore.copy());
                if (!left.isEmpty()) Market.intoStores(level, port, left);
                Villages.forgetStock();
            }
            int pay = lot.value * got / Math.max(1, want);
            int paid = pay <= 0 ? 0 : com.jrpetty.mcassistant.village.Ledger.takeCoins(port, pay);
            if (paid > 0) earn(level, s, paid);
        } else if (lot.shipment.equals("catch")) {
            landCatch(level, s, ashore);
        } else {
            LANDED.computeIfAbsent(lot.shipment, k -> new ArrayList<>()).add(ashore);
            boolean more = false;
            for (Ships.Lot l : s.cargo) if (l.shipment.equals(lot.shipment) && l.aboard) more = true;
            if (!more) {
                List<ItemStack> all = LANDED.remove(lot.shipment);
                try {
                    Shipments.delivered(level, UUID.fromString(lot.shipment), all == null ? List.of() : all);
                    earn(level, s, Math.max(1, all == null ? 0 : all.size()) * 2);
                } catch (IllegalArgumentException ignored) { }
            }
        }
    }

    /** A lot into her hold: down from the warehouse, swung aboard, into her chests and barrels. */
    static void load(ServerLevel level, Ships.Ship s, Ships.Lot lot, @Nullable CargoCraneBlockEntity crane, BlockPos hatch, @Nullable BlockPos landing,
                     long now) {
        ItemStack left = intoHold(level, s, lot.stack.copy());
        if (!left.isEmpty()) {
            // No room: the rest stays ashore, back into the stores.
            Market.intoStores(level, s.port, left);
            lot.stack = lot.stack.copyWithCount(lot.stack.getCount() - left.getCount());
        }
        lot.aboard = true;
        if (lot.to == null) lot.to = s.dest;
        if (crane != null && landing != null) lift(crane, now, landing, hatch.below(), lot.stack);
        level.playSound(null, hatch, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.8F, 0.8F);
    }

    private static void lift(CargoCraneBlockEntity crane, long now, BlockPos from, BlockPos to, ItemStack load) {
        BlockPos c = crane.getBlockPos();
        crane.lift(now, from.getX() - c.getX(), from.getY() - c.getY(), from.getZ() - c.getZ(), to.getX() - c.getX(), to.getY() - c.getY(),
            to.getZ() - c.getZ(), load);
    }

    /** Her earnings: the owner's (or the town's), shared with her shareholders. */
    static void earn(ServerLevel level, Ships.Ship s, int coin) {
        s.earned += coin;
        int toShares = 0;
        for (Map.Entry<UUID, Integer> e : s.shares.entrySet()) {
            int part = coin * e.getValue() / 100;
            if (part <= 0) continue;
            ShipShares.owe(e.getKey(), part);
            toShares += part;
        }
        int rest = coin - toShares;
        // Her owner's part is her takings, into her books (ShipBooks): drawn as a business's profit, taxed as one.
        if (rest > 0 && s.owner != null && !ShipBooks.takings(level, s, "freight", rest)) ShipShares.owe(s.owner, rest);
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
                int before = s.cargo.size() * 100 + left(s)[1];
                work(level, v, s);
                int after = s.cargo.size() * 100 + left(s)[1];
                if (before == after) break;
                n++;
            }
        } finally {
            quick = false;
        }
        return n;
    }

    /** Tests: a lot of her own trade put on the wharf for her to load, bound for that port. */
    public static void lotForTests(Ships.Ship s, ItemStack st, @Nullable UUID to, int value) {
        Ships.Lot l = new Ships.Lot();
        l.shipment = "own";
        l.stack = st.copy();
        l.to = to;
        l.value = value;
        s.cargo.add(l);
        Ships.dirty();
    }
}
