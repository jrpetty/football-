package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.VillageBoardBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Village Board: where it stands, and what it says.
 *
 * <p>Every village has one from the day it is founded, set into the line its wall will
 * one day follow, on the inside of the square, facing the heart — so the square in front
 * of it is where the village gathers to hear the day's business (Assemblies). What it
 * says is written from the village as it is, a few times a minute: what it is building
 * and what comes after, what it is short of, the elder's orders and what the council
 * last decided; how many it is and at what trades, its stores, its homes, its purse, how
 * content it is and whether the watch is quiet; and what it is working towards — the
 * next age, the next rank, the civic its leader has the town researching (CityTree) — with
 * the latest news at the foot.
 */
public final class VillageBoards {

    private VillageBoards() {}

    /** Where each village's board stands: its bottom-left panel. */
    private static final Map<UUID, BlockPos> BOARDS = new ConcurrentHashMap<>();
    private static final Map<UUID, Direction> FACING = new ConcurrentHashMap<>();

    public static void known(ServerLevel level, BlockPos anchor, @Nullable UUID village) {
        if (village == null) return;
        BOARDS.put(village, anchor.immutable());
        BlockState st = level.getBlockState(anchor);
        if (st.getBlock() instanceof VillageBoardBlock) FACING.put(village, st.getValue(VillageBoardBlock.FACING));
    }

    public static void gone(ServerLevel level, BlockPos anchor) {
        BOARDS.entrySet().removeIf(e -> e.getValue().equals(anchor));
    }

    /** The bottom-left panel of the village's board, or null if it has none (that we know of). */
    @Nullable
    public static BlockPos boardOf(UUID village) {
        return BOARDS.get(village);
    }

    /** Which way the village's board faces (towards the square), or null. */
    @Nullable
    public static Direction facingOf(UUID village) {
        return FACING.get(village);
    }

    /** The middle of the foot of the board, where somebody stands to read it out. */
    @Nullable
    public static BlockPos lectern(UUID village) {
        BlockPos a = BOARDS.get(village);
        Direction f = FACING.get(village);
        if (a == null || f == null) return null;
        return a.relative(VillageBoardBlock.right(f), VillageBoardBlock.WIDE / 2).relative(f, 2);
    }

    public static void resetForTests() {
        BOARDS.clear();
        FACING.clear();
        WAITING.clear();
        FIRST.clear();
        CHECKED.clear();
        PREFER.clear();
        LOOKED.clear();                                  // [itemaudit]
    }

    // ------------------------------------------------------------------ putting it up

    /**
     * The founders put their board up: on the line the wall will follow, on whichever side
     * of the square has the kindest ground, in one half of that side (the avenue to the gate
     * stays clear), facing the heart. Nothing anybody built is knocked down for it — only
     * grass, flowers, saplings and leaves are cleared — so where the line is taken (a village
     * the folk moved into) it goes a little further in or out. Returns its bottom-left panel,
     * or null if there was nowhere it could stand.
     */
    @Nullable
    public static BlockPos raiseFor(ServerLevel level, Villages.Village v) {
        return raiseFor(level, v, false);
    }

    /**
     * [organic] The founders' board, put up as the town is founded (Villages.found): its posts are of what the founders
     * brought, as a founding board's before the town is (raisePending), not out of whatever village store chest stands
     * round the heart; the founders' stores are not even set down yet.
     */
    @Nullable
    public static BlockPos raiseAtFounding(ServerLevel level, Villages.Village v) {
        if (TownPlain.holdingBoard()) return null;                     // [ground3] up once the camp's ground is levelled (TownPlain)
        return raiseFor(level, v, true);
    }

    @Nullable
    private static BlockPos raiseFor(ServerLevel level, Villages.Village v, boolean founding) {
        // A village founded where its founding board stood (entity/Founding) puts its own up on
        // the same side, where the player who chose its founders last saw it.
        Direction prefer = PREFER.remove(column(v.centre()));
        Spot spot = settled(level, v.centre(), findSpot(level, v.centre(), prefer, 2.0, false), v, true);
        if (spot == null) {
            if (!WAITING.containsKey(v.id())) LOG.info("[MCA-BOARD] {}: nowhere on the square for a board", Villages.name(v.id()));
            return null;
        }
        put(level, spot, founding ? null : v);
        VillageBoardBlock.raise(level, spot.anchor(), spot.facing(), v.id());
        if (level.getBlockEntity(spot.anchor()) instanceof com.jrpetty.mcassistant.block.VillageBoardBlockEntity be) be.markRaised();
        known(level, spot.anchor(), v.id());
        LOG.info("[MCA-BOARD] {}: the board is up at {}, facing {}", Villages.name(v.id()), spot.anchor().toShortString(), spot.facing());
        return spot.anchor();
    }

    /**
     * A board for a village that is not founded yet (a Village Folk Spawner set down, entity/Founding):
     * where the founders' board would go round a heart here, on the {@code side} of it the one who set
     * the spawner down was facing, so it faces them across the heart. On rough ground where no side
     * will do as the founders would want it, anywhere on the square's edge it can stand, on longer
     * posts. Returns its bottom-left panel, or null if it could not go up at all.
     */
    @Nullable
    public static BlockPos raisePending(ServerLevel level, BlockPos heart, Direction side) {
        Spot spot = findSpot(level, heart, side, 12.0, false);
        if (spot == null) spot = findSpot(level, heart, side, 12.0, true);
        // [convert] Never against a house, across a path, on a field or by a door, even before the ground is levelled:
        // somewhere else round the heart that is not (its ground is levelled with the founding's all the same).
        if (spot == null || badPlace(level, heart, spot) != null) {
            CivicSites.Plot p = CivicSites.find(level, heart, CivicSites.Piece.BOARD, 32, null, heartColumns(heart));
            if (p != null) spot = spotOf(level, p);
        }
        if (spot == null) return null;
        put(level, spot, null);
        VillageBoardBlock.raise(level, spot.anchor(), spot.facing(), null);
        LOG.info("[MCA-BOARD] a founding board is up at {}, facing {}", spot.anchor().toShortString(), spot.facing());
        return spot.anchor();
    }

    // ------------------------------------------------------------------ [itemaudit] putting it back up

    /** How often a town looks to see that its board still stands (ticks). */
    static final long KEEP_EVERY = 1200L;
    /** When each town last looked. */
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();

