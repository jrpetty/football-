package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [seen415] A tent over every bed out at the edge of town. "In tents at the edge" was what the town said of its folk with no
 * house yet, and what stood there was two dozen beds lying about in the grass, one against the next, in the rain.
 *
 * <p>Now they are pitched in rows, a lane between them, all facing one way (away from the square, their feet to the lane), and
 * a hand puts a roof over each out of the stores: four posts and a pitched top, of wool when the town has a flock's worth over
 * what its looms and beds want (each tent the colour there is most of just then), else of boards. When the folk in it move
 * into a house the tent is struck, and every post and board of it goes back into the stores for the next.
 * A bed that lies where no tent will fit over it is carried to a place in the rows while nobody is in it, and where the hill
 * has no level ground for one ([slope422]) a place is dug into the bank for it first.
 */
final class Tents {

    private Tents() {}

    /** Where a town keeps what stands over its tents' beds: a compound by the bed's head ({"f": which way it lies}). */
    private static final String CLOTH = "tentcloth";
    /** The wool the stores keep for beds and the loom before any goes over a tent; the logs (or their worth in planks) before any is spent on one. */
    private static final int WOOL_KEPT = 24, LOGS_KEPT = 16;
    /** Six pieces of wool in a tent's top. */
    private static final int TOP = 6;
    /** From one tent to the next, across the row and from row to row. */
    private static final int ACROSS = 4, DEEP = 4;

    private static final Map<UUID, LongSet> HELD = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();

    static void resetForTests() {
        HELD.clear();
        GOING.clear();
        CURSOR.clear();
        NOWHERE.clear();
        TOLD.clear();
    }

    // ------------------------------------------------------------------ one tent

    /** One block of a tent: where, and what goes there. */
    private record Piece(BlockPos pos, BlockState want) {}

