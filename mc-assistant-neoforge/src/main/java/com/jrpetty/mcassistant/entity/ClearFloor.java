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
    static final String WORKS = "wayin", CRATES = "wayin/2", TWICE = "wayin/3";
    /** A building looked over and found in order, or not to be put right: not looked at again for this long. */
    private static final long AGAIN = 48000L;

    /** [doors474] One there is work at, and no hand came to, is looked at again after this. */
    private static final long SOONER = 4800L;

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
            boolean more = bedByTheDoor(level, v, h, b) || look(level, v, b);             // [doors474] and no bed across its own front door
            if (!more || now - since > LONG) {                                            // in order, or no hand to be had for it: the next home's turn
                SEEN.put(h.anchor.asLong(), more ? now - AGAIN + SOONER : now);
                SINCE.remove(h.anchor.asLong());
            }
            break;
        }
        roundOfCrates(level, v, now);
        DoorWays.openUp(level, v, now);                                              // [shut478]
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
            boolean more = crates(level, v, b) || twice(level, v, b) || h != null && bedByTheDoor(level, v, h, b);   // [shut478] (the homes' own round is days long in a city)
            if (more && now - since <= LONG) return;                                                     // one here, and a hand on its way to it
            // [doors474] No hand came for it: the others have their turn, and it is asked for again the same day, not two days on. (A granary stood with
            // carrots on its floor for a week: its one turn always fell when the town's hands were all out.)
            CRATES_SEEN.put(k, more ? now - AGAIN + SOONER : now);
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

    /** [twice463] Blocks a hand takes out at a visit. */
    private static final int A_VISIT = 8;

    /**
     * [twice463] A building begun, left, and taken up again a block too low (WorksBegun, before this) stands full of its own beginnings: a second floor
     * laid over the first, a worktop on every worktop, a chair on every chair, and the field it was dug out of in between. Whoever got into one was shut
     * in there, and the town's own rescue set them in the street to walk back in again: eighteen times in a day, in a town of three hundred. Known by its
     * ground floor, filled from wall to wall where its drawing leaves it open, and dug clear by hand, the blocks to the stores. True while there is more.
     */
    private static boolean twice(ServerLevel level, Villages.Village v, Ledger.Building b) {
        int base = b.anchor().getY();
        String key = "twice." + b.anchor().asLong();
        boolean known = Ledger.note(v.id(), key) != null;
        Set<Long> drawn = new HashSet<>(), pool = new HashSet<>(), furniture = new HashSet<>();
        List<BlockPos> floor = new ArrayList<>();
        BlockPos door = null;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan(Rebuilding.drawing(v.id(), b), b.anchor(), b.facing(), 13)) {
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.CLEAR) continue;
            drawn.add(p.pos().asLong());
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.WATER) pool.add(p.pos().asLong());
            if (furniture(p.part())) furniture.add(p.pos().asLong());
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.DOOR && (door == null || p.pos().getY() < door.getY())) door = p.pos();
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK && p.pos().getY() == base - 1) floor.add(p.pos().above());
        }
        if (door == null) return false;
        boolean home = HomeSites.isHouse(b.structure());
        int open = 0, full = 0;
        List<BlockPos> out = new ArrayList<>(), soil = new ArrayList<>();
        for (BlockPos c : floor) {
            boolean under = false;                                               // indoors: something of the building over it
            for (int dy = 2; dy <= 7 && !under; dy++) under = drawn.contains(c.above(dy).asLong());
            if (!under) continue;
            if (!drawn.contains(c.asLong())) {
                open++;
                if (rough(level, c, level.getBlockState(c))) full++;
            }
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos q = c.above(dy);
                if (drawn.contains(q.asLong())) {
                    // [wet478] The field's water where a cask or a table should stand: baled out too, and the cask has its place back. (An inn's whole
                    // floor was under water for weeks, from one such.)
                    // [furnish480] And its earth where a bale, a cask or a bookshelf goes: the menders let ploughland be, and this let be what was drawn.
                    if ((!pool.contains(q.asLong()) && level.getBlockState(q).is(Blocks.WATER) || furniture.contains(q.asLong())) && soil(level, q)) soil.add(q);
                    continue;
                }
                if (left(level, q)) out.add(q);
                if (soil(level, q) || home && oldPost(level, q)) soil.add(q);
            }
        }
        // [soil464] Not full of its own beginnings, but the field it was built on still lies in it: a tavern with fifteen blocks of ploughland and the
        // field's water running over its floor, where one folk after another was wedged. However little of it there is, no indoors has any use for it.
        boolean field = !known && (open < 6 || full * 5 < open * 3);
        if (field) out = soil;
        if (out.isEmpty() && field) return false;
        if (out.isEmpty()) {
            if (known) Ledger.forget(v.id(), key);
            return false;
        }
        if (!known && !field) {
            Ledger.note(v.id(), key, Integer.toString(out.size()));
            LOG.info("[MCA-SHIFTED] {}: the {} at {} stands full of its own beginnings, {} blocks: to be dug clear", Villages.name(v.id()), b.structure(),
                b.anchor().toShortString(), out.size());
        }
        BlockPos in = door;
        out.sort(java.util.Comparator.<BlockPos>comparingInt(q -> level.getBlockState(q).is(Blocks.WATER) ? 0 : 1)           // the water first, [soil464]
            .thenComparingDouble(q -> q.distSqr(in)).thenComparingInt(q -> -q.getY()));                                     // from the door in, the top first
        if (!TownJobs.atWork(level, v, TWICE, out.get(0), "clearing the floor of the " + b.structure().replace('_', ' '))) return true;
        for (int i = 0; i < out.size() && i < A_VISIT; i++) {
            BlockPos q = out.get(i);
            BlockState st = level.getBlockState(q);
            if (st.is(Blocks.WATER)) {                                          // [soil464] the field's water, baled out
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
                continue;
            }
            if (level.getBlockState(q.above()).getBlock() instanceof net.minecraft.world.level.block.BushBlock) level.destroyBlock(q.above(), true);
            if (level.getBlockState(q.above()).is(Blocks.TORCH)) {               // [doors474] the field's light on its post
                level.removeBlock(q.above(), false);
                Crafts.giveBack(level, v, net.minecraft.world.item.Items.TORCH, 1);
            }
            level.removeBlock(q, false);
            Crafts.giveBack(level, v, st.is(net.minecraft.tags.BlockTags.DIRT) || st.is(Blocks.FARMLAND) || st.is(Blocks.DIRT_PATH) ? net.minecraft.world.item.Items.DIRT
                : st.getBlock().asItem(), 1);
        }
        if (out.size() <= A_VISIT && field) {
            LOG.info("[MCA-SHIFTED] {}: the last of the field dug out of the {} at {}", Villages.name(v.id()), b.structure(), b.anchor().toShortString());
            return false;
        }
        if (out.size() <= A_VISIT) {
            Ledger.forget(v.id(), key);
            LOG.info("[MCA-SHIFTED] {}: the floor of the {} at {} is clear", Villages.name(v.id()), b.structure(), b.anchor().toShortString());
            return false;
        }
        return true;
    }

    /** [furnish480] Parts that stand on a floor: no earth belongs where one of them goes. */
    private static boolean furniture(com.jrpetty.mcassistant.entity.goal.BuildGoal.Part part) {
        return switch (part) {
            case HAY, BARREL, CHEST, BOOKSHELF, CRAFTING_TABLE, FURNACE, SMOKER, LOOM, GRINDSTONE, LECTERN, ANVIL, CAULDRON, CARPET, BED, LANTERN, TORCH, LADDER -> true;
            default -> false;
        };
    }

    /** [twice463] Something laid or left here that is no furniture: a whole block, earth that was dug round, or a piece on top of another like it. Never a player's. */
    private static boolean left(ServerLevel level, BlockPos q) {
        BlockState st = level.getBlockState(q);
        if (st.isAir() || st.hasBlockEntity() || !st.getFluidState().isEmpty() || st.getDestroySpeed(level, q) < 0.0F || PlayerBlocks.placed(level, q)) return false;
        return rough(level, q, st) || st.is(Blocks.CRAFTING_TABLE) && level.getBlockState(q.below()).is(Blocks.CRAFTING_TABLE) || st.is(Blocks.FARMLAND) || st.is(Blocks.DIRT_PATH) 
            || (st.is(net.minecraft.tags.BlockTags.STAIRS) || st.is(net.minecraft.tags.BlockTags.FENCES) || st.is(net.minecraft.tags.BlockTags.SLABS)
                || st.is(net.minecraft.tags.BlockTags.WOOL_CARPETS)) && level.getBlockState(q.below()).is(st.getBlock());
    }

    /** [soil464] A field's water, one block of it on the floor. (A lift is water too, one on another, over soul sand or magma, and its pool beside it.) */
    private static boolean ofTheField(ServerLevel level, BlockPos q) {
        if (level.getBlockState(q.below()).is(Blocks.SOUL_SAND) || level.getBlockState(q.below()).is(Blocks.MAGMA_BLOCK)) return false;
        for (BlockPos n : BlockPos.betweenClosed(q.offset(-1, 1, -1), q.offset(1, 1, 1))) if (!level.getFluidState(n).isEmpty()) return false;
        return true;
    }

    /** [soil464] Earth, ploughland or standing water here, indoors, where the drawing has none. Never a player's. */
    private static boolean soil(ServerLevel level, BlockPos q) {
        BlockState st = level.getBlockState(q);
        // [doors474] And what slides in from a dune or a drift: two houses in the red desert stood a foot deep in sand from wall to wall.
        boolean slid = st.is(net.minecraft.tags.BlockTags.SAND) || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.SNOW_BLOCK);
        return (slid || st.is(net.minecraft.tags.BlockTags.DIRT) || st.is(Blocks.FARMLAND) || st.is(Blocks.DIRT_PATH) || st.is(Blocks.WATER) && st.getFluidState().isSource() && ofTheField(level, q))
            && !PlayerBlocks.placed(level, q);
    }

    /**
     * [doors474] A post or a gate of the old field's fence, standing indoors where the drawing has none: bare, or with the field's torch on it (a
     * table's leg has its top over it). Two houses in one street had a row of them across the front room, and nobody could get in. Never a player's.
     */
    private static boolean oldPost(ServerLevel level, BlockPos q) {
        BlockState st = level.getBlockState(q), over = level.getBlockState(q.above());
        return (st.is(net.minecraft.tags.BlockTags.WOODEN_FENCES) || st.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)
            && (over.isAir() || over.is(Blocks.TORCH)) && !PlayerBlocks.placed(level, q);
    }

    private static final String BEDS = "wayin/4";

    /**
     * [doors474] A bed beyond the house's own drawing that stands right inside its door: set down elsewhere in the house if the household wants it and
     * there is room, else back to the stores. Nobody in it. True while it waits for a hand.
     */
    static boolean bedByTheDoor(ServerLevel level, Villages.Village v, Homes.Home h, Ledger.Building b) {
        if (!HomeSites.isHouse(b.structure())) return false;
        String key = "homebeds/" + h.anchor.asLong(), extra = Ledger.note(v.id(), key);
        if (extra == null || extra.isEmpty()) return false;
        for (String s : extra.split(",")) {
            BlockPos head;
            try { head = BlockPos.of(Long.parseLong(s)); } catch (NumberFormatException e) { continue; }
            if (!Homes.isBedHead(level, head) || PlayerBlocks.placed(level, head)) continue;
            BlockState bed = level.getBlockState(head);
            net.minecraft.core.Direction lie = bed.getValue(net.minecraft.world.level.block.BedBlock.FACING);
            BlockPos foot = head.relative(lie.getOpposite());
            if (!(level.getBlockState(foot).getBlock() instanceof net.minecraft.world.level.block.BedBlock) || bed.getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) continue;
            if (!besideDoor(level, head) && !besideDoor(level, foot)) continue;
            if (!TownJobs.atWork(level, v, BEDS, foot, "shifting a bed from the door")) return true;
            List<String> kept = new ArrayList<>(List.of(extra.split(",")));
            kept.remove(s);
            level.setBlock(head, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            level.setBlock(foot, Blocks.AIR.defaultBlockState(), 3);
            if (kept.isEmpty()) Ledger.forget(v.id(), key); else Ledger.note(v.id(), key, String.join(",", kept));
            List<BlockPos> beds = Homes.bedsIn(level, v.id(), h);
            BlockPos to = beds.size() < h.members.size() ? Homes.bedSpot(level, v.id(), h, beds) : null;
            if (to != null) Homes.layBed(level, v, h, to, Homes.spotLie(level, to), bed);
            else Crafts.giveBack(level, v, bed.getBlock().asItem(), 1);
            LOG.info("[MCA-SHIFTED] {}: a bed stood across the door of the house at {}: {}", Villages.name(v.id()), h.anchor.toShortString(),
                to == null ? "to the stores" : "now at " + to.toShortString());
            return false;
        }
        return false;
    }

    private static boolean besideDoor(ServerLevel level, BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(p.relative(d)).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return true;
        }
        return false;
    }

    /** [twice463] What walls and floors are laid of, and what was dug round them: no bookshelf, bale, loom or bench, which somebody put there to use. */
    private static boolean rough(ServerLevel level, BlockPos q, BlockState st) {
        return st.isCollisionShapeFullBlock(level, q) && !st.hasBlockEntity() && (st.is(net.minecraft.tags.BlockTags.PLANKS) || st.is(net.minecraft.tags.BlockTags.LOGS)
            || st.is(net.minecraft.tags.BlockTags.DIRT) || st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE));
    }

    /** [twice463] Tests: this building looked over for its own beginnings. */
    public static boolean twiceForTests(ServerLevel level, Villages.Village v, Ledger.Building b) { return twice(level, v, b); }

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