    /**
     * [itemaudit] A town whose board has been taken down puts up another (the town's own work, once a minute or so,
     * from TownLife): the one in its stores, or one made there and then at the bench of the stores' signs, planks and
     * a book, as the board's recipe has it, and set up where the founders would have put theirs. A town's own board
     * gives nothing back when it comes down (VillageBoardBlock.takeDown), so the stores pay for each. The first look
     * after a start only notes the time: a board whose chunk has just loaded has not yet told the town it stands.
     */
    public static void keep(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long now = level.getGameTime();
        if (FIRST.contains(id) && GroundCrew.ready(groundKey(id))) raiseWaiting(level, v);   // [convert]
        Long last = LOOKED.get(id);
        if (last == null || now < last) {
            LOOKED.put(id, now);
            return;
        }
        if (now - last < KEEP_EVERY) return;
        LOOKED.put(id, now);
        keepNow(level, v);
    }

    /** The look, now: what the town did about its board, or null when it stands (or the town cannot run to one yet). */
    @Nullable
    public static String keepNow(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (!Arrived.at(level, v.centre()) || Raids.underAlarm(id)) return null;
        BlockPos at = BOARDS.get(id);
        if (at != null && Arrived.at(level, at) && level.getBlockState(at).getBlock() instanceof VillageBoardBlock && CHECKED.add(id)) {
            String moved = moveIfBroken(level, v, at);                  // [convert] once: a board on stilts or in water
            if (moved != null) return moved;
        }
        if (at != null && (!Arrived.at(level, at) || level.getBlockState(at).getBlock() instanceof VillageBoardBlock)) return null;
        if (at == null) {
            // Not heard of: a board may stand all the same, in a chunk whose blocks are not ticking. Looked for along the
            // lines a board goes on (a thousand blocks, once a minute, and only while the town has not heard of one).
            BlockPos found = standing(level, v.centre());
            if (found != null) {
                known(level, found, id);
                return null;
            }
        }
        Direction faced = FACING.get(id);
        Spot spot = settled(level, v.centre(), findSpot(level, v.centre(), faced == null ? null : faced.getOpposite(), 2.0, false), v, false);
        if (spot == null) return null;
        net.minecraft.world.item.Item board = com.jrpetty.mcassistant.McAssistantMod.VILLAGE_BOARD_ITEM.get();
        java.util.function.Predicate<net.minecraft.world.item.ItemStack> isBoard = s -> s.is(board);
        boolean made = false;
        if (Market.stock(level, id, isBoard) <= 0) {
            if (!Tiers.allows(level, Villages.ageOf(id), board)) return null;
            Bench.Hand hand = Bench.handOf(level, v, null, "workshop");
            Bench.Plan plan = Bench.plan(level, v, board, 1, hand);
            if (!plan.ok()) {
                LOG.info("[MCA-BOARD] {}: no board on the square, and the stores are short of {} for one", Villages.name(id), plan.shortOf);
                return null;
            }
            if (!TownJobs.atWork(level, v, "board", spot.anchor(), "making the town a new board")) return null;
            if (Bench.make(level, v, plan, null, hand).isEmpty()) return null;
            made = true;
        } else if (!TownJobs.atWork(level, v, "board", spot.anchor(), "putting the town's board back up")) {
            return null;
        }
        if (!TownWork.take(level, v, isBoard, 1)) return null;
        put(level, spot, v);
        VillageBoardBlock.raise(level, spot.anchor(), spot.facing(), id);
        if (level.getBlockEntity(spot.anchor()) instanceof com.jrpetty.mcassistant.block.VillageBoardBlockEntity be) be.markRaised();
        known(level, spot.anchor(), id);
        long day = level.getDayTime() / 24000L;
        Villages.tell(id, day, made ? "a new board was made of the stores' timber and put up on the square" : "the town's board was put back up on the square");
        LOG.info("[MCA-BOARD] {}: the board {} at {}", Villages.name(id), made ? "made anew and put up" : "put back up", spot.anchor().toShortString());
        return made ? "made a new board and put it up" : "put the board back up";
    }

    // ------------------------------------------------------------------ [convert] a board put up badly, moved once

    /** Towns whose board has been looked over this session. */
    private static final java.util.Set<UUID> CHECKED = ConcurrentHashMap.newKeySet();
    /** The town's notes key for a board moved off bad ground (it is moved once, ever). */
    static final String MOVED_NOTE = "civic.boardMoved";