    /** What stands over a bed with its head here, lying this way: four posts, the two sloping sides, the ridge. */
    private static List<Piece> pieces(BlockPos head, Direction f, @Nullable Block wool) {
        Direction s = f.getClockWise();
        List<Piece> out = new ArrayList<>(10);
        for (int k = 0; k < 2; k++) {
            BlockPos mid = k == 0 ? head.relative(f.getOpposite()) : head;
            out.add(new Piece(mid.relative(s), Blocks.OAK_FENCE.defaultBlockState()));
            out.add(new Piece(mid.relative(s.getOpposite()), Blocks.OAK_FENCE.defaultBlockState()));
        }
        for (int k = 0; k < 2; k++) {
            BlockPos mid = k == 0 ? head.relative(f.getOpposite()) : head;
            BlockState right = wool != null ? wool.defaultBlockState() : Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, s.getOpposite());
            BlockState left = wool != null ? wool.defaultBlockState() : Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, s);
            out.add(new Piece(mid.relative(s).above(), right));
            out.add(new Piece(mid.relative(s.getOpposite()).above(), left));
            out.add(new Piece(mid.above(2), wool != null ? wool.defaultBlockState() : Blocks.OAK_SLAB.defaultBlockState()));
        }
        return out;
    }

    private static boolean stuff(BlockState st) {
        return st.is(BlockTags.WOODEN_FENCES) || st.is(BlockTags.WOODEN_STAIRS) || st.is(BlockTags.WOODEN_SLABS) || st.is(BlockTags.WOOL);
    }

    /** Is this block part of one of the town's tents? (TownBlocks: nobody's to tidy away or build into.) */
    static boolean holds(UUID village, BlockPos pos) {
        LongSet held = HELD.get(village);
        if (held == null) {
            held = new LongOpenHashSet();
            CompoundTag cloth = CivicRecord.town(village).getCompound(CLOTH);
            for (String k : cloth.getAllKeys()) {
                for (Piece p : pieces(BlockPos.of(Long.parseLong(k)), Direction.from2DDataValue(cloth.getCompound(k).getInt("f")), null)) held.add(p.pos().asLong());
            }
            // [seen415] The camp fire, and the ground round it where they sit.
            if (CivicRecord.town(village).contains(FIRE)) {
                BlockPos fire = BlockPos.of(CivicRecord.town(village).getLong(FIRE));
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) held.add(fire.offset(dx, 0, dz).asLong());
            }
            HELD.put(village, held);
        }
        return !held.isEmpty() && held.contains(pos.asLong());
    }

    /** The tent over this bed (its head) taken down, every piece of it back into the stores. */
    static void strike(ServerLevel level, Villages.Village v, BlockPos head) {
        CompoundTag town = CivicRecord.town(v.id());
        CompoundTag cloth = town.getCompound(CLOTH);
        String key = Long.toString(head.asLong());
        if (!cloth.contains(key)) return;
        List<Piece> all = pieces(head, Direction.from2DDataValue(cloth.getCompound(key).getInt("f")), null);
        for (int i = all.size() - 1; i >= 0; i--) {
            BlockPos p = all.get(i).pos();
            BlockState st = level.getBlockState(p);
            if (!stuff(st) || PlayerBlocks.placed(level, p)) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(st.getBlock())));
        }
        cloth.remove(key);
        town.put(CLOTH, cloth);
        HELD.remove(v.id());
        CivicRecord.changed();
    }

    // ------------------------------------------------------------------ the camp fire

    /** Where a town keeps its camp fire among the tents. */
    private static final String FIRE = "tentfire";
    /** [camp419] The fire is the founders' own, at their camp (gone with the last of its beds), and not the tents'. */
    private static final String CAMPS = "tentfirecamp";
    /** [camp419] Beds out in the founders' camp that are worth a fire. */
    private static final int A_CAMP = 4;

    /** The camp fire the folk in the tents sit round of an evening, or null: none laid. */
    @Nullable
    static BlockPos fire(ServerLevel level, UUID village) {
        CompoundTag town = CivicRecord.town(village);
        if (!town.contains(FIRE)) return null;
        BlockPos p = BlockPos.of(town.getLong(FIRE));
        return Arrived.at(level, p) && level.getBlockState(p).is(Blocks.CAMPFIRE) ? p : null;
    }

    /**
     * One visit: a fire laid in the open by the tents once two of them are up (one put by, or three logs and a coal), and
     * taken up again when the last tent is struck. True while a hand is about it.
     * [camp419] And one at the founders' camp from its first evening, by their beds, taken up when the last of them has a house.
     */
    private static boolean hearth(ServerLevel level, Villages.Village v) {
        CompoundTag town = CivicRecord.town(v.id());
        java.util.Set<String> tents = town.getCompound(CLOTH).getAllKeys();
        if (town.contains(FIRE)) {
            BlockPos p = BlockPos.of(town.getLong(FIRE));
            if (!Arrived.at(level, p)) return false;
            boolean there = level.getBlockState(p).is(Blocks.CAMPFIRE);
            if (there && (town.getBoolean(CAMPS) ? !campBeds(level, v).isEmpty() : !tents.isEmpty())) return false;
            if (there) {
                if (!TownJobs.atWork(level, v, "tents", p, "taking up the camp fire")) return true;
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                TownWork.give(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(Blocks.CAMPFIRE)));
            }
            town.remove(FIRE);
            town.remove(CAMPS);
            HELD.remove(v.id());
            CivicRecord.changed();
            return there;
        }
        boolean camp = campBeds(level, v).size() >= A_CAMP;
        if (!camp && tents.size() < 2) return false;
        BlockPos near = camp ? v.centre() : BlockPos.of(Long.parseLong(tents.stream().sorted().skip(tents.size() / 2).findFirst().orElseThrow()));
        BlockPos at = Arrived.at(level, near) ? firePlace(level, v, near, camp) : null;
        if (at == null || Market.stock(level, v.id(), s -> s.is(net.minecraft.world.item.Items.CAMPFIRE)) == 0
            && (Market.stock(level, v.id(), s -> s.is(ItemTags.LOGS)) < LOGS_KEPT
                || Market.stock(level, v.id(), s -> s.is(ItemTags.COALS)) < 1 && !bringsCoal(level, v, at, camp))) return false;
        if (dusk(level) ? !lights(level, v, at) : !TownJobs.atWork(level, v, "tents", at.north(2), camp ? "laying the camp fire" : "laying a camp fire by the tents")) return true;
        if (!TownBudget.earning(() -> TownLife.campfire(level, v))) return false;
        Mint.placed("Tents", true);
        level.setBlock(at, Blocks.CAMPFIRE.defaultBlockState(), 3);
        town.putLong(FIRE, at.asLong());
        if (camp) {
            town.putBoolean(CAMPS, true);
            LOG.info("[MCA-CAMP] {}: the founders' fire is lit at {}", Villages.name(v.id()), at.toShortString());
        }
        HELD.remove(v.id());
        CivicRecord.changed();
        return true;
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** [camp419] The evening, when the town's own works are over for the day and a fire is wanted most. */
    private static boolean dusk(ServerLevel level) {
        long t = level.getDayTime() % 24000L;
        return t >= 12500L && t < 16000L && !TownJobs.instantNow();
    }

    /**
     * [camp419] After dark nobody is called to the town's works: whoever is up and about nearest the place sees to the fire, and is asked
     * over if it is a few steps off. (The founders' first charcoal came out of the furnace at dusk, and they sat their first night in the
     * dark beside it.) True once somebody is there.
     */
    private static boolean lights(ServerLevel level, Villages.Village v, BlockPos at) {
        if (Raids.underAlarm(v.id()) || level.isRaining() || onTheWay(level, v.id())) return false;
        VillageFolkEntity best = null;
        double near = 40.0 * 40.0;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !TownJobs.fit(f, "tents") || Seating.sitting(f)) continue;
            double d = f.blockPosition().distSqr(at);
            if (d < near) { near = d; best = f; }
        }
        if (best == null) return false;
        if (near > 6.0 * 6.0) {
            send(best, v, at, "off to light the camp fire");
            return false;
        }
        best.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5);
        best.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        best.brain("lighting the camp fire");
        return true;
    }

    /** [camp419] Asked over to the camp fire: by whose town, where to, until when, and what for. */
    private record Going(UUID village, BlockPos at, int until, String what) {}
    private static final Map<UUID, Going> GOING = new ConcurrentHashMap<>();

    private static void send(VillageFolkEntity f, Villages.Village v, BlockPos at, String what) {
        GOING.put(f.getUUID(), new Going(v.id(), at, f.tickCount + 900, what));
        f.walkTo(at.north(2), 0.9D);
        f.brain(what);
    }

    private static boolean onTheWay(ServerLevel level, UUID village) {
        GOING.keySet().removeIf(id -> !(level.getEntity(id) instanceof VillageFolkEntity f) || !f.isAlive() || f.tickCount > GOING.get(id).until);
        for (Going g : GOING.values()) if (g.village.equals(village)) return true;
        return false;
    }

    /**
     * [camp419] From the folk's tick: asked over to the camp fire, it goes there and sees to it when it arrives. (Only told to walk there, it
     * was off on its stroll again a moment later: a fire waited an hour of the evening with a new hand asked every quarter of a minute.)
     * True while it is on its way.
     */
    static boolean errand(VillageFolkEntity f, ServerLevel level) {
        if (GOING.isEmpty()) return false;
        Going g = GOING.get(f.getUUID());
        if (g == null) return false;
        Villages.Village v = Villages.get(g.village);
        if (v == null || !g.village.equals(f.ownerId()) || f.tickCount > g.until || f.isSleeping() || Raids.underAlarm(g.village)) {
            GOING.remove(f.getUUID());
            return false;
        }
        if (f.blockPosition().distSqr(g.at) <= 4.0 * 4.0) {
            GOING.remove(f.getUUID());
            f.getNavigation().stop();
            hearth(level, v);
            return true;
        }
        if (f.getNavigation().isDone() && f.tickCount % 10 == 0) f.walkTo(g.at.north(2), 0.9D);
        f.brain(g.what);
        return true;
    }

    /**
     * [camp419] Not a coal in the stores, and somebody about the camp with one in its pack (the smelter that burned the first charcoal,
     * off for its evening stroll with it): it is asked over, and gives one for the fire. True once that one is in the stores.
     */
    private static boolean bringsCoal(ServerLevel level, Villages.Village v, BlockPos at, boolean camp) {
        if (!camp || Raids.underAlarm(v.id()) || onTheWay(level, v.id())) return false;
        VillageFolkEntity best = null;
        double near = 64.0 * 64.0;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !TownJobs.fit(f, "tents") || f.countMatching(s -> s.is(ItemTags.COALS)) < 1) continue;
            double d = f.blockPosition().distSqr(at);
            if (d < near) { near = d; best = f; }
        }
        if (best == null) return false;
        if (near > 6.0 * 6.0) {
            send(best, v, at, "off to the camp with some coal for the fire");
            return false;
        }
        ItemStack one = best.splitMatching(s -> s.is(ItemTags.COALS), 1);
        if (one.isEmpty()) return false;
        TownWork.give(level, v, one);
        best.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        best.brain("giving some coal for the camp fire");
        return Market.stock(level, v.id(), s -> s.is(ItemTags.COALS)) >= 1;
    }

    /** [camp419] The founders' beds still out round the heart. */
    private static List<BlockPos> campBeds(ServerLevel level, Villages.Village v) {
        return com.jrpetty.mcassistant.VillageSpawner.campBeds(level, v.centre());
    }

    /** [camp419] Is the fire that is lit the founders' own? */
    static boolean founders(UUID village) {
        CompoundTag town = CivicRecord.town(village);
        return town.contains(FIRE) && town.getBoolean(CAMPS);
    }

    /** [camp419] Does this folk sleep where the fire is: under one of the tents, or out at the founders' camp (or nowhere yet)? */
    static boolean sleepsByTheFire(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        BlockPos bed = f.bedPos();
        if (!CivicRecord.town(v.id()).getBoolean(CAMPS)) return bed != null && Settlers.isTent(v.id(), bed);
        int by = com.jrpetty.mcassistant.VillageSpawner.CAMP_REACH + 1;
        return bed == null || Settlers.isTent(v.id(), bed)
            || Math.max(Math.abs(bed.getX() - v.centre().getX()), Math.abs(bed.getZ() - v.centre().getZ())) <= by;
    }

    /** [camp419] A camp with its beds out and no fire, and not a coal in the stores to make one of: the first charcoal is for that. */
    static boolean fireWantsCoal(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        return v != null && !CivicRecord.town(village).contains(FIRE) && Market.stock(level, village, s -> s.is(ItemTags.COALS)) < 1
            && Market.stock(level, village, s -> s.is(net.minecraft.world.item.Items.CAMPFIRE)) == 0 && campBeds(level, v).size() >= A_CAMP;
    }

    /** Tests: where the founders' fire would go. */
    @Nullable
    static BlockPos campPlace(ServerLevel level, Villages.Village v) { return firePlace(level, v, v.centre(), true); }

    /** The nearest level, open ground by the tents (or, [camp419], past the founders' beds) with room to sit all round. */
    @Nullable
    private static BlockPos firePlace(ServerLevel level, Villages.Village v, BlockPos near, boolean camp) {
        for (int r = camp ? 6 : 3; r <= (camp ? 18 : 14); r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos g = Settlers.ground(level, near.getX() + dx, near.getZ() + dz);
                    if (g != null && Math.abs(g.getY() - near.getY()) <= 3 && round(level, v, g, camp)) return g;
                }
            }
        }
        return null;
    }

    private static boolean round(ServerLevel level, Villages.Village v, BlockPos fire, boolean camp) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos c = fire.offset(dx, 0, dz), g = Settlers.ground(level, c.getX(), c.getZ());
                if (g == null || g.getY() != fire.getY() || !open(level, v, c, camp)) return false;
                for (int y = 0; y < 3; y++) if (!TownLook.open(level.getBlockState(c.above(y)))) return false;
            }
        }
        return true;
    }

    /** Somewhere to sit round the fire that nobody has: two blocks off it, or null (it is full). */
    @Nullable
    static BlockPos byTheFire(ServerLevel level, BlockPos fire, java.util.Set<BlockPos> taken, int first) {
        // [camp419] Eight close in, eight more behind them between their shoulders, and a dozen behind those: a founding party is sixty.
        int[][] ring = { { 2, 0 }, { 0, 2 }, { -2, 0 }, { 0, -2 }, { 2, 1 }, { -1, 2 }, { -2, -1 }, { 1, -2 },
            { 3, -1 }, { 1, 3 }, { -3, 1 }, { -1, -3 }, { 3, 2 }, { -2, 3 }, { -3, -2 }, { 2, -3 },
            { 4, 0 }, { 0, 4 }, { -4, 0 }, { 0, -4 }, { 5, 2 }, { -2, 5 }, { -5, -2 }, { 2, -5 }, { 5, -2 }, { 2, 5 }, { -5, 2 }, { -2, -5 } };
        for (int k = 0; k < ring.length; k++) {
            int[] o = k < 8 ? ring[Math.floorMod(first + k, 8)] : k < 16 ? ring[8 + Math.floorMod(first + k, 8)] : ring[16 + Math.floorMod(first + k, 12)];
            BlockPos p = fire.offset(o[0], 0, o[1]);
            if (!taken.contains(p) && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return p;
        }
        return null;
    }

    // ------------------------------------------------------------------ the rows

    /** A bed laid as a tent at the edge: in the rows by this ground (the first of the town's tents, or where they are to be),
     *  or where one will go if there is no room for a row. Where its head went, or null. */
    @Nullable
    static BlockPos lay(ServerLevel level, Villages.Village v, BlockPos edge, Block bed) {
        BlockPos head = plot(level, v, edge);
        // [slope422] No room for a row: the nearest level ground there is, and never a street, a field or a bridge's deck (beds
        // stood in a line down the middle of a bridge, the folk stepping round them). A tent's place is dug for it after (tick).
        if (head == null) return Settlers.layNear(level, edge, bed, 1, FURTHEST, c -> open(level, v, c) && soil(level, c));
        Settlers.makeUp(level, head.relative(lies(level, v, edge).getOpposite()), lies(level, v, edge), bed);
        return head;
    }

    /** Which way the tents by here lie: as the bed that is there, else with their heads away from the square. */
    private static Direction lies(ServerLevel level, Villages.Village v, BlockPos edge) {
        BlockState st = level.getBlockState(edge);
        if (st.getBlock() instanceof BedBlock) return st.getValue(BedBlock.FACING);
        int dx = edge.getX() - v.centre().getX(), dz = edge.getZ() - v.centre().getZ();
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /** The nearest free place in the rows (where its bed's head would lie), or null. */
    @Nullable
    private static BlockPos plot(ServerLevel level, Villages.Village v, BlockPos edge) {
        Direction f = lies(level, v, edge), s = f.getClockWise();
        for (int r = 0; r <= 6; r++) {
            for (int j = -Math.min(r, 3); j <= Math.min(r, 3); j++) {
                for (int i = -r; i <= r; i++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
                    BlockPos at = edge.relative(s, i * ACROSS).relative(f, j * DEEP);
                    BlockPos g = Settlers.ground(level, at.getX(), at.getZ());
                    if (g != null && Math.abs(g.getY() - edge.getY()) <= 4 && clear(level, v, g, f)) return g;
                }
            }
        }
        return null;
    }

    /** [slope422] How far out from the tents a bed goes when there is no room in the rows; the most blocks dug for one tent, and the deepest. */
    private static final int FURTHEST = 20, DUG_MOST = 14, DUG_DEEP = 3;
    /** [slope422] Beds no place was found for, and when: not looked at again for {@link #AGAIN} ticks. */
    private static final Map<Long, Long> NOWHERE = new ConcurrentHashMap<>();
    private static final long AGAIN = 2400L;
    /** The quarter of a day it last said what the tents wait on. */
    private static final Map<UUID, Long> TOLD = new ConcurrentHashMap<>();

    /** [slope422] A place for a tent dug into the hillside: where the bed's head goes, and what is dug out for it. */
    private record Pitch(BlockPos head, List<BlockPos> dig) {}

    /**
     * [slope422] The nearest place in the rows a tent's floor can be dug level: a town on a hill had fourteen of its folk's beds
     * lying about its banks with nothing over them, for want of six blocks of flat ground together anywhere near.
     */
    @Nullable
    private static Pitch cut(ServerLevel level, Villages.Village v, BlockPos edge) {
        Direction f = lies(level, v, edge), s = f.getClockWise();
        Pitch best = null;
        for (int r = 0; r <= 6; r++) {
            for (int j = -r; j <= r; j++) {
                for (int i = -r; i <= r; i++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
                    BlockPos at = edge.relative(s, i * ACROSS).relative(f, j * DEEP);
                    Pitch p = cutAt(level, v, at.getX(), at.getZ(), f);
                    if (p != null && Math.abs(p.head().getY() - edge.getY()) <= 8 && (best == null || p.dig().size() < best.dig().size())) best = p;
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    /** [slope422] What it takes to dig one here, its floor at the lowest of the six columns, or null: too much, or not ours to dig. */
    @Nullable
    private static Pitch cutAt(ServerLevel level, Villages.Village v, int x, int z, Direction f) {
        BlockPos head = new BlockPos(x, 0, z), foot = head.relative(f.getOpposite());
        Direction s = f.getClockWise();
        BlockPos[] tops = new BlockPos[6];
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int k = 0; k < 2; k++) for (int a = -1; a <= 1; a++) {
            BlockPos c = (k == 0 ? foot : head).relative(s, a), g = Settlers.ground(level, c.getX(), c.getZ());
            if (g == null || !soil(level, g)) return null;
            tops[k * 3 + a + 1] = g;
            low = Math.min(low, g.getY());
            high = Math.max(high, g.getY());
        }
        if (high - low > DUG_DEEP) return null;
        BlockPos in = foot.relative(f.getOpposite()), lane = Settlers.ground(level, in.getX(), in.getZ());
        if (lane == null || Math.abs(lane.getY() - low) > 1) return null;
        List<BlockPos> dig = new ArrayList<>();
        for (BlockPos g : tops) {
            if (!open(level, v, g.atY(low)) || PlayerBlocks.placed(level, g.below())) return null;
            for (int y = g.getY() - 1; y >= low; y--) {
                BlockPos c = g.atY(y);
                if (!BuildPlots.natural(level.getBlockState(c)) || PlayerBlocks.placed(level, c) || dig.size() >= DUG_MOST) return null;
                for (Direction d : Direction.values()) if (!level.getFluidState(c.relative(d)).isEmpty()) return null;
                dig.add(c);
            }
            if (!soil(level, g.atY(low))) return null;                         // a cellar's roof, a hole under it
            for (int y = 0; y < 3; y++) if (g.getY() <= low + y && !TownLook.open(level.getBlockState(g.atY(low + y)))) return null;
        }
        return new Pitch(new BlockPos(x, low, z), dig);
    }

    /** [slope422] Dug out, the lot of it into the stores, and turf laid by the weather after. */
    private static void dig(ServerLevel level, Villages.Village v, Pitch p) {
        for (BlockPos c : p.dig()) {
            BlockPos up = c.above();
            if (!level.getBlockState(up).isAir() && TownLook.open(level.getBlockState(up))) level.setBlock(up, Blocks.AIR.defaultBlockState(), 3);
            Item back = BridgeKit.back(level.getBlockState(c));
            level.setBlock(c, Blocks.AIR.defaultBlockState(), 3);
            if (back != net.minecraft.world.item.Items.AIR) Crafts.giveBack(level, v, back, 1);
        }
    }

    /** [slope422] Is it the country's own ground underfoot here (not a deck, a floor or a path)? */
    private static boolean soil(ServerLevel level, BlockPos c) { return BuildPlots.natural(level.getBlockState(c.below())) && !hung(level, c); }

    /** [slope422] Nothing under what is stood on here: a bridge's deck (of plain stone, as like as not), a thin shelf over a drop. */
    private static boolean hung(ServerLevel level, BlockPos c) {
        for (int d = 2; d <= 3; d++) {
            BlockState st = level.getBlockState(c.below(d));
            if (st.isAir() || !st.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    /** [slope422] From the town's quicker clock (Grow, every five seconds): with a hand out at the tents it goes from one to the next. */
    static void goOn(ServerLevel level, Villages.Village v) {
        if (TownJobs.handAt(level, v.id(), "tents") == null || Raids.underAlarm(v.id()) || !Arrived.at(level, v.centre())) return;
        tick(level, v);
    }

    /** Is there level, open ground here for a bed and its tent, off the streets and nobody's, with room to get in at its foot? */
    private static boolean clear(ServerLevel level, Villages.Village v, BlockPos head, Direction f) {
        BlockPos foot = head.relative(f.getOpposite());
        Direction s = f.getClockWise();
        for (int k = 0; k < 2; k++) {
            for (int a = -1; a <= 1; a++) {
                BlockPos c = (k == 0 ? foot : head).relative(s, a);
                BlockPos g = Settlers.ground(level, c.getX(), c.getZ());
                if (g == null || g.getY() != head.getY() || !open(level, v, c) || !soil(level, c.atY(head.getY()))) return false;
                for (int y = 0; y < 3; y++) if (!TownLook.open(level.getBlockState(c.above(y)))) return false;
            }
        }
        BlockPos in = foot.relative(f.getOpposite());
        BlockPos g = Settlers.ground(level, in.getX(), in.getZ());
        return g != null && Math.abs(g.getY() - foot.getY()) <= 1;
    }

    /** Ground of nobody's in particular: no street, square, building, field, mine or player's land, and level already. */
    private static boolean open(ServerLevel level, Villages.Village v, BlockPos c) {
        return open(level, v, c, false);
    }

    /** ([camp419] {@code camp}: the square will do, while the founders are living on it.) */
    private static boolean open(ServerLevel level, Villages.Village v, BlockPos c, boolean camp) {
        int dx = c.getX() - v.centre().getX(), dz = c.getZ() - v.centre().getZ();
        return (camp || !TownPlan.isSquare(dx, dz)) && !Layouts.street(v, dx, dz) && !TownPlain.offLevel(v.id(), c.below())
            && !Villages.onFarmland(v.id(), dx, dz, 0, 0) && TownBlocks.allows(level, v, c, TownBlocks.Why.CIVIC);
    }

    // ------------------------------------------------------------------ the round

    /** One visit (TownLook, every quarter of a minute): a tent pitched, or a bed carried to where one will stand. */
    static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        CompoundTag town = CivicRecord.town(id);
        long[] beds = town.getLongArray(Settlers.TENTS);
        CompoundTag cloth = town.getCompound(CLOTH);
        // What is left over a bed that is gone (carried off, slept in by nobody and taken up some other way).
        for (String k : List.copyOf(cloth.getAllKeys())) {
            BlockPos head = BlockPos.of(Long.parseLong(k));
            if (Arrived.at(level, head) && !(level.getBlockState(head).getBlock() instanceof BedBlock)) strike(level, v, head);
        }
        if (hearth(level, v) || beds.length == 0) return;
        int cursor = Math.floorMod(CURSOR.getOrDefault(id, 0), beds.length), bare = 0, nowhere = 0;
        // [slope422] With a hand out at them, the nearest to it first: it had walked from one end of the tents to the other and back.
        VillageFolkEntity hand = TownJobs.handAt(level, id, "tents");
        if (hand != null) {
            BlockPos by = hand.blockPosition();
            beds = java.util.Arrays.stream(beds).boxed().sorted(java.util.Comparator.comparingDouble(l -> BlockPos.of(l).distSqr(by))).mapToLong(Long::longValue).toArray();
            cursor = 0;
        }
        for (int n = 0; n < beds.length; n++) {
            int at = (cursor + n) % beds.length;
            BlockPos head = BlockPos.of(beds[at]);
            if (!Arrived.at(level, head)) continue;
            BlockState st = level.getBlockState(head);
            if (!(st.getBlock() instanceof BedBlock) || PlayerBlocks.placed(level, head)) continue;
            Direction f = st.getValue(BedBlock.FACING);
            boolean ours = town.getCompound(CLOTH).contains(Long.toString(head.asLong()));
            int fits = fits(level, v, head, f, ours);
            if (fits == 0) continue;                                             // it has its tent
            if (fits > 0) {
                Block wool = wool(level, id);
                if (wool == null && !timber(level, id)) { bare++; continue; }      // nothing to pitch it of yet: but a bed in the way is moved
                CURSOR.put(id, at);
                if (!TownJobs.atWork(level, v, "tents", head.relative(f.getOpposite(), 2), "pitching a tent")) { waits(level, id, beds.length, bare, nowhere, "a hand to pitch one"); return; }
                // A roof over somebody tonight, and out of the stores whatever the town owes: four logs' worth, and it comes back.
                TownBudget.earning(() -> { pitch(level, v, head, f, wool); return true; });
                CURSOR.put(id, at + 1);
                return;
            }
            if (st.getValue(BedBlock.OCCUPIED)) continue;
            Long none = NOWHERE.get(head.asLong());                              // [slope422] looked for just now
            if (none != null && level.getGameTime() - none < AGAIN && level.getGameTime() >= none) { nowhere++; continue; }
            BlockPos level0 = plot(level, v, head);
            Pitch pit = level0 == null ? cut(level, v, head) : null;             // [slope422] none level: one dug for it
            BlockPos to = pit != null ? pit.head() : level0;
            if (to == null || to.equals(head)) { NOWHERE.put(head.asLong(), level.getGameTime()); nowhere++; continue; }
            CURSOR.put(id, at);
            if (!TownJobs.atWork(level, v, "tents", pit != null ? to : head, pit != null ? "digging a place for a tent into the bank"
                : "moving a bed to where a tent will go over it")) {
                waits(level, id, beds.length, bare, nowhere, pit != null ? "a hand to dig a place at " + to.toShortString() : "a hand to move a bed to " + to.toShortString());
                return;
            }
            if (pit != null) dig(level, v, pit);
            carry(level, v, head, f, st.getBlock(), to);
            // [slope422] And its tent over it while the hand is there: it went off to the next bed, and came back for this one a day on.
            if (level.getBlockState(to).getBlock() instanceof BedBlock && fits(level, v, to, f, false) > 0) {
                Block wool = wool(level, id);
                if (wool != null || timber(level, id)) TownBudget.earning(() -> { pitch(level, v, to, f, wool); return true; });
            }
            return;
        }
        CURSOR.put(id, cursor + 1);
        if (bare + nowhere > 0) waits(level, id, beds.length, bare, nowhere, "nothing else");
    }

    /** Once a morning and once an afternoon, the log: what the beds out at the edge wait on. */
    private static void waits(ServerLevel level, UUID id, int beds, int bare, int nowhere, String hand) {
        long half = level.getDayTime() / 6000L;
        if (Long.valueOf(half).equals(TOLD.put(id, half))) return;
        LOG.info("[MCA-TENTS] {}: {} beds out at the edge, {} with their tents; {} wait on wood or wool for a tent ({} logs, {} planks), {} have no ground for one; and on {}{}",
            Villages.name(id), beds, count(level, id)[1], bare, Market.stock(level, id, s -> s.is(ItemTags.LOGS)), Market.stock(level, id, s -> s.is(ItemTags.PLANKS)), nowhere, hand,
            TownJobs.nobodyFor(id, "tents", level.getGameTime()) ? " (nobody to spare)" : "");
    }

    /** Can a tent stand over this bed: 1 if one can and some of it is not there yet, 0 if it is all there, -1 if something is in the way. */
    private static int fits(ServerLevel level, Villages.Village v, BlockPos head, Direction f, boolean ours) {
        int want = 0;
        if (ours && hung(level, head)) return -1;                                // [slope422] one pitched out on a bridge
        for (Piece p : pieces(head, f, null)) {
            BlockState st = level.getBlockState(p.pos());
            if (ours && stuff(st)) continue;
            if (!TownLook.open(st) || PlayerBlocks.placed(level, p.pos())) return -1;
            if (p.want().is(BlockTags.FENCES)) {
                if (!level.getBlockState(p.pos().below()).isFaceSturdy(level, p.pos().below(), Direction.UP)) return -1;
            }
            if (!ours && (!open(level, v, p.pos().atY(head.getY())) || !soil(level, p.pos().atY(head.getY())))) return -1;
            want++;
        }
        return want > 0 ? 1 : 0;
    }

    private static void pitch(ServerLevel level, Villages.Village v, BlockPos head, Direction f, @Nullable Block wool) {
        CompoundTag town = CivicRecord.town(v.id());
        CompoundTag cloth = CivicRecord.sub(town, CLOTH), mine = new CompoundTag();
        mine.putInt("f", f.get2DDataValue());
        cloth.put(Long.toString(head.asLong()), mine);
        HELD.remove(v.id());
        CivicRecord.changed();
        List<Piece> posts = new ArrayList<>(), sides = new ArrayList<>(), ridge = new ArrayList<>();
        for (Piece p : pieces(head, f, wool)) {
            if (stuff(level.getBlockState(p.pos()))) continue;
            (p.want().is(BlockTags.FENCES) ? posts : p.want().is(BlockTags.SLABS) ? ridge : sides).add(p);
        }
        // [organic] Each lot out of the stores all at once: put by from the last tent, else out of the boards they are made of.
        // Short of one: the rest of it next time.
        if (!posts.isEmpty() && !Crafts.fences(level, v, posts.size())) return;
        stand(level, v, posts);
        if (!sides.isEmpty() && !(wool != null ? TownWork.take(level, v, s -> s.is(wool.asItem()), sides.size())
                : boards(level, v, ItemTags.WOODEN_STAIRS, sides.size(), (sides.size() * 3 + 1) / 2))) return;
        stand(level, v, sides);
        if (!ridge.isEmpty() && !boards(level, v, ItemTags.WOODEN_SLABS, ridge.size(), (ridge.size() + 1) / 2)) return;
        stand(level, v, ridge);
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity who) || !head.equals(who.bedPos())) continue;
            if (level.random.nextInt(3) == 0 && !who.isSleeping()) {
                FolkTalk.speak(who, FolkTalk.pick(level.random, "A roof. Well, a lid.", "It leans, but it leans over me.", "That'll keep the dew off.",
                    "I've had worse landlords.", "Nobody build a house on my account. No, wait. Do.", "Four posts and a top. I'm practically a householder."));
            }
            break;
        }
    }

    static void clothForTests(UUID village, BlockPos head, Direction f) {
        CompoundTag mine = new CompoundTag();
        mine.putInt("f", f.get2DDataValue());
        CivicRecord.sub(CivicRecord.town(village), CLOTH).put(Long.toString(head.asLong()), mine);
        HELD.remove(village);
    }

    /** So many of these put by, of one wood, else the planks they are made of. */
    private static boolean boards(ServerLevel level, Villages.Village v, net.minecraft.tags.TagKey<Item> what, int n, int planks) {
        for (String w : TownWood.order(level, v.id())) {
            if (TownWork.take(level, v, s -> s.is(what) && w.equals(TownWood.of(s.getItem())), n)) {
                TownWood.used(level, v, w);
                return true;
            }
        }
        return Crafts.usePlanks(level, v, planks);
    }

    /** What has just been paid for, stood in the wood it was paid in. */
    private static void stand(ServerLevel level, Villages.Village v, List<Piece> lot) {
        for (Piece p : lot) {
            Mint.placed("Tents", true);
            level.setBlock(p.pos(), TownWood.local(level, v, p.want()), 3);
        }
    }

    /** A bed carried from here to a place in the rows; whoever sleeps in it sleeps in it there. */
    private static void carry(ServerLevel level, Villages.Village v, BlockPos head, Direction f, Block bed, BlockPos to) {
        VillageFolkEntity sleeper = null;
        for (AssistantEntity a : Villages.folkOf(v.id())) if (a instanceof VillageFolkEntity w && head.equals(w.bedPos())) { sleeper = w; break; }
        if (sleeper != null && sleeper.isSleeping()) return;
        strike(level, v, head);
        level.setBlock(head.relative(f.getOpposite()), Blocks.AIR.defaultBlockState(), 2 | 16);
        level.setBlock(head, Blocks.AIR.defaultBlockState(), 3);
        Settlers.makeUp(level, to.relative(f.getOpposite()), f, bed);
        Settlers.tent(v.id(), to);
        Settlers.tents(level, v.id());                                           // the old place off the book
        if (sleeper != null) {
            sleeper.forgetBed();
            sleeper.claimBedNear(to);
        }
        Villages.recountBeds(v.id());
    }

    /** The wool a tent's top can be made of (whichever colour there is most of), or null: not enough of any one over what is kept. */
    @Nullable
    private static Block wool(ServerLevel level, UUID village) {
        if (Market.stock(level, village, s -> s.is(ItemTags.WOOL)) < WOOL_KEPT + TOP) return null;
        Block best = null;
        int most = TOP - 1;
        for (var h : net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagOrEmpty(ItemTags.WOOL)) {
            Item it = h.value();
            int n = Market.stock(level, village, s -> s.is(it));
            if (n > most) { most = n; best = Block.byItem(it); }
        }
        return best;
    }

    private static boolean timber(ServerLevel level, UUID village) {
        return Market.stock(level, village, s -> s.is(ItemTags.LOGS)) + Market.stock(level, village, s -> s.is(ItemTags.PLANKS)) / 4 >= LOGS_KEPT;
    }

    /** Tests and the books: {beds out at the edge, how many have their tent over them}. */
    static int[] count(ServerLevel level, UUID village) {
        CompoundTag town = CivicRecord.town(village);
        CompoundTag cloth = town.getCompound(CLOTH);
        int beds = 0, roofed = 0;
        for (long l : town.getLongArray(Settlers.TENTS)) {
            BlockPos head = BlockPos.of(l);
            BlockState st = level.getBlockState(head);
            if (!(st.getBlock() instanceof BedBlock)) continue;
            beds++;
            if (!cloth.contains(Long.toString(l))) continue;
            boolean all = true;
            for (Piece p : pieces(head, st.getValue(BedBlock.FACING), null)) all &= stuff(level.getBlockState(p.pos()));
            if (all) roofed++;
        }
        return new int[]{ beds, roofed };
    }
}
