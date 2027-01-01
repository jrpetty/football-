package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [way448] Something standing in the one way through a room is shifted to the wall. The furnishing of a house counted the open well of its stair as
 * floor a body could walk round by, and set its barrel upstairs in the only gap between the two pairs of beds: in every house of that drawing the far
 * pair could not be walked to, and whoever had them stood on the near bed of a night, three blocks from its own. A hand goes round the town's
 * homes, one at a time, and where a barrel, a chest or a bookshelf parts a room moves it, and all that is in it, against a wall.
 */
public final class ClearFloor {

    private ClearFloor() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    static final String WORKS = "wayin", CRATES = "wayin/2";
    /** A building looked over and found in order, or not to be put right: not looked at again for this long. */
    private static final long AGAIN = 48000L;

    /** One home waits this long for a hand, and then the next has its turn. */
    private static final long LONG = 2400L;

    private static final Map<Long, Long> SEEN = new ConcurrentHashMap<>(), SINCE = new ConcurrentHashMap<>();
    private static final Map<Long, Long> CRATES_SEEN = new ConcurrentHashMap<>(), CRATES_SINCE = new ConcurrentHashMap<>();

    public static void resetForTests() {
        SEEN.clear();
        SINCE.clear();
        CRATES_SEEN.clear();
        CRATES_SINCE.clear();
    }

    public static void tickForTests(ServerLevel level, Villages.Village v) {
        tick(level, v);
    }

    /** From the town's round, by day: one building. */
    static void tick(ServerLevel level, Villages.Village v) {
        long t = level.getDayTime() % 24000L, now = level.getGameTime();
        if (t < 1000L || t > 11000L) return;
        for (Homes.Home h : List.copyOf(Homes.homes(v.id()).values())) {               // homes only: a shop's barrels are known by where they stand
            Long last = SEEN.get(h.anchor.asLong());
            if (last != null && now >= last && now - last < AGAIN) continue;
            Ledger.Building b = Homes.building(v.id(), h.anchor);
            if (h.tenure == Homes.Tenure.PLAYER || Tenancy.held(h.anchor)) continue;      // a player's own four walls are as the player has them
            if (b == null || Ledger.raising(v.id(), h.anchor) || !Land.areaLoaded(level, h.anchor, 12)) continue;
            long since = SINCE.computeIfAbsent(h.anchor.asLong(), k -> now);
            if (!look(level, v, b) || now - since > LONG) {                               // in order, or no hand to be had for it: the next home's turn
                SEEN.put(h.anchor.asLong(), now);
                SINCE.remove(h.anchor.asLong());
            }
            break;
        }
        roundOfCrates(level, v, now);
    }

    /** [crate460] Buildings looked through for a crate at a time, until one has one. */
    private static final int A_LOOK = 8;

    /**
     * [crate453] The town's buildings, its homes among them, for a hauler's crate somebody laid as a block: taken up, and what is in it put away.
     * [crate460] On a round of its own, several at a time: a city of two hundred buildings had sixty-eight of them standing, one inside a couple's
     * front door, and looked at one building in ten seconds, a home's whole floor with it.
     */
    private static void roundOfCrates(ServerLevel level, Villages.Village v, long now) {
        int looked = 0;
        for (Ledger.Building b : List.copyOf(Ledger.buildings(v.id()))) {
            long k = b.anchor().asLong();
            Long last = CRATES_SEEN.get(k);
            if (last != null && now >= last && now - last < AGAIN) continue;
            if (Ledger.raising(v.id(), b.anchor()) || !Land.areaLoaded(level, b.anchor(), 12)) continue;
            Homes.Home h = Homes.homes(v.id()).get(k);
            if (h != null && h.tenure == Homes.Tenure.PLAYER || Tenancy.held(b.anchor())) continue;     // a player's own four walls
            long since = CRATES_SINCE.computeIfAbsent(k, q -> now);
            if (crates(level, v, b) && now - since <= LONG) return;              // one here, and a hand on its way to it
            CRATES_SEEN.put(k, now);
            CRATES_SINCE.remove(k);
            if (++looked >= A_LOOK) return;
        }
    }