    /** What is wrong with a standing board so plainly that it should be moved: up on stilts over a hollow (more than
     *  four blocks over the ground under every post), or standing in water or with water where you stand to read it.
     *  Null if nothing is. */
    @Nullable
    public static String broken(ServerLevel level, BlockPos anchor) {
        BlockState st = level.getBlockState(anchor);
        if (!(st.getBlock() instanceof VillageBoardBlock)) return null;
        Direction facing = st.getValue(VillageBoardBlock.FACING);
        Direction right = VillageBoardBlock.right(facing);
        int lowest = Integer.MAX_VALUE;
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            BlockPos col = anchor.relative(right, c);
            if (!Arrived.at(level, col)) return null;
            // Down from under the board, past its posts and what grows, to what it stands on.
            int y = anchor.getY() - 1;
            while (y > anchor.getY() - 32) {
                BlockState s = level.getBlockState(col.atY(y));
                if (s.isAir() || s.is(BlockTags.LOGS) || (s.canBeReplaced() && s.getFluidState().isEmpty())) y--;
                else break;
            }
            if (!level.getFluidState(col.atY(y)).isEmpty()) return "standing in water";
            lowest = Math.min(lowest, anchor.getY() - 1 - y);
            for (int j = 1; j <= 2; j++) {
                BlockPos front = col.relative(facing, j);
                if (!Arrived.at(level, front)) return null;
                int g = groundY(level, front.getX(), front.getZ());
                if (!level.getFluidState(front.atY(g - 1)).isEmpty() || !level.getFluidState(front.atY(g)).isEmpty()) {
                    return "standing with water in front of it";
                }
            }
        }
        return lowest > 4 ? "up on stilts " + lowest + " blocks over the ground" : null;
    }

    /**
     * [colony485] Is the board under the town's square: its lowest panels below where you stand on it? A daughter town's went up on the ground
     * as the settlers found it, on a slope; the square was levelled three blocks over it afterwards, and the courtyard was then dug down
     * to the board's foot, four blocks deep into the square. Null if it is not (or the square's level is not noted).
     */
    @Nullable
    static String sunk(Villages.Village v, BlockPos anchor) {
        String n = com.jrpetty.mcassistant.village.Ledger.note(v.id(), SquareMend.LEVEL);
        if (n == null || n.isEmpty()) return null;
        int reach = com.jrpetty.mcassistant.village.TownPlan.PLAZA + 4;
        if (Math.abs(anchor.getX() - v.centre().getX()) > reach || Math.abs(anchor.getZ() - v.centre().getZ()) > reach) return null;
        int under = SquareMend.level(v) + 1 - anchor.getY();
        return under > 0 && under <= 12 ? "standing " + under + (under == 1 ? " block" : " blocks") + " under the square" : null;
    }

    /** [colony485] Is the board to be moved up onto the square, its new ground being made ready? (The courtyard waits for it.) */
    static boolean comingUp(ServerLevel level, Villages.Village v) {
        BlockPos at = BOARDS.get(v.id());
        if (at == null || sunk(v, at) == null || !Arrived.at(level, at)) return false;
        CHECKED.add(v.id());
        return moveIfBroken(level, v, at) == null && !CHECKED.contains(v.id());
    }

    /** A board standing badly (see {@link #broken}), taken down and put up again on a good plot, once in the town's life;
     *  the town told in its chronicle. What was done, or null. */
    @Nullable
    private static String moveIfBroken(ServerLevel level, Villages.Village v, BlockPos anchor) {
        // Only the town's own board (put up by it, not one a player set up where they wanted it).
        if (!(level.getBlockEntity(anchor) instanceof com.jrpetty.mcassistant.block.VillageBoardBlockEntity own) || !own.raised()) return null;
        if (com.jrpetty.mcassistant.village.Ledger.note(v.id(), MOVED_NOTE) != null) return null;
        String why = broken(level, anchor);
        boolean low = false;
        if (why == null) {
            why = sunk(v, anchor);                                           // [colony485]
            low = why != null;
        }
        if (why == null) return null;
        Direction facing = level.getBlockState(anchor).getValue(VillageBoardBlock.FACING);
        CivicSites.Plot p = null;
        Spot onto = null;
        if (low) {
            // Up onto the square: where the founders would put it, now that the square is level (or any good plot no lower than it).
            StringBuilder not = new StringBuilder();
            onto = findSpot(level, v.centre(), facing.getOpposite(), 2.0, false, sp -> {
                if (sp.base() <= SquareMend.level(v)) return false;
                CivicSites.Plot on = CivicSites.checkOnSquare(level, v.centre(), CivicSites.Piece.BOARD, sp.anchor().atY(sp.base() - 1), sp.facing());
                String no = on == null ? "off the ground read" : on.ready() ? null : on.verdict().why();
                if (on != null && (no == null || on.verdict().fit() && !no.equals("wants levelling") && !no.equals("trees to clear"))) return true;
                not.append("; ").append(sp.anchor().toShortString()).append(": ").append(no);
                return false;
            });
            if (onto == null) LOG.info("[MCA-BOARD] {}: the board at {} is {}; nowhere on the square's lines for it{}", Villages.name(v.id()),
                anchor.toShortString(), why, not);
        }
        if (onto == null) p = CivicSites.find(level, v.centre(), CivicSites.Piece.BOARD, 32, null, heartColumns(v.centre()));
        if (onto == null && (p == null || low && p.origin().getY() <= SquareMend.level(v))) return null;
        if (p != null && !p.ready()) {
            // Its new ground made ready first (by a hand, where anybody could see); moved at a later look once it is.
            GroundCrew.Job job = CivicSites.groundwork(level, v, groundKey(v.id()), p, null);
            if (!job.done) { CHECKED.remove(v.id()); return null; }
            GroundCrew.forget(groundKey(v.id()));
        }
        takeDownQuietly(level, anchor, facing);
        Spot spot = onto != null ? onto : spotOf(level, p);
        put(level, spot, v);
        VillageBoardBlock.raise(level, spot.anchor(), spot.facing(), v.id());
        if (level.getBlockEntity(spot.anchor()) instanceof com.jrpetty.mcassistant.block.VillageBoardBlockEntity be) be.markRaised();
        known(level, spot.anchor(), v.id());
        com.jrpetty.mcassistant.village.Ledger.note(v.id(), MOVED_NOTE, String.valueOf(level.getDayTime() / 24000L));
        Villages.tell(v.id(), level.getDayTime() / 24000L, "the board was taken down and put up again on good ground (it was " + why + ")");
        LOG.info("[MCA-BOARD] {}: the board at {} was {}; moved to {} facing {}", Villages.name(v.id()), anchor.toShortString(), why,
            spot.anchor().toShortString(), spot.facing());
        if (low) courtUp(level, v);
        return "moved the board off bad ground";
    }

    /** [colony485] The courtyard laid before the old board, down under the square: given up, to be laid again before the new one. */
    private static void courtUp(ServerLevel level, Villages.Village v) {
        for (com.jrpetty.mcassistant.village.Ledger.Building b : new java.util.ArrayList<>(com.jrpetty.mcassistant.village.Ledger.buildings(v.id()))) {
            if (!b.structure().equals("court") || b.anchor().getY() > SquareMend.level(v)) continue;
            com.jrpetty.mcassistant.village.Ledger.unbuilt(v.id(), b.anchor(), b.structure());
            Villages.unbuilt(v.id(), b.structure(), b.anchor());
            Restore.abandoned(v.id(), b, level.getGameTime());
            LOG.info("[MCA-BOARD] {}: the courtyard at {}, under the square, is given up, to be laid again before the board", Villages.name(v.id()),
                b.anchor().toShortString());
        }
    }

    /** The board's panels and its posts taken away, nothing dropped. */
    private static void takeDownQuietly(ServerLevel level, BlockPos anchor, Direction facing) {
        Direction right = VillageBoardBlock.right(facing);
        for (int r = VillageBoardBlock.HIGH - 1; r >= 0; r--) {
            for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
                BlockPos p = VillageBoardBlock.cell(anchor, facing, c, r);
                if (level.getBlockState(p).getBlock() instanceof VillageBoardBlock) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        for (int c : new int[]{ 0, 3, 6, VillageBoardBlock.WIDE - 1 }) {
            BlockPos q = anchor.relative(right, c).below();
            for (int i = 0; i < 24 && level.getBlockState(q).is(BlockTags.LOGS); i++, q = q.below()) {
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
                sparePosts++;                                                    // [organic] kept to stand the board on again
            }
        }
        gone(level, anchor);
    }

    /** [convert] Tests: the board looked over again as at a start. */
    public static void lookAgainForTests(UUID village) {
        CHECKED.remove(village);
        LOOKED.remove(village);
    }

    /** The anchor of a board standing on one of the lines round this heart a board goes on, or null. */
    @Nullable
    private static BlockPos standing(ServerLevel level, BlockPos heart) {
        int line = com.jrpetty.mcassistant.village.TownPlan.PLAZA;
        for (int d : new int[]{ line, line - 2, line + 2, line - 4, line + 4 }) {
            for (Direction side : new Direction[]{ Direction.WEST, Direction.SOUTH, Direction.EAST, Direction.NORTH }) {
                Direction right = VillageBoardBlock.right(side.getOpposite());
                BlockPos mid = heart.relative(side, d);
                for (int c = -12; c < VillageBoardBlock.WIDE - 12; c++) {
                    BlockPos col = mid.relative(right, c);
                    if (!Arrived.at(level, col)) continue;
                    for (int dy = -8; dy <= 12; dy += 2) {
                        BlockPos p = col.above(dy);
                        BlockState st = level.getBlockState(p);
                        if (st.getBlock() instanceof VillageBoardBlock) return VillageBoardBlock.anchor(p, st);
                    }
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ [convert] a good place for it


    /**
     * [convert] The spot the plan's lines chose, if it is a good one (CivicSites: on solid, level ground, nothing built
     * against it or over it, no door by it, off the paths and the fields, in reach of the paths); else the best plot
     * round the heart by the shared site score, its ground made ready first if it needs it ({@code prepareNow}; else
     * kept for whoever puts the board up). A town founded on its own levelled square keeps the plan's spot, as before.
     */
    @Nullable
    private static Spot settled(ServerLevel level, BlockPos heart, @Nullable Spot planned, @Nullable Villages.Village v, boolean prepareNow) {
        if (planned != null && goodPlace(level, heart, planned)) return planned;
        // [convert] A plot whose ground was being made ready for the board, ready now: the board goes there.
        CivicSites.Plot waited = v == null ? null : WAITING.get(v.id());
        if (waited != null) {
            if (!GroundCrew.ready(groundKey(v.id()))) return null;
            WAITING.remove(v.id());
            GroundCrew.forget(groundKey(v.id()));
            return spotOf(level, waited);
        }
        CivicSites.Plot p = CivicSites.find(level, heart, CivicSites.Piece.BOARD, 32, null, heartColumns(heart));
        if (p == null) return planned;
        if (!p.ready() && v != null) {
            // Its ground made ready first, by a hand of the town where anybody could see (GroundCrew): the board waits
            // for it, and goes up when it is ready (the town's first board then and there; a new one at the next look).
            final Villages.Village town = v;
            GroundCrew.Job job = CivicSites.groundwork(level, v, groundKey(v.id()), p, prepareNow ? () -> raiseWaiting(level, town) : null);
            if (!job.done) {
                WAITING.put(v.id(), p);
                if (prepareNow) FIRST.add(v.id());
                LOG.info("[MCA-BOARD] {}: the board waits while the ground at {} is made ready ({} blocks of work)",
                    Villages.name(v.id()), p.origin().toShortString(), job.size());
                return null;
            }
            GroundCrew.forget(groundKey(v.id()));
        }
        LOG.info("[MCA-BOARD] {}: the plan's spot {} would not do ({}); the board goes at {} facing {} ({})",
            v == null ? "a founding" : Villages.name(v.id()), planned == null ? "none" : planned.anchor().toShortString(),
            planned == null ? "none on its lines" : String.valueOf(whyNot(level, heart, planned)), p.origin().toShortString(), p.facing(),
            p.verdict().why());
        return spotOf(level, p);
    }

    /** [convert] Board plots whose ground is being made ready, by town; and the towns whose first board waits on one. */
    private static final Map<UUID, CivicSites.Plot> WAITING = new ConcurrentHashMap<>();
    private static final java.util.Set<UUID> FIRST = ConcurrentHashMap.newKeySet();

    static String groundKey(UUID village) {
        return "board:" + village;
    }

    /** Is the town's board waiting on its ground being made ready? */
    public static boolean waitingForGround(UUID village) {
        return WAITING.containsKey(village);
    }

    /** The town's first board, put up on the plot made ready for it (the town's own, as at its founding). */
    private static void raiseWaiting(ServerLevel level, Villages.Village v) {
        FIRST.remove(v.id());
        CivicSites.Plot w = WAITING.remove(v.id());
        GroundCrew.forget(groundKey(v.id()));
        if (w == null || Villages.get(v.id()) == null) return;
        BlockPos at = BOARDS.get(v.id());
        if (at != null && Arrived.at(level, at) && level.getBlockState(at).getBlock() instanceof VillageBoardBlock) return;
        Spot spot = spotOf(level, w);
        put(level, spot, v);
        VillageBoardBlock.raise(level, spot.anchor(), spot.facing(), v.id());
        if (level.getBlockEntity(spot.anchor()) instanceof com.jrpetty.mcassistant.block.VillageBoardBlockEntity be) be.markRaised();
        known(level, spot.anchor(), v.id());
        LOG.info("[MCA-BOARD] {}: the board is up at {}, facing {}, on the ground made ready for it", Villages.name(v.id()),
            spot.anchor().toShortString(), spot.facing());
    }

    /** The board's spot on a plot: its first column, on posts a block over the highest ground of its row. */
    private static Spot spotOf(ServerLevel level, CivicSites.Plot p) {
        int hi = Integer.MIN_VALUE;
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            BlockPos col = p.cell(c, 0);
            hi = Math.max(hi, groundY(level, col.getX(), col.getZ()));
        }
        int base = hi + 1;
        return new Spot(p.origin().atY(base), p.facing(), base);
    }

    /** The board's plot for a spot (its row and the two in front of it), judged as the ground stands. */
    @Nullable
    private static CivicSites.Plot plotOf(ServerLevel level, BlockPos heart, Spot spot) {
        return CivicSites.check(level, heart, CivicSites.Piece.BOARD, spot.anchor().atY(spot.base() - 1), spot.facing(), true);
    }

    /** The plan's spot will do: nothing built against it or over it, no door by it, off the paths, the fields and the
     *  water, and its ground level as it stands (a drop beyond it, the shade, or a long walk to a path is no reason to
     *  move a board the plan put on a town's own square). */
    private static boolean goodPlace(ServerLevel level, BlockPos heart, Spot spot) {
        CivicSites.Plot p = CivicSites.check(level, heart, CivicSites.Piece.BOARD, spot.anchor().atY(spot.base() - 1), spot.facing(), false);
        if (p == null || !p.verdict().fit()) return false;
        String why = p.verdict().why();
        return p.ready() || !(why.equals("wants levelling") || why.equals("trees to clear"));   // [convert] flush, and no tree in the way
    }

    @Nullable
    private static String whyNot(ServerLevel level, BlockPos heart, Spot spot) {
        CivicSites.Plot p = plotOf(level, heart, spot);
        return p == null ? "off the ground read" : p.ready() ? null : p.verdict().why();
    }

    /** What makes a spot no place for a board however its ground is levelled (built against, a path, a field, water, a
     *  door), or null. */
    @Nullable
    private static String badPlace(ServerLevel level, BlockPos heart, Spot spot) {
        CivicSites.Plot p = plotOf(level, heart, spot);
        if (p == null) return null;
        String why = p.verdict().why();
        return p.verdict().fit() || why.startsWith("too ") ? null : why;
    }

    /** The heart and the ground right round it, which no board takes. */
    private static java.util.Set<Long> heartColumns(BlockPos heart) {
        java.util.Set<Long> out = new java.util.HashSet<>();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) out.add(BlockPos.asLong(heart.getX() + dx, 0, heart.getZ() + dz));
        return out;
    }

    /** The side the board of the village about to be founded here is to go on (entity/Founding). */
    public static void preferSide(BlockPos heart, Direction side) {
        PREFER.put(column(heart), side);
    }

    private static final Map<Long, Direction> PREFER = new ConcurrentHashMap<>();

    private static long column(BlockPos p) {
        return BlockPos.asLong(p.getX(), 0, p.getZ());
    }

    /** Where a board will go: its bottom-left panel, which way it faces, and the height of its foot. */
    private record Spot(BlockPos anchor, Direction facing, int base) {}

    /**
     * The best place on the square's edge round this heart for a board. {@code prefer}, if any, is the
     * side it would rather be on, by so much of the score; {@code rough} lets it stand over ground
     * up to twenty blocks out of true, on long posts.
     */
    @Nullable
    private static Spot findSpot(ServerLevel level, BlockPos heart, @Nullable Direction prefer, double bonus, boolean rough) {
        return findSpot(level, heart, prefer, bonus, rough, null);
    }

    /** The same, of the spots {@code fit} will have. */
    @Nullable
    private static Spot findSpot(ServerLevel level, BlockPos heart, @Nullable Direction prefer, double bonus, boolean rough,
                                 @Nullable java.util.function.Predicate<Spot> fit) {
        int line = com.jrpetty.mcassistant.village.TownPlan.PLAZA;
        Spot best = null;
        double bestScore = Double.MAX_VALUE;
        Direction[] sides = { Direction.WEST, Direction.SOUTH, Direction.EAST, Direction.NORTH };
        int[] lines = { line, line - 2, line + 2, line - 4, line + 4 };
        for (int d : lines) {
            // (A spot on a square already walled, picked over: a step clear of the wall's corner.)
            final int from = fit != null && d < line ? -11 : -12;
            for (Direction side : sides) {
                Direction facing = side.getOpposite();
                Direction right = VillageBoardBlock.right(facing);
                BlockPos mid = heart.relative(side, d);
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                boolean wet = false;
                for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
                    BlockPos col = mid.relative(right, from + c);
                    int g = groundY(level, col.getX(), col.getZ());
                    lo = Math.min(lo, g);
                    hi = Math.max(hi, g);
                    if (!level.getFluidState(new BlockPos(col.getX(), g - 1, col.getZ())).isEmpty()
                            || !level.getFluidState(new BlockPos(col.getX(), g, col.getZ())).isEmpty()) wet = true;
                }
                if ((wet && !rough) || hi - lo > (rough ? 20 : 6)) continue;
                int base = hi + 1;
                boolean blocked = false;
                int clearing = 0;
                for (int c = 0; c < VillageBoardBlock.WIDE && !blocked; c++) {
                    for (int r = -1; r < VillageBoardBlock.HIGH; r++) {
                        BlockState st = level.getBlockState(mid.relative(right, from + c).atY(base + r));
                        if (st.isAir()) continue;
                        if (!clearable(st)) { blocked = true; break; }
                        clearing++;
                    }
                }
                if (blocked) continue;
                double score = (hi - lo) * 4.0 + clearing * 0.5 + Math.abs(base - 1 - heart.getY()) * 2.0
                    + Math.abs(d - line) * 3.0 - (side == prefer ? bonus : 0.0) + (wet ? 40.0 : 0.0);
                if (score < bestScore) {
                    Spot here = new Spot(mid.relative(right, from).atY(base), facing, base);
                    if (fit != null && !fit.test(here)) continue;
                    bestScore = score;
                    best = here;
                }
            }
            if (best != null) break;                       // the nearest line that has room
        }
        return best;
    }

    /** [organic] Posts taken down with a board (moved, or made good), kept to stand it on again. */
    private static int sparePosts;

    /** [organic] One log for a board's post: one kept from a board taken down, else the town's stores' (any log; laid in
     *  the town's own wood, TownWood.local). False: no post. [organic3] The founders' waiting board, before there is a
     *  town, has none: it once stood on dark-oak posts out of nothing in a birch wood. It is a marker; the town's own
     *  board goes up on posts of its stores. */
    private static boolean postPaid(ServerLevel level, @Nullable Villages.Village v) {
        if (sparePosts > 0) { sparePosts--; return true; }
        if (v != null) return TownWork.take(level, v, st -> st.is(net.minecraft.tags.ItemTags.LOGS) && st.isComponentsPatchEmpty(), 1);
        return false;
    }

    /** Clear what grows where the board goes, and set it on four posts. */
    private static void put(ServerLevel level, Spot spot, @Nullable Villages.Village v) {
        Direction right = VillageBoardBlock.right(spot.facing());
        for (int c = 0; c < VillageBoardBlock.WIDE; c++) {
            for (int r = -1; r < VillageBoardBlock.HIGH; r++) {
                BlockPos p = VillageBoardBlock.cell(spot.anchor(), spot.facing(), c, r);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            if (c == 0 || c == 3 || c == 6 || c == VillageBoardBlock.WIDE - 1) {
                BlockPos foot = spot.anchor().relative(right, c);
                int g = groundY(level, foot.getX(), foot.getZ());
                for (int y = g; y < spot.base(); y++) {
                    BlockPos q = new BlockPos(foot.getX(), y, foot.getZ());
                    if (level.getBlockState(q).is(BlockTags.LOGS)) continue;
                    if (!postPaid(level, v)) break;                               // [organic] a log for every block of post
                    level.setBlock(q, TownWood.local(level, v, Blocks.DARK_OAK_LOG.defaultBlockState()), 3);
                    Mint.placed("board post", true);
                }
            }
        }
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** What may be cleared for a board: what grows, never what was built. */
    private static boolean clearable(BlockState s) {
        // A tree's trunk too (Terraform.growth: what the world grew, never a log somebody laid): in a jungle every
        // place on the square's edge had a trunk in it, and the board, and so the founding, could go nowhere.
        return s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)
            || s.getBlock() instanceof net.minecraft.world.level.block.BushBlock || Terraform.growth(s);
    }

    /** The first free block above the ground here: through trees, plants and snow to the earth. */
    private static int groundY(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        int floor = level.getMinBuildHeight() + 1;
        while (y > floor) {
            BlockState below = level.getBlockState(new BlockPos(x, y - 1, z));
            if (below.is(BlockTags.LOGS) || below.is(BlockTags.LEAVES) || below.canBeReplaced()) y--;
            else break;
        }
        return y;
    }

    // ------------------------------------------------------------------ what it says

    /** The board's lines for this village, as VillageBoardBlockEntity keeps them. */
    public static List<String> compose(ServerLevel level, @Nullable UUID id) {
        List<String> out = new ArrayList<>();
        Villages.Village v = id == null ? null : Villages.get(id);
        if (v == null) {
            List<String> ruin = Ruins.board(level, id);                 // [war-after] the board of a town that is gone: its ruin
            if (ruin != null) return ruin;
            out.add("TH|The Village Board");
            out.add("SM|No village keeps this board. Put it up in a village and it will tell you all about it.");
            return out;
        }
        long day = level.getDayTime() / 24000L;
        int folk = Villages.headcount(id);
        Villages.Age age = Villages.ageOf(id);
        out.add("TH|" + Villages.name(id));
        String elder = Villages.elderName(id);
        String era = EconomyEra.subtitle(id);                      // [eras] the town's economy, at the top of the board
        out.add("SM|" + capital(age.label) + "  ·  " + capital(Villages.rank(id).label) + "  ·  " + folk
            + (folk == 1 ? " soul" : " folk") + (era.isEmpty() ? "" : "  ·  " + era) + (elder.isEmpty() ? "" : "  ·  Elder " + elder) + "  ·  " + Calendar.name(day) + ", day " + (day + 1));   // [featlife] the day of the week

        // ---- what we're doing
        out.add("LH|What we're doing");
        String founding = Founding.boardLine(level.getServer(), id);
        if (founding != null) out.add("LG|" + founding);
        Map<String, List<String>> building = new LinkedHashMap<>();
        Map<AssistantEntity.StationTask, Integer> trades = new java.util.EnumMap<>(AssistantEntity.StationTask.class);
        int children = 0, idle = 0, working = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (a.isBaby()) { children++; continue; }
            if (a.stationTask() == AssistantEntity.StationTask.NONE) idle++;
            else trades.merge(a.stationTask(), 1, Integer::sum);
            Job j = a.peekJob();
            if (j != null && j.type() == Job.Type.BUILD && j.arg() != null) {
                String what = HomeSites.drawing(j.arg().split("\\|", 2)[0]);
                building.computeIfAbsent(what, k -> new ArrayList<>()).add(a.displayNameCap());
            }
            if (a.clientStatus().startsWith("Working")) working++;
        }
        if (building.isEmpty()) {
            String next = Villages.nextProject(id);
            List<String> wantedNow = Villages.projectsWanted(id);
            // [ages7] Wanted but set aside (the storehouse waiting on its timber and stone, a lot not found yet): not "every
            // building we want stands".
            out.add(next != null ? "LN|Next to build: " + Villages.spoken(next) + "."
                : wantedNow.isEmpty() ? "LM|Nothing to build just now: every building we want stands."
                : "LN|Next to build: " + Villages.spoken(wantedNow.get(0)) + ", set aside for now (" + Villages.setAsideWhy(id, wantedNow.get(0)) + ").");
        } else {
            for (Map.Entry<String, List<String>> b : building.entrySet()) {
                out.add("LG|Building " + Villages.spoken(b.getKey()) + " — " + String.join(", ", b.getValue()) + ".");
            }
        }
        List<String> wanted = Villages.projectsWanted(id);
        List<String> after = new ArrayList<>();
        for (String w : wanted) {
            if (building.containsKey(w) || after.contains(w)) continue;
            after.add(w);
            if (after.size() >= 4) break;
        }
        if (!after.isEmpty()) {
            List<String> words = new ArrayList<>();
            for (String w : after) words.add(Villages.spoken(w));
            out.add("LN|After that: " + String.join(", then ", words) + ".");
        }
        // The job market (JobMarket): our Wanted notices, who is on the road here, who came and went, word from other towns.
        out.addAll(JobMarket.board(level, id));
        out.addAll(Interviews.board(level, id));                  // [interviews] the interviews coming, on, or just held
        Orders.Order order = Orders.current(id);
        out.add(order == null ? "LM|Elder's orders: none yet — the elder is watching how things go."
            : "LN|Elder's orders: " + order.title + ". " + order.words);
        String plan = Leader.board(id);
        if (plan != null) out.add("LN|" + plan);
        String decided = Council.lastDecision(id);
        if (decided != null) out.add("LM|The council: " + capital(decided) + ".");
        String chosen = Council.chosen(id);
        if (chosen != null) out.add("LM|Voted to build next of the extras: " + Villages.spoken(chosen) + ".");
        List<String> shorts = new ArrayList<>();
        for (Villages.Need n : Villages.needs(level, id)) {
            if (n.task() == Villages.Task.BUILD || n.task() == Villages.Task.NONE) continue;
            shorts.add(n.amount() > 1 ? n.amount() + " " + n.what() : n.what());
            if (shorts.size() >= 4) break;
        }
        out.add(shorts.isEmpty() ? "LG|We're short of nothing that matters." : "LW|Short of: " + String.join(", ", shorts) + ".");
        String board = WantedBoard.boardLine(level, id);                          // [earning] the Wanted board's orders
        if (board != null) out.add("LW|" + board);

        // ---- [eras] our economy: its stage and road, the market town's day, what the next stage wants
        out.addAll(EconomyEra.board(level, id));

        // ---- how we're doing
        out.add("RH|How we're doing");
        out.addAll(Identity.board(level, id));                    // [identity] who we are: character, rulers, fame, traits; renown and laws
        StringBuilder t = new StringBuilder();
        for (Map.Entry<AssistantEntity.StationTask, Integer> e : trades.entrySet()) {
            if (t.length() > 0) t.append(", ");
            t.append(e.getValue()).append(' ').append(plural(e.getKey().title.toLowerCase(Locale.ROOT), e.getValue()));
        }
        out.add("RN|Our trades: " + (t.length() == 0 ? "none yet" : t) + (idle > 0 ? "; " + idle + " still choosing" : "")
            + (children > 0 ? "; " + children + (children == 1 ? " child" : " children") : "") + ".");
        String diving = Divers.jobsLine(id);                       // [diver] a town by no water says why it keeps no diver
        if (diving != null) out.add("RN|" + diving);
        out.add("RN|At work right now: " + working + " of " + Math.max(0, folk - children) + ".");
        // Who is on duty: the watch, the town's works, the scouts and envoys out on the road.
        List<String> watch = new ArrayList<>(), works = new ArrayList<>(), away = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            if (f.stationTask() == AssistantEntity.StationTask.GUARD) watch.add(f.displayNameCap());
            String job = TownJobs.doing(f);
            if (job != null) works.add(f.displayNameCap() + " (" + job + ")");
            if (f.expedition() != null) away.add(f.displayNameCap() + (f.expedition().delve() != null ? " in the caves " : " scouting ")   // [caves]
                + f.expedition().heading());
            else if (f.trip() != null && f.trip().errand() != null) away.add(f.displayNameCap() + " envoy to " + Villages.name(f.trip().destination()));
            else if (f.trip() != null) away.add(f.displayNameCap() + " with a caravan");
        }
        List<String> rota = new ArrayList<>();
        if (!watch.isEmpty()) rota.add("the watch — " + String.join(", ", watch.subList(0, Math.min(4, watch.size()))));
        if (!works.isEmpty()) rota.add("the town's works — " + String.join(", ", works));
        if (!away.isEmpty()) rota.add("away — " + String.join(", ", away));
        if (!rota.isEmpty()) out.add("RM|On duty: " + String.join("; ", rota) + ".");
        int radius = Villages.storesRadius(id);
        int food = Villages.stock(level, v.centre(), Villages.Task.FOOD, radius);
        int logs = Villages.stock(level, v.centre(), Villages.Task.LOGS, radius);
        int stone = Villages.stock(level, v.centre(), Villages.Task.STONE, radius);
        int coal = Villages.stock(level, v.centre(), Villages.Task.COAL, radius);
        int iron = Villages.stock(level, v.centre(), Villages.Task.IRON, radius);
        out.add((food < folk * 2 ? "RW" : "RN") + "|In the stores: food " + food + ", timber " + logs + ", stone " + stone
            + ", coal " + coal + ", iron " + iron + "."
            + (Storehouses.stands(id) ? " (the storehouse)" : ""));
        int room = Villages.housing(id);
        String homes = Homes.brief(level, id);                  // let, owned, saving to buy, and yesterday's rent
        out.add((room < folk ? "RW" : "RN") + "|Homes: room for " + room + ", beds made up for " + Villages.bedsMadeUp(level, id)
            + (homes.isEmpty() ? "" : "; " + homes) + ".");
        String repairs = Restore.boardLine(id, day);                    // [integrity] the buildings that need repair, and those mended
        if (repairs != null) out.add(repairs);
        int toMarket = Market.daysToMarket(id, day);
        if (Homeland.known(id) != null) out.add("RN|Land: " + Homeland.line(id) + ".");
        out.add("RN|" + (EconomyEra.coin(id) ? "Treasury: " + com.jrpetty.mcassistant.village.Ledger.coins(id) + " coins" : "Treasury: no coin, the stores are the town's wealth")   // [eras]
            + ". " + (EconomyEra.barter(id) ? "Barter fair " : "Market ") + (toMarket == 0 ? "today!" : toMarket == 1 ? "tomorrow." : "in " + toMarket + " days."));
        {
            int made = Economy.yesterday(id);
            Integer trend = Economy.trend(id);
            int worth = Economy.worth(id);
            if (made > 0 || worth >= 0) {
                out.add((trend != null && trend <= -10 ? "RW" : trend != null && trend >= 10 ? "RG" : "RN") + "|Output: " + made
                    + " coins' worth a day" + (trend == null ? "" : trend >= 3 ? ", up " + trend + "%" : trend <= -3 ? ", down " + (-trend) + "%" : ", steady")
                    + (worth >= 0 ? ". Worth " + worth + "." : "."));
            }
            String best = Wealth.bestPaid(id, 3);
            if (!best.isEmpty()) out.add("RN|Best paid: " + best + " a day.");
        }
        String open = Cafe.openLine(level, id);
        if (open != null) out.add("RN|Open: " + open + ".");
        String look = TownLook.boardLine(level, id);              // [batchE] the bakery, the inn's rooms, the mill, the avenues' trees
        if (look != null) out.add("RN|" + look);
        String prices = PriceIndex.boardLine(id);               // [econ-prices] the week's big moves in prices
        if (prices != null) out.add((PriceIndex.boardWarns(id) ? "RW|" : "RG|") + prices + ".");
        String store = StockKeeper.boardLine(level, id);           // [econ-store] the shop's day: sold, out of, wanted
        if (store != null) out.add("RN|" + store + ".");
        String fashion = Fashion.boardLine(level, id);             // [fashion] the season's look, and who set it
        if (fashion != null) out.add("RN|" + fashion);
        String fleet = Fleet.boardLine(level, id);                  // [fleet] the fishing fleet, the fish market's catch and prices
        if (fleet != null) out.add("RN|" + fleet);
        String fish = FishMarket.boardLine(level, id);
        if (fish != null) out.add("RN|" + fish);
        out.addAll(Auctions.board(level, id));                     // [fleet] the auction on the square: today's lots, or the last sale
        String harbour = TradeWorld.boardLine(level, id);          // [trade-world] the ship in harbour or due; folk thinking of leaving
        if (harbour != null) out.add("RN|" + harbour);
        int content = Contentment.score(id);
        out.add((content >= 60 ? "RG" : content >= 35 ? "RN" : "RW") + "|Contentment: " + Contentment.line(level, id) + ".");
        String looks = TownLooks.boardLine(level, id);             // [tidy] the town's looks, what spoils them, clean-up day
        if (looks != null) out.add(looks);
        String alarm = Raids.why(id);
        out.add(alarm != null ? "RB|THE BELL IS RINGING: " + alarm + "!" : "RM|The watch: all quiet.");
        out.addAll(Crime.board(level, id));                 // [crime] a theft reported, a trial, the stocks, the month's crime
        out.addAll(Police.board(level, id));                // [police] today's roster and its captain, the cells, the wanted, the curfew
        out.addAll(AfterWar.board(id));                     // [war-after] prisoners of war held, ours held; the outlaws' posters
        out.addAll(Disasters.board(level, id));              // [disasters] a fire now, the flood, the drought, the rebuilding
        String kit = WatchKit.boardLine(id);                // [guard-kit] the watch, and what the town has it in
        if (kit != null) out.add("RN|" + kit);
        out.addAll(WarFooting.board(id));                   // [war-prep] on a war footing: the watch, the militia, the defences
        String bounty = PlayerServices.boardLine(level, id);     // [players] the night's bounty, when the watch is busy
        if (bounty != null) out.add("RW|" + bounty);
        out.addAll(WarAndPeace.board(level, id, day));      // [war-peace] the war, the council of war, the herald, the treaty
        out.addAll(TownCalendar.board(level, id));          // today's bells, Founding Day, the week's birthdays
        out.addAll(Sport.board(level, id));                 // [batchC] the match on now, a side away, the league and the cup
        String gathering = Assemblies.now(id);
        if (gathering != null) out.add("RG|Now: " + gathering + " — come along!");
        Gatherings.Kind tonight = Gatherings.tonight(id, day);
        if (tonight != null) out.add("RG|Tonight: " + Gatherings.describe(tonight, id) + " — everybody welcome.");
        String fireworks = FireworkShows.boardLine(id, day);        // [fireworks] a display on now; the rockets ready, the next display
        if (fireworks != null) out.add(fireworks);
        for (String p : Assemblies.planned(id)) out.add("RG|This evening: " + p + ".");
        if (day % 7 == 3) out.add("RM|The council sits this evening.");
        out.addAll(Elections.board(id, day));
        out.addAll(PlayerLeader.board(level, id, day));      // [player-civic] a player who leads: approval, promises, a recall
        out.addAll(Civics.board(level, id));                  // [batchF] the post, petitions, the fund, the meeting, a search
        out.addAll(Referendums.board(level, id));             // [civic] the town's vote, the great work, newcomers asking to settle
        out.addAll(CivicLand.board(level, id));               // [civic-land] the taxes and tax day, the town's temper, its knights
        out.addAll(TownWonders.board(level, id));             // [culture-wonders] the town's own wonder rising

        // ---- what we're working towards
        out.add("FH|What we're working towards");
        // [ages7] What the next age waits on, the age's own reckoning (Villages.ageTrack), every want: the ones still to do
        // with how far short each is, then the ones done. It said only "To come into the Stone Age: houses." of a town with
        // two houses, room for thirty-one and fourteen sleeping on the ground.
        com.jrpetty.mcassistant.village.AgeTrack.Track track = Villages.ageTrack(level, id);
        if (age == Villages.Age.NETHER && !track.greatWork().isEmpty()) out.add("FN|Every age reached. Now: great works, colonies and renown.");
        if (!track.rows().isEmpty()) {
            boolean all = track.metCount() == track.rows().size();
            out.add((all ? "FG|" : "FN|") + track.waitingLine(6) + " (" + track.metCount() + " of " + track.rows().size() + " done)");
            String done = track.doneLine();
            if (!done.isEmpty() && !all) out.add("FM|" + done);
        }
        out.add("FN|To be " + Villages.nextRankNote(id) + ".");
        // The city's research (CityTree): what the leader has the town studying, how far on, why, and what is done.
        // In the foot, which the board always has room for, a line or two the width of the board.
        out.addAll(CityTree.board(id));
        out.addAll(Inventions.board(level, id));                 // [tech-tree] the scholars' work in hand, and what the town knows
        out.add("FM|Growing: " + Villages.growthNote(level, id) + ".");
        out.add("FN|The purse: " + Budget.line(level, id) + ".");
        String neighbours = Envoys.boardLine(id);
        if (neighbours != null) out.add("FN|Neighbours: " + neighbours + ". Elder " + (Villages.elderName(id).isEmpty() ? "none yet" : "is " + Envoys.temper(id).words) + ".");
        String abroad = Envoys.latest(id);
        if (abroad != null) out.add("FM|Abroad: " + abroad + ".");
        String trade = TradeDeals.boardLine(level, id);         // [econ-trade] what it is good at and short of, and its deals
        if (trade != null) out.add("FN|" + trade);
        String caves = CaveDwellers.boardLine(id);              // [caves] the caves' report, and the latest big find
        if (caves != null) out.add("FN|" + caves);
        String arrows = Fletchers.boardLine(level, id);         // [fletcher] the watch's arrows, or none to be had
        if (arrows != null) out.add("FN|" + arrows);
        String golems = Golems.boardLine(level, id);            // [golems] the golems at their posts, a fallen one
        if (golems != null) out.add("FN|" + golems);
        String maps = Cartographers.boardLine(id);              // [cartographer] the hall's map, the country's, the latest find
        if (maps != null) out.add("FN|" + maps);
        String lands = Borders.boardLine(id);                   // [borders-map] the town's lands, and a dispute over them
        if (!lands.isEmpty()) out.add("FN|" + lands + ".");
        String water = Divers.boardLine(level, id);             // [diver] the kelp beds, the coal they kept, the rescues
        if (water != null) out.add("FN|" + water);
        String nether = NetherRunners.boardLine(id);            // [nether] the run under way, or the runs' tally and the last haul
        if (nether != null) out.add("FN|" + nether);
        String machines = Engineers.boardLine(id);                // [redstone] the engineer's machines and what they have made
        if (machines != null) out.add("FN|" + machines);
        String about = Transport.boardLine(level, id);          // [transport] the lines, the ore carts, the ferry and the bridge
        if (about != null) out.add("FN|" + about);
        String scouts = Scouts.boardLine(id);
        if (scouts != null) out.add("FN|" + scouts);
        String trading = EmeraldTrader.boardLine(id);           // [emerald] the trader: the villagers' villages, the emeralds, a raid
        if (trading != null) out.add("FN|" + trading);
        String museum = Museum.boardLine(id, day);              // what is new in the museum (Museum)
        if (museum != null) out.add("FN|" + museum);
        out.addAll(Culture.board(level, id));                   // [batchD] the banner and the motto, the customs, the theatre tonight
        List<Villages.News> news = Villages.news(id);
        if (!news.isEmpty()) out.add("FM|Latest: " + news.get(news.size() - 1).text() + ".");
        return out;
    }

    /** The board as a page of the village journal: its title, and the rest in sections. */
    public static String[] page(List<String> lines) {
        StringBuilder page = new StringBuilder();
        String title = "Village Board";
        for (String l : lines) {
            int bar = l.indexOf('|');
            if (bar < 2) continue;
            char where = l.charAt(0), how = l.charAt(1);
            String words = l.substring(bar + 1);
            if (where == 'T') { title = words; continue; }
            if (where == 'A') continue;                         // [arms] the arms, drawn in the header, not words
            if (how == 'H') page.append(page.length() == 0 ? "" : "\n\n").append(words.toUpperCase(Locale.ROOT)).append('\n');
            else page.append(words).append('\n');
        }
        return new String[]{ title, page.toString().trim() };
    }

    private static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String plural(String word, int n) {
        if (n == 1) return word;
        if (word.endsWith("smith")) return word + "s";
        if (word.endsWith("s")) return word;
        return word + "s";
    }
}
