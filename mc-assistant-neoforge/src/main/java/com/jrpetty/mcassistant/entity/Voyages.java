package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [harbour] Where the ships go, and how long it takes them.
 *
 * <ul>
 * <li><b>Routes.</b> A town's merchant ships trade with the other ports of a stone quay or better within reach
 *     ({@link #REACH} blocks), the nearest first, turn about: out with the town's goods and any deal's shipment for that
 *     port (Shipments: the ship carries them, TradeDeals and the region's merchants pay as ever), home with the other
 *     port's. A ship's own trade: a few lots of the town's plenty that the other port is short of, bought at the town's
 *     price and sold at the other's (Market), the difference her earnings (shared with her owner and shareholders).</li>
 * <li><b>Passage times</b>: the distance, half again for the sea's way round, at her kind's speed; a calm (one voyage in
 *     five) half as long again. A storm holds her in port; a storm at her port of call holds her off.</li>
 * <li><b>The fishing smacks</b> go out at first light and come home in the afternoon with their catch, landed into the fish
 *     market by her hands (FishMarket).</li>
 * <li><b>Losses.</b> A ship is lost one voyage in fifty (HarbourConfig), twice as often below half her repair; her cargo is
 *     paid for if she was insured (a twentieth of its worth a voyage), a quarter of it comes ashore at her port of call as
 *     salvage, and the deals' shipments are lost.</li>
 * </ul>
 */
public final class Voyages {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Voyages() {}

    /** How far a town's ships trade. */
    static final int REACH = 3000;
    /** Ticks a ship lies in port between voyages (her loading), at least. */
    static final long TURNAROUND = 6000L;
    /** Blocks out from her berth that a ship is first seen coming in (and stands out to going). */
    static final int OFFING = 40;
    /** Harbour dues a call, by her kind (coin). */
    static int dues(ShipClass k) {
        return switch (k) {
            case SMACK -> 0;
            case CUTTER -> 2;
            case BRIG -> 4;
            default -> 8;
        };
    }

    // ------------------------------------------------------------------ planning

    /** The ports a town's ships trade with, nearest first. */
    static List<UUID> partners(ServerLevel level, UUID home) {
        return partners(level, home, null);
    }

    /** The same, only those a ship of this kind has a way by sea to that she fits (as far as it is known yet). */
    static List<UUID> partners(ServerLevel level, UUID home, @Nullable ShipClass kind) {
        Villages.Village h = Villages.get(home);
        List<UUID> out = new ArrayList<>();
        if (h == null) return out;
        for (UUID p : Port.ports().keySet()) {
            if (p.equals(home)) continue;
            Villages.Village v = Villages.get(p);
            if (v == null || v.centre().distSqr(h.centre()) > (double) REACH * REACH) continue;
            if (Wars.atWar(home, p)) continue;
            if (kind != null && Boolean.FALSE.equals(fitKnown(kind, home, p))) continue;   // [harbour] no channel that clears her
            out.add(p);
        }
        out.sort((a, b) -> Double.compare(Villages.get(a).centre().distSqr(h.centre()), Villages.get(b).centre().distSqr(h.centre())));
        return out;
    }

    /** Choose her next port and her cargo for it, and when she sails. */
    static void plan(ServerLevel level, Ships.Ship s) {
        long now = level.getGameTime();
        if (s.port == null) return;
        if (s.kind == ShipClass.SMACK) {
            // Out at first light, home with the catch in the afternoon.
            long t = level.getDayTime() % 24000L;
            long wait = t < 23000L ? 23000L - t : 24000L - t + 23000L;
            s.dest = s.port;
            s.departAt = now + Math.max(200L, wait);
            Ships.dirty();
            return;
        }
        UUID dest;
        UUID pending = pendingFor(s);
        if (pending != null) {
            dest = pending;                                                      // a deal's load aboard (or waiting) for a port: there first
        } else if (s.port.equals(s.home)) {
            List<UUID> ps = partners(level, s.home, s.kind);
            if (ps.isEmpty()) return;
            dest = ps.get(s.voyages / 2 % ps.size());
        } else {
            dest = s.home;
        }
        if (!fits(level, s.kind, s.port, dest)) {
            String idle = "no way by sea to " + Villages.name(dest) + " that she fits; she lies idle";
            if (Boolean.FALSE.equals(fitKnown(s.kind, s.port, dest)) && (s.log.isEmpty() || !s.log.get(0).endsWith(idle))) Ships.log(s, Ships.day(level), idle);
            return;                                                              // her course not sounded yet (or none fits her): she waits
        }
        s.dest = dest;
        s.departAt = now + (pending != null ? loadTicks(s) : TURNAROUND);
        ownTrade(level, s, s.port, dest);
        Ships.dirty();
    }

    /** The goods a port has plenty of, that a ship carries on her own account. */
    static final Item[] GOODS = { Items.WHEAT, Items.BREAD, Items.OAK_LOG, Items.SPRUCE_LOG, Items.COBBLESTONE, Items.IRON_INGOT, Items.COAL,
        Items.WHITE_WOOL, Items.LEATHER, Items.COD, Items.SALMON, Items.CARROT, Items.POTATO, Items.BRICK, Items.GLASS, Items.PAPER };

    /** Her own trade: a few lots of what this port has most of, for the other port. */
    static void ownTrade(ServerLevel level, Ships.Ship s, UUID from, UUID to) {
        Villages.Village v = Villages.get(from);
        if (v == null) return;
        int lots = Math.max(1, s.kind.holds / 3), took = 0;
        for (Item it : GOODS) {
            if (took >= lots) break;
            int have = Market.stock(level, from, st -> st.is(it));
            if (have < 128) continue;
            int n = Math.min(64, have / 4);
            // [harbour] Her trade: bought here at this port's price, sold there at that one's; only what fetches more there.
            int cost = Math.max(1, Market.bidLot(level, from, new ItemStack(it), n)), value = Math.max(1, Market.bidLot(level, to, new ItemStack(it), n));
            if (value < cost || value == cost && Market.stock(level, to, st -> st.is(it)) >= 64) continue;   // dearer there, or there short of it
            if (!purseIs(s, from) && purseCoins(level, s) < cost) continue;
            // A lot on her manifest: it stays in the stores till a docker takes it down to her (Docks), and is paid for then.
            Ships.Lot l = new Ships.Lot();
            l.shipment = "own";
            l.stack = new ItemStack(it, n);
            l.want = n;
            l.to = to;
            l.from = from;
            l.cost = cost;
            l.value = value;
            l.stage = Ships.Lot.PLANNED;
            s.cargo.add(l);
            took++;
        }
    }

    /**
     * [Shipments.Carrier] A deal's load by sea, when that is the better way: both towns ports of a stone quay or better, a ship
     * of the sender's with room in her hold and no load aboard for another port, a way by sea between them that she fits, and
     * her time (her wait in port or her passage home first, her loading, the passage) no longer than a laden cart's on the road.
     * Otherwise false: the wagon (or the road) takes it. [harbour5] The goods stay in the sender's stores, kept for her (her lots
     * reserved: the town can neither spend nor sell them), till her dockers or the crane lift each lot aboard (Docks.pickUp).
     */
    static boolean carry(ServerLevel level, Shipments.Shipment sh) {
        if (Port.tier(sh.from()).ordinal() < Port.Tier.QUAY.ordinal() || Port.tier(sh.to()).ordinal() < Port.Tier.QUAY.ordinal()) {
            choice(sh.from(), sh.to(), "by the road: " + (Port.tier(sh.from()).ordinal() < Port.Tier.QUAY.ordinal() ? Villages.name(sh.from()) : Villages.name(sh.to())) + " has no quay");
            return false;
        }
        int stacks = 0;
        for (ItemStack m : sh.manifest()) stacks += (m.getCount() + m.getMaxStackSize() - 1) / Math.max(1, m.getMaxStackSize());
        Ships.Ship best = null;
        long bestTicks = Long.MAX_VALUE;
        String why = "no ship of " + Villages.name(sh.from()) + "'s to take it";
        for (Ships.Ship s : Ships.of(level, sh.from())) {
            if (s.kind == ShipClass.SMACK || s.state == Ships.State.WRECKED || s.state == Ships.State.YARD || s.cruise) continue;
            if (!fits(level, s.kind, sh.from(), sh.to())) { why = "no way by sea that " + s.name + " fits"; continue; }
            if (lotsOf(s) + stacks > s.kind.holds * 27) { why = s.name + "'s hold is full"; continue; }
            if (boundElsewhere(s, sh.to())) { why = s.name + " has a load aboard for another port"; continue; }
            long t = seaTicks(level, s, sh.from(), sh.to(), stacks);
            if (t < bestTicks) { best = s; bestTicks = t; }
        }
        long road = roadTicks(sh.from(), sh.to());
        if (best == null || bestTicks > road) {
            choice(sh.from(), sh.to(), "by the road (" + words(road) + ")" + (best == null ? ": " + why : " rather than by sea (" + words(bestTicks) + ")"));
            return false;
        }
        long now = level.getGameTime();
        boolean here = sh.from().equals(best.port) && (best.state == Ships.State.MOORED || best.calling);
        for (ItemStack it : sh.manifest()) {
            ItemStack rest = it.copy();
            while (!rest.isEmpty()) {
                Ships.Lot l = new Ships.Lot();
                l.shipment = sh.id().toString();
                l.stack = rest.split(rest.getMaxStackSize());
                l.want = l.stack.getCount();
                l.to = sh.to();
                l.from = sh.from();
                l.stage = Ships.Lot.PLANNED;
                l.reserved = true;                                               // [harbour5] still in the stores, kept for her
                best.cargo.add(l);
            }
        }
        if (here) {
            // Her own trade planned for elsewhere goes with her to this port instead; the deal's load hastens her.
            for (Ships.Lot l : best.cargo) if ("own".equals(l.shipment) && l.stage == Ships.Lot.PLANNED) l.to = sh.to();
            best.dest = sh.to();
            best.departAt = Math.min(Math.max(best.departAt, now), now + loadTicks(best));
        }
        choice(sh.from(), sh.to(), "by sea in " + best.name + " (" + words(bestTicks) + ", the road " + words(road) + ")");
        Ships.log(best, level.getDayTime() / 24000L, "took on a deal's load of " + Shipments.words(sh) + " for " + Villages.name(sh.to()));
        LOG.info("[MCA-HARBOUR] {} carries shipment {} ({}) for {}: sea {} ticks, road {}", best.name, sh.id(), Shipments.words(sh), Villages.name(sh.to()), bestTicks, road);
        Ships.dirty();
        return true;
    }

    /** The last choice of carrier between two towns, in words (the Harbour page, the tests). */
    private static final Map<String, String> CHOICE = new java.util.concurrent.ConcurrentHashMap<>();

    static void choice(UUID from, UUID to, String why) {
        CHOICE.put(from + ">" + to, why);
    }

    public static String choiceOf(UUID from, UUID to) {
        return CHOICE.getOrDefault(from + ">" + to, "");
    }

    /** The first port a deal's load aboard her (or waiting for her) is bound for, if any. [harbour5] A load still kept for her in its
     *  sender's stores is fetched first: she goes there to take it on before she carries it anywhere. */
    @Nullable
    static UUID pendingFor(Ships.Ship s) {
        for (Ships.Lot l : s.cargo) {
            if (l.reserved && l.stage == Ships.Lot.PLANNED && l.from != null && !l.from.equals(s.port)) return l.from;
        }
        for (Ships.Lot l : s.cargo) {
            if (l.to == null || l.to.equals(s.port) || "own".equals(l.shipment) || "catch".equals(l.shipment)) continue;
            if (l.reserved && l.stage == Ships.Lot.PLANNED && l.from != null && !l.from.equals(s.port)) continue;
            return l.to;
        }
        return null;
    }

    // ------------------------------------------------------------------ [harbour5] a deal's load kept in the stores for her

    /** Is this lot a deal's load still in its sender's stores, kept for her (nothing taken out yet)? */
    static boolean kept(Ships.Lot l) {
        return l.reserved && l.stage == Ships.Lot.PLANNED;
    }

    /**
     * What of this thing a town's stores hold kept for its ships' deals (the lots not yet lifted aboard): not the town's to
     * spend or sell (Market.stock and TownWork.take leave it be). Only a docker or the crane lifting the lot takes it out.
     */
    public static int reserved(@Nullable UUID town, java.util.function.Predicate<ItemStack> what) {
        if (town == null || !Shipments.anyReserved()) return 0;
        int n = 0;
        for (Ships.Ship s : Ships.all(null)) {
            if (s.state == Ships.State.WRECKED) continue;
            for (Ships.Lot l : s.cargo) if (kept(l) && town.equals(l.from) && what.test(l.stack)) n += l.stack.getCount();
        }
        return n;
    }

    /** [Shipments.Carrier] Has a ship still got this shipment in hand (a lot of it aboard, on the way, or kept in the stores for her)? */
    static boolean holds(UUID shipment) {
        String id = shipment.toString();
        for (Ships.Ship s : Ships.all(null)) {
            if (s.state == Ships.State.WRECKED) continue;
            for (Ships.Lot l : s.cargo) if (id.equals(l.shipment)) return true;
        }
        return false;
    }

    /** A deal's lot struck off her manifest (none of it to be had): if nothing of its shipment is left on any ship and nothing of it
     *  has come ashore, the shipment is settled as lost, with nothing (nothing left the stores, so nothing arrives). */
    static void struck(ServerLevel level, Ships.Ship s, Ships.Lot l, String why) {
        if (l.shipment.length() != 36) return;
        try {
            UUID id = UUID.fromString(l.shipment);
            if (!holds(id) && !Docks.landedAny(l.shipment)) Shipments.lost(level, id, List.of(), why);
        } catch (IllegalArgumentException ignored) { }
    }

    /** Has she cargo (aboard, or a deal's waiting) for a port other than this one? */
    static boolean boundElsewhere(Ships.Ship s, UUID to) {
        for (Ships.Lot l : s.cargo) {
            if (l.to == null || l.to.equals(to) || l.to.equals(s.port)) continue;
            if (l.aboard || !"own".equals(l.shipment)) return true;
        }
        return false;
    }

    /** The stacks on her manifest. */
    static int lotsOf(Ships.Ship s) {
        return s.cargo.size();
    }

    /** Her loading's time: a lot every eight seconds, and a while to make ready. */
    static long loadTicks(Ships.Ship s) {
        int n = 0;
        for (Ships.Lot l : s.cargo) if (!l.aboard) n++;
        return 600L + n * 160L;
    }

    /** A passage's ticks between two ports at her kind's pace (the sea's way round half again the straight line). */
    static long passageTicks(ShipClass k, @Nullable UUID a, @Nullable UUID b) {
        Villages.Village va = a == null ? null : Villages.get(a), vb = b == null ? null : Villages.get(b);
        double blocks = va != null && vb != null && !va.id().equals(vb.id()) ? Math.sqrt(va.centre().distSqr(vb.centre())) * 1.5 : 400;
        return Math.max(1200L, (long) (blocks / Math.max(0.05, k.speed)));
    }

    /** How long a load would take by her from {@code from} to {@code to}: her wait (or her way back first), her loading, the passage. */
    static long seaTicks(ServerLevel level, Ships.Ship s, UUID from, UUID to, int stacks) {
        long now = level.getGameTime();
        long load = 600L + stacks * 160L, wait;
        boolean atFrom = from.equals(s.port) && (s.state == Ships.State.MOORED || s.calling);
        if (atFrom) wait = s.dest == null ? load : Math.max(load, Math.min(s.departAt - now, load));
        else if (s.state == Ships.State.AT_SEA && from.equals(s.dest)) wait = Math.max(0, s.arriveAt - now) + load;
        else if (s.state == Ships.State.CASTING_OFF || s.state == Ships.State.OUTBOUND || s.state == Ships.State.AT_SEA || s.state == Ships.State.INBOUND)
            wait = Math.max(0, s.arriveAt - now) + TURNAROUND + passageTicks(s.kind, s.dest, from) + load;
        else wait = TURNAROUND + passageTicks(s.kind, s.port, from) + load;
        return wait + passageTicks(s.kind, from, to);
    }

    /** A laden cart's time on the road between two towns (the roads wind: a third again the straight line). */
    static long roadTicks(UUID from, UUID to) {
        Villages.Village a = Villages.get(from), b = Villages.get(to);
        if (a == null || b == null) return Long.MAX_VALUE;
        double blocks = Math.sqrt(a.centre().distSqr(b.centre())) * 1.3;
        return Math.max(1200L, (long) (blocks / Shipments.ROAD_BLOCKS_A_DAY * 24000L));
    }

    // ------------------------------------------------------------------ [harbour] her purse

    /** Is her purse this town's own treasury (a town's ship, at home's account)? Then coin between them moves nowhere. */
    static boolean purseIs(Ships.Ship s, @Nullable UUID town) {
        return s.owner == null && town != null && town.equals(s.home);
    }

    /** What her purse holds: her town's treasury, or her owner's till (and what he could find for it). */
    static int purseCoins(ServerLevel level, Ships.Ship s) {
        if (s.owner == null) return s.home == null ? 0 : Ledger.coins(s.home);
        Business b = ShipBooks.book(level, s);
        return b == null ? 0 : (int) Math.max(0, b.till / 100);
    }

    /** Coin from a town into her purse (her home's treasury, or her owner's books): what came. */
    static int intoPurse(ServerLevel level, Ships.Ship s, @Nullable UUID payer, int coin, String line) {
        if (coin <= 0 || payer == null) return 0;
        if (purseIs(s, payer)) return coin;                                   // her town's own treasury: nothing moves
        int paid = Ledger.takeCoins(payer, coin);
        if (paid <= 0) return 0;
        Economy.spent(payer, paid);
        if (s.owner == null) {
            Ledger.addCoins(s.home, paid);
            Economy.sold(s.home, paid);
        } else if (!ShipBooks.takings(level, s, line, paid)) {
            ShipShares.owe(s.owner, paid);
        }
        return paid;
    }

    /** Coin out of her purse to a town (or to nobody's treasury, for a shareholder's part: null): what was paid. */
    static int outOfPurse(ServerLevel level, Ships.Ship s, @Nullable UUID payee, int coin, String line) {
        if (coin <= 0) return 0;
        if (purseIs(s, payee)) return coin;
        int paid = s.owner == null ? (s.home == null ? 0 : Ledger.takeCoins(s.home, coin)) : ShipBooks.cost(level, s, line, coin);
        if (paid > 0 && payee != null) {
            Ledger.addCoins(payee, paid);
            Economy.sold(payee, paid);
        }
        return paid;
    }

    /** A town gives back what she paid it for goods she had no room for. */
    static void refund(ServerLevel level, Ships.Ship s, UUID town, int coin) {
        intoPurse(level, s, town, coin, "refund");
    }

    /** May she sail now: no storm, no war on the way? */
    static boolean fair(ServerLevel level, Ships.Ship s) {
        if (level.isThundering()) return false;
        return s.dest == null || s.home == null || s.dest.equals(s.home) || !Wars.atWar(s.home, s.dest);
    }

    /** She has sailed: her passage's length, a calm or not, her luck. */
    static void sailed(ServerLevel level, Ships.Ship s) {
        long now = level.getGameTime();
        s.from = s.port;
        s.calling = false;
        long ticks = passageTicks(s.kind, s.port, s.dest);
        if (s.kind == ShipClass.SMACK) ticks = 9000L;
        boolean calm = level.getRandom().nextInt(5) == 0;
        if (calm) ticks = ticks * 3 / 2;
        s.arriveAt = now + ticks;
        if (s.insured && s.home != null) {
            // [wpc-risk] Her cargo insured for the voyage with the home town's insurer (out of its treasury into the office's
            // till); with no insurer in the town she sails on the town's own risk, and nothing is paid either way.
            int worth = 0;
            for (Ships.Lot l : s.cargo) worth += l.value;
            int premium = Insurance.shipPremium(level, s.home, s.name, worth);
            if (premium > 0) Ships.log(s, level.getDayTime() / 24000L, "her cargo insured for the voyage: " + premium + " coin");
        }
        s.voyages++;
        // The sea's wear on her: a few in the hundred a passage, more in a storm.
        s.condition = Math.max(10, s.condition - 2 - level.getRandom().nextInt(4) - (level.isRaining() ? 3 : 0));
        if (calm) Ships.log(s, level.getDayTime() / 24000L, "becalmed a while on her way");
        Ships.dirty();
    }

    // ------------------------------------------------------------------ the ship's orders

    /** Out from her berth: warped out stern first by her boats, round, canvas set, and away down the lane. */
    static void orderOut(ServerLevel level, Ships.Ship s, ShipEntity e) {
        float h = e.heading();
        e.clearOrders();
        e.setSail(0F);
        // As far out as the open water off her berth runs (never out over the land beyond a small bay).
        int room = seaRoom(level, s), half = s.plan().length() / 2;
        double out = Math.max(OFFING, Math.min(OFFING + OFFING + 60, room - half - 8));
        double back = Math.min(OFFING, out / 2);
        e.order(ShipEntity.Leg.astern(back, 0.12));
        e.order(ShipEntity.Leg.turn(h + 180F, 1.5, 0F));
        e.order(ShipEntity.Leg.hold(70, 1F));
        e.order(ShipEntity.Leg.ahead(Math.max(10, out - back), s.kind.speed, 1F));
        if (cruising(s)) {
            e.order(ShipEntity.Leg.turn(h, 1.2, 1F));
            e.order(ShipEntity.Leg.ahead(60, s.kind.speed, 1F));
        }
    }

    /** How many blocks of open water run straight out to sea from her berth (as far as is loaded; up to 220). */
    static int seaRoom(ServerLevel level, Ships.Ship s) {
        Direction out = s.bow.getOpposite();
        int k = 1;
        for (; k <= 220; k++) {
            BlockPos p = s.origin.relative(out, k);
            if (!Arrived.at(level, p)) break;
            boolean wet = level.getFluidState(p).isSource() && level.getBlockState(p.above()).getFluidState().isEmpty()
                && level.getBlockState(p.above(2)).isAir();
            if (!wet && k > 6) break;
        }
        return k;
    }

    /** In to her berth from the offing: under full sail, then her canvas taken in as she glides up alongside. */
    static void orderIn(ShipEntity e, double blocks, ShipClass kind) {
        e.clearOrders();
        e.setSail(1F);
        e.order(ShipEntity.Leg.ahead(Math.max(0, blocks - 16), kind.speed, 1F));
        e.order(ShipEntity.Leg.ahead(Math.min(16, blocks), 0.07, 0F));
        e.order(ShipEntity.Leg.hold(20, 0F));
    }

    /** Is she on a turn round the bay (her owner at the helm), home again to the same berth? */
    static boolean cruising(Ships.Ship s) {
        return s.cruise && s.kind != ShipClass.SMACK;
    }

    /** Which side of her is the sea's at her berth (+1 starboard). */
    static int seaSide(Ships.Ship s) {
        return 1;
    }

    // ------------------------------------------------------------------ at sea, and coming in

    private static final java.util.Set<UUID> LETTING = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static boolean letting(ShipEntity e) {
        return LETTING.contains(e.getUUID());
    }

    /** Let this one off her (the ship's own doing: not refused as a rider's dismount). */
    static void letOff(ShipEntity e, Entity rider) {
        LETTING.add(e.getUUID());
        try {
            rider.stopRiding();
        } finally {
            LETTING.remove(e.getUUID());
        }
    }

    /** The books' round for a ship at sea: lost, held off, or come in. */
    static void atSea(ServerLevel level, Ships.Ship s) {
        long now = level.getGameTime();
        if (s.calling) {
            callTick(level, s);
            return;
        }
        if (now < s.arriveAt || s.dest == null) return;
        long day = level.getDayTime() / 24000L;
        // Lost at sea (rarely)?
        if (s.kind != ShipClass.SMACK && !cruising(s) && s.castStep >= 0 && s.arriveAt > 0 && lost(level, s)) return;
        Villages.Village v = Villages.get(s.dest);
        if (v == null) {
            s.dest = s.home;
            return;
        }
        if (level.isThundering() && Blink.seenAt(level, v.centre().getX(), v.centre().getZ(), 64)) {
            s.arriveAt = now + 1200L;                                            // held off in the storm
            Ships.log(s, day, "held off " + Villages.name(s.dest) + " in a storm");
            return;
        }
        if (!s.dest.equals(s.home) && !channelFits(s.dest, s.kind)) {
            // [harbour] Her port of call's channel would not clear her: she turns back for home, and the way is marked unfit.
            markUnfit(s.kind, s.from != null ? s.from : s.home, s.dest);
            Ships.log(s, day, "turned back: the channel into " + Villages.name(s.dest) + " would not clear her");
            s.dest = s.home;
            s.arriveAt = now + passageTicks(s.kind, s.from, s.home);
            return;
        }
        int berth = freeBerth(level, s.dest, s);
        if (berth < 0) {
            s.arriveAt = now + 600L;
            return;
        }
        if (s.kind == ShipClass.SMACK) catchOf(level, s);
        bringIn(level, s, s.dest, berth);
    }

    /** A berth at this port free for her (not another ship's), the first that takes her kind; -1 if none. */
    static int freeBerth(ServerLevel level, UUID port, Ships.Ship her) {
        for (Port.Berth b : Port.berths(level, port)) {
            if (b.biggest().ordinal() < her.kind.ordinal()) continue;
            boolean taken = false;
            for (Ships.Ship o : Ships.at(level, port)) {
                if (o == her || o.berth != b.index()) continue;
                if (o.state == Ships.State.MOORED || o.state == Ships.State.CASTING_OFF || o.state == Ships.State.INBOUND) taken = true;
            }
            if (!taken) return b.index();
        }
        return -1;
    }

    /** Sighted off the port: in under sail if anybody is there to see, else simply at her berth. */
    static void bringIn(ServerLevel level, Ships.Ship s, UUID port, int berth) {
        Harbours.Shore sh = Harbours.shore(port);
        Port.Layout l = Port.layout(level, port);
        if (sh == null || l == null) return;
        Port.Berth b = null;
        for (Port.Berth x : Port.berths(level, port)) if (x.index() == berth) b = x;
        if (b == null) return;
        BlockPos o = Port.originFor(sh, l, b, s.kind);
        ShipDesign.Plan plan = s.plan();
        if (FORCE_BOOKS || TownLod.away(port) || !ShipPlace.loaded(level, plan, o, b.bow())) {
            callInBooks(level, s, port, berth);                                  // [harbour] the port asleep: her call made in the books
            return;
        }
        boolean seen = Blink.seenAt(level, o.getX(), o.getZ(), 64);
        if (seen && (!HarbourConfig.movement() || Ships.underSail(level) >= HarbourConfig.maxUnderSail())) {
            s.arriveAt = level.getGameTime() + 600L;                             // in sight and she may not sail in: she waits off (never appears at her berth)
            return;
        }
        if (!seen) {
            if (!Ships.moor(level, s, port, berth, false)) {
                s.arriveAt = level.getGameTime() + 600L;
                return;
            }
            ShipCrew.spawnAboard(level, s, null);
            arrived(level, s);
            return;
        }
        // Sighted far out down the berth's line, her bow to the shore: out where nobody can see her yet.
        Direction out = b.bow().getOpposite();
        int far = sightingFar(level, o, out, sh.surface);
        if (far < 0) {
            s.arriveAt = level.getGameTime() + 600L;                             // no open water out of sight down her line: she waits off
            return;
        }
        BlockPos off = o.relative(out, far);
        ShipEntity e = com.jrpetty.mcassistant.item.HarbourItems.SHIP.get().create(level);
        if (e == null) return;
        e.setUp(s.id, s.kind, s.colour, s.name, b.bow());
        e.setFitting(s.fittingTag());
        e.moveTo(off.getX() + 0.5, off.getY(), off.getZ() + 0.5, 0, 0);
        level.addFreshEntity(e);
        s.entity = e.getUUID();
        s.port = port;
        s.berth = berth;
        s.origin = o;
        s.bow = b.bow();
        s.surface = sh.surface;
        s.state = Ships.State.INBOUND;
        orderIn(e, far, s.kind);
        ShipCrew.spawnAboard(level, s, e);
        Ships.dirty();
        LOG.info("[MCA-HARBOUR] {} sighted off {}, coming in to berth {}", s.name, Villages.name(port), berth);
    }

    /** She came in with nobody to see the last of it (her ship let go with the ground): at her berth now. */
    static void arriveUnseen(ServerLevel level, Ships.Ship s) {
        if (s.port != null && Ships.moor(level, s, s.port, s.berth, false)) {
            ShipCrew.spawnAboard(level, s, null);
            arrived(level, s);
        } else if (s.port != null && !Arrived.at(level, s.origin)) {
            callInBooks(level, s, s.port, s.berth);
        } else {
            s.state = Ships.State.AT_SEA;
            s.arriveAt = level.getGameTime() + 200L;
        }
    }

    /** Alongside: she is made fast, set down as blocks at her berth, everybody aboard standing on her where they stood. */
    static void makeFast(ServerLevel level, Ships.Ship s, ShipEntity e) {
        ShipDesign.Plan plan = s.plan();
        BlockPos stop = ShipPlace.blocked(level, plan, s.origin, s.bow, s.surface);
        Entity in = stop == null ? ShipPlace.inTheWay(level, plan, s.origin, s.bow, e) : null;
        if (stop != null || in != null) {
            // Something in her way: she waits. A beast swimming in her berth is shooed off (it swims clear); a person waits for.
            if (in != null && !(in instanceof net.minecraft.world.entity.player.Player) && !(in instanceof VillageFolkEntity)) {
                net.minecraft.world.phys.Vec3 away = in.position().subtract(e.position()).multiply(1, 0, 1);
                if (away.lengthSqr() < 1.0E-4) away = new net.minecraft.world.phys.Vec3(1, 0, 0);
                in.setDeltaMovement(away.normalize().scale(0.35).add(0, 0.05, 0));
                in.hurtMarked = true;
            }
            if (level.getGameTime() % 200 == 0) {
                LOG.info("[MCA-HARBOUR] {} waits to make fast at {}: {}", s.name, s.port == null ? "?" : Villages.name(s.port),
                    stop != null ? level.getBlockState(stop).getBlock().getName().getString() + " at " + stop.toShortString() : in.getName().getString() + " in her berth");
            }
            return;
        }
        if (e.distanceToSqr(s.origin.getX() + 0.5, s.origin.getY(), s.origin.getZ() + 0.5) > 2.0 * 2.0) {
            // Not quite alongside (a course that left her off her berth's line): brought up to it, never jumped there.
            e.clearOrders();
            e.order(ShipEntity.Leg.berth(s.origin.getX() + 0.5, s.origin.getZ() + 0.5, ShipEntity.degrees(s.bow), 0.07, 0F));
            e.order(ShipEntity.Leg.swing(ShipEntity.degrees(s.bow), 1.0, 0F));
            return;
        }
        e.setPos(s.origin.getX() + 0.5, s.origin.getY(), s.origin.getZ() + 0.5);
        e.setHeading(ShipEntity.degrees(s.bow));
        Bilge.floodBack(e);                                                       // the sea back first: her own blocks keep it out of her hold now
        List<Entity> riders = new ArrayList<>(e.getPassengers());
        List<net.minecraft.world.phys.Vec3> at = new ArrayList<>();
        for (Entity r : riders) at.add(e.riderWorld(r));
        LETTING.add(e.getUUID());
        try {
            e.ejectPassengers();
        } finally {
            LETTING.remove(e.getUUID());
        }
        ShipPlace.place(level, plan, s.origin, s.bow, s.stowed, 0, -1);
        s.stowed.clear();
        for (int i = 0; i < riders.size(); i++) {
            Entity r = riders.get(i);
            net.minecraft.world.phys.Vec3 p = at.get(i);
            if (r instanceof ServerPlayer sp) sp.connection.teleport(p.x, p.y + 0.05, p.z, sp.getYRot(), sp.getXRot());
            else r.setPos(p.x, p.y + 0.05, p.z);
        }
        e.discard();
        s.entity = null;
        s.state = Ships.State.MOORED;
        s.cable = 0;
        level.playSound(null, s.origin, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.6F);
        arrived(level, s);
    }

    /** In port: her dues and the customs paid, the chronicle told, the next voyage to plan. */
    static void arrived(ServerLevel level, Ships.Ship s) {
        long day = level.getDayTime() / 24000L;
        UUID port = s.port;
        if (port == null) return;
        boolean cruise = cruising(s) && s.kind != ShipClass.SMACK;
        s.dest = null;
        if (s.castStep < 0) {
            Ships.log(s, day, s.castStep == -1 ? "brought round to her berth after her launch" : "came in from the roads to her berth");
            s.castStep = 0;
            Ships.dirty();
            return;
        }
        s.cruise = false;
        if (cruise) {
            Ships.log(s, day, "came home from a turn round the bay");
            Ships.dirty();
            return;
        }
        // Her company's wages for the passage (her owner's, or the town's), and her keep when she is home.
        if (s.home != null && s.kind != ShipClass.SMACK) {
            int wages = s.kind.crew * 2, keep = port.equals(s.home) ? s.kind.upkeep() : 0;
            if (s.owner != null) {
                ShipBooks.cost(level, s, "wages", wages);                       // her own books: her owner's business
                ShipBooks.cost(level, s, "keep", keep);
            } else {
                Ledger.takeCoins(s.home, Math.min(wages + keep, Ledger.coins(s.home)));
            }
        }
        int dues = port.equals(s.home) ? 0 : dues(s.kind);
        int worth = 0;
        for (Ships.Lot l : s.cargo) if (port.equals(l.to)) worth += l.value;
        int customs = port.equals(s.home) ? 0 : worth * TaxBook.tollPercent(port) / 100 + Policies.portDuty(port, worth);   // [policylab] the port's harbour duty
        int paid = 0;
        if (dues + customs > 0 && s.home != null) {
            paid = s.owner != null ? ShipBooks.cost(level, s, "dues", dues) + ShipBooks.cost(level, s, "customs", customs)
                : Ledger.takeCoins(s.home, dues + customs);
            Ledger.addCoins(port, paid);
        }
        s.lastIn = "";
        s.outCall = true;
        s.landTotal = 0;
        for (Ships.Lot l : s.cargo) if (l.aboard && port.equals(l.to)) s.landTotal++;
        if (s.kind != ShipClass.SMACK) {
            String goods = goodsFor(s, port);
            String line = "the " + s.name + (port.equals(s.home) ? ", the town's own," : " of " + Villages.name(s.home) + ",") + " is in"
                + (s.from != null && !s.from.equals(port) ? " from " + Villages.name(s.from) : "") + (goods.isEmpty() ? " in ballast" : " with " + goods)
                + (paid > 0 ? "; she paid " + paid + " coin in dues and customs" : "");
            Villages.tell(port, day, line);
            ARRIVALS.put(port, new Seen(day, Character.toUpperCase(line.charAt(0)) + line.substring(1) + "."));
            witnesses(level, s, port, day, goods);
        }
        Ships.log(s, day, "made fast at " + Villages.name(port) + (paid > 0 ? ", paid " + paid + " coin" : ""));
        LOG.info("[MCA-HARBOUR] {} made fast at {} berth {} (dues {}, customs {})", s.name, Villages.name(port), s.berth, dues, customs);
        Ships.dirty();
    }

    /** Lost at sea? Rarely; her cargo then gone (paid for if insured), some of it ashore as salvage, the deals told. */
    static boolean lost(ServerLevel level, Ships.Ship s) {
        int chance = HarbourConfig.wreckChance() * (s.condition < 50 ? 2 : 1);
        if (chance <= 0 || level.getRandom().nextInt(100) >= chance) return false;
        wreck(level, s);
        return true;
    }

    /** She is lost: the cargo, the deals, the salvage, the insurance, the chronicle. */
    public static void wreck(ServerLevel level, Ships.Ship s) {
        long day = level.getDayTime() / 24000L;
        UUID ashore = s.dest != null ? s.dest : s.home;
        int worth = 0;
        Map<String, List<ItemStack>> saved = new HashMap<>();
        for (Ships.Lot l : s.cargo) {
            worth += l.value;
            if (l.stack.isEmpty()) continue;
            ItemStack salvage = l.stack.copyWithCount(l.stack.getCount() / 4);
            if (!salvage.isEmpty() && ashore != null) Market.intoStores(level, ashore, salvage);
            if (!l.shipment.equals("own")) saved.computeIfAbsent(l.shipment, k -> new ArrayList<>());
        }
        for (String id : saved.keySet()) {
            try {
                Shipments.lost(level, UUID.fromString(id), List.of(), "the ship carrying it, " + s.name + ", was lost at sea");
            } catch (IllegalArgumentException ignored) { }
        }
        int paidOn = s.home != null && worth > 0 ? Insurance.shipClaim(level, s.home, s.name) : 0;   // [wpc-risk] her insurer pays, from its till
        s.cargo.clear();
        s.stowed.clear();
        s.state = Ships.State.WRECKED;
        s.entity = null;
        if (s.home != null) {
            Villages.tell(s.home, day, s.title() + ", was lost at sea" + (paidOn > 0 ? "; her insurance paid " + paidOn + " coin" : "")
                + (ashore != null ? "; some of her cargo came ashore at " + Villages.name(ashore) : ""));
        }
        Ships.log(s, day, "lost at sea");
        LOG.info("[MCA-HARBOUR] {} was lost at sea (cargo worth {})", s.name, worth);
        Ships.dirty();
    }

    /** A smack's catch: cod and salmon, more in a better season, landed by her hands into the fish market. */
    static void catchOf(ServerLevel level, Ships.Ship s) {
        int cod = 8 + level.getRandom().nextInt(10), salmon = 2 + level.getRandom().nextInt(5);
        Ships.Lot a = new Ships.Lot();
        a.shipment = "catch";
        a.stack = new ItemStack(Items.COD, cod);
        a.to = s.port;
        Ships.Lot b = new Ships.Lot();
        b.shipment = "catch";
        b.stack = new ItemStack(Items.SALMON, salmon);
        b.to = s.port;
        a.aboard = true;
        b.aboard = true;
        s.cargo.add(a);
        s.cargo.add(b);
        // The catch is in her hold as she comes in.
        CompoundTagHelper.stow(level, s, List.of(a.stack.copy(), b.stack.copy()));
    }

    // ------------------------------------------------------------------ a passage sailed, with players aboard

    /** A passage under way: where she is bound, her berth there, the berth's line, her course being worked out, her course. */
    static final class Passage {
        UUID dest;
        int berth = -1;
        BlockPos origin;
        Direction bow;
        int surface;
        Vec3 off, far;
        java.util.concurrent.CompletableFuture<List<Vec3>> plotting;
        boolean sailing;
        double length;
        long started, lastTicket;
        int waits;
    }

    private static final Map<UUID, Passage> PASSAGES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Chunks loaded ahead of a ship on passage (each ticket lapses by itself a while after she has passed). */
    static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> AHEAD =
        net.minecraft.server.level.TicketType.create("mc_assistant_ship", java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 400);

    /** Her passage, if she is on one (tests, the Harbour page). */
    @Nullable
    static Passage passageOf(ShipEntity e) {
        return PASSAGES.get(e.getUUID());
    }

    static void endPassage(ShipEntity e) {
        PASSAGES.remove(e.getUUID());
    }

    /** Her speed on passage: her own, times the passage's time scale (HarbourConfig), a block a tick at most. */
    static double passageSpeed(ShipClass k) {
        return Math.min(1.0, k.speed * HarbourConfig.passageScale());
    }

    /**
     * [Ships.underWay] Outbound with players aboard: once she has stood out, her course to her port of call is worked out
     * (SeaRoute) and she sails it in the world at the passage's pace, the chunks ahead of her loaded; off the port she lines
     * up on her berth and comes in as any ship does. No way by sea, and the passage passes in a blink as it used to.
     */
    static void passageTick(ServerLevel level, Ships.Ship s, ShipEntity e) {
        Passage ps = PASSAGES.get(e.getUUID());
        long now = level.getGameTime();
        if (ps == null) {
            if (!e.idle()) return;                                                // still standing out from her berth
            UUID dest = s.dest == null ? s.home : s.dest;
            ps = new Passage();
            ps.dest = dest;
            ps.started = now;
            PASSAGES.put(e.getUUID(), ps);
        }
        if (!ps.sailing && ps.plotting == null) {
            if (!lineUp(level, s, ps)) {
                if (e.idle()) e.order(ShipEntity.Leg.hold(200, 1F));              // no berth free there yet: she stands off and on
                if (++ps.waits > 30) {
                    endPassage(e);
                    passage(level, s, e);
                }
                return;
            }
            ps.started = now;
            ShipDesign.Plan plan = s.plan();
            ps.plotting = SeaRoute.plot(level, e.getX(), e.getZ(), ps.far.x, ps.far.z, ps.surface + plan.minY - 1, (int) e.getY());
            e.clearOrders();
            e.order(ShipEntity.Leg.ahead(80, s.kind.speed * 0.6, 1F));            // standing on while her course is laid off
            return;
        }
        if (!ps.sailing) {
            if (!ps.plotting.isDone()) {
                if (e.idle()) e.order(ShipEntity.Leg.hold(100, 1F));
                if (now - ps.started > 20 * 60) {                                 // a minute and no course: as it used to be
                    endPassage(e);
                    passage(level, s, e);
                }
                return;
            }
            List<Vec3> course;
            try {
                course = ps.plotting.getNow(List.of());
            } catch (RuntimeException ex) {
                course = List.of();
            }
            if (course.isEmpty()) {
                LOG.info("[MCA-HARBOUR] {}: no way by sea to {}; the passage passes in a blink", s.name, Villages.name(ps.dest));
                endPassage(e);
                passage(level, s, e);
                return;
            }
            double speed = passageSpeed(s.kind);
            e.clearOrders();
            e.setSail(1F);
            double len = 0;
            Vec3 at = e.position();
            for (int i = 0; i < course.size(); i++) {
                Vec3 w = course.get(i);
                // The last leg in to the port's offing at a gentler pace: she comes up to her berth's line under command.
                e.order(ShipEntity.Leg.to(w.x, w.z, i == course.size() - 1 ? Math.min(speed, s.kind.speed * 2) : speed, 2.5, 1F));
                len += Math.sqrt(at.distanceToSqr(w.x, at.y, w.z));
                at = new Vec3(w.x, at.y, w.z);
            }
            e.order(ShipEntity.Leg.to(ps.off.x, ps.off.z, s.kind.speed, 2.0, 1F));
            len += Math.sqrt(at.distanceToSqr(ps.off.x, at.y, ps.off.z));
            ps.length = len;
            ps.sailing = true;
            long secs = Math.round(len / speed / 20.0);
            for (ServerPlayer p : Ships.playersAboard(e)) {
                p.displayClientMessage(net.minecraft.network.chat.Component.literal(s.name + " is bound for " + Villages.name(ps.dest) + ", about "
                    + (secs < 90 ? secs + " seconds" : (secs + 30) / 60 + " minutes") + " at sea. Walk her decks as she goes; or skip the passage on the Harbour page."), false);
            }
            LOG.info("[MCA-HARBOUR] {}: a passage with {} aboard to {}, {} legs, {} blocks", s.name, Ships.playersAboard(e).size(), Villages.name(ps.dest),
                course.size() + 1, (int) len);
            return;
        }
        // Under way: the ground ahead of her loaded, and off the port, in.
        if (now - ps.lastTicket >= 20) {
            ps.lastTicket = now;
            double r = Math.toRadians(e.heading());
            for (int d = 32; d <= 128; d += 32) {
                net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(
                    net.minecraft.core.BlockPos.containing(e.getX() + Math.cos(r) * d, e.getY(), e.getZ() + Math.sin(r) * d));
                level.getChunkSource().addRegionTicket(AHEAD, cp, 3, cp);
            }
        }
        if (!e.idle()) return;
        arriveOff(level, s, e, ps);
    }

    /** Her berth at her port of call, and its line: where she lines up to come in, and the point out to sea she makes for first. */
    static boolean lineUp(ServerLevel level, Ships.Ship s, Passage ps) {
        int berth = freeBerth(level, ps.dest, s);
        Harbours.Shore sh = Harbours.shore(ps.dest);
        Port.Layout l = Port.layout(level, ps.dest);
        if (berth < 0 || sh == null || l == null) return false;
        Port.Berth b = null;
        for (Port.Berth x : Port.berths(level, ps.dest)) if (x.index() == berth) b = x;
        if (b == null) return false;
        ps.berth = berth;
        ps.origin = Port.originFor(sh, l, b, s.kind);
        ps.bow = b.bow();
        ps.surface = sh.surface;
        Direction out = b.bow().getOpposite();
        BlockPos off = ps.origin.relative(out, OFFING + 20), far = ps.origin.relative(out, OFFING + 60);
        ps.off = new Vec3(off.getX() + 0.5, off.getY(), off.getZ() + 0.5);
        ps.far = new Vec3(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
        return true;
    }

    /** Off her port of call at the end of a passage: her berth taken (or she stands off and on for it), lined up, in. */
    static void arriveOff(ServerLevel level, Ships.Ship s, ShipEntity e, Passage ps) {
        if (freeBerth(level, ps.dest, s) != ps.berth && !lineUp(level, s, ps)) {
            e.order(ShipEntity.Leg.hold(100, 0.4F));
            return;
        }
        endPassage(e);
        Harbours.Shore sh = Harbours.shore(ps.dest);
        if (sh == null) {
            passage(level, s, e);
            return;
        }
        s.port = ps.dest;
        s.berth = ps.berth;
        s.origin = ps.origin;
        s.bow = ps.bow;
        s.surface = ps.surface;
        s.state = Ships.State.INBOUND;
        // Up her berth's line, steering for it (whatever her course left her a little off it), her canvas taken in for the
        // last of it: she comes alongside exactly, and nobody aboard is jolted when she is made fast.
        float bowH = ShipEntity.degrees(ps.bow);
        Direction out = ps.bow.getOpposite();
        BlockPos in16 = ps.origin.relative(out, 16);
        e.clearOrders();
        e.setSail(1F);
        e.order(ShipEntity.Leg.berth(in16.getX() + 0.5, in16.getZ() + 0.5, bowH, s.kind.speed, 1F));
        e.order(ShipEntity.Leg.berth(ps.origin.getX() + 0.5, ps.origin.getZ() + 0.5, bowH, 0.07, 0F));
        e.order(ShipEntity.Leg.swing(bowH, 1.0, 0F));
        e.order(ShipEntity.Leg.hold(20, 0F));
        for (ServerPlayer p : Ships.playersAboard(e)) {
            UUID booked = s.passengers.remove(p.getUUID());
            p.displayClientMessage(net.minecraft.network.chat.Component.literal((booked == null ? "" : "Your passage is over: ")
                + Villages.name(ps.dest) + " off the bow; " + s.name + " is coming in to her berth."), false);
        }
        Ships.dirty();
        LOG.info("[MCA-HARBOUR] {} off {} after her passage, coming in to berth {}", s.name, Villages.name(ps.dest), ps.berth);
    }

    /** [HarbourPage] Skip the rest of a passage: she is off her port of call in a blink. "" or why not. */
    public static String skip(ServerLevel level, ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity e)) return "you are not aboard a ship under way";
        Ships.Ship s = Ships.get(level, e.shipId());
        if (s == null || s.state != Ships.State.OUTBOUND) return "she is not on a passage";
        endPassage(e);
        passage(level, s, e);
        return "";
    }

    /** [HarbourPage] Her passage in a line for one aboard: bound where, how far still to go. Null if not on one. */
    @Nullable
    public static String passageWords(ServerLevel level, ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity e)) return null;
        Ships.Ship s = Ships.get(level, e.shipId());
        if (s == null || s.state != Ships.State.OUTBOUND) return null;
        Passage ps = PASSAGES.get(e.getUUID());
        UUID dest = s.dest == null ? s.home : s.dest;
        if (ps == null || !ps.sailing) return s.name + " is standing out for " + Villages.name(dest) + ".";
        double left = Math.sqrt(e.position().distanceToSqr(ps.off.x, e.getY(), ps.off.z));
        long secs = Math.round(left / passageSpeed(s.kind) / 20.0);
        return s.name + " is bound for " + Villages.name(dest) + ": about " + (int) left + " blocks to go, " + (secs < 90 ? secs + " seconds" : (secs + 30) / 60 + " minutes") + ".";
    }

    /**
     * A player aboard as she stands out of sight of land: the passage passes in a blink of darkness, and she is off her port
     * of call with him, coming in.
     */
    static void passage(ServerLevel level, Ships.Ship s, ShipEntity e) {
        List<ServerPlayer> ps = Ships.playersAboard(e);
        for (ServerPlayer p : ps) Ships.darken(p);
        UUID dest = s.dest == null ? s.home : s.dest;
        int berth = freeBerth(level, dest, s);
        Harbours.Shore sh = Harbours.shore(dest);
        Port.Layout l = Port.layout(level, dest);
        if (berth < 0 || sh == null || l == null) return;                         // she stands off and on till a berth is free
        Port.Berth b = null;
        for (Port.Berth x : Port.berths(level, dest)) if (x.index() == berth) b = x;
        if (b == null) return;
        BlockPos o = Port.originFor(sh, l, b, s.kind);
        BlockPos off = o.relative(b.bow().getOpposite(), OFFING + 20);
        level.getChunk(off.getX() >> 4, off.getZ() >> 4);
        level.getChunk(o.getX() >> 4, o.getZ() >> 4);
        // Everybody keeps his place on her deck.
        List<Entity> riders = new ArrayList<>(e.getPassengers());
        List<net.minecraft.world.phys.Vec3> spots = new ArrayList<>();
        for (Entity r : riders) spots.add(e.riderSpot(r));
        LETTING.add(e.getUUID());
        try {
            e.ejectPassengers();
        } finally {
            LETTING.remove(e.getUUID());
        }
        ShipCrew.discard(level, s);
        e.discard();
        ShipEntity n = com.jrpetty.mcassistant.item.HarbourItems.SHIP.get().create(level);
        if (n == null) return;
        n.setUp(s.id, s.kind, s.colour, s.name, b.bow());
        n.setFitting(s.fittingTag());
        n.moveTo(off.getX() + 0.5, off.getY(), off.getZ() + 0.5, 0, 0);
        n.setSail(1F);
        level.addFreshEntity(n);
        double hr = Math.toRadians(n.heading());
        for (int i = 0; i < riders.size(); i++) {
            Entity r = riders.get(i);
            if (!(r instanceof ServerPlayer p) || spots.get(i) == null) continue;
            net.minecraft.world.phys.Vec3 sp = spots.get(i);
            double x = n.getX() + sp.x * Math.cos(hr) - sp.z * Math.sin(hr), z = n.getZ() + sp.x * Math.sin(hr) + sp.z * Math.cos(hr);
            p.teleportTo(level, x, n.getY() + sp.y, z, p.getYRot() + (float) (n.heading() - e.heading()), p.getXRot());
            n.board(p);
            UUID booked = s.passengers.remove(p.getUUID());
            if (booked == null) p.displayClientMessage(net.minecraft.network.chat.Component.literal("A few days at sea. " + Villages.name(dest) + " off the bow."), false);
            else p.displayClientMessage(net.minecraft.network.chat.Component.literal("Your passage is over: " + Villages.name(dest) + " off the bow."), false);
        }
        s.entity = n.getUUID();
        s.port = dest;
        s.berth = berth;
        s.origin = o;
        s.bow = b.bow();
        s.surface = sh.surface;
        s.state = Ships.State.INBOUND;
        orderIn(n, OFFING + 20, s.kind);
        ShipCrew.spawnAboard(level, s, n);
        Ships.dirty();
        LOG.info("[MCA-HARBOUR] {}: a passage with {} aboard to {}", s.name, ps.size(), Villages.name(dest));
    }

    // ------------------------------------------------------------------ words

    /** So many ticks in words: "an hour", "half a day", "two days". */
    public static String words(long ticks) {
        if (ticks < 1500) return "an hour or so";
        if (ticks < 9000) return (ticks / 1000) + " hours";
        if (ticks < 18000) return "half a day";
        if (ticks < 30000) return "a day";
        return (ticks / 24000) + " days";
    }

    /** The Harbour page's routes: each port the town trades with by sea, how far, and the passage by brig. */
    static List<String> routeLines(ServerLevel level, Villages.Village v) {
        List<String> out = new ArrayList<>();
        if (Port.tier(v.id()).ordinal() < Port.Tier.QUAY.ordinal()) return out;
        out.add("H|Sea routes");
        List<UUID> ps = partners(level, v.id());
        if (ps.isEmpty()) out.add("M|No other port of a stone quay or better within " + REACH + " blocks.");
        for (UUID p : ps) {
            Villages.Village o = Villages.get(p);
            int d = (int) Math.sqrt(o.centre().distSqr(v.centre()));
            long t = (long) (d * 1.5 / ShipClass.BRIG.speed);
            out.add("L|" + Villages.name(p) + " (" + Port.tier(p).label + "): " + d + " blocks, about " + words(t) + " by brig.");
        }
        return out;
    }

    /** Book a passage for a player on the next ship out of this port for that one (her fare taken from his purse). */
    public static String book(ServerLevel level, ServerPlayer p, UUID port, UUID dest) {
        for (Ships.Ship s : Ships.at(level, port)) {
            if (s.state != Ships.State.MOORED || s.dest == null || !s.dest.equals(dest)) continue;
            int fare = fare(level, port, dest);
            if (!Civics.takeCoins(p, fare)) return "the fare is " + fare + " coin";
            if (!ShipBooks.takings(level, s, "fares", fare)) Ledger.addCoins(port, fare);    // her owner's ship: the fare is her takings
            s.passengers.put(p.getUUID(), dest);
            Ships.dirty();
            return "";
        }
        return "no ship in port bound for " + Villages.name(dest);
    }

    static int fare(ServerLevel level, UUID a, UUID b) {
        Villages.Village x = Villages.get(a), y = Villages.get(b);
        if (x == null || y == null) return 4;
        return Math.max(2, (int) (Math.sqrt(x.centre().distSqr(y.centre())) / 150));
    }

    /** Small helper: goods put into her books' hold while she is at sea. */

    // ------------------------------------------------------------------ [harbour] a player's freight

    public static final String FREIGHT = "freight/";

    /** The ship this folk is one of the company of, if any. */
    @Nullable
    static Ships.Ship shipOfCrew(ServerLevel level, VillageFolkEntity f) {
        for (Ships.Ship s : Ships.all(level)) if (s.crew.contains(f.getUUID())) return s;
        return null;
    }

    /** Freight for a lot from her port to her port of call: two coin, and a coin for every five hundred blocks. */
    static int freightPrice(@Nullable UUID a, @Nullable UUID b) {
        Villages.Village va = a == null ? null : Villages.get(a), vb = b == null ? null : Villages.get(b);
        double d = va == null || vb == null ? 0 : Math.sqrt(va.centre().distSqr(vb.centre()));
        return 2 + (int) (d / 500);
    }

    /**
     * [VillageFolkEntity.mobInteract] A player and a ship's company or the harbourmaster. With goods in hand, to one of a
     * ship's company at her berth with a port of call: booked as freight (he pays the freight; the lot goes on her manifest
     * and is carried aboard by the dockers as any lot is). Empty-handed, at a port where his freight has been landed: it is
     * handed to him. True if it was this.
     */
    public static boolean freightClick(VillageFolkEntity f, ServerPlayer p, ItemStack held) {
        ServerLevel level = p.serverLevel();
        Ships.Ship s = shipOfCrew(level, f);
        UUID town = s != null ? s.port : Harbours.isMaster(f) ? f.ownerId() : null;
        if (town == null) return false;
        if (held.isEmpty() || Market.isCoin(held)) {
            List<ItemStack> got = Ships.collect(level, p.getUUID(), town);
            if (got.isEmpty()) return false;
            for (ItemStack st : got) if (!p.getInventory().add(st)) p.drop(st, false);
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("Your freight, landed at " + Villages.name(town) + ": " + got.size() + " lots."), false);
            FolkTalk.speak(f, "Here's what came in for you.");
            return true;
        }
        if (s == null || held.getMaxStackSize() <= 1) return false;                // goods to ship (not the tool in his hand)
        if (s.state != Ships.State.MOORED || s.dest == null) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(s.name + " is not taking freight now" + (s.dest == null ? ": she has no port of call yet" : "")), true);
            return true;
        }
        int price = freightPrice(s.port, s.dest);
        if (!Civics.takeCoins(p, price)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("Freight to " + Villages.name(s.dest) + " is " + price + " coin a lot."), true);
            return true;
        }
        ItemStack goods = held.copy();
        held.setCount(0);
        Ships.Lot l = new Ships.Lot();
        l.shipment = FREIGHT + p.getUUID();
        l.stack = goods;
        l.want = goods.getCount();
        l.to = s.dest;
        l.from = s.port;
        l.stage = Ships.Lot.PLANNED;
        s.cargo.add(l);
        if (s.owner == null) Ledger.addCoins(s.home, price);                   // the freight into her purse
        else if (!ShipBooks.takings(level, s, "freight", price)) ShipShares.owe(s.owner, price);
        Docks.earn(level, s, price);
        Ships.log(s, Ships.day(level), "took " + p.getName().getString() + "'s freight of " + goods.getCount() + " " + Docks.words(goods) + " for " + Villages.name(s.dest));
        Ships.dirty();
        FolkTalk.speak(f, "Aye: " + goods.getCount() + " " + Docks.words(goods) + " for " + Villages.name(s.dest) + ". It'll be at the harbour office there.");
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("Booked: " + goods.getCount() + " " + Docks.words(goods) + " to " + Villages.name(s.dest)
            + " on the " + s.name + " for " + price + " coin; collect it from the harbourmaster there."), false);
        return true;
    }

    /** Tests: freight booked by a player with a ship's company. */
    public static boolean freightForTests(VillageFolkEntity f, ServerPlayer p, ItemStack held) {
        return freightClick(f, p, held);
    }

    // ------------------------------------------------------------------ [harbour] in port in the books

    /** Tests: every call made in the books, as at a port nobody is near. */
    public static volatile boolean FORCE_BOOKS;

    /**
     * Her port is asleep (nobody near) while she lies at it as blocks: she is taken up into the books there (her anchor
     * weighed, her gangplank up, what is in her hold kept as it is), and her call goes on in the books. Her ground is
     * loaded for it (a moment's work: nobody is near to see it).
     */
    static void toBooks(ServerLevel level, Ships.Ship s) {
        if (s.port == null) return;
        net.minecraft.world.phys.AABB box = ShipPlace.box(s.plan(), s.origin, s.bow).inflate(6, 0, 6);
        for (int cx = (int) Math.floor(box.minX) >> 4; cx <= (int) Math.floor(box.maxX) >> 4; cx++)
            for (int cz = (int) Math.floor(box.minZ) >> 4; cz <= (int) Math.floor(box.maxZ) >> 4; cz++) level.getChunk(cx, cz);
        for (int i = 0; i < 40 && !Ships.weigh(level, s); i++) { }
        Ships.gangplank(level, s, false);
        Ships.takeUp(level, s, false);
        s.state = Ships.State.AT_SEA;
        s.calling = true;
        s.castStep = 0;
        Docks.dropHands(level, s);
        Ships.dirty();
        LOG.info("[MCA-HARBOUR] {}: her port {} asleep; her call goes on in the books", s.name, Villages.name(s.port));
    }

    /** Come in to a port nobody is near: in port in the books (her hold landed and loaded as it is kept: Docks.workInBooks). */
    static void callInBooks(ServerLevel level, Ships.Ship s, UUID port, int berth) {
        s.port = port;
        s.berth = berth;
        s.state = Ships.State.AT_SEA;
        s.calling = true;
        s.entity = null;
        Ships.dirty();
        if (s.kind == ShipClass.SMACK) catchOf(level, s);
        arrived(level, s);
        Docks.workInBooks(level, s);
        LOG.info("[MCA-HARBOUR] {} in port at {} in the books", s.name, Villages.name(port));
    }

    /** The books' round for a ship in port in the books: set down at her berth if its ground is back and nobody sees; else her work and her sailing. */
    static void callTick(ServerLevel level, Ships.Ship s) {
        if (s.port == null) { s.calling = false; return; }
        long now = level.getGameTime();
        if (!FORCE_BOOKS) {
            Harbours.Shore sh = Harbours.shore(s.port);
            Port.Layout l = Port.layout(level, s.port);
            int berth = freeBerth(level, s.port, s);
            if (sh != null && l != null && berth >= 0) {
                Port.Berth b = null;
                for (Port.Berth x : Port.berths(level, s.port)) if (x.index() == berth) b = x;
                BlockPos o = b == null ? null : Port.originFor(sh, l, b, s.kind);
                boolean back = o != null && ShipPlace.loaded(level, s.plan(), o, b.bow()) && !TownLod.away(s.port);
                boolean seen = back && Blink.seenAt(level, o.getX(), o.getZ(), 64);
                if (back && !seen && Ships.moor(level, s, s.port, berth, false)) {
                    s.calling = false;                                           // her ground is back: she lies at her berth as blocks again
                    ShipCrew.spawnAboard(level, s, null);
                    Ships.dirty();
                    return;
                }
                if (back && seen && HarbourConfig.movement() && Ships.underSail(level) < HarbourConfig.maxUnderSail()) {
                    // [harbour5] Her port's ground back, but watched: she never appears at her berth; she stands in from the roads under
                    // sail instead (bringIn: first seen far out, out of anybody's sight), and makes fast as a ship coming in does.
                    s.calling = false;
                    s.castStep = -2;
                    s.dest = s.port;
                    s.arriveAt = now;
                    Ships.dirty();
                    LOG.info("[MCA-HARBOUR] {}: her port {} awake and watched: she comes in from the roads", s.name, Villages.name(s.port));
                    return;
                }
            }
        }
        if (s.dest == null) plan(level, s);
        Docks.workInBooks(level, s);
        if (s.dest != null && now >= s.departAt && fair(level, s)) {
            Ships.log(s, Ships.day(level), "sailed for " + Villages.name(s.dest));
            sailed(level, s);
        }
    }

    /** How far out down her berth's line a ship coming in is first put (open water nobody sees); -1 if there is none within reach. */
    static int sightingFar(ServerLevel level, BlockPos origin, Direction out, int surface) {
        int lastWet = -1;
        for (int k = OFFING + 20; k <= 300; k += 8) {
            BlockPos p = origin.relative(out, k);
            level.getChunk(p.getX() >> 4, p.getZ() >> 4);
            BlockPos w = new BlockPos(p.getX(), surface, p.getZ());
            boolean wet = level.getFluidState(w).isSource() && level.getBlockState(w.above()).isAir();
            if (!wet) break;
            lastWet = k;
            if (!Blink.seenAt(level, p.getX(), p.getZ(), 48)) return k;
        }
        return lastWet >= 0 && !Blink.seenAt(level, origin.relative(out, lastWet).getX(), origin.relative(out, lastWet).getZ(), 48) ? lastWet : -1;
    }

    /** The ground under a ship under sail kept ticking (a while after she has passed) while she is in the world. */
    static void keepLoaded(ServerLevel level, ShipEntity e) {
        if (e.tickCount % 20 != 0 && e.tickCount > 2) return;
        net.minecraft.world.level.ChunkPos cp = e.chunkPosition();
        level.getChunkSource().addRegionTicket(AHEAD, cp, 3, cp);
    }

    /** Out of orders and still in sight going out: on another stretch down her heading, away from the land. */
    static void standOn(ServerLevel level, Ships.Ship s, ShipEntity e) {
        e.order(ShipEntity.Leg.ahead(60, s.kind.speed, 1F));
    }

    /** Her trade in a few words: her home and the ports she trades with. */
    static String route(ServerLevel level, Ships.Ship s) {
        if (s.home == null || s.kind == ShipClass.SMACK) return s.kind == ShipClass.SMACK ? "the fishing grounds off " + Villages.name(s.home) : "";
        List<UUID> ps = partners(level, s.home, s.kind);
        if (ps.isEmpty()) return "";
        List<String> n = new ArrayList<>();
        for (int i = 0; i < Math.min(3, ps.size()); i++) n.add(Villages.name(ps.get(i)));
        return Villages.name(s.home) + " to " + String.join(", ", n) + " and home";
    }

    /** Her lots for this port in a few words ("wool and iron"). */
    static String goodsFor(Ships.Ship s, UUID port) {
        java.util.LinkedHashSet<String> w = new java.util.LinkedHashSet<>();
        for (Ships.Lot l : s.cargo) if (port.equals(l.to) && !l.stack.isEmpty()) w.add(Docks.words(l.stack));
        List<String> all = new ArrayList<>(w);
        if (all.isEmpty()) return "";
        if (all.size() == 1) return all.get(0);
        return String.join(", ", all.subList(0, all.size() - 1)) + " and " + all.get(all.size() - 1);
    }

    /** What she landed and took on here, for the Harbour page. */
    static void noteIn(Ships.Ship s, ItemStack st) {
        String w = st.getCount() + " " + Docks.words(st);
        s.lastIn = s.lastIn.isEmpty() ? "at " + Villages.name(s.port) + ": " + w : s.lastIn + ", " + w;
    }

    static void noteOut(Ships.Ship s, ItemStack st) {
        String w = st.getCount() + " " + Docks.words(st);
        if (s.outCall || s.lastOut.isEmpty()) {
            s.outCall = false;
            s.lastOut = "at " + Villages.name(s.port) + ": " + w;
        } else {
            s.lastOut = s.lastOut + ", " + w;
        }
    }

    // ------------------------------------------------------------------ [harbour] who saw her come in

    record Seen(long day, String line) {}

    /** The last of the town's own (or a trading) ship in at each port: the board's notice. */
    private static final Map<UUID, Seen> ARRIVALS = new java.util.concurrent.ConcurrentHashMap<>();
    /** Folk who saw a ship come in, and what they saw: only they speak of it. */
    private static final Map<UUID, Seen> SAW = new java.util.concurrent.ConcurrentHashMap<>();

    static void witnesses(ServerLevel level, Ships.Ship s, UUID port, long day, String goods) {
        if (s.origin == null || !Arrived.at(level, s.origin) || s.calling) return;  // in the books: nobody saw it
        net.minecraft.world.phys.AABB near = new net.minecraft.world.phys.AABB(s.origin).inflate(40, 12, 40);
        String line = "I saw the " + s.name + " come in" + (s.from != null && !s.from.equals(port) ? " from " + Villages.name(s.from) : "")
            + (goods.isEmpty() ? "" : " with " + goods) + ".";
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, near)) {
            if (s.crew.contains(f.getUUID())) continue;
            SAW.put(f.getUUID(), new Seen(day, line));
        }
        if (SAW.size() > 4000) SAW.entrySet().removeIf(e -> e.getValue().day() < day - 3);
    }

    /** What this folk saw come in lately (in the last three days), or null: it speaks only of what it saw. */
    @Nullable
    public static String sawLine(UUID folk, long day) {
        Seen w = SAW.get(folk);
        return w == null || w.day() < day - 3 ? null : w.line();
    }

    /** The harbourmaster's notice on the board: the last ship in (in the last two days), or null. */
    @Nullable
    public static String boardLine(UUID port, long day) {
        Seen w = ARRIVALS.get(port);
        return w == null || w.day() < day - 2 ? null : w.line();
    }

    public static void resetForTests() {
        ARRIVALS.clear();
        SAW.clear();
        CHOICE.clear();
        FITS.clear();
        FORCE_BOOKS = false;
    }

    // ------------------------------------------------------------------ [harbour] the water she fits

    /** A kind's room either side of her course: her half-beam and a block, and more for a long hull's turning circle. */
    public static int room(ShipClass k) {
        return Math.max((k.beam + 3) / 2, k.length / 4);
    }

    /** The bottom's highest that clears her: her draught and a block under the surface. */
    static int deepest(int surface, ShipClass k) {
        return surface - k.draught - 1;
    }

    /** Routes sounded for a kind: "kind|a|b" -> {fits, the day sounded}. */
    private static final Map<String, long[]> FITS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, java.util.concurrent.CompletableFuture<List<Vec3>>> SOUNDING = new java.util.concurrent.ConcurrentHashMap<>();
    /** Tests: the routes' answers set (null: sounded from the world). */
    public static volatile java.util.function.BiFunction<UUID, UUID, Boolean> FITS_FOR_TESTS;
    public static volatile java.util.function.Function<ShipClass, Boolean> KIND_FITS_FOR_TESTS;

    private static String fitKey(ShipClass k, UUID a, UUID b) {
        return a.compareTo(b) < 0 ? k.name() + "|" + a + "|" + b : k.name() + "|" + b + "|" + a;
    }

    /** What is known of the way by sea between two ports for a ship of this kind: true, false, or null (not sounded yet). */
    @Nullable
    static Boolean fitKnown(ShipClass k, @Nullable UUID a, @Nullable UUID b) {
        if (a == null || b == null || a.equals(b)) return Boolean.TRUE;
        if (KIND_FITS_FOR_TESTS != null) { Boolean f = KIND_FITS_FOR_TESTS.apply(k); if (f != null && !f) return false; }
        if (FITS_FOR_TESTS != null) { Boolean f = FITS_FOR_TESTS.apply(a, b); if (f != null) return f && channelFits(a, k) && channelFits(b, k); }
        if (!channelFits(a, k) || !channelFits(b, k)) return Boolean.FALSE;
        long[] f = FITS.get(fitKey(k, a, b));
        return f == null ? null : f[0] == 1;
    }

    /**
     * Does a ship of this kind fit the way by sea between these ports (both harbours' channels wide and deep enough for her,
     * and a course between them all in water that clears her)? Sounded once (off the server's thread) and kept a week; till
     * it is known, no.
     */
    static boolean fits(ServerLevel level, ShipClass k, @Nullable UUID a, @Nullable UUID b) {
        Boolean known = fitKnown(k, a, b);
        if (known != null) {
            long[] f = a == null || b == null ? null : FITS.get(fitKey(k, a, b));
            if (f != null && Accounts.dayNow() - f[1] > 7) FITS.remove(fitKey(k, a, b));   // sounded again a week on (the land changes)
            return known;
        }
        String key = fitKey(k, a, b);
        java.util.concurrent.CompletableFuture<List<Vec3>> sounding = SOUNDING.get(key);
        if (sounding == null) {
            Harbours.Shore sa = Harbours.shore(a), sb = Harbours.shore(b);
            if (sa == null || sb == null) { FITS.put(key, new long[]{ 0, Accounts.dayNow() }); return false; }
            BlockPos pa = sa.onDeck(1, 0), pb = sb.onDeck(1, 0);
            int surface = Math.min(sa.surface, sb.surface);
            SOUNDING.put(key, SeaRoute.plot(level, pa.getX(), pa.getZ(), pb.getX(), pb.getZ(), deepest(surface, k), surface, room(k)));
            return false;
        }
        if (!sounding.isDone()) return false;
        SOUNDING.remove(key);
        boolean ok;
        try { ok = !sounding.join().isEmpty(); } catch (RuntimeException e) { ok = false; }
        FITS.put(key, new long[]{ ok ? 1 : 0, Accounts.dayNow() });
        LOG.info("[MCA-HARBOUR] the way by sea {} - {} for a {}: {}", Villages.name(a), Villages.name(b), k.label, ok ? "fits her" : "none that clears her");
        return ok;
    }

    /** Does this harbour's channel (out from its berths to open water: Port.channel) clear a ship of this kind? */
    static boolean channelFits(UUID port, ShipClass k) {
        int[] c = Port.channel(port);
        if (c == null) return true;                                              // not measured yet (the berths were laid for their kinds)
        return c[0] >= k.beam + 2 && c[1] >= k.draught + 1;
    }

    /** A way found not to clear her after all (she fetched up in it): known unfit for her kind till it is sounded again. */
    static void markUnfit(ShipClass k, @Nullable UUID a, @Nullable UUID b) {
        if (a == null || b == null || a.equals(b)) return;
        FITS.put(fitKey(k, a, b), new long[]{ 0, Accounts.dayNow() });
        LOG.info("[MCA-HARBOUR] the way {} - {} marked unfit for a {}", Villages.name(a), Villages.name(b), k.label);
    }

    /**
     * [Ships.underWay] Fast on the ground or a bank a while with nobody at her helm: she stops trying, backs off, comes about and
     * stands out the way she came; the way she was on is marked unfit for her kind, and she goes home.
     */
    static void turnBack(ServerLevel level, Ships.Ship s, ShipEntity e) {
        UUID bound = s.state == Ships.State.INBOUND ? s.port : s.dest;
        markUnfit(s.kind, s.from != null ? s.from : s.home, bound);
        Ships.log(s, Ships.day(level), "fetched up on the way " + (bound == null ? "" : "to " + Villages.name(bound)) + " and turned back");
        e.clearOrders();
        e.setSail(0F);
        e.order(ShipEntity.Leg.astern(24, 0.10));
        e.order(ShipEntity.Leg.turn(e.heading() + 180F, 1.5, 0F));
        e.order(ShipEntity.Leg.ahead(80, s.kind.speed, 1F));
        if (s.state == Ships.State.INBOUND) {
            s.state = Ships.State.OUTBOUND;                                      // out again: in the books once she is out of sight
            s.port = s.from != null ? s.from : s.home;
        }
        s.dest = s.home;
        s.arriveAt = level.getGameTime() + passageTicks(s.kind, s.port, s.home);
        Ships.dirty();
    }

    /** Tests: the routes forgotten. */
    public static void forgetFitsForTests() {
        FITS.clear();
        SOUNDING.clear();
    }

    /** Tests: the way between two ports sounded now (waiting for the chart). */
    public static boolean fitsNowForTests(ServerLevel level, ShipClass k, UUID a, UUID b) {
        for (int i = 0; i < 400; i++) {
            if (fitKnown(k, a, b) != null) return fitKnown(k, a, b);
            fits(level, k, a, b);
            java.util.concurrent.CompletableFuture<List<Vec3>> f = SOUNDING.get(fitKey(k, a, b));
            if (f != null) { try { f.join(); } catch (RuntimeException ignored) { } }
        }
        return Boolean.TRUE.equals(fitKnown(k, a, b));
    }

    static final class CompoundTagHelper {
        static void stow(ServerLevel level, Ships.Ship s, List<ItemStack> goods) {
            ShipDesign.Plan p = s.plan();
            if (p.holds.isEmpty()) return;
            List<ItemStack> left = new ArrayList<>(goods);
            for (int[] h : p.holds) {
                if (left.isEmpty()) break;
                long key = ShipDesign.pack(h[0], h[1], h[2]);
                net.minecraft.nbt.CompoundTag t = s.stowed.computeIfAbsent(key, k -> new net.minecraft.nbt.CompoundTag());
                net.minecraft.nbt.ListTag items = t.getList("Items", 10);
                int slot = items.size();
                while (!left.isEmpty() && slot < 27) {
                    ItemStack st = left.remove(0);
                    net.minecraft.nbt.CompoundTag it = (net.minecraft.nbt.CompoundTag) st.save(level.registryAccess());
                    it.putByte("Slot", (byte) slot++);
                    items.add(it);
                }
                t.put("Items", items);
            }
        }
    }
}