    /** [crate453] A crate laid as a block in this building, where its drawing has none and no player put one: taken up by a hand. True while one is left. */
    private static boolean crates(ServerLevel level, Villages.Village v, Ledger.Building b) {
        Set<Long> drawn = new HashSet<>();                                       // what its drawing has a block at: a crate in a wall holds the wall up
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan(Rebuilding.drawing(v.id(), b), b.anchor(), b.facing(), 13)) {
            BlockPos q = p.pos();
            drawn.add(q.asLong());
            x0 = Math.min(x0, q.getX()); y0 = Math.min(y0, q.getY()); z0 = Math.min(z0, q.getZ());
            x1 = Math.max(x1, q.getX()); y1 = Math.max(y1, q.getY()); z1 = Math.max(z1, q.getZ());
        }
        if (drawn.isEmpty() || (long) (x1 - x0) * (y1 - y0) * (z1 - z0) > 200_000L) return false;
        for (BlockPos c : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            BlockState st = level.getBlockState(c);
            if (!(st.getBlock() instanceof com.jrpetty.mcassistant.block.ShippingCrateBlock) || drawn.contains(c.asLong()) || PlayerBlocks.placed(level, c)) continue;
            BlockPos at = c.immutable();
            if (!TownJobs.atWork(level, v, CRATES, at, "moving a crate out of the way")) return true;
            if (level.getBlockEntity(at) instanceof Container goods) {
                for (int i = 0; i < goods.getContainerSize(); i++) {
                    ItemStack s = goods.removeItemNoUpdate(i);
                    if (!s.isEmpty()) Crafts.store(level, v, s);
                }
            }
            level.removeBlock(at, false);
            Crafts.store(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(st.getBlock())));
            LOG.info("[MCA-SHIFTED] a {} at {} stood in the {}: taken up", st.getBlock().getName().getString(), at.toShortString(), b.structure());
            return true;
        }
        return false;
    }

    /** True while there is something here still to shift (no hand there yet). */
    private static boolean look(ServerLevel level, Villages.Village v, Ledger.Building b) {
        Decor.Room room = Decor.room(v.id(), b);
        for (BlockPos c : room.floor()) {
            BlockState st = level.getBlockState(c);
            if (!st.is(Blocks.BARREL) && !st.is(Blocks.CHEST) && !st.is(Blocks.BOOKSHELF)) continue;
            if (st.is(Blocks.CHEST) && st.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) continue;
            if (HomeStores.otherName(level, c) || ZoneChests.isVillageStore(level.getBlockEntity(c))) continue;       // somebody's own, or the town's
            if (ZoneChests.isPrivate(level, c) || PlayerBlocks.placed(level, c) || !Decor.cutsTheWay(level, c)) continue;
            Decor.Spot to = place(level, v, b, room, c);
            if (to == null && level.getBlockEntity(c) instanceof Container box && !box.isEmpty()) continue;       // nowhere for it, and things in it: left
            if (!TownJobs.atWork(level, v, WORKS, c, "shifting a " + st.getBlock().getName().getString().toLowerCase(java.util.Locale.ROOT)
                + " out of the way")) return true;
            shift(level, v, b, c, st, to);
            return true;
        }
        return false;
    }

    /** The nearest free floor by a wall that the town's gate allows and that parts nothing. */
    @javax.annotation.Nullable
    private static Decor.Spot place(ServerLevel level, Villages.Village v, Ledger.Building b, Decor.Room room, BlockPos from) {
        Set<BlockPos> taken = new HashSet<>(Decor.reserved(level, v.id(), b));
        taken.add(from);
        for (int i = 0; i < 12; i++) {
            Decor.Spot s = Decor.floorSpot(level, room, from, taken);
            if (s == null) return null;
            if (TownBlocks.mayPlace(level, v, s.at(), TownBlocks.Why.FURNISH)) return s;
            taken.add(s.at());
        }
        return null;
    }

    private static void shift(ServerLevel level, Villages.Village v, Ledger.Building b, BlockPos from, BlockState st, @javax.annotation.Nullable Decor.Spot to) {
        BlockEntity old = level.getBlockEntity(from);
        CompoundTag kept = old == null ? null : old.saveWithoutMetadata(level.registryAccess());
        if (old instanceof Container box) box.clearContent();
        level.removeBlock(from, false);
        if (to == null) {
            Crafts.store(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(st.getBlock())));               // empty, and no wall free: back to the stores
        } else {
            BlockState put = st.is(Blocks.CHEST) ? st.setValue(ChestBlock.FACING, to.facing()) : st.is(Blocks.BARREL)
                ? st.setValue(BarrelBlock.FACING, net.minecraft.core.Direction.UP) : st;
            level.setBlock(to.at(), put, 3);
            BlockEntity be = level.getBlockEntity(to.at());
            if (be != null && kept != null) {
                be.loadWithComponents(kept, level.registryAccess());
                be.setChanged();
            }
        }
        // What stood on it (a lamp, a candle) goes back to the stores: there is nothing under it now.
        BlockPos over = from.above();
        BlockState on = level.getBlockState(over);
        if (on.is(Blocks.LANTERN) || on.is(net.minecraft.tags.BlockTags.CANDLES)) {
            level.removeBlock(over, false);
            Crafts.store(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(on.getBlock())));
        }
        LOG.info("[MCA-SHIFTED] a {} at {} stood in the one way through: {}", st.getBlock().getName().getString(), from.toShortString(),
            to == null ? "taken up" : "now at " + to.at().toShortString());
        HomeMaking.moved(v.id(), b.anchor().asLong(), from, to == null ? null : to.at());
        Homes.Home h = Homes.homes(v.id()).get(b.anchor().asLong());
        if (h != null) HomeStores.resetFor(h);
    }

    /** [crate453] Tests: this building looked over for crates laid as blocks. */
    public static void cratesForTests(ServerLevel level, Villages.Village v, Ledger.Building b) { crates(level, v, b); }

    /** Tests: this building looked over now, a hand there or not. */
    public static void lookForTests(ServerLevel level, Villages.Village v, Ledger.Building b) { look(level, v, b); }

    /** Tests: the floor of this building where a thing set down would part the room, as it stands. */
    public static List<BlockPos> gapsForTests(ServerLevel level, UUID village, Ledger.Building b) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos c : Decor.room(village, b).floor()) if (level.getBlockState(c).isAir() && Decor.cutsTheWay(level, c)) out.add(c.immutable());
        return out;
    }

    /** Tests: the pieces of the age's furnishing (barrels and shelves) planned where they would part a room. */
    public static List<String> shutForTests(ServerLevel level, UUID village, Ledger.Building b, int tier) {
        List<String> out = new ArrayList<>();
        for (Interiors.Piece p : Interiors.plan(level, village, b, tier)) {
            if ((p.kind() == Interiors.Kind.BARREL || p.kind() == Interiors.Kind.SHELF) && Decor.cutsTheWay(level, p.pos())) {
                out.add(p.kind() + " at " + p.pos().subtract(b.anchor()).toShortString());
            }
        }
        return out;
    }
}
